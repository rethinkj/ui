package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.ScrollState;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Tooltip;
import com.rethinkj.ui.timeline.ClipLane.Phase;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import com.rethinkj.ui.timeline.NoteSequence.Note;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * A note editor for the 128 MIDI pitches. Higher pitches are above lower ones. Notes share the
 * time scale, selection gestures and trim handles of {@link ClipLane}. The application supplies
 * notes and handles edits. No device or playback engine is needed.
 */
public final class PianoRoll {
  private PianoRoll() {}

  /** How the selection changes. */
  public enum Action {
    MOVE,
    TRIM_START,
    TRIM_END,
    DELETE,
    VELOCITY
  }

  /**
   * An edit to existing notes, with matching IDs in the same order. Only a commit changes the
   * sequence. Deletion leaves an empty result.
   */
  public record Edit(Phase phase, Action action, List<Note> before, List<Note> after) {
    public Edit {
      Objects.requireNonNull(phase, "phase");
      Objects.requireNonNull(action, "action");
      before = List.copyOf(before);
      after = List.copyOf(after);
      List<String> ids = before.stream().map(Note::id).toList();
      if (ids.isEmpty() || ids.stream().distinct().count() != ids.size()) {
        throw new IllegalArgumentException("Expected a selection of distinct notes");
      }
      List<String> expected = action == Action.DELETE ? List.of() : ids;
      if (!expected.equals(after.stream().map(Note::id).toList())) {
        throw new IllegalArgumentException("Unexpected note IDs in the edit");
      }
    }
  }

  /** Per-view selection, vertical scroll position and drag preview. */
  public static final class State {
    final ClipLane.State selection = new ClipLane.State();
    private final ScrollState scroll = new ScrollState();
    private int top = 72;
    private int reveal;
    private Object revealKey;
    private float rowHeight;
    NoteSequence current;
    Map<Note, Note> velocities = Map.of();
    boolean velocityStale;

    Note drawn(Note note) {
      return velocityStale ? note : velocities.getOrDefault(note, note);
    }

    /** IDs in the selection, independent of pitch and time. */
    public Set<String> selected() {
      return selection.selected();
    }

    /** Replaces the selection, for example from another editor. */
    public void select(Set<String> ids) {
      selection.select(ids);
    }

    /** Scrolls to put this pitch at the top on the next build, subject to the scroll limits. */
    public void topPitch(int pitch) {
      top = NoteSequence.checkPitch(pitch);
      revealKey = null;
    }

    /** The pitch list's vertical scroll position. */
    public ScrollState scroll() {
      return scroll;
    }

    private void prepare(NoteSequence sequence, float height) {
      if (current != sequence) {
        // A chord is one edit. Hide the whole preview if any of its notes has changed.
        velocityStale |=
            velocities.keySet().stream().anyMatch(note -> !note.equals(sequence.get(note.id())));
        current = sequence;
      }
      if (top >= 0) {
        scroll.scrollTo(0, (127 - top) * (double) height);
        top = -1;
      } else if (height != rowHeight) {
        scroll.scrollTo(0, scroll.y() / rowHeight * height);
      }
      rowHeight = height;
    }
  }

  /** Display, selection and host callbacks. */
  public static final class Options {
    private double position;
    private DoubleConsumer seek;
    private Ruler.Options ruler = Ruler.options();
    private float height;
    private IntFunction<String> keyLabels;
    private float keyWidth;
    private Integer color;
    private float velocity;
    private int noteLimit = Integer.MAX_VALUE;
    private IntConsumer audition;
    private Consumer<Set<String>> selection;
    private BiConsumer<Integer, Double> create;
    private Consumer<List<Note>> duplicate;

    private Options() {}

    /** Sets the playhead time and an optional seek handler. */
    public Options playhead(double time, DoubleConsumer onSeek) {
      position = time;
      seek = onSeek;
      return this;
    }

    /** Pass ruler options to share a loop with an arrangement. */
    public Options ruler(Ruler.Options options) {
      ruler = Objects.requireNonNull(options, "options");
      return this;
    }

    /** Height per semitone in logical pixels. Changing it keeps the top pitch in view. */
    public Options rowHeight(float pixels) {
      if (!(pixels > 0 && Float.isFinite(pixels))) {
        throw new IllegalArgumentException("Expected a finite positive row height");
      }
      height = pixels;
      return this;
    }

