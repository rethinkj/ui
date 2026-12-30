package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Segment;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * A rotary control for a stepped value. A pointer shows the position on a three-quarter turn
 * and the accent marks the distance from the {@link ValueRange#origin() origin}. Drag up to
 * increase, down to decrease. A press alone leaves the value in place. Holding Shift slows
 * the movement tenfold, even partway through a drag. Escape restores the previous value.
 *
 * <p>Arrow keys move a step, Page Up and Page Down ten steps, Home and End go to the ends.
 * A double press or Delete returns to the origin. A knob is one Tab stop, with {@code role=slider}
 * and the formatted value in a tree dump. A null change handler disables it.
 */
public final class Knob {
  private static final float START = 0.625f;
  private static final float SWEEP = 0.75f;

  private Knob() {}

  /** Appearance and gesture reporting for a knob. */
  public static final class Options {
    private boolean ticks;
    private boolean compact;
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

    /** Shows twelve equal divisions around the dial. They do not change the step. */
    public Options ticks() {
      ticks = true;
      return this;
    }

    /** Uses the diameter of a large control, for a row of closely spaced knobs. */
    public Options compact() {
      compact = true;
      return this;
    }

    /** Shows the formatted value in tabular figures under the dial and in the tree dump. */
    public Options readout(DoubleFunction<String> format) {
      this.readout = Objects.requireNonNull(format, "format");
      return this;
    }

    /**
     * Groups changes for one drag, for example for undo. Called with START before the first
     * change, then END after the last, or CANCEL after restoring the old value.
     */
    public Options onGesture(Consumer<Drag.Phase> handler) {
      gesture = handler;
      return this;
    }
  }

  /** A plain dial without tick marks. */
  public static Options options() {
    return new Options();
  }

  /** A knob with default {@link #options()}. */
  public static El knob(double value, ValueRange range, DoubleConsumer onChange) {
    return knob(value, range, onChange, options());
  }

  /** A knob bound to a prop with default {@link #options()}. */
  public static El knob(Prop<Double> value, ValueRange range) {
    return knob(value, range, options());
  }

  /** A read-only prop disables the knob. A null value shows the minimum. */
  public static El knob(Prop<Double> value, ValueRange range, Options options) {
    Double now = value.get();
    El knob =
        knob(now == null ? range.min() : now, range, value.writes() ? value::set : null, options);
    return Prop.shown(Theme.CURRENT.get(), knob, value);
  }

  /**
   * @param value the app's value, clamped to the range, NaN shown at the minimum
   * @param range the scale, step and reset value
   * @param onChange told the new value, or null to disable the knob
   * @param options appearance, value format and gesture handler
   */
  public static El knob(double value, ValueRange range, DoubleConsumer onChange, Options options) {
    Theme theme = Theme.CURRENT.get();
    double shown = Double.isNaN(value) ? range.min() : Math.clamp(value, range.min(), range.max());
    double position = range.position(shown);
    double origin = range.position(range.origin());
    boolean enabled = onChange != null;
    float side =
        theme.size().controlLarge() + (options.compact ? 0 : theme.space().xl());
    float inset = options.ticks ? theme.space().s() : 0;
    float width = options.ticks || options.compact
        ? theme.size().indicator()
        : theme.space().s();
    int ink = enabled ? theme.text().primary() : theme.text().disabled();
    El track = ring(side, inset, width, theme.border().divider()).arc(START, SWEEP);
    El active = ring(
            side, inset, width, enabled ? theme.accent().edge() : theme.text().disabled())
        .arc(turn(Math.min(position, origin)), (float) (SWEEP * Math.abs(position - origin)));
    float diameter = side - 2 * (inset + width + theme.space().xs());
    El cap = el().size(diameter, diameter)
        .radius(diameter / 2)
        .fill(enabled ? theme.surface().raised() : theme.surface().band())
        .border(theme.size().stroke(), theme.border().control())
        .segments(radial(
            diameter, position, diameter / 6, diameter * 0.4f, theme.size().indicator(), ink));
    El dial =
        el().size(side, side).shrink(0).radius(side / 2).center().children(track, active, cap);
    if (options.ticks) {
      dial.segments(ticks(theme, side, enabled));
    }
    El knob = ValueControl.control(dial, theme, shown, range, options.readout, enabled);
    if (!enabled) {
      return knob;
    }
    return new ValueControl(
            shown, range, onChange, options.gesture, drag -> theme.size().field())
        .bind(knob, theme, cap, options.coalesce);
  }

  private static El ring(float side, float inset, float width, int color) {
    float diameter = side - 2 * inset;
    return el().absolute(inset, inset)
        .size(diameter, diameter)
        .radius(diameter / 2)
        .border(width, color);
  }

  private static float turn(double position) {
    return (float) (START + position * SWEEP);
  }

  private static List<Segment> ticks(Theme theme, float side, boolean enabled) {
    List<Segment> marks = new ArrayList<>();
    float radius = side / 2;
    float stroke = theme.size().stroke();
    for (int i = 0; i <= 12; i++) {
      boolean major = i % 3 == 0;
      int ink = major && enabled ? theme.text().muted() : theme.border().strong();
      float length = major ? theme.space().s() - stroke : theme.size().indicator();
      marks.add(radial(side, i / 12.0, radius - length, radius, stroke, ink));
    }
    return marks;
  }

  private static Segment radial(
      float side, double at, float inner, float outer, float width, int ink) {
    double angle = turn(at) * Math.TAU;
    float dx = (float) Math.sin(angle);
    float dy = -(float) Math.cos(angle);
    float center = side / 2;
    return new Segment(
        center + inner * dx,
        center + inner * dy,
        center + outer * dx,
        center + outer * dy,
        width,
        ink);
  }
}
