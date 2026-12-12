package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Measure;
import com.rethinkj.ui.Style;
import java.util.List;
import java.util.function.DoubleFunction;

/** Labels, axes, gridlines and legends shared by the charts. */
final class Charts {

  private Charts() {}

  /**
   * The labels of an axis's ticks, each placed at its tick: down the left of a plot, right-aligned
   * and centered on their gridlines ({@code down}), or along its bottom, centered on them.
   *
   * @param el the axis, as wide as its widest label down the left, as high as a line along the
   *     bottom
   * @param width the widest label
   * @param height the height of a line
   * @param first the width of the first label
   * @param last the width of the last label
   */
  record Axis(El el, float width, float height, float first, float last) {

    static Axis of(
        Theme theme,
        String key,
        Ticks ticks,
        Scale scale,
        DoubleFunction<String> format,
        boolean down) {
      El axis = El.el().key(key).shrink(0);
      float width = 0;
      float height = 0;
      float[] widths = new float[ticks.values().size()];
      for (int i = 0; i < widths.length; i++) {
        El value = label(theme, format.apply(ticks.values().get(i)));
        widths[i] = TextSizing.natural(value);
        width = Math.max(width, widths[i]);
        height = Math.max(height, lineHeight(value));
        axis.child(value);
      }
      for (int i = 0; i < widths.length; i++) {
        Style place = axis.children().get(i).style();
        place.position = Style.Position.ABSOLUTE;
        float at = (float) scale.at(ticks.values().get(i));
        if (down) {
          place.right = Len.ZERO;
          place.top = Len.percent(1 - at);
          place.marginTop = Len.px(-height / 2);
        } else {
          place.top = Len.ZERO;
          place.left = Len.percent(at);
          place.marginLeft = Len.px(-widths[i] / 2);
        }
      }
      if (down) {
        axis.w(width);
      } else {
        axis.wFull().h(height);
      }
      return new Axis(axis, width, height, widths[0], widths[widths.length - 1]);
    }
  }

  /** A numeric axis left of the plot and one below it, aligned with its inset drawing area. */
  static El axes(Theme theme, El chart, El plot, Axis ys, Axis xs, float inset) {
    float gap = theme.space().m();
    // the first x label, centered on the plot's left edge, reaches over the value axis
    float left = Math.max(ys.width(), xs.first() / 2 - gap - inset);
    ys.el().w(left).margin(inset, 0, inset, 0);
    El body = row().grow(1).basis(0).minSize(0, 0).gap(gap).child(ys.el()).child(plot);
    body.style().paddingTop = Len.px(Math.max(0, ys.height() / 2 - inset));
    El below = row()
        .padding(0, inset)
        .shrink(0)
        .child(el().w(left + gap).shrink(0))
        .child(xs.el().grow(1).basis(0).minSize(0, 0));
    below.style().marginTop = Len.px(theme.space().xs());
    chart.style().paddingRight = Len.px(Math.max(0, xs.last() / 2 - inset));
    return chart.child(body).child(below);
  }

  /** Where a value lies along an axis, from 0 at {@code min} to 1 at {@code max}, clamped. */
  record Scale(double min, double max) {

    double at(double value) {
      double span = max - min;
      if (Double.isFinite(span)) {
        // not halved, so that a span of the smallest doubles is not lost
        return (Math.clamp(value, min, max) - min) / span;
      }
      // halved, so that a range across all doubles does not overflow
      return Math.clamp((value / 2 - min / 2) / (max / 2 - min / 2), 0.0, 1.0);
    }

    /** The value at {@code share} of the way from {@code min} to {@code max}. */
    double along(double share) {
      double span = max - min;
      return Double.isFinite(span)
          ? min + share * span
          : (min / 2 + share * (max / 2 - min / 2)) * 2;
    }
  }

  /** A hairline across the plot at {@code at} along the value axis, centered on it. */
  static El line(Theme theme, double at, boolean horizontal, int color) {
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
  static El legend(Theme theme, List<String> names) {
    return legend(theme, names, theme.chart()::color);
  }

  static El legend(Theme theme, List<String> names, java.util.function.IntUnaryOperator colors) {
    El legend = row().key("legend").wrap().gap(theme.space().l()).shrink(0);
    legend.style().marginBottom = Len.px(theme.space().s());
    for (int i = 0; i < names.size(); i++) {
      legend.child(row()
          .align(Style.Align.CENTER)
          .gap(theme.space().s())
          .child(swatch(theme, colors.applyAsInt(i)))
          .child(label(theme, names.get(i))));
    }
    return legend;
  }

  /** The square of a series' color, as in the legend. */
  static El swatch(Theme theme, int color) {
    float side = theme.space().m();
    return el().size(side, side).shrink(0).radius(theme.space().xs()).fill(color);
  }

  /** A label of a chart: small, muted, with tabular figures. */
  static El label(Theme theme, String text) {
    Theme.TextStyle small = theme.type().small();
    return El.text(text)
        .font(small.font().get())
        .fontSize(small.size())
        .fontFeatures("+tnum")
        .color(theme.text().muted());
  }

  /** The height of a text element's line, shaped as {@link TextSizing#natural} shapes it. */
  static float lineHeight(El text) {
    return text.text()
        .measure(Float.NaN, Float.NaN, Measure.MAX_CONTENT, Measure.MAX_CONTENT)
        .height();
  }
}
