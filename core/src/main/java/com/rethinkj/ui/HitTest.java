package com.rethinkj.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Pointer hit testing in the laid-out tree. Each path starts at the root of one window layer. */
final class HitTest {
  private HitTest() {}

  /** The part of a hit path ending at the element that handles an event. */
  record Target(List<El> path) {
    El el() {
      return path.getLast();
    }

    Object id() {
      return Animator.identities(path).getLast();
    }

    ContentPoint content(float x, float y) {
      return HitTest.content(path, el(), x, y);
    }
  }

  /** Logical pixels from the element's border box plus its own scroll offset. */
  record ContentPoint(double x, double y) {}

  /** The target can be an ancestor of the topmost element. The path starts at its window layer. */
  static ContentPoint content(List<El> path, El target, float x, float y) {
    double left = 0;
    double top = 0;
    for (El on : path) {
      left += on.x();
      top += on.y();
      if (on == target) {
        break;
      }
    }
    return new ContentPoint(x - left + target.scrollX(), y - top + target.scrollY());
  }

  /** The topmost element under the point, or its nearest ancestor that is {@code wanted}. */
  static Target nearest(List<El> hit, Predicate<El> wanted) {
    for (int i = hit.size() - 1; i >= 0; i--) {
      if (wanted.test(hit.get(i))) {
        return new Target(hit.subList(0, i + 1));
      }
    }
    return null;
  }

  static boolean takesPress(El el) {
    return el.onPress() != null || el.onDrag() != null;
  }

  /**
   * Whether {@link El#keepFocus} keeps the focus where it is for a press along this path: not for
   * a press in a text field, which takes the focus.
   */
  static boolean keepsFocus(List<El> hit) {
    if (!hit.isEmpty() && hit.getLast().takesEdits()) {
      return false;
    }
    for (El el : hit) {
      if (el.keepsFocus()) {
        return true;
      }
    }
    return false;
  }

  /** Returns the path from the topmost layer at the point, or an empty list outside a modal. */
  static List<El> at(El root, float x, float y) {
    if (root != null) {
      for (El overlay : root.shownOverlays().reversed()) {
        List<El> hit = from(overlay, x, y);
        if (!hit.isEmpty() || overlay.blocksInputBelow()) {
          return hit;
        }
      }
    }
    return from(root, x, y);
  }

  /** The elements under the point from {@code from} down, which is in window coordinates. */
  static List<El> from(El from, float x, float y) {
    if (from == null || !contains(from, 0, 0, x, y)) {
      return List.of();
    }
    List<El> hit = new ArrayList<>();
    El el = from;
    float left = from.x();
    float top = from.y();
    while (true) {
      hit.add(el);
      if (el.barAt(x, y) != null) {
        return hit; // a bar lies over the content
      }
      // A child only takes input within its parent's bounds, even with visible overflow.
      El next = null;
      List<El> children = el.children();
      // Later children are drawn on top, so they are asked first.
      for (int i = children.size() - 1; i >= 0 && next == null; i--) {
        El child = children.get(i);
        if (el.isFieldPart(child) && !inFieldContent(el, left, top, x, y)) {
          continue;
        }
        if (contains(child, left, top, x, y)) {
          next = child;
        }
      }
      if (next == null) {
        return hit;
      }
      left += next.x();
      top += next.y();
      el = next;
    }
  }

  /**
   * The index in {@code hit} of the editable field that takes a press, or -1: the last element if
   * it takes edits; else inside a line block or inline hint, the field it is in if that field
   * takes edits and nothing in the block or hint takes presses, drags or pointer-down.
   */
  static int fieldPressIndex(List<El> hit) {
    if (!hit.isEmpty() && hit.getLast().takesEdits()) {
      return hit.size() - 1;
    }
    for (int i = hit.size() - 2; i >= 0; i--) {
      El el = hit.get(i);
      if (el.isFieldBlock(hit.get(i + 1)) || el.isFieldHint(hit.get(i + 1))) {
        for (int j = i + 1; j < hit.size(); j++) {
          El part = hit.get(j);
          if (takesPress(part) || part.onPointerDown() != null) {
            return -1;
          }
        }
        return el.takesEdits() ? i : -1;
      }
      if (el.isFieldPart(hit.get(i + 1))) {
        return -1;
      }
    }
    return -1;
  }

  /** Whether {@code (x, y)} lies inside a multi-line field's content box (where its blocks and line-end elements clip). */
  private static boolean inFieldContent(El field, float left, float top, float x, float y) {
    float l = left + field.border(Side.LEFT) + field.padding(Side.LEFT);
    float t = top + field.border(Side.TOP) + field.padding(Side.TOP);
    float r = left + field.width() - field.border(Side.RIGHT) - field.padding(Side.RIGHT);
    float b = top + field.height() - field.border(Side.BOTTOM) - field.padding(Side.BOTTOM);
    return x >= l && x < r && y >= t && y < b;
  }

  /**
   * Whether the point lies inside the element's rounded rectangle and the element takes input:
   * neither invisible nor leaving nor {@link El#inert}.
   */
  private static boolean contains(El el, float parentX, float parentY, float x, float y) {
    if (!el.canHit()) {
      return false;
    }
    List<Text.Box> rows = el.rangeBoxes();
    if (rows != null) { // over a range of its parent's text: only its rows
      float rx = x - parentX - el.x();
      float ry = y - parentY - el.y();
      return rows.stream()
          .anyMatch(
              r -> rx >= r.x() && rx < r.x() + r.width() && ry >= r.y() && ry < r.y() + r.height());
    }
    float halfW = el.width() / 2;
    float halfH = el.height() / 2;
    float dx = x - (parentX + el.x() + halfW);
    float dy = y - (parentY + el.y() + halfH);
    if (!el.takesAngle(dx, dy)) {
      return false;
    }
    // The corner on the point's side: top left, top right, bottom right, bottom left.
    float[] radii = el.radii();
    float radius =
        Math.clamp(radii[dx > 0 ? dy > 0 ? 2 : 1 : dy > 0 ? 3 : 0], 0, Math.min(halfW, halfH));
    float qx = Math.abs(dx) - halfW + radius;
    float qy = Math.abs(dy) - halfH + radius;
    if (qx <= 0 || qy <= 0) {
      return Math.max(qx, qy) <= radius;
    }
    return qx * qx + qy * qy <= radius * radius;
  }
}