    /**
     * Labels the piano keys by MIDI pitch, for example with drum names. A null function or a
     * null or blank result keeps the localized pitch name. Rows look up labels as they come
     * into view, so the function should be quick. Hover over a cut label or give its key
     * keyboard focus with {@link #onAudition} enabled to see the full text.
     */
    public Options keyLabels(IntFunction<String> labels) {
      keyLabels = labels;
      return this;
    }

    /** Width of the key column in logical pixels. Defaults to three times the control height. */
    public Options keyWidth(float pixels) {
      if (!(pixels > 0 && Float.isFinite(pixels))) {
        throw new IllegalArgumentException("Expected a finite positive key width");
      }
      keyWidth = pixels;
      return this;
    }

    /** Adds a velocity editor of the given height below the pitch rows. */
    public Options velocityLane(float pixels) {
      if (!(pixels > 0 && Float.isFinite(pixels))) {
        throw new IllegalArgumentException("Expected a finite positive velocity lane height");
      }
      velocity = pixels;
      return this;
    }

    /**
     * Draws a pitch row as an overview above this many visible notes. The velocity lane
     * counts visible starts across all pitches separately. Dense rows report note and
     * selection counts in place of individual blocks and their resize cursors. Input still
     * uses the exact notes. Zooming in to the limit or below restores the individual marks.
     *
     * @param limit positive number of notes to show in full detail, unlimited by default
     */
    public Options denseNotes(int limit) {
      if (limit < 1) {
        throw new IllegalArgumentException("Expected a positive note limit");
      }
      noteLimit = limit;
      return this;
    }

    /** Note color as 0xAARRGGBB. Defaults to the first chart color. */
    public Options color(int argb) {
      color = argb;
      return this;
    }

    /** Clicking a piano key requests a single audition of that pitch. */
    public Options onAudition(IntConsumer handler) {
      audition = handler;
      return this;
    }

    /** Called with the selected IDs after a selection change from input. */
    public Options onSelection(Consumer<Set<String>> handler) {
      selection = handler;
      return this;
    }

    /** Double-clicking an empty spot requests a new note at this pitch and time. */
    public Options onCreate(BiConsumer<Integer, Double> handler) {
      create = handler;
      return this;
    }

    /** Control+D requests copies of the selection. The app supplies new IDs. */
    public Options onDuplicate(Consumer<List<Note>> handler) {
      duplicate = handler;
      return this;
    }
  }

  /** Default piano roll options. */
  public static Options options() {
    return new Options();
  }

  /** A piano roll with default {@link #options()}. */
  public static El pianoRoll(
      TimeViewport viewport,
      TimeGrid grid,
      NoteSequence sequence,
      State state,
      Consumer<Edit> onEdit) {
    return pianoRoll(viewport, grid, sequence, state, onEdit, options());
  }

  /**
   * @param viewport the part of the time axis to show
   * @param grid the ruler's time grid and edit step
   * @param sequence notes indexed by ID, pitch and time
   * @param state selection and scrolling for this view
   * @param onEdit receives previews, commits and cancellations, or null for a read-only sequence
   * @param options appearance, playhead and host actions
   */
  public static El pianoRoll(
      TimeViewport viewport,
      TimeGrid grid,
      NoteSequence sequence,
      State state,
      Consumer<Edit> onEdit,
      Options options) {
    Objects.requireNonNull(viewport, "viewport");
    Objects.requireNonNull(grid, "grid");
    Objects.requireNonNull(sequence, "sequence");
    Objects.requireNonNull(state, "state");
    Objects.requireNonNull(options, "options");
    if (sequence.layout.end() > viewport.duration()) {
      throw new IllegalArgumentException("Notes must be inside the timeline");
    }
    return new View(viewport, grid, sequence, state, onEdit, options).build();
  }

  private static final class View {
    private final Theme theme = Theme.CURRENT.get();
    private final TimelineTexts texts = TimelineTexts.CURRENT.get();
    private final TimeViewport viewport;
    private final TimeGrid grid;
    private final NoteSequence sequence;
    private final State state;
    private final Consumer<Edit> edit;
    private final Options options;
    private final float keyWidth;
    private final int ink;
    private final List<Segment> subdivisions;
    private final ClipLane.Options actions;

    private View(
        TimeViewport viewport,
        TimeGrid grid,
        NoteSequence sequence,
        State state,
        Consumer<Edit> edit,
        Options options) {
      this.viewport = viewport;
      this.grid = grid;
      this.sequence = sequence;
      this.state = state;
      this.edit = edit;
      this.options = options;
      keyWidth = options.keyWidth > 0 ? options.keyWidth : 3 * theme.size().control();
      ink = options.color == null ? theme.chart().color(0) : options.color;
      subdivisions = subdivisions();
      actions = actions();
    }

