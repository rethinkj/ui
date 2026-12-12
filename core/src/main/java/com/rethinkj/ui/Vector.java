package com.rethinkj.ui;

import com.rethinkj.ui.render.Pixels;

/**
 * A scalable graphic to show with {@link El#vector}, rasterized on demand for the physical pixel
 * size and display scale where it is drawn. Like an {@link Image}, a vector is an immutable value;
 * keep it in the app's state and reuse it across builds. The cache key includes the vector, the
 * raster dimensions and, when {@link #usesCurrentColor} is true, the color. Vectors that compare
 * equal must produce the same pixels for the same arguments.
 */
public interface Vector {

  /** Intrinsic width in logical pixels, finite and greater than 0. */
  float width();

  /** Intrinsic height in logical pixels, finite and greater than 0. */
  float height();

  /**
   * Whether {@link #rasterize} reads {@code currentColor}. When true, the element's {@link
   * El#color(int)} tints the graphic; when false, the graphic keeps its own colors and cached
   * bitmaps are shared across element colors.
   */
  default boolean usesCurrentColor() {
    return false;
  }

  /**
   * Rasterizes this graphic into {@code width} by {@code height} physical pixels in straight sRGB
   * RGBA ({@link Pixels}), using {@code currentColor} (0xAARRGGBB) for elements that inherit the
   * element's color.
   *
   * @param width target width in physical pixels, at least 1
   * @param height target height in physical pixels, at least 1
   * @param currentColor the element's color as 0xAARRGGBB
   */
  Pixels rasterize(int width, int height, int currentColor);
}
