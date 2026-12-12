package com.rethinkj.ui.render;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Background;
import com.rethinkj.ui.Band;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Examples;
import com.rethinkj.ui.Image;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Scrollbars;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.Shader;
import com.rethinkj.ui.Shadow;
import com.rethinkj.ui.layout.Flex;
import com.rethinkj.ui.text.Atlas;
import com.rethinkj.ui.text.Font;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** A scene shared by CPU and GPU comparisons, with its size in physical pixels. */
record RenderCase(String name, Scene scene, int width, int height, float scale) {

  @Override
  public String toString() {
    return name;
  }

  private static List<RenderCase> scenes;

  static List<RenderCase> all() throws IOException {
    if (scenes == null) scenes = List.copyOf(build());
    return scenes;
  }

  /** Each scene once, at a scale between whole pixels where that is what stresses it. */
  private static List<RenderCase> build() throws IOException {
    List<RenderCase> cases = new ArrayList<>();
    float s = 1.5f;
    // Scenes that stress one formula each.
    cases.add(scene("edges", edges(), 160, 100, s));
    cases.add(scene("borders", borders(), 160, 100, s));
    cases.add(scene("radii", radii(), 160, 100, s));
    cases.add(scene("sides", sides(), 160, 100, s));
    cases.add(scene("overlaps", overlaps(), 160, 100, s));
    cases.add(view("clips", clips(), 160, 100, s));
    cases.add(scene("transparent", transparent(), 160, 100, s));
    cases.add(view("arcs", arcs(), 300, 200, s));
    cases.add(view("backgrounds", backgrounds(), 240, 140, 1.25f));
    cases.add(view("striped-backgrounds", stripedBackgrounds(), 200, 96, 1.25f));
    cases.add(view("image-backgrounds", imageBackgrounds(), 200, 80, 1.25f));
    cases.add(view("shader-backgrounds", shaderBackgrounds(), 220, 96, 1.25f));
    cases.add(text("backdrop-blur", Examples.backdropBlur(), 300, 160, 1.5f));
    cases.add(view("lines", Examples.lines(), 240, 120, s));
    cases.add(view("bands", Examples.bands(), 240, 100, s));
    cases.add(view(
        "fading-band",
        el().size(100, 40).fadeBands(true).bands(new Band(0, 0, 20, 100, 40, 20, 0xC060A5FA)),
        100,
        40,
        s));
    // Bands with an end a billion pixels out, and one whose left edge is a column's center.
    cases.add(view(
        "bands-far",
        el().size(40, 20)
            .bands(
                new Band(-1e20f, 2, 6, 40, 2, 6, 0x80E5E7EB),
                new Band(-1e9f, -1e9f, 20, 12, 12, 20, 0xFF60A5FA),
                new Band(1f / 3, 10, 18, Math.nextUp(1f / 3), 16, 18, 0xFFF97316)),
        40,
        20,
        s));
    // A line from a billion pixels out, as an edge of a diagram zoomed far in.
    cases.add(view(
        "lines-far",
        el().size(40, 20).segments(new Segment(-1e9f, 10.5f, 20.5f, 10.5f, 2, 0xFFE5E7EB)),
        40,
        20,
        1));
    cases.add(nestedClips(s));
    cases.add(bars("bars-hovered", s));
    cases.add(text("shadows", shadows(), 240, 160, s));
    cases.add(shapes(s));
    // A scrim reaches a billion pixels beyond the window, beyond an int from scale 2.15 on.
    cases.add(scrim(2.5f));
    // Thousands of instances of a pixel each.
    cases.add(scene("many", many(), 80, 80, 1.75f));
    // A million rows: those that exist, placed from the first one, at offsets in the millions.
    cases.add(scripted(
        "rows-far",
        new App<>(new Object(), x -> Examples.rows()),
        280,
        220,
        2,
        "scroll #rows row 765432\n"));
    // Overlays, drawn after the tree with clips of their own: a menu across the rounded clip of a
    // scrolled list with its submenu, and a dialog over a scrim.
    cases.add(overlay("overlay-nested", s, "press #export\n"));
    cases.add(overlay("overlay-scrim", s, "press #delete\n"));
    // Text in both fonts at 9 to 25 pixels at quarter positions, both renderings, gray on light,
    // under opacity, cut by rounded clips, overlapping translucent boxes, over several pages of a
    // small atlas, and in colors and fonts of a highlighter.
    cases.add(scattered(1.25f));
    cases.add(text("text-sizes", Examples.textSizes(), 720, 176, s));
    cases.add(text(
        "text-sizes-windows",
        Examples.textSizes(),
        720,
        176,
        1,
        TextRendering.WINDOWS,
        new Atlas()));
    cases.add(text("text-gray-on-light", Examples.grayOnLight(), 480, 104, 1));
    cases.add(text("text-opacity", Examples.textOpacity(), 336, 76, s));
    cases.add(text("text-clipped", clippedText(), 240, 120, 2));
    cases.add(text("text-overlaps", overlappingText(), 240, 120, s));
    cases.add(textPages(s));
    cases.add(text("text-highlighted", highlighted(), 280, 72, s));
    // Text fields: the selection, the caret and the line under a composition are rectangles.
    cases.add(marked("area-marked", s));
    cases.add(squiggles("squiggles", s));
    cases.add(scripted(
        "field-composing",
        new App<>(new Examples.Form(), Examples::form),
        240,
        80,
        s,
        "press #name\ntype \"SELECT name\"\nkey ArrowLeft shift\ncompose \"ni\"\n"));
    // Images: one to one, magnified, made smaller, with alpha, clipped, at half opacity.
    cases.add(text("images", Examples.images(s), 320, 220, s));
    cases.add(view("image-elliptic-clip", imageEllipticClip(), 160, 64, 1.25f));
    // Fallback fonts: glyphs of four fonts on one line and in a field selected across them.
    cases.add(text("fallback", Examples.fallbackText(), 360, 128, s));
    cases.add(scripted(
        "fallback-field",
        new App<>(new Examples.Form(), Examples::fallbackField),
        240,
        80,
        s,
        Examples.FALLBACK_FIELD));
    // Color emoji (COLR v0) beside normal text, under opacity, and in a field with selection.
    cases.add(scripted(
        "color-emoji",
        new App<>(new Examples.Form(), Examples::colorEmoji),
        280,
        112,
        s,
        Examples.COLOR_EMOJI_SCRIPT));
    return cases;
  }

