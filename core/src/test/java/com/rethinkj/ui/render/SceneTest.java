package com.rethinkj.ui.render;

import static com.rethinkj.ui.El.el;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Image;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Shader;
import com.rethinkj.ui.Shadow;
import com.rethinkj.ui.layout.Flex;
import com.rethinkj.ui.text.Atlas;
import com.rethinkj.ui.text.TextRendering;
import org.junit.jupiter.api.Test;

class SceneTest {

  @Test
  void listsPlacedElementsInDrawOrderWithWindowCoordinates() {
    El knob = el().fill(0xFFFFFFFF).radius(9);
    El toggle = el().fill(0xFF0000FF).radius(11).border(1, 0x80000000).child(knob);
    El unplaced = el().fill(0xFFFF0000);
    El root = el().child(toggle).child(unplaced);
    root.place(0, 0, 100, 60);
    toggle.place(31, 19, 38, 22);
    knob.place(18, 2, 18, 18);

    Scene scene = Scene.of(root);

    // The root has no fill and no border, the last child was never placed.
    assertEquals(2, scene.count());
    assertEquals(2L * Scene.STRIDE, scene.data().byteSize());

    assertEquals(31f, scene.get(0, Scene.X));
    assertEquals(19f, scene.get(0, Scene.Y));
    assertEquals(38f, scene.get(0, Scene.WIDTH));
    assertEquals(22f, scene.get(0, Scene.HEIGHT));
    assertEquals(11f, scene.get(0, Scene.RADIUS));
    assertEquals(1f, scene.get(0, Scene.BORDER_WIDTH));
    assertEquals(1f, scene.get(0, Scene.FILL + 8));
    assertEquals(1f, scene.get(0, Scene.FILL + 12));
    assertEquals(0f, scene.get(0, Scene.BORDER));
    assertEquals(128 / 255f, scene.get(0, Scene.BORDER + 12));

    assertEquals(49f, scene.get(1, Scene.X));
    assertEquals(21f, scene.get(1, Scene.Y));
    assertEquals(1f, scene.get(1, Scene.FILL));
  }

  @Test
  void multipliesTheOpacityOfAnElementAndItsAncestorsIntoItsColors() {
    El inner = el().fill(0x80FFFFFF).border(1, 0xFF000000).opacity(0.5f);
    El hidden = el().opacity(0).child(el().fill(0xFFFFFFFF));
    El outer = el().fill(0xFFFFFFFF).opacity(0.5f).child(inner).child(hidden);
    for (El el : new El[] {outer, inner, hidden, hidden.children().getFirst()}) {
      el.place(0, 0, 10, 10);
    }

    Scene scene = Scene.of(outer);

    assertEquals(2, scene.count(), "nothing of the element with opacity 0");
    assertEquals(0.5f, scene.get(0, Scene.FILL));
    assertEquals(0.5f, scene.get(0, Scene.FILL + 12));
    assertEquals(128 / 255f * 0.25f, scene.get(1, Scene.FILL), "premultiplied");
    assertEquals(128 / 255f * 0.25f, scene.get(1, Scene.FILL + 12));
    assertEquals(0.25f, scene.get(1, Scene.BORDER + 12));
  }

