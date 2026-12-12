package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Button.Variant.GHOST;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.function.IntConsumer;

/**
 * Previous and next buttons around the current page of a table or list. Press the page to
 * choose from a scrolling list or type a page number and press Enter. Only the pages in view
 * have rows. The app supplies the page and the count and loads the requested page itself.
 *
 * <p>Tab reaches the current page. Left and Right request the previous and next pages without
 * wrapping, Home and End the first and last. Enter or Space opens the picker. Escape closes
 * it without requesting a page.
 */
public final class Pagination {

  private Pagination() {}

  /** The page picker's state between builds. Keep one per pagination control. */
  public static final class State {
    private final Popover.State picker = new Popover.State();
    private String text = "";
    private int highlight;

    private void toggle(int page) {
      text = "";
      highlight = page - 1;
      picker.toggle();
    }
  }

  /**
   * @param page the current page, starting at 1. A page outside the range shows at the nearest
   *     end without calling the handler
   * @param pageCount the number of pages, zero for no results
   * @param state the picker's state, kept by the app
   * @param onChange told the requested page, starting at 1, only when different from the one
   *     shown. Null disables the control, as do fewer than two pages
   * @throws IllegalArgumentException if the count is negative
   */
  public static El pagination(int page, int pageCount, State state, IntConsumer onChange) {
    if (pageCount < 0) {
      throw new IllegalArgumentException("Negative page count: " + pageCount);
    }
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    int current = pageCount == 0 ? 0 : Math.clamp(page, 1, pageCount);
    boolean enabled = pageCount > 1 && onChange != null;
    String title = pageCount == 0 ? texts.noResults() : texts.pageOf(current, pageCount);
    if (!enabled) {
      state.picker.close();
    }
    El pageButton = Select.box(
            theme,
            title,
            null,
            null,
            null,
            state.picker.isOpen(),
            enabled ? () -> state.toggle(current) : null)
        .role("button")
        .key("page")
        .keepFocus()
        .minSize(0, 0)
        .grow(1);
    pageButton.style().width = Len.FIT_CONTENT;
    if (enabled) {
      pageButton.onKey(
          key -> !state.picker.isOpen() && navigate(key, current, pageCount, onChange));
    }
    if (state.picker.isOpen()) {
      Popover.popover(
          pageButton,
          state.picker,
          texts.goToPage(),
          picker(theme, texts, current, pageCount, state, onChange));
    } else {
      Tooltip.whenShortened(pageButton.expanded(false), title);
    }
    El bar = row()
        .role("navigation")
        .label(texts.pagination())
        .disabled(!enabled)
        .align(Style.Align.CENTER)
        .gap(theme.space().s())
        .minSize(0, 0)
        .children(
            Button.icon(
                    GHOST,
                    Symbol.CHEVRON_LEFT,
                    texts.previousPage(),
                    enabled && current > 1 ? () -> onChange.accept(current - 1) : null)
                .skipTab(),
            pageButton,
            Button.icon(
                    GHOST,
                    Symbol.CHEVRON_RIGHT,
                    texts.nextPage(),
                    enabled && current < pageCount ? () -> onChange.accept(current + 1) : null)
                .skipTab());
    bar.style().width = Len.FIT_CONTENT;
    bar.style().maxWidth = Len.percent(1);
    return bar;
  }

  private static boolean navigate(Key key, int page, int count, IntConsumer onChange) {
    if (key.modifiers() != 0) {
      return false;
    }
    int target = switch (key.name()) {
      case "ArrowLeft" -> Math.max(1, page - 1);
      case "ArrowRight" -> page < count ? page + 1 : page;
      case "Home" -> 1;
      case "End" -> count;
      default -> 0;
    };
    if (target == 0) {
      return false;
    }
    if (target != page) {
      onChange.accept(target);
    }
    return true;
  }

  private static El picker(
      Theme theme, Texts texts, int page, int count, State state, IntConsumer onChange) {
    IntConsumer choose = target -> {
      state.picker.close();
      if (target != page) {
        onChange.accept(target);
      }
    };
    El field = TextField.textField(state.text, texts.goToPage(), text -> {
          state.text = text;
          state.highlight = text.isEmpty() ? page - 1 : 0;
        })
        .wFull()
        .shrink(0);
    El panel =
        col().w(theme.size().field()).minSize(0, 0).gap(theme.space().m()).child(field);
    panel.style().maxWidth = Len.percent(1);
    if (state.text.isEmpty()) {
      return panel.child(options(theme, state, field, page, 1, count, choose));
    }
    Integer number = Format.INTEGER.parse(state.text).value();
    if (number == null || number < 1 || number > count) {
      String range = texts.range(Integer.toString(1), Integer.toString(count));
      TextField.invalid(field)
          .errorMessage(range)
          .onKey(key -> key.modifiers() == 0 && key.name().equals("Enter"));
      return panel.child(label(Label.Variant.MUTED, range).wrapText());
    }
    return panel.child(options(theme, state, field, page, number, 1, choose));
  }

  /** All page numbers, or just the one typed. The field keeps the focus as the highlight moves. */
  private static El options(
      Theme theme, State state, El field, int page, int first, int rows, IntConsumer choose) {
    state.highlight = Math.min(state.highlight, rows - 1);
    field.onKey(key -> {
      if (key.modifiers() != 0) {
        return false;
      }
      switch (key.name()) {
        case "ArrowUp" -> state.highlight = Math.max(0, state.highlight - 1);
        case "ArrowDown" -> state.highlight = Math.min(rows - 1, state.highlight + 1);
        case "Enter", "NumpadEnter" -> choose.accept(first + state.highlight);
        default -> {
          return false;
        }
      }
      return true;
    });
    float height = theme.size().control();
    return PassiveList.view(theme, rows, ComboBox.ROWS, state.highlight, 0, height, index -> {
          int target = first + index;
          String text = Integer.toString(target);
          El option = PassiveList.option(
                  theme,
                  index,
                  state.highlight,
                  row -> state.highlight = row,
                  () -> choose.accept(target))
              .label(text)
              .current(target == page)
              .align(Style.Align.CENTER)
              .padding(0, theme.space().m())
              .child(label(text).grow(1));
          if (target == page) {
            option.child(Icon.icon(Menu.CHECKED));
          }
          return option;
        })
        .role("listbox")
        .label(field.label())
        .h(Math.min(rows, ComboBox.ROWS) * height)
        .minSize(0, height);
  }
}
