package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.ClipLane;
import com.rethinkj.ui.timeline.ClipLayout;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import com.rethinkj.ui.timeline.Ruler;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeSpan;
import com.rethinkj.ui.timeline.TimeViewport;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ClipPatterns {
  private final TimeViewport viewport = new TimeViewport(16);
  private final TimeGrid grid = TimeGrid.beats(4, 4);
  private final ClipLane.State selection = new ClipLane.State();
  private ClipLayout layout = new ClipLayout(
      List.of("Patterns"),
      List.of(
          new Clip("intro", "Patterns", new TimeSpan(0, 3.75), "Intro"),
          new Clip("verse", "Patterns", new TimeSpan(4, 7), "Verse A"),
          new Clip("fill", "Patterns", new TimeSpan(7, 8), "Percussion fill"),
          new Clip("break", "Patterns", new TimeSpan(8, 11.75), "Breakdown"),
          new Clip("return", "Patterns", new TimeSpan(12, 14), "Verse variation"),
          new Clip("outro", "Patterns", new TimeSpan(14, 16), "Outro")));

  ClipPatterns() {
    selection.select(Set.of("break"));
  }

  static El view(ClipPatterns state) {
    return col()
        .wFull()
        .hFull()
        .child(Ruler.ruler(state.viewport, state.grid, 9.5, null))
        .child(ClipLane.clipLane(
                state.viewport,
                state.grid,
                state.layout,
                "Patterns",
                state.selection,
                state::edit,
                state.patterns())
            .h(36));
  }

  private void edit(ClipLane.Edit edit) {
    layout = layout.apply(edit);
  }

  // docs:start clip-patterns
  private final Map<String, Integer> colors =
      Map.of("intro", 0, "verse", 2, "fill", 1, "break", 3, "return", 2, "outro", 0);

  private ClipLane.Options patterns() {
    return ClipLane.options().color(this::patternColor).body(this::pattern);
  }

  private int patternColor(Clip clip) {
    return Theme.CURRENT.get().chart().color(colors.get(clip.id()));
  }

  private El pattern(Clip clip, TimeSpan visible) {
    Theme theme = Theme.CURRENT.get();
    return row()
        .wFull()
        .hFull()
        .clip()
        .align(Style.Align.CENTER)
        .padding(0, theme.space().m())
        .gap(theme.space().s())
        .child(El.el()
            .w(theme.space().s())
            .h(theme.size().step())
            .shrink(0)
            .radius(theme.radius().small())
            .fill(patternColor(clip)))
        .child(label(Label.Variant.STRONG, clip.label()).minSize(0, 0).ellipsis());
  }
  // docs:end clip-patterns
}
