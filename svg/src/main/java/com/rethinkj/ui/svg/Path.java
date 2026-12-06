package com.rethinkj.ui.svg;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Immutable 2D vector path supporting move, line, quadratic, cubic and close commands, SVG {@code
 * d} parsing (including elliptical arcs converted to cubic Béziers), basic shapes and adaptive
 * flattening to polylines.
 */
final class Path {

  static final byte MOVE = 0;
  static final byte LINE = 1;
  static final byte QUAD = 2;
  static final byte CUBIC = 3;
  static final byte CLOSE = 4;

  // Kappa for approximating a quarter circle with a cubic Bézier: 4/3 * (sqrt(2) - 1).
  private static final double KAPPA = 0.5522847498307936;
  private static final int MAX_DEPTH = 12;

  @SuppressWarnings("java:S6218") // never compared or hashed
  record Subpath(double[] points, boolean closed) {}

  record Bounds(double minX, double minY, double maxX, double maxY) {
    double width() {
      return maxX - minX;
    }

    double height() {
      return maxY - minY;
    }
  }

  private final byte[] ops;
  private final double[] coords;

  private Path(byte[] ops, double[] coords) {
    this.ops = ops;
    this.coords = coords;
  }

  boolean isEmpty() {
    return ops.length == 0;
  }

  /** Flattens this path in user space (before transform) or pixel space using {@code transform}. */
  List<Subpath> flatten(Transform transform, double tolerance) {
    double tolSq = Math.max(1e-6, tolerance * tolerance);
    List<Subpath> result = new ArrayList<>();
    DoubleList cur = null;
    double cx = 0;
    double cy = 0;
    double sx = 0;
    double sy = 0;
    int ci = 0;
    for (byte op : ops) {
      switch (op) {
        case MOVE -> {
          if (cur != null && cur.size() >= 2) {
            result.add(new Subpath(cur.toArray(), false));
          }
          cur = new DoubleList();
          double x = transform.x(coords[ci], coords[ci + 1]);
          double y = transform.y(coords[ci], coords[ci + 1]);
          ci += 2;
          cur.add(x, y);
          cx = sx = x;
          cy = sy = y;
        }
        case LINE -> {
          double x = transform.x(coords[ci], coords[ci + 1]);
          double y = transform.y(coords[ci], coords[ci + 1]);
          ci += 2;
          if (cur == null) {
            cur = new DoubleList();
            cur.add(x, y);
            sx = x;
            sy = y;
          } else {
            cur.add(x, y);
          }
          cx = x;
          cy = y;
        }
        case QUAD -> {
          double qx = transform.x(coords[ci], coords[ci + 1]);
          double qy = transform.y(coords[ci], coords[ci + 1]);
          double x = transform.x(coords[ci + 2], coords[ci + 3]);
          double y = transform.y(coords[ci + 2], coords[ci + 3]);
          ci += 4;
          if (cur == null) {
            cur = new DoubleList();
            cur.add(cx, cy);
            sx = cx;
            sy = cy;
          }
          flattenQuad(cur, cx, cy, qx, qy, x, y, tolSq, 0);
          cx = x;
          cy = y;
        }
        case CUBIC -> {
          double x1 = transform.x(coords[ci], coords[ci + 1]);
          double y1 = transform.y(coords[ci], coords[ci + 1]);
          double x2 = transform.x(coords[ci + 2], coords[ci + 3]);
          double y2 = transform.y(coords[ci + 2], coords[ci + 3]);
          double x = transform.x(coords[ci + 4], coords[ci + 5]);
          double y = transform.y(coords[ci + 4], coords[ci + 5]);
          ci += 6;
          if (cur == null) {
            cur = new DoubleList();
            cur.add(cx, cy);
            sx = cx;
            sy = cy;
          }
          flattenCubic(cur, cx, cy, x1, y1, x2, y2, x, y, tolSq, 0);
          cx = x;
          cy = y;
        }
        case CLOSE -> {
          if (cur != null && cur.size() >= 2) {
            result.add(new Subpath(cur.toArray(), true));
            cur = null;
          }
          cx = sx;
          cy = sy;
        }
        default -> throw new IllegalStateException("Unknown path op " + op);
      }
    }
    if (cur != null && cur.size() >= 2) {
      result.add(new Subpath(cur.toArray(), false));
    }
    return result;
  }

