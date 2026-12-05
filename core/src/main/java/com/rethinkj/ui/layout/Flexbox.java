/*
 * The algorithm is a port of Taffy's flexbox implementation (src/compute/flexbox.rs and
 * src/compute/common/alignment.rs in https://github.com/DioxusLabs/taffy), which is under the MIT
 * license:
 *
 * Copyright (c) 2018 Visly Inc.
 * Copyright (c) 2026 Taffy Authors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software
 * and associated documentation files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use, copy, modify, merge, publish,
 * distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or
 * substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING
 * BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
 * DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package com.rethinkj.ui.layout;

import static com.rethinkj.ui.Measure.MAX_CONTENT;
import static com.rethinkj.ui.Measure.MIN_CONTENT;
import static com.rethinkj.ui.layout.Maybe.availableClamp;
import static com.rethinkj.ui.layout.Maybe.availableMax;
import static com.rethinkj.ui.layout.Maybe.clamp;
import static com.rethinkj.ui.layout.Maybe.definite;
import static com.rethinkj.ui.layout.Maybe.max;
import static com.rethinkj.ui.layout.Maybe.min;
import static com.rethinkj.ui.layout.Maybe.or;
import static com.rethinkj.ui.layout.Maybe.pixels;
import static com.rethinkj.ui.layout.Maybe.resolve;
import static com.rethinkj.ui.layout.Maybe.resolveOrZero;
import static com.rethinkj.ui.layout.Maybe.size;
import static com.rethinkj.ui.layout.Maybe.some;
import static com.rethinkj.ui.layout.Node.BOTH;
import static com.rethinkj.ui.layout.Node.HORIZONTAL;
import static com.rethinkj.ui.layout.Node.VERTICAL;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.Style.Align;
import com.rethinkj.ui.Style.Content;
import com.rethinkj.ui.layout.Node.In;
import com.rethinkj.ui.layout.Node.Out;
import java.util.Arrays;

/**
 * One run of the flexbox algorithm for one container and its direct children, following the steps
 * of <a href="https://www.w3.org/TR/css-flexbox-1/#layout-algorithm">CSS Flexbox, section 9</a>.
 *
 * <p>Names ending in M and C are sizes along the main and the cross axis. "Start" is left or top
 * whatever the direction; reversed directions change the order of placement, not these names.
 */
final class Flexbox {

  /** A length items may exceed their line by and still stay on it, far below a device pixel. */
  private static final float WRAP_SLACK = 1e-3f;

  private static final int MAX_POOL_DEPTH = 64;
  private static final int MAX_POOLED_ITEMS = 256;
  private static final int MAX_POOLED_LINES = 256;

  private static final ThreadLocal<Pool> POOL = ThreadLocal.withInitial(Pool::new);

  private static final class Pool {
    final Flexbox[] stack = new Flexbox[MAX_POOL_DEPTH];
    int depth;
  }

  static Out layout(Node node, In in) {
    Pool pool = POOL.get();
    int depth = pool.depth;
    Flexbox flexbox;
    boolean pooled = depth < MAX_POOL_DEPTH;
    if (pooled) {
      flexbox = pool.stack[depth];
      if (flexbox == null) {
        flexbox = new Flexbox();
        pool.stack[depth] = flexbox;
      }
      pool.depth = depth + 1;
    } else {
      flexbox = new Flexbox();
    }
    try {
      flexbox.init(node, in);
      return flexbox.layout();
    } finally {
      if (pooled) {
        flexbox.release();
        pool.depth = depth;
      }
    }
  }

  // An item's node, style and limits go by the same names as the container's, which it reads
  // only as Flexbox.this where it needs them.
  @SuppressWarnings("java:S9396")
  private final class Item {
    Node node;
    Style s;

    /** {@code flex-shrink}, or 0 when an {@link El#scroll} area scrolls along the main axis. */
    float shrink;

    /** Width divided by height, or NaN. */
    float ratio;

    /** Padding plus border. */
    float edgesM;

    float edgesC;

    /** What {@code box-sizing: content-box} leaves out of the main size properties. */
    float boxM;

    float sizeM;
    float sizeC;
    float minM;
    float minC;
    float maxM;
    float maxC;

    // Minimum and maximum, each taken through the aspect ratio from the other axis when unset.
    float ratioMinM;
    float ratioMinC;
    float ratioMaxM;
    float ratioMaxC;

    Align align;
    boolean crossSizeIsAuto;
    boolean fitsCross; // fit-content across: measured as auto, never stretched
    boolean scrollsMain;
    boolean scrolls;
    boolean scrollsVertically;

    /** The offset of {@code position: relative}. */
    float insetM;

    float insetC;

    /** The margins as resolved here, auto ones as zero, which may differ from the node's own. */
    float marginLeft;

    float marginTop;
    float marginRight;
    float marginBottom;
    float marginStartM;
    float marginEndM;
    float marginStartC;
    float marginEndC;
    boolean autoStartM;
    boolean autoEndM;
    boolean autoStartC;
    boolean autoEndC;

    boolean basisIsDefinite;
    float basis;
    float innerBasis;

    /** The minimum main size, including the automatic one that comes from the content. */
    float minimumM;

    float hypotheticalM;
    float hypotheticalOuterM;
    float hypotheticalC;
    float hypotheticalOuterC;
    float targetM;
    float targetC;
    float outerTargetM;
    float outerTargetC;
    boolean frozen;
    float violation;
    float contentFlexFraction;
    float baseline;
    float offsetM;
    float offsetC;

