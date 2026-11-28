package com.rethinkj.ui.svg;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal XML parser using {@code java.base} only, for SVG documents: handles declarations,
 * comments, DOCTYPE, CDATA, text content (such as {@code <style>}), quoted attributes, standard
 * character entities and nested elements.
 */
final class Xml {

  record Node(String tag, Map<String, String> attrs, List<Node> children, String text) {

    String attr(String name) {
      return attrs.get(name);
    }
  }

  private final String src;
  private int pos;

  private Xml(String src) {
    this.src = src;
    if (!src.isEmpty() && src.charAt(0) == '\uFEFF') {
      pos = 1;
    }
  }

  static Node parse(String xml) {
    Xml parser = new Xml(xml);
    parser.skipMisc();
    if (parser.pos >= parser.src.length() || parser.src.charAt(parser.pos) != '<') {
      throw new IllegalArgumentException("Expected an XML root element.");
    }
    Node root = parser.parseElement(0);
    parser.skipMisc();
    return root;
  }

  private Node parseElement(int depth) {
    if (depth > 256) {
      throw new IllegalArgumentException("SVG nesting depth exceeds 256.");
    }
    expect('<');
    String rawTag = readName();
    if (rawTag.isEmpty()) {
      throw new IllegalArgumentException("Empty element name at offset " + pos + ".");
    }
    String tag = stripPrefix(rawTag);
    Map<String, String> attrs = new LinkedHashMap<>();
    while (true) {
      skipWhitespace();
      if (pos >= src.length()) {
        throw new IllegalArgumentException("Unclosed start tag <" + rawTag + ">.");
      }
      char c = src.charAt(pos);
      if (c == '/') {
        pos++;
        expect('>');
        return new Node(tag, attrs, List.of(), "");
      }
      if (c == '>') {
        pos++;
        break;
      }
      String name = readName();
      if (name.isEmpty()) {
        throw new IllegalArgumentException("Unexpected character '" + c + "' in <" + rawTag + ">.");
      }
      skipWhitespace();
      expect('=');
      skipWhitespace();
      String value = readAttrValue();
      attrs.put(name, value);
    }
    List<Node> children = new ArrayList<>();
    StringBuilder text = null;
    boolean collectText = tag.equals("style");
    while (true) {
      text = readTextAndMisc(collectText, text);
      if (pos >= src.length()) {
        throw new IllegalArgumentException("Unclosed element <" + rawTag + ">.");
      }
      if (startsWith("</")) {
        pos += 2;
        String closeTag = readName();
        skipWhitespace();
        expect('>');
        if (!stripPrefix(closeTag).equals(tag)) {
          throw new IllegalArgumentException(
              "Mismatched closing tag </" + closeTag + "> for <" + rawTag + ">.");
        }
        return new Node(tag, attrs, children, text == null ? "" : text.toString());
      }
      children.add(parseElement(depth + 1));
    }
  }

  private void skipMisc() {
    while (pos < src.length()) {
      skipWhitespace();
      if (startsWith("<!--")) {
        skipUntil("-->", "comment");
      } else if (startsWith("<?")) {
        skipUntil("?>", "processing instruction");
      } else if (startsWith("<!DOCTYPE") || startsWith("<!doctype")) {
        skipDoctype();
      } else {
        break;
      }
    }
  }

  private StringBuilder readTextAndMisc(boolean collect, StringBuilder out) {
    while (pos < src.length()) {
      int lt = src.indexOf('<', pos);
      if (lt < 0) {
        if (collect && pos < src.length()) {
          out = appendUnescaped(out, src.substring(pos));
        }
        pos = src.length();
        return out;
      }
      if (collect && lt > pos) {
        out = appendUnescaped(out, src.substring(pos, lt));
      }
      pos = lt;
      if (startsWith("<!--")) {
        skipUntil("-->", "comment");
      } else if (startsWith("<?")) {
        skipUntil("?>", "processing instruction");
      } else if (startsWith("<![CDATA[")) {
        int start = pos + 9;
        int end = src.indexOf("]]>", start);
        if (end < 0) {
          throw new IllegalArgumentException("Unclosed XML CDATA section.");
        }
        if (collect) {
          if (out == null) {
            out = new StringBuilder();
          }
          out.append(src, start, end);
        }
        pos = end + 3;
      } else {
        return out;
      }
    }
    return out;
  }

