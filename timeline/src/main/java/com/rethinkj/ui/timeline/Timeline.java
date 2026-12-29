package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Drop;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.RowHeights;
import com.rethinkj.ui.ScrollState;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Theme;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * A pinned {@link Ruler} and a virtual list of tracks with a shared playhead. The track builder
 * supplies a header and a lane only for rows in or near the window. Give lanes the same
 * {@link TimeViewport} as the timeline, and leave the playhead to the timeline.
 */
public final class Timeline {
  private Timeline() {}

  /** One track. Use a distinct, stable key. The header and lane can contain any elements. */
  public record Track(String key, El header, El lane) {
    public Track {
      Objects.requireNonNull(key, "key");
      Objects.requireNonNull(header, "header");
      Objects.requireNonNull(lane, "lane");
    }
  }

  /**
   * A drop over a lane with the track key and time under the pointer. The time is unsnapped and
   * is NaN for {@link Drop.Phase#LEAVE}. The event carries the payload and phase.
   */
  public record TrackDrop(String track, double time, Drop event) {}

  /** Appearance, navigation and drop targets. */
  public static final class Options {
    private float width = Float.NaN;
    private El corner;
    private float height;
    private RowHeights heights;
    private ScrollState scroll;
    private int reveal = -1;
    private Predicate<Key> commands;
    private double position;
    private DoubleConsumer seek;
    private Ruler.Options ruler = Ruler.options();
    private Consumer<TrackDrop> drop;
    private Consumer<TrackDrop> files;

    private Options() {}

    /** Sets the width of all track headers and the optional content to the left of the ruler. */
    public Options headers(float width, El corner) {
      if (!(width >= 0 && Float.isFinite(width))) {
        throw new IllegalArgumentException("Expected a finite nonnegative header width");
      }
      this.width = width;
      this.corner = corner;
      return this;
    }

    /** Makes every track this high. */
    public Options trackHeight(float height) {
      if (!(height > 0 && Float.isFinite(height))) {
        throw new IllegalArgumentException("Expected a positive finite track height");
      }
      this.height = height;
      heights = null;
      return this;
    }

    /** Sizes each track to its content. Keep one set of row heights in the app state. */
    public Options trackHeights(RowHeights heights) {
      this.heights = Objects.requireNonNull(heights, "heights");
      return this;
    }

    /** The vertical scroll position, for example to reveal a track from another view. */
    public Options scroll(ScrollState scroll) {
      this.scroll = scroll;
      return this;
    }

    /** Scrolls just enough to show this track when the index changes. See {@link El#revealRow}. */
    public Options revealTrack(int index) {
      reveal = index;
      return this;
    }

    // Keep an editor's keyboard shortcuts on the tracks, outside the ruler's focus path.
    Options trackKeys(Predicate<Key> handler) {
      commands = handler;
      return this;
    }

    /** Sets the playhead and the ruler's seek handler. Pass null for a read-only position. */
    public Options playhead(double position, DoubleConsumer onSeek) {
      this.position = position;
      seek = onSeek;
      return this;
    }

    /** Options for the ruler, including an optional loop strip. */
    public Options ruler(Ruler.Options options) {
      ruler = Objects.requireNonNull(options, "options");
      return this;
    }

    /** Receives the steps of an in-app drag over a lane. A more deeply nested handler wins. */
    public Options onDrop(Consumer<TrackDrop> handler) {
      drop = handler;
      return this;
    }

    /** Receives the steps of a drag from outside the application. See {@link El#onFileDrop}. */
    public Options onFileDrop(Consumer<TrackDrop> handler) {
      files = handler;
      return this;
    }
  }

  /** Default options, including a read-only playhead at the start. */
  public static Options options() {
    return new Options();
  }

  /** A timeline with default {@link #options()}. */
  public static El timeline(
      TimeViewport viewport, TimeGrid grid, int count, IntFunction<Track> builder) {
    return timeline(viewport, grid, count, builder, options());
  }

