package com.rethinkj.ui;

import java.util.List;

/** A selection scope's parent origin and clip in logical window coordinates. */
record ScopeViewport(float x, float y, Bounds clip) {
  // Edge auto-scroll while a selection drag is held near or past a scrolling scope's top/bottom
  // edge, in logical pixels and logical pixels per second.
  private static final float EDGE_SCROLL_MARGIN = 24;
  private static final float EDGE_SCROLL_MIN_SPEED = 120;
  private static final float EDGE_SCROLL_MAX_SPEED = 1600;
  private static final float EDGE_SCROLL_RAMP = 120;

  private static final float FAR = Float.POSITIVE_INFINITY;
  private static final ScopeViewport OPEN =
      new ScopeViewport(0, 0, new Bounds(-FAR, -FAR, FAR, FAR));

  record Bounds(float left, float top, float right, float bottom) {
    boolean visible() {
      return left < right && top < bottom;
    }

    Bounds intersect(Bounds other) {
      return new Bounds(
          Math.max(left, other.left),
          Math.max(top, other.top),
          Math.min(right, other.right),
          Math.min(bottom, other.bottom));
    }

    float dx(float x) {
      return x < left ? left - x : x > right ? x - right : 0;
    }

    float dy(float y) {
      return y < top ? top - y : y > bottom ? y - bottom : 0;
    }
  }

  /** A layer starts at the innermost overlay, or at the root without an overlay. */
  static ScopeViewport parentOf(List<El> layer) {
    ScopeViewport parent = OPEN;
    for (int i = 0; i < layer.size() - 1; i++) {
      parent = parent.inside(layer.get(i));
    }
    return parent;
  }

  /** Additionally clip the scroll area to the window for edge scrolling. */
  static float edgeVelocity(List<El> layer, float width, float height, float y) {
    if (layer.isEmpty()) {
      return 0;
    }
    Bounds visible =
        parentOf(layer).bounds(layer.getLast(), true).intersect(new Bounds(0, 0, width, height));
    return visible.visible() ? edgeScrollVelocity(visible.top, visible.bottom, y) : 0;
  }

  /** Signed vertical scroll velocity in logical px/s when {@code y} is in or past the edge margin. */
  private static float edgeScrollVelocity(float top, float bottom, float y) {
    float height = bottom - top;
    float margin = Math.min(EDGE_SCROLL_MARGIN, height / 4f);
    float depth;
    int dir;
    if (y < top + margin) {
      depth = (top + margin) - y;
      dir = -1;
    } else if (y > bottom - margin) {
      depth = y - (bottom - margin);
      dir = 1;
    } else {
      return 0;
    }
    float t = Math.min(1f, depth / EDGE_SCROLL_RAMP);
    float speed = EDGE_SCROLL_MIN_SPEED + (EDGE_SCROLL_MAX_SPEED - EDGE_SCROLL_MIN_SPEED) * t;
    return dir * speed;
  }

  Bounds bounds(El el, boolean clipped) {
    float left = x + el.x();
    float top = y + el.y();
    Bounds box = new Bounds(left, top, left + el.width(), top + el.height());
    return clipped ? box.intersect(clip) : box;
  }

  ScopeViewport inside(El el) {
    float left = x + el.x();
    float top = y + el.y();
    boolean clipX = el.style().overflowX != Style.Overflow.VISIBLE;
    boolean clipY = el.style().overflowY != Style.Overflow.VISIBLE;
    if (!clipX && !clipY) {
      return left == x && top == y ? this : new ScopeViewport(left, top, clip);
    }
    Bounds children = new Bounds(
        clipX ? Math.max(left, clip.left) : clip.left,
        clipY ? Math.max(top, clip.top) : clip.top,
        clipX ? Math.min(left + el.width(), clip.right) : clip.right,
        clipY ? Math.min(top + el.height(), clip.bottom) : clip.bottom);
    return new ScopeViewport(left, top, children);
  }
}