  @Test
  void drawsShadowsRightUnderTheirElementTheFirstOnTop() {
    El card = el().fill(0xFFFFFFFF)
        .radius(6)
        .opacity(0.5f)
        .shadow(new Shadow(0, 2, 4, 0, 0x40000000), new Shadow(1, 8, 24, -2, 0x26000000));
    El root = el().fill(0xFF808080).child(el().fill(0xFF000000)).child(card);
    root.place(0, 0, 100, 100);
    root.children().getFirst().place(0, 0, 10, 10);
    card.place(20, 30, 40, 20);

    Scene scene = Scene.of(root);

    assertEquals(5, scene.count(), "root, its first child, two shadows, the card");
    assertEquals(Scene.RECT, scene.getInt(1, Scene.KIND));
    assertEquals(Scene.SHADOW, scene.getInt(2, Scene.KIND));
    assertEquals(Scene.SHADOW, scene.getInt(3, Scene.KIND));
    assertEquals(Scene.RECT, scene.getInt(4, Scene.KIND));
    // The second, wide shadow lies lowest: moved and shrunk by 2, with the radius shrunk too.
    assertEquals(23f, scene.get(2, Scene.X));
    assertEquals(40f, scene.get(2, Scene.Y));
    assertEquals(36f, scene.get(2, Scene.WIDTH));
    assertEquals(16f, scene.get(2, Scene.HEIGHT));
    assertEquals(4f, scene.get(2, Scene.RADIUS));
    assertEquals(12f, scene.get(2, Scene.SIGMA));
    assertEquals(0x26 / 255f * 0.5f, scene.get(2, Scene.FILL + 12), "at the card's opacity");
    assertEquals(20f, scene.get(3, Scene.X));
    assertEquals(32f, scene.get(3, Scene.Y));
    assertEquals(6f, scene.get(3, Scene.RADIUS));
    assertEquals(2f, scene.get(3, Scene.SIGMA));
    for (int slot = Scene.RADIUS_TOP_RIGHT; slot <= Scene.RADIUS_BOTTOM_LEFT; slot += 4) {
      assertEquals(6f, scene.get(3, slot), "every corner's radius");
    }
    for (int slot = 48; slot < Scene.STRIDE; slot += 4) {
      if (slot < Scene.RADIUS_TOP_RIGHT || slot > Scene.RADIUS_BOTTOM_LEFT) {
        assertEquals(0, scene.getInt(3, slot), "slot " + slot + " is unused");
      }
    }
  }

  @Test
  void theSpreadGrowsTheRadiusAsInCss() {
    // A square corner stays square, a small radius grows less than the spread, and a negative
    // spread shrinks the radius down to 0.
    float[][] cases = {{0, 4, 0}, {2, 4, 5.5f}, {4, 4, 8}, {8, 4, 12}, {2, -3, 0}, {6, -3, 3}};
    for (float[] c : cases) {
      El box = el().radius(c[0]).shadow(new Shadow(0, 0, 8, c[1], 0xFF000000));
      box.place(10, 10, 40, 40);
      Scene scene = Scene.of(box);
      assertEquals(c[2], scene.get(0, Scene.RADIUS), "radius " + c[0] + ", spread " + c[1]);
    }
  }

  @Test
  void aShadowTakesTheClipOfItsElementAndIsLeftOutWhereNothingOfItShows() {
    El inside = el().fill(0xFFFFFFFF).shadow(new Shadow(0, 4, 8, 0, 0x80000000));
    El far = el().shadow(new Shadow(0, 0, 8, 0, 0x80000000));
    El empty = el().fill(0xFFFFFFFF)
        .shadow(new Shadow(0, 0, 8, -10, 0x80000000), new Shadow(0, 0, 8, 0, 0x00000000));
    El panel = el().clip().radius(8).child(inside).child(far).child(empty);
    El root = el().child(panel);
    root.place(0, 0, 200, 200);
    panel.place(10, 10, 100, 100);
    inside.place(10, 10, 40, 20);
    far.place(120, 0, 10, 10); // 20 pixels right of the clip: more than its 3 deviations
    empty.place(60, 60, 20, 20); // shrunk to nothing, and transparent

    Scene scene = Scene.of(root);

    assertEquals(3, scene.count(), "inside's shadow and fill, and empty's fill");
    assertEquals(Scene.SHADOW, scene.getInt(0, Scene.KIND));
    assertEquals(1, scene.clipOf(0));
  }

