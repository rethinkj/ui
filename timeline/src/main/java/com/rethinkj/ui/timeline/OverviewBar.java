package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.kit.Theme;
import java.util.Objects;

/**
 * The visible span of a {@link TimeViewport} in the context of its whole duration. Press away from
 * the window to center it there, drag it to pan, or drag an edge to zoom. Double-click to fit the
 * entire duration. Escape restores the original window during a drag.
 */
public final class OverviewBar {
  private OverviewBar() {}

  /** An overview without a background drawing. */
  public static El overviewBar(TimeViewport viewport, TimeGrid grid) {
    return overviewBar(viewport, grid, null);
  }

  /**
   * @param viewport the same state as the ruler and its lanes
   * @param grid formats the endpoints and sets the distance of an arrow-key step
   * @param preview optional content for the full duration, such as a waveform. It fills the bar
   *     and takes no input.
   */
  public static El overviewBar(TimeViewport viewport, TimeGrid grid, El preview) {
    Objects.requireNonNull(viewport, "viewport");
    Objects.requireNonNull(grid, "grid");
    Theme theme = Theme.CURRENT.get();
    TimeSpan whole = new TimeSpan(0, viewport.duration());
    TimeSpan visible = viewport.visible();
    TimelineTexts texts = TimelineTexts.CURRENT.get();
    El bar = el().wFull()
        .h(theme.size().controlLarge())
        .shrink(0)
        .clip()
        .fill(theme.surface().input())
        .role("scrollbar")
        .label(texts.overview())
        .value(texts.interval(grid.format(visible.start()), grid.format(visible.end())))
        .cursor(Cursor.EW_RESIZE)
        .focusable()
        .focusRing(theme.accent().edge());
    if (preview != null) {
      bar.child(preview.absolute(0, 0).wFull().hFull().inert());
    }
    if (visible.start() > 0) {
      bar.child(shade(theme, whole, 0, visible.start()));
    }
    if (visible.end() < whole.end()) {
      bar.child(shade(theme, whole, visible.end(), whole.end()));
    }
    bar.child(Axis.span(el().key("window").hFull(), whole, visible)
        .border(theme.size().indicator(), theme.accent().edge()));
    bar.child(grip(theme, whole.position(visible.start())));
    bar.child(grip(theme, whole.position(visible.end())));
    Input input = new Input(viewport, whole, theme.size().handle());
    return bar.onPointerDown((clicks, modifiers, x, y) -> input.press(x, bar.width(), clicks))
        .coalesceDragMoves(true)
        .onDrag(input::drag)
        .onKey(key -> input.key(key, grid.step()));
  }

  private static El shade(Theme theme, TimeSpan whole, double start, double end) {
    return Axis.span(el().hFull(), whole, new TimeSpan(start, end))
        .fill(theme.surface().scrim());
  }

  private static El grip(Theme theme, double share) {
    float width = theme.space().s();
    El grip = Axis.at(el().absolute(0, 0).w(width).hFull().fill(theme.accent().edge()), share);
    grip.style().marginLeft = Len.px(-width * (float) share);
    return grip;
  }

  private enum Part {
    START,
    WINDOW,
    END
  }

  private static final class Input {
    private final TimeViewport viewport;
    private final TimeSpan whole;
    private TimeSpan original;
    private final float grip;
    private Part part;
    private TimeSpan pressed;

    private Input(TimeViewport viewport, TimeSpan whole, float grip) {
      this.viewport = viewport;
      this.whole = whole;
      this.grip = grip;
    }

    private void press(double x, float width, int clicks) {
      if (width <= 0 || !Float.isFinite(width)) {
        return;
      }
      original = viewport.visible();
      if (clicks == 2) {
        part = Part.WINDOW;
        pressed = whole;
        viewport.show(whole);
        return;
      }
      double time = whole.time(x / width);
      double tolerance = grip / width * whole.length();
      double offset = time - original.time(0.5);
      double distance = Math.abs(offset);
      double half = Math.max(original.length(), tolerance) / 2;
      // The window can represent less than one pixel. Keep a grip around its center for
      // panning, with a resize zone on either side of that grip.
      if (distance > half + tolerance) {
        part = Part.WINDOW;
        viewport.pan(offset);
      } else if (distance < Math.max(tolerance / 2, original.length() / 4)
          || distance < half - tolerance) {
        part = Part.WINDOW;
      } else {
        part = offset < 0 ? Part.START : Part.END;
      }
      pressed = viewport.visible();
    }

    private void drag(Drag event) {
      if (pressed == null) {
        return;
      }
      if (event.phase() == Drag.Phase.CANCEL) {
        viewport.show(original);
        return;
      }
      if (event.width() <= 0 || !Float.isFinite(event.width())) {
        return;
      }
      double delta = event.dx() / (double) event.width() * whole.length();
      double resolution = Math.min(pressed.length(), Math.ulp(whole.end()));
      double minimum = Math.clamp(whole.length() / event.width(), resolution, pressed.length());
      switch (part) {
        case WINDOW -> {
          viewport.show(pressed);
          viewport.pan(delta);
        }
        case START ->
          viewport.show(new TimeSpan(
              Math.clamp(
                  pressed.start() + delta, 0, Math.max(pressed.start(), pressed.end() - minimum)),
              pressed.end()));
        case END ->
          viewport.show(new TimeSpan(
              pressed.start(),
              Math.clamp(
                  pressed.end() + delta,
                  Math.min(pressed.end(), pressed.start() + minimum),
                  whole.end())));
      }
    }

    private boolean key(Key key, double step) {
      if (key.modifiers() != 0) {
        return false;
      }
      switch (key.name()) {
        case "ArrowLeft" -> viewport.pan(-step);
        case "ArrowRight" -> viewport.pan(step);
        case "Home" -> viewport.pan(-whole.length());
        case "End" -> viewport.pan(whole.length());
        case "ArrowUp" -> viewport.zoom(2, viewport.visible().time(0.5));
        case "ArrowDown" -> viewport.zoom(0.5, viewport.visible().time(0.5));
        case "0", "Numpad0" -> viewport.show(whole);
        default -> {
          return false;
        }
      }
      return true;
    }
  }
}
