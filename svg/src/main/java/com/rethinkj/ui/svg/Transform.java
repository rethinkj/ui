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

  static Transform skew(double xDegrees, double yDegrees) {
    return new Transform(
        1, Math.tan(Math.toRadians(yDegrees)), Math.tan(Math.toRadians(xDegrees)), 1, 0, 0);
  }

  private record Arg(double value, String unit) {}

  /** Parses an SVG or CSS {@code transform} value (one or more functions chained left to right). */
  // shortcut: only px/unitless lengths and 2D functions are supported (no %, em/other length units
  // in translate, no 3D functions, and no transform-origin/transform-box beyond SVG's 0 0 /
  // view-box default); pass viewport and element bounds into parse if SVGs need them.
  static Transform parse(String text) {
    if (text == null || text.isBlank() || text.trim().equalsIgnoreCase("none")) {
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
      while (pos < len && Character.isLetterOrDigit(text.charAt(pos))) {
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
      List<Arg> args = parseArgs(text.substring(pos + 1, close));
      pos = close + 1;
      result = result.multiply(parseFunction(fn, args));
    }
    return result;
  }

  private static Transform parseFunction(String fn, List<Arg> args) {
    int n = args.size();
    double[] v = new double[n];
    for (int i = 0; i < n; i++) {
      Arg arg = args.get(i);
      v[i] = switch (fn) {
        case "rotate" -> i == 0 ? toDegrees(arg) : toLength(arg);
        case "skew", "skewx", "skewy" -> toDegrees(arg);
        case "translate", "translatex", "translatey" -> toLength(arg);
        default -> arg.unit().isEmpty() ? arg.value() : Double.NaN;
      };
      if (!Double.isFinite(v[i])) {
        return IDENTITY;
      }
    }
    return switch (fn) {
      case "matrix" -> n == 6 ? new Transform(v[0], v[1], v[2], v[3], v[4], v[5]) : IDENTITY;
      case "translate" -> n == 1 || n == 2 ? translate(v[0], n == 2 ? v[1] : 0) : IDENTITY;
      case "translatex" -> n == 1 ? translate(v[0], 0) : IDENTITY;
      case "translatey" -> n == 1 ? translate(0, v[0]) : IDENTITY;
      case "scale" -> n == 1 || n == 2 ? scale(v[0], v[n - 1]) : IDENTITY;
      case "scalex" -> n == 1 ? scale(v[0], 1) : IDENTITY;
      case "scaley" -> n == 1 ? scale(1, v[0]) : IDENTITY;
      case "rotate" -> n == 1 ? rotate(v[0]) : n == 3 ? rotate(v[0], v[1], v[2]) : IDENTITY;
      case "skew" -> n == 1 || n == 2 ? skew(v[0], n == 2 ? v[1] : 0) : IDENTITY;
      case "skewx" -> n == 1 ? skew(v[0], 0) : IDENTITY;
      case "skewy" -> n == 1 ? skew(0, v[0]) : IDENTITY;
      default -> IDENTITY;
    };
  }

  private static double toDegrees(Arg arg) {
    return switch (arg.unit()) {
      case "", "deg" -> arg.value();
      case "rad" -> Math.toDegrees(arg.value());
      case "grad" -> arg.value() * 0.9;
      case "turn" -> arg.value() * 360.0;
      default -> Double.NaN;
    };
  }

  private static double toLength(Arg arg) {
    return arg.unit().isEmpty() || arg.unit().equals("px") ? arg.value() : Double.NaN;
  }

  private static List<Arg> parseArgs(String text) {
    List<Arg> out = new ArrayList<>();
    int pos = 0;
    int len = text.length();
    while (pos < len) {
      while (pos < len && isSep(text.charAt(pos))) {
        pos++;
      }
      if (pos >= len) {
        break;
      }
      int numEnd = scanNumber(text, pos);
      if (numEnd == pos) {
        return List.of();
      }
      double v;
      try {
        v = Double.parseDouble(text.substring(pos, numEnd));
      } catch (NumberFormatException _) {
        return List.of();
      }
      if (!Double.isFinite(v)) {
        return List.of();
      }
      pos = numEnd;
      int unitStart = pos;
      while (pos < len && (Character.isLetter(text.charAt(pos)) || text.charAt(pos) == '%')) {
        pos++;
      }
      out.add(new Arg(v, text.substring(unitStart, pos).toLowerCase(Locale.ROOT)));
    }
    return out;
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
      int numEnd = scanNumber(text, pos);
      if (numEnd == pos) {
        pos++;
        continue;
      }
      try {
        double v = Double.parseDouble(text.substring(pos, numEnd));
        if (Double.isFinite(v)) {
          out.add(v);
        }
      } catch (NumberFormatException _) {
        // skip malformed token
      }
      pos = numEnd;
    }
    return out;
  }

  private static int scanNumber(String text, int start) {
    int pos = start;
    int len = text.length();
    if (pos < len && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) {
      pos++;
    }
    boolean dot = false;
    boolean hasDigit = false;
    while (pos < len) {
      char ch = text.charAt(pos);
      if (ch >= '0' && ch <= '9') {
        hasDigit = true;
        pos++;
      } else if (ch == '.' && !dot) {
        dot = true;
        pos++;
      } else {
        break;
      }
    }
    if (!hasDigit) {
      return start;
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
    return pos;
  }

  private static boolean isSep(char c) {
    return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == ',';
  }
}