    void init(Node node) {
      this.node = node;
      this.s = node.style;
      Style container = Flexbox.this.s;
      shrink = Flexbox.this.node.el.isScrollArea()
              && (isRow ? container.overflowX : container.overflowY) == Style.Overflow.SCROLL
          ? 0
          : s.shrink;
      float innerWidth = width(innerM, innerC);
      float innerHeight = height(innerM, innerC);
      // A main size that comes from the container's own content is no basis for percentages.
      float basisM = knownMainIsDefinite ? innerM : Float.NaN;
      float basisWidth = width(basisM, innerC);
      float basisHeight = height(basisM, innerC);

      float edgesWidth = Edges.width(s, innerWidth);
      float edgesHeight = Edges.height(s, innerWidth);
      boolean contentBox = s.boxSizing == Style.BoxSizing.CONTENT_BOX;
      float boxWidth = contentBox ? edgesWidth : 0;
      float boxHeight = contentBox ? edgesHeight : 0;
      edgesM = main(edgesWidth, edgesHeight);
      edgesC = cross(edgesWidth, edgesHeight);
      boxM = main(boxWidth, boxHeight);
      ratio = s.aspectRatio;

      float w = size(s.width, s.height, basisWidth, basisHeight, ratio, true, boxWidth);
      float h = size(s.height, s.width, basisHeight, basisWidth, ratio, false, boxHeight);
      float minWidth = resolve(s.minWidth, basisWidth) + boxWidth;
      float minHeight = resolve(s.minHeight, basisHeight) + boxHeight;
      float maxWidth = resolve(s.maxWidth, basisWidth) + boxWidth;
      float maxHeight = resolve(s.maxHeight, basisHeight) + boxHeight;
      sizeM = main(w, h);
      sizeC = cross(w, h);
      minM = main(minWidth, minHeight);
      minC = cross(minWidth, minHeight);
      maxM = main(maxWidth, maxHeight);
      maxC = cross(maxWidth, maxHeight);
      // Limits go through the ratio only to an axis whose size is not set (CSS Sizing 4, 4.4).
      float ratioM = some(main(resolve(s.width, basisWidth), resolve(s.height, basisHeight)))
          ? Float.NaN
          : ratio;
      float ratioC = some(cross(resolve(s.width, basisWidth), resolve(s.height, basisHeight)))
          ? Float.NaN
          : ratio;
      ratioMinM = or(minM, mainFromCross(minC, ratioM));
      ratioMinC = or(minC, crossFromMain(minM, ratioC));
      ratioMaxM = or(maxM, mainFromCross(maxC, ratioM));
      ratioMaxC = or(maxC, crossFromMain(maxM, ratioC));

      align = s.alignSelf != null ? s.alignSelf : alignItems;
      crossSizeIsAuto = (isRow ? s.height : s.width).isAuto();
      fitsCross = (isRow ? s.height : s.width).kind() == Len.Kind.FIT_CONTENT;
      boolean scrollsX = scrolls(s.overflowX);
      scrollsVertically = scrolls(s.overflowY);
      scrollsMain = isRow ? scrollsX : scrollsVertically;
      scrolls = scrollsX || scrollsVertically;

      float insetX = or(resolve(s.left, innerWidth), or(-resolve(s.right, innerWidth), 0));
      float insetY = or(resolve(s.top, innerHeight), or(-resolve(s.bottom, innerHeight), 0));
      insetM = main(insetX, insetY);
      insetC = cross(insetX, insetY);

      marginLeft = resolveOrZero(s.marginLeft, innerWidth);
      marginTop = resolveOrZero(s.marginTop, innerWidth);
      marginRight = resolveOrZero(s.marginRight, innerWidth);
      marginBottom = resolveOrZero(s.marginBottom, innerWidth);
      marginStartM = isRow ? marginLeft : marginTop;
      marginEndM = isRow ? marginRight : marginBottom;
      marginStartC = isRow ? marginTop : marginLeft;
      marginEndC = isRow ? marginBottom : marginRight;
      autoStartM = (isRow ? s.marginLeft : s.marginTop).isAuto();
      autoEndM = (isRow ? s.marginRight : s.marginBottom).isAuto();
      autoStartC = (isRow ? s.marginTop : s.marginLeft).isAuto();
      autoEndC = (isRow ? s.marginBottom : s.marginRight).isAuto();

      basisIsDefinite = false;
      basis = 0;
      innerBasis = 0;
      minimumM = 0;
      hypotheticalM = 0;
      hypotheticalOuterM = 0;
      hypotheticalC = 0;
      hypotheticalOuterC = 0;
      targetM = 0;
      targetC = 0;
      outerTargetM = 0;
      outerTargetC = 0;
      frozen = false;
      violation = 0;
      contentFlexFraction = 0;
      baseline = 0;
      offsetM = 0;
      offsetC = 0;
    }

    void clear() {
      node = null;
      s = null;
      align = null;
    }

    float marginM() {
      return marginStartM + marginEndM;
    }

    float marginC() {
      return marginStartC + marginEndC;
    }

    /** Whether the item takes the cross size of its line. */
    boolean stretches() {
      return align == Align.STRETCH && crossSizeIsAuto && !autoStartC && !autoEndC;
    }

    boolean alignsBaseline() {
      return align == Align.BASELINE && !autoStartC && !autoEndC;
    }

    /** The cross size to lay the item out with before the lines have a size. */
    float knownC() {
      return clamp(sizeC, ratioMinC, ratioMaxC);
    }

    boolean mainIsDefinite() {
      return hasDefiniteMain || basisIsDefinite;
    }

    /**
     * A stretched cross size is definite, and so is a width that was fitted into a definite space.
     * A height that follows from the content is not.
     */
    boolean crossIsDefinite() {
      return stretches() || some(sizeC) || (!isRow && crossSpaceIsDefinite);
    }
  }

  private static final class Line {
    int start;
    int end;
    float cross;
    float offset;

    void init(int start, int end) {
      this.start = start;
      this.end = end;
      this.cross = 0;
      this.offset = 0;
    }

    int count() {
      return end - start;
    }
  }

  private Node node;
  private In in;
  private Style s;

  private boolean isRow;
  private boolean isReverse;
  private boolean isWrap;
  private boolean isWrapReverse;
  private Align alignItems;
  private Content alignContent;
  private Content justifyContent;

  private float paddingLeft;
  private float paddingTop;
  private float paddingRight;
  private float paddingBottom;
  private float borderLeft;
  private float borderTop;
  private float borderRight;
  private float borderBottom;

  /** Width and height of padding plus border. */
  private float edgesWidth;

  private float edgesHeight;
  private float minWidth;
  private float minHeight;
  private float maxWidth;
  private float maxHeight;

  private float minM;
  private float minC;
  private float maxM;
  private float maxC;

  /** From the border box to the content box: padding, border and the room for scrollbars. */
  private float insetStartM;

  private float insetEndM;
  private float insetStartC;
  private float insetEndC;
  private float scrollbarM;
  private float scrollbarC;
  private float gapM;
  private float gapC;

  /** The border-box size as far as it is known before the items are looked at, else NaN. */
  private float knownM;

  private float knownC;

  /** The content-box size as far as it is known, else NaN. The main size is filled in later. */
  private float innerM;

  private float innerC;

  private boolean knownMainIsDefinite;
  private boolean hasDefiniteMain;
  private boolean hasDefiniteCross;
  private boolean crossSpaceIsDefinite;

  /** The space for the items. */
  private float availableM;

  private float availableC;

  // The result
  private float containerM;
  private float containerC;
  private float innerContainerM;
  private float innerContainerC;

  private Item[] items = new Item[0];
  private int itemCount;
  private Line[] lines = new Line[0];
  private int lineCount;

  private Flexbox() {}

