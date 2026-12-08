package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Measure;
import com.rethinkj.ui.Style;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.DoubleFunction;
import java.util.stream.DoubleStream;

/**
 * A chart of values by category, such as rows per table or reads and writes per hour: one bar per
 * category and {@link Series}, upright from a zero line (the default) or lying along it ({@link
 * Options#horizontal}), the series of a category side by side (the default) or stacked ({@link
 * Options#stacked}). A negative value draws below the zero line, a value that is not finite draws
 * no bar. It does not take focus.
 *
 * <p>Series {@code i} takes {@link Theme.Chart#color(int) color i} of {@link Theme#chart}. The
 * value axis has ticks 1, 2 or 5 times a power of ten apart, from a range that holds zero and every
 * bar or from {@link Options#range}, with gridlines as hairlines in {@link Theme.Borders#divider}
 * and the zero line in {@link Theme.Borders#strong}; its labels are {@link Options#format
 * formatted}, plain numbers unless the app gives a format. Category labels are ellipsized to their
 * share of the chart and show their whole text in a tooltip when cut. Labels and the legend, shown
 * when there is more than one series, are in the small type, muted, with tabular figures. A bar's
 * value end is rounded by {@link Theme.Radii#small}; it shows its category, series and value in a
 * {@link Tooltip} and springs to a new value with {@link Theme.Motion#move}. With no value to draw,
 * the chart shows {@link Texts#noData}.
 *
 * <p>The chart fills its parent ({@code .wFull().hFull()}) unless the view gives it a size; give it
 * a height where its parent has none, such as {@code .h(240)}.
 *
 * <p>In a tree dump the chart is {@code role=figure} with its {@link El#label label} (if set). Each
 * bar is a keyed child, {@code #bar-<category>-<series>} by index, with {@link Texts#chartBar} of
 * its category and series as {@code label} and its formatted value as {@code value}.
 *
 * <pre>{@code
 * BarChart.barChart(
 *         List.of("Mon", "Tue", "Wed"),
 *         List.of(
 *             new BarChart.Series("Reads", 120, 80, 95),
 *             new BarChart.Series("Writes", 40, 35, 60)),
 *         BarChart.options().stacked())
 *     .label("Queries per day")
 *     .h(240)
 * }</pre>
 */
public final class BarChart {

  /** The share of a category's slot its bars take; the rest is the space between categories. */
  private static final float GROUP = 3;

  private BarChart() {}

  /**
   * One series of a {@link BarChart}: a name and one value per category, in the categories' order.
   * Missing values, null and values that are not finite draw no bar; values beyond the last
   * category are ignored.
   *
   * @param name the series' name, in the legend and in its bars' tooltips and labels; may be empty
   * @param values one value per category
   */
  public record Series(String name, List<Double> values) {

    public Series {
      Objects.requireNonNull(name, "name");
      values = Collections.unmodifiableList(new ArrayList<>(values));
    }

    /** A series of plain values. */
    public Series(String name, double... values) {
      this(name, DoubleStream.of(values).boxed().toList());
    }

    /** The value of category {@code index}, NaN where it has none that is finite. */
    double value(int index) {
      Double value = index < values.size() ? values.get(index) : null;
      return value != null && Double.isFinite(value) ? value : Double.NaN;
    }
  }

  /** How a {@link BarChart} lays out its bars and labels its values. */
  public static final class Options {
    private boolean horizontal;
    private boolean stacked;
    private DoubleFunction<String> format = Ticks::plain;
    private Ticks range;

    private Options() {}

    /** Lays the bars along the zero line, categories down the left, values along the bottom. */
    public Options horizontal() {
      this.horizontal = true;
      return this;
    }

    /**
     * Stacks the series of a category in one bar: positive values up from zero, negative ones down
     * from it, each in the series' order.
     */
    public Options stacked() {
      this.stacked = true;
      return this;
    }

    /**
     * Writes the axis's values and the bars' values, such as {@code v -> v + " ms"}; plain numbers
     * by default, such as {@code 1200} and {@code 0.25}.
     */
    public Options format(DoubleFunction<String> format) {
      this.format = Objects.requireNonNull(format, "format");
      return this;
    }

    /**
     * Fixes the value axis to run from {@code min} to {@code max}, in place of a range around the
     * values. A bar beyond it is cut at its end.
     *
     * @throws IllegalArgumentException unless both are finite and {@code min < max}
     */
    public Options range(double min, double max) {
      this.range = Ticks.within(min, max);
      return this;
    }
  }

