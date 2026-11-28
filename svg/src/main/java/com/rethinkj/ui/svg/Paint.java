package com.rethinkj.ui.svg;

import com.rethinkj.ui.Colors;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** SVG fill and stroke paints: none, currentColor, solid colors, and linear/radial gradients. */
sealed interface Paint {

  enum Spread {
    PAD,
    REFLECT,
    REPEAT
  }

  record None() implements Paint {}

  record CurrentColor() implements Paint {}

  record Solid(int argb) implements Paint {}

  record Stop(double offset, int argb, boolean currentColor, double opacity) {}

  record LinearGradient(
      double x1,
      double y1,
      double x2,
      double y2,
      boolean userSpace,
      Transform transform,
      Spread spread,
      List<Stop> stops)
      implements Paint {

    @Override
    public boolean usesCurrentColor() {
      for (Stop stop : stops) {
        if (stop.currentColor()) {
          return true;
        }
      }
      return false;
    }
  }

  record RadialGradient(
      double cx,
      double cy,
      double r,
      double fx,
      double fy,
      boolean userSpace,
      Transform transform,
      Spread spread,
      List<Stop> stops)
      implements Paint {

    @Override
    public boolean usesCurrentColor() {
      for (Stop stop : stops) {
        if (stop.currentColor()) {
          return true;
        }
      }
      return false;
    }
  }

  None NONE = new None();
  CurrentColor CURRENT_COLOR = new CurrentColor();
  Solid BLACK = new Solid(Colors.BLACK);

  default boolean isNone() {
    return this instanceof None;
  }

  default boolean usesCurrentColor() {
    return switch (this) {
      case CurrentColor _ -> true;
      case LinearGradient g -> g.usesCurrentColor();
      case RadialGradient g -> g.usesCurrentColor();
      case None _, Solid _ -> false;
    };
  }

  /** Parses an SVG paint value: {@code none}, {@code currentColor}, {@code url(#id)}, or a color. */
  static Paint parse(String value, Map<String, Paint> defs) {
    if (value == null) {
      return null;
    }
    String s = value.trim();
    if (s.isEmpty() || s.equalsIgnoreCase("inherit")) {
      return null;
    }
    if (s.equalsIgnoreCase("none")) {
      return NONE;
    }
    if (s.equalsIgnoreCase("currentcolor")) {
      return CURRENT_COLOR;
    }
    if (s.regionMatches(true, 0, "url(", 0, 4)) {
      int close = s.indexOf(')');
      if (close > 4) {
        String ref = s.substring(4, close).trim();
        if ((ref.startsWith("\"") && ref.endsWith("\""))
            || (ref.startsWith("'") && ref.endsWith("'"))) {
          ref = ref.substring(1, ref.length() - 1).trim();
        }
        if (ref.startsWith("#")) {
          Paint found = defs.get(ref.substring(1));
          if (found != null) {
            return found;
          }
        }
        String fallback = s.substring(close + 1).trim();
        if (!fallback.isEmpty()) {
          return parse(fallback, defs);
        }
      }
      return NONE;
    }
    Integer color = parseColor(s);
    return color != null ? new Solid(color) : null;
  }

  /** Parses a CSS/SVG color string to 0xAARRGGBB, or null if unrecognized. */
  static Integer parseColor(String value) {
    if (value == null) {
      return null;
    }
    String s = value.trim().toLowerCase(Locale.ROOT);
    if (s.isEmpty()) {
      return null;
    }
    if (s.equals("transparent")) {
      return Colors.TRANSPARENT;
    }
    if (s.startsWith("#")) {
      return parseHex(s.substring(1));
    }
    if (s.startsWith("rgb(") || s.startsWith("rgba(")) {
      return parseRgb(s);
    }
    return NAMED.get(s);
  }

