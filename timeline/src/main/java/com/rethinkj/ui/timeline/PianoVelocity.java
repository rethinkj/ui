package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.timeline.ClipLane.Phase.CANCEL;
import static com.rethinkj.ui.timeline.ClipLane.Phase.COMMIT;
import static com.rethinkj.ui.timeline.ClipLane.Phase.PREVIEW;
import static com.rethinkj.ui.timeline.PianoRoll.Action.VELOCITY;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import com.rethinkj.ui.timeline.NoteSequence.Note;
import com.rethinkj.ui.timeline.PianoRoll.Edit;
import com.rethinkj.ui.timeline.PianoRoll.State;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** The optional velocity strip of a piano roll. Each stem follows its note's onset. */
final class PianoVelocity {
  private final Theme theme = Theme.CURRENT.get();
  private final TimelineTexts texts = TimelineTexts.CURRENT.get();
  private final TimeViewport viewport;
  private final NoteSequence sequence;
  private final State state;
  private final Consumer<Edit> edit;
  private final Consumer<Set<String>> selection;
  private final float inset = theme.size().handle();
  private final List<Note> visible = new ArrayList<>();
  private final Object token = new Object();
  private List<Note> before = List.of();
  private List<Note> last;

  PianoVelocity(
      TimeViewport viewport,
      NoteSequence sequence,
      State state,
      Consumer<Edit> edit,
      Consumer<Set<String>> selection) {
    this.viewport = viewport;
    this.sequence = sequence;
    this.state = state;
    this.edit = edit;
    this.selection = selection;
    TimeSpan window = viewport.visible();
    for (String track : sequence.layout.tracks()) {
      for (Clip block : state.selection.visible(sequence.layout, track, window)) {
        if (block.span().start() >= window.start()) {
          visible.add(state.drawn(sequence.at(block)));
        }
      }
    }
  }

  El strip(TimeGrid grid, float width, float height, double playhead, int color, int noteLimit) {
    float available = Math.max(0, width - 2 * theme.space().s());
    El label = col()
        .w(width)
        .hFull()
        .shrink(0)
        .center()
        .clip()
        .gap(theme.space().s())
        .fill(theme.surface().band())
        .border(0, Math.min(width, theme.size().stroke()), 0, 0, theme.border().divider())
        .child(Label.label(Label.Variant.SMALL, texts.velocityCaption())
            .maxSize(available, Float.POSITIVE_INFINITY)
            .ellipsis());
    String value = value();
    if (!value.isEmpty()) {
      label.child(Label.label(Label.Variant.MONO, value)
          .maxSize(available, Float.POSITIVE_INFINITY)
          .ellipsis());
    }
    El bar = el().key("velocity")
        .grow(1)
        .hFull()
        .minSize(0, 0)
        .clip()
        .role(edit == null ? "img" : "slider")
        .label(texts.velocity())
        .value(value)
        .fill(theme.surface().input())
        .child(Axis.lines(theme, viewport, grid));
    bar.child(el().inert()
        .absolute(0, 0)
        .wFull()
        .hFull()
        .padding(inset, 0)
        .child(plot(color, noteLimit)));
    El line = Axis.playhead(theme, viewport.visible(), playhead);
    if (line != null) {
      bar.child(line);
    }
    if (edit != null) {
      bar.focusable()
          .focusRing(theme.accent().edge())
          .cursor(Cursor.NS_RESIZE)
          .onPointerDown((clicks, modifiers, x, y) -> press(bar, modifiers, x, y))
          .coalesceDragMoves(true)
          .onDrag(this::drag);
    }
    return row()
        .wFull()
        .h(height)
        .shrink(0)
        .clip()
        .child(label)
        .child(viewport.navigate(bar))
        .child(el().inert()
            .absolute(0, 0)
            .wFull()
            .h(theme.size().stroke())
            .fill(theme.border().divider()));
  }

  private El plot(int color, int noteLimit) {
    El plot = el().grow(1).minSize(0, 0).segmentSpace(1, 1);
    if (visible.size() > noteLimit) {
      PianoOverview.draw(plot, (width, height) -> plot.segments(overview(color, width, height)));
    } else {
      List<Segment> marks = new ArrayList<>();
      stems(marks, color, false);
      stems(marks, theme.chart().color(1), true);
      plot.segments(marks);
    }
    return plot;
  }

  private String value() {
    int min = 128;
    int max = -1;
    for (String id : state.selected()) {
      Note note = sequence.get(id);
      if (note != null) {
        int velocity = state.drawn(note).velocity();
        min = Math.min(min, velocity);
        max = Math.max(max, velocity);
      }
    }
    if (max < 0) {
      return "";
    }
    return min == max
        ? Integer.toString(min)
        : texts.interval(Integer.toString(min), Integer.toString(max));
  }

  private void stems(List<Segment> marks, int color, boolean selected) {
    for (Note note : visible) {
      if (state.selected().contains(note.id()) == selected) {
        mark(marks, note, color, true);
      }
    }
  }