  private static RenderCase view(String name, El root, float width, float height, float scale) {
    Flex.layout(root, width, height);
    return scene(name, Scene.of(root, scale), width, height, scale);
  }

  /** A case of a scene laid out for this size in logical pixels. */
  static RenderCase scene(String name, Scene scene, float width, float height, float scale) {
    return new RenderCase(
        name, scene, Math.round(width * scale), Math.round(height * scale), scale);
  }

  /** The app after its first frame, these steps of a script and a frame. */
  private static RenderCase scripted(
      String name, App<?> app, int width, int height, float scale, String steps)
      throws IOException {
    app.textRendering(TextRendering.LINUX);
    Script.run(
        "size " + width + " " + height + " scale " + scale + "\nframe\n" + steps + "frame\n",
        app,
        Path.of("target/gpu-vs-cpu-scripts"));
    return scene(name, app.scene(), width, height, scale);
  }

  /**
   * The menus of overlay.txt with the list scrolled by 13.25 pixels and the context menu open on
   * row 3, after these steps of a script and a frame.
   */
  private static RenderCase overlay(String name, float scale, String steps) throws IOException {
    return scripted(
        name,
        new App<>(new Examples.Menus(), Examples::overlays),
        240,
        200,
        scale,
        "wheel #list 0 13.25\nframe\npress #row-3 right\nframe\n" + steps);
  }

  /** Forty lines of text in both fonts at sizes from 9 to 25, at fractional positions. */
  private static RenderCase scattered(float scale) {
    App<Object> app = new App<>(new Object(), s -> {
      El root = el().fill(0xFFFFFFFF);
      for (int i = 0; i < 40; i++) {
        root.child(El.text("AVgy fi 0123456789 quarter pixels")
            .font(i % 2 == 0 ? Font.sans() : Font.mono())
            .fontSize(9 + i % 17)
            .absolute(i % 5 * 31.3f, i * 5.7f));
      }
      return root;
    });
    app.textRendering(TextRendering.LINUX);
    app.resize(300, 260, scale);
    app.frame();
    return scene("scattered@" + scale, app.scene(), 300, 260, scale);
  }

  /** 5000 squares of a logical pixel each over a white one. */
  private static Scene many() {
    Scene scene = new Scene();
    scene.rect(0, 0, 80, 80, 0, 0, 0xFFFFFFFF, 0);
    for (int i = 0; i < 5000; i++) {
      scene.rect(i % 80, i / 80, 1, 1, 0, 0, 0xFF123456, 0);
    }
    return scene;
  }

  /** {@link Examples#nestedClips}, its list scrolled by 13.25 pixels, at this scale. */
  private static RenderCase nestedClips(float scale) {
    App<Object> app = new App<>(new Object(), s -> Examples.nestedClips());
    app.textRendering(TextRendering.LINUX);
    app.resize(260, 180, scale);
    app.frame();
    app.wheel(60, 80, 0, 13.25f);
    app.frame();
    return scene("nested-clips", app.scene(), 260, 180, scale);
  }

  /** A modal box over a white window, with its scrim. */
  private static RenderCase scrim(float scale) {
    App<Object> app = new App<>(
        new Object(),
        s -> el().size(20, 20)
            .fill(0xFFFFFFFF)
            .overlay(el().size(4, 4).centerInWindow().modal().scrim(0x80000000)));
    app.resize(20, 20, scale);
    app.frame();
    return scene("scrim@" + scale, app.scene(), 20, 20, scale);
  }

