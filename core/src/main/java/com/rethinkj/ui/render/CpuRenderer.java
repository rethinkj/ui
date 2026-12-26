package com.rethinkj.ui.render;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Image;
import com.rethinkj.ui.text.Atlas;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Draws a {@link Scene} on the CPU. This is the reference the GPU renderer is checked against, so
 * its formulas are written to be obviously right, each as the shader has it, and its output is the
 * same bit for bit on every platform: plain IEEE arithmetic, and {@code StrictMath} wherever
 * {@code Math} is allowed to differ.
 *
 * <p>It is fast by not computing what is already known, never by computing it another way, so
 * that it draws the same bits as a loop that evaluates every formula at every pixel of every
 * instance: the pixels a rounded rectangle, an image's rectangle or a clip covers whole are found
 * without evaluating it at each ({@link Box}); a glyph's corrected coverage is computed once per
 * texel value, what a shadow's blur takes from x once per column and from y once per row, and the
 * encoding of a
 * pixel to sRGB once per value of its floats. {@code CpuRendererEquivalenceTest} holds it to that
 * loop.
 */
public final class CpuRenderer {

  private CpuRenderer() {}

  /**
   * @param width the width of the image in physical pixels
   * @param height the height of the image in physical pixels
   * @param scale physical pixels per logical pixel
   */
  public static Pixels render(Scene scene, int width, int height, float scale) {
    return encode(renderLinear(scene, width, height, scale), width, height);
  }

  /**
   * The image before it is encoded: linear light, premultiplied alpha, four floats per pixel in the
   * order red, green, blue, alpha. What an sRGB render target holds is this, encoded channel by
   * channel.
   */
  static float[] renderLinear(Scene scene, int width, int height, float scale) {
    return renderLinear(scene, width, height, scale, null);
  }

  /**
   * Sees every blend before it happens, for the test that bounds how far the GPU's blending may
   * lie from this renderer's. It changes nothing.
   */
  interface Blends {
    /**
     * @param frame the image so far, with the pixel as it is before the blend
     * @param at the index of the pixel's red value in {@code frame}
     * @param alpha the alpha of the source, which keeps {@code 1 - alpha} of the pixel
     */
    void blend(float[] frame, int at, double alpha);
  }

  /** As {@link #renderLinear(Scene, int, int, float)}, telling {@code blends} of each blend. */
  static float[] renderLinear(Scene scene, int width, int height, float scale, Blends blends) {
    // Starts fully transparent.
    float[] frame = new float[width * height * 4];
    Scratch scratch = new Scratch(width);
    for (int i = 0; i < scene.count(); i++) {
      switch (scene.getInt(i, Scene.KIND)) {
        case Scene.GLYPH -> glyph(scene, i, frame, width, height, scale, blends, scratch);
        case Scene.COLOR_GLYPH -> colorGlyph(scene, i, frame, width, height, scale, blends);
        case Scene.SHADOW -> shadow(scene, i, frame, width, height, scale, blends, scratch);
        case Scene.IMAGE -> image(scene, i, frame, width, height, scale, blends, scratch);
        case Scene.LINE -> line(scene, i, frame, width, height, scale, blends);
        case Scene.BAND -> band(scene, i, frame, width, height, scale, blends);
        case Scene.SQUIGGLE -> squiggle(scene, i, frame, width, height, scale, blends, scratch);
        case Scene.BLUR -> blur(scene, i, frame, width, height, scale, scratch);
        case Scene.STOPS, Scene.SHADER -> {} // drawn with the gradient before them, or GPU only
        default -> rect(scene, i, frame, width, height, scale, blends, scratch);
      }
    }
    return frame;
  }

  /** Room for one row of values per pixel, and the glyph corrections of one frame. */
  private static final class Scratch {
    final double[] coverage;
    final double[] fillShare;
    final double[] x;
    final double[] wide;
    final double[] narrow;
    final double[][] squareX;
    final double[] sample = new double[4];
    final double[] level = new double[4];
    final double[] gradient = new double[4];
    final Map<Correction, double[]> corrections = new HashMap<>();
    double[] blur;

    Scratch(int width) {
      coverage = new double[width];
      fillShare = new double[width];
      x = new double[width];
      wide = new double[width];
      narrow = new double[width];
      squareX = new double[4][width];
    }

    double[] blur(int length) {
      if (blur == null || blur.length < length) {
        blur = new double[length];
      }
      return blur;
    }
  }

  private record Bounds(int left, int top, int right, int bottom, boolean clipWhole) {}

  /** The pixels to visit for a shape and its clip, or null when none are visible. */
  private static Bounds bounds(Box shape, Box clip, double scale, int width, int height) {
    // One extra pixel on each side: the smoothed edge reaches half a pixel beyond the shape.
    int left = first(shape.centerX - shape.halfW, scale, width);
    int top = first(shape.centerY - shape.halfH, scale, height);
    int right = end(shape.centerX + shape.halfW, scale, width);
    int bottom = end(shape.centerY + shape.halfH, scale, height);

    // The clip's coverage multiplies the instance's. Entry 0 covers everything, so it is skipped.
    if (clip != null) {
      left = Math.max(left, first(clip.centerX - clip.halfW, scale, width));
      top = Math.max(top, first(clip.centerY - clip.halfH, scale, height));
      right = Math.min(right, end(clip.centerX + clip.halfW, scale, width));
      bottom = Math.min(bottom, end(clip.centerY + clip.halfH, scale, height));
    }
    if (left >= right || top >= bottom) {
      return null;
    }
    boolean clipWhole = clip != null && clip.coversWhole(left, top, right - 1, bottom - 1, scale);
    return new Bounds(left, top, right, bottom, clipWhole);
  }

  private static void rect(
      Scene scene,
      int i,
      float[] frame,
      int width,
      int height,
      double scale,
      Blends blends,
      Scratch scratch) {
    double w = scene.get(i, Scene.WIDTH);
    double h = scene.get(i, Scene.HEIGHT);
    if (!(w > 0 && h > 0)) {
      return;
    }
    double halfW = w / 2;
    double halfH = h / 2;
    double centerX = scene.get(i, Scene.X) + halfW;
    double centerY = scene.get(i, Scene.Y) + halfH;
    double[] radii = radii(scene, i, halfW, halfH);
    double[] borders = borders(scene, i);
    boolean border = borders[0] > 0 || borders[1] > 0 || borders[2] > 0 || borders[3] > 0;
    Box shape = new Box(centerX, centerY, halfW, halfH, radii, radii, null);
    Box inner = border ? inner(centerX, centerY, halfW, halfH, radii, borders, scale) : null;

    double gap = scene.get(i, Scene.ARC_GAP);
    if (gap >= 1) {
      return;
    }
    Arc arc = gap > 0 ? Arc.of(centerX, centerY, scene.get(i, Scene.ARC_START), gap) : null;

    Box clip = Box.clip(scene, scene.clipOf(i));
    Bounds bounds = bounds(shape, clip, scale, width, height);
    if (bounds == null) {
      return;
    }
    double[] fill = color(scene, i, Scene.FILL);
    double[] edge = color(scene, i, Scene.BORDER);
    Stops stops =
        scene.getInt(i, Scene.KIND) == Scene.GRADIENT ? new Stops(scene, i + 1, scale) : null;
    double[] gradient = scratch.gradient;
    // The source of a pixel covered whole: as in blend below, with coverage 1 and a fill share
    // of 0, in the border, or 1.
    double[][] whole = new double[2][4];
    for (int share = 0; share <= 1; share++) {
      for (int c = 0; c < 4; c++) {
        whole[share][c] = mix(fill[c], edge[c], share) * 1;
      }
    }
    double[] coverages = scratch.coverage;
    double[] fillShares = scratch.fillShare;

    // Elliptic corners of the fill or the clip are measured at every pixel: Box's argument is for
    // circles. So is an arc, which leaves out pixels the shape covers whole.
    boolean runs =
        (inner == null || inner.circular()) && (clip == null || clip.circular()) && arc == null;
    for (int py = bounds.top; py < bounds.bottom; py++) {
      double y = (py + 0.5) / scale;
      // A row that the fill reaches nowhere, as along a border at the top or the bottom, has
      // runs of pixels in the border color; any other its runs in the fill.
      int share =
          border && (inner == null || inner.missesRow(y, bounds.left, bounds.right, scale)) ? 0 : 1;
      // Measures from the left until a pixel is covered whole, by the shape and the clip, with
      // that fill share, then from the right until one is: the pixels between are covered whole
      // too (see Box), and only the measured ones need the formulas.
      int first = bounds.left;
      while (first < bounds.right
          && (!measure(
                  first,
                  y,
                  scale,
                  shape,
                  border,
                  inner,
                  clip,
                  bounds.clipWhole,
                  arc,
                  coverages,
                  fillShares,
                  share)
              || !runs)) {
        first++;
      }
      int last = bounds.right - 1;
      while (last > first
          && !measure(
              last,
              y,
              scale,
              shape,
              border,
              inner,
              clip,
              bounds.clipWhole,
              arc,
              coverages,
              fillShares,
              share)) {
        last--;
      }
      int row = py * width;
      for (int px = bounds.left; px < first; px++) {
        double[] color = stops == null ? fill : stops.over(fill, (px + 0.5) / scale, y, gradient);
        blend(frame, (row + px) * 4, color, edge, coverages[px], fillShares[px], blends);
      }
      double[] source = whole[share];
      for (int px = first; px <= last; px++) {
        if (stops == null) {
          blend(frame, (row + px) * 4, source[0], source[1], source[2], source[3], blends);
        } else {
          double[] color = stops.over(fill, (px + 0.5) / scale, y, gradient);
          blend(frame, (row + px) * 4, color, edge, 1, share, blends);
        }
      }
      for (int px = Math.max(last + 1, first); px < bounds.right; px++) {
        double[] color = stops == null ? fill : stops.over(fill, (px + 0.5) / scale, y, gradient);
        blend(frame, (row + px) * 4, color, edge, coverages[px], fillShares[px], blends);
      }
    }
  }

