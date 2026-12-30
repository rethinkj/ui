package com.rethinkj.ui.timeline;

import com.rethinkj.ui.Context;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import java.util.Objects;

/**
 * The visible part of a time axis, kept in the app's state. Give the same viewport to a ruler
 * and the lanes below it. All positions are relative to the visible span, so even at sample
 * resolution the layout stays as wide as the window.
 */
public final class TimeViewport {
  // A playlist handles the wheel across the full width, including any lanes built later as rows.
  final Context<Boolean> wheelOnTimeline = new Context<>(false);
  private final double duration;
  private TimeSpan visible;
  private float width;

  /** Initially shows the whole duration, starting at zero. */
  public TimeViewport(double duration) {
    visible = new TimeSpan(0, duration);
    this.duration = duration;
  }

  public double duration() {
    return duration;
  }

  /** A snapshot of the visible span, useful at the start of a drag. */
  public TimeSpan visible() {
    return visible;
  }

  /** Shows this part of the time axis. */
  public void show(TimeSpan span) {
    Objects.requireNonNull(span, "span");
    if (span.end() > duration) {
      throw new IllegalArgumentException("The view extends past the end of the timeline");
    }
    visible = span;
  }

  /** Moves by an amount of time, stopping at either end without changing the zoom. */
  public void pan(double amount) {
    if (!Double.isFinite(amount)) {
      throw new IllegalArgumentException("Expected a finite distance");
    }
    if (amount != 0) {
      place(visible.start() + amount, visible.length());
    }
  }

  /**
   * Magnifies by a positive factor around the given time, keeping that time in place unless
   * an end gets in the way. A factor of two shows half as much time.
   */
  public void zoom(double factor, double anchor) {
    zoom(factor, anchor, 0);
  }

  private void zoom(double factor, double anchor, double minimumSpan) {
    if (!(factor > 0 && Double.isFinite(factor) && Double.isFinite(anchor))) {
      throw new IllegalArgumentException("Expected a positive zoom factor and finite anchor");
    }
    // At the limit the rounded endpoints can be one ulp farther apart. Keep them fixed.
    if (factor > 1
        && minimumSpan > 0
        && visible.length() - minimumSpan <= Math.ulp(visible.end())) {
      return;
    }
    double at = Math.clamp(anchor, visible.start(), visible.end());
    double floor = Math.min(visible.length(), minimumSpan);
    double length =
        Math.clamp(visible.length() / factor, Math.max(Math.ulp(duration), floor), duration);
    place(at - visible.position(at) * length, length);
    // At a large offset, adding a fractional span can round the end just inside the limit.
    if (visible.length() < floor) {
      visible = visible.end() == duration
          ? new TimeSpan(Math.nextDown(visible.start()), duration)
          : new TimeSpan(visible.start(), Math.nextUp(visible.end()));
    }
  }

  private void place(double start, double length) {
    double span = Math.max(length, Math.ulp(duration));
    double left = Math.clamp(start, 0, duration - span);
    // Pin the far edge. Adding the span back can fall short by one ulp.
    visible =
        new TimeSpan(left, left == duration - span ? duration : Math.min(duration, left + span));
  }

  /** Pans just enough to bring the given time into view. */
  public void reveal(double time) {
    if (!(time >= 0 && time <= duration)) {
      throw new IllegalArgumentException("Expected a time inside the timeline");
    }
    if (time < visible.start()) {
      place(time, visible.length());
    } else if (time > visible.end()) {
      visible = new TimeSpan(Math.min(Math.nextDown(time), time - visible.length()), time);
    }
  }

  /** Show an offscreen block. A start exactly at the viewport's right edge is still invisible. */
  void revealBlock(TimeSpan span) {
    if (span.start() >= visible.end() && span.length() < visible.length()) {
      reveal(span.end());
    } else if (!visible.overlaps(span)) {
      place(span.start(), visible.length());
    }
  }

  /** The most recent width of the ruler, in logical pixels, or zero before layout. */
  public float width() {
    return width;
  }

  /**
   * Sets the width used to space ticks. A {@link Ruler} reports its width automatically. With
   * no ruler, use this from the container's {@link El#onResize} handler.
   */
  public void width(float pixels) {
    if (!(pixels >= 0 && Float.isFinite(pixels))) {
      throw new IllegalArgumentException("Expected a finite nonnegative width");
    }
    width = pixels;
  }

  /**
   * Installs the ruler's wheel controls on a lane of the same width. Control and the wheel zoom
   * about the pointer. Horizontal scrolling and Shift with the wheel pan. Plain vertical scrolling
   * remains available to the surrounding list. In a {@link Timeline.Options#playlistWheel(com.rethinkj.ui.ScrollState)
   * playlist}, the timeline handles navigation across all lanes that use this viewport.
   */
  public El navigate(El lane) {
    Objects.requireNonNull(lane, "lane");
    if (timelineHandlesWheel()) {
      return lane;
    }
    return lane.onWheel((dx, dy, modifiers, x, y) -> {
      double widthNow = lane.width();
      if (widthNow <= 0 || !Double.isFinite(widthNow)) {
        return false;
      }
      if (modifiers == Key.CONTROL && dy != 0) {
        wheelZoom(dy, x / widthNow, 0);
        return true;
      }
      boolean horizontal = Math.abs(dx) > Math.abs(dy);
      if ((modifiers == 0 && horizontal) || modifiers == Key.SHIFT) {
        pan((horizontal ? dx : dy) / widthNow * visible.length());
        return true;
      }
      return false;
    });
  }

  boolean timelineHandlesWheel() {
    return Boolean.TRUE.equals(wheelOnTimeline.get());
  }

  void wheelZoom(double delta, double fraction, double minimumSpan) {
    zoom(Math.pow(2, Math.clamp(-delta / 160, -8, 8)), visible.time(fraction), minimumSpan);
  }
}