  private static Integer parseHex(String h) {
    try {
      return switch (h.length()) {
        case 3 -> {
          int r = Integer.parseInt(h.substring(0, 1), 16) * 17;
          int g = Integer.parseInt(h.substring(1, 2), 16) * 17;
          int b = Integer.parseInt(h.substring(2, 3), 16) * 17;
          yield 0xFF000000 | r << 16 | g << 8 | b;
        }
        case 4 -> {
          int r = Integer.parseInt(h.substring(0, 1), 16) * 17;
          int g = Integer.parseInt(h.substring(1, 2), 16) * 17;
          int b = Integer.parseInt(h.substring(2, 3), 16) * 17;
          int a = Integer.parseInt(h.substring(3, 4), 16) * 17;
          yield a << 24 | r << 16 | g << 8 | b;
        }
        case 6 -> 0xFF000000 | Integer.parseInt(h, 16);
        case 8 -> {
          int rgb = Integer.parseInt(h.substring(0, 6), 16);
          int a = Integer.parseInt(h.substring(6, 8), 16);
          yield a << 24 | rgb;
        }
        default -> null;
      };
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static Integer parseRgb(String s) {
    int open = s.indexOf('(');
    int close = s.lastIndexOf(')');
    if (open < 0 || close <= open) {
      return null;
    }
    String inner =
        s.substring(open + 1, close).replace('/', ' ').replace(',', ' ').trim();
    String[] parts = inner.split("\\s+");
    if (parts.length < 3) {
      return null;
    }
    try {
      int r = parseChannel(parts[0]);
      int g = parseChannel(parts[1]);
      int b = parseChannel(parts[2]);
      int a = parts.length >= 4 ? parseAlpha(parts[3]) : 255;
      return a << 24 | r << 16 | g << 8 | b;
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static int parseChannel(String token) {
    if (token.endsWith("%")) {
      double pct = Double.parseDouble(token.substring(0, token.length() - 1));
      return (int) Math.clamp(Math.round(pct * 2.55), 0, 255);
    }
    return (int) Math.clamp(Math.round(Double.parseDouble(token)), 0, 255);
  }

  private static int parseAlpha(String token) {
    if (token.endsWith("%")) {
      double pct = Double.parseDouble(token.substring(0, token.length() - 1));
      return (int) Math.clamp(Math.round(pct * 2.55), 0, 255);
    }
    return (int) Math.clamp(Math.round(Double.parseDouble(token) * 255.0), 0, 255);
  }

  /** Standard SVG 1.1 / CSS named colors. */
  Map<String, Integer> NAMED = Map.ofEntries(
      Map.entry("aliceblue", 0xFFF0F8FF),
      Map.entry("antiquewhite", 0xFFFAEBD7),
      Map.entry("aqua", 0xFF00FFFF),
      Map.entry("aquamarine", 0xFF7FFFD4),
      Map.entry("azure", 0xFFF0FFFF),
      Map.entry("beige", 0xFFF5F5DC),
      Map.entry("bisque", 0xFFFFE4C4),
      Map.entry("black", 0xFF000000),
      Map.entry("blanchedalmond", 0xFFFFEBCD),
      Map.entry("blue", 0xFF0000FF),
      Map.entry("blueviolet", 0xFF8A2BE2),
      Map.entry("brown", 0xFFA52A2A),
      Map.entry("burlywood", 0xFFDEB887),
      Map.entry("cadetblue", 0xFF5F9EA0),
      Map.entry("chartreuse", 0xFF7FFF00),
      Map.entry("chocolate", 0xFFD2691E),
      Map.entry("coral", 0xFFFF7F50),
      Map.entry("cornflowerblue", 0xFF6495ED),
      Map.entry("cornsilk", 0xFFFFF8DC),
      Map.entry("crimson", 0xFFDC143C),
      Map.entry("cyan", 0xFF00FFFF),
      Map.entry("darkblue", 0xFF00008B),
      Map.entry("darkcyan", 0xFF008B8B),
      Map.entry("darkgoldenrod", 0xFFB8860B),
      Map.entry("darkgray", 0xFFA9A9A9),
      Map.entry("darkgreen", 0xFF006400),
      Map.entry("darkgrey", 0xFFA9A9A9),
      Map.entry("darkkhaki", 0xFFBDB76B),
      Map.entry("darkmagenta", 0xFF8B008B),
      Map.entry("darkolivegreen", 0xFF556B2F),
      Map.entry("darkorange", 0xFFFF8C00),
      Map.entry("darkorchid", 0xFF9932CC),
      Map.entry("darkred", 0xFF8B0000),
      Map.entry("darksalmon", 0xFFE9967A),
      Map.entry("darkseagreen", 0xFF8FBC8F),
      Map.entry("darkslateblue", 0xFF483D8B),
      Map.entry("darkslategray", 0xFF2F4F4F),
      Map.entry("darkslategrey", 0xFF2F4F4F),
      Map.entry("darkturquoise", 0xFF00CED1),
      Map.entry("darkviolet", 0xFF9400D3),
      Map.entry("deeppink", 0xFFFF1493),
      Map.entry("deepskyblue", 0xFF00BFFF),
      Map.entry("dimgray", 0xFF696969),
      Map.entry("dimgrey", 0xFF696969),
      Map.entry("dodgerblue", 0xFF1E90FF),
      Map.entry("firebrick", 0xFFB22222),
      Map.entry("floralwhite", 0xFFFFFAF0),
      Map.entry("forestgreen", 0xFF228B22),
      Map.entry("fuchsia", 0xFFFF00FF),
      Map.entry("gainsboro", 0xFFDCDCDC),
      Map.entry("ghostwhite", 0xFFF8F8FF),
      Map.entry("gold", 0xFFFFD700),
      Map.entry("goldenrod", 0xFFDAA520),
      Map.entry("gray", 0xFF808080),
      Map.entry("green", 0xFF008000),
      Map.entry("greenyellow", 0xFFADFF2F),
      Map.entry("grey", 0xFF808080),
      Map.entry("honeydew", 0xFFF0FFF0),
      Map.entry("hotpink", 0xFFFF69B4),
      Map.entry("indianred", 0xFFCD5C5C),
      Map.entry("indigo", 0xFF4B0082),
      Map.entry("ivory", 0xFFFFFFF0),
      Map.entry("khaki", 0xFFF0E68C),
      Map.entry("lavender", 0xFFE6E6FA),
      Map.entry("lavenderblush", 0xFFFFF0F5),
      Map.entry("lawngreen", 0xFF7CFC00),
      Map.entry("lemonchiffon", 0xFFFFFACD),
      Map.entry("lightblue", 0xFFADD8E6),
      Map.entry("lightcoral", 0xFFF08080),
      Map.entry("lightcyan", 0xFFE0FFFF),
      Map.entry("lightgoldenrodyellow", 0xFFFAFAD2),
      Map.entry("lightgray", 0xFFD3D3D3),
      Map.entry("lightgreen", 0xFF90EE90),
      Map.entry("lightgrey", 0xFFD3D3D3),
      Map.entry("lightpink", 0xFFFFB6C1),
      Map.entry("lightsalmon", 0xFFFFA07A),
      Map.entry("lightseagreen", 0xFF20B2AA),
      Map.entry("lightskyblue", 0xFF87CEFA),
      Map.entry("lightslategray", 0xFF778899),
      Map.entry("lightslategrey", 0xFF778899),
      Map.entry("lightsteelblue", 0xFFB0C4DE),
      Map.entry("lightyellow", 0xFFFFFFE0),
      Map.entry("lime", 0xFF00FF00),
      Map.entry("limegreen", 0xFF32CD32),
      Map.entry("linen", 0xFFFAF0E6),
      Map.entry("magenta", 0xFFFF00FF),
      Map.entry("maroon", 0xFF800000),
      Map.entry("mediumaquamarine", 0xFF66CDAA),
      Map.entry("mediumblue", 0xFF0000CD),
      Map.entry("mediumorchid", 0xFFBA55D3),
      Map.entry("mediumpurple", 0xFF9370DB),
      Map.entry("mediumseagreen", 0xFF3CB371),
      Map.entry("mediumslateblue", 0xFF7B68EE),
      Map.entry("mediumspringgreen", 0xFF00FA9A),
      Map.entry("mediumturquoise", 0xFF48D1CC),
      Map.entry("mediumvioletred", 0xFFC71585),
      Map.entry("midnightblue", 0xFF191970),
      Map.entry("mintcream", 0xFFF5FFFA),
      Map.entry("mistyrose", 0xFFFFE4E1),
      Map.entry("moccasin", 0xFFFFE4B5),
      Map.entry("navajowhite", 0xFFFFDEAD),
      Map.entry("navy", 0xFF000080),
      Map.entry("oldlace", 0xFFFDF5E6),
      Map.entry("olive", 0xFF808000),
      Map.entry("olivedrab", 0xFF6B8E23),
      Map.entry("orange", 0xFFFFA500),
      Map.entry("orangered", 0xFFFF4500),
      Map.entry("orchid", 0xFFDA70D6),
      Map.entry("palegoldenrod", 0xFFEEE8AA),
      Map.entry("palegreen", 0xFF98FB98),
      Map.entry("paleturquoise", 0xFFAFEEEE),
      Map.entry("palevioletred", 0xFFDB7093),
      Map.entry("papayawhip", 0xFFFFEFD5),
      Map.entry("peachpuff", 0xFFFFDAB9),
      Map.entry("peru", 0xFFCD853F),
      Map.entry("pink", 0xFFFFC0CB),
      Map.entry("plum", 0xFFDDA0DD),
      Map.entry("powderblue", 0xFFB0E0E6),
      Map.entry("purple", 0xFF800080),
      Map.entry("rebeccapurple", 0xFF663399),
      Map.entry("red", 0xFFFF0000),
      Map.entry("rosybrown", 0xFFBC8F8F),
      Map.entry("royalblue", 0xFF4169E1),
      Map.entry("saddlebrown", 0xFF8B4513),
      Map.entry("salmon", 0xFFFA8072),
      Map.entry("sandybrown", 0xFFF4A460),
      Map.entry("seagreen", 0xFF2E8B57),
      Map.entry("seashell", 0xFFFFF5EE),
      Map.entry("sienna", 0xFFA0522D),
      Map.entry("silver", 0xFFC0C0C0),
      Map.entry("skyblue", 0xFF87CEEB),
      Map.entry("slateblue", 0xFF6A5ACD),
      Map.entry("slategray", 0xFF708090),
      Map.entry("slategrey", 0xFF708090),
      Map.entry("snow", 0xFFFFFAFA),
      Map.entry("springgreen", 0xFF00FF7F),
      Map.entry("steelblue", 0xFF4682B4),
      Map.entry("tan", 0xFFD2B48C),
      Map.entry("teal", 0xFF008080),
      Map.entry("thistle", 0xFFD8BFD8),
      Map.entry("tomato", 0xFFFF6347),
      Map.entry("turquoise", 0xFF40E0D0),
      Map.entry("violet", 0xFFEE82EE),
      Map.entry("wheat", 0xFFF5DEB3),
      Map.entry("white", 0xFFFFFFFF),
      Map.entry("whitesmoke", 0xFFF5F5F5),
      Map.entry("yellow", 0xFFFFFF00),
      Map.entry("yellowgreen", 0xFF9ACD32));
}