  @Test
  void nestedClipsIntersectAndKeepTheCornersOfBoth() {
    El dot = el().fill(0xFFFFFFFF);
    El inner = el().clip().radius(3).fill(0xFF0000FF).child(dot);
    El outside = el().fill(0xFFFF0000);
    El outer = el().clip().radius(2).child(inner).child(outside);
    El root = el().fill(0xFF000000).child(outer);
    root.place(0, 0, 100, 100);
    outer.place(10, 10, 20, 20);
    inner.place(10, 5, 30, 30); // sticks out of outer on the right and at the bottom
    dot.place(0, 0, 4, 4);
    outside.place(25, 0, 5, 5); // entirely outside outer's clip

    Scene scene = Scene.of(root);

    assertEquals(3, scene.count(), "root, inner and dot; not what lies outside the clip");
    assertEquals(3, scene.clipCount());
    assertEquals(0, scene.clipOf(0), "the root is not clipped");
    assertEquals(1, scene.clipOf(1), "inner is clipped by outer, not by itself");
    assertEquals(2, scene.clipOf(2));
    assertClip(scene, 1, 10, 10, 20, 20, 2);
    assertEquals(0, scene.clipParent(1));
    // Inner's own corner at the top left; the corners outer cuts off are outer's, whose rounded
    // bottom right one reaches into the intersection.
    assertClip(scene, 2, 20, 15, 10, 15, 3, 0, 0, 0);
    assertEquals(1, scene.clipParent(2));
  }

  @Test
  void aSquareClipFillingARoundedOneKeepsItsCorners() {
    El row = el().fill(0xFFFFFFFF);
    El list = el().clip().child(row);
    El card = el().clip().radius(12, 0, 6, 3).child(list);
    El root = el().child(card);
    root.place(0, 0, 100, 100);
    card.place(10, 10, 60, 80);
    list.place(0, 0, 60, 80);
    row.place(0, 0, 60, 20);

    Scene scene = Scene.of(root);

    assertEquals(3, scene.clipCount());
    assertClip(scene, 2, 10, 10, 60, 80, 0);
    assertEquals(1, scene.clipParent(2), "the card's corners lie in the list");
    assertEquals(0, CpuRenderer.render(scene, 100, 100, 1).argb(10, 10), "the card's corner");
    assertEquals(0xFFFFFFFF, CpuRenderer.render(scene, 100, 100, 1).argb(69, 10), "a square one");
  }

  @Test
  void aRoundedClipCutThroughItsCornerKeepsItsWholeShapeAsParent() {
    El photo = el().fill(0xFFFFFFFF);
    El rounded = el().clip().radius(0, 0, 0, 16).child(photo);
    El pane = el().clip().child(rounded);
    El root = el().child(pane);
    root.place(0, 0, 100, 100);
    pane.place(10, 10, 50, 50);
    rounded.place(-5, 10, 40, 40); // the pane cuts its left side, through its rounded corner
    photo.place(0, 0, 40, 40);

    Scene scene = Scene.of(root, 1);

    assertEquals(4, scene.clipCount());
    assertEquals(3, scene.clipOf(scene.count() - 1));
    assertClip(scene, 3, 10, 20, 35, 40, 0);
    assertEquals(2, scene.clipParent(3));
    assertClip(scene, 2, 5, 20, 40, 40, 0, 0, 0, 16);
    assertEquals(0, scene.clipParent(2), "the square pane adds nothing to that");
    Pixels image = CpuRenderer.render(scene, 100, 100, 1);
    assertEquals(0, image.argb(10, 59), "the rounded corner, left of the pane's edge too");
    assertEquals(0xFFFFFFFF, image.argb(10, 20));
  }

  @Test
  void clipsNestThreeDeepAlongTheirParents() {
    El dot = el().fill(0xFFFFFFFF);
    El third = el().clip().child(dot);
    El second = el().clip().radius(0, 10, 0, 0).child(third);
    El first = el().clip().radius(20, 0, 0, 0).child(second);
    El root = el().child(first);
    root.place(0, 0, 100, 100);
    first.place(0, 0, 60, 60);
    second.place(0, 0, 40, 40);
    third.place(0, 0, 40, 40);
    dot.place(0, 0, 40, 40);

    Scene scene = Scene.of(root, 1);

    assertEquals(4, scene.clipCount());
    assertEquals(0, scene.clipParent(1));
    assertEquals(1, scene.clipParent(2), "first's corner lies in second");
    assertEquals(2, scene.clipParent(3), "second's corner lies in third, and first's after it");
    Pixels image = CpuRenderer.render(scene, 100, 100, 1);
    assertEquals(0, image.argb(1, 1), "first's corner");
    assertEquals(0, image.argb(38, 1), "second's corner");
    assertEquals(0xFFFFFFFF, image.argb(20, 20));
  }

