package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Band;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.DoubleFunction;

/**
 * A chart of values over time or along any other number, such as connections or queries per
 * second over the last minute: one line per {@link Series}, with a value axis down the left and an
 * x axis along the bottom, and {@link #sparkline} for a small line without either, beside a figure
 * or in a row of a table. Neither takes focus.
 *
 * <p>Each series' {@link Samples} are points of {@code x} and {@code y} as {@code double}: plain
 * numbers, or a time as epoch milliseconds, which {@link Options#formatX} writes as the app likes.
 * The app keeps the samples in its state and {@link Samples#add adds} to them as values arrive; a
 * full buffer drops its oldest point. A {@code y} that is not finite leaves a gap in the line, a
 * point between two gaps shows as a dot. By default, series {@code i} takes {@link Theme.Chart#color(int)
 * color i} of {@link Theme#chart}, as a line {@link Theme.Sizes#indicator} wide, and with {@link
 * Options#area} the region between it and the zero line, or the edge of the plot nearer to zero,
 * filled in that color at {@link Theme.Chart#area}.
 *
 * <p>The axes, gridlines and legend match {@link BarChart}'s: the value axis has ticks 1, 2 or 5
 * times a power of ten apart, from a range around the values or from {@link Options#range}, the x
 * axis spans {@link Options#window} or the samples' first to last {@code x} with ticks inside
 * it, gridlines are hairlines in
 * {@link Theme.Borders#divider}, the zero line, where the range holds zero, in {@link
 * Theme.Borders#strong}. The legend shows when there is more than one series. With no value to
 * draw, the chart shows {@link Texts#noData}.
 *
 * <p>The lines lie in a {@link El#segmentSpace segment space}, so the chart needs no size of its
 * own: it fills its parent ({@code .wFull().hFull()}) unless the view gives it a size; give it a
 * height where its parent has none, such as {@code .h(240)}. Where a series has more than 2,000
 * points, the x range is cut into {@value #SECTIONS} sections, and of each section's points the
 * line keeps the first, the lowest, the highest and the last, so a spike as narrow as one sample
 * still shows.
 *
 * <p>With {@link Options#crosshair} and a {@link State} the app keeps, the pointer over the plot
 * shows a hairline at the nearest sample's {@code x}, a dot on each line with a sample there, and
 * a panel with that {@code x} and those series' values, on the side of the hairline with room.
 * A shared {@link Crosshair} reads the lines at a common x instead of snapping to samples.
 *
 * <p>In a tree dump the chart is {@code role=figure} with its {@link El#label label} (if set), and
 * each series a keyed child, {@code #series-<index>}, with its name as {@code label} and its last
 * finite value, formatted, as {@code value}; the points have no nodes.
 *
 * <pre>{@code
 * class Monitor {
 *   final LineChart.Samples queries = new LineChart.Samples(60);
 *   final LineChart.State chart = new LineChart.State();
 * }
 *
 * monitor.queries.add(System.currentTimeMillis(), perSecond); // once a second
 *
 * LineChart.lineChart(
 *         List.of(new LineChart.Series("Queries", monitor.queries)),
 *         LineChart.options().area().formatX(Monitor::time).crosshair(monitor.chart))
 *     .label("Queries per second")
 *     .h(200)
 * }</pre>
 */
public final class LineChart {

  /** How many sections the x range is cut into where a series has too many points to draw. */
  static final int SECTIONS = 1000;

  /** The size of the segment space; lines are placed in it, with x and y from 0 to it. */
  private static final float SPACE = 1000;

  private LineChart() {}

  /**
   * Points of {@code x} and {@code y} in the order of {@code x}, in a ring buffer: {@link #add}
   * takes constant time, and once the buffer holds {@link #capacity} points, each new one drops the
   * oldest. The app keeps it in its state and adds to it as values arrive; it is not safe for use
   * from several threads.
   */
  public static final class Samples {
    private final double[] xs;
    private final double[] ys;
    private int start;
    private int size;

