package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.RowHeights;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/**
 * One track of selectable clips. Use one {@link ClipLayout} and one {@link State} across the
 * tracks of a {@link Timeline}. The app owns the committed clips and their source material.
 */
public final class ClipLane {
  private ClipLane() {}

  /** An edit in a drag or a single keyboard command. */
  public enum Phase {
    /** A temporary change drawn by the lane. Leave the app's model untouched. */
    PREVIEW,
    /** The one final change. The app can store it and record an undo step. */
    COMMIT,
    /** The drag ended without a change. Discard its preview. */
    CANCEL
  }

  /** Which part of the clips is changing. */
  public enum Action {
    MOVE,
    TRIM_START,
    TRIM_END,
    DELETE
  }

  /**
   * The original and proposed clips, with matching IDs in the same order. Deletion gives an
   * empty result. Canceling returns the originals. Preview and commit use the same time units
   * as the viewport.
   */
  public record Edit(Phase phase, Action action, List<Clip> before, List<Clip> after) {
    public Edit {
      Objects.requireNonNull(phase, "phase");
      Objects.requireNonNull(action, "action");
      before = List.copyOf(before);
      after = List.copyOf(after);
      if (before.isEmpty() || after.size() != (action == Action.DELETE ? 0 : before.size())) {
        throw new IllegalArgumentException("Expected matching clips for the edit");
      }
      Set<String> ids = new HashSet<>();
      for (int i = 0; i < before.size(); i++) {
        String id = before.get(i).id();
        if (!ids.add(id) || !after.isEmpty() && !id.equals(after.get(i).id())) {
          throw new IllegalArgumentException("Expected unique matching clip IDs");
        }
      }
    }
  }

  /** Passive content for the visible part of a clip, below the title or in the entire frame. */
  @FunctionalInterface
  public interface Content {
    /**
     * @param clip the clip as drawn, including a drag preview
     * @param visible the intersection of its span with the viewport, in project time
     * @return the drawing to fill that interval, or null for none
     */
    El build(Clip clip, TimeSpan visible);
  }

  /** One passive drawing for an entire track, for example when clips are a few pixels wide. */
  @FunctionalInterface
  public interface Overview {
    /**
     * @param clips visible clips in painting order, including drag previews, with their full spans
     * @param window the visible interval in project time
     * @param selected selected clip IDs across all tracks
     * @return a drawing to fill the lane, or null to leave just the grid
     */
    El build(List<Clip> clips, TimeSpan window, Set<String> selected);
  }

  /** Selection and the current preview for one set of lanes. */
  public static final class State {
    private Set<String> selected = Set.of();
    Preview preview;
    ClipLayout current;
    Object pending;
    String narrow;
    TimeSpan marquee;
    int firstRow;
    int lastRow;

    /** IDs in the selection, independent of track order or labels. */
    public Set<String> selected() {
      return selected;
    }

    /** Replaces the selection, for example from another view. */
    public void select(Set<String> ids) {
      selected = Set.copyOf(ids);
      narrow = null;
    }

    List<Clip> visible(ClipLayout layout, String track, TimeSpan window) {
      current = layout;
      List<Clip> clips = layout.visible(track, window);
      return preview == null ? clips : preview.apply(layout, track, window, clips);
    }
  }

  /** Source and destination tracks share one index for the duration of a drag preview. */
  static final class Preview {
    final Edit edit;
    private final Map<String, Changes> tracks = new HashMap<>();
    private ClipLayout checked;
    private boolean valid;

    Preview(Edit edit) {
      this.edit = edit;
      for (Clip clip : edit.before()) {
        changes(clip.track()).hidden.add(clip.id());
      }
      for (Clip clip : edit.after()) {
        changes(clip.track()).shown.add(clip);
      }
    }

    private Changes changes(String track) {
      return tracks.computeIfAbsent(track, key -> new Changes());
    }

    private List<Clip> apply(ClipLayout layout, String track, TimeSpan window, List<Clip> clips) {
      Changes changes = tracks.get(track);
      if (changes == null) {
        return clips;
      }
      // A replacement can invalidate the whole group. Both the edit and layout are snapshots.
      if (checked != layout) {
        valid = layout.containsAll(edit.before());
        checked = layout;
      }
      if (!valid) {
        return clips;
      }
      List<Clip> drawn = new ArrayList<>(clips);
      drawn.removeIf(clip -> changes.hidden.contains(clip.id()));
      for (Clip clip : changes.shown) {
        if (window.overlaps(clip.span())) {
          drawn.add(clip);
        }
      }
      return drawn;
    }

