package com.rethinkj.ui;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.Examples.Lights;
import com.rethinkj.ui.motion.Spring;
import com.rethinkj.ui.render.Pixels;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Elements that fade in when they appear and fade out when a rebuild leaves them out. */
class PresenceTest {

  @TempDir
  Path out;

  @Test
  void aLeavingElementFadesOutWhereItWasAndIsThenRemoved() {
    App<Lights> app = badgeApp(true);
    press(app, 88, 60); // the switch: off, and the badge leaves
    assertTrue(app.frame());
    El badge = find(app, "badge");
    assertTrue(badge.isExiting());
    assertEquals(1, badge.opacity(), "the rebuild itself fades nothing");
    assertEquals(69, find(app, "switch").x(), "the switch springs to the center from here");

    float last = 1;
    while (find(app, "badge") != null) {
      app.advance(1.0 / 60);
      assertTrue(app.frame());
      assertTrue(app.time() < 1, "still there after a second");
      if (find(app, "badge") != null) {
        float opacity = badge.opacity();
        assertTrue(opacity <= last, "brightens from " + last + " to " + opacity);
        assertEquals(119, badge.x(), "the badge stays put");
        assertEquals(54, badge.y());
        last = opacity;
      }
    }
    assertTrue(last < 0.01, "removed at " + last);
    assertFalse(app.tree().dump().contains("#badge"));
    Pixels pixels = app.render().pixels();
    int at = (60 * pixels.width() + 125) * 4;
    assertEquals(0x10, pixels.rgba()[at] & 0xFF, "the background where the badge was");

    while (app.isMoving()) {
      app.advance(1.0 / 60);
      app.frame();
    }
    assertEquals(81, find(app, "switch").x());
    assertFalse(app.frame(), "an app at rest draws nothing");
  }

  @Test
  void theOthersTakeTheirNewPlacesAtOnceOrSpringThereWhileTheLeavingOneStaysPut() {
    boolean[] shown = {true};
    App<boolean[]> app = new App<>(shown, s -> {
      El root = row().size(100, 20).onPress(() -> s[0] = false);
      root.child(el().key("a").size(20, 20));
      if (s[0]) {
        root.child(el().key("b")
            .size(20, 20)
            .motion(Spring.SNAP)
            .child(el().key("dot").absolute(5, 5).size(10, 10)));
      }
      return root.children(
          el().key("c").size(20, 20), el().key("d").size(20, 20).motion(Spring.SNAP));
    });
    app.resize(100, 20, 1);
    app.frame();
    press(app, 90, 10);
    app.frame();

    assertEquals(
        """
        el 0,0 100x20
          el #a 0,0 20x20
          el #b 20,0 20x20 exiting
            el #dot 25,5 10x10
          el #c 20,0 20x20
          el #d 60,0 20x20
        """,
        app.tree().dump(),
        "b with its subtree keeps its place in the drawing order; c jumps, d starts to spring");
    app.advance(0.1);
    app.frame();
    float d = find(app, "d").x();
    assertTrue(d > 40 && d < 60, "d half way, at " + d);
    assertEquals(20, find(app, "b").x());
    app.advance(1);
    app.frame();
    assertEquals("""
        el 0,0 100x20
          el #a 0,0 20x20
          el #c 20,0 20x20
          el #d 40,0 20x20
        """, app.tree().dump());
  }

  @Test
  void anElementThatComesBackWhileLeavingGoesOnFromItsOpacityAndPosition() {
    int[] step = {0};
    App<int[]> app = new App<>(step, s -> {
      El root = el().size(200, 20).onPress(() -> s[0]++);
      if (s[0] != 2) {
        root.child(el().key("box").size(20, 20).absolute(s[0] * 50, 0).motion(Spring.SETTLE));
      }
      return root;
    });
    app.resize(200, 20, 1);
    app.frame();
    press(app, 190, 10); // the box starts towards 50
    app.frame();
    app.advance(0.05);
    app.frame();
    press(app, 190, 10); // and leaves on its way
    app.frame();
    app.advance(0.1);
    app.frame();
    El leaving = find(app, "box");
    float opacity = leaving.opacity();
    float x = leaving.x();
    assertTrue(leaving.isExiting());
    assertTrue(opacity > 0.1 && opacity < 0.9, "half faded at " + opacity);
    assertTrue(x > 0 && x < 50, "goes on towards 50, at " + x);

    press(app, 190, 10); // back, now towards 150
    app.frame();
    El back = find(app, "box");
    assertNotSame(leaving, back);
    assertFalse(back.isExiting());
    assertEquals(opacity, back.opacity());
    assertEquals(x, back.x());
    app.advance(0.001);
    app.frame();
    assertEquals(opacity, back.opacity(), 0.01);
    assertEquals(x, back.x(), 1);

    app.advance(1);
    app.frame();
    assertEquals(1, back.opacity());
    assertEquals(150, back.x());
    assertFalse(app.isMoving());
  }

