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
  record Row(ClipCapture capture, int index) {}

  static final Context<Row> CURRENT = new Context<>(new Row(new ClipCapture(null, 0, 0, null), 0));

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

  El keyboardTarget(El lane) {
    // A standalone lane owns the pointer release. Keep Enter and Space off that handler.
    return tracks == null ? El.el().wFull().hFull().child(lane) : lane;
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

  int row(Drag event, int pressed, int origin, int count, RowHeights standalone) {
    if (tracks != null) {
      // Other lanes can precede this group of clip tracks in the timeline.
      int target = heights == null ? (int) Math.floor(event.y() / height) : heights.at(event.y());
      return Math.clamp((long) origin + target - pressed, 0, count - 1);
    }
    if (standalone != null && standalone.count() == count) {
      return Math.clamp(standalone.at(standalone.top(origin) + event.y()), 0, count - 1);
    }
    return Math.clamp((int) Math.floor(origin + event.y() / event.height()), 0, count - 1);
  }
}
