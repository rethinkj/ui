package com.rethinkj.ui.window;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.Drop;
import com.rethinkj.ui.El;
import com.rethinkj.ui.render.Scene;
import com.rethinkj.ui.text.TextLibraries;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * One loop with several real windows: shared state, windows that handlers open and close, close
 * requests, a drag from one window that drops in another, pacing and posted tasks. Skipped like
 * {@link WindowTest}; the windows are small, and the input is put into SDL's queue.
 */
class SeveralWindowsTest {

  private static final String TITLE = "rethinkj several windows test";

  @BeforeEach
  void needsWindows() {
    Desktop.assumeWindows();
  }

  /** What both windows show: a count, and a log of what happened. */
  static final class Shared {
    int count;
    Windows.Handle opened;
    final List<String> log = new ArrayList<>();
  }

  /** A presenter that logs what it presents and when it closes. */
  static final class Recorder implements WindowLoop.Presenter, AutoCloseable {
    final String name;
    final App<?> app;
    final List<String> log;
    final Window window;
    final Desktop.Redraws redraws;

    Recorder(String name, App<?> app, Window window, List<String> log, Desktop.Redraws redraws) {
      this.name = name;
      this.app = app;
      this.window = window;
      this.log = log;
      this.redraws = redraws;
    }

    @Override
    public void present(Scene scene, float width, float height, float scale) {
      if (redraws == null || !redraws.asked()) {
        log.add(name + " " + app.tree().key());
      }
    }

    @Override
    public void close() {
      log.add(name + " closed, window " + (window.isOpen() ? "open" : "closed"));
    }
  }

  private static El counter(Shared s, String name) {
    return row().key(name + "-" + s.count).wFull().hFull().onPress(() -> s.count++);
  }

  @Test
  void aPressInOneWindowChangesTheOtherInTheSamePassAndAnIdleLoopDrawsNothing() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      Shared s = new Shared();
      App<Shared> appA = new App<>(s, x -> counter(x, "a"));
      App<Shared> appB = new App<>(s, x -> counter(x, "b"));
      List<String> log = new ArrayList<>();
      Desktop.Redraws redraws = new Desktop.Redraws();
      AtomicReference<WindowLoop> loop = new AtomicReference<>();
      loop.set(new WindowLoop(a, appA, new Recorder("A", appA, a, log, redraws))
          .presenters(w -> new Recorder("B", appB, w, log, redraws))
          .listener(redraws));
      Windows.Handle b = loop.get().open(TITLE + " B", 120, 80, Window.options(), appB);
      Desktop.settle();
      int[] idle = new int[1];
      loop.get().waits((millis, holdBack) -> {
        if (millis != -1) {
          return;
        }
        log.add("idle");
        if (s.count == 0 && ++idle[0] == 1) {
          Desktop.click(a, 60, 40);
        } else if (s.count == 1 && log.contains("B b-1") && !log.contains("moved")) {
          log.add("moved");
          Desktop.motion(b.window(), 10, 10); // changes nothing: no frame in either window
        } else if (log.contains("moved")) {
          loop.get().stop();
        }
      });
      Desktop.run(loop.get(), () -> "the press shows in both windows: " + log);

