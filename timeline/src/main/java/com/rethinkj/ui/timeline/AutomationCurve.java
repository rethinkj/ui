package com.rethinkj.ui.timeline;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * An immutable sequence of automation points, ordered by strictly increasing time.
 * Values are fractions from 0 to 1. Map them to a parameter with, for example,
 * {@link com.rethinkj.ui.kit.ValueRange#valueAt}.
 */
public record AutomationCurve(List<Point> points) {
  /** How a point connects to the next one. */
  public enum Shape {
    /** A straight line between the two values. */
    LINEAR,
    /** Keep this value up to the next point's time. */
    HOLD
  }

  /** A time, a normalized value and the shape to its right. */
  public record Point(double time, double value, Shape shape) {
    public Point {
      if (!(time >= 0 && Double.isFinite(time) && value >= 0 && value <= 1)) {
        throw new IllegalArgumentException(
            "Expected a finite nonnegative time and a value in [0, 1]");
      }
      Objects.requireNonNull(shape, "shape");
    }

    /** A point with a straight line to the next one. */
    public Point(double time, double value) {
      this(time, value, Shape.LINEAR);
    }
  }

  public AutomationCurve {
    points = List.copyOf(points);
    for (int i = 1; i < points.size(); i++) {
      if (points.get(i - 1).time() >= points.get(i).time()) {
        throw new IllegalArgumentException("Expected strictly increasing point times");
      }
    }
  }

  /**
   * Interpolates at this time. The end values extend outside the points. An empty curve gives 0.
   */
  public double valueAt(double time) {
    if (!Double.isFinite(time)) {
      throw new IllegalArgumentException("Expected a finite time");
    }
    if (points.isEmpty()) {
      return 0;
    }
    int right = lowerBound(time);
    if (right == points.size()) {
      return points.getLast().value();
    }
    Point next = points.get(right);
    if (right == 0 || time == next.time()) {
      return next.value();
    }
    Point previous = points.get(right - 1);
    if (previous.shape() == Shape.HOLD) {
      return previous.value();
    }
    double position = (time - previous.time()) / (next.time() - previous.time());
    return Math.fma(position, next.value() - previous.value(), previous.value());
  }

  /** The first point on or after time, or the end. */
  int lowerBound(double time) {
    int left = 0;
    int right = points.size();
    while (left < right) {
      int middle = (left + right) >>> 1;
      if (points.get(middle).time() < time) {
        left = middle + 1;
      } else {
        right = middle;
      }
    }
    return left;
  }

  AutomationCurve replace(int index, Point point) {
    var copy = new ArrayList<>(points);
    if (point == null) {
      copy.remove(index);
    } else {
      copy.set(index, point);
    }
    return new AutomationCurve(copy);
  }

  AutomationCurve insert(int index, Point point) {
    var copy = new ArrayList<>(points);
    copy.add(index, point);
    return new AutomationCurve(copy);
  }
}
