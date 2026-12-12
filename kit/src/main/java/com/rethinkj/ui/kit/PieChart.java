package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.DoubleFunction;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

/**
 * A pie or donut of named values. Each positive, finite value gets its share of a turn, clockwise
 * from the top in list order. With none, the chart shows {@link Texts#noData}. The legend and
 * slices share the colors of {@link Theme#chart}. Hover over a slice for its name, value and share.
 * Only a chart with {@link Options#select} takes focus.
 *
 * <p>The chart fills its parent. Give it a height where its parent has none. In a tree dump it is
 * {@code role=figure} with its {@link El#label label}, each slice {@code #slice-<index>} with its
 * name as {@code label} and its formatted value and percentage as {@code value}.
 *
 * <pre>{@code
 * PieChart.pieChart(
 *         List.of(new PieChart.Slice("Reads", 75), new PieChart.Slice("Writes", 25)),
 *         PieChart.options().innerRadius(0.6).center(Label.label("100")))
 *     .label("Queries")
 *     .h(240)
 * }</pre>
 */
public final class PieChart {

  private PieChart() {}

  /**
   * One part of the whole. Its index in the input list determines its color and selection, even
   * when a slice before it is omitted.
   *
   * @param name label in the legend and tooltip
   * @param value amount, omitted unless positive and finite
   * @param color ARGB color over the panel surface, or null for {@link Theme.Chart#color(int)}
   */
  public record Slice(String name, double value, Integer color) {
    public Slice {
      Objects.requireNonNull(name, "name");
    }

    /** A slice in its chart color. */
    public Slice(String name, double value) {
      this(name, value, null);
    }

    /** This slice and its legend entry in a particular color. */
    public Slice color(int argb) {
      return new Slice(name, value, argb);
    }

    private boolean visible() {
      return value > 0 && Double.isFinite(value);
    }
  }

  /** How to draw and choose slices. */
  public static final class Options {
    private float innerRadius;
    private El center;
    private DoubleFunction<String> format = Ticks::plain;
    private int selected = -1;
    private IntConsumer onSelect;

    private Options() {}

    /**
     * The hole's radius as a fraction of the outer radius. Zero (the default) draws a pie.
     *
     * @throws IllegalArgumentException unless the fraction is in [0, 1)
     */
    public Options innerRadius(double fraction) {
      if (!(fraction >= 0 && fraction < 1)) {
        throw new IllegalArgumentException("inner radius must be in [0, 1): " + fraction);
      }
      innerRadius = (float) fraction;
      return this;
    }

    /** Content centered in the hole and clipped to it. Ignored for a pie. */
    public Options center(El content) {
      center = content;
      return this;
    }

    /** Writes the value in the legend, tooltips and tree entries. Plain numbers by default. */
    public Options format(DoubleFunction<String> format) {
      this.format = Objects.requireNonNull(format, "format");
      return this;
    }

    /**
     * Makes the chart one Tab stop. A click chooses a slice, arrows wrap among the visible
     * slices, Home and End go to the ends, and Enter or Space chooses the first if none is
     * selected. Supply the zero-based list index on each build, or -1 for none. Only a user
     * change calls the handler.
     */
    public Options select(int selected, IntConsumer onSelect) {
      this.selected = selected;
      this.onSelect = Objects.requireNonNull(onSelect, "onSelect");
      return this;
    }

    private void choose(int index) {
      if (index != selected) {
        onSelect.accept(index);
      }
    }
  }

  /** Default options for a read-only pie. */
  public static Options options() {
    return new Options();
  }

  /** A pie with default {@link #options()}. */
  public static El pieChart(List<Slice> slices) {
    return pieChart(slices, options());
  }