      int pass = log.indexOf("A a-1");
      assertTrue(pass > 0, log::toString);
      assertEquals(
          List.of("A a-1", "B b-1", "idle", "moved", "idle"),
          log.subList(pass, log.size() - 1),
          "B shows it in the same pass, then nothing: " + log);
      assertFalse(b.isOpen(), "the loop closed the window it opened");
      assertTrue(log.contains("B closed, window open"), "the presenter before its window");
      assertTrue(a.isOpen(), "the first window is its owner's");
    }
  }

  @Test
  void aTaskThatTheFrameOfARedrawRunsShowsInTheOtherWindowToo() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      Shared s = new Shared();
      App<Shared> appA = new App<>(s, x -> counter(x, "a"));
      App<Shared> appB = new App<>(s, x -> counter(x, "b"));
      List<String> log = new ArrayList<>();
      AtomicReference<WindowLoop> loop = new AtomicReference<>();
      loop.set(new WindowLoop(a, appA, new Recorder("A", appA, a, log, null))
          .presenters(w -> new Recorder("B", appB, w, log, null)));
      Windows.Handle b = loop.get().open(TITLE + " B", 120, 80, Window.options(), appB);
      Desktop.settle();
      boolean[] posted = new boolean[1];
      loop.get().waits((millis, holdBack) -> {
        if (millis != -1) {
          return;
        }
        if (!posted[0]) {
          // A task for B, and before the loop's next pass the system asks B to redraw, as when
          // it is exposed or resized: the frame for the redraw runs the task.
          posted[0] = true;
          appB.post(() -> s.count++);
          Desktop.windowEvent(b.window(), Sdl.EVENT_WINDOW_EXPOSED, 0, 0);
        } else if (log.contains("A a-1")) {
          loop.get().stop();
        }
      });
      Desktop.run(loop.get(), () -> "A shows the count that B's redraw changed: " + log);
      assertTrue(log.indexOf("B b-1") < log.indexOf("A a-1"), log::toString);
    }
  }

  @Test
  void aWindowOpenedUnderThePointerDuringAPressTakesTheFocusOnlyAfterTheRelease() {
    try (Window a = Window.open(TITLE, 160, 100, Window.options().position(200, 200))) {
      Desktop.settle();
      assumeTrue(
          Desktop.pollUntil(a::isFocused),
          "Skipped: the window manager gives the first window no focus here");
      Shared s = new Shared();
      App<Shared> appB = new App<>(s, x -> row().key("b").wFull().hFull());
      AtomicReference<WindowLoop> loop = new AtomicReference<>();
      App<Shared> appA = new App<>(
          s,
          x -> row()
              .key("a")
              .wFull()
              .hFull()
              .onPointerDown((clicks, modifiers) -> x.opened = loop.get()
                  .windows()
                  .open(
                      TITLE + " B",
                      120,
                      80,
                      Window.options().position(420, 200).underPointer(),
                      appB)));
      loop.set(new WindowLoop(a, appA, (scene, w, h, scale) -> {}));
      List<String> log = new ArrayList<>();
      int[] idle = new int[1];
      loop.get().waits((millis, holdBack) -> {
        if (millis != -1) {
          return;
        }
        if (++idle[0] == 1) {
          Desktop.button(a, true, Sdl.BUTTON_LEFT, 80, 50, 1);
        } else if (s.opened != null && !log.contains("released")) {
          Desktop.settle(); // what the window's showing caused
          log.add("during the press: a " + a.isFocused() + ", b "
              + s.opened.window().isFocused());
          log.add("released");
          Desktop.button(a, false, Sdl.BUTTON_LEFT, 80, 50, 1);
        } else if (log.contains("released")) {
          Desktop.pollUntil(() -> s.opened.window().isFocused());
          log.add("after: b " + s.opened.window().isFocused());
          loop.get().stop();
        }
      });
      Desktop.run(loop.get(), () -> "the window opens and the press ends: " + log);
      // A window manager may focus a new window whatever its client asks, as GNOME's does on
      // X11; the keys of the press still go to the window it began in (WindowLoop routes them).
      assumeTrue(
          !log.getFirst().equals("during the press: a false, b true"),
          "Skipped: the window manager gives the new window the focus as it shows");
      assertEquals(
          List.of("during the press: a true, b false", "released", "after: b true"),
          log,
          "the first window keeps the focus during the press, and the new one takes it after");
    }
  }

  /** The state of an app whose first window opens a second, which closes both. */
  static final class Opener {
    App<Opener> app;
    Windows.Handle opened;
    final List<String> log = new ArrayList<>();

    El first() {
      return row().key(opened == null ? "a-0" : "a-1").wFull().hFull().onPress(() -> {
        App<Opener> other = new App<>(this, Opener::second);
        opened = app.windows().open(TITLE + " B", 100, 60, Window.options(), other);
      });
    }

    El second() {
      return row().key("b").wFull().hFull().onPress(() -> {
        log.add("closing all");
        for (Windows.Handle w : app.windows().all()) {
          w.close();
        }
      });
    }
  }

  @Test
  void handlersOpenAndCloseWindowsAndTheLoopEndsWithTheLast() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      Opener s = new Opener();
      s.app = new App<>(s, Opener::first);
      List<String> log = s.log;
      WindowLoop loop = new WindowLoop(a, s.app, new Recorder("A", s.app, a, log, null))
          .presenters(w -> new WindowLoop.Presenter() {
            boolean pressed;

            @Override
            public void present(Scene scene, float width, float height, float scale) {
              log.add("B " + s.opened.app().tree().key());
              if (!pressed) {
                pressed = true;
                Desktop.click(w, 50, 30); // closes both
              }
            }
          });
      Desktop.settle();
      Desktop.click(a, 60, 40);
      Desktop.run(loop, () -> "a press opens B, a press in B closes both: " + log);

      assertTrue(log.contains("B b"), log::toString);
      assertTrue(log.contains("closing all"), log::toString);
      assertFalse(s.opened.isOpen());
      assertFalse(s.opened.window().isOpen(), "the loop closed it");
      assertFalse(a.isOpen(), "a handler's close closes the first window too");
      assertTrue(log.contains("A closed, window open"), "its presenter first: " + log);
    }
  }

  @Test
  void aCloseRequestRunsTheHandlerWhichMayVeto() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      Shared s = new Shared();
      App<Shared> appA = new App<>(s, x -> counter(x, "a"));
      App<Shared> appB = new App<>(s, x -> counter(x, "b"));
      List<String> log = new ArrayList<>();
      AtomicReference<WindowLoop> loop = new AtomicReference<>();
      loop.set(new WindowLoop(a, appA, (scene, w, h, sc) -> {})
          .presenters(w -> (scene, wi, h, sc) -> {}));
      Windows.Handle b = loop.get().open(TITLE + " B", 100, 60, Window.options(), appB);
      b.onCloseRequest(() -> {
        log.add("asked " + s.count);
        if (s.count++ > 0) {
          b.close(); // the second request: the dialog said yes
        }
      });
      b.onClosed(() -> log.add("closed " + appA.windows().all().size()));
      Desktop.settle();
      int[] idle = new int[1];
      loop.get().waits((millis, holdBack) -> {
        if (millis != -1) {
          return;
        }
        idle[0]++;
        if (idle[0] == 1) {
          Desktop.windowEvent(b.window(), Sdl.EVENT_WINDOW_CLOSE_REQUESTED, 0, 0);
        } else if (log.size() == 1 && b.isOpen() && idle[0] < 100) {
          Desktop.windowEvent(b.window(), Sdl.EVENT_WINDOW_CLOSE_REQUESTED, 0, 0);
        } else if (!b.isOpen()) {
          // The first window's request has no handler, and it is the last: the loop ends.
          Desktop.windowEvent(a, Sdl.EVENT_WINDOW_CLOSE_REQUESTED, 0, 0);
        }
      });
      Desktop.run(loop.get(), () -> "B vetoes, then closes, then A ends the loop: " + log);

      assertEquals(List.of("asked 0", "asked 1", "closed 1"), log, "told in A's frame");
      assertFalse(b.isOpen());
      assertTrue(a.isOpen(), "the last window's request ends the loop and leaves it open");
    }
  }

  /** C closes, then B, which C's onClosed went to, before B's frame: A runs both. */
  @Test
  void aClosedWindowIsToldInAWindowThatStaysOpen() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      Shared s = new Shared();
      Shared other = new Shared(); // the state of B and C
      List<String> log = new ArrayList<>();
      WindowLoop loop = new WindowLoop(
              a, new App<>(s, x -> counter(x, "a")), (scene, w, h, sc) -> {})
          .presenters(w -> (scene, wi, h, sc) -> {});
      Windows.Handle b = loop.open(
          TITLE + " B", 100, 60, Window.options(), new App<>(other, x -> counter(x, "b")));
      Windows.Handle c = loop.open(
          TITLE + " C", 100, 60, Window.options(), new App<>(other, x -> counter(x, "c")));
      b.onClosed(() -> log.add("B"));
      c.onClosed(() -> log.add("C"));
      Desktop.settle();
      int[] idle = new int[1];
      loop.waits((millis, holdBack) -> {
        if (millis != -1) {
          return;
        }
        if (idle[0]++ == 0) {
          c.close();
          b.close();
        } else if (log.size() == 2 || idle[0] > 100) {
          loop.stop();
        }
      });
      Desktop.run(loop, () -> "C and B close, A is told of both: " + log);

      assertEquals(List.of("C", "B"), log);
    }
  }

  /** A chip in window A dragged onto window B, whose drop handler takes it. */
  @Test
  void aDragFromOneWindowIsOverAndDropsInAnother() {
    try (Window a = Window.open(TITLE, 160, 100, Window.options().position(100, 200))) {
      Shared s = new Shared();
      List<Drag> drags = new ArrayList<>();
      App<Shared> appA = new App<>(
          s,
          x -> row()
              .wFull()
              .hFull()
              .child(el().key("chip").size(40, 40).dragPayload("chip").onDrag(drags::add)));
      App<Shared> appB = new App<>(
          s,
          x -> row().wFull().hFull().child(el().key("target").size(100, 60).onDrop(d -> {
            x.log.add(d.phase() + " " + d.payload() + " " + Math.round(d.x()));
            if (d.phase() == Drop.Phase.DROP) {
              x.count++;
            }
          })));
      AtomicReference<WindowLoop> loop = new AtomicReference<>();
      loop.set(new WindowLoop(a, appA, (scene, w, h, sc) -> {})
          .presenters(w -> (scene, wi, h, sc) -> {}));
      Windows.Handle b =
          loop.get().open(TITLE + " B", 160, 100, Window.options().position(400, 200), appB);
      Desktop.settle();
      int[] idle = new int[1];
      float[] bx = new float[1];
      loop.get().waits((millis, holdBack) -> {
        if (millis != -1 || idle[0]++ > 0) {
          if (s.count == 1) {
            loop.get().stop();
          }
          return;
        }
        // Where B's point 30,20 lies in A's coordinates, from where the windows really are.
        bx[0] = b.x() + 30 * b.screenScale();
        float u = a.unitsPerLogical();
        float x = (b.x() - a.x()) / u + 30;
        float y = (b.y() - a.y()) / u + 20;
        Desktop.button(a, true, Sdl.BUTTON_LEFT, 20, 20, 1);
        Desktop.motion(a, 30, 20);
        Desktop.motion(a, x, y);
        Desktop.button(a, false, Sdl.BUTTON_LEFT, x, y, 1);
      });
      Desktop.run(loop.get(), () -> "the chip is dropped in B: " + s.log + ", " + drags);

      assertEquals(List.of("OVER chip 30", "DROP chip 30"), s.log);
      Drag end = drags.getLast();
      assertEquals(Drag.Phase.END, end.phase());
      assertTrue(end.outside());
      assertEquals(b, end.window());
      assertEquals(30, end.windowX(), 0.5, "at the center of the pixel at 30");
      assertEquals(bx[0], end.screenX(), 0.5 * b.screenScale(), "and so on the screen");
      assertNotNull(drags.getFirst().window(), "over A itself at first");
      assertEquals(a, drags.getFirst().window().window());
    }
  }

  /**
   * SDL gives the pointer to a window that opens under it during a press, as one that follows the
   * pointer does: what that window reports until the release goes to the window the press began
   * in, at the same point of the screen.
   */
  @Test
  void thePressedWindowKeepsThePointerThatAnotherWindowReports() {
    try (Window a = Window.open(TITLE, 160, 100, Window.options().position(100, 200))) {
      List<Drag> drags = new ArrayList<>();
      List<String> pressesB = new ArrayList<>();
      App<Object> appA = new App<>(
          new Object(),
          x -> row().wFull().hFull().child(el().key("chip").size(40, 40).onDrag(drags::add)));
      App<Object> appB = new App<>(
          new Object(),
          x -> row()
              .wFull()
              .hFull()
              .onPress(() -> pressesB.add("press"))
              .onDrag(d -> pressesB.add("drag")));
      AtomicReference<WindowLoop> loop = new AtomicReference<>();
      loop.set(new WindowLoop(a, appA, (scene, w, h, sc) -> {})
          .presenters(w -> (scene, wi, h, sc) -> {}));
      Windows.Handle b =
          loop.get().open(TITLE + " B", 160, 100, Window.options().position(400, 200), appB);
      Desktop.settle();
      float[] expected = new float[2];
      int[] idle = new int[1];
      loop.get().waits((millis, holdBack) -> {
        if (millis != -1) {
          return;
        }
        if (idle[0]++ == 0) {
          float u = a.unitsPerLogical();
          expected[0] = (b.x() + 30 * b.screenScale() - a.x()) / u;
          expected[1] = (b.y() + 20 * b.screenScale() - a.y()) / u;
          Desktop.button(a, true, Sdl.BUTTON_LEFT, 20, 20, 1);
          Desktop.motion(a, 30, 20);
          Desktop.motion(b.window(), 30, 20); // as SDL reports it once B lies under the pointer
          Desktop.button(b.window(), false, Sdl.BUTTON_LEFT, 30, 20, 1);
        } else if (!drags.isEmpty() && drags.getLast().phase() == Drag.Phase.END) {
          loop.get().stop();
        }
      });
      Desktop.run(loop.get(), () -> "the drag ends in A: " + drags);

      assertEquals(
          List.of(Drag.Phase.START, Drag.Phase.MOVE, Drag.Phase.END),
          drags.stream().map(Drag::phase).toList());
      assertEquals(expected[0] - 20, drags.getLast().dx(), 0.01);
      assertEquals(expected[1] - 20, drags.getLast().dy(), 0.01);
      assertEquals(b, drags.getLast().window());
      assertEquals(List.of(), pressesB, "B saw nothing of it");
    }
  }

  /**
   * A window that opens under the pointer during a press takes the keyboard focus: the keys it
   * reports until the release go to the window the press began in, where Escape gives up a drag.
   */
  @Test
  void thePressedWindowGetsTheKeysThatAnotherWindowReports() {
    try (Window a = Window.open(TITLE, 160, 100, Window.options().position(100, 200))) {
      List<String> log = new ArrayList<>();
      App<Object> appA = new App<>(
          new Object(),
          x -> row()
              .wFull()
              .hFull()
              .onKey(k -> log.add("A " + k.name()))
              .child(el().key("chip").size(40, 40).onDrag(d -> log.add("A " + d.phase()))));
      App<Object> appB =
          new App<>(new Object(), x -> row().wFull().hFull().onKey(k -> log.add("B " + k.name())));
      AtomicReference<WindowLoop> loop = new AtomicReference<>();
      loop.set(new WindowLoop(a, appA, (scene, w, h, sc) -> {})
          .presenters(w -> (scene, wi, h, sc) -> {}));
      Windows.Handle b =
          loop.get().open(TITLE + " B", 160, 100, Window.options().position(400, 200), appB);
      Desktop.settle();
      int[] idle = new int[1];
      loop.get().waits((millis, holdBack) -> {
        if (millis != -1) {
          return;
        }
        if (idle[0]++ == 0) {
          Desktop.button(a, true, Sdl.BUTTON_LEFT, 20, 20, 1);
          Desktop.motion(a, 30, 20);
          Desktop.key(b.window(), true, 'k', 0, false); // during the press: A's
          Desktop.button(a, false, Sdl.BUTTON_LEFT, 30, 20, 1);
          Desktop.key(b.window(), true, 'j', 0, false); // after it: B's
        } else if (log.contains("B J")) {
          loop.get().stop();
        }
      });
      Desktop.run(loop.get(), () -> "the keys reach A, then B: " + log);

      assertEquals(List.of("A START", "A K", "A END", "B J"), log);
    }
  }

  /** Simulates the time the display holds a frame. */
  private static void holdFrame(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new AssertionError(interrupted);
    }
  }

  @Test
  void aNewWindowsTimerCountsTheTimeSpentPresentingItsParent() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      Desktop.settle();
      App<Object> parent = new App<>(new Object(), s -> el().wFull().hFull());
      App<Object> child = new App<>(new Object(), s -> el().wFull().hFull());
      WindowLoop loop = new WindowLoop(a, parent, (scene, w, h, scale) -> holdFrame(20))
          .presenters(window -> (scene, w, h, scale) -> {});
      parent.after(0, () -> {
        child.after(0.06, loop::stop);
        loop.open(TITLE + " B", 100, 60, Window.options(), child).hide();
      });
      long[] first = {-1};
      loop.waits((millis, held) -> {
        first[0] = millis;
        loop.stop();
      });
      Desktop.run(loop, "the loop waits for the new window's timer");
      // Allow for rounding. A slow machine can only shorten the wait.
      assertTrue(first[0] > 0 && first[0] <= 45, "first wait: " + first[0]);
    }
  }

  @Test
  void inputWhoseRefreshPassedWhileAnotherWindowDrewWaitsNoLonger() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      App<Object> first = new App<>(new Object(), s -> el().wFull().hFull());
      App<Object> second = new App<>(new Object(), s -> el().wFull().hFull());
      boolean[] pending = {false};
      WindowLoop loop = new WindowLoop(a, first, (scene, w, h, scale) -> {})
          .refreshRates(window -> 20)
          .presenters(window -> (scene, w, h, scale) -> {
            if (pending[0]) {
              holdFrame(60); // longer than the first window's 50 ms refresh
            }
          });
      loop.open(TITLE + " B", 100, 60, Window.options(), second);
      Desktop.settle();
      loop.waits((millis, held) -> {
        if (pending[0]) {
          assertEquals(0, millis);
          assertFalse(held);
          loop.stop();
        } else if (millis == -1) {
          // If the refresh passed before the loop saw the post, try again after its frame.
          pending[0] = true;
          first.post(() -> pending[0] = false);
          second.invalidate();
        }
      });
      Desktop.run(loop, "the second window draws while the first waits for a refresh");
    }
  }

  /**
   * Input to one window right after its frame waits for that window's refresh, while input to a
   * window whose last frame is older is drawn at once, before that wait. The apps have states of
   * their own, so that one's key draws nothing in the other.
   *
   * <p>A key to A after a pause is drawn at once; right after that frame, a key goes to A and one
   * to B. A busy machine can take a refresh before the loop looks, and then nothing waits: the
   * test goes round again.
   */
  @Test
  void eachWindowIsPacedByItsOwnFrames() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      int[] keysA = new int[1];
      int[] keysB = new int[1];
      App<int[]> appA =
          new App<>(keysA, k -> el().key("a-" + k[0]).wFull().hFull().onKey(key -> ++k[0] > 0));
      App<int[]> appB =
          new App<>(keysB, k -> el().key("b-" + k[0]).wFull().hFull().onKey(key -> ++k[0] > 0));
      List<String> log = new ArrayList<>();
      AtomicReference<WindowLoop> loop = new AtomicReference<>();
      AtomicReference<Windows.Handle> b = new AtomicReference<>();
      int[] round = new int[1]; // A's count that the round's first key brings
      loop.set(new WindowLoop(a, appA, (scene, w, h, sc) -> {
            log.add("A " + keysA[0]);
            if (keysA[0] == round[0] && round[0] > 0 && !log.contains("sent " + round[0])) {
              log.add("sent " + round[0]);
              Desktop.key(a, true, 'k', 0, false);
              Desktop.key(b.get().window(), true, 'k', 0, false);
            }
          })
          .presenters(w -> (scene, wi, h, sc) -> log.add("B " + keysB[0])));
      b.set(loop.get().open(TITLE + " B", 100, 60, Window.options(), appB));
      Desktop.settle();
      loop.get().waits((millis, holdBack) -> {
        if (holdBack) {
          log.add("hold");
        } else if (millis == -1 && !log.getLast().startsWith("sent")) { // else the keys come
          int sent = log.lastIndexOf("sent " + round[0]);
          if (sent >= 0) {
            List<String> after = log.subList(sent, log.size());
            int drawn = after.indexOf("B " + keysB[0]);
            int hold = after.indexOf("hold");
            if (hold > 0 && drawn > 0 && drawn < hold) {
              loop.get().stop(); // B's key was drawn before the wait for A's refresh
              return;
            }
          }
          round[0] = keysA[0] + 1; // idle: a new round
          Desktop.key(a, true, 'k', 0, false);
        }
      });
      Desktop.run(loop.get(), () -> "B's input is drawn while A's waits: " + log);
    }
  }

  /**
   * A burst of tasks posted to two apps while the loop draws is one frame in each window, and one
   * post to an idle loop wakes it for both.
   */
  @Test
  void tasksPostedToTwoAppsAreOneFrameEach() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      int[] counts = new int[2];
      App<Object> appA =
          new App<>(new Object(), c -> el().key("a-" + counts[0]).wFull().hFull());
      App<Object> appB =
          new App<>(new Object(), c -> el().key("b-" + counts[1]).wFull().hFull());
      List<String> log = new ArrayList<>();
      Desktop.Redraws redraws = new Desktop.Redraws();
      AtomicReference<WindowLoop> loop = new AtomicReference<>();
      loop.set(new WindowLoop(a, appA, (scene, w, h, sc) -> {
            if (!redraws.asked()) {
              log.add("A " + counts[0]);
            }
          })
          .listener(redraws)
          .presenters(w -> (scene, wi, h, sc) -> {
            if (!redraws.asked()) {
              log.add("B " + counts[1]);
            }
          }));
      loop.get().open(TITLE + " B", 100, 60, Window.options(), appB);
      Desktop.settle();
      int[] idle = new int[1];
      loop.get().waits((millis, holdBack) -> {
        if (millis != -1) {
          return;
        }
        if (idle[0]++ == 0) {
          Thread poster = Thread.ofPlatform().start(() -> {
            for (int i = 0; i < 500; i++) {
              appA.post(() -> counts[0]++);
              appB.post(() -> counts[1]++);
            }
          });
          try {
            poster.join(); // all posted before the loop waits: one wake-up for the burst
          } catch (InterruptedException e) {
            throw new AssertionError(e);
          }
        } else if (counts[0] == 500 && counts[1] == 500) {
          loop.get().stop();
        }
      });
      Desktop.run(loop.get(), () -> "both apps take their tasks: " + log);

      List<String> after = log.subList(log.indexOf("B 0") + 1, log.size());
      assertEquals(List.of("A 500", "B 500"), after, log::toString);
    }
  }

  /** A presenter that says whether it was closed, and may fail to close. */
  static final class Closing implements WindowLoop.Presenter, AutoCloseable {
    int closed;
    boolean fails;

    @Override
    public void present(Scene scene, float width, float height, float scale) {
      // only closing is counted
    }

    @Override
    public void close() {
      closed++;
      if (fails) {
        throw new IllegalStateException("the presenter could not close");
      }
    }
  }

  /**
   * A window that a handler closes itself, past the loop, still has its presenter closed, once,
   * when the loop lets go of it.
   */
  @Test
  void aWindowClosedPastTheLoopStillHasItsPresenterClosed() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      App<Object> appA = new App<>(new Object(), s -> el().wFull().hFull());
      App<Object> appB = new App<>(new Object(), s -> el().wFull().hFull());
      Closing presenter = new Closing();
      WindowLoop loop = new WindowLoop(a, appA, (scene, w, h, sc) -> {}).presenters(w -> presenter);
      Windows.Handle b = loop.open(TITLE + " B", 120, 80, Window.options(), appB);
      Desktop.settle();
      appB.post(() -> b.window().close());
      appA.after(0.1, loop::stop);
      Desktop.run(loop, "the loop stops after B closed");
      assertFalse(b.isOpen());
      assertEquals(1, presenter.closed, "closed once, after its window");
    }
  }

  /**
   * A presenter that fails to close does not keep the loop from closing its other windows and
   * presenters: what it threw comes out of run once all are closed.
   */
  @Test
  void aPresenterThatFailsToCloseLeavesNoOtherWindowOpen() {
    try (Window a = Window.open(TITLE, 120, 80)) {
      App<Object> appA = new App<>(new Object(), s -> el().wFull().hFull());
      List<Closing> presenters = new ArrayList<>();
      WindowLoop loop = new WindowLoop(a, appA, (scene, w, h, sc) -> {}).presenters(w -> {
        Closing p = new Closing();
        p.fails = presenters.size() < 2;
        presenters.add(p);
        return p;
      });
      List<Windows.Handle> opened = new ArrayList<>();
      for (String name : List.of(" B", " C", " D")) {
        opened.add(loop.open(
            TITLE + name,
            120,
            80,
            Window.options(),
            new App<>(new Object(), s -> el().wFull().hFull())));
      }
      Desktop.settle();
      appA.post(loop::stop);
      try {
        IllegalStateException thrown = assertThrows(IllegalStateException.class, loop::run);
        assertEquals("the presenter could not close", thrown.getMessage());
        assertEquals(1, thrown.getSuppressed().length, "the second failure");
        for (int i = 0; i < 3; i++) {
          assertFalse(opened.get(i).window().isOpen(), "window " + i);
          assertEquals(1, presenters.get(i).closed, "presenter " + i);
        }
        assertTrue(a.isOpen(), "the window given to the loop stays open");
      } finally {
        opened.forEach(h -> h.window().close());
      }
    }
  }

  /**
   * SDL has one cursor for all windows: each window keeps the shape its app wants, and the one the
   * pointer is in shows it, whatever the others draw after it.
   */
  @Test
  void theCursorIsTheOneOfTheWindowThePointerIsIn() {
    try (Window a = Window.open(TITLE, 160, 100, Window.options().position(100, 100))) {
      App<Object> appA = new App<>(new Object(), s -> el().wFull().hFull().cursor(Cursor.POINTER));
      App<Object> appB = new App<>(new Object(), s -> el().wFull().hFull().cursor(Cursor.TEXT));
      WindowLoop loop = new WindowLoop(a, appA, (scene, w, h, sc) -> {})
          .presenters(w -> (scene, wi, h, sc) -> {});
      Windows.Handle b =
          loop.open(TITLE + " B", 160, 100, Window.options().position(600, 300), appB);
      Desktop.settle();
      Desktop.windowEvent(b.window(), Sdl.EVENT_WINDOW_MOUSE_LEAVE, 0, 0); // wherever it was
      Desktop.motion(a, 30, 30);
      List<String> log = new ArrayList<>();
      loop.waits((millis, held) -> {
        if (log.isEmpty() && appA.cursor() == Cursor.POINTER) {
          log.add("in A: " + Window.cursorShown());
          b.app().post(() -> {}); // B draws again, after A
          Desktop.windowEvent(a, Sdl.EVENT_WINDOW_MOUSE_LEAVE, 0, 0);
          Desktop.motion(b.window(), 30, 30);
        } else if (log.size() == 1 && appB.cursor() == Cursor.TEXT) {
          log.add("in B: " + Window.cursorShown());
          loop.stop();
        }
      });
      Desktop.run(loop, () -> "the pointer moves from A to B: " + log);
      assertEquals(List.of("in A: POINTER", "in B: TEXT"), log);
    }
  }

  /**
   * A window shown without the focus, as one opened under the pointer, starts inactive: its field
   * shows no caret and nothing wakes the loop for its blink.
   */
  @Test
  void aWindowShownWithoutTheFocusStartsInactive() {
    TextLibraries.assumeLoaded();
    try (Window a = Window.open(TITLE, 300, 200)) {
      Desktop.settle();
      assumeTrue(a.isFocused(), "Skipped: the first window did not get the focus");
      App<Object> appA = new App<>(new Object(), s -> el().wFull().hFull());
      App<Object> appB = new App<>(
          new Object(),
          s -> El.text("").editable(value -> {}).autofocus().w(120).h(30));
      WindowLoop loop = new WindowLoop(a, appA, (scene, w, h, sc) -> {})
          .presenters(w -> (scene, wi, h, sc) -> {});
      Windows.Handle b = loop.open(
          TITLE + " B", 160, 100, Window.options().position(600, 300).underPointer(), appB);
      if (b.window().isFocused()) {
        b.close();
        assumeTrue(false, "Skipped: the window manager gave the new window the focus");
      }
      appA.after(0.1, loop::stop);
      double[] next = {Double.NaN};
      loop.waits((millis, held) -> next[0] = appB.nextChange());
      Desktop.run(loop, "the loop stops");
      assertEquals(Double.POSITIVE_INFINITY, next[0], "no blink to wake for");
    }
  }
}
