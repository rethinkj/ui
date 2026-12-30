package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.testing.Elements.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.motion.Spring;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Drags: the handler's steps, how a drag differs from a press, cancelling, and scroll areas. */
class DragTest {

  private static final int GRAY = 0xFF808080;
  private static final int BLUE = 0xFF3B82F6;

  @TempDir
  Path out;

  /** A bar whose width the drag of its handle changes, as a column's edge does. */
  static final class Bar {
    float width = 100;
    boolean shown = true;
    int views;
    final List<String> log = new ArrayList<>();
  }

  /**
   * The bar at 0,0, 20 high, with a handle of 10 by 20 over its right end; the handle takes
   * presses and drags. 300 by 100.
   */
  private static App<Bar> bar() {
    return bar(null);
  }

  private static App<Bar> bar(Spring motion) {
    App<Bar> app = new App<>(new Bar(), b -> {
      b.views++;
      float start = b.width;
      El root = row().wFull().hFull().fill(GRAY).onPress(() -> b.log.add("root"));
      if (b.shown) {
        El bar = el().key("bar")
            .size(b.width, 20)
            .fill(GRAY)
            .child(el().key("handle")
                .absolute(b.width - 10, 0)
                .size(10, 20)
                .fill(GRAY)
                .cursor(Cursor.EW_RESIZE)
                .whenPressed(e -> e.fill(BLUE))
                .onPress(() -> b.log.add("press"))
                .onDrag(d -> {
                  b.log.add(d.phase() + " " + d.dx() + "," + d.dy());
                  b.width = d.phase() == Drag.Phase.CANCEL ? start : start + d.dx();
                }));
        if (motion != null) {
          bar.motion(motion);
        }
        root.child(bar);
      }
      return root;
    });
    app.resize(300, 100, 1);
    app.frame();
    return app;
  }

  @Test
  void aDragCanUseIntermediateMovesWithoutRebuildingBetweenThem() {
    App<Bar> app = new App<>(new Bar(), bar -> {
      bar.views++;
      return el().size(100, 100)
          .coalesceDragMoves((step, modifiers) ->
              bar.log.add("earlier " + (int) step.dy() + " " + (modifiers & Key.SHIFT)))
          .onDrag(step -> bar.log.add(step.phase() + " " + (int) step.dy()));
    });
    app.resize(100, 100, 1);
    app.frame();
    app.pointerDown(20, 10);
    app.pointerMove(20, 12);
    app.pointerMove(20, 20);
    app.frame();
    int views = app.state().views;
    app.pointerMove(20, 40, Key.SHIFT);
    app.pointerMove(20, 38);
    app.pointerMove(20, 14);
    app.frame();
    assertEquals(views + 1, app.state().views);
    assertEquals(
        List.of("START 10", "earlier 30 " + Key.SHIFT, "earlier 28 0", "MOVE 4"), app.state().log);

    app.state().log.clear();
    app.pointerMove(20, 24);
    app.post(() -> app.state().log.add("post"));
    app.pointerMove(20, 30);
    app.keyDown(new Key("Alt", Key.ALT, false));
    app.pointerMove(20, 34);
    app.pointerUp(20, 40);
    app.frame();
    assertEquals(List.of("MOVE 14", "post", "MOVE 20", "MOVE 24", "END 30"), app.state().log);
  }

  @Test
  void aDragStartsBeyondTheThresholdAndMovesUntilTheRelease() {
    App<Bar> app = bar();
    Bar bar = app.state();
    app.pointerDown(95, 10);
    app.pointerMove(98, 13); // 3 pixels: not yet
    app.frame();
    assertEquals(List.of(), bar.log);
    assertEquals(BLUE, find(app, "handle").fill(), "pressed meanwhile");

    app.pointerMove(100, 10); // 5 pixels: a drag
    assertEquals(List.of(), bar.log, "handlers run in the frame");
    app.frame();
    assertEquals(List.of("START 5.0,0.0"), bar.log);
    assertEquals(105, find(app, "bar").width());

    app.pointerMove(250, 60); // outside the bar and the handle
    app.pointerMove(400, -20); // outside the window
    app.frame();
    assertEquals(List.of("START 5.0,0.0", "MOVE 155.0,50.0", "MOVE 305.0,-30.0"), bar.log);
    assertEquals(405, bar.width, "the handler of the view at the start");
    assertEquals(Cursor.EW_RESIZE, app.cursor(), "the dragged element's, wherever the pointer is");

    app.pointerUp(390, -20);
    app.frame();
    assertEquals("END 295.0,-30.0", bar.log.getLast());
    assertEquals(4, bar.log.size(), "no press, not even of the root under the pointer");
    assertEquals(395, bar.width);
    assertEquals(GRAY, find(app, "handle").fill(), "released");
    assertEquals(Cursor.DEFAULT, app.cursor());
  }

