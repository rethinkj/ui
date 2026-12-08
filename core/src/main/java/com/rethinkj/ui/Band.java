package com.rethinkj.ui;

/**
 * A filled region that an element draws ({@link El#bands}): between {@code x1} and {@code x2},
 * what lies between two straight lines, one from {@code x1, top1} to {@code x2, top2} and one
 * from {@code x1, bottom1} to {@code x2, bottom2}, whichever is above at each x. A band whose
 * lines cross, as a chart's line crossing its zero line, fills both triangles. Coordinates are in
 * logical pixels from the top left corner of the element's border box, or in its {@link
 * El#segmentSpace}.
 *
 * <p>A pixel column belongs to the band whose {@code [x1, x2)} holds the column's center, so
 * bands that share an x meet without a seam and without overlap, and a band as wide as 0 draws
 * nothing. The top and bottom edges are smoothed; the left and right ones are not. A run of bands
 * is an area chart; stacked areas take the line of the series below as their bottom.
 *
 * @param color the color as 0xAARRGGBB
 */
public record Band(
    float x1, float top1, float bottom1, float x2, float top2, float bottom2, int color) {

  public Band {
    if (!(Float.isFinite(x1)
        && Float.isFinite(top1)
        && Float.isFinite(bottom1)
        && Float.isFinite(x2)
        && Float.isFinite(top2)
        && Float.isFinite(bottom2))) {
      throw new IllegalArgumentException("A band's coordinates must be finite, were " + x1 + ","
          + top1 + "," + bottom1 + " and " + x2 + "," + top2 + "," + bottom2);
    }
    if (x2 < x1) {
      throw new IllegalArgumentException(
          "A band's x2 must be at least its x1, were " + x1 + " and " + x2);
    }
  }
}
