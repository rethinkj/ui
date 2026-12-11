package com.rethinkj.ui.render;

import com.rethinkj.ui.Image;
import com.rethinkj.ui.text.Atlas;

// CpuRenderer as it was before it was made fast, but for its name and encode's visibility, with
// the radii per corner, borders per side and chains of clips added as plain loops too: what
// CpuRendererEquivalenceTest compares the fast one with, byte for byte.
/**
 * Draws a {@link Scene} on the CPU. This is the reference the GPU renderer is checked against, so
 * it is written to be obviously right, not fast, and its output is the same bit for bit on every
 * platform: plain IEEE arithmetic, and {@code StrictMath} wherever {@code Math} is allowed to
 * differ.
 */
final class ReferenceCpuRenderer {

  private ReferenceCpuRenderer() {}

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
    for (int i = 0; i < scene.count(); i++) {
      int kind = scene.getInt(i, Scene.KIND);
      if (kind == Scene.GLYPH) {
        glyph(scene, i, frame, width, height, scale, blends);
      } else if (kind == Scene.COLOR_GLYPH) {
        colorGlyph(scene, i, frame, width, height, scale, blends);
      } else if (kind == Scene.SHADOW) {
        shadow(scene, i, frame, width, height, scale, blends);
      } else if (kind == Scene.IMAGE) {
        image(scene, i, frame, width, height, scale, blends);
      } else if (kind == Scene.LINE) {
        line(scene, i, frame, width, height, scale, blends);
      } else if (kind == Scene.BAND) {
        band(scene, i, frame, width, height, scale, blends);
      } else if (kind == Scene.SQUIGGLE) {
        squiggle(scene, i, frame, width, height, scale, blends);
      } else if (kind == Scene.BLUR) {
        blur(scene, i, frame, width, height, scale);
      } else if (kind != Scene.STOPS
          && kind != Scene.SHADER) { // stops with gradient; shader GPU only
        rect(scene, i, frame, width, height, scale, blends);
      }
    }
    return frame;
  }

  private static void rect(
      Scene scene, int i, float[] frame, int width, int height, double scale, Blends blends) {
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
    double[] borders = {
      Math.max(scene.get(i, Scene.BORDER_WIDTH), 0),
      Math.max(scene.get(i, Scene.BORDER_RIGHT), 0),
      Math.max(scene.get(i, Scene.BORDER_BOTTOM), 0),
      Math.max(scene.get(i, Scene.BORDER_LEFT), 0)
    };
    boolean border = borders[0] > 0 || borders[1] > 0 || borders[2] > 0 || borders[3] > 0;
    // The border lies inside the rectangle, and a side without one moves the fill's edge out by a
    // physical pixel; what remains for the fill may be empty.
    double[] in = new double[4];
    for (int s = 0; s < 4; s++) {
      in[s] = borders[s] > 0 ? borders[s] : -1 / scale;
    }
    double innerHalfW = halfW - (in[3] + in[1]) / 2;
    double innerHalfH = halfH - (in[0] + in[2]) / 2;
    double innerX = centerX + (in[3] - in[1]) / 2;
    double innerY = centerY + (in[0] - in[2]) / 2;
    // An arc: its bisector and half its angle, as sines and cosines.
    double gap = scene.get(i, Scene.ARC_GAP);
    if (gap >= 1) {
      return;
    }
    double sweep = 1 - gap;
    double[] bisector = CpuRenderer.turn(scene.get(i, Scene.ARC_START) + sweep / 2);
    double[] half = CpuRenderer.turn(sweep / 2);

    // One extra pixel on each side: the smoothed edge reaches half a pixel beyond the shape.
    int left = first(centerX - halfW, scale, width);
    int top = first(centerY - halfH, scale, height);
    int right = end(centerX + halfW, scale, width);
    int bottom = end(centerY + halfH, scale, height);

    // The clip's coverage multiplies the instance's. Entry 0 covers everything, so it is skipped.
    int clip = scene.clipOf(i);
    double clipHalfW = scene.clipGet(clip, Scene.WIDTH) / 2;
    double clipHalfH = scene.clipGet(clip, Scene.HEIGHT) / 2;
    double clipX = scene.clipGet(clip, Scene.X) + clipHalfW;
    double clipY = scene.clipGet(clip, Scene.Y) + clipHalfH;
    if (clip != 0) {
      left = Math.max(left, first(clipX - clipHalfW, scale, width));
      top = Math.max(top, first(clipY - clipHalfH, scale, height));
      right = Math.min(right, end(clipX + clipHalfW, scale, width));
      bottom = Math.min(bottom, end(clipY + clipHalfH, scale, height));
    }

    for (int py = top; py < bottom; py++) {
      for (int px = left; px < right; px++) {
        // Distances are measured from the pixel's center, in logical pixels.
        double x = (px + 0.5) / scale - centerX;
        double y = (py + 0.5) / scale - centerY;
        double radius = radii[corner(x, y)];
        double coverage = coverage(distance(x, y, halfW, halfH, radius, radius), scale);
        if (clip != 0) {
          coverage *= clipCoverage(scene, clip, (px + 0.5) / scale, (py + 0.5) / scale, scale);
        }
        if (gap > 0) {
          double across = Math.abs(x * bisector[1] + y * bisector[0]);
          double along = x * bisector[0] - y * bisector[1];
          double length = StrictMath.sqrt(x * x + y * y);
          coverage *= CpuRenderer.apex(
              sweep <= 0.5
                  ? CpuRenderer.narrow(across, along, length, half[0], half[1], scale)
                  : 1 - CpuRenderer.narrow(across, -along, length, half[0], -half[1], scale),
              sweep,
              length,
              scale);
        }
        if (coverage <= 0) {
          continue;
        }
        double fillShare = 1;
        if (border) {
          fillShare = 0;
          if (innerHalfW > 0 && innerHalfH > 0) {
            double ix = (px + 0.5) / scale - innerX;
            double iy = (py + 0.5) / scale - innerY;
            int c = corner(ix, iy);
            double across =
                Math.min(Math.max(radii[c] - borders[c == 0 || c == 3 ? 3 : 1], 0), innerHalfW);
            double down = Math.min(Math.max(radii[c] - borders[c < 2 ? 0 : 2], 0), innerHalfH);
            fillShare = coverage(distance(ix, iy, innerHalfW, innerHalfH, across, down), scale);
          }
        }
        int at = (py * width + px) * 4;
        // Alpha is the last channel, so it is still the old value while the colors are blended.
        double pointX = (px + 0.5) / scale;
        double pointY = (py + 0.5) / scale;
        double alpha = mix(scene, i, 3, fillShare, pointX, pointY, scale) * coverage;
        if (blends != null) {
          blends.blend(frame, at, alpha);
        }
        for (int c = 0; c < 4; c++) {
          double source = mix(scene, i, c, fillShare, pointX, pointY, scale) * coverage;
          frame[at + c] = (float) (source + frame[at + c] * (1 - alpha));
        }
      }
    }
  }

  /** Draws a glyph's bitmap one texel to one physical pixel, with its coverage corrected. */
  private static void glyph(
      Scene scene, int i, float[] frame, int width, int height, double scale, Blends blends) {
    int atlas = scene.getInt(i, Scene.ATLAS);
    int size = scene.getInt(i, Scene.ATLAS_SIZE);
    Atlas.Page page = scene.pages().get(scene.getInt(i, Scene.PAGE));
    int left = Math.clamp(Math.round(scene.get(i, Scene.X) * scale), -0x10000, width);
    int top = Math.clamp(Math.round(scene.get(i, Scene.Y) * scale), -0x10000, height);
    double share = scene.get(i, Scene.LIGHT_SHARE);
    double darkGamma = scene.get(i, Scene.DARK_GAMMA);
    double lightGamma = scene.get(i, Scene.LIGHT_GAMMA);
    int clip = scene.getInt(i, Scene.CLIP);
    for (int ty = 0; ty < size >>> 16; ty++) {
      int py = top + ty;
      for (int tx = 0; tx < (size & 0xFFFF); tx++) {
        int px = left + tx;
        if (px < 0 || py < 0 || px >= width || py >= height) {
          continue;
        }
        double a = page.coverage((atlas & 0xFFFF) + tx, (atlas >>> 16) + ty) / 255.0;
        if (a == 0) {
          continue;
        }
        double dark = 1 - StrictMath.pow(1 - a, darkGamma);
        double light = StrictMath.pow(a, lightGamma);
        double coverage = dark + (light - dark) * share;
        if (clip != 0) {
          coverage *= clipCoverage(scene, clip, (px + 0.5) / scale, (py + 0.5) / scale, scale);
        }
        if (coverage <= 0) {
          continue;
        }
        int at = (py * width + px) * 4;
        double alpha = scene.get(i, Scene.COLOR + 12) * coverage;
        if (blends != null) {
          blends.blend(frame, at, alpha);
        }
        for (int c = 0; c < 4; c++) {
          double source = scene.get(i, Scene.COLOR + c * 4) * coverage;
          frame[at + c] = (float) (source + frame[at + c] * (1 - alpha));
        }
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
    int clip = scene.getInt(i, Scene.CLIP);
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
        if (clip != 0) {
          coverage = clipCoverage(scene, clip, (px + 0.5) / scale, (py + 0.5) / scale, scale);
          if (coverage <= 0) {
            continue;
          }
        }
        double[] sample = {
          Scene.linear(texel >> 16 & 0xFF),
          Scene.linear(texel >> 8 & 0xFF),
          Scene.linear(texel & 0xFF),
          a / 255.0
        };
        int at = (py * width + px) * 4;
        double alpha = scene.get(i, Scene.COLOR + 12) * sample[3] * coverage;
        if (blends != null) {
          blends.blend(frame, at, alpha);
        }
        for (int c = 0; c < 4; c++) {
          double source = scene.get(i, Scene.COLOR + c * 4) * sample[c] * coverage;
          frame[at + c] = (float) (source + frame[at + c] * (1 - alpha));
        }
      }
    }
  }

  /** Draws an image: its texels sampled, with the coverage of its square rectangle and its clip. */
  private static void image(
      Scene scene, int i, float[] frame, int width, int height, double scale, Blends blends) {
    double w = scene.get(i, Scene.WIDTH);
    double h = scene.get(i, Scene.HEIGHT);
    if (!(w > 0 && h > 0)) {
      return;
    }
    double halfW = w / 2;
    double halfH = h / 2;
    double centerX = scene.get(i, Scene.X) + halfW;
    double centerY = scene.get(i, Scene.Y) + halfH;
    int left = first(centerX - halfW, scale, width);
    int top = first(centerY - halfH, scale, height);
    int right = end(centerX + halfW, scale, width);
    int bottom = end(centerY + halfH, scale, height);
    int clip = scene.clipOf(i);
    if (clip != 0) {
      double clipHalfW = scene.clipGet(clip, Scene.WIDTH) / 2;
      double clipHalfH = scene.clipGet(clip, Scene.HEIGHT) / 2;
      double clipX = scene.clipGet(clip, Scene.X) + clipHalfW;
      double clipY = scene.clipGet(clip, Scene.Y) + clipHalfH;
      left = Math.max(left, first(clipX - clipHalfW, scale, width));
      top = Math.max(top, first(clipY - clipHalfH, scale, height));
      right = Math.min(right, end(clipX + clipHalfW, scale, width));
      bottom = Math.min(bottom, end(clipY + clipHalfH, scale, height));
    }
    boolean mask = scene.getInt(i, Scene.IMAGE_MASK) == 1;
    double[] sample = new double[4];
    for (int py = top; py < bottom; py++) {
      for (int px = left; px < right; px++) {
        double x = (px + 0.5) / scale - centerX;
        double y = (py + 0.5) / scale - centerY;
        double coverage = coverage(distance(x, y, halfW, halfH, 0, 0), scale);
        if (clip != 0) {
          coverage *= clipCoverage(scene, clip, (px + 0.5) / scale, (py + 0.5) / scale, scale);
        }
        if (coverage <= 0) {
          continue;
        }
        sample(scene, i, px, py, scale, sample);
        if (mask) {
          double a = sample[3];
          sample[0] = a;
          sample[1] = a;
          sample[2] = a;
        }
        int at = (py * width + px) * 4;
        double alpha = scene.get(i, Scene.FILL + 12) * sample[3] * coverage;
        if (blends != null) {
          blends.blend(frame, at, alpha);
        }
        for (int c = 0; c < 4; c++) {
          double source = scene.get(i, Scene.FILL + c * 4) * sample[c] * coverage;
          frame[at + c] = (float) (source + frame[at + c] * (1 - alpha));
        }
      }
    }
  }

  /**
   * The image's sample at the pixel whose top left corner is {@code px, py}: one texel to one
   * pixel, or trilinear from its levels, as {@link Scene} says.
   */
  private static void sample(Scene scene, int i, int px, int py, double scale, double[] out) {
    Image image = scene.images().get(scene.getInt(i, Scene.IMAGE_INDEX));
    int size = scene.getInt(i, Scene.IMAGE_SIZE);
    int width0 = size & 0xFFFF;
    int height0 = size >>> 16;
    int levels = Math.clamp(scene.getInt(i, Scene.LEVELS), 1, image.levels());
    double originX = scene.get(i, Scene.X) * scale;
    double originY = scene.get(i, Scene.Y) * scale;
    double extentW = scene.get(i, Scene.WIDTH) * scale;
    double extentH = scene.get(i, Scene.HEIGHT) * scale;
    if (Math.abs(extentW - width0) < 1e-3
        && Math.abs(extentH - height0) < 1e-3
        && Math.abs(originX - Math.floor(originX + 0.5)) < 1e-3
        && Math.abs(originY - Math.floor(originY + 0.5)) < 1e-3) {
      int w = image.levelWidth(0);
      int x = Math.clamp(px - (long) Math.floor(originX + 0.5), 0, w - 1);
      int y = Math.clamp(py - (long) Math.floor(originY + 0.5), 0, image.levelHeight(0) - 1);
      for (int c = 0; c < 4; c++) {
        out[c] = value(image.level(0)[(y * w + x) * 4 + c], c);
      }
      return;
    }
    double ratioX = width0 / extentW;
    double ratioY = height0 / extentH;
    double u = (px + 0.5 - originX) * ratioX;
    double v = (py + 0.5 - originY) * ratioY;
    double lod = StrictMath.log(Math.max(ratioX, ratioY)) / StrictMath.log(2);
    if (!(lod > 0)) {
      bilinear(image, 0, width0, height0, u, v, out);
    } else if (Math.floor(lod) >= levels - 1) {
      bilinear(image, levels - 1, width0, height0, u, v, out);
    } else {
      int k = (int) Math.floor(lod);
      double[] finer = new double[4];
      bilinear(image, k, width0, height0, u, v, finer);
      bilinear(image, k + 1, width0, height0, u, v, out);
      for (int c = 0; c < 4; c++) {
        out[c] = finer[c] + (out[c] - finer[c]) * (lod - Math.floor(lod));
      }
    }
  }

  /** Level {@code k} at the point {@code u, v} of level 0, from its four texels around it. */
  private static void bilinear(
      Image image, int k, int width0, int height0, double u, double v, double[] out) {
    int w = image.levelWidth(k);
    int h = image.levelHeight(k);
    double fx = u * w / width0 - 0.5;
    double fy = v * h / height0 - 0.5;
    int left = Math.clamp((long) Math.floor(fx), 0, w - 1);
    int right = Math.clamp((long) Math.floor(fx) + 1, 0, w - 1);
    int upper = Math.clamp((long) Math.floor(fy), 0, h - 1);
    int lower = Math.clamp((long) Math.floor(fy) + 1, 0, h - 1);
    byte[] texels = image.level(k);
    for (int c = 0; c < 4; c++) {
      double a = value(texels[(upper * w + left) * 4 + c], c);
      double b = value(texels[(upper * w + right) * 4 + c], c);
      double d = value(texels[(lower * w + left) * 4 + c], c);
      double e = value(texels[(lower * w + right) * 4 + c], c);
      double over = a + (b - a) * (fx - Math.floor(fx));
      double under = d + (e - d) * (fx - Math.floor(fx));
      out[c] = over + (under - over) * (fy - Math.floor(fy));
    }
  }

  /** A texel's channel in linear light: color decoded from sRGB, alpha divided by 255. */
  private static double value(byte texel, int channel) {
    return channel == 3 ? (texel & 0xFF) / 255.0 : Scene.linear(texel & 0xFF);
  }

  /** Draws a shadow: its shape blurred, over the shape grown by three deviations. */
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
    int clip = scene.clipOf(i);
    for (int py = 0; py < height; py++) {
      for (int px = 0; px < width; px++) {
        double x = (px + 0.5) / scale;
        double y = (py + 0.5) / scale;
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
        double coverage = coverage(d - half, scale) - coverage(d + half, scale);
        if (clip != 0) {
          coverage *= clipCoverage(scene, clip, x, y, scale);
        }
        if (coverage <= 0) {
          continue;
        }
        int at = (py * width + px) * 4;
        double alpha = scene.get(i, Scene.COLOR + 12) * coverage;
        if (blends != null) {
          blends.blend(frame, at, alpha);
        }
        for (int c = 0; c < 4; c++) {
          double source = scene.get(i, Scene.COLOR + c * 4) * coverage;
          frame[at + c] = (float) (source + frame[at + c] * (1 - alpha));
        }
      }
    }
  }

  /** Draws a band between two lines: plain loop over every pixel of its columns. */
  private static void band(
      Scene scene, int i, float[] frame, int width, int height, double scale, Blends blends) {
    float x1 = scene.get(i, Scene.X);
    float x2 = scene.get(i, Scene.X2);
    double top1 = scene.get(i, Scene.Y);
    double top2 = scene.get(i, Scene.Y2);
    double bottom1 = scene.get(i, Scene.BOTTOM1);
    double bottom2 = scene.get(i, Scene.BOTTOM2);
    float left = x1 * (float) scale;
    float right = x2 * (float) scale;
    int clip = scene.clipOf(i);
    for (int py = 0; py < height; py++) {
      for (int px = 0; px < width; px++) {
        if (!(px + 0.5f >= left && px + 0.5f < right)) {
          continue;
        }
        double x = (px + 0.5) / scale;
        double y = (py + 0.5) / scale;
        // From the nearer end, so a far end costs no precision near the other.
        boolean near = x - x1 <= x2 - x;
        double t = Math.clamp((near ? x - x1 : x2 - x) / (x2 - (double) x1), 0, 1);
        double a = near ? top1 + (top2 - top1) * t : top2 + (top1 - top2) * t;
        double b = near ? bottom1 + (bottom2 - bottom1) * t : bottom2 + (bottom1 - bottom2) * t;
        double coverage = coverage(y - Math.max(a, b), scale) - coverage(y - Math.min(a, b), scale);
        if (scene.get(i, Scene.BAND_FADE) != 0 && a != b) {
          coverage *= Math.clamp((b - y) / (b - a), 0, 1);
        }
        if (clip != 0) {
          coverage *= clipCoverage(scene, clip, x, y, scale);
        }
        if (Double.isNaN(coverage) || coverage <= 0) {
          continue;
        }
        int at = (py * width + px) * 4;
        double alpha = scene.get(i, Scene.COLOR + 12) * coverage;
        if (blends != null) {
          blends.blend(frame, at, alpha);
        }
        for (int c = 0; c < 4; c++) {
          double source = scene.get(i, Scene.COLOR + c * 4) * coverage;
          frame[at + c] = (float) (source + frame[at + c] * (1 - alpha));
        }
      }
    }
  }

  /** Draws a squiggly underline: plain loop over every pixel. */
  private static void squiggle(
      Scene scene, int i, float[] frame, int width, int height, double scale, Blends blends) {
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
    int clip = scene.clipOf(i);
    for (int py = 0; py < height; py++) {
      for (int px = 0; px < width; px++) {
        double x = (px + 0.5) / scale;
        double y = (py + 0.5) / scale;
        double endCover = coverage(Math.abs(x - (x0 + halfW)) - halfW, scale);
        double[] sc = CpuRenderer.turn((x - x0) / wavelength + phase);
        double waveY = mid + amplitude * sc[0];
        double slope = (2 * Math.PI) * amplitude / wavelength * sc[1];
        double d = Math.max(
            Math.abs(y - waveY) / StrictMath.sqrt(1 + slope * slope),
            Math.abs(y - mid) - amplitude);
        double coverage = (coverage(d - half, scale) - coverage(d + half, scale)) * endCover;
        if (clip != 0) {
          coverage *= clipCoverage(scene, clip, x, y, scale);
        }
        if (!(coverage > 0)) {
          continue;
        }
        int at = (py * width + px) * 4;
        double alpha = scene.get(i, Scene.COLOR + 12) * coverage;
        if (blends != null) {
          blends.blend(frame, at, alpha);
        }
        for (int c = 0; c < 4; c++) {
          double source = scene.get(i, Scene.COLOR + c * 4) * coverage;
          frame[at + c] = (float) (source + frame[at + c] * (1 - alpha));
        }
      }
    }
  }

  /** Draws a backdrop blur: separable Gaussian over physical pixels, plain loop. */
  private static void blur(Scene scene, int i, float[] frame, int width, int height, double scale) {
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
    int left = first(centerX - halfW, scale, width);
    int top = first(centerY - halfH, scale, height);
    int right = end(centerX + halfW, scale, width);
    int bottom = end(centerY + halfH, scale, height);
    int clip = scene.clipOf(i);
    if (clip != 0) {
      double clipHalfW = scene.clipGet(clip, Scene.WIDTH) / 2;
      double clipHalfH = scene.clipGet(clip, Scene.HEIGHT) / 2;
      double clipX = scene.clipGet(clip, Scene.X) + clipHalfW;
      double clipY = scene.clipGet(clip, Scene.Y) + clipHalfH;
      left = Math.max(left, first(clipX - clipHalfW, scale, width));
      top = Math.max(top, first(clipY - clipHalfH, scale, height));
      right = Math.min(right, end(clipX + clipHalfW, scale, width));
      bottom = Math.min(bottom, end(clipY + clipHalfH, scale, height));
    }
    if (left >= right || top >= bottom) {
      return;
    }
    int n = (int) Math.ceil(3 * s);
    double denom = 2 * s * s;
    double[] weights = new double[n + 1];
    weights[0] = 1;
    double weightSum = 1;
    for (int k = 1; k <= n; k++) {
      double wk = StrictMath.exp(-(double) (k * k) / denom);
      weights[k] = wk;
      weightSum += 2 * wk;
    }
    int hTop = Math.max(top - n, 0);
    int hBottom = Math.min(bottom + n, height);
    int boxW = right - left;
    double[] horiz = new double[boxW * (hBottom - hTop) * 4];
    for (int py = hTop; py < hBottom; py++) {
      for (int px = left; px < right; px++) {
        int base = (py * width + px) * 4;
        int out = ((py - hTop) * boxW + (px - left)) * 4;
        for (int c = 0; c < 4; c++) {
          double sum = frame[base + c];
          for (int k = 1; k <= n; k++) {
            int lx = Math.max(0, Math.min(px - k, width - 1));
            int rx = Math.max(0, Math.min(px + k, width - 1));
            sum += ((double) frame[(py * width + lx) * 4 + c] + frame[(py * width + rx) * 4 + c])
                * weights[k];
          }
          horiz[out + c] = sum / weightSum;
        }
      }
    }
    for (int py = top; py < bottom; py++) {
      for (int px = left; px < right; px++) {
        double x = (px + 0.5) / scale - centerX;
        double y = (py + 0.5) / scale - centerY;
        double radius = radii[corner(x, y)];
        double coverage = coverage(distance(x, y, halfW, halfH, radius, radius), scale);
        if (clip != 0) {
          coverage *= clipCoverage(scene, clip, (px + 0.5) / scale, (py + 0.5) / scale, scale);
        }
        double t = coverage * opacity;
        if (!(t > 0)) {
          continue;
        }
        int col = px - left;
        int center = ((py - hTop) * boxW + col) * 4;
        int at = (py * width + px) * 4;
        for (int c = 0; c < 4; c++) {
          double sum = horiz[center + c];
          for (int k = 1; k <= n; k++) {
            int uy = Math.max(0, Math.min(py - k, height - 1)) - hTop;
            int dy = Math.max(0, Math.min(py + k, height - 1)) - hTop;
            sum +=
                (horiz[(uy * boxW + col) * 4 + c] + horiz[(dy * boxW + col) * 4 + c]) * weights[k];
          }
          frame[at + c] = (float) (frame[at + c] + (sum / weightSum - frame[at + c]) * t);
        }
      }
    }
  }

  private static void shadow(
      Scene scene, int i, float[] frame, int width, int height, double scale, Blends blends) {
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
    int clip = scene.clipOf(i);
    if (clip != 0) {
      double clipX = scene.clipGet(clip, Scene.X);
      double clipY = scene.clipGet(clip, Scene.Y);
      left = Math.max(left, first(clipX, scale, width));
      top = Math.max(top, first(clipY, scale, height));
      right = Math.min(right, end(clipX + scene.clipGet(clip, Scene.WIDTH), scale, width));
      bottom = Math.min(bottom, end(clipY + scene.clipGet(clip, Scene.HEIGHT), scale, height));
    }
    double cutW = scene.get(i, Scene.SHADOW_CUT_WIDTH);
    double cutH = scene.get(i, Scene.SHADOW_CUT_HEIGHT);
    boolean hasCut = cutW > 0 && cutH > 0;
    double cutHalfW = cutW / 2;
    double cutHalfH = cutH / 2;
    double cutCenterX = scene.get(i, Scene.SHADOW_CUT_X) + cutHalfW;
    double cutCenterY = scene.get(i, Scene.SHADOW_CUT_Y) + cutHalfH;
    double[] cutRadii = null;
    if (hasCut) {
      double most = Math.min(cutHalfW, cutHalfH);
      cutRadii = new double[4];
      for (int c = 0; c < 4; c++) {
        cutRadii[c] = Math.clamp(scene.get(i, Scene.SHADOW_CUT_RADII + 4 * c), 0, most);
      }
    }
    for (int py = top; py < bottom; py++) {
      for (int px = left; px < right; px++) {
        double x = (px + 0.5) / scale - centerX;
        double y = (py + 0.5) / scale - centerY;
        double coverage = shadow(x, y, halfW, halfH, radii, sigma);
        if (hasCut) {
          double dx = (px + 0.5) / scale - cutCenterX;
          double dy = (py + 0.5) / scale - cutCenterY;
          coverage *=
              1 - coverage(distance(dx, dy, cutHalfW, cutHalfH, cutRadii[corner(dx, dy)]), scale);
        }
        if (clip != 0) {
          coverage *= clipCoverage(scene, clip, (px + 0.5) / scale, (py + 0.5) / scale, scale);
        }
        if (coverage <= 0) {
          continue;
        }
        int at = (py * width + px) * 4;
        double alpha = scene.get(i, Scene.FILL + 12) * coverage;
        if (blends != null) {
          blends.blend(frame, at, alpha);
        }
        for (int c = 0; c < 4; c++) {
          double source = scene.get(i, Scene.FILL + c * 4) * coverage;
          frame[at + c] = (float) (source + frame[at + c] * (1 - alpha));
        }
      }
    }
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
    double wide = across(x, halfW, sigma);
    double narrow = across(x, straightW, sigma);
    double tall = across(y, halfH, sigma);
    double flat = across(y, straightH, sigma);
    double coverage = wide * flat + narrow * tall - narrow * flat;
    if (radius > 0) {
      coverage += quarter(x - straightW, y - straightH, radius, sigma)
          + quarter(-x - straightW, y - straightH, radius, sigma)
          + quarter(x - straightW, -y - straightH, radius, sigma)
          + quarter(-x - straightW, -y - straightH, radius, sigma);
    }
    return Math.min(coverage, 1);
  }

  /**
   * With a radius per corner: the box, less each rounded corner's square, plus its quarter disk;
   * as the crossed boxes where all four are equal.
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
        coverage += quarter(sideX - (halfW - r), sideY - straightH, r, sigma)
            - (below(halfW - sideX, sigma) - below(halfW - r - sideX, sigma))
                * (below(halfH - sideY, sigma) - below(straightH - sideY, sigma));
      }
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
   */
  private static double quarter(double u, double v, double r, double sigma) {
    double reach = 3 * sigma;
    double low = Math.max(v - reach, 0);
    double high = Math.min(v + reach, r);
    if (!(high > low) || u < -reach || u > r + reach) {
      return 0;
    }
    double step = (high - low) / SLICES;
    double inside = below(-u, sigma);
    double before = below(low - v, sigma);
    double sum = 0;
    for (int i = 1; i <= SLICES; i++) {
      double top = low + step * i;
      double after = below(top - v, sigma);
      double middle = top - step / 2;
      double extent = StrictMath.sqrt(Math.max(r * r - middle * middle, 0));
      sum += (below(extent - u, sigma) - inside) * (after - before);
      before = after;
    }
    return sum;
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
   * How much of the pixel centered at {@code x, y}, in logical pixels, the clip lets through: the
   * least that it and each of its parents does by itself, as long as a parent comes before its
   * entry.
   */
  private static double clipCoverage(Scene scene, int clip, double x, double y, double scale) {
    double coverage = ownClipCoverage(scene, clip, x, y, scale);
    for (int c = clip, parent = scene.clipParent(c);
        parent > 0 && parent < c;
        c = parent, parent = scene.clipParent(c)) {
      coverage = Math.min(coverage, ownClipCoverage(scene, parent, x, y, scale));
    }
    return coverage;
  }

  /** How much of the pixel the clip's own rounded rectangle lets through. */
  private static double ownClipCoverage(Scene scene, int clip, double x, double y, double scale) {
    double halfW = scene.clipGet(clip, Scene.WIDTH) / 2;
    double halfH = scene.clipGet(clip, Scene.HEIGHT) / 2;
    double dx = x - (scene.clipGet(clip, Scene.X) + halfW);
    double dy = y - (scene.clipGet(clip, Scene.Y) + halfH);
    int c = corner(dx, dy);
    double rx = Math.clamp(scene.clipGet(clip, Scene.RADIUS + 4 * c), 0, halfW);
    double ry = Math.clamp(scene.clipGet(clip, Scene.CLIP_RADII_Y + 4 * c), 0, halfH);
    return coverage(distance(dx, dy, halfW, halfH, rx, ry), scale);
  }

  /** The radii of the corners, top left, top right, bottom right, bottom left, clamped. */
  private static double[] radii(Scene scene, int i, double halfW, double halfH) {
    double most = Math.min(halfW, halfH);
    return new double[] {
      Math.clamp(scene.get(i, Scene.RADIUS), 0, most),
      Math.clamp(scene.get(i, Scene.RADIUS_TOP_RIGHT), 0, most),
      Math.clamp(scene.get(i, Scene.RADIUS_BOTTOM_RIGHT), 0, most),
      Math.clamp(scene.get(i, Scene.RADIUS_BOTTOM_LEFT), 0, most)
    };
  }

  /** The corner on the side of {@code x, y}: 0 top left, 1 top right, 2 bottom right, 3 bottom left. */
  private static int corner(double x, double y) {
    return x > 0 ? y > 0 ? 2 : 1 : y > 0 ? 3 : 0;
  }

  /**
   * Signed distance to a rounded rectangle centered on the origin whose corner on the point's side
   * has the radius {@code rx} across and {@code ry} from top to bottom; negative inside.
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

  /** One channel of the instance's color: the border color, or the fill where the fill shows. */
  private static double mix(
      Scene scene, int i, int channel, double fillShare, double x, double y, double scale) {
    double fill = scene.get(i, Scene.FILL + channel * 4);
    double edge = scene.get(i, Scene.BORDER + channel * 4);
    if (scene.getInt(i, Scene.KIND) == Scene.GRADIENT) {
      fill = gradient(scene, i + 1, channel, x, y, fill, scale);
    }
    return edge + (fill - edge) * fillShare;
  }

  /** One channel of the gradient of stops {@code i} at {@code (x, y)}, over a fill. */
  private static double gradient(
      Scene scene, int i, int channel, double x, double y, double fill, double scale) {
    double x1 = scene.get(i, Scene.X);
    double y1 = scene.get(i, Scene.Y);
    double x2 = scene.get(i, Scene.WIDTH);
    double y2 = scene.get(i, Scene.HEIGHT);
    int shape = scene.getInt(i, Scene.GRADIENT_SHAPE);
    double s;
    if (shape == Scene.STRIPES) {
      double width = scene.get(i, Scene.STRIPE_WIDTH);
      double period = scene.get(i, Scene.STRIPE_PERIOD);
      double u = (x - x1) * x2 + (y - y1) * y2;
      double h = 0.5 / scale;
      double cover =
          (stripeLength(u + h, width, period) - stripeLength(u - h, width, period)) / (2 * h);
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
    double fromA = scene.get(i, Scene.FILL + 12);
    double rest = 1 - (fromA + (scene.get(i, Scene.BORDER + 12) - fromA) * s);
    double from = scene.get(i, Scene.FILL + channel * 4);
    return (from + (scene.get(i, Scene.BORDER + channel * 4) - from) * s)
            * scene.get(i, Scene.GRADIENT_OPACITY)
        + fill * rest;
  }

  /** How much of the line across stripes {@code w} wide every {@code p} lies in them up to v. */
  private static double stripeLength(double v, double w, double p) {
    double k = Math.floor(v / p);
    return k * w + Math.clamp(v - k * p, 0, w);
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
   * The first pixel a shape from {@code edge} on can touch, less one for the smoothed edge,
   * clamped to 0 to {@code size} before it becomes an int.
   */
  private static int first(double edge, double scale, int size) {
    return (int) Math.clamp(Math.floor(edge * scale) - 1, 0, size);
  }

  /** The pixel after the last a shape up to {@code edge} can touch, clamped as {@link #first}. */
  private static int end(double edge, double scale, int size) {
    return (int) Math.clamp(Math.ceil(edge * scale) + 1, 0, size);
  }

  /** How much of a pixel the shape covers: a ramp one physical pixel wide across the edge. */
  private static double coverage(double distance, double scale) {
    return Math.clamp(0.5 - distance * scale, 0, 1);
  }

  /** A linear value from 0 to 1 as 8-bit sRGB, from 0 to 255. */
  static int encode(double linear) {
    double srgb =
        linear <= 0.0031308 ? linear * 12.92 : 1.055 * StrictMath.pow(linear, 1 / 2.4) - 0.055;
    return (int) Math.round(srgb * 255);
  }

  static Pixels encode(float[] frame, int width, int height) {
    byte[] rgba = new byte[frame.length];
    for (int at = 0; at < frame.length; at += 4) {
      double alpha = Math.clamp(frame[at + 3], 0, 1);
      if (alpha == 0) {
        continue;
      }
      for (int c = 0; c < 3; c++) {
        rgba[at + c] = (byte) encode(Math.clamp(frame[at + c] / alpha, 0, 1));
      }
      rgba[at + 3] = (byte) Math.round(alpha * 255);
    }
    return new Pixels(width, height, rgba);
  }
}
