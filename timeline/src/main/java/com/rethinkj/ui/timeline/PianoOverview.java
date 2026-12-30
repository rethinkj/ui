package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.Band;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Measure;
import com.rethinkj.ui.WindowState;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToIntFunction;

/** Pixel columns for a dense pitch row. Input still uses the clips at their exact times. */
final class PianoOverview {
  private final int[] colors;
  private final BitSet covered;
  private final TimeSpan window;

  private PianoOverview(int columns, TimeSpan window) {
    colors = new int[columns];
    covered = new BitSet(columns);
    this.window = window;
  }

  static void notes(
      El lane, List<Clip> notes, TimeSpan window, Set<String> selected, ToIntFunction<Clip> color) {
    List<Clip> highlighted = selected.isEmpty()
        ? List.of()
        : notes.stream().filter(note -> selected.contains(note.id())).toList();
    lane.role("group")
        .value(TimelineTexts.CURRENT.get().noteOverview(notes.size(), highlighted.size()));
    float scale = WindowState.CURRENT.get().scale();
    float stroke = Theme.CURRENT.get().size().stroke();
    El plot = el().inert().absolute(0, 0).wFull().hFull();
    draw(plot, (width, height) -> {
      int columns = columns(width * scale);
      PianoOverview row = new PianoOverview(columns, window);
      // Selected notes take precedence even when shorter than one pixel. Within each layer
      // the last note drawn wins, just as on a row of individual blocks.
      for (Clip note : highlighted.reversed()) {
        row.cover(note, color);
      }
      for (Clip note : notes.reversed()) {
        row.cover(note, color);
      }
      plot.segmentSpace(columns, height).bands(row.bands(Math.min(stroke, height / 4), height));
    });
    lane.child(plot);
  }

  private void cover(Clip note, ToIntFunction<Clip> color) {
    int start = Math.clamp(
        (int) (window.position(note.span().start()) * colors.length), 0, colors.length - 1);
    int end = Math.clamp(
        (int) Math.ceil(window.position(note.span().end()) * colors.length),
        start + 1,
        colors.length);
    int x = covered.nextClearBit(start);
    if (x >= end) {
      return;
    }
    int ink = color.applyAsInt(note);
    // Skip covered portions of long, overlapping notes. Write each column at most once.
    while (x < end) {
      colors[x] = ink;
      covered.set(x);
      x = covered.nextClearBit(x + 1);
    }
  }

  private List<Band> bands(float inset, float height) {
    List<Band> result = new ArrayList<>();
    int x = covered.nextSetBit(0);
    while (x >= 0) {
      int start = x;
      int color = colors[x++];
      while (covered.get(x) && colors[x] == color) {
        x++;
      }
      result.add(new Band(start, inset, height - inset, x, inset, height - inset, color));
      x = covered.nextSetBit(x);
    }
    return result;
  }

  // Keep the allocation bounded even for an oversized offscreen view.
  static int columns(float width) {
    return (int) Math.clamp(width, 1, 16384);
  }

  // Only final layout knows the drawing size, including on the first frame in a virtual row.
  static void draw(El plot, El.SizeHandler paint) {
    plot.measure(new Measure() {
      @Override
      public Size measure(
          float knownWidth, float knownHeight, float availableWidth, float availableHeight) {
        return new Size(0, 0);
      }

      @Override
      public void placed(float width, float height) {
        if (width > 0 && height > 0) {
          paint.accept(width, height);
        }
      }
    });
  }
}