    private List<Segment> subdivisions() {
      TimeSpan visible = viewport.visible();
      if (viewport.width() * grid.step() / visible.length() < theme.space().m()) {
        return List.of();
      }
      int color = Colors.alpha(theme.border().divider(), theme.chart().area());
      List<Segment> lines = new ArrayList<>();
      for (TimeGrid.Tick tick : grid.ticks(visible, grid.step())) {
        float x = (float) visible.position(tick.time());
        lines.add(new Segment(x, 0, x, 1, theme.size().stroke(), color));
      }
      return List.copyOf(lines);
    }

    private El build() {
      float height = options.height > 0 ? options.height : theme.size().controlSmall();
      state.prepare(sequence, height);
      El corner = row()
          .wFull()
          .hFull()
          .center()
          .child(
              Label.label(Label.Variant.SMALL, texts.pianoRoll()).minSize(0, 0).ellipsis());
      El roll = Timeline.timeline(
              viewport,
              grid,
              128,
              this::track,
              Timeline.options()
                  .headers(keyWidth, corner)
                  .trackHeight(height)
                  .scroll(state.scroll)
                  .trackEditor(edit == null ? null : this::configureTracks)
                  .playhead(options.position, options.seek)
                  .ruler(options.ruler))
          .label(texts.pianoRoll());
      if (options.velocity == 0) {
        return roll;
      }
      PianoVelocity velocity =
          new PianoVelocity(viewport, sequence, state, edit, options.selection);
      float laneHeight = Math.max(options.velocity, theme.size().controlSmall());
      El strip =
          velocity.strip(grid, keyWidth, laneHeight, options.position, ink, options.noteLimit);
      if (edit != null) {
        strip.onKey(key -> command(key, true));
      }
      return col()
          .wFull()
          .hFull()
          .minSize(0, 0)
          .clip()
          .child(col().wFull().grow(1).basis(0).minSize(0, 0).clip().child(roll))
          .child(strip);
    }

    private void configureTracks(El tracks) {
      tracks
          .onKey(key -> command(key, false))
          .reveal(state.revealKey, 0, state.reveal * state.rowHeight, 0, state.rowHeight);
    }

    private Timeline.Track track(int row) {
      int pitch = 127 - row;
      String pitchName = texts.pitch(pitch);
      String id = NoteSequence.pitchId(pitch);
      boolean sharp = switch (pitch % 12) {
        case 1, 3, 6, 8, 10 -> true;
        default -> false;
      };
      El lane = el().wFull()
          .hFull()
          .clip()
          .role("listbox")
          .label(pitchName)
          .fill(sharp ? theme.surface().input() : theme.surface().panel())
          .segmentSpace(1, 1)
          .segments(subdivisions)
          .child(Axis.lines(theme, viewport, grid));
      TimeSpan visible = viewport.visible();
      List<Clip> notes = state.selection.visible(sequence.layout, id, visible);
      if (notes.size() > options.noteLimit) {
        PianoOverview.notes(
            lane, notes, visible, state.selected(), clip -> color(state.drawn(sequence.at(clip))));
      } else {
        blocks(lane, notes, visible);
      }
      if (edit != null) {
        install(lane, row);
      }
      return new Timeline.Track("pitch-" + pitch, pianoKey(pitch, pitchName, sharp), lane);
    }

    private El pianoKey(int pitch, String pitchName, boolean sharp) {
      int panel = theme.surface().panel();
      int text = theme.text().primary();
      boolean light = Colors.luminance(panel) > Colors.luminance(text);
      int white = light ? panel : text;
      int black = light ? text : panel;
      String custom = options.keyLabels == null ? null : options.keyLabels.apply(pitch);
      boolean named = custom != null && !custom.isBlank();
      String label = named ? custom : pitchName;
      El key = row()
          .wFull()
          .hFull()
          .clip()
          .fill(white)
          .label(label)
          .role(options.audition == null ? "img" : "button");
      float third = keyWidth / 3;
      El face = row()
          .hFull()
          .align(Style.Align.CENTER)
          .justify(Style.Content.END)
          .clip()
          .padding(0, Math.min(theme.space().m(), third))
          .fill(sharp ? black : white)
          .child(Label.label(Label.Variant.SMALL, label)
              .color(sharp ? white : black)
              .minSize(0, 0)
              .ellipsis());
      if (sharp) {
        // Keep the white end of the key proportional up to the default width.
        face.w(keyWidth - Math.min(theme.size().control(), third))
            .radius(0, theme.radius().small(), theme.radius().small(), 0);
      } else {
        face.wFull();
      }
      if (options.audition != null) {
        key.cursor(Cursor.POINTER)
            .focusable()
            .focusRing(theme.accent().edge())
            .onPress(() -> options.audition.accept(pitch));
      }
      if (named) {
        key.value(pitchName);
      }
      return Tooltip.whenShortened(key.child(face), label);
    }

