package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.layout.Flex;
import com.rethinkj.ui.motion.Spring;
import com.rethinkj.ui.render.CpuRenderer;
import com.rethinkj.ui.render.Pixels;
import com.rethinkj.ui.render.Scene;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.Atlas;
import com.rethinkj.ui.text.Font;
import com.rethinkj.ui.text.GlyphRun;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Text drawn: glyph instances in the scene, the coverage correction, snapping to the pixel grid
 * and stored images. Every image pins {@link TextRendering#LINUX}. Skipped without FreeType and
 * HarfBuzz.
 */
class TextRenderTest {

  private static final TextRendering PINNED = TextRendering.LINUX;
  private static final String SANS_SAMPLE = Examples.SANS_SAMPLE;

  @BeforeEach
  void needsTheTextLibraries() {
    TextLibraries.assumeLoaded();
  }

  @Test
  void elevenToFourteenPixelsInBothFontsOnLightAndDark() {
    for (int scale = 1; scale <= 2; scale++) {
      Headless.Frame frame = Headless.render(Examples.textSizes(), 720, 176, scale, PINNED);
      Golden.assertMatches("text-sizes-" + scale + "x", frame.pixels(), frame.tree());
    }
  }

  /** See {@link Examples#grayOnLight}. */
  @Test
  void grayTextOnALightBackground() {
    Headless.Frame frame = Headless.render(Examples.grayOnLight(), 480, 104, 2, PINNED);
    Golden.assertMatches("text-gray-on-light", frame.pixels(), frame.tree());
  }

  @Test
  void textInAScrollAreaIsClippedByItsRoundedEdge() {
    App<Object> app = new App<>(new Object(), s -> Examples.scrolledText());
    app.textRendering(PINNED);
    app.resize(200, 90, 2);
    app.frame();
    app.wheel(100, 45, 0, 13.25f);
    app.frame();
    Headless.Frame frame = app.render();
    Golden.assertMatches("text-scrolled", frame.pixels(), frame.tree());
    Scene scene = app.scene();
    int glyphs = 0;
    for (int i = 0; i < scene.count(); i++) {
      if (scene.getInt(i, Scene.KIND) == Scene.GLYPH) {
        glyphs++;
        assertEquals(1, scene.getInt(i, Scene.CLIP), "clipped by the list");
        assertTrue(scene.get(i, Scene.Y) < 80 && scene.get(i, Scene.Y) > 0);
      }
    }
    assertTrue(glyphs > 30 && glyphs < 8 * 27, glyphs + ": the rows out of sight are left out");
  }

  @Test
  void textUnderOpacity() {
    Headless.Frame frame = Headless.render(Examples.textOpacity(), 336, 76, 2, PINNED);
    Golden.assertMatches("text-opacity", frame.pixels(), frame.tree());
  }

  /** See {@link Examples#alignedText}. */
  @Test
  void linesAlignInTheirBoxes() {
    Headless.Frame frame = Headless.render(Examples.alignedText(), 360, 172, 1, PINNED);
    Golden.assertMatches("text-align-1x", frame.pixels(), frame.tree());
  }

  /** See {@link Examples#alignedFields}. */
  @Test
  void wrappingFieldsAlignRowsSelectionMarksAndRanges() throws IOException {
    App<Object> app = new App<>(new Object(), s -> Examples.alignedFields());
    app.textRendering(PINNED);
    Script.run("""
        size 356 76 scale 2
        frame
        press #center clicks 2
        move #end-link
        frame""", app, Path.of("target/field-text-align"));
    Headless.Frame frame = app.render();
    Golden.assertMatches("field-text-align", frame.pixels(), frame.tree());
  }

  /** See {@link Examples#ellipsisText}. */
  @Test
  void aLineTooWideForItsBoxEndsInAnEllipsis() {
    El root = Examples.ellipsisText();
    Headless.Frame frame = Headless.render(root, 360, 236, 1, PINNED);
    Golden.assertMatches("text-ellipsis-1x", frame.pixels(), frame.tree());
    List<El> texts = new ArrayList<>();
    collectTexts(root, texts);
    assertEquals(22, texts.size());
    for (El text : texts) {
      Text t = text.text();
      boolean fits = t.string().equals("Köln");
      assertEquals(!fits, t.shortened(), t.string() + " in " + text.width());
      Text.Line line = t.lines().getFirst();
      // A box narrower than the ellipsis holds an empty line: nothing draws outside it.
      assertTrue(line.width() <= text.width() + 0.01f, line.width() + " in " + text.width());
    }
    assertTrue(frame.tree().contains(TreeDumper.quote(Examples.SANS_SAMPLE)), "the whole string");
  }

  @Test
  void aLineDropsTheSpacesBeforeAnEllipsisEvenWhenItHasToBackUp() {
    // In Inter Bold the prefix through the period plus the ellipsis measures 33 pixels when
    // shaped separately, 33.25 together. Dropping the period leaves two more spaces to strip.
    El label = El.text("e\u0301  .   Pending").font(Font.sansBold()).ellipsis().minSize(0, 0);
    Headless.render(row().w(33).child(label), 48, 20, 1, PINNED);
    GlyphRun run = label.text().lines().getFirst().glyphs();
    assertEquals(2, run.count());
    assertEquals(2, run.cluster(1), "the ellipsis follows the whole grapheme");
    assertEquals(Font.sansBold().shape(Text.ELLIPSIS, 14, 1).glyph(0), run.glyph(1));
  }

  @Test
  void aBoxTooNarrowForTheEllipsisShowsNothingOfItsText() {
    El text = El.text("Window title").ellipsis().underline(0, 1).minSize(0, 0);
    Headless.render(row().w(0).child(text), 40, 20, 1, PINNED);
    assertEquals(0, text.width());
    assertEquals(0, text.text().lines().getFirst().width());
    assertNull(text.text().composition(), "no underline either");
  }

  @Test
  void anUnderlineCoversOnlyWhatTheEllipsisLeaves() {
    El cut = El.text("Window title").ellipsis().underline(9, 10).minSize(0, 0);
    // "AV" kerns so tight that the cut "V" starts left of where "A…" puts the ellipsis.
    El kerned = El.text("AVery long title").ellipsis().underline(1, 2).minSize(0, 0);
    // A partly cut range ends where the shortened line puts the ellipsis, though "AV" kerns
    // tighter than "A…", and "W…" tighter than "Wi".
    List<El> partly = List.of(
        El.text("AVery long title").ellipsis().underline(0, 2).minSize(0, 0),
        El.text("Window title").ellipsis().underline(0, 12).minSize(0, 0));
    Headless.render(
        col()
            .children(
                row().w(40).child(cut),
                row().w(26).child(kerned),
                row().w(26).child(partly.get(0)),
                row().w(26).child(partly.get(1))),
        60,
        80,
        1,
        PINNED);
    assertNull(cut.text().composition(), "the cut characters show no underline");
    assertNull(kerned.text().composition(), "nor does a cut character the ellipsis kerns with");
    for (El text : partly) {
      GlyphRun glyphs = text.text().lines().getFirst().glyphs();
      Text.Box line = text.text().composition();
      assertEquals(0, line.x());
      assertEquals(
          glyphs.pen(glyphs.count() - 1),
          line.x() + line.width(),
          text.text().string() + " ends at the last character shown");
    }
  }

  private static void collectTexts(El el, List<El> into) {
    if (el.text() != null) {
      into.add(el);
    }
    el.children().forEach(child -> collectTexts(child, into));
  }

  /** See {@link Examples#fallbackText}. */
  @Test
  void fallbackFontsDrawWhatTheFontLacks() {
    Headless.Frame frame = Headless.render(Examples.fallbackText(), 360, 128, 1, PINNED);
    Golden.assertMatches("fallback-1x", frame.pixels(), frame.tree());
  }

  /**
   * A field in the fonts of {@link Examples#fallbackChain}: Inter, JetBrains Mono, Thai and
   * Hebrew, with a selection from Inter into JetBrains Mono and the caret after it.
   */
  @Test
  void aFieldWithFallbackFontsSelectsAcrossThem() throws IOException {
    App<Examples.Form> app = new App<>(new Examples.Form(), Examples::fallbackField);
    app.textRendering(PINNED);
    Script.run(
        "size 240 80 scale 2\nframe\n" + Examples.FALLBACK_FIELD + "frame\n",
        app,
        Path.of("target/fallback-field"));
    Headless.Frame frame = app.render();
    Golden.assertMatches("fallback-field", frame.pixels(), frame.tree());
  }

  /**
   * Color emoji from a COLR version 0 font next to normal text (with text color and element
   * opacity) and in a field with a selection over them.
   */
  @Test
  void colorEmojiDrawInColorBesideTextAndUnderSelection() throws IOException {
    App<Examples.Form> app = new App<>(new Examples.Form(), Examples::colorEmoji);
    app.textRendering(PINNED);
    Script.run(
        "size 280 112 scale 2\nframe\n" + Examples.COLOR_EMOJI_SCRIPT + "frame\n",
        app,
        Path.of("target/color-emoji"));
    Headless.Frame frame = app.render();
    Golden.assertMatches("color-emoji", frame.pixels(), frame.tree());
  }

  /** Color emoji from a CBDT bitmap font scaled beside normal text, colored text and opacity. */
  @Test
  void cbdtColorEmojiDrawInColorBesideText() {
    Headless.Frame frame = Headless.render(Examples.cbdtColorEmoji(), 280, 92, 2, PINNED);
    Golden.assertMatches("color-emoji-cbdt", frame.pixels(), frame.tree());
  }

  // ---- the coverage correction against blending in gamma space ------------------------------

  /**
   * Blending in linear light makes dark text on a light background thinner and light text on a
   * dark one heavier than blending the sRGB values, which is what text is designed for and what
   * platforms do. The correction pulls the ink back towards gamma space. Ink is the sum over the
   * pixels of how far each moved from the background towards the text color, in sRGB values: in
   * gamma space that is exactly the summed coverage. Eight lines of Inter and JetBrains Mono at 11
   * to 14 pixels, scale 1.
   *
   * <p>The correction is an exponent on the coverage, the same at every contrast. For black and
   * white, where linear and gamma-space blending differ most, it comes within 2 % (measured: dark
   * on light 0.983, light on dark 0.990, against 0.736 and 1.232 without it), so 5 % is allowed.
   * As the contrast falls, the two ways of blending draw closer while the correction stays, so
   * gray text ends up heavier than in gamma space: #999999 on white 1.149 (#6B6B6B 1.10, #AAAAAA
   * 1.16). That is the side the rule prefers; corrected by the text color alone, as light text,
   * it would lose 29 % (0.709). So gray on light may be up to 20 % heavier, not lighter, and has
   * to be nearer than that wrong correction.
   */
  @Test
  void theCorrectedInkIsCloseToGammaSpaceBlending() {
    TextRendering linear = new TextRendering(TextRendering.Hinting.NONE, 1, 1);
    double darkOnLight = inkRatio(0xFF1A1A1A, 0xFFFFFFFF, PINNED, 0);
    assertEquals(1, darkOnLight, 0.05, "dark on light");
    assertEquals(0.74, inkRatio(0xFF1A1A1A, 0xFFFFFFFF, linear, 0), 0.05, "without correction");

    double lightOnDark = inkRatio(0xFFDCDCDC, 0xFF1E1F22, PINNED, 0);
    assertEquals(1.06, lightOnDark, 0.05, "light on dark (gamma 1.5)");
    assertEquals(1.23, inkRatio(0xFFDCDCDC, 0xFF1E1F22, linear, 0), 0.05, "without correction");

    double grayOnLight = inkRatio(0xFF999999, 0xFFFFFFFF, PINNED, 0);
    double thinned = inkRatio(0xFF999999, 0xFFFFFFFF, PINNED, 0xFF000000); // told it is on black
    assertTrue(grayOnLight >= 1 && grayOnLight < 1.25, "gray on light: " + grayOnLight);
    assertTrue(Math.abs(thinned - 1) > grayOnLight - 1, "thinned: " + thinned);
  }

  /**
   * The ink of rendered text divided by that of the same glyphs blended in gamma space.
   *
   * @param told the background to state with {@code textBackground}, or 0
   */
  private static double inkRatio(int text, int background, TextRendering rendering, int told) {
    El root = col().w(320).h(150).padding(4).fill(background);
    for (Font font : new Font[] {Font.sans(), Font.mono()}) {
      for (int size = 11; size <= 14; size++) {
        root.child(El.text(SANS_SAMPLE).font(font).fontSize(size).color(text).textBackground(told));
      }
    }
    El.scaleText(root, 1);
    Flex.layout(root, 320, 150);
    Scene scene = Scene.of(root, null, 0, new Atlas(), rendering);
    Pixels pixels = CpuRenderer.render(scene, 320, 150, 1);

    double bg = (background & 0xFF) / 255.0;
    double fg = (text & 0xFF) / 255.0;
    double[] gamma = new double[320 * 150];
    Arrays.fill(gamma, bg);
    for (int i = 0; i < scene.count(); i++) {
      if (scene.getInt(i, Scene.KIND) != Scene.GLYPH) {
        continue;
      }
      Atlas.Page page = scene.pages().get(scene.getInt(i, Scene.PAGE));
      int atlas = scene.getInt(i, Scene.ATLAS);
      int size = scene.getInt(i, Scene.ATLAS_SIZE);
      int left = Math.round(scene.get(i, Scene.X));
      int top = Math.round(scene.get(i, Scene.Y));
      for (int y = 0; y < size >>> 16; y++) {
        for (int x = 0; x < (size & 0xFFFF); x++) {
          double a = page.coverage((atlas & 0xFFFF) + x, (atlas >>> 16) + y) / 255.0;
          int at = (top + y) * 320 + left + x;
          gamma[at] += (fg - gamma[at]) * a;
        }
      }
    }
    double rendered = 0;
    double reference = 0;
    for (int y = 0; y < 150; y++) {
      for (int x = 0; x < 320; x++) {
        rendered += ((pixels.argb(x, y) & 0xFF) / 255.0 - bg) / (fg - bg);
        reference += (gamma[y * 320 + x] - bg) / (fg - bg);
      }
    }
    return rendered / reference;
  }

  // ---- the scene -----------------------------------------------------------------------------

  @Test
  void glyphsAreInstancesBetweenTheBoxesInTreeOrder() {
    El label = El.text("Hi").color(0x80FFFFFF);
    El root = row()
        .padding(4)
        .fill(0xFF000000)
        .children(el().size(10, 10).fill(0xFFFF0000), label, el().size(10, 10).fill(0xFF00FF00));
    Headless.render(root, 100, 30, 2, PINNED);
    Scene scene = Scene.of(root, null, 0, new Atlas(), PINNED);
    assertEquals(5, scene.count(), "three boxes and two glyphs");
    int[] kinds = new int[5];
    for (int i = 0; i < 5; i++) {
      kinds[i] = scene.getInt(i, Scene.KIND);
    }
    assertArrayEquals(new int[] {0, 0, 1, 1, 0}, kinds);
    assertEquals(0f, scene.get(0, Scene.KIND), "0 is also the float 0 of a rectangle");
    int h = 2;
    float x = scene.get(h, Scene.X);
    float y = scene.get(h, Scene.Y);
    assertEquals(Math.rint(x * 2), x * 2, "on whole physical pixels");
    assertEquals(Math.rint(y * 2), y * 2);
    int size = scene.getInt(h, Scene.ATLAS_SIZE);
    assertEquals(scene.get(h, Scene.WIDTH) * 2, size & 0xFFFF);
    assertEquals(scene.get(h, Scene.HEIGHT) * 2, size >>> 16);
    assertTrue(x >= label.x() - 1 && x < label.x() + 2, "H starts at the label: " + x);
    assertEquals(0, scene.getInt(h, Scene.PAGE));
    assertEquals(1, scene.pages().size());
    assertEquals(128 / 255f, scene.get(h, Scene.COLOR), "white, premultiplied by its alpha");
    assertEquals(128 / 255f, scene.get(h, Scene.COLOR + 12));
    assertEquals(1, scene.get(h, Scene.LIGHT_SHARE), "lighter than the black around it");
    assertEquals(2.0f, scene.get(h, Scene.DARK_GAMMA));
    assertEquals(1.5f, scene.get(h, Scene.LIGHT_GAMMA));
    Scene windows = Scene.of(root, null, 0, new Atlas(), TextRendering.WINDOWS);
    assertEquals(2.0f, windows.get(h, Scene.DARK_GAMMA));
    assertEquals(1.5f, windows.get(h, Scene.LIGHT_GAMMA));
  }

  @Test
  void theCorrectionFollowsTheBackgroundOrElseTheBiasedRule() {
    assertEquals(0, share(el().fill(0xFFFFFFFF), 0xFF999999), "gray on white thickens");
    assertEquals(1, share(el().fill(0xFF1E1F22), 0xFF999999), "gray on near black thins");
    assertEquals(
        1,
        share(el().fill(0xFF000000).child(el().fill(0x40FFFFFF)), 0xFFA0A0A0),
        "a quarter of white over black is still darker than the text");
    assertEquals(0, share(el().fill(0xFF000000).child(el().fill(0xC0FFFFFF)), 0xFFA0A0A0));
    // Unknown: an empty root, or a fill that is translucent over it.
    assertEquals(0, share(el(), 0xFF000000));
    assertEquals(0, share(el(), 0xFF808080), "L* 53.6, below 60: thickened");
    assertEquals(0.161f, share(el(), 0xFF999999), 0.001f, "L* 63.2: mostly thickened");
    assertEquals(0.481f, share(el(), 0xFFAAAAAA), 0.001f, "L* 69.6: half and half");
    assertEquals(1, share(el(), 0xFFDCDCDC), "L* 87.8, above 80: thinned");
    assertEquals(0.161f, share(el().fill(0x80FFFFFF), 0xFF999999), 0.001f);
    assertEquals(0.161f, share(el().fill(0xFFFFFFFF).opacity(0.99f), 0xFF999999), 0.001f);
    // A fill cut to an arc: none of it behind the text, or a part not known.
    assertEquals(
        0, share(el().fill(0xFFFFFFFF).child(el().fill(0xFF000000).arc(0, 0)), 0xFF999999));
    assertEquals(
        0.161f,
        share(el().fill(0xFFFFFFFF).child(el().fill(0xFF000000).arc(0, 0.5f)), 0xFF999999),
        0.001f);
    // Stated.
    El told = el();
    assertEquals(0, share(told, El.text("Hi").color(0xFFDCDCDC).textBackground(0xFFFFFFFF)));
  }

  private static float share(El parent, int color) {
    return share(parent, El.text("Hi").color(color));
  }

  private static float share(El parent, El text) {
    El innermost = parent;
    while (!innermost.children().isEmpty()) {
      innermost = innermost.children().getFirst();
    }
    innermost.child(text);
    Headless.render(parent, 50, 30, 1, PINNED);
    Scene scene = Scene.of(parent, null, 0, new Atlas(), PINNED);
    for (int i = 0; i < scene.count(); i++) {
      if (scene.getInt(i, Scene.KIND) == Scene.GLYPH) {
        return scene.get(i, Scene.LIGHT_SHARE);
      }
    }
    throw new AssertionError("no glyph");
  }

  // ---- the pixel grid ------------------------------------------------------------------------

  /** A box between pixels, as during a movement or scrolled, draws its text as if it were on one. */
  @Test
  void textInABoxAtAFractionalPositionIsDrawnFromTheSameBitmaps() {
    for (float scale : new float[] {1, 1.25f, 2}) {
      // Quarter physical pixels horizontally at every scale, whole pixels vertically.
      float snappedX = Math.round(10.3f * scale * 4) / (scale * 4);
      float snappedY = Math.round(5.6f * scale) / scale;
      Pixels between = textAt(10.3f, 5.6f, scale);
      Pixels on = textAt(snappedX, snappedY, scale);
      assertArrayEquals(on.rgba(), between.rgba(), "at scale " + scale);
      assertNotEquals(0, ink(on), "something is drawn");
    }
  }

  private static int ink(Pixels pixels) {
    int sum = 0;
    for (int i = 3; i < pixels.rgba().length; i += 4) {
      sum += pixels.rgba()[i] & 0xFF;
    }
    return sum;
  }

  private static Pixels textAt(float x, float y, float scale) {
    El box = el().child(El.text("Größe 1,25").color(0xFF000000));
    El root = el().child(box);
    El.scaleText(root, scale);
    Flex.layout(root, 120, 40);
    box.place(x, y, box.width(), box.height());
    Scene scene = Scene.of(root, null, 0, new Atlas(), PINNED);
    return CpuRenderer.render(scene, Math.round(120 * scale), Math.round(40 * scale), scale);
  }

  // ---- motion --------------------------------------------------------------------------------

  @Test
  void theColorOfTextSpringsAndLeavingTextFadesOut() {
    boolean[] on = {false};
    App<boolean[]> app = new App<>(on, s -> {
      El root = col()
          .fill(0xFF000000)
          .child(El.text("Status")
              .key("status")
              .motion(Spring.SNAP)
              .color(s[0] ? 0xFFFFFFFF : 0xFF808080));
      if (!s[0]) {
        root.child(El.text("Bye").key("bye").motion(Spring.SNAP).color(0xFFFFFFFF));
      }
      return root;
    });
    app.textRendering(PINNED);
    app.resize(100, 40, 1);
    app.frame();
    on[0] = true;
    app.focusRing(0); // a change that rebuilds the view
    app.frame();
    app.advance(0.05);
    app.frame();
    El status = app.tree().children().getFirst();
    int gray = status.text().color() & 0xFF;
    assertTrue(gray > 0x80 && gray < 0xFF, "between gray and white: " + gray);
    El bye = app.tree().children().get(1);
    assertTrue(bye.isExiting());
    Scene scene = app.scene();
    float alpha = 0;
    for (int i = 0; i < scene.count(); i++) {
      if (scene.getInt(i, Scene.KIND) == Scene.GLYPH) {
        alpha = scene.get(i, Scene.COLOR + 12); // the last glyph is one of "Bye"
      }
    }
    assertTrue(alpha > 0 && alpha < 1, "fading: " + alpha);
    app.advance(1);
    app.frame();
    assertEquals(0xFFFFFFFF, status.text().color());
    assertEquals(1, app.tree().children().size(), "gone");
  }
}
