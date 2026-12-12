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

  /** An element's border box in logical window coordinates. */
  public record Bounds(float x, float y, float width, float height) {
    public float right() {
      return x + width;
    }

    public float bottom() {
      return y + height;
    }
  }

  /** Find a placed element by identity in this frame, including its displayed overlays. */
  public static Bounds bounds(App<?> app, El target) {
    El root = app.tree();
    assertNotNull(target, () -> "Expected an element in\n" + root.dump());
    Bounds found = bounds(root, target, 0, 0);
    for (El overlay : root.shownOverlays()) {
      if (found != null) {
        return found;
      }
      found = bounds(overlay, target, 0, 0);
    }
    assertNotNull(
        found, () -> "Element is outside this frame: " + target.dump() + "\n" + root.dump());
    return found;
  }

  private static Bounds bounds(El element, El target, float left, float top) {
    float x = left + element.x();
    float y = top + element.y();
    if (element == target) {
      return new Bounds(x, y, element.width(), element.height());
    }
    for (El child : element.children()) {
      Bounds found = bounds(child, target, x, y);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  public static float x(App<?> app, El element) {
    return bounds(app, element).x();
  }

  public static float y(App<?> app, El element) {
    return bounds(app, element).y();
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
