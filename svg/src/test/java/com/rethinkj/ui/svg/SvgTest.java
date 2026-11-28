package com.rethinkj.ui.svg;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Headless;
import com.rethinkj.ui.Vector;
import com.rethinkj.ui.layout.Flex;
import com.rethinkj.ui.render.CpuRenderer;
import com.rethinkj.ui.render.Pixels;
import com.rethinkj.ui.render.Scene;
import com.rethinkj.ui.text.Atlas;
import com.rethinkj.ui.text.TextRendering;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Pure-Java SVG parsing, rasterization and headless Vector rendering tests (no native libraries). */
class SvgTest {

  // Lucide-style stroke icon with circle, line, arc, round caps/joins and currentColor.
  private static final String SEARCH_ICON = """
      <svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24"
           fill="none" stroke="currentColor" stroke-width="2"
           stroke-linecap="round" stroke-linejoin="round">
        <circle cx="11" cy="11" r="8"/>
        <path d="m21 21-4.3-4.3"/>
      </svg>
      """;

  // Lucide-style alert icon with compact arc flags (`a2 2 0 00...`) and zero-length dot (`h.01`).
  private static final String ALERT_ICON = """
      <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none"
           stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
        <path d="m21.73 18-8-14a2 2 0 00-3.48 0l-8 14A2 2 0 004 21h16a2 2 0 001.73-3"/>
        <path d="M12 9v4"/>
        <path d="M12 17h.01"/>
      </svg>
      """;

  // Filled icon with explicit hardcoded color (no currentColor).
  private static final String FIXED_COLOR_STAR = """
      <svg viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg">
        <polygon points="12,2 15,9 22,9 16.5,14 18.5,21 12,17 5.5,21 7.5,14 2,9 9,9"
                 fill="#F59E0B"/>
      </svg>
      """;

  @Test
  void strokeIconUsesCurrentColorAndRendersHeadlessAtAnyScale() {
    Svg search = Svg.parse(SEARCH_ICON);
    assertEquals(24f, search.width());
    assertEquals(24f, search.height());
    assertTrue(search.usesCurrentColor());

    // Render on black background at 1x and 2x without native libraries.
    int accent = Colors.rgb(0x38BDF8);
    Headless.Frame frame1x = Headless.render(
        col()
            .fill(Colors.BLACK)
            .child(El.vector(search).size(24, 24).color(accent).label("search")),
        24,
        24,
        1);
    Headless.Frame frame2x = Headless.render(
        col()
            .fill(Colors.BLACK)
            .child(El.vector(search).size(24, 24).color(accent).label("search")),
        24,
        24,
        2);

    assertTrue(frame1x.tree().contains("vector role=img label=\"search\""), frame1x.tree());
    // Center of the magnifying glass (11,11) is hollow; ring at (11,3) and handle at (19,19) are
    // lit.
    assertEquals(Colors.BLACK, frame1x.pixels().argb(11, 11));
    assertTrue(blueChannel(frame1x.pixels().argb(11, 3)) > 200, "top of ring");
    assertTrue(blueChannel(frame1x.pixels().argb(19, 19)) > 180, "handle");
    // 2x frame has 48x48 physical pixels and sharp ring at (22, 6).
    assertEquals(48, frame2x.pixels().width());
    assertEquals(Colors.BLACK, frame2x.pixels().argb(22, 22));
    assertTrue(blueChannel(frame2x.pixels().argb(22, 6)) > 220, "top of ring at 2x");
  }

  @Test
  void compactArcFlagsAndZeroLengthDotRender() {
    Svg alert = Svg.parse(ALERT_ICON.getBytes(StandardCharsets.UTF_8));
    Pixels px = alert.rasterize(48, 48, Colors.WHITE);
    // Exclamation stem around (24, 22) and dot around (24, 34) should both be lit; hollow inside
    // left.
    assertTrue((px.argb(24, 22) >>> 24) > 200, "exclamation stem");
    assertTrue((px.argb(24, 34) >>> 24) > 200, "exclamation dot");
    assertEquals(0, px.argb(16, 30) >>> 24, "hollow interior");
  }

