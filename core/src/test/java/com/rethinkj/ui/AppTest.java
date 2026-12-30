package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.Examples.Lights;
import com.rethinkj.ui.motion.Spring;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppTest {

  @Test
  void aPressOnTheSwitchChangesStateTreeAndImage() {
    TextLibraries.assumeLoaded();
    App<Lights> app = new App<>(new Lights(), Examples::lights);
    app.textRendering(TextRendering.LINUX);
    app.resize(200, 120, 1);
    assertTrue(app.frame());
    Golden.assertMatches("switch-off", app.render().pixels(), app.render().tree());

    // The knob has no handler of its own, so the press goes to the switch around it.
    app.pointerDown(50, 60);
    app.pointerUp(50, 60);
    assertFalse(app.state().on, "handlers run in frame(), not while input arrives");
    assertTrue(app.frame());

    assertTrue(app.state().on);
    app.advance(1); // the knob and the color spring to their new values
    app.resize(200, 120, 2);
    app.frame();
    Golden.assertMatches("switch-on", app.render().pixels(), app.render().tree());
  }

  @Test
  void anActionRunsInTheFirstFrameOnceTheClockReachesItsTime() {
    List<String> log = new ArrayList<>();
    int[] views = {0};
    App<List<String>> app = new App<>(log, l -> {
      views[0]++;
      return el().size(10, 10);
    });
    app.resize(100, 100, 1);
    app.frame();
    assertEquals(Double.POSITIVE_INFINITY, app.nextChange());

    app.after(1.5, () -> log.add("later"));
    app.after(0.5, () -> {
      log.add("first");
      app.after(0, () -> log.add("asked by first"));
    });
    app.after(0.5, () -> log.add("second"));
    assertEquals(0.5, app.nextChange());
    app.windowActive(false); // input, which waits in the queue for the next frame
    assertTrue(app.frame(), "the view again, for the inactive window");
    assertEquals(0.5, app.nextChange(), "also while the window is inactive");
    app.advance(0.4);
    assertFalse(app.frame(), "not due yet");
    assertEquals(List.of(), log);

    app.advance(0.1);
    assertTrue(app.frame());
    assertEquals(List.of("first", "second"), log, "in the order asked for");
    assertEquals(4, views[0], "built again before the second, as for the next input, and after");
    assertEquals(0.5, app.nextChange(), "what the first asked for is due now");
    assertTrue(app.frame());
    assertEquals(List.of("first", "second", "asked by first"), log);
    assertEquals(1.5, app.nextChange());

    app.advance(10);
    app.frame();
    assertEquals(List.of("first", "second", "asked by first", "later"), log, "once each");
    assertEquals(Double.POSITIVE_INFINITY, app.nextChange());
    assertFalse(app.frame());
  }

  @Test
  void aDueActionRunsAfterTheInputAndTheTasksThatCameBeforeItsFrame() {
    List<String> log = new ArrayList<>();
    App<List<String>> app = new App<>(
        log,
        l -> el().size(10, 10).onKey(k -> {
          log.add("key " + k.name() + " sees " + l.size());
          return true;
        }));
    app.resize(100, 100, 1);
    app.frame();
    app.after(1, () -> log.add("action"));
    app.advance(1); // due from here; the frame below is the first to begin at its time
    app.post(() -> log.add("task"));
    app.keyDown(new Key("A", 0, false)); // without focus, the root gets it
    app.post(() -> log.add("second task"));
    assertEquals(1, app.nextChange());
    app.frame();
    assertEquals(
        List.of("task", "key A sees 1", "second task", "action"),
        log,
        "the input and the tasks in the order they came, then the action");
  }

  @Test
  void aDragAndAllDueRefreshesShareTheSameBuild() {
    List<String> log = new ArrayList<>();
    App<List<String>> app = new App<>(
        log,
        events -> el().size(100, 100)
            .label(String.join(" ", events))
            .coalesceDragMoves(true)
            .onDrag(step -> events.add(step.phase() + " " + (int) step.dy())));
    app.resize(100, 100, 1);
    app.frame();
    app.pointerDown(20, 10);
    app.pointerMove(20, 20);
    app.frame();

    app.refreshAfter(0.5, () -> log.add("level"));
    app.refreshAfter(0.25, () -> log.add("clock"));
    app.refreshAfter(0.5, () -> log.add("peak"));
    assertEquals(0.25, app.nextChange());
    assertEquals(0.25, app.nextAction());
    assertFalse(app.frame(), "no timer is due yet");
    app.advance(0.5);
    app.pointerMove(20, 30);
    app.pointerMove(20, 40);
    long before = app.builds;
    assertTrue(app.frame());
    assertEquals("START 10 MOVE 30 clock level peak", app.tree().label());
    assertEquals(before + 1, app.builds);
  }

  @Test
  void aRefreshRunsAfterOrdinaryActionsAndCanWakeTheNextFrameOnItsOwn() {
    List<String> log = new ArrayList<>();
    App<List<String>> app = new App<>(log, events -> el().label(String.join(" ", events)));
    app.resize(100, 100, 1);
    app.frame();
    app.refreshAfter(0, () -> {
      log.add("refresh");
      app.refreshAfter(0, () -> log.add("again"));
    });
    app.after(0.25, () -> {
      assertEquals("post", app.tree().label(), "an ordinary action sees the current tree");
      log.add("after");
      app.refreshAfter(0, () -> log.add("next"));
    });
    app.advance(0.25);
    app.post(() -> log.add("post"));
    app.frame();
    assertEquals("post after refresh", app.tree().label());
    assertEquals(app.time(), app.nextAction());

    long before = app.builds;
    assertTrue(app.frame());
    assertTrue(app.ranHandlers(), "other windows sharing the state need the new values");
    assertEquals("post after refresh next again", app.tree().label());
    assertEquals(before + 1, app.builds);
    assertEquals(Double.POSITIVE_INFINITY, app.nextChange());
    assertFalse(app.frame());
  }

  @Test
  void remainingRefreshesWaitAfterAnExceptionAndStopAtShutdown() {
    List<String> log = new ArrayList<>();
    App<List<String>> app = new App<>(log, events -> el().label(String.join(" ", events)));
    app.resize(100, 100, 1);
    app.frame();
    app.refreshAfter(0, () -> {
      log.add("first");
      throw new IllegalStateException("failed");
    });
    app.refreshAfter(0, app::shutdown);
    app.refreshAfter(0, () -> log.add("dropped"));
    app.refreshAfter(1, () -> log.add("later"));
    assertThrows(IllegalStateException.class, app::frame);
    assertEquals(app.time(), app.nextChange());
    assertTrue(app.frame());
    assertEquals("first", app.tree().label());
    assertEquals(Double.POSITIVE_INFINITY, app.nextAction());
  }

  @Test
  void aKeyThatNothingTakesRunsWhatTheRunnerHandedOnWithIt() {
    List<String> log = new ArrayList<>();
    App<List<String>> app = new App<>(
        log,
        l -> el().size(100, 100)
            .onKey(k -> k.name().equals("A"))
            .child(el().key("button").size(20, 20).focusable().onPress(() -> l.add("press"))));
    app.resize(100, 100, 1);
    app.frame();
    Key altSpace = new Key("Space", Key.ALT, false);
    app.keyDown(altSpace, () -> log.add("untaken Space"));
    app.keyDown(new Key("A", 0, false), () -> log.add("untaken A")); // the root takes it
    app.frame();
    assertEquals(List.of("untaken Space"), log);

    log.clear();
    app.keyDown(new Key("Tab", 0, false), () -> log.add("untaken Tab")); // focuses the button
    app.keyDown(new Key("Space", 0, false), () -> log.add("untaken press")); // presses it
    app.keyDown(altSpace, () -> log.add("untaken Space")); // the button takes no Alt+Space
    app.frame();
    assertEquals(List.of("press", "untaken Space"), log);
  }

  @Test
  void aScriptRunsAnActionWithAdvanceAndFrameAndItsAwaitDoesNotWaitForIt(@TempDir Path out)
      throws Exception {
    List<String> log = new ArrayList<>();
    App<List<String>> app = new App<>(log, l -> el().size(10, 10));
    Script.run("size 100 100\nframe", app, out);
    app.after(0.5, () -> log.add("later"));
    long start = System.nanoTime();
    Script.run("size 100 100\nawait 5\nframe\nadvance 0.4\nframe", app, out);
    assertTrue(System.nanoTime() - start < 2_000_000_000L, "await waited for no action");
    assertEquals(List.of(), log, "not due yet");
    Script.run("size 100 100\nadvance 0.1\nframe", app, out);
    assertEquals(List.of("later"), log);
  }

  @Test
  void nothingHappensWithoutInput() {
    App<Lights> app = new App<>(new Lights(), Examples::switchAlone);
    app.resize(200, 120, 1);
    assertTrue(app.frame());
    assertFalse(app.frame());

    app.pointerDown(10, 10);
    app.pointerUp(10, 10);
    assertFalse(app.frame(), "a press beside the switch reaches no handler");
  }

  @Test
  void aPressCountsOnlyWhenItEndsWhereItBegan() {
    App<Lights> app = new App<>(new Lights(), Examples::switchAlone);
    app.resize(200, 120, 1);
    app.frame();

    app.pointerDown(90, 60);
    app.pointerUp(10, 10);
    app.pointerDown(10, 10);
    app.pointerUp(90, 60);

    assertFalse(app.frame());
    assertFalse(app.state().on);
  }

  @Test
  void handlersOfAnyPointerDownSeeEveryPressAndTakeNothingFromIt() {
    List<String> log = new ArrayList<>();
    boolean[] open = {true};
    App<List<String>> app = new App<>(
        log,
        l -> El.col()
            .size(100, 100)
            .child(el().key("bar").size(10, 10).onAnyPointerDown(() -> l.add("any")))
            .child(el().key("list")
                .size(100, 50)
                .scroll()
                .scrollbars(new Scrollbars(6, 2, 3, 24, 0xFF5A5A66, 0xFF7A7A88, 0xFFA1A1AA))
                .child(el().size(100, 500)))
            .child(el().size(40, 40).onPress(() -> l.add("press")))
            .overlay(
                !open[0]
                    ? null
                    : el().size(20, 20)
                        .atPoint(80, 80)
                        .onDismiss(() -> {
                          l.add("dismissed");
                          open[0] = false;
                        })
                        .onAnyPointerDown(() -> l.add("overlay"))));
    app.resize(100, 100, 1);
    app.frame();
    app.secondaryDown(85, 85); // inside the overlay
    app.secondaryUp(85, 85);
    press(app, 20, 70); // on the element with onPress, outside the overlay: dismisses only
    press(app, 20, 70); // now it presses
    press(app, 97, 55); // on the track of the list's scrollbar, which takes the press alone
    app.frame();
    assertEquals(
        List.of("any", "overlay", "any", "overlay", "dismissed", "any", "press", "any"), log);
    assertTrue(app.tree().children().get(1).scrollY() > 0, "the bar paged the list");
  }

  @Test
  void handlersOfAnyKeyDownSeeEveryKeyFirstAndTakeNothingFromIt() {
    List<String> log = new ArrayList<>();
    App<List<String>> app = new App<>(
        log,
        l -> El.col()
            .size(100, 100)
            .onKey(k -> l.add("root " + k.name()))
            .child(el().key("any").size(10, 10).onAnyKeyDown(k -> l.add("any " + k.name())))
            .child(el().key("taker")
                .size(40, 40)
                .focusable()
                .onKey(k -> k.name().equals("C") && l.add("taken C")))
            .overlay(
                el().size(20, 20).atPoint(80, 80).onAnyKeyDown(k -> l.add("overlay " + k.name()))));
    app.resize(100, 100, 1);
    app.frame();
    app.focus(app.tree().children().get(1));
    app.keyDown(new Key("C", Key.ALT, false)); // the focused element takes it
    app.keyDown(new Key("D", 0, false)); // nobody does: on to the root
    app.frame();
    assertEquals(List.of("any C", "overlay C", "taken C", "any D", "overlay D", "root D"), log);
  }

  @Test
  void theElementOnTopGetsThePressAndRoundedCornersAreNotPartOfIt() {
    List<String> pressed = new ArrayList<>();
    App<List<String>> app = new App<>(
        pressed,
        log -> el().size(100, 100)
            .onPress(() -> log.add("root"))
            .child(el().size(60, 60).absolute(0, 0).onPress(() -> log.add("below")))
            .child(el().size(60, 60)
                .radius(30)
                .absolute(20, 20)
                .onPress(() -> log.add("round"))
                .child(el().size(10, 10).absolute(25, 25))));
    app.resize(100, 100, 1);
    app.frame();

    press(app, 50, 50); // on the small child, which has no handler: goes to "round"
    press(app, 30, 30); // inside both, "round" is on top
    press(app, 22, 22); // in the cut-off corner of "round": "below" shows through
    press(app, 90, 90); // only the root
    app.frame();

    assertEquals(List.of("round", "round", "below", "root"), pressed);
  }

  @Test
  void onlyAnArcThatOptsInLetsPressesThroughOutsideItsSweep() {
    List<String> pressed = new ArrayList<>();
    var app = new App<>(
        pressed,
        log -> el().size(100, 100)
            .child(el().absolute(0, 0).size(100, 100).arc(0, 0).onPress(() -> log.add("below")))
            .child(el().absolute(0, 0)
                .size(100, 100)
                .arc(-0.25f, 0.5f)
                .hitArc()
                .onPress(() -> log.add("arc"))));
    app.resize(100, 100, 1);
    app.frame();
    press(app, 10, 50); // start
    press(app, 50, 10); // across the top
    press(app, 90, 50); // end
    press(app, 50, 90);
    app.frame();
    assertEquals(List.of("arc", "arc", "below", "below"), pressed);
  }

  @Test
  void aSquareClipInARoundedOneIsNotPressedInTheCutCorner() {
    List<String> pressed = new ArrayList<>();
    App<List<String>> app = new App<>(
        pressed,
        log -> el().size(100, 100)
            .onPress(() -> log.add("root"))
            .child(el().absolute(10, 10)
                .size(60, 60)
                .radius(20, 0, 0, 0)
                .clip()
                .child(el().size(60, 60)
                    .scroll()
                    .child(el().size(60, 30).onPress(() -> log.add("row"))))));
    app.resize(100, 100, 1);
    app.frame();

    press(app, 12, 12); // in the card's cut corner, which the square list fills
    press(app, 30, 30);
    press(app, 68, 12); // the card's square corner
    app.frame();

    assertEquals(List.of("root", "row", "row"), pressed);
  }

  @Test
  void aPressHandlerIsToldHowManyPressesItCompletes() {
    List<String> pressed = new ArrayList<>();
    App<List<String>> app = new App<>(
        pressed,
        log -> el().size(100, 100).focusable().onPress(clicks -> log.add("clicks " + clicks)));
    app.resize(100, 100, 1);
    app.frame();

    press(app, 50, 50);
    app.pointerDown(50, 50, 2, 0);
    app.pointerUp(50, 50);
    app.pointerDown(50, 50, 3, Key.SHIFT);
    app.pointerUp(50, 50);
    app.frame();
    app.keyDown(new Key("Enter"));
    app.frame();

    assertEquals(List.of("clicks 1", "clicks 2", "clicks 3", "clicks 1"), pressed);
  }

  private static void press(App<?> app, float x, float y) {
    app.pointerDown(x, y);
    app.pointerUp(x, y);
  }

  @Test
  void anyKeyDownInTheRowsOfAListGetsEveryKeyOfAFrame() {
    List<String> seen = new ArrayList<>();
    App<Void> app = new App<>(
        null,
        s -> El.col()
            .size(100, 100)
            .onKey(k -> true) // each key is taken, so the next one gets a tree built between them
            .rows(1, 20, i -> el().onAnyKeyDown(k -> seen.add(k.name()))));
    app.resize(100, 100, 1);
    app.frame();
    app.keyDown(new Key("A"));
    app.keyDown(new Key("B"));
    app.frame();
    assertEquals(List.of("A", "B"), seen);
  }

  @Test
  void anElementThatIsLeavingGetsNoneOfTheHooksOfAllInput() {
    List<String> seen = new ArrayList<>();
    App<boolean[]> app = new App<>(new boolean[] {true}, s -> {
      El root = el().size(100, 100);
      if (s[0]) {
        root.child(el().key("gone")
            .size(20, 20)
            .motion(Spring.SNAP)
            .onAnyKeyDown(k -> seen.add("key"))
            .onAnyPointerDown(() -> seen.add("pointer"))
            .onPressOutside(() -> seen.add("outside")));
      }
      return root;
    });
    app.resize(100, 100, 1);
    app.frame();
    app.advance(1);
    app.frame();
    app.post(() -> app.state()[0] = false);
    app.frame();
    assertTrue(app.tree().dump().contains("exiting"), "it fades out");
    app.keyDown(new Key("A"));
    app.pointerDown(80, 80);
    app.frame();
    assertEquals(List.of(), seen);
  }

  @Test
  void aPressEndsWhenItsElementLeavesAndOneWithItsIdentityComesBack() {
    App<int[]> app = new App<>(new int[2], s -> {
      El root = el().size(100, 100);
      if (s[0] != 1) {
        root.child(el().key("button").size(40, 40).onPress(() -> s[1]++));
      }
      return root;
    });
    app.resize(100, 100, 1);
    app.frame();
    app.pointerDown(10, 10);
    app.frame();
    app.post(() -> app.state()[0] = 1); // the button leaves
    app.frame();
    assertNull(app.pressed());
    app.post(() -> app.state()[0] = 2); // and a new one with the same key comes
    app.frame();
    app.pointerUp(10, 10);
    app.frame();
    assertEquals(0, app.state()[1], "the release presses nothing");
  }

  @Test
  void aPressOnARowEndsWhenItsListNoLongerBuildsTheRowAndKeepsWhileItOnlyScrolls() {
    App<int[]> app = new App<>(
        new int[1],
        s -> el().size(100, 100).rows(100, 20, i -> el().key("row-" + i).onPress(() -> s[0]++)));
    app.resize(100, 100, 1);
    app.frame();
    app.pointerDown(50, 5);
    app.wheel(50, 5, 0, 10); // within the rows that exist: row 0 is still there
    app.post(() -> {}); // a rebuild between two inputs, before the rows are built again
    app.pointerUp(50, 5);
    app.frame();
    assertEquals(1, app.state()[0], "the press stays with a row that only scrolls");

    app.pointerDown(50, 5);
    app.frame();
    app.scrollToRow(app.tree(), 50);
    app.frame();
    assertFalse(app.tree().hasRow(0), "the pressed row left the tree");
    assertNull(app.pressed());
    app.scrollToRow(app.tree(), 0);
    app.frame();
    assertTrue(app.tree().hasRow(0));
    app.pointerUp(50, 5);
    app.frame();
    assertEquals(1, app.state()[0], "a row built again with its identity takes no press over");
  }

  @Test
  void aFrameTellsHowLongItsInputItsViewAndRowFunctionsAndTheRestTook() {
    // The handler, the view, the rows, and a measure of layout before and after the last press, as
    // each measures itself; then the presses.
    long[] spent = new long[6];
    App<long[]> app = new App<>(spent, s -> {
      long start = System.nanoTime();
      El view = col()
          .size(100, 100)
          .child(el().key("button").size(100, 20).onPress(() -> {
            long press = System.nanoTime();
            busy();
            s[0] += System.nanoTime() - press;
            s[5]++;
          }))
          .child(el().key("list").wFull().h(60).rows(1000, 20, i -> {
            long row = System.nanoTime();
            El built = el().key("row-" + i).h(20).child(i == 0 ? measured(s) : el());
            s[2] += System.nanoTime() - row;
            return built;
          }))
          .child(measured(s));
      busy();
      s[1] += System.nanoTime() - start;
      return view;
    });
    app.resize(100, 100, 1);
    app.frame();
    Arrays.fill(spent, 0);

    app.pointerDown(50, 10);
    app.pointerUp(50, 10);
    // After the handler the view is built again before the press, which lays out the rows.
    app.pointerDown(50, 10);
    app.pointerUp(50, 10);
    long start = System.nanoTime();
    app.frame();
    long whole = System.nanoTime() - start;

    App.Timing timing = app.timing();
    assertTrue(spent[0] > 0 && spent[1] > 0 && spent[2] > 0, "all of them ran");
    assertTrue(spent[3] > 0 && spent[4] > 0, "laid out between the presses and after them");
    assertTrue(
        timing.input() >= spent[0] + spent[3],
        "the handler is input, and so is the layout the next press needs: " + timing);
    assertTrue(timing.build() >= spent[1] + spent[2], "the view and the rows are built: " + timing);
    assertTrue(timing.layout() >= spent[4], "laying out after the input is layout: " + timing);
    assertTrue(
        timing.input() + timing.build() + timing.layout() <= whole,
        "the parts do not overlap: " + timing + " of " + whole);

    app.frame();
    assertEquals(0, app.timing().build(), "a frame with nothing new builds nothing");
  }

  /**
   * An element whose layout takes a millisecond, which it adds to {@code spent[3]} before the
   * second press and to {@code spent[4]} after it.
   */
  private static El measured(long[] spent) {
    return el().measure((width, height, availableWidth, availableHeight) -> {
      long start = System.nanoTime();
      busy();
      spent[spent[5] < 2 ? 3 : 4] += System.nanoTime() - start;
      return new Measure.Size(10, 10, Float.NaN);
    });
  }

  /** Keeps the thread busy for a millisecond, so that a part of a frame cannot round to 0. */
  private static void busy() {
    long start = System.nanoTime();
    while (System.nanoTime() - start < 1_000_000) {
      Thread.onSpinWait();
    }
  }
}
