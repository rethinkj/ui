package com.rethinkj.ui.timeline;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.kit.Theme;
import java.util.List;

/** Positions shared by the ruler and its lanes. Layout never sees an offscreen time coordinate. */
final class Axis {
  private Axis() {}

  static El at(El mark, double share) {
    mark.style().left = Len.percent((float) share);
    return mark;
  }

  static El playhead(Theme theme, TimeSpan visible, double position) {
    if (!(position >= visible.start() && position <= visible.end())) {
      return null;
    }
    float width = theme.size().indicator();
    float share = (float) visible.position(position);
    El line = at(
        El.el()
            .key("playhead")
            .inert()
            .absolute(0, 0)
            .w(width)
            .hFull()
            .fill(theme.accent().edge()),
        share);
    line.style().marginLeft = Len.px(-width * share);
    return line;
  }

  static El span(El mark, TimeSpan visible, TimeSpan span) {
    double left = Math.max(0, visible.position(span.start()));
    double right = Math.min(1, visible.position(span.end()));
    at(mark.absolute(0, 0), left);
    mark.style().width = Len.percent((float) (right - left));
    return mark;
  }

  static double snapped(double value, int modifiers, TimeGrid grid, double duration) {
    double time = Math.clamp(value, 0, duration);
    if ((modifiers & Key.ALT) != 0 || time == duration) {
      return time;
    }
    return Math.clamp(grid.snap(time), 0, duration);
  }

  static List<TimeGrid.Tick> ticks(Theme theme, TimeViewport viewport, TimeGrid grid) {
    float width = viewport.width() > 0 ? viewport.width() : theme.size().field();
    double spacing = 2 * theme.size().controlLarge() / width;
    TimeSpan visible = viewport.visible();
    return grid.ticks(visible, Math.max(Math.ulp(visible.end()), visible.length() * spacing));
  }
}