  private List<Segment> overview(int color, float width, float height) {
    // Keep distinct dots for chords. Each bucket holds an actual note so the dot stays
    // at its exact time and velocity. Hit testing still sees all the notes.
    float diameter = theme.space().m();
    int columns = PianoOverview.columns(2 * width / diameter);
    int levels = (int) Math.clamp(Math.ceil(height / diameter), 1, 127);
    Note[][] dots = new Note[columns][];
    Note[][] highlights = new Note[columns][];
    TimeSpan window = viewport.visible();
    for (Note note : visible) {
      Note[][] layer = state.selected().contains(note.id()) ? highlights : dots;
      int x = Math.clamp((int) (window.position(note.span().start()) * columns), 0, columns - 1);
      int y = Math.round(note.velocity() * levels / 127f);
      if (layer[x] == null) {
        layer[x] = new Note[levels + 1];
      }
      if (layer[x][y] == null || note.velocity() > layer[x][y].velocity()) {
        layer[x][y] = note;
      }
    }
    List<Segment> marks = new ArrayList<>();
    columns(marks, dots, color);
    columns(marks, highlights, theme.chart().color(1));
    return marks;
  }

  private void columns(List<Segment> marks, Note[][] dots, int color) {
    for (Note[] column : dots) {
      if (column == null) {
        continue;
      }
      boolean stem = true;
      for (int i = column.length - 1; i >= 0; i--) {
        if (column[i] != null) {
          mark(marks, column[i], color, stem);
          stem = false;
        }
      }
    }
  }

  private void mark(List<Segment> marks, Note note, int color, boolean stem) {
    float x = (float) viewport.visible().position(note.span().start());
    float y = 1 - note.velocity() / 127f;
    if (stem) {
      marks.add(new Segment(x, 1, x, y, theme.size().indicator(), color));
    }
    marks.add(new Segment(x, y, x, y, theme.space().m(), color));
  }

  private void press(El bar, int modifiers, double x, double y) {
    state.selection.pending = null;
    Note hit = nearest(bar, x, y);
    if (hit == null) {
      select(Set.of());
      return;
    }
    if ((modifiers & (Key.SHIFT | Key.CONTROL)) != 0) {
      Set<String> ids = new HashSet<>(state.selected());
      if (!ids.add(hit.id())) {
        ids.remove(hit.id());
        select(ids);
        return;
      }
      select(ids);
    } else if (!state.selected().contains(hit.id())) {
      select(Set.of(hit.id()));
    }
    before = selected();
    state.selection.pending = token;
  }

  private Note nearest(El bar, double x, double y) {
    double best = Double.POSITIVE_INFINITY;
    Note result = null;
    for (Note note : visible) {
      double dx = x - viewport.visible().position(note.span().start()) * bar.width();
      if (Math.abs(dx) <= inset) {
        double dy = y - inset - (1 - note.velocity() / 127.0) * (bar.height() - 2 * inset);
        double distance = Math.hypot(dx, dy);
        if (dy >= -inset
            && (distance < best || distance == best && state.selected().contains(note.id()))) {
          best = distance;
          result = note;
        }
      }
    }
    return result;
  }

  private void select(Set<String> ids) {
    if (!state.selected().equals(ids)) {
      state.select(ids);
      if (selection != null) {
        selection.accept(state.selected());
      }
    }
  }

  private List<Note> selected() {
    return sequence.layout.selected(state.selected()).stream().map(sequence::at).toList();
  }

  private void drag(Drag event) {
    if (before.isEmpty() || state.selection.pending != token) {
      return;
    }
    if (event.phase() == Drag.Phase.CANCEL || event.height() <= 2 * inset || stale()) {
      finish(before);
      return;
    }
    int delta = Math.round(-event.dy() * 127 / (event.height() - 2 * inset));
    List<Note> after = shifted(before, delta);
    if (event.phase() == Drag.Phase.END) {
      finish(after);
    } else if (!after.equals(last)) {
      last = after;
      Map<Note, Note> preview = new HashMap<>();
      for (int i = 0; i < before.size(); i++) {
        preview.put(before.get(i), after.get(i));
      }
      state.velocities = preview;
      edit.accept(new Edit(PREVIEW, VELOCITY, before, after));
    }
  }

  private void finish(List<Note> after) {
    state.selection.pending = null;
    state.velocities = Map.of();
    state.velocityStale = false;
    if (last != null) {
      edit.accept(new Edit(before.equals(after) ? CANCEL : COMMIT, VELOCITY, before, after));
    }
  }

  private boolean stale() {
    return state.velocityStale
        || state.current != sequence
            && before.stream().anyMatch(note -> !note.equals(state.current.get(note.id())));
  }

  static List<Note> shifted(List<Note> notes, int delta) {
    for (Note note : notes) {
      delta = Math.clamp(delta, -note.velocity(), 127 - note.velocity());
    }
    int by = delta;
    return notes.stream().map(note -> note.withVelocity(note.velocity() + by)).toList();
  }
}