  /** Default options: vertical bars side by side, plain numbers, a range around the values. */
  public static Options options() {
    return new Options();
  }

  /** A bar chart with default {@link #options()}. */
  public static El barChart(List<String> categories, List<Series> series) {
    return barChart(categories, series, options());
  }

  /**
   * A bar chart.
   *
   * @param categories the categories' labels, in order along the category axis; may be empty
   * @param series the series, each with one value per category; may be empty
   * @param options orientation, stacking, value format and range
   */
  public static El barChart(List<String> categories, List<Series> series, Options options) {
    Objects.requireNonNull(categories, "categories");
    Objects.requireNonNull(series, "series");
    Objects.requireNonNull(options, "options");
    for (String category : categories) {
      Objects.requireNonNull(category, "category");
    }
    for (Series s : series) {
      Objects.requireNonNull(s, "series");
    }
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();

    List<Bar> bars = bars(categories.size(), series, options.stacked);
    El chart =
        col().role("figure").wFull().hFull().minSize(0, 0).gap(theme.space().s());
    if (bars.isEmpty()) {
      return chart.child(el().grow(1).center().child(label(theme, texts.noData())));
    }
    if (series.size() > 1) {
      chart.child(legend(theme, series));
    }

    Ticks ticks = options.range;
    if (ticks == null) {
      double low = 0;
      double high = 0;
      for (Bar bar : bars) {
        low = Math.min(low, bar.from);
        high = Math.max(high, bar.to);
      }
      ticks = Ticks.nice(low, high);
    }
    Scale scale = new Scale(ticks.min(), ticks.max());

    El plot = options.horizontal ? col() : row();
    plot.key("plot").grow(1).basis(0).minSize(0, 0);
    // keyed, so that the bars keep springing when a new value changes the number of ticks
    for (int i = 0; i < ticks.values().size(); i++) {
      double at = scale.at(ticks.values().get(i));
      plot.child(line(theme, at, options.horizontal, theme.border().divider()).key("grid-" + i));
    }
    for (int c = 0; c < categories.size(); c++) {
      plot.child(slot(theme, texts, categories.get(c), series, bars, c, scale, options)
          .key("category-" + c));
    }
    double zero = Math.clamp(0, ticks.min(), ticks.max());
    plot.child(
        line(theme, scale.at(zero), options.horizontal, theme.border().strong()).key("zero"));

    List<El> values = new ArrayList<>();
    for (double tick : ticks.values()) {
      values.add(label(theme, options.format.apply(tick)));
    }
    return options.horizontal
        ? horizontal(theme, chart, plot, categories, ticks, scale, values)
        : vertical(theme, chart, plot, categories, ticks, scale, values);
  }

  /**
   * Values axis on the left, plot beside it, category labels below; the axis's labels center on
   * their gridlines, the top one reaching above the plot.
   */
  private static El vertical(
      Theme theme,
      El chart,
      El plot,
      List<String> categories,
      Ticks ticks,
      Scale scale,
      List<El> values) {
    float gap = theme.space().m();
    float width = 0;
    float height = 0;
    for (El value : values) {
      width = Math.max(width, TextSizing.natural(value));
      height = Math.max(height, lineHeight(value));
    }
    El axis = el().key("values").w(width).shrink(0);
    for (int i = 0; i < values.size(); i++) {
      El value = values.get(i);
      Style place = value.style();
      place.position = Style.Position.ABSOLUTE;
      place.right = Len.ZERO;
      place.top = Len.percent((float) (1 - scale.at(ticks.values().get(i))));
      place.marginTop = Len.px(-height / 2);
      axis.child(value);
    }
    El body = row().grow(1).basis(0).minSize(0, 0).gap(gap).child(axis).child(plot);
    body.style().paddingTop = Len.px(height / 2);

    El names = row().key("categories").shrink(0).child(el().w(width + gap).shrink(0));
    for (String category : categories) {
      El name = label(theme, category)
          .grow(1)
          .basis(0)
          .minSize(0, 0)
          .ellipsis()
          .textAlign(Style.Align.CENTER)
          .margin(0, theme.space().xs(), 0, theme.space().xs());
      names.child(Tooltip.whenShortened(name, category));
    }
    return chart.child(body).child(names);
  }

