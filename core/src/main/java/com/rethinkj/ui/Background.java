package com.rethinkj.ui;

import java.util.Arrays;
import java.util.Objects;

/**
 * A background painted over an element's {@link El#fill} ({@link El#background(Background)}): a
 * two-color linear or elliptical radial gradient, repeating parallel stripes ({@link #stripes}),
 * an {@link Image} ({@link #image}), a {@link Vector} ({@link #vector}), or a GPU {@link Shader}
 * ({@link #shader}), where the fill shows, within the inner edge of the element's border and its
 * rounded corners, under its {@link El#image}, {@link El#vector}, segments, text and children.
 *
 * <p>For gradients, positions and radii are {@link Len#px} in logical pixels or {@link
 * Len#percent} of the element's padding box (inside its border), where {@code 0} is the top-left
 * corner and {@code Len.percent(1)} is the full width or height. Progress {@code t} from {@code 0}
 * to {@code 1} is eased with smoothstep {@code t * t * (3 - 2 * t)}, and the two colors are mixed
 * premultiplied in linear light, with the element's opacity applied.
 *
 * <p>Text drawn over a background does not use the element's flat fill as its luminance hint and
 * gets the glyph correction for an unknown backdrop unless {@link El#textBackground} names one.
 */
public sealed interface Background
    permits Background.Linear,
        Background.Radial,
        Background.Stripes,
        Background.Picture,
        Background.Graphic,
        Background.Program {

  /**
   * A linear gradient from {@code (x1, y1)} in {@code from} to {@code (x2, y2)} in {@code to}.
   *
   * <p>Each pixel projects orthogonally onto the line from {@code (x1, y1)} to {@code (x2, y2)},
   * clamped to {@code [0, 1]} and eased with smoothstep. If both points coincide, the whole area
   * is painted with {@code from}.
   *
   * @param x1 horizontal start position in pixels or percent of the padding box
   * @param y1 vertical start position in pixels or percent of the padding box
   * @param x2 horizontal end position in pixels or percent of the padding box
   * @param y2 vertical end position in pixels or percent of the padding box
   * @param from the start color as 0xAARRGGBB
   * @param to the end color as 0xAARRGGBB
   */
  static Background linear(Len x1, Len y1, Len x2, Len y2, int from, int to) {
    return new Linear(x1, y1, x2, y2, from, to);
  }

  /**
   * An elliptical radial gradient centered at {@code (x, y)} with horizontal radius {@code radiusX}
   * and vertical radius {@code radiusY}, fading from {@code inner} at the center to {@code outer}
   * at and beyond the ellipse.
   *
   * <p>The elliptical distance {@code hypot((px - x) / radiusX, (py - y) / radiusY)} is clamped to
   * {@code [0, 1]} and eased with smoothstep, so the fade reaches {@code outer} smoothly with no
   * visible rim.
   *
   * @param x horizontal center position in pixels or percent of the padding box
   * @param y vertical center position in pixels or percent of the padding box
   * @param radiusX horizontal radius in positive pixels or percent of the padding box width
   * @param radiusY vertical radius in positive pixels or percent of the padding box height
   * @param inner the center color as 0xAARRGGBB
   * @param outer the rim color as 0xAARRGGBB
   */
  static Background radial(Len x, Len y, Len radiusX, Len radiusY, int inner, int outer) {
    return new Radial(x, y, radiusX, radiusY, inner, outer);
  }

  /**
   * Repeating parallel stripes of {@code color} over the element's {@link El#fill}, anchored to
   * the top-left corner of the element's padding box (inside its border) so they move with it.
   *
   * <p>Each stripe is {@code width} logical pixels wide, followed by a gap of {@code gap} logical
   * pixels where the element's fill shows through. The stripes run in the direction of {@code
   * angle} degrees, measured clockwise on screen from the horizontal ({@code 0} for horizontal
   * stripes, {@code 90} for vertical, {@code -45} rising from bottom left to top right),
   * antialiased across each physical pixel and mixed premultiplied in linear light with the
   * element's opacity applied.
   *
   * @param color the stripe color as 0xAARRGGBB
   * @param width the stripe width in positive logical pixels
   * @param gap the gap between stripes in positive logical pixels
   * @param angle the direction the stripes run in finite degrees, clockwise from horizontal
   */
  static Background stripes(int color, float width, float gap, float angle) {
    return new Stripes(color, width, gap, angle);
  }

  /**
   * An image painted behind an element's content, centered in its padding box (inside its border)
   * and fitted with {@code fit}. Transparent pixels and parts the fit leaves uncovered show the
   * element's {@link El#fill}.
   *
   * <p>Unlike {@link El#image}, an image background has no intrinsic size and no effect on layout
   * or hit testing. It is clipped to the padding box and the border's inner corners, and text
   * drawn over it does not use the flat fill as its luminance hint unless {@link
   * El#textBackground} names one. Unlike a gradient, which is mixed with the fill before the
   * element's opacity applies once, it is drawn over the fill with that opacity of its own, as an
   * {@link El#image} or a child is: a translucent element shows its fill through the image.
   *
   * @param image the image to paint
   * @param fit how the image fits the element's padding box
   */
  static Background image(Image image, Image.Fit fit) {
    return new Picture(image, fit);
  }

  /**
   * A scalable {@link Vector} painted behind an element's content, centered in its padding box
   * (inside its border), fitted with {@code fit}, and rasterized on demand for the drawn physical
   * pixel size and scale. Behaves like {@link #image(Image, Image.Fit)}: has no intrinsic size or
   * effect on layout or hit testing, and clips to the padding box and inner corners. Uses {@link
   * Colors#BLACK} as {@code currentColor}.
   *
   * @param vector the vector graphic to paint
   * @param fit how the vector fits the element's padding box
   */
  static Background vector(Vector vector, Image.Fit fit) {
    return new Graphic(vector, fit, Colors.BLACK);
  }

  /**
   * The same as {@link #vector(Vector, Image.Fit)}, with {@code color} (0xAARRGGBB) passed as
   * {@code currentColor} when {@link Vector#usesCurrentColor} is true.
   *
   * @param vector the vector graphic to paint
   * @param fit how the vector fits the element's padding box
   * @param color the current color as 0xAARRGGBB
   */
  static Background vector(Vector vector, Image.Fit fit, int color) {
    return new Graphic(vector, fit, color);
  }

  /**
   * A custom WGSL fragment {@link Shader} painted on the GPU, with an optional {@code fallback}
   * background for the CPU renderer and headless mode.
   *
   * <p>Up to 16 floats in {@code values} are exposed to the shader's {@code fn shade(position:
   * vec2f, size: vec2f) -> vec4f} through the uniform {@code values: array<vec4f, 4>} (see {@link
   * Shader}). A {@code null} {@code values} array is treated as empty, and a {@code null} {@code
   * fallback} draws no background on the CPU.
   *
   * @param shader the WGSL fragment shader to run on the GPU
   * @param values up to 16 float parameters for the shader, or null for none
   * @param fallback the background drawn on the CPU renderer, or null for none; cannot itself be a
   *     shader background
   */
  static Background shader(Shader shader, float[] values, Background fallback) {
    return new Program(shader, values, fallback);
  }

  /**
   * A two-color linear gradient ({@link #linear}).
   *
   * @param x1 horizontal start position in pixels or percent of the padding box
   * @param y1 vertical start position in pixels or percent of the padding box
   * @param x2 horizontal end position in pixels or percent of the padding box
   * @param y2 vertical end position in pixels or percent of the padding box
   * @param from the start color as 0xAARRGGBB
   * @param to the end color as 0xAARRGGBB
   */
  record Linear(Len x1, Len y1, Len x2, Len y2, int from, int to) implements Background {

    public Linear {
      position("x1", x1);
      position("y1", y1);
      position("x2", x2);
      position("y2", y2);
    }
  }

  /**
   * A two-color elliptical radial gradient ({@link #radial}).
   *
   * @param x horizontal center position in pixels or percent of the padding box
   * @param y vertical center position in pixels or percent of the padding box
   * @param radiusX horizontal radius in positive pixels or percent of the padding box width
   * @param radiusY vertical radius in positive pixels or percent of the padding box height
   * @param inner the center color as 0xAARRGGBB
   * @param outer the rim color as 0xAARRGGBB
   */
  record Radial(Len x, Len y, Len radiusX, Len radiusY, int inner, int outer)
      implements Background {

    public Radial {
      position("x", x);
      position("y", y);
      radius("radiusX", radiusX);
      radius("radiusY", radiusY);
    }
  }

  /**
   * Repeating parallel stripes ({@link #stripes}).
   *
   * @param color the stripe color as 0xAARRGGBB
   * @param width the stripe width in positive logical pixels
   * @param gap the gap between stripes in positive logical pixels
   * @param angle the direction the stripes run in finite degrees, clockwise from horizontal
   */
  record Stripes(int color, float width, float gap, float angle) implements Background {

    public Stripes {
      positive("width", width);
      positive("gap", gap);
      positive("width plus gap", width + gap);
      if (!Float.isFinite(angle)) {
        throw new IllegalArgumentException(
            "A background's angle must be finite degrees, was " + angle);
      }
    }
  }

  /**
   * An image background ({@link #image}).
   *
   * @param image the image to paint
   * @param fit how the image fits the element's padding box
   */
  record Picture(Image image, Image.Fit fit) implements Background {

    public Picture {
      Objects.requireNonNull(image, "image");
      Objects.requireNonNull(fit, "fit");
    }
  }

  /**
   * A vector background ({@link #vector}).
   *
   * @param vector the vector graphic to paint
   * @param fit how the vector fits the element's padding box
   * @param color the current color as 0xAARRGGBB
   */
  record Graphic(Vector vector, Image.Fit fit, int color) implements Background {

    public Graphic {
      Objects.requireNonNull(vector, "vector");
      Objects.requireNonNull(fit, "fit");
      float w = vector.width();
      float h = vector.height();
      if (!(w > 0 && Float.isFinite(w) && h > 0 && Float.isFinite(h))) {
        throw new IllegalArgumentException(
            "A background's vector needs positive finite dimensions; got " + w + "x" + h + ".");
      }
    }
  }

  /**
   * A custom WGSL shader background ({@link #shader}).
   *
   * @param shader the WGSL fragment shader to run on the GPU
   * @param values up to 16 float parameters passed to the shader's {@code values} uniform
   * @param fallback the background drawn on the CPU renderer, or null for none
   */
  record Program(Shader shader, float[] values, Background fallback) implements Background {

    /** The maximum number of float parameters a shader background accepts. */
    public static final int MAX_VALUES = 16;

    public Program {
      Objects.requireNonNull(shader, "shader");
      values = values == null ? new float[0] : values.clone();
      if (values.length > MAX_VALUES) {
        throw new IllegalArgumentException(
            "A shader background takes at most " + MAX_VALUES + " values, got " + values.length);
      }
      if (fallback instanceof Program) {
        throw new IllegalArgumentException(
            "A shader background's fallback cannot be another shader background.");
      }
    }

    @Override
    public float[] values() {
      return values.clone();
    }

    @Override
    public boolean equals(Object other) {
      return this == other
          || other instanceof Program that
              && shader.equals(that.shader)
              && Arrays.equals(values, that.values)
              && Objects.equals(fallback, that.fallback);
    }

    @Override
    public int hashCode() {
      return 31 * (31 * shader.hashCode() + Arrays.hashCode(values)) + Objects.hashCode(fallback);
    }

    @Override
    public String toString() {
      return "Program[shader=" + shader + ", values=" + Arrays.toString(values) + ", fallback="
          + fallback + "]";
    }
  }

  private static void position(String name, Len len) {
    Objects.requireNonNull(len, name);
    if ((len.kind() != Len.Kind.PX && len.kind() != Len.Kind.PERCENT)
        || !Float.isFinite(len.value())) {
      throw new IllegalArgumentException(
          "A background's " + name + " must be finite pixels or a percent, was " + len);
    }
  }

  private static void radius(String name, Len len) {
    Objects.requireNonNull(len, name);
    if ((len.kind() != Len.Kind.PX && len.kind() != Len.Kind.PERCENT)
        || !(len.value() > 0 && len.value() < Float.POSITIVE_INFINITY)) {
      throw new IllegalArgumentException(
          "A background's " + name + " must be positive pixels or a percent, was " + len);
    }
  }

  private static void positive(String name, float value) {
    if (!(value > 0 && value < Float.POSITIVE_INFINITY)) {
      throw new IllegalArgumentException(
          "A background's " + name + " must be positive logical pixels, was " + value);
    }
  }
}