  @Test
  void anElementThatAppearsAfterTheFirstFrameFadesInWhereLayoutPutsIt() {
    App<Lights> app = badgeApp(false);
    press(app, 100, 60);
    app.frame();
    El badge = find(app, "badge");
    assertEquals(0, badge.opacity());
    assertEquals(119, badge.x(), "the rectangle does not animate");
    assertEquals(3, app.scene().count(), "drawn: the root, the switch and the knob");

    float last = 0;
    while (app.isMoving()) {
      app.advance(1.0 / 60);
      app.frame();
      assertTrue(badge.opacity() >= last, "fades from " + last + " to " + badge.opacity());
      assertEquals(119, badge.x());
      last = badge.opacity();
    }
    assertEquals(1, last);
  }

  @Test
  void onTheFirstFrameNothingFadesIn() {
    App<Lights> app = badgeApp(true);
    assertEquals(1, find(app, "badge").opacity());
    assertFalse(app.isMoving());
    assertFalse(app.frame());
  }

  @Test
  void whatAppearsWithItsParentFadesInWithIt() {
    boolean[] shown = {false};
    App<boolean[]> app = new App<>(shown, s -> {
      El root = el().size(100, 100).onPress(() -> s[0] = true);
      if (s[0]) {
        root.child(el().key("card")
            .size(50, 50)
            .motion(Spring.SNAP)
            .child(el().key("title").size(20, 20).motion(Spring.SNAP)));
      }
      return root;
    });
    app.resize(100, 100, 1);
    app.frame();
    press(app, 90, 90);
    app.frame();
    app.advance(0.05);
    app.frame();
    float card = find(app, "card").opacity();
    assertTrue(card > 0 && card < 1, "the card fades in, at " + card);
    assertEquals(1, find(app, "title").opacity(), "the title only through the card");
  }

  @Test
  void opacityNeverOvershoots() {
    boolean[] shown = {false};
    App<boolean[]> app = new App<>(shown, s -> {
      El root = el().size(100, 100).onPress(() -> s[0] = !s[0]);
      if (s[0]) {
        root.child(el().key("pop").size(20, 20).motion(new Spring(0.3, 0.6)));
      }
      return root;
    });
    app.resize(100, 100, 1);
    app.frame();
    press(app, 90, 90);
    app.frame();
    El pop = find(app, "pop");
    boolean reachedOne = false;
    while (app.isMoving()) {
      app.advance(1.0 / 120);
      app.frame();
      assertTrue(pop.opacity() <= 1, "opacity " + pop.opacity());
      reachedOne |= pop.opacity() == 1;
    }
    assertTrue(reachedOne);
    press(app, 90, 90);
    app.frame();
    while (find(app, "pop") != null) {
      assertTrue(pop.opacity() >= 0, "opacity " + pop.opacity());
      app.advance(1.0 / 120);
      app.frame();
    }
  }

  @Test
  void anElementWithoutKeyOrMotionDisappearsAtOnce() {
    boolean[] shown = {true};
    App<boolean[]> app = new App<>(shown, s -> {
      El root = row().size(100, 20).onPress(() -> s[0] = false);
      if (s[0]) {
        root.children(el().size(20, 20).motion(Spring.SNAP), el().key("k").size(20, 20));
      }
      return root;
    });
    app.resize(100, 20, 1);
    app.frame();
    press(app, 90, 10);
    assertTrue(app.frame());
    assertEquals("el 0,0 100x20\n", app.tree().dump());
    assertFalse(app.isMoving());
  }

