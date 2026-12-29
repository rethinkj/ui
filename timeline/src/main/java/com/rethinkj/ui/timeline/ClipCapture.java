package com.rethinkj.ui.timeline;

import com.rethinkj.ui.Context;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.RowHeights;

/**
 * Captures a clip drag on the scroll area. Its coordinates include the current scroll offset,
 * and it stays in the tree when the original track scrolls out of the virtual list.
 */
final class ClipCapture {
  static final Context<ClipCapture> CURRENT = new Context<>(new ClipCapture(null, 0, 0, null));

  private final El tracks;
  private final float header;
  private final float height;
  private final RowHeights heights;
  private El.DragHandler active;

  ClipCapture(El tracks, float header, float height, RowHeights heights) {
    this.tracks = tracks;
    this.header = header;
    this.height = height;
    this.heights = heights;
  }

  void install(El lane, El.DragHandler drag, Runnable release) {
    El owner = tracks == null ? lane : tracks;
    if (tracks == null) {
      owner.onDragWithModifiers(drag);
    } else {
      owner.onDragWithModifiers(this::drag);
    }
    if (release != null) {
      owner.onPress(release);
    }
  }

  void capture(El.DragHandler handler) {
    if (tracks != null) {
      active = handler;
    }
  }

  private void drag(Drag event, int modifiers) {
    if (active != null) {
      active.drag(event, modifiers);
    }
  }

  double fraction(Drag event) {
    return event.width() > header ? (event.x() - header) / (event.width() - header) : Double.NaN;
  }

  int row(Drag event, int origin, int count, RowHeights standalone) {
    RowHeights sizes = tracks == null ? standalone : heights;
    if (sizes != null && sizes.count() == count) {
      double base = tracks == null ? sizes.top(origin) : 0;
      return Math.clamp(sizes.at(base + event.y()), 0, count - 1);
    }
    double position = tracks == null ? origin + event.y() / event.height() : event.y() / height;
    return Math.clamp((int) Math.floor(position), 0, count - 1);
  }
}
