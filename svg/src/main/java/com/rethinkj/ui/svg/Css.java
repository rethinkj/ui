package com.rethinkj.ui.svg;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lightweight CSS stylesheet parser for SVG {@code <style>} elements: supports class ({@code
 * .cls-1}), ID ({@code #id}), element ({@code path}), universal ({@code *}), compound ({@code
 * path.cls-1}), descendant ({@code g .cls-1}), child ({@code g > path}) and comma-separated
 * selectors, ordered by CSS specificity and source order.
 */
final class Css {

  private record SimpleSelector(String tag, String id, List<String> classes) {

    boolean matches(Xml.Node node) {
      if (tag != null && !tag.equals("*") && !tag.equals(node.tag())) {
        return false;
      }
      if (id != null && !id.equals(node.attr("id"))) {
        return false;
      }
      if (!classes.isEmpty()) {
        String raw = node.attr("class");
        if (raw == null || raw.isBlank()) {
          return false;
        }
        String[] nodeClasses = raw.trim().split("\\s+");
        for (String req : classes) {
          boolean found = false;
          for (String nc : nodeClasses) {
            if (req.equals(nc)) {
              found = true;
              break;
            }
          }
          if (!found) {
            return false;
          }
        }
      }
      return true;
    }
  }

  private record Part(SimpleSelector selector, boolean directChild) {}

  private record Rule(
      List<Part> parts,
      int ids,
      int classes,
      int tags,
      int order,
      Map<String, String> declarations,
      Map<String, String> important) {

    boolean matches(Xml.Node node, List<Xml.Node> ancestors) {
      int last = parts.size() - 1;
      if (!parts.get(last).selector().matches(node)) {
        return false;
      }
      return matchAncestors(parts, last, ancestors, ancestors.size() - 1);
    }

    private static boolean matchAncestors(
        List<Part> parts, int partIndex, List<Xml.Node> ancestors, int ancIndex) {
      if (partIndex == 0) {
        return true;
      }
      Part current = parts.get(partIndex);
      SimpleSelector target = parts.get(partIndex - 1).selector();
      if (current.directChild()) {
        return ancIndex >= 0
            && target.matches(ancestors.get(ancIndex))
            && matchAncestors(parts, partIndex - 1, ancestors, ancIndex - 1);
      }
      for (int i = ancIndex; i >= 0; i--) {
        if (target.matches(ancestors.get(i))
            && matchAncestors(parts, partIndex - 1, ancestors, i - 1)) {
          return true;
        }
      }
      return false;
    }
  }

  private static final Comparator<Rule> CASCADE_ORDER = Comparator.comparingInt(Rule::ids)
      .thenComparingInt(Rule::classes)
      .thenComparingInt(Rule::tags)
      .thenComparingInt(Rule::order);

  private final List<Rule> rules = new ArrayList<>();
  private int nextOrder;

  boolean isEmpty() {
    return rules.isEmpty();
  }

  /** Parses one {@code <style>} element's text and appends its rules. */
  void addStylesheet(String css) {
    if (css == null || css.isBlank()) {
      return;
    }
    String clean = stripComments(css);
    int pos = 0;
    int len = clean.length();
    while (pos < len) {
      while (pos < len && Character.isWhitespace(clean.charAt(pos))) {
        pos++;
      }
      if (pos >= len) {
        break;
      }
      if (clean.charAt(pos) == '@') {
        pos = skipAtRule(clean, pos);
        continue;
      }
      int open = clean.indexOf('{', pos);
      if (open < 0) {
        break;
      }
      int close = clean.indexOf('}', open + 1);
      if (close < 0) {
        break;
      }
      String selectorList = clean.substring(pos, open).trim();
      String body = clean.substring(open + 1, close);
      pos = close + 1;
      Map<String, String> decls = parseDeclarations(body, false);
      Map<String, String> important = parseDeclarations(body, true);
      if ((decls.isEmpty() && important.isEmpty()) || selectorList.isEmpty()) {
        continue;
      }
      for (String rawSelector : selectorList.split(",")) {
        Rule rule = parseRule(rawSelector.trim(), nextOrder++, decls, important);
        if (rule != null) {
          rules.add(rule);
        }
      }
    }
  }

  /**
   * Applies the normal or the {@code !important} declarations of all matching stylesheet rules to
   * {@code target} in CSS cascade order.
   */
  void apply(
      Xml.Node node, List<Xml.Node> ancestors, Map<String, String> target, boolean important) {
    if (rules.isEmpty()) {
      return;
    }
    List<Rule> matched = null;
    for (Rule rule : rules) {
      if (rule.matches(node, ancestors)) {
        if (matched == null) {
          matched = new ArrayList<>();
        }
        matched.add(rule);
      }
    }
    if (matched == null) {
      return;
    }
    matched.sort(CASCADE_ORDER);
    for (Rule rule : matched) {
      target.putAll(important ? rule.important() : rule.declarations());
    }
  }

