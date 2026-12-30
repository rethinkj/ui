package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.timeline.ClipLane.Action.DELETE;
import static com.rethinkj.ui.timeline.ClipLane.Action.MOVE;
import static com.rethinkj.ui.timeline.ClipLane.Action.TRIM_END;
import static com.rethinkj.ui.timeline.ClipLane.Action.TRIM_START;
import static com.rethinkj.ui.timeline.ClipLane.Phase.CANCEL;
import static com.rethinkj.ui.timeline.ClipLane.Phase.COMMIT;
import static com.rethinkj.ui.timeline.ClipLane.Phase.PREVIEW;

import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.ClipLane.Action;
import com.rethinkj.ui.timeline.ClipLane.Edit;
import com.rethinkj.ui.timeline.ClipLane.Options;
import com.rethinkj.ui.timeline.ClipLane.State;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Input stays with the lane even if the grabbed block moves to another track. */
final class ClipInput {
  private final TimeViewport viewport;
  private final TimeGrid grid;
  private final ClipLayout layout;
  private final int row;
  private final State state;
  private final Consumer<Edit> edit;
  private final Options options;
  private final ClipCapture.Row placement = ClipCapture.CURRENT.get();
  private final ClipCapture capture = placement.capture();
  private final Object token = new Object();
  private Set<String> initial;
  private Set<String> extend;
  private double anchor;
  private Clip grabbed;
  private Action action;
  private List<Clip> before;

  ClipInput(
      TimeViewport viewport,
      TimeGrid grid,
      ClipLayout layout,
      int row,
      State state,
      Consumer<Edit> edit,
      Options options) {
    this.viewport = viewport;
    this.grid = grid;
    this.layout = layout;
    this.row = row;
    this.state = state;
    this.edit = edit;
    this.options = options;
  }

  El install(El lane, Theme theme) {
    installPointer(lane, theme);
    return capture
        .keyboardTarget(lane)
        .focusable()
        .focusRing(theme.accent().edge())
        .onKey(this::key);
  }

  void installPointer(El lane, Theme theme) {
    float grip = theme.size().handle();
    El owner = capture.install(lane, this::drag);
    if (state.narrow != null) {
      // The next press may come after a missed release and after this row has scrolled away.
      owner.onPress(this::release).onAnyPointerDown(() -> state.narrow = null);
    }
    lane.onPointerDown((clicks, modifiers, x, y) -> {
      capture.capture(this::drag);
      state.pending = token;
      state.narrow = null;
      if (lane.width() > 0) {
        anchor = viewport.visible().time(x / lane.width());
        press(clicks, modifiers, grip / lane.width() * viewport.visible().length());
      }
    });
  }

  private void release() {
    String id = state.narrow;
    state.pending = null;
    state.narrow = null;
    if (id != null && layout.get(id) != null) {
      select(Set.of(id));
    }
  }

  private void press(int clicks, int modifiers, double grip) {
    // A replacement press can cancel a preview without a build between the two events.
    List<Clip> clips = layout.visible(layout.tracks().get(row), viewport.visible());
    initial = state.selected();
    boolean adding = (modifiers & (Key.SHIFT | Key.CONTROL)) != 0;
    extend = adding ? initial : Set.of();
    for (Clip clip : clips.reversed()) {
      if (anchor >= clip.span().start() && anchor <= clip.span().end()) {
        pressClip(clip, adding, grip, clicks);
        return;
      }
    }
    select(extend);
    if (clicks == 2 && options.create != null) {
      state.pending = null;
      options.create.accept(
          layout.tracks().get(row), Axis.snapped(anchor, modifiers, grid, viewport.duration()));
    }
  }

