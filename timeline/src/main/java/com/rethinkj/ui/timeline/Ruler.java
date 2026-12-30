package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.timeline.Axis.at;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Measure;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.WindowState;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * A time scale with a playhead and optional loop strip. Press or drag on the scale to seek.
 * Hold Alt to bypass the grid and Escape to cancel a drag. The arrow keys move one step,
 * Home and End go to the ends. Control with the wheel zooms about the pointer. Shift with
 * the wheel or a horizontal scroll pans the {@link TimeViewport}.
 *
 * <p>Keep the viewport in the app state. The ruler reports its width on layout. Give the
 * ruler a new key if replacing the viewport at the same size, so the new viewport receives it.
 */
public final class Ruler {
  private Ruler() {}

  /** Optional loop strip and keyboard controls. */
  public static final class Options {
    private boolean strip;
    private TimeSpan loop;
    private Consumer<TimeSpan> change;
    private Runnable home;

    private Options() {}

    /**
     * Shows a loop, or an empty strip when the span is null. Drag in empty space to set a loop,
     * inside it to move it or at either end to trim it. Delete clears the loop. The app receives
     * the new span or null. A null handler makes the strip read-only.
     */
    public Options loop(TimeSpan span, Consumer<TimeSpan> onChange) {
      strip = true;
      loop = span;
      change = onChange;
      return this;
    }

    /**
     * On the focused scale, Home reveals zero and calls this handler in place of seeking,
     * even if the playhead is already at zero. It runs once per press, without modifiers.
     * A null handler restores normal seeking. A read-only scale takes no keys.
     */
    public Options onHome(Runnable handler) {
      home = handler;
      return this;
    }
  }

  /** A ruler with just the scale and playhead. */
  public static Options options() {
    return new Options();
  }

  /** A ruler with default {@link #options()}. */
  public static El ruler(
      TimeViewport viewport, TimeGrid grid, double position, DoubleConsumer onSeek) {
    return ruler(viewport, grid, position, onSeek, options());
  }

  /**
   * @param viewport the part of the time axis to show
   * @param grid labels and spacing of edits
   * @param position the app's playhead, between zero and the total duration
   * @param onSeek told the time to seek to, or null for a read-only playhead
   * @param options the loop strip and keyboard controls
   */
  public static El ruler(
      TimeViewport viewport,
      TimeGrid grid,
      double position,
      DoubleConsumer onSeek,
      Options options) {
    Objects.requireNonNull(viewport, "viewport");
    Objects.requireNonNull(grid, "grid");
    Objects.requireNonNull(options, "options");
    if (!(position >= 0 && position <= viewport.duration())
        || options.loop != null && options.loop.end() > viewport.duration()) {
      throw new IllegalArgumentException("Playhead and loop must be inside the timeline");
    }
    Theme theme = Theme.CURRENT.get();
    TimeSpan visible = viewport.visible();
    El ruler = col()
        .wFull()
        .shrink(0)
        .fill(theme.surface().band())
        .onResize((width, height) -> viewport.width(width));
    if (options.strip) {
      ruler.child(LoopStrip.strip(viewport, grid, options.loop, options.change));
    }
    El scale = el().key("scale")
        .wFull()
        .h(theme.size().controlLarge())
        .clip()
        .role(onSeek == null ? "img" : "slider")
        .label(TimelineTexts.CURRENT.get().playhead())
        .value(grid.format(position));
    ticks(theme, viewport, grid, scale);
    El line = Axis.playhead(theme, visible, position);
    if (line != null) {
      float size = theme.space().m();
      line.child(el().absolute((theme.size().indicator() - size) / 2, 0)
          .size(size, size)
          .radius(0, 0, size / 2, size / 2)
          .fill(theme.accent().edge()));
      scale.child(line);
    }
    if (onSeek != null) {
      input(theme, scale, viewport, grid, position, onSeek, options.home);
    }
    return viewport.navigate(ruler.child(scale));
  }

  private static void ticks(Theme theme, TimeViewport viewport, TimeGrid grid, El scale) {
    List<Segment> marks = new ArrayList<>();
    float height = theme.size().controlLarge();
    float width = viewport.width() > 0 ? viewport.width() : theme.size().field();
    float gap = theme.space().s();
    float free = 0;
    for (TimeGrid.Tick tick : Axis.ticks(theme, viewport, grid)) {
      float x = (float) viewport.visible().position(tick.time());
      boolean major = tick.label() != null;
      float length = major ? theme.space().l() : theme.space().s();
      marks.add(new Segment(
          x,
          height - length,
          x,
          height,
          theme.size().stroke(),
          major ? theme.border().strong() : theme.border().divider()));
      float start = width * x + gap;
      if (major && start >= free) {
        El label = Label.label(Label.Variant.SMALL, tick.label()).fontFeatures("+tnum");
        float end = start + labelWidth(label);
        if (end <= width) {
          label.absolute(0, theme.space().xs());
          label.style().marginLeft = Len.px(gap);
          scale.child(at(label, x));
          free = end + gap;
        }
      }
    }
    scale.segmentSpace(1, height).segments(marks);
  }

  private static float labelWidth(El label) {
    WindowState window = WindowState.CURRENT.get();
    label.text().scale(window.scale());
    label.text().systemFonts(window.systemFonts());
    return label
        .text()
        .measure(Float.NaN, Float.NaN, Measure.MAX_CONTENT, Measure.MAX_CONTENT)
        .width();
  }

  private static void input(
      Theme theme,
      El scale,
      TimeViewport viewport,
      TimeGrid grid,
      double position,
      DoubleConsumer seek,
      Runnable home) {
    double[] last = {position};
    DoubleConsumer report = time -> {
      if (time != last[0]) {
        last[0] = time;
        seek.accept(time);
      }
    };
    scale
        .focusable()
        .focusRing(theme.accent().edge())
        .cursor(Cursor.EW_RESIZE)
        .onPointerDown((clicks, modifiers, x, y) -> {
          if (scale.width() > 0) {
            report.accept(Axis.snapped(
                viewport.visible().time(x / scale.width()), modifiers, grid, viewport.duration()));
          }
        })
        .coalesceDragMoves(true)
        .onDragWithModifiers((drag, modifiers) -> {
          if (drag.phase() == Drag.Phase.CANCEL) {
            report.accept(position);
          } else if (drag.width() > 0) {
            report.accept(Axis.snapped(
                viewport.visible().time(drag.x() / drag.width()),
                modifiers,
                grid,
                viewport.duration()));
          }
        })
        .onKey(key -> move(key, viewport, grid, position, report, home));
  }

  private static boolean move(
      Key key,
      TimeViewport viewport,
      TimeGrid grid,
      double position,
      DoubleConsumer report,
      Runnable home) {
    if (key.modifiers() != 0) {
      return false;
    }
    double next;
    switch (key.name()) {
      case "ArrowLeft", "ArrowDown" -> next = Axis.nudge(grid, position, -1);
      case "ArrowRight", "ArrowUp" -> next = Axis.nudge(grid, position, 1);
      case "Home" -> {
        if (home != null) {
          if (!key.repeat()) {
            viewport.reveal(0);
            home.run();
          }
          return true;
        }
        next = 0;
      }
      case "End" -> next = viewport.duration();
      default -> {
        return false;
      }
    }
    next = Math.clamp(next, 0, viewport.duration());
    viewport.reveal(next);
    report.accept(next);
    return true;
  }
}
