package com.rethinkj.ui.svg;

import java.util.ArrayList;
import java.util.List;

/**
 * Expands flattened polylines into closed stroke outlines with caps, joins, miter limit and dash
 * patterns so that strokes are rasterized by the same analytical fill rasterizer as fills.
 */
final class Stroker {

  enum Cap {
    BUTT,
    ROUND,
    SQUARE
  }

  enum Join {
    MITER,
    ROUND,
    BEVEL
  }

  private final Svg.Shape shape;
  private final Transform transform;
  private final double half;
  private final double tolerance;

  Stroker(Svg.Shape shape, Transform transform) {
    this.shape = shape;
    this.transform = transform;
    half = shape.strokeWidth() * 0.5;
    // Use the same chord tolerance in user space for paths, caps and joins.
    tolerance = 0.15 / Math.max(1e-3, transform.maxScale());
  }

  /** Stroke in user space and transform the completed outlines into pixel space. */
  List<Path.Subpath> outlines() {
    List<Path.Subpath> lines = shape.path().flatten(Transform.IDENTITY, tolerance);
    List<Path.Subpath> result = new ArrayList<>();
    for (Path.Subpath sub : shape.dashes().apply(lines)) {
      expand(sub, result);
    }
    return result;
  }

  private void expand(Path.Subpath sub, List<Path.Subpath> out) {
    double[] raw = sub.points();
    int rawCount = raw.length / 2;
    if (rawCount == 0) {
      return;
    }
    // Remove consecutive duplicate points.
    double[] pts = new double[raw.length];
    int count = 0;
    for (int i = 0; i < rawCount; i++) {
      double x = raw[i * 2];
      double y = raw[i * 2 + 1];
      if (count == 0 || Math.hypot(x - pts[(count - 1) * 2], y - pts[(count - 1) * 2 + 1]) > 1e-7) {
        pts[count * 2] = x;
        pts[count * 2 + 1] = y;
        count++;
      }
    }
    boolean closed = sub.closed();
    if (closed
        && count > 1
        && Math.hypot(pts[0] - pts[(count - 1) * 2], pts[1] - pts[(count - 1) * 2 + 1]) <= 1e-7) {
      count--;
    }
    if (count < 2) {
      dot(pts[0], pts[1], out);
      return;
    }

    int segCount = closed ? count : count - 1;
    double[] ux = new double[segCount];
    double[] uy = new double[segCount];
    for (int i = 0; i < segCount; i++) {
      int j = (i + 1) % count;
      double dx = pts[j * 2] - pts[i * 2];
      double dy = pts[j * 2 + 1] - pts[i * 2 + 1];
      double len = Math.hypot(dx, dy);
      ux[i] = dx / len;
      uy[i] = dy / len;
    }

    if (closed) {
      closedOutline(pts, ux, uy, out);
    } else {
      out.add(openOutline(pts, ux, uy));
    }
  }

  /** A zero-length subpath draws just the cap, if any. */
  private void dot(double x, double y, List<Path.Subpath> out) {
    if (shape.lineCap() == Cap.BUTT) {
      return;
    }
    Contour dot = new Contour();
    if (shape.lineCap() == Cap.ROUND) {
      int steps = (int) Math.ceil(Math.PI / Math.acos(Math.clamp(1.0 - tolerance / half, -1, 1)));
      steps = Math.clamp(steps, 8, 64);
      for (int i = 0; i < steps; i++) {
        double angle = (2.0 * Math.PI * i) / steps;
        dot.point(x + Math.cos(angle) * half, y + Math.sin(angle) * half);
      }
    } else {
      dot.point(x - half, y - half);
      dot.point(x + half, y - half);
      dot.point(x + half, y + half);
      dot.point(x - half, y + half);
    }
    out.add(dot.path());
  }

  /** The two sides of a closed stroke wind in opposite directions. */
  private void closedOutline(double[] pts, double[] ux, double[] uy, List<Path.Subpath> out) {
    Contour left = new Contour();
    Contour right = new Contour();
    int count = ux.length;
    for (int i = 0; i < count; i++) {
      int prev = (i + count - 1) % count;
      double x = pts[i * 2];
      double y = pts[i * 2 + 1];
      left.join(x, y, ux[prev], uy[prev], ux[i], uy[i], true);
      right.join(x, y, ux[prev], uy[prev], ux[i], uy[i], false);
    }
    out.add(left.path());
    out.add(right.reversedPath());
  }

