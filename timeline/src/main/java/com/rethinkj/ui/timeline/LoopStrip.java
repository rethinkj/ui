package com.rethinkj.ui.timeline;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Theme;
import java.util.Objects;
import java.util.function.Consumer;

/** The loop strip of a ruler. A single drag target stays in the tree as the span changes. */
final class LoopStrip {
  private enum Part {
    NEW,
    START,
    END,
    BODY
  }

  private final TimeViewport viewport;
  private final TimeSpan visible;
  private final TimeSpan original;
  private final double duration;
  private final TimeGrid grid;
  private final Consumer<TimeSpan> change;
  private final float grip;
  private Part part;
  private double anchor;
  private TimeSpan last;

  private LoopStrip(
      TimeViewport viewport, TimeGrid grid, TimeSpan loop, Consumer<TimeSpan> change, float grip) {
    this.viewport = viewport;
    visible = viewport.visible();
    duration = viewport.duration();
    original = loop;
    last = loop;
    this.grid = grid;
    this.change = change;
    this.grip = grip;
  }

  static El strip(TimeViewport viewport, TimeGrid grid, TimeSpan loop, Consumer<TimeSpan> change) {
    Theme theme = Theme.CURRENT.get();
    TimeSpan visible = viewport.visible();
    El strip = El.el()
        .key("loop")
        .wFull()
        .h(theme.space().xl())
        .shrink(0)
        .clip()
        .role("group")
        .label(TimelineTexts.CURRENT.get().loop())
        .fill(theme.surface().input());
    if (loop != null) {
      strip.value(
          TimelineTexts.CURRENT.get().interval(grid.format(loop.start()), grid.format(loop.end())));
      if (visible.overlaps(loop)) {
        El region = Axis.span(El.el().key("region").hFull().clip(), visible, loop)
            .fill(theme.accent().selection())
            .border(theme.size().indicator(), 0, 0, 0, theme.accent().edge());
        if (loop.start() >= visible.start()) {
          region.child(handle(theme, false));
        }
        if (loop.end() <= visible.end()) {
          region.child(handle(theme, true));
        }
        strip.child(region);
      }
    }
    if (change != null) {
      LoopStrip input = new LoopStrip(viewport, grid, loop, change, theme.size().handle());
      strip
          .focusable()
          .focusRing(theme.accent().edge())
          .cursor(Cursor.EW_RESIZE)
          .onDragWithModifiers(input::drag)
          .onKey(input::key);
    }
    return strip;
  }

  private static El handle(Theme theme, boolean right) {
    El end = El.el().w(theme.space().s()).hFull().fill(theme.accent().edge());
    end.style().position = Style.Position.ABSOLUTE;
    end.style().top = Len.ZERO;
    if (right) {
      end.style().right = Len.ZERO;
    } else {
      end.style().left = Len.ZERO;
    }
    return end;
  }

  private void drag(Drag event, int modifiers) {
    if (event.phase() == Drag.Phase.CANCEL) {
      report(original);
      return;
    }
    if (event.width() <= 0 || !Float.isFinite(event.width())) {
      return;
    }
    if (part == null) {
      anchor = visible.time((event.x() - event.dx()) / event.width());
      part = partAt(anchor, grip / event.width() * visible.length());
    }
    double now = viewport.visible().time(event.x() / event.width());
    switch (part) {
      case NEW -> {
        double fixed = Axis.snapped(anchor, modifiers, grid, duration);
        double end = Axis.snapped(now, modifiers, grid, duration);
        report(fixed == end ? original : new TimeSpan(Math.min(fixed, end), Math.max(fixed, end)));
      }
      case BODY -> shift(dragged(original.start(), now, modifiers));
      case START -> {
        double minimum = Math.min(grid.step(), original.length());
        double start = dragged(original.start(), now, modifiers);
        set(Math.min(start, original.end() - minimum), original.end());
      }
      case END -> {
        double minimum = Math.min(grid.step(), original.length());
        double end = dragged(original.end(), now, modifiers);
        double earliest = Math.min(original.end(), original.start() + minimum);
        set(original.start(), Math.clamp(end, earliest, duration));
      }
    }
  }

  private double dragged(double edge, double now, int modifiers) {
    // Keep the distance between the pointer and the grabbed edge, even on a wide grip.
    return Axis.snapped(edge + (now - anchor), modifiers, grid, duration);
  }

  private Part partAt(double at, double tolerance) {
    if (original == null) {
      return Part.NEW;
    }
    double start = original.start() < visible.start()
        ? Double.POSITIVE_INFINITY
        : Math.abs(at - original.start());
    double end =
        original.end() > visible.end() ? Double.POSITIVE_INFINITY : Math.abs(at - original.end());
    if (Math.min(start, end) <= tolerance) {
      return start < end ? Part.START : Part.END;
    }
    return at >= original.start() && at <= original.end() ? Part.BODY : Part.NEW;
  }

  private boolean key(Key key) {
    if (key.modifiers() != 0) {
      return false;
    }
    if (original == null) {
      if (key.name().equals("Enter")) {
        report(visible);
        return true;
      }
      return false;
    }
    switch (key.name()) {
      case "ArrowLeft" -> {
        shift(original.start() - grid.step());
        viewport.reveal(last.start());
      }
      case "ArrowRight" -> {
        shift(original.start() + grid.step());
        viewport.reveal(last.end());
      }
      case "Delete", "Backspace" -> report(null);
      default -> {
        return false;
      }
    }
    return true;
  }

  private void shift(double start) {
    double left = Math.clamp(start, 0, duration - original.length());
    set(left, Math.min(duration, left + original.length()));
  }

  private void set(double start, double end) {
    if (start < end) {
      report(new TimeSpan(start, end));
    }
  }

  private void report(TimeSpan span) {
    if (!Objects.equals(last, span)) {
      last = span;
      change.accept(span);
    }
  }
}
