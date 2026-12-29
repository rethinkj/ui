package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.testing.Elements.find;
import static com.rethinkj.ui.testing.Elements.y;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.RowHeights;
import com.rethinkj.ui.ScrollState;
import com.rethinkj.ui.testing.NeedsText;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TimelineTest {
  @Test
  void headersAndDropsStayWithVirtualTracksAndHorizontalZoomExcludesTheHeader() {
    NeedsText.assumeLoaded();
    TimeViewport viewport = new TimeViewport(16);
    ScrollState scroll = new ScrollState();
    Set<Integer> built = new HashSet<>();
    List<Timeline.TrackDrop> drops = new ArrayList<>();
    var app = new App<>(
        viewport,
        view -> Timeline.timeline(
            view,
            TimeGrid.beats(4, 4),
            10_000,
            index -> {
              built.add(index);
              return new Timeline.Track(
                  "track-" + index, El.el().wFull().hFull(), El.el().wFull().hFull());
            },
            Timeline.options()
                .trackHeight(50)
                .headers(120, null)
                .playhead(6, null)
                .scroll(scroll)
                .onFileDrop(drops::add)));
    app.resize(760, 197, 1);
    app.frame();
    assertEquals(640, viewport.width());
    assertTrue(built.size() < 20);
    app.wheel(340, 120, 1, 120);
    app.frame();
    assertEquals(120, scroll.y());
    assertEquals(32, y(app, find(app, "tracks")));
    app.wheel(280, 120, 0, -160, Key.CONTROL);
    app.frame();
    assertEquals(new TimeSpan(2, 10), viewport.visible());
    assertEquals(120, scroll.y());
    List<Path> paths = List.of(Path.of("take.wav"));
    app.fileDrop(80, 130, paths, null);
    app.fileDrop(440, 130, paths, null);
    app.frame();
    assertEquals(1, drops.size());
    assertEquals("track-4", drops.getFirst().track());
    assertEquals(6, drops.getFirst().time());
    assertEquals(paths, drops.getFirst().event().payload());
  }

  @Test
  void rowsFollowTheTallerSideAndLeaveOneContinuousPlayhead() {
    NeedsText.assumeLoaded();
    RowHeights heights = new RowHeights(index -> 50);
    var app = new App<>(
        new TimeViewport(10),
        viewport -> Timeline.timeline(
            viewport,
            TimeGrid.seconds(0.1),
            8,
            index -> new Timeline.Track(
                "track-" + index, El.el().h(index == 0 ? 50 : 20), El.el().h(index == 0 ? 20 : 70)),
            Timeline.options()
                .headers(100, El.el().h(72))
                .trackHeights(heights)
                .playhead(5, null)));
    app.resize(600, 240, 1);
    app.frame();
    El scale = find(app, "scale");
    assertEquals(y(app, find(app, "tracks")), y(app, scale) + scale.height());
    assertEquals(50, heights.height(0));
    assertEquals(70, heights.height(1));
    assertEquals(120, find(app, "track-2").y() - find(app, "track-0").y());
    assertEquals(
        2, app.tree().dump().lines().filter(line -> line.contains("#playhead ")).count());
  }
}
