package com.rethinkj.ui.render;

import static com.rethinkj.ui.El.el;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Examples;
import com.rethinkj.ui.Image;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.Shadow;
import com.rethinkj.ui.layout.Flex;
import com.rethinkj.ui.natives.Natives;
import com.rethinkj.ui.text.Font;
import com.rethinkj.ui.text.TextLibraries;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * {@link CpuRenderer} draws the same bits as {@link ReferenceCpuRenderer}, the plain loop it was
 * before it skipped what it knows: the same image, the same floats before encoding and the same
 * blends seen by {@link CpuRenderer.Blends}, in the same order. Covers the shared {@link
 * RenderCase} scenes, the shapes of {@link ShadowTest}, and random scenes.
 */
class CpuRendererEquivalenceTest {

  /**
   * The scenes that stress one formula each: rectangles, borders, radii, clips, translucency,
   * opacity, text in both fonts with both renderings and in fields, shadows, images and overlays;
   * those of at most 160 000 pixels, since the reference takes its time.
   */
  @Test
  void drawsSharedScenesAsBefore() throws Exception {
    TextLibraries.assumeLoaded();
    for (RenderCase c : RenderCase.all()) {
      if (c.width() * c.height() > 160_000) {
        continue;
      }
      assertSame(c.name(), c.scene(), c.width(), c.height(), c.scale());
    }
  }

  /**
   * Images one to one, at whole, half and quarter positions, magnified, made smaller by every
   * amount up to beyond their last level, stretched one way, covering and contained, with alpha,
   * rounded and clipped.
   */
  @Test
  void drawsImagesAsBefore() {
    Image photo = Image.of(Examples.photo(37, 23));
    Image disk = Image.of(Examples.disk(20));
    for (float scale : new float[] {1.25f, 2}) {
      for (float size : new float[] {37, 9.25f, 1.5f, 120}) {
        for (float at : new float[] {3, 3.25f}) {
          El root = el().size(140, 60)
              .fill(0xFFF0F0F0)
              .children(
                  El.image(photo).absolute(at, at).size(size, size * 23 / 37),
                  El.image(photo)
                      .absolute(at + 40, 2)
                      .size(size, 20)
                      .radius(3, 0, 6, 1)
                      .fit(Image.Fit.COVER),
                  El.image(disk)
                      .absolute(at + 70, 30)
                      .size(size, size / 2)
                      .fit(Image.Fit.CONTAIN)
                      .opacity(0.6f),
                  El.image(disk)
                      .absolute(at + 100, at)
                      .size(size / 2, size)
                      .radius(5)
                      .border(4, 1, 2, 1, 0xFF334455));
          Flex.layout(root, 140, 60);
          assertSame(
              "images " + size + " at " + at + " @" + scale,
              Scene.of(root, scale),
              Math.round(140 * scale),
              Math.round(60 * scale),
              scale);
        }
      }
    }
  }

  /** A shallow hairline's smoothed edge and a diagonal whose far end costs subpixel precision. */
  @Test
  void drawsDiagonalsAsBefore() {
    El root = el().size(128, 32)
        .segments(
            new Segment(120.5f, 16.75f, 5.25f, 11.25f, 0.3f, 0x8060A5FA),
            new Segment(1e20f, 1e20f, 20.5f, 6.5f, 2, 0xFFF97316));
    Flex.layout(root, 128, 32);
    assertSame("diagonals", Scene.of(root, 1.25f), 160, 40, 1.25f);
  }

