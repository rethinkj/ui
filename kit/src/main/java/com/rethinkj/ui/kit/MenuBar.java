package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * A row of titles, File, Edit, View and so on, each opening its {@link Menu} below it. The menus
 * are {@link Menu#submenu submenu items} whose text is the title, with an ampersand before the
 * letter that opens the menu with Alt (its mnemonic): {@code "&File"} shows {@code File} and opens
 * with Alt+F; {@code "&&"} is an ampersand. A title without one has no mnemonic.
 *
 * <pre>{@code
 * List<Menu.Item> menus = List.of(
 *     Menu.submenu("&File", List.of(
 *         Menu.item("New query", state::newQuery).icon(Symbol.ADD).shortcut(Key.CONTROL, "N"),
 *         Menu.item("Save", state::save).icon(Symbol.SAVE).shortcut(Key.CONTROL, "S"))),
 *     Menu.submenu("&Edit", List.of(
 *         Menu.item("Undo", state::undo).shortcut(Key.CONTROL, "Z"),
 *         Menu.item("Copy", state::copy).shortcut(Key.CONTROL, "C"))));
 * El root = col().children(
 *         titleBar.child(MenuBar.menuBar(state.bar, menus)),
 *         editor)
 *     .onKey(MenuBar.keys(state.bar, menus))       // Alt, F10, Alt+F and Ctrl+N, Ctrl+S, ...
 *     .onKeyUp(MenuBar.keysUp(state.bar, menus));  // Alt alone gives the bar the keys
 * }</pre>
 *
 * <p>The pointer: a press on a title opens its menu and a press on the open menu's title closes
 * it; while a menu is open, a press on another title switches to its menu with one click, and so
 * does moving the pointer onto it. The titles leave the keyboard focus where it is ({@link
 * El#keepFocus}), so that the menu gives it back to the editor when it closes, and they lie in one
 * {@link El#dismissGroup} with the open menu. The space between the titles takes no press: in a
 * title bar marked {@link El#windowPart} it still moves the window.
 *
 * <p>The keys: Alt pressed and released alone (no other key and no press of the pointer between,
 * {@link El#onAnyPointerDown}) or F10 gives the bar the keys ({@link El#holdFocus}), with the
 * first title highlighted; Left and Right move between the titles, Down,
 * Up, Enter and Space open the highlighted menu, and a letter opens the menu with that mnemonic.
 * Alt with a mnemonic's letter opens that menu at once, from anywhere the keys reach the root. In
 * an open menu, Left and Right go to the previous and the next menu, except where Right opens an
 * item's submenu and Left closes a submenu. Escape steps back one level: a submenu, then the menu,
 * then the bar, which gives the focus back to where it was before. Alt or F10 again leaves the
 * bar, and so does a press outside it. The mnemonics are underlined while Alt is held or the bar
 * has the keys.
 *
 * <p>The items' {@linkplain Menu.Item#shortcut(int, String) key combinations} act through {@link
 * #keys}, whether a menu is open or not: they close the bar's menu and run the item, unless it is
 * disabled. They reach the root only when no element on the focus path took the key: a focused
 * text field keeps Control+C, Control+V, Control+Z and the keys that type, a data grid its arrows
 * and Control+C. Two items with one combination, or one that is Alt with a title's mnemonic, are
 * refused with an exception when the view is built.
 *
 * <p>What the system and SDL do with keys before the app: on Windows, SDL drops the system's own
 * menu activation by Alt, F10, Alt with a letter and Alt+Space (its hint {@code
 * SDL_WINDOWS_ENABLE_MENU_MNEMONICS} is off), so these reach the app; Alt+F4 reaches it too, and
 * SDL also asks the window to close ({@code SDL_WINDOWS_CLOSE_ON_ALT_F4}), which ends a {@code
 * WindowLoop}. Windows keeps Alt+Tab, Alt+Esc, Ctrl+Esc, Ctrl+Shift+Esc, Ctrl+Alt+Del and the Windows key with its combinations, and may give Print
 * Screen to its screenshot tool. On Linux, SDL's X11 code keeps no key from the window, but the
 * desktop takes its own shortcuts before the window sees them: usually Super with its combinations,
 * Alt+Tab, Alt+F4, Ctrl+Alt+Delete and Ctrl+Alt+F1 to F12, and on many desktops Alt+F1, Alt+F2,
 * Alt+F7, Alt+F8, Alt+F10, Alt+Space and Print Screen. Avoid these for items.
 *
 * <p>For a compact title bar, {@link #button(State, List)} collapses the bar into a ghost icon
 * button ({@link Symbol#NAVIGATION}, labeled with {@link Texts#mainMenu}) that toggles a dropdown
 * listing the titles, each opening its submenu to the right. The same {@link #keys} and {@link
 * #keysUp} serve it: Alt alone or F10 opens or closes the dropdown with the first enabled title
 * highlighted, Alt with a mnemonic opens that title's submenu with its first item highlighted, a
 * letter at the top level opens the title with that mnemonic, and mnemonics are stripped from the
 * titles and underlined while Alt is held or when the dropdown was opened by Alt, F10 or
 * Alt+mnemonic.
 *
 * <p>The app keeps a {@link State}: which menu is open, which title is highlighted, and the open
 * menu's highlights. In a tree dump a {@link #menuBar} is {@code role=menubar} and its titles
 * {@code role=menuitem} with the keys {@code title-<index>}, their text as the label, and {@code
 * expanded} or {@code expanded=false}; the open menu is an overlay of its title. A {@link #button}
 * is {@code role=button} with key {@code menubar}, {@link Texts#mainMenu} as the label, and {@code
 * expanded} or {@code expanded=false}, with the titles dropdown as its overlay.
 */
public final class MenuBar {

  private MenuBar() {}

  /** What the app keeps of a menu bar. */
  public static final class State {
    private final Menu.State menu = new Menu.State();
    private int open = -1; // the title whose menu is open, while menu is open
    private int title = -1; // the title highlighted while the bar has the keys, -1 when it has not
    private boolean collapsed; // built as button() rather than menuBar()
    private boolean keyed; // in button(): opened by Alt, F10 or Alt+mnemonic (mnemonics show)
    private boolean alt; // Alt is held: the mnemonics show
    private boolean armed; // Alt went down and no other key since

    /**
     * The title whose menu is open, -1 for none: in a {@link #menuBar}, the open title; in a
     * {@link #button}, the title whose submenu is open in the dropdown.
     */
    public int open() {
      if (!menu.isOpen()) {
        return -1;
      }
      return collapsed ? menu.submenu(0) : open;
    }

    /**
     * The highlighted title, -1 for none: in a {@link #menuBar}, while the bar has the keys from
     * Alt or F10; in a {@link #button}, the highlighted title in the open dropdown.
     */
    public int title() {
      return collapsed ? (menu.isOpen() ? menu.active(0) : -1) : title;
    }

    /** The open menu's highlights, as a menu of its own keeps them. */
    public Menu.State menu() {
      return menu;
    }

    /** Closes the open menu and gives up the keys. */
    public void close() {
      menu.close();
      title = -1;
      keyed = false;
    }

    /**
     * Opens the menu of a title, with its first item highlighted if a key opened it; while the bar
     * has the keys, the title is the highlighted one.
     */
    void open(int index, List<Menu.Item> menus, boolean highlight) {
      menu.open();
      open = index;
      if (title >= 0) {
        title = index;
      }
      if (highlight) {
        menu.highlightByKey(0, Menu.step(menus.get(index).submenu(), -1, 1));
      }
    }

    /** Opens the collapsed button's dropdown to the submenu of a title, highlighted by key. */
    void openButton(int index, List<Menu.Item> menus) {
      menu.open();
      keyed = true;
      menu.highlightByKey(0, index);
      if (menus.get(index).opens()) {
        menu.openSubmenu(0, index);
        menu.highlightByKey(1, Menu.step(menus.get(index).submenu(), -1, 1));
      }
    }

    /**
     * Forgets an open menu and a highlighted title that the menus no longer have or that can no
     * longer open: the app may change the menus while one is open. A bar that has the keys keeps
     * them on its first title that can open, if it has one.
     */
    void fit(List<Menu.Item> menus) {
      if (menu.isOpen() && !opens(menus, open)) {
        menu.close();
      }
      if (title >= 0 && !opens(menus, title)) {
        title = -1;
        step(menus, 1);
      }
    }

    private static boolean opens(List<Menu.Item> menus, int index) {
      return index >= 0 && index < menus.size() && menus.get(index).isEnabled();
    }

    /** Goes to the next or the previous title that can open, around at the ends. */
    void step(List<Menu.Item> menus, int direction) {
      int from = menu.isOpen() ? open : title;
      for (int i = 1; i <= menus.size(); i++) {
        int at = Math.floorMod(from + direction * i, menus.size());
        if (menus.get(at).isEnabled()) {
          if (menu.isOpen()) {
            open(at, menus, true);
          } else {
            title = at;
          }
          return;
        }
      }
    }
  }

  /**
   * The bar: a row of the titles of {@code menus}, each a {@link Menu#submenu} whose items are the
   * menu below it. A title with no items is disabled.
   *
   * @throws IllegalArgumentException if two items have one key combination, or one is Alt with a
   *     title's mnemonic
   */
  public static El menuBar(State state, List<Menu.Item> menus) {
    Theme theme = Theme.CURRENT.get();
    table(menus); // refuses conflicts when the view is built
    if (state.collapsed) {
      state.close();
      state.collapsed = false;
    }
    state.fit(menus);
    boolean marks = state.alt || state.title >= 0;
    El bar = row()
        .key("menubar")
        .role("menubar")
        .align(Style.Align.CENTER)
        .keepFocus()
        .onAnyPointerDown(() -> state.armed = false) // Alt held during a press is not alone
        .onAnyKeyDown(
            k -> { // nor Alt with a key that another element took, as a find bar's
              if (!k.name().equals("Alt")) {
                state.armed = false;
              }
            });
    Menu.Bar owner =
        new Menu.Bar(d -> state.step(menus, d), () -> state.title = -1, state, false, false);
    for (int i = 0; i < menus.size(); i++) {
      bar.child(title(theme, state, menus, i, marks, owner));
    }
    if (state.title >= 0) { // the keyboard has the bar
      bar.focusable().holdFocus().onDismiss(state::close).onKey(k -> barKey(k, state, menus));
    }
    return bar;
  }

  /**
   * The bar collapsed into a ghost icon button ({@link Symbol#NAVIGATION}, labeled with {@link
   * Texts#mainMenu}) that toggles a dropdown of the titles of {@code menus}, each opening its
   * submenu to the right. Served by the same {@link #keys} and {@link #keysUp} as {@link
   * #menuBar}.
   *
   * @throws IllegalArgumentException if two items have one key combination, or one is Alt with a
   *     title's mnemonic
   */
  public static El button(State state, List<Menu.Item> menus) {
    Theme theme = Theme.CURRENT.get();
    table(menus); // refuses conflicts when the view is built
    if (!state.collapsed) {
      state.close();
      state.collapsed = true;
    }
    boolean any = menus.stream().anyMatch(Menu.Item::isEnabled);
    if (!any) {
      state.close();
    } else if (!state.menu.isOpen()) {
      state.keyed = false;
    }
    boolean open = state.menu.isOpen();
    boolean marks = state.alt || open && state.keyed;
    Runnable toggle = any
        ? () -> {
          if (state.menu.isOpen()) {
            state.close();
          } else {
            state.keyed = false;
            state.menu.open();
          }
        }
        : null;
    El button = Button.icon(
            Button.Variant.GHOST, Symbol.NAVIGATION, Texts.CURRENT.get().mainMenu(), toggle)
        .key("menubar")
        .onAnyPointerDown(() -> state.armed = false) // Alt held during a press is not alone
        .onAnyKeyDown(
            k -> { // nor Alt with a key that another element took, as a find bar's
              if (!k.name().equals("Alt")) {
                state.armed = false;
              }
            });
    if (!any) {
      return button;
    }
    button.expanded(open);
    if (open) {
      Button.held(
          theme, button, Button.look(theme, Button.Variant.GHOST, Button.Tone.NEUTRAL, true));
    }
    Menu.Bar owner = new Menu.Bar(null, () -> state.keyed = false, state, true, marks);
    return Menu.dropdown(button, state.menu, menus, owner);
  }

  private static El title(
      Theme theme, State state, List<Menu.Item> menus, int i, boolean marks, Menu.Bar owner) {
    Menu.Item menu = menus.get(i);
    String text = text(menu.label());
    int mnemonic = mnemonic(menu.label());
    boolean enabled = menu.isEnabled();
    boolean open = state.open() == i;
    boolean lit = open || state.title == i && !state.menu.isOpen();
    El label = label(text).color(enabled ? theme.text().primary() : theme.text().disabled());
    if (marks && mnemonic >= 0) {
      label.underline(mnemonic, text.offsetByCodePoints(mnemonic, 1));
    }
    El title = row()
        .key("title-" + i)
        .role("menuitem")
        .label(text)
        .h(theme.size().control())
        .padding(0, theme.space().m())
        .align(Style.Align.CENTER)
        .radius(theme.radius().small())
        .fill(lit ? theme.surface().pressed() : 0)
        .disabled(!enabled)
        .child(label);
    if (!enabled) {
      return title;
    }
    title
        .expanded(open)
        .dismissGroup(state)
        .onPress(() -> {
          if (open) {
            state.close();
          } else {
            state.open(i, menus, false);
          }
        })
        // While a menu is open, the pointer on another title switches to its menu at once.
        .onHoverFor(0, () -> {
          if (state.menu.isOpen() && state.open != i) {
            state.open(i, menus, false);
          }
        });
    if (!lit) {
      title.whenHovered(e -> e.fill(theme.surface().hover()));
    }
    if (open) {
      title.overlay(Popup.side(
          theme,
          Menu.menu(theme, state.menu, menu.submenu(), owner),
          Side.BOTTOM,
          Style.Align.START,
          theme.space().xs()));
    }
    return title;
  }

  /** The keys of the bar itself, while it has them and no menu is open; whether it took one. */
  private static boolean barKey(Key k, State state, List<Menu.Item> menus) {
    if (state.menu.isOpen() || (k.modifiers() & ~Key.SHIFT) != 0) {
      return false;
    }
    switch (k.name()) {
      case "ArrowLeft" -> state.step(menus, -1);
      case "ArrowRight" -> state.step(menus, 1);
      case "Home" -> {
        state.title = -1;
        state.step(menus, 1);
      }
      case "End" -> {
        state.title = 0;
        state.step(menus, -1);
      }
      case "ArrowDown", "Enter", "Space" -> state.open(state.title, menus, true);
      case "ArrowUp" -> {
        state.open(state.title, menus, true);
        List<Menu.Item> items = menus.get(state.title).submenu();
        state.menu.highlightByKey(0, Menu.step(items, items.size(), -1));
      }
      case "Escape", "Tab" -> state.close();
      default -> {
        int found = byMnemonic(menus, k.name());
        if (found < 0) {
          return false;
        }
        state.title = found;
        state.open(found, menus, true);
      }
    }
    return true;
  }

  /**
   * The key handler for the root ({@link El#onKey}) that gives the bar Alt, F10, Alt with a
   * mnemonic's letter, and the key combinations of the menus' items; combine it with others of
   * the root with {@link Predicate#or}. It sees the keys that no element on the focus path took.
   *
   * @throws IllegalArgumentException if two items have one key combination, or one is Alt with a
   *     title's mnemonic
   */
  public static Predicate<Key> keys(State state, List<Menu.Item> menus) {
    Map<Key, Menu.Item> table = table(menus);
    return k -> {
      if (k.name().equals("Alt")) {
        if (!k.repeat()) {
          state.alt = true;
          state.armed = (k.modifiers() & ~Key.ALT) == 0;
        }
        return true;
      }
      state.armed = false;
      Menu.Item item = table.get(new Key(k.name(), k.modifiers(), false));
      if (item != null && item.onChoose() != null) { // before the mnemonics, as in Windows
        state.close();
        item.onChoose().run();
        return true;
      }
      if (k.name().equals("F10") && k.modifiers() == 0) {
        toggle(state, menus);
        return true;
      }
      if (k.modifiers() == Key.ALT) {
        int found = byMnemonic(menus, k.name());
        if (found >= 0) {
          if (state.collapsed) {
            state.openButton(found, menus);
          } else {
            state.title = found;
            state.open(found, menus, true);
          }
          return true;
        }
      }
      return false;
    };
  }

  /**
   * The key handler for the root ({@link El#onKeyUp}) that notices Alt released without another
   * key since it went down, which gives the bar the keys or takes them away again.
   */
  public static Predicate<Key> keysUp(State state, List<Menu.Item> menus) {
    return k -> {
      if (!k.name().equals("Alt")) {
        return false;
      }
      boolean alone = state.armed;
      state.armed = false;
      state.alt = false;
      if (alone) {
        toggle(state, menus);
      }
      return true;
    };
  }

  /** F10, or Alt alone: the bar takes the keys, or gives them up. */
  private static void toggle(State state, List<Menu.Item> menus) {
    if (state.collapsed) {
      if (state.menu.isOpen()) {
        state.close();
      } else {
        int first = Menu.enabledEnd(menus, true);
        if (first >= 0) {
          state.menu.open();
          state.keyed = true;
          state.menu.highlightByKey(0, first);
        }
      }
      return;
    }
    if (state.title >= 0 || state.menu.isOpen()) {
      state.close();
    } else {
      state.title = -1;
      state.step(menus, 1);
    }
  }

  /** The text of a title without its ampersands. */
  static String text(String label) {
    return label.replaceAll("&(.)|&$", "$1"); // in one pass, so that "&&" at the end stays "&"
  }

  /** Where the mnemonic of a title is in its text, -1 for none. */
  static int mnemonic(String label) {
    int removed = 0;
    for (int i = 0; i < label.length() - 1; i++) {
      if (label.charAt(i) == '&') {
        if (label.charAt(i + 1) != '&') {
          return i - removed;
        }
        removed++;
        i++;
      }
    }
    return -1;
  }

  /** The title whose mnemonic is this key, -1 for none. */
  static int byMnemonic(List<Menu.Item> menus, String key) {
    for (int i = 0; i < menus.size(); i++) {
      String label = menus.get(i).label();
      if (label == null) {
        continue;
      }
      int at = mnemonic(label);
      if (at >= 0
          && menus.get(i).isEnabled()
          && text(label)
              .substring(at, text(label).offsetByCodePoints(at, 1))
              .toUpperCase(Locale.ROOT)
              .equals(key)) {
        return i;
      }
    }
    return -1;
  }

  /** The items' key combinations; refuses two of one, and one that is Alt with a mnemonic. */
  private static Map<Key, Menu.Item> table(List<Menu.Item> menus) {
    Map<Key, Menu.Item> table = new HashMap<>();
    for (Menu.Item menu : menus) {
      if (menu.submenu() != null) {
        Menu.collect(menu.submenu(), table);
      }
    }
    for (Menu.Item menu : menus) {
      int at = mnemonic(menu.label());
      if (at < 0) {
        continue;
      }
      String text = text(menu.label());
      Key alt = new Key(
          text.substring(at, text.offsetByCodePoints(at, 1)).toUpperCase(Locale.ROOT),
          Key.ALT,
          false);
      Menu.Item taken = table.get(alt);
      if (taken != null) {
        throw new IllegalArgumentException(Menu.shortcutText(alt) + " is the shortcut of \""
            + taken.label() + "\" and opens the menu \"" + text + "\"");
      }
    }
    return table;
  }
}