  /**
   * Rings at icon size from a sliver to a thin gap, from the top and from elsewhere, over a fill;
   * a ring and a pie hundreds of pixels across, which shows how far the edges lie from the CPU's;
   * translucent rings over each other; a ring in a rounded clip; and half a pie whose center is a
   * pixel's, where the edges of an arc of half a turn meet.
   */
  private static El arcs() {
    El root = el().size(300, 200).fill(BACKGROUND);
    float[] sweeps = {0.003f, 0.01f, 0.25f, 0.5f, 0.75f, 0.99f, 0.997f};
    for (int i = 0; i < sweeps.length; i++) {
      root.child(el().absolute(4 + i * 20.25f, 4)
          .size(16, 16)
          .radius(8)
          .border(2, 0xFF60A5FA)
          .arc(0, sweeps[i]));
      root.child(el().absolute(4.4f + i * 20.25f, 24.3f)
          .size(17, 17)
          .radius(8.5f)
          .border(2.5f, 0xFFF8FAFC)
          .fill(0x40FB7185)
          .arc(0.37f, sweeps[i]));
    }
    root.child(
        el().absolute(4, 46).size(150, 150).radius(75).border(9, 0xFF34D399).arc(0.6f, 0.37f));
    root.child(el().absolute(158, 64).size(130, 130).radius(65).fill(0xFFFBBF24).arc(-0.1f, 0.62f));
    root.child(
        el().absolute(150, 4).size(40, 40).radius(20).border(6, 0x8038BDF8).arc(0.1f, 0.5f));
    root.child(
        el().absolute(160, 10).size(40, 40).radius(20).border(6, 0x80F472B6).arc(0.55f, 0.6f));
    root.child(el().absolute(270, 8).size(22, 22).radius(11).fill(0xFFE879F9).arc(0.25f, 0.5f));
    root.child(el().absolute(215, 4)
        .size(50, 36)
        .radius(8)
        .clip()
        .child(el().absolute(-10, -10)
            .size(56, 56)
            .radius(28)
            .border(10, 0xFFA78BFA)
            .arc(1.3f, 0.8f)));
    return root;
  }

  /** {@link Examples#shapes}, focused, at this scale. */
  private static RenderCase shapes(float scale) throws IOException {
    return scripted(
        "shapes",
        new App<>(new Object(), s -> Examples.shapes()),
        240,
        152,
        scale,
        "focus #ringed\n");
  }

  /** A view with text, laid out for the scale, its glyphs in an atlas of its own. */
  private static RenderCase text(String name, El root, float width, float height, float scale) {
    return text(name, root, width, height, scale, TextRendering.LINUX, new Atlas());
  }

  /** A view with text, laid out for the scale, its glyphs in {@code atlas}. */
  static RenderCase text(
      String name,
      El root,
      float width,
      float height,
      float scale,
      TextRendering rendering,
      Atlas atlas) {
    Examples.laidOut(root, width, height, scale);
    return scene(name, Scene.of(root, null, 0, atlas, rendering, scale), width, height, scale);
  }

  // ---- text that stresses the glyph shader --------------------------------------------------

  static final String UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ ÄÖÜ 0123456789 €$§%&@#";
  static final String LOWER = "abcdefghijklmnopqrstuvwxyz äöüß ()[]{}<>/|+-*=?!;:,.";

  /**
   * Glyphs of one run in several colors, as a highlighter colors code: dark on light and light
   * on dark, so that each glyph gets its own correction, with a bold range shaped on its own.
   */
  private static El highlighted() {
    com.rethinkj.ui.Highlighter code = (line, state, out) -> {
      out.color(0, 6, 0xFF7C3AED).font(0, 6, Font.monoBold()); // SELECT
      out.color(10, 13, 0xFF15803D); // 'x'
      out.color(21, 26, 0xFF94A3B8); // -- 42
      return null;
    };
    String sql = "SELECT id, 'x' FROM t -- 42";
    return col()
        .wFull()
        .hFull()
        .children(
            el().wFull()
                .padding(6)
                .fill(0xFFFFFFFF)
                .child(El.text(sql)
                    .font(Font.mono())
                    .fontSize(13)
                    .color(0xFF1A1A1A)
                    .highlight(1, code)),
            el().wFull()
                .padding(6)
                .fill(0xFF1E1E2E)
                .child(El.text(sql)
                    .font(Font.mono())
                    .fontSize(13)
                    .color(0xFFE0E0E0)
                    .highlight(1, code)));
  }

  /**
   * A multi-line field with the highlighter of {@link #highlighted}, the background of its second
   * line, a range behind brackets, a line under an error and a selection over them, scrolled.
   */
  private static RenderCase marked(String name, float scale) throws IOException {
    String[] value = {"SELECT id, 'x' FROM t -- 42\nWHERE (a = 1)\n  AND b\nLIMIT 5\n-- end"};
    com.rethinkj.ui.Highlighter code = (line, state, out) -> {
      out.color(0, Math.min(6, line.length()), 0xFF7C3AED).font(0, 5, Font.monoBold());
      return null;
    };
    App<Object> app = new App<>(
        new Object(),
        s -> col()
            .wFull()
            .hFull()
            .padding(8)
            .fill(0xFFFFFFFF)
            .child(El.text(value[0])
                .editable(v -> value[0] = v)
                .multiline()
                .key("area")
                .font(Font.mono())
                .fontSize(13)
                .color(0xFF1A1A1A)
                .w(220)
                .lines(3)
                .padding(4)
                .fill(0xFFF4F4F5)
                .highlight(1, code)
                .decorate((line, start, text, out) -> {
                  if (line == 1) {
                    out.lineBackground(0xFFE0E7FF)
                        .background(6, 7, 0xFFFDE68A)
                        .background(12, 13, 0xFFFDE68A);
                  }
                  if (line == 2) {
                    out.underline(6, 7, 0xFFDC2626);
                  }
                })));
    return scripted(
        name,
        app,
        240,
        80,
        scale,
        "focus #area\nkey ArrowDown\nkey ArrowDown shift\nkey End shift\nwheel #area 0 9\n");
  }