    /**
     * An empty buffer for up to {@code capacity} points.
     *
     * @throws IllegalArgumentException unless {@code capacity} is more than 0
     */
    public Samples(int capacity) {
      if (capacity <= 0) {
        throw new IllegalArgumentException("capacity must be more than 0: " + capacity);
      }
      xs = new double[capacity];
      ys = new double[capacity];
    }

    /**
     * A full buffer of fixed points, point {@code i} at {@code x[i]}, {@code y[i]}.
     *
     * @throws IllegalArgumentException where the arrays differ in length, or an {@code x} is not
     *     finite or is less than the one before
     */
    public static Samples of(double[] x, double[] y) {
      if (x.length != y.length) {
        throw new IllegalArgumentException(
            "as many x as y needed: " + x.length + " and " + y.length);
      }
      Samples samples = new Samples(Math.max(1, x.length));
      for (int i = 0; i < x.length; i++) {
        samples.add(x[i], y[i]);
      }
      return samples;
    }

    /**
     * Adds a point after the last, dropping the oldest point where the buffer is full.
     *
     * @param x finite and at least the last point's {@code x}; equal to it, the line steps straight
     *     up or down
     * @param y the value; not finite, such as {@link Double#NaN}, for a gap
     * @throws IllegalArgumentException where {@code x} is not finite or less than the last point's,
     *     as from a clock set back; the buffer stays as it was
     */
    public void add(double x, double y) {
      if (!Double.isFinite(x)) {
        throw new IllegalArgumentException("x must be finite: " + x);
      }
      if (size > 0 && x < x(size - 1)) {
        throw new IllegalArgumentException(
            "x must not be less than the last point's: " + x + " after " + x(size - 1));
      }
      int at = (int) (((long) start + size) % xs.length);
      xs[at] = x;
      ys[at] = y;
      if (size < xs.length) {
        size++;
      } else {
        start = (start + 1) % xs.length;
      }
    }

    /** The number of points, from 0 to {@link #capacity}. */
    public int size() {
      return size;
    }

    /** The most points the buffer holds. */
    public int capacity() {
      return xs.length;
    }

    /** The {@code x} of point {@code index}, 0 the oldest. */
    public double x(int index) {
      return xs[at(index)];
    }

    /** The {@code y} of point {@code index}, 0 the oldest. */
    public double y(int index) {
      return ys[at(index)];
    }

    private int at(int index) {
      Objects.checkIndex(index, size);
      return (int) (((long) start + index) % xs.length);
    }

    /** The index of the point whose {@code x} is nearest {@code x}, the earlier on a tie. */
    int nearest(double x) {
      int low = Math.min(size - 1, bound(x, false));
      return low > 0 && x - x(low - 1) <= x(low) - x ? low - 1 : low;
    }

    /** First sample at or after x, or strictly after it for the upper bound. */
    private int bound(double x, boolean upper) {
      int low = 0;
      int high = size;
      while (low < high) {
        int mid = (low + high) >>> 1;
        if (x(mid) < x || upper && x(mid) == x) {
          low = mid + 1;
        } else {
          high = mid;
        }
      }
      return low;
    }

    /** At a duplicate x take the last finite value. Never interpolate across a gap. */
    double valueAt(double at, boolean interpolate, boolean steps) {
      int right = bound(at, true);
      int left = right - 1;
      if (left >= 0 && x(left) == at) {
        while (left > 0 && !Double.isFinite(y(left)) && x(left - 1) == at) {
          left--;
        }
        return y(left);
      }
      if (!interpolate
          || left < 0
          || right == size
          || !Double.isFinite(y(left))
          || !Double.isFinite(y(right))) {
        return Double.NaN;
      }
      if (steps) {
        return y(left);
      }
      double fraction = new Charts.Scale(x(left), x(right)).at(at);
      return (1 - fraction) * y(left) + fraction * y(right);
    }

