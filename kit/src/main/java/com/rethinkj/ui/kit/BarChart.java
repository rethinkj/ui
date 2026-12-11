package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.stream.DoubleStream;

/**
 * A chart of values by category, such as rows per table or reads and writes per hour: one bar per
 * category and {@link Series}, upright from a zero line (the default) or lying along it ({@link
 * Options#horizontal}), the series of a category side by side (the default) or stacked ({@link
 * Options#stacked}). A negative value draws below the zero line, a value that is not finite draws
 * no bar. Only a chart with {@link Options#select} takes focus.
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

  /** One bar by its zero-based category and series indexes. */
  public record Selection(int category, int series) {}

  /** How a {@link BarChart} lays out its bars and labels its values. */
  public static final class Options {
    private boolean horizontal;
    private boolean stacked;
    private DoubleFunction<String> format = Ticks::plain;
    private Ticks range;
    private Selection selected;
    private Consumer<Selection> onSelect;

    private Options() {}

    /**
     * Makes the chart one Tab stop. A click chooses a bar. Arrows move among finite values in
     * category then series order, wrapping at the ends. Home and End choose the first and last,
     * Space or Enter the first if none is selected. The app supplies the selection on each build
     * (null or a missing bar for none). Only a user change calls the handler.
     */
    public Options select(Selection selected, Consumer<Selection> onSelect) {
      this.selected = selected;
      this.onSelect = Objects.requireNonNull(onSelect, "onSelect");
      return this;
    }

    private void choose(Bar bar) {
      if (!bar.matches(selected)) {
        onSelect.accept(new Selection(bar.category, bar.series));
      }
    }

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
      return chart.child(el().grow(1).center().child(Charts.label(theme, texts.noData())));
    }
    if (options.onSelect != null) {
      int index = -1;
      for (int i = 0; i < bars.size(); i++) {
        if (bars.get(i).matches(options.selected)) {
          index = i;
          break;
        }
      }
      int selected = index;
      chart.focusable().focusRing(theme.accent().edge()).onKey(key -> {
        int next = key.modifiers() == 0 && key.name().equals("Enter")
            ? Math.max(selected, 0)
            : Radio.next(key, bars.size(), selected);
        if (next < 0) {
          return false;
        }
        options.choose(bars.get(next));
        return true;
      });
    }
    if (series.size() > 1) {
      chart.child(Charts.legend(theme, series.stream().map(Series::name).toList()));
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
    Charts.Scale scale = new Charts.Scale(ticks.min(), ticks.max());

    El plot = options.horizontal ? col() : row();
    plot.key("plot").grow(1).basis(0).minSize(0, 0);
    // keyed, so that the bars keep springing when a new value changes the number of ticks
    for (int i = 0; i < ticks.values().size(); i++) {
      double at = scale.at(ticks.values().get(i));
      plot.child(
          Charts.line(theme, at, options.horizontal, theme.border().divider()).key("grid-" + i));
    }
    double zero = Math.clamp(0, ticks.min(), ticks.max());
    El baseline = Charts.line(
            theme, scale.at(zero), options.horizontal, theme.border().strong())
        .key("zero");
    if (options.onSelect != null) {
      plot.child(baseline); // behind the selectable mark at zero
    }
    for (int c = 0; c < categories.size(); c++) {
      plot.child(slot(theme, texts, categories.get(c), series, bars, c, scale, options)
          .key("category-" + c));
    }
    if (options.onSelect == null) {
      plot.child(baseline);
    }

    Charts.Axis values =
        Charts.Axis.of(theme, "values", ticks, scale, options.format, !options.horizontal);
    return options.horizontal
        ? horizontal(theme, chart, plot, categories, values)
        : vertical(theme, chart, plot, categories, values);
  }

  /**
   * Values axis on the left, plot beside it, category labels below; the axis's labels center on
   * their gridlines, the top one reaching above the plot.
   */
  private static El vertical(
      Theme theme, El chart, El plot, List<String> categories, Charts.Axis values) {
    float gap = theme.space().m();
    float width = values.width();
    El body = row().grow(1).basis(0).minSize(0, 0).gap(gap).child(values.el()).child(plot);
    body.style().paddingTop = Len.px(values.height() / 2);

    El names = row().key("categories").shrink(0).child(el().w(width + gap).shrink(0));
    for (String category : categories) {
      El name = Charts.label(theme, category)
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
      Theme theme, El chart, El plot, List<String> categories, Charts.Axis values) {
    float gap = theme.space().m();
    float below = theme.space().s();
    float height = values.height();
    El main = col()
        .grow(1)
        .basis(0)
        .minSize(0, 0)
        .gap(below)
        .padding(0, values.last() / 2, 0, 0)
        .child(plot)
        .child(values.el());

    float width = values.first() / 2;
    El names = col().key("categories").shrink(0).minSize(0, 0);
    for (String category : categories) {
      El name = Charts.label(theme, category).minSize(0, 0).shrink(1).ellipsis();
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
      Charts.Scale scale,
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
      Theme theme,
      Texts texts,
      String category,
      Series series,
      Bar bar,
      Charts.Scale scale,
      Options o) {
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
    float least = o.onSelect != null
        ? theme.size().indicator()
        : bar.value != 0 ? theme.size().stroke() : 0;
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
    if (o.onSelect != null) {
      boolean selected = bar.matches(o.selected);
      shape.role("button").selected(selected).cursor(Cursor.POINTER).onPress(() -> o.choose(bar));
      if (selected) {
        shape.border(theme.size().indicator(), theme.text().primary());
      }
    }
    return Tooltip.tooltip(shape, name, Tooltip.options().description(value));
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

    boolean matches(Selection selection) {
      return selection != null && selection.category == category && selection.series == series;
    }

    Bar outermost() {
      return new Bar(category, series, value, from, to, joined, true);
    }
  }
}
