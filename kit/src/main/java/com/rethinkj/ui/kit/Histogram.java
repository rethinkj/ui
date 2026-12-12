package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.DoubleFunction;
import java.util.function.LongFunction;

/**
 * A distribution of numbers, such as response times. Each bar spans its interval on a numeric x
 * axis. Its height is the number of observations in that interval, even for bins of unequal width.
 * Each bin includes its lower bound. Only the last includes its upper bound, so the maximum counts
 * exactly once.
 *
 * <p>Pass raw values or a list of adjacent {@link Bin bins}. Hover anywhere in a bin, even one
 * with a count of zero, for its interval and count. The chart takes no focus. It fills its parent
 * unless the view gives it a size. With no observations it shows {@link Texts#noData}.
 *
 * <p>In a tree dump the chart is {@code role=figure} with its {@link El#label label} if set.
 * Each {@code #bin-<index>} has its formatted interval as {@code label} and count as {@code value}.
 *
 * <pre>{@code
 * Histogram.histogram(responseTimes, Histogram.options().bins(10))
 *     .label("Response times")
 *     .h(200)
 * }</pre>
 */
public final class Histogram {

  private Histogram() {}

  /**
   * An interval with a nonnegative count and finite bounds. Equal bounds represent a single
   * repeated value and are valid only when this is the only bin.
   */
  public record Bin(double lower, double upper, long count) {
    public Bin {
      if (!Double.isFinite(lower) || !Double.isFinite(upper) || lower > upper || count < 0) {
        throw new IllegalArgumentException(
            "Expected ordered finite bounds and a nonnegative count");
      }
    }
  }

  /** How to group raw values and write the two axes, tooltips and tree dump. */
  public static final class Options {
    private int bins;
    private DoubleFunction<String> formatX = value -> Ticks.plain(value, MathContext.UNLIMITED);
    private LongFunction<String> format = Long::toString;

    private Options() {}

    /** Sets the number of equal-width bins for raw values. Has no effect on supplied bins. */
    public Options bins(int count) {
      if (count < 1) {
        throw new IllegalArgumentException("The number of bins must be positive");
      }
      bins = count;
      return this;
    }

    /** Writes the x axis and interval bounds, for example in milliseconds. */
    public Options formatX(DoubleFunction<String> format) {
      formatX = Objects.requireNonNull(format, "format");
      return this;
    }

    /** Writes counts on the vertical axis and in tooltips and the tree dump. */
    public Options format(LongFunction<String> format) {
      this.format = Objects.requireNonNull(format, "format");
      return this;
    }
  }

  /** Automatic bin count and plain numbers on both axes. */
  public static Options options() {
    return new Options();
  }

  /** A histogram of raw values with default {@link #options()}. */
  public static El histogram(double... values) {
    return histogram(values, options());
  }

  /**
   * Groups the finite values from minimum to maximum. By default Sturges' rule gives one plus
   * the ceiling of the base-two logarithm of their count. Constant values make one bin. Where
   * doubles cannot distinguish two boundaries, they become one.
   */
  public static El histogram(double[] values, Options options) {
    return histogram(group(values, options.bins), options);
  }

  static List<Bin> group(double[] values, int requested) {
    var stats = Arrays.stream(values).filter(Double::isFinite).summaryStatistics();
    int size = (int) stats.getCount();
    if (size == 0) {
      return List.of();
    }
    double min = stats.getMin();
    double max = stats.getMax();
    if (min == max) {
      return List.of(new Bin(min, max, size));
    }
    int count =
        requested > 0 ? requested : 1 + Integer.SIZE - Integer.numberOfLeadingZeros(size - 1);
    double[] cuts = new double[count - 1];
    int used = boundaries(min, max, cuts);
    int[] counts = new int[used + 1];
    for (double value : values) {
      if (Double.isFinite(value)) {
        // Search only the interior boundaries. An exact match goes to the bin on the right.
        int at = Arrays.binarySearch(cuts, 0, used, value == 0 ? 0 : value);
        counts[at >= 0 ? at + 1 : -at - 1]++;
      }
    }
    List<Bin> bins = new ArrayList<>(counts.length);
    for (int i = 0; i <= used; i++) {
      bins.add(new Bin(i == 0 ? min : cuts[i - 1], i == used ? max : cuts[i], counts[i]));
    }
    return bins;
  }