  private void init(Node node, In in) {
    this.node = node;
    this.in = in;
    this.s = node.style;
    isRow = s.direction == Style.Direction.ROW || s.direction == Style.Direction.ROW_REVERSE;
    isReverse =
        s.direction == Style.Direction.ROW_REVERSE || s.direction == Style.Direction.COLUMN_REVERSE;
    isWrap = s.wrap != Style.Wrap.NO_WRAP;
    isWrapReverse = s.wrap == Style.Wrap.WRAP_REVERSE;
    alignItems = s.alignItems != null ? s.alignItems : Align.STRETCH;
    alignContent = s.alignContent != null ? s.alignContent : Content.STRETCH;
    justifyContent = s.justifyContent != null ? s.justifyContent : Content.FLEX_START;

    float parentWidth = in.parentWidth();
    float parentHeight = in.parentHeight();
    paddingLeft = resolveOrZero(s.paddingLeft, parentWidth);
    paddingTop = resolveOrZero(s.paddingTop, parentWidth);
    paddingRight = resolveOrZero(s.paddingRight, parentWidth);
    paddingBottom = resolveOrZero(s.paddingBottom, parentWidth);
    borderLeft = resolveOrZero(s.borderLeft, parentWidth);
    borderTop = resolveOrZero(s.borderTop, parentWidth);
    borderRight = resolveOrZero(s.borderRight, parentWidth);
    borderBottom = resolveOrZero(s.borderBottom, parentWidth);
    edgesWidth = (paddingLeft + paddingRight) + (borderLeft + borderRight);
    edgesHeight = (paddingTop + paddingBottom) + (borderTop + borderBottom);
    boolean contentBox = s.boxSizing == Style.BoxSizing.CONTENT_BOX;
    float boxWidth = contentBox ? edgesWidth : 0;
    float boxHeight = contentBox ? edgesHeight : 0;
    float ratio = s.aspectRatio;
    minWidth = size(s.minWidth, s.minHeight, parentWidth, parentHeight, ratio, true, boxWidth);
    minHeight = size(s.minHeight, s.minWidth, parentHeight, parentWidth, ratio, false, boxHeight);
    maxWidth = size(s.maxWidth, s.maxHeight, parentWidth, parentHeight, ratio, true, boxWidth);
    maxHeight = size(s.maxHeight, s.maxWidth, parentHeight, parentWidth, ratio, false, boxHeight);

    minM = 0;
    minC = 0;
    maxM = 0;
    maxC = 0;
    insetStartM = 0;
    insetEndM = 0;
    insetStartC = 0;
    insetEndC = 0;
    scrollbarM = 0;
    scrollbarC = 0;
    gapM = 0;
    gapC = 0;
    knownM = 0;
    knownC = 0;
    innerM = 0;
    innerC = 0;
    knownMainIsDefinite = false;
    hasDefiniteMain = false;
    hasDefiniteCross = false;
    crossSpaceIsDefinite = false;
    availableM = 0;
    availableC = 0;
    containerM = 0;
    containerC = 0;
    innerContainerM = 0;
    innerContainerC = 0;
    itemCount = 0;
    lineCount = 0;
  }

  private void release() {
    node = null;
    in = null;
    s = null;
    alignItems = null;
    alignContent = null;
    justifyContent = null;
    if (items.length > MAX_POOLED_ITEMS) {
      items = new Item[0];
    } else {
      for (int i = 0; i < itemCount; i++) {
        items[i].clear();
      }
    }
    itemCount = 0;
    if (lines.length > MAX_POOLED_LINES) {
      lines = new Line[0];
    }
    lineCount = 0;
  }

  Out layout() {
    float styleWidth = Float.NaN;
    float styleHeight = Float.NaN;
    if (in.inherent()) {
      float parentWidth = in.parentWidth();
      float parentHeight = in.parentHeight();
      boolean contentBox = s.boxSizing == Style.BoxSizing.CONTENT_BOX;
      styleWidth = clamp(
          size(
              s.width,
              s.height,
              parentWidth,
              parentHeight,
              s.aspectRatio,
              true,
              contentBox ? edgesWidth : 0),
          minWidth,
          maxWidth);
      styleHeight = clamp(
          size(
              s.height,
              s.width,
              parentHeight,
              parentWidth,
              s.aspectRatio,
              false,
              contentBox ? edgesHeight : 0),
          minHeight,
          maxHeight);
    }
    // A maximum at or below the minimum fixes the size.
    float knownWidth = or(
        in.knownWidth(),
        max(or(maxWidth <= minWidth ? minWidth : Float.NaN, styleWidth), edgesWidth));
    float knownHeight = or(
        in.knownHeight(),
        max(or(maxHeight <= minHeight ? minHeight : Float.NaN, styleHeight), edgesHeight));

    if (!in.perform()) {
      if (some(knownWidth) && some(knownHeight)) {
        return new Out(knownWidth, knownHeight, Float.NaN);
      }
      if (in.axis() == HORIZONTAL && some(knownWidth)) {
        return new Out(knownWidth, 0, Float.NaN);
      }
    }
    // The width comes before the height: a column that fits its width to its content takes that
    // width first, so that its items are measured at the width they end up with. Not when it
    // wraps: there an item stretches to its line, which is narrower than the column.
    if (!isRow && !isWrap && !some(knownWidth) && in.axis() != HORIZONTAL) {
      knownWidth = node.layout(new In(
              false,
              in.inherent(),
              HORIZONTAL,
              in.knownWidth(),
              in.knownHeight(),
              in.widthDefinite(),
              in.heightDefinite(),
              in.parentWidth(),
              in.parentHeight(),
              in.availableWidth(),
              in.availableHeight()))
          .width();
    }

    constants(knownWidth, knownHeight);

    // 9.2 Line length determination
    itemCount = 0;
    int childCount = node.children.length;
    if (items.length < childCount) {
      int capacity = childCount <= MAX_POOLED_ITEMS
          ? Math.min(Math.max(childCount, Math.max(8, items.length * 2)), MAX_POOLED_ITEMS)
          : childCount;
      items = Arrays.copyOf(items, capacity);
    }
    for (Node child : node.children) {
      if (child.style.position != Style.Position.ABSOLUTE
          && child.style.display != Style.Display.NONE) {
        Item item = items[itemCount];
        if (item == null) {
          item = new Item();
          items[itemCount] = item;
        }
        itemCount++;
        item.init(child);
      }
    }
    availableM = some(knownM)
        ? Math.max(knownM - insetStartM - insetEndM, 0)
        : availableMax(
            main(in.availableWidth(), in.availableHeight()) - insetStartM - insetEndM, 0);
    availableC = some(knownC)
        ? Math.max(knownC - insetStartC - insetEndC, 0)
        : availableMax(
            cross(in.availableWidth(), in.availableHeight()) - insetStartC - insetEndC, 0);
    flexBaseSizes();

    // 9.3 Main size determination
    collectLines();
    if (some(innerM)) {
      innerContainerM = innerM;
      containerM = innerM + insetStartM + insetEndM;
    } else {
      containerMainSize();
      innerM = innerContainerM;
      // A percentage gap refers to the main size, which is only known now.
      gapM = resolveOrZero(isRow ? s.columnGap : s.rowGap, innerContainerM);
    }
    if (!in.perform() && in.axis() == (isRow ? HORIZONTAL : VERTICAL)) {
      return new Out(width(containerM, 0), height(containerM, 0), Float.NaN);
    }
    for (int i = 0; i < lineCount; i++) {
      resolveFlexibleLengths(lines[i]);
    }

    // 9.4 Cross size determination
    hypotheticalCrossSizes();
    childBaselines();
    lineCrossSizes();
    stretchLines();
    usedCrossSizes();

    // 9.5 Main-axis alignment, 9.6 cross-axis alignment
    distributeFreeSpace();
    crossAxisMarginsAndAlignment();
    float linesCross = containerCrossSize();
    if (!in.perform()) {
      return new Out(width(containerM, containerC), height(containerM, containerC), Float.NaN);
    }
    alignLines(linesCross);
    placeItems();
    for (Node child : node.children) {
      if (child.style.position == Style.Position.ABSOLUTE
          && child.style.display != Style.Display.NONE) {
        placeAbsolute(child);
      }
    }
    return new Out(width(containerM, containerC), height(containerM, containerC), firstBaseline());
  }

