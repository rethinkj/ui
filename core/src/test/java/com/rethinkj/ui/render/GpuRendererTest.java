package com.rethinkj.ui.render;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Examples;
import com.rethinkj.ui.Image;
import com.rethinkj.ui.Shader;
import com.rethinkj.ui.gpu.Device;
import com.rethinkj.ui.gpu.GpuException;
import com.rethinkj.ui.layout.Flex;
import com.rethinkj.ui.text.Atlas;
import com.rethinkj.ui.text.Font;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Draws scenes on the GPU and on the CPU and compares them pixel by pixel: scenes that stress one
 * formula each, text, fields, overlays and images. They cannot be equal bit for bit, so each channel may differ by the {@link #tolerance} and what the GPU's rounding of
 * alpha adds to it ({@link #ALPHA_STEP}); see there for why. A scene that differs by more leaves
 * the CPU's image, the GPU's and their difference in {@code target/gpu-vs-cpu}. Skipped without
 * the natives module or an adapter.
 */
class GpuRendererTest {

  /**
   * How far a channel of the GPU's image may lie from the CPU's, in steps of 8 bits, at a pixel
   * that {@code layers} instances draw into, before the {@link #ALPHA_STEP rounding of alpha} in
   * blending is added: 1 step, and half a step more for every layer above the first, rounded down.
   * One instance over an opaque background: 1. Three: 2.
   *
   * <p>Both compute the same formulas, but the GPU in 32-bit floats where the CPU computes in
   * doubles, and it may fuse a multiply and an add or take a square root, a power or a logarithm a
   * last bit apart. That moves a value by far less than a step, but now and then across the middle
   * between two steps, so that both round to neighbors: 1 step. A glyph's texel is read exactly,
   * as its byte divided by 255. Then, the GPU stores every draw into the 8-bit target, rounding it
   * by up to half a step, and the next draw that overlaps blends with that rounded value, where
   * the CPU keeps floats to the end. A layer above attenuates the error beneath it, in steps as
   * well as in light, since sRGB steps are never wider for darker values; but on an anti-aliased
   * edge, where coverage leaves a layer almost transparent, hardly at all. So each layer adds up
   * to half a step. A wrong formula, even an edge moved by a twentieth of a pixel, differs by
   * several times as much.
   */
  static int tolerance(int layers) {
    return Math.max(1, (layers + 1) / 2);
  }

  /**
   * How far the GPU may round the alpha of a source when it blends, as a fraction of the light
   * under it: one step of the target's 8-bit alpha. The blend keeps {@code 1 - alpha} of what lies
   * under the source, and the GPU takes that alpha at the precision of the target's alpha channel,
   * 8 bits, where the CPU keeps it exact; Direct3D lets a conversion to 8 bits be 0.6 of a step
   * off, and this allows a whole one. Measured on an NVIDIA RTX 2000 with Direct3D 12: 0.56 of a
   * step. So a layer lets up to 1/255 more or less of the light under it through. Over a dark
   * pixel that is nothing; under nearly opaque dark text on white it moves the result, near black
   * where sRGB steps are narrowest in light, by several steps: {@link #compare} adds what it can
   * be at each pixel, in light, to the tolerance.
   */
  static final double ALPHA_STEP = 1 / 255.0;

  private static final Path FAILED = Path.of("target/gpu-vs-cpu");

  private static GpuRenderer gpu;

  @BeforeAll
  static void open() {
    gpu = openOrSkip(GpuRenderer::create);
    System.out.println("GPU renderer on " + gpu.adapter());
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
    Comparison comparison = compare(gpu, c);
    System.out.println("GPU vs CPU " + comparison);
    if (comparison.beyond() > 0) {
      fail(comparison + ". See " + FAILED.toAbsolutePath());
    }
  }

  @Test
  void invalidShaderWgslThrowsGpuExceptionWithoutBreakingRenderer() {
    Shader broken = new Shader("fn shade(position: vec2f, size: vec2f) -> vec4f { return nope; }");
    El bad = el().size(40, 40).background(Background.shader(broken, null, null));
    Flex.layout(bad, 40, 40);
    Scene badScene = Scene.of(bad, 1);
    GpuException error = assertThrows(GpuException.class, () -> gpu.render(badScene, 40, 40, 1));
    assertTrue(!error.wgpuMessage().isEmpty(), "compiler message carried in GpuException");

    // The renderer stays usable after a failed shader compile.
    El ok = el().size(40, 40).fill(0xFF22C55E);
    Flex.layout(ok, 40, 40);
    assertEquals(
        0,
        compare(gpu, RenderCase.scene("after-bad-shader", Scene.of(ok, 1), 40, 40, 1))
            .beyond());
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
    assertEquals(0, compare(gpu, RenderCase.scene("tight", tight, 120, 120, 1)).beyond());
    assertEquals(3, gpu.imageUploads() - uploads);
    assertTrue(gpu.imageBytes() <= a.bytes() + c.bytes(), gpu.imageBytes() + " bytes");
    Scene back = scene(El.image(b).absolute(0, 0)).imageMemory(0);
    assertEquals(0, compare(gpu, RenderCase.scene("back", back, 120, 120, 1)).beyond());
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
    assertEquals(0, compare(gpu, first).beyond());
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
    assertEquals(0, compare(gpu, recolored).beyond());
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
    assertEquals(0, compare(gpu, more).beyond());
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
    assertEquals(0, compare(gpu, upper).beyond());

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
    assertTrue(!emptied.isEmpty(), "a page of the first frame was emptied for the second");
    long texels = gpu.atlasTexels();
    assertEquals(0, compare(gpu, lower).beyond());
    assertTrue(gpu.atlasTexels() - texels >= emptied.size() * 64L * 64);

    RenderCase again = RenderCase.text(
        "pages-upper-again",
        RenderCase.paragraph(RenderCase.UPPER),
        300,
        120,
        2,
        TextRendering.LINUX,
        atlas);
    assertEquals(0, compare(gpu, again).beyond());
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
    assertEquals(0, compare(gpu, shown).beyond());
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
    assertEquals(0, compare(gpu, RenderCase.scene("many", big, 64, 64, 1)).beyond());
    Scene small = new Scene();
    small.rect(8, 8, 16, 16, 4, 0, 0xFF3B82F6, 0);
    assertEquals(0, compare(gpu, RenderCase.scene("few", small, 64, 64, 1)).beyond());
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
    assertEquals(
        0, compare(gpu, RenderCase.scene("before-refused", small, 32, 32, 1)).beyond());
    // Beyond every device's largest texture, which is 8192 or more.
    for (int[] size : new int[][] {{Integer.MAX_VALUE, 8}, {8, 100_000}}) {
      assertThrows(
          IllegalArgumentException.class,
          () -> gpu.render(small, size[0], size[1], 1),
          size[0] + "x" + size[1]);
      assertEquals(
          0, compare(gpu, RenderCase.scene("after-refused", small, 32, 32, 1)).beyond());
    }
    assertEquals(
        0, compare(gpu, RenderCase.scene("another-size", small, 40, 40, 1)).beyond());
  }

  // ---- comparing ---------------------------------------------------------------------------

  /**
   * How the GPU's image of a case differs from the CPU's.
   *
   * @param max the largest difference in red, green, blue and alpha
   * @param differing pixels with any difference
   * @param beyond pixels with a channel beyond the tolerance
   * @param layers the most instances that draw into one pixel
   * @param maxAtTwo the largest difference where at most two instances draw
   * @param maxSlack the most steps that the rounding of alpha added to the tolerance at a pixel
   */
  record Comparison(
      RenderCase c,
      int[] max,
      int differing,
      int beyond,
      int layers,
      int maxAtTwo,
      int maxSlack,
      String first) {
    @Override
    public String toString() {
      return c.name() + " (" + c.width() + "x" + c.height() + " @" + c.scale() + ", "
          + c.scene().count()
          + " instances, up to " + layers + " in a pixel): largest difference r " + max[0]
          + " g " + max[1] + " b " + max[2] + " a " + max[3] + ", " + maxAtTwo
          + " where at most two draw; " + differing + " pixels differ, " + beyond
          + " beyond the tolerance, which the rounding of alpha raised by up to " + maxSlack
          + (first.isEmpty() ? "" : "; first " + first);
    }
  }

  /**
   * The steps of 8 bits that a channel's value, in light, moves when it moves by {@code slack}
   * either way: in sRGB for a color, linearly for alpha. Rounded to the nearest step, so that the
   * slack a blend over a dark pixel adds, a fraction of a step, adds nothing; the {@link
   * #ALPHA_STEP} of a whole step, nearly twice what was measured, leaves room for that.
   */
  static int steps(double value, double slack, boolean alpha) {
    if (alpha) {
      return (int) Math.round(slack * 255);
    }
    double up = srgb(Math.min(value + slack, 1)) - srgb(value);
    double down = srgb(value) - srgb(Math.max(value - slack, 0));
    return (int) Math.round(Math.max(up, down) * 255);
  }

  /** A linear value as sRGB, from 0 to 1, not rounded. */
  private static double srgb(double linear) {
    return Colors.srgb(linear);
  }

  static Comparison compare(GpuRenderer renderer, RenderCase c) {
    return compare(renderer, c, true);
  }

  /**
   * Compares in what the GPU stores: premultiplied color encoded to sRGB, and alpha. The CPU's
   * image has straight alpha, rounded to 8 bits before the color is divided by it; premultiplying
   * that again would lose too much where alpha is small. So the CPU's frame before it is encoded
   * is encoded here as an sRGB target stores it, channel by channel. Where the CPU's image is
   * opaque, that is the CPU's image.
   */
  static Comparison compare(GpuRenderer renderer, RenderCase c, boolean writeImages) {
    // In light, per channel: how far rounding the alpha of every blend may move the GPU's value.
    double[] slack = new double[c.width() * c.height() * 4];
    float[] frame = CpuRenderer.renderLinear(
        c.scene(), c.width(), c.height(), c.scale(), (image, at, alpha) -> {
          for (int channel = 0; channel < 4; channel++) {
            slack[at + channel] = slack[at + channel] * (1 - alpha + ALPHA_STEP)
                + Math.abs(image[at + channel]) * ALPHA_STEP;
          }
        });
    byte[] stored = renderer.renderStored(c.scene(), c.width(), c.height(), c.scale());
    int[] layers = layers(c);
    int[] max = new int[4];
    int maxLayers = 0;
    int maxAtTwo = 0;
    int maxSlack = 0;
    int differing = 0;
    int beyond = 0;
    String first = "";
    byte[] diff = new byte[c.width() * c.height() * 4];
    for (int y = 0; y < c.height(); y++) {
      for (int x = 0; x < c.width(); x++) {
        int at = (y * c.width() + x) * 4;
        int gpuAt = y * GpuRenderer.bytesPerRow(c.width()) + x * 4;
        int n = layers[y * c.width() + x];
        int[] expected = new int[4];
        int worst = 0;
        int tolerance = tolerance(n);
        boolean out = false;
        for (int channel = 0; channel < 4; channel++) {
          double value = Math.clamp(frame[at + channel], 0, 1);
          expected[channel] =
              channel == 3 ? (int) Math.round(value * 255) : CpuRenderer.encode(value);
          int d = Math.abs((stored[gpuAt + channel] & 0xFF) - expected[channel]);
          int allowed = tolerance(n) + steps(value, slack[at + channel], channel == 3);
          max[channel] = Math.max(max[channel], d);
          worst = Math.max(worst, d);
          tolerance = Math.max(tolerance, allowed);
          maxSlack = Math.max(maxSlack, allowed - tolerance(n));
          out |= d > allowed;
        }
        maxLayers = Math.max(maxLayers, n);
        if (n <= 2) {
          maxAtTwo = Math.max(maxAtTwo, worst);
        }
        if (worst > 0) {
          differing++;
        }
        if (out && beyond++ == 0) {
          first = String.format(
              "at %d,%d, %d layers: CPU %02X%02X%02X%02X, GPU %s (premultiplied), %d allowed",
              x,
              y,
              n,
              expected[0],
              expected[1],
              expected[2],
              expected[3],
              hex(stored, gpuAt),
              tolerance);
        }
        // Black where equal, gray to light gray within the tolerance, red beyond it.
        int shade =
            worst == 0 ? 0 : out ? -1 : 0x50 + 0x50 * Math.min(worst, tolerance) / tolerance;
        diff[at] = (byte) (shade < 0 ? 0xFF : shade);
        diff[at + 1] = (byte) (shade < 0 ? 0 : shade);
        diff[at + 2] = (byte) (shade < 0 ? 0 : shade);
        diff[at + 3] = (byte) 0xFF;
      }
    }
    Comparison comparison =
        new Comparison(c, max, differing, beyond, maxLayers, maxAtTwo, maxSlack, first);
    if (beyond > 0 && writeImages) {
      try {
        Files.createDirectories(FAILED);
        Files.write(
            FAILED.resolve(c.name() + ".cpu.png"),
            Png.encode(CpuRenderer.render(c.scene(), c.width(), c.height(), c.scale())));
        Files.write(
            FAILED.resolve(c.name() + ".gpu.png"),
            Png.encode(GpuRenderer.straight(stored, c.width(), c.height())));
        Files.write(
            FAILED.resolve(c.name() + ".diff.png"),
            Png.encode(new Pixels(c.width(), c.height(), diff)));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
    return comparison;
  }

  /**
   * How many instances draw into each pixel, at most: those whose pixels, bounded as the CPU
   * renderer bounds them, include it. A rectangle reaches a pixel beyond its edges, a line a pixel
   * beyond the box around its ends grown by half its width; a glyph covers exactly the pixels of
   * its texels.
   */
  private static int[] layers(RenderCase c) {
    int[] layers = new int[c.width() * c.height()];
    Scene s = c.scene();
    for (int i = 0; i < s.count(); i++) {
      int kind = s.getInt(i, Scene.KIND);
      if (kind == Scene.SHADER) {
        continue;
      }
      if (kind == Scene.BLUR
          && !(s.get(i, Scene.SIGMA) * c.scale() > 0 && s.get(i, Scene.FILL + 12) > 0)) {
        continue;
      }
      boolean line = kind == Scene.LINE;
      boolean band = kind == Scene.BAND;
      boolean squiggle = kind == Scene.SQUIGGLE;
      if (line
          ? s.get(i, Scene.LINE_WIDTH) <= 0
          : band
              ? s.get(i, Scene.X2) <= s.get(i, Scene.X)
              : squiggle
                  ? !(s.get(i, Scene.WIDTH) > 0
                      && s.get(i, Scene.AMPLITUDE) >= 0
                      && s.get(i, Scene.WAVELENGTH) > 0
                      && s.get(i, Scene.STROKE) > 0)
                  : !(s.get(i, Scene.WIDTH) > 0 && s.get(i, Scene.HEIGHT) > 0)) {
        continue;
      }
      int clip = s.clipOf(i);
      int x0;
      int y0;
      int x1;
      int y1;
      if (kind == Scene.GLYPH || kind == Scene.COLOR_GLYPH) {
        int size = s.getInt(i, Scene.ATLAS_SIZE);
        x0 = (int) Math.round(s.get(i, Scene.X) * (double) c.scale());
        y0 = (int) Math.round(s.get(i, Scene.Y) * (double) c.scale());
        x1 = x0 + (size & 0xFFFF);
        y1 = y0 + (size >>> 16);
        x0 = Math.max(x0, (int) Math.floor(s.clipGet(clip, Scene.X) * c.scale()) - 1);
        y0 = Math.max(y0, (int) Math.floor(s.clipGet(clip, Scene.Y) * c.scale()) - 1);
        x1 = Math.min(
            x1,
            (int) Math.ceil((s.clipGet(clip, Scene.X) + s.clipGet(clip, Scene.WIDTH)) * c.scale())
                + 1);
        y1 = Math.min(
            y1,
            (int) Math.ceil((s.clipGet(clip, Scene.Y) + s.clipGet(clip, Scene.HEIGHT)) * c.scale())
                + 1);
        x0 = Math.max(x0, 0);
        y0 = Math.max(y0, 0);
        x1 = Math.min(x1, c.width());
        y1 = Math.min(y1, c.height());
      } else {
        double x = s.get(i, Scene.X);
        double y = s.get(i, Scene.Y);
        double left;
        double top;
        double right;
        double bottom;
        if (band) {
          left = x;
          right = s.get(i, Scene.X2);
          top = Math.min(
              Math.min(y, s.get(i, Scene.Y2)),
              Math.min(s.get(i, Scene.BOTTOM1), s.get(i, Scene.BOTTOM2)));
          bottom = Math.max(
              Math.max(y, s.get(i, Scene.Y2)),
              Math.max(s.get(i, Scene.BOTTOM1), s.get(i, Scene.BOTTOM2)));
        } else if (squiggle) {
          double reach = s.get(i, Scene.AMPLITUDE) + s.get(i, Scene.STROKE) / 2.0;
          left = x;
          top = y - reach;
          right = x + s.get(i, Scene.WIDTH);
          bottom = y + reach;
        } else {
          // A shadow reaches three deviations beyond its shape; a blur reads beyond its shape but
          // writes only inside it.
          double reach = line
              ? s.get(i, Scene.LINE_WIDTH) / 2
              : kind != Scene.SHADOW
                  ? 0
                  : 3 * CpuRenderer.deviation(s.get(i, Scene.SIGMA), c.scale());
          // A rectangle's other corner; a line's other end.
          double x2 = line ? s.get(i, Scene.X2) : x + s.get(i, Scene.WIDTH);
          double y2 = line ? s.get(i, Scene.Y2) : y + s.get(i, Scene.HEIGHT);
          left = Math.min(x, x2) - reach;
          top = Math.min(y, y2) - reach;
          right = Math.max(x, x2) + reach;
          bottom = Math.max(y, y2) + reach;
        }
        left = Math.max(left, s.clipGet(clip, Scene.X));
        top = Math.max(top, s.clipGet(clip, Scene.Y));
        right = Math.min(right, s.clipGet(clip, Scene.X) + s.clipGet(clip, Scene.WIDTH));
        bottom = Math.min(bottom, s.clipGet(clip, Scene.Y) + s.clipGet(clip, Scene.HEIGHT));
        // Clamped before the cast, so that an edge a billion pixels out cannot overflow.
        x0 = (int) Math.max(Math.floor(left * c.scale()) - 1, 0);
        y0 = (int) Math.max(Math.floor(top * c.scale()) - 1, 0);
        x1 = (int) Math.min(Math.ceil(right * c.scale()) + 1, c.width());
        y1 = (int) Math.min(Math.ceil(bottom * c.scale()) + 1, c.height());
      }
      for (int y = y0; y < y1; y++) {
        for (int x = x0; x < x1; x++) {
          layers[y * c.width() + x]++;
        }
      }
    }
    return layers;
  }

  private static String hex(byte[] rgba, int at) {
    return String.format("%02X%02X%02X%02X", rgba[at], rgba[at + 1], rgba[at + 2], rgba[at + 3]);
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
      Comparison comparison =
          compare(gpu, RenderCase.scene("random-" + k, scene, 40, 40, scale), false);
      assertEquals(0, comparison.beyond(), comparison.toString());
    }
  }
}