    private static final class Changes {
      final Set<String> hidden = new HashSet<>();
      final List<Clip> shown = new ArrayList<>();
    }
  }

  /** Appearance and additional actions. */
  public static final class Options {
    private ToIntFunction<Clip> color;
    private Content content;
    private boolean fullBody;
    private Overview overview;
    RowHeights heights;
    Consumer<Set<String>> selection;
    BiConsumer<String, Double> create;
    Consumer<List<Clip>> duplicate;
    Consumer<Clip> open;

    private Options() {}

    /** A track color as 0xAARRGGBB. Defaults to a chart color for the track's index. */
    public Options color(int argb) {
      return color(clip -> argb);
    }

    /** A color per visible clip as 0xAARRGGBB. Receives the clip as drawn, including a preview. */
    public Options color(ToIntFunction<Clip> color) {
      this.color = Objects.requireNonNull(color, "color");
      return this;
    }

    /** Optional content below the standard title. Replaces a previous {@link #body}. */
    public Options content(Content content) {
      this.content = content;
      fullBody = false;
      return this;
    }

    /**
     * Replaces the standard title and content with a passive drawing inside the frame. The lane
     * keeps the label, selection border, trim handles and input. Pass null for the standard title.
     */
    public Options body(Content body) {
      content = body;
      fullBody = body != null;
      return this;
    }

    /**
     * Draws the visible clips together, including selection. The lane keeps its input and
     * selection rectangle, but omits individual clip elements, titles and grips. The drawing
     * gets read-only snapshots, even for an empty lane. Pass null to resume per-clip drawing
     * with the configured colors and content.
     */
    public Options overview(Overview overview) {
      this.overview = overview;
      return this;
    }

    /** For standalone lanes with variable heights. A Timeline supplies its own row heights. */
    public Options trackHeights(RowHeights heights) {
      this.heights = heights;
      return this;
    }

    /** Called after input changes the selected IDs. */
    public Options onSelection(Consumer<Set<String>> handler) {
      selection = handler;
      return this;
    }

    /** Double-clicking an empty spot asks the app for a new clip at this track ID and time. */
    public Options onCreate(BiConsumer<String, Double> handler) {
      create = handler;
      return this;
    }

    /** Control+D requests copies of the selection. The app chooses fresh IDs and placement. */
    public Options onDuplicate(Consumer<List<Clip>> handler) {
      duplicate = handler;
      return this;
    }

    /** Double-clicking a clip opens it in the app. */
    public Options onOpen(Consumer<Clip> handler) {
      open = handler;
      return this;
    }
  }

  /** Default lane options. */
  public static Options options() {
    return new Options();
  }

  /** A lane with default {@link #options()}. */
  public static El clipLane(
      TimeViewport viewport,
      TimeGrid grid,
      ClipLayout layout,
      String track,
      State state,
      Consumer<Edit> onEdit) {
    return clipLane(viewport, grid, layout, track, state, onEdit, options());
  }

