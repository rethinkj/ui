package com.rethinkj.ui.render;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.render.GpuComparison.assertMatches;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Background;
import com.rethinkj.ui.Band;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Examples;
import com.rethinkj.ui.Image;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.Shader;
import com.rethinkj.ui.Shadow;
import com.rethinkj.ui.Vector;
import com.rethinkj.ui.gpu.Device;
import com.rethinkj.ui.gpu.GpuException;
import com.rethinkj.ui.layout.Flex;
import com.rethinkj.ui.text.Atlas;
import com.rethinkj.ui.text.Font;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Exercise the GPU renderer and compare the shared scenes with the CPU. {@link GpuComparison}
 * explains the tolerances and saves images in {@code target/gpu-vs-cpu} on failure.
 */
class GpuRendererTest {
  private static GpuRenderer gpu;

  @BeforeAll
  static void open() {
    gpu = openOrSkip(GpuRenderer::create);
    // In the same natives module as wgpu-native, so this skips only if that one is incomplete.
    TextLibraries.assumeLoaded();
  }

  @AfterAll
  static void close() {
    if (gpu != null) {
      gpu.close();
    }
  }

  /** A renderer, or the test is skipped with a message that says what is missing. */
  private static GpuRenderer openOrSkip(Supplier<GpuRenderer> create) {
    try {
      return create.get();
    } catch (UnsatisfiedLinkError e) {
      assumeTrue(
          false,
          "Skipped: wgpu-native cannot be loaded (no natives module for this"
              + " platform on the class path?). " + e.getMessage());
    } catch (GpuException e) {
      if (e.kind() == GpuException.Kind.ADAPTER_UNAVAILABLE) {
        assumeTrue(false, "Skipped: no GPU adapter on this machine. " + e.wgpuMessage());
      }
      throw e;
    }
    throw new AssertionError("unreachable");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("com.rethinkj.ui.render.RenderCase#all")
  void theGpuDrawsWhatTheCpuDraws(RenderCase c) {
    assertMatches(gpu, c);
  }

  private static Background brokenShader() {
    Shader broken = new Shader("fn shade(position: vec2f, size: vec2f) -> vec4f { return nope; }");
    return Background.shader(broken, null, null);
  }

  @Test
  void invalidShaderWgslThrowsGpuExceptionWithoutBreakingRenderer() {
    El bad = el().size(40, 40).background(brokenShader());
    Flex.layout(bad, 40, 40);
    Scene badScene = Scene.of(bad, 1);
    GpuException error = assertThrows(GpuException.class, () -> gpu.render(badScene, 40, 40, 1));
    assertFalse(error.wgpuMessage().isEmpty(), "compiler message carried in GpuException");

    // The renderer stays usable after a failed shader compile.
    El ok = el().size(40, 40).fill(0xFF22C55E);
    Flex.layout(ok, 40, 40);
    assertMatches(gpu, RenderCase.scene("after-bad-shader", Scene.of(ok, 1), 40, 40, 1));
  }

  /** The windows' context that {@code Window.open} has made on another thread works on this one. */
  @Test
  void theWindowsContextMadeAheadWorksOnTheThreadThatTakesIt() {
    GpuContext.prepare();
    GpuContext[] context = new GpuContext[1];
    GpuRenderer renderer = openOrSkip(() -> new GpuRenderer(context[0] = GpuContext.forWindows()));
    try {
      assertEquals(1, context[0].pipelines()); // compiled ahead, for BGRA8_UNORM_SRGB
    } finally {
      renderer.close();
      context[0].release();
    }
  }

  /**
   * A closing renderer takes the images only it showed off the GPU, and a hold keeps the windows'
   * context, with its device and pipelines, while no renderer is open.
   */
  @Test
  void aHoldKeepsTheWindowsContextAndAClosingRendererTakesItsImagesAlong() {
    GpuContext[] context = new GpuContext[1];
    GpuRenderer first = openOrSkip(() -> new GpuRenderer(context[0] = GpuContext.forWindows()));
    GpuPresenter.Hold hold = GpuPresenter.hold();
    try {
      GpuRenderer second = new GpuRenderer(GpuContext.forWindows());
      Image a = Image.of(Examples.photo(64, 48));
      Image b = Image.of(Examples.photo(48, 64));
      first.render(scene(El.image(a).absolute(0, 0)), 120, 120, 1);
      second.render(scene(El.image(b).absolute(0, 0)), 120, 120, 1);
      first.close();
      context[0].release();
      assertEquals(b.bytes(), context[0].imageBytes(), "only b, which the second still shows");

      Device device = context[0].device(null);
      int pipelines = context[0].pipelines();
      second.close();
      context[0].release();
      assertFalse(context[0].isClosed(), "the hold keeps it");
      assertEquals(0, context[0].imagesResident());

      assertSame(context[0], GpuContext.forWindows());
      GpuRenderer third = new GpuRenderer(context[0]);
      assertSame(device, context[0].device(null));
      third.render(scene(El.image(a).absolute(0, 0)), 120, 120, 1);
      assertEquals(pipelines, context[0].pipelines(), "nothing compiled again");
      third.close();
      context[0].release();
      hold.close();
      assertTrue(context[0].isClosed());
    } finally {
      hold.close();
      while (!context[0].isClosed()) { // the thread's windows' context must not outlive the test
        context[0].release();
      }
    }
  }

  @Test
  void anImageGoesToTheGpuOnceAndIsGivenUpBeyondTheMemory() {
    Image a = Image.of(Examples.photo(64, 48));
    Image b = Image.of(Examples.photo(48, 64));
    Image c = Image.of(Examples.disk(40));
    long uploads = gpu.imageUploads();
    Scene first = scene(
        El.image(a).absolute(0, 0),
        El.image(b).absolute(70, 0),
        El.image(a).absolute(0, 50).size(32, 24));
    gpu.render(first, 120, 120, 1);
    assertEquals(2, gpu.imageUploads() - uploads, "two images, the first drawn twice");
    gpu.render(first, 120, 120, 1);
    gpu.render(scene(El.image(b).absolute(4, 4)), 120, 120, 1);
    assertEquals(2, gpu.imageUploads() - uploads, "nothing new, nothing uploaded");

    // Room for a and c only: b, drawn least recently, is given up, and comes back when drawn.
    Scene tight = scene(El.image(a).absolute(0, 0), El.image(c).absolute(70, 0))
        .imageMemory(a.bytes() + c.bytes());
    assertMatches(gpu, RenderCase.scene("tight", tight, 120, 120, 1));
    assertEquals(3, gpu.imageUploads() - uploads);
    assertTrue(gpu.imageBytes() <= a.bytes() + c.bytes(), gpu.imageBytes() + " bytes");
    Scene back = scene(El.image(b).absolute(0, 0)).imageMemory(0);
    assertMatches(gpu, RenderCase.scene("back", back, 120, 120, 1));
    assertEquals(4, gpu.imageUploads() - uploads, "b again");
    assertEquals(1, gpu.imagesResident(), "only the scene's own, though beyond the memory");

    // A scene without images gives up those beyond its memory too.
    gpu.render(scene().imageMemory(0), 120, 120, 1);
    assertEquals(0, gpu.imagesResident(), "no scene shows b any more");
    assertEquals(0, gpu.imageBytes());
  }

  /** A scene of these elements on a light background, laid out for 120 by 120. */
  private static Scene scene(El... children) {
    El root = el().size(120, 120).fill(0xFFF5F5F4).children(children);
    Flex.layout(root, 120, 120);
    return Scene.of(root, 1);
  }

  @Test
  void aDialogRedrawsOverItsBackdropUntilTheImageClipOrScrimChanges() {
    class View {
      Image picture = Image.of(Examples.disk(48));
      int radius = 4;
      int scrim = 0x66000000;
      int panel = 0xFF3B82F6;

      El build() {
        return el().size(64, 64)
            .fill(0xFFF5F5F4)
            .child(el().size(48, 48).clip().radius(radius).child(El.image(picture)))
            .overlay(el().size(18, 18).fill(panel).centerInWindow().modal().scrim(scrim));
      }
    }
    View view = new View();
    App<View> app = new App<>(view, View::build);
    app.resize(64, 64, 1);
    long hits = gpu.backdropHits();
    redraw(app, "dialog");
    redraw(app, "dialog-capture");
    view.panel = 0xFF22C55E;
    redraw(app, "dialog-reuse");
    assertEquals(hits + 1, gpu.backdropHits());
    view.picture = Image.of(Examples.photo(48, 48));
    redraw(app, "dialog-image");
    redraw(app, "dialog-new-image");
    view.radius = 22;
    redraw(app, "dialog-clip");
    redraw(app, "dialog-new-clip");
    view.scrim = 0xAA202020;
    redraw(app, "dialog-scrim");
    redraw(app, "dialog-new-scrim");
    assertMatches(gpu, RenderCase.scene("dialog-scale", app.scene(), 32, 32, 2));
    view.scrim = 0;
    redraw(app, "dialog-clear");
    assertEquals(hits + 1, gpu.backdropHits());
  }

  private static void redraw(App<?> app, String name) {
    app.invalidate();
    app.frame();
    assertMatches(gpu, RenderCase.scene(name, app.scene(), 64, 64, 1));
  }

  @Test
  void aLongerStatusUnderAScrimLeavesThePanelAfterItInPlace() {
    var app = new App<>(
        new String[1],
        status -> el().size(200, 100)
            .fill(0x80203040)
            .child(El.text(status[0]).fontSize(10).absolute(8, 8))
            .child(el().absolute(8, 32).size(184, 60).fill(0x90A0B0CC))
            .overlay(
                el().size(32, 24).fill(0xB0225588).centerInWindow().modal().scrim(0x50203040)));
    app.textRendering(TextRendering.LINUX);
    app.resize(200, 100, 1.25f);
    long hits = gpu.backdropHits();
    int frame = 0;
    for (String status : List.of("Ready", "Ready", "Preparing a new preview", "Ready")) {
      app.state()[0] = status;
      app.invalidate();
      app.frame();
      assertMatches(gpu, RenderCase.scene("status-" + frame++, app.scene(), 200, 100, 1.25f));
    }
    assertEquals(hits + 2, gpu.backdropHits(), "both growing and shrinking the status");
  }

  /** Moving levels and peak marks on 27 stereo strips, all in one small area. */
  private static El meters(int step) {
    El meters = el().absolute(39, 100).size(162, 20);
    for (int i = 0; i < 54; i++) {
      int height = 6 + (i + step) % 9;
      meters.child(el().absolute(3 * i, 20 - height).size(2, height).fill(0xB040EE88));
      meters.child(el().absolute(3 * i, 17 - height).size(2, 1).fill(0xDDEEBB55));
    }
    return meters;
  }

  @Test
  void movingTextShadowsAndMetersUnderADialogLeaveNoTraceOnATranslucentWindow() {
    class View {
      int step;
      int scrim = 0x60203040;
      Background effect;

      El build() {
        float level = 52 - 6 * step;
        return el().size(240, 128)
            .fill(0x50172844)
            .child(el().absolute(24, 22)
                .size(12, 72)
                .clip()
                .bands(new Band(0, level, 68, 11, level - 4, 66, 0xA044EE77)))
            .child(el().absolute(60 + step * 4, 0).size(2, 128).fill(0xBCDDAA88))
            .child(meters(step))
            .child(el().absolute(103 + step * 4, 12)
                .size(19, 12)
                .radius(3)
                .fill(0x90647BA3)
                .shadow(new Shadow(-1.5f, 2.25f, 4, 1, 0xDDF3BA77)))
            .child(El.text(step % 2 == 0 ? "9" : "100").absolute(151, 16))
            .child(step % 2 == 0 ? el().absolute(158, 19).size(5, 6).fill(0x80445566) : null)
            .overlay(el().size(96, 48)
                .centerInWindow()
                .modal()
                .scrim(scrim)
                .fill(0xF0404040)
                .background(effect));
      }
    }
    View view = new View();
    App<View> app = new App<>(view, View::build);
    app.textRendering(TextRendering.LINUX);
    app.resize(240, 128, 1.25f);
    long hits = gpu.backdropHits();
    for (view.step = 0; view.step < 5; view.step++) {
      app.invalidate();
      app.frame();
      assertMatches(gpu, RenderCase.scene("moving-" + view.step, app.scene(), 240, 128, 1.25f));
    }
    assertEquals(hits + 3, gpu.backdropHits(), "after the first frame and the capture");

    // Recording fails after the meter moves. Retry that same position, whose pixels never
    // reached the saved texture even though the snapshot already has the new instances.
    view.effect = brokenShader();
    app.invalidate();
    app.frame();
    assertThrows(GpuException.class, () -> gpu.render(app.scene(), 300, 160, 1.25f));
    assertEquals(hits + 3, gpu.backdropHits(), "the failed frame was never submitted");
    view.effect = null;
    app.invalidate();
    app.frame();
    assertMatches(gpu, RenderCase.scene("moving-retry", app.scene(), 240, 128, 1.25f));

    view.scrim = 0x70405060;
    app.invalidate();
    app.frame();
    assertMatches(gpu, RenderCase.scene("moving-scrim", app.scene(), 240, 128, 1.25f));
    assertEquals(hits + 3, gpu.backdropHits(), "the scrim changes the entire window");
  }

  @Test
  void movingASegmentUnderAScrimRedrawsBothRoundEndsAndTheOldStroke() {
    var app = new App<>(
        new Segment[1],
        line -> el().size(128, 96)
            .fill(0x50172844)
            .segments(line[0])
            .overlay(el().size(20, 20).centerInWindow().modal().scrim(0x50203040)));
    app.resize(128, 96, 1.25f);
    long hits = gpu.backdropHits();
    int ink = 0xC0FFAA80;
    int frame = 0;
    for (Segment line : List.of(
        new Segment(38, 17, 18, 30, 2, ink),
        new Segment(16, 29, 41, 12, 12, ink),
        new Segment(41, 35, 13, 14, 8, ink),
        new Segment(13, 14, 13, 14, 6, ink),
        new Segment(-4, 92, 130, 0, 1, ink))) {
      app.state()[0] = line;
      app.invalidate();
      app.frame();
      assertMatches(gpu, RenderCase.scene("pointer-" + frame++, app.scene(), 128, 96, 1.25f));
    }
    // The first two frames establish the backdrop. The final diagonal spans the window.
    assertEquals(2, gpu.backdropHits() - hits);
  }

  @Test
  void softwareReusesThePanelsBehindMetersAndAPlayheadOnlyWithEnoughVisibleOverlap() {
    class View {
      int step;
      int panelWidth = 240;

      El build() {
        // The meters and playhead keep moving through a one-frame flash of the whole window.
        return el().size(240, 128)
            .fill(step == 3 ? 0xFF875544 : 0x60263848)
            .child(el().absolute(0, 0)
                .size(panelWidth, 128)
                .clip()
                .child(el().absolute(0, 0).size(240, 128).fill(0x80834050))
                .child(el().absolute(0, 0).size(240, 128).fill(0x80446677)))
            .child(meters(step))
            .child(el().absolute(32 + 5 * step, 0).size(2, 128).fill(0x90FFFFFF))
            .child(step % 2 == 0 ? El.text("Peak holds").fontSize(9).absolute(118, 20) : null);
      }
    }
    View view = new View();
    App<View> app = new App<>(view, View::build);
    app.textRendering(TextRendering.LINUX);
    app.resize(240, 128, 1.25f);
    for (int width : new int[] {240, 8}) {
      view.panelWidth = width;
      long hits = gpu.backdropHits();
      for (view.step = 0; view.step < 8; view.step++) {
        app.invalidate();
        app.frame();
        assertMatches(
            gpu,
            RenderCase.scene("panels-" + width + "-" + view.step, app.scene(), 240, 128, 1.25f));
      }
      // After the flash and a new capture, the label reappears at step 6 and goes at 7.
      assertEquals(width == 240 && gpu.softwareAdapter() ? 3 : 0, gpu.backdropHits() - hits);
    }
  }

  @Test
  void aLargeDialogUpdatesLocallyAfterFadingInUntilItsClipChanges() {
    class View {
      int step;
      boolean playing;

      El build() {
        int x = playing ? step * 3 : Math.max(0, step - 3);
        int width = step >= 5 && step % 2 == 1 ? 80 : 132;
        return el().size(300, 180)
            .fill(0x90506080)
            .child(el().absolute(x, 8).size(2, 164).fill(0xFF66DD99))
            .overlay(el().size(220, 124)
                .centerInWindow()
                .modal()
                .scrim(0x70203040)
                .opacity(step == 0 ? 0.5f : 1)
                .shadow(new Shadow(0, 4, 8, 1, 0xA0000000))
                .fill(0xE0203050)
                .child(El.text(step == 3 ? "Preparing a new preview" : "Ready")
                    .fontSize(11)
                    .absolute(12, 12))
                .child(el().absolute(12, 48)
                    .size(width, 30)
                    .clip()
                    .child(el().size(180, 30).fill(0xB0DDAA55))));
      }
    }
    View view = new View();
    App<View> app = new App<>(view, View::build);
    app.textRendering(TextRendering.LINUX);
    app.resize(300, 180, 1.25f);
    for (boolean playing : new boolean[] {false, true}) {
      view.playing = playing;
      boolean savedTogether = !playing && gpu.softwareAdapter();
      for (view.step = 0; view.step < 9; view.step++) {
        app.invalidate();
        app.frame();
        String name = "dialog-" + playing + "-" + view.step;
        long hits = gpu.backdropHits();
        assertMatches(gpu, RenderCase.scene(name, app.scene(), 300, 180, 1.25f));
        // After the fade and capture, both the label and the playhead can change.
        // The first clip change costs a full draw and a capture only if we saved the dialog.
        boolean recapture = savedTogether && (view.step == 5 || view.step == 6);
        assertEquals(view.step >= 3 && !recapture, gpu.backdropHits() > hits, name);
      }
    }
  }

  @Test
  void replacingAnAtlasSlotChangesTheBackdropEvenWithIdenticalInstances() {
    // Both icons fit in the atlas, but only one at a time, at the same coordinates.
    Atlas atlas = new Atlas(32, 4 * 32 * 32, 100);
    Scene first = iconDialog(atlas, false);
    gpu.render(first, 64, 64, 1);
    gpu.render(first, 64, 64, 1);
    Scene second = iconDialog(atlas, true);
    assertEquals(-1, first.data().mismatch(second.data()));
    assertMatches(gpu, RenderCase.scene("dialog-new-slot", second, 64, 64, 1));
  }

  private static Scene iconDialog(Atlas atlas, boolean round) {
    record Icon(float width, float height, boolean round) implements Vector {
      @Override
      public Pixels rasterize(int width, int height, int color) {
        return round ? Examples.disk(width) : Examples.photo(width, height);
      }
    }
    App<Icon> app = new App<>(
        new Icon(24, 24, round),
        icon -> el().size(64, 64)
            .child(El.vector(icon))
            .overlay(el().size(8, 8).centerInWindow().modal().scrim(0x66000000)));
    app.resize(64, 64, 1);
    app.frame();
    return Scene.of(app.tree(), null, 0, atlas, TextRendering.LINUX, 1);
  }

  @Test
  void aPageIsWrittenWholeWhenItAppearsAndThenOnlyWhereItChanged() {
    Atlas atlas = new Atlas();
    long writes = gpu.atlasWrites();
    long texels = gpu.atlasTexels();
    RenderCase first = RenderCase.text(
        "upload-first",
        label("Kunde Müller", 0xFF1A1A1A, 8),
        200,
        40,
        1,
        TextRendering.LINUX,
        atlas);
    assertMatches(gpu, first);
    assertEquals(1, gpu.atlasWrites() - writes, "the new page");
    assertEquals((long) Atlas.PAGE_SIZE * Atlas.PAGE_SIZE, gpu.atlasTexels() - texels, "whole");

    // The same glyphs in another color and place, twice: nothing to write.
    writes = gpu.atlasWrites();
    RenderCase recolored = RenderCase.text(
        "upload-recolored",
        label("Kunde Müller", 0xFF2563EB, 13),
        200,
        40,
        1,
        TextRendering.LINUX,
        atlas);
    assertMatches(gpu, recolored);
    gpu.render(recolored.scene(), 200, 40, 1);
    assertEquals(writes, gpu.atlasWrites(), "no change, no upload");

    // New glyphs: only the region they went to.
    texels = gpu.atlasTexels();
    RenderCase more = RenderCase.text(
        "upload-more",
        label("Kunde Müller, Köln: 1.234,56 €", 0xFF1A1A1A, 8),
        200,
        40,
        1,
        TextRendering.LINUX,
        atlas);
    Atlas.Region changed = atlas.pages().getFirst().changed();
    assertMatches(gpu, more);
    assertEquals(writes + 1, gpu.atlasWrites());
    assertEquals((long) changed.width() * changed.height(), gpu.atlasTexels() - texels);
    assertTrue(gpu.atlasTexels() - texels < 128 * 128, changed + " is a few glyphs");
  }

  @Test
  void aPageThatTheAtlasEmptiedIsWrittenWholeAgain() {
    // Room for one page of 64 texels: each frame needs more, so the atlas grows for it, and
    // empties pages of the frame before for the next.
    Atlas atlas = new Atlas(64, 64 * 64, 4096);
    RenderCase upper = RenderCase.text(
        "pages-upper",
        RenderCase.paragraph(RenderCase.UPPER),
        300,
        120,
        2,
        TextRendering.LINUX,
        atlas);
    int pages = atlas.pages().size();
    assertTrue(pages >= 3, pages + " pages");
    assertMatches(gpu, upper);

    RenderCase lower = RenderCase.text(
        "pages-lower",
        RenderCase.paragraph(RenderCase.LOWER),
        300,
        120,
        2,
        TextRendering.LINUX,
        atlas);
    // The pages the second frame did not need are dropped, beyond the bytes.
    List<Atlas.Page> emptied =
        atlas.pages().subList(0, Math.min(pages, atlas.pages().size())).stream()
            .filter(page -> page.changed().equals(new Atlas.Region(0, 0, 64, 64)))
            .toList();
    assertFalse(emptied.isEmpty(), "a page of the first frame was emptied for the second");
    long texels = gpu.atlasTexels();
    assertMatches(gpu, lower);
    assertTrue(gpu.atlasTexels() - texels >= emptied.size() * 64L * 64);

    RenderCase again = RenderCase.text(
        "pages-upper-again",
        RenderCase.paragraph(RenderCase.UPPER),
        300,
        120,
        2,
        TextRendering.LINUX,
        atlas);
    assertMatches(gpu, again);
  }

  @Test
  void theAtlasArraysShrinkToTheAtlasBytesInTheFrameThatDropsAPage() {
    // Room for six coverage pages of 32 texels, or two and a color page; an o at 40 pixels fills
    // a page.
    Atlas atlas = new Atlas(32, 6L * 32 * 32, 100);
    int o = Font.sans().shape("o", 40, 1).glyph(0);
    atlas.nextFrame();
    for (int quarter = 0; quarter < 3; quarter++) {
      atlas.glyph(Font.sans(), 40, TextRendering.Hinting.LIGHT, o, quarter);
    }
    RenderCase blank = RenderCase.text(
        "atlas-blank",
        el().wFull().hFull().fill(0xFFFFFFFF),
        120,
        80,
        1,
        TextRendering.LINUX,
        atlas);
    gpu.render(blank.scene(), 120, 80, 1); // three pages in four layers

    RenderCase shown =
        RenderCase.text("atlas-shrunk", shrunk(), 120, 80, 1, TextRendering.LINUX, atlas);
    assertEquals(2, atlas.pages().size(), "a coverage page made room for the emoji");
    assertMatches(gpu, shown);
    assertEquals(6L * 32 * 32, gpu.atlasBytes(), "two coverage layers and one color layer");
    RenderCase alone =
        RenderCase.text("atlas-alone", shrunk(), 120, 80, 1, TextRendering.LINUX, new Atlas());
    assertArrayEquals(
        CpuRenderer.render(alone.scene(), 120, 80, 1).rgba(),
        CpuRenderer.render(shown.scene(), 120, 80, 1).rgba(),
        "the glyphs moved with their pages");
  }

  /** An o of 40 pixels and an emoji. */
  private static El shrunk() {
    return col()
        .wFull()
        .hFull()
        .fill(0xFFFFFFFF)
        .children(
            El.text("o").fontSize(40).color(0xFF1A1A1A),
            El.text("😀").font(Examples.emoji()).fontSize(16));
  }

  @Test
  void buffersGrowWithTheSceneAndShrinkingScenesDrawWhatTheyHave() {
    Scene big = new Scene();
    big.rect(0, 0, 64, 64, 0, 0, 0xFF000000, 0);
    for (int i = 0; i < 1000; i++) {
      big.rect(i % 64, i / 64 * 4, 1, 4, 0, 0, 0xFF000000 | i * 2654435 & 0xFFFFFF, 0);
    }
    assertMatches(gpu, RenderCase.scene("grown-buffer", big, 64, 64, 1));
    Scene small = new Scene();
    small.rect(8, 8, 16, 16, 4, 0, 0xFF3B82F6, 0);
    assertMatches(gpu, RenderCase.scene("few", small, 64, 64, 1));
    Scene empty = new Scene();
    Pixels nothing = gpu.render(empty, 8, 8, 1);
    assertEquals(0, nothing.argb(3, 3));
  }

  @Test
  void forACompositorATranslucentPixelHoldsAlphaTimesItsEncodedColor() {
    Scene scene = new Scene();
    scene.rect(0, 0, 8, 4, 0, 0, 0x80FFFFFF, 0);
    scene.rect(0, 4, 8, 4, 0, 0, 0xFF3B82F6, 0);
    byte[] plain = gpu.renderStored(scene, 8, 8, 1);
    byte[] composed = gpu.renderStored(scene, 8, 8, 1, true);
    int translucent = 2 * GpuRenderer.bytesPerRow(8) + 8;
    int opaque = 6 * GpuRenderer.bytesPerRow(8) + 8;
    for (int channel = 0; channel < 4; channel++) {
      // 188 from draw: the encoded premultiplied linear color, which a compositor shows too bright.
      int value = composed[translucent + channel] & 0xFF;
      assertTrue(Math.abs(value - 128) <= 1, "channel " + channel + " is " + value);
      assertEquals(plain[opaque + channel], composed[opaque + channel]);
    }
  }

  @Test
  void refusesEmptyImagesAndBadScalesAndClosesOnce() {
    assertThrows(IllegalArgumentException.class, () -> gpu.render(new Scene(), 0, 8, 1));
    assertThrows(IllegalArgumentException.class, () -> gpu.render(new Scene(), 8, 8, 0));
    GpuRenderer other = openOrSkip(GpuRenderer::create);
    other.close();
    other.close();
    assertThrows(IllegalStateException.class, () -> other.render(new Scene(), 8, 8, 1));
  }

  @Test
  void aSizeTheDeviceRefusesLeavesTheRendererDrawing() {
    Scene small = new Scene();
    small.rect(8, 8, 16, 16, 4, 0, 0xFF3B82F6, 0);
    assertMatches(gpu, RenderCase.scene("before-refused", small, 32, 32, 1));
    // Beyond every device's largest texture, which is 8192 or more.
    for (int[] size : new int[][] {{Integer.MAX_VALUE, 8}, {8, 100_000}}) {
      assertThrows(
          IllegalArgumentException.class,
          () -> gpu.render(small, size[0], size[1], 1),
          size[0] + "x" + size[1]);
      assertMatches(gpu, RenderCase.scene("after-refused", small, 32, 32, 1));
    }
    assertMatches(gpu, RenderCase.scene("another-size", small, 40, 40, 1));
  }

  /** One line of text on white, at {@code x} in a window of 200 by 40. */
  private static El label(String text, int color, float x) {
    return el().wFull()
        .hFull()
        .fill(0xFFFFFFFF)
        .child(El.text(text).color(color).absolute(x, 10));
  }

  @Test
  void randomShapesDrawAlikeAtScalesBetweenAndBeyond() {
    Random random = new Random(8212026);
    float[] scales = {1, 1.25f, 1.75f, 2.5f, 3};
    for (int k = 0; k < 40; k++) {
      Scene scene = new Scene();
      scene.rect(0, 0, 40, 40, 0, 0, 0xFFFFFFFF, 0);
      for (int i = 0; i < 3; i++) {
        float[] radii = new float[4];
        float[] borders = new float[4];
        for (int c = 0; c < 4; c++) {
          radii[c] = random.nextFloat() * 100;
          borders[c] = random.nextFloat() * 40;
        }
        scene.rect(
            random.nextFloat() * 50 - 20,
            random.nextFloat() * 50 - 20,
            random.nextFloat() * 50,
            random.nextFloat() * 50,
            radii,
            borders,
            random.nextInt(),
            random.nextInt());
      }
      float scale = scales[k % scales.length];
      assertMatches(gpu, RenderCase.scene("random-" + k, scene, 40, 40, scale));
    }
  }
}
