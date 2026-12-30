package com.rethinkj.ui.kit;

import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.ToDoubleFunction;

/** Relative adjustment of a stepped value. The handler from pointer down owns the whole drag. */
final class ValueControl {
  private double start;
  private final ValueRange range;
  private final DoubleConsumer change;
  private final Consumer<Drag.Phase> gesture;
  private final ToDoubleFunction<Drag> travel;
  private double last;
  private double position;
  private float previous;
  private boolean followTrack;
  private boolean pending;

  ValueControl(
      double value,
      ValueRange range,
      DoubleConsumer change,
      Consumer<Drag.Phase> gesture,
      ToDoubleFunction<Drag> travel) {
    this.start = value;
    this.range = range;
    this.change = change;
    this.gesture = gesture;
    this.travel = travel;
    this.last = value;
  }

  static El control(
      El body,
      Theme theme,
      double value,
      ValueRange range,
      DoubleFunction<String> readout,
      boolean enabled) {
    if (readout == null) {
      return body.role("slider").value(Ticks.plain(value)).disabled(!enabled);
    }
    String text = readout.apply(value);
    El label = label(text);
    float width = Math.max(
        TextSizing.natural(label),
        Math.max(
            TextSizing.natural(label(readout.apply(range.min()))),
            TextSizing.natural(label(readout.apply(range.max())))));
    if (!enabled) {
      label.color(theme.text().disabled());
    }
    El wrapped = El.col()
        .role("slider")
        .value(text)
        .disabled(!enabled)
        .radius(theme.radius().medium())
        .gap(theme.space().s())
        .align(Style.Align.CENTER)
        .child(body)
        .child(label
            .minSize((float) Math.ceil(width), 0)
            .textAlign(Style.Align.CENTER)
            .shrink(0));
    wrapped.style().width = Len.FIT_CONTENT;
    return wrapped;
  }

  private static El label(String text) {
    return Label.label(Label.Variant.STRONG, text).fontFeatures("+tnum");
  }

  /** A thumb keeps its offset from the pointer even past an end, until fine adjustment. */
  ValueControl followTrack() {
    followTrack = true;
    return this;
  }

  El bind(El control, Theme theme, El handle, boolean coalesce) {
    if (coalesce) {
      control.coalesceDragMoves(this::accumulate);
    }
    handle.shadow(theme.elevation().control());
    return control
        .whenHovered(e -> handle
            .fill(over(theme.surface().raised(), theme.surface().hover()))
            .shadow(theme.elevation().controlHover()))
        .whenPressed(e -> handle
            .fill(over(theme.surface().raised(), theme.surface().pressed()))
            .shadow(List.of()))
        .focusable()
        .focusRing(theme.accent().edge())
        .focusRingGap(theme.size().ringGap())
        .cursor(Cursor.NS_RESIZE)
        // A press handler would also consume Space and Enter intended for the surrounding view.
        .onPointerDown((clicks, modifiers) -> {
          if (clicks == 2) {
            report(range.origin());
            start = range.origin();
          }
        })
        .onKey(this::key)
        .onDragWithModifiers(this::drag);
  }

  private void drag(Drag event, int modifiers) {
    if (event.phase() == Drag.Phase.START) {
      last = start;
      position = range.position(start);
      previous = 0;
      pending = false;
      notifyGesture(Drag.Phase.START);
    }
    if (event.phase() == Drag.Phase.CANCEL) {
      // Another input, such as a key, may have edited the value since the last movement.
      change.accept(start);
    } else {
      accumulate(event, modifiers);
      // Even if this last move was horizontal, an earlier move may have changed the value.
      flush();
    }
    if (event.phase() == Drag.Phase.END || event.phase() == Drag.Phase.CANCEL) {
      notifyGesture(event.phase());
    }
  }

  private void accumulate(Drag event, int modifiers) {
    if (event.dy() == previous) {
      return;
    }
    double length = travel.applyAsDouble(event);
    if (length > 0) {
      move((previous - event.dy()) / length, (modifiers & Key.SHIFT) != 0);
      remember(range.snap(range.valueAt(position)));
    }
    previous = event.dy();
  }

  private void move(double distance, boolean fine) {
    // Keep sub-step movement across events. On entering fine mode, start at the visible
    // position so the user never has to retrace an overshoot at a tenth of the speed.
    if (fine) {
      position = Math.clamp(position, 0, 1) + distance / 10;
    } else {
      position += distance;
    }
    if (fine || !followTrack) {
      position = Math.clamp(position, 0, 1);
    }
  }

  private void notifyGesture(Drag.Phase phase) {
    if (gesture != null) {
      gesture.accept(phase);
    }
  }

  private boolean key(Key key) {
    if (key.modifiers() != 0) {
      return false;
    }
    switch (key.name()) {
      case "ArrowUp", "ArrowRight" -> report(range.move(start, 1));
      case "ArrowDown", "ArrowLeft" -> report(range.move(start, -1));
      case "PageUp" -> report(range.move(start, 10));
      case "PageDown" -> report(range.move(start, -10));
      case "Home" -> report(range.min());
      case "End" -> report(range.max());
      case "Delete" -> report(range.origin());
      default -> {
        return false;
      }
    }
    return true;
  }

  private void report(double value) {
    remember(value);
    flush();
  }

  private void remember(double value) {
    if (value != last) {
      last = value;
      pending = true;
    }
  }

  private void flush() {
    if (pending) {
      pending = false;
      change.accept(last);
    }
  }
}