  /** The {@link Scene#STOPS} of a gradient or stripes, which give its fill at each point. */
  private static final class Stops {
    private final int shape;
    private final double x1;
    private final double y1;
    private final double x2;
    private final double y2;
    private final double stripeWidth;
    private final double stripePeriod;
    private final double halfPixel;
    private final double opacity;
    private final double[] from;
    private final double[] to;

    private Stops(Scene scene, int i, double scale) {
      shape = scene.getInt(i, Scene.GRADIENT_SHAPE);
      x1 = scene.get(i, Scene.X);
      y1 = scene.get(i, Scene.Y);
      x2 = scene.get(i, Scene.WIDTH);
      y2 = scene.get(i, Scene.HEIGHT);
      stripeWidth = scene.get(i, Scene.STRIPE_WIDTH);
      stripePeriod = scene.get(i, Scene.STRIPE_PERIOD);
      halfPixel = 0.5 / scale;
      opacity = scene.get(i, Scene.GRADIENT_OPACITY);
      from = color(scene, i, Scene.FILL);
      to = color(scene, i, Scene.BORDER);
    }

    /** The gradient over {@code fill} at {@code (x, y)}, into {@code out}. */
    double[] over(double[] fill, double x, double y, double[] out) {
      double s;
      if (shape == Scene.STRIPES) {
        double u = (x - x1) * x2 + (y - y1) * y2;
        double cover = (stripeLength(u + halfPixel, stripeWidth, stripePeriod)
                - stripeLength(u - halfPixel, stripeWidth, stripePeriod))
            / (2 * halfPixel);
        s = 1 - Math.clamp(cover, 0, 1);
      } else {
        double t;
        if (shape == Scene.RADIAL) {
          double ux = (x - x1) / x2;
          double uy = (y - y1) / y2;
          t = Math.min(StrictMath.sqrt(ux * ux + uy * uy), 1);
        } else {
          double dx = x2 - x1;
          double dy = y2 - y1;
          double span = dx * dx + dy * dy;
          t = span > 0 ? Math.clamp(((x - x1) * dx + (y - y1) * dy) / span, 0, 1) : 0;
        }
        s = t * t * (3 - 2 * t);
      }
      double rest = 1 - (from[3] + (to[3] - from[3]) * s);
      for (int c = 0; c < 4; c++) {
        out[c] = (from[c] + (to[c] - from[c]) * s) * opacity + fill[c] * rest;
      }
      return out;
    }

    /** How much of the line across stripes {@code w} wide every {@code p} lies in them up to v. */
    private static double stripeLength(double v, double w, double p) {
      double k = Math.floor(v / p);
      return k * w + Math.clamp(v - k * p, 0, w);
    }
  }

  /**
   * The radii of the instance's corners, top left, top right, bottom right, bottom left, each
   * clamped to half the shorter side.
   */
  private static double[] radii(Scene scene, int i, double halfW, double halfH) {
    double most = Math.min(halfW, halfH);
    return new double[] {
      Math.clamp(scene.get(i, Scene.RADIUS), 0, most),
      Math.clamp(scene.get(i, Scene.RADIUS_TOP_RIGHT), 0, most),
      Math.clamp(scene.get(i, Scene.RADIUS_BOTTOM_RIGHT), 0, most),
      Math.clamp(scene.get(i, Scene.RADIUS_BOTTOM_LEFT), 0, most)
    };
  }

  /** The widths of the instance's borders, top, right, bottom, left, 0 or more. */
  private static double[] borders(Scene scene, int i) {
    return new double[] {
      Math.max(scene.get(i, Scene.BORDER_WIDTH), 0),
      Math.max(scene.get(i, Scene.BORDER_RIGHT), 0),
      Math.max(scene.get(i, Scene.BORDER_BOTTOM), 0),
      Math.max(scene.get(i, Scene.BORDER_LEFT), 0)
    };
  }

  /**
   * Where a rectangle with a border shows its fill: moved in by each side's border, or out by a
   * physical pixel on a side without one, with corners whose radii are the outer ones less the
   * borders on either side, as {@link Scene} says; null when nothing is left. A corner between
   * two sides without a border keeps its radius, so square corners stay square.
   */
  private static Box inner(
      double centerX,
      double centerY,
      double halfW,
      double halfH,
      double[] radii,
      double[] borders,
      double scale) {
    double[] in = new double[4];
    for (int s = 0; s < 4; s++) {
      in[s] = borders[s] > 0 ? borders[s] : -1 / scale;
    }
    double innerHalfW = halfW - (in[3] + in[1]) / 2;
    double innerHalfH = halfH - (in[0] + in[2]) / 2;
    if (!(innerHalfW > 0 && innerHalfH > 0)) {
      return null;
    }
    double[] across = new double[4];
    double[] down = new double[4];
    for (int c = 0; c < 4; c++) {
      across[c] = Math.clamp(radii[c] - borders[c == 0 || c == 3 ? 3 : 1], 0, innerHalfW);
      down[c] = Math.clamp(radii[c] - borders[c < 2 ? 0 : 2], 0, innerHalfH);
    }
    return new Box(
        centerX + (in[3] - in[1]) / 2,
        centerY + (in[0] - in[2]) / 2,
        innerHalfW,
        innerHalfH,
        across,
        down,
        null);
  }

  /** Blends the rectangle's color over a pixel it covers this much of. */
  private static void blend(
      float[] frame,
      int at,
      double[] fill,
      double[] edge,
      double coverage,
      double fillShare,
      Blends blends) {
    if (coverage <= 0) {
      return;
    }
    blend(
        frame,
        at,
        mix(fill[0], edge[0], fillShare) * coverage,
        mix(fill[1], edge[1], fillShare) * coverage,
        mix(fill[2], edge[2], fillShare) * coverage,
        mix(fill[3], edge[3], fillShare) * coverage,
        blends);
  }

  /**
   * The coverage and the fill share of pixel {@code px} in the row whose centers lie at {@code y},
   * into {@code coverages[px]} and {@code fillShares[px]}; whether the coverage is exactly 1 and
   * the fill share exactly {@code share}.
   */
  private static boolean measure(
      int px,
      double y,
      double scale,
      Box shape,
      boolean border,
      Box inner,
      Box clip,
      boolean clipWhole,
      Arc arc,
      double[] coverages,
      double[] fillShares,
      int share) {
    // Distances are measured from the pixel's center, in logical pixels.
    double x = (px + 0.5) / scale;
    double coverage = shape.coverage(x, y, scale);
    if (clip != null) {
      coverage *= clipWhole ? 1 : clip.coverage(x, y, scale);
    }
    if (arc != null) {
      coverage *= arc.coverage(x, y, scale);
    }
    double fillShare = 1;
    if (border) {
      fillShare = inner != null ? inner.coverage(x, y, scale) : 0;
    }
    coverages[px] = coverage;
    fillShares[px] = fillShare;
    return coverage == 1 && fillShare == share && scale > 0;
  }

  /** Draws a glyph's bitmap one texel to one physical pixel, with its coverage corrected. */
  private static void glyph(
      Scene scene,
      int i,
      float[] frame,
      int width,
      int height,
      double scale,
      Blends blends,
      Scratch scratch) {
    int atlas = scene.getInt(i, Scene.ATLAS);
    int size = scene.getInt(i, Scene.ATLAS_SIZE);
    Atlas.Page page = scene.pages().get(scene.getInt(i, Scene.PAGE));
    // Clamped, not cast: a glyph is at most 0xFFFF texels wide, so one that starts further left
    // or above draws nothing either way, and a long cast to an int would wrap.
    int left = Math.clamp(Math.round(scene.get(i, Scene.X) * scale), -0x10000, width);
    int top = Math.clamp(Math.round(scene.get(i, Scene.Y) * scale), -0x10000, height);
    double[] corrected = corrections(scene, i, scratch);
    double[] color = color(scene, i, Scene.COLOR);
    Box clip = Box.clip(scene, scene.getInt(i, Scene.CLIP));
    // The pixels the loop below draws into; left + tx never wraps into the image.
    boolean clipWhole = clip != null
        && clip.coversWhole(
            Math.max(left, 0),
            Math.max(top, 0),
            (int) Math.min((long) left + (size & 0xFFFF) - 1, width - 1L),
            (int) Math.min((long) top + (size >>> 16) - 1, height - 1L),
            scale);
    for (int ty = 0; ty < size >>> 16; ty++) {
      int py = top + ty;
      for (int tx = 0; tx < (size & 0xFFFF); tx++) {
        int px = left + tx;
        if (px < 0 || py < 0 || px >= width || py >= height) {
          continue;
        }
        int a = page.coverage((atlas & 0xFFFF) + tx, (atlas >>> 16) + ty);
        if (a == 0) {
          continue;
        }
        double coverage = corrected[a];
        if (clip != null) {
          coverage *= clipWhole ? 1 : clip.coverage((px + 0.5) / scale, (py + 0.5) / scale, scale);
        }
        if (coverage <= 0) {
          continue;
        }
        blend(
            frame,
            (py * width + px) * 4,
            color[0] * coverage,
            color[1] * coverage,
            color[2] * coverage,
            color[3] * coverage,
            blends);
      }
    }
  }