  /**
   * @param viewport the part of the time axis to show
   * @param grid the time grid for snapping
   * @param layout the tracks in display order and all their clips
   * @param track the track ID to draw
   * @param state selection and drag state shared by all tracks
   * @param onEdit the edit handler, or null for a read-only lane
   * @param options appearance, content and optional actions
   */
  public static El clipLane(
      TimeViewport viewport,
      TimeGrid grid,
      ClipLayout layout,
      String track,
      State state,
      Consumer<Edit> onEdit,
      Options options) {
    Objects.requireNonNull(viewport, "viewport");
    Objects.requireNonNull(grid, "grid");
    Objects.requireNonNull(layout, "layout");
    Objects.requireNonNull(state, "state");
    Objects.requireNonNull(options, "options");
    if (layout.end() > viewport.duration()) {
      throw new IllegalArgumentException("Clips must be inside the timeline");
    }
    int row = layout.row(track);
    Theme theme = Theme.CURRENT.get();
    El lane = el().wFull()
        .hFull()
        .clip()
        .role("listbox")
        .label(track)
        .fill(theme.surface().input())
        .child(Axis.lines(theme, viewport, grid));
    TimeSpan visible = viewport.visible();
    List<Clip> clips = state.visible(layout, track, visible);
    if (options.overview != null) {
      overview(lane, options.overview, clips, visible, state.selected());
    } else {
      for (Clip clip : clips) {
        boolean selected = state.selected.contains(clip.id());
        int ink = options.color == null ? theme.chart().color(row) : options.color.applyAsInt(clip);
        El frame = block(theme, clip, visible, ink, selected, options)
            .value(TimelineTexts.CURRENT
                .get()
                .interval(
                    grid.format(clip.span().start()), grid.format(clip.span().end())));
        if (onEdit != null) {
          grips(theme, frame, clip.span(), visible, selected);
        }
        lane.child(frame);
      }
    }
    if (state.marquee != null
        && visible.overlaps(state.marquee)
        && row >= state.firstRow
        && row <= state.lastRow) {
      lane.child(Axis.span(el().inert().hFull(), visible, state.marquee)
          .fill(theme.accent().selection())
          .border(theme.size().stroke(), theme.accent().edge()));
    }
    if (onEdit != null) {
      lane =
          new ClipInput(viewport, grid, layout, row, state, onEdit, options).install(lane, theme);
    }
    return viewport.navigate(lane);
  }

  private static void overview(
      El lane, Overview overview, List<Clip> clips, TimeSpan window, Set<String> selected) {
    int count = 0;
    for (Clip clip : clips) {
      if (selected.contains(clip.id())) {
        count++;
      }
    }
    lane.role("group").value(TimelineTexts.CURRENT.get().clipOverview(clips.size(), count));
    El drawing = overview.build(List.copyOf(clips), window, selected);
    if (drawing != null) {
      lane.child(drawing.inert().absolute(0, 0).wFull().hFull());
    }
  }

  static void grips(Theme theme, El frame, TimeSpan span, TimeSpan visible, boolean selected) {
    if (span.start() >= visible.start()) {
      frame.child(grip(theme, false, selected));
    }
    if (span.end() <= visible.end()) {
      frame.child(grip(theme, true, selected));
    }
  }

  private static El grip(Theme theme, boolean right, boolean selected) {
    El grip = el().w(theme.size().handle()).hFull().center().cursor(Cursor.EW_RESIZE);
    grip.style().position = Style.Position.ABSOLUTE;
    grip.style().top = Len.ZERO;
    grip.style().maxWidth = Len.percent(0.25f);
    if (right) {
      grip.style().right = Len.ZERO;
    } else {
      grip.style().left = Len.ZERO;
    }
    if (selected) {
      grip.child(el().w(theme.size().indicator())
          .h(theme.space().l())
          .radius(theme.radius().small())
          .fill(theme.text().primary()));
    }
    return grip;
  }

  private static El block(
      Theme theme, Clip clip, TimeSpan visible, int color, boolean selected, Options options) {
    float gap = theme.space().xs();
    int fill = Colors.mix(theme.surface().panel(), color, theme.chart().area());
    El frame = Axis.span(
        col()
            .key(clip.id())
            .role("option")
            .label(clip.label())
            .selected(selected)
            .clip()
            .hFull()
            .padding(gap, 0),
        visible,
        clip.span());
    El tile = col()
        .inert()
        .wFull()
        .grow(1)
        .minSize(0, 0)
        .clip()
        .fill(fill)
        .radius(theme.radius().small())
        .border(theme.size().stroke(), selected ? theme.text().primary() : color);
    if (!options.fullBody) {
      int background = selected ? color : theme.surface().band();
      int primary = theme.text().primary();
      int panel = theme.surface().panel();
      int text = Colors.contrast(background, primary) > Colors.contrast(background, panel)
          ? primary
          : panel;
      tile.child(el().wFull()
          .padding(gap, theme.space().s())
          .clip()
          .fill(background)
          .child(Label.label(Label.Variant.SMALL, clip.label())
              .minSize(0, 0)
              .ellipsis()
              .color(text)));
    }
    if (options.content != null) {
      TimeSpan slice = new TimeSpan(
          Math.max(visible.start(), clip.span().start()),
          Math.min(visible.end(), clip.span().end()));
      El drawing = options.content.build(clip, slice);
      if (drawing != null) {
        tile.child(col().wFull().grow(1).minSize(0, 0).clip().child(drawing));
      }
    }
    return frame.child(tile);
  }
}
