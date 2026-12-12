package com.rethinkj.ui;

import com.rethinkj.ui.Scrollbars.Mark;
import com.rethinkj.ui.Scrollbars.Tick;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A frame's vertical scrollbar ticks, each paired with the text position a press reveals. */
final class ScrollTicks {
  static final ScrollTicks EMPTY = new ScrollTicks(List.of(), new int[0]);

  final List<Tick> visible;
  private final int[] targets;

  private ScrollTicks(List<Tick> visible, int[] targets) {
    this.visible = List.copyOf(visible);
    this.targets = targets;
  }

  /** Project the field's marks onto the track in the same order used to paint them. */
  static ScrollTicks place(
      Scrollbars.Bar bar, List<Mark> marks, Text text, Editor editor, double min, double max) {
    if (!text.laidOut()) {
      return EMPTY;
    }
    double total = text.contentHeight() / text.scale() + max - min;
    float top = bar.trackY();
    float track = bar.trackHeight();
    float least = Math.clamp(bar.trackWidth() / 2, Math.min(1, track), track);
    marks.sort(Comparator.comparingInt(Mark::from)); // a later tick lies on top
    List<Tick> ticks = new ArrayList<>();
    int[] targets = new int[marks.size()];
    double[] span = new double[3];
    for (Mark mark : marks) {
      int from = editor == null ? mark.from() : editor.toShown(mark.from());
      int to = editor == null ? mark.to() : editor.toShown(mark.to());
      if (mark.color() >>> 24 == 0 || !text.markSpan(from, to, span)) {
        continue;
      }
      float height = Math.clamp((float) (track * (span[1] - span[0]) / total), least, track);
      float y = top + Math.clamp((float) (track * (span[0] - min) / total), 0, track - height);
      Tick last = ticks.isEmpty() ? null : ticks.getLast();
      if (last != null && last.color() == mark.color() && y >= last.y() && y < last.y() + 1) {
        // One tick for the marks that start within a pixel, such as matches in adjacent lines.
        float bottom = Math.max(last.y() + last.height(), y + height);
        ticks.set(ticks.size() - 1, new Tick(last.y(), bottom - last.y(), last.color()));
        continue;
      }
      targets[ticks.size()] = from;
      ticks.add(new Tick(y, height, mark.color()));
    }
    return ticks.isEmpty() ? EMPTY : new ScrollTicks(ticks, targets);
  }

  /**
   * The first mark of the last tick drawn at window coordinate {@code y}, as a position in the
   * displayed text. Returns -1 if the press missed all ticks.
   */
  int targetAt(float y) {
    for (int i = visible.size() - 1; i >= 0; i--) {
      Tick tick = visible.get(i);
      if (y >= tick.y() && y <= tick.y() + tick.height()) {
        return targets[i];
      }
    }
    return -1;
  }
}
