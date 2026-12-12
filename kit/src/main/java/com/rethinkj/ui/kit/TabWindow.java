package com.rethinkj.ui.kit;

import com.rethinkj.ui.El;
import com.rethinkj.ui.window.Window;
import com.rethinkj.ui.window.Windows;

/** Positions a detached window by the point where the user grabbed its tab. */
final class TabWindow {

  final TabGroups.Frame<?> frame;
  private final int startX;
  private final int startY;
  private Placement placement;
  private boolean measured;

  TabWindow(TabGroups.Frame<?> frame, Placement initial, boolean existing) {
    this.frame = frame;
    startX = existing ? frame.window().x() : 0;
    startY = existing ? frame.window().y() : 0;
    placement = initial;
    // An existing window knows where its tab is, even on a first step over another window.
    if (existing) {
      measure();
      measured = true;
    }
  }

  void restore() {
    frame.window().moveTo(startX, startY);
  }

  void move(Tabs.TearOff step, boolean overBar) {
    if (!measured) {
      measure();
    }
    Windows.Handle window = frame.window();
    float scale = window.screenScale();
    window.moveTo(placement.left(step, scale), placement.top(step, scale, overBar));
  }

  private void measure() {
    El root = frame.window().app().tree();
    if (root != null) {
      Placement first = find(root, frame.firstTabList(), 0, 0);
      if (first != null) {
        placement = first;
        measured = true;
      }
    }
  }

  /** Location of the first tab in window coordinates, in logical pixels. */
  record Placement(float x, float y, float height) {
    static Placement estimate(Tabs.TearOff step, El source) {
      // The first step can land over another bar before the new window has drawn a frame.
      El tab = source == null ? null : firstTab(source);
      return new Placement(
          Float.isNaN(step.firstX()) ? 0 : step.firstX(),
          Float.isNaN(step.firstY()) ? 0 : step.firstY(),
          tab != null && tab.isPlaced() ? tab.height() : 2 * step.grabY());
    }

    Window.Options underPointer(Tabs.TearOff step) {
      float scale = step.window() == null ? 1 : step.window().screenScale();
      return Window.options()
          .position(left(step, scale), top(step, scale, false))
          .underPointer();
    }

    private int left(Tabs.TearOff step, float scale) {
      return Math.round(step.drag().screenX() - (x + step.grabX()) * scale);
    }

    private int top(Tabs.TearOff step, float scale, boolean overBar) {
      // Below another bar, leave its insertion marker visible.
      return overBar
          ? Math.round(step.drag().screenY() + (height - step.grabY()) * scale)
          : Math.round(step.drag().screenY() - (y + step.grabY()) * scale);
    }
  }

  private static El firstTab(El list) {
    for (El child : list.children()) {
      if ("tab".equals(child.role())) {
        return child;
      }
    }
    return null;
  }

  private static Placement find(El el, El target, float x, float y) {
    if (target != null ? el == target : "tablist".equals(el.role())) {
      El tab = firstTab(el);
      return tab == null ? null : new Placement(x + tab.x(), y + tab.y(), tab.height());
    }
    for (El child : el.children()) {
      Placement at = find(child, target, x + child.x(), y + child.y());
      if (at != null) {
        return at;
      }
    }
    return null;
  }
}