  /** The shapes of {@code ShadowTest}, clipped by a rounded box or not. */
  @Test
  void drawsShadowsAsBefore() {
    float[][] shapes = {
      {20, 12, 0, 4},
      {20, 12, 2, 3},
      {20, 12, 12, 4},
      {20, 12, 8, 2},
      {20, 12, 8, 12},
      {26, 18, 14, 6},
      {80, 60, 4, 1.5f}
    };
    for (float scale : new float[] {1.5f}) {
      for (float[] s : shapes) {
        for (boolean clipped : new boolean[] {false, true}) {
          float width = 2 * s[0] + 6 * s[3] + 20;
          float height = 2 * s[1] + 6 * s[3] + 20;
          El shadow = el().absolute(3 * s[3] + 10.3f, 3 * s[3] + 9.6f)
              .size(2 * s[0], 2 * s[1])
              .radius(s[2])
              .fill(0xFFFFFFFF)
              .shadow(
                  new Shadow(0.5f, 1.25f, 2 * s[3], 0, 0xB3203040),
                  new Shadow(-1, 0, s[3], 1.5f, 0x660000FF));
          El parent = clipped
              ? el().absolute(5.5f, 4.25f)
                  .size(width - 14, height - 9)
                  .radius(9)
                  .clip()
                  .child(shadow.absolute(3 * s[3] + 4.8f, 3 * s[3] + 5.35f))
              : shadow;
          El root = el().size(width, height).fill(0xFF2A2A2A).child(parent);
          Flex.layout(root, width, height);
          assertSame(
              "shadow " + Arrays.toString(s) + (clipped ? " clipped" : "") + " @" + scale,
              Scene.of(root),
              Math.round(width * scale),
              Math.round(height * scale),
              scale);
        }
      }
    }
  }

  /**
   * Hundreds of small scenes of random instances: rectangles, some with gradients, shadows, images and, where the
   * text libraries load, glyphs, at fractional and whole positions and sizes, with radii from below 0
   * to beyond half the size, alike or each corner its own, borders up to beyond it, alike or each
   * side its own, translucent and opaque colors, the clips of
   * nested rounded boxes, and now and then a value that is not finite.
   */
  @Test
  void drawsRandomScenesAsBefore() {
    boolean text = textLoads();
    Random random = new Random(20261113);
    for (int n = 0; n < 100; n++) {
      float scale = new float[] {1, 1.5f, 2, 1.25f, 0.75f, 3}[random.nextInt(6)];
      float width = 8 + random.nextInt(40);
      float height = 8 + random.nextInt(40);
      Scene scene = base(width, height, scale, text && n % 3 == 0);
      List<int[]> glyphs = new ArrayList<>();
      List<int[]> colorGlyphs = new ArrayList<>();
      for (int i = 0; i < scene.count(); i++) {
        int kind = scene.getInt(i, Scene.KIND);
        if (kind == Scene.GLYPH) {
          glyphs.add(new int[] {
            scene.getInt(i, Scene.ATLAS),
            scene.getInt(i, Scene.ATLAS_SIZE),
            scene.getInt(i, Scene.PAGE)
          });
        } else if (kind == Scene.COLOR_GLYPH) {
          colorGlyphs.add(new int[] {
            scene.getInt(i, Scene.ATLAS),
            scene.getInt(i, Scene.ATLAS_SIZE),
            scene.getInt(i, Scene.PAGE)
          });
        }
      }
      int count = 1 + random.nextInt(14);
      for (int i = 0; i < count; i++) {
        addRandom(scene, random, width, height, glyphs, colorGlyphs);
      }
      if (n % 2 == 0) {
        addImage(scene, random, width, height);
      }
      if (n % 2 == 1) {
        addSquiggle(scene, random, width, height);
      }
      if (n % 3 == 0) {
        addBlur(scene, random, width, height);
      }
      assertSame(
          "random scene " + n, scene, Math.round(width * scale), Math.round(height * scale), scale);
    }
  }

  /**
   * Frames in which one channel takes many values and the others few, so that pixels that differ
   * in that channel alone meet in the encoder's slots; then every channel at random. With values
   * beyond 0 to 1, both zeros and NaN.
   */
  @Test
  void encodesAsBefore() {
    Random random = new Random(42);
    int width = 256;
    int height = 128;
    for (int varied = 0; varied <= 4; varied++) {
      float[] frame = new float[width * height * 4];
      for (int at = 0; at < frame.length; at += 4) {
        for (int c = 0; c < 4; c++) {
          frame[at + c] = c == varied || varied == 4
              ? value(random)
              : new float[] {0.2f, 0.75f, 1}[random.nextInt(3)];
        }
      }
      byte[] image = CpuRenderer.encode(frame, width, height).rgba();
      byte[] reference = ReferenceCpuRenderer.encode(frame, width, height).rgba();
      for (int i = 0; i < image.length; i++) {
        if (image[i] != reference[i]) {
          fail("channel " + varied + " varied: byte " + i % 4 + " of pixel " + i / 4 + " is "
              + (image[i] & 0xFF) + ", was " + (reference[i] & 0xFF));
        }
      }
    }
  }

