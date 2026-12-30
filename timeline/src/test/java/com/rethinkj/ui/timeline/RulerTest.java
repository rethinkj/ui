package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.testing.Elements.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.testing.NeedsText;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RulerTest {
  private final TimeViewport viewport = new TimeViewport(16);
  private final TimeGrid beats = TimeGrid.beats(4, 4);
  private double position = 1;
  private TimeSpan loop = new TimeSpan(4, 8);

  private App<RulerTest> open() {
    NeedsText.assumeLoaded();
    var app = new App<>(
        this,
        state -> Ruler.ruler(
            viewport,
            beats,
            position,
            time -> position = time,
            Ruler.options().loop(loop, span -> loop = span)));
    app.resize(640, 80, 1);
    app.frame();
    return app;
  }

  @Test
  void wheelAnchorsThePointUnderThePointerAndHomeAndEndBringThePlayheadIntoView() {
    var app = open();
    float y = find(app, "scale").y() + 4;
    assertEquals(640, viewport.width());
    app.wheel(160, y, 0, -160, Key.CONTROL);
    app.frame();
    assertEquals(new TimeSpan(2, 10), viewport.visible());
    app.wheel(160, y, 0, 80, Key.SHIFT);
    app.frame();
    assertEquals(new TimeSpan(3, 11), viewport.visible());
    app.pointerDown(160, y);
    app.pointerUp(160, y);
    app.frame();
    assertEquals(5, position);
    app.keyDown(new Key("End"));
    app.frame();
    assertEquals(16, position);
    assertEquals(640, find(app, "playhead").x() + find(app, "playhead").width());
    app.keyDown(new Key("Home"));
    app.keyDown(new Key("ArrowRight"));
    app.frame();
    assertEquals(0.25, position);
    assertEquals(new TimeSpan(0, 8), viewport.visible());
  }

  @Test
  void homeCanRunATransportCommandEvenAtZeroWithoutAlsoSeeking() {
    NeedsText.assumeLoaded();
    List<String> commands = new ArrayList<>();
    position = 0;
    viewport.show(new TimeSpan(4, 12));
    var app = new App<>(
        viewport,
        view -> Ruler.ruler(
            view,
            beats,
            position,
            time -> {
              position = time;
              commands.add("seek " + time);
            },
            Ruler.options().onHome(() -> commands.add("home"))));
    app.resize(640, 80, 1);
    app.frame();
    app.focus(find(app, "scale"));
    app.keyDown(new Key("Home"));
    app.keyDown(new Key("Home", 0, true));
    app.frame();
    assertEquals(List.of("home"), commands);
    assertEquals(new TimeSpan(0, 8), viewport.visible());

    app.keyDown(new Key("End"));
    app.keyDown(new Key("Home", Key.SHIFT, false));
    app.keyDown(new Key("Home"));
    app.frame();
    assertEquals(List.of("home", "seek 16.0", "home"), commands);
    assertEquals(new TimeSpan(0, 8), viewport.visible());
  }

  @Test
  void seekSnapsUnlessAltIsHeldAndCancelRestoresTheTimeBeforeThePress() {
    var app = open();
    float y = find(app, "scale").y() + 4;
    app.pointerDown(101, y);
    app.frame();
    assertEquals(2.5, position);
    app.pointerMove(207, y, Key.ALT);
    app.frame();
    assertEquals(5.175, position, 1e-6);
    app.keyDown(new Key("Escape"));
    app.pointerUp(207, y);
    app.frame();
    assertEquals(1, position);
  }

  @Test
  void seekingAndSettingALoopKeepTheLastQueuedMoveAndTheReleasePoint() {
    NeedsText.assumeLoaded();
    List<Double> seeks = new ArrayList<>();
    List<TimeSpan> loops = new ArrayList<>();
    var app = new App<>(
        viewport,
        view ->
            Ruler.ruler(view, beats, position, seeks::add, Ruler.options().loop(null, loops::add)));
    app.resize(640, 80, 1);
    app.frame();
    float scale = find(app, "scale").y() + 4;
    for (float y : new float[] {scale, 8}) {
      app.pointerDown(80, y);
      app.pointerMove(100, y);
      app.pointerMove(200, y);
      app.pointerMove(160, y);
      app.pointerMove(165, y, Key.ALT);
      app.pointerUp(180, y);
      app.frame();
    }
    assertEquals(List.of(2.0, 2.5, 4.125, 4.5), seeks);
    assertEquals(
        List.of(new TimeSpan(2, 2.5), new TimeSpan(2, 4.125), new TimeSpan(2, 4.5)), loops);
  }

  @Test
  void loopCanBeTrimmedMovedClearedAndRedrawnFromRightToLeft() {
    var app = open();
    app.pointerDown(160, 8);
    app.pointerMove(120, 8);
    app.pointerUp(100, 8);
    app.frame();
    assertEquals(new TimeSpan(2.5, 8), loop);
    app.pointerDown(200, 8);
    app.pointerMove(600, 8);
    app.frame();
    assertEquals(new TimeSpan(10.5, 16), loop);
    app.keyDown(new Key("Escape"));
    app.pointerUp(600, 8);
    app.frame();
    assertEquals(new TimeSpan(2.5, 8), loop);
    app.keyDown(new Key("Delete"));
    app.frame();
    assertNull(loop);
    app.pointerDown(400, 8);
    app.pointerMove(250, 8);
    app.pointerUp(160, 8);
    app.frame();
    assertEquals(new TimeSpan(4, 10), loop);
    app.pointerDown(398, 8);
    app.pointerMove(100, 8);
    app.pointerUp(100, 8);
    app.frame();
    assertEquals(new TimeSpan(4, 4.25), loop, "trimming past the start keeps one division");
  }

  @Test
  void dragsUseTheCurrentZoomAndVerticalScrollWithSidewaysDriftPassesThrough() {
    var app = open();
    float y = find(app, "scale").y() + 4;
    app.pointerDown(80, y);
    app.pointerMove(160, y);
    app.wheel(160, y, 0, -160, Key.CONTROL);
    app.frame();
    app.wheel(160, y, 5, 80);
    app.pointerMove(320, y);
    app.pointerUp(320, y);
    app.frame();
    assertEquals(new TimeSpan(2, 10), viewport.visible());
    assertEquals(6, position);
    app.pointerDown(480, 8);
    app.pointerMove(400, 8);
    app.wheel(320, 8, 0, -160, Key.CONTROL);
    app.frame();
    app.pointerMove(480, 8);
    app.pointerUp(480, 8);
    app.frame();
    assertEquals(new TimeSpan(4, 7), loop);
  }

  @Test
  void musicalTimeStaysInProjectTicksAcrossGridChangesAndDragOffsets() {
    var straight = TimeGrid.beats(4, 4, 960);
    var triplets = TimeGrid.beats(4, 6, 960);
    assertEquals(240, straight.step());
    assertEquals(160, triplets.step());
    assertEquals("2.1", straight.format(3840));
    assertEquals("2.1.2", triplets.format(4000));
    assertEquals(4080, straight.snap(4000));
    assertEquals(4000, triplets.snap(4000));
    var ticks = triplets.ticks(new TimeSpan(3840, 7680), 400);
    assertEquals(4000, ticks.get(1).time());
    assertEquals("2.2", ticks.get(6).label());
    var app = open();
    app.pointerDown(154, 8);
    app.pointerMove(-20, 8);
    app.pointerUp(-20, 8);
    app.frame();
    assertEquals(new TimeSpan(0, 8), loop);
  }

  @Test
  void labelsAndSnappingStayInTimeUnitsAtBothEndsOfTheZoomRange() {
    assertEquals("2.1", beats.format(4));
    assertEquals("1.4.4", beats.format(3.75));
    var seconds = TimeGrid.seconds(0.01);
    assertEquals(1.01, seconds.snap(1.005));
    assertEquals("1:00", seconds.format(59.9999));
    assertEquals("1:02.500", seconds.format(62.5));
    assertEquals(3.75, beats.snap(3.625));
    var minutes = seconds.ticks(new TimeSpan(0, 600), 60);
    assertEquals("1:00", minutes.get(6).label());
    assertEquals(0.07, seconds.ticks(new TimeSpan(0.07, 0.2), 0.05).getFirst().time());
    assertThrows(IllegalArgumentException.class, () -> viewport.visible().time(Double.NaN));
    TimeViewport samples = new TimeViewport(1L << 41);
    double end = samples.duration();
    samples.show(new TimeSpan(end - 16, end));
    samples.zoom(2, end - 2);
    assertEquals(end - 2, samples.visible().time(0.875));
    assertTrue(samples.visible().overlaps(new TimeSpan(end - 3, end)));
    assertThrows(IllegalArgumentException.class, () -> samples.show(new TimeSpan(end, end + 1)));
  }
}