  /**
   * Squiggly underlines in a multi-line field: across wrapped rows and a line feed, two touching
   * ranges joining seamlessly, opaque and translucent colors, and clipped at the field's edge.
   */
  private static RenderCase squiggles(String name, float scale) throws IOException {
    String[] value = {
      "SELECT unknown_column, another_bad_name FROM orders\nWHERE status = 'invalid'\nAND note <> ''"
    };
    App<Object> app = new App<>(
        new Object(),
        s -> col()
            .wFull()
            .hFull()
            .padding(8)
            .fill(0xFF1E1E2E)
            .child(El.text(value[0])
                .editable(v -> value[0] = v)
                .multiline()
                .wrapText()
                .key("area")
                .font(Font.mono())
                .fontSize(12)
                .color(0xFFE0E0E0)
                .w(220)
                .lines(4)
                .padding(4)
                .fill(0xFF262637)
                .decorate((line, start, text, out) -> {
                  if (line == 0) {
                    out.squiggle(7, 21, 0xFFEF4444)
                        .squiggle(21, 39, 0xFFEF4444); // adjacent, across wrap
                  } else if (line == 1) {
                    out.squiggle(6, text.length(), 0xFFF59E0B);
                  } else if (line == 2) {
                    out.squiggle(0, 8, 0xB0F59E0B); // translucent, joined across line feed
                  }
                })));
    return scripted(name, app, 240, 96, scale, "wheel #area 0 6\n");
  }

  /** A text in Inter at 14 and JetBrains Mono at 12 pixels, wrapped, dark on white. */
  static El paragraph(String text) {
    return col()
        .wFull()
        .hFull()
        .padding(6)
        .gap(4)
        .fill(0xFFFFFFFF)
        .children(
            El.text(text).fontSize(14).color(0xFF1A1A1A).wrapText(),
            El.text(text).font(Font.mono()).fontSize(12).color(0xFF1A1A1A).wrapText());
  }

  /**
   * Two hundred different glyphs, in an atlas of pages of 64 texels with room for one page only:
   * the frame needs several, and the atlas grows for it.
   */
  private static RenderCase textPages(float scale) {
    Atlas atlas = new Atlas(64, 64 * 64, 4096);
    RenderCase c = text(
        "text-pages", paragraph(UPPER + " " + LOWER), 300, 160, scale, TextRendering.LINUX, atlas);
    assertTrue(atlas.pages().size() > 2, atlas.pages().size() + " pages");
    return c;
  }

  /**
   * Text cut by rounded clips: by their curved corners and straight edges, nested, at fractional
   * positions, dark on light and light on dark, and a clip whose corner cuts through a glyph.
   */
  private static El clippedText() {
    El inner = el().absolute(118.4f, 46.3f)
        .size(100, 50)
        .radius(16)
        .clip()
        .fill(0xFFF8FAFC)
        .child(El.text("Größe & Söhne").fontSize(14).color(0xFF111827).absolute(-10, -5))
        .child(
            El.text("Kunde Müller 1.234,56 €").fontSize(13).color(0xFF1F2937).absolute(-20.3f, 17))
        .child(El.text("Köln: AVATAR")
            .font(Font.mono())
            .fontSize(12)
            .color(0xFF6B6B6B)
            .absolute(44, 36));
    El outer = el().absolute(10.5f, 8.25f)
        .size(200, 100)
        .radius(24)
        .clip()
        .fill(0xFF1E1F22)
        .child(El.text("Zeile 1: Größe & Söhne GmbH, Köln")
            .fontSize(14)
            .color(0xFFE4E4E7)
            .absolute(-6, -4))
        .child(El.text("SELECT id FROM kunden; -- ÄÖÜ")
            .font(Font.mono())
            .fontSize(13)
            .color(0xFFDCDCDC)
            .absolute(4.6f, 26))
        .child(El.text("am runden Rand entlang geschnitten")
            .fontSize(12)
            .color(0xFF9CA3AF)
            .absolute(-30, 86))
        .child(inner);
    return el().wFull().hFull().fill(0xFF101014).child(outer);
  }

  /**
   * Text under translucent boxes, translucent boxes under text, and text over text: blending of
   * glyphs with rectangles in both orders, in one draw call.
   */
  private static El overlappingText() {
    return el().wFull()
        .hFull()
        .fill(0xFFF5F5F4)
        .children(
            // Text, then a translucent box over part of it.
            El.text("Kunde Müller, Köln").fontSize(14).color(0xFF1A1A1A).absolute(8, 8),
            el().absolute(60.5f, 4.25f).size(70, 26).radius(6).fill(0x803B82F6),
            // A translucent dark box, then light text over it.
            el().absolute(8, 40).size(150, 34).radius(8).fill(0xB0111827),
            El.text("1.234,56 € AVATAR").fontSize(13).color(0xFFF9FAFB).absolute(14.3f, 48),
            // Translucent text over translucent text.
            El.text("Größe").fontSize(14).color(0xC0DC2626).absolute(8, 84),
            El.text("Söhne").fontSize(14).color(0xA02563EB).absolute(14.5f, 88),
            // Light text on a dark panel, under a translucent white bar.
            el().absolute(160, 8).size(72, 104).fill(0xFF1E1F22),
            El.text("SELECT id")
                .font(Font.mono())
                .fontSize(12)
                .color(0xFFE4E4E7)
                .absolute(166, 26),
            el().absolute(150, 30).size(90, 12).fill(0x60FFFFFF),
            // Gray text under its translucent white background box, light text fading out.
            El.text("Zeile 2").fontSize(12).color(0xFF999999).absolute(170, 60).opacity(0.5f),
            el().absolute(166, 58).size(60, 20).radius(4).fill(0x40FFFFFF));
  }