  /** Follow the left edge, cap the end, then return along the other edge to cap the start. */
  private Path.Subpath openOutline(double[] pts, double[] ux, double[] uy) {
    Contour contour = new Contour();
    int count = ux.length;
    contour.point(pts[0] - uy[0] * half, pts[1] + ux[0] * half);
    for (int i = 1; i < count; i++) {
      contour.join(pts[i * 2], pts[i * 2 + 1], ux[i - 1], uy[i - 1], ux[i], uy[i], true);
    }
    contour.cap(pts[count * 2], pts[count * 2 + 1], ux[count - 1], uy[count - 1]);
    for (int i = count - 1; i >= 1; i--) {
      contour.join(pts[i * 2], pts[i * 2 + 1], -ux[i], -uy[i], -ux[i - 1], -uy[i - 1], true);
    }
    contour.cap(pts[0], pts[1], -ux[0], -uy[0]);
    return contour.path();
  }

  /** A single outline built with this stroke's transform, half-width and join style. */
  private final class Contour {
    private final Path.DoubleList points = new Path.DoubleList();

    void point(double x, double y) {
      points.add(transform.x(x, y), transform.y(x, y));
    }

    Path.Subpath path() {
      return new Path.Subpath(points.toArray(), true);
    }

    Path.Subpath reversedPath() {
      double[] coords = points.toArray();
      for (int i = 0, j = coords.length - 2; i < j; i += 2, j -= 2) {
        double x = coords[i];
        double y = coords[i + 1];
        coords[i] = coords[j];
        coords[i + 1] = coords[j + 1];
        coords[j] = x;
        coords[j + 1] = y;
      }
      return new Path.Subpath(coords, true);
    }

    void cap(double x, double y, double dx, double dy) {
      double nx = -dy * half;
      double ny = dx * half;
      switch (shape.lineCap()) {
        case BUTT -> {
          point(x + nx, y + ny);
          point(x - nx, y - ny);
        }
        case SQUARE -> {
          double fx = dx * half;
          double fy = dy * half;
          point(x + nx + fx, y + ny + fy);
          point(x - nx + fx, y - ny + fy);
        }
        case ROUND -> arc(x, y, Math.atan2(ny, nx), -Math.PI);
      }
    }

    /** Join incoming and outgoing unit directions on the requested side of the path. */
    void join(double x, double y, double u1x, double u1y, double u2x, double u2y, boolean left) {
      double n1x = left ? -u1y : u1y;
      double n1y = left ? u1x : -u1x;
      double n2x = left ? -u2y : u2y;
      double n2y = left ? u2x : -u2x;
      double cross = u1x * u2y - u1y * u2x;
      boolean outer = left ? cross < -1e-6 : cross > 1e-6;
      if (outer && shape.lineJoin() == Join.ROUND) {
        double start = Math.atan2(n1y, n1x);
        double sweep = Math.atan2(n2y, n2x) - start;
        if (left && sweep > 0) {
          sweep -= 2 * Math.PI;
        } else if (!left && sweep < 0) {
          sweep += 2 * Math.PI;
        }
        arc(x, y, start, sweep);
        return;
      }
      if (outer
          && shape.lineJoin() == Join.MITER
          && miter(x, y, n1x + n2x, n1y + n2y, u1x * u2x + u1y * u2y)) {
        return;
      }
      // A bevel also covers a miter beyond its limit. Inner turns pass through the vertex.
      point(x + n1x * half, y + n1y * half);
      if (!outer && Math.abs(cross) > 1e-6) {
        point(x, y);
      }
      point(x + n2x * half, y + n2y * half);
    }

    /** The squared ratio of miter length to half-width is 2 / (1 + dot). */
    private boolean miter(double x, double y, double bx, double by, double dot) {
      double denom = 1.0 + dot;
      double lengthSquared = bx * bx + by * by;
      if (denom > 1e-9
          && 2.0 / denom <= shape.miterLimit() * shape.miterLimit()
          && lengthSquared > 1e-12) {
        double k = (2.0 * half) / lengthSquared;
        point(x + bx * k, y + by * k);
        return true;
      }
      return false;
    }

    private void arc(double cx, double cy, double startAngle, double sweep) {
      double maxAngle =
          2.0 * Math.acos(Math.clamp(1.0 - tolerance / Math.max(half, 1e-6), -1.0, 1.0));
      int steps = Math.clamp((int) Math.ceil(Math.abs(sweep) / Math.max(maxAngle, 0.05)), 1, 32);
      for (int i = 0; i <= steps; i++) {
        double angle = startAngle + (sweep * i) / steps;
        point(cx + Math.cos(angle) * half, cy + Math.sin(angle) * half);
      }
    }
  }
}
