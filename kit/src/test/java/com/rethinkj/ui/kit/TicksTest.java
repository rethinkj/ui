package com.rethinkj.ui.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The nice ticks of a chart's value axis. */
class TicksTest {

  @Test
  void ticksAreNiceStepsAroundTheValues() {
    assertEquals(new Ticks(0, 400, List.of(0.0, 100.0, 200.0, 300.0, 400.0)), Ticks.nice(0, 340));
    assertEquals(
        new Ticks(-40, 100, List.of(-40.0, -20.0, 0.0, 20.0, 40.0, 60.0, 80.0, 100.0)),
        Ticks.nice(-25, 87));
    // a tiny range keeps decimal ticks without binary noise
    assertEquals(List.of(0.1, 0.15, 0.2, 0.25, 0.3), Ticks.nice(0.1, 0.3).values());
    assertEquals(
        List.of(1.0, 1.0002, 1.0004, 1.0006, 1.0008, 1.001),
        Ticks.nice(1.0001, 1.0009).values());
    // min equal to max widens around the value; zero to 0..1
    assertEquals(List.of(2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0), Ticks.nice(5, 5).values());
    assertEquals(new Ticks(0, 1, List.of(0.0, 0.2, 0.4, 0.6, 0.8, 1.0)), Ticks.nice(0, 0));
    // all NaN: 0 to 1
    assertEquals(Ticks.nice(0, 1), Ticks.nice(Double.NaN, Double.NaN));
    // a fixed range stays, its ticks inside it
    assertEquals(new Ticks(5, 95, List.of(20.0, 40.0, 60.0, 80.0)), Ticks.within(5, 95));
    assertEquals(List.of(0.1, 0.15, 0.2, 0.25, 0.3), Ticks.within(0.1, 0.3).values());
    // values a millisecond apart stay apart
    assertEquals(
        new Ticks(
            1.7e12,
            1.7e12 + 1,
            List.of(1.7e12, 1.7e12 + 0.2, 1.7e12 + 0.4, 1.7e12 + 0.6, 1.7e12 + 0.8, 1.7e12 + 1)),
        Ticks.nice(1.7e12, 1.7e12 + 1));
    // where doubles hold no step, the range's ends are the ticks
    assertEquals(
        List.of(1.0, Math.nextUp(1.0)), Ticks.within(1, Math.nextUp(1.0)).values());
    assertEquals(List.of(0.0, 1e-310), Ticks.within(0, 1e-310).values());
    assertEquals(Double.MAX_VALUE, Ticks.nice(0, Double.MAX_VALUE).max());
  }

  @Test
  void plainNumbersHaveNoNoise() {
    assertEquals("0.3", Ticks.plain(0.1 + 0.2));
    assertEquals("1200", Ticks.plain(1200));
    assertEquals("0", Ticks.plain(-0.0));
    assertEquals("-2.5", Ticks.plain(-2.5));
    assertEquals("1E+60", Ticks.plain(1e60));
  }
}