  private static float value(Random random) {
    return switch (random.nextInt(20)) {
      case 0 -> 0;
      case 1 -> -0f;
      case 2 -> Float.NaN;
      case 3 -> 1.5f;
      case 4 -> -0.25f;
      case 5 -> random.nextInt(64) / 64f;
      default -> random.nextFloat();
    };
  }

  /**
   * A scene whose clip table has rounded and square clips, nested, one with a parent, and text if
   * asked.
   */
  private static Scene base(float width, float height, float scale, boolean text) {
    El nested = el().absolute(3.5f, -2.25f)
        .size(width / 2, height)
        .radius(height / 3, 0, 2.5f, height / 2)
        .clip()
        .child(el().absolute(1, 1).size(4, 4).fill(0x40FF0000));
    El rounded = el().absolute(1.25f, 2.5f)
        .size(width * 0.7f, height * 0.6f)
        .radius(5.5f)
        .clip()
        .child(el().absolute(0.5f, 0.5f).size(3, 2).fill(0x8000FF00))
        .child(nested)
        // A square clip that fills it: its entry takes the rounded one as parent.
        .child(el().absolute(0, 0)
            .size(width * 0.7f, height * 0.6f)
            .clip()
            .child(el().absolute(-1, height * 0.6f - 3).size(6, 4).fill(0x80FFFF00)));
    El square = el().absolute(width * 0.4f, height * 0.35f)
        .size(width * 0.5f, height * 0.55f)
        .clip()
        .child(el().absolute(-1, -1).size(5, 5).fill(0xFF0000FF));
    El root = el().size(width, height)
        .fill(0xFFF0F0F0)
        .child(rounded)
        .child(square)
        .child(El.image(BASE_IMAGES[0]).absolute(1, 1).size(3, 2))
        .child(El.image(BASE_IMAGES[1])
            .absolute(2, 3)
            .size(Math.max(4, width * 0.6f), Math.max(4, height * 0.5f))
            .radius(height / 3)
            .border(height / 6, 1, height / 6, 1, 0xFF223344)
            .fit(Image.Fit.FILL));
    if (text) {
      rounded.child(El.text("Ag é").fontSize(9).color(0xFF101010).absolute(0.3f, 0.6f));
      rounded.child(El.text("😀👍").font(Examples.emoji()).fontSize(10).absolute(1.5f, 1.5f));
      square.child(
          El.text("W1").font(Font.mono()).fontSize(11).color(0xFFFFFFFF).absolute(-2.5f, 1));
      Examples.laidOut(root, width, height, scale);
    } else {
      Flex.layout(root, width, height);
    }
    Scene scene = Scene.of(root);
    boolean chained = false;
    for (int c = 1; c < scene.clipCount(); c++) {
      chained |= scene.clipParent(c) != 0;
    }
    if (!chained) {
      throw new AssertionError("no clip of the random scenes has a parent");
    }
    return scene;
  }

  /** Images for the random scenes: a photo with levels down to 1 by 1, and a disk with alpha. */
  private static final Image[] BASE_IMAGES = {
    Image.of(Examples.photo(29, 11)), Image.of(Examples.disk(12))
  };

  /**
   * An image instance at a random rectangle: one of the scene's images, now and then with a size
   * or a number of levels of its own, which the renderers clamp into the image's levels.
   */
  private static void addImage(Scene scene, Random random, float width, float height) {
    scene.rect(0, 0, 1, 1, 0, 0, 0, 0);
    long at = (long) (scene.count() - 1) * Scene.STRIDE;
    MemorySegment data = scene.data();
    int index = random.nextInt(scene.images().size());
    Image image = scene.images().get(index);
    boolean exact = random.nextInt(4) == 0;
    float scale = 1; // the scenes draw at several scales; one to one comes at some of them
    float x = exact ? random.nextInt((int) width) : position(random, width);
    float y = exact ? random.nextInt((int) height) : position(random, height);
    put(data, at + Scene.X, x);
    put(data, at + Scene.Y, y);
    put(data, at + Scene.WIDTH, exact ? image.width() / scale : length(random, width));
    put(data, at + Scene.HEIGHT, exact ? image.height() / scale : length(random, height));
    int size = random.nextInt(8) == 0
        ? random.nextInt(1, 64) | random.nextInt(1, 64) << 16
        : image.width() | image.height() << 16;
    data.set(ValueLayout.JAVA_INT, at + Scene.IMAGE_SIZE, size);
    data.set(
        ValueLayout.JAVA_INT,
        at + Scene.LEVELS,
        random.nextInt(8) == 0 ? random.nextInt(8) : image.levels());
    data.set(
        ValueLayout.JAVA_INT,
        at + Scene.CLIP,
        random.nextInt(3) == 0 ? 0 : random.nextInt(scene.clipCount()));
    data.set(ValueLayout.JAVA_INT, at + Scene.KIND, Scene.IMAGE);
    float opacity = random.nextBoolean() ? 1 : random.nextFloat();
    for (int c = 0; c < 4; c++) {
      put(data, at + Scene.FILL + c * 4, opacity);
    }
    data.set(ValueLayout.JAVA_INT, at + Scene.IMAGE_INDEX, index);
  }