  /**
   * @param viewport the part of the time axis to show
   * @param grid the ruler's scale and snap points
   * @param count the number of tracks
   * @param builder builds a fresh track for a zero-based index
   * @param options the header, row, playhead and input options
   */
  public static El timeline(
      TimeViewport viewport,
      TimeGrid grid,
      int count,
      IntFunction<Track> builder,
      Options options) {
    Objects.requireNonNull(viewport, "viewport");
    Objects.requireNonNull(grid, "grid");
    Objects.requireNonNull(builder, "builder");
    Objects.requireNonNull(options, "options");
    Theme theme = Theme.CURRENT.get();
    float width = Float.isNaN(options.width) ? theme.size().field() : options.width;
    float height = options.height > 0 ? options.height : 2 * theme.size().controlLarge();
    El corner = header(theme, width);
    if (options.corner != null) {
      corner.child(options.corner);
    }
    El ruler = Ruler.ruler(viewport, grid, options.position, options.seek, options.ruler);
    El top = row()
        .wFull()
        .shrink(0)
        .fill(theme.surface().band())
        .child(corner)
        .child(col().grow(1).minSize(0, 0).justify(Style.Content.END).child(ruler));
    El tracks = col()
        .key("tracks")
        .role("list")
        .wFull()
        .hFull()
        .scrollbars(theme.scrollbars())
        .revealRow(options.reveal);
    if (options.scroll != null) {
      tracks.scrollState(options.scroll);
    }
    Consumer<TrackDrop> files = options.files;
    Consumer<TrackDrop> drop = options.drop;
    ClipCapture capture = new ClipCapture(tracks, width, height, options.heights);
    IntFunction<El> build = index -> build(
        theme,
        viewport,
        ClipCapture.CURRENT.with(new ClipCapture.Row(capture, index), () -> builder.apply(index)),
        width,
        drop,
        files);
    if (options.heights != null) {
      tracks.rows(count, options.heights, build);
    } else {
      tracks.rows(count, height, index -> build.apply(index).h(height));
    }
    El body = col().wFull().grow(1).minSize(0, 0).clip().child(tracks);
    if (options.commands != null) {
      body.focusable().focusRing(theme.accent().edge()).onKey(options.commands);
    }
    El line = Axis.playhead(theme, viewport.visible(), options.position);
    if (line != null) {
      body.child(el().inert()
          .absolute(0, 0)
          .wFull()
          .hFull()
          .padding(0, 0, 0, width)
          .child(el().grow(1).minSize(0, 0).clip().child(line)));
    }
    return col()
        .wFull()
        .hFull()
        .minSize(0, 0)
        .clip()
        .role("group")
        .label(TimelineTexts.CURRENT.get().timeline())
        .fill(theme.surface().panel())
        .child(top)
        .child(body);
  }

  private static El header(Theme theme, float width) {
    return col()
        .key("header")
        .w(width)
        .shrink(0)
        .clip()
        .border(0, Math.min(width, theme.size().stroke()), 0, 0, theme.border().divider());
  }

  private static El build(
      Theme theme,
      TimeViewport viewport,
      Track track,
      float width,
      Consumer<TrackDrop> drop,
      Consumer<TrackDrop> files) {
    El lane = viewport.navigate(col().key("lane").grow(1).minSize(0, 0).clip().child(track.lane()));
    if (drop != null) {
      lane.onDrop(event -> drop.accept(target(track.key(), lane, viewport, event)));
    }
    if (files != null) {
      lane.onFileDrop(event -> files.accept(target(track.key(), lane, viewport, event)));
    }
    return row()
        .wFull()
        .key(track.key())
        .role("listitem")
        .clip()
        .child(header(theme, width).child(track.header()))
        .child(lane)
        .child(el().inert()
            .absolute(0, 0)
            .wFull()
            .hFull()
            .border(0, 0, theme.size().stroke(), 0, theme.border().divider()));
  }

  private static TrackDrop target(String track, El lane, TimeViewport viewport, Drop event) {
    double time = event.phase() != Drop.Phase.LEAVE && lane.width() > 0
        ? viewport.visible().time(event.x() / lane.width())
        : Double.NaN;
    return new TrackDrop(track, time, event);
  }
}