  @Test
  void aPressThatStaysWithinTheThresholdIsAPress() {
    App<Bar> app = bar();
    app.pointerDown(95, 10);
    app.pointerMove(99, 6);
    app.pointerUp(99, 6);
    app.frame();
    assertEquals(List.of("press"), app.state().log);
    assertEquals(100, find(app, "bar").width());
  }

  @Test
  void stepsQueuedWithoutFramesInBetweenRunInOrder() {
    App<Bar> app = bar();
    app.pointerDown(95, 10);
    app.pointerMove(120, 10);
    app.pointerMove(140, 10);
    app.pointerUp(140, 10);
    app.frame();
    assertEquals(List.of("START 25.0,0.0", "MOVE 45.0,0.0", "END 45.0,0.0"), app.state().log);
    assertEquals(145, find(app, "bar").width());
  }

  @Test
  void aDragSeesModifierChangesBetweenMovesAndBeforeReleaseOrCancel() {
    List<Integer> held = new ArrayList<>();
    App<List<Integer>> app = new App<>(
        held,
        log -> el().wFull().hFull().onDragWithModifiers((step, modifiers) -> log.add(modifiers)));
    app.resize(100, 100, 1);
    app.frame();
    app.pointerDown(10, 10);
    app.pointerMove(20, 10, Key.SHIFT);
    app.pointerMove(30, 10, Key.SHIFT | Key.CONTROL);
    app.keyUp(new Key("Shift", Key.CONTROL, false));
    app.pointerUp(30, 10);
    app.frame();
    assertEquals(List.of(Key.SHIFT, Key.SHIFT | Key.CONTROL, Key.CONTROL), held);

    held.clear();
    app.pointerDown(30, 10);
    app.pointerMove(40, 10);
    app.keyDown(new Key("Escape", Key.ALT, false));
    app.frame();
    assertEquals(List.of(0, Key.ALT), held);
  }

  @Test
  void aPositionDragKeepsItsStartAndReleaseAndBuildsOnceForABurstOfMoves() {
    List<Drag> steps = new ArrayList<>();
    List<Integer> held = new ArrayList<>();
    App<Bar> app = new App<>(new Bar(), bar -> {
      bar.views++;
      return el().wFull()
          .hFull()
          .coalesceDragMoves(steps.isEmpty()) // the press decides for the whole drag
          .onDragWithModifiers((step, modifiers) -> {
            steps.add(step);
            held.add(modifiers);
          });
    });
    app.resize(100, 100, 1);
    app.frame();
    app.pointerDown(10, 20);
    app.pointerMove(14, 20);
    app.pointerMove(15, 20, Key.SHIFT);
    app.pointerMove(30, 20);
    app.pointerMove(11, 20, Key.ALT); // back inside the threshold
    app.frame();
    assertEquals(
        List.of(Drag.Phase.START, Drag.Phase.MOVE),
        steps.stream().map(Drag::phase).toList());
    assertEquals(5, steps.getFirst().dx());
    assertEquals(1, steps.getLast().dx());

    int views = app.state().views;
    for (int x = 20; x <= 80; x++) {
      app.pointerMove(x, 35);
    }
    app.frame();
    assertEquals(views + 1, app.state().views);
    assertEquals(3, steps.size());
    assertEquals(70, steps.getLast().dx());
    assertEquals(15, steps.getLast().dy());

    app.pointerMove(84, 36);
    app.pointerMove(90, 38, Key.CONTROL);
    app.keyDown(new Key("Alt", Key.CONTROL, false));
    app.pointerUp(103, 40);
    app.frame();
    assertEquals(List.of(Key.SHIFT, Key.ALT, 0, Key.CONTROL, Key.CONTROL | Key.ALT), held);
    assertEquals(90, steps.get(3).x());
    assertEquals(Drag.Phase.END, steps.getLast().phase());
    assertEquals(93, steps.getLast().dx());
    assertEquals(40, steps.getLast().y());
    assertTrue(steps.getLast().outside());
  }

