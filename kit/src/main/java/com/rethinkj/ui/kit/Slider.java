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
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * A whole number between two ends, chosen by pressing or dragging along a track. A narrow
 * handle sits in a gap in the track, with the part before it in the accent. The arrow keys move
 * the value by a step, Page Up and Page Down by a tenth of the range, and Home and End to the
 * ends. Enter and Space do nothing. The stops are {@code min} and every {@code step} after it.
 * If the range is not a whole number of steps (0 to 10 by 3), End and dragging to the end go
 * to the last stop before {@code max} (9). The app keeps the number. The slider is {@link
 * Theme.Sizes#field} wide unless the view sets a width with {@code .w(...)}, and as high as a
 * control. In a tree dump it is {@code role=slider} with its number as {@code value}.
 *
 * <p>{@link Options} adds snap detents, a formatted value readout and leading or trailing slots
 * beside the track. Detents within {@code [min, max]} appear as dots on the track and need
 * not lie on the step grid. A press or drag within half the theme's {@linkplain Theme.Sizes#checkbox
 * checkbox size} of a detent snaps to it. Page Up and Page Down jump to the next or previous
 * detent, falling back to the usual page move when none lies ahead. On a detent, a key never
 * moves the number against its direction, so End leaves a detent at {@code max} beyond the last
 * stop there.
 * Arrow keys, Home and End stay as without detents. With slots or a readout the track is {@link
 * Theme.Sizes#field} wide and the slots add to it, unless the view sets a width; keys go to the
 * slider only while it has the focus itself, not a slot in it. The readout is as wide as the
 * widest of its texts at the value, {@code min} and the last stop; a format whose text in between
 * is wider than at both ends may narrow the track during a drag, but the handle still follows the
 * pointer.
 */
public final class Slider {

  private Slider() {}

  /** Optional snap detents, value readout and leading or trailing slots of a {@link Slider}. */
  public static final class Options {
    private int[] detents = {};
    private IntFunction<String> readout;
    private El leading;
    private El trailing;

    private Options() {}

    /**
     * Preset values drawn as dots on the track. Values outside {@code [min, max]} are ignored,
     * and a detent need not lie on the step grid.
     */
    public Options detents(int... values) {
      this.detents = values == null ? new int[0] : values.clone();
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
    int[] detents = validDetents(options.detents, min, max);
    // Keep the travel and snap radius independent of the visible handle's width.
    float inset = theme.size().checkbox() / 2;
    float thickness = theme.space().s() + theme.space().xs();
    El handle = el().fill(enabled ? theme.accent().edge() : theme.text().disabled())
        .motion(theme.motion().move());
    placeHandle(
        handle,
        share,
        thickness,
        theme.space().s(),
        theme.size().checkbox() + theme.space().s());
    El rail = el().h(thickness)
        .grow(1)
        .children(track(theme, share, thickness, enabled, detents, min, range), handle);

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
          .minSize(2 * inset, 0)
          .padding(0, inset)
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
      slider.padding(0, inset).radius(theme.size().control() / 2).child(rail);
      interactive = slider;
    }
    if (!enabled) {
      return slider;
    }
    long page = Math.max(step, range / 10 / step * step);
    // The number reported last: a drag compares with it, not with the value it began with, so that
    // going back to that value reports it and two places in one step report one number.
    int[] last = {value};
    IntConsumer report = next -> {
      if (next != last[0]) {
        last[0] = next;
        onChange.accept(next);
      }
    };
    interactive
        .cursor(Cursor.POINTER)
        .onPress((clicks, modifiers, x, y) -> {
          last[0] = value;
          report.accept(
              snapWithDetents(x - rail.x(), rail.width(), min, max, step, detents, inset));
        })
        .onDrag(d -> {
          if (d.phase() == Drag.Phase.START) {
            last[0] = value;
          }
          if (d.phase() != Drag.Phase.CANCEL && d.phase() != Drag.Phase.END) {
            double railW = Float.isNaN(d.width())
                ? rail.width()
                : d.width() - (interactive.width() - rail.width());
            report.accept(snapWithDetents(d.x() - rail.x(), railW, min, max, step, detents, inset));
          }
        })
        .whenHovered(
            e -> handle.fill(over(theme.accent().edge(), theme.surface().hover())))
        .whenPressed(e -> {
          placeHandle(
              handle,
              share,
              thickness,
              thickness / 2,
              theme.size().checkbox() + theme.space().m());
          handle.fill(theme.text().primary());
        });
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
      boolean onDetent = Arrays.binarySearch(detents, at) >= 0;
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

  private static void placeHandle(El handle, float share, float track, float width, float height) {
    handle.size(width, height).radius(width / 2).absolute(0, (track - height) / 2);
    handle.style().left = Len.percent(share);
    handle.style().marginLeft = Len.px(-width / 2);
  }

  // Slide two full-length strips behind a rounded clip. Their inner ends stay the same distance
  // from the handle even as one disappears at the end of the range.
  private static El track(
      Theme theme,
      float share,
      float thickness,
      boolean enabled,
      int[] detents,
      int min,
      long range) {
    int disabled = theme.border().divider();
    El done = layer(theme, share - 1, -thickness)
        .radius(thickness / 2)
        .fill(enabled ? theme.accent().color() : disabled);
    El rest = layer(theme, share, thickness)
        .radius(thickness / 2)
        .fill(enabled ? theme.sliderTrack() : disabled);
    if (detents.length > 0) {
      // Counter each strip's offset once so its dots stay put as the handle passes over them.
      El before = layer(theme, 1 - share, thickness);
      El after = layer(theme, -share, -thickness);
      int muted = enabled ? theme.text().muted() : theme.text().disabled();
      for (int detent : detents) {
        float stop = (float) ((double) ((long) detent - min) / range);
        before.child(mark(stop, thickness / 2, enabled ? theme.text().onAccent() : muted));
        after.child(mark(stop, thickness / 2, muted));
      }
      done.clip().child(before);
      rest.clip().child(after);
    }
    return el().absolute(0, 0).wFull().hFull().radius(thickness / 2).clip().children(done, rest);
  }

  private static El layer(Theme theme, float offset, float gap) {
    El layer = el().absolute(0, 0).wFull().hFull().motion(theme.motion().move());
    layer.style().left = Len.percent(offset);
    layer.style().marginLeft = Len.px(gap);
    return layer;
  }

  private static El mark(float stop, float dot, int color) {
    El mark = el().absolute(0, dot / 2).size(dot, dot).radius(dot / 2).fill(color);
    mark.style().left = Len.percent(stop);
    // Keep an endpoint dot inside the rounded cap.
    float inset = stop == 0 ? dot : stop == 1 ? -dot : 0;
    mark.style().marginLeft = Len.px(inset - dot / 2);
    return mark;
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

  /** Sorted, distinct detents inside {@code [min, max]}. */
  private static int[] validDetents(int[] raw, int min, int max) {
    return Arrays.stream(raw)
        .filter(v -> v >= min && v <= max)
        .distinct()
        .sorted()
        .toArray();
  }

  /** The nearest detent in {@code dir} ({@code +1} up, {@code -1} down) from {@code at}, or null. */
  private static Integer nextDetent(int[] detents, int at, int dir) {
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
    if (railW > 0) {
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