  // ---- scenes that stress the formulas ------------------------------------------------------

  private static final int BACKGROUND = 0xFF15161C;

  private static Scene background() {
    Scene scene = new Scene();
    scene.rect(0, 0, 160, 100, 0, 0, BACKGROUND, 0);
    return scene;
  }

  /** Edges that cover a pixel in part: fractional positions and sizes, hairlines. */
  private static Scene edges() {
    Scene scene = background();
    for (int i = 0; i < 8; i++) {
      float shift = i / 8f;
      scene.rect(4 + i * 19 + shift, 4 + shift, 13.3f + shift, 9.6f, 0, 0, 0xFFFFFFFF, 0);
      scene.rect(4 + i * 19 + shift, 18 + shift / 2, 0.25f + i * 0.25f, 30, 0, 0, 0xFFE0F0FF, 0);
      scene.rect(10 + i * 19, 18 + shift, 9, 0.2f + i * 0.2f, 0, 0, 0xFF60A5FA, 0);
      scene.rect(4 + i * 19.37f, 54 + i * 0.37f, 15.5f, 15.5f, 3.3f, 0, 0xFFF97316, 0);
    }
    // A shape whose edges lie on pixel centers at every scale tested, and a huge one.
    scene.rect(4.5f, 76.5f, 40, 20, 0, 0, 0xFF22C55E, 0);
    scene.rect(52.25f, 76.75f, 1e4f, 1e4f, 0, 0, 0xFFA855F7, 0);
    return scene;
  }

  /** Borders: hairline to thick, wider than half the rectangle, translucent, without a fill. */
  private static Scene borders() {
    Scene scene = background();
    float[] widths = {0.5f, 1, 1.5f, 3, 6.5f};
    for (int i = 0; i < widths.length; i++) {
      float x = 4 + i * 31;
      scene.rect(x, 4, 26, 20, 0, widths[i], 0xFF2563EB, 0xFFF8FAFC);
      scene.rect(x + 0.3f, 28.4f, 26, 20, 8, widths[i], 0xFF1E293B, 0xFFFACC15);
      // The radius smaller than the border: the inside has square corners.
      scene.rect(x, 52, 26, 20, 2, widths[i] + 1, 0xFF0EA5E9, 0xFFEF4444);
      // Translucent border over an opaque fill, and a border with nothing inside.
      scene.rect(x, 76, 26, 20, 5, widths[i], 0xFF334155, 0x8022C55E);
      scene.rect(x + 13, 80, 12, 12, 6, widths[i], 0x00000000, 0xC0FFFFFF);
    }
    // A border wider than half of the rectangle leaves no fill.
    scene.rect(150, 4, 8, 8, 2, 5, 0xFFFF00FF, 0xFF00FFFF);
    return scene;
  }

  /** Corner radii from none to more than half the side, and rectangles smaller than a pixel. */
  private static Scene radii() {
    Scene scene = background();
    float[] radii = {-3, 0, 0.25f, 0.75f, 2, 5.5f, 11, 100};
    for (int i = 0; i < radii.length; i++) {
      float x = 3 + i * 19.5f;
      scene.rect(x, 4, 16, 16, radii[i], 0, 0xFFE2E8F0, 0);
      scene.rect(x, 24, 17.5f, 9, radii[i], 0, 0xFF38BDF8, 0);
      scene.rect(x + 0.4f, 37.4f, 6.4f, 30, radii[i], 0, 0xFFFB7185, 0);
    }
    float[] tiny = {0.1f, 0.4f, 0.5f, 0.8f, 1, 1.5f, 2.2f};
    for (int i = 0; i < tiny.length; i++) {
      float x = 4 + i * 12.3f;
      scene.rect(x, 74, tiny[i], tiny[i], tiny[i] / 2, 0, 0xFFFFFFFF, 0);
      scene.rect(x, 80, tiny[i], 12, 0, 0, 0xFFFDE047, 0);
      scene.rect(x + 3, 84.3f, 6, tiny[i], 0, 0, 0xFFA3E635, 0);
    }
    return scene;
  }

  /** Translucent rectangles over each other, up to six deep. */
  private static Scene overlaps() {
    Scene scene = background();
    int[] colors = {0x803B82F6, 0x60EF4444, 0xA022C55E, 0x40FACC15, 0xC0A855F7, 0x30FFFFFF};
    for (int i = 0; i < colors.length; i++) {
      scene.rect(8 + i * 11.5f, 6 + i * 7.25f, 60, 40, 9, 0, colors[i], 0);
    }
    for (int i = 0; i < 6; i++) {
      scene.rect(100.5f, 10, 50, 80, 25, 0, 0x33FFFFFF, 0);
      scene.rect(106 + i * 2, 20 + i * 3, 20, 30, 4, 1.5f, 0x2010B981, 0x60F59E0B);
    }
    scene.rect(4, 70, 90, 26, 13, 2, 0x40000000, 0x80FFFFFF);
    return scene;
  }

