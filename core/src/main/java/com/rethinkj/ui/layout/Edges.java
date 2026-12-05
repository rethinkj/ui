package com.rethinkj.ui.layout;

import static com.rethinkj.ui.layout.Maybe.resolveOrZero;

import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;

/**
 * Resolved edge widths. Percentages on all four sides refer to the parent's width.
 */
final class Edges {

  private Edges() {}

  /** Horizontal padding plus border width. */
  static float width(Style s, float parentWidth) {
    return (resolveOrZero(s.paddingLeft, parentWidth) + resolveOrZero(s.paddingRight, parentWidth))
        + (resolveOrZero(s.borderLeft, parentWidth) + resolveOrZero(s.borderRight, parentWidth));
  }

  /** Vertical padding plus border height. */
  static float height(Style s, float parentWidth) {
    return (resolveOrZero(s.paddingTop, parentWidth) + resolveOrZero(s.paddingBottom, parentWidth))
        + (resolveOrZero(s.borderTop, parentWidth) + resolveOrZero(s.borderBottom, parentWidth));
  }

  /**
   * By {@link Side#ordinal()}: the edges inside the box {@code (x, y, width, height)} in window
   * coordinates, each as wide as rounding both its sides leaves it, as layout rounds the boxes.
   */
  static float[] bySide(
      float left,
      float top,
      float right,
      float bottom,
      float x,
      float y,
      float width,
      float height,
      boolean round) {
    float[] out = new float[4];
    out[Side.TOP.ordinal()] = span(y, top, round);
    out[Side.BOTTOM.ordinal()] = span(y + height - bottom, bottom, round);
    out[Side.LEFT.ordinal()] = span(x, left, round);
    out[Side.RIGHT.ordinal()] = span(x + width - right, right, round);
    return out;
  }

  private static float span(float from, float length, boolean round) {
    return round ? Flex.round(from + length) - Flex.round(from) : length;
  }
}
