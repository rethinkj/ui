package com.rethinkj.ui.layout;

import static com.rethinkj.ui.layout.Maybe.availableMax;
import static com.rethinkj.ui.layout.Maybe.or;
import static com.rethinkj.ui.layout.Maybe.pixels;
import static com.rethinkj.ui.layout.Maybe.resolve;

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
    Edges margin = Edges.margin(s, parentWidth);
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
        availableMax(availableWidth - margin.horizontal(), 0),
        availableMax(availableHeight - margin.vertical(), 0)));
    // shortcut: a root with position: absolute is placed like a relative one, so its insets
    // move it but do not size it. Upgrade when a root needs to stretch between insets.
    node.x = originX
        + margin.left()
        + or(resolve(s.left, parentWidth), or(-resolve(s.right, parentWidth), 0));
    node.y = originY
        + margin.top()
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
    Edges b = node.border;
    Edges p = node.padding;
    Edges m = node.margin;
    if (Edges.hasPercent(node.style)) {
      node.el.placeEdges(
          p.bySide(x + b.left(), y + b.top(), w - b.horizontal(), h - b.vertical(), round),
          b.bySide(x, y, w, h, round),
          m.bySide(x - m.left(), y - m.top(), w + m.horizontal(), h + m.vertical(), round));
    }
    if (round) {
      node.el.place(
          round(x) - round(parentX),
          round(y) - round(parentY),
          round(x + node.width) - round(x),
          round(y + node.height) - round(y));
    } else {
      node.el.place(node.x, node.y, node.width, node.height);
    }
    if (node.style.overflowX == Style.Overflow.SCROLL
        || node.style.overflowY == Style.Overflow.SCROLL) {
      float right = 0;
      float bottom = 0;
      for (Node child : node.children) {
        if (child.style.display != Style.Display.NONE && !child.el.isExiting()) {
          right = Math.max(right, child.x + child.width + child.margin.right());
          bottom = Math.max(bottom, child.y + child.height + child.margin.bottom());
        }
      }
      node.el.placeOverflow(
          right + p.right() + b.right() - w, bottom + p.bottom() + b.bottom() - h);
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