  private void constants(float knownWidth, float knownHeight) {
    // A yielding minimum takes the smaller size its parent gave it (Style.minYields).
    float minW = s.minYields ? min(minWidth, in.knownWidth()) : minWidth;
    float minH = s.minYields ? min(minHeight, in.knownHeight()) : minHeight;
    minM = main(minW, minH);
    minC = cross(minW, minH);
    maxM = main(maxWidth, maxHeight);
    maxC = cross(maxWidth, maxHeight);

    // A box that scrolls vertically keeps room for a vertical scrollbar, which takes up width.
    float scrollbarWidth = s.overflowY == Style.Overflow.SCROLL ? s.scrollbarWidth : 0;
    float scrollbarHeight = s.overflowX == Style.Overflow.SCROLL ? s.scrollbarWidth : 0;
    float left = paddingLeft + borderLeft;
    float top = paddingTop + borderTop;
    float right = paddingRight + borderRight + scrollbarWidth;
    float bottom = paddingBottom + borderBottom + scrollbarHeight;
    insetStartM = isRow ? left : top;
    insetEndM = isRow ? right : bottom;
    insetStartC = isRow ? top : left;
    insetEndC = isRow ? bottom : right;
    scrollbarM = main(scrollbarWidth, scrollbarHeight);
    scrollbarC = cross(scrollbarWidth, scrollbarHeight);

    knownM = main(knownWidth, knownHeight);
    knownC = cross(knownWidth, knownHeight);
    innerM = knownM - insetStartM - insetEndM;
    innerC = knownC - insetStartC - insetEndC;
    knownMainIsDefinite = isRow ? in.widthDefinite() : in.heightDefinite();
    boolean knownCrossIsDefinite = isRow ? in.heightDefinite() : in.widthDefinite();
    hasDefiniteMain = knownMainIsDefinite && some(knownM);
    hasDefiniteCross = knownCrossIsDefinite && some(knownC);
    crossSpaceIsDefinite =
        hasDefiniteCross || definite(cross(in.availableWidth(), in.availableHeight()));

    float innerWidth = or(width(innerM, innerC), 0);
    float innerHeight = or(height(innerM, innerC), 0);
    float columnGap = resolveOrZero(s.columnGap, innerWidth);
    float rowGap = resolveOrZero(s.rowGap, innerHeight);
    gapM = main(columnGap, rowGap);
    gapC = cross(columnGap, rowGap);
  }

  /** Step 3: the flex base size and the hypothetical main size of each item. */
  private void flexBaseSizes() {
    float basisM = knownMainIsDefinite ? innerM : Float.NaN;
    for (int i = 0; i < itemCount; i++) {
      Item item = items[i];
      // The space across for sizing the item, without its margins.
      float spaceC;
      if (definite(availableC)) {
        spaceC = clamp(
            Math.max(or(innerC, availableC) - item.marginC(), 0), item.ratioMinC, item.ratioMaxC);
      } else if (availableC == MIN_CONTENT) {
        spaceC = or(item.ratioMinC, MIN_CONTENT);
      } else {
        spaceC = or(item.ratioMaxC, MAX_CONTENT);
      }

      boolean crossIsDefinite = some(item.sizeC);
      float knownItemC = item.knownC();
      if (item.align == Align.STRETCH
          && !item.fitsCross
          && !item.autoStartC
          && !item.autoEndC
          && !some(knownItemC)) {
        knownItemC = pixels(spaceC);
        crossIsDefinite = !isWrap && hasDefiniteCross && some(innerC);
      }

      // A: a definite flex basis, or the main size when the basis is auto.
      float basis = or(
          resolve(item.s.basis, basisM) + item.boxM,
          item.s.basis.isAuto() ? item.sizeM : Float.NaN);
      float styleMin = or(item.minM, item.scrollsMain ? 0 : Float.NaN);
      float fittedC =
          some(basis) && some(styleMin) ? Float.NaN : fittedCross(item, knownItemC, spaceC);
      float measureC = or(knownItemC, fittedC);
      if (some(basis)) {
        item.basisIsDefinite = true;
      } else if (crossIsDefinite && some(item.ratio) && some(knownItemC)) {
        // B: from the definite cross size through the aspect ratio.
        item.basisIsDefinite = true;
        basis = mainFromCross(knownItemC, item.ratio);
      } else {
        // C and E: the size of the content.
        basis = measureMain(
            item,
            measureC,
            !some(fittedC),
            Float.NaN,
            innerC,
            availableM == MIN_CONTENT ? MIN_CONTENT : MAX_CONTENT,
            spaceC);
      }
      // The specification leaves the content box unfloored here; browsers floor it.
      item.basis = Math.max(basis, item.edgesM);
      item.innerBasis = item.basis - item.edgesM;

      // 4.5: the automatic minimum size is the min-content size, unless the item scrolls.
      if (some(styleMin)) {
        item.minimumM = styleMin;
      } else {
        float minContent =
            measureMain(item, measureC, !some(fittedC), Float.NaN, innerC, MIN_CONTENT, spaceC);
        item.minimumM = Math.max(min(min(minContent, item.sizeM), item.ratioMaxM), item.edgesM);
      }

      float hypotheticalMin = Math.max(max(item.minimumM, item.ratioMinM), item.edgesM);
      item.hypotheticalM = clamp(item.basis, hypotheticalMin, item.ratioMaxM);
      item.hypotheticalOuterM = item.hypotheticalM + item.marginM();
    }
  }

  private void addLine(int start, int end) {
    if (lineCount == lines.length) {
      int capacity = lines.length == 0
          ? 4
          : lineCount < MAX_POOLED_LINES
              ? Math.min(lines.length * 2, MAX_POOLED_LINES)
              : lines.length * 2;
      lines = Arrays.copyOf(lines, capacity);
    }
    Line line = lines[lineCount];
    if (line == null) {
      line = new Line();
      lines[lineCount] = line;
    }
    line.init(start, end);
    lineCount++;
  }

  /** Step 5: collect the items into lines. */
  private void collectLines() {
    lineCount = 0;
    int count = itemCount;
    // Wrapping needs a definite main size.
    if (!isWrap || !knownMainIsDefinite) {
      addLine(0, count);
      return;
    }
    float space;
    if (some(maxM)) {
      space = or(pixels(availableM), maxM);
      if (!hasDefiniteMain) {
        space = Math.min(space, maxM);
      }
      space = max(space, minM);
    } else if (!isRow && !hasDefiniteMain && definite(availableM)) {
      // The automatic height of a column follows from its content; the space an ancestor hands
      // down does not make it wrap.
      space = MAX_CONTENT;
    } else {
      space = availableM;
    }

    if (space == MAX_CONTENT) {
      addLine(0, count);
    } else if (space == MIN_CONTENT) {
      for (int i = 0; i < count; i++) {
        addLine(i, i + 1);
      }
    } else {
      int start = 0;
      while (start < count) {
        float length = 0;
        int end = start;
        for (; end < count; end++) {
          length += items[end].hypotheticalOuterM + (end == start ? 0 : gapM);
          // A rounding error of a scaled, content-sized parent does not break a line.
          if (length > space + WRAP_SLACK && end != start) {
            break;
          }
        }
        addLine(start, end);
        start = end;
      }
    }
  }