    private int color(Note note) {
      int accent = state.selected().contains(note.id()) ? theme.chart().color(1) : ink;
      return Colors.mix(theme.surface().band(), accent, (1 + note.velocity() / 127.0) / 2);
    }

    private void blocks(El lane, List<Clip> notes, TimeSpan visible) {
      TimeSpan[] labels = needsLabelLayout(notes) ? uncovered(notes, visible) : null;
      for (int i = 0; i < notes.size(); i++) {
        Clip clip = notes.get(i);
        TimeSpan space = labels == null ? clip.span() : labels[i];
        lane.child(block(state.drawn(sequence.at(clip)), visible, space));
      }
    }

    // The usual row is in start order with no overlaps. A drag can append notes out of order.
    private boolean needsLabelLayout(List<Clip> notes) {
      if (viewport.width() < theme.size().controlLarge()
          || state.rowHeight < theme.size().step()) {
        return false;
      }
      for (int i = 1; i < notes.size(); i++) {
        if (notes.get(i).span().start() < notes.get(i - 1).span().end()) {
          return true;
        }
      }
      return false;
    }

    private TimeSpan[] uncovered(List<Clip> notes, TimeSpan visible) {
      // Work from the topmost note down. Each block consumes the free intervals it touches
      // and can leave at most two fragments, regardless of how many notes overlap it.
      NavigableMap<Double, Double> free = new TreeMap<>();
      free.put(visible.start(), visible.end());
      TimeSpan[] spaces = new TimeSpan[notes.size()];
      double minimum = theme.size().controlLarge() / (double) viewport.width() * visible.length();
      for (int i = notes.size() - 1; i >= 0 && !free.isEmpty(); i--) {
        spaces[i] = reserve(free, notes.get(i).span(), minimum);
      }
      return spaces;
    }

    private static TimeSpan reserve(
        NavigableMap<Double, Double> free, TimeSpan note, double minimum) {
      TimeSpan space = null;
      var gap = free.floorEntry(note.start());
      if (gap == null || gap.getValue() <= note.start()) {
        gap = free.ceilingEntry(note.start());
      }
      while (gap != null && gap.getKey() < note.end()) {
        double left = Math.max(note.start(), gap.getKey());
        double right = Math.min(note.end(), gap.getValue());
        if (space == null && right - left >= minimum) {
          space = new TimeSpan(left, right);
        }
        free.remove(gap.getKey());
        if (gap.getKey() < left) {
          free.put(gap.getKey(), left);
        }
        if (right < gap.getValue()) {
          free.put(right, gap.getValue());
        }
        gap = free.higherEntry(gap.getKey());
      }
      return space;
    }

    private El block(Note note, TimeSpan visible, TimeSpan space) {
      boolean selected = state.selected().contains(note.id());
      int color = color(note);
      String interval = texts.interval(
          grid.format(note.span().start()), grid.format(note.span().end()));
      El block = col()
          .key(note.id())
          .hFull()
          .clip()
          .role("option")
          .selected(selected)
          .label(texts.pitch(note.pitch()))
          .value(texts.note(texts.pitch(note.pitch()), interval, note.velocity()))
          .padding(theme.size().stroke(), 0);
      El face = row()
          .inert()
          .wFull()
          .grow(1)
          .minSize(0, 0)
          .clip()
          .align(Style.Align.CENTER)
          .radius(theme.radius().small())
          .fill(color)
          .border(theme.size().stroke(), selected ? theme.text().primary() : ink);
      double start = Math.max(visible.start(), note.span().start());
      double left = space == null ? start : Math.max(visible.start(), space.start());
      double right = space == null ? start : Math.min(visible.end(), space.end());
      double labelSpace = (right - left) / visible.length() * viewport.width();
      if (labelSpace >= theme.size().controlLarge()
          && state.rowHeight >= theme.size().step()) {
        int textColor = theme.text().primary();
        int panel = theme.surface().panel();
        int text =
            Colors.contrast(color, textColor) > Colors.contrast(color, panel) ? textColor : panel;
        float inset = theme.space().s() + theme.size().stroke();
        float offset = (float) ((left - start) / visible.length() * viewport.width());
        face.padding(0, theme.space().s(), 0, theme.space().s() + offset)
            .child(Label.label(Label.Variant.SMALL, texts.pitch(note.pitch()))
                .color(text)
                .maxSize(Math.max(0, (float) labelSpace - 2 * inset), Float.POSITIVE_INFINITY)
                .ellipsis());
      }
      block.child(face);
      if (edit != null) {
        ClipLane.grips(theme, block, note.span(), visible, false);
      }
      return Axis.span(block, visible, note.span());
    }