  /** Stops after the instance last added, which they make a gradient: linear, radial or stripes. */
  private static void addStops(Scene scene, Random random, float width, float height) {
    scene
        .data()
        .set(
            ValueLayout.JAVA_INT,
            (long) (scene.count() - 1) * Scene.STRIDE + Scene.KIND,
            Scene.GRADIENT);
    scene.rect(0, 0, 1, 1, 0, 0, 0, 0);
    MemorySegment data = scene.data();
    long at = (long) (scene.count() - 1) * Scene.STRIDE;
    int shape = random.nextInt(3);
    put(data, at + Scene.X, position(random, width));
    put(data, at + Scene.Y, position(random, height));
    if (shape == Scene.STRIPES) {
      double angle = random.nextDouble() * 2 * Math.PI;
      put(data, at + Scene.WIDTH, (float) -StrictMath.sin(angle));
      put(data, at + Scene.HEIGHT, (float) StrictMath.cos(angle));
      float stripeWidth = 0.25f + random.nextFloat() * 4;
      float stripePeriod = stripeWidth + 0.25f + random.nextFloat() * 8;
      put(data, at + Scene.STRIPE_WIDTH, stripeWidth);
      put(data, at + Scene.STRIPE_PERIOD, stripePeriod);
    } else {
      put(
          data,
          at + Scene.WIDTH,
          shape == Scene.RADIAL ? length(random, width) : position(random, width));
      put(
          data,
          at + Scene.HEIGHT,
          shape == Scene.RADIAL ? length(random, height) : position(random, height));
    }
    data.set(ValueLayout.JAVA_INT, at + Scene.GRADIENT_SHAPE, shape);
    put(data, at + Scene.GRADIENT_OPACITY, random.nextBoolean() ? 1 : random.nextFloat());
    data.set(ValueLayout.JAVA_INT, at + Scene.KIND, Scene.STOPS);
    color(data, at + Scene.FILL, random);
    if (shape != Scene.STRIPES) {
      color(data, at + Scene.BORDER, random);
    }
  }

  /** A squiggle instance at random coordinates, amplitude, wavelength, stroke and phase. */
  private static void addSquiggle(Scene scene, Random random, float width, float height) {
    scene.rect(0, 0, 1, 1, 0, 0, 0, 0);
    long at = (long) (scene.count() - 1) * Scene.STRIDE;
    MemorySegment data = scene.data();
    put(data, at + Scene.X, position(random, width));
    put(data, at + Scene.Y, position(random, height));
    put(data, at + Scene.WIDTH, length(random, width));
    float amplitude = switch (random.nextInt(5)) {
      case 0 -> 0;
      case 1 -> -1;
      case 2 -> Float.NaN;
      default -> random.nextFloat() * 5;
    };
    float wavelength = switch (random.nextInt(5)) {
      case 0 -> 0;
      case 1 -> -2;
      default -> 0.5f + random.nextFloat() * 12;
    };
    float stroke = switch (random.nextInt(5)) {
      case 0 -> 0;
      case 1 -> -1;
      default -> 0.25f + random.nextFloat() * 3;
    };
    put(data, at + Scene.AMPLITUDE, amplitude);
    put(data, at + Scene.WAVELENGTH, wavelength);
    put(data, at + Scene.STROKE, stroke);
    data.set(
        ValueLayout.JAVA_INT,
        at + Scene.CLIP,
        random.nextInt(3) == 0 ? 0 : random.nextInt(scene.clipCount()));
    data.set(ValueLayout.JAVA_INT, at + Scene.KIND, Scene.SQUIGGLE);
    color(data, at + Scene.COLOR, random);
    put(data, at + Scene.PHASE, random.nextInt(10) == 0 ? Float.NaN : random.nextFloat());
  }

