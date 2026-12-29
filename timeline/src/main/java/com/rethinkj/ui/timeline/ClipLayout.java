package com.rethinkj.ui.timeline;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * An immutable index of clips on ordered tracks. Share one layout across all {@link ClipLane}s.
 * Build it when clips or tracks change. Panning, selecting and previewing an edit reuse it.
 */
public final class ClipLayout {
  /** A clip with a stable ID, its track ID, the time it occupies and its display label. */
  public record Clip(String id, String track, TimeSpan span, String label) {
    public Clip {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(track, "track");
      Objects.requireNonNull(span, "span");
      Objects.requireNonNull(label, "label");
    }

    /** The same clip in a new place, retaining its ID and label. */
    public Clip at(String trackId, TimeSpan time) {
      return new Clip(id, trackId, time, label);
    }
  }

  private final List<String> tracks;
  private final List<Clip> clips;
  private final Map<String, Integer> rows = new HashMap<>();
  private final Map<String, Clip> byId = new HashMap<>();
  private final Map<String, Row> index = new HashMap<>();
  private final double end;

  /**
   * @param tracks distinct IDs in top-to-bottom order
   * @param clips clips in any order, with distinct IDs across the layout
   */
  public ClipLayout(List<String> tracks, List<Clip> clips) {
    this.tracks = List.copyOf(tracks);
    this.clips = List.copyOf(clips);
    for (int i = 0; i < this.tracks.size(); i++) {
      if (rows.put(this.tracks.get(i), i) != null) {
        throw new IllegalArgumentException("Duplicate track ID");
      }
    }
    double latest = 0;
    for (Clip clip : this.clips) {
      if (byId.put(clip.id(), clip) != null) {
        throw new IllegalArgumentException("Duplicate clip ID");
      }
      if (!rows.containsKey(clip.track())) {
        throw new IllegalArgumentException("Unknown track ID");
      }
      index.computeIfAbsent(clip.track(), key -> new Row()).clips.add(clip);
      latest = Math.max(latest, clip.span().end());
    }
    end = latest;
    index.values().forEach(Row::prepare);
  }

  /** Track IDs in display order. */
  public List<String> tracks() {
    return tracks;
  }

  /** Clips in their original order. */
  public List<Clip> clips() {
    return clips;
  }

  /** The clip with this ID, or null if absent. */
  public Clip get(String id) {
    return byId.get(id);
  }

  /** The clips overlapping a time window in painting order, earlier starts first. */
  public List<Clip> visible(String track, TimeSpan window) {
    Objects.requireNonNull(window, "window");
    Row row = index.get(track);
    return row == null ? List.of() : row.visible(window);
  }

  /** Applies a committed edit. Previews and canceled edits leave the layout unchanged. */
  public ClipLayout apply(ClipLane.Edit edit) {
    if (edit.phase() != ClipLane.Phase.COMMIT) {
      return this;
    }
    Map<String, Clip> changes = new HashMap<>();
    for (Clip clip : edit.before()) {
      if (!clip.equals(byId.get(clip.id()))) {
        throw new IllegalArgumentException("The edited clip has changed");
      }
      changes.put(clip.id(), null);
    }
    for (Clip clip : edit.after()) {
      changes.put(clip.id(), clip);
    }
    List<Clip> next = new ArrayList<>(clips.size());
    for (Clip clip : clips) {
      Clip replacement = changes.getOrDefault(clip.id(), clip);
      if (replacement != null) {
        next.add(replacement);
      }
    }
    return new ClipLayout(tracks, next);
  }

  double end() {
    return end;
  }

  int row(String track) {
    Integer row = rows.get(track);
    if (row == null) {
      throw new IllegalArgumentException("Unknown track ID");
    }
    return row;
  }

  boolean containsAll(List<Clip> expected) {
    for (Clip clip : expected) {
      if (!clip.equals(byId.get(clip.id()))) {
        return false;
      }
    }
    return true;
  }

  List<Clip> selected(Set<String> ids) {
    return ids.stream()
        .map(byId::get)
        .filter(Objects::nonNull)
        .sorted(Comparator.comparingDouble((Clip clip) -> clip.span().start())
            .thenComparingInt(clip -> row(clip.track()))
            .thenComparing(Clip::id))
        .toList();
  }

  private static final class Row {
    private final List<Clip> clips = new ArrayList<>();
    private double[] ends;

    private void prepare() {
      clips.sort(Comparator.comparingDouble(clip -> clip.span().start()));
      // Ends need not be sorted. Keep the latest end at or before each index, so a long clip
      // remains visible even when any number of shorter clips start and finish inside it.
      ends = new double[clips.size()];
      double maximum = 0;
      for (int i = 0; i < clips.size(); i++) {
        maximum = Math.max(maximum, clips.get(i).span().end());
        ends[i] = maximum;
      }
    }

    private List<Clip> visible(TimeSpan window) {
      int low = 0;
      int high = ends.length;
      while (low < high) {
        int mid = (low + high) >>> 1;
        if (ends[mid] <= window.start()) {
          low = mid + 1;
        } else {
          high = mid;
        }
      }
      List<Clip> result = new ArrayList<>();
      for (int i = low; i < clips.size(); i++) {
        Clip clip = clips.get(i);
        if (clip.span().start() >= window.end()) {
          break;
        }
        if (clip.span().end() > window.start()) {
          result.add(clip);
        }
      }
      return List.copyOf(result);
    }
  }
}
