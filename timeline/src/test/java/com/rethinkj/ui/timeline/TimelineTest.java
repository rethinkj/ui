package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.testing.Elements.find;
import static com.rethinkj.ui.testing.Elements.y;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
  private static App<TimeViewport> playlist(int count, TimeViewport viewport, ScrollState tracks) {
    NeedsText.assumeLoaded();
    var app = new App<>(
        viewport,
        view -> Timeline.timeline(
            view,
            TimeGrid.beats(4, 4),
            count,
            index -> new Timeline.Track(
                "track-" + index, El.el().hFull(), view.navigate(El.el().wFull().hFull())),
            Timeline.options()
                .headers(120, null)
                .trackHeight(50)
                .playlistWheel(tracks, 3)
                .ruler(Ruler.options().loop(null, null))));
    app.resize(760, 248, 1);
    app.frame();
    return app;
  }

  @Test
  void playlistWheelSharesTheTimeAxisAndAcceptsBothFormsOfShiftWheel() {
    var viewport = new TimeViewport(64);
    viewport.show(new TimeSpan(8, 24));
    var tracks = new ScrollState();
    var app = playlist(100, viewport, tracks);
    app.wheel(280, 100, 1, 80); // a lane with its own navigation
    app.wheel(280, 32, 0, 80); // scale
    app.wheel(280, 8, 0, 80); // loop strip
    app.frame();
    assertEquals(new TimeSpan(14, 30), viewport.visible());
    assertEquals(0, tracks.y());

    app.wheel(280, 100, -80, 0, Key.SHIFT); // clamped at the top
    app.wheel(280, 100, 80, 0, Key.SHIFT); // window
    app.wheel(280, 32, 0, 60, Key.SHIFT); // script
    app.wheel(280, 8, 40, 0, Key.SHIFT);
    app.wheel(80, 100, 0, 50); // track header
    app.frame();
    assertEquals(230, tracks.y());
    assertEquals(new TimeSpan(14, 30), viewport.visible());
  }

  @Test
  void playlistWheelRunsClampEachPanAndZoomButShareOneViewPerRun() {
    NeedsText.assumeLoaded();
    var viewport = new TimeViewport(64);
    viewport.show(new TimeSpan(8, 24));
    var tracks = new ScrollState();
    var built = new ArrayList<TimeSpan>();
    var app = new App<>(viewport, view -> {
      built.add(view.visible());
      return Timeline.timeline(
          view,
          TimeGrid.beats(4, 4),
          100,
          index -> new Timeline.Track("track-" + index, El.el(), El.el()),
          Timeline.options()
              .headers(120, null)
              .trackHeight(50)
              .playlistWheel(tracks, 3)
              .coalesceWheelTurns());
    });
    app.resize(760, 248, 1);
    app.frame();
    built.clear();

    app.wheel(280, 100, -800, 6); // left edge
    app.wheel(280, 100, 20, 80); // two beats to the right
    app.wheel(280, 12, 0, -640, Key.CONTROL); // minimum span around beat 6
    app.wheel(280, 12, 0, 160, Key.CONTROL); // zoom out about the same beat
    app.frame();
    assertEquals(List.of(new TimeSpan(2, 18), new TimeSpan(4.5, 10.5)), built);

    app.wheel(280, 100, -80, 0, Key.SHIFT);
    app.wheel(280, 100, 80, 0, Key.SHIFT);
    app.frame();
    assertEquals(80, tracks.y(), "the first turn must clamp before the next one scrolls");
  }

  @Test
  void playlistShiftWheelReachesTheEndWhenTracksOutgrowTheirEstimates() {
    NeedsText.assumeLoaded();
    var heights = new RowHeights(index -> 15);
    var tracks = new ScrollState();
    var app = new App<>(
        new TimeViewport(64),
        viewport -> Timeline.timeline(
            viewport,
            TimeGrid.beats(4, 4),
            24,
            index -> new Timeline.Track("track-" + index, El.el().h(20), El.el().h(50)),
            Timeline.options()
                .headers(120, null)
                .trackHeights(heights)
                .playlistWheel(tracks)
                .ruler(Ruler.options().loop(null, null))));
    app.resize(760, 248, 1);
    app.frame();
    app.wheel(280, 8, 2_000, 0, Key.SHIFT);
    app.frame();
    assertTrue(tracks.atEnd());
    double end = tracks.y();
    app.wheel(280, 100, 0, -50, Key.SHIFT);
    app.frame();
    assertEquals(end - 50, tracks.y());
  }

  @Test
  void playlistWheelZoomExcludesHeadersAndStopsAtTheMinimumEvenBelowTheTracks() {
    var viewport = new TimeViewport(64);
    viewport.show(new TimeSpan(8, 24));
    var app = playlist(1, viewport, new ScrollState());
    app.wheel(280, 180, 0, 80);
    app.wheel(280, 180, 0, -160, Key.CONTROL);
    app.frame();
    assertEquals(new TimeSpan(12, 20), viewport.visible());
    app.wheel(280, 60, 0, -640, Key.CONTROL);
    app.wheel(280, 8, 0, -160, Key.CONTROL);
    app.frame();
    assertEquals(new TimeSpan(13.25, 16.25), viewport.visible());

    viewport.show(new TimeSpan(10, 11));
    app.wheel(280, 32, 0, -160, Key.CONTROL);
    app.frame();
    assertEquals(new TimeSpan(10, 11), viewport.visible(), "a shorter view stays put");
    assertThrows(
        IllegalArgumentException.class,
        () -> Timeline.options().playlistWheel(new ScrollState(), Double.NaN));
  }

  @Test
  void aFractionalZoomLimitStaysPutAtLargeOffsets() {
    double end = 1L << 41;
    var viewport = new TimeViewport(end);
    viewport.show(new TimeSpan(end - 16, end));
    viewport.wheelZoom(-1600, 0.25, 0.2);
    TimeSpan atLimit = viewport.visible();
    assertTrue(atLimit.length() >= 0.2);
    assertEquals(0.2, atLimit.length(), Math.ulp(end));
    viewport.wheelZoom(-1600, 0.75, 0.2);
    assertEquals(atLimit, viewport.visible());
  }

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
