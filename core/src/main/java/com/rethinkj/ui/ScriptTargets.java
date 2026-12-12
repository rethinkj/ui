package com.rethinkj.ui;

import com.rethinkj.ui.Script.Failure;
import com.rethinkj.ui.Script.Line;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolves a script's target against the last frame and explains why a selector missed. */
final class ScriptTargets {
  static final String TARGET =
      "a position x,y in logical pixels such as 90,60, or a selector of #key, role=<role>,"
          + " label=\"<text>\", text=\"<string>\" and states as a .tree.txt writes them (selected,"
          + " checked=false, expanded, level=2, value=\"<text>\") such as role=switch"
          + " label=\"Lights\", narrowed to elements inside another with `in <selector>` such as"
          + " `#cell-1-1 in #right`, and after a selector `at` with an edge or two for a point near"
          + " them instead of the center, such as `at top+2` or `at right-4,bottom-2`";
  /** How to write a selector narrowed to the elements inside another. */
  private static final String IN =
      "Write `<selector> in <selector>` to limit a selector to elements inside another, for"
          + " example `#cell-1-1 in #right` or `#cell-1-1 in #right in role=dialog`, with a"
          + " selector on both sides of `in`.";
  /** How to write the point that {@code at} names. */
  private static final String AT =
      "Write `at` and an edge after a selector, with a distance in logical pixels: `at top+2` is 2"
          + " pixels below the top of the element's rectangle in a .tree.txt, `at bottom-2` 2"
          + " above its bottom, and `at right-4,bottom-2` near its bottom right corner. With only"
          + " top or bottom, the point is centered between left and right, and the other way"
          + " round.";
  /** A state of a selector, as {@link El#dump} writes it, but the value; =true may be added. */
  private static final Pattern STATE = Pattern.compile(
      "disabled|readonly|password|revealed|invalid|busy|selected|current|grabbed|modified|checked(=true|=false|=mixed)?|expanded(=true|=false)?"
          + "|level=[1-9]\\d{0,9}|pos=[1-9]\\d{0,9}/[1-9]\\d{0,9}|sort=(ascending|descending)");

  private static final Pattern POSITION =
      Pattern.compile("(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)");
  /** An edge after {@code at}: across or along, and the distance from it. */
  private static final Pattern EDGE =
      Pattern.compile("(?:(left|right)|top|bottom)([+-]\\d+(?:\\.\\d+)?)");

  /** A coordinate pair in the units of the command that named it. */
  record Point(float x, float y) {
    static Point parse(String text) {
      Matcher pair = POSITION.matcher(text);
      return pair.matches()
          ? new Point(Float.parseFloat(pair.group(1)), Float.parseFloat(pair.group(2)))
          : null;
    }
  }

  private final Line line;
  private final El root;
  private final List<Found> visible = new ArrayList<>();
  private final List<Found> clipped = new ArrayList<>();

  private ScriptTargets(Line line, El root) {
    this.line = line;
    this.root = root;
    walk(root, false, visible, clipped);
  }

  /** A position, the center of the visible part of an element or a point near its edges. */
  static Point resolve(Line line, List<String> target, El root) {
    int at = target.indexOf("at");
    List<String> words = at < 0 ? target : target.subList(0, at);
    String text = String.join(" ", words);
    Point position = Point.parse(text);
    if (at < 0 && position != null) {
      return position;
    }
    if (at >= 0 && (at == 0 || at != target.size() - 2 || position != null)) {
      throw line.fail(AT);
    }
    ScriptTargets targets = new ScriptTargets(line, root);
    Found found = targets.select(words, text);
    return at < 0 ? new Point(found.x, found.y) : targets.near(found, target.getLast(), text);
  }

  static String focusable(El root) {
    List<Found> all = new ArrayList<>();
    walk(root, false, all, new ArrayList<>());
    StringBuilder rows = new StringBuilder();
    for (Found found : all) {
      if (found.el.isFocusable()) {
        found.describe(rows);
      }
    }
    return rows.toString();
  }

  /**
   * An element of the last frame with the window position of its border box, and the center of
   * the part of it that its clips leave.
   */
  private record Found(El el, float left, float top, float x, float y) {
    void describe(StringBuilder rows) {
      TreeDumper.describe(rows.append("    "), el, left, top);
    }
  }

