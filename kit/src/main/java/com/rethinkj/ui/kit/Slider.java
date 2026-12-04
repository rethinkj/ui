package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * A whole number between two ends, chosen by dragging a knob along a track. The part of the track
 * up to the knob is in the accent. Dragging puts the knob under the pointer, by steps; while the
 * slider has the focus, the arrow keys move it by a step, Page Up and Page Down by a tenth of the
 * range, and Home and End to the ends; Enter and Space do nothing. A press on the track puts the
 * knob there. The stops are {@code min} and every {@code step} after it: where the range is no
 * whole number of steps (0 to 10 by 3), the last stop is the last one before {@code max} (9),
 * which End and dragging to the end go to. The app keeps the number. It is {@link
 * Theme.Sizes#field} wide unless the view sets a width with {@code .w(...)}, and as high as a
 * control. In a tree dump it is {@code role=slider} with its number as {@code value}.
 *
 * <p>{@link Options} adds snap detents, a formatted value readout and leading or trailing slots
 * beside the track. Detents within {@code [min, max]} appear as subtle tick marks on the track and
 * need not lie on the step grid; pointer presses and drags within half the knob's width of a
 * detent snap to it, and Page Up and Page Down jump to the next or previous detent in that
 * direction (falling back to the usual page move when none lies ahead); on a detent, a key never
 * moves the number against its direction, so End leaves a detent at {@code max} beyond the last
 * stop there.
 * Arrow keys, Home and End stay as without detents. With slots or a readout the track is {@link
 * Theme.Sizes#field} wide and the slots add to it, unless the view sets a width; keys go to the
 * slider only while it has the focus itself, not a slot in it. The readout is as wide as the
 * widest of its texts at the value, {@code min} and the last stop; a format whose text in between
 * is wider than at both ends narrows the track while a drag goes on, which then follows the pointer
 * less closely.
 */
public final class Slider {

  private Slider() {}

  /** Optional snap detents, value readout and leading or trailing slots of a {@link Slider}. */
  public static final class Options {
    private int[] detents;
    private IntFunction<String> readout;
    private El leading;
    private El trailing;

    private Options() {}

    /**
     * Preset values drawn as subtle tick marks on the track with magnetic snapping; values outside
     * {@code [min, max]} are ignored, and a detent need not lie on the step grid.
     */
    public Options detents(int... values) {
      this.detents = values == null || values.length == 0 ? null : values.clone();
      return this;
    }

    /**
     * Shows a formatted value label beside the track in tabular figures; null for none.
     *
     * @param format turns the slider's current number into the text shown beside the track
     */
    public Options readout(IntFunction<String> format) {
      this.readout = format;
      return this;
    }

    /** An element shown before the track, such as an {@link Icon} or mute toggle; null for none. */
    public Options leading(El element) {
      this.leading = element;
      return this;
    }

    /** An element shown after the track and readout, such as a reset button; null for none. */
    public Options trailing(El element) {
      this.trailing = element;
      return this;
    }
  }

  /** Default options: no detents, no readout and no slots. */
  public static Options options() {
    return new Options();
  }

  /**
   * A slider of a {@link Prop} with default {@link #options()}; a null value shows as {@code min},
   * and a prop that cannot be written disables it.
   */
  public static El slider(Prop<Integer> value, int min, int max, int step) {
    return slider(value, min, max, step, options());
  }

  /**
   * A slider of a {@link Prop} with {@link Options}; a null value shows as {@code min}, and a prop
   * that cannot be written disables it.
   */
  public static El slider(Prop<Integer> value, int min, int max, int step, Options options) {
    Theme theme = Theme.CURRENT.get();
    Integer now = value.get();
    return Prop.shown(
        theme,
        slider(
            now == null ? min : now, min, max, step, value.writes() ? value::set : null, options),
        value);
  }

  /**
   * @param value the number, from the app's state, kept inside the range when drawn
   * @param step the distance between two numbers the slider stops at, from {@code min}
   * @param onChange told each new number; null disables the slider
   */
  public static El slider(int value, int min, int max, int step, IntConsumer onChange) {
    return slider(value, min, max, step, onChange, options());
  }

  /**
   * @param value the number, from the app's state, kept inside the range when drawn
   * @param step the distance between two numbers the slider stops at, from {@code min}
   * @param onChange told each new number; null disables the slider
   * @param options detents, value readout and leading or trailing slots
   */
  public static El slider(
      int value, int min, int max, int step, IntConsumer onChange, Options options) {
    Objects.requireNonNull(options, "options");
    Theme theme = Theme.CURRENT.get();
    if (min >= max || step < 1) {
      throw new IllegalArgumentException(
          "Needs min < max and a step of 1 or more, was " + min + ", " + max + ", " + step);
    }
    boolean enabled = onChange != null;
    int at = Math.clamp(value, min, max);
    long range = (long) max - min;
    float share = (float) ((double) ((long) at - min) / range);
    float knob = theme.size().checkbox();
    float track = 2 * theme.space().xs();
    int[] detents = validDetents(options.detents, min, max);
    // The rail runs between the knob's center at either end, so that shares of it place the knob
    // at any width.
    El done = el().h(track)
        .radius(track / 2)
        .fill(enabled ? theme.accent().color() : theme.border().divider())
        .motion(theme.motion().move());
    done.style().width = Len.percent(share);
    int fill = theme.surface().raised();
    El thumb = el().size(knob, knob)
        .radius(knob / 2)
        .fill(fill)
        .border(
            theme.size().stroke(),
            enabled ? theme.border().strong() : theme.border().divider())
        .motion(theme.motion().move());
    Style place = thumb.style();
    place.position = Style.Position.ABSOLUTE;
    place.left = Len.percent(share);
    place.top = Len.px((track - knob) / 2);
    place.marginLeft = Len.px(-knob / 2);
    El rail = el().h(track)
        .grow(1)
        .radius(track / 2)
        .fill(enabled ? theme.border().strong() : theme.border().divider())
        .child(done);
    if (detents != null) {
      float tickW = theme.size().stroke();
      float tickH = track + 2 * theme.space().xs();
      for (int detent : detents) {
        float detentShare = (float) ((double) ((long) detent - min) / range);
        int tickColor = !enabled
            ? theme.border().divider()
            : detent <= at ? theme.accent().color() : theme.border().strong();
        El tick = el().size(tickW, tickH).radius(tickW / 2).fill(tickColor);
        Style tickPlace = tick.style();
        tickPlace.position = Style.Position.ABSOLUTE;
        tickPlace.left = Len.percent(detentShare);
        tickPlace.top = Len.px((track - tickH) / 2);
        tickPlace.marginLeft = Len.px(-tickW * detentShare);
        rail.child(tick);
      }
    }
    rail.child(thumb);

    boolean hasExtras =
        options.leading != null || options.trailing != null || options.readout != null;
    El slider = row()
        .role("slider")
        .value(Integer.toString(value))
        .disabled(!enabled)
        .w(theme.size().field())
        .h(theme.size().control())
        .align(Style.Align.CENTER);
    El interactive;
    if (hasExtras) {
      // The track keeps the default width and the slots add to it, unless the view sets a width.
      slider.style().width = Len.FIT_CONTENT;
      El trackArea = row()
          .w(theme.size().field())
          .grow(1)
          .hFull()
          .minSize(knob, 0)
          .padding(0, knob / 2)
          .align(Style.Align.CENTER)
          .child(rail);
      slider.gap(theme.space().s()).radius(theme.radius().medium());
      if (options.leading != null) {
        slider.child(options.leading.shrink(0));
      }
      slider.child(trackArea);
      if (options.readout != null) {
        slider.child(
            readout(theme, options.readout, value, min, snap(max, min, max, step), enabled));
      }
      if (options.trailing != null) {
        slider.child(options.trailing.shrink(0));
      }
      interactive = trackArea;
    } else {
      slider.padding(0, knob / 2).radius(theme.size().control() / 2).child(rail);
      interactive = slider;
    }
    if (!enabled) {
      return slider;
    }
    long page = Math.max(step, range / 10 / step * step);
    double snapRadius = knob / 2.0;
    // The number reported last: a drag compares with it, not with the value it began with, so that
    // going back to that value reports it and two places in one step report one number.
    int[] last = {value};
    // Puts the knob at x of the track area as the frame the press or drag began in laid it out.
    DoubleConsumer put = x -> {
      double railX = x - rail.x();
      double railW = rail.width();
      int next = snapWithDetents(railX, railW, min, max, step, detents, snapRadius);
      if (next != last[0]) {
        last[0] = next;
        onChange.accept(next);
      }
    };
    interactive
        .cursor(Cursor.POINTER)
        .onPress((clicks, modifiers, x, y) -> {
          last[0] = value;
          put.accept(x);
        })
        .onDrag(d -> {
          if (d.phase() == Drag.Phase.START) {
            last[0] = value;
          }
          if (d.phase() != Drag.Phase.CANCEL && d.phase() != Drag.Phase.END) {
            put.accept(d.x());
          }
        })
        .whenHovered(e -> thumb.fill(over(fill, theme.surface().hover())))
        .whenPressed(e -> thumb
            .fill(over(fill, theme.surface().pressed()))
            .border(theme.size().stroke(), theme.accent().color()));
    return slider.focusable().keepFocus().focusRing(theme.accent().edge()).onKey(k -> {
      if (k.modifiers() != 0 || !slider.isFocused()) {
        return false; // a key for a focused slot is the slot's
      }
      if (k.name().equals("Enter") || k.name().equals("Space")) {
        return true; // taken, or they would press the middle of the track
      }
      int next;
      switch (k.name()) {
        case "ArrowLeft", "ArrowDown" -> next = snap((double) at - step, min, max, step);
        case "ArrowRight", "ArrowUp" -> next = snap((double) at + step, min, max, step);
        case "PageDown" -> {
          Integer detent = nextDetent(detents, at, -1);
          next = detent != null ? detent : snap((double) at - page, min, max, step);
        }
        case "PageUp" -> {
          Integer detent = nextDetent(detents, at, 1);
          next = detent != null ? detent : snap((double) at + page, min, max, step);
        }
        case "Home" -> next = snap((double) at - range, min, max, step);
        case "End" -> next = snap((double) at + range, min, max, step);
        default -> {
          return false;
        }
      }
      // On a detent, only in the key's direction: one above the last stop must not drop back to it.
      boolean onDetent = detents != null && Arrays.binarySearch(detents, at) >= 0;
      boolean up = switch (k.name()) {
        case "ArrowRight", "ArrowUp", "PageUp", "End" -> true;
        default -> false;
      };
      if (next != value && (!onDetent || (up ? next >= at : next <= at))) {
        onChange.accept(next);
      }
      return true;
    });
  }

  /** Formatted value readout in tabular figures, sized for the range so dragging does not shake. */
  private static El readout(
      Theme theme, IntFunction<String> format, int value, int min, int max, boolean enabled) {
    Theme.TextStyle style = theme.type().body();
    int color = enabled ? theme.text().muted() : theme.text().disabled();
    El shown = readoutText(style, color, formatted(format, value));
    float width = TextSizing.natural(shown);
    if (min != value) {
      width =
          Math.max(width, TextSizing.natural(readoutText(style, color, formatted(format, min))));
    }
    if (max != value && max != min) {
      width =
          Math.max(width, TextSizing.natural(readoutText(style, color, formatted(format, max))));
    }
    return shown.minSize((float) Math.ceil(width), 0).textAlign(Style.Align.END).shrink(0);
  }

  private static El readoutText(Theme.TextStyle style, int color, String text) {
    return El.text(text)
        .font(style.font().get())
        .fontSize(style.size())
        .fontFeatures("+tnum")
        .color(color);
  }

  private static String formatted(IntFunction<String> format, int value) {
    String text = format.apply(value);
    return text == null ? "" : text;
  }

  /** Sorted, distinct detents inside {@code [min, max]}, or null when none remain. */
  private static int[] validDetents(int[] raw, int min, int max) {
    if (raw == null || raw.length == 0) {
      return null;
    }
    int[] filtered =
        Arrays.stream(raw).filter(v -> v >= min && v <= max).distinct().sorted().toArray();
    return filtered.length == 0 ? null : filtered;
  }

  /** The nearest detent in {@code dir} ({@code +1} up, {@code -1} down) from {@code at}, or null. */
  private static Integer nextDetent(int[] detents, int at, int dir) {
    if (detents == null) {
      return null;
    }
    if (dir > 0) {
      for (int d : detents) {
        if (d > at) {
          return d;
        }
      }
    } else {
      for (int i = detents.length - 1; i >= 0; i--) {
        if (detents[i] < at) {
          return detents[i];
        }
      }
    }
    return null;
  }

  /**
   * The nearest detent within {@code radius} pixels of {@code railX}, or the usual step stop when
   * none is that close.
   */
  private static int snapWithDetents(
      double railX, double railW, int min, int max, int step, int[] detents, double radius) {
    long range = (long) max - min;
    if (detents != null && railW > 0) {
      int best = 0;
      double bestDist = Double.POSITIVE_INFINITY;
      for (int d : detents) {
        double dx = ((double) ((long) d - min) / range) * railW;
        double dist =
            (d == max && railX > railW) || (d == min && railX < 0) ? 0 : Math.abs(railX - dx);
        if (dist <= radius && dist < bestDist) {
          bestDist = dist;
          best = d;
        }
      }
      if (bestDist <= radius) {
        return best;
      }
    }
    double to = railW > 0 ? railX / railW : 0;
    return snap(min + to * range, min, max, step);
  }

  /** The stop nearest to {@code v}, inside the range. */
  private static int snap(double v, int min, int max, int step) {
    long stops = Math.round((Math.clamp(v, min, max) - min) / step);
    long snapped = min + stops * step;
    if (snapped > max) {
      snapped -= step; // the last stop before max when the range is no whole number of steps
    }
    return (int) snapped;
  }
}