    /** Clip crossing segments to the window, keeping gaps and vertical steps at its edges. */
    Samples window(Ticks window, boolean steps) {
      int from = bound(window.min(), false);
      int to = bound(window.max(), true);
      if (from == 0 && to == size) {
        return this;
      }
      Samples visible = new Samples(to - from + 2);
      if (from > 0 && from < size && x(from) > window.min()) {
        double value = valueAt(window.min(), true, steps);
        if (Double.isFinite(value)) {
          visible.add(window.min(), value);
        }
      }
      for (int i = from; i < to; i++) {
        visible.add(x(i), y(i));
      }
      if (to > 0 && to < size && x(to - 1) < window.max()) {
        double value = valueAt(window.max(), true, steps);
        if (Double.isFinite(value)) {
          visible.add(window.max(), value);
        }
      }
      return visible;
    }

    /** The last finite {@code y}, NaN without one. */
    double last() {
      for (int i = size - 1; i >= 0; i--) {
        if (Double.isFinite(y(i))) {
          return y(i);
        }
      }
      return Double.NaN;
    }
  }

  /** A series in its palette color or in an explicit color. */
  public sealed interface Trace permits Series, Colored {
    /** Name in the legend and crosshair. */
    String name();

    /** Points read anew on each build. */
    Samples samples();

    /** Explicit ARGB color, or null for the chart palette. */
    default Integer color() {
      return null;
    }

    /** This series in a particular color, including its area, legend and crosshair. */
    default Trace color(int argb) {
      return new Colored(name(), samples(), argb);
    }
  }

  private static int ink(Theme theme, Trace trace, int index) {
    return trace.color() == null ? theme.chart().color(index) : trace.color();
  }

  private record Colored(String name, Samples samples, Integer color) implements Trace {}

  /**
   * One line of a {@link LineChart}. Use {@link #color(int)} to override the palette.
   *
   * @param name the series' name, in the legend, the crosshair's panel and its tree node; may be
   *     empty
   * @param samples its points, read anew on each build
   */
  public record Series(String name, Samples samples) implements Trace {
    public Series {
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(samples, "samples");
    }
  }

  /** An x coordinate shared by charts, regardless of their widths, windows and sampling rates. */
  public static final class Crosshair {
    private double x = Double.NaN;

    /** The shared x coordinate, or NaN while hidden. */
    public double x() {
      return x;
    }

    /** Shows the crosshair at this x coordinate, or hides it for NaN. */
    public void at(double x) {
      this.x = x;
    }
  }

  /** Pointer and plot width for one chart. Keep a separate state for each chart. */
  public static final class State {
    private final Crosshair shared;
    private float pointer = Float.NaN;
    private float width;

    /** A local crosshair that snaps to samples. */
    public State() {
      shared = null;
    }

    /** A crosshair that follows a shared x, reading each line between its samples. */
    public State(Crosshair shared) {
      this.shared = Objects.requireNonNull(shared, "shared");
    }

    private void point(float pointer, float width, Charts.Scale x) {
      this.pointer = pointer;
      if (shared != null) {
        shared.at(width > 0 ? x.along(Math.clamp(pointer / width, 0.0, 1.0)) : Double.NaN);
      }
    }

    private void size(float width, float height) {
      this.width = width;
    }
  }

  private record Guide(double at, String label, int color, boolean event) {
    Guide {
      Objects.requireNonNull(label, "label");
      if (!Double.isFinite(at)) {
        throw new IllegalArgumentException("guide position must be finite");
      }
    }
  }

  /** How a {@link LineChart} writes its values and what it draws besides its lines. */
  public static final class Options {
    private DoubleFunction<String> format = Ticks::plain;
    private DoubleFunction<String> formatX = LineChart::whole;
    private Ticks range;
    private boolean area;
    private boolean gradient;
    private boolean steps;
    private float width;
    private Ticks window;
    private final List<Guide> guides = new ArrayList<>();
    private State state;

    private Options() {}

    /**
     * Writes the values, on the value axis, in the crosshair's panel and in the tree dump, such as
     * {@code v -> v + " ms"}; plain numbers by default, such as {@code 1200} and {@code 0.25}.
     */
    public Options format(DoubleFunction<String> format) {
      this.format = Objects.requireNonNull(format, "format");
      return this;
    }

