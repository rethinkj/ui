package com.rethinkj.ui.layout;

import static com.rethinkj.ui.layout.Maybe.availableMax;
import static com.rethinkj.ui.layout.Maybe.or;
import static com.rethinkj.ui.layout.Maybe.pixels;
import static com.rethinkj.ui.layout.Maybe.resolve;
import static com.rethinkj.ui.layout.Maybe.resolveOrZero;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Measure;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.layout.Node.In;
import com.rethinkj.ui.layout.Node.Out;

/** Lays out a tree of elements with CSS flexbox. */
public final class Flex {

  private Flex() {}

  /**
   * Computes the rectangle of {@code root} and of every element below it and stores each with
   * {@link El#place}. Rectangles are rounded to whole pixels in a way that leaves no gaps between
   * neighbors.
   *
   * <p>The root is sized by its own style and placed at its margin. An element that is, or is
   * inside, {@code display: none} is not placed ({@link El#isPlaced}).
   *
   * @param availableWidth the width the root may fill, in pixels: the window's content width.
   *     {@link Measure#MAX_CONTENT} lets the root be as wide as its content.
   * @param availableHeight the same for the height
   */
  public static void layout(El root, float availableWidth, float availableHeight) {
    layout(root, availableWidth, availableHeight, 0, 0, true);
  }

  /**
   * Like {@link #layout(El, float, float)} for a root that lies at {@code (originX, originY)} in
   * a parent at whole pixels, such as a row of a virtual list at the fraction of its place in the
   * list: its rectangles are rounded there, as if the tree around it had been laid out with it, and
   * its position includes the origin.
   */
  public static void layout(
      El root, float availableWidth, float availableHeight, float originX, float originY) {
    layout(root, availableWidth, availableHeight, originX, originY, true);
  }

  static void layout(El root, float availableWidth, float availableHeight, boolean round) {
    layout(root, availableWidth, availableHeight, 0, 0, round);
  }

  private static void layout(
      El root,
      float availableWidth,
      float availableHeight,
      float originX,
      float originY,
      boolean round) {
    if (Float.isNaN(availableWidth) || Float.isNaN(availableHeight)) {
      throw new IllegalArgumentException("available size is NaN");
    }
    Node node = new Node(root);
    Style s = node.style;
    float parentWidth = pixels(availableWidth);
    float parentHeight = pixels(availableHeight);
    float marginLeft = resolveOrZero(s.marginLeft, parentWidth);
    float marginTop = resolveOrZero(s.marginTop, parentWidth);
    float marginRight = resolveOrZero(s.marginRight, parentWidth);
    float marginBottom = resolveOrZero(s.marginBottom, parentWidth);
    Out out = node.layout(new In(
        true,
        true,
        Node.BOTH,
        Float.NaN,
        Float.NaN,
        true,
        true,
        parentWidth,
        parentHeight,
        availableMax(availableWidth - (marginLeft + marginRight), 0),
        availableMax(availableHeight - (marginTop + marginBottom), 0)));
    // shortcut: a root with position: absolute is placed like a relative one, so its insets
    // move it but do not size it. Upgrade when a root needs to stretch between insets.
    node.x = originX
        + marginLeft
        + or(resolve(s.left, parentWidth), or(-resolve(s.right, parentWidth), 0));
    node.y = originY
        + marginTop
        + or(resolve(s.top, parentHeight), or(-resolve(s.bottom, parentHeight), 0));
    node.width = out.width();
    node.height = out.height();
    place(node, 0, 0, round);
  }

  /**
   * Rounds edges, not sizes, and does so in window coordinates. Rounding each width on its own
   * would open one-pixel gaps between neighbors.
   */
  private static void place(Node node, float parentX, float parentY, boolean round) {
    if (node.style.display == Style.Display.NONE) {
      return; // neither it nor anything inside it is placed
    }
    float x = parentX + node.x;
    float y = parentY + node.y;
    float w = node.width;
    float h = node.height;
    Style s = node.style;
    float pl = node.paddingLeft;
    float pt = node.paddingTop;
    float pr = node.paddingRight;
    float pb = node.paddingBottom;
    float bl = node.borderLeft;
    float bt = node.borderTop;
    float br = node.borderRight;
    float bb = node.borderBottom;
    float ml = node.marginLeft;
    float mt = node.marginTop;
    float mr = node.marginRight;
    float mb = node.marginBottom;
    node.el.placeEdges(
        Edges.bySide(pl, pt, pr, pb, x + bl, y + bt, w - (bl + br), h - (bt + bb), round),
        Edges.bySide(bl, bt, br, bb, x, y, w, h, round),
        Edges.bySide(ml, mt, mr, mb, x - ml, y - mt, w + (ml + mr), h + (mt + mb), round));
    if (round) {
      node.el.place(
          round(x) - round(parentX),
          round(y) - round(parentY),
          round(x + node.width) - round(x),
          round(y + node.height) - round(y));
    } else {
      node.el.place(node.x, node.y, node.width, node.height);
    }
    if (s.overflowX == Style.Overflow.SCROLL || s.overflowY == Style.Overflow.SCROLL) {
      float right = 0;
      float bottom = 0;
      for (Node child : node.children) {
        if (child.style.display != Style.Display.NONE && !child.el.isExiting()) {
          right = Math.max(right, child.x + child.width + child.marginRight);
          bottom = Math.max(bottom, child.y + child.height + child.marginBottom);
        }
      }
      node.el.placeOverflow(right + pr + br - w, bottom + pb + bb - h);
    }
    for (Node child : node.children) {
      place(child, x, y, round);
    }
  }

  /** Halves away from zero, unlike {@link Math#round}. */
  static float round(float value) {
    return (float) (value < 0 ? -Math.floor(0.5 - value) : Math.floor(value + 0.5));
  }
}
