package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link Calendar}: standalone keyboard/pointer picking, month state, controlled sync, and read-only mode. */
class CalendarTest {

  private static final Clock FIXED =
      Clock.fixed(Instant.parse("2026-11-22T10:00:00Z"), ZoneOffset.UTC);

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  @Test
  void navigatesPicksTracksShownMonthAndDoesNotStealFocusOnMount() throws IOException {
    final class State {
      LocalDate day = LocalDate.of(2026, 11, 28);
      final Calendar.State calendar = new Calendar.State();
      final Calendar.State readonly = new Calendar.State();
    }
    State state = new State();
    assertNull(state.calendar.shown());
    Theme theme = Theme.DARK;
    App<State> app = new App<>(
            state,
            s -> col()
                .wFull()
                .hFull()
                .padding(theme.space().l())
                .gap(theme.space().l())
                .fill(theme.surface().window())
                .children(
                    Calendar.calendar(s.day, s.calendar, d -> s.day = d).key("editable"),
                    Calendar.calendar(Prop.of(() -> s.day, null), s.readonly).key("readonly")))
        .provide(Theme.CURRENT, s -> theme)
        .provide(DatePicker.CLOCK, s -> FIXED);
    app.textRendering(TextRendering.LINUX);

    // Mount must not take focus; initial shown month, today and selected day are set.
    Script.run("size 260 520 scale 2\nframe\n", app, out.resolve("mount"));
    assertNull(app.focused());
    assertEquals(YearMonth.of(2026, 11), state.calendar.shown());
    String mounted = app.tree().dump();
    assertTrue(mounted.contains("label=\"2026-11-22\"") && mounted.contains("current"), mounted);
    assertTrue(mounted.contains("label=\"2026-11-28\"") && mounted.contains("selected"), mounted);
    assertTrue(
        mounted.contains("role=grid label=\"November 2026\" ") && mounted.contains("disabled"),
        mounted);

    // Month button updates state.shown() on both editable and read-only calendars.
    Script.run("""
        press #next-month in #editable
        frame
        press #previous-month in #readonly
        frame
        """, app, out.resolve("months"));
    assertEquals(YearMonth.of(2026, 12), state.calendar.shown());
    assertEquals(YearMonth.of(2026, 10), state.readonly.shown());

    // Pressing a day on the read-only calendar does nothing; keyboard navigation & Enter pick on
    // editable.
    Script.run("""
        press label="2026-10-15" in #readonly
        frame
        press label="2026-12-27" in #editable
        frame
        key ArrowRight
        key ArrowRight
        key ArrowRight
        key ArrowRight
        key ArrowRight
        frame
        key Enter
        frame
        """, app, out.resolve("pick"));
    // Pressing Dec 27 focuses the grid; +5 days = 2027-01-01.
    assertEquals(LocalDate.of(2027, 1, 1), state.day);
    assertEquals(YearMonth.of(2027, 1), state.calendar.shown());
    assertEquals(YearMonth.of(2027, 1), state.readonly.shown());

    // App-driven state.show(month) clamps the cursor day, and an external value change moves
    // shown().
    state.calendar.show(YearMonth.of(2026, 2));
    assertEquals(YearMonth.of(2026, 2), state.calendar.shown());
    app.invalidate();
    Script.run("frame\n", app, out.resolve("show"));
    assertTrue(
        app.tree().dump().contains("role=grid label=\"February 2026\""),
        app.tree().dump());

    state.day = LocalDate.of(2027, 5, 10);
    app.invalidate();
    Script.run("frame\n", app, out.resolve("external"));
    assertEquals(YearMonth.of(2027, 5), state.calendar.shown());
    assertTrue(
        app.tree().dump().contains("role=grid label=\"May 2027\""), app.tree().dump());

    // show() wins over a value change before the same build.
    state.day = LocalDate.of(2027, 6, 3);
    state.calendar.show(YearMonth.of(2027, 8));
    app.invalidate();
    Script.run("frame\n", app, out.resolve("both"));
    assertEquals(YearMonth.of(2027, 8), state.calendar.shown());
  }
}