  @Test
  void neitherALeavingNorAnInvisibleElementIsHit() {
    List<String> log = new ArrayList<>();
    boolean[] shown = {true};
    App<List<String>> app = new App<>(log, l -> {
      El root = el().size(100, 100)
          .onPress(() -> l.add("root"))
          .child(el().key("ghost")
              .absolute(60, 0)
              .size(40, 40)
              .opacity(0)
              .onPress(() -> l.add("ghost")));
      if (shown[0]) {
        root.child(
            el().key("box").absolute(0, 0).size(40, 40).motion(Spring.SNAP).onPress(() -> {
              l.add("box");
              shown[0] = false;
            }));
      }
      return root;
    });
    app.resize(100, 100, 1);
    app.frame();
    press(app, 20, 20);
    app.frame();
    assertTrue(find(app, "box").isExiting());
    press(app, 20, 20);
    press(app, 80, 20);
    app.frame();
    assertEquals(List.of("box", "root", "root"), log);

    for (String[] target : new String[][] {{"#box", "fading out"}, {"#ghost", "at opacity 0"}}) {
      String message = assertThrows(
              Script.Failure.class,
              () -> Script.run("size 100 100\npress " + target[0] + "\n", app, out))
          .getMessage();
      assertTrue(
          message.contains("matches " + target[0] + " is " + target[1] + " in the last"), message);
    }
  }

  @Test
  void aScriptPressesWhatAppearsOnceTheClockHasMoved() throws IOException {
    List<String> log = new ArrayList<>();
    boolean[] shown = {false};
    App<List<String>> app = new App<>(log, l -> {
      El bar =
          row().size(100, 20).child(el().key("show").size(20, 20).onPress(() -> shown[0] = true));
      if (shown[0]) { // new in a row that was there, so it fades in
        bar.child(el().key("refresh")
            .role("button")
            .label("Refresh")
            .size(20, 20)
            .motion(Spring.SNAP)
            .onPress(() -> l.add("refresh")));
      }
      return bar;
    });
    String press = "press role=button label=\"Refresh\"\n";
    String message = assertThrows(
            Script.Failure.class,
            () -> Script.run("size 100 20 scale 2\nframe\npress #show\nframe\n" + press, app, out))
        .getMessage();
    assertTrue(message.contains("is fading in, at opacity 0 in the last frame"), message);
    Script.run("advance 1\nframe\n" + press + "frame\n", app, out);
    assertEquals(List.of("refresh"), log);
  }

  @Test
  void motionWithoutRectangleMovesAtOnceWhileTheFillStillSprings() {
    boolean[] moved = {false};
    int before = Colors.rgb(0x204080);
    int after = Colors.rgb(0xE04020);
    App<boolean[]> app = new App<>(
        moved,
        s -> el().size(200, 100)
            .onPress(() -> s[0] = true)
            .child(el().key("box")
                .absolute(s[0] ? 80 : 10, s[0] ? 30 : 10)
                .size(s[0] ? 90 : 40, s[0] ? 50 : 20)
                .fill(s[0] ? after : before)
                .motion(Spring.SETTLE, false)));
    app.resize(200, 100, 1);
    app.frame();

    press(app, 190, 90);
    app.frame();
    El box = find(app, "box");
    assertEquals(80, box.x(), "rectangle moves at once");
    assertEquals(30, box.y());
    assertEquals(90, box.width());
    assertEquals(50, box.height());
    assertEquals(before, box.fill(), "fill starts from the previous color");
    assertTrue(app.isMoving());

    app.advance(0.05);
    app.frame();
    assertNotEquals(before, box.fill(), "fill is springing");
    assertNotEquals(after, box.fill());

    app.advance(1);
    app.frame();
    assertEquals(after, box.fill());
    assertFalse(app.isMoving());
  }