  /**
   * Category labels on the left, plot beside them, the values axis below; the axis's labels center
   * on their gridlines, the last one reaching beyond the plot.
   */
  private static El horizontal(
      Theme theme,
      El chart,
      El plot,
      List<String> categories,
      Ticks ticks,
      Scale scale,
      List<El> values) {
    float gap = theme.space().m();
    float below = theme.space().s();
    float height = 0;
    float[] widths = new float[values.size()];
    El axis = el().key("values").wFull().shrink(0);
    for (int i = 0; i < values.size(); i++) {
      El value = values.get(i);
      widths[i] = TextSizing.natural(value);
      height = Math.max(height, lineHeight(value));
      Style place = value.style();
      place.position = Style.Position.ABSOLUTE;
      place.top = Len.ZERO;
      place.left = Len.percent((float) scale.at(ticks.values().get(i)));
      place.marginLeft = Len.px(-widths[i] / 2);
      axis.child(value);
    }
    axis.h(height);
    El main = col()
        .grow(1)
        .basis(0)
        .minSize(0, 0)
        .gap(below)
        .padding(0, widths[widths.length - 1] / 2, 0, 0)
        .child(plot)
        .child(axis);

    float width = widths[0] / 2;
    El names = col().key("categories").shrink(0).minSize(0, 0);
    for (String category : categories) {
      El name = label(theme, category).minSize(0, 0).shrink(1).ellipsis();
      width = Math.max(width, TextSizing.natural(name));
      names.child(row()
          .grow(1)
          .basis(0)
          .minSize(0, 0)
          .align(Style.Align.CENTER)
          .justify(Style.Content.FLEX_END)
          .child(Tooltip.whenShortened(name, category)));
    }
    names.child(el().h(height + below).shrink(0));
    names.w(width);
    // long category names give way to the plot, down to a third of the chart's width
    names.style().maxWidth = Len.percent(1 / 3f);
    return chart.child(
        row().grow(1).basis(0).minSize(0, 0).gap(gap).child(names).child(main));
  }

  /** One category's place along the plot: its bars in the middle, room between categories. */
  private static El slot(
      Theme theme,
      Texts texts,
      String category,
      List<Series> series,
      List<Bar> bars,
      int index,
      Scale scale,
      Options options) {
    boolean horizontal = options.horizontal;
    El group = horizontal ? col() : row();
    group.grow(GROUP).basis(0).minSize(0, 0).gap(theme.space().xs());
    El column = null;
    for (Bar bar : bars) {
      if (bar.category != index) {
        continue;
      }
      if (column == null || !options.stacked) {
        // in a group, each series keeps its place, also where a value is missing
        int places = options.stacked ? 1 : series.size();
        for (int i = group.children().size(); i < places; i++) {
          group.child(el().grow(1).basis(0).minSize(0, 0));
        }
        column = group.children().get(options.stacked ? 0 : bar.series);
      }
      column.child(bar(theme, texts, category, series.get(bar.series), bar, scale, options));
    }
    El slot = horizontal ? col() : row();
    return slot.grow(1)
        .basis(0)
        .minSize(0, 0)
        .child(el().grow(1).basis(0))
        .child(group)
        .child(el().grow(1).basis(0));
  }

  private static El bar(
      Theme theme, Texts texts, String category, Series series, Bar bar, Scale scale, Options o) {
    String name = texts.chartBar(category, series.name());
    String value = o.format.apply(bar.value);
    El shape = el().key("bar-" + bar.category + "-" + bar.series)
        .label(name)
        .value(value)
        .fill(theme.chart().color(bar.series))
        .motion(theme.motion().move());
    float start = (float) scale.at(bar.from);
    float end = (float) scale.at(bar.to);
    Style place = shape.style();
    place.position = Style.Position.ABSOLUTE;
    float r = theme.radius().small();
    float gap = theme.space().xs();
    boolean up = bar.value >= 0;
    // a value that is not zero shows, however small, also beside the gap in a stack
    float least = bar.value != 0 ? theme.size().stroke() : 0;
    shape.minSize(o.horizontal ? least : 0, o.horizontal ? 0 : least);
    if (o.horizontal) {
      place.top = Len.ZERO;
      place.bottom = Len.ZERO;
      place.left = Len.percent(start);
      place.right = Len.percent(1 - end);
      if (bar.joined) {
        place.marginLeft = up ? Len.px(gap) : Len.ZERO;
        place.marginRight = up ? Len.ZERO : Len.px(gap);
      }
      if (bar.outer) {
        shape.radius(up ? 0 : r, up ? r : 0, up ? r : 0, up ? 0 : r);
      }
    } else {
      place.left = Len.ZERO;
      place.right = Len.ZERO;
      place.top = Len.percent(1 - end);
      place.bottom = Len.percent(start);
      if (bar.joined) {
        place.marginBottom = up ? Len.px(gap) : Len.ZERO;
        place.marginTop = up ? Len.ZERO : Len.px(gap);
      }
      if (bar.outer) {
        shape.radius(up ? r : 0, up ? r : 0, up ? 0 : r, up ? 0 : r);
      }
    }
    return Tooltip.tooltip(shape, name, Tooltip.options().description(value));
  }

