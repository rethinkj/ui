package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.render.Scene;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A standalone, keyboard-navigable month calendar that embeds in cards, popovers, and sidebars:
 * month header with previous/next buttons, localized weekday row, and a 6-week day grid.
 *
 * <pre>{@code
 * class State {
 *   LocalDate day = LocalDate.of(2026, 11, 28);
 *   final Calendar.State calendar = new Calendar.State();
 * }
 *
 * Calendar.calendar(state.day, state.calendar, value -> state.day = value)
 * }</pre>
 *
 * <p>The calendar is controlled: when the passed {@code value} changes from what {@link State} last
 * saw, the keyboard cursor moves to it and its month is shown. When {@code state} has nothing yet,
 * it starts at {@code value}, or today when {@code value} is null.
 *
 * <p>The day grid is one Tab stop: arrow keys move by a day or week, Home and End jump to the start
 * and end of the week, PageUp and PageDown switch months, Shift+PageUp and Shift+PageDown switch
 * years, and Enter or Space chooses the focused day. Passing a {@code null} handler makes the days
 * read-only (the grid is not focusable and cells cannot be pressed) while keeping the month
 * navigation buttons active.
 *
 * <p>Month names, weekday headers, and the first day of the week come from {@link Texts#CURRENT}.
 * Which day is marked as today comes from {@link DatePicker#CLOCK}. {@link DatePicker} embeds the
 * same calendar inside its popover.
 */
public final class Calendar {

  private Calendar() {}

  /**
   * Which month is shown and which day the keyboard is on; the app keeps one in its state per
   * calendar.
   */
  public static final class State {
    LocalDate cursor;
    YearMonth shown;
    LocalDate seen;
    boolean shownByApp; // show() since the last build: its month wins over a new value's

    /** The month currently shown, or null until the calendar has been built or {@link #show} set it. */
    public YearMonth shown() {
      return shown;
    }

    /**
     * Switches the calendar to {@code month}, keeping the keyboard cursor's day of the month where
     * it fits (clamping to the last day of {@code month}, or day 1 when no cursor is set yet).
     */
    public void show(YearMonth month) {
      Objects.requireNonNull(month, "month");
      shown = month;
      shownByApp = true;
      int day = cursor != null ? Math.min(cursor.getDayOfMonth(), month.lengthOfMonth()) : 1;
      cursor = month.atDay(day);
    }

    void reset() {
      cursor = null;
      shown = null;
      seen = null;
      shownByApp = false;
    }
  }

  /**
   * An embeddable month calendar.
   *
   * @param value the currently selected day, from the app's state; null for none
   * @param state the calendar's state, from the app's state
   * @param onChange receives each chosen day; null disables choosing days while keeping month
   *     navigation active
   */
  public static El calendar(LocalDate value, State state, Consumer<? super LocalDate> onChange) {
    Objects.requireNonNull(state, "state");
    return content(DatePicker.CLOCK.get(), state, value, null, onChange, false);
  }

  /**
   * A month calendar bound to a {@link Prop}; a prop that cannot be written disables choosing days
   * while keeping month navigation active.
   */
  public static El calendar(Prop<LocalDate> value, State state) {
    Objects.requireNonNull(value, "value");
    Theme theme = Theme.CURRENT.get();
    return Prop.shown(theme, calendar(value.get(), state, value.onChange()), value);
  }

  /**
   * Builds the month header, weekday row, and 6-week day grid shared by both pickers.
   *
   * @param through the other end of an inclusive range, or null for a single day
   * @param popup in a popup that resets its state on opening: the grid takes the focus on mount
   *     and does not follow later changes of {@code chosen}
   */
  static El content(
      Clock clock,
      State state,
      LocalDate chosen,
      LocalDate through,
      Consumer<? super LocalDate> onPick,
      boolean popup) {
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    LocalDate today = LocalDate.now(clock);
    if (!popup && !Objects.equals(chosen, state.seen)) {
      state.seen = chosen;
      if (chosen != null && !state.shownByApp) {
        state.cursor = chosen;
        state.shown = YearMonth.from(chosen);
      }
    }
    if (state.cursor == null) {
      state.cursor = chosen != null ? chosen : today;
    }
    if (state.shown == null) {
      state.shown = YearMonth.from(state.cursor);
    }
    state.shownByApp = false;
    YearMonth shown = state.shown;
    String monthYear = texts.month(shown.getMonth()) + " " + shown.getYear();

    // Header: month and year left, previous/next month buttons right.
    El prev = Button.icon(
            Button.Variant.GHOST,
            Symbol.CHEVRON_LEFT,
            texts.previousMonth(),
            () -> stepMonth(state, -1),
            Button.options().size(Button.Size.SMALL))
        .key("previous-month");
    El next = Button.icon(
            Button.Variant.GHOST,
            Symbol.CHEVRON_RIGHT,
            texts.nextMonth(),
            () -> stepMonth(state, 1),
            Button.options().size(Button.Size.SMALL))
        .key("next-month");
    El header = row()
        .align(Style.Align.CENTER)
        .gap(theme.space().xs())
        .children(
            Label.label(Label.Variant.STRONG, monthYear)
                .key("month")
                .role("heading")
                .level(3)
                .grow(1),
            prev,
            next);

    // Weekday row starting at Texts.firstDayOfWeek().
    float cellSize = theme.size().control();
    float cellGap = theme.space().s();
    Theme.TextStyle small = theme.type().small();
    Theme.TextStyle body = theme.type().body();
    DayOfWeek firstDow = texts.firstDayOfWeek();
    El weekdays = row().justify(Style.Content.SPACE_BETWEEN).gap(cellGap);
    for (int i = 0; i < 7; i++) {
      DayOfWeek dow = firstDow.plus(i);
      weekdays.child(el().role("columnheader")
          .label(texts.weekday(dow))
          .w(cellSize)
          .center()
          .child(El.text(texts.weekdayShort(dow))
              .font(small.font().get())
              .fontSize(small.size())
              .color(theme.text().muted())));
    }

    // 6-week day grid: one focusable Tab stop with its own key handler when interactive.
    LocalDate firstOfMonth = shown.atDay(1);
    int offset = Math.floorMod(firstOfMonth.getDayOfWeek().getValue() - firstDow.getValue(), 7);
    LocalDate start = firstOfMonth.minusDays(offset);
    boolean interactive = onPick != null;
    El grid = col()
        .key("days")
        .role("grid")
        .label(monthYear)
        .disabled(!interactive)
        .gap(theme.space().xs());
    if (interactive) {
      grid.focusable().focusRing(0).onKey(k -> gridKey(k, state, firstDow, onPick));
      if (popup) {
        grid.autofocus();
      }
    }
    El[] cursorTarget = {null};
    float dot = theme.size().dot();
    float stroke = theme.size().stroke();
    for (int week = 0; week < 6; week++) {
      El weekRow = row().justify(Style.Content.SPACE_BETWEEN).gap(cellGap);
      for (int col = 0; col < 7; col++) {
        LocalDate day = start.plusDays(week * 7L + col);
        boolean inMonth = YearMonth.from(day).equals(shown);
        boolean isChosen = day.equals(chosen) || day.equals(through);
        boolean between = through != null && day.isAfter(chosen) && day.isBefore(through);
        boolean isToday = day.equals(today);
        int textColor = isChosen
            ? theme.text().onAccent()
            : inMonth ? theme.text().primary() : theme.text().muted();
        El cell = el().role("gridcell")
            .label(day.toString())
            .selected(isChosen || between)
            .current(isToday)
            .size(cellSize, cellSize)
            .shrink(0)
            .center()
            .radius(theme.radius().small())
            .child(El.text(Integer.toString(day.getDayOfMonth()))
                .font(body.font().get())
                .fontSize(body.size())
                .color(textColor));
        if (isChosen) {
          cell.fill(theme.accent().color());
        } else if (between) {
          cell.fill(theme.accent().selection());
        }
        if (interactive) {
          // A moving range endpoint needs its accent fill in the same frame as its new text color.
          cell.cursor(Cursor.POINTER)
              .motion(through == null ? theme.motion().feedback() : null)
              .onPress(() -> {
                state.cursor = day;
                state.shown = YearMonth.from(day);
                onPick.accept(day);
              });
          if (isChosen) {
            cell.whenHovered(e -> e.fill(theme.accent().hover()))
                .whenPressed(e -> e.fill(theme.accent().pressed()));
          } else {
            cell.whenHovered(e -> e.fill(theme.surface().hover()))
                .whenPressed(e -> e.fill(theme.surface().pressed()));
          }
        }
        if (isToday) {
          El mark = el().size(dot, dot)
              .radius(dot / 2)
              .fill(isChosen ? theme.text().onAccent() : theme.accent().edge())
              .inert();
          Style at = mark.style();
          at.position = Style.Position.ABSOLUTE;
          at.bottom = Len.px(stroke);
          at.left = Len.px((cellSize - dot) / 2);
          cell.child(mark);
        }
        if (interactive && day.equals(state.cursor)) {
          if (isChosen) {
            float outset = stroke + Scene.RING;
            El ring = el().size(cellSize + 2 * outset, cellSize + 2 * outset)
                .radius(theme.radius().small() + outset)
                .border(Scene.RING, 0)
                .inert();
            Style at = ring.style();
            at.position = Style.Position.ABSOLUTE;
            at.left = Len.px(-outset);
            at.top = Len.px(-outset);
            cell.child(ring);
            cursorTarget[0] = ring;
          } else {
            cursorTarget[0] = cell;
          }
        }
        weekRow.child(cell);
      }
      grid.child(weekRow);
    }
    if (cursorTarget[0] != null) {
      El target = cursorTarget[0];
      grid.whenFocused(e -> target.border(Scene.RING, theme.accent().edge()));
    }
    return col().gap(theme.space().s()).children(header, weekdays, grid);
  }

  private static void stepMonth(State state, int delta) {
    state.show(state.shown.plusMonths(delta));
  }

  private static boolean gridKey(
      Key k, State state, DayOfWeek firstDow, Consumer<? super LocalDate> onPick) {
    int mods = k.modifiers();
    LocalDate cursor = state.cursor;
    if (cursor == null) {
      return false;
    }
    String name = k.name();
    if (mods == 0 && (name.equals("Enter") || name.equals("NumpadEnter") || name.equals("Space"))) {
      if (!k.repeat()) {
        onPick.accept(cursor);
      }
      return true;
    }
    int offset = Math.floorMod(cursor.getDayOfWeek().getValue() - firstDow.getValue(), 7);
    LocalDate next = switch (mods) {
      case 0 ->
        switch (name) {
          case "ArrowLeft" -> cursor.minusDays(1);
          case "ArrowRight" -> cursor.plusDays(1);
          case "ArrowUp" -> cursor.minusWeeks(1);
          case "ArrowDown" -> cursor.plusWeeks(1);
          case "Home" -> cursor.minusDays(offset);
          case "End" -> cursor.plusDays(6L - offset);
          case "PageUp" -> cursor.minusMonths(1);
          case "PageDown" -> cursor.plusMonths(1);
          default -> null;
        };
      case Key.SHIFT ->
        switch (name) {
          case "PageUp" -> cursor.minusYears(1);
          case "PageDown" -> cursor.plusYears(1);
          default -> null;
        };
      default -> null;
    };
    if (next == null) {
      return false;
    }
    state.cursor = next;
    state.shown = YearMonth.from(next);
    return true;
  }
}