  /** Rounded clips, nested and cutting through rectangles, borders and translucent groups. */
  private static El clips() {
    El inner = el().absolute(30.5f, 12.25f)
        .size(70, 40)
        .radius(12)
        .clip()
        .fill(0xFF1F2937)
        .border(1.5f, 0xFF9CA3AF)
        .child(el().absolute(-10, -6).size(40, 30).radius(6).fill(0xFF3B82F6))
        .child(el().absolute(52, 20).size(40, 40).radius(20).fill(0xC0F43F5E))
        .child(el().absolute(10.3f, 30.6f).size(50, 8).border(2, 0xFFFDE047));
    El outer = el().absolute(8.5f, 8.5f)
        .size(110, 80)
        .radius(20)
        .clip()
        .fill(0xFF0F172A)
        .child(el().absolute(-15, 50).size(60, 60).radius(8).fill(0xFF22C55E))
        .child(el().absolute(80, -10).size(60, 30).fill(0xFFF59E0B))
        .child(inner)
        .child(el().absolute(5, 60)
            .size(100, 30)
            .opacity(0.5f)
            .clip()
            .radius(6)
            .child(el().absolute(-4, 4).size(60, 30).radius(4).fill(0xFFFFFFFF))
            .child(el().absolute(40, -8).size(80, 20).radius(10).fill(0xFFA855F7)));
    El thin = el().absolute(124.25f, 10)
        .size(28, 80)
        .radius(14)
        .clip()
        .fill(0xFF334155)
        .child(el().absolute(-6, 20.5f).size(40, 0.7f).fill(0xFFFFFFFF))
        .child(el().absolute(10, -5).size(8, 100).radius(4).fill(0x8038BDF8));
    return col().wFull().hFull().fill(BACKGROUND).child(outer).child(thin);
  }

  /**
   * A rounded scroll area with both bars, scrolled to fractional offsets so that the thumbs lie
   * between pixels, translucent over boxes that pass under them and cut by the rounded clip at the
   * corners, and the vertical thumb under the pointer in its other color.
   */
  private static RenderCase bars(String name, float scale) {
    Scrollbars look = new Scrollbars(7, 2.5f, 3.5f, 20, 0xB0A1A1AA, 0xE0D4D4D8, 0xFFFFFFFF);
    App<Object> app = new App<>(new Object(), s -> {
      El area = col()
          .key("area")
          .size(140, 80)
          .scrollBoth()
          .radius(14)
          .padding(4)
          .gap(3)
          .fill(0xFF1F2937)
          .scrollbars(look);
      for (int i = 0; i < 12; i++) {
        area.child(el().size(250, 13).radius(4).fill(i % 2 == 0 ? 0xFF3B82F6 : 0xFFF59E0B));
      }
      return col().wFull().hFull().padding(10).fill(BACKGROUND).child(area);
    });
    app.resize(160, 100, scale);
    app.frame();
    app.wheel(80, 50, 37.3f, 23.6f);
    app.frame();
    Scrollbars.Bar bar = app.tree().children().getFirst().verticalBar();
    app.pointerMove(bar.thumbX() + 3, bar.thumbY() + 5);
    app.frame();
    return scene(name, app.scene(), 160, 100, scale);
  }

  /**
   * Shadows, on light at the left and on dark at the right: a card lifted by a tight and a wide
   * shadow, text over a shadow, translucent boxes over a shadow and with one of their own, a panel
   * whose rounded clip cuts the shadows of its children, a card at half opacity with a third,
   * sharp shadow, two cards whose shadows overlap, a wide blur, a sharp one, a colored glow and a
   * pill.
   */
  private static El shadows() {
    Shadow tight = new Shadow(0, 1, 3, 0, 0x33000000);
    Shadow wide = new Shadow(0, 6, 16, 0, 0x29000000);
    El light = el().absolute(0, 0)
        .size(120, 160)
        .fill(0xFFF5F5F4)
        .children(
            el().absolute(10.5f, 8.25f)
                .size(46, 30)
                .radius(6)
                .fill(0xFFFFFFFF)
                .shadow(tight, wide)
                .child(El.text("Karte").fontSize(12).color(0xFF1A1A1A).absolute(6, 8)),
            El.text("unter Text").fontSize(13).color(0xFF1F2937).absolute(8, 38),
            el().absolute(66, 8)
                .size(44, 30)
                .radius(15)
                .fill(0x803B82F6)
                .shadow(new Shadow(2, 3, 8, 1, 0x40000000)),
            el().absolute(76, 30).size(36, 18).radius(4).fill(0x60EF4444),
            el().absolute(8, 62)
                .size(104, 40)
                .radius(14)
                .clip()
                .fill(0xFFE7E5E4)
                .children(
                    el().absolute(-6, 12.3f)
                        .size(40, 20)
                        .radius(5)
                        .fill(0xFFFFFFFF)
                        .shadow(new Shadow(0, 4, 12, 2, 0x4D000000)),
                    el().absolute(70, 18)
                        .size(40, 30)
                        .radius(8)
                        .fill(0xFFFAFAF9)
                        .shadow(tight, wide)),
            el().absolute(8, 112)
                .size(40, 36)
                .radius(8)
                .fill(0xFFFFFFFF)
                .opacity(0.5f)
                .shadow(tight, wide, new Shadow(2.3f, 2.7f, 0, 0, 0x59000000)),
            el().absolute(56, 110).size(34, 26).radius(6).fill(0xFFFFFFFF).shadow(tight, wide),
            el().absolute(74.5f, 124.5f)
                .size(34, 26)
                .radius(6)
                .fill(0xFFFFFFFF)
                .shadow(tight, wide));
    El dark = el().absolute(120, 0)
        .size(120, 160)
        .fill(0xFF1B1C1F)
        .children(
            el().absolute(12, 10)
                .size(48, 34)
                .radius(8)
                .fill(0xFF2D2E33)
                .shadow(new Shadow(0, 2, 4, 0, 0x80000000), new Shadow(0, 8, 24, 0, 0x66000000)),
            El.text("SELECT 1").font(Font.mono()).fontSize(12).color(0xFFE4E5E9).absolute(14, 44),
            el().absolute(72, 12)
                .size(36, 30)
                .fill(0xFF2D2E33)
                .shadow(new Shadow(3.3f, 2.6f, 0, 0, 0xFF000000)),
            el().absolute(14, 70)
                .size(40, 30)
                .radius(10)
                .fill(0xFF26262E)
                .shadow(new Shadow(0, 0, 18, 2, 0xB33B82F6)),
            el().absolute(66, 64)
                .size(44, 44)
                .radius(6)
                .fill(0xFF2D2E33)
                .shadow(new Shadow(0, 10, 60, 0, 0x99000000)),
            el().absolute(10, 122)
                .size(100, 22)
                .radius(11)
                .fill(0xFF3A3B42)
                .shadow(new Shadow(0, 3, 6, -1, 0x99000000), new Shadow(-4, 0, 10, 0, 0x4022C55E)));
    return el().wFull().hFull().children(light, dark);
  }

