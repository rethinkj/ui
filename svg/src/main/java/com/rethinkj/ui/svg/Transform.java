package com.rethinkj.ui.svg;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A 2D affine transform mapping {@code (x, y)} to {@code (a*x + c*y + e, b*x + d*y + f)},
 * matching SVG's {@code matrix(a, b, c, d, e, f)} convention.
 */
record Transform(double a, double b, double c, double d, double e, double f) {

  static final Transform IDENTITY = new Transform(1, 0, 0, 1, 0, 0);

  double x(double px, double py) {
    return a * px + c * py + e;
  }

  double y(double px, double py) {
    return b * px + d * py + f;
  }

  /** Composes {@code this * other}: applies {@code other} first, then {@code this}. */
  Transform multiply(Transform o) {
    return new Transform(
        a * o.a + c * o.b,
        b * o.a + d * o.b,
        a * o.c + c * o.d,
        b * o.c + d * o.d,
        a * o.e + c * o.f + e,
        b * o.e + d * o.f + f);
  }

  /** Approximate upper bound on axis scaling factor, for choosing curve flattening tolerance. */
  double maxScale() {
    double sx = Math.hypot(a, b);
    double sy = Math.hypot(c, d);
    return Math.max(sx, sy);
  }

  /** Returns the inverse transform, or null if singular. */
  Transform invert() {
    double det = a * d - b * c;
    if (Math.abs(det) < 1e-12) {
      return null;
    }
    double inv = 1.0 / det;
    return new Transform(
        d * inv, -b * inv, -c * inv, a * inv, (c * f - d * e) * inv, (b * e - a * f) * inv);
  }

  static Transform translate(double tx, double ty) {
    return new Transform(1, 0, 0, 1, tx, ty);
  }

  static Transform scale(double sx, double sy) {
    return new Transform(sx, 0, 0, sy, 0, 0);
  }

  static Transform rotate(double degrees) {
    double rad = Math.toRadians(degrees);
    double cos = Math.cos(rad);
    double sin = Math.sin(rad);
    return new Transform(cos, sin, -sin, cos, 0, 0);
  }

  static Transform rotate(double degrees, double cx, double cy) {
    return translate(cx, cy).multiply(rotate(degrees)).multiply(translate(-cx, -cy));
  }

  static Transform skewX(double degrees) {
    return new Transform(1, 0, Math.tan(Math.toRadians(degrees)), 1, 0, 0);
  }

  static Transform skewY(double degrees) {
    return new Transform(1, Math.tan(Math.toRadians(degrees)), 0, 1, 0, 0);
  }

  /** Parses an SVG {@code transform} attribute value (one or more functions chained left to right). */
  static Transform parse(String text) {
    if (text == null || text.isBlank()) {
      return IDENTITY;
    }
    Transform result = IDENTITY;
    int pos = 0;
    int len = text.length();
    while (pos < len) {
      while (pos < len && isSep(text.charAt(pos))) {
        pos++;
      }
      if (pos >= len) {
        break;
      }
      int nameStart = pos;
      while (pos < len && Character.isLetter(text.charAt(pos))) {
        pos++;
      }
      String fn = text.substring(nameStart, pos).toLowerCase(Locale.ROOT);
      while (pos < len && Character.isWhitespace(text.charAt(pos))) {
        pos++;
      }
      if (pos >= len || text.charAt(pos) != '(') {
        break;
      }
      int close = text.indexOf(')', pos + 1);
      if (close < 0) {
        break;
      }
      List<Double> args = parseNumbers(text.substring(pos + 1, close));
      pos = close + 1;
      Transform next = switch (fn) {
        case "matrix" ->
          args.size() >= 6
              ? new Transform(
                  args.get(0), args.get(1), args.get(2), args.get(3), args.get(4), args.get(5))
              : IDENTITY;
        case "translate" ->
          args.size() >= 2
              ? translate(args.get(0), args.get(1))
              : args.size() == 1 ? translate(args.get(0), 0) : IDENTITY;
        case "scale" ->
          args.size() >= 2
              ? scale(args.get(0), args.get(1))
              : args.size() == 1 ? scale(args.get(0), args.get(0)) : IDENTITY;
        case "rotate" ->
          args.size() >= 3
              ? rotate(args.get(0), args.get(1), args.get(2))
              : args.size() >= 1 ? rotate(args.get(0)) : IDENTITY;
        case "skewx" -> args.size() >= 1 ? skewX(args.get(0)) : IDENTITY;
        case "skewy" -> args.size() >= 1 ? skewY(args.get(0)) : IDENTITY;
        default -> IDENTITY;
      };
      result = result.multiply(next);
    }
    return result;
  }

  static List<Double> parseNumbers(String text) {
    List<Double> out = new ArrayList<>();
    int pos = 0;
    int len = text.length();
    while (pos < len) {
      while (pos < len && isSep(text.charAt(pos))) {
        pos++;
      }
      if (pos >= len) {
        break;
      }
      int start = pos;
      if (text.charAt(pos) == '+' || text.charAt(pos) == '-') {
        pos++;
      }
      boolean dot = false;
      while (pos < len) {
        char ch = text.charAt(pos);
        if (ch >= '0' && ch <= '9') {
          pos++;
        } else if (ch == '.' && !dot) {
          dot = true;
          pos++;
        } else {
          break;
        }
      }
      if (pos < len && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
        int expPos = pos + 1;
        if (expPos < len && (text.charAt(expPos) == '+' || text.charAt(expPos) == '-')) {
          expPos++;
        }
        int digits = expPos;
        while (expPos < len && text.charAt(expPos) >= '0' && text.charAt(expPos) <= '9') {
          expPos++;
        }
        if (expPos > digits) {
          pos = expPos;
        }
      }
      if (pos == start) {
        pos++;
        continue;
      }
      try {
        double v = Double.parseDouble(text.substring(start, pos));
        if (Double.isFinite(v)) {
          out.add(v);
        }
      } catch (NumberFormatException ignored) {
        // skip malformed token
      }
    }
    return out;
  }

  private static boolean isSep(char c) {
    return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == ',';
  }
}