  /** Computes the user-space bounding box of this path's flattened geometry. */
  Bounds bounds() {
    // The control points hold the curve, so a tolerance relative to their extent keeps the box
    // exact to a thousandth of the path's size at any user-space scale.
    double extent = 0;
    for (int i = 2; i < coords.length; i += 2) {
      extent = Math.max(
          extent, Math.max(Math.abs(coords[i] - coords[0]), Math.abs(coords[i + 1] - coords[1])));
    }
    List<Subpath> subs = flatten(Transform.IDENTITY, extent * 1e-3);
    double minX = Double.POSITIVE_INFINITY;
    double minY = Double.POSITIVE_INFINITY;
    double maxX = Double.NEGATIVE_INFINITY;
    double maxY = Double.NEGATIVE_INFINITY;
    for (Subpath sub : subs) {
      double[] pts = sub.points();
      for (int i = 0; i < pts.length; i += 2) {
        minX = Math.min(minX, pts[i]);
        maxX = Math.max(maxX, pts[i]);
        minY = Math.min(minY, pts[i + 1]);
        maxY = Math.max(maxY, pts[i + 1]);
      }
    }
    if (!Double.isFinite(minX)) {
      return new Bounds(0, 0, 0, 0);
    }
    return new Bounds(minX, minY, maxX, maxY);
  }

  private static void flattenQuad(
      DoubleList out,
      double x0,
      double y0,
      double x1,
      double y1,
      double x2,
      double y2,
      double tolSq,
      int depth) {
    double dx = x0 + x2 - 2 * x1;
    double dy = y0 + y2 - 2 * y1;
    if (depth >= MAX_DEPTH || (dx * dx + dy * dy) <= 16.0 * tolSq) {
      out.add(x2, y2);
      return;
    }
    double m01x = 0.5 * (x0 + x1);
    double m01y = 0.5 * (y0 + y1);
    double m12x = 0.5 * (x1 + x2);
    double m12y = 0.5 * (y1 + y2);
    double mx = 0.5 * (m01x + m12x);
    double my = 0.5 * (m01y + m12y);
    flattenQuad(out, x0, y0, m01x, m01y, mx, my, tolSq, depth + 1);
    flattenQuad(out, mx, my, m12x, m12y, x2, y2, tolSq, depth + 1);
  }

  private static void flattenCubic(
      DoubleList out,
      double x0,
      double y0,
      double x1,
      double y1,
      double x2,
      double y2,
      double x3,
      double y3,
      double tolSq,
      int depth) {
    double d1x = 3 * x1 - 2 * x0 - x3;
    double d1y = 3 * y1 - 2 * y0 - y3;
    double d2x = 3 * x2 - 2 * x3 - x0;
    double d2y = 3 * y2 - 2 * y3 - y0;
    double err = Math.max(d1x * d1x, d2x * d2x) + Math.max(d1y * d1y, d2y * d2y);
    if (depth >= MAX_DEPTH || err <= 16.0 * tolSq) {
      out.add(x3, y3);
      return;
    }
    double m01x = 0.5 * (x0 + x1);
    double m01y = 0.5 * (y0 + y1);
    double m12x = 0.5 * (x1 + x2);
    double m12y = 0.5 * (y1 + y2);
    double m23x = 0.5 * (x2 + x3);
    double m23y = 0.5 * (y2 + y3);
    double m012x = 0.5 * (m01x + m12x);
    double m012y = 0.5 * (m01y + m12y);
    double m123x = 0.5 * (m12x + m23x);
    double m123y = 0.5 * (m12y + m23y);
    double mx = 0.5 * (m012x + m123x);
    double my = 0.5 * (m012y + m123y);
    flattenCubic(out, x0, y0, m01x, m01y, m012x, m012y, mx, my, tolSq, depth + 1);
    flattenCubic(out, mx, my, m123x, m123y, m23x, m23y, x3, y3, tolSq, depth + 1);
  }