  /** Draws a color glyph's premultiplied RGBA bitmap one texel to one physical pixel. */
  private static void colorGlyph(
      Scene scene, int i, float[] frame, int width, int height, double scale, Blends blends) {
    int atlas = scene.getInt(i, Scene.ATLAS);
    int size = scene.getInt(i, Scene.ATLAS_SIZE);
    Atlas.Page page = scene.colorPages().get(scene.getInt(i, Scene.PAGE));
    int left = Math.clamp(Math.round(scene.get(i, Scene.X) * scale), -0x10000, width);
    int top = Math.clamp(Math.round(scene.get(i, Scene.Y) * scale), -0x10000, height);
    double[] color = color(scene, i, Scene.COLOR);
    Box clip = Box.clip(scene, scene.getInt(i, Scene.CLIP));
    boolean clipWhole = clip != null
        && clip.coversWhole(
            Math.max(left, 0),
            Math.max(top, 0),
            Math.min(left + (size & 0xFFFF) - 1, width - 1),
            Math.min(top + (size >>> 16) - 1, height - 1),
            scale);
    for (int ty = 0; ty < size >>> 16; ty++) {
      int py = top + ty;
      for (int tx = 0; tx < (size & 0xFFFF); tx++) {
        int px = left + tx;
        if (px < 0 || py < 0 || px >= width || py >= height) {
          continue;
        }
        int texel = page.color((atlas & 0xFFFF) + tx, (atlas >>> 16) + ty);
        int a = texel >>> 24;
        if (a == 0) {
          continue;
        }
        double coverage = 1;
        if (clip != null) {
          coverage = clipWhole ? 1 : clip.coverage((px + 0.5) / scale, (py + 0.5) / scale, scale);
          if (coverage <= 0) {
            continue;
          }
        }
        blend(
            frame,
            (py * width + px) * 4,
            color[0] * Scene.linear(texel >> 16 & 0xFF) * coverage,
            color[1] * Scene.linear(texel >> 8 & 0xFF) * coverage,
            color[2] * Scene.linear(texel & 0xFF) * coverage,
            color[3] * (a / 255.0) * coverage,
            blends);
      }
    }
  }

  /** A glyph's correction, by the bits of its three floats. */
  private record Correction(int lightShare, int darkGamma, int lightGamma) {}

  /**
   * The corrected coverage of each texel value from 0 to 255 for the glyph's correction, computed
   * once per frame and correction.
   */
  private static double[] corrections(Scene scene, int i, Scratch scratch) {
    float share = scene.get(i, Scene.LIGHT_SHARE);
    float darkGamma = scene.get(i, Scene.DARK_GAMMA);
    float lightGamma = scene.get(i, Scene.LIGHT_GAMMA);
    return scratch.corrections.computeIfAbsent(
        new Correction(
            Float.floatToRawIntBits(share),
            Float.floatToRawIntBits(darkGamma),
            Float.floatToRawIntBits(lightGamma)),
        key -> {
          double[] corrected = new double[256];
          for (int a = 1; a < 256; a++) {
            corrected[a] = corrected(a / 255.0, darkGamma, lightGamma, share);
          }
          return corrected;
        });
  }

  /** A texel's coverage {@code a}, from 0 to 1, corrected as {@link Scene} says. */
  private static double corrected(double a, double darkGamma, double lightGamma, double share) {
    double dark = 1 - StrictMath.pow(1 - a, darkGamma);
    double light = StrictMath.pow(a, lightGamma);
    return dark + (light - dark) * share;
  }

  /**
   * Draws an image: its texels sampled as {@link Scene} says, with the coverage of its square
   * rectangle and of its clip. As for a rectangle, the pixels both cover whole are found without
   * measuring each.
   */
  private static void image(
      Scene scene,
      int i,
      float[] frame,
      int width,
      int height,
      double scale,
      Blends blends,
      Scratch scratch) {
    double w = scene.get(i, Scene.WIDTH);
    double h = scene.get(i, Scene.HEIGHT);
    if (!(w > 0 && h > 0)) {
      return;
    }
    double halfW = w / 2;
    double halfH = h / 2;
    double x0 = scene.get(i, Scene.X);
    double y0 = scene.get(i, Scene.Y);
    double centerX = x0 + halfW;
    double centerY = y0 + halfH;
    double[] square = new double[4];
    Box shape = new Box(centerX, centerY, halfW, halfH, square, square, null);
    Box clip = Box.clip(scene, scene.clipOf(i));
    Bounds bounds = bounds(shape, clip, scale, width, height);
    if (bounds == null) {
      return;
    }
    double[] color = color(scene, i, Scene.FILL);
    boolean mask = scene.getInt(i, Scene.IMAGE_MASK) == 1;
    Sampler sampler = new Sampler(scene, i, scale);
    double[] coverages = scratch.coverage;
    double[] fillShares = scratch.fillShare;
    double[] sample = scratch.sample;
    // Elliptic corners of the clip are measured at every pixel: Box's argument is for circles.
    boolean runs = clip == null || clip.circular();
    for (int py = bounds.top; py < bounds.bottom; py++) {
      double y = (py + 0.5) / scale;
      int first = bounds.left;
      while (first < bounds.right
          && (!measure(
                  first,
                  y,
                  scale,
                  shape,
                  false,
                  null,
                  clip,
                  bounds.clipWhole,
                  null,
                  coverages,
                  fillShares,
                  1)
              || !runs)) {
        first++;
      }
      int last = bounds.right - 1;
      while (last > first
          && !measure(
              last,
              y,
              scale,
              shape,
              false,
              null,
              clip,
              bounds.clipWhole,
              null,
              coverages,
              fillShares,
              1)) {
        last--;
      }
      int row = py * width;
      for (int px = bounds.left; px < bounds.right; px++) {
        double coverage = px >= first && px <= last ? 1 : coverages[px];
        if (coverage <= 0) {
          continue;
        }
        sampler.sample(px, py, sample, scratch.level);
        if (mask) {
          double a = sample[3];
          sample[0] = a;
          sample[1] = a;
          sample[2] = a;
        }
        blend(
            frame,
            (row + px) * 4,
            color[0] * sample[0] * coverage,
            color[1] * sample[1] * coverage,
            color[2] * sample[2] * coverage,
            color[3] * sample[3] * coverage,
            blends);
      }
    }
  }

  /** The texels of an image instance as {@link Scene} samples them, in premultiplied linear light. */
  private static final class Sampler {
    private final Image image;
    private final int width0;
    private final int height0;
    private final int levels;
    private final boolean exact;
    private final double originX;
    private final double originY;
    private final double ratioX;
    private final double ratioY;
    private final double lod;
    private final long snappedX;
    private final long snappedY;

    Sampler(Scene scene, int i, double scale) {
      image = scene.images().get(scene.getInt(i, Scene.IMAGE_INDEX));
      int size = scene.getInt(i, Scene.IMAGE_SIZE);
      width0 = size & 0xFFFF;
      height0 = size >>> 16;
      levels = Math.clamp(scene.getInt(i, Scene.LEVELS), 1, image.levels());
      originX = scene.get(i, Scene.X) * scale;
      originY = scene.get(i, Scene.Y) * scale;
      double extentW = scene.get(i, Scene.WIDTH) * scale;
      double extentH = scene.get(i, Scene.HEIGHT) * scale;
      snappedX = (long) Math.floor(originX + 0.5);
      snappedY = (long) Math.floor(originY + 0.5);
      exact = Math.abs(extentW - width0) < 1e-3
          && Math.abs(extentH - height0) < 1e-3
          && Math.abs(originX - Math.floor(originX + 0.5)) < 1e-3
          && Math.abs(originY - Math.floor(originY + 0.5)) < 1e-3;
      ratioX = width0 / extentW;
      ratioY = height0 / extentH;
      lod = StrictMath.log(Math.max(ratioX, ratioY)) / StrictMath.log(2);
    }

    /** The sample at the pixel whose top left corner is {@code px, py}, into {@code out}. */
    void sample(int px, int py, double[] out, double[] scratch) {
      if (exact) {
        texel(0, px - snappedX, py - snappedY, out);
        return;
      }
      double u = (px + 0.5 - originX) * ratioX;
      double v = (py + 0.5 - originY) * ratioY;
      if (!(lod > 0)) {
        bilinear(0, u, v, out);
        return;
      }
      double k = Math.floor(lod);
      if (k >= levels - 1) {
        bilinear(levels - 1, u, v, out);
        return;
      }
      int level = (int) k;
      double f = lod - k;
      bilinear(level, u, v, scratch);
      bilinear(level + 1, u, v, out);
      for (int c = 0; c < 4; c++) {
        out[c] = scratch[c] + (out[c] - scratch[c]) * f;
      }
    }

    /** Level {@code k} at the point {@code u, v} of level 0, from its four texels around it. */
    private void bilinear(int k, double u, double v, double[] out) {
      int w = image.levelWidth(k);
      int h = image.levelHeight(k);
      double fx = u * w / width0 - 0.5;
      double fy = v * h / height0 - 0.5;
      double floorX = Math.floor(fx);
      double floorY = Math.floor(fy);
      double ax = fx - floorX;
      double ay = fy - floorY;
      long tx = (long) floorX;
      long ty = (long) floorY;
      byte[] texels = image.level(k);
      int left = Math.clamp(tx, 0, w - 1);
      int right = Math.clamp(tx + 1, 0, w - 1);
      int upper = Math.clamp(ty, 0, h - 1) * w;
      int lower = Math.clamp(ty + 1, 0, h - 1) * w;
      for (int c = 0; c < 4; c++) {
        double a = value(texels, (upper + left) * 4 + c, c);
        double b = value(texels, (upper + right) * 4 + c, c);
        double d = value(texels, (lower + left) * 4 + c, c);
        double e = value(texels, (lower + right) * 4 + c, c);
        double over = a + (b - a) * ax;
        double under = d + (e - d) * ax;
        out[c] = over + (under - over) * ay;
      }
    }