  private Found select(List<String> target, String text) {
    int in = target.indexOf("in");
    if (in == 0) {
      throw line.fail(IN);
    }
    Selector selector = in < 0
        ? new Selector(target, null)
        : new Selector(target.subList(0, in), inside(target.subList(in + 1, target.size())));
    List<Found> matches =
        visible.stream().filter(found -> selector.matches(found.el)).toList();
    if (matches.isEmpty()) {
      throw missing(selector, text, in < 0 ? List.of() : target.subList(in, target.size()));
    }
    if (matches.size() == 1) {
      return matches.getFirst();
    }
    StringBuilder rows = new StringBuilder();
    for (Found found : matches) {
      found.describe(rows);
    }
    throw line.fail(matches.size() + " elements match " + text + ":\n" + rows
        + "  Add #key, role=, label=, a state or `in <selector>` to the selector until it matches"
        + " one, or press a position x,y inside one of these rectangles.");
  }

  /**
   * The elements strictly inside those of the tree and its overlays that {@code scope} matches,
   * which may be narrowed by an {@code in} of its own. Whether those take input is left to the
   * target, so that its errors say why not.
   */
  private Set<El> inside(List<String> scope) {
    Set<El> within = null;
    // Resolve the outermost selector first. Each step narrows the next to strict descendants.
    int end = scope.size();
    while (true) {
      int start = scope.subList(0, end).lastIndexOf("in") + 1;
      if (start == end) {
        throw line.fail(IN);
      }
      Selector selector = new Selector(scope.subList(start, end), within);
      within = Collections.newSetFromMap(new IdentityHashMap<>());
      descendants(root, selector, false, within);
      for (El overlay : root.shownOverlays()) {
        descendants(overlay, selector, false, within);
      }
      if (within.isEmpty()) {
        throw line.fail("No element of the last frame matches "
            + String.join(" ", scope.subList(start, scope.size()))
            + ", or none has elements inside, so nothing lies in it. The .tree.txt of a snap"
            + " shows every element with what lies inside it." + lists());
      }
      if (start == 0) {
        return within;
      }
      end = start - 1;
    }
  }

  private static void descendants(El el, Selector scope, boolean inside, Set<El> into) {
    if (inside) {
      into.add(el);
    }
    boolean includeChildren = inside || scope.matches(el);
    for (El child : el.children()) {
      descendants(child, scope, includeChildren, into);
    }
  }

  /** Keep state filters separate so a failed match can show the element's actual states. */
  private final class Selector {
    private final List<Predicate<El>> fields = new ArrayList<>();
    private final List<Predicate<El>> stateTests = new ArrayList<>();
    private final List<String> others = new ArrayList<>();

    Selector(List<String> words, Set<El> within) {
      if (within != null) {
        fields.add(within::contains);
      }
      for (String word : words) {
        if (STATE.matcher(word).matches()) {
          String state = " " + word.replace("=true", "") + " ";
          stateTests.add(el -> states(el).contains(state));
          continue;
        }
        if (word.length() > 7 && word.startsWith("value=\"") && word.endsWith("\"")) {
          String value = Script.unescape(word.substring(7, word.length() - 1));
          stateTests.add(el -> value.equals(el.value()));
          continue;
        }
        others.add(word);
        if (word.length() > 1 && word.startsWith("#")) {
          String key = word.substring(1);
          fields.add(el -> key.equals(el.key()));
        } else if (word.length() > 5 && word.startsWith("role=")) {
          String role = word.substring(5);
          fields.add(el -> role.equals(el.role()));
        } else if (word.length() > 7 && word.startsWith("label=\"") && word.endsWith("\"")) {
          String label = Script.unescape(word.substring(7, word.length() - 1));
          fields.add(el -> label.equals(el.label()));
        } else if (word.length() > 6 && word.startsWith("text=\"") && word.endsWith("\"")) {
          String string = Script.unescape(word.substring(6, word.length() - 1));
          fields.add(el -> el.text() != null && string.equals(el.text().string()));
        } else {
          throw line.fail(word + " is not a target. A target is " + TARGET + ".");
        }
      }
    }

    boolean matches(El el) {
      return matchesFields(el) && all(el, stateTests);
    }

    boolean matchesFields(El el) {
      return all(el, fields);
    }

    private static boolean all(El el, List<Predicate<El>> tests) {
      for (Predicate<El> test : tests) {
        if (!test.test(el)) {
          return false;
        }
      }
      return true;
    }
  }