  /** A backdrop blur instance at random bounds, radii, sigma, opacity and clip. */
  private static void addBlur(Scene scene, Random random, float width, float height) {
    scene.rect(0, 0, 1, 1, 0, 0, 0, 0);
    long at = (long) (scene.count() - 1) * Scene.STRIDE;
    MemorySegment data = scene.data();
    float w = length(random, width);
    float h = length(random, height);
    put(data, at + Scene.X, position(random, width));
    put(data, at + Scene.Y, position(random, height));
    put(data, at + Scene.WIDTH, w);
    put(data, at + Scene.HEIGHT, h);
    float half = Math.min(Math.abs(w), Math.abs(h)) / 2;
    boolean alike = random.nextBoolean();
    float radius = radius(random, half);
    for (int field : new int[] {
      Scene.RADIUS, Scene.RADIUS_TOP_RIGHT, Scene.RADIUS_BOTTOM_RIGHT, Scene.RADIUS_BOTTOM_LEFT
    }) {
      put(data, at + field, alike ? radius : radius(random, half));
    }
    float sigma = switch (random.nextInt(7)) {
      case 0 -> 0;
      case 1 -> 0.2f;
      case 2 -> -1;
      case 3 -> Float.NaN;
      case 4 -> 100;
      default -> 0.5f + random.nextFloat() * 6;
    };
    put(data, at + Scene.SIGMA, sigma);
    data.set(
        ValueLayout.JAVA_INT,
        at + Scene.CLIP,
        random.nextInt(3) == 0 ? 0 : random.nextInt(scene.clipCount()));
    data.set(ValueLayout.JAVA_INT, at + Scene.KIND, Scene.BLUR);
    float opacity = switch (random.nextInt(5)) {
      case 0 -> 0;
      case 1 -> 1;
      case 2 -> Float.NaN;
      default -> random.nextFloat();
    };
    put(data, at + Scene.FILL, 0);
    put(data, at + Scene.FILL + 4, 0);
    put(data, at + Scene.FILL + 8, 0);
    put(data, at + Scene.FILL + 12, opacity);
  }