    /** The texel {@code x, y} of level {@code k}, clamped into it. */
    private void texel(int k, long x, long y, double[] out) {
      int w = image.levelWidth(k);
      int at = (Math.clamp(y, 0, image.levelHeight(k) - 1) * w + Math.clamp(x, 0, w - 1)) * 4;
      byte[] texels = image.level(k);
      for (int c = 0; c < 4; c++) {
        out[c] = value(texels, at + c, c);
      }
    }

    /** A texel's channel: color decoded from sRGB, alpha divided by 255. */
    private static double value(byte[] texels, int at, int channel) {
      int b = texels[at] & 0xFF;
      return channel == 3 ? b / 255.0 : Scene.linear(b);
    }
  }

  /** Draws a line segment, a capsule with a smoothed edge. */
  private static void line(
      Scene scene, int i, float[] frame, int width, int height, double scale, Blends blends) {
    double half = scene.get(i, Scene.LINE_WIDTH) / 2;
    if (Double.isNaN(half) || half <= 0) {
      return;
    }
    double ax = scene.get(i, Scene.X);
    double ay = scene.get(i, Scene.Y);
    double ex = scene.get(i, Scene.X2);
    double ey = scene.get(i, Scene.Y2);
    double bx = ex - ax;
    double by = ey - ay;
    double length = bx * bx + by * by;
    Box shape = new Box(
        ax + bx / 2,
        ay + by / 2,
        Math.abs(bx) / 2 + half,
        Math.abs(by) / 2 + half,
        null,
        null,
        null);
    Box clip = Box.clip(scene, scene.clipOf(i));
    Bounds bounds = bounds(shape, clip, scale, width, height);
    if (bounds == null) {
      return;
    }
    double[] color = color(scene, i, Scene.COLOR);
    // Even at a round end, a covered pixel's center is within half the width plus half a
    // pixel of the infinite line. Allow another half pixel for rounding before projecting
    // that distance onto the row. Keep the box for short spans and where its edges exceed
    // int pixel coordinates, so doubles still have over 20 bits of subpixel precision.
    double radius = half + 1 / scale;
    boolean narrow = scale > 0
        && Math.min(Math.abs(bx), Math.abs(by)) > 2 * radius
        && (Math.abs(shape.centerX) + shape.halfW) * scale <= Integer.MAX_VALUE
        && (Math.abs(shape.centerY) + shape.halfH) * scale <= Integer.MAX_VALUE;
    double slope = narrow ? bx / by : 0;
    double reach = radius * StrictMath.sqrt(1 + slope * slope);
    for (int py = bounds.top; py < bounds.bottom; py++) {
      double y = (py + 0.5) / scale;
      int left = bounds.left;
      int right = bounds.right;
      if (narrow) {
        double center = ax + (y - ay) * slope;
        left = Math.max(left, (int) Math.floor((center - reach) * scale));
        right = Math.min(right, (int) Math.ceil((center + reach) * scale));
      }
      for (int px = left; px < right; px++) {
        double x = (px + 0.5) / scale;
        // From the end nearer the pixel, so a far end costs no precision near the other.
        double ux = x - ax;
        double uy = y - ay;
        double vx = x - ex;
        double vy = y - ey;
        boolean near = ux * ux + uy * uy <= vx * vx + vy * vy;
        double t = length > 0
            ? Math.clamp(near ? (ux * bx + uy * by) / length : -(vx * bx + vy * by) / length, 0, 1)
            : 0;
        double dx = near ? ux - bx * t : vx + bx * t;
        double dy = near ? uy - by * t : vy + by * t;
        double d = StrictMath.sqrt(dx * dx + dy * dy);
        double cover = coverage(d - half, scale) - coverage(d + half, scale);
        if (clip != null) {
          cover *= bounds.clipWhole ? 1 : clip.coverage(x, y, scale);
        }
        if (cover <= 0) {
          continue;
        }
        blend(
            frame,
            (py * width + px) * 4,
            color[0] * cover,
            color[1] * cover,
            color[2] * cover,
            color[3] * cover,
            blends);
      }
    }
  }

  /**
   * Draws a band between two lines over the pixel columns whose centers lie in {@code [x1, x2)},
   * each pixel covered as far as its height at the column's center lies between the lines.
   */
  private static void band(
      Scene scene, int i, float[] frame, int width, int height, double scale, Blends blends) {
    float x1 = scene.get(i, Scene.X);
    float x2 = scene.get(i, Scene.X2);
    double top1 = scene.get(i, Scene.Y);
    double top2 = scene.get(i, Scene.Y2);
    double bottom1 = scene.get(i, Scene.BOTTOM1);
    double bottom2 = scene.get(i, Scene.BOTTOM2);
    boolean fade = scene.get(i, Scene.BAND_FADE) != 0;
    if (x2 <= x1) {
      return;
    }
    // Within the image and a pixel beyond, so that a far end costs the box no precision.
    double left = Math.max(x1, -1 / scale);
    double right = Math.min(x2, (width + 1) / scale);
    double highest = Math.min(Math.min(top1, top2), Math.min(bottom1, bottom2));
    double lowest = Math.max(Math.max(top1, top2), Math.max(bottom1, bottom2));
    double high = Math.max(highest, -1 / scale);
    double low = Math.min(lowest, (height + 1) / scale);
    Box shape = new Box(
        (left + right) / 2,
        (high + low) / 2,
        (right - left) / 2,
        (low - high) / 2,
        null,
        null,
        null);
    Box clip = Box.clip(scene, scene.clipOf(i));
    Bounds bounds = bounds(shape, clip, scale, width, height);
    if (bounds == null) {
      return;
    }
    // The column's bounds in physical pixels as 32-bit products, as the GPU computes them.
    float from = x1 * (float) scale;
    float to = x2 * (float) scale;
    double[] color = color(scene, i, Scene.COLOR);
    for (int py = bounds.top; py < bounds.bottom; py++) {
      double y = (py + 0.5) / scale;
      for (int px = bounds.left; px < bounds.right; px++) {
        if (!(px + 0.5f >= from && px + 0.5f < to)) {
          continue;
        }
        double x = (px + 0.5) / scale;
        // From the nearer end, so a far end costs no precision near the other.
        boolean near = x - x1 <= x2 - x;
        double t = Math.clamp((near ? x - x1 : x2 - x) / (x2 - (double) x1), 0, 1);
        double a = near ? top1 + (top2 - top1) * t : top2 + (top1 - top2) * t;
        double b = near ? bottom1 + (bottom2 - bottom1) * t : bottom2 + (bottom1 - bottom2) * t;
        double cover = coverage(y - Math.max(a, b), scale) - coverage(y - Math.min(a, b), scale);
        if (fade && a != b) {
          cover *= Math.clamp((b - y) / (b - a), 0, 1);
        }
        if (clip != null) {
          cover *= bounds.clipWhole ? 1 : clip.coverage(x, y, scale);
        }
        if (Double.isNaN(cover) || cover <= 0) { // NaN where lines far beyond a float meet
          continue;
        }
        blend(
            frame,
            (py * width + px) * 4,
            color[0] * cover,
            color[1] * cover,
            color[2] * cover,
            color[3] * cover,
            blends);
      }
    }
  }

  /** Draws a squiggly underline: a sine wave antialiased by distance, bounded to its strip. */
  private static void squiggle(
      Scene scene,
      int i,
      float[] frame,
      int width,
      int height,
      double scale,
      Blends blends,
      Scratch scratch) {
    double w = scene.get(i, Scene.WIDTH);
    double amplitude = scene.get(i, Scene.AMPLITUDE);
    double wavelength = scene.get(i, Scene.WAVELENGTH);
    double stroke = scene.get(i, Scene.STROKE);
    if (!(w > 0 && amplitude >= 0 && wavelength > 0 && stroke > 0)) {
      return;
    }
    double x0 = scene.get(i, Scene.X);
    double mid = scene.get(i, Scene.Y);
    double phase = scene.get(i, Scene.PHASE);
    double halfW = w / 2;
    double half = stroke / 2;
    double reach = amplitude + half;
    Box shape = new Box(x0 + halfW, mid, halfW, reach, null, null, null);
    Box clip = Box.clip(scene, scene.clipOf(i));
    Bounds bounds = bounds(shape, clip, scale, width, height);
    if (bounds == null) {
      return;
    }
    double[] color = color(scene, i, Scene.COLOR);
    double[] endCovers = scratch.x;
    double[] waveYs = scratch.wide;
    double[] denoms = scratch.narrow;
    for (int px = bounds.left; px < bounds.right; px++) {
      double x = (px + 0.5) / scale;
      endCovers[px] = coverage(Math.abs(x - (x0 + halfW)) - halfW, scale);
      double[] sc = turn((x - x0) / wavelength + phase);
      waveYs[px] = mid + amplitude * sc[0];
      double slope = (2 * Math.PI) * amplitude / wavelength * sc[1];
      denoms[px] = StrictMath.sqrt(1 + slope * slope);
    }
    for (int py = bounds.top; py < bounds.bottom; py++) {
      double y = (py + 0.5) / scale;
      double outside = Math.abs(y - mid) - amplitude;
      int row = py * width;
      for (int px = bounds.left; px < bounds.right; px++) {
        double d = Math.max(Math.abs(y - waveYs[px]) / denoms[px], outside);
        double cover = (coverage(d - half, scale) - coverage(d + half, scale)) * endCovers[px];
        if (clip != null) {
          cover *= bounds.clipWhole ? 1 : clip.coverage((px + 0.5) / scale, y, scale);
        }
        if (!(cover > 0)) {
          continue;
        }
        blend(
            frame,
            (row + px) * 4,
            color[0] * cover,
            color[1] * cover,
            color[2] * cover,
            color[3] * cover,
            blends);
      }
    }
  }

