package com.rethinkj.ui.layout;

import static com.rethinkj.ui.layout.Maybe.resolveOrZero;

import com.rethinkj.ui.Len;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;

/** Four resolved edge widths. Percentages on all four sides refer to the parent's width. */
record Edges(float left, float top, float right, float bottom) {

  static final Edges ZERO = new Edges(0, 0, 0, 0);

  private static Edges of(float left, float top, float right, float bottom) {
    return left == 0 && top == 0 && right == 0 && bottom == 0
        ? ZERO
        : new Edges(left, top, right, bottom);
  }

  static Edges padding(Style s, float parentWidth) {
    return of(
        resolveOrZero(s.paddingLeft, parentWidth),
        resolveOrZero(s.paddingTop, parentWidth),
        resolveOrZero(s.paddingRight, parentWidth),
        resolveOrZero(s.paddingBottom, parentWidth));
  }

  static Edges border(Style s, float parentWidth) {
    return of(
        resolveOrZero(s.borderLeft, parentWidth),
        resolveOrZero(s.borderTop, parentWidth),
        resolveOrZero(s.borderRight, parentWidth),
        resolveOrZero(s.borderBottom, parentWidth));
  }

  /** Auto margins count as zero. */
  static Edges margin(Style s, float parentWidth) {
    return of(
        resolveOrZero(s.marginLeft, parentWidth),
        resolveOrZero(s.marginTop, parentWidth),
        resolveOrZero(s.marginRight, parentWidth),
        resolveOrZero(s.marginBottom, parentWidth));
  }

  /** Whether any padding, border or margin of {@code s} is a percentage resolved by layout. */
  static boolean hasPercent(Style s) {
    return s.paddingLeft.kind() == Len.Kind.PERCENT
        || s.paddingTop.kind() == Len.Kind.PERCENT
        || s.paddingRight.kind() == Len.Kind.PERCENT
        || s.paddingBottom.kind() == Len.Kind.PERCENT
        || s.borderLeft.kind() == Len.Kind.PERCENT
        || s.borderTop.kind() == Len.Kind.PERCENT
        || s.borderRight.kind() == Len.Kind.PERCENT
        || s.borderBottom.kind() == Len.Kind.PERCENT
        || s.marginLeft.kind() == Len.Kind.PERCENT
        || s.marginTop.kind() == Len.Kind.PERCENT
        || s.marginRight.kind() == Len.Kind.PERCENT
        || s.marginBottom.kind() == Len.Kind.PERCENT;
  }

  float horizontal() {
    return left + right;
  }

  float vertical() {
    return top + bottom;
  }

  /**
   * By {@link Side#ordinal()}: the edges inside the box {@code (x, y, width, height)} in window
   * coordinates, each as wide as rounding both its sides leaves it, as layout rounds the boxes.
   */
  float[] bySide(float x, float y, float width, float height, boolean round) {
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