  /** Step 4, for a container whose main size follows from its items. */
  private void containerMainSize() {
    float insetM = insetStartM + insetEndM;
    float outer;
    if (definite(availableM) || (availableM == MIN_CONTENT && isWrap)) {
      float longest = lineCount == 0 ? 0 : Float.NEGATIVE_INFINITY;
      for (int l = 0; l < lineCount; l++) {
        Line line = lines[l];
        float length = 0;
        for (int i = line.start; i < line.end; i++) {
          Item item = items[i];
          length += Math.max(clamp(item.basis, item.minM, item.maxM) + item.marginM(), item.edgesM);
        }
        longest = Math.max(longest, length + gaps(gapM, line.count()));
      }
      outer = longest + insetM;
      if (definite(availableM) && lineCount > 1) {
        outer = Math.max(outer, availableM);
      }
    } else {
      outer = intrinsicMainSize() + insetM;
    }
    outer = Math.max(clamp(outer, minM, maxM), insetM - scrollbarM);
    containerM = outer;
    innerContainerM = Math.max(outer - insetM, 0);
  }

  /** <a href="https://www.w3.org/TR/css-flexbox-1/#intrinsic-main-sizes">9.9.1</a> */
  private float intrinsicMainSize() {
    float mainSize = 0;
    for (int l = 0; l < lineCount; l++) {
      Line line = lines[l];
      float sum = 0;
      float largest = 0;
      for (int i = line.start; i < line.end; i++) {
        Item item = items[i];
        float margin = item.marginM();
        float preferred = item.sizeM;
        // Rows clamp against the larger of flex basis and width, which is what browsers do;
        // in columns a height must not inflate the size beyond the flex basis.
        float clampingBasis = isRow ? max(item.basis, preferred) : item.basis;
        float basisMin = item.shrink == 0 ? clampingBasis : Float.NaN;
        float basisMax = item.s.grow == 0 ? clampingBasis : Float.NaN;
        float minMain =
            Math.max(or(or(max(item.minM, basisMin), basisMin), item.minimumM), item.minimumM);
        float maxMain = or(or(min(item.maxM, basisMax), basisMax), Float.POSITIVE_INFINITY);

        float contribution;
        if (some(preferred) && (maxMain <= minMain || maxMain <= preferred)) {
          contribution = Math.max(Math.min(preferred, maxMain), minMain) + margin;
        } else if (maxMain <= minMain) {
          contribution = minMain + margin;
        } else if (item.scrolls) {
          contribution = item.basis + margin;
        } else {
          float inner;
          if (some(preferred)) {
            inner = Math.max(preferred, item.edgesM);
          } else {
            float spaceC = availableC;
            if (definite(spaceC)) {
              spaceC = Math.max(or(innerC, spaceC) - item.marginC(), 0);
            }
            spaceC = availableClamp(spaceC, item.minC, item.maxC);
            float knownItemC = item.knownC();
            if (item.align == Align.STRETCH && !item.fitsCross && !some(knownItemC)) {
              knownItemC = pixels(spaceC);
            }
            float fittedC = fittedCross(item, knownItemC, spaceC);
            float measured = measureMain(
                item, or(knownItemC, fittedC), !some(fittedC), innerM, innerC, availableM, spaceC);
            inner = max(measured, mainFromCross(knownItemC, item.ratio));
          }
          contribution =
              clamp((isRow ? inner : Math.max(inner, item.basis)) + margin, item.minM, item.maxM);
        }

        float difference = contribution - margin - item.basis;
        if (difference > 0) {
          item.contentFlexFraction = difference / Math.max(1, item.s.grow);
        } else if (difference < 0) {
          item.contentFlexFraction = difference / (Math.max(1, item.shrink) * item.innerBasis);
        } else {
          item.contentFlexFraction = 0;
        }

        // The specification scales by the largest fraction in the line. Browsers do not.
        float fraction = item.contentFlexFraction;
        float flexed = 0;
        if (fraction > 0) {
          flexed = Math.max(1, item.s.grow) * fraction;
        } else if (fraction < 0) {
          float scaledShrink = Math.max(1, item.shrink) * item.innerBasis;
          flexed = scaledShrink == 0 ? 0 : scaledShrink * fraction;
        }
        float itemSize = item.basis + flexed + margin;
        // A wrapping row is at least as wide as its widest item, as in Chrome.
        if (isWrap && isRow) {
          largest = Math.max(largest, itemSize);
        }
        sum += itemSize;
      }
      mainSize = Math.max(mainSize, Math.max(largest, sum + gaps(gapM, line.count())));
    }
    return mainSize;
  }

