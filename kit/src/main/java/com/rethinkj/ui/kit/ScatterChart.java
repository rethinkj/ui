package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.DoubleSummaryStatistics;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.function.DoubleFunction;

/**
 * Unconnected points on two numeric axes. Points may come in any order and share either or both
 * coordinates. Each {@link Series} has a color from {@link Theme#chart} or one of its own. Two or
 * more series get a legend. With {@link Options#bubbles}, a third value sets each circle's area.
 *
 * <p>The chart fills its parent and takes no focus. Give it a height where the parent has none.
 * With {@link Options#hover}, a tooltip lists every point under the pointer, even when one hides
 * another. In a tree dump the chart is {@code role=figure} and each visible point is
 * {@code #point-<series>-<index>} with the series name as its label and the formatted coordinates
 * and optional size as its value. Both indexes start at zero and follow the input order.
 *
 * <pre>{@code
 * ScatterChart.scatterChart(
 *         List.of(new ScatterChart.Series("Reads",
 *             new ScatterChart.Point(80, 12), new ScatterChart.Point(20, 5))),
 *         ScatterChart.options().format(ms -> Math.round(ms) + " ms"))
 *     .label("Latency by load")
 *     .h(200)
 * }</pre>
 */
public final class ScatterChart {
  private ScatterChart() {}

  /** A point. Only {@link Options#bubbles} reads its size. */
  public record Point(double x, double y, double size) {
    /** A point of unit size. */
    public Point(double x, double y) {
      this(x, y, 1);
    }
  }

  /** A named set of points. A null color selects the series' color from the chart palette. */
  public record Series(String name, List<Point> points, Integer color) {
    public Series {
      Objects.requireNonNull(name, "name");
      points = List.copyOf(points);
    }

    /** A series in its palette color. */
    public Series(String name, List<Point> points) {
      this(name, points, null);
    }

    /** A series of individual points in its palette color. */
    public Series(String name, Point... points) {
      this(name, List.of(points));
    }

    /** This series in a particular ARGB color, including its legend swatch. */
    public Series color(int argb) {
      return new Series(name, points, argb);
    }

    private int ink(Theme theme, int index) {
      return color == null ? theme.chart().color(index) : color;
    }
  }

  /** Pointer position and plot size for {@link Options#hover}. Keep one per chart. */
  public static final class State {
    private float x = Float.NaN;
    private float y = Float.NaN;
    private float width;
    private float height;

    private void move(float x, float y) {
      this.x = x;
      this.y = y;
    }

    private void resize(float width, float height) {
      this.width = width;
      this.height = height;
    }

    private boolean hits(float across, float down, float radius, float inset) {
      float dx = x - inset - across * (width - 2 * inset);
      float dy = y - inset - down * (height - 2 * inset);
      return dx * dx + dy * dy <= radius * radius;
    }
  }

  /** Axis formats and ranges, bubble sizing and hover. */
  public static final class Options {
    private DoubleFunction<String> formatX = Ticks::plain;
    private DoubleFunction<String> format = Ticks::plain;
    private Ticks window;
    private Ticks range;
    private boolean bubbles;
    private State state;

    private Options() {}

    /** Writes x coordinates on the axis, in tooltips and in the tree. */
    public Options formatX(DoubleFunction<String> format) {
      this.formatX = Objects.requireNonNull(format, "format");
      return this;
    }

    /** Writes y coordinates on the axis, in tooltips and in the tree. */
    public Options format(DoubleFunction<String> format) {
      this.format = Objects.requireNonNull(format, "format");
      return this;
    }

    /**
     * Shows only points with x in this inclusive range.
     *
     * @throws IllegalArgumentException unless both ends are finite and {@code min < max}
     */
    public Options window(double min, double max) {
      window = Ticks.within(min, max);
      return this;
    }

    /**
     * Shows only points with y in this inclusive range.
     *
     * @throws IllegalArgumentException unless both ends are finite and {@code min < max}
     */
    public Options range(double min, double max) {
      range = Ticks.within(min, max);
      return this;
    }

    /**
     * Scales each circle's area in proportion to its positive, finite {@link Point#size}, across
     * all visible series. Larger circles draw first so they leave smaller ones visible.
     */
    public Options bubbles() {
      bubbles = true;
      return this;
    }

    /** Shows the series name and values of each point under the pointer. */
    public Options hover(State state) {
      this.state = Objects.requireNonNull(state, "state");
      return this;
    }
  }

  /** Plain numbers, automatic ranges, equal dots and no tooltip. */
  public static Options options() {
    return new Options();
  }

  /** A scatter chart with default {@link #options()}. */
  public static El scatterChart(List<Series> series) {
    return scatterChart(series, options());
  }