  /**
   * Blurs what is already drawn behind a rounded rectangle with a separable Gaussian over physical
   * pixels (linear premultiplied RGBA), mixing the result into {@code frame} by the shape's and
   * clip's coverage times opacity.
   */
  private static void blur(
      Scene scene, int i, float[] frame, int width, int height, double scale, Scratch scratch) {
    double w = scene.get(i, Scene.WIDTH);
    double h = scene.get(i, Scene.HEIGHT);
    // In floats, as the shader has it, so that both take the same kernel.
    float s = Math.min(scene.get(i, Scene.SIGMA) * (float) scale, Scene.MAX_BLUR_SIGMA);
    double opacity = Math.clamp(scene.get(i, Scene.FILL + 12), 0, 1);
    if (!(w > 0 && h > 0 && s > 0 && opacity > 0)) {
      return;
    }
    double halfW = w / 2;
    double halfH = h / 2;
    double centerX = scene.get(i, Scene.X) + halfW;
    double centerY = scene.get(i, Scene.Y) + halfH;
    double[] radii = radii(scene, i, halfW, halfH);
    Box shape = new Box(centerX, centerY, halfW, halfH, radii, radii, null);
    Box clip = Box.clip(scene, scene.clipOf(i));
    Bounds bounds = bounds(shape, clip, scale, width, height);
    if (bounds == null) {
      return;
    }
    BackdropBlur blur = new BackdropBlur(frame, width, height, bounds, s, scratch);
    for (int py = bounds.top; py < bounds.bottom; py++) {
      blur.prepareRow(py);
      double y = (py + 0.5) / scale;
      for (int px = bounds.left; px < bounds.right; px++) {
        double x = (px + 0.5) / scale;
        double coverage = shape.coverage(x, y, scale);
        if (clip != null && !bounds.clipWhole) {
          coverage *= clip.coverage(x, y, scale);
        }
        double t = coverage * opacity;
        if (t > 0) {
          blur.mix(px, py, t);
        }
      }
    }
  }

  /** The Gaussian kernel and the rows its vertical pass needs, reused as the pass moves down. */
  private static final class BackdropBlur {
    private final float[] frame;
    private final int width;
    private final int height;
    private final int left;
    private final int columns;
    private final int radius;
    private final double[] weights;
    private final double weightSum;
    private final int rows;
    private final double[] horizontal;
    private int nextRow;

    BackdropBlur(
        float[] frame, int width, int height, Bounds bounds, float sigma, Scratch scratch) {
      this.frame = frame;
      this.width = width;
      this.height = height;
      left = bounds.left;
      columns = bounds.right - left;
      radius = (int) Math.ceil(3 * sigma);
      double denom = 2 * sigma * sigma;
      weights = new double[radius + 1];
      weights[0] = 1;
      double sum = 1;
      for (int k = 1; k <= radius; k++) {
        weights[k] = StrictMath.exp(-(double) (k * k) / denom);
        sum += 2 * weights[k];
      }
      weightSum = sum;

      nextRow = Math.max(bounds.top - radius, 0);
      int bottom = Math.min(bounds.bottom + radius, height);
      rows = Math.min(2 * radius + 1, bottom - nextRow);
      horizontal = scratch.blur(columns * rows * 4);
    }

    /** Read the original pixels before mixing into the frame. Row y occupies slot y % rows. */
    void prepareRow(int y) {
      int last = Math.min(y + radius, height - 1);
      while (nextRow <= last) {
        filterRow(nextRow++);
      }
    }

    private void filterRow(int y) {
      int src = y * width;
      int dst = (y % rows) * columns;
      for (int x = left; x < left + columns; x++) {
        int base = (src + x) * 4;
        double r = frame[base];
        double g = frame[base + 1];
        double b = frame[base + 2];
        double a = frame[base + 3];
        for (int k = 1; k <= radius; k++) {
          double weight = weights[k];
          int lo = (src + Math.max(0, x - k)) * 4;
          int hi = (src + Math.min(width - 1, x + k)) * 4;
          r += ((double) frame[lo] + frame[hi]) * weight;
          g += ((double) frame[lo + 1] + frame[hi + 1]) * weight;
          b += ((double) frame[lo + 2] + frame[hi + 2]) * weight;
          a += ((double) frame[lo + 3] + frame[hi + 3]) * weight;
        }
        int out = (dst + (x - left)) * 4;
        horizontal[out] = r / weightSum;
        horizontal[out + 1] = g / weightSum;
        horizontal[out + 2] = b / weightSum;
        horizontal[out + 3] = a / weightSum;
      }
    }

    /** Apply the same kernel vertically and mix with the original pixel. */
    void mix(int x, int y, double t) {
      int col = x - left;
      int center = index(y, col);
      double r = horizontal[center];
      double g = horizontal[center + 1];
      double b = horizontal[center + 2];
      double a = horizontal[center + 3];
      for (int k = 1; k <= radius; k++) {
        double weight = weights[k];
        int up = index(Math.max(0, y - k), col);
        int down = index(Math.min(height - 1, y + k), col);
        r += (horizontal[up] + horizontal[down]) * weight;
        g += (horizontal[up + 1] + horizontal[down + 1]) * weight;
        b += (horizontal[up + 2] + horizontal[down + 2]) * weight;
        a += (horizontal[up + 3] + horizontal[down + 3]) * weight;
      }
      int at = (y * width + x) * 4;
      frame[at] = (float) (frame[at] + (r / weightSum - frame[at]) * t);
      frame[at + 1] = (float) (frame[at + 1] + (g / weightSum - frame[at + 1]) * t);
      frame[at + 2] = (float) (frame[at + 2] + (b / weightSum - frame[at + 2]) * t);
      frame[at + 3] = (float) (frame[at + 3] + (a / weightSum - frame[at + 3]) * t);
    }

    private int index(int y, int column) {
      return ((y % rows) * columns + column) * 4;
    }
  }

  /** Draws a shadow: its shape blurred, over the shape grown by three deviations. */
  private static void shadow(
      Scene scene,
      int i,
      float[] frame,
      int width,
      int height,
      double scale,
      Blends blends,
      Scratch scratch) {
    double w = scene.get(i, Scene.WIDTH);
    double h = scene.get(i, Scene.HEIGHT);
    if (!(w > 0 && h > 0)) {
      return;
    }
    double halfW = w / 2;
    double halfH = h / 2;
    double centerX = scene.get(i, Scene.X) + halfW;
    double centerY = scene.get(i, Scene.Y) + halfH;
    double[] radii = radii(scene, i, halfW, halfH);
    double radius = radii[0];
    double sigma = deviation(scene.get(i, Scene.SIGMA), scale);
    // The blur reaches three deviations beyond the shape, and one pixel more as for a rectangle.
    // shortcut: what lies beyond, at most 0.14 % of the color, is cut off, which a light glow on
    // black shows as a faint edge; reach four deviations if glows need it.
    double reachW = halfW + 3 * sigma;
    double reachH = halfH + 3 * sigma;
    int left = first(centerX - reachW, scale, width);
    int top = first(centerY - reachH, scale, height);
    int right = end(centerX + reachW, scale, width);
    int bottom = end(centerY + reachH, scale, height);
    int clipIndex = scene.clipOf(i);
    if (clipIndex != 0) {
      double clipX = scene.clipGet(clipIndex, Scene.X);
      double clipY = scene.clipGet(clipIndex, Scene.Y);
      left = Math.max(left, first(clipX, scale, width));
      top = Math.max(top, first(clipY, scale, height));
      right = Math.min(right, end(clipX + scene.clipGet(clipIndex, Scene.WIDTH), scale, width));
      bottom = Math.min(bottom, end(clipY + scene.clipGet(clipIndex, Scene.HEIGHT), scale, height));
    }
    if (left >= right || top >= bottom) {
      return;
    }
    Box clip = Box.clip(scene, clipIndex);
    boolean clipWhole = clip != null && clip.coversWhole(left, top, right - 1, bottom - 1, scale);
    Box cut = shadowCut(scene, i);
    double[] color = color(scene, i, Scene.FILL);
    if (!(radii[1] == radius && radii[2] == radius && radii[3] == radius)) {
      corners(
          centerX, centerY, halfW, halfH, radii, sigma, left, top, right, bottom, clip, clipWhole,
          cut, color, frame, width, scale, blends, scratch);
      return;
    }
    double straightW = halfW - radius;
    double straightH = halfH - radius;
    // The blur across x depends on the column alone, and across y on the row alone.
    double[] xs = scratch.x;
    double[] wide = scratch.wide;
    double[] narrow = scratch.narrow;
    for (int px = left; px < right; px++) {
      xs[px] = (px + 0.5) / scale - centerX;
      wide[px] = across(xs[px], halfW, sigma);
      narrow[px] = across(xs[px], straightW, sigma);
    }
    for (int py = top; py < bottom; py++) {
      double y = (py + 0.5) / scale - centerY;
      double tall = across(y, halfH, sigma);
      double flat = across(y, straightH, sigma);
      double[] lower = radius > 0 ? slices(y - straightH, radius, sigma) : null;
      double[] upper = radius > 0 ? slices(-y - straightH, radius, sigma) : null;
      for (int px = left; px < right; px++) {
        double coverage = shadow(
            xs[px], straightW, radius, sigma, wide[px], narrow[px], tall, flat, lower, upper);
        if (cut != null) {
          coverage *= 1 - cut.coverage((px + 0.5) / scale, (py + 0.5) / scale, scale);
        }
        if (clip != null) {
          coverage *= clipWhole ? 1 : clip.coverage((px + 0.5) / scale, (py + 0.5) / scale, scale);
        }
        if (coverage <= 0) {
          continue;
        }
        blend(
            frame,
            (py * width + px) * 4,
            color[0] * coverage,
            color[1] * coverage,
            color[2] * coverage,
            color[3] * coverage,
            blends);
      }
    }
  }