  /** Parses the normal or the {@code !important} declarations of a declaration block. */
  static Map<String, String> parseDeclarations(String style, boolean important) {
    Map<String, String> out = new LinkedHashMap<>();
    if (style == null || style.isBlank()) {
      return out;
    }
    for (String decl : style.split(";")) {
      int colon = decl.indexOf(':');
      if (colon > 0) {
        String key = decl.substring(0, colon).trim().toLowerCase(Locale.ROOT);
        String val = decl.substring(colon + 1).trim();
        boolean isImportant = val.endsWith("!important");
        if (isImportant) {
          val = val.substring(0, val.length() - 10).trim();
        }
        if (isImportant == important && !key.isEmpty() && !val.isEmpty()) {
          out.put(key, val);
        }
      }
    }
    return out;
  }

  private static Rule parseRule(
      String selector, int order, Map<String, String> decls, Map<String, String> important) {
    if (selector.isEmpty()) {
      return null;
    }
    // Tokenize combinators ('>' or whitespace) and compound selectors.
    List<Part> parts = new ArrayList<>();
    int ids = 0;
    int classes = 0;
    int tags = 0;
    int pos = 0;
    int len = selector.length();
    boolean nextDirect = false;
    while (pos < len) {
      while (pos < len && Character.isWhitespace(selector.charAt(pos))) {
        pos++;
      }
      if (pos >= len) {
        break;
      }
      if (selector.charAt(pos) == '>') {
        nextDirect = true;
        pos++;
        continue;
      }
      int start = pos;
      while (pos < len
          && !Character.isWhitespace(selector.charAt(pos))
          && selector.charAt(pos) != '>') {
        pos++;
      }
      String token = selector.substring(start, pos);
      SimpleSelector simple = parseSimple(token);
      if (simple == null) {
        return null;
      }
      if (simple.id() != null) {
        ids++;
      }
      classes += simple.classes().size();
      if (simple.tag() != null && !simple.tag().equals("*")) {
        tags++;
      }
      parts.add(new Part(simple, nextDirect));
      nextDirect = false;
    }
    return parts.isEmpty() ? null : new Rule(parts, ids, classes, tags, order, decls, important);
  }

  private static SimpleSelector parseSimple(String token) {
    if (token.isEmpty()) {
      return null;
    }
    String tag = null;
    String id = null;
    List<String> classes = new ArrayList<>();
    int pos = 0;
    int len = token.length();
    while (pos < len) {
      char c = token.charAt(pos);
      if (c == '.') {
        pos++;
        int start = pos;
        while (pos < len && isIdentChar(token.charAt(pos))) {
          pos++;
        }
        if (pos == start) {
          return null;
        }
        classes.add(token.substring(start, pos));
      } else if (c == '#') {
        pos++;
        int start = pos;
        while (pos < len && isIdentChar(token.charAt(pos))) {
          pos++;
        }
        if (pos == start) {
          return null;
        }
        id = token.substring(start, pos);
      } else if (c == '*') {
        tag = "*";
        pos++;
      } else if (isIdentChar(c) && pos == 0) {
        int start = pos;
        while (pos < len && isIdentChar(token.charAt(pos))) {
          pos++;
        }
        tag = token.substring(start, pos);
      } else {
        // Unsupported selector feature (e.g. pseudo-class or attribute selector): ignore rule.
        return null;
      }
    }
    return new SimpleSelector(tag, id, classes);
  }

  private static boolean isIdentChar(char c) {
    return (c >= 'a' && c <= 'z')
        || (c >= 'A' && c <= 'Z')
        || (c >= '0' && c <= '9')
        || c == '_'
        || c == '-';
  }

  private static String stripComments(String css) {
    int start = css.indexOf("/*");
    if (start < 0) {
      return css;
    }
    StringBuilder out = new StringBuilder(css.length());
    int pos = 0;
    while (pos < css.length()) {
      int open = css.indexOf("/*", pos);
      if (open < 0) {
        out.append(css, pos, css.length());
        break;
      }
      out.append(css, pos, open);
      int close = css.indexOf("*/", open + 2);
      if (close < 0) {
        break;
      }
      pos = close + 2;
    }
    return out.toString();
  }

  private static int skipAtRule(String css, int pos) {
    int len = css.length();
    int depth = 0;
    while (pos < len) {
      char c = css.charAt(pos++);
      if (c == ';' && depth == 0) {
        return pos;
      }
      if (c == '{') {
        depth++;
      } else if (c == '}') {
        depth--;
        if (depth <= 0) {
          return pos;
        }
      }
    }
    return len;
  }
}
