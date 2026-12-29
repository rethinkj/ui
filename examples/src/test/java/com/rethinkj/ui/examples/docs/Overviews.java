package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.Band;
import com.rethinkj.ui.El;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.OverviewBar;
import com.rethinkj.ui.timeline.Ruler;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeSpan;
import com.rethinkj.ui.timeline.TimeViewport;
import java.util.ArrayList;
import java.util.List;

/** A scaled-down map of four tracks above the visible bars. */
final class Overviews {
  // docs:start overview-bar
  final TimeViewport viewport = new TimeViewport(128);
  final TimeGrid grid = TimeGrid.beats(4, 4);
  double playhead = 50;

  Overviews() {
    viewport.show(new TimeSpan(32, 64));
  }

  El timeline(El preview) {
    return col()
        .wFull()
        .gap(Theme.CURRENT.get().space().m())
        .child(OverviewBar.overviewBar(viewport, grid, preview))
        .child(Ruler.ruler(viewport, grid, playhead, this::seek));
  }

  void seek(double time) {
    playhead = time;
  }
  // docs:end overview-bar

  static El view(Overviews state) {
    Theme theme = Theme.CURRENT.get();
    TimeSpan visible = state.viewport.visible();
    String range = state.grid.format(visible.start()) + " – " + state.grid.format(visible.end());
    return col()
        .wFull()
        .hFull()
        .padding(theme.space().l())
        .gap(theme.space().m())
        .fill(theme.surface().panel())
        .child(row()
            .wFull()
            .center()
            .child(label(Label.Variant.STRONG, "Arrangement"))
            .child(el().grow(1))
            .child(label(Label.Variant.MONO, range).color(theme.accent().edge())))
        .child(state.timeline(preview(theme)));
  }

  private static El preview(Theme theme) {
    int[][] clips = {
      {0, 15, 16, 31, 32, 47, 48, 63, 72, 87, 88, 103, 104, 119},
      {8, 24, 32, 40, 41, 54, 56, 64, 80, 96, 97, 112},
      {0, 8, 9, 23, 24, 39, 48, 62, 64, 79, 80, 88, 96, 104, 112, 128},
      {16, 26, 28, 36, 40, 56, 64, 72, 88, 104, 106, 120}
    };
    List<Band> marks = new ArrayList<>();
    for (int track = 0; track < clips.length; track++) {
      int[] times = clips[track];
      int top = track * 4 + 1;
      for (int index = 0; index < times.length; index += 2) {
        marks.add(new Band(
            times[index],
            top,
            top + 3,
            times[index + 1],
            top,
            top + 3,
            theme.chart().color(track)));
      }
    }
    return el().segmentSpace(128, 17).bands(marks);
  }
}