  // ---- Shape builders ----------------------------------------------------------------------

  static Path rect(double x, double y, double w, double h, double rx, double ry) {
    if (w <= 0 || h <= 0) {
      return new Path(new byte[0], new double[0]);
    }
    rx = Math.clamp(rx, 0, w * 0.5);
    ry = Math.clamp(ry, 0, h * 0.5);
    Builder b = new Builder();
    if (rx == 0 && ry == 0) {
      b.moveTo(x, y);
      b.lineTo(x + w, y);
      b.lineTo(x + w, y + h);
      b.lineTo(x, y + h);
      b.close();
    } else {
      double kx = rx * KAPPA;
      double ky = ry * KAPPA;
      b.moveTo(x + rx, y);
      b.lineTo(x + w - rx, y);
      b.cubicTo(x + w - rx + kx, y, x + w, y + ry - ky, x + w, y + ry);
      b.lineTo(x + w, y + h - ry);
      b.cubicTo(x + w, y + h - ry + ky, x + w - rx + kx, y + h, x + w - rx, y + h);
      b.lineTo(x + rx, y + h);
      b.cubicTo(x + rx - kx, y + h, x, y + h - ry + ky, x, y + h - ry);
      b.lineTo(x, y + ry);
      b.cubicTo(x, y + ry - ky, x + rx - kx, y, x + rx, y);
      b.close();
    }
    return b.build();
  }

  static Path ellipse(double cx, double cy, double rx, double ry) {
    if (rx <= 0 || ry <= 0) {
      return new Path(new byte[0], new double[0]);
    }
    double kx = rx * KAPPA;
    double ky = ry * KAPPA;
    Builder b = new Builder();
    b.moveTo(cx + rx, cy);
    b.cubicTo(cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry);
    b.cubicTo(cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy);
    b.cubicTo(cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry);
    b.cubicTo(cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy);
    b.close();
    return b.build();
  }

  static Path circle(double cx, double cy, double r) {
    return ellipse(cx, cy, r, r);
  }

  static Path line(double x1, double y1, double x2, double y2) {
    Builder b = new Builder();
    b.moveTo(x1, y1);
    b.lineTo(x2, y2);
    return b.build();
  }

  static Path poly(List<Double> pts, boolean close) {
    Builder b = new Builder();
    int count = pts.size() / 2;
    if (count == 0) {
      return b.build();
    }
    b.moveTo(pts.get(0), pts.get(1));
    for (int i = 1; i < count; i++) {
      b.lineTo(pts.get(i * 2), pts.get(i * 2 + 1));
    }
    if (close) {
      b.close();
    }
    return b.build();
  }

  // ---- SVG path `d` parser -----------------------------------------------------------------

