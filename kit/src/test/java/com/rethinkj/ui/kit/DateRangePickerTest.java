package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.DateRangePicker.Range;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DateRangePickerTest {
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
  private static final Clock FIXED =
      Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);

  @TempDir
  Path out;

  private final DateRangePicker.State picker = new DateRangePicker.State();

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  private void run(App<?> app, String script) throws IOException {
    Script.run(script + "\nframe\n", app, out);
  }

  @Test
  void picksAcrossMonthsInEitherOrderAndCanCancelOrClear() throws IOException {
    List<Range> changes = new ArrayList<>();
    App<List<Range>> app = new App<>(
            changes,
            ranges -> col()
                .wFull()
                .hFull()
                .child(DateRangePicker.dateRangePicker(
                    ranges.isEmpty() ? null : ranges.getLast(), picker, ranges::add)))
        .provide(DatePicker.CLOCK, s -> FIXED);

    run(app, """
        size 320 380
        frame
        focus #from
        key ArrowDown alt
        frame
        advance 1
        frame
        key ArrowRight
        key Enter
        """);
    assertTrue(picker.isOpen());
    assertTrue(changes.isEmpty());
    assertTrue(app.tree().dump().contains("Choose second date"));
    run(app, "key ArrowLeft\nkey ArrowLeft");
    assertEquals(List.of("2026-11-29", "2026-11-30", "2026-12-01"), selectedDays(app));
    assertTrue(changes.isEmpty());
    run(app, "key Space");
    assertFalse(picker.isOpen());
    assertEquals(List.of(new Range(TODAY.minusDays(1), TODAY.plusDays(1))), changes);
    assertEquals("from", app.focused().key());

    run(app, """
        press role=button label="Choose date range"
        frame
        advance 1
        frame
        """);
    assertEquals(List.of("2026-11-29", "2026-11-30", "2026-12-01"), selectedDays(app));

    run(app, """
        press role=gridcell label="2026-11-19"
        frame
        key Escape
        frame
        advance 1
        frame
        focus #to
        key ArrowDown alt
        frame
        advance 1
        frame
        press role=gridcell label="2026-11-30"
        """);
    assertEquals(1, changes.size());
    run(app, "press role=gridcell label=\"2026-11-30\"");
    assertEquals(new Range(TODAY, TODAY), changes.getLast());
    run(app, """
        press role=button label="Choose date range"
        frame
        advance 1
        frame
        press #clear
        """);
    assertNull(changes.getLast());
    assertFalse(picker.isOpen());
  }

  private static List<String> selectedDays(App<?> app) {
    return app.tree()
        .dump()
        .lines()
        .filter(line -> line.contains("role=gridcell") && line.contains(" selected"))
        .map(line -> line.split("\"")[1])
        .toList();
  }

  @Test
  void keepsBothTypedDatesUntilValidAndCompletesAPartialDraftInTheCalendar() throws IOException {
    Editing<Range> editing = Editing.of(null);
    App<Editing<Range>> app = new App<>(
            editing,
            e -> col()
                .wFull()
                .hFull()
                .child(Form.form(
                    Form.Labels.ABOVE,
                    Form.field("Zeitraum", DateRangePicker.dateRangePicker(e.root(), picker)))))
        .provide(Texts.CURRENT, s -> new GermanTexts())
        .provide(DatePicker.CLOCK, s -> FIXED);
    run(app, """
        size 320 380
        frame
        focus role=textbox label="Von"
        type "2026-11-30"
        """);
    assertFalse(editing.valid());
    assertNull(editing.value());
    assertTrue(app.tree().dump().contains("Beide Daten eingeben"));
    run(app, "key Tab\ntype \"2026-11-29\"");
    assertFalse(editing.valid());
    assertNull(editing.value());
    assertEquals(new GermanTexts().dateOrder(), editing.root().error());
    run(app, "key A control\ntype \"2026-12-02\"");
    assertTrue(editing.valid());
    Range range = new Range(TODAY, TODAY.plusDays(2));
    assertEquals(range, editing.value());

    run(app, "key A control\ntype \"2026-02-30\"");
    assertFalse(editing.valid());
    assertEquals(new GermanTexts().expectedDate(), editing.root().error());
    assertEquals(range, editing.value());
    run(app, """
        key ArrowDown alt
        frame
        advance 1
        frame
        press role=gridcell label="2026-12-03"
        """);
    assertTrue(editing.valid());
    assertEquals(new Range(TODAY, TODAY.plusDays(3)), editing.value());
    assertFalse(picker.isOpen());
  }
}