  @Test
  void aClipWithNothingLeftDropsEverythingBelow() {
    El child = el().fill(0xFFFFFFFF);
    El empty = el().clip().child(child);
    El root = el().child(empty);
    root.place(0, 0, 10, 10);
    empty.place(0, 0, 0, 10);
    child.place(0, 0, 10, 10);

    Scene scene = Scene.of(root);

    assertEquals(0, scene.count());
    assertEquals(1, scene.clipCount());
  }

  private static void assertClip(
      Scene scene, int clip, float x, float y, float width, float height, float radius) {
    assertClip(scene, clip, x, y, width, height, radius, radius, radius, radius);
  }

  /** With the radii at the top left, top right, bottom right and bottom left. */
  private static void assertClip(
      Scene scene, int clip, float x, float y, float width, float height, float... radii) {
    assertEquals(x, scene.clipGet(clip, Scene.X));
    assertEquals(y, scene.clipGet(clip, Scene.Y));
    assertEquals(width, scene.clipGet(clip, Scene.WIDTH));
    assertEquals(height, scene.clipGet(clip, Scene.HEIGHT));
    for (int c = 0; c < 4; c++) {
      assertEquals(radii[c], scene.clipGet(clip, Scene.RADIUS + 4 * c), "corner " + c);
      assertEquals(radii[c], scene.clipGet(clip, Scene.CLIP_RADII_Y + 4 * c), "corner y " + c);
    }
  }

  @Test
  void eachSideHasItsWidthSnappedAndEachCornerItsRadius() {
    El line = el().fill(0xFFFFFFFF).radius(1, 2, 3, 4).border(0, 0.5f, 1, 3, 0xFF000000);
    El root = el().child(line);
    root.place(0, 0, 100, 60);
    line.place(10, 10, 40, 20);

    Scene scene = Scene.of(root, 1.5f);

    assertEquals(1, scene.count());
    // max(1, floor(width * scale)) physical pixels, and 0 stays 0: no border at the top.
    assertEquals(0f, scene.get(0, Scene.BORDER_WIDTH));
    assertEquals(1 / 1.5f, scene.get(0, Scene.BORDER_RIGHT));
    assertEquals(1 / 1.5f, scene.get(0, Scene.BORDER_BOTTOM));
    assertEquals((float) (4 / 1.5), scene.get(0, Scene.BORDER_LEFT), "4.5 pixels, down to 4");
    assertEquals(1f, scene.get(0, Scene.RADIUS));
    assertEquals(2f, scene.get(0, Scene.RADIUS_TOP_RIGHT));
    assertEquals(3f, scene.get(0, Scene.RADIUS_BOTTOM_RIGHT));
    assertEquals(4f, scene.get(0, Scene.RADIUS_BOTTOM_LEFT));
  }

  @Test
  void aRingWithAGapLiesThatFarOutsideAndRoundsOnlyRoundedCorners() {
    El button = el().fill(0xFF3B82F6).radius(6, 0, 6, 0).focusRingGap(2);
    El root = el().child(button);
    root.place(0, 0, 100, 60);
    button.place(20, 20, 40, 20);

    Scene scene = Scene.of(root, button, 0xFF60A5FA);

    assertEquals(2, scene.count(), "the button and its ring");
    assertEquals(16f, scene.get(1, Scene.X), "2 of gap and 2 of ring");
    assertEquals(16f, scene.get(1, Scene.Y));
    assertEquals(48f, scene.get(1, Scene.WIDTH));
    assertEquals(28f, scene.get(1, Scene.HEIGHT));
    assertEquals(Scene.RING, scene.get(1, Scene.BORDER_LEFT));
    assertEquals(0f, scene.get(1, Scene.FILL + 12), "the gap shows what lies behind");
    assertEquals(10f, scene.get(1, Scene.RADIUS));
    assertEquals(0f, scene.get(1, Scene.RADIUS_TOP_RIGHT));
    assertEquals(10f, scene.get(1, Scene.RADIUS_BOTTOM_RIGHT));
    assertEquals(0f, scene.get(1, Scene.RADIUS_BOTTOM_LEFT));
  }

