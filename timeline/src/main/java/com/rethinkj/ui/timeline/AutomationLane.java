package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.timeline.AutomationCurve.Shape.HOLD;

import com.rethinkj.ui.Band;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.AutomationCurve.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;

/**
 * An editable automation curve on the same axis as a {@link Ruler}. Double-click to add a point,
 * drag one to move it, hold Alt to bypass snapping, or press Escape to cancel. H switches between
 * a straight line and a held value. Delete removes the selected point.
 */
public final class AutomationLane {
  private AutomationLane() {}

  /** The selected point in one view. Keep this in the app state alongside the curve. */
  public static final class State {
    private int selected = -1;
    AutomationCurve current;
    boolean dragging;

    /** The selected index, or -1 for no selection. */
    public int selected() {
      return selected;
    }

    /** Selects a point by index. Pass -1 to clear the selection. */
    public void select(int index) {
      if (index < -1) {
        throw new IllegalArgumentException("Expected a point index or -1");
      }
      selected = index;
    }
  }

  /** Drawing and gesture options for a lane. */
  public static final class Options {
    private Integer color;
    private double playhead = Double.NaN;
    private DoubleFunction<String> format;
    private Consumer<Drag.Phase> gesture;

    private Options() {}

    /** A curve color as 0xAARRGGBB. Defaults to the first chart color. */
    public Options color(int argb) {
      color = argb;
      return this;
    }

    /** Show the playhead at the given time. */
    public Options playhead(double time) {
      if (!(time >= 0 && Double.isFinite(time))) {
        throw new IllegalArgumentException("Expected a finite nonnegative playhead");
      }
      playhead = time;
      return this;
    }

    /** Formats a point's normalized value in the tree. Defaults to a percentage. */
    public Options format(DoubleFunction<String> formatter) {
      format = formatter;
      return this;
    }

    /**
     * Brackets point drags with START and END or CANCEL, for example to group undo. Canceling
     * with Escape restores the original curve before reporting CANCEL. If another view has
     * replaced the curve, the drag reports CANCEL without overwriting it. Single edits need no bracket.
     */
    public Options onGesture(Consumer<Drag.Phase> handler) {
      gesture = handler;
      return this;
    }
  }

  /** Default lane options. */
  public static Options options() {
    return new Options();
  }

  /** A lane with default {@link #options()}. */
  public static El automationLane(
      TimeViewport viewport,
      TimeGrid grid,
      State state,
      AutomationCurve curve,
      Consumer<AutomationCurve> onChange) {
    return automationLane(viewport, grid, state, curve, onChange, options());
  }

  /**
   * @param viewport the part of the time axis to show
   * @param grid the time grid for snapping and labels
   * @param state selection for this view
   * @param curve the ordered points, all within the duration
   * @param onChange receives a new curve for each edit, or null for a read-only lane
   * @param options appearance, playhead and gesture notifications
   */
  public static El automationLane(
      TimeViewport viewport,
      TimeGrid grid,
      State state,
      AutomationCurve curve,
      Consumer<AutomationCurve> onChange,
      Options options) {
    Objects.requireNonNull(viewport, "viewport");
    Objects.requireNonNull(grid, "grid");
    Objects.requireNonNull(state, "state");
    Objects.requireNonNull(curve, "curve");
    Objects.requireNonNull(options, "options");
    if (options.playhead > viewport.duration()
        || !curve.points().isEmpty() && curve.points().getLast().time() > viewport.duration()) {
      throw new IllegalArgumentException("Playhead and points must be inside the timeline");
    }
    state.current = onChange == null ? null : curve;
    Theme theme = Theme.CURRENT.get();
    TimeSpan visible = viewport.visible();
    float inset = theme.size().handle();
    El lane = el().wFull()
        .h(theme.size().controlLarge() * 3)
        .clip()
        .role("group")
        .label(TimelineTexts.CURRENT.get().automation())
        .fill(theme.surface().input())
        .onResize((width, height) -> viewport.width(width))
        .child(Axis.lines(theme, viewport, grid));
    El plot = el().key("plot").wFull().grow(1).minSize(0, 0).inert();
    lane.child(el().absolute(0, 0).wFull().hFull().padding(inset, 0).inert().child(plot));
    if (!curve.points().isEmpty()) {
      int ink = options.color == null ? theme.chart().color(0) : options.color;
      new Drawing(theme, ink).draw(plot, visible, curve, grid, state.selected(), options.format);
    }
    El line = Axis.playhead(theme, visible, options.playhead);
    if (line != null) {
      lane.child(line);
    }
    if (onChange != null) {
      new AutomationInput(viewport, grid, state, curve, onChange, options.gesture)
          .install(lane, inset, theme);
    }
    return viewport.navigate(lane);
  }