  static Path parse(String d) {
    Builder b = new Builder();
    if (d == null || d.isBlank()) {
      return b.build();
    }
    Scanner s = new Scanner(d);
    double cx = 0;
    double cy = 0;
    double sx = 0;
    double sy = 0;
    double lastCtrlX = 0;
    double lastCtrlY = 0;
    char prevCmd = 0;
    char cmd = 0;
    while (s.skipSeparators()) {
      char ch = s.peek();
      if (isCommand(ch)) {
        cmd = s.nextChar();
      } else if (cmd == 0) {
        break;
      }
      boolean rel = Character.isLowerCase(cmd);
      char upper = Character.toUpperCase(cmd);
      switch (upper) {
        case 'M' -> {
          if (!s.hasNumber()) {
            return b.build();
          }
          double x = s.readNumber();
          double y = s.readNumber();
          if (rel) {
            x += cx;
            y += cy;
          }
          b.moveTo(x, y);
          cx = sx = x;
          cy = sy = y;
          prevCmd = upper;
          // Implicit subsequent pairs are LineTo.
          cmd = rel ? 'l' : 'L';
        }
        case 'L' -> {
          if (!s.hasNumber()) {
            return b.build();
          }
          double x = s.readNumber();
          double y = s.readNumber();
          if (rel) {
            x += cx;
            y += cy;
          }
          b.lineTo(x, y);
          cx = x;
          cy = y;
          prevCmd = upper;
        }
        case 'H' -> {
          if (!s.hasNumber()) {
            return b.build();
          }
          double x = s.readNumber();
          if (rel) {
            x += cx;
          }
          b.lineTo(x, cy);
          cx = x;
          prevCmd = upper;
        }
        case 'V' -> {
          if (!s.hasNumber()) {
            return b.build();
          }
          double y = s.readNumber();
          if (rel) {
            y += cy;
          }
          b.lineTo(cx, y);
          cy = y;
          prevCmd = upper;
        }
        case 'C' -> {
          if (!s.hasNumber()) {
            return b.build();
          }
          double x1 = s.readNumber();
          double y1 = s.readNumber();
          double x2 = s.readNumber();
          double y2 = s.readNumber();
          double x = s.readNumber();
          double y = s.readNumber();
          if (rel) {
            x1 += cx;
            y1 += cy;
            x2 += cx;
            y2 += cy;
            x += cx;
            y += cy;
          }
          b.cubicTo(x1, y1, x2, y2, x, y);
          lastCtrlX = x2;
          lastCtrlY = y2;
          cx = x;
          cy = y;
          prevCmd = upper;
        }
        case 'S' -> {
          if (!s.hasNumber()) {
            return b.build();
          }
          double x1 = (prevCmd == 'C' || prevCmd == 'S') ? 2 * cx - lastCtrlX : cx;
          double y1 = (prevCmd == 'C' || prevCmd == 'S') ? 2 * cy - lastCtrlY : cy;
          double x2 = s.readNumber();
          double y2 = s.readNumber();
          double x = s.readNumber();
          double y = s.readNumber();
          if (rel) {
            x2 += cx;
            y2 += cy;
            x += cx;
            y += cy;
          }
          b.cubicTo(x1, y1, x2, y2, x, y);
          lastCtrlX = x2;
          lastCtrlY = y2;
          cx = x;
          cy = y;
          prevCmd = upper;
        }
        case 'Q' -> {
          if (!s.hasNumber()) {
            return b.build();
          }
          double x1 = s.readNumber();
          double y1 = s.readNumber();
          double x = s.readNumber();
          double y = s.readNumber();
          if (rel) {
            x1 += cx;
            y1 += cy;
            x += cx;
            y += cy;
          }
          b.quadTo(x1, y1, x, y);
          lastCtrlX = x1;
          lastCtrlY = y1;
          cx = x;
          cy = y;
          prevCmd = upper;
        }
        case 'T' -> {
          if (!s.hasNumber()) {
            return b.build();
          }
          double x1 = (prevCmd == 'Q' || prevCmd == 'T') ? 2 * cx - lastCtrlX : cx;
          double y1 = (prevCmd == 'Q' || prevCmd == 'T') ? 2 * cy - lastCtrlY : cy;
          double x = s.readNumber();
          double y = s.readNumber();
          if (rel) {
            x += cx;
            y += cy;
          }
          b.quadTo(x1, y1, x, y);
          lastCtrlX = x1;
          lastCtrlY = y1;
          cx = x;
          cy = y;
          prevCmd = upper;
        }
        case 'A' -> {
          if (!s.hasNumber()) {
            return b.build();
          }
          double rx = s.readNumber();
          double ry = s.readNumber();
          double rotation = s.readNumber();
          boolean largeArc = s.readFlag();
          boolean sweep = s.readFlag();
          double x = s.readNumber();
          double y = s.readNumber();
          if (rel) {
            x += cx;
            y += cy;
          }
          arcToCubics(b, cx, cy, rx, ry, rotation, largeArc, sweep, x, y);
          cx = x;
          cy = y;
          prevCmd = upper;
        }
        case 'Z' -> {
          b.close();
          cx = sx;
          cy = sy;
          prevCmd = upper;
          cmd = 0;
        }
        default -> {
          return b.build();
        }
      }
    }
    return b.build();
  }

