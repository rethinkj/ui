package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.testing.Elements.find;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link El#onWheel}: what it is told, when it is asked, and what scrolls when it declines. */
class WheelHandlerTest {

  @TempDir
  Path out;

  private final List<String> calls = new ArrayList<>();

  /** Takes the wheel with Control held and lets it scroll without. */
  private boolean zoom(double deltaX, double deltaY, int modifiers, double x, double y) {
    calls.add(deltaX + " " + deltaY + " " + modifiers + " at " + x + "," + y);
    return (modifiers & Key.CONTROL) != 0;
  }

  @Test
  void aHandlerTakesTheWheelWithItsModifiersAndOneThatDeclinesLetsItScroll() throws IOException {
    App<Object> app = new App<>(
        new Object(),
        s -> col()
            .key("area")
            .scroll()
            .size(100, 50)
            .child(el().key("canvas").h(200).onWheel(this::zoom)));
    Script.run("""
        size 100 50
        frame
        wheel 50,20 0 30 control
        frame
        """, app, out);
    assertEquals(List.of("0.0 30.0 " + Key.CONTROL + " at 50.0,20.0"), calls);
    assertEquals(0, find(app, "area").scrollY(), "taken: nothing scrolls");

    Script.run("wheel 50,20 0 30 shift\nframe\nwheel 50,20 0 -10 control alt\nframe\n", app, out);
    assertEquals(30, find(app, "area").scrollY(), "declined: it scrolls as before");
    assertEquals("0.0 30.0 " + Key.SHIFT + " at 50.0,20.0", calls.get(1), "asked first");
    assertEquals(
        "0.0 -10.0 " + (Key.CONTROL | Key.ALT) + " at 50.0,50.0",
        calls.getLast(),
        "the position in the canvas, which scrolled up by 30");
  }

  @Test
  void aWheelRunKeepsEachTurnUntilThePointerModifiersOrQueuedWorkChange() {
    class Surface {
      final App<Surface> app = new App<>(this, Surface::view);

      El view() {
        return el().size(100, 50)
            .onKey(key -> calls.add("key"))
            .onWheel(
                (dx, dy, modifiers, x, y) -> calls.add("first " + (int) dy),
                (dx, dy, modifiers, x, y) -> {
                  if (dy == 2) {
                    app.keyDown(new Key("m"));
                  }
                  return calls.add("next " + (int) dy);
                });
      }
    }
    var app = new Surface().app;
    app.resize(100, 50, 1);
    app.frame();
    app.wheel(10, 10, 0, 1);
    app.wheel(10, 10, 0, 2);
    app.wheel(10, 10, 0, 3);
    app.wheel(11, 10, 0, 4);
    app.wheel(11, 10, 0, 5, Key.CONTROL);
    app.post(() -> calls.add("task"));
    app.wheel(11, 10, 0, 6, Key.CONTROL);
    app.wheel(11, 10, 0, -7, Key.CONTROL);
    app.frame();
    assertEquals(
        List.of(
            "first 1", "next 2", "key", "first 3", "first 4", "first 5", "task", "first 6",
            "next -7"),
        calls);
  }

  @Test
  void aDeclinedTurnBubblesInTheViewBuiltFromThePrecedingTurns() {
    var app = new App<>(new int[1], state -> {
      int shown = state[0];
      El.WheelHandler pan = (dx, dy, modifiers, x, y) -> {
        if (dx == 0) {
          return false;
        }
        state[0] += (int) dx;
        return true;
      };
      return col()
          .size(100, 50)
          .onWheel((dx, dy, modifiers, x, y) -> calls.add("outer at " + shown))
          .child(el().size(100, 50).onWheel(pan, pan));
    });
    app.resize(100, 50, 1);
    app.frame();
    app.wheel(20, 20, 10, 0);
    app.wheel(20, 20, -3, 0);
    app.wheel(20, 20, 0, 1);
    app.frame();
    assertEquals(List.of("outer at 7"), calls);
  }