  /** Only the visible points and the two segments crossing the edges need geometry. */
  private static final class Drawing {
    private final Theme theme;
    private final int ink;
    private final int fill;
    private final List<Segment> lines = new ArrayList<>();
    private final List<Band> area = new ArrayList<>();

    private Drawing(Theme theme, int ink) {
      this.theme = theme;
      this.ink = ink;
      fill = Colors.alpha(ink, theme.chart().area());
    }

    private void draw(
        El plot,
        TimeSpan visible,
        AutomationCurve curve,
        TimeGrid grid,
        int selected,
        DoubleFunction<String> format) {
      List<Point> points = curve.points();
      int first = curve.lowerBound(visible.start());
      boolean hold = first > 0 && points.get(first - 1).shape() == HOLD;
      float left = 0;
      float height = (float) (1 - curve.valueAt(visible.start()));
      for (int i = first; i < points.size(); i++) {
        Point point = points.get(i);
        if (point.time() > visible.end()) {
          break;
        }
        float x = (float) visible.position(point.time());
        float y = (float) (1 - point.value());
        if (x > left || y != height) {
          connect(left, height, x, y, hold);
        }
        El grip = handle(point, i == selected, grid, format).key("point-" + i);
        Axis.at(grip.absolute(0, 0), x);
        grip.style().top = Len.percent(y);
        plot.child(grip);
        left = x;
        height = y;
        hold = point.shape() == HOLD;
      }
      if (left < 1) {
        connect(left, height, 1, (float) (1 - curve.valueAt(visible.end())), hold);
      }
      plot.segmentSpace(1, 1).bands(area).segments(lines);
    }

    private void connect(float x1, float y1, float x2, float y2, boolean hold) {
      float stroke = theme.size().indicator();
      // Two distinct times can share one layout coordinate. Keep their vertical transition.
      if (x1 == x2) {
        lines.add(new Segment(x1, y1, x2, y2, stroke, ink));
        return;
      }
      float end = hold ? y1 : y2;
      area.add(new Band(x1, y1, 1, x2, end, 1, fill));
      lines.add(new Segment(x1, y1, x2, end, stroke, ink));
      if (hold && y1 != y2) {
        lines.add(new Segment(x2, y1, x2, y2, stroke, ink));
      }
    }

    private El handle(Point point, boolean selected, TimeGrid grid, DoubleFunction<String> format) {
      TimelineTexts texts = TimelineTexts.CURRENT.get();
      float size = selected ? theme.space().l() : theme.space().m();
      boolean held = point.shape() == HOLD;
      El grip = el().size(size, size)
          .radius(held ? 0 : size / 2)
          .fill(selected ? theme.text().primary() : theme.surface().input())
          .border(theme.size().indicator(), ink)
          .role("slider")
          .selected(selected)
          .label(texts.point(grid.format(point.time()), held))
          .value(format == null ? texts.percentage(point.value()) : format.apply(point.value()));
      grip.style().marginLeft = Len.px(-size / 2);
      grip.style().marginTop = Len.px(-size / 2);
      return grip;
    }
  }
}
