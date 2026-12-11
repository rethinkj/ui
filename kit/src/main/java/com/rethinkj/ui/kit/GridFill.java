package com.rethinkj.ui.kit;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.IntToDoubleFunction;

/** A numeric background behind a grid column's ordinary cells. Values come from the app. */
public final class GridFill {

  /** How distance from zero (or the nearer end of a one-sided range) maps to intensity or length. */
  public enum Scale {
    LINEAR,
    SQRT,
    LOG
  }

  private final IntToDoubleFunction values;
  private final Charts.Scale range;
  private final boolean bars;
  private Scale scale = Scale.LINEAR;
  private Integer color;
  private Integer low;
  private float intensity = Float.NaN;
  private final TreeMap<Double, Integer> thresholds = new TreeMap<>();

  private GridFill(IntToDoubleFunction values, double min, double max, boolean bars) {
    if (!(Double.isFinite(min) && Double.isFinite(max) && min < max)) {
      throw new IllegalArgumentException("range must be finite and min < max");
    }
    this.values = Objects.requireNonNull(values, "values");
    this.range = new Charts.Scale(min, max);
    this.bars = bars;
  }

  /** Shades the cell more strongly for larger magnitudes. Nonfinite values leave it plain. */
  public static GridFill heatmap(IntToDoubleFunction values, double min, double max) {
    return new GridFill(values, min, max, false);
  }

  /** Draws a bar from zero to the value. Both are clamped to the range. */
  public static GridFill bars(IntToDoubleFunction values, double min, double max) {
    return new GridFill(values, min, max, true);
  }

  /** Sets the color for both signs. The default uses chart colors zero and one. */
  public GridFill color(int argb) {
    color = argb;
    low = null;
    return this;
  }

  /** Interpolates the color across the range, from the minimum to the maximum. */
  public GridFill gradient(int from, int to) {
    low = from;
    color = to;
    return this;
  }

  /** Overrides the color at or above this value. The highest applicable threshold wins. */
  public GridFill threshold(double at, int argb) {
    if (!Double.isFinite(at)) {
      throw new IllegalArgumentException("threshold must be finite");
    }
    thresholds.put(at, argb);
    return this;
  }

  /** Maximum opacity from 0 to 1, reduced for contrast and selection. Defaults to the chart area's. */
  public GridFill intensity(float opacity) {
    if (!(opacity >= 0 && opacity <= 1)) {
      throw new IllegalArgumentException("intensity must be in [0, 1]");
    }
    intensity = opacity;
    return this;
  }

  /** Sets the scale for each side of zero. Linear by default. */
  public GridFill scale(Scale scale) {
    this.scale = Objects.requireNonNull(scale, "scale");
    return this;
  }

  void draw(Theme theme, El cell, int row, int base, boolean selected) {
    double value = values.applyAsDouble(row);
    if (!Double.isFinite(value)) {
      return;
    }
    double zero = range.at(0);
    double at = range.at(value);
    if (at == zero) {
      return;
    }
    double side = at < zero ? -zero : 1 - zero;
    double share = (at - zero) / side;
    double amount = switch (scale) {
      case LINEAR -> share;
      case SQRT -> Math.sqrt(share);
      case LOG -> Math.log1p(share * 99) / Math.log(100);
    };
    var override = thresholds.floorEntry(value);
    int ink = override != null
        ? override.getValue()
        : color == null
            ? theme.chart().color(value < 0 ? 1 : 0)
            : low == null ? color : Colors.mix(low, color, at);
    float alpha = Float.isNaN(intensity) ? theme.chart().area() : intensity;
    alpha *= (bars ? 1 : (float) amount) * (selected ? 0.5f : 1);
    int hover = Colors.over(base, theme.surface().hover());
    int text = theme.text().primary();
    int fill = Colors.alpha(ink, alpha);
    while (Colors.alpha(fill) > 0
        && (Colors.contrast(text, Colors.over(base, fill)) < 4.5
            || Colors.contrast(text, Colors.over(hover, fill)) < 4.5)) {
      alpha *= 0.75f;
      fill = Colors.alpha(ink, alpha);
    }
    El tint = El.el().key(bars ? "bar" : "heat").fill(fill).inert();
    Style style = tint.style();
    style.position = Style.Position.ABSOLUTE;
    float end = (float) (zero + side * amount);
    style.left = bars ? Len.percent(Math.min((float) zero, end)) : Len.ZERO;
    style.right = bars ? Len.percent(1 - Math.max((float) zero, end)) : Len.ZERO;
    style.top = style.bottom = bars ? Len.px(theme.space().xs()) : Len.ZERO;
    cell.child(tint);
  }
}