  /** The element's border box to cut out of a shadow, or null when the shadow carries none. */
  private static Box shadowCut(Scene scene, int i) {
    double w = scene.get(i, Scene.SHADOW_CUT_WIDTH);
    double h = scene.get(i, Scene.SHADOW_CUT_HEIGHT);
    if (!(w > 0 && h > 0)) {
      return null;
    }
    double halfW = w / 2;
    double halfH = h / 2;
    double most = Math.min(halfW, halfH);
    double[] radii = new double[4];
    for (int c = 0; c < 4; c++) {
      radii[c] = Math.clamp(scene.get(i, Scene.SHADOW_CUT_RADII + 4 * c), 0, most);
    }
    return new Box(
        scene.get(i, Scene.SHADOW_CUT_X) + halfW,
        scene.get(i, Scene.SHADOW_CUT_Y) + halfH,
        halfW,
        halfH,
        radii,
        radii,
        null);
  }

  /**
   * Draws a shadow whose corners have different radii: the box, less each rounded corner's square,
   * plus its quarter disk. What depends on x alone is computed once per column, what depends on y
   * once per row.
   */
  private static void corners(
      double centerX,
      double centerY,
      double halfW,
      double halfH,
      double[] radii,
      double sigma,
      int left,
      int top,
      int right,
      int bottom,
      Box clip,
      boolean clipWhole,
      Box cut,
      double[] color,
      float[] frame,
      int width,
      double scale,
      Blends blends,
      Scratch scratch) {
    double[] xs = scratch.x;
    double[] wide = scratch.wide;
    double[][] squareX = scratch.squareX;
    for (int px = left; px < right; px++) {
      xs[px] = (px + 0.5) / scale - centerX;
      wide[px] = across(xs[px], halfW, sigma);
      for (int c = 0; c < 4; c++) {
        double side = c == 1 || c == 2 ? xs[px] : -xs[px];
        squareX[c][px] = below(halfW - side, sigma) - below(halfW - radii[c] - side, sigma);
      }
    }
    double[] squareY = new double[4];
    double[][] slices = new double[4][];
    for (int py = top; py < bottom; py++) {
      double y = (py + 0.5) / scale - centerY;
      double tall = across(y, halfH, sigma);
      for (int c = 0; c < 4; c++) {
        double side = c >= 2 ? y : -y;
        double straightH = halfH - radii[c];
        squareY[c] = below(halfH - side, sigma) - below(straightH - side, sigma);
        slices[c] = radii[c] > 0 ? slices(side - straightH, radii[c], sigma) : null;
      }
      for (int px = left; px < right; px++) {
        double coverage = wide[px] * tall;
        for (int c = 0; c < 4; c++) {
          if (radii[c] > 0) {
            double side = c == 1 || c == 2 ? xs[px] : -xs[px];
            coverage += quarter(side - (halfW - radii[c]), slices[c], radii[c], sigma)
                - squareX[c][px] * squareY[c];
          }
        }
        coverage = Math.min(coverage, 1);
        if (cut != null) {
          coverage *= 1 - cut.coverage((px + 0.5) / scale, (py + 0.5) / scale, scale);
        }
        if (clip != null) {
          coverage *= clipWhole ? 1 : clip.coverage((px + 0.5) / scale, (py + 0.5) / scale, scale);
        }
        if (coverage <= 0) {
          continue;
        }
        blend(
            frame,
            (py * width + px) * 4,
            color[0] * coverage,
            color[1] * coverage,
            color[2] * coverage,
            color[3] * coverage,
            blends);
      }
    }
  }

  /**
   * As {@link #shadow(double, double, double, double, double, double)} with a radius per corner,
   * top left, top right, bottom right, bottom left, each at most half the shorter side.
   */
  static double shadow(
      double x, double y, double halfW, double halfH, double[] radii, double sigma) {
    if (radii[1] == radii[0] && radii[2] == radii[0] && radii[3] == radii[0]) {
      return shadow(x, y, halfW, halfH, radii[0], sigma);
    }
    double coverage = across(x, halfW, sigma) * across(y, halfH, sigma);
    for (int c = 0; c < 4; c++) {
      double r = radii[c];
      if (r > 0) {
        double sideX = c == 1 || c == 2 ? x : -x;
        double sideY = c >= 2 ? y : -y;
        double straightH = halfH - r;
        coverage += quarter(sideX - (halfW - r), slices(sideY - straightH, r, sigma), r, sigma)
            - (below(halfW - sideX, sigma) - below(halfW - r - sideX, sigma))
                * (below(halfH - sideY, sigma) - below(straightH - sideY, sigma));
      }
    }
    return Math.min(coverage, 1);
  }

  /**
   * A shadow's deviation with the pixel's added: a box one physical pixel wide has the variance
   * 1/12 of a Gaussian.
   */
  static double deviation(double sigma, double scale) {
    return StrictMath.sqrt(sigma * sigma + 1 / (12 * scale * scale));
  }

  /** Slices of a quarter disk in {@link #quarter}. */
  private static final int SLICES = 8;

  /**
   * How much of a Gaussian of deviation {@code sigma} around the point {@code x, y} lies in a
   * rounded rectangle centered on the origin: two crossed boxes, whose blur is exact, and the
   * quarter disks at their corners.
   */
  static double shadow(
      double x, double y, double halfW, double halfH, double radius, double sigma) {
    double straightW = halfW - radius;
    double straightH = halfH - radius;
    return shadow(
        x,
        straightW,
        radius,
        sigma,
        across(x, halfW, sigma),
        across(x, straightW, sigma),
        across(y, halfH, sigma),
        across(y, straightH, sigma),
        radius > 0 ? slices(y - straightH, radius, sigma) : null,
        radius > 0 ? slices(-y - straightH, radius, sigma) : null);
  }

  /**
   * As {@link #shadow(double, double, double, double, double, double)}, with what depends on x
   * alone given ({@code wide}, {@code narrow}) and what depends on y alone ({@code tall}, {@code
   * flat}, and the {@link #slices} at {@code y - (h - r)} and {@code -y - (h - r)}), so that a
   * renderer computes those once per column and once per row.
   */
  private static double shadow(
      double x,
      double straightW,
      double radius,
      double sigma,
      double wide,
      double narrow,
      double tall,
      double flat,
      double[] lower,
      double[] upper) {
    double coverage = wide * flat + narrow * tall - narrow * flat;
    if (radius > 0) {
      coverage += quarter(x - straightW, lower, radius, sigma)
          + quarter(-x - straightW, lower, radius, sigma)
          + quarter(x - straightW, upper, radius, sigma)
          + quarter(-x - straightW, upper, radius, sigma);
    }
    return Math.min(coverage, 1);
  }

  /** The Gaussian's mass from {@code -half} to {@code half}, seen from {@code t}. */
  private static double across(double t, double half, double sigma) {
    return below(t + half, sigma) - below(t - half, sigma);
  }

  /**
   * The blur of the quarter disk of radius {@code r} at the origin towards {@code +x, +y}, seen
   * from {@code u, v}: within three deviations of {@code v}, in slices of equal height, each the
   * Gaussian's exact mass across the slice times its mass along the disk at the slice's middle.
   * What depends on {@code v} alone comes as its {@link #slices}.
   */
  private static double quarter(double u, double[] slices, double r, double sigma) {
    double reach = 3 * sigma;
    if (slices == null || u < -reach || u > r + reach) {
      return 0;
    }
    double inside = below(-u, sigma);
    double sum = 0;
    for (int i = 0; i < SLICES; i++) {
      sum += (below(slices[2 * i] - u, sigma) - inside) * slices[2 * i + 1];
    }
    return sum;
  }

  /**
   * What {@link #quarter} needs of {@code v}, which it shares with a row of pixels: for each slice,
   * the disk's extent at its middle and the Gaussian's mass across it, {@code (P(top - v) -
   * P(bottom - v))}; or null when no part of the disk's height lies within three deviations.
   */
  private static double[] slices(double v, double r, double sigma) {
    double reach = 3 * sigma;
    double low = Math.max(v - reach, 0);
    double high = Math.min(v + reach, r);
    if (!(high > low)) {
      return null;
    }
    double step = (high - low) / SLICES;
    double before = below(low - v, sigma);
    double[] slices = new double[2 * SLICES];
    for (int i = 1; i <= SLICES; i++) {
      double top = low + step * i;
      double after = below(top - v, sigma);
      double middle = top - step / 2;
      slices[2 * i - 2] = StrictMath.sqrt(Math.max(r * r - middle * middle, 0));
      slices[2 * i - 1] = after - before;
      before = after;
    }
    return slices;
  }