  private void pressClip(Clip clip, boolean adding, double grip, int clicks) {
    if (adding) {
      Set<String> ids = new HashSet<>(initial);
      if (!ids.add(clip.id())) {
        ids.remove(clip.id());
        select(ids);
        initial = null;
        return;
      }
      select(ids);
    } else if (!initial.contains(clip.id())) {
      select(Set.of(clip.id()));
    } else if (initial.size() > 1) {
      state.narrow = clip.id();
    }
    grabbed = clip;
    action = partAt(clip.span(), grip);
    before = action == MOVE ? layout.selected(state.selected()) : List.of(clip);
    if (clicks == 2 && options.open != null) {
      state.pending = null;
      state.narrow = null;
      options.open.accept(clip);
    }
  }

  private Action partAt(TimeSpan span, double grip) {
    TimeSpan visible = viewport.visible();
    double length = Math.min(visible.end(), span.end()) - Math.max(visible.start(), span.start());
    double edge = Math.min(grip, length / 4);
    if (span.start() >= viewport.visible().start() && anchor - span.start() <= edge) {
      return TRIM_START;
    }
    if (span.end() <= viewport.visible().end() && span.end() - anchor <= edge) {
      return TRIM_END;
    }
    return MOVE;
  }

  private void select(Set<String> ids) {
    if (!ids.equals(state.selected())) {
      state.select(ids);
      if (options.selection != null) {
        options.selection.accept(state.selected());
      }
    }
  }

  private void drag(Drag event, int modifiers) {
    if (initial == null || state.pending != token) {
      return;
    }
    state.narrow = null;
    if (stale()) {
      state.pending = null;
      if (state.preview != null) {
        finish(before);
      } else if (state.marquee != null) {
        state.marquee = null;
        select(surviving(initial));
      }
      return;
    }
    if (event.phase() == Drag.Phase.CANCEL || event.phase() == Drag.Phase.END) {
      state.pending = null;
    }
    if (grabbed == null) {
      marquee(event);
    } else {
      dragClip(event, modifiers);
    }
  }

  private void dragClip(Drag event, int modifiers) {
    if (event.phase() == Drag.Phase.CANCEL) {
      finish(before);
      return;
    }
    if (!Double.isFinite(capture.fraction(event)) || event.height() <= 0) {
      if (event.phase() == Drag.Phase.END) {
        finish(before);
      }
      return;
    }
    TimeSpan span = grabbed.span();
    double reference = action == TRIM_END ? span.end() : span.start();
    double time =
        Axis.dragged(viewport, grid, reference, anchor, capture.fraction(event), modifiers);
    List<Clip> after = action == MOVE
        ? move(before, time - reference, rowAt(event) - row)
        : List.of(trim(grabbed, time, action));
    if (event.phase() == Drag.Phase.END) {
      finish(after);
    } else if (state.preview == null || !state.preview.edit.after().equals(after)) {
      Edit change = new Edit(PREVIEW, action, before, after);
      state.preview = new ClipLane.Preview(change);
      edit.accept(change);
    }
  }

  private boolean stale() {
    ClipLayout current = state.current;
    return current != layout
        && (!current.tracks().equals(layout.tracks())
            || before != null && !current.containsAll(before));
  }

  private void finish(List<Clip> after) {
    state.preview = null;
    edit.accept(new Edit(before.equals(after) ? CANCEL : COMMIT, action, before, after));
  }

  private int rowAt(Drag event) {
    return capture.row(event, placement.index(), row, layout.tracks().size(), options.heights);
  }

  private void marquee(Drag event) {
    if (event.phase() == Drag.Phase.CANCEL) {
      state.marquee = null;
      select(surviving(initial));
      return;
    }
    if (Double.isFinite(capture.fraction(event)) && event.height() > 0) {
      int other = rowAt(event);
      state.firstRow = Math.min(row, other);
      state.lastRow = Math.max(row, other);
      double end = viewport.visible().time(capture.fraction(event));
      state.marquee =
          end == anchor ? null : new TimeSpan(Math.min(anchor, end), Math.max(anchor, end));
      select(inMarquee());
    }
    if (event.phase() == Drag.Phase.END) {
      state.marquee = null;
    }
  }

