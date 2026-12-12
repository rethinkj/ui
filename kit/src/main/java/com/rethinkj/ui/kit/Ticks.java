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

  /** More ticks than a nice step can give, where the doubles of a range run out. */
  private static final int MAX_TICKS = 100;

  Ticks {
    values = List.copyOf(values);
  }

  /**
   * Ticks for values from {@code min} to {@code max}, the range widened to the nearest ticks
   * outside it. Where the two are equal, or too close for doubles to tell ticks between them
   * apart, the range is widened around them; where either is not finite, the range is 0 to 1.
   * Where no decimal step fits the range, such as near the smallest or the largest doubles, the
   * range stays and its ends are the ticks.
   */
  static Ticks nice(double min, double max) {
    if (!Double.isFinite(min) || !Double.isFinite(max)) {
      return nice(0, 1);
    }
    double low = Math.min(min, max);
    double high = Math.max(min, max);
    if (high - low <= Math.ulp(Math.max(Math.abs(low), Math.abs(high))) * 1024) {
      double half = low == 0 ? 1 : Math.abs(low) / 2;
      low = low == 0 ? 0 : Math.max(low - half, -Double.MAX_VALUE);
      high = Math.min(high + half, Double.MAX_VALUE);
    }
    Ticks ticks = fit(low, high, true);
    return ticks != null ? ticks : new Ticks(low, high, List.of(low, high));
  }

  /** One tick at {@code value}, in the middle of a range just around it. */
  static Ticks around(double value) {
    double near = Math.max(1, Math.ulp(value));
    return new Ticks(
        Math.max(value - near, -Double.MAX_VALUE),
        Math.min(value + near, Double.MAX_VALUE),
        List.of(value));
  }

  /**
   * Ticks inside a fixed range from {@code min} to {@code max}, which stays as it is. Where no
   * decimal step fits the range, its ends are the ticks.
   *
   * @throws IllegalArgumentException unless both are finite and {@code min < max}
   */
  static Ticks within(double min, double max) {
    if (!(Double.isFinite(min) && Double.isFinite(max) && min < max)) {
      throw new IllegalArgumentException("range must be finite and min < max: " + min + ", " + max);
    }
    Ticks inside = fit(min, max, false);
    return new Ticks(min, max, inside != null ? inside.values() : List.of(min, max));
  }

  /**
   * The ticks of a nice step from {@code low} to {@code high}: from the nearest ones outside the
   * range, or inside it. Null where doubles cannot hold the step or its ticks apart.
   */
  private static Ticks fit(double low, double high, boolean outward) {
    Step step = Step.of(low, high);
    double size = step.size();
    if (!(size > 0 && Double.isFinite(size))) {
      return null;
    }
    double first = outward ? Math.floor(low / size) : Math.ceil(low / size);
    double last = outward ? Math.ceil(high / size) : Math.floor(high / size);
    // the division rounds, so 0.3 / 0.05 falls just short of 6; the decimal ticks decide
    if (outward) {
      first += step.at(first + 1) <= low ? 1 : 0;
      last -= step.at(last - 1) >= high ? 1 : 0;
    } else {
      first -= step.at(first - 1) >= low ? 1 : 0;
      last += step.at(last + 1) <= high ? 1 : 0;
    }
    if (first + 1 == first || !(last >= first && last - first <= MAX_TICKS)) {
      return null;
    }
    List<Double> values = new ArrayList<>();
    for (int i = 0; i <= last - first; i++) {
      double value = step.at(first + i);
      if (!Double.isFinite(value)) {
        return null;
      }
      values.add(value);
    }
    return new Ticks(values.getFirst(), values.getLast(), values);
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
   * {@code 0.25}, {@code -3.5}; from 10<sup>15</sup> and below 10<sup>-6</sup> with an exponent,
   * as {@code 1E+60}. The default label of a chart's values.
   */
  static String plain(double value) {
    return plain(value, new MathContext(12));
  }

  /** Use full precision for interval boundaries that may be only one double apart. */
  static String plain(double value, MathContext precision) {
    if (!Double.isFinite(value)) {
      return Double.toString(value);
    }
    BigDecimal rounded = BigDecimal.valueOf(value).round(precision).stripTrailingZeros();
    if (rounded.signum() == 0) {
      return "0";
    }
    double size = Math.abs(rounded.doubleValue());
    return size >= 1e15 || size < 1e-6 ? rounded.toString() : rounded.toPlainString();
  }
}