  @Test
  void refillMatchesAFreshSceneAndReusesItsBuffers() {
    Image image = Image.of(new Pixels(1, 1, new byte[] {(byte) 255, 0, 0, (byte) 255}));
    El large = el();
    large.place(0, 0, 200, 200);
    for (int i = 0; i < 10; i++) {
      El panel = el().clip().radius(4).fill(0xFF112233).border(1, 0xFF445566).arc(0.25f, 0.5f);
      panel.place(i * 10, 0, 20, 20);
      for (int j = 0; j < 7; j++) {
        El box = el().fill(0xFFABCDEF).border(2, 0xFF123456).radius(1, 2, 3, 4).arc(0.1f, 0.7f);
        box.place(0, 0, 10, 10);
        panel.child(box);
      }
      large.child(panel);
    }
    El picture = el().image(image);
    picture.place(0, 0, 10, 10);
    large.child(picture);

    El card = el().fill(0xFFFFFFFF).radius(6).shadow(new Shadow(0, 2, 8, 0, 0x40000000));
    El clipped = el().clip().radius(4).child(card);
    El small = el().fill(0xFF102030).child(clipped);
    small.place(0, 0, 100, 100);
    clipped.place(10, 10, 80, 80);
    card.place(10, 10, 40, 20);

    Atlas atlas = new Atlas();
    TextRendering rendering = TextRendering.platform();
    Scene scene = Scene.of(large, null, 0, atlas, rendering, 1.5f).imageMemory(4096);
    long dataAddress = scene.data().address();
    long clipsAddress = scene.clips().address();
    assertEquals(1, scene.images().size());

    assertSame(scene, scene.refill(small, card, 0xFF60A5FA, 1.5f));
    Scene fresh = Scene.of(small, card, 0xFF60A5FA, new Atlas(), rendering, 1.5f);

    assertEquals(fresh.count(), scene.count());
    assertEquals(fresh.clipCount(), scene.clipCount());
    assertEquals(-1L, scene.data().mismatch(fresh.data()), "data bytes match a fresh scene");
    assertEquals(-1L, scene.clips().mismatch(fresh.clips()), "clip bytes match a fresh scene");
    assertEquals(fresh.images(), scene.images());
    assertEquals(4096, scene.imageMemory());
    assertEquals(dataAddress, scene.data().address(), "instance buffer reused");
    assertEquals(clipsAddress, scene.clips().address(), "clip buffer reused");
  }

