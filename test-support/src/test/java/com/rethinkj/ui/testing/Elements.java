package com.rethinkj.ui.testing;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import java.util.function.Predicate;

/** Queries on a frame's element tree. Overlays have their own roots. */
public final class Elements {
  private Elements() {}

  /** The first element with this key in the main tree, or null. */
  public static El find(App<?> app, String key) {
    return find(app.tree(), key);
  }

  /** The first element with this key in the subtree, including its root, or null. */
  public static El find(El root, String key) {
    return find(root, element -> key.equals(element.key()));
  }

  /** Fail with the subtree in which a required element was missing. */
  public static El require(El root, String key) {
    El found = find(root, key);
    assertNotNull(found, () -> "No element #" + key + " in\n" + root.dump());
    return found;
  }

  /** The first match in tree order, or null. */
  public static El find(El root, Predicate<El> wanted) {
    if (wanted.test(root)) {
      return root;
    }
    for (El child : root.children()) {
      El found = find(child, wanted);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  /** The first element with this key in the displayed overlays or their children, or null. */
  public static El findInOverlays(App<?> app, String key) {
    for (El overlay : app.tree().shownOverlays()) {
      El found = find(overlay, key);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  /** The first element with this label in the main tree, or null. */
  public static El labeled(App<?> app, String label) {
    return labeled(app.tree(), label);
  }

  public static El labeled(El root, String label) {
    return find(root, element -> label.equals(element.label()));
  }

  public static El labeled(El root, String role, String label) {
    return find(root, element -> role.equals(element.role()) && label.equals(element.label()));
  }

  public static El role(El root, String role) {
    return find(root, element -> role.equals(element.role()));
  }

  /** The first element or text line with this key in the dump, without indentation, or null. */
  public static String dumpLine(App<?> app, String key) {
    return app.tree()
        .dump()
        .lines()
        .map(String::strip)
        .filter(
            line -> line.startsWith("el #" + key + " ") || line.startsWith("text #" + key + " "))
        .findFirst()
        .orElse(null);
  }
}
