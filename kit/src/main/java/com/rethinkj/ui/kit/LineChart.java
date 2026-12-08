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
 * point between two gaps shows as a dot. Series {@code i} takes {@link Theme.Chart#color(int)
 * color i} of {@link Theme#chart}, as a line {@link Theme.Sizes#indicator} wide, and with {@link
 * Options#area} the region between it and the zero line, or the edge of the plot nearer to zero,
 * filled in that color at {@link Theme.Chart#area}.
 *
 * <p>The axes, gridlines and legend match {@link BarChart}'s: the value axis has ticks 1, 2 or 5
 * times a power of ten apart, from a range around the values or from {@link Options#range}, the x
 * axis spans the samples' first to last {@code x} with ticks inside it, gridlines are hairlines in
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
      int low = 0;
      int high = size - 1;
      while (low < high) {
        int middle = (low + high) >>> 1;
        if (x(middle) < x) {
          low = middle + 1;
        } else {
          high = middle;
        }
      }
      return low > 0 && x - x(low - 1) <= x(low) - x ? low - 1 : low;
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

  /**
   * One line of a {@link LineChart}.
   *
   * @param name the series' name, in the legend, the crosshair's panel and its tree node; may be
   *     empty
   * @param samples its points, read anew on each build
   */
  public record Series(String name, Samples samples) {

    public Series {
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(samples, "samples");
    }
  }

  /**
   * Where the pointer is over a {@link LineChart}'s plot, for its {@link Options#crosshair}; the
   * app keeps one in its state per chart.
   */
  public static final class State {
    private float pointer = Float.NaN;
    private float width;

    private void point(float x, float y) {
      pointer = x;
    }

    private void size(float width, float height) {
      this.width = width;
    }
  }

  /** How a {@link LineChart} writes its values and what it draws besides its lines. */
  public static final class Options {
    private DoubleFunction<String> format = Ticks::plain;
    private DoubleFunction<String> formatX = LineChart::whole;
    private Ticks range;
    private boolean area;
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
  public static El lineChart(List<Series> series) {
    return lineChart(series, options());
  }

  /**
   * A line chart.
   *
   * @param series the series, each drawn as a line; may be empty
   * @param options formats, range, area and crosshair
   */
  public static El lineChart(List<Series> series, Options options) {
    Objects.requireNonNull(series, "series");
    Objects.requireNonNull(options, "options");
    for (Series s : series) {
      Objects.requireNonNull(s, "series");
    }
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();

    El chart =
        col().role("figure").wFull().hFull().minSize(0, 0).gap(theme.space().s());
    Extent extent = Extent.of(series.stream().map(Series::samples).toList());
    if (Double.isNaN(extent.low)) {
      return chart.child(el().grow(1).center().child(Charts.label(theme, texts.noData())));
    }
    if (series.size() > 1) {
      chart.child(Charts.legend(theme, series.stream().map(Series::name).toList()));
    }

    Ticks ys = options.range != null ? options.range : Ticks.nice(extent.low, extent.high);
    Ticks xs =
        extent.first < extent.last ? Ticks.within(extent.first, extent.last) : around(extent.first);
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
      Series s = series.get(i);
      int color = theme.chart().color(i);
      Line line = Line.of(s.samples, x, y);
      if (options.area) {
        line.area(
            bands,
            (float) (SPACE * (1 - zero)),
            Colors.alpha(color, theme.chart().area()));
      }
      El mark = cover(el().key("series-" + i).label(s.name))
          .segmentSpace(SPACE, SPACE)
          .segments(line.segments(theme.size().indicator(), color));
      double last = s.samples.last();
      if (!Double.isNaN(last)) {
        mark.value(options.format.apply(last));
      }
      plot.child(mark);
    }
    plot.bands(bands);
    if (options.state != null) {
      State state = options.state;
      plot.onPointerMove(state::point).onResize(state::size);
      crosshair(theme, plot, series, options, x, y);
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

  /**
   * A small line of {@code samples} without axes: in {@link Theme.Chart#color(int) chart color 0},
   * over its area. As wide as its parent and {@link Theme.Sizes#controlSmall} high unless the view
   * gives it a size, to sit beside a figure or in a row of a table. The range is the values' own,
   * lowest to highest. In a tree dump it is {@code role=img} with its {@link El#label label} (if
   * set) and its last finite value, written plainly, as {@code value}.
   */
  public static El sparkline(Samples samples) {
    Objects.requireNonNull(samples, "samples");
    Theme theme = Theme.CURRENT.get();
    El line = col().role("img").wFull().h(theme.size().controlSmall()).minSize(0, 0);
    Extent extent = Extent.of(List.of(samples));
    if (Double.isNaN(extent.low)) {
      return line;
    }
    line.value(Ticks.plain(samples.last()));
    Charts.Scale x = span(extent.first, extent.last);
    Charts.Scale y = span(extent.low, extent.high);
    int color = theme.chart().color(0);
    Line points = Line.of(samples, x, y);
    List<Band> bands = new ArrayList<>();
    points.area(bands, SPACE, Colors.alpha(color, theme.chart().area()));
    float width = theme.size().indicator();
    // inset by half the line, so the highest and lowest points stay inside the box
    return line.padding(width / 2, width / 2)
        .child(el().grow(1)
            .segmentSpace(SPACE, SPACE)
            .bands(bands)
            .segments(points.segments(width, color)));
  }

  /** The crosshair at the sample nearest the pointer, while the pointer is over the plot. */
  private static void crosshair(
      Theme theme, El plot, List<Series> series, Options options, Charts.Scale x, Charts.Scale y) {
    State state = options.state;
    if (Float.isNaN(state.pointer) || state.width <= 0) {
      return;
    }
    double share = Math.clamp(state.pointer / state.width, 0.0, 1.0);
    double target = x.along(share);
    double at = Double.NaN;
    for (Series s : series) {
      if (s.samples.size() > 0) {
        double near = s.samples.x(s.samples.nearest(target));
        if (Double.isNaN(at) || Math.abs(near - target) < Math.abs(at - target)) {
          at = near;
        }
      }
    }
    float across = (float) x.at(at);
    plot.child(Charts.line(theme, across, true, theme.border().strong()).key("crosshair"));

    Theme.TextStyle small = theme.type().small();
    El rows = col().gap(theme.space().xs());
    float dot = theme.space().m();
    float names = 0;
    float values = 0;
    for (int i = 0; i < series.size(); i++) {
      Samples samples = series.get(i).samples;
      if (samples.size() == 0) {
        continue;
      }
      int index = samples.nearest(at);
      // of several samples at this x, the last finite one, where the line arrives
      while (index + 1 < samples.size() && samples.x(index + 1) == samples.x(index)) {
        index++;
      }
      while (index > 0
          && !Double.isFinite(samples.y(index))
          && samples.x(index - 1) == samples.x(index)) {
        index--;
      }
      double value = samples.y(index);
      if (samples.x(index) != at || !Double.isFinite(value)) {
        continue;
      }
      El mark = el().key("crosshair-" + i)
          .size(dot, dot)
          .radius(dot / 2)
          .fill(theme.chart().color(i))
          .border(theme.size().stroke(), theme.surface().panel());
      Style place = mark.style();
      place.position = Style.Position.ABSOLUTE;
      place.left = Len.percent(across);
      place.top = Len.percent((float) (1 - y.at(value)));
      place.marginLeft = Len.px(-dot / 2);
      place.marginTop = Len.px(-dot / 2);
      plot.child(mark);
      El name = Charts.label(theme, series.get(i).name).grow(1);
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
          .child(Charts.swatch(theme, i))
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
    List<Segment> segments(float width, int color) {
      List<Segment> segments = new ArrayList<>();
      for (int i = 0; i < size; i++) {
        if (Float.isNaN(ys[i])) {
          continue;
        }
        boolean next = i + 1 < size && !Float.isNaN(ys[i + 1]);
        if (next) {
          segments.add(new Segment(xs[i], ys[i], xs[i + 1], ys[i + 1], width, color));
        } else if (i == 0 || Float.isNaN(ys[i - 1])) {
          segments.add(new Segment(xs[i], ys[i], xs[i], ys[i], width, color));
        }
      }
      return segments;
    }

    /** Adds the bands between each line and {@code base}, in the segment space. */
    void area(List<Band> bands, float base, int color) {
      for (int i = 0; i + 1 < size; i++) {
        if (!Float.isNaN(ys[i]) && !Float.isNaN(ys[i + 1]) && xs[i + 1] > xs[i]) {
          bands.add(new Band(xs[i], ys[i], base, xs[i + 1], ys[i + 1], base, color));
        }
      }
    }
  }
}