  /** A pie or donut, with a legend above the circle. */
  public static El pieChart(List<Slice> slices, Options options) {
    Objects.requireNonNull(options, "options");
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    El chart =
        col().role("figure").wFull().hFull().minSize(0, 0).gap(theme.space().s());
    List<Part> parts = parts(theme, texts, slices, options);
    if (parts.isEmpty()) {
      return chart.child(el().grow(1).center().child(Charts.label(theme, texts.noData())));
    }
    List<Integer> indexes = parts.stream().map(Part::index).toList();
    if (options.onSelect != null) {
      keys(theme, chart, indexes, options);
    }
    chart.child(Charts.legend(
        theme,
        parts.stream().map(part -> part.name + "\n" + part.value).toList(),
        i -> parts.get(i).color));

    // Replace the stack together when slices appear or disappear or a pie becomes a ring.
    // An exiting slice would otherwise cover a new one, and a fading fill would cover the hole.
    String shape = options.innerRadius == 0 ? "pie-" : "donut-";
    String stack =
        indexes.stream().map(String::valueOf).collect(Collectors.joining("-", shape, ""));
    El plot = el().key(stack).center();
    Style square = plot.style();
    square.position = Style.Position.ABSOLUTE;
    square.left = Len.ZERO;
    square.right = Len.ZERO;
    square.marginLeft = Len.AUTO;
    square.marginRight = Len.AUTO;
    square.maxHeight = Len.percent(1);
    square.aspectRatio = 1;

    // Each arc starts at twelve. Earlier slices cover later ones up to their shared boundary,
    // so only sweeps spring, and hitArc follows exactly the same boundary as it moves.
    for (Part part : parts.reversed()) {
      addSlice(theme, plot, part, options);
    }
    if (options.innerRadius > 0) {
      El hole = el().key("center").center().radius(Float.MAX_VALUE).clip().child(options.center);
      hole.style().width = Len.percent(options.innerRadius);
      hole.style().height = Len.percent(options.innerRadius);
      plot.child(hole);
    }
    return chart.child(row().key("plot").grow(1).basis(0).minSize(0, 0).center().child(plot));
  }

  private static void keys(Theme theme, El chart, List<Integer> indexes, Options options) {
    int selected = indexes.indexOf(options.selected);
    chart
        .focusable()
        .focusRing(theme.accent().edge())
        .focusRingGap(theme.size().ringGap())
        .onKey(key -> {
          int next = key.modifiers() == 0 && key.name().equals("Enter")
              ? Math.max(selected, 0)
              : Radio.next(key, indexes.size(), selected);
          if (next < 0) {
            return false;
          }
          options.choose(indexes.get(next));
          return true;
        });
  }

  private static void addSlice(Theme theme, El plot, Part part, Options options) {
    El mark = arc(theme, part.end)
        .key("slice-" + part.index)
        .label(part.name)
        .value(part.value)
        .hitArc();
    int hover = Colors.over(part.color, theme.surface().hover());
    if (options.innerRadius == 0) {
      mark.fill(part.color).whenHovered(e -> e.fill(hover));
    } else {
      mark.borderColors(part.color, part.color, part.color, part.color)
          .whenHovered(e -> e.borderColors(hover, hover, hover, hover));
      Style ring = mark.style();
      Len width = Len.percent((1 - options.innerRadius) / 2);
      ring.borderLeft = width;
      ring.borderRight = width;
      ring.borderTop = width;
      ring.borderBottom = width;
    }
    plot.child(Tooltip.tooltip(mark, part.name, Tooltip.options().description(part.value)));
    if (options.onSelect != null) {
      boolean selected = options.selected == part.index;
      mark.role("button")
          .selected(selected)
          .cursor(Cursor.POINTER)
          .onPress(() -> options.choose(part.index));
      // Keep the rim on the same sweep even when selection changes during a transition.
      plot.child(arc(theme, part.end)
          .inert()
          .border(
              theme.size().indicator(), selected ? theme.text().primary() : Colors.TRANSPARENT));
    }
  }

  private static El arc(Theme theme, float end) {
    return el().absolute(0, 0)
        .wFull()
        .hFull()
        .radius(Float.MAX_VALUE)
        .arc(0, end)
        .motion(theme.motion().move(), false);
  }

  private record Part(int index, String name, int color, String value, float end) {}

  /** Scale by the largest value before summing, so even two maximum doubles divide evenly. */
  private static List<Part> parts(Theme theme, Texts texts, List<Slice> slices, Options options) {
    double largest =
        slices.stream().filter(Slice::visible).mapToDouble(Slice::value).max().orElse(0);
    double total = slices.stream()
        .filter(Slice::visible)
        .mapToDouble(s -> s.value / largest)
        .sum();
    List<Part> parts = new ArrayList<>();
    double end = 0;
    for (int i = 0; i < slices.size(); i++) {
      Slice slice = slices.get(i);
      if (slice.visible()) {
        double share = slice.value / largest / total;
        end += share;
        int color = slice.color == null
            ? theme.chart().color(i)
            : Colors.over(theme.surface().panel(), slice.color);
        String value = texts.chartSlice(options.format.apply(slice.value), share);
        parts.add(new Part(i, slice.name, color, value, (float) end));
      }
    }
    return parts;
  }
}