  /**
   * Borders per side and radii per corner at fractional places and sizes: one side alone, two
   * unequal ones meeting at a rounded corner, wider than the radius, a border as wide as the box,
   * translucent over each other.
   */
  private static Scene sides() {
    Scene scene = new Scene();
    scene.rect(0, 0, 160, 100, 0, 0, BACKGROUND, 0);
    float[][] borders = {
      {0, 0, 1, 0}, {1.5f, 0, 0, 3}, {2, 4, 2, 4}, {0.5f, 1, 2.5f, 6}, {5, 0, 5, 0}, {12, 12, 12, 0}
    };
    float[][] radii = {
      {0, 0, 0, 0}, {6, 6, 6, 6}, {10, 0, 4, 2.5f}, {3.3f, 14, 0, 8}, {12, 12, 0, 0}, {20, 1, 20, 1}
    };
    for (int i = 0; i < borders.length; i++) {
      float x = 4 + i * 26.3f;
      scene.rect(x, 4.25f, 23, 26, radii[i], borders[i], 0xFF2563EB, 0xFFF8FAFC);
      scene.rect(
          x + 0.4f,
          34.5f,
          22,
          26,
          radii[(i + 2) % radii.length],
          borders[i],
          0xFF1E293B,
          0xFFFACC15);
      scene.rect(
          x,
          64.75f,
          23,
          30,
          radii[(i + 4) % radii.length],
          borders[(i + 3) % 6],
          0x80F97316,
          0xC0FFFFFF);
    }
    return scene;
  }

  /** Translucent shapes over nothing: the image keeps their alpha. */
  private static Scene transparent() {
    Scene scene = new Scene();
    scene.rect(10.5f, 10.5f, 60, 40, 12, 0, 0x803B82F6, 0);
    scene.rect(40.25f, 30.25f, 60, 40, 20, 3, 0x40EF4444, 0xFFFFFFFF);
    scene.rect(110, 10, 40, 80, 20, 0, 0x08FFFFFF, 0);
    scene.rect(4, 80, 100, 0.5f, 0, 0, 0xFF22C55E, 0);
    scene.rect(4, 90.3f, 100, 6, 3, 1, 0x00000000, 0xFFFACC15);
    return scene;
  }

  /**
   * Images inside rounded elements with uneven borders (elliptic inner corners): tight content box,
   * padded content box, and COVER clipped to both.
   */
  private static El imageEllipticClip() {
    Image photo = Examples.image("elliptic", Examples.photo(40, 24), 1);
    return el().size(160, 64)
        .fill(BACKGROUND)
        .children(
            El.image(photo)
                .absolute(6, 12)
                .size(40, 40)
                .radius(20)
                .border(12, 2, 12, 2, 0xFF38BDF8)
                .fit(Image.Fit.FILL),
            El.image(photo)
                .absolute(54, 8)
                .size(48, 48)
                .radius(16)
                .border(10, 2, 2, 2, 0xFFFACC15)
                .padding(4)
                .fill(0xFF1E293B)
                .fit(Image.Fit.FILL),
            El.image(photo)
                .absolute(110, 8)
                .size(44, 48)
                .radius(18, 4, 14, 10)
                .border(10, 2, 4, 2, 0xFFF472B6)
                .padding(3)
                .fill(0xFF1E293B)
                .fit(Image.Fit.COVER));
  }