  private static void addRandom(
      Scene scene,
      Random random,
      float width,
      float height,
      List<int[]> glyphs,
      List<int[]> colorGlyphs) {
    scene.rect(0, 0, 1, 1, 0, 0, 0, 0);
    long at = (long) (scene.count() - 1) * Scene.STRIDE;
    MemorySegment data = scene.data();
    int kind = random.nextInt(10) < 5
        ? Scene.RECT
        : random.nextInt(3) == 0 || glyphs.isEmpty()
            ? Scene.SHADOW
            : random.nextBoolean() || colorGlyphs.isEmpty() ? Scene.GLYPH : Scene.COLOR_GLYPH;
    float w = length(random, width);
    float h = length(random, height);
    put(data, at + Scene.X, position(random, width));
    put(data, at + Scene.Y, position(random, height));
    put(data, at + Scene.WIDTH, w);
    put(data, at + Scene.HEIGHT, h);
    data.set(
        ValueLayout.JAVA_INT,
        at + Scene.CLIP,
        random.nextInt(3) == 0 ? 0 : random.nextInt(scene.clipCount()));
    data.set(ValueLayout.JAVA_INT, at + Scene.KIND, kind);
    color(data, at + Scene.FILL, random);
    if (kind == Scene.GLYPH || kind == Scene.COLOR_GLYPH) {
      List<int[]> source = kind == Scene.COLOR_GLYPH ? colorGlyphs : glyphs;
      int[] glyph = source.get(random.nextInt(source.size()));
      data.set(ValueLayout.JAVA_INT, at + Scene.ATLAS, glyph[0]);
      data.set(ValueLayout.JAVA_INT, at + Scene.ATLAS_SIZE, glyph[1]);
      data.set(ValueLayout.JAVA_INT, at + Scene.PAGE, glyph[2]);
      if (kind == Scene.COLOR_GLYPH) {
        float opacity = random.nextBoolean() ? 1 : random.nextFloat();
        for (int c = 0; c < 4; c++) {
          put(data, at + Scene.COLOR + c * 4, opacity);
        }
        return;
      }
      put(
          data,
          at + Scene.LIGHT_SHARE,
          random.nextBoolean() ? random.nextInt(2) : random.nextFloat());
      put(
          data,
          at + Scene.DARK_GAMMA,
          new float[] {1, 1.8f, 1 + random.nextFloat()}[random.nextInt(3)]);
      put(data, at + Scene.LIGHT_GAMMA, new float[] {1, 1.4f, 1.8f}[random.nextInt(3)]);
      return;
    }
    float half = Math.min(Math.abs(w), Math.abs(h)) / 2;
    // As often all four corners alike as each its own, and so for the sides.
    boolean alike = random.nextBoolean();
    float radius = radius(random, half);
    for (int field : new int[] {
      Scene.RADIUS, Scene.RADIUS_TOP_RIGHT, Scene.RADIUS_BOTTOM_RIGHT, Scene.RADIUS_BOTTOM_LEFT
    }) {
      put(data, at + field, alike ? radius : radius(random, half));
    }
    if (kind == Scene.SHADOW) {
      put(data, at + Scene.SIGMA, random.nextInt(4) == 0 ? 0 : random.nextFloat() * 6);
      if (random.nextBoolean()) {
        float cw = length(random, width);
        float ch = length(random, height);
        put(data, at + Scene.SHADOW_CUT_X, position(random, width));
        put(data, at + Scene.SHADOW_CUT_Y, position(random, height));
        put(data, at + Scene.SHADOW_CUT_WIDTH, cw);
        put(data, at + Scene.SHADOW_CUT_HEIGHT, ch);
        float cutHalf = Math.min(Math.abs(cw), Math.abs(ch)) / 2;
        boolean cutAlike = random.nextBoolean();
        float cutRadius = radius(random, cutHalf);
        for (int c = 0; c < 4; c++) {
          put(
              data,
              at + Scene.SHADOW_CUT_RADII + 4L * c,
              cutAlike ? cutRadius : radius(random, cutHalf));
        }
      }
      return;
    }
    alike = random.nextBoolean();
    float border = border(random, half);
    for (int field :
        new int[] {Scene.BORDER_WIDTH, Scene.BORDER_RIGHT, Scene.BORDER_BOTTOM, Scene.BORDER_LEFT
        }) {
      put(data, at + field, alike ? border : border(random, half));
    }
    color(data, at + Scene.BORDER, random);
    if (random.nextInt(3) == 0) {
      addStops(scene, random, width, height);
    }
  }

  /** A corner's radius: 0, half the shorter side, beyond it, below 0 or between. */
  private static float radius(Random random, float half) {
    return switch (random.nextInt(5)) {
      case 0 -> 0;
      case 1 -> half;
      case 2 -> half + random.nextFloat() * 3;
      case 3 -> -random.nextFloat();
      default -> random.nextFloat() * half;
    };
  }

  /** A side's border: mostly none, in halves, or up to beyond half the box. */
  private static float border(Random random, float half) {
    return switch (random.nextInt(4)) {
      case 0, 1 -> 0;
      case 2 -> random.nextInt(5) * 0.5f;
      default -> random.nextFloat() * (half + 1);
    };
  }

  /** Whole, half, quarter or any position, now and then not finite. */
  private static float position(Random random, float extent) {
    return switch (random.nextInt(50)) {
      case 0 -> Float.NaN;
      case 1 -> random.nextBoolean() ? 1e9f : -1e9f;
      default -> {
        float x = -6 + random.nextFloat() * (extent + 12);
        float steps = new float[] {1, 2, 4}[random.nextInt(3)];
        yield random.nextBoolean() ? Math.round(x * steps) / steps : x;
      }
    };
  }

  /** A width or a height: mostly up to the scene's, sometimes 0, below or infinite. */
  private static float length(Random random, float extent) {
    return switch (random.nextInt(40)) {
      case 0 -> 0;
      case 1 -> -3;
      case 2 -> Float.POSITIVE_INFINITY;
      case 3 -> Float.NaN;
      default ->
        random.nextBoolean()
            ? random.nextInt(1, 4 * (int) extent) / 4f
            : random.nextFloat() * extent;
    };
  }

