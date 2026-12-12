package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Colors.Hsv;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Image;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.kit.ValueField.Draft;
import com.rethinkj.ui.render.Pixels;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntBinaryOperator;
import java.util.function.IntConsumer;

/**
 * Any sRGB color, with a preview. Choose saturation and brightness in the spectrum and hue on the
 * strip, or type the red, green and blue channels or the {@link Colors#hex hex color}. Only an
 * edit of the hex field changes the alpha. For the theme's accent hues see {@link HuePicker}.
 *
 * <p>Tab visits the spectrum, the strip and the four fields. In the spectrum Left and Right
 * change saturation and Up and Down change brightness by one percent. On the strip the arrows
 * move one degree. Home and End go to the horizontal ends of either.
 */
public final class ColorPicker {

  private ColorPicker() {}

  private static final Part<Integer, Integer> RED = Part.of(
      Colors::red, (c, r) -> Colors.argb(Colors.alpha(c), r, Colors.green(c), Colors.blue(c)));
  private static final Part<Integer, Integer> GREEN = Part.of(
      Colors::green, (c, g) -> Colors.argb(Colors.alpha(c), Colors.red(c), g, Colors.blue(c)));
  private static final Part<Integer, Integer> BLUE = Part.of(
      Colors::blue, (c, b) -> Colors.argb(Colors.alpha(c), Colors.red(c), Colors.green(c), b));

  private static final Background HUES = image(361, 1, (x, y) -> new Hsv(x, 1, 1).argb(255));

  /** The app keeps one per picker, including the hue at gray and the saturation at black. */
  public static final class State {
    private final Drafts drafts = new Drafts(new Draft(), new Draft(), new Draft(), new Draft());
    private Integer color;
    private Hsv point;
    private Background plane;
    private double planeHue;

    // Keep the exact position across rebuilds. Rounding to 8 bits loses it even for some colors
    // that are not gray, and moving the hue at gray changes only the picker.
    private void show(Integer value) {
      if (point == null || !Objects.equals(value, color)) {
        Hsv next = Colors.hsv(Objects.requireNonNullElse(value, Colors.BLACK));
        if (point != null && next.saturation() == 0) {
          next = new Hsv(point.hue(), next.value() == 0 ? point.saturation() : 0, next.value());
        }
        point = next;
        color = value;
      }
    }

    private Background plane() {
      if (plane == null || planeHue != point.hue()) {
        planeHue = point.hue();
        int samples = 128;
        double last = samples - 1.0;
        plane =
            image(samples, samples, (x, y) -> new Hsv(planeHue, x / last, 1 - y / last).argb(255));
      }
      return plane;
    }
  }

  private record Drafts(Draft red, Draft green, Draft blue, Draft hex) {
    void clearExcept(Draft edited) {
      for (Draft draft : List.of(red, green, blue, hex)) {
        if (draft != edited) {
          draft.clear();
        }
      }
    }
  }

  /**
   * @param color the app's color as 0xAARRGGBB
   * @param state the picker's state, kept by the app
   * @param onChange told each changed color, as soon as the input is valid; null disables the picker
   */
  public static El colorPicker(int color, State state, IntConsumer onChange) {
    return picker(color, state, state.drafts, onChange);
  }

  /**
   * A picker bound to a {@link Prop}. A read-only prop disables it, a null color shows as black.
   * An {@link Editing} keeps the four drafts and counts their errors for {@link Editing#valid}.
   */
  public static El colorPicker(Prop<Integer> color, State state) {
    Drafts drafts = color.keepsDraft()
        ? new Drafts(
            color.at(RED).draft(), color.at(GREEN).draft(), color.at(BLUE).draft(), color.draft())
        : state.drafts;
    return Prop.shown(
        Theme.CURRENT.get(),
        picker(color.get(), state, drafts, color.writes() ? color::set : null),
        color);
  }

  private static El picker(Integer value, State state, Drafts drafts, IntConsumer onChange) {
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    int color = Objects.requireNonNullElse(value, Colors.BLACK);
    if (state.point != null && !Objects.equals(value, state.color)) {
      drafts.clearExcept(null);
    }
    state.show(value);
    IntConsumer change = onChange == null
        ? null
        : next -> {
          if (state.color == null || next != state.color) {
            state.show(next);
            onChange.accept(next);
          }
        };
    Consumer<Hsv> choose = change == null
        ? null
        : point -> {
          drafts.clearExcept(null);
          int next = point.argb(Colors.alpha(color));
          change.accept(next);
          state.point = point;
        };
    Format<Integer> hex = Format.of(Colors::toHex, Colors::hex, texts.expectedColor());
    El preview = el().h(theme.size().control())
        .radius(theme.radius().medium())
        .border(theme.size().stroke(), theme.border().strong())
        .fill(color);
    return col()
        .role("group")
        .value(Colors.toHex(color))
        .disabled(onChange == null)
        .w(theme.size().field() + 2 * theme.size().control())
        .gap(theme.space().l())
        .child(track(theme, state.plane(), state.point, false, choose)
            .label(texts.saturationAndBrightness())
            .h(theme.size().field() / 2 + theme.size().control()))
        .child(track(theme, HUES, state.point, true, choose)
            .label(texts.colorHue())
            .h(theme.size().checkbox()))
        .child(channels(texts, color, drafts, change))
        .child(row()
            .gap(theme.space().m())
            .child(field(texts.hexColor(), hex, color, drafts.hex, drafts, change)
                .w(theme.space().m())
                .grow(2))
            .child(labeled(texts.color(), preview)));
  }