  private static StringBuilder appendUnescaped(StringBuilder out, String chunk) {
    if (out == null) {
      out = new StringBuilder();
    }
    out.append(chunk.indexOf('&') < 0 ? chunk : unescape(chunk));
    return out;
  }

  private void skipDoctype() {
    pos += 9;
    int bracketDepth = 0;
    while (pos < src.length()) {
      char c = src.charAt(pos++);
      if (c == '"' || c == '\'') {
        int end = src.indexOf(c, pos);
        if (end < 0) {
          throw new IllegalArgumentException("Unclosed string in DOCTYPE.");
        }
        pos = end + 1;
      } else if (c == '[') {
        bracketDepth++;
      } else if (c == ']') {
        bracketDepth = Math.max(0, bracketDepth - 1);
      } else if (c == '>' && bracketDepth == 0) {
        return;
      }
    }
    throw new IllegalArgumentException("Unclosed DOCTYPE declaration.");
  }

  private void skipUntil(String marker, String kind) {
    int end = src.indexOf(marker, pos + 2);
    if (end < 0) {
      throw new IllegalArgumentException("Unclosed XML " + kind + ".");
    }
    pos = end + marker.length();
  }

  private String readName() {
    int start = pos;
    while (pos < src.length()) {
      char c = src.charAt(pos);
      if (isNameChar(c)) {
        pos++;
      } else {
        break;
      }
    }
    return src.substring(start, pos);
  }

  private static boolean isNameChar(char c) {
    return (c >= 'a' && c <= 'z')
        || (c >= 'A' && c <= 'Z')
        || (c >= '0' && c <= '9')
        || c == '_'
        || c == '-'
        || c == ':'
        || c == '.';
  }

  private String readAttrValue() {
    if (pos >= src.length()) {
      throw new IllegalArgumentException("Expected quoted attribute value.");
    }
    char quote = src.charAt(pos);
    if (quote != '"' && quote != '\'') {
      throw new IllegalArgumentException(
          "Expected '\"' or '\\'' for attribute value at offset " + pos + ".");
    }
    pos++;
    int start = pos;
    int end = src.indexOf(quote, start);
    if (end < 0) {
      throw new IllegalArgumentException("Unclosed attribute value at offset " + start + ".");
    }
    pos = end + 1;
    String raw = src.substring(start, end);
    return raw.indexOf('&') < 0 ? raw : unescape(raw);
  }

  private static String unescape(String s) {
    StringBuilder out = new StringBuilder(s.length());
    int i = 0;
    while (i < s.length()) {
      char c = s.charAt(i);
      if (c == '&') {
        int semi = s.indexOf(';', i + 1);
        if (semi > i + 1) {
          String entity = s.substring(i + 1, semi);
          String decoded = decodeEntity(entity);
          if (decoded != null) {
            out.append(decoded);
            i = semi + 1;
            continue;
          }
        }
      }
      out.append(c);
      i++;
    }
    return out.toString();
  }

  private static String decodeEntity(String entity) {
    return switch (entity) {
      case "amp" -> "&";
      case "lt" -> "<";
      case "gt" -> ">";
      case "quot" -> "\"";
      case "apos" -> "'";
      default -> {
        if (entity.startsWith("#")) {
          try {
            int cp = entity.startsWith("#x") || entity.startsWith("#X")
                ? Integer.parseInt(entity.substring(2), 16)
                : Integer.parseInt(entity.substring(1), 10);
            if (Character.isValidCodePoint(cp)) {
              yield Character.toString(cp);
            }
          } catch (NumberFormatException ignored) {
            // fall through
          }
        }
        yield null;
      }
    };
  }

  private static String stripPrefix(String name) {
    int colon = name.indexOf(':');
    return colon >= 0 ? name.substring(colon + 1) : name;
  }

  private boolean startsWith(String prefix) {
    return src.regionMatches(pos, prefix, 0, prefix.length());
  }

  private void skipWhitespace() {
    while (pos < src.length() && isSpace(src.charAt(pos))) {
      pos++;
    }
  }

  private static boolean isSpace(char c) {
    return c == ' ' || c == '\t' || c == '\n' || c == '\r';
  }

  private void expect(char expected) {
    if (pos >= src.length() || src.charAt(pos) != expected) {
      throw new IllegalArgumentException("Expected '" + expected + "' at offset " + pos + ".");
    }
    pos++;
  }
}