  /**
   * Rounded, bordered, translucent elements with linear and elliptical radial backgrounds at a
   * fractional scale, plus a gradient clipped by a rounded ancestor.
   */
  private static El backgrounds() {
    return el().size(240, 140)
        .fill(BACKGROUND)
        .children(
            el().absolute(10.25f, 12.5f)
                .size(100, 56)
                .radius(12)
                .fill(0xCC1E293B)
                .border(2, 0xCC94A3B8)
                .opacity(0.85f)
                .background(Background.linear(
                    Len.percent(0),
                    Len.percent(0),
                    Len.percent(1),
                    Len.percent(1),
                    0xD93B82F6,
                    0x40EC4899)),
            el().absolute(124.5f, 12.5f)
                .size(104, 56)
                .radius(16, 6, 14, 4)
                .fill(0xCC1E293B)
                .border(2, 0xCC94A3B8)
                .opacity(0.8f)
                .background(Background.radial(
                    Len.percent(0.3f),
                    Len.px(16),
                    Len.percent(0.85f),
                    Len.px(44),
                    0xE638BDF8,
                    Colors.TRANSPARENT)),
            el().absolute(12, 80.25f)
                .size(216, 48)
                .radius(10)
                .clip()
                .fill(0xFF181920)
                .child(el().absolute(-12, -8)
                    .size(240, 64)
                    .radius(14)
                    .border(1.5f, 0x80F8FAFC)
                    .background(Background.radial(
                        Len.percent(0.5f),
                        Len.percent(0.5f),
                        Len.percent(0.6f),
                        Len.percent(0.9f),
                        0xB322C55E,
                        0x33F97316))));
  }

  /**
   * Rounded, bordered, translucent elements with diagonal, horizontal and clipped striped
   * backgrounds at a fractional scale.
   */
  private static El stripedBackgrounds() {
    return el().size(200, 96)
        .fill(BACKGROUND)
        .children(
            el().absolute(10.25f, 10.5f)
                .size(180, 28)
                .radius(14)
                .fill(0xCC1E293B)
                .border(2, 0xCC94A3B8)
                .opacity(0.9f)
                .background(Background.stripes(0xB394A3B8, 1, 5, -45)),
            el().absolute(10.5f, 48.25f)
                .size(84, 38)
                .radius(8)
                .fill(0xFF1E293B)
                .border(1.5f, 0xFF64748B)
                .background(Background.stripes(0xFF94A3B8, 1, 5, 0)),
            el().absolute(106, 48.25f)
                .size(84, 38)
                .radius(10)
                .clip()
                .fill(0xFF181920)
                .child(el().absolute(-8, -6)
                    .size(100, 50)
                    .radius(12)
                    .border(2, 0x80F8FAFC)
                    .background(Background.stripes(0xCC38BDF8, 1.5f, 4.5f, 90))));
  }

  /**
   * Image backgrounds in rounded elements with uneven borders at a fractional scale: COVER clipped
   * to elliptic inner corners and padding box, CONTAIN with transparent disk over fill, and a child
   * painted over it.
   */
  private static El imageBackgrounds() {
    Image photo = Examples.image("bg-photo", Examples.photo(48, 24), 1);
    Image disk = Examples.image("bg-disk", Examples.disk(32), 1);
    return el().size(200, 80)
        .fill(BACKGROUND)
        .children(
            el().absolute(8.25f, 8.5f)
                .size(88, 60)
                .padding(6)
                .radius(16, 6, 14, 10)
                .fill(0xFF1E293B)
                .border(10, 2, 4, 2, 0xFF38BDF8)
                .background(Background.image(photo, Image.Fit.COVER))
                .child(el().size(24, 12).radius(4).fill(0xCC0F172A)),
            el().absolute(106.5f, 8.5f)
                .size(84, 60)
                .radius(14)
                .fill(0xFF1E293B)
                .border(2, 6, 2, 6, 0xFFFACC15)
                .opacity(0.85f)
                .background(Background.image(disk, Image.Fit.CONTAIN)));
  }

  /**
   * Shader backgrounds returning solid colors from {@code values[0]} inside rounded, bordered,
   * translucent and clipped elements at a fractional scale, compared against CPU rendering of the
   * same solid colors as fallbacks.
   */
  private static El shaderBackgrounds() {
    Shader solid = new Shader("""
        fn shade(position: vec2f, size: vec2f) -> vec4f {
          return values[0];
        }
        """);
    int blue = 0xD93B82F6;
    int green = 0xB322C55E;
    return el().size(220, 96)
        .fill(BACKGROUND)
        .children(
            el().absolute(10.25f, 12.5f)
                .size(92, 68)
                .radius(16, 6, 14, 8)
                .fill(0xCC1E293B)
                .border(2, 6, 2, 4, 0xCC94A3B8)
                .borderColors(0xCC94A3B8, 0xCC94A3B8, 0xCC94A3B8, 0) // the left one takes room
                .opacity(0.85f)
                .background(Background.shader(
                    solid,
                    srgb(blue),
                    Background.linear(Len.ZERO, Len.ZERO, Len.percent(1), Len.ZERO, blue, blue))),
            el().absolute(114, 12.25f)
                .size(94, 68)
                .radius(12)
                .clip()
                .fill(0xFF181920)
                .child(el().absolute(-10, -8)
                    .size(114, 84)
                    .radius(14)
                    .border(2, 0x80F8FAFC)
                    .background(Background.shader(
                        solid,
                        srgb(green),
                        Background.linear(
                            Len.ZERO, Len.ZERO, Len.percent(1), Len.ZERO, green, green)))));
  }

  private static float[] srgb(int argb) {
    return new float[] {
      ((argb >> 16) & 0xFF) / 255f,
      ((argb >> 8) & 0xFF) / 255f,
      (argb & 0xFF) / 255f,
      (argb >>> 24) / 255f
    };
  }
}