  private Set<String> surviving(Set<String> original) {
    Set<String> ids = new HashSet<>(original);
    if (state.current != layout) {
      ids.removeIf(id -> state.current.get(id) == null);
    }
    return ids;
  }

  private Set<String> inMarquee() {
    Set<String> ids = surviving(extend);
    if (state.marquee != null) {
      for (int i = state.firstRow; i <= state.lastRow; i++) {
        for (Clip clip : state.current.visible(state.current.tracks().get(i), state.marquee)) {
          ids.add(clip.id());
        }
      }
    }
    return ids;
  }

  private List<Clip> move(List<Clip> clips, double delta, int rows) {
    int last = layout.tracks().size() - 1;
    for (Clip clip : clips) {
      delta = Math.clamp(
          delta, -clip.span().start(), viewport.duration() - clip.span().end());
      int index = layout.row(clip.track());
      rows = Math.clamp(rows, -index, last - index);
    }
    List<Clip> result = new ArrayList<>(clips.size());
    for (Clip clip : clips) {
      String track = layout.tracks().get(layout.row(clip.track()) + rows);
      double start = Math.max(0, clip.span().start() + delta);
      double end = Math.min(viewport.duration(), clip.span().end() + delta);
      if (start >= end) {
        return clips;
      }
      result.add(clip.at(track, new TimeSpan(start, end)));
    }
    return result;
  }

  private Clip trim(Clip clip, double time, Action part) {
    TimeSpan span = clip.span();
    double minimum = Math.min(grid.step(), span.length());
    if (part == TRIM_START) {
      double latest = Math.clamp(span.end() - minimum, span.start(), Math.nextDown(span.end()));
      return clip.at(clip.track(), new TimeSpan(Math.clamp(time, 0, latest), span.end()));
    }
    double earliest = Math.clamp(span.start() + minimum, Math.nextUp(span.start()), span.end());
    return clip.at(
        clip.track(), new TimeSpan(span.start(), Math.clamp(time, earliest, viewport.duration())));
  }

  boolean key(Key key) {
    if (state.preview != null || state.marquee != null) {
      return false;
    }
    boolean handled = handleKey(key);
    if (handled) {
      state.pending = null;
      state.narrow = null;
    }
    return handled;
  }

  private boolean handleKey(Key key) {
    List<Clip> selected = layout.selected(state.selected());
    if (key.modifiers() == Key.CONTROL
        && key.name().equals("D")
        && !selected.isEmpty()
        && options.duplicate != null) {
      options.duplicate.accept(selected);
      return true;
    }
    if (key.modifiers() != 0) {
      return false;
    }
    if (key.name().equals("Escape")) {
      select(Set.of());
      return !selected.isEmpty();
    }
    if (selected.isEmpty()) {
      return false;
    }
    return command(key, selected);
  }

  private boolean command(Key key, List<Clip> selected) {
    double start = selected.getFirst().span().start();
    List<Clip> after;
    switch (key.name()) {
      case "ArrowLeft" -> after = move(selected, Axis.nudge(grid, start, -1) - start, 0);
      case "ArrowRight" -> after = move(selected, Axis.nudge(grid, start, 1) - start, 0);
      case "ArrowUp" -> after = move(selected, 0, -1);
      case "ArrowDown" -> after = move(selected, 0, 1);
      case "Delete", "Backspace" -> {
        select(Set.of());
        edit.accept(new Edit(COMMIT, DELETE, selected, List.of()));
        return true;
      }
      default -> {
        return false;
      }
    }
    if (!selected.equals(after)) {
      if (after.stream().noneMatch(clip -> viewport.visible().overlaps(clip.span()))) {
        viewport.revealBlock(after.getFirst().span());
      }
      edit.accept(new Edit(COMMIT, MOVE, selected, after));
    }
    return true;
  }
}