  @Test
  void shaderBackgroundMatchesFallbackOnCpuAndTracksFallbackCount() {
    Shader shader =
        new Shader("fn shade(position: vec2f, size: vec2f) -> vec4f { return vec4f(1.0); }");
    Background gradient = Background.linear(
        Len.percent(0), Len.percent(0), Len.percent(1), Len.percent(1), 0xD93B82F6, 0x80EC4899);
    Image tile = Image.of(new Pixels(2, 2, new byte[] {
      (byte) 255,
      0,
      0,
      (byte) 255,
      0,
      (byte) 255,
      0,
      (byte) 255,
      0,
      0,
      (byte) 255,
      (byte) 255,
      (byte) 255,
      (byte) 255,
      0,
      (byte) 255
    }));
    Background picture = Background.image(tile, Image.Fit.COVER);

    El withFallback = el().size(180, 60)
        .fill(0xFF0F172A)
        .children(
            el().absolute(6, 6)
                .size(50, 48)
                .radius(10)
                .fill(0xFF1E293B)
                .border(2, 0xFF94A3B8)
                .opacity(0.85f)
                .background(gradient),
            el().absolute(64, 6)
                .size(50, 48)
                .radius(8)
                .fill(0xFF1E293B)
                .border(1, 0xFF38BDF8)
                .background(picture),
            el().absolute(122, 6).size(24, 48).radius(6).fill(0xFF334155),
            el().absolute(150, 6).size(24, 48));
    El withShader = el().size(180, 60)
        .fill(0xFF0F172A)
        .children(
            el().absolute(6, 6)
                .size(50, 48)
                .radius(10)
                .fill(0xFF1E293B)
                .border(2, 0xFF94A3B8)
                .opacity(0.85f)
                .background(Background.shader(shader, new float[] {1f}, gradient)),
            el().absolute(64, 6)
                .size(50, 48)
                .radius(8)
                .fill(0xFF1E293B)
                .border(1, 0xFF38BDF8)
                .background(Background.shader(shader, null, picture)),
            el().absolute(122, 6)
                .size(24, 48)
                .radius(6)
                .fill(0xFF334155)
                .background(Background.shader(shader, null, null)),
            el().absolute(150, 6).size(24, 48).background(Background.shader(shader, null, null)));

    Flex.layout(withFallback, 180, 60);
    Flex.layout(withShader, 180, 60);
    Scene fallbackScene = Scene.of(withFallback, 1.25f);
    Scene shaderScene = Scene.of(withShader, 1.25f);

    assertEquals(4, shaderScene.shaders().size());
    int[] fallbacks = new int[4];
    int found = 0;
    for (int i = 0; i < shaderScene.count(); i++) {
      if (shaderScene.getInt(i, Scene.KIND) == Scene.SHADER) {
        assertEquals(found, shaderScene.getInt(i, Scene.SHADER_INDEX));
        fallbacks[found++] = shaderScene.getInt(i, Scene.SHADER_FALLBACK);
      }
    }
    assertArrayEquals(new int[] {2, 2, 1, 0}, fallbacks);

    Pixels expected = CpuRenderer.render(fallbackScene, 225, 75, 1.25f);
    Pixels actual = CpuRenderer.render(shaderScene, 225, 75, 1.25f);
    assertArrayEquals(expected.rgba(), actual.rgba());
  }

  @Test
  void backdropBlurValidatesRadiusAndEmitsBeforeShadowsAndFill() {
    assertThrows(IllegalArgumentException.class, () -> el().backdropBlur(-1));

    El card = el().fill(0x80FFFFFF)
        .radius(6, 4, 8, 2)
        .opacity(0.5f)
        .backdropBlur(12)
        .shadow(new Shadow(0, 2, 4, 0, 0x40000000));
    assertEquals(12f, card.backdropBlur());
    El root = el().fill(0xFF101010).opacity(0.8f).child(card);
    root.place(0, 0, 100, 80);
    card.place(10, 20, 40, 30);

    Scene scene = Scene.of(root);
    assertTrue(scene.hasBlur());
    assertEquals(4, scene.count(), "root, blur, shadow, card");
    assertEquals(Scene.RECT, scene.getInt(0, Scene.KIND));
    assertEquals(Scene.BLUR, scene.getInt(1, Scene.KIND));
    assertEquals(Scene.SHADOW, scene.getInt(2, Scene.KIND));
    assertEquals(Scene.RECT, scene.getInt(3, Scene.KIND));
    assertEquals(10f, scene.get(1, Scene.X));
    assertEquals(20f, scene.get(1, Scene.Y));
    assertEquals(40f, scene.get(1, Scene.WIDTH));
    assertEquals(30f, scene.get(1, Scene.HEIGHT));
    assertEquals(6f, scene.get(1, Scene.RADIUS));
    assertEquals(4f, scene.get(1, Scene.RADIUS_TOP_RIGHT));
    assertEquals(8f, scene.get(1, Scene.RADIUS_BOTTOM_RIGHT));
    assertEquals(2f, scene.get(1, Scene.RADIUS_BOTTOM_LEFT));
    assertEquals(6f, scene.get(1, Scene.SIGMA));
    assertEquals(0.4f, scene.get(1, Scene.FILL + 12), 1e-6f);

    // Refilling with a scene without blur resets hasBlur.
    El plain = el().fill(0xFF101010);
    plain.place(0, 0, 100, 80);
    scene.refill(plain, null, 0, Float.NaN);
    assertFalse(scene.hasBlur());
    assertEquals(1, scene.count());
  }
}