    /**
     * Writes the {@code x} of the samples, on the x axis and in the crosshair's panel, such as a
     * time of day from epoch milliseconds; plain numbers by default, whole ones with all their
     * digits, such as epoch milliseconds.
     */
    public Options formatX(DoubleFunction<String> format) {
      this.formatX = Objects.requireNonNull(format, "format");
      return this;
    }

    /**
     * Fixes the value axis to run from {@code min} to {@code max}, in place of a range around the
     * values. A point beyond it is drawn at its edge.
     *
     * @throws IllegalArgumentException unless both are finite and {@code min < max}
     */
    public Options range(double min, double max) {
      this.range = Ticks.within(min, max);
      return this;
    }

    /** Fills the region between each line and the zero line, or the plot's edge nearer to zero. */
    public Options area() {
      this.area = true;
      return this;
    }

    /** Fills from each line to the baseline, fading to transparent there. */
    public Options gradientArea() {
      area = gradient = true;
      return this;
    }

    /** Holds each value up to the next sample, with a vertical step there. */
    public Options steps() {
      steps = true;
      return this;
    }

    /** A positive line width in logical pixels. */
    public Options lineWidth(float pixels) {
      if (!(pixels > 0 && Float.isFinite(pixels))) {
        throw new IllegalArgumentException("line width must be positive and finite");
      }
      width = pixels;
      return this;
    }

    /** Sets the visible x interval, inclusive. For a rolling window, move both ends each build. */
    public Options window(double from, double to) {
      window = Ticks.within(from, to);
      return this;
    }

    /** Draws a labeled horizontal reference line within the value range. */
    public Options reference(double value, String label, int color) {
      guides.add(new Guide(value, label, color, false));
      return this;
    }

    /** Marks an event within the visible x range. Hover over the marker for its label. */
    public Options event(double x, String label, int color) {
      guides.add(new Guide(x, label, color, true));
      return this;
    }

    /** Shows a crosshair where the pointer is over the plot, kept in {@code state}. */
    public Options crosshair(State state) {
      this.state = Objects.requireNonNull(state, "state");
      return this;
    }
  }

  /** Default options: plain numbers, a range around the values, no area, no crosshair. */
  public static Options options() {
    return new Options();
  }

  /** A line chart with default {@link #options()}. */
  public static El lineChart(List<? extends Trace> series) {
    return lineChart(series, options());
  }