  @Test
  void aSlidingElementComesFromItsOffsetLeavesTowardsItAndTurnsBackMidWay() {
    boolean[] shown = {false};
    App<boolean[]> app = new App<>(shown, s -> {
      El anchor = el().key("anchor").absolute(20, 20).size(40, 20);
      El root = el().size(200, 120).onPress(() -> s[0] = !s[0]).child(anchor);
      if (s[0]) {
        root.child(el().key("panel")
            .absolute(20, 60)
            .size(60, 20)
            .motion(Spring.SETTLE, false)
            .slide(0, 12));
        anchor.overlay(el().key("tip")
            .size(40, 20)
            .side(Side.BOTTOM, Style.Align.START, 4)
            .motion(Spring.SETTLE)
            .slide(0, -8));
      }
      return root;
    });
    app.resize(200, 120, 1);
    app.frame();

    // Enter: starts offset from the layout/overlay position and settles there.
    press(app, 190, 110);
    app.frame();
    El panel = find(app, "panel");
    El tip = find(app, "tip");
    assertEquals(72, drawnY(panel));
    assertEquals(36, drawnY(tip));
    assertEquals(0, panel.opacity());
    assertEquals(0, tip.opacity());
    app.advance(0.05);
    app.frame();
    assertTrue(drawnY(panel) > 60 && drawnY(panel) < 72, "panel mid-enter at " + drawnY(panel));
    assertEquals(60, panel.y(), "input and focus take the place layout gave");
    assertTrue(drawnY(tip) > 36 && drawnY(tip) < 44, "tip mid-enter at " + drawnY(tip));
    app.advance(1);
    app.frame();
    assertEquals(60, drawnY(panel));
    assertEquals(44, drawnY(tip));
    assertEquals(1, panel.opacity());
    assertEquals(1, tip.opacity());
    assertFalse(app.isMoving());

    // Exit: moves toward the slide offset while fading, then is removed.
    press(app, 190, 110);
    app.frame();
    assertTrue(find(app, "panel").isExiting());
    assertTrue(find(app, "tip").isExiting());
    app.advance(0.05);
    app.frame();
    assertTrue(drawnY(panel) > 60 && drawnY(panel) < 72, "panel mid-exit at " + drawnY(panel));
    assertTrue(drawnY(tip) > 36 && drawnY(tip) < 44, "tip mid-exit at " + drawnY(tip));
    assertTrue(panel.opacity() < 1 && tip.opacity() < 1);
    app.advance(1);
    app.frame();
    assertEquals(null, find(app, "panel"));
    assertEquals(null, find(app, "tip"));
    assertFalse(app.isMoving());

    // Rapid toggle: re-adding mid-exit reverses from the current position and settles cleanly.
    press(app, 190, 110);
    app.frame();
    app.advance(1);
    app.frame();
    press(app, 190, 110);
    app.frame();
    app.advance(0.08);
    app.frame();
    El leavingPanel = find(app, "panel");
    El leavingTip = find(app, "tip");
    float panelY = drawnY(leavingPanel);
    float panelOpacity = leavingPanel.opacity();
    float tipY = drawnY(leavingTip);
    float tipOpacity = leavingTip.opacity();
    assertTrue(panelY > 60 && panelY < 72, "panel leaving at " + panelY);
    assertTrue(tipY > 36 && tipY < 44, "tip leaving at " + tipY);

    press(app, 190, 110);
    app.frame();
    El backPanel = find(app, "panel");
    El backTip = find(app, "tip");
    assertFalse(backPanel.isExiting());
    assertFalse(backTip.isExiting());
    assertEquals(panelY, drawnY(backPanel));
    assertEquals(panelOpacity, backPanel.opacity());
    assertEquals(tipY, drawnY(backTip));
    assertEquals(tipOpacity, backTip.opacity());

    app.advance(1);
    app.frame();
    assertEquals(60, drawnY(backPanel));
    assertEquals(44, drawnY(backTip));
    assertEquals(1, backPanel.opacity());
    assertEquals(1, backTip.opacity());
    assertFalse(app.tree().dump().contains("exiting"));
    assertFalse(app.isMoving());
  }

  /** Where the scene draws {@code el}: its place plus the slide of the moment. */
  private static float drawnY(El el) {
    return el.y() + el.shownSlideY();
  }

  /** The badge example after its first frame, 200 by 120 pixels. */
  private static App<Lights> badgeApp(boolean on) {
    Lights lights = new Lights();
    lights.on = on;
    App<Lights> app = new App<>(lights, Examples::badged);
    app.resize(200, 120, 1);
    app.frame();
    return app;
  }

  /** The element of the last frame with this key, or null. */
  private static El find(App<?> app, String key) {
    List<El> todo = new ArrayList<>(List.of(app.tree()));
    todo.addAll(app.tree().shownOverlays());
    while (!todo.isEmpty()) {
      El el = todo.removeLast();
      if (key.equals(el.key())) {
        return el;
      }
      todo.addAll(el.children());
    }
    return null;
  }

  private static void press(App<?> app, float x, float y) {
    app.pointerDown(x, y);
    app.pointerUp(x, y);
  }
}