  @Test
  void aTurnThatClosesAnOverlayLeavesTheNextTurnToWhatWasUnderIt() {
    var app = new App<>(calls, log -> {
      El area = el().size(100, 50).onWheel((dx, dy, modifiers, x, y) -> log.add("area"));
      if (log.isEmpty()) {
        area.overlay(el().size(50, 40)
            .atPoint(0, 0)
            .onWheel(
                (dx, dy, modifiers, x, y) -> log.add("overlay"),
                (dx, dy, modifiers, x, y) -> log.add("still in overlay")));
      }
      return area;
    });
    app.resize(100, 50, 1);
    app.frame();
    app.wheel(20, 20, 0, 1);
    app.wheel(20, 20, 0, 2);
    app.frame();
    assertEquals(List.of("overlay", "area"), calls);
  }

  @Test
  void aWheelBlockCoversChildrenOnlyWhileThePointerHoldsAPress() {
    var app = new App<>(
        calls,
        log -> col()
            .size(100, 100)
            .onWheel(
                (dx, dy, modifiers, x, y) -> log.add("outer"),
                (dx, dy, modifiers, x, y) -> log.add("grouped"))
            .child(col()
                .h(50)
                .blockWheelDuringPress()
                .child(el().size(100, 50)
                    .focusable()
                    .onPress(() -> {})
                    .onWheel((dx, dy, modifiers, x, y) -> log.add("inner")))));
    app.resize(100, 100, 1);
    app.frame();
    app.pointerDown(20, 20);
    app.wheel(20, 20, 0, 10);
    app.wheel(20, 80, 0, 10); // outside the block
    app.wheel(20, 80, 0, 10); // still a press, so no grouping
    app.pointerUp(20, 20);
    app.keyDown(new Key("Enter")); // a keyboard press still lets the wheel through
    app.wheel(20, 20, 0, 10);
    app.frame();
    assertEquals(List.of("outer", "outer", "inner"), calls);
  }

  @Test
  void aDragThatLosesItsSourceBlocksTheWheelUntilItIsCanceled() {
    var app = new App<>(new ArrayList<Drag.Phase>(), steps -> {
      El area = col().size(100, 100).blockWheelDuringPress().onWheel(this::zoom);
      if (steps.isEmpty()) {
        area.child(el().size(100, 50).onDrag(drag -> steps.add(drag.phase())));
      }
      return area;
    });
    app.resize(100, 100, 1);
    app.frame();
    app.pointerDown(20, 20);
    app.pointerMove(30, 20); // starts the drag and removes its source
    app.frame();
    app.wheel(30, 20, 0, 10);
    app.pointerMove(40, 20); // delivers CANCEL
    app.wheel(40, 20, 0, 20);
    app.frame();
    assertEquals(List.of(Drag.Phase.START, Drag.Phase.CANCEL), app.state());
    assertEquals(List.of("0.0 20.0 0 at 40.0,20.0"), calls);
  }

  @Test
  void aScrollAreaInsideTheElementThatCanMoveTakesTheWheelFirst() {
    App<Object> app = new App<>(
        new Object(),
        s -> col()
            .size(100, 50)
            .onWheel(this::zoom, this::zoom)
            .child(col().key("inner").scroll().h(50).child(el().h(80))));
    app.resize(100, 50, 1);
    app.frame();
    app.wheel(50, 25, 0, 100, Key.CONTROL);
    app.frame();
    assertEquals(30, find(app, "inner").scrollY());
    assertEquals(List.of(), calls, "the handler is not asked while the area inside can move");

    app.wheel(50, 25, 0, 10, Key.CONTROL);
    app.wheel(50, 25, 0, -10, Key.CONTROL);
    app.frame();
    assertEquals(1, calls.size(), "at its end, the handler around it is");
    assertEquals(20, find(app, "inner").scrollY(), "a reversal moves the inner area again");
  }
}