  /** How much of a Gaussian of deviation {@code sigma} around 0 lies below {@code t}. */
  private static double below(double t, double sigma) {
    return 0.5 + 0.5 * erf(t * (0.7071067811865476 / sigma));
  }

  /**
   * The error function as Abramowitz and Stegun's 7.1.28 has it, within 3e-7: arithmetic only, so
   * that the shader computes the same.
   */
  static double erf(double x) {
    double a = Math.min(Math.abs(x), 4);
    double p = 1
        + a
            * (0.0705230784
                + a
                    * (0.0422820123
                        + a
                            * (0.0092705272
                                + a * (0.0001520143 + a * (0.0002765672 + a * 0.0000430638)))));
    p *= p;
    p *= p;
    p *= p;
    p *= p;
    return Math.signum(x) * (1 - 1 / p);
  }

  /**
   * A rounded rectangle, an instance's shape or a clip, by its center, half size and the radii of
   * its corners in logical pixels, top left, top right, bottom right, bottom left, across ({@code
   * rx}) and from top to bottom ({@code ry}); the corner on a point's side of the center ({@code x
   * > 0} right, {@code y > 0} below) gives its distance. A clip or the fill of a border whose
   * sides differ may have corners whose two radii differ.
   *
   * <p>The pixels it covers whole, with a coverage of exactly 1, can be found without computing
   * the coverage of each: in a row of pixels they are one run without gaps, and a box of pixels
   * whose four corners they include lies among them. That holds for the coverage as computed in
   * doubles, not only for the exact one, because every step of it is monotonic and IEEE rounding
   * keeps that: the offset {@code x} of the pixel's center {@code (px + 0.5) / scale} from the
   * center grows with {@code px}; {@link CpuRenderer#distance} grows with {@code |x|}, as each of
   * its additions, maxima, minima, squares of values of 0 or more and its square root does; and
   * {@link CpuRenderer#coverage}, {@code 0.5 - distance * scale} clamped, shrinks as the distance
   * grows when {@code scale > 0}. A pixel between two others of its row has an {@code |x|} no
   * larger than the larger of theirs, so a coverage no smaller than the smaller of theirs: 1 if
   * both have 1. The same holds for {@code |y|} in a column, so in a box the corner farthest from
   * the center on both axes has the smallest coverage. With a radius per corner that holds in
   * each quadrant, and a pixel between two others of its row lies on the side of one of them with
   * an {@code |x|} no larger than its, as the corner of a box on its side does on both axes. A
   * product of coverages, each from 0 to 1, is 1 only where each is, so the pixels that several
   * boxes all cover whole are a run too. A value that is not a number makes the coverage NaN, which
   * is never 1, and a scale of 0 or less is taken for no shortcut. This is shown for circular
   * corners only ({@link #circular}); an instance whose fill or clip has elliptic ones is measured
   * at every pixel.
   *
   * <p>A clip whose entry has a parent covers a pixel as the smaller of its own coverage and its
   * parents' ({@link #outer}), as {@link Scene} says; the minimum of values from 0 to 1 is 1 only
   * where each is. So a chain keeps both arguments: in a row, the pixels each box of the chain
   * covers whole are a run, and so are those all of them cover, where the runs overlap; and a
   * chain that covers the four corner pixels of a box of pixels whole covers them whole by each of
   * its boxes, each of which then covers the whole box of pixels, and so does the chain.
   *
   * @param outer the clip whose coverage this one's is taken with, or null
   */
  private record Box(
      double centerX,
      double centerY,
      double halfW,
      double halfH,
      double[] rx,
      double[] ry,
      Box outer) {

    /**
     * The entry of the clip table with the entries along its parents, or null for entry 0, which
     * covers everything. A parent that does not come before its entry ends the chain.
     */
    static Box clip(Scene scene, int clip) {
      if (clip == 0) {
        return null;
      }
      int parent = scene.clipParent(clip);
      double halfW = scene.clipGet(clip, Scene.WIDTH) / 2;
      double halfH = scene.clipGet(clip, Scene.HEIGHT) / 2;
      double[] rx = new double[4];
      double[] ry = new double[4];
      for (int c = 0; c < 4; c++) {
        rx[c] = Math.clamp(scene.clipGet(clip, Scene.RADIUS + 4 * c), 0, halfW);
        ry[c] = Math.clamp(scene.clipGet(clip, Scene.CLIP_RADII_Y + 4 * c), 0, halfH);
      }
      return new Box(
          scene.clipGet(clip, Scene.X) + halfW,
          scene.clipGet(clip, Scene.Y) + halfH,
          halfW,
          halfH,
          rx,
          ry,
          parent > 0 && parent < clip ? clip(scene, parent) : null);
    }

    /** Whether each corner of this box and its parents is a quarter of a circle. */
    boolean circular() {
      for (Box box = this; box != null; box = box.outer) {
        for (int c = 0; c < 4; c++) {
          if (box.rx[c] != box.ry[c]) {
            return false;
          }
        }
      }
      return true;
    }

    /**
     * How much of the pixel centered at {@code x, y}, in logical pixels, the box covers, and the
     * clips it lies in.
     */
    double coverage(double x, double y, double scale) {
      double cover = own(x, y, scale);
      for (Box clip = outer; clip != null; clip = clip.outer) {
        cover = Math.min(cover, clip.own(x, y, scale));
      }
      return cover;
    }

    /** How much of the pixel centered at {@code x, y} the box covers by itself. */
    private double own(double x, double y, double scale) {
      double dx = x - centerX;
      double dy = y - centerY;
      int c = corner(dx, dy);
      return CpuRenderer.coverage(distance(dx, dy, halfW, halfH, rx[c], ry[c]), scale);
    }

    /**
     * Whether it covers none of the pixels from {@code left} to {@code right - 1} in the row whose
     * centers lie at {@code y}: in a row, the coverage is largest at the pixels nearest the center
     * on either side (see above), which are among the four around where the center falls.
     */
    boolean missesRow(double y, int left, int right, double scale) {
      if (!circular()) {
        return false;
      }
      // Clamped before the cast, so that a center far outside cannot overflow the loop below.
      int middle = (int) Math.clamp(Math.floor(centerX * scale - 0.5), left - 1.0, right);
      for (int px = middle - 1; px <= middle + 2; px++) {
        if (coverage((Math.clamp(px, left, right - 1) + 0.5) / scale, y, scale) != 0) {
          return false;
        }
      }
      return true;
    }

    /** Whether it covers every pixel from {@code left, top} to {@code right, bottom} whole. */
    boolean coversWhole(int left, int top, int right, int bottom, double scale) {
      return scale > 0
          && circular()
          && left <= right
          && top <= bottom
          && whole(left, top, scale)
          && whole(right, top, scale)
          && whole(left, bottom, scale)
          && whole(right, bottom, scale);
    }

    private boolean whole(int px, int py, double scale) {
      return coverage((px + 0.5) / scale, (py + 0.5) / scale, scale) == 1;
    }
  }

  /**
   * The arc a rectangle shows within, as {@link Scene} says: around the center {@code centerX,
   * centerY}, the part of a turn it covers, and the sine and cosine of its bisector and of half its
   * angle.
   */
  private record Arc(
      double centerX,
      double centerY,
      double sweep,
      double sinB,
      double cosB,
      double sinH,
      double cosH) {

    static Arc of(double centerX, double centerY, double start, double gap) {
      double sweep = 1 - gap;
      double[] b = turn(start + sweep / 2);
      double[] h = turn(sweep / 2);
      return new Arc(centerX, centerY, sweep, b[0], b[1], h[0], h[1]);
    }

    /** How much of the pixel centered at {@code x, y} the arc lets through. */
    double coverage(double x, double y, double scale) {
      double px = x - centerX;
      double py = y - centerY;
      double across = Math.abs(px * cosB + py * sinB);
      double along = px * sinB - py * cosB;
      double length = StrictMath.sqrt(px * px + py * py);
      return apex(
          sweep <= 0.5
              ? narrow(across, along, length, sinH, cosH, scale)
              : 1 - narrow(across, -along, length, sinH, -cosH, scale),
          sweep,
          length,
          scale);
    }
  }

  /**
   * The coverage of an arc of at most half a turn at a point {@code x} beside its bisector, 0 or
   * more, and {@code y} along it, {@code length} from its center, with the sine and cosine of half
   * its angle.
   */
  static double narrow(double x, double y, double length, double sin, double cos, double scale) {
    // At half a turn the cosine is 0 up to rounding, whose sign would pick the near edge's side.
    cos = Math.max(cos, 0);
    double near = x * sin + y * cos >= 0 ? -x * cos + y * sin : -length;
    double far = y * cos - x * sin >= 0 ? x * cos + y * sin : length;
    return Math.max(coverage(-near, scale) + coverage(-far, scale) - 1, 0);
  }

  /**
   * An arc's coverage near its center, where its edges meet: {@code sweep} up to half a physical
   * pixel away, where the ramps of the edges reach the center, and {@code coverage} from sqrt(1/2)
   * of one on, as far as the pixels around a center on their corners lie, with a ramp between.
   */
  static double apex(double coverage, double sweep, double length, double scale) {
    return sweep + (coverage - sweep) * Math.clamp((2 * length * scale - 1) / RAMP, 0.0, 1.0);
  }

  /** From half a pixel to sqrt(1/2) of one, twice over. */
  private static final double RAMP = Math.sqrt(2) - 1;

