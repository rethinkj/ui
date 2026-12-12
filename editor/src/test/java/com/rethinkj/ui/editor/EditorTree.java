package com.rethinkj.ui.editor;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import java.util.regex.Pattern;

/** Finds editor elements and reads gutter positions in window coordinates from a frame's dump. */
final class EditorTree {
  private static final Pattern BOUNDS =
      Pattern.compile(" (-?[0-9]+),(-?[0-9]+) ([0-9]+)x([0-9]+)(?: |$)");

  private EditorTree() {}

  static El findByKey(El root, String key) {
    El found = findByKeyOrNull(root, key);
    if (found == null) {
      throw new AssertionError("no element #" + key + " in\n" + root.dump());
    }
    return found;
  }

  static El findOverlay(App<?> app, String key) {
    for (El overlay : app.tree().shownOverlays()) {
      if (key.equals(overlay.key())) {
        return overlay;
      }
    }
    return null;
  }

  static El findBlock(El field, String key) {
    return field.children().stream()
        .filter(c -> key.equals(c.key()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("No block " + key));
  }

  static El findByKeyOrNull(El root, String key) {
    if (key.equals(root.key())) {
      return root;
    }
    for (El child : root.children()) {
      El found = findByKeyOrNull(child, key);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  static String cell(String tree, int line) {
    String start = "el #line-" + line + " ";
    int from = tree.indexOf(start);
    assertTrue(from >= 0, () -> "Missing " + start + " in:\n" + tree);
    int next = tree.indexOf("el #line-", from + start.length());
    return next < 0 ? tree.substring(from) : tree.substring(from, next);
  }

  static String lineOfKey(String tree, String key) {
    return lineContaining(tree, "#" + key + " ");
  }

  private static String lineContaining(String tree, String text) {
    return tree.lines()
        .filter(line -> line.contains(text))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Missing " + text + " in:\n" + tree));
  }

  private record Bounds(int x, int y, int width, int height) {}

  private static Bounds bounds(String line) {
    var match = BOUNDS.matcher(line);
    if (!match.find()) {
      throw new AssertionError("No bounds in: " + line);
    }
    return new Bounds(
        Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)),
        Integer.parseInt(match.group(3)), Integer.parseInt(match.group(4)));
  }

  static int blockX(String tree, String key) {
    return bounds(lineOfKey(tree, key)).x;
  }

  static int blockY(String tree, String key) {
    return bounds(lineOfKey(tree, key)).y;
  }

  static String change(String tree, int line) {
    return elementSize(tree, line, "change");
  }

  static String elementSize(String tree, int line, String key) {
    String prefix = "el #" + key + " ";
    return cell(tree, line)
        .lines()
        .filter(row -> row.contains(prefix))
        .findFirst()
        .map(EditorTree::bounds)
        .map(box -> box.width + "x" + box.height)
        .orElse(null);
  }

  static String elementCenter(String tree, int line, String key) {
    Bounds box = bounds(lineOfKey(cell(tree, line), key));
    return (box.x + box.width / 2) + "," + (box.y + box.height / 2);
  }

  static int elementY(String tree, int line, String key) {
    return blockY(cell(tree, line), key);
  }

  static int lineY(String tree, int line) {
    return blockY(tree, "line-" + line);
  }

  static int gutterWidth(String tree) {
    return bounds(lineOfKey(tree, "gutter")).width;
  }

  static int lineNumberX(String tree, int line) {
    return bounds(lineContaining(cell(tree, line), "text \"" + (line + 1) + "\" ")).x;
  }
}
