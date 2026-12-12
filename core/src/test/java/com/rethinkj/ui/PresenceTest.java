package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.Examples.Lights;
import com.rethinkj.ui.motion.Spring;
import com.rethinkj.ui.render.Pixels;
import com.rethinkj.ui.render.Scene;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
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

    // Enter: from the offset to the place layout gave, where input and focus are at once.
    toggle(app);
    El panel = find(app, "panel");
    El tip = find(app, "tip");
    assertEquals(72, drawnY(panel));
    assertEquals(36, drawnY(tip));
    app.advance(0.05);
    app.frame();
    assertTrue(drawnY(panel) > 60 && drawnY(panel) < 72, "panel mid-enter at " + drawnY(panel));
    assertTrue(drawnY(tip) > 36 && drawnY(tip) < 44, "tip mid-enter at " + drawnY(tip));
    assertEquals(60, panel.y(), "input and focus take the place layout gave");
    settle(app);
    assertEquals(60, drawnY(panel));
    assertEquals(44, drawnY(tip));

    // Exit: towards the offset while it fades, then removed.
    toggle(app);
    app.advance(0.05);
    app.frame();
    assertTrue(panel.isExiting() && drawnY(panel) > 60, "panel mid-exit at " + drawnY(panel));
    assertTrue(tip.isExiting() && drawnY(tip) < 44, "tip mid-exit at " + drawnY(tip));
    settle(app);
    assertNull(find(app, "panel"));
    assertNull(find(app, "tip"));

    // Back mid-exit: turns around from where it is and comes to rest at its place.
    toggle(app);
    settle(app);
    toggle(app);
    app.advance(0.08);
    app.frame();
    El leaving = find(app, "panel");
    float y = drawnY(leaving);
    float opacity = leaving.opacity();
    toggle(app);
    El back = find(app, "panel");
    assertFalse(back.isExiting());
    assertEquals(y, drawnY(back));
    assertEquals(opacity, back.opacity());
    settle(app);
    assertEquals(60, drawnY(back));
    assertEquals(44, drawnY(find(app, "tip")));
    assertFalse(app.isMoving());
  }

  @Test
  void aFlippedOverlayMirrorsItsSlideAlongItsSideAxis() {
    boolean[] shown = {false};
    App<boolean[]> app = new App<>(shown, s -> {
      El anchor = el().key("anchor").absolute(160, 90).size(30, 20);
      El root = el().size(200, 120).onPress(() -> s[0] = !s[0]).child(anchor);
      if (s[0]) {
        anchor.overlay(el().key("below")
            .size(40, 30)
            .fill(0xFF3B82F6)
            .side(Side.BOTTOM, Style.Align.START, 4)
            .motion(Spring.SETTLE)
            .slide(2, -8));
        anchor.overlay(el().key("beside")
            .size(40, 20)
            .fill(0xFF22C55E)
            .side(Side.RIGHT, Style.Align.START, 4)
            .motion(Spring.SETTLE)
            .slide(-6, 0));
      }
      return root;
    });
    app.resize(200, 120, 1);
    app.frame();

    // First frame: both overlays flipped to the opposite side and slide from the anchor.
    press(app, 10, 10);
    app.frame();
    El below = find(app, "below");
    El beside = find(app, "beside");
    assertEquals(56, below.y(), "flipped above anchor");
    assertEquals(64, drawnY(below), "vertical slide mirrored from -8 to +8 on frame 1");
    assertEquals(2, below.shownSlideX(), "perpendicular axis is not mirrored");
    assertEquals(116, beside.x(), "flipped left of anchor");
    assertEquals(122, beside.x() + beside.shownSlideX(), "horizontal slide mirrored from -6 to +6");

    // Mid-enter: moving away from the anchor into their flipped places, drawn at mirrored offsets.
    app.advance(0.05);
    app.frame();
    assertTrue(drawnY(below) > 56 && drawnY(below) < 64, "below mid-enter at " + drawnY(below));
    float besideX = beside.x() + beside.shownSlideX();
    assertTrue(besideX > 116 && besideX < 122, "beside mid-enter at " + besideX);
    Scene scene = app.scene();
    assertEquals(2, scene.count());
    assertEquals(
        drawnY(below), scene.get(0, Scene.Y), 1e-4f, "scene draws flipped overlay at mirrored y");
    assertEquals(
        besideX, scene.get(1, Scene.X), 1e-4f, "scene draws flipped overlay at mirrored x");

    // At rest: slide is zero (and positive zero, not -0.0f).
    settle(app);
    assertEquals(0.0f, below.shownSlideY());
    assertEquals(0.0f, beside.shownSlideX());
    assertEquals(56, drawnY(below));
    assertEquals(116, beside.x() + beside.shownSlideX());

    // Mid-exit: sliding back toward the anchor along the flipped side.
    press(app, 10, 10);
    app.frame();
    app.advance(0.05);
    app.frame();
    assertTrue(below.isExiting() && drawnY(below) > 56, "below mid-exit at " + drawnY(below));
    float exitX = beside.x() + beside.shownSlideX();
    assertTrue(beside.isExiting() && exitX > 116, "beside mid-exit at " + exitX);
    settle(app);
    assertNull(find(app, "below"));
    assertNull(find(app, "beside"));
  }

  @Test
  void aScaledElementSpringsFromItsScaleLeavesTowardsItAndTurnsBackMidWay() {
    assertThrows(IllegalArgumentException.class, () -> el().scale(0));
    assertThrows(IllegalArgumentException.class, () -> el().scale(-0.5f));
    assertThrows(IllegalArgumentException.class, () -> el().scale(Float.NaN));
    assertThrows(IllegalArgumentException.class, () -> el().scale(Float.POSITIVE_INFINITY));

    boolean[] shown = {false};
    App<boolean[]> app = new App<>(shown, s -> {
      El root = el().size(200, 120).onPress(() -> s[0] = !s[0]);
      if (s[0]) {
        El panel = el().key("panel")
            .absolute(20, 60)
            .size(60, 20)
            .fill(0xFF26262E)
            .motion(Spring.SETTLE, false)
            .scale(0.8f);
        panel.overlay(
            el().key("tip").size(40, 20).fill(0xFF3B82F6).side(Side.BOTTOM, Style.Align.START, 4));
        root.child(panel);
      }
      return root;
    });
    app.resize(200, 120, 1);
    app.frame();

    // Enter: from scale 0.8 to 1 around its center; layout and overlays keep their size.
    toggle(app);
    El panel = find(app, "panel");
    assertEquals(0.8f, panel.shownScale());
    app.advance(0.05);
    app.frame();
    float mid = panel.shownScale();
    assertTrue(mid > 0.8f && mid < 1, "panel mid-enter at scale " + mid);
    assertEquals(20, panel.x(), "input and focus take the place layout gave");
    assertEquals(60, panel.width());
    Scene scene = app.scene();
    assertEquals(2, scene.count(), "panel and overlay rectangles");
    assertEquals(60 * mid, scene.get(0, Scene.WIDTH), 1e-4f, "panel drawn scaled");
    assertEquals(20 * mid, scene.get(0, Scene.HEIGHT), 1e-4f);
    assertEquals(50, scene.get(0, Scene.X) + scene.get(0, Scene.WIDTH) / 2, 1e-4f, "centered x");
    assertEquals(70, scene.get(0, Scene.Y) + scene.get(0, Scene.HEIGHT) / 2, 1e-4f, "centered y");
    assertEquals(40, scene.get(1, Scene.WIDTH), 1e-4f, "overlay of scaled element is not scaled");
    assertEquals(20, scene.get(1, Scene.HEIGHT), 1e-4f);
    settle(app);
    assertEquals(1, panel.shownScale());

    // Exit: back toward 0.8 while fading out, then removed.
    toggle(app);
    app.advance(0.05);
    app.frame();
    assertTrue(
        panel.isExiting() && panel.shownScale() < 1 && panel.shownScale() > 0.8f,
        "panel mid-exit at scale " + panel.shownScale());
    settle(app);
    assertNull(find(app, "panel"));

    // Back mid-exit: turns around from its current scale and settles at 1.
    toggle(app);
    settle(app);
    toggle(app);
    app.advance(0.08);
    app.frame();
    El leaving = find(app, "panel");
    float scale = leaving.shownScale();
    float opacity = leaving.opacity();
    assertTrue(scale > 0.8f && scale < 1, "leaving at scale " + scale);
    toggle(app);
    El back = find(app, "panel");
    assertFalse(back.isExiting());
    assertEquals(scale, back.shownScale());
    assertEquals(opacity, back.opacity());
    settle(app);
    assertEquals(1, back.shownScale());
    assertFalse(app.isMoving());
  }

  @Test
  void aScaledElementIsCutWhereItMeetsTheClipAroundIt() {
    App<Void> app = new App<>(
        null,
        s -> el().size(150, 50)
            .radius(12)
            .clip()
            .child(el().size(150, 50)
                .clip()
                .child(el().key("panel")
                    .absolute(0, 0)
                    .size(200, 50)
                    .clip()
                    .child(el().absolute(160, 10).size(20, 20).fill(0xFF3B82F6))
                    .child(el().absolute(80, 10).size(10, 20).fill(0xFF3B82F6)))));
    app.resize(150, 50, 1);
    app.frame();
    El panel = find(app, "panel");

    // The first square lies beyond the viewport at rest and inside it at half size around x = 100.
    panel.shownScale(0.5f);
    Scene scene = Scene.of(app.tree(), 1);
    assertEquals(2, scene.count());
    assertEquals(130, scene.get(0, Scene.X), 1e-3f);
    assertEquals(10, scene.get(0, Scene.WIDTH), 1e-3f);
    int clip = scene.getInt(0, Scene.CLIP);
    assertEquals(150, scene.clipGet(clip, Scene.X) + scene.clipGet(clip, Scene.WIDTH), 1e-3f);

    // Grown, the second square still meets the rounded viewport beyond the square clip.
    panel.shownScale(2);
    scene = Scene.of(app.tree(), 1);
    assertEquals(1, scene.count());
    boolean rounded = false;
    for (int c = scene.getInt(0, Scene.CLIP); c != 0; c = scene.clipParent(c)) {
      rounded |= scene.clipGet(c, Scene.RADIUS) > 0;
    }
    assertTrue(rounded, "the viewport's rounded corners clip the grown panel");
  }

  @Test
  void rendersAScaledElementMidEnter() {
    TextLibraries.assumeLoaded();
    boolean[] shown = {false};
    App<boolean[]> app = new App<>(shown, s -> {
      El root = el().size(200, 120).fill(0xFF101014).onPress(() -> s[0] = true);
      if (s[0]) {
        root.child(col()
            .key("panel")
            .absolute(30, 30)
            .size(140, 60)
            .center()
            .radius(10)
            .fill(0xFF26262E)
            .border(2, 0xFF60A5FA)
            .motion(Spring.SETTLE)
            .scale(0.8f)
            .child(El.text("Saved").fontSize(14).color(0xFFE4E4E7)));
      }
      return root;
    });
    app.textRendering(TextRendering.LINUX);
    app.resize(200, 120, 1);
    app.frame();
    toggle(app);
    app.advance(0.06);
    app.frame();
    El panel = find(app, "panel");
    assertTrue(panel.shownScale() > 0.8f && panel.shownScale() < 1);
    Headless.Frame frame = app.render();
    Golden.assertMatches("scale-enter", frame.pixels(), frame.tree());
  }

  private static void toggle(App<?> app) {
    press(app, 190, 110);
    app.frame();
  }

  private static void settle(App<?> app) {
    app.advance(1);
    app.frame();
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
