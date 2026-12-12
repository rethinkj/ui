package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.List;
import java.util.Objects;
import java.util.function.DoubleFunction;
import java.util.stream.DoubleStream;

/**
 * A matrix of values by row and column, such as activity by weekday and hour. The color runs
 * from the subtle border color to the first chart color. The legend spans the finite values
 * or a fixed {@link Options#range}. A single value on an automatic scale takes the middle color.
 * Missing cells are hatched. Hover over a cell for its row, column and formatted value. In a
 * narrow view, the columns scroll together while the row labels stay in place.
 *
 * <p>The chart fills its parent and takes no focus. Give it a height where its parent has none.
 * In a tree dump it has {@code role=figure} and each cell has a key {@code #cell-<row>-<column>}
 * by zero-based index, its coordinates as {@code label} and the text of its value as {@code value}.
 *
 * <pre>{@code
 * Heatmap.heatmap(
 *         List.of("08:00", "09:00", "10:00"),
 *         List.of(new Heatmap.Row("Mon", 0, 15, 24), new Heatmap.Row("Tue", 8, 21, 17)))
 *     .label("Queries per hour")
 *     .h(140)
 * }</pre>
 */
public final class Heatmap {

  private Heatmap() {}

  /**
   * One named row in column order. Absent, null and nonfinite values are missing. Values past
   * the last column are ignored.
   *
   * @param name the row label
   * @param values one value per column
   */
  public record Row(String name, List<Double> values) {

    public Row {
      Objects.requireNonNull(name, "name");
      values = values.stream().toList();
    }

    /** A row of plain values. */
    public Row(String name, double... values) {
      this(name, DoubleStream.of(values).boxed().toList());
    }

    private double value(int index) {
      Double value = index < values.size() ? values.get(index) : null;
      return value == null ? Double.NaN : value;
    }
  }

  /** The color scale and how to write its values. */
  public static final class Options {
    private Charts.Scale range;
    private DoubleFunction<String> format = Ticks::plain;

    private Options() {}

    /**
     * Fixes the legend's endpoints. Values outside the range take the nearest end's color and
     * keep their actual value in the tooltip.
     *
     * @throws IllegalArgumentException unless both endpoints are finite and {@code min < max}
     */
    public Options range(double min, double max) {
      if (!(Double.isFinite(min) && Double.isFinite(max) && min < max)) {
        throw new IllegalArgumentException("range must be finite and min < max");
      }
      range = new Charts.Scale(min, max);
      return this;
    }

    /** Writes the legend and cell values. Only finite values reach the formatter. */
    public Options format(DoubleFunction<String> format) {
      this.format = Objects.requireNonNull(format, "format");
      return this;
    }
  }

  /** Default options: automatic range and plain numbers. */
  public static Options options() {
    return new Options();
  }

  /** A heatmap with default {@link #options()}. */
  public static El heatmap(List<String> columns, List<Row> rows) {
    return heatmap(columns, rows, options());
  }