  /**
   * A line chart.
   *
   * @param series the series, each drawn as a line; may be empty
   * @param options formats, range, area and crosshair
   */
  public static El lineChart(List<? extends Trace> series, Options options) {
    Objects.requireNonNull(series, "series");
    Objects.requireNonNull(options, "options");
    for (Trace s : series) {
      Objects.requireNonNull(s, "series");
    }
    List<? extends Trace> visible = options.window == null
        ? series
        : series.stream()
            .map(s ->
                new Colored(s.name(), s.samples().window(options.window, options.steps), s.color()))
            .toList();
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();

    El chart =
        col().role("figure").wFull().hFull().minSize(0, 0).gap(theme.space().s());
    Extent extent = Extent.of(visible.stream().map(Trace::samples).toList());
    if (Double.isNaN(extent.low)) {
      return chart.child(el().grow(1).center().child(Charts.label(theme, texts.noData())));
    }
    if (series.size() > 1) {
      chart.child(Charts.legend(
          theme,
          series.stream().map(Trace::name).toList(),
          index -> ink(theme, series.get(index), index)));
    }

    Ticks ys = options.range != null ? options.range : Ticks.nice(extent.low, extent.high);
    Ticks xs = options.window != null
        ? options.window
        : extent.first < extent.last
            ? Ticks.within(extent.first, extent.last)
            : around(extent.first);
    Charts.Scale y = new Charts.Scale(ys.min(), ys.max());
    Charts.Scale x = new Charts.Scale(xs.min(), xs.max());
    double zero = y.at(Math.clamp(0, ys.min(), ys.max()));

    El plot = el().key("plot").grow(1).basis(0).minSize(0, 0).segmentSpace(SPACE, SPACE);
    for (int i = 0; i < ys.values().size(); i++) {
      plot.child(
          Charts.line(theme, y.at(ys.values().get(i)), false, theme.border().divider())
              .key("grid-" + i));
    }
    if (ys.min() <= 0 && 0 <= ys.max()) {
      plot.child(Charts.line(theme, zero, false, theme.border().strong()).key("zero"));
    }
    List<Band> bands = new ArrayList<>();
    for (int i = 0; i < series.size(); i++) {
      Trace s = visible.get(i);
      int color = ink(theme, s, i);
      Line line = Line.of(s.samples(), x, y);
      if (options.area) {
        line.area(
            bands,
            (float) (SPACE * (1 - zero)),
            Colors.alpha(color, theme.chart().area()),
            options.steps);
      }
      El mark = cover(el().key("series-" + i).label(s.name()))
          .segmentSpace(SPACE, SPACE)
          .segments(line.segments(
              options.width > 0 ? options.width : theme.size().indicator(), color, options.steps));
      double last = s.samples().last();
      if (!Double.isNaN(last)) {
        mark.value(options.format.apply(last));
      }
      plot.child(mark);
    }
    plot.bands(bands).fadeBands(options.gradient);
    for (int i = 0; i < options.guides.size(); i++) {
      Guide guide = options.guides.get(i);
      Charts.Scale scale = guide.event ? x : y;
      if (guide.at < scale.min() || guide.at > scale.max()) {
        continue;
      }
      double at = scale.at(guide.at);
      El mark = Charts.line(theme, at, guide.event, guide.color)
          .key((guide.event ? "event-" : "reference-") + i)
          .label(guide.label);
      float side = theme.space().m();
      El dot = el().size(side, side).radius(side / 2).fill(guide.color);
      float offset = (theme.size().stroke() - side) / 2;
      mark.child(guide.event ? dot.absolute(offset, 0) : dot.absolute(0, offset));
      plot.child(Tooltip.tooltip(mark, guide.label));
    }
    if (options.state != null) {
      State state = options.state;
      plot.onPointerMove((px, py) -> state.point(px, plot.width(), x)).onResize(state::size);
      crosshair(theme, plot, visible, options, x, y);
    }

    Charts.Axis values = Charts.Axis.of(theme, "values", ys, y, options.format, true);
    Charts.Axis times = Charts.Axis.of(theme, "x-values", xs, x, options.formatX, false);
    float gap = theme.space().m();
    // the first x label, centered on the plot's left edge, reaches over the value axis
    float left = Math.max(values.width(), times.first() / 2 - gap);
    values.el().w(left);
    El body = row().grow(1).basis(0).minSize(0, 0).gap(gap).child(values.el()).child(plot);
    body.style().paddingTop = Len.px(values.height() / 2);
    El below = row()
        .shrink(0)
        .child(el().w(left + gap).shrink(0))
        .child(times.el().grow(1).basis(0).minSize(0, 0));
    below.style().marginTop = Len.px(theme.space().xs());
    chart.style().paddingRight = Len.px(times.last() / 2);
    return chart.child(body).child(below);
  }

  /** The scale, color and fill of a small line. */
  public static final class SparkOptions {
    private Charts.Scale range;
    private Integer color;
    private boolean area = true;

    private SparkOptions() {}

    /** Fixes the vertical range. Values outside it are drawn at its edges. */
    public SparkOptions range(double min, double max) {
      if (!(Double.isFinite(min) && Double.isFinite(max) && min < max)) {
        throw new IllegalArgumentException("range must be finite and min < max");
      }
      range = new Charts.Scale(min, max);
      return this;
    }

    /** Sets the ARGB line and area color. */
    public SparkOptions color(int argb) {
      color = argb;
      return this;
    }

    /** Whether to fill the area below the line, on by default. */
    public SparkOptions area(boolean fill) {
      area = fill;
      return this;
    }
  }

  /** A sparkline's defaults: automatic range, chart color zero, filled. */
  public static SparkOptions sparkOptions() {
    return new SparkOptions();
  }