  /** Step 6: <a href="https://www.w3.org/TR/css-flexbox-1/#resolve-flexible-lengths">9.7</a> */
  private void resolveFlexibleLengths(Line line) {
    float totalGap = gaps(gapM, line.count());
    float space = or(innerM, 0);

    float hypothetical = 0;
    for (int i = line.start; i < line.end; i++) {
      hypothetical += items[i].hypotheticalOuterM;
    }
    float usedFlexFactor = totalGap + hypothetical;
    boolean growing = usedFlexFactor < space;
    boolean shrinking = usedFlexFactor > space;
    boolean exact = !growing && !shrinking;

    // Freeze the items that cannot flex.
    for (int i = line.start; i < line.end; i++) {
      Item item = items[i];
      item.targetM = item.hypotheticalM;
      if (exact
          || (item.s.grow == 0 && item.shrink == 0)
          || (growing && item.basis > item.hypotheticalM)
          || (shrinking && item.basis < item.hypotheticalM)) {
        item.frozen = true;
        item.outerTargetM = item.targetM + item.marginM();
      }
    }
    if (exact) {
      return;
    }

    float used = 0;
    for (int i = line.start; i < line.end; i++) {
      Item item = items[i];
      used += item.frozen ? item.outerTargetM : item.basis + item.marginM();
    }
    float initialFreeSpace = or(innerM - (totalGap + used), 0);

    while (true) {
      boolean allFrozen = true;
      float itemsSpace = 0;
      float sumGrow = 0;
      float sumShrink = 0;
      for (int i = line.start; i < line.end; i++) {
        Item item = items[i];
        if (item.frozen) {
          itemsSpace += item.outerTargetM;
        } else {
          allFrozen = false;
          itemsSpace += item.basis + item.marginM();
          sumGrow += item.s.grow;
          sumShrink += item.shrink;
        }
      }
      if (allFrozen) {
        break;
      }

      // Flex factors that sum to less than one take only that share of the free space, which
      // is what the gaps left.
      float remaining = innerM - (totalGap + itemsSpace);
      float freeSpace;
      if (growing && sumGrow < 1) {
        freeSpace = min(initialFreeSpace * sumGrow, remaining);
      } else if (shrinking && sumShrink < 1) {
        freeSpace = max(initialFreeSpace * sumShrink, remaining);
      } else {
        freeSpace = or(remaining, usedFlexFactor - (totalGap + itemsSpace));
      }

      if (freeSpace != 0 && Float.isFinite(freeSpace) && Math.abs(freeSpace) >= Float.MIN_NORMAL) {
        if (growing && sumGrow > 0) {
          for (int i = line.start; i < line.end; i++) {
            Item item = items[i];
            if (!item.frozen) {
              item.targetM = item.basis + freeSpace * (item.s.grow / sumGrow);
            }
          }
        } else if (shrinking && sumShrink > 0) {
          float sumScaledShrink = 0;
          for (int i = line.start; i < line.end; i++) {
            Item item = items[i];
            if (!item.frozen) {
              sumScaledShrink += item.innerBasis * item.shrink;
            }
          }
          if (sumScaledShrink > 0) {
            for (int i = line.start; i < line.end; i++) {
              Item item = items[i];
              if (!item.frozen) {
                float scaledShrink = item.innerBasis * item.shrink;
                item.targetM = item.basis + freeSpace * (scaledShrink / sumScaledShrink);
              }
            }
          }
        }
      }

      // Clamp, and freeze the items that the clamping moved against the direction of the total.
      float totalViolation = 0;
      for (int i = line.start; i < line.end; i++) {
        Item item = items[i];
        if (!item.frozen) {
          float clamped = Math.max(clamp(item.targetM, item.minimumM, item.maxM), item.edgesM);
          item.violation = clamped - item.targetM;
          item.targetM = clamped;
          item.outerTargetM = clamped + item.marginM();
          totalViolation += item.violation;
        }
      }
      for (int i = line.start; i < line.end; i++) {
        Item item = items[i];
        if (!item.frozen) {
          if (totalViolation > 0) {
            item.frozen = item.violation > 0;
          } else if (totalViolation < 0) {
            item.frozen = item.violation < 0;
          } else {
            item.frozen = true;
          }
        }
      }
    }

    // Not in CSS: Style.minYields lets a minimum give way to what still overflows.
    if (shrinking && Float.isFinite(innerM)) {
      float usedM = totalGap;
      for (int i = line.start; i < line.end; i++) {
        usedM += items[i].outerTargetM;
      }
      float overflow = usedM - innerM;
      for (int i = line.start; i < line.end && overflow > 0; i++) {
        Item item = items[i];
        if (item.s.minYields && item.shrink > 0) {
          float cut = Math.min(overflow, item.targetM - item.edgesM);
          if (cut > 0) {
            item.targetM -= cut;
            item.outerTargetM -= cut;
            overflow -= cut;
          }
        }
      }
    }
  }

  /** Step 7: lay each item out with its main size to find its cross size. */
  private void hypotheticalCrossSizes() {
    // The cross size of a single line in a container of known cross size does not depend on
    // the items, and neither does that of the items stretched to it.
    boolean lineCrossIsKnown = !isWrap && some(knownC);
    for (int i = 0; i < itemCount; i++) {
      Item item = items[i];
      if (lineCrossIsKnown && item.stretches() && !item.alignsBaseline()) {
        continue;
      }
      float cross = max(item.knownC(), item.edgesC);
      if (!some(cross)) {
        float spaceM = Math.max(containerM - item.marginM(), 0);
        float spaceC = availableC;
        if (definite(spaceC)) {
          spaceC = Math.max(
              clamp(Math.max(spaceC - item.marginC(), 0), item.ratioMinC, item.ratioMaxC),
              item.edgesC);
        }
        Out out = child(
            item,
            false,
            isRow ? VERTICAL : HORIZONTAL,
            false,
            item.targetM,
            Float.NaN,
            innerM,
            innerC,
            spaceM,
            spaceC);
        cross = Math.max(
            clamp(cross(out.width(), out.height()), item.ratioMinC, item.ratioMaxC), item.edgesC);
      }
      item.hypotheticalC = cross;
      item.hypotheticalOuterC = cross + item.marginC();
    }
  }

  /** Baselines exist in rows only, and are only needed where two or more items share one. */
  private void childBaselines() {
    if (!isRow) {
      return;
    }
    for (int l = 0; l < lineCount; l++) {
      Line line = lines[l];
      int aligned = 0;
      for (int i = line.start; i < line.end; i++) {
        if (items[i].alignsBaseline()) {
          aligned++;
        }
      }
      if (aligned <= 1) {
        continue;
      }
      for (int i = line.start; i < line.end; i++) {
        Item item = items[i];
        if (!item.alignsBaseline()) {
          continue;
        }
        Out out = child(
            item,
            true,
            BOTH,
            false,
            item.targetM,
            item.hypotheticalC,
            innerM,
            innerC,
            availableMax(containerM - item.marginM(), 0),
            availableMax(or(knownC, availableC) - item.marginC(), 0));
        item.baseline = baseline(out, item) + item.marginStartC;
      }
    }
  }

  /** Step 8: the cross size of each line. */
  private void lineCrossSizes() {
    if (!isWrap && some(knownC)) {
      lines[0].cross = Math.max(clamp(knownC, minC, maxC) - insetStartC - insetEndC, 0);
      return;
    }
    for (int l = 0; l < lineCount; l++) {
      Line line = lines[l];
      float maxBaseline = 0;
      for (int i = line.start; i < line.end; i++) {
        maxBaseline = Math.max(maxBaseline, items[i].baseline);
      }
      float cross = 0;
      for (int i = line.start; i < line.end; i++) {
        Item item = items[i];
        cross = Math.max(
            cross,
            item.alignsBaseline()
                ? maxBaseline - item.baseline + item.hypotheticalOuterC
                : item.hypotheticalOuterC);
      }
      line.cross = cross;
    }
    if (!isWrap) {
      float insetC = insetStartC + insetEndC;
      Line line = lines[0];
      line.cross = clamp(line.cross, minC - insetC, maxC - insetC);
    }
  }

  /** Step 9: {@code align-content: stretch} shares leftover cross space among the lines. */
  private void stretchLines() {
    if (alignContent != Content.STRETCH) {
      return;
    }
    float inner = or(Math.max(clamp(or(knownC, minC), minC, maxC) - insetStartC - insetEndC, 0), 0);
    float total = gaps(gapC, lineCount);
    for (int l = 0; l < lineCount; l++) {
      total += lines[l].cross;
    }
    if (total < inner) {
      float addition = (inner - total) / lineCount;
      for (int l = 0; l < lineCount; l++) {
        lines[l].cross += addition;
      }
    }
  }

  /** Step 11: the used cross size of each item. */
  private void usedCrossSizes() {
    for (int l = 0; l < lineCount; l++) {
      Line line = lines[l];
      for (int i = line.start; i < line.end; i++) {
        Item item = items[i];
        // Here the maximum does not transfer through the aspect ratio; browsers agree on that.
        item.targetC = item.stretches()
            ? clamp(Math.max(line.cross - item.marginC(), 0), item.minC, item.maxC)
            : item.hypotheticalC;
        item.outerTargetC = item.targetC + item.marginC();
      }
    }
  }

