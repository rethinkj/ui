package com.rethinkj.ui.window;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The loop's wait decisions, without a display or a running clock. */
class WindowLoopWaitTest {

  @Test
  void aTimerWaitsOnlyForTheTimeLeftAfterTheFrame() {
    double delay = 1.0 / 30;
    assertEquals(34, WindowLoop.changeWaitMillis(delay, 0));
    assertEquals(9, WindowLoop.changeWaitMillis(delay, 25_000_000));
    assertEquals(8, WindowLoop.changeWaitMillis(delay, 25_500_000), "round only the remainder");
    assertEquals(1, WindowLoop.changeWaitMillis(delay, 42_000_000), "the frame overran");
    assertEquals(1, WindowLoop.changeWaitMillis(0, 0), "yield between immediate actions");
    assertEquals(-1, WindowLoop.changeWaitMillis(Double.POSITIVE_INFINITY, 25_000_000), "idle");
  }

  @Test
  void inputWaitsForTheRefreshAfterTheLastFrameAndInputAfterAPauseNot() {
    long refresh = 16_000_000;
    assertEquals(10_000_000, WindowLoop.holdBack(6_000_000, refresh, true));
    assertEquals(0, WindowLoop.holdBack(16_000_000, refresh, true), "a refresh has passed");
    assertEquals(0, WindowLoop.holdBack(500_000_000, refresh, true), "after a pause");
    assertEquals(0, WindowLoop.holdBack(6_000_000, refresh, false), "no input: nothing waits");
  }
}