  /**
   * A small line of {@code samples} without axes: in {@link Theme.Chart#color(int) chart color 0},
   * over its area. As wide as its parent and {@link Theme.Sizes#controlSmall} high unless the view
   * gives it a size, to sit beside a figure or in a row of a table. The range is the values' own,
   * lowest to highest. In a tree dump it is {@code role=img} with its {@link El#label label} (if
   * set) and its last finite value, written plainly, as {@code value}.
   */
  public static El sparkline(Samples samples) {
    return sparkline(samples, sparkOptions());
  }

  /** A sparkline with its own scale, color and fill. */
  public static El sparkline(Samples samples, SparkOptions options) {
    Objects.requireNonNull(options, "options");
    Objects.requireNonNull(samples, "samples");
    Theme theme = Theme.CURRENT.get();
    El line = col().role("img").wFull().h(theme.size().controlSmall()).minSize(0, 0);
    Extent extent = Extent.of(List.of(samples));
    if (Double.isNaN(extent.low)) {
      return line;
    }
    line.value(Ticks.plain(samples.last()));
    Charts.Scale x = span(extent.first, extent.last);
    Charts.Scale y = options.range != null ? options.range : span(extent.low, extent.high);
    int color = options.color == null ? theme.chart().color(0) : options.color;
    Line points = Line.of(samples, x, y);
    List<Band> bands = new ArrayList<>();
    if (options.area) {
      points.area(bands, SPACE, Colors.alpha(color, theme.chart().area()), false);
    }
    float width = theme.size().indicator();
    // inset by half the line, so the highest and lowest points stay inside the box
    return line.padding(width / 2, width / 2)
        .child(el().grow(1)
            .segmentSpace(SPACE, SPACE)
            .bands(bands)
            .segments(points.segments(width, color, false)));
  }

  /** The crosshair at the sample nearest the pointer, while the pointer is over the plot. */
  private static void crosshair(
      Theme theme,
      El plot,
      List<? extends Trace> series,
      Options options,
      Charts.Scale x,
      Charts.Scale y) {
    State state = options.state;
    if (state.width <= 0) {
      return;
    }
    boolean synced = state.shared != null;
    double at = synced ? state.shared.x() : Double.NaN;
    if (!synced && !Float.isNaN(state.pointer)) {
      double target = x.along(Math.clamp(state.pointer / state.width, 0.0, 1.0));
      for (Trace s : series) {
        if (s.samples().size() > 0) {
          double near = s.samples().x(s.samples().nearest(target));
          if (Double.isNaN(at) || Math.abs(near - target) < Math.abs(at - target)) {
            at = near;
          }
        }
      }
    }
    if (!(at >= x.min() && at <= x.max())) {
      return;
    }
    float across = (float) x.at(at);
    plot.child(Charts.line(theme, across, true, theme.border().strong()).key("crosshair"));

    Theme.TextStyle small = theme.type().small();
    El rows = col().gap(theme.space().xs());
    float dot = theme.space().m();
    float names = 0;
    float values = 0;
    for (int i = 0; i < series.size(); i++) {
      Samples samples = series.get(i).samples();
      double value = samples.valueAt(at, synced, options.steps);
      if (!Double.isFinite(value)) {
        continue;
      }
      El mark = el().key("crosshair-" + i)
          .size(dot, dot)
          .radius(dot / 2)
          .fill(ink(theme, series.get(i), i))
          .border(theme.size().stroke(), theme.surface().panel());
      Style place = mark.style();
      place.position = Style.Position.ABSOLUTE;
      place.left = Len.percent(across);
      place.top = Len.percent((float) (1 - y.at(value)));
      place.marginLeft = Len.px(-dot / 2);
      place.marginTop = Len.px(-dot / 2);
      plot.child(mark);
      El name = Charts.label(theme, series.get(i).name()).grow(1);
      El written = El.text(options.format.apply(value))
          .font(small.font().get())
          .fontSize(small.size())
          .fontFeatures("+tnum")
          .color(theme.text().primary());
      names = Math.max(names, TextSizing.natural(name));
      values = Math.max(values, TextSizing.natural(written));
      rows.child(row()
          .align(Style.Align.CENTER)
          .gap(theme.space().s())
          .child(Charts.swatch(theme, ink(theme, series.get(i), i)))
          .child(name)
          .child(written));
    }
    String label = options.formatX.apply(at);
    El title = El.text(label)
        .font(small.font().get())
        .fontSize(small.size())
        .fontFeatures("+tnum")
        .color(theme.text().primary());
    float content = TextSizing.natural(title);
    if (!rows.children().isEmpty()) {
      content = Math.max(content, dot + names + values + 2 * theme.space().s());
    }
    float width = content + 2 * (theme.space().m() + theme.size().stroke());
    El panel = col()
        .key("crosshair-panel")
        .role("tooltip")
        .label(label)
        .inert()
        .gap(theme.space().s())
        .padding(theme.space().s(), theme.space().m())
        .radius(theme.radius().medium())
        .fill(theme.surface().popup())
        .border(theme.size().stroke(), theme.border().control())
        .shadow(theme.elevation().card())
        .child(title)
        .child(rows);
    if (width > state.width) {
      panel.w(state.width).clip();
      title.ellipsis().minSize(0, 0);
    }
    Style place = panel.style();
    place.position = Style.Position.ABSOLUTE;
    place.top = Len.px(theme.space().s());
    place.left =
        Len.px(beside(across * state.width, width, state.width, theme.space().s()));
    plot.child(panel);
  }