  /** Step 12: main-axis auto margins and {@code justify-content}. */
  private void distributeFreeSpace() {
    for (int l = 0; l < lineCount; l++) {
      Line line = lines[l];
      float used = 0;
      int autoMargins = 0;
      for (int i = line.start; i < line.end; i++) {
        Item item = items[i];
        used += item.outerTargetM;
        autoMargins += (item.autoStartM ? 1 : 0) + (item.autoEndM ? 1 : 0);
      }
      float freeSpace = innerContainerM - (gaps(gapM, line.count()) + used);
      if (freeSpace > 0 && autoMargins > 0) {
        float margin = freeSpace / autoMargins;
        for (int i = line.start; i < line.end; i++) {
          Item item = items[i];
          if (item.autoStartM) {
            item.marginStartM = margin;
          }
          if (item.autoEndM) {
            item.marginEndM = margin;
          }
        }
        freeSpace = 0;
      }

      int count = line.count();
      Content mode = fallback(freeSpace, count, justifyContent);
      for (int n = 0; n < count; n++) {
        Item item = items[isReverse ? line.end - 1 - n : line.start + n];
        item.offsetM = alignmentOffset(freeSpace, count, gapM, mode, isReverse, n == 0);
      }
    }
  }

  /** Steps 13 and 14: cross-axis auto margins, then {@code align-self}. */
  private void crossAxisMarginsAndAlignment() {
    for (int l = 0; l < lineCount; l++) {
      Line line = lines[l];
      float maxBaseline = 0;
      float maxBelowBaseline = 0;
      for (int i = line.start; i < line.end; i++) {
        Item item = items[i];
        maxBaseline = Math.max(maxBaseline, item.baseline);
        if (item.alignsBaseline()) {
          maxBelowBaseline = Math.max(maxBelowBaseline, item.outerTargetC - item.baseline);
        }
      }
      for (int i = line.start; i < line.end; i++) {
        Item item = items[i];
        float freeSpace = line.cross - item.outerTargetC;
        // An item larger than its line starts at the line's start and overflows its end: only
        // free space goes to auto margins (9.6, step 13).
        if (item.autoStartC && item.autoEndC) {
          item.marginStartC = Math.max(freeSpace, 0) / 2;
          item.marginEndC = freeSpace - item.marginStartC;
        } else if (item.autoStartC) {
          item.marginStartC = Math.max(freeSpace, 0);
        } else if (item.autoEndC) {
          item.marginEndC = freeSpace;
        } else {
          item.offsetC = switch (item.align) {
            case START -> 0;
            case END -> freeSpace;
            case FLEX_START, STRETCH -> isWrapReverse ? freeSpace : 0;
            case FLEX_END -> isWrapReverse ? 0 : freeSpace;
            case CENTER -> freeSpace / 2;
            case BASELINE -> {
              if (!isRow) {
                yield isWrapReverse ? freeSpace : 0;
              }
              // wrap-reverse flips the cross axis, so the group sits at the bottom.
              yield isWrapReverse
                  ? line.cross - maxBelowBaseline - item.baseline
                  : maxBaseline - item.baseline;
            }
          };
        }
      }
    }
  }

  /** Step 15. Returns the sum of the lines' cross sizes. */
  private float containerCrossSize() {
    float linesCross = 0;
    for (int l = 0; l < lineCount; l++) {
      linesCross += lines[l].cross;
    }
    float insetC = insetStartC + insetEndC;
    float outer = Math.max(
        clamp(or(knownC, linesCross + gaps(gapC, lineCount) + insetC), minC, maxC),
        insetC - scrollbarC);
    containerC = outer;
    innerContainerC = Math.max(outer - insetC, 0);
    return linesCross;
  }

  /** Step 16: {@code align-content}. */
  private void alignLines(float linesCross) {
    int count = lineCount;
    float freeSpace = innerContainerC - linesCross - gaps(gapC, count);
    Content mode = fallback(freeSpace, count, alignContent);
    for (int n = 0; n < count; n++) {
      Line line = lines[isWrapReverse ? count - 1 - n : n];
      line.offset = alignmentOffset(freeSpace, count, gapC, mode, isWrapReverse, n == 0);
    }
  }

  /** The final layout of every item, which also places what is inside it. */
  private void placeItems() {
    float offsetC = insetStartC;
    for (int n = 0; n < lineCount; n++) {
      Line line = lines[isWrapReverse ? lineCount - 1 - n : n];
      float offsetM = insetStartM;
      for (int k = 0; k < line.count(); k++) {
        Item item = items[isReverse ? line.end - 1 - k : line.start + k];
        Out out = child(
            item,
            true,
            BOTH,
            false,
            item.targetM,
            item.targetC,
            innerM,
            innerC,
            Math.max(containerM - item.marginM(), 0),
            Math.max(containerC - item.marginC(), 0));
        float startM = offsetM + item.offsetM + item.marginStartM;
        float startC = offsetC + item.offsetC + line.offset + item.marginStartC;
        // From here on the baseline is measured from the top of the container.
        item.baseline = (isRow ? startC : startM) + baseline(out, item);

        Node child = item.node;
        // Placed with these, unresolved while the row's width was not.
        child.marginLeft = item.marginLeft;
        child.marginTop = item.marginTop;
        child.marginRight = item.marginRight;
        child.marginBottom = item.marginBottom;
        child.x = width(startM + item.insetM, startC + item.insetC);
        child.y = height(startM + item.insetM, startC + item.insetC);
        child.width = out.width();
        child.height = out.height();
        offsetM += item.offsetM + item.marginM() + main(out.width(), out.height());
      }
      offsetC += line.offset + line.cross;
    }
  }

  /**
   * An absolutely positioned child. Without insets it goes where it would sit as the only item of
   * the container, which {@code justify-content} and {@code align-self} decide.
   */
  private void placeAbsolute(Node child) {
    int edgeM = switch (justifyContent) {
      case START -> Absolute.START;
      case END -> Absolute.END;
      case FLEX_START, STRETCH, SPACE_BETWEEN -> isReverse ? Absolute.END : Absolute.START;
      case FLEX_END -> isReverse ? Absolute.START : Absolute.END;
      case CENTER, SPACE_AROUND, SPACE_EVENLY -> Absolute.CENTER;
    };
    Align self = child.style.alignSelf != null ? child.style.alignSelf : alignItems;
    int edgeC = switch (self) {
      case START, BASELINE -> Absolute.START;
      case END -> Absolute.END;
      case FLEX_START, STRETCH -> isWrapReverse ? Absolute.END : Absolute.START;
      case FLEX_END -> isWrapReverse ? Absolute.START : Absolute.END;
      case CENTER -> Absolute.CENTER;
    };

    // Insets and percentages refer to the padding box.
    float left = borderLeft;
    float top = borderTop;
    float right = borderRight + (s.overflowY == Style.Overflow.SCROLL ? s.scrollbarWidth : 0);
    float bottom = borderBottom + (s.overflowX == Style.Overflow.SCROLL ? s.scrollbarWidth : 0);
    float width = width(containerM, containerC);
    float height = height(containerM, containerC);

    Absolute.Axis horizontal = new Absolute.Axis();
    Absolute.Axis vertical = new Absolute.Axis();
    Absolute.Axis axisM = isRow ? horizontal : vertical;
    Absolute.Axis axisC = isRow ? vertical : horizontal;
    axisM.staticStart = insetStartM;
    axisM.staticEnd = containerM - insetEndM;
    axisM.staticEdge = edgeM;
    axisC.staticStart = insetStartC;
    axisC.staticEnd = containerC - insetEndC;
    axisC.staticEdge = edgeC;
    horizontal.scrolls = scrolls(s.overflowX);
    vertical.scrolls = scrolls(s.overflowY);
    Node followed = followed(child);
    if (followed != null) { // along the main axis, the sibling's border box is its area
      float start = isRow ? followed.x : followed.y;
      float end = start + (isRow ? followed.width : followed.height);
      axisM.staticStart = start;
      axisM.staticEnd = end;
      if (isRow) {
        left = start;
        right = width - end;
      } else {
        top = start;
        bottom = height - end;
      }
    }
    Absolute.layout(
        child, width - left - right, height - top - bottom, left, top, horizontal, vertical);
  }

