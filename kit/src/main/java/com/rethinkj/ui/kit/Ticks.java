package com.rethinkj.ui.kit;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;

/**
 * The ticks of a chart's value axis: "nice" values, 1, 2 or 5 times a power of ten apart, and the
 * range the axis spans. Each value is the double nearest to its decimal, so that {@code 0.3} is
 * {@code 0.3}, not {@code 0.30000000000000004}.
 *
 * @param min the value at the axis's start
 * @param max the value at the axis's end, above {@code min}
 * @param values the ticks from {@code min} to {@code max}, in order
 */
record Ticks(double min, double max, List<Double> values) {

  /** How many ticks an axis aims at; nice steps give a few more or fewer. */
  static final int COUNT = 5;

  Ticks {
    values = List.copyOf(values);
  }

  /**
   * Ticks for values from {@code min} to {@code max}, the range widened to the nearest ticks
   * outside it. Where the two are equal, the range is widened around them; where either is not
   * finite, the range is 0 to 1.
   */
  static Ticks nice(double min, double max) {
    // values too small for a decimal step count as zeros
    if (!Double.isFinite(min)
        || !Double.isFinite(max)
        || Math.max(Math.abs(min), Math.abs(max)) < 1e-290) {
      return nice(0, 1);
    }
    double low = Math.min(min, max);
    double high = Math.max(min, max);
    // a range too narrow for doubles to tell its ticks apart counts as a single value
    if (high - low <= Math.max(Math.abs(low), Math.abs(high)) * 1e-12) {
      double half = low == 0 ? 1 : Math.abs(low) / 2;
      low = low == 0 ? 0 : Math.max(low - half, -Double.MAX_VALUE);
      high = Math.min(high + half, Double.MAX_VALUE);
    }
    Step step = Step.of(low, high);
    double first = Math.floor(low / step.size());
    double last = Math.ceil(high / step.size());
    // near the largest doubles, the next tick out may overflow; keep the range then
    if (!Double.isFinite(step.at(first)) || !Double.isFinite(step.at(last))) {
      return within(low, high);
    }
    return ticks(step, first, last);
  }

  /**
   * Ticks inside a fixed range from {@code min} to {@code max}, which stays as it is.
   *
   * @throws IllegalArgumentException unless both are finite and {@code min < max}
   */
  static Ticks within(double min, double max) {
    if (!(Double.isFinite(min) && Double.isFinite(max) && min < max)) {
      throw new IllegalArgumentException("range must be finite and min < max: " + min + ", " + max);
    }
    Step step = Step.of(min, max);
    Ticks inside = ticks(step, Math.ceil(min / step.size()), Math.floor(max / step.size()));
    return new Ticks(min, max, inside.values());
  }

  /** The ticks from {@code first} to {@code last} times the step. */
  private static Ticks ticks(Step step, double first, double last) {
    List<Double> values = new ArrayList<>();
    for (double k = first; k <= last; k++) {
      values.add(step.at(k));
    }
    return new Ticks(step.at(first), step.at(last), values);
  }

  /** A step of {@code nice} times ten to the {@code exponent}. */
  private record Step(int nice, int exponent) {

    static Step of(double min, double max) {
      // divided first, so that a range across all doubles does not overflow
      double raw = max / (COUNT - 1) - min / (COUNT - 1);
      int exponent = (int) Math.floor(Math.log10(raw));
      double fraction = raw / Math.pow(10, exponent);
      int nice = fraction < 1.5 ? 1 : fraction < 3 ? 2 : fraction < 7 ? 5 : 10;
      return nice == 10 ? new Step(1, exponent + 1) : new Step(nice, exponent);
    }

    double size() {
      return at(1);
    }

    /** {@code k} steps, as the double nearest to the decimal. */
    double at(double k) {
      double value =
          exponent < 0 ? k * nice / Math.pow(10, -exponent) : k * nice * Math.pow(10, exponent);
      return value == 0 ? 0 : value; // no -0
    }
  }

  /**
   * A value written plainly, with up to 12 significant digits and no trailing zeros: {@code 1200},
   * {@code 0.25}, {@code -3.5}. The default label of a chart's values.
   */
  static String plain(double value) {
    if (!Double.isFinite(value)) {
      return Double.toString(value);
    }
    BigDecimal rounded = new BigDecimal(value).round(new MathContext(12)).stripTrailingZeros();
    return rounded.signum() == 0 ? "0" : rounded.toPlainString();
  }
}
