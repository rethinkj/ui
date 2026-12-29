package com.rethinkj.ui.kit;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;

/**
 * An immutable scale for a {@link Knob}. The app keeps values in its own units, such as a gain
 * from -60 to 6. The positions from 0 to 1 cover the control's travel. A scale with more than
 * two stops gives each interval the same room, with linear interpolation inside it.
 *
 * <p>The step is in value units, counted from the minimum. Both ends are reachable even when
 * the last interval is shorter than a step. The origin is the reset value and where a knob's
 * fill begins. It defaults to the minimum.
 */
public final class ValueRange {
  private final double[] stops;
  private final double step;
  private final double origin;

  private ValueRange(double[] stops, double step, double origin) {
    this.stops = stops;
    this.step = step;
    this.origin = origin;
  }

  /** A linear scale between finite ends, with a positive finite step. */
  public static ValueRange linear(double min, double max, double step) {
    return stops(step, min, max);
  }

  /**
   * A scale through at least two strictly increasing, finite values, one at each end and the
   * others evenly spaced in between. The stops shape the scale independently of the step.
   */
  public static ValueRange stops(double step, double... values) {
    if (!(step > 0 && Double.isFinite(step)) || values.length < 2) {
      throw new IllegalArgumentException("Expected a positive finite step and at least two stops");
    }
    for (int i = 0; i < values.length; i++) {
      if (!Double.isFinite(values[i]) || i > 0 && values[i] <= values[i - 1]) {
        throw new IllegalArgumentException("Stops must be finite and strictly increasing");
      }
    }
    return new ValueRange(values.clone(), step, values[0]);
  }

  /** The same scale with this reset value, inside the range but not necessarily on a step. */
  public ValueRange origin(double value) {
    if (!(value >= min() && value <= max())) {
      throw new IllegalArgumentException("Origin outside the range: " + value);
    }
    return new ValueRange(stops, step, value);
  }

  public double min() {
    return stops[0];
  }

  public double max() {
    return stops[stops.length - 1];
  }

  public double origin() {
    return origin;
  }

  public double step() {
    return step;
  }

  /** The position from 0 to 1, clamped to the ends. NaN goes to the minimum. */
  public double position(double value) {
    if (!(value > min())) {
      return 0;
    }
    if (value >= max()) {
      return 1;
    }
    int found = Arrays.binarySearch(stops, value);
    if (found >= 0) {
      return (double) found / (stops.length - 1);
    }
    int left = -found - 2;
    return (left + interval(left).at(value)) / (stops.length - 1);
  }

  /** The value at a position from 0 to 1, clamped but not stepped. NaN goes to the minimum. */
  public double valueAt(double position) {
    if (!(position > 0)) {
      return min();
    }
    if (position >= 1) {
      return max();
    }
    double at = position * (stops.length - 1);
    int left = (int) at;
    return interval(left).along(at - left);
  }

  private Charts.Scale interval(int left) {
    return new Charts.Scale(stops[left], stops[left + 1]);
  }

  // Compute steps only on input, in decimal so, for example, three steps of 0.1 give 0.3.
  double snap(double value) {
    BigDecimal below = grid(value, RoundingMode.FLOOR);
    BigDecimal above = below.add(BigDecimal.valueOf(step)).min(BigDecimal.valueOf(max()));
    BigDecimal middle = below.add(above);
    return BigDecimal.valueOf(value).multiply(BigDecimal.TWO).compareTo(middle) < 0
        ? below.doubleValue()
        : above.doubleValue();
  }

  double move(double value, int steps) {
    // The app may store a float or convert units on the way back. Treat a rounded step as
    // that step, or a key can keep reporting the very same value. Preserve a short last step.
    BigDecimal nearest = grid(value, RoundingMode.HALF_UP);
    double tolerance = Math.min(step / 4, Math.ulp((float) value));
    BigDecimal start = value != max() && Math.abs(nearest.doubleValue() - value) <= tolerance
        ? nearest
        : grid(value, steps > 0 ? RoundingMode.FLOOR : RoundingMode.CEILING);
    double next =
        start.add(BigDecimal.valueOf(step).multiply(BigDecimal.valueOf(steps))).doubleValue();
    return Math.clamp(next, min(), max());
  }

  private BigDecimal grid(double value, RoundingMode rounding) {
    BigDecimal low = BigDecimal.valueOf(min());
    BigDecimal size = BigDecimal.valueOf(step);
    BigDecimal count = BigDecimal.valueOf(value).subtract(low).divide(size, 0, rounding);
    return low.add(count.multiply(size));
  }
}