  /** The sibling in the flow whose key the absolute {@code child} follows, or null. */
  private Node followed(Node child) {
    String key = child.style.follow;
    if (key == null) {
      return null;
    }
    for (Node sibling : node.children) {
      if (key.equals(sibling.el.key())
          && sibling.style.position != Style.Position.ABSOLUTE
          && sibling.style.display != Style.Display.NONE) {
        return sibling;
      }
    }
    return null;
  }

  /** 8.5: the first baseline of the container, from its first line. */
  private float firstBaseline() {
    if (lineCount == 0) {
      return Float.NaN;
    }
    Line line = lines[isWrapReverse ? lineCount - 1 : 0];
    if (line.count() == 0) {
      return Float.NaN;
    }
    if (!isRow) {
      return items[isReverse ? line.end - 1 : line.start].baseline;
    }
    for (int i = line.start; i < line.end; i++) {
      if (items[i].alignsBaseline()) {
        return items[i].baseline;
      }
    }
    return items[line.start].baseline;
  }

  // Alignment, shared by justify-content and align-content

  /** What a distributing keyword falls back to when there is nothing to distribute. */
  private static Content fallback(float freeSpace, int count, Content mode) {
    boolean safe = false;
    if (count <= 1 || freeSpace <= 0) {
      switch (mode) {
        case STRETCH, SPACE_BETWEEN -> mode = Content.FLEX_START;
        case SPACE_AROUND, SPACE_EVENLY -> {
          mode = Content.CENTER;
          safe = true;
        }
        default -> {}
      }
    }
    // space-around and space-evenly fall back to safe center, which does not push content out at
    // the start; space-between falls back to flex-start, also where that overflows the start, as
    // under wrap-reverse or row-reverse (as browsers do).
    return freeSpace <= 0 && safe ? Content.START : mode;
  }

  /** The distance from the previous item, or from the start for the first one. */
  private static float alignmentOffset(
      float freeSpace, int count, float gap, Content mode, boolean reversed, boolean first) {
    if (first) {
      return switch (mode) {
        case START, STRETCH, SPACE_BETWEEN -> 0;
        case FLEX_START -> reversed ? freeSpace : 0;
        case END -> freeSpace;
        case FLEX_END -> reversed ? 0 : freeSpace;
        case CENTER -> freeSpace / 2;
        case SPACE_AROUND -> freeSpace >= 0 ? freeSpace / count / 2 : freeSpace / 2;
        case SPACE_EVENLY -> freeSpace >= 0 ? freeSpace / (count + 1) : freeSpace / 2;
      };
    }
    float space = Math.max(freeSpace, 0);
    return gap
        + switch (mode) {
          case SPACE_BETWEEN -> space / (count - 1);
          case SPACE_AROUND -> space / count;
          case SPACE_EVENLY -> space / (count + 1);
          default -> 0;
        };
  }

  // Helpers

  private Out child(
      Item item,
      boolean perform,
      int axis,
      boolean definite,
      float knownM,
      float knownC,
      float parentM,
      float parentC,
      float spaceM,
      float spaceC) {
    boolean definiteM = definite || item.mainIsDefinite();
    boolean definiteC = definite || item.crossIsDefinite();
    return item.node.layout(new In(
        perform,
        false,
        axis,
        width(knownM, knownC),
        height(knownM, knownC),
        isRow ? definiteM : definiteC,
        isRow ? definiteC : definiteM,
        width(parentM, parentC),
        height(parentM, parentC),
        width(spaceM, spaceC),
        height(spaceM, spaceC)));
  }

  /**
   * The width a column item that neither stretches nor has a width of its own is placed at, when a
   * minimum width may decide it, so that its height is measured at that width; NaN otherwise. A
   * maximum width needs nothing here: it already narrows the space the item is measured in.
   */
  private float fittedCross(Item item, float knownC, float spaceC) {
    if (isRow
        || some(knownC)
        || !some(item.ratioMinC)
        || item.stretches()
        || (in.axis() == HORIZONTAL && !isWrap)) {
      return Float.NaN;
    }
    float crossSpace = definite(spaceC) ? Math.max(spaceC, item.edgesC) : spaceC;
    Out out = child(
        item,
        false,
        HORIZONTAL,
        false,
        Float.NaN,
        Float.NaN,
        Float.NaN,
        innerC,
        availableM == MIN_CONTENT ? MIN_CONTENT : MAX_CONTENT,
        crossSpace);
    return Math.max(clamp(out.width(), item.ratioMinC, item.ratioMaxC), item.edgesC);
  }

  /** The main size of an item's content under the given constraints. */
  private float measureMain(
      Item item,
      float knownC,
      boolean definite,
      float parentM,
      float parentC,
      float spaceM,
      float spaceC) {
    Out out = child(
        item,
        false,
        isRow ? HORIZONTAL : VERTICAL,
        definite,
        Float.NaN,
        knownC,
        parentM,
        parentC,
        spaceM,
        spaceC);
    return main(out.width(), out.height());
  }

  /**
   * The first baseline of an item, from the top of its border box. A box without one uses its
   * bottom edge. A scroll container's baseline is kept inside its box.
   */
  private static float baseline(Out out, Item item) {
    float height = out.height();
    float baseline = or(out.baseline(), height);
    return item.scrollsVertically ? Math.max(Math.min(baseline, height), 0) : baseline;
  }

  static boolean scrolls(Style.Overflow overflow) {
    return overflow == Style.Overflow.HIDDEN || overflow == Style.Overflow.SCROLL;
  }

  private static float gaps(float gap, int count) {
    return count <= 1 ? 0 : gap * (count - 1);
  }

  private float mainFromCross(float cross, float ratio) {
    return isRow ? cross * ratio : cross / ratio;
  }

  private float crossFromMain(float main, float ratio) {
    return isRow ? main / ratio : main * ratio;
  }

  private float main(float width, float height) {
    return isRow ? width : height;
  }

  private float cross(float width, float height) {
    return isRow ? height : width;
  }

  // The same selection, read the other way round.

  private float width(float main, float cross) {
    return isRow ? main : cross;
  }

  private float height(float main, float cross) {
    return isRow ? cross : main;
  }
}