  private Failure missing(Selector selector, String text, List<String> scope) {
    if (clipped.stream().anyMatch(found -> selector.matches(found.el))) {
      return line.fail(
          "What matches " + text + " is clipped away in the last frame, for example scrolled"
              + " out of its scroll area, so it cannot be pressed or scrolled. Bring it into view"
              + " first, for example with `wheel <target> <deltaX> <deltaY>` over its scroll"
              + " area." + lists());
    }

    Set<String> why = hidden(selector);
    if (!why.isEmpty()) {
      return line.fail("What matches " + text + " is " + String.join(", or ", why)
          + " in the last frame, so it takes no input."
          + (why.stream().anyMatch(w -> w.startsWith("fading"))
              ? " An element with motion that appears fades in from opacity 0, and one that"
                  + " leaves fades out; the clock moves only with `advance`, so run"
                  + " `advance 1` and `frame` first."
              : why.stream().anyMatch(w -> w.startsWith("at opacity"))
                  ? " The view gives it that opacity."
                  : "")
          + (why.contains("inert") ? " The view makes it inert (El.inert), as a tooltip is." : ""));
    }

    List<Found> covered = new ArrayList<>();
    walk(root, true, covered, new ArrayList<>());
    if (covered.stream().anyMatch(found -> selector.matches(found.el))) {
      return line.fail(
          "What matches " + text + " lies below a modal overlay in the last frame, such"
              + " as a dialog, which takes the presses there while it is open. Select an element"
              + " of the overlay, or close it first; the .tree.txt of a snap marks it `modal`.");
    }

    if (!selector.stateTests.isEmpty() && (!selector.others.isEmpty() || !scope.isEmpty())) {
      List<Found> near =
          visible.stream().filter(found -> selector.matchesFields(found.el)).toList();
      if (!near.isEmpty()) {
        List<String> others = new ArrayList<>(selector.others);
        others.addAll(scope);
        StringBuilder lines = new StringBuilder();
        for (Found found : near.subList(0, Math.min(near.size(), 20))) {
          found.describe(lines);
        }
        return line.fail(
            near.size() + " elements of the last frame match " + String.join(" ", others)
                + ", but none has the states of " + text + ":\n" + lines
                + (near.size() > 20 ? "    and " + (near.size() - 20) + " more\n" : "")
                + "  Their lines show the states they have after the rectangle." + lists());
      }
    }

    return noMatch(text);
  }

  private Set<String> hidden(Selector selector) {
    Set<String> reasons = new TreeSet<>();
    unseen(root, null, selector, reasons);
    for (El overlay : root.shownOverlays()) {
      unseen(overlay, null, selector, reasons);
    }
    return reasons;
  }

  private Failure noMatch(String text) {
    Set<String> keys = new TreeSet<>();
    Set<String> roles = new TreeSet<>();
    Set<String> labels = new TreeSet<>();
    Set<String> texts = new TreeSet<>();
    Set<String> states = new TreeSet<>();
    for (Found found : visible) {
      if (found.el.key() != null) {
        keys.add("#" + found.el.key());
      }
      if (found.el.role() != null) {
        roles.add("role=" + found.el.role());
      }
      if (found.el.label() != null) {
        labels.add("label=" + TreeDumper.quote(found.el.label()));
      }
      if (found.el.text() != null) {
        texts.add("text=" + TreeDumper.quoteText(found.el.text().string()));
      }
      for (String state : states(found.el).strip().split(" ")) {
        if (!state.isEmpty() && !state.startsWith("pos=")) { // a position per row says little
          states.add(state);
        }
      }
    }
    return line.fail("No element of the last frame matches " + text + ". It has\n"
        + "    keys:   " + listing(keys) + "\n"
        + "    roles:  " + listing(roles) + "\n"
        + "    labels: " + listing(labels) + "\n"
        + (texts.isEmpty() ? "" : "    texts:  " + listing(texts) + "\n")
        + (states.isEmpty() ? "" : "    states: " + listing(states) + "\n")
        + "  Select with these, or press a position x,y. The .tree.txt of a snap shows"
        + " every element with its rectangle." + lists());
  }

  /** The point that {@code at <edges>} names, from the edges of the element's rectangle. */
  private Point near(Found found, String edges, String text) {
    float x = found.x;
    float y = found.y;
    boolean across = false;
    boolean along = false;
    for (String part : edges.split(",", -1)) {
      Matcher edge = EDGE.matcher(part);
      if (!edge.matches()) {
        throw line.fail(AT);
      }
      float offset = Float.parseFloat(edge.group(2));
      if (edge.group(1) != null && !across) {
        x = found.left + (part.startsWith("right") ? found.el.width() : 0) + offset;
        across = true;
      } else if (edge.group(1) == null && !along) {
        y = found.top + (part.startsWith("bottom") ? found.el.height() : 0) + offset;
        along = true;
      } else {
        throw line.fail(AT);
      }
    }
    // With its edges, as the app's hit test counts them.
    boolean inside = x >= found.left
        && x <= found.left + found.el.width()
        && y >= found.top
        && y <= found.top + found.el.height();
    if (inside && !HitTest.at(root, x, y).contains(found.el)) {
      throw line.fail("That point of " + text + " does not show in the last frame: a clip hides it,"
          + " for example of a scroll area it is scrolled out of, or something lies over it,"
          + " such as a scrollbar. A press there would reach what shows instead. Name a point"
          + " of the part that shows, or bring it into view first.");
    }
    return new Point(x, y);
  }

