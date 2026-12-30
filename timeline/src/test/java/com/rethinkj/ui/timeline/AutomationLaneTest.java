package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.testing.Elements.find;
import static com.rethinkj.ui.timeline.AutomationCurve.Shape.HOLD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.timeline.AutomationCurve.Point;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AutomationLaneTest {
  private final TimeViewport viewport = new TimeViewport(16);
  private final AutomationLane.State selection = new AutomationLane.State();
  private final List<Object> events = new ArrayList<>();
  private AutomationCurve curve = new AutomationCurve(
      List.of(new Point(0, 0), new Point(4, 0.5, HOLD), new Point(8, 1), new Point(16, 0)));

  private App<AutomationLaneTest> open() {
    var app = new App<>(
        this,
        state -> AutomationLane.automationLane(
                viewport,
                TimeGrid.beats(4, 4),
                selection,
                curve,
                updated -> {
                  curve = updated;
                  events.add(updated);
                },
                AutomationLane.options().onGesture(events::add))
            .h(114));
    app.resize(640, 114, 1);
    app.frame();
    return app;
  }

  @Test
  void bothEndsCanBeOffscreenAndHeldValuesChangeOnlyAtTheNextPoint() {
    viewport.show(new TimeSpan(10, 14));
    var app = open();
    Segment line = find(app, "plot").segments().getFirst();
    assertEquals(0, line.x1());
    assertEquals(0.25, line.y1());
    assertEquals(1, line.x2());
    assertEquals(0.75, line.y2());
    assertEquals(0.5, curve.valueAt(7.99));
    assertEquals(1, curve.valueAt(8));
    assertThrows(
        IllegalArgumentException.class,
        () -> new AutomationCurve(List.of(new Point(2, 0), new Point(2, 1))));
  }

  @Test
  void draggingSnapsAndKeepsTheNeighborBeforeEscapeRestoresOneUndoGesture() {
    var app = open();
    AutomationCurve original = curve;
    app.pointerDown(160, 57);
    app.pointerMove(203, 32);
    app.frame();
    assertEquals(new Point(5, 0.75, HOLD), curve.points().get(1));
    app.pointerMove(320, 20);
    app.pointerMove(240, 32);
    app.pointerMove(203, 32, Key.ALT);
    app.frame();
    assertEquals(3, events.size(), "start and two updates");
    assertEquals(5.075, curve.points().get(1).time(), 1e-6);
    app.pointerMove(370, -20);
    app.frame();
    assertEquals(new Point(7.75, 1, HOLD), curve.points().get(1));
    assertEquals(new Point(8, 1), curve.points().get(2));
    app.keyDown(new Key("Escape"));
    app.pointerUp(370, -20);
    app.frame();
    assertSame(original, curve);
    assertEquals(Drag.Phase.START, events.getFirst());
    assertSame(original, events.get(events.size() - 2));
    assertEquals(Drag.Phase.CANCEL, events.getLast());
  }

  @Test
  void deletingAPressedPointDisarmsTheDrag() {
    var app = open();
    app.pointerDown(160, 57);
    app.keyDown(new Key("Delete"));
    app.pointerMove(205, 43);
    app.pointerUp(205, 43);
    app.frame();
    assertEquals(List.of(new Point(0, 0), new Point(8, 1), new Point(16, 0)), curve.points());
    assertEquals(List.of(curve), events);
  }

  @Test
  void replacingTheCurveCancelsADragWithoutRestoringTheOldPoints() {
    var app = open();
    app.pointerDown(160, 57);
    app.pointerMove(200, 32);
    app.frame();
    AutomationCurve preview = curve;
    AutomationCurve other = new AutomationCurve(List.of(new Point(4, 0.9)));
    curve = other;
    app.invalidate();
    app.frame();
    app.pointerMove(235, 44);
    app.pointerUp(260, 42);
    app.frame();
    assertSame(other, curve);
    assertEquals(List.of(Drag.Phase.START, preview, Drag.Phase.CANCEL), events);
  }

  @Test
  void insertingInsideAHoldPreservesTheShapeAndArrowStepsStayOnDecimalTimes() {
    var view = new TimeViewport(1);
    curve = new AutomationCurve(List.of(new Point(0.2, 0.5, HOLD), new Point(0.8, 1)));
    var app = new App<>(
        view,
        axis -> AutomationLane.automationLane(
                axis, TimeGrid.seconds(0.1), selection, curve, updated -> curve = updated)
            .h(114));
    app.resize(500, 114, 1);
    app.frame();
    app.pointerDown(100, 57);
    app.pointerUp(100, 57);
    app.keyDown(new Key("ArrowRight"));
    app.frame();
    assertEquals(0.3, curve.points().getFirst().time());
    app.pointerDown(150, 32, 2, 0);
    app.pointerUp(150, 32);
    app.keyDown(new Key("Insert"));
    app.frame();
    assertEquals(3, curve.points().size());
    assertEquals(0.75, curve.valueAt(0.7));
  }

  @Test
  void verticalDragsKeepFreeTimesAndTheGrabOffsetDoesNotBlockTheEnd() {
    curve = new AutomationCurve(List.of(new Point(5.075, 0.5)));
    var app = open();
    app.pointerDown(209, 57);
    app.pointerMove(209, 32);
    app.frame();
    assertEquals(new Point(5.075, 0.75), curve.points().getFirst());
    app.pointerMove(680, 32);
    app.pointerUp(680, 32);
    app.frame();
    assertEquals(new Point(16, 0.75), curve.points().getFirst());
    assertEquals(Drag.Phase.END, events.getLast());
  }

  @Test
  void aFreeNeighborStopsASnappedDragAtTheLastMarkAndAFreeDragKeepsItsLine() {
    curve = new AutomationCurve(List.of(new Point(4, 0.5), new Point(8.1, 1)));
    var app = open();
    app.pointerDown(160, 57);
    app.pointerMove(360, 57);
    app.frame();
    assertEquals(8, curve.points().getFirst().time());
    app.pointerMove(361, 57, Key.ALT);
    app.frame();
    assertEquals(Math.nextDown(8.1), curve.points().getFirst().time());
    assertTrue(find(app, "plot").segments().stream()
        .anyMatch(line -> line.x1() == line.x2() && line.y1() == 0.5f && line.y2() == 0));
    app.pointerUp(361, 57);
    app.frame();
  }

  @Test
  void doublePressAddsOrUpdatesOnePointAndKeyboardEditsTheSelection() {
    var app = open();
    app.pointerDown(240, 32, 2, 0);
    app.pointerUp(240, 32);
    app.frame();
    assertEquals(2, selection.selected());
    assertEquals(new Point(6, 0.75, HOLD), curve.points().get(2));
    app.pointerDown(240, 57, 2, 0);
    app.pointerUp(240, 57);
    app.keyDown(new Key("ArrowRight"));
    app.keyDown(new Key("H"));
    app.frame();
    assertEquals(5, curve.points().size());
    assertEquals(new Point(6.25, 0.5), curve.points().get(2));
    assertTrue(find(app, "point-2").dump().contains("selected"));
    app.keyDown(new Key("Delete"));
    app.frame();
    assertEquals(4, curve.points().size());
    assertEquals(-1, selection.selected());
  }
}