    private ClipLane.Options actions() {
      ClipLane.Options input = ClipLane.options().onSelection(options.selection);
      if (options.create != null) {
        input.onCreate((pitch, time) -> options.create.accept(Integer.parseInt(pitch), time));
      }
      if (options.duplicate != null) {
        input.onDuplicate(
            clips -> options.duplicate.accept(clips.stream().map(sequence::at).toList()));
      }
      return input;
    }

    private ClipInput input(int row) {
      return new ClipInput(
          viewport, grid, sequence.layout, row, state.selection, this::changed, actions);
    }

    private void install(El lane, int row) {
      ClipLane.State selection = state.selection;
      if (selection.marquee != null
          && viewport.visible().overlaps(selection.marquee)
          && row >= selection.firstRow
          && row <= selection.lastRow) {
        lane.child(Axis.span(el().inert().hFull(), viewport.visible(), selection.marquee)
            .fill(theme.accent().selection())
            .border(theme.size().stroke(), theme.accent().edge()));
      }
      lane.focusable().focusRing(theme.accent().edge());
      input(row).installPointer(lane, theme);
    }

    private void changed(ClipLane.Edit change) {
      Action action = switch (change.action()) {
        case MOVE -> Action.MOVE;
        case DELETE -> Action.DELETE;
        case TRIM_START -> Action.TRIM_START;
        case TRIM_END -> Action.TRIM_END;
      };
      edit.accept(new Edit(
          change.phase(),
          action,
          change.before().stream().map(sequence::at).toList(),
          change.after().stream().map(sequence::at).toList()));
    }

    private boolean command(Key key, boolean velocity) {
      if (state.selection.preview != null
          || state.selection.marquee != null
          || !state.velocities.isEmpty()) {
        return false;
      }
      int sign = switch (key.name()) {
        case "ArrowUp" -> 1;
        case "ArrowDown" -> -1;
        default -> 0;
      };
      if (sign == 0
          || key.modifiers() != 0 && key.modifiers() != Key.SHIFT && key.modifiers() != Key.ALT) {
        // These commands use the selection, independent of the row under the pointer.
        return input(0).key(key);
      }
      List<Note> selected =
          sequence.layout.selected(state.selected()).stream().map(sequence::at).toList();
      if (selected.isEmpty()) {
        return false;
      }
      state.selection.pending = null;
      state.selection.narrow = null;
      boolean transpose = key.modifiers() == Key.SHIFT || key.modifiers() == 0 && !velocity;
      adjust(selected, key.modifiers() == Key.SHIFT ? sign * 12 : sign, transpose);
      return true;
    }

    private void adjust(List<Note> selected, int delta, boolean pitches) {
      List<Note> next =
          pitches ? transpose(selected, delta) : PianoVelocity.shifted(selected, delta);
      if (next.equals(selected)) {
        return;
      }
      if (pitches) {
        int edge = delta > 0
            ? next.stream().mapToInt(Note::pitch).max().orElseThrow()
            : next.stream().mapToInt(Note::pitch).min().orElseThrow();
        state.reveal = 127 - edge;
        state.revealKey = new Object();
        if (next.stream().noneMatch(note -> viewport.visible().overlaps(note.span()))) {
          viewport.revealBlock(next.getFirst().span());
        }
      }
      edit.accept(new Edit(Phase.COMMIT, pitches ? Action.MOVE : Action.VELOCITY, selected, next));
    }

    private static List<Note> transpose(List<Note> notes, int steps) {
      for (Note note : notes) {
        steps = Math.clamp(steps, -note.pitch(), 127 - note.pitch());
      }
      int by = steps;
      return notes.stream()
          .map(note -> new Note(note.id(), note.pitch() + by, note.span(), note.velocity()))
          .toList();
    }
  }
}
