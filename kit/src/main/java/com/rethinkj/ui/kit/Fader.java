package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * A vertical control whose thumb follows a drag from wherever it begins. Up increases the value.
 * Pressing the track never jumps to a new setting. Shift slows movement tenfold, Escape restores
 * the value at the press, and a double press or Delete returns to the {@link ValueRange#origin()
 * origin}. Arrows move by a step, Page Up and Page Down by ten steps, Home and End to the ends.
 *
 * <p>Set the height with {@link El#h} or {@link El#hFull}. By default the fader is as tall as
 * {@link Theme.Sizes#field}. It is one Tab stop with {@code role=slider} and the value in a tree
 * dump. The thumb's key is {@code thumb}.
 */
public final class Fader {
  private Fader() {}

  /** Tick labels, value readout and gesture reporting for a fader. */
  public static final class Options {
    private DoubleFunction<String> scale;
    private DoubleFunction<String> readout;
    private Consumer<Drag.Phase> gesture;
    private boolean coalesce;

    private Options() {}

    /**
     * Reports at most one value per run of consecutive drag moves in a frame. Every movement
     * still counts, including reversals and fine adjustments with Shift. Other input and queued tasks end
     * a run. Leave this off to record every change, for example for automation.
     */
    public Options coalesceDragChanges() {
      coalesce = true;
      return this;
    }

    /** Labels the scale stops alongside the track with plain numbers. */
    public Options scale() {
      return scale(Ticks::plain);
    }

    /** Labels each stop with the given format. Leave room for one line per stop. */
    public Options scale(DoubleFunction<String> format) {
      this.scale = Objects.requireNonNull(format, "format");
      return this;
    }

    /** Shows the formatted value under the track in tabular figures and in the tree dump. */
    public Options readout(DoubleFunction<String> format) {
      this.readout = Objects.requireNonNull(format, "format");
      return this;
    }

    /** Reports START and then END or CANCEL, enclosing the value changes of one drag. */
    public Options onGesture(Consumer<Drag.Phase> handler) {
      gesture = handler;
      return this;
    }
  }

  /** A fader without labels or a readout. */
  public static Options options() {
    return new Options();
  }

  /** A fader with default {@link #options()}. */
  public static El fader(double value, ValueRange range, DoubleConsumer onChange) {
    return fader(value, range, onChange, options());
  }

  /** A fader bound to a prop with default {@link #options()}. */
  public static El fader(Prop<Double> value, ValueRange range) {
    return fader(value, range, options());
  }

  /** A read-only prop disables the fader. A null value shows the minimum. */
  public static El fader(Prop<Double> value, ValueRange range, Options options) {
    Double now = value.get();
    El fader =
        fader(now == null ? range.min() : now, range, value.writes() ? value::set : null, options);
    return Prop.shown(Theme.CURRENT.get(), fader, value);
  }

  /**
   * @param value the app's value, clamped to the range, NaN shown at the minimum
   * @param range the scale, step and reset value
   * @param onChange told the new value, or null to disable the fader
   * @param options labels, value format and gesture handler
   */
  public static El fader(double value, ValueRange range, DoubleConsumer onChange, Options options) {
    Theme theme = Theme.CURRENT.get();
    double shown = Double.isNaN(value) ? range.min() : Math.clamp(value, range.min(), range.max());
    boolean enabled = onChange != null;
    float height = theme.size().controlSmall();
    float width = theme.size().control();
    float railWidth = width + theme.space().xl();
    double[] stops = range.stops();
    El thumb = thumb(theme, width, height, enabled);
    thumb.absolute((railWidth - width) / 2, 0);
    thumb.style().top = Len.percent((float) (1 - range.position(shown)));
    thumb.style().marginTop = Len.px(-height / 2);
    El rail = el().w(railWidth)
        .shrink(0)
        .segments(
            ticks(theme, railWidth, stops.length - 1, range.position(range.origin()), enabled))
        .segmentSpace(railWidth, 1)
        .child(slot(theme, railWidth))
        .child(thumb);
    El body = El.row()
        .justify(Style.Content.CENTER)
        .gap(theme.space().s())
        .radius(theme.radius().medium())
        .padding(height / 2, 0);
    if (options.scale != null) {
      body.child(labels(theme, options.scale, stops, enabled));
    }
    body.child(rail);
    if (options.readout != null) {
      body.grow(1).basis(0);
    }
    El fader = ValueControl.control(body, theme, shown, range, options.readout, enabled)
        .h(theme.size().field());
    fader.style().width = Len.FIT_CONTENT;
    if (!enabled) {
      return fader;
    }
    return new ValueControl(
            shown,
            range,
            onChange,
            options.gesture,
            drag -> Float.isNaN(drag.height())
                ? rail.height()
                : drag.height() - (fader.height() - rail.height()))
        .followTrack()
        .bind(fader, theme, thumb, options.coalesce);
  }

  private static El thumb(Theme theme, float width, float height, boolean enabled) {
    float stroke = theme.size().stroke();
    int edge = enabled ? theme.border().strong() : theme.border().divider();
    int mark = enabled ? theme.accent().edge() : theme.text().disabled();
    return el().key("thumb")
        .size(width, height)
        .radius(theme.radius().small())
        .fill(enabled ? theme.surface().raised() : theme.surface().band())
        .border(stroke, edge)
        .center()
        .child(el().wFull().h(theme.size().indicator()).fill(mark));
  }

  private static El slot(Theme theme, float width) {
    float slot = theme.space().s() + theme.space().xs();
    El line = el().absolute((width - slot) / 2, -slot / 2)
        .w(slot)
        .radius(slot / 2)
        .fill(theme.surface().input())
        .border(theme.size().stroke(), theme.border().strong());
    line.style().bottom = Len.px(-slot / 2);
    return line;
  }

  private static List<Segment> ticks(
      Theme theme, float width, int intervals, double origin, boolean enabled) {
    List<Segment> marks = new ArrayList<>();
    int divisions = intervals == 1 ? 20 : intervals * 4;
    for (int i = 0; i <= divisions; i++) {
      float at = (float) i / divisions;
      boolean major = i % (intervals == 1 ? 5 : 4) == 0;
      float length = major ? theme.space().m() : theme.space().s();
      int ink = major && enabled ? theme.text().muted() : theme.border().strong();
      mark(marks, at, width, length, theme.size().stroke(), ink);
    }
    if (enabled) {
      mark(
          marks,
          (float) (1 - origin),
          width,
          theme.space().l(),
          theme.size().indicator(),
          theme.accent().edge());
    }
    return marks;
  }

  private static void mark(
      List<Segment> marks, float y, float width, float length, float stroke, int ink) {
    marks.add(new Segment(0, y, length, y, stroke, ink));
    marks.add(new Segment(width - length, y, width, y, stroke, ink));
  }

  private static El labels(
      Theme theme, DoubleFunction<String> format, double[] stops, boolean enabled) {
    El scale = el().shrink(0);
    float width = 0;
    for (int i = 0; i < stops.length; i++) {
      El label = Charts.label(theme, format.apply(stops[i]));
      if (!enabled) {
        label.color(theme.text().disabled());
      }
      width = Math.max(width, TextSizing.natural(label));
      label.style().position = Style.Position.ABSOLUTE;
      label.style().top = Len.percent(1 - (float) i / (stops.length - 1));
      label.style().right = Len.ZERO;
      label.style().marginTop = Len.px(-Charts.lineHeight(label) / 2);
      scale.child(label);
    }
    return scale.w((float) Math.ceil(width));
  }
}