  @Test
  void aPositionDragRespectsFocusScrollAndPostedChangesToItsTarget() {
    App<Bar> app = new App<>(
        new Bar(),
        bar -> col()
            .wFull()
            .hFull()
            .child(col()
                .key("area")
                .size(100, 80)
                .scroll()
                .child(el().key(bar.shown ? "original" : "replacement")
                    .size(100, 300)
                    .onDrag(step -> bar.log.add(step.phase() + " " + step.dy() + " " + step.y()))
                    .coalesceDragMoves(true)))
            .child(el().key("button")
                .size(100, 20)
                .focusable()
                .onFocusIn(() -> bar.log.add("focus"))));
    app.resize(100, 100, 1);
    app.frame();
    app.pointerDown(10, 10);
    app.pointerMove(10, 20);
    app.pointerMove(10, 24);
    app.pointerMove(10, 30);
    app.focus(find(app, "button"));
    app.pointerMove(10, 40);
    app.scrollTo(find(app, "area"), 0, 100);
    app.pointerMove(10, 42);
    app.pointerMove(10, 50);
    app.post(() -> app.state().shown = false);
    app.pointerMove(10, 60); // the original is gone, so this is a cancellation
    app.pointerMove(10, 70);
    app.pointerUp(10, 70);
    app.frame();
    assertEquals(
        List.of(
            "START 10.0 20.0",
            "MOVE 20.0 30.0",
            "focus",
            "MOVE 30.0 40.0",
            "MOVE 40.0 150.0",
            "CANCEL 50.0 NaN"),
        app.state().log);
  }

  @Test
  void aVirtualRowThatLeavesDuringADragCancelsAtTheFirstMoveAfterItLeft() {
    for (boolean scroll : new boolean[] {true, false}) {
      List<Drag> steps = new ArrayList<>();
      List<Integer> held = new ArrayList<>();
      var app = new App<>(
          new Bar(),
          bar -> col()
              .wFull()
              .hFull()
              .rows(
                  200,
                  20,
                  index -> row()
                      .child(el().key(bar.shown ? "original" : "replacement")
                          .size(90, 20)
                          .coalesceDragMoves(true)
                          .onDragWithModifiers((step, modifiers) -> {
                            steps.add(step);
                            held.add(modifiers);
                          }))));
      app.resize(130, 100, 1);
      app.frame();
      app.pointerDown(4, 48);
      app.pointerMove(16, 48);
      app.frame();
      if (scroll) {
        app.scrollToRow(app.tree(), 100);
      } else {
        app.post(() -> app.state().shown = false);
      }
      app.pointerMove(40, 52, Key.SHIFT);
      app.pointerMove(70, 58, Key.ALT);
      app.pointerUp(88, 60);
      app.frame();
      assertEquals(
          List.of(Drag.Phase.START, Drag.Phase.CANCEL),
          steps.stream().map(Drag::phase).toList());
      assertEquals(36, steps.getLast().dx());
      assertEquals(List.of(0, Key.SHIFT), held);
    }
  }

  @Test
  void aDragIsCancelledWhenItsElementLeavesTheTree() {
    App<Bar> app = bar();
    Bar bar = app.state();
    app.pointerDown(95, 10);
    app.pointerMove(130, 10);
    app.frame();
    bar.shown = false;
    app.resize(300, 100, 1); // rebuilds without the bar
    app.frame();
    app.pointerMove(150, 10);
    app.pointerUp(150, 10);
    app.frame();
    assertEquals(List.of("START 35.0,0.0", "CANCEL 55.0,0.0"), bar.log, "nothing after that");
    assertEquals(100, bar.width);
  }

