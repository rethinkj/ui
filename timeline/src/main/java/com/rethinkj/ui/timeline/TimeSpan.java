package com.rethinkj.ui.timeline;

import java.util.Objects;

/**
 * An interval on a time axis, from a nonnegative start up to, but excluding, the end. Use the
 * same units throughout a view, for example seconds, frames or beats.
 */
public record TimeSpan(double start, double end) {
  public TimeSpan {
    if (!(start >= 0 && start < end && Double.isFinite(end))) {
      throw new IllegalArgumentException("Expected 0 <= start < end and finite times");
    }
  }

  public double length() {
    return end - start;
  }

  /** Whether any part of the interval lies inside the other. Touching ends do not overlap. */
  public boolean overlaps(TimeSpan other) {
    Objects.requireNonNull(other, "other");
    return start < other.end && other.start < end;
  }

  /** The position of a time along this span, 0 at the start, 1 at the end. May lie outside it. */
  public double position(double time) {
    return (time - start) / length();
  }

  /** The time at a fraction of this span, clamped to its ends. */
  public double time(double fraction) {
    if (Double.isNaN(fraction)) {
      throw new IllegalArgumentException("Expected a time fraction");
    }
    if (fraction <= 0) {
      return start;
    }
    return fraction >= 1 ? end : Math.fma(fraction, length(), start);
  }
}