  /** Premultiplied: opaque, translucent or transparent. */
  private static void color(MemorySegment data, long at, Random random) {
    float alpha = switch (random.nextInt(4)) {
      case 0, 1 -> 1;
      case 2 -> 0;
      default -> random.nextFloat();
    };
    for (int c = 0; c < 3; c++) {
      put(data, at + c * 4, alpha * random.nextFloat());
    }
    put(data, at + 12, alpha);
  }

  private static void put(MemorySegment data, long at, float value) {
    data.set(ValueLayout.JAVA_FLOAT, at, value);
  }

  private static boolean textLoads() {
    try {
      Natives.lookup("freetype");
      Natives.lookup("harfbuzz");
      return true;
    } catch (UnsatisfiedLinkError _) {
      return false;
    }
  }

  /**
   * The image, the floats before it and the blends are those of the reference. A NaN equals a NaN
   * whatever its bits, which Java leaves to the processor and the compiler's order of operands;
   * every NaN encodes to 0.
   */
  private static void assertSame(String name, Scene scene, int width, int height, float scale) {
    Recorder expected = new Recorder();
    Recorder actual = new Recorder();
    float[] before =
        ReferenceCpuRenderer.renderLinear(scene, width, height, scale, expected::blend);
    float[] after = CpuRenderer.renderLinear(scene, width, height, scale, actual::blend);
    for (int i = 0; i < before.length; i++) {
      if (Float.floatToIntBits(before[i]) != Float.floatToIntBits(after[i])) {
        int pixel = i / 4;
        fail(name + ": channel " + i % 4 + " of pixel " + pixel % width + "," + pixel / width
            + " is " + after[i] + ", was " + before[i]);
      }
    }
    assertEquals(expected.count, actual.count, name + ": blends");
    assertEquals(expected.hash, actual.hash, name + ": what the blends saw");
    byte[] image = CpuRenderer.render(scene, width, height, scale).rgba();
    byte[] reference = referenceEncoding(before);
    for (int i = 0; i < image.length; i++) {
      if (image[i] != reference[i]) {
        int pixel = i / 4;
        fail(name + ": byte " + i % 4 + " of pixel " + pixel % width + "," + pixel / width + " is "
            + (image[i] & 0xFF) + ", was " + (reference[i] & 0xFF));
      }
    }
  }

  /** A pixel's floats by their bits. */
  private record Floats(int red, int green, int blue, int alpha) {}

  /**
   * What the reference encodes the frame to, sooner: it encodes each pixel by itself, so it is
   * given each distinct pixel once, as an image one pixel high.
   */
  private static byte[] referenceEncoding(float[] frame) {
    Map<Floats, Integer> distinct = new HashMap<>();
    int[] index = new int[frame.length / 4];
    for (int at = 0; at < frame.length; at += 4) {
      index[at / 4] = distinct.computeIfAbsent(
          new Floats(
              Float.floatToRawIntBits(frame[at]),
              Float.floatToRawIntBits(frame[at + 1]),
              Float.floatToRawIntBits(frame[at + 2]),
              Float.floatToRawIntBits(frame[at + 3])),
          key -> distinct.size());
    }
    float[] pixels = new float[distinct.size() * 4];
    distinct.forEach((key, i) -> {
      pixels[i * 4] = Float.intBitsToFloat(key.red());
      pixels[i * 4 + 1] = Float.intBitsToFloat(key.green());
      pixels[i * 4 + 2] = Float.intBitsToFloat(key.blue());
      pixels[i * 4 + 3] = Float.intBitsToFloat(key.alpha());
    });
    byte[] encoded = ReferenceCpuRenderer.encode(pixels, distinct.size(), 1).rgba();
    byte[] rgba = new byte[frame.length];
    for (int pixel = 0; pixel < index.length; pixel++) {
      System.arraycopy(encoded, index[pixel] * 4, rgba, pixel * 4, 4);
    }
    return rgba;
  }

  /** Every blend in order: the pixel, its value before and the alpha, hashed. */
  private static final class Recorder {
    long count;
    long hash;

    void blend(float[] frame, int at, double alpha) {
      count++;
      hash = mix(hash, at);
      hash = mix(hash, Double.doubleToLongBits(alpha));
      for (int c = 0; c < 4; c++) {
        hash = mix(hash, Float.floatToIntBits(frame[at + c]));
      }
    }

    private static long mix(long hash, long value) {
      long h = (hash ^ value) * 0x9E3779B97F4A7C15L;
      return h ^ (h >>> 29);
    }
  }
}