  /**
   * A scatter chart. Nonfinite coordinates, points outside a fixed range and bubbles without a
   * positive finite size are skipped. Automatic axes fit the remaining points. With none, the chart
   * shows {@link Texts#noData}.
   */
  public static El scatterChart(List<Series> series, Options options) {
    Theme theme = Theme.CURRENT.get();
    El chart =
        col().role("figure").wFull().hFull().minSize(0, 0).gap(theme.space().s());
    List<Mark> marks = visible(series, options);
    if (marks.isEmpty()) {
      return chart.child(
          el().grow(1).center().child(Charts.label(theme, Texts.CURRENT.get().noData())));
    }
    if (series.size() > 1) {
      chart.child(Charts.legend(
          theme,
          series.stream().map(Series::name).toList(),
          index -> series.get(index).ink(theme, index)));
    }

    Ticks xs = options.window != null
        ? options.window
        : ticks(marks.stream().mapToDouble(mark -> mark.point.x).summaryStatistics());
    Ticks ys = options.range != null
        ? options.range
        : ticks(marks.stream().mapToDouble(mark -> mark.point.y).summaryStatistics());
    Charts.Scale x = new Charts.Scale(xs.min(), xs.max());
    Charts.Scale y = new Charts.Scale(ys.min(), ys.max());
    El plot = el().key("plot").grow(1).basis(0).minSize(0, 0);
    grid(theme, plot, xs, x, true);
    grid(theme, plot, ys, y, false);

    // Percentages resolve inside the border. The transparent rim keeps endpoint circles
    // inside the plot's hit area, including the half outside the grid.
    float inset = (options.bubbles ? theme.space().xxl() : theme.space().m()) / 2;
    plot.border(inset, 0);
    if (options.state != null) {
      plot.onPointerMove(options.state::move).onResize(options.state::resize);
    }
    draw(plot, marks, options, x, y, inset);
    return Charts.axes(
        theme,
        chart,
        plot,
        Charts.Axis.of(theme, "values", ys, y, options.format, true),
        Charts.Axis.of(theme, "x-values", xs, x, options.formatX, false),
        inset);
  }

  private static Ticks ticks(DoubleSummaryStatistics values) {
    return values.getMin() == values.getMax()
        ? Ticks.around(values.getMin())
        : Ticks.nice(values.getMin(), values.getMax());
  }

  private static void grid(
      Theme theme, El plot, Ticks ticks, Charts.Scale scale, boolean horizontal) {
    for (double value : ticks.values()) {
      int color = value == 0 ? theme.border().strong() : theme.border().divider();
      plot.child(Charts.line(theme, scale.at(value), horizontal, color));
    }
  }

  private record Mark(int series, int index, Series source, Point point) {}

  private static List<Mark> visible(List<Series> series, Options options) {
    List<Mark> marks = new ArrayList<>();
    int index = 0;
    for (Series source : series) {
      for (int i = 0; i < source.points.size(); i++) {
        Point p = source.points.get(i);
        if (inside(p.x, options.window)
            && inside(p.y, options.range)
            && (!options.bubbles || p.size > 0 && Double.isFinite(p.size))) {
          marks.add(new Mark(index, i, source, p));
        }
      }
      index++;
    }
    if (options.bubbles) {
      marks.sort(Comparator.comparingDouble((Mark mark) -> mark.point.size).reversed());
    }
    return marks;
  }

  private static boolean inside(double value, Ticks range) {
    return Double.isFinite(value)
        && (range == null || value >= range.min() && value <= range.max());
  }

  private static void draw(
      El plot, List<Mark> marks, Options options, Charts.Scale x, Charts.Scale y, float inset) {
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    double largest = marks.getFirst().point.size;
    StringJoiner tooltip = new StringJoiner("\n");
    El anchor = null;
    for (Mark mark : marks) {
      Point p = mark.point;
      float across = (float) x.at(p.x);
      float down = (float) (1 - y.at(p.y));
      float radius = options.bubbles ? (float) (inset * Math.sqrt(p.size / largest)) : inset;
      String value = texts.chartPoint(
          options.formatX.apply(p.x),
          options.format.apply(p.y),
          options.bubbles ? Ticks.plain(p.size) : null);
      El dot = el().key("point-" + mark.series + "-" + mark.index)
          .label(mark.source.name)
          .value(value)
          .size(2 * radius, 2 * radius)
          .radius(radius)
          .fill(mark.source.ink(theme, mark.series));
      Style place = dot.style();
      place.position = Style.Position.ABSOLUTE;
      place.left = Len.percent(across);
      place.top = Len.percent(down);
      place.marginLeft = Len.px(-radius);
      place.marginTop = Len.px(-radius);
      plot.child(dot);
      if (options.state != null && options.state.hits(across, down, radius, inset)) {
        anchor = dot;
        tooltip.add((mark.source.name + " " + value).strip());
      }
    }
    if (anchor != null) {
      anchor.overlay(Tooltip.panel(theme, tooltip.toString()));
    }
  }
}