  /**
   * A heatmap with a label above each column and beside each row. With no finite value to
   * show, the chart displays {@link Texts#noData}.
   *
   * @param columns column labels from left to right
   * @param rows rows from top to bottom
   * @param options range and value format
   */
  public static El heatmap(List<String> columns, List<Row> rows, Options options) {
    Objects.requireNonNull(options, "options");
    List<String> headings = List.copyOf(columns);
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    El chart = col().role("figure").wFull().hFull().minSize(0, 0).clip();
    var values = rows.stream()
        .flatMap(row -> row.values().stream().limit(headings.size()))
        .filter(Objects::nonNull)
        .mapToDouble(Double::doubleValue)
        .filter(Double::isFinite)
        .summaryStatistics();
    if (values.getCount() == 0) {
      return chart.child(el().grow(1).center().child(label(theme, texts.noData())));
    }

    Charts.Scale range =
        options.range != null ? options.range : new Charts.Scale(values.getMin(), values.getMax());
    Ramp ramp = new Ramp(range, theme.border().subtle(), theme.chart().color(0));
    boolean missing = values.getCount() < (long) rows.size() * headings.size();

    El names = col().shrink(0).minSize(0, 0).gap(theme.space().xs());
    names.style().maxWidth = Len.percent(1 / 3f);
    El plot = col()
        .key("plot")
        .grow(1)
        .basis(0)
        .minSize(0, 0)
        .gap(theme.space().xs())
        .scrollBoth()
        .scrollbars(theme.scrollbars());
    plot.style().overflowY = Style.Overflow.HIDDEN;
    // Keep the last row clear of the scrollbar in the space above the legend.
    names.style().paddingBottom =
        plot.style().paddingBottom = Len.px(theme.scrollbars().strip());
    El titles = row().key("columns").shrink(0).gap(theme.space().xs());
    float columnWidth = theme.size().controlSmall();
    float height = 0;
    for (String column : headings) {
      El title = label(theme, column).grow(1).basis(0).textAlign(Style.Align.CENTER);
      columnWidth = Math.max(columnWidth, TextSizing.natural(title));
      height = Math.max(height, Charts.lineHeight(title));
      titles.child(title);
    }
    // Leave room for short headings before scrolling. Long ones can still ellipsize.
    float width = headings.size()
            * Math.min(columnWidth, theme.size().controlLarge() + theme.space().s())
        + (headings.size() - 1) * theme.space().xs();
    plot.child(titles.minSize(width, 0));
    names.child(el().h(height).shrink(0));
    int index = 0;
    for (Row data : rows) {
      names.child(row()
          .grow(1)
          .basis(0)
          .minSize(0, 0)
          .clip()
          .align(Style.Align.CENTER)
          .justify(Style.Content.END)
          .child(label(theme, data.name())));
      El cells = row().grow(1).basis(0).minSize(width, 0).gap(theme.space().xs());
      for (int column = 0; column < headings.size(); column++) {
        String name = texts.heatmapCell(data.name(), headings.get(column));
        double value = data.value(column);
        String written = Double.isFinite(value) ? options.format.apply(value) : texts.noData();
        cells.child(ramp.cell(theme, "cell-" + index + "-" + column, name, value, written));
      }
      plot.child(cells);
      index++;
    }
    return chart
        .child(row().grow(1).basis(0).minSize(0, 0).gap(theme.space().m()).children(names, plot))
        .child(ramp.legend(theme, options.format, missing ? texts.noData() : null));
  }

  private static El label(Theme theme, String text) {
    return Tooltip.whenShortened(Charts.label(theme, text).minSize(0, 0).ellipsis(), text);
  }

  private static Background hatch(Theme theme) {
    return Background.stripes(
        theme.border().track(), theme.size().stroke(), theme.space().s(), -45);
  }

  private record Ramp(Charts.Scale range, int low, int high) {

    int color(double value) {
      double t = range.min() == range.max() ? 0.5 : range.at(value);
      // The same smoothstep as the legend's Background.linear.
      return Colors.mix(low, high, t * t * (3 - 2 * t));
    }

    El cell(Theme theme, String key, String name, double value, String written) {
      El cell = el().key(key)
          .grow(1)
          .basis(0)
          .minSize(0, 0)
          .radius(theme.radius().small())
          .label(name)
          .value(written);
      if (Double.isFinite(value)) {
        cell.fill(color(value));
      } else {
        cell.background(hatch(theme));
      }
      return Tooltip.tooltip(cell, name, Tooltip.options().description(written));
    }

    El legend(Theme theme, DoubleFunction<String> format, String missing) {
      El legend = row()
          .key("legend")
          .shrink(0)
          .align(Style.Align.CENTER)
          .gap(theme.space().s());
      El first = label(theme, format.apply(range.min()));
      if (range.min() == range.max()) {
        legend.children(Charts.swatch(theme, color(range.min())), first);
      } else {
        El strip = el().grow(1)
            .h(theme.space().m())
            .radius(theme.space().xs())
            .minSize(theme.space().l(), 0)
            .background(Background.linear(Len.ZERO, Len.ZERO, Len.percent(1), Len.ZERO, low, high));
        legend.children(first, strip, label(theme, format.apply(range.max())));
      }
      if (missing != null) {
        El swatch =
            Charts.swatch(theme, Colors.TRANSPARENT).w(theme.space().l()).background(hatch(theme));
        swatch.style().marginLeft = Len.px(theme.space().m());
        legend.children(swatch, label(theme, missing));
      }
      return legend;
    }
  }
}