  /**
   * Converts an SVG elliptical arc (per SVG 1.1 Implementation Notes F.6.5 and F.6.6) into cubic
   * Bézier segments of at most 90 degrees each.
   */
  private static void arcToCubics(
      Builder b,
      double x1,
      double y1,
      double rxIn,
      double ryIn,
      double angleDeg,
      boolean largeArc,
      boolean sweep,
      double x2,
      double y2) {
    if (x1 == x2 && y1 == y2) {
      return;
    }
    double rx = Math.abs(rxIn);
    double ry = Math.abs(ryIn);
    if (rx == 0 || ry == 0) {
      b.lineTo(x2, y2);
      return;
    }
    double phi = Math.toRadians(angleDeg);
    double cosPhi = Math.cos(phi);
    double sinPhi = Math.sin(phi);

    double dx2 = (x1 - x2) * 0.5;
    double dy2 = (y1 - y2) * 0.5;
    double x1p = cosPhi * dx2 + sinPhi * dy2;
    double y1p = -sinPhi * dx2 + cosPhi * dy2;

    double rxSq = rx * rx;
    double rySq = ry * ry;
    double x1pSq = x1p * x1p;
    double y1pSq = y1p * y1p;

    double lambda = x1pSq / rxSq + y1pSq / rySq;
    if (lambda > 1.0) {
      double scale = Math.sqrt(lambda);
      rx *= scale;
      ry *= scale;
      rxSq = rx * rx;
      rySq = ry * ry;
    }

    double num = Math.max(0.0, rxSq * rySq - rxSq * y1pSq - rySq * x1pSq);
    double den = rxSq * y1pSq + rySq * x1pSq;
    double factor = den == 0 ? 0 : Math.sqrt(num / den);
    if (largeArc == sweep) {
      factor = -factor;
    }
    double cxp = factor * rx * y1p / ry;
    double cyp = -factor * ry * x1p / rx;

    double cx = cosPhi * cxp - sinPhi * cyp + (x1 + x2) * 0.5;
    double cy = sinPhi * cxp + cosPhi * cyp + (y1 + y2) * 0.5;

    double ux = (x1p - cxp) / rx;
    double uy = (y1p - cyp) / ry;
    double vx = (-x1p - cxp) / rx;
    double vy = (-y1p - cyp) / ry;

    double theta1 = vectorAngle(1, 0, ux, uy);
    double dTheta = vectorAngle(ux, uy, vx, vy);
    if (!sweep && dTheta > 0) {
      dTheta -= 2 * Math.PI;
    } else if (sweep && dTheta < 0) {
      dTheta += 2 * Math.PI;
    }

    int segments = Math.max(1, (int) Math.ceil(Math.abs(dTheta) / (Math.PI * 0.5)));
    double step = dTheta / segments;
    double alpha = (4.0 / 3.0) * Math.tan(step * 0.25);

    double t1 = theta1;
    double cos1 = Math.cos(t1);
    double sin1 = Math.sin(t1);
    for (int i = 0; i < segments; i++) {
      double t2 = t1 + step;
      double cos2 = Math.cos(t2);
      double sin2 = Math.sin(t2);

      double p1x = cos1 - alpha * sin1;
      double p1y = sin1 + alpha * cos1;
      double p2x = cos2 + alpha * sin2;
      double p2y = sin2 - alpha * cos2;

      double bx1 = cx + cosPhi * rx * p1x - sinPhi * ry * p1y;
      double by1 = cy + sinPhi * rx * p1x + cosPhi * ry * p1y;
      double bx2 = cx + cosPhi * rx * p2x - sinPhi * ry * p2y;
      double by2 = cy + sinPhi * rx * p2x + cosPhi * ry * p2y;
      double ex = (i == segments - 1) ? x2 : cx + cosPhi * rx * cos2 - sinPhi * ry * sin2;
      double ey = (i == segments - 1) ? y2 : cy + sinPhi * rx * cos2 + cosPhi * ry * sin2;

      b.cubicTo(bx1, by1, bx2, by2, ex, ey);
      t1 = t2;
      cos1 = cos2;
      sin1 = sin2;
    }
  }

  private static double vectorAngle(double ax, double ay, double bx, double by) {
    double dot = ax * bx + ay * by;
    double len = Math.hypot(ax, ay) * Math.hypot(bx, by);
    double cos = len == 0 ? 1 : Math.clamp(dot / len, -1.0, 1.0);
    double angle = Math.acos(cos);
    return (ax * by - ay * bx) < 0 ? -angle : angle;
  }

