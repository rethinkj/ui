package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Style;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.RandomAccess;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * A scrolling list of checkboxes with an optional search field. The top checkbox checks or
 * clears all enabled matches, including those scrolled out of view. Its mark is mixed when only
 * some of them are checked. The count includes all checked choices, even those hidden by search.
 *
 * <p>Tab reaches the checkboxes, Up and Down move between them, Home and End go to the ends,
 * and Space or Enter toggles the focused box. Only rows near the viewport are built.
 */
public final class CheckList {

  private CheckList() {}

  /** The grid offers search above this many columns or values. */
  private static final int SEARCH_THRESHOLD = 8;

  private static final int ROWS = 10;

  /** What the app keeps for one list, separate from the set of checked values. */
  public static final class State {
    private String query = "";
    private Target focus;

    /** The text in the search field. */
    public String text() {
      return query;
    }

    /** Clears the search, for example when reopening a popover. */
    public void clear() {
      query = "";
      focus = null;
    }
  }

  // Follow the value even when the key that moved focus also reordered the list.
  private record Target(Object value) {}

  /** Options for a list of values of type {@code T}. */
  public static final class Options<T> {
    private Function<? super T, String> text = String::valueOf;
    private Function<? super T, String> key;
    private Predicate<? super T> disabled = _ -> false;
    private String search;
    private boolean selectAll = true;

    // The grid's popovers name the scrolling list and focus its search field on open.
    private String listKey;
    BiConsumer<T, Integer> move;

    private Options() {}

    /** The text shown and searched for each value, by default its string representation. */
    public Options<T> text(Function<? super T, String> text) {
      this.text = text;
      return this;
    }

    /** A stable, unique checkbox key per value, by default item- followed by the row index. */
    public Options<T> key(Function<? super T, String> key) {
      this.key = key;
      return this;
    }

    /** Values the user cannot change, individually or through Select all. */
    public Options<T> disabled(Predicate<? super T> disabled) {
      this.disabled = disabled;
      return this;
    }

    /** Shows a search field with this placeholder. Null (the default) omits it. */
    public Options<T> search(String placeholder) {
      this.search = placeholder;
      return this;
    }

    /** Whether to show the top checkbox and count, by default true. */
    public Options<T> selectAll(boolean show) {
      selectAll = show;
      return this;
    }
  }

  /** Options with their defaults. */
  public static <T> Options<T> options() {
    return new Options<>();
  }

  /** A grid popover searches long lists and gives the search field initial focus. */
  static <T> Options<T> popover(String listKey, int count, String placeholder) {
    Options<T> options = options();
    options.listKey = listKey;
    return options.search(count > SEARCH_THRESHOLD ? placeholder : null);
  }

  /** A list without a search field, using each value's string representation. */
  public static <T> El checkList(
      List<T> choices, Set<T> selected, State state, Consumer<Set<T>> onChange) {
    return checkList(choices, selected, state, onChange, options());
  }

  /**
   * A list with one checkbox per distinct choice, in order of first appearance. The app keeps
   * the selected values. The list preserves selections outside the choices as well.
   *
   * @param onChange receives a new unmodifiable set on each change; null disables the list
   * @param options the labels, keys, disabled choices, search and Select all
   */
  public static <T> El checkList(
      List<T> choices,
      Set<T> selected,
      State state,
      Consumer<Set<T>> onChange,
      Options<T> options) {
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    boolean enabled = onChange != null;
    El box = col()
        .role("group")
        .disabled(!enabled)
        .w(theme.size().field())
        .minSize(0, 0)
        .gap(theme.space().s());
    if (options.search != null) {
      El search = TextField.searchField(
          state.query, options.search, enabled ? value -> state.query = value : null);
      El field = Form.target(search).key("search");
      if (options.listKey != null) {
        field.autofocus();
      }
      box.child(search.wFull().shrink(0));
    }
    String query = options.search == null ? "" : state.query.strip().toLowerCase(Locale.ROOT);
    List<T> values = Choices.distinct(choices);
    List<T> matches = query.isEmpty() && values instanceof RandomAccess
        ? values
        : values.stream()
            .filter(value -> query.isEmpty()
                || options.text.apply(value).toLowerCase(Locale.ROOT).contains(query))
            .toList();
    Rows<T> rows = new Rows<>(matches, selected, state, onChange, options);
    if (options.selectAll) {
      String title = query.isEmpty() ? texts.selectAll() : texts.selectMatches();
      int checked = (int) values.stream().filter(selected::contains).count();
      String count = texts.match(checked, String.valueOf(values.size()));
      box.child(row()
          .align(Style.Align.CENTER)
          .justify(Style.Content.SPACE_BETWEEN)
          .gap(theme.space().s())
          .padding(theme.space().xs(), theme.space().s())
          .shrink(0)
          .child(rows.all(title))
          .child(Label.label(Label.Variant.SMALL, count).key("count").shrink(0)));
      box.child(Divider.divider());
    }
    return box.child(
        matches.isEmpty()
            ? Label.label(Label.Variant.MUTED, texts.noResults())
                .key("empty")
                .padding(theme.space().s())
            : rows.list(theme, query));
  }