  /** A hairline across the plot at {@code at} along the value axis, centered on it. */
  private static El line(Theme theme, double at, boolean horizontal, int color) {
    float stroke = theme.size().stroke();
    El line = el().fill(color);
    Style place = line.style();
    place.position = Style.Position.ABSOLUTE;
    if (horizontal) {
      line.w(stroke);
      place.top = Len.ZERO;
      place.bottom = Len.ZERO;
      place.left = Len.percent((float) at);
      place.marginLeft = Len.px(-stroke / 2);
    } else {
      line.h(stroke);
      place.left = Len.ZERO;
      place.right = Len.ZERO;
      place.top = Len.percent((float) (1 - at));
      place.marginTop = Len.px(-stroke / 2);
    }
    return line;
  }

  /** The series' names beside their colors. */
  private static El legend(Theme theme, List<Series> series) {
    float swatch = theme.space().m();
    El legend = row().key("legend").wrap().gap(theme.space().l()).shrink(0);
    legend.style().marginBottom = Len.px(theme.space().s());
    for (int i = 0; i < series.size(); i++) {
      legend.child(row()
          .align(Style.Align.CENTER)
          .gap(theme.space().s())
          .child(el().size(swatch, swatch)
              .shrink(0)
              .radius(theme.space().xs())
              .fill(theme.chart().color(i)))
          .child(label(theme, series.get(i).name())));
    }
    return legend;
  }

  private static El label(Theme theme, String text) {
    Theme.TextStyle small = theme.type().small();
    return El.text(text)
        .font(small.font().get())
        .fontSize(small.size())
        .fontFeatures("+tnum")
        .color(theme.text().muted());
  }

  /** The height of a text element's line, shaped as {@link TextSizing#natural} shapes it. */
  private static float lineHeight(El text) {
    return text.text()
        .measure(Float.NaN, Float.NaN, Measure.MAX_CONTENT, Measure.MAX_CONTENT)
        .height();
  }

  /**
   * The bars to draw, each with the values it spans: from zero side by side, or stacked from zero
   * in the series' order, positive values up and negative ones down.
   */
  private static List<Bar> bars(int categories, List<Series> series, boolean stacked) {
    List<Bar> bars = new ArrayList<>();
    for (int c = 0; c < categories; c++) {
      double up = 0;
      double down = 0;
      int lastUp = -1;
      int lastDown = -1;
      int first = bars.size();
      for (int s = 0; s < series.size(); s++) {
        double value = series.get(s).value(c);
        if (Double.isNaN(value)) {
          continue;
        }
        if (!stacked) {
          bars.add(new Bar(c, s, value, Math.min(0, value), Math.max(0, value), false, true));
        } else if (value >= 0) {
          // a stack beyond the largest double ends there
          double top = Math.min(up + value, Double.MAX_VALUE);
          bars.add(new Bar(c, s, value, up, top, lastUp >= 0, false));
          up = top;
          lastUp = bars.size() - 1;
        } else {
          double bottom = Math.max(down + value, -Double.MAX_VALUE);
          bars.add(new Bar(c, s, value, bottom, down, lastDown >= 0, false));
          down = bottom;
          lastDown = bars.size() - 1;
        }
      }
      for (int i : new int[] {lastUp, lastDown}) {
        if (i >= first) {
          bars.set(i, bars.get(i).outermost());
        }
      }
    }
    return bars;
  }

  /**
   * A bar from value {@code from} to {@code to}; {@code joined} where it lies on another bar of its
   * stack, {@code outer} where its value end is the end of its bar or stack.
   */
  private record Bar(
      int category,
      int series,
      double value,
      double from,
      double to,
      boolean joined,
      boolean outer) {

    Bar outermost() {
      return new Bar(category, series, value, from, to, joined, true);
    }
  }

  /** Where a value lies along the axis, from 0 at {@code min} to 1 at {@code max}, clamped. */
  private record Scale(double min, double max) {

    double at(double value) {
      // halved, so that a range across all doubles does not overflow
      return Math.clamp((value / 2 - min / 2) / (max / 2 - min / 2), 0.0, 1.0);
    }
  }
}