  private static boolean isCommand(char c) {
    return switch (c) {
      case 'M',
          'm',
          'L',
          'l',
          'H',
          'h',
          'V',
          'v',
          'C',
          'c',
          'S',
          's',
          'Q',
          'q',
          'T',
          't',
          'A',
          'a',
          'Z',
          'z' -> true;
      default -> false;
    };
  }

  private static final class Scanner {
    private final String s;
    private int pos;

    Scanner(String s) {
      this.s = s;
    }

    boolean skipSeparators() {
      while (pos < s.length()) {
        char c = s.charAt(pos);
        if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == ',') {
          pos++;
        } else {
          return true;
        }
      }
      return false;
    }

    char peek() {
      return s.charAt(pos);
    }

    char nextChar() {
      return s.charAt(pos++);
    }

    boolean hasNumber() {
      if (!skipSeparators()) {
        return false;
      }
      char c = s.charAt(pos);
      return (c >= '0' && c <= '9') || c == '+' || c == '-' || c == '.';
    }

    boolean readFlag() {
      if (!skipSeparators()) {
        return false;
      }
      char c = s.charAt(pos++);
      return c == '1';
    }

    double readNumber() {
      if (!skipSeparators()) {
        return 0;
      }
      int start = pos;
      if (pos < s.length() && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) {
        pos++;
      }
      boolean dot = false;
      while (pos < s.length()) {
        char c = s.charAt(pos);
        if (c >= '0' && c <= '9') {
          pos++;
        } else if (c == '.' && !dot) {
          dot = true;
          pos++;
        } else {
          break;
        }
      }
      if (pos < s.length() && (s.charAt(pos) == 'e' || s.charAt(pos) == 'E')) {
        int exp = pos + 1;
        if (exp < s.length() && (s.charAt(exp) == '+' || s.charAt(exp) == '-')) {
          exp++;
        }
        int digits = exp;
        while (exp < s.length() && s.charAt(exp) >= '0' && s.charAt(exp) <= '9') {
          exp++;
        }
        if (exp > digits) {
          pos = exp;
        }
      }
      if (pos == start) {
        return 0;
      }
      try {
        double v = Double.parseDouble(s.substring(start, pos));
        return Double.isFinite(v) ? v : 0;
      } catch (NumberFormatException _) {
        return 0;
      }
    }
  }

  private static final class Builder {
    private byte[] ops = new byte[16];
    private int opCount;
    private double[] coords = new double[32];
    private int coordCount;

    void moveTo(double x, double y) {
      addOp(MOVE);
      addCoords(x, y);
    }

    void lineTo(double x, double y) {
      addOp(LINE);
      addCoords(x, y);
    }

    void quadTo(double x1, double y1, double x, double y) {
      addOp(QUAD);
      addCoords(x1, y1, x, y);
    }

    void cubicTo(double x1, double y1, double x2, double y2, double x, double y) {
      addOp(CUBIC);
      addCoords(x1, y1, x2, y2, x, y);
    }

    void close() {
      addOp(CLOSE);
    }

    Path build() {
      return new Path(Arrays.copyOf(ops, opCount), Arrays.copyOf(coords, coordCount));
    }

    private void addOp(byte op) {
      if (opCount == ops.length) {
        ops = Arrays.copyOf(ops, ops.length * 2);
      }
      ops[opCount++] = op;
    }

    private void addCoords(double... values) {
      if (coordCount + values.length > coords.length) {
        coords = Arrays.copyOf(coords, Math.max(coords.length * 2, coordCount + values.length));
      }
      System.arraycopy(values, 0, coords, coordCount, values.length);
      coordCount += values.length;
    }
  }

  static final class DoubleList {
    private double[] data = new double[32];
    private int size;

    void add(double x, double y) {
      if (size + 2 > data.length) {
        data = Arrays.copyOf(data, data.length * 2);
      }
      data[size++] = x;
      data[size++] = y;
    }

    int size() {
      return size;
    }

    double[] toArray() {
      return Arrays.copyOf(data, size);
    }
  }
}