  /**
   * Where a panel {@code width} wide begins beside a hairline at {@code at} in a plot {@code
   * plot} wide: {@code gap} away on the side with more room, else as far inside the plot as it
   * fits.
   */
  static float beside(float at, float width, float plot, float gap) {
    float right = at + gap;
    float left = at - gap - width;
    if (at <= plot / 2 ? right + width <= plot : left >= 0) {
      return at <= plot / 2 ? right : left;
    }
    return Math.max(0, plot - width);
  }

  /** The range from {@code min} to {@code max}, or around {@code min} where they are equal. */
  private static Charts.Scale span(double min, double max) {
    Ticks ticks = min < max ? null : around(min);
    return ticks == null ? new Charts.Scale(min, max) : new Charts.Scale(ticks.min(), ticks.max());
  }

  /** One tick at {@code value}, in the middle of a range just around it. */
  private static Ticks around(double value) {
    double near = Math.max(1, Math.ulp(value));
    return new Ticks(
        Math.max(value - near, -Double.MAX_VALUE),
        Math.min(value + near, Double.MAX_VALUE),
        List.of(value));
  }

  /** A whole number with all its digits, such as epoch milliseconds; others {@link Ticks#plain}. */
  private static String whole(double value) {
    return value == Math.rint(value) && Math.abs(value) < 1e15
        ? Long.toString((long) value)
        : Ticks.plain(value);
  }

  /** {@code el} placed over the whole plot. */
  private static El cover(El el) {
    Style place = el.style();
    place.position = Style.Position.ABSOLUTE;
    place.left = Len.ZERO;
    place.top = Len.ZERO;
    place.right = Len.ZERO;
    place.bottom = Len.ZERO;
    return el;
  }

  /**
   * The range of the samples: {@code x} from {@code first} to {@code last}, finite {@code y} from
   * {@code low} to {@code high}; {@code low} is NaN without a finite {@code y}.
   */
  private record Extent(double first, double last, double low, double high) {

    static Extent of(List<Samples> all) {
      double first = Double.POSITIVE_INFINITY;
      double last = Double.NEGATIVE_INFINITY;
      double low = Double.POSITIVE_INFINITY;
      double high = Double.NEGATIVE_INFINITY;
      for (Samples samples : all) {
        if (samples.size() == 0) {
          continue;
        }
        first = Math.min(first, samples.x(0));
        last = Math.max(last, samples.x(samples.size() - 1));
        for (int i = 0; i < samples.size(); i++) {
          double y = samples.y(i);
          if (Double.isFinite(y)) {
            low = Math.min(low, y);
            high = Math.max(high, y);
          }
        }
      }
      return low <= high ? new Extent(first, last, low, high) : new Extent(0, 0, Double.NaN, 0);
    }
  }

