package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import java.time.LocalDate;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Two ISO date fields and a shared {@link Calendar} for an inclusive range. Keep a {@link State}
 * per picker. The app receives a complete, ordered {@link Range}, or null when cleared.
 *
 * <pre>{@code
 * Form.field("Report period",
 *     DateRangePicker.dateRangePicker(state.period, state.picker, state::period))
 * }</pre>
 *
 * <p>Incomplete, malformed or reversed input stays in the draft with its error. Alt+ArrowDown
 * in either field opens the calendar. Pick two days in either order, or the same day twice.
 * If just one field holds a valid date, pick the other day. Dismissing the calendar cancels
 * a pending pick and leaves the fields as they were.
 */
public final class DateRangePicker {

  private DateRangePicker() {}

  /** Both dates are included. The end may equal the start but cannot precede it. */
  public record Range(LocalDate from, LocalDate to) {
    public Range {
      Objects.requireNonNull(from, "from");
      Objects.requireNonNull(to, "to");
      if (from.isAfter(to)) {
        throw new IllegalArgumentException("The start date must not follow the end date");
      }
    }

    private static Range between(LocalDate first, LocalDate second) {
      return second.isBefore(first) ? new Range(second, first) : new Range(first, second);
    }
  }

  /** The calendar, its pending first day and the fallback draft for one picker. */
  public static final class State {
    private final DatePicker.State picker = new DatePicker.State();
    private LocalDate first;

    public boolean isOpen() {
      return picker.isOpen();
    }

    public void open() {
      picker.open();
    }

    public void close() {
      first = null;
      picker.close();
    }

    public void toggle() {
      if (isOpen()) {
        close();
      } else {
        open();
      }
    }

    /** The draft of both fields when an {@link Editing} does not supply one. */
    public ValueField.Draft draft() {
      return picker.draft();
    }
  }

  // One draft for the whole value, so Editing sees errors even between the two dates.
  // Single-line fields turn pasted line breaks into spaces.
  private static final Format<Range> FORMAT = Format.<Range>parsed(
          range -> range.from() + "\n" + range.to(), DateRangePicker::parse)
      .optional();

  private static Format.Parsed<Range> parse(String text) {
    int split = text.indexOf('\n');
    String from = text.substring(0, split);
    String to = text.substring(split + 1);
    Texts texts = Texts.CURRENT.get();
    LocalDate start = Format.DATE.parse(from).value();
    LocalDate end = Format.DATE.parse(to).value();
    if ((start == null && !from.isEmpty()) || (end == null && !to.isEmpty())) {
      return Format.Parsed.error(texts.expectedDate());
    }
    if (start == null || end == null) {
      return Format.Parsed.error(texts.bothDates());
    }
    return start.isAfter(end)
        ? Format.Parsed.error(texts.dateOrder())
        : Format.Parsed.of(new Range(start, end));
  }

  /**
   * @param value the current range, or null for none
   * @param state the picker's state
   * @param onChange receives a complete range, or null when cleared. A null handler disables the picker.
   */
  public static El dateRangePicker(Range value, State state, Consumer<? super Range> onChange) {
    return dateRangePicker(value, state, state.draft(), onChange);
  }

  /** Binds both fields to one prop, using its draft in an {@link Editing}. A read-only prop disables both. */
  public static El dateRangePicker(Prop<Range> value, State state) {
    ValueField.Draft draft = value.keepsDraft() ? value.draft() : state.draft();
    return Prop.shown(
        Theme.CURRENT.get(), dateRangePicker(value.get(), state, draft, value.onChange()), value);
  }

  private static El dateRangePicker(
      Range value, State state, ValueField.Draft draft, Consumer<? super Range> onChange) {
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    boolean enabled = onChange != null;
    if (!enabled) {
      state.close();
    }
    draft.show(FORMAT, value);
    String text = draft.text();
    int split = text.indexOf('\n');
    String from = split < 0 ? "" : text.substring(0, split);
    String to = text.substring(split + 1);
    El start = TextField.textField(
            from, texts.from(), enabled ? next -> edit(texts, draft, next, to, onChange) : null)
        .key("from")
        .grow(1)
        .basis(0)
        .minSize(0, 0);
    El end = TextField.textField(
            to, texts.to(), enabled ? next -> edit(texts, draft, from, next, onChange) : null)
        .key("to")
        .wFull();
    if (enabled) {
      DatePicker.openOnAltDown(start, state::open);
    }
    float button = theme.size().control();
    El box = DatePicker.embedField(
        texts.chooseDateRange(), end, state.picker, false, enabled, state::open, state::toggle);
    El fields = row()
        .role("group")
        .disabled(!enabled)
        .w(theme.size().field() + button + theme.space().l())
        .gap(theme.space().s())
        .align(Style.Align.CENTER)
        .children(
            start,
            Label.label(Label.Variant.MUTED, texts.rangeSeparator()),
            box.grow(1).basis(button).minSize(0, 0));
    Form.invalid(theme, fields, draft.error());
    Form.invalid(theme, start, draft.error());
    Form.invalid(theme, end, draft.error());
    if (!state.isOpen()) {
      return fields;
    }
    if (state.picker.calendar.cursor == null && draft.error() != null) {
      LocalDate fromDate = Format.DATE.parse(from).value();
      LocalDate toDate = Format.DATE.parse(to).value();
      if (fromDate == null || toDate == null) {
        state.first = fromDate == null ? toDate : fromDate;
      }
    }
    return fields.overlay(calendar(value, state, draft, onChange));
  }

  private static void edit(
      Texts texts,
      ValueField.Draft draft,
      String from,
      String to,
      Consumer<? super Range> onChange) {
    draft.edit(texts, FORMAT, from.isEmpty() && to.isEmpty() ? "" : from + "\n" + to, onChange);
  }

  private static El calendar(
      Range value, State state, ValueField.Draft draft, Consumer<? super Range> onChange) {
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    LocalDate first = state.first;
    Range shown = value;
    if (first != null) {
      LocalDate cursor = state.picker.calendar.cursor;
      shown = Range.between(first, cursor == null ? first : cursor);
    }
    El days = Calendar.content(
        DatePicker.CLOCK.get(),
        state.picker.calendar,
        shown == null ? null : shown.from(),
        shown == null ? null : shown.to(),
        day -> {
          if (first == null) {
            state.first = day;
          } else {
            draft.choose(texts, FORMAT, Range.between(first, day), onChange);
            state.close();
          }
        },
        true);
    El clear = Button.button(
            Button.Variant.GHOST,
            texts.clear(),
            () -> {
              draft.choose(texts, FORMAT, null, onChange);
              state.close();
            },
            Button.options().size(Button.Size.SMALL))
        .key("clear");
    El footer = row()
        .align(Style.Align.CENTER)
        .gap(theme.space().s())
        .children(
            Label.label(
                    Label.Variant.MUTED,
                    first == null ? texts.chooseFirstDate() : texts.chooseSecondDate())
                .grow(1),
            clear);
    return DatePicker.popup(
        theme,
        state.picker,
        texts.chooseDateRange(),
        days.children(Divider.divider(), footer),
        state::close);
  }
}