  /** Collects the layers reachable by a press, or those behind the topmost modal for diagnostics. */
  private static void walk(El root, boolean covered, List<Found> all, List<Found> clipped) {
    List<El> overlays = root.shownOverlays();
    // Layer zero is the root. Overlay i sits at layer i + 1.
    int first = overlays.size();
    while (first > 0 && !overlays.get(first - 1).blocksInputBelow()) {
      first--;
    }
    int end = covered ? first : overlays.size() + 1;
    for (int layer = covered ? 0 : first; layer < end; layer++) {
      El tree = layer == 0 ? root : overlays.get(layer - 1);
      walk(tree, 0, 0, Clip.UNBOUNDED, all, clipped);
    }
  }

  /** For failed matches, children inherit the first reason a subtree takes no input. */
  private static void unseen(El el, String why, Selector selector, Set<String> reasons) {
    if (!el.isPlaced()) {
      return;
    }
    if (why == null && el.isExiting()) {
      why = "fading out";
    } else if (why == null && el.isInert()) {
      why = "inert";
    } else if (why == null && el.opacity() == 0) {
      why = el.targetOpacity() > 0 ? "fading in, at opacity 0" : "at opacity 0";
    }
    if (why != null && selector.matches(el)) {
      reasons.add(why);
    }
    for (El child : el.children()) {
      unseen(child, why, selector, reasons);
    }
  }

  private record Clip(float left, float top, float right, float bottom) {
    private static final float FAR = Float.POSITIVE_INFINITY;
    static final Clip UNBOUNDED = new Clip(-FAR, -FAR, FAR, FAR);
    static final Clip EMPTY = new Clip(FAR, FAR, -FAR, -FAR);
  }

  /**
   * Collects the elements that take input into {@code all}, and those that their ancestors clip
   * away entirely into {@code clipped}; one that is not placed, invisible or leaving hides its
   * children too. The clip is a rectangle in window coordinates.
   */
  private static void walk(
      El el, float parentX, float parentY, Clip clip, List<Found> all, List<Found> clipped) {
    if (!el.canHit()) {
      return;
    }
    float left = parentX + el.x();
    float top = parentY + el.y();
    float right = left + el.width();
    float bottom = top + el.height();
    // Approximate rounded clips by their bounding rectangles, as in the tree dump.
    float visibleLeft = Math.max(left, clip.left);
    float visibleTop = Math.max(top, clip.top);
    float visibleRight = Math.min(right, clip.right);
    float visibleBottom = Math.min(bottom, clip.bottom);
    float x = (visibleLeft + visibleRight) / 2;
    float y = (visibleTop + visibleBottom) / 2;
    List<Text.Box> rows = el.rangeBoxes();
    if (rows != null && !rows.isEmpty()) {
      Text.Box row = rows.getFirst();
      x = left + row.x() + row.width() / 2;
      y = top + row.y() + row.height() / 2;
    }
    boolean visible =
        left < clip.right && right > clip.left && top < clip.bottom && bottom > clip.top;
    (visible ? all : clipped).add(new Found(el, left, top, x, y));
    Style style = el.style();
    if (style.overflowX != Style.Overflow.VISIBLE || style.overflowY != Style.Overflow.VISIBLE) {
      clip = visibleRight > visibleLeft && visibleBottom > visibleTop
          ? new Clip(visibleLeft, visibleTop, visibleRight, visibleBottom)
          : Clip.EMPTY;
    }
    for (El child : el.children()) {
      walk(child, left, top, clip, all, clipped);
    }
  }

  /**
   * For an error about a selector: the virtual lists of the last frame and how to bring one of
   * their rows into existence, or nothing if there are none.
   */
  private String lists() {
    StringBuilder rows = new StringBuilder();
    String example = null;
    for (Found found : visible) {
      if (found.el.isVirtualList()) {
        found.describe(rows);
        if (example == null) {
          example = found.el.key() != null
              ? "#" + found.el.key()
              : Math.round(found.x) + "," + Math.round(found.y);
        }
      }
    }
    if (example == null) {
      return "";
    }
    return "\n  A list of rows has only the rows near its visible part as elements, and a selector"
        + " finds only those. The last frame has these lists, with the rows that exist and how many"
        + " there are:\n" + rows + "  To reach another row, scroll its list first: `scroll "
        + example + " row <index>` puts that row at the top of the list at the next `frame`.";
  }

  /** The states of {@link El#dump} but the value, with a space before each and after the last. */
  private static String states(El el) {
    StringBuilder out = new StringBuilder();
    TreeDumper.states(out, el);
    return out.append(' ').toString();
  }

  private static String listing(Set<String> words) {
    return words.isEmpty() ? "none" : String.join(" ", words);
  }
}