  /**
   * The sine and cosine of {@code t} turns: brought into a quarter turn around 0, then the terms of
   * their series up to {@code x^11} and {@code x^12}, within 1e-7, by arithmetic alone, as the GPU
   * computes them.
   */
  static double[] turn(double t) {
    double r = t - Math.floor(t + 0.5); // from -1/2 to 1/2
    double flip = 1;
    if (r > 0.25) {
      r = 0.5 - r;
      flip = -1;
    } else if (r < -0.25) {
      r = -0.5 - r;
      flip = -1;
    }
    double x = r * (2 * Math.PI);
    double x2 = x * x;
    double sin = x * (1 - x2 / 6 * (1 - x2 / 20 * (1 - x2 / 42 * (1 - x2 / 72 * (1 - x2 / 110)))));
    double cos =
        1 - x2 / 2 * (1 - x2 / 12 * (1 - x2 / 30 * (1 - x2 / 56 * (1 - x2 / 90 * (1 - x2 / 132)))));
    return new double[] {sin, flip * cos};
  }

  /** The four channels of the color at {@code field} of instance {@code i}. */
  private static double[] color(Scene scene, int i, int field) {
    double[] color = new double[4];
    for (int c = 0; c < 4; c++) {
      color[c] = scene.get(i, field + c * 4);
    }
    return color;
  }

  /** One channel of the instance's color: the border color, or the fill where the fill shows. */
  private static double mix(double fill, double edge, double fillShare) {
    return edge + (fill - edge) * fillShare;
  }

  /**
   * Blends a premultiplied source over the pixel at {@code at}: it becomes {@code source + target *
   * (1 - alpha)}, channel by channel.
   */
  private static void blend(
      float[] frame, int at, double red, double green, double blue, double alpha, Blends blends) {
    // Alpha is the last channel, so it is still the old value while the colors are blended.
    if (blends != null) {
      blends.blend(frame, at, alpha);
    }
    frame[at] = (float) (red + frame[at] * (1 - alpha));
    frame[at + 1] = (float) (green + frame[at + 1] * (1 - alpha));
    frame[at + 2] = (float) (blue + frame[at + 2] * (1 - alpha));
    frame[at + 3] = (float) (alpha + frame[at + 3] * (1 - alpha));
  }

  /** The corner on the side of {@code x, y}: 0 top left, 1 top right, 2 bottom right, 3 bottom left. */
  private static int corner(double x, double y) {
    return x > 0 ? y > 0 ? 2 : 1 : y > 0 ? 3 : 0;
  }

  /**
   * Signed distance to a rounded rectangle centered on the origin whose corner on the point's side
   * has the radius {@code rx} across and {@code ry} from top to bottom; negative inside. An elliptic
   * corner's is the first-order distance, as {@link Scene} says.
   */
  private static double distance(
      double x, double y, double halfW, double halfH, double rx, double ry) {
    if (rx == ry) {
      return distance(x, y, halfW, halfH, rx);
    }
    double ex = Math.abs(x) - halfW;
    double ey = Math.abs(y) - halfH;
    double u = ex + rx;
    double v = ey + ry;
    if (rx > 0 && ry > 0 && u > 0 && v > 0) {
      u /= rx;
      v /= ry;
      double k = StrictMath.sqrt(u * u + v * v);
      double gx = u / rx;
      double gy = v / ry;
      return (k - 1) * k / StrictMath.sqrt(gx * gx + gy * gy);
    }
    double outsideX = Math.max(ex, 0);
    double outsideY = Math.max(ey, 0);
    return Math.min(Math.max(ex, ey), 0)
        + StrictMath.sqrt(outsideX * outsideX + outsideY * outsideY);
  }

  /** Signed distance to a rounded rectangle centered on the origin; negative inside. */
  private static double distance(double x, double y, double halfW, double halfH, double radius) {
    double qx = Math.abs(x) - halfW + radius;
    double qy = Math.abs(y) - halfH + radius;
    double outsideX = Math.max(qx, 0);
    double outsideY = Math.max(qy, 0);
    return Math.min(Math.max(qx, qy), 0)
        + StrictMath.sqrt(outsideX * outsideX + outsideY * outsideY)
        - radius;
  }

  /**
   * The first pixel a shape from {@code edge} logical pixels on can touch, one pixel before it for
   * the smoothed edge, from 0 to {@code size}. It is clamped before it becomes an int: an edge far
   * outside, as a scrim's, would overflow in int arithmetic. A bound that is not a number gives 0.
   */
  private static int first(double edge, double scale, int size) {
    return (int) Math.clamp(Math.floor(edge * scale) - 1, 0, size);
  }

  /** The pixel after the last a shape up to {@code edge} can touch, as {@link #first} clamped. */
  private static int end(double edge, double scale, int size) {
    return (int) Math.clamp(Math.ceil(edge * scale) + 1, 0, size);
  }

  /** How much of a pixel the shape covers: a ramp one physical pixel wide across the edge. */
  private static double coverage(double distance, double scale) {
    return Math.clamp(0.5 - distance * scale, 0, 1);
  }

  /** A linear value from 0 to 1 as 8-bit sRGB, from 0 to 255. */
  static int encode(double linear) {
    return (int) Math.round(Colors.srgb(linear) * 255);
  }

  /**
   * The image in 8-bit sRGB with straight alpha. A pixel's bytes depend on its four floats alone,
   * so they are kept by the floats' bits, and a pixel with the same bits as one before it, as most
   * are, is encoded once; so is each value of a channel ({@link Encoder}). A pixel whose slot is
   * taken replaces it.
   */
  static Pixels encode(float[] frame, int width, int height) {
    byte[] rgba = new byte[frame.length];
    int bits = 12;
    // Every slot starts with the bits of a transparent pixel, all 0, whose bytes are all 0.
    int[] keys = new int[4 << bits];
    int[] values = new int[1 << bits];
    Encoder encoder = new Encoder();
    for (int at = 0; at < frame.length; at += 4) {
      int red = Float.floatToRawIntBits(frame[at]);
      int green = Float.floatToRawIntBits(frame[at + 1]);
      int blue = Float.floatToRawIntBits(frame[at + 2]);
      int alpha = Float.floatToRawIntBits(frame[at + 3]);
      int slot = ((red * 31 + green) * 31 + blue) * 31 + alpha;
      slot = (slot * 0x9E3779B9) >>> (32 - bits);
      int key = slot * 4;
      if (keys[key] != red
          || keys[key + 1] != green
          || keys[key + 2] != blue
          || keys[key + 3] != alpha) {
        keys[key] = red;
        keys[key + 1] = green;
        keys[key + 2] = blue;
        keys[key + 3] = alpha;
        values[slot] = encode(frame, at, encoder);
      }
      int value = values[slot];
      rgba[at] = (byte) value;
      rgba[at + 1] = (byte) (value >>> 8);
      rgba[at + 2] = (byte) (value >>> 16);
      rgba[at + 3] = (byte) (value >>> 24);
    }
    return new Pixels(width, height, rgba);
  }

  /** The bytes of the pixel at {@code at}, red in the lowest. */
  private static int encode(float[] frame, int at, Encoder encoder) {
    double alpha = Math.clamp(frame[at + 3], 0, 1);
    if (alpha == 0) {
      return 0;
    }
    int bytes = (int) Math.round(alpha * 255) << 24;
    for (int c = 0; c < 3; c++) {
      bytes |= (encoder.encode(Math.clamp(frame[at + c] / alpha, 0, 1)) & 0xFF) << 8 * c;
    }
    return bytes;
  }

  /**
   * {@link #encode(double)}, remembered by the bits of the value, as a pixel's bytes are: the
   * channels of a gray are one value, and a gradient repeats its values along a row or a column.
   */
  private static final class Encoder {
    private static final int BITS = 12;
    // Every slot starts with the bits of 0.0, which encodes to 0.
    private final long[] keys = new long[1 << BITS];
    private final int[] values = new int[1 << BITS];
    private int misses;

    int encode(double linear) {
      // Avoid building the table for frames the exact cache already handles well.
      if (misses >= keys.length) {
        int value = Intervals.VALUES[(int) (linear * Intervals.COUNT)];
        if (value >= 0) {
          return value;
        }
      }
      long bits = Double.doubleToRawLongBits(linear);
      int slot = (int) ((bits * 0x9E3779B97F4A7C15L) >>> (64 - BITS));
      if (keys[slot] != bits) {
        misses++;
        keys[slot] = bits;
        values[slot] = CpuRenderer.encode(linear);
      }
      return values[slot];
    }

    /**
     * The rounded sRGB byte never decreases, so equal bytes at the ends of an interval hold
     * throughout it. Split only where they differ. A single slot that still spans two bytes
     * gets -1 to leave it to the exact cache. A power of two makes the index exact, with a slot
     * of its own for 1. NaN indexes 0 and encodes to 0.
     */
    private static final class Intervals {
      static final int COUNT = 1 << 14;
      static final short[] VALUES = new short[COUNT + 1];

      static {
        VALUES[COUNT] = (short) CpuRenderer.encode(1);
        fill(0, COUNT, CpuRenderer.encode(0), VALUES[COUNT]);
      }

      private static void fill(int from, int to, int left, int right) {
        if (left == right) {
          Arrays.fill(VALUES, from, to, (short) left);
        } else if (to == from + 1) {
          VALUES[from] = -1;
        } else {
          int mid = (from + to) / 2;
          int value = CpuRenderer.encode((double) mid / COUNT);
          fill(from, mid, left, value);
          fill(mid, to, value, right);
        }
      }
    }
  }
}