  private static El channels(Texts texts, int color, Drafts drafts, IntConsumer change) {
    Format<Integer> channel =
        Format.INTEGER.where(v -> v >= 0 && v <= 255, texts.range("0", "255"));
    return row()
        .gap(Theme.CURRENT.get().space().m())
        .child(field(
            texts.hue(Theme.Hue.RED),
            channel,
            RED.get(color),
            drafts.red,
            drafts,
            change == null ? null : v -> change.accept(RED.write(color, v))))
        .child(field(
            texts.hue(Theme.Hue.GREEN),
            channel,
            GREEN.get(color),
            drafts.green,
            drafts,
            change == null ? null : v -> change.accept(GREEN.write(color, v))))
        .child(field(
            texts.hue(Theme.Hue.BLUE),
            channel,
            BLUE.get(color),
            drafts.blue,
            drafts,
            change == null ? null : v -> change.accept(BLUE.write(color, v))));
  }

  private static El field(
      String label,
      Format<Integer> format,
      int value,
      Draft draft,
      Drafts drafts,
      IntConsumer change) {
    El input = ValueField.valueField(
            format,
            value,
            draft,
            change == null
                ? null
                : next -> {
                  drafts.clearExcept(draft);
                  change.accept(next);
                })
        .wFull()
        .label(label);
    return labeled(label, input);
  }

  private static El labeled(String label, El child) {
    return col()
        .w(0)
        .grow(1)
        .gap(Theme.CURRENT.get().space().s())
        .child(Label.label(Label.Variant.SMALL, label))
        .child(child);
  }

  private static El track(
      Theme theme, Background background, Hsv point, boolean hue, Consumer<Hsv> choose) {
    double x = hue ? point.hue() / 360 : point.saturation();
    double y = hue ? 0.5 : 1 - point.value();
    El track = el().role("slider")
        .disabled(choose == null)
        .value(
            hue
                ? Math.round(point.hue()) + "°"
                : Math.round(x * 100) + "% " + Math.round(point.value() * 100) + "%")
        .radius(theme.radius().medium())
        .background(background)
        .child(marker(theme, x, y));
    if (choose == null) {
      return track;
    }
    return track
        .focusable()
        .focusRing(theme.accent().edge())
        .focusRingGap(theme.size().ringGap())
        .cursor(Cursor.CROSSHAIR)
        .onPress((clicks, modifiers, px, py) ->
            choose.accept(at(point, hue, px / track.width(), py / track.height())))
        .onDrag(drag -> {
          if (drag.phase() != Drag.Phase.CANCEL) {
            choose.accept(at(point, hue, drag.x() / drag.width(), drag.y() / drag.height()));
          }
        })
        .onKey(key -> move(key, hue, point, choose));
  }

  private static El marker(Theme theme, double x, double y) {
    float size = theme.size().checkbox();
    El marker = el().absolute(0, 0)
        .size(size, size)
        .radius(size / 2)
        .border(theme.size().indicator(), theme.text().onAccent())
        .shadow(theme.elevation().controlHover());
    marker.style().left = Len.percent((float) x);
    marker.style().top = Len.percent((float) y);
    marker.style().marginLeft = Len.px(-size / 2);
    marker.style().marginTop = Len.px(-size / 2);
    return marker;
  }

  private static Hsv at(Hsv point, boolean hue, double x, double y) {
    double across = Math.clamp(x, 0, 1);
    return hue
        ? new Hsv(across * 360, point.saturation(), point.value())
        : new Hsv(point.hue(), across, Math.clamp(1 - y, 0, 1));
  }

  private static boolean move(Key key, boolean hue, Hsv point, Consumer<Hsv> choose) {
    if (key.modifiers() != 0) {
      return false;
    }
    double x = hue ? point.hue() / 360 : point.saturation();
    double y = 1 - point.value();
    double step = hue ? 1.0 / 360 : 0.01;
    switch (key.name()) {
      case "ArrowLeft" -> x -= step;
      case "ArrowRight" -> x += step;
      case "ArrowUp" -> {
        if (hue) {
          x += step;
        } else {
          y -= step;
        }
      }
      case "ArrowDown" -> {
        if (hue) {
          x -= step;
        } else {
          y += step;
        }
      }
      case "Home" -> x = 0;
      case "End" -> x = 1;
      case "Enter", "Space" -> {
        return true; // do not press the middle of the track
      }
      default -> {
        return false;
      }
    }
    choose.accept(at(point, hue, x, y));
    return true;
  }

  // Both renderers sample the same sRGB image. A linear-light gradient would not follow HSV.
  private static Background image(int width, int height, IntBinaryOperator color) {
    byte[] rgba = new byte[width * height * 4];
    int i = 0;
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        int pixel = color.applyAsInt(x, y);
        rgba[i++] = (byte) Colors.red(pixel);
        rgba[i++] = (byte) Colors.green(pixel);
        rgba[i++] = (byte) Colors.blue(pixel);
        rgba[i++] = (byte) Colors.alpha(pixel);
      }
    }
    return Background.image(Image.of(new Pixels(width, height, rgba)), Image.Fit.FILL);
  }
}