  @Test
  void aDragIsCancelledWhenAnAncestorStartsExiting() {
    App<Bar> app = bar(Spring.SNAP);
    Bar bar = app.state();
    app.pointerDown(95, 10);
    app.pointerMove(130, 10);
    app.frame();
    bar.shown = false;
    app.resize(300, 100, 1); // rebuilds without the bar, which starts fading out
    app.frame();
    assertTrue(find(app, "bar").isExiting());
    app.pointerMove(150, 10);
    app.pointerMove(170, 10);
    app.pointerUp(170, 10);
    app.frame();
    assertEquals(List.of("START 35.0,0.0", "CANCEL 55.0,0.0"), bar.log, "nothing after that");
    assertEquals(100, bar.width);
    assertTrue(find(app, "bar").isExiting(), "still fading out");
  }

  @Test
  void aSecondPointerDownCancelsADragWhoseReleaseGotLost() {
    App<Bar> app = bar();
    app.pointerDown(95, 10);
    app.pointerMove(120, 10);
    app.frame();
    app.pointerDown(200, 50); // on the root
    app.pointerUp(200, 50);
    app.frame();
    assertEquals(List.of("START 25.0,0.0", "CANCEL 25.0,0.0", "root"), app.state().log);
    assertEquals(100, app.state().width);
  }

  @Test
  void escapeCancelsADragAndTheReleaseAfterItPressesNothing() {
    App<Bar> app = bar();
    app.pointerDown(95, 10);
    app.pointerMove(120, 10);
    app.keyDown(new Key("Escape", 0, false));
    app.pointerMove(140, 10);
    app.pointerUp(140, 10);
    app.frame();
    assertEquals(List.of("START 25.0,0.0", "CANCEL 25.0,0.0"), app.state().log);
    assertEquals(100, app.state().width);
  }

  @Test
  void aPressOnAnElementWithADragHandlerOnlyDoesNotReachItsAncestors() {
    App<List<String>> app = new App<>(
        new ArrayList<>(),
        log -> row()
            .wFull()
            .hFull()
            .onPress(() -> log.add("root"))
            .child(el().key("edge").size(10, 10).onDrag(d -> log.add(d.phase().name()))));
    app.resize(100, 100, 1);
    app.frame();
    app.pointerMove(5, 5);
    app.pointerDown(5, 5);
    app.pointerUp(5, 5);
    app.frame();
    assertEquals(List.of(), app.state());
    assertTrue(
        app.tree().dump().contains("el #edge 0,0 10x10 hovered\n"), app.tree().dump());
  }

  @Test
  void theWheelScrollsDuringADragInsideAScrollArea() {
    List<String> log = new ArrayList<>();
    App<List<String>> app = new App<>(
        log,
        l -> col()
            .key("area")
            .size(100, 100)
            .scroll()
            .children(
                el().key("knob").size(100, 20).onDrag(d -> l.add(d.phase() + " " + d.dy())),
                el().size(100, 300)));
    app.resize(100, 100, 1);
    app.frame();
    app.pointerDown(50, 10);
    app.pointerMove(50, 30);
    app.wheel(50, 30, 0, 40);
    app.frame();
    El area = app.tree();
    assertEquals(40, area.scrollY());
    assertEquals(-40, find(app, "knob").y(), "scrolled out of view");
    app.pointerMove(50, 60);
    app.pointerUp(50, 60);
    app.frame();
    assertEquals(List.of("START 20.0", "MOVE 50.0", "END 50.0"), log, "the pointer's distance");
    assertEquals(40, area.scrollY(), "the drag scrolls nothing itself");
  }

  @Test
  void aScriptDragsWithDownMoveAndUp() throws IOException {
    App<Bar> app = bar();
    Script.run(
        "size 300 100\nframe\ndown #handle\nmove 160,10\nframe\nsnap dragging\nup 160,10\nframe",
        app,
        out);
    assertEquals(List.of("START 65.0,0.0", "END 65.0,0.0"), app.state().log);
    assertEquals(165, find(app, "bar").width());
    assertNull(app.pressed());
  }
}
