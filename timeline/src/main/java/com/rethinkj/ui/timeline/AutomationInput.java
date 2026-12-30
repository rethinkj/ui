package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.timeline.AutomationCurve.Shape.HOLD;
import static com.rethinkj.ui.timeline.AutomationCurve.Shape.LINEAR;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.AutomationCurve.Point;
import java.util.List;
import java.util.function.Consumer;

/** A single input target, so dragging a point off the visible axis keeps delivering events. */
final class AutomationInput {
  private final TimeViewport viewport;
  private final TimeGrid grid;
  private final AutomationLane.State state;
  private final AutomationCurve curve;
  private final List<Point> points;
  private final Consumer<AutomationCurve> change;
  private final Consumer<Drag.Phase> gesture;
  private int grabbed = -1;
  private double grabTime;
  private float inset;
  private AutomationCurve expected;

  AutomationInput(
      TimeViewport viewport,
      TimeGrid grid,
      AutomationLane.State state,
      AutomationCurve curve,
      Consumer<AutomationCurve> change,
      Consumer<Drag.Phase> gesture) {
    this.viewport = viewport;
    this.grid = grid;
    this.state = state;
    this.curve = curve;
    expected = curve;
    points = curve.points();
    this.change = change;
    this.gesture = gesture;
  }

  void install(El lane, float margin, Theme theme) {
    inset = margin;
    lane.cursor(Cursor.CROSSHAIR)
        .focusable()
        .focusRing(theme.accent().edge())
        .onPointerDown((clicks, modifiers, x, y) -> press(lane, clicks, modifiers, x, y))
        .coalesceDragMoves(true)
        .onDragWithModifiers(this::drag)
        .onKey(this::key);
  }

  private void press(El lane, int clicks, int modifiers, double x, double y) {
    double width = lane.width();
    double height = lane.height() - 2 * inset;
    if (!(width > 0 && height > 0)) {
      return;
    }
    grabTime = viewport.visible().time(x / width);
    grabbed = nearest(x, y, width, height);
    state.select(grabbed);
    if (grabbed < 0 && clicks == 2) {
      double value = Math.clamp(1 - (y - inset) / height, 0, 1);
      add(Axis.snapped(grabTime, modifiers, grid, viewport.duration()), value);
    }
  }

  private int nearest(double x, double y, double width, double height) {
    TimeSpan visible = viewport.visible();
    double from = visible.time((x - inset) / width);
    double to = visible.time((x + inset) / width);
    int result = -1;
    double best = inset;
    for (int i = curve.lowerBound(from); i < points.size(); i++) {
      Point point = points.get(i);
      if (point.time() > to) {
        break;
      }
      double distance = Math.hypot(
          x - width * visible.position(point.time()), y - inset - height * (1 - point.value()));
      if (distance <= best) {
        result = i;
        best = distance;
      }
    }
    return result;
  }

  private void drag(Drag event, int modifiers) {
    if (grabbed < 0) {
      return;
    }
    // The press owns this handler through release, even if a different edit rebuilt the lane.
    if (!expected.equals(state.current) || !state.dragging && state.selected() != grabbed) {
      grabbed = -1;
      if (state.dragging) {
        notifyGesture(Drag.Phase.CANCEL);
      }
      return;
    }
    if (event.phase() == Drag.Phase.START) {
      notifyGesture(Drag.Phase.START);
    }
    if (event.phase() == Drag.Phase.CANCEL) {
      if (expected != curve) {
        change.accept(curve);
      }
    } else if (event.width() > 0 && event.height() > 2 * inset) {
      move(event, modifiers);
    }
    if (event.phase() == Drag.Phase.END || event.phase() == Drag.Phase.CANCEL) {
      notifyGesture(event.phase());
    }
  }

  private void move(Drag event, int modifiers) {
    Point original = points.get(grabbed);
    double time = Axis.dragged(viewport, grid, original.time(), grabTime, event, modifiers);
    double value = original.value() - event.dy() / (double) (event.height() - 2 * inset);
    Point next = bounded(grabbed, time, value, (modifiers & Key.ALT) != 0);
    if (!next.equals(expected.points().get(grabbed))) {
      expected = next.equals(original) ? curve : curve.replace(grabbed, next);
      change.accept(expected);
    }
  }

  private void notifyGesture(Drag.Phase phase) {
    state.dragging = phase == Drag.Phase.START;
    if (gesture != null) {
      gesture.accept(phase);
    }
  }

  private void add(double time, double value) {
    int index = curve.lowerBound(time);
    state.select(index);
    if (index < points.size() && points.get(index).time() == time) {
      update(index, new Point(time, value, points.get(index).shape()));
    } else {
      var shape = index == 0 ? LINEAR : points.get(index - 1).shape();
      change.accept(curve.insert(index, new Point(time, value, shape)));
    }
  }

  private Point bounded(int index, double time, double value, boolean free) {
    Point original = points.get(index);
    if (index > 0 && time <= points.get(index - 1).time()) {
      double previous = points.get(index - 1).time();
      double after = free ? Math.nextUp(previous) : adjacent(previous, 1);
      time = after > previous ? Math.min(original.time(), after) : original.time();
    }
    if (index + 1 < points.size() && time >= points.get(index + 1).time()) {
      double next = points.get(index + 1).time();
      double before = free ? Math.nextDown(next) : adjacent(next, -1);
      time = before < next ? Math.max(original.time(), before) : original.time();
    }
    return new Point(
        Math.clamp(time, 0, viewport.duration()), Math.clamp(value, 0, 1), original.shape());
  }

  private double adjacent(double time, int direction) {
    double mark = grid.snap(time);
    return (mark - time) * direction > 0 ? mark : Axis.nudge(grid, mark, direction);
  }

  private void update(int index, Point next) {
    if (!points.get(index).equals(next)) {
      change.accept(curve.replace(index, next));
    }
  }

  private boolean key(Key key) {
    if (state.dragging || key.modifiers() != 0) {
      return false;
    }
    if (key.name().equals("Insert")) {
      double time = Axis.snapped(viewport.visible().time(0.5), 0, grid, viewport.duration());
      add(time, curve.valueAt(time));
      viewport.reveal(time);
      return true;
    }
    if (points.isEmpty()) {
      return false;
    }
    int index = state.selected();
    int lastIndex = points.size() - 1;
    switch (key.name()) {
      case "Home" -> index = 0;
      case "End" -> index = lastIndex;
      case "PageUp" -> index = Math.clamp(index - 1L, 0, lastIndex);
      case "PageDown" -> index = index >= lastIndex ? lastIndex : index + 1;
      default -> {
        return index >= 0 && index < points.size() && edit(key, index);
      }
    }
    state.select(index);
    viewport.reveal(points.get(index).time());
    return true;
  }

  private boolean edit(Key key, int index) {
    Point point = points.get(index);
    double time = point.time();
    double value = point.value();
    switch (key.name()) {
      case "ArrowLeft" -> time = Axis.nudge(grid, time, -1);
      case "ArrowRight" -> time = Axis.nudge(grid, time, 1);
      case "ArrowUp" -> value += 0.01;
      case "ArrowDown" -> value -= 0.01;
      case "H" -> {
        if (!key.repeat()) {
          update(index, new Point(time, value, point.shape() == HOLD ? LINEAR : HOLD));
        }
        return true;
      }
      case "Delete", "Backspace" -> {
        state.select(-1);
        change.accept(curve.replace(index, null));
        return true;
      }
      default -> {
        return false;
      }
    }
    Point next = bounded(index, time, value, false);
    update(index, next);
    viewport.reveal(next.time());
    return true;
  }
}