  /** Interpolate in decimal once per boundary so that 0.3 lies on the third tenth. */
  private static int boundaries(double min, double max, double[] cuts) {
    BigDecimal count = BigDecimal.valueOf(cuts.length + 1L);
    BigDecimal start = BigDecimal.valueOf(min).multiply(count);
    BigDecimal span = BigDecimal.valueOf(max).subtract(BigDecimal.valueOf(min));
    int used = 0;
    for (int i = 1; i <= cuts.length; i++) {
      BigDecimal point = start.add(span.multiply(BigDecimal.valueOf(i)));
      double cut = point.divide(count, MathContext.DECIMAL128).doubleValue();
      if (cut > (used == 0 ? min : cuts[used - 1]) && cut < max) {
        cuts[used++] = cut;
      }
    }
    return used;
  }

  /** A histogram of precomputed bins with default {@link #options()}. */
  public static El histogram(List<Bin> bins) {
    return histogram(bins, options());
  }

  /**
   * Draws the bins in order, without regrouping them.
   *
   * @throws IllegalArgumentException if the bins have gaps, overlap or have zero width among
   *     other bins
   */
  public static El histogram(List<Bin> bins, Options options) {
    Objects.requireNonNull(options, "options");
    long peak = peak(bins);
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    El chart =
        col().role("figure").wFull().hFull().minSize(0, 0).gap(theme.space().s());
    if (peak == 0) {
      return chart.child(el().grow(1).center().child(Charts.label(theme, texts.noData())));
    }
    double min = bins.getFirst().lower;
    double max = bins.getLast().upper;
    boolean constant = min == max;
    Ticks xs = constant ? new Ticks(0, 1, List.of(0.5)) : Ticks.within(min, max);
    Charts.Scale x = new Charts.Scale(xs.min(), xs.max());
    // A small peak can put fractional ticks on the count axis.
    List<Double> ticks = Ticks.within(0, peak).values();
    Ticks ys = new Ticks(0, peak, ticks.stream().filter(v -> v == Math.rint(v)).toList());
    Charts.Scale y = new Charts.Scale(0, peak);

    El plot = el().key("plot").grow(1).basis(0).minSize(0, 0);
    for (double tick : ys.values()) {
      plot.child(Charts.line(theme, y.at(tick), false, theme.border().divider()));
    }
    int index = 0;
    for (Bin bin : bins) {
      String lower = options.formatX.apply(bin.lower);
      String label = constant
          ? lower
          : texts.histogramBin(lower, options.formatX.apply(bin.upper), index == bins.size() - 1);
      El column = column(theme, label, options.format.apply(bin.count), y.at(bin.count));
      column.style().left = Len.percent(constant ? 0.25f : (float) x.at(bin.lower));
      column.style().right = Len.percent(constant ? 0.25f : (float) (1 - x.at(bin.upper)));
      plot.child(column.key("bin-" + index));
      index++;
    }
    plot.child(Charts.line(theme, 0, false, theme.border().strong()).key("zero"));
    Charts.Axis counts =
        Charts.Axis.of(theme, "values", ys, y, v -> options.format.apply((long) v), true);
    Charts.Axis values = Charts.Axis.of(
        theme,
        "x-values",
        xs,
        x,
        constant ? ignored -> options.formatX.apply(min) : options.formatX,
        false);
    return Charts.axes(theme, chart, plot, counts, values, 0);
  }

  /** Check adjacency as we find the highest count. */
  private static long peak(List<Bin> bins) {
    long peak = 0;
    Bin previous = null;
    for (Bin bin : bins) {
      if (previous != null && previous.upper != bin.lower) {
        throw new IllegalArgumentException("Expected adjacent bins in ascending order");
      }
      if (bins.size() > 1 && bin.lower == bin.upper) {
        throw new IllegalArgumentException("Only a single bin can have zero width");
      }
      peak = Math.max(peak, bin.count);
      previous = bin;
    }
    return peak;
  }

  /** The full interval takes the hover, even when it contains no observations. */
  private static El column(Theme theme, String label, String count, double height) {
    El column = col()
        .label(label)
        .value(count)
        .justify(Style.Content.FLEX_END)
        .whenHovered(e -> e.fill(theme.surface().hover()));
    column.style().position = Style.Position.ABSOLUTE;
    column.style().top = Len.ZERO;
    column.style().bottom = Len.ZERO;
    if (height > 0) {
      El bar = el().fill(theme.chart().color(0))
          .minSize(0, theme.size().stroke())
          .border(0, 0, 0, theme.size().stroke(), theme.border().divider())
          .motion(theme.motion().move());
      bar.style().height = Len.percent((float) height);
      column.child(bar);
    }
    return Tooltip.tooltip(column, label, Tooltip.options().description(count));
  }
}