  /** One build of the list, including rows that will be built as the list scrolls. */
  private static final class Rows<T> {
    final List<T> matches;
    final Set<T> selected;
    final State state;
    final Consumer<Set<T>> onChange;
    final Options<T> options;
    int focus;

    Rows(
        List<T> matches,
        Set<T> selected,
        State state,
        Consumer<Set<T>> onChange,
        Options<T> options) {
      this.matches = matches;
      this.selected = selected;
      this.state = state;
      this.onChange = onChange;
      this.options = options;
      focus = state.focus == null ? -1 : matches.indexOf(state.focus.value());
      state.focus = null;
    }

    El all(String title) {
      int available = 0;
      int checked = 0;
      for (T value : matches) {
        if (!options.disabled.test(value)) {
          available++;
          if (selected.contains(value)) {
            checked++;
          }
        }
      }
      boolean all = available > 0 && checked == available;
      Runnable toggle = onChange == null || available == 0 ? null : () -> toggleAll(all);
      return box(all, checked > 0 && !all, title, toggle).key("all");
    }

    void toggleAll(boolean clear) {
      Set<T> next = new LinkedHashSet<>(selected);
      for (T value : matches) {
        if (!options.disabled.test(value)) {
          if (clear) {
            next.remove(value);
          } else {
            next.add(value);
          }
        }
      }
      onChange.accept(Collections.unmodifiableSet(next));
    }

    void toggle(T value) {
      Set<T> next = new LinkedHashSet<>(selected);
      if (!next.remove(value)) {
        next.add(value);
      }
      onChange.accept(Collections.unmodifiableSet(next));
    }

    El list(Theme theme, String query) {
      // Use compact rows in the grid's popovers, where the footer stays in view.
      float height =
          theme.size().controlSmall() + (options.listKey == null ? theme.space().s() : 0);
      El list = col()
          .role("list")
          .key(options.listKey)
          .scrollbars(theme.scrollbars())
          .padding(0, theme.scrollbars().strip(), 0, 0)
          .minSize(0, 0)
          .h(Math.min(matches.size(), ROWS) * height)
          .reveal(query, 0, 0, 0, height)
          .revealRow(focus);
      if (matches.size() > ROWS) {
        return list.rows(matches.size(), height, this::item);
      }
      // In a short list the first checkbox can take focus as its popover opens.
      for (int i = 0; i < matches.size(); i++) {
        list.child(item(i).h(height).wFull().shrink(0).position(i + 1, matches.size()));
      }
      return list.scroll();
    }

    private El box(boolean checked, boolean mixed, String title, Runnable toggle) {
      El item = Checkbox.checkbox(checked, mixed, title, toggle);
      item.children().getLast().ellipsis().minSize(0, 0);
      return Tooltip.whenShortened(item, title);
    }

    El item(int index) {
      T value = matches.get(index);
      boolean enabled = onChange != null && !options.disabled.test(value);
      El item = box(
              selected.contains(value),
              false,
              options.text.apply(value),
              enabled ? () -> toggle(value) : null)
          .key(options.key == null ? "item-" + index : options.key.apply(value))
          .margin(0);
      if (enabled) {
        item.onKey(k -> move(k, index));
        if (focus == index) {
          focus = -1; // Scrolling this row back into view must not take focus again.
          item.autofocus();
        }
      }
      return item;
    }

    boolean move(Key key, int index) {
      if (key.modifiers() == Key.ALT
          && options.move != null
          && (key.name().equals("ArrowUp") || key.name().equals("ArrowDown"))) {
        T value = matches.get(index);
        state.focus = new Target(value);
        options.move.accept(value, key.name().equals("ArrowUp") ? -1 : 1);
        return true;
      }
      if (key.modifiers() != 0) {
        return false;
      }
      int next = PassiveList.move(
          key.name(), index, matches.size(), ROWS, at -> !options.disabled.test(matches.get(at)));
      if (next < 0) {
        return false;
      }
      state.focus = new Target(matches.get(next));
      return true;
    }
  }
}
