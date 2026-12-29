package com.rethinkj.ui.timeline;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The scale of a ruler and the snapping of edits. Time uses the app's units throughout. A beat
 * grid can use beats or ticks, a seconds grid uses seconds. Neither runs a clock or converts tempo.
 * Implement this interface for a custom scale.
 */
public interface TimeGrid {
  /** A labeled major tick or an unlabeled subdivision. */
  record Tick(double time, String label) {
    public Tick {
      if (!(time >= 0 && Double.isFinite(time))) {
        throw new IllegalArgumentException("Expected a finite nonnegative tick time");
      }
    }
  }

  /** The distance of a keyboard step, positive and finite. */
  double step();

  /** The text of a position, as shown for a playhead. */
  String format(double time);

  /**
   * Ticks in time order, in the visible interval. Leave at least {@code spacing} time units
   * between labels. A null label gives a shorter mark.
   */
  List<Tick> ticks(TimeSpan visible, double spacing);

  /** The nearest grid time, ties toward later times. */
  default double snap(double time) {
    double unit = step();
    double steps = time / unit;
    return Double.isFinite(steps) ? Math.floor(steps + 0.5) * unit : time;
  }

  /** Time in beats, with one-based bar and beat labels. Four divisions give a quarter-beat step. */
  static TimeGrid beats(int beatsPerBar, int divisions) {
    return beats(beatsPerBar, divisions, 1);
  }

  /**
   * A beat grid in the app's own units. For a clock of 960 ticks per quarter note in common
   * time use 4 beats per bar, 960 units per beat and 4 divisions for sixteenths or 6 for
   * sixteenth-note triplets. The viewport, edits and playhead all stay in ticks.
   */
  static TimeGrid beats(int beatsPerBar, int divisions, double unitsPerBeat) {
    if (beatsPerBar < 1 || divisions < 1) {
      throw new IllegalArgumentException("Expected positive beats per bar and divisions per beat");
    }
    if (!(unitsPerBeat / divisions > 0 && Double.isFinite(unitsPerBeat * beatsPerBar))) {
      throw new IllegalArgumentException(
          "Expected a finite positive scale for beats and divisions");
    }
    return new RegularGrid(unitsPerBeat / divisions, beatsPerBar, divisions, unitsPerBeat);
  }

  /** Time in seconds, labeled in minutes and seconds with millisecond precision. */
  static TimeGrid seconds(double step) {
    if (!(step > 0 && Double.isFinite(step))) {
      throw new IllegalArgumentException("Expected a positive finite step");
    }
    return new RegularGrid(step, 0, 0, 0);
  }
}

/** A zero-based grid. The spacing of edits is independent of which ticks have room for labels. */
record RegularGrid(double step, int beats, int divisions, double unitsPerBeat) implements TimeGrid {
  @Override
  public double snap(double time) {
    if (beats != 0 || !Double.isFinite(time)) {
      return TimeGrid.super.snap(time);
    }
    // A decimal tie such as 0.15 / 0.1 can land just below one and a half in binary.
    BigDecimal increment = BigDecimal.valueOf(step);
    RoundingMode rounding = time < 0 ? RoundingMode.HALF_DOWN : RoundingMode.HALF_UP;
    return BigDecimal.valueOf(time)
        .divide(increment, 0, rounding)
        .multiply(increment)
        .doubleValue();
  }

  @Override
  public String format(double time) {
    TimelineTexts texts = TimelineTexts.CURRENT.get();
    if (beats == 0) {
      return texts.time(Math.round(time * 1000));
    }
    long index = Math.round(time / step);
    long beat = index / divisions;
    return texts.beat(beat / beats + 1, (int) (beat % beats) + 1, (int) (index % divisions) + 1);
  }

  @Override
  public List<Tick> ticks(TimeSpan visible, double spacing) {
    Objects.requireNonNull(visible, "visible");
    if (!(spacing > 0 && Double.isFinite(spacing))) {
      throw new IllegalArgumentException("Expected a positive finite spacing");
    }
    // A caller can ask for arbitrarily close labels. Bound the work to a screenful.
    double minimum = Math.max(spacing, visible.length() / 2048);
    double major = beats == 0 ? secondsInterval(minimum) : beatInterval(minimum);
    int parts = parts(major);
    double unit = major / parts;
    // Dividing a tick at the left edge can round its index slightly upward.
    double first = Math.floor(visible.start() / unit);
    int count = (int) Math.ceil(visible.length() / unit) + 1;
    List<Tick> ticks = new ArrayList<>();
    for (int i = 0; i <= count; i++) {
      double index = first + i;
      double time = index * unit;
      if (time >= visible.start() && time < visible.end()) {
        ticks.add(new Tick(time, index % parts == 0 ? format(time) : null));
      }
    }
    return ticks;
  }

  private double beatInterval(double minimum) {
    if (minimum <= step) {
      return step;
    }
    if (minimum <= unitsPerBeat) {
      return unitsPerBeat;
    }
    double bar = beats * unitsPerBeat;
    double bars = Math.max(1, minimum / bar);
    return bar * Math.pow(2, Math.ceil(Math.log(bars) / Math.log(2)));
  }

  private static double secondsInterval(double minimum) {
    double amount = Math.max(0.001, minimum);
    if (amount > 5) {
      for (int interval : new int[] {10, 15, 30, 60, 120, 300, 600, 900, 1800}) {
        if (amount <= interval) {
          return interval;
        }
      }
      return 3600 * Math.pow(2, Math.ceil(Math.log(Math.max(1, amount / 3600)) / Math.log(2)));
    }
    double power = Math.pow(10, Math.floor(Math.log10(amount)));
    if (amount <= power) {
      return power;
    }
    if (amount <= 2 * power) {
      return 2 * power;
    }
    return amount <= 5 * power ? 5 * power : 10 * power;
  }

  private static int secondParts(double major) {
    if (major == 15 || major == 900) {
      return 3;
    }
    if (major == 30 || major == 60 || major == 1800 || major == 3600) {
      return 6;
    }
    if (major == 120 || major > 3600) {
      return 4;
    }
    return 5;
  }

  private int parts(double major) {
    if (beats == 0) {
      return secondParts(major);
    }
    if (major == unitsPerBeat) {
      return divisions <= 8 ? divisions : 1;
    }
    if (major == beats * unitsPerBeat) {
      return beats <= 8 ? beats : 1;
    }
    return major > beats * unitsPerBeat ? 2 : 1;
  }
}
