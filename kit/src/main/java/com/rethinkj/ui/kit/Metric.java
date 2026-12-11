package com.rethinkj.ui.kit;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.Objects;

/** A labeled, formatted figure with tabular digits and an optional history and comparison. */
public final class Metric {
  private Metric() {}

  /** How much space the figure takes. */
  public enum Variant {
    /** Label above the figure. */
    COMPACT,
    /** Everything on one line. */
    INLINE,
    /** A padded card. */
    TILE,
    /** A prominent figure without a card. */
    LARGE
  }

  /** Optional content of a metric. The app supplies all text, including signs and units. */
  public static final class Options {
    private Variant variant = Variant.COMPACT;
    private Integer color;
    private String secondary;
    private String trend;
    private Integer trendColor;
    private LineChart.Samples samples;
    private LineChart.SparkOptions spark;
    private boolean animate;

    private Options() {}

    /** Compact by default. */
    public Options variant(Variant variant) {
      this.variant = Objects.requireNonNull(variant, "variant");
      return this;
    }

    /** The figure's ARGB color. */
    public Options color(int argb) {
      color = argb;
      return this;
    }

    /** A muted second value, such as a capacity. */
    public Options secondary(String value) {
      secondary = value;
      return this;
    }

    /** A change with its own color, such as a signed percentage. */
    public Options trend(String change, int argb) {
      trend = change;
      trendColor = argb;
      return this;
    }

    /** A history beside the figure. */
    public Options sparkline(LineChart.Samples samples, LineChart.SparkOptions options) {
      this.samples = Objects.requireNonNull(samples, "samples");
      spark = Objects.requireNonNull(options, "options");
      return this;
    }

    /** Cross-fades changed figures with the theme's feedback spring. */
    public Options animate() {
      animate = true;
      return this;
    }
  }

  /** A compact metric with its label and figure alone. */
  public static Options options() {
    return new Options();
  }

  /** A compact metric. */
  public static El metric(String label, String value) {
    return metric(label, value, options());
  }

  /** A metric that takes no input. Label and value stay whole in the tree even when shortened. */
  public static El metric(String label, String value, Options options) {
    Objects.requireNonNull(label, "label");
    Objects.requireNonNull(value, "value");
    Theme theme = Theme.CURRENT.get();
    boolean inline = options.variant == Variant.INLINE;
    El line =
        El.row().align(Style.Align.CENTER).gap(theme.space().s()).minSize(0, 0).clip();
    El caption = Label.label(Label.Variant.SMALL, label).ellipsis().minSize(0, 0);
    El root = inline
        ? line.child(caption.shrink(2))
        : El.col().minSize(0, 0).gap(theme.space().xs()).children(caption, line);
    Label.Variant size = switch (options.variant) {
      case INLINE -> Label.Variant.STRONG;
      case COMPACT -> Label.Variant.SECTION;
      case TILE -> Label.Variant.TITLE;
      case LARGE -> Label.Variant.STAT;
    };
    El number = figure(theme, size, value, options.color).shrink(0);
    number.style().maxWidth = Len.percent(1);
    if (options.animate) {
      number.key("value-" + value).motion(theme.motion().feedback(), false);
    }
    line.child(number);
    if (options.secondary != null) {
      line.child(
          figure(theme, Label.Variant.SMALL, options.secondary, theme.text().muted()));
    }
    if (options.trend != null) {
      line.child(
          figure(theme, Label.Variant.SMALL, options.trend, options.trendColor).shrink(0));
    }
    if (options.samples != null) {
      line.child(LineChart.sparkline(options.samples, options.spark)
          .w(theme.size().controlSmall())
          .grow(1)
          .shrink(0));
    }
    if (options.variant == Variant.TILE) {
      root = Card.card(root).minSize(0, 0);
    }
    return root.role("group").label(label).value(value);
  }

  static El figure(Theme theme, Label.Variant size, String value, Integer color) {
    return Label.label(size, value)
        .fontFeatures("+tnum")
        .color(color == null ? theme.text().primary() : color)
        .ellipsis()
        .minSize(0, 0);
  }
}