  @Test
  void fixedColorAndMonochromeMode() {
    Svg star = Svg.parse(FIXED_COLOR_STAR);
    assertFalse(star.usesCurrentColor());
    // Passing blue as currentColor does not change the amber star.
    Pixels amber = star.rasterize(32, 32, Colors.rgb(0x2563EB));
    int center = amber.argb(16, 16);
    assertEquals(0xFF, center >>> 24);
    assertTrue(redChannel(center) > 220 && blueChannel(center) < 40, Integer.toHexString(center));

    // monochrome() converts all painted shapes to currentColor.
    Svg mono = star.monochrome();
    assertTrue(mono.usesCurrentColor());
    Pixels blue = mono.rasterize(32, 32, Colors.rgb(0x2563EB));
    int monoCenter = blue.argb(16, 16);
    assertEquals(0xFF, monoCenter >>> 24);
    assertTrue(
        blueChannel(monoCenter) > 200 && redChannel(monoCenter) < 60,
        Integer.toHexString(monoCenter));
  }

  @Test
  void monochromeKeepsPaintAlphaAndRasterStretchesToTheRequestedSize() {
    Svg svg = Svg.parse("""
        <svg viewBox="0 0 2 1">
          <rect width="1" height="1" fill="#00000080"/>
          <rect x="1" width="1" height="1" fill="transparent"/>
        </svg>""");
    Pixels mono = svg.monochrome().rasterize(2, 1, Colors.rgb(0x2563EB));
    assertEquals(128, mono.argb(0, 0) >>> 24, "half transparent stays half transparent");
    assertEquals(0, mono.argb(1, 0) >>> 24, "transparent stays transparent");

    Pixels stretched = Svg.parse("<svg viewBox=\"0 0 1 1\"><rect width=\"1\" height=\"1\"/></svg>")
        .rasterize(4, 2);
    assertEquals(0xFF000000, stretched.argb(0, 0), "no side margin when stretched");
    assertEquals(0xFF000000, stretched.argb(3, 1));

    Pixels moved = Svg.parse("""
        <svg width="4" height="2" viewBox="0 0 2 1" transform="translate(2 0)">
          <rect width="1" height="1"/>
        </svg>""").rasterize(4, 2);
    assertEquals(0, moved.argb(0, 0) >>> 24, "the root's transform is in viewport units");
    assertEquals(0xFF000000, moved.argb(3, 1));
  }

