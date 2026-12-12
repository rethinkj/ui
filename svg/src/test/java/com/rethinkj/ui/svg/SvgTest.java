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
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.Atlas;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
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
  void monochromeKeepsGradientAlphaRamp() {
    Svg svg = Svg.parse("""
        <svg viewBox="0 0 16 24" xmlns="http://www.w3.org/2000/svg">
          <defs>
            <linearGradient id="lin" x1="0%" y1="0%" x2="100%" y2="0%">
              <stop offset="0%" stop-color="#FF0000"/>
              <stop offset="100%" stop-color="#00FF00" stop-opacity="0"/>
            </linearGradient>
            <radialGradient id="rad" cx="50%" cy="50%" r="50%">
              <stop offset="0%" stop-color="#FF0000"/>
              <stop offset="100%" stop-color="#FF000000"/>
            </radialGradient>
          </defs>
          <rect x="0" y="0" width="16" height="4" fill="url(#lin)"/>
          <rect x="0" y="12" width="12" height="12" fill="url(#rad)"/>
        </svg>""");
    int tint = Colors.rgb(0x2563EB);
    Pixels px = svg.monochrome().rasterize(16, 24, tint);

    // stop-opacity: blue throughout, alpha fades from opaque on the left to ~0 on the right.
    int fillLeft = px.argb(0, 2);
    int fillMid = px.argb(8, 2);
    int fillRight = px.argb(15, 2);
    assertTrue((fillLeft >>> 24) > 240, "linear fill left opaque: " + (fillLeft >>> 24));
    assertTrue(
        (fillMid >>> 24) > 100 && (fillMid >>> 24) < 150,
        "linear fill mid translucent: " + (fillMid >>> 24));
    assertTrue(
        (fillRight >>> 24) < 20, "linear fill right near transparent: " + (fillRight >>> 24));
    assertEquals(tint & 0x00FFFFFF, fillLeft & 0x00FFFFFF, "linear fill left uses currentColor");
    assertEquals(tint & 0x00FFFFFF, fillMid & 0x00FFFFFF, "linear fill mid uses currentColor");

    // A stop color with alpha: blue center fading to a transparent corner.
    int radCenter = px.argb(6, 18);
    int radMid = px.argb(3, 18);
    int radCorner = px.argb(0, 12);
    assertTrue((radCenter >>> 24) > 200, "radial center near opaque: " + (radCenter >>> 24));
    assertTrue(
        (radMid >>> 24) > 120 && (radMid >>> 24) < 180,
        "radial mid translucent: " + (radMid >>> 24));
    assertEquals(0, radCorner >>> 24, "radial corner transparent");
    assertEquals(tint & 0x00FFFFFF, radCenter & 0x00FFFFFF, "radial center uses currentColor");
    assertEquals(tint & 0x00FFFFFF, radMid & 0x00FFFFFF, "radial mid uses currentColor");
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
  void symbolUseMapsViewBoxClipsViewportAndSkipsBareSymbols() throws IOException {
    String sprite = """
        <svg viewBox="0 0 64 32" xmlns="http://www.w3.org/2000/svg">
          <symbol id="meet-icon" viewBox="10 20 10 10" fill="#2563EB">
            <rect x="10" y="20" width="10" height="10"/>
            <circle cx="15" cy="25" r="3" fill="#FFFFFF"/>
          </symbol>
          <symbol id="stretch-clip" viewBox="0 0 10 10" preserveAspectRatio="none"
                  width="4" height="4">
            <rect x="-4" y="-4" width="18" height="18" fill="#EF4444"/>
            <rect x="2" y="2" width="6" height="6" fill="#FDE047"/>
          </symbol>
          <symbol id="slice-icon" viewBox="0 0 10 10" preserveAspectRatio="xMidYMid slice">
            <rect x="0" y="0" width="10" height="5" fill="#10B981"/>
            <rect x="0" y="5" width="10" height="5" fill="#047857"/>
            <circle cx="5" cy="5" r="3" fill="#FFFFFF"/>
          </symbol>
          <symbol id="default-size" viewBox="0 0 64 32">
            <rect x="56" y="24" width="8" height="8" fill="#8B5CF6"/>
          </symbol>
          <symbol id="inner" viewBox="0 0 10 10" display="none">
            <rect width="10" height="10" fill="#EC4899"/>
          </symbol>
          <symbol id="outer" viewBox="0 0 10 10"><use href="#inner"/></symbol>
          <symbol id="broken" viewBox="0 0 10">
            <rect x="46" y="28" width="4" height="4" fill="#0EA5E9"/>
          </symbol>
          <symbol id="bare">
            <rect x="34" y="18" width="20" height="14" fill="#F97316"/>
          </symbol>
          <use href="#meet-icon" x="0" y="0" width="32" height="16"/>
          <use href="#stretch-clip" x="0" y="18" width="32" height="14"/>
          <use href="#slice-icon" x="34" y="0" width="30" height="16"/>
          <use href="#default-size"/>
          <use href="#meet-icon" x="34" y="18" width="0" height="14"/>
          <use href="#outer" x="34" y="18" width="8" height="8"/>
          <use href="#broken"/>
        </svg>
        """;
    Pixels px = Svg.parse(sprite).rasterize(64, 32);
    Golden.assertImage("symbol-use", px);

    // Default xMidYMid meet into 32x16 letterboxes left/right; symbol fill applies to children.
    assertEquals(0, px.argb(3, 8) >>> 24, "left letterbox is transparent");
    assertEquals(0, px.argb(28, 8) >>> 24, "right letterbox is transparent");
    assertEquals(0xFF2563EB, px.argb(10, 8), "mapped symbol square");
    assertEquals(0xFFFFFFFF, px.argb(16, 8), "centered white circle");

    // preserveAspectRatio="none" stretches across 32x14 and clips overflow at the viewport edge.
    assertEquals(0, px.argb(16, 17) >>> 24, "overflow above viewport is clipped");
    assertEquals(0, px.argb(32, 24) >>> 24, "overflow right of viewport is clipped");
    assertEquals(0xFFEF4444, px.argb(2, 24), "stretched red edge");
    assertEquals(0xFFFDE047, px.argb(16, 24), "stretched yellow center");

    // preserveAspectRatio="xMidYMid slice" fills the 30x16 viewport and clips below y=16.
    assertEquals(0xFF10B981, px.argb(36, 4), "sliced top band");
    assertEquals(0xFF047857, px.argb(36, 12), "sliced bottom band");
    assertEquals(0, px.argb(49, 17) >>> 24, "sliced overflow below viewport is clipped");

    // Bare <symbol> and width="0" <use> draw nothing; omitted width/height uses root viewBox.
    assertEquals(0, px.argb(44, 25) >>> 24, "bare symbol and zero-width use draw nothing");
    assertEquals(0xFF8B5CF6, px.argb(60, 28), "omitted size defaults to root viewport");

    // A nested symbol's 100% is its parent symbol's viewBox; display="none" on a symbol does not
    // hide its instance; a malformed viewBox is ignored instead of failing the whole parse.
    assertEquals(0xFFEC4899, px.argb(37, 21), "nested symbol fills the outer viewport");
    assertEquals(0xFF0EA5E9, px.argb(48, 30), "symbol with a malformed viewBox");
  }

  @Test
  void percentageLengthsResolveAgainstCurrentViewportAndSymbolViewBox() throws IOException {
    String xml = """
        <svg width="100%" height="100%" viewBox="0 0 64 32" xmlns="http://www.w3.org/2000/svg">
          <defs>
            <linearGradient id="user-grad" gradientUnits="userSpaceOnUse"
                            x1="0%" y1="0%" x2="100%" y2="0%">
              <stop offset="0%" stop-color="#FF0000"/>
              <stop offset="100%" stop-color="#0000FF"/>
            </linearGradient>
            <clipPath id="left-half">
              <rect width="50%" height="100%"/>
            </clipPath>
            <symbol id="badge" viewBox="0 0 20 10">
              <rect width="100%" height="100%" fill="#10B981" clip-path="url(#left-half)"/>
              <rect x="25%" y="25%" width="50%" height="50%" fill="#FDE047"/>
              <line x1="25%" y1="50%" x2="75%" y2="50%" stroke="#1E293B"/>
            </symbol>
          </defs>
          <rect width="100%" height="100%" fill="#1E293B"/>
          <rect width="100%" height="25%" fill="url(#user-grad)"/>
          <circle cx="25%" cy="62.5%" r="20%" fill="#F59E0B"/>
          <use href="#badge" x="50%" y="37.5%" width="50%" height="50%" stroke-width="10%"/>
        </svg>
        """;
    Svg svg = Svg.parse(xml);
    assertEquals(64f, svg.width(), "root percentage width falls back to viewBox");
    assertEquals(32f, svg.height(), "root percentage height falls back to viewBox");

    Pixels px = svg.rasterize(64, 32);
    Golden.assertImage("percentage-lengths", px);

    // 100%x100% background rect covers the viewport.
    assertEquals(0xFF1E293B, px.argb(2, 20), "background rect fills 100% of the viewport");

    // userSpaceOnUse gradient spans 0..64 (viewport width), not 0..100 user units.
    int leftGrad = px.argb(0, 4);
    int midGrad = px.argb(32, 4);
    int rightGrad = px.argb(63, 4);
    assertTrue(redChannel(leftGrad) > 240 && blueChannel(leftGrad) < 20, "gradient left");
    assertTrue(
        Math.abs(redChannel(midGrad) - 128) < 16 && Math.abs(blueChannel(midGrad) - 128) < 16,
        "gradient middle " + Integer.toHexString(midGrad));
    assertTrue(blueChannel(rightGrad) > 240 && redChannel(rightGrad) < 20, "gradient right");

    // Circle r="20%" uses the normalized diagonal sqrt((64^2 + 32^2)/2) ~= 50.6 -> r ~= 10.12
    // (larger than 20% of height = 6.4, smaller than 20% of width = 12.8).
    assertEquals(0xFFF59E0B, px.argb(16, 11), "circle extends past height-based radius");
    assertEquals(0xFF1E293B, px.argb(4, 20), "circle stays inside width-based radius");

    // <use> percentages place and size the symbol at (32,12) 32x16; symbol children resolve
    // percentages against its 20x10 viewBox: the clip path, and the stroke-width the line
    // inherits from the <use> (against the root viewport it would cover the yellow at y=17).
    assertEquals(0xFF10B981, px.argb(36, 14), "symbol 100% background");
    assertEquals(0xFF1E293B, px.argb(60, 14), "clip path's 50% is half the symbol's viewBox");
    assertEquals(0xFFFDE047, px.argb(48, 17), "symbol inner 50% rect");
    assertEquals(0xFF1E293B, px.argb(48, 20), "symbol percentage stroke-width line");
    assertEquals(0xFF1E293B, px.argb(48, 30), "below symbol 50% height box");
  }

  @Test
  void nestedSvgViewportsAndInheritedSymbolPaint() throws IOException {
    String xml = """
        <svg viewBox="0 0 64 32" xmlns="http://www.w3.org/2000/svg">
          <defs>
            <linearGradient id="user-grad" gradientUnits="userSpaceOnUse"
                            x1="0%" y1="0%" x2="100%" y2="0%">
              <stop offset="0%" stop-color="#FF0000"/>
              <stop offset="100%" stop-color="#0000FF"/>
            </linearGradient>
            <clipPath id="first-21">
              <rect width="21" height="32"/>
            </clipPath>
            <symbol id="sym-fill" viewBox="0 0 10 10" preserveAspectRatio="none">
              <rect width="10" height="10"/>
            </symbol>
            <symbol id="sym-stroke" viewBox="0 0 10 10" preserveAspectRatio="none">
              <line x1="0" y1="5" x2="10" y2="5" stroke-width="4"/>
            </symbol>
          </defs>
          <rect width="100%" height="100%" fill="#1E293B"/>
          <svg x="0" y="0" width="32" height="16" viewBox="0 0 10 10">
            <rect width="100%" height="100%" fill="#2563EB"/>
            <rect width="50%" height="100%" fill="#10B981"/>
          </svg>
          <svg x="34" y="2" width="28" height="12" viewBox="0 0 10 10" preserveAspectRatio="none"
               clip-path="url(#first-21)">
            <rect x="-5" y="-5" width="20" height="20" fill="#EF4444"/>
            <rect x="0" y="20%" width="100%" height="60%" fill="url(#user-grad)"/>
          </svg>
          <use href="#sym-fill" x="2" y="18" width="28" height="6" fill="url(#user-grad)"/>
          <g stroke="url(#user-grad)">
            <use href="#sym-stroke" x="2" y="25" width="28" height="6"/>
          </g>
          <svg x="38" y="20" width="8" height="8" overflow="visible">
            <rect x="-4" y="0" width="150%" height="100%" fill="#F59E0B"/>
          </svg>
          <svg x="48" y="20" width="0" height="8">
            <rect width="10" height="10" fill="#EC4899"/>
          </svg>
          <svg x="48" y="20" width="4" height="8" display="none">
            <rect width="10" height="10" fill="#EC4899"/>
          </svg>
          <svg x="52" y="20" width="10" height="10" fill="#A855F7">
            <svg viewBox="0 0 2 2">
              <rect width="100%" height="100%" fill="not-a-paint"/>
            </svg>
          </svg>
        </svg>
        """;
    Pixels px = Svg.parse(xml).rasterize(64, 32);
    Golden.assertImage("nested-svg", px);

    // Nested <svg> with viewBox meets 32x16 (letterboxed left/right); rect 100% resolves against
    // its 10x10 viewBox.
    assertEquals(0xFF1E293B, px.argb(3, 8), "nested svg left letterbox");
    assertEquals(0xFF10B981, px.argb(12, 8), "nested svg left half");
    assertEquals(0xFF2563EB, px.argb(20, 8), "nested svg right half of 100% rect");
    assertEquals(0xFF1E293B, px.argb(28, 8), "nested svg right letterbox");

    // Nested <svg> clips overflow by default and resolves userSpaceOnUse gradient 0%..100%
    // against its own 10x10 viewBox (red left, purple middle); its clip-path moves with its x.
    assertEquals(0xFF1E293B, px.argb(34, 0), "overflow above nested svg is clipped");
    assertEquals(0xFF1E293B, px.argb(63, 8), "overflow right of nested svg is clipped");
    assertEquals(0xFFEF4444, px.argb(48, 3), "red strip inside nested svg viewport");
    int nestedLeft = px.argb(34, 8);
    int nestedMid = px.argb(48, 8);
    int nestedRight = px.argb(54, 8);
    assertTrue(redChannel(nestedLeft) > 240 && blueChannel(nestedLeft) < 25, "nested grad left");
    assertTrue(
        Math.abs(redChannel(nestedMid) - 128) < 16 && Math.abs(blueChannel(nestedMid) - 128) < 16,
        "nested grad middle " + Integer.toHexString(nestedMid));
    assertTrue(blueChannel(nestedRight) > redChannel(nestedRight), "nested grad toward blue");
    assertEquals(0xFF1E293B, px.argb(58, 8), "clip-path offset by the nested svg's x");

    // Inherited userSpaceOnUse fill on <use> and stroke on ancestor <g> resolve against the
    // symbol's 10x10 viewBox, not the root 64x32 viewport.
    int symFillLeft = px.argb(2, 21);
    int symFillMid = px.argb(16, 21);
    int symFillRight = px.argb(29, 21);
    assertTrue(redChannel(symFillLeft) > 240 && blueChannel(symFillLeft) < 25, "symbol fill left");
    assertTrue(
        Math.abs(redChannel(symFillMid) - 128) < 16 && Math.abs(blueChannel(symFillMid) - 128) < 16,
        "symbol fill middle " + Integer.toHexString(symFillMid));
    assertTrue(
        blueChannel(symFillRight) > 240 && redChannel(symFillRight) < 25, "symbol fill right");

    int symStrokeLeft = px.argb(2, 28);
    int symStrokeMid = px.argb(16, 28);
    int symStrokeRight = px.argb(29, 28);
    assertTrue(
        redChannel(symStrokeLeft) > 240 && blueChannel(symStrokeLeft) < 25, "symbol stroke left");
    assertTrue(
        Math.abs(redChannel(symStrokeMid) - 128) < 16
            && Math.abs(blueChannel(symStrokeMid) - 128) < 16,
        "symbol stroke middle " + Integer.toHexString(symStrokeMid));
    assertTrue(
        blueChannel(symStrokeRight) > 240 && redChannel(symStrokeRight) < 25,
        "symbol stroke right");

    // overflow="visible" lets content escape while still resolving % against its 8x8 viewport;
    // width="0" and display="none" draw nothing; omitted size defaults to 100% of parent viewport;
    // unparseable paint does not override the inherited fill.
    assertEquals(0xFFF59E0B, px.argb(35, 24), "overflow=visible escapes left edge");
    assertEquals(0xFF1E293B, px.argb(47, 24), "150% resolves against nested 8x8 viewport");
    assertEquals(
        0xFF1E293B, px.argb(49, 24), "zero-width and display=none nested svg draw nothing");
    assertEquals(
        0xFFA855F7, px.argb(57, 25), "omitted size uses parent viewport; bad paint ignored");
    assertEquals(0xFF1E293B, px.argb(62, 25), "inner nested svg stays inside 10x10 parent");
  }

  @Test
  void closedPathDashesJoinStartCornerAndResolvePercentLengths() throws IOException {
    String xml = """
        <svg viewBox="0 0 64 32" xmlns="http://www.w3.org/2000/svg">
          <defs>
            <symbol id="dashed-sym" viewBox="0 0 10 10">
              <line x1="0" y1="5" x2="10" y2="5" stroke="#EC4899" stroke-width="2"/>
            </symbol>
          </defs>
          <rect width="100%" height="100%" fill="#1E293B"/>
          <rect x="6" y="6" width="20" height="20" fill="none" stroke="#F59E0B"
                stroke-width="6" stroke-linejoin="miter"
                stroke-dasharray="16 12" stroke-dashoffset="8"/>
          <rect x="13" y="13" width="6" height="6" fill="none" stroke="#38BDF8"
                stroke-width="4" stroke-linejoin="miter" stroke-dasharray="100 10"/>
          <line x1="34" y1="8" x2="62" y2="8" stroke="#10B981" stroke-width="4"
                stroke-dasharray="20%, 20%" stroke-dashoffset="-10%"/>
          <use href="#dashed-sym" x="42" y="16" width="12" height="12"
               stroke-dasharray="25% 25%" stroke-dashoffset="25%"/>
        </svg>
        """;
    Pixels px = Svg.parse(xml).rasterize(64, 32);
    Golden.assertImage("closed-path-dashes", px);

    // Outer rect (perimeter 80, dash 16 gap 12 offset 8): dash spans the start corner (6,6),
    // so its miter tip at (4,4) is stroked rather than left as background between two butt caps.
    assertEquals(0xFFF59E0B, px.argb(4, 4), "miter tip at closed path start corner");
    assertEquals(0xFF1E293B, px.argb(20, 6), "gap along top edge");

    // Inner rect (perimeter 24, dash 100): pattern never breaks, so it strokes closed with a
    // miter join at its start corner (13,13) and no caps.
    assertEquals(0xFF38BDF8, px.argb(12, 12), "closed subpath when dash exceeds perimeter");

    // Percent dasharray/dashoffset on 64x32 (normalized diagonal ~= 50.6): 20% ~= 10.12,
    // offset -10% ~= -5.06 starts with a gap of 5.06 then a dash across x in [39.06, 49.18].
    assertEquals(0xFF1E293B, px.argb(36, 8), "negative percent dashoffset shifts dash right");
    assertEquals(0xFF10B981, px.argb(46, 8), "percent dash uses diagonal, not height");
    assertEquals(0xFF1E293B, px.argb(52, 8), "percent dash uses diagonal, not width or raw units");

    // Inherited percent dashes resolve against the symbol's 10x10 viewBox diagonal (10), not the
    // outer viewport (where 25% ~= 12.65 would hide the entire line inside the offset gap).
    assertEquals(0xFF1E293B, px.argb(43, 22), "symbol dashoffset gap");
    assertEquals(0xFFEC4899, px.argb(46, 22), "symbol first percent dash");
    assertEquals(0xFF1E293B, px.argb(49, 22), "symbol middle gap");
    assertEquals(0xFFEC4899, px.argb(52, 22), "symbol second percent dash");
  }

  @Test
  void gradientStopsMatchAncestorSelectorsAndInheritDocumentColor() {
    String xml = """
        <svg viewBox="0 0 32 16" color="#0000FF" xmlns="http://www.w3.org/2000/svg">
          <style>
            svg .first { stop-color: #FF0000; }
            .palette { color: #00FF00 !important; }
            svg g.palette { color: #FFFFFF; }
          </style>
          <defs>
            <linearGradient id="from-root" color="currentColor">
              <stop class="first" offset="0"/>
              <stop offset="1" color="inherit" stop-color="currentColor"/>
            </linearGradient>
          </defs>
          <g class="palette">
            <defs>
              <linearGradient id="in-group">
                <stop offset="0" stop-color="currentColor"/>
                <stop offset="1" color="#FF00FF" stop-color="currentColor"/>
              </linearGradient>
            </defs>
          </g>
          <g color="#FFFFFF">
            <defs>
              <linearGradient id="linked" href="#in-group"/>
            </defs>
          </g>
          <g color="#FFFF00">
            <rect x="0" y="0" width="32" height="8" fill="url(#from-root)"/>
            <rect x="0" y="8" width="32" height="8" fill="url(#linked)"/>
          </g>
        </svg>
        """;
    Svg svg = Svg.parse(xml);
    assertFalse(svg.usesCurrentColor(), "explicit ancestor colors resolve currentColor stops");
    Pixels px = svg.rasterize(32, 16, Colors.rgb(0x112233));

    // Top bar: svg .first matches through <svg>, second stop inherits <svg color="#0000FF">
    // across gradient color="currentColor" and stop color="inherit" (not the rect's yellow <g>).
    int topLeft = px.argb(0, 4);
    int topRight = px.argb(31, 4);
    assertTrue(
        redChannel(topLeft) > 240 && blueChannel(topLeft) < 20,
        "ancestor selector stop: " + Integer.toHexString(topLeft));
    assertTrue(
        blueChannel(topRight) > 240 && redChannel(topRight) < 20 && greenChannel(topRight) < 20,
        "inherited root color stop: " + Integer.toHexString(topRight));

    // Bottom bar: href-linked gradient uses the target gradient's own DOM tree (.palette green
    // from stylesheet, !important over a more specific rule, and magenta on the stop itself),
    // not the wrapper <g color="#FFFFFF">.
    int botLeft = px.argb(0, 12);
    int botRight = px.argb(31, 12);
    assertTrue(
        greenChannel(botLeft) > 240 && redChannel(botLeft) < 20 && blueChannel(botLeft) < 20,
        "href target ancestor stylesheet color: " + Integer.toHexString(botLeft));
    assertTrue(
        redChannel(botRight) > 240 && blueChannel(botRight) > 240 && greenChannel(botRight) < 20,
        "stop's own color attribute: " + Integer.toHexString(botRight));

    // When no ancestor of the stop sets color, or color: initial resets it, currentColor stays
    // dynamic at rasterize time and does not inherit from the element referencing the gradient.
    Svg dynamic = Svg.parse("""
        <svg viewBox="0 0 8 8" color="#0000FF" xmlns="http://www.w3.org/2000/svg">
          <defs>
            <linearGradient id="dyn" style="color: initial">
              <stop offset="0" stop-color="currentColor"/>
              <stop offset="1" stop-color="currentColor"/>
            </linearGradient>
          </defs>
          <g color="#FF0000">
            <rect width="8" height="8" fill="url(#dyn)"/>
          </g>
        </svg>""");
    assertTrue(dynamic.usesCurrentColor(), "unresolved stop keeps dynamic currentColor");
    Pixels dynPx = dynamic.rasterize(8, 8, Colors.rgb(0x00CC88));
    assertEquals(0xFF00CC88, dynPx.argb(4, 4), "dynamic currentColor comes from rasterize()");
  }

  @Test
  void rectangularClipLeavesNoInkOutsideAtFractionalScale() {
    String xml = """
        <svg viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg">
          <defs>
            <symbol id="sym" viewBox="0 0 9 8">
              <rect x="9" y="0" width="6" height="4" fill="#EF4444"/>
              <rect x="4" y="4" width="10" height="4" fill="#2563EB"/>
            </symbol>
            <clipPath id="box">
              <rect x="0" y="12" width="10" height="10"/>
            </clipPath>
            <clipPath id="right">
              <rect x="14" y="0" width="10" height="10"/>
            </clipPath>
          </defs>
          <use href="#sym" x="0" y="0" width="9" height="8"/>
          <rect x="10" y="12" width="6" height="4" fill="#EF4444" clip-path="url(#box)"/>
          <line x1="11" y1="16" x2="11" y2="18" stroke="#EF4444" stroke-width="2"
                clip-path="url(#box)"/>
          <rect x="4" y="18" width="12" height="3" fill="#10B981" clip-path="url(#box)"/>
          <path d="M10,1 H22 V5 H10 Z M12,2 H20 V4 H12 Z" fill="#8B5CF6" fill-rule="evenodd"
                clip-path="url(#right)"/>
          <path d="M10,6 H22 V7.6 H10 Z M10,6 H22 V7.6 H10 Z" fill="#F59E0B"
                clip-path="url(#right)"/>
          <rect x="0" y="22" width="10" height="2" fill="#EF4444" clip-path="url(#box)"/>
        </svg>
        """;
    // 1.25x scale puts the symbol right edge at x=11.25 and the clipPath edges at x=12.5, y=27.5.
    Pixels px = Svg.parse(xml).rasterize(30, 30);

    // <symbol> viewport clip: shape wholly outside leaves no ink on the mid-pixel clip edge.
    for (int y = 0; y < 5; y++) {
      assertEquals(0, px.argb(11, y) >>> 24, "symbol outside edge at y=" + y);
    }
    assertEquals(0xFF2563EB, px.argb(10, 7), "symbol crossing shape inside clip");
    int symEdgeAlpha = px.argb(11, 7) >>> 24;
    assertTrue(
        symEdgeAlpha > 0 && symEdgeAlpha < 255, "symbol crossing edge alpha=" + symEdgeAlpha);
    assertEquals(0, px.argb(12, 7) >>> 24, "symbol crossing shape outside clip");

    // Rectangular <clipPath>: fill and stroke wholly outside leave no ink along right/bottom edges.
    for (int y = 15; y < 22; y++) {
      assertEquals(0, px.argb(12, y) >>> 24, "clipPath outside right edge at y=" + y);
    }
    for (int x = 0; x <= 12; x++) {
      assertEquals(0, px.argb(x, 27) >>> 24, "clipPath outside bottom edge at x=" + x);
    }
    assertEquals(0xFF10B981, px.argb(11, 24), "clipPath crossing shape inside clip");
    int clipEdgeAlpha = px.argb(12, 24) >>> 24;
    assertTrue(
        clipEdgeAlpha > 0 && clipEdgeAlpha < 255, "clipPath crossing edge alpha=" + clipEdgeAlpha);
    assertEquals(0, px.argb(13, 24) >>> 24, "clipPath crossing shape outside clip");

    // Fill rules see the winding of the part of an edge pixel inside the clip (edge x=17.5).
    assertEquals(0xFF8B5CF6, px.argb(26, 3), "even-odd ring inside clip");
    assertEquals(0, px.argb(17, 3) >>> 24, "even-odd hole on the clip edge stays empty");
    int doubledAlpha = px.argb(17, 8) >>> 24;
    assertTrue(
        doubledAlpha > 100 && doubledAlpha < 160, "doubled contour edge alpha=" + doubledAlpha);
  }

  @Test
  void cssTransformsApplyWithUnitsOverrideAttributeAndMoveClipPaths() {
    String xml = """
        <svg viewBox="0 0 32 32" xmlns="http://www.w3.org/2000/svg">
          <style>
            .moved { transform: translateX(8px) scaleY(2); }
            .reset { transform: none; }
            svg #shifted-clip { transform: translateY(4px); }
            #shifted-clip .clip-box { transform: translateX(8px); }
          </style>
          <defs>
            <clipPath id="shifted-clip">
              <rect class="clip-box" x="0" y="16" width="6" height="8"/>
            </clipPath>
          </defs>
          <rect x="0" y="0" width="4" height="2" fill="#EF4444"
                style="transform: translate(10px, 2px) rotate(90deg)"/>
          <rect class="moved" x="16" y="0" width="4" height="4" fill="#3B82F6"
                transform="translate(0, 10)"/>
          <rect class="reset" x="16" y="0" width="4" height="4" fill="#A855F7"
                transform="translate(0, 10)"/>
          <rect x="0" y="16" width="16" height="16" fill="#10B981"
                clip-path="url(#shifted-clip)"/>
          <rect x="0" y="0" width="4" height="4" fill="#F59E0B"
                style="transform: translate(20px, 24px) skew(45deg, -50grad)"/>
          <rect x="0" y="0" width="4" height="2" fill="#0EA5E9"
                style="transform: translate(28px, 16px) rotate(0.5turn) rotate(-1.5707963267948966rad)"/>
        </svg>
        """;
    Pixels px = Svg.parse(xml).rasterize(32, 32);

    // Inline style transform with px and deg moves [0,4]x[0,2] to [8,10]x[2,6].
    assertEquals(0, px.argb(2, 1) >>> 24, "inline transform leaves original position empty");
    assertEquals(0, px.argb(12, 3) >>> 24, "inline rotate(90deg) rotates instead of only shifting");
    assertEquals(0xFFEF4444, px.argb(9, 4), "inline translate(px) rotate(deg) destination");

    // Stylesheet rules override the transform attribute: translateX + scaleY -> [24,28]x[0,8],
    // and transform: none cancels the attribute so the purple rect stays at [16,20]x[0,4].
    assertEquals(0, px.argb(18, 12) >>> 24, "CSS transform overrides the transform attribute");
    assertEquals(0xFF3B82F6, px.argb(26, 6), "stylesheet translateX and scaleY");
    assertEquals(0xFFA855F7, px.argb(18, 2), "stylesheet transform: none cancels attribute");

    // CSS transforms on both <clipPath> and its child shift the clip from [0,6]x[16,24]
    // to [8,14]x[20,28].
    assertEquals(0, px.argb(3, 18) >>> 24, "unshifted clip area stays empty");
    assertEquals(0, px.argb(3, 24) >>> 24, "clipPath child CSS translateX applies");
    assertEquals(0, px.argb(11, 18) >>> 24, "clipPath element CSS translateY applies");
    assertEquals(0xFF10B981, px.argb(11, 24), "shifted clipPath reveals shape");

    // skew(45deg, -50grad) maps [0,4]x[0,4] to a diamond centered at (24,24) with right vertex at
    // (28,24); turn + rad compose to 90deg -> [26,28]x[16,20].
    assertEquals(0xFFF59E0B, px.argb(26, 24), "skew(deg, grad) uses simultaneous skew matrix");
    assertEquals(0, px.argb(20, 21) >>> 24, "outside skew diamond stays empty");
    assertEquals(0xFF0EA5E9, px.argb(27, 18), "rotate with turn and rad units");
  }

  @Test
  void clipPathObjectBoundingBoxMapsToElementAndGroupBounds() throws IOException {
    String xml = """
        <svg viewBox="0 0 64 32" xmlns="http://www.w3.org/2000/svg">
          <defs>
            <clipPath id="left-half" clipPathUnits="objectBoundingBox">
              <rect width="0.5" height="1"/>
            </clipPath>
            <clipPath id="shifted-band" clipPathUnits="objectBoundingBox"
                      transform="translate(0.5, 0)">
              <rect width="0.5" height="1" transform="scale(0.5, 1)"/>
            </clipPath>
            <clipPath id="diamond" clipPathUnits="objectBoundingBox"
                      transform="translate(0.5, 0.5) rotate(45)">
              <rect x="-0.35" y="-0.35" width="0.7" height="0.7"/>
            </clipPath>
          </defs>
          <rect width="64" height="32" fill="#1E293B"/>
          <rect x="4" y="2" width="24" height="12" fill="#3B82F6" clip-path="url(#left-half)"/>
          <line x1="18" y1="8" x2="28" y2="8" stroke="#EC4899" stroke-width="4"
                clip-path="url(#left-half)"/>
          <rect x="4" y="2" width="24" height="12" transform="translate(32, 0)"
                fill="#F59E0B" clip-path="url(#shifted-band)"/>
          <g clip-path="url(#left-half)">
            <rect x="4" y="18" width="8" height="12" fill="#10B981"/>
            <rect x="0" y="18" width="16" height="12" transform="translate(12, 0)" fill="#EF4444"/>
          </g>
          <rect x="36" y="18" width="24" height="12" fill="#A855F7" clip-path="url(#diamond)"/>
        </svg>
        """;
    Pixels px = Svg.parse(xml).rasterize(64, 32);
    Golden.assertImage("clip-bounding-box", px);

    // Offset shape clipped to its left half; zero-height stroked line is invisible.
    assertEquals(0xFF3B82F6, px.argb(10, 8), "left half of offset rect");
    assertEquals(0xFF1E293B, px.argb(22, 8), "clipped right half and zero-height line");

    // clipPath transform * content transform * rect maps to [0.5, 0.75] of the translated shape.
    assertEquals(0xFF1E293B, px.argb(44, 8), "left of shifted band");
    assertEquals(0xFFF59E0B, px.argb(51, 8), "inside shifted band");
    assertEquals(0xFF1E293B, px.argb(57, 8), "right of shifted band");

    // <g> bbox is the union of transformed children (x=4..28), so left half cuts red at x=16.
    assertEquals(0xFF10B981, px.argb(8, 24), "green child inside group left half");
    assertEquals(0xFFEF4444, px.argb(14, 24), "translated red child inside group left half");
    assertEquals(0xFF1E293B, px.argb(22, 24), "translated red child outside group left half");

    // Rotated clipPath stretches with the non-square bbox into a wide diamond.
    assertEquals(0xFFA855F7, px.argb(48, 24), "center of diamond clip");
    assertEquals(0xFF1E293B, px.argb(37, 19), "top-left corner clipped by diamond");
    assertEquals(0xFF1E293B, px.argb(59, 29), "bottom-right corner clipped by diamond");

    // A single-rectangle objectBoundingBox clip stays on the geometric fast path at fractional
    // scale: a child wholly outside leaves no ink on the mid-pixel clip edge (x=7.5 at 1.5x).
    Pixels fractional = Svg.parse("""
        <svg viewBox="0 0 10 10" xmlns="http://www.w3.org/2000/svg">
          <defs>
            <clipPath id="left" clipPathUnits="objectBoundingBox">
              <rect width="0.5" height="1"/>
            </clipPath>
          </defs>
          <g clip-path="url(#left)">
            <rect x="2" y="2" width="3" height="6" fill="none"/>
            <rect x="5" y="2" width="3" height="6" fill="#EF4444"/>
          </g>
        </svg>""").rasterize(15, 15);
    assertEquals(0, fractional.argb(7, 7) >>> 24, "no ink outside objectBoundingBox rect clip");

    // A curve's box reaches its extremum at any user-space scale, and an empty clip path clips.
    assertEquals(0.4, Path.parse("M0 .2 Q.5 .6 1 .2 Z").bounds().maxY(), 1e-3);
    Pixels empty = Svg.parse("""
        <svg viewBox="0 0 4 4" xmlns="http://www.w3.org/2000/svg">
          <clipPath id="none" clipPathUnits="objectBoundingBox"><rect width="0" height="1"/></clipPath>
          <rect width="4" height="4" fill="#EF4444" clip-path="url(#none)"/>
        </svg>""").rasterize(4, 4);
    assertEquals(0, empty.argb(2, 2) >>> 24, "empty clip path clips its element away");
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
