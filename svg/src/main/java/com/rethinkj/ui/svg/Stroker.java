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

  private Stroker() {}

  /**
   * Expands {@code subpaths} (in user space) into closed stroke outline polygons transformed by
   * {@code transform} into pixel space.
   */
  static List<Path.Subpath> stroke(
      List<Path.Subpath> subpaths,
      double strokeWidth,
      Cap cap,
      Join join,
      double miterLimit,
      double[] dashArray,
      double dashOffset,
      Transform transform) {
    if (!(strokeWidth > 0) || subpaths.isEmpty()) {
      return List.of();
    }
    double half = strokeWidth * 0.5;
    double scale = Math.max(1e-3, transform.maxScale());
    // Arc chord tolerance for round caps and joins, in user units.
    double arcTolerance = 0.15 / scale;
    List<Path.Subpath> input = dashArray != null && dashArray.length > 0
        ? dash(subpaths, dashArray, dashOffset)
        : subpaths;
    List<Path.Subpath> outlines = new ArrayList<>();
    for (Path.Subpath sub : input) {
      expandSubpath(sub, half, cap, join, miterLimit, arcTolerance, transform, outlines);
    }
    return outlines;
  }

  private static void expandSubpath(
      Path.Subpath sub,
      double half,
      Cap cap,
      Join join,
      double miterLimit,
      double arcTolerance,
      Transform transform,
      List<Path.Subpath> out) {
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
    // Zero-length subpath (e.g. M12 16h0 or M12 16h.01 in Lucide icons): draw a cap dot/square.
    if (count < 2) {
      double px = pts[0];
      double py = pts[1];
      if (cap == Cap.ROUND) {
        Path.DoubleList circle = new Path.DoubleList();
        int steps = Math.max(8, (int)
            Math.ceil(Math.PI / Math.acos(Math.clamp(1.0 - arcTolerance / half, -1, 1))));
        steps = Math.min(steps, 64);
        for (int i = 0; i < steps; i++) {
          double a = (2.0 * Math.PI * i) / steps;
          addTransformed(circle, transform, px + Math.cos(a) * half, py + Math.sin(a) * half);
        }
        out.add(new Path.Subpath(circle.toArray(), true));
      } else if (cap == Cap.SQUARE) {
        Path.DoubleList sq = new Path.DoubleList();
        addTransformed(sq, transform, px - half, py - half);
        addTransformed(sq, transform, px + half, py - half);
        addTransformed(sq, transform, px + half, py + half);
        addTransformed(sq, transform, px - half, py + half);
        out.add(new Path.Subpath(sq.toArray(), true));
      }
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
      // Two independent closed contours: left offset (+normal) and right offset (-normal,
      // reversed).
      Path.DoubleList left = new Path.DoubleList();
      Path.DoubleList right = new Path.DoubleList();
      for (int i = 0; i < segCount; i++) {
        int prev = (i + segCount - 1) % segCount;
        double vx = pts[i * 2];
        double vy = pts[i * 2 + 1];
        // Left normal is (-uy, ux), right normal is (uy, -ux).
        addJoin(
            left,
            transform,
            vx,
            vy,
            ux[prev],
            uy[prev],
            ux[i],
            uy[i],
            -uy[prev],
            ux[prev],
            -uy[i],
            ux[i],
            half,
            join,
            miterLimit,
            arcTolerance,
            true);
        addJoin(
            right,
            transform,
            vx,
            vy,
            ux[prev],
            uy[prev],
            ux[i],
            uy[i],
            uy[prev],
            -ux[prev],
            uy[i],
            -ux[i],
            half,
            join,
            miterLimit,
            arcTolerance,
            false);
      }
      out.add(new Path.Subpath(left.toArray(), true));
      out.add(new Path.Subpath(reverse(right.toArray()), true));
    } else {
      // Single closed contour: left side forward, end cap, right side backward, start cap.
      Path.DoubleList contour = new Path.DoubleList();
      double sx = pts[0];
      double sy = pts[1];
      addTransformed(contour, transform, sx - uy[0] * half, sy + ux[0] * half);
      for (int i = 1; i < count - 1; i++) {
        double vx = pts[i * 2];
        double vy = pts[i * 2 + 1];
        addJoin(
            contour,
            transform,
            vx,
            vy,
            ux[i - 1],
            uy[i - 1],
            ux[i],
            uy[i],
            -uy[i - 1],
            ux[i - 1],
            -uy[i],
            ux[i],
            half,
            join,
            miterLimit,
            arcTolerance,
            true);
      }
      int last = segCount - 1;
      double ex = pts[(count - 1) * 2];
      double ey = pts[(count - 1) * 2 + 1];
      addCap(contour, transform, ex, ey, ux[last], uy[last], half, cap, arcTolerance);
      for (int i = count - 2; i >= 1; i--) {
        double vx = pts[i * 2];
        double vy = pts[i * 2 + 1];
        // Traversing backward from segment i to segment i-1: reverse directions (-ux, -uy).
        addJoin(
            contour,
            transform,
            vx,
            vy,
            -ux[i],
            -uy[i],
            -ux[i - 1],
            -uy[i - 1],
            uy[i],
            -ux[i],
            uy[i - 1],
            -ux[i - 1],
            half,
            join,
            miterLimit,
            arcTolerance,
            true);
      }
      addCap(contour, transform, sx, sy, -ux[0], -uy[0], half, cap, arcTolerance);
      out.add(new Path.Subpath(contour.toArray(), true));
    }
  }

  private static void addCap(
      Path.DoubleList out,
      Transform t,
      double x,
      double y,
      double dx,
      double dy,
      double half,
      Cap cap,
      double arcTolerance) {
    // Incoming point on left side of direction (dx, dy) is (-dy, dx); outgoing on right is (dy,
    // -dx).
    double lx = -dy * half;
    double ly = dx * half;
    double rx = dy * half;
    double ry = -dx * half;
    switch (cap) {
      case BUTT -> {
        addTransformed(out, t, x + lx, y + ly);
        addTransformed(out, t, x + rx, y + ry);
      }
      case SQUARE -> {
        double fx = dx * half;
        double fy = dy * half;
        addTransformed(out, t, x + lx + fx, y + ly + fy);
        addTransformed(out, t, x + rx + fx, y + ry + fy);
      }
      case ROUND -> {
        double startAngle = Math.atan2(ly, lx);
        // Sweep -PI (from left normal through forward direction to right normal).
        addArc(out, t, x, y, half, startAngle, -Math.PI, arcTolerance);
      }
    }
  }

  private static void addJoin(
      Path.DoubleList out,
      Transform t,
      double vx,
      double vy,
      double u1x,
      double u1y,
      double u2x,
      double u2y,
      double n1x,
      double n1y,
      double n2x,
      double n2y,
      double half,
      Join join,
      double miterLimit,
      double arcTolerance,
      boolean leftSide) {
    double cross = u1x * u2y - u1y * u2x;
    double dot = u1x * u2x + u1y * u2y;
    // Outer turn: for left side, clockwise turn (cross < 0); for right side, counter-clockwise
    // (cross > 0).
    boolean outer = leftSide ? cross < -1e-6 : cross > 1e-6;
    if (!outer) {
      // Inner side or nearly collinear: bevel through vertex intersection / both normals.
      addTransformed(out, t, vx + n1x * half, vy + n1y * half);
      if (Math.abs(cross) > 1e-6) {
        addTransformed(out, t, vx, vy);
      }
      addTransformed(out, t, vx + n2x * half, vy + n2y * half);
      return;
    }
    switch (join) {
      case BEVEL -> {
        addTransformed(out, t, vx + n1x * half, vy + n1y * half);
        addTransformed(out, t, vx + n2x * half, vy + n2y * half);
      }
      case MITER -> {
        // Miter length ratio = 1 / sin(theta / 2) = sqrt(2 / (1 + dot)).
        double denom = 1.0 + dot;
        if (denom > 1e-9) {
          double ratioSq = 2.0 / denom;
          if (ratioSq <= miterLimit * miterLimit) {
            double bx = n1x + n2x;
            double by = n1y + n2y;
            double bLenSq = bx * bx + by * by;
            if (bLenSq > 1e-12) {
              double k = (2.0 * half) / bLenSq;
              addTransformed(out, t, vx + bx * k, vy + by * k);
              return;
            }
          }
        }
        addTransformed(out, t, vx + n1x * half, vy + n1y * half);
        addTransformed(out, t, vx + n2x * half, vy + n2y * half);
      }
      case ROUND -> {
        double a1 = Math.atan2(n1y, n1x);
        double a2 = Math.atan2(n2y, n2x);
        double delta = a2 - a1;
        if (leftSide) {
          while (delta > 0) {
            delta -= 2 * Math.PI;
          }
        } else {
          while (delta < 0) {
            delta += 2 * Math.PI;
          }
        }
        addArc(out, t, vx, vy, half, a1, delta, arcTolerance);
      }
    }
  }

  private static void addArc(
      Path.DoubleList out,
      Transform t,
      double cx,
      double cy,
      double r,
      double startAngle,
      double sweep,
      double tol) {
    double maxAngle = 2.0 * Math.acos(Math.clamp(1.0 - tol / Math.max(r, 1e-6), -1.0, 1.0));
    int steps = Math.max(1, (int) Math.ceil(Math.abs(sweep) / Math.max(maxAngle, 0.05)));
    steps = Math.min(steps, 32);
    for (int i = 0; i <= steps; i++) {
      double a = startAngle + (sweep * i) / steps;
      addTransformed(out, t, cx + Math.cos(a) * r, cy + Math.sin(a) * r);
    }
  }

  private static void addTransformed(Path.DoubleList out, Transform t, double x, double y) {
    out.add(t.x(x, y), t.y(x, y));
  }

  private static double[] reverse(double[] pts) {
    int count = pts.length / 2;
    double[] out = new double[pts.length];
    for (int i = 0; i < count; i++) {
      int j = count - 1 - i;
      out[i * 2] = pts[j * 2];
      out[i * 2 + 1] = pts[j * 2 + 1];
    }
    return out;
  }

  private static List<Path.Subpath> dash(
      List<Path.Subpath> subpaths, double[] rawPattern, double rawOffset) {
    double[] pattern = rawPattern.length % 2 == 0 ? rawPattern : doublePattern(rawPattern);
    double period = 0;
    for (double d : pattern) {
      period += d;
    }
    if (!(period > 0)) {
      return subpaths;
    }
    List<Path.Subpath> result = new ArrayList<>();
    for (Path.Subpath sub : subpaths) {
      double[] pts = sub.points();
      int count = pts.length / 2;
      if (count < 2) {
        continue;
      }
      double offset = ((rawOffset % period) + period) % period;
      int dashIdx = 0;
      // Tolerance: an offset of a whole period, e.g. from percentages, may round into the gap.
      while (offset >= pattern[dashIdx] - 1e-9) {
        offset -= pattern[dashIdx];
        dashIdx = (dashIdx + 1) % pattern.length;
      }
      double remaining = pattern[dashIdx] - offset;
      boolean drawing = (dashIdx % 2) == 0;
      boolean startedDrawing = drawing;
      int firstDashIndex = result.size();
      Path.DoubleList cur = drawing ? new Path.DoubleList() : null;
      if (cur != null) {
        cur.add(pts[0], pts[1]);
      }
      int segCount = sub.closed() ? count : count - 1;
      for (int i = 0; i < segCount; i++) {
        double x0 = pts[i * 2];
        double y0 = pts[i * 2 + 1];
        int j = (i + 1) % count;
        double x1 = pts[j * 2];
        double y1 = pts[j * 2 + 1];
        double segLen = Math.hypot(x1 - x0, y1 - y0);
        if (segLen <= 1e-9) {
          continue;
        }
        double walked = 0;
        while (walked + remaining < segLen - 1e-9) {
          walked += remaining;
          double t = walked / segLen;
          double px = x0 + (x1 - x0) * t;
          double py = y0 + (y1 - y0) * t;
          if (drawing) {
            cur.add(px, py);
            result.add(new Path.Subpath(cur.toArray(), false));
            cur = null;
          } else {
            cur = new Path.DoubleList();
            cur.add(px, py);
          }
          dashIdx = (dashIdx + 1) % pattern.length;
          drawing = (dashIdx % 2) == 0;
          remaining = pattern[dashIdx];
        }
        remaining -= (segLen - walked);
        if (drawing && cur != null) {
          cur.add(x1, y1);
        }
      }
      if (cur != null && cur.size() >= 2) {
        if (sub.closed() && startedDrawing) {
          if (result.size() == firstDashIndex) {
            result.add(sub);
          } else {
            double[] last = cur.toArray();
            double[] first = result.get(firstDashIndex).points();
            double[] merged = new double[last.length + first.length - 2];
            System.arraycopy(last, 0, merged, 0, last.length);
            System.arraycopy(first, 2, merged, last.length, first.length - 2);
            result.set(firstDashIndex, new Path.Subpath(merged, false));
          }
        } else {
          result.add(new Path.Subpath(cur.toArray(), false));
        }
      }
    }
    return result;
  }

  private static double[] doublePattern(double[] p) {
    double[] out = new double[p.length * 2];
    System.arraycopy(p, 0, out, 0, p.length);
    System.arraycopy(p, 0, out, p.length, p.length);
    return out;
  }
}
