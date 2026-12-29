package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.Band;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.ClipLane;
import com.rethinkj.ui.timeline.ClipLayout;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeSpan;
import com.rethinkj.ui.timeline.TimeViewport;
import com.rethinkj.ui.timeline.Timeline;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class ClipOverviews {
  private static final List<String> TRACKS = List.of("Drums", "Hats", "Bass", "Keys", "Pads");
  private final TimeViewport viewport = new TimeViewport(128);
  private final TimeGrid grid = TimeGrid.beats(4, 4);
  private final ClipLane.State selection = new ClipLane.State();
  private ClipLayout layout;

  ClipOverviews() {
    List<Clip> clips = new ArrayList<>();
    section(clips, "Drums", 1, "1111101111110011");
    section(clips, "Hats", 1, "0011101011110101");
    section(clips, "Bass", 2, "0111100111110111");
    section(clips, "Keys", 4, "1100111110011110");
    section(clips, "Pads", 8, "1001110001111001");
    layout = new ClipLayout(TRACKS, clips);
    selection.select(Set.of("Bass-56", "Bass-58", "Bass-60", "Bass-62", "Keys-56", "Keys-60"));
  }

  private static void section(List<Clip> clips, String track, int length, String groups) {
    for (int beat = 0; beat < groups.length() * 8; beat += length) {
      if (groups.charAt(beat / 8) == '1') {
        String id = track + "-" + beat;
        clips.add(new Clip(id, track, new TimeSpan(beat, beat + length - 0.25), track));
      }
    }
  }

  static El view(ClipOverviews state) {
    return Timeline.timeline(
        state.viewport,
        state.grid,
        TRACKS.size(),
        state::track,
        Timeline.options().headers(96, null).trackHeight(36).playhead(73.5, null));
  }

  private Timeline.Track track(int index) {
    Theme theme = Theme.CURRENT.get();
    String name = TRACKS.get(index);
    int color = theme.chart().color(index);
    El header = row()
        .wFull()
        .hFull()
        .align(Style.Align.CENTER)
        .gap(theme.space().m())
        .child(el().w(theme.space().s()).hFull().fill(color))
        .child(label(Label.Variant.STRONG, name));
    return new Timeline.Track(name, header, lane(name, color));
  }

  // docs:start clip-overview
  private El lane(String track, int color) {
    ClipLane.Options options = ClipLane.options().color(color);
    if (viewport.width() < 12 * viewport.visible().length()) {
      options.overview((clips, window, selected) -> draw(clips, window, selected, color));
    }
    return ClipLane.clipLane(viewport, grid, layout, track, selection, this::edit, options);
  }

  private El draw(List<Clip> clips, TimeSpan window, Set<String> selected, int color) {
    int highlight = Theme.CURRENT.get().text().primary();
    List<Band> bands = new ArrayList<>(clips.size());
    for (Clip clip : clips) {
      float left = (float) Math.max(0, window.position(clip.span().start()));
      float right = (float) Math.min(1, window.position(clip.span().end()));
      int ink = selected.contains(clip.id()) ? highlight : color;
      bands.add(new Band(left, 0.18f, 0.82f, right, 0.18f, 0.82f, ink));
    }
    return el().segmentSpace(1, 1).bands(bands);
  }

  private void edit(ClipLane.Edit edit) {
    layout = layout.apply(edit);
  }
  // docs:end clip-overview
}