  @Test
  void evenOddCutoutClipPathDefsUseTransformsAndGradients() {
    String svgXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <!-- complex icon features -->
        <svg viewBox="0 0 32 32" xmlns="http://www.w3.org/2000/svg">
          <defs>
            <linearGradient id="grad" x1="0%" y1="0%" x2="100%" y2="0%">
              <stop offset="0%" stop-color="#FF0000"/>
              <stop offset="100%" stop-color="#0000FF"/>
            </linearGradient>
            <clipPath id="leftHalf">
              <rect x="0" y="0" width="16" height="32"/>
            </clipPath>
            <circle id="dot" cx="24" cy="24" r="4"/>
          </defs>
          <rect x="0" y="0" width="32" height="12" fill="url(#grad)"/>
          <path d="M4,14 H28 V30 H4 Z M10,18 H22 V26 H10 Z" fill="#00FF00" fill-rule="evenodd" clip-path="url(#leftHalf)"/>
          <g transform="translate(0, -10)" opacity="0.5">
            <use href="#dot" fill="#FFFFFF"/>
          </g>
        </svg>
        """;
    Svg svg = Svg.parse(svgXml);
    Pixels px = svg.rasterize(32, 32);

    // Linear gradient: red on left, blue on right, blended in the middle.
    int leftGrad = px.argb(0, 6);
    int midGrad = px.argb(16, 6);
    int rightGrad = px.argb(31, 6);
    assertTrue(redChannel(leftGrad) > 240 && blueChannel(leftGrad) < 45, "gradient left");
    // Stops interpolate in sRGB, as in a browser: red to blue is purple (128, 0, 128) halfway.
    assertTrue(
        Math.abs(redChannel(midGrad) - 128) < 16 && Math.abs(blueChannel(midGrad) - 128) < 16,
        "gradient middle " + Integer.toHexString(midGrad));
    assertTrue(blueChannel(rightGrad) > 240 && redChannel(rightGrad) < 45, "gradient right");

    // Even-odd cutout + clipPath: green at (6, 22), hole at (12, 22), clipped out at (26, 22).
    assertTrue(greenChannel(px.argb(6, 22)) > 220, "green ring inside clip");
    assertEquals(0, px.argb(12, 22) >>> 24, "evenodd cutout hole");
    assertEquals(0, px.argb(26, 22) >>> 24, "clipped right half");

    // <use href="#dot"> translated by (0, -10) -> centered at (24, 14) with 50% opacity.
    int dotAlpha = px.argb(24, 14) >>> 24;
    assertTrue(dotAlpha > 110 && dotAlpha < 145, "translucent used dot alpha=" + dotAlpha);
  }

  @Test
  void atlasCachesRasterizedVectorsAcrossFrames() {
    AtomicInteger calls = new AtomicInteger();
    Vector fixed = new Vector() {
      @Override
      public float width() {
        return 16;
      }

      @Override
      public float height() {
        return 16;
      }

      @Override
      public Pixels rasterize(int width, int height, int currentColor) {
        calls.incrementAndGet();
        byte[] rgba = new byte[width * height * 4];
        for (int i = 0; i < rgba.length; i += 4) {
          rgba[i] = (byte) 0xFF;
          rgba[i + 3] = (byte) 0xFF;
        }
        return new Pixels(width, height, rgba);
      }
    };

    Atlas atlas = new Atlas();
    El tree = row()
        .children(
            El.vector(fixed).color(Colors.rgb(0xFF0000)),
            El.vector(fixed).color(Colors.rgb(0x00FF00)));
    Flex.layout(tree, 64, 32);
    Scene scene = Scene.of(tree, null, 0, atlas, TextRendering.LINUX, 2);
    CpuRenderer.render(scene, 128, 64, 2);
    // Fixed-color vector shares one cache entry regardless of element color.
    assertEquals(1, calls.get());
    // Refilling on the next frame reuses the cached atlas slot.
    scene.refill(tree, null, 0, 2);
    assertEquals(1, calls.get());
  }

  @Test
  void styleElementSelectorsCascadeBySpecificityAndInlineOverride() {
    String illustratorStyle = """
        <svg viewBox="0 0 32 32" xmlns="http://www.w3.org/2000/svg">
          <defs>
            <style><![CDATA[
              /* Illustrator-style class rules */
              rect { fill: #222222; }
              .cls-1, .cls-2 { fill: #EF4444; }
              rect.cls-1 { fill: #3B82F6; }
              #special { fill: #10B981; }
              .group > .inner { fill: #F59E0B; }
              .group circle { fill: #A855F7; }
            ]]></style>
          </defs>
          <rect class="cls-1" x="0" y="0" width="8" height="16" fill="#000000"/>
          <rect class="cls-2" x="8" y="0" width="8" height="16"/>
          <rect id="special" class="cls-1" x="16" y="0" width="8" height="16"/>
          <rect class="cls-1" x="24" y="0" width="8" height="16" style="fill: #FFFFFF;"/>
          <g class="group">
            <rect class="inner" x="0" y="16" width="16" height="16"/>
            <g><circle cx="24" cy="24" r="6"/></g>
          </g>
        </svg>
        """;
    Pixels px = Svg.parse(illustratorStyle).rasterize(32, 32);
    // rect.cls-1 (0,1,1) beats .cls-1 (0,1,0) and presentation attr fill="#000000" -> blue
    // (#3B82F6)
    assertEquals(0xFF3B82F6, px.argb(4, 8), "compound selector beats class and attr");
    // .cls-2 beats rect -> red (#EF4444)
    assertEquals(0xFFEF4444, px.argb(12, 8), "comma-separated class rule");
    // #special (1,0,0) beats rect.cls-1 (0,1,1) -> green (#10B981)
    assertEquals(0xFF10B981, px.argb(20, 8), "id selector beats compound class");
    // inline style beats stylesheet -> white (#FFFFFF)
    assertEquals(0xFFFFFFFF, px.argb(28, 8), "inline style beats stylesheet");
    // direct child .group > .inner -> amber (#F59E0B)
    assertEquals(0xFFF59E0B, px.argb(8, 24), "child combinator");
    // descendant .group circle -> purple (#A855F7)
    assertEquals(0xFFA855F7, px.argb(24, 24), "descendant combinator");
  }

  @Test
  void rejectsInvalidSvgInput() {
    assertThrows(IllegalArgumentException.class, () -> Svg.parse(""));
    assertThrows(IllegalArgumentException.class, () -> Svg.parse("<html></html>"));
    assertThrows(IllegalArgumentException.class, () -> Svg.parse("<svg></svg>"));
    assertThrows(IllegalArgumentException.class, () -> Svg.parse("<svg viewBox='0 0 10 10'>"));
  }

  private static int redChannel(int argb) {
    return (argb >>> 16) & 0xFF;
  }

  private static int greenChannel(int argb) {
    return (argb >>> 8) & 0xFF;
  }

  private static int blueChannel(int argb) {
    return argb & 0xFF;
  }
}
