package com.rethinkj.ui.render;

import static org.junit.jupiter.api.Assertions.fail;

import com.rethinkj.ui.Colors;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * Compare what the GPU stores, premultiplied sRGB and alpha. Start with the CPU's linear frame,
 * since encoding, unpremultiplying and then premultiplying again loses precision at low alpha.
 * Only a failed comparison builds the diagnostic images.
 */
final class GpuComparison {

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
  private static int tolerance(int layers) {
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
  private static final double ALPHA_STEP = 1 / 255.0;

  private static final Path FAILED = Path.of("target/gpu-vs-cpu");

  private final RenderCase sample;
  private final double[] slack;
  private final float[] frame;
  private final byte[] stored;
  private final int[] layers;
  private final int stride;

  private GpuComparison(GpuRenderer gpu, RenderCase sample) {
    this.sample = sample;
    int width = sample.width();
    int height = sample.height();
    stride = GpuRenderer.bytesPerRow(width);
    slack = new double[width * height * 4];
    frame = CpuRenderer.renderLinear(sample.scene(), width, height, sample.scale(), this::blend);
    stored = gpu.renderStored(sample.scene(), width, height, sample.scale());
    layers = layers(sample);
  }

  /** In linear light, track how far the alpha rounding of successive blends can move a channel. */
  private void blend(float[] image, int at, double alpha) {
    for (int channel = 0; channel < 4; channel++) {
      int index = at + channel;
      slack[index] = slack[index] * (1 - alpha + ALPHA_STEP) + Math.abs(image[index]) * ALPHA_STEP;
    }
  }

  static void assertMatches(GpuRenderer gpu, RenderCase sample) {
    GpuComparison comparison = new GpuComparison(gpu, sample);
    int pixel = 0;
    for (int y = 0; y < sample.height(); y++) {
      int row = y * comparison.stride;
      for (int x = 0; x < sample.width(); x++) {
        int offset = row + x * 4;
        if (comparison.shade(pixel, offset) < 0) {
          String first = comparison.describe(pixel, offset);
          int beyond = comparison.writeImages();
          fail(sample.name() + " on " + gpu.adapter() + " at scale " + sample.scale()
              + " differs at " + x + "," + y + " (layer count " + comparison.layers[pixel]
              + "). " + first + ". Total pixels outside tolerance " + beyond + ". See "
              + FAILED.toAbsolutePath());
        }
        pixel++;
      }
    }
  }

  /** Black for equal, gray for rounding, negative for any channel beyond its own tolerance. */
  private int shade(int pixel, int offset) {
    int base = tolerance(layers[pixel]);
    int limit = base;
    int worst = 0;
    for (int channel = 0; channel < 4; channel++) {
      int index = pixel * 4 + channel;
      double value = Math.clamp(frame[index], 0, 1);
      int difference = Math.abs((stored[offset + channel] & 0xFF) - encode(value, channel));
      if (difference == 0) continue;
      int allowed = base + steps(value, slack[index], channel == 3);
      if (difference > allowed) return -1;
      limit = Math.max(limit, allowed);
      worst = Math.max(worst, difference);
    }
    return worst == 0 ? 0 : 0x50 + 0x50 * worst / limit;
  }

  private static int encode(double value, int channel) {
    return channel == 3 ? (int) Math.round(value * 255) : CpuRenderer.encode(value);
  }

  private String describe(int pixel, int offset) {
    byte[] expected = new byte[4];
    int[] limits = new int[4];
    for (int channel = 0; channel < 4; channel++) {
      int index = pixel * 4 + channel;
      double value = Math.clamp(frame[index], 0, 1);
      expected[channel] = (byte) encode(value, channel);
      limits[channel] = tolerance(layers[pixel]) + steps(value, slack[index], channel == 3);
    }
    HexFormat hex = HexFormat.of().withUpperCase();
    return "Premultiplied RGBA, CPU " + hex.formatHex(expected) + ", GPU "
        + hex.formatHex(stored, offset, offset + 4) + ", allowed differences "
        + Arrays.toString(limits);
  }

  private int writeImages() {
    int width = sample.width();
    int height = sample.height();
    byte[] diff = new byte[width * height * 4];
    int beyond = 0;
    for (int pixel = 0; pixel < layers.length; pixel++) {
      int offset = pixel / width * stride + pixel % width * 4;
      int shade = shade(pixel, offset);
      int at = pixel * 4;
      if (shade < 0) {
        diff[at] = (byte) 0xFF;
        beyond++;
      } else {
        diff[at] = (byte) shade;
        diff[at + 1] = (byte) shade;
        diff[at + 2] = (byte) shade;
      }
      diff[at + 3] = (byte) 0xFF;
    }
    try {
      Files.createDirectories(FAILED);
      write("cpu", CpuRenderer.render(sample.scene(), width, height, sample.scale()));
      write("gpu", GpuRenderer.straight(stored, width, height));
      write("diff", new Pixels(width, height, diff));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return beyond;
  }

  private void write(String kind, Pixels pixels) throws IOException {
    Files.write(FAILED.resolve(sample.name() + "." + kind + ".png"), Png.encode(pixels));
  }

  /**
   * The steps of 8 bits that a channel's value, in light, moves when it moves by {@code slack}
   * either way: in sRGB for a color, linearly for alpha. Rounded to the nearest step, so that the
   * slack a blend over a dark pixel adds, a fraction of a step, adds nothing; the {@link
   * #ALPHA_STEP} of a whole step, nearly twice what was measured, leaves room for that.
   */
  private static int steps(double value, double slack, boolean alpha) {
    if (alpha) {
      return (int) Math.round(slack * 255);
    }
    double up = Colors.srgb(Math.min(value + slack, 1)) - Colors.srgb(value);
    double down = Colors.srgb(value) - Colors.srgb(Math.max(value - slack, 0));
    return (int) Math.round(Math.max(up, down) * 255);
  }

  /**
   * How many instances draw into each pixel, at most: those whose pixels, bounded as the CPU
   * renderer bounds them, include it. A rectangle reaches a pixel beyond its edges, a line a pixel
   * beyond the box around its ends grown by half its width; a glyph covers exactly the pixels of
   * its texels.
   */
  private static int[] layers(RenderCase c) {
    int[] counts = new int[c.width() * c.height()];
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
          counts[y * c.width() + x]++;
        }
      }
    }
    return counts;
  }
}