  /**
   * A series' points to draw, in the segment space: {@code y} NaN for a gap. With more than twice
   * {@link #SECTIONS} points, of each section's run of points between gaps only the first, the
   * lowest, the highest and the last, in their order.
   */
  static final class Line {
    private final float[] xs;
    private final float[] ys;
    private final int size;

    private Line(float[] xs, float[] ys, int size) {
      this.xs = xs;
      this.ys = ys;
      this.size = size;
    }

    /** The number of points, gaps included. */
    int size() {
      return size;
    }

    /** The points' {@code y}, NaN for a gap; the first {@link #size} count. */
    float[] ys() {
      return ys;
    }

    static Line of(Samples samples, Charts.Scale x, Charts.Scale y) {
      int n = samples.size();
      boolean thin = n > 2 * SECTIONS;
      // a run keeps at most as many points as it has, a gap one
      float[] xs = new float[n];
      float[] ys = new float[n];
      int size = 0;
      int from = 0; // the run of finite points in one section: from, lowest, highest, to
      int low = 0;
      int high = 0;
      int section = -1;
      boolean gap = true;
      for (int i = 0; i <= n; i++) {
        boolean end = i == n;
        boolean finite = !end && Double.isFinite(samples.y(i));
        int now = end || !thin ? -1 : (int) Math.min(SECTIONS - 1.0, x.at(samples.x(i)) * SECTIONS);
        if (!thin) {
          if (end) {
            break;
          }
          xs[size] = (float) (x.at(samples.x(i)) * SPACE);
          ys[size++] = finite ? (float) ((1 - y.at(samples.y(i))) * SPACE) : Float.NaN;
          continue;
        }
        if (!gap && (end || !finite || now != section)) {
          int[] kept = {from, Math.min(low, high), Math.max(low, high), i - 1};
          for (int k = 0; k < kept.length; k++) {
            if (k == 0 || kept[k] != kept[k - 1]) {
              xs[size] = (float) (x.at(samples.x(kept[k])) * SPACE);
              ys[size++] = (float) ((1 - y.at(samples.y(kept[k]))) * SPACE);
            }
          }
          gap = true;
        }
        if (end) {
          break;
        }
        if (!finite) {
          if (size > 0 && !Float.isNaN(ys[size - 1])) {
            xs[size] = (float) (x.at(samples.x(i)) * SPACE);
            ys[size++] = Float.NaN;
          }
          continue;
        }
        if (gap) {
          from = low = high = i;
          section = now;
          gap = false;
        } else {
          double value = samples.y(i);
          low = value < samples.y(low) ? i : low;
          high = value > samples.y(high) ? i : high;
        }
      }
      return new Line(xs, ys, size);
    }

    /** The lines between neighboring points, and a dot for a point between two gaps. */
    List<Segment> segments(float width, int color, boolean steps) {
      List<Segment> segments = new ArrayList<>();
      for (int i = 0; i < size; i++) {
        if (Float.isNaN(ys[i])) {
          continue;
        }
        boolean next = i + 1 < size && !Float.isNaN(ys[i + 1]);
        if (next) {
          float end = steps ? ys[i] : ys[i + 1];
          segments.add(new Segment(xs[i], ys[i], xs[i + 1], end, width, color));
          if (end != ys[i + 1]) {
            segments.add(new Segment(xs[i + 1], end, xs[i + 1], ys[i + 1], width, color));
          }
        } else if (i == 0 || Float.isNaN(ys[i - 1])) {
          segments.add(new Segment(xs[i], ys[i], xs[i], ys[i], width, color));
        }
      }
      return segments;
    }

    /** Adds the bands between each line and {@code base}, in the segment space. */
    void area(List<Band> bands, float base, int color, boolean steps) {
      for (int i = 0; i + 1 < size; i++) {
        if (!Float.isNaN(ys[i]) && !Float.isNaN(ys[i + 1]) && xs[i + 1] > xs[i]) {
          bands.add(
              new Band(xs[i], ys[i], base, xs[i + 1], steps ? ys[i] : ys[i + 1], base, color));
        }
      }
    }
  }
}
