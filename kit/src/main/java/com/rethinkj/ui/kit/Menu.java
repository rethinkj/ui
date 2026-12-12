package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Icon.icon;
import static com.rethinkj.ui.kit.Label.label;
import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A menu of items in an overlay: each with its text, an optional icon before it, an optional
 * shortcut at the right, a check mark when it is checked, grayed out when it is disabled, and
 * separators between groups. An item may open a submenu beside it, and the items of a submenu
 * submenus of their own, to any depth, after the pointer rests on it ({@link
 * Theme.Motion#submenuDelay}) or with Arrow Right. As a dropdown it hangs below a button, as a
 * context menu it opens where the secondary button was pressed, and a {@link MenuBar} opens one
 * below each of its titles:
 *
 * <pre>{@code
 * List<Menu.Item> fileItems = List.of(
 *     Menu.item("New query", state::newQuery).icon(Symbol.ADD).shortcut(Key.CONTROL, "N"),
 *     Menu.separator(),
 *     Menu.submenu("Export",
 *         List.of(Menu.item("CSV", state::csv), Menu.item("JSON", state::json))),
 *     Menu.item("Word wrap", state::toggleWrap).checked(state.wrap),
 *     Menu.item("Close", null));                             // disabled
 * El file = Menu.dropdown(button(SECONDARY, "File", state.file::toggle), state.file, fileItems);
 * El tables = Menu.contextMenu(list, state.tableMenu, items); // opens at a right press
 * root.onKey(Menu.shortcuts(fileItems));                     // Ctrl+N runs New query
 * }</pre>
 *
 * <p>The app keeps a {@link State} for each menu in its state: whether it is open, where, and
 * which items the pointer or the keys highlight at each level. The menu's handlers change it, and
 * the app's own handlers open it ({@link State#toggle}, {@link State#openAt}). Choosing an item
 * closes the menu and then runs the item's handler.
 *
 * <p>The menu takes the focus when it opens and gives it back when it closes. Up and Down move the
 * highlight over the items, around at the ends and past separators, Home and End go to the first
 * and the last, Enter and Space choose, Arrow Right opens the highlighted item's submenu and
 * Arrow Left or Escape close it again, Escape and Tab close the menu, and a letter or digit goes
 * to the next item whose text starts with it. In a menu bar, Arrow Right on an item without a
 * submenu and Arrow Left in the bar's own menu go to the next and the previous menu. The pointer
 * highlights the item it is over; a press outside the menu closes it and does nothing else.
 *
 * <p>A {@linkplain Item#shortcut(int, String) shortcut} that an item declares with its keys acts:
 * {@link #shortcuts} makes a key handler for the root that runs the item's handler when no element
 * on the focus path took the key, open menu or not, unless the item is disabled. A focused text
 * field takes its own keys first, so Control+C there copies its text and does not run a menu's
 * Copy.
 *
 * <p>Marks are icons ({@link Symbol}): {@link #CHECKED} for a checked item, {@link #SUBMENU} for
 * one that opens a submenu. The column before the text holds the check mark or the item's icon,
 * the check mark first, or the item's {@linkplain Item#leading leading element}, and is there in
 * every item, so the texts line up. A checked item with a leading element shows the check mark at
 * its end, as a combo box's current choice does.
 *
 * <p>An item's text wider than the room in the window ends in an ellipsis, and a {@link Tooltip}
 * shows it whole: after the pointer rests on the item, or at once where the keys highlight it.
 *
 * <p>In a tree dump a menu is {@code role=menu} and its items are {@code role=menuitem} with
 * their text as the label and the keys {@code item-<index>}, or {@code subitem-<index>} in a
 * submenu, counted with the separators.
 */
public final class Menu {

  /** The mark of an item that opens a submenu. */
  public static final Symbol SUBMENU = Symbol.CHEVRON_RIGHT;

  /** The mark of a checked item. */
  public static final Symbol CHECKED = Symbol.CHECKMARK;

  private static final boolean WINDOWS = System.getProperty("os.name", "").startsWith("Windows");

  // The text of an item whose keys are written where the menu shows, in its texts; by identity,
  // so that no text an app gives, and no null, which hides the text, is taken for it.
  private static final String KEYS = new String();

  private Menu() {}

  /**
   * One entry of a menu: an item, or a separator when its text is null.
   *
   * @param label the text, also the item's label; null for a separator
   * @param shortcut shown at the right as keycaps, such as {@code Ctrl+C}; null for none
   * @param keys the key combination that chooses the item through {@link #shortcuts} or a {@link
   *     MenuBar}, with its modifiers; null for none
   * @param checked whether the item shows a check mark
   * @param icon shown before the text, unless the item is checked; null for none
   * @param onChoose runs when the item is chosen; null disables an item without a submenu
   * @param submenu the items of the submenu the item opens, or null for none
   * @param leading builds what stands before the text in place of the icon, or null; see {@link
   *     #leading(Supplier)}
   * @param dangerous whether the item destroys something; see {@link #danger()}
   * @param moreKeys further key combinations that choose the item as {@code keys} does, not
   *     shown; see {@link #alsoShortcut(int, String)}
   */
  public record Item(
      String label,
      String shortcut,
      Key keys,
      boolean checked,
      Icon icon,
      Runnable onChoose,
      List<Item> submenu,
      Supplier<El> leading,
      boolean dangerous,
      List<Key> moreKeys) {

    public Item {
      moreKeys = moreKeys == null ? List.of() : List.copyOf(moreKeys);
    }

    /** An item without further key combinations, as items were before they could have them. */
    public Item(
        String label,
        String shortcut,
        Key keys,
        boolean checked,
        Icon icon,
        Runnable onChoose,
        List<Item> submenu,
        Supplier<El> leading,
        boolean dangerous) {
      this(label, shortcut, keys, checked, icon, onChoose, submenu, leading, dangerous, null);
    }

    /** An item without a leading element, as items were before they could have one. */
    public Item(
        String label,
        String shortcut,
        Key keys,
        boolean checked,
        Icon icon,
        Runnable onChoose,
        List<Item> submenu) {
      this(label, shortcut, keys, checked, icon, onChoose, submenu, null, false);
    }

    /**
     * This item with an element before its text, in place of an icon, such as a color's swatch
     * ({@link HuePicker#swatch}): built for each place it shows, at most
     * {@link Theme.Sizes#icon} square, in the column the icons have, which keeps its width. While
     * the item is checked, the check mark stands at its end and the element before the text.
     */
    public Item leading(Supplier<El> leading) {
      return new Item(
          label, shortcut, keys, checked, icon, onChoose, submenu, leading, dangerous, moreKeys);
    }

    /**
     * The text shown at the item's right: its own, or else its key combination as {@link
     * #shortcutText} writes it where this is called, so that an item kept in the app's state
     * names its keys in the texts of the menu it shows in.
     */
    @Override
    public String shortcut() {
      return shortcut == KEYS ? shortcutText(keys) : shortcut;
    }

    /** This item with a text shown at its right, which only shows: no key runs the item. */
    public Item shortcut(String text) {
      return new Item(
          label, text, keys, checked, icon, onChoose, submenu, leading, dangerous, moreKeys);
    }

    /**
     * This item with a key combination that runs it, shown at its right as the platform writes it
     * ({@link #shortcutText}): {@code shortcut(Key.CONTROL | Key.SHIFT, "N")} shows {@code
     * Ctrl+Shift+N}.
     *
     * @param modifiers a combination of {@link Key#SHIFT}, {@link Key#CONTROL}, {@link Key#ALT}
     *     and {@link Key#META}
     * @param key the key's name, as {@link Key} lists them: {@code N}, {@code F5}, {@code Delete}
     */
    public Item shortcut(int modifiers, String key) {
      Key k = combination(modifiers, key);
      return new Item(
          label, KEYS, // written where the menu shows, in its texts: see shortcut()
          k, checked, icon, onChoose, submenu, leading, dangerous, moreKeys);
    }

    /**
     * This item with one more key combination that runs it, as a command has a second binding:
     * {@code shortcut(Key.CONTROL, "Tab").alsoShortcut(Key.CONTROL, "PageDown")} shows {@code
     * Ctrl+Tab} and runs on both. Only the first combination, that of {@link #shortcut(int,
     * String)}, shows; without one this one does.
     */
    public Item alsoShortcut(int modifiers, String key) {
      if (keys == null) {
        return shortcut(modifiers, key);
      }
      List<Key> more = new ArrayList<>(moreKeys);
      more.add(combination(modifiers, key));
      return new Item(
          label, shortcut, keys, checked, icon, onChoose, submenu, leading, dangerous, more);
    }

    static Key combination(int modifiers, String key) {
      if (key.codePointCount(0, key.length()) == 1 && !key.equals(key.toUpperCase(Locale.ROOT))) {
        throw new IllegalArgumentException("A key that types a character is named by it in upper"
            + " case: \"" + key.toUpperCase(Locale.ROOT) + "\", not \"" + key + "\"");
      }
      return new Key(key, modifiers, false);
    }

    /** This item with a check mark, or without. */
    public Item checked(boolean on) {
      return new Item(
          label, shortcut, keys, on, icon, onChoose, submenu, leading, dangerous, moreKeys);
    }

    /** This item with an icon before its text; a check mark takes its place while it is checked. */
    public Item icon(Icon icon) {
      return new Item(
          label, shortcut, keys, checked, icon, onChoose, submenu, leading, dangerous, moreKeys);
    }

    /**
     * This item in the theme's danger tone ({@link Theme.Danger#text}), its icon too, highlighted
     * or not, for an action that destroys something, such as Delete; disabled, it is grayed out
     * as any other item.
     */
    public Item danger() {
      return new Item(
          label, shortcut, keys, checked, icon, onChoose, submenu, leading, true, moreKeys);
    }

    public boolean isSeparator() {
      return label == null;
    }

    /** Whether the item can be chosen or opens a submenu with items. */
    public boolean isEnabled() {
      return onChoose != null || opens();
    }

    /** Whether the item opens a submenu with items. */
    boolean opens() {
      return submenu != null && !submenu.isEmpty();
    }
  }

  /** An item that runs {@code onChoose} when it is chosen; null disables it. */
  public static Item item(String label, Runnable onChoose) {
    return new Item(label, null, null, false, null, onChoose, null);
  }

  /** An item that opens a submenu with these items beside it. */
  public static Item submenu(String label, List<Item> items) {
    return new Item(label, null, null, false, null, null, List.copyOf(items));
  }

  /** A line between groups of items. */
  public static Item separator() {
    return new Item(null, null, null, false, null, null, null);
  }

  /**
   * A key combination as the platform writes it in menus: the modifiers {@code Ctrl}, {@code Alt},
   * {@code Shift} in that order after the system key ({@code Win} on Windows, {@code Super} on
   * Linux), then the key: {@code Ctrl+Shift+N}, {@code Alt+F4}, {@code F5}. Arrows are {@code Up},
   * {@code Down}, {@code Left} and {@code Right}, Escape is {@code Esc}; Windows writes {@code
   * Del}, {@code Ins}, {@code PgUp} and {@code PgDn} where Linux writes {@code Delete}, {@code
   * Insert}, {@code Page Up} and {@code Page Down}. Each name is then the one of the {@link Texts}
   * where this is called ({@link Texts#key}), such as {@code Strg+Umschalt+N} in German.
   */
  public static String shortcutText(Key key) {
    return shortcutText(key, WINDOWS);
  }

  static String shortcutText(Key key, boolean windows) {
    return String.join("+", shortcutKeys(key, windows));
  }

  /** The keys of a combination as {@link #shortcutText} names them, one by one, as on keycaps. */
  static List<String> shortcutKeys(Key key) {
    return shortcutKeys(key, WINDOWS);
  }

  private static List<String> shortcutKeys(Key key, boolean windows) {
    List<String> keys = new ArrayList<>();
    int m = key.modifiers();
    if ((m & Key.META) != 0) {
      keys.add(windows ? "Win" : "Super");
    }
    if ((m & Key.CONTROL) != 0) {
      keys.add("Ctrl");
    }
    if ((m & Key.ALT) != 0) {
      keys.add("Alt");
    }
    if ((m & Key.SHIFT) != 0) {
      keys.add("Shift");
    }
    String name = key.name();
    keys.add(
        switch (name) {
          case "ArrowUp" -> "Up";
          case "ArrowDown" -> "Down";
          case "ArrowLeft" -> "Left";
          case "ArrowRight" -> "Right";
          case "Escape" -> "Esc";
          case "Delete" -> windows ? "Del" : "Delete";
          case "Insert" -> windows ? "Ins" : "Insert";
          case "PageUp" -> windows ? "PgUp" : "Page Up";
          case "PageDown" -> windows ? "PgDn" : "Page Down";
          case "NumpadAdd" -> "Num +";
          case "NumpadSubtract" -> "Num -";
          case "NumpadMultiply" -> "Num *";
          case "NumpadDivide" -> "Num /";
          case "NumpadDecimal" -> "Num .";
          default -> name.startsWith("Numpad") ? "Num " + name.substring(6) : name;
        });
    keys.replaceAll(Texts.CURRENT.get()::key);
    return keys;
  }

  /**
   * A key handler for the root ({@link El#onKey}) that runs the item whose {@linkplain
   * Item#shortcut(int, String) key combination} went down, in these items and their submenus,
   * and then takes the key; a disabled item's combination does nothing and goes on. It sees only
   * keys that no element on the focus path took: a text field keeps Control+C, Control+V and the
   * other keys it edits with. Repeats run the item again, as a held Control+Z undoes step by step.
   *
   * @throws IllegalArgumentException if two items have the same combination; the message names
   *     both
   */
  public static Predicate<Key> shortcuts(List<Item> items) {
    Map<Key, Item> table = new HashMap<>();
    collect(items, table);
    return k -> run(table, k);
  }

  /** Adds the items with key combinations, those of submenus too, and refuses the same twice. */
  static void collect(List<Item> items, Map<Key, Item> into) {
    for (Item item : items) {
      List<Key> keys = new ArrayList<>(item.moreKeys());
      if (item.keys() != null) {
        keys.addFirst(item.keys());
      }
      for (Key key : keys) {
        Item before = into.putIfAbsent(key, item);
        if (before != null) {
          throw new IllegalArgumentException(shortcutText(key)
              + " is the shortcut of both \"" + before.label() + "\" and \"" + item.label()
              + "\"");
        }
      }
      if (item.submenu() != null) {
        collect(item.submenu(), into);
      }
    }
  }

  /** Runs the enabled item of this key combination; whether there was one. */
  static boolean run(Map<Key, Item> table, Key k) {
    Item item = table.get(new Key(k.name(), k.modifiers(), false));
    if (item == null || item.onChoose() == null) {
      return false;
    }
    item.onChoose().run();
    return true;
  }

  /**
   * What the app keeps of a menu: whether it is open, the point it opened at, and at each level,
   * the menu and the submenus open beside it, the item the pointer or the keys highlight and the
   * item whose submenu is open.
   */
  public static final class State {
    private boolean open;
    private float x = Float.NaN;
    private float y = Float.NaN;
    private int[] lit = {-1, -1, -1, -1}; // per level, from the menu: the highlighted item
    private int[] sub = {-1, -1, -1, -1}; // per level: the item whose submenu is open
    // The levels whose highlight a key moved, until their panels show it: an item and its submenu
    // can both wait at once, as when Alt with a mnemonic opens a title far down a menu.
    private final BitSet revealing = new BitSet();
    private int opening; // a key opens the menu: 1 highlights its first item, -1 its last
    private int keyed = -1; // the level whose highlight a key moved last, until the pointer does
    private Side opens = Side.BOTTOM;
    Object anchor; // identifies which owner opened a shared state, such as a row of a NavList

    public boolean isOpen() {
      return open;
    }

    /** Opens the menu with no item highlighted. */
    public void open() {
      openAt(Float.NaN, Float.NaN);
    }

    /** Opens the menu with its first enabled item highlighted, as when a key opens it. */
    public void openByKey() {
      open();
      opening = 1;
    }

    /**
     * Opens the menu at a point of the window, for a context menu, with no item highlighted; an
     * {@link El.PointHandler}, so that {@code onSecondaryPress(state::openAt)} opens it.
     */
    public void openAt(float x, float y) {
      close();
      this.open = true;
      this.x = x;
      this.y = y;
    }

    public void close() {
      open = false;
      anchor = null;
      Arrays.fill(lit, -1);
      Arrays.fill(sub, -1);
    }

    /** Opens the menu if it is closed and closes it if it is open, for a menu button. */
    public void toggle() {
      if (open) {
        close();
      } else {
        open();
      }
    }

    /**
     * Which side of its anchor a {@linkplain #dropdown dropdown} or {@link Select} opens on,
     * falling back to the other side where it does not fit ({@link El#side}); {@link Side#BOTTOM}
     * by default.
     */
    public State opens(Side side) {
      this.opens = Objects.requireNonNull(side, "side");
      return this;
    }

    /** The side of its anchor this menu prefers to open on. */
    Side opens() {
      return opens;
    }

    /** The highlighted item of the menu, -1 for none. */
    public int active() {
      return active(0);
    }

    /** The item whose submenu is open, -1 for none. */
    public int submenu() {
      return submenu(0);
    }

    /**
     * The highlighted item at a level: 0 for the menu, 1 for the submenu open beside it, and so
     * on; -1 for none.
     */
    public int active(int level) {
      return level < lit.length ? lit[level] : -1;
    }

    /** The item whose submenu is open at a level, as {@link #active(int)} counts; -1 for none. */
    public int submenu(int level) {
      return level < sub.length ? sub[level] : -1;
    }

    void highlight(int level, int item) {
      grow(level);
      lit[level] = item;
      keyed = -1;
    }

    /** Highlights an item as a key does, which also scrolls it into view. */
    void highlightByKey(int level, int item) {
      highlight(level, item);
      revealing.set(level);
      keyed = level;
    }

    /** Whether a key, not the pointer, moved the highlight at this level last. */
    boolean keyed(int level) {
      return keyed == level;
    }

    /**
     * Forgets a highlight and an open submenu at a level that the items no longer have: the app
     * may change the items while the menu is open.
     */
    void fit(int level, List<Item> items) {
      int at = active(level);
      if (at >= items.size() || at >= 0 && items.get(at).isSeparator()) {
        highlight(level, -1);
      }
      int open = submenu(level);
      if (open >= 0 && (open >= items.size() || !items.get(open).opens())) {
        openSubmenu(level, -1);
      }
    }

    /** The item a key highlighted at this level, once, for its panel to keep in view; else -1. */
    int takeReveal(int level) {
      if (!revealing.get(level)) {
        return -1;
      }
      revealing.clear(level);
      return active(level);
    }

    /** Opens the submenu of an item at a level, or closes the open one with -1, and deeper ones. */
    void openSubmenu(int level, int item) {
      grow(level + 1);
      if (sub[level] != item) {
        for (int deeper = level + 1; deeper < lit.length; deeper++) {
          lit[deeper] = -1;
          sub[deeper] = -1;
        }
      }
      sub[level] = item;
    }

    private void grow(int level) {
      if (level >= lit.length) {
        int n = Math.max(level + 1, lit.length * 2);
        int from = lit.length;
        lit = Arrays.copyOf(lit, n);
        sub = Arrays.copyOf(sub, n);
        Arrays.fill(lit, from, n, -1);
        Arrays.fill(sub, from, n, -1);
      }
    }
  }

  /**
   * What a menu needs of the bar it belongs to: going to the next or the previous menu (null for a
   * collapsed {@link MenuBar#button}), leaving the bar after an item is chosen or dismissed, the
   * group of the bar's elements that a press does not dismiss, and whether level 0 holds titles
   * with mnemonics ({@code &}) and whether those mnemonics are underlined.
   */
  record Bar(
      IntConsumer sideways, Runnable leave, Object group, boolean mnemonics, boolean marks) {}

  /**
   * Attaches the menu on {@code state}'s {@linkplain State#opens(Side) preferred side} of {@code
   * anchor} (below by default), at its start, while {@code state} is open; where there is no room
   * there, on the other side. The anchor is usually a button whose press toggles the state.
   *
   * @return the anchor
   */
  public static El dropdown(El anchor, State state, List<Item> items) {
    return dropdown(anchor, state, items, state.opens, Style.Align.START);
  }

  /**
   * Attaches the menu on {@code side} of {@code anchor}, aligned along it as {@code align} says
   * ({@link El#side}), while {@code state} is open; where there is no room there, on the other
   * side. The anchor is usually a button whose press toggles the state.
   *
   * @return the anchor
   */
  public static El dropdown(
      El anchor, State state, List<Item> items, Side side, Style.Align align) {
    return dropdown(anchor, state, items, side, align, null);
  }

  /** As {@link #dropdown(El, State, List)}, owned by a collapsed {@link MenuBar#button}. */
  static El dropdown(El anchor, State state, List<Item> items, Bar bar) {
    return dropdown(anchor, state, items, state.opens, Style.Align.START, bar);
  }

  private static El dropdown(
      El anchor, State state, List<Item> items, Side side, Style.Align align, Bar bar) {
    Objects.requireNonNull(side, "side");
    Objects.requireNonNull(align, "align");
    Theme theme = Theme.CURRENT.get();
    El.PressAtHandler press = anchor.onPress();
    if (press != null) {
      anchor.onKey(opener(
          state,
          anchor.onKey(),
          () -> press.press(1, 0, anchor.width() / 2.0, anchor.height() / 2.0)));
    }
    Object group = bar != null ? bar.group() : state;
    El menu = state.isOpen()
        ? Popup.side(
            theme,
            bar != null ? menu(theme, state, items, bar) : menu(state, items).dismissGroup(state),
            side,
            align,
            theme.space().s())
        : null;
    state.opening = 0;
    // A press on an anchor that toggles the state goes to its toggle, not to the menu's dismissal.
    return (press != null ? anchor.dismissGroup(group) : anchor).overlay(menu);
  }

  /**
   * The keys of a menu button, after its own {@code keys}: Enter and Space go on to its press and
   * the menu that opens has its first enabled item highlighted, Arrow Down and Arrow Up press it
   * and highlight the first or the last, as WAI-ARIA's menu button has it. A press with the
   * pointer opens it without a highlight.
   */
  static Predicate<Key> opener(State state, Predicate<Key> keys, Runnable press) {
    return k -> {
      if (keys != null && keys.test(k)) {
        return true;
      }
      if (state.isOpen() || k.modifiers() != 0 || k.repeat()) {
        return false;
      }
      switch (k.name()) {
        case "Enter", "Space" -> {
          state.opening = 1;
          return false; // the press that follows opens the menu
        }
        case "ArrowDown", "ArrowUp" -> {
          state.opening = k.name().equals("ArrowDown") ? 1 : -1;
          press.run();
          return true;
        }
        default -> {
          return false;
        }
      }
    };
  }

  /** The index of the first enabled item, or with {@code first} false the last; -1 for none. */
  static int enabledEnd(List<Item> items, boolean first) {
    for (int i = 0; i < items.size(); i++) {
      int at = first ? i : items.size() - 1 - i;
      if (items.get(at).isEnabled()) {
        return at;
      }
    }
    return -1;
  }

  /**
   * Attaches the menu to {@code target} at the point it opened at while {@code state} is open, and
   * opens it there with the secondary button, unless the target has a handler for that already:
   * the rows of a list, for example, can each open it after selecting themselves. A text field
   * inside the target opens its own menu instead ({@link El#fieldMenu}).
   *
   * @return the target
   */
  public static El contextMenu(El target, State state, List<Item> items) {
    if (target.onSecondaryPress() == null) {
      target.onSecondaryPress(state::openAt);
    }
    return target.overlay(
        state.isOpen()
            ? Popup.slide(
                Theme.CURRENT.get(), menu(state, items).atPoint(state.x, state.y), Side.BOTTOM)
            : null);
  }

  /**
   * The menu's panel, an overlay to attach to an element with {@link El#overlay} and place, as
   * {@link #dropdown} and {@link #contextMenu} do; it is dismissed with {@link State#close}.
   */
  public static El menu(State state, List<Item> items) {
    Theme theme = Theme.CURRENT.get();
    return panel(theme, state, items, 0, null, false).onDismiss(state::close);
  }

  /** A select leaves the leading column free and checks the current choice on the right. */
  static El choices(Theme theme, State state, List<Item> items) {
    return panel(theme, state, items, 0, null, true).onDismiss(state::close);
  }

  /** The menu of a {@link MenuBar}'s title, dismissed with {@link State#close} and the bar's. */
  static El menu(Theme theme, State state, List<Item> items, Bar bar) {
    return panel(theme, state, items, 0, bar, false).dismissGroup(bar.group()).onDismiss(() -> {
      state.close();
      bar.leave().run();
    });
  }

  private static El panel(
      Theme theme, State state, List<Item> items, int level, Bar bar, boolean choices) {
    if (level == 0 && state.opening != 0) {
      if (state.active(0) < 0) {
        state.highlightByKey(0, enabledEnd(items, state.opening > 0));
      }
      state.opening = 0;
    }
    state.fit(level, items);
    El panel = Popup.menu(theme, col())
        .key(level == 0 ? "menu" : "submenu")
        .role("menu")
        .focusable()
        .focusRing(theme.accent().edge())
        .padding(theme.space().s())
        .scroll()
        .scrollbars(theme.scrollbars())
        .revealRow(state.takeReveal(level)) // the items are its children, separators counted
        .onKey(k -> key(k, state, items, level, bar));
    for (int i = 0; i < items.size(); i++) {
      panel.child(
          items.get(i).isSeparator()
              ? el().h(theme.size().stroke())
                  .shrink(0)
                  .margin(theme.space().xs(), 0, theme.space().xs(), 0)
                  .fill(theme.border().subtle())
              : item(theme, state, items, i, level, bar, choices));
    }
    return panel;
  }

  private static El item(
      Theme theme, State state, List<Item> items, int i, int level, Bar bar, boolean choices) {
    Item item = items.get(i);
    boolean enabled = item.isEnabled();
    boolean lit = i == state.active(level);
    int text =
        enabled && item.dangerous() ? theme.danger().text() : PassiveContent.text(theme, enabled);
    int quiet = PassiveContent.muted(theme, enabled);
    El leading = null;
    boolean checkAtEnd = item.checked() && item.leading() != null;
    if (item.leading() != null) {
      leading = item.leading().get().shrink(0);
    } else if (item.checked() && !choices) {
      leading = icon(CHECKED).color(text);
    } else if (item.icon() != null) {
      leading = Icon.Picture.color(
          icon(item.icon(), enabled ? Icon.Variant.NORMAL : Icon.Variant.DISABLED), text);
    }
    boolean opens = item.opens();
    boolean mnemonicTitle = level == 0 && bar != null && bar.mnemonics();
    String shown = mnemonicTitle ? MenuBar.text(item.label()) : item.label();
    El textEl = label(shown).color(text).ellipsis().minSize(0, 0);
    if (mnemonicTitle && bar.marks()) {
      int at = MenuBar.mnemonic(item.label());
      if (at >= 0) {
        textEl.underline(at, shown.offsetByCodePoints(at, 1));
      }
    }
    El content = choices
        ? PassiveContent.choice(
            theme,
            leading,
            textEl,
            item.checked() ? icon(CHECKED).color(theme.accent().edge()) : null)
        : PassiveContent.row(
            theme,
            PassiveContent.leading(theme, leading),
            textEl,
            !opens && item.shortcut() != null
                ? Kbd.fitting(
                    theme,
                    item.shortcut(),
                    enabled,
                    theme.space().l(),
                    theme.size().control())
                : null,
            checkAtEnd ? icon(CHECKED).color(text) : null,
            opens ? icon(SUBMENU).color(quiet) : null);
    // After a rest, the item's submenu opens and any other of its level closes.
    content.onHoverFor(
        theme.motion().submenuDelay(), () -> state.openSubmenu(level, opens ? i : -1));
    int fill = 0;
    if (lit) {
      if (!enabled) {
        fill = theme.material() == null
            ? over(theme.menuFill(), theme.surface().hover())
            : theme.surface().hover();
      } else {
        fill = Popup.menuHighlight(theme, choices && item.checked());
      }
    }
    El el = row()
        .key((level == 0 ? "item-" : "subitem-") + i)
        .role("menuitem")
        .label(shown)
        .h(theme.size().control())
        .shrink(0)
        .radius(Popup.itemRadius(theme))
        .fill(fill)
        .onHoverFor(0, () -> state.highlight(level, i))
        .disabled(!enabled)
        .current(lit) // the highlight, which a dump would otherwise show only as a color
        .child(content);
    // A text cut short shows whole in a tooltip: at once where the keys highlight it, since the
    // menu keeps the focus, else after a rest of the pointer; never both at a level.
    if (!state.keyed(level)) {
      Tooltip.whenShortened(el, shown);
    } else if (lit) {
      el.overlay(Tooltip.whole(theme, shown));
    }
    if (item.checked()) {
      el.checked(true);
    }
    if (opens) {
      el.expanded(state.submenu(level) == i);
    }
    if (enabled) {
      el.onPress(() -> choose(state, items, i, level, bar));
    }
    if (opens && state.submenu(level) == i) {
      el.overlay(Popup.side(
              theme,
              panel(theme, state, item.submenu(), level + 1, bar, false),
              Side.RIGHT,
              Style.Align.START,
              theme.space().s() + theme.size().stroke())
          .onDismiss(() -> state.openSubmenu(level, -1)));
    }
    return el;
  }

  /** An {@link Item#onChoose} handler that keeps the menu open and its item highlighted. */
  interface KeepOpen extends Runnable {}

  /** Chooses an item: opens its submenu, or closes the menu and runs its handler. */
  private static void choose(State state, List<Item> items, int i, int level, Bar bar) {
    if (i < 0 || i >= items.size()) {
      return;
    }
    Item item = items.get(i);
    if (item.submenu() != null) {
      if (item.isEnabled()) {
        state.highlight(level, i);
        state.openSubmenu(level, i);
      }
    } else if (item.onChoose() != null) {
      if (item.onChoose() instanceof KeepOpen) {
        if (state.active(level) != i) {
          state.highlight(level, i);
        }
        item.onChoose().run();
        return;
      }
      state.close();
      if (bar != null) {
        bar.leave().run();
      }
      item.onChoose().run();
    }
  }

  /** What a key does in the menu at this level; whether it took it. */
  private static boolean key(Key k, State state, List<Item> items, int level, Bar bar) {
    if ((k.modifiers() & ~Key.SHIFT) != 0) {
      return false;
    }
    int active = state.active(level);
    int next = switch (k.name()) {
      case "ArrowDown" -> step(items, active, 1);
      case "ArrowUp" -> step(items, active < 0 ? items.size() : active, -1);
      case "Home" -> step(items, -1, 1);
      case "End" -> step(items, items.size(), -1);
      default -> -2;
    };
    if (next != -2) {
      state.highlightByKey(level, next);
      return true;
    }
    switch (k.name()) {
      case "Enter", "Space" -> {
        if (active >= 0 && !k.repeat()) { // a held key would else confirm what it armed
          choose(state, items, active, level, bar);
          if (state.submenu(level) == active) {
            state.highlightByKey(level + 1, step(items.get(active).submenu(), -1, 1));
          }
        }
        return true;
      }
      case "ArrowRight" -> {
        if (active >= 0 && items.get(active).opens()) {
          state.openSubmenu(level, active);
          state.highlightByKey(level + 1, step(items.get(active).submenu(), -1, 1));
        } else if (bar != null && bar.sideways() != null) {
          bar.sideways().accept(1);
        }
        return true;
      }
      case "ArrowLeft", "Escape" -> {
        if (level > 0) {
          int opener = state.submenu(level - 1);
          state.openSubmenu(level - 1, -1);
          state.highlightByKey(level - 1, opener);
        } else if (k.name().equals("Escape")) {
          state.close(); // a horizontal bar that has the keys keeps them
          if (bar != null && bar.sideways() == null) {
            bar.leave().run();
          }
        } else if (bar != null && bar.sideways() != null) {
          bar.sideways().accept(-1);
        }
        return true;
      }
      case "Tab" -> {
        if (level > 0) {
          return false; // the menu closes
        }
        state.close();
        if (bar != null) {
          bar.leave().run();
        }
        return true;
      }
      default -> {
        if (level == 0 && bar != null && bar.mnemonics()) {
          int found = MenuBar.byMnemonic(items, k.name());
          if (found < 0) {
            return false;
          }
          if (items.get(found).opens()) {
            state.highlightByKey(0, found);
            state.openSubmenu(0, found);
            state.highlightByKey(1, step(items.get(found).submenu(), -1, 1));
          } else {
            choose(state, items, found, 0, bar);
          }
          return true;
        }
        String name = k.name();
        if (name.length() == 1 && Character.isLetterOrDigit(name.charAt(0))) {
          int found = startingWith(items, active, name);
          if (found >= 0) {
            state.highlightByKey(level, found);
          }
          return true;
        }
        return false;
      }
    }
  }

  /** The next item from {@code from} in this direction, around at the ends; -1 if there is none. */
  static int step(List<Item> items, int from, int direction) {
    int n = items.size();
    for (int i = 1; i <= n + 1; i++) {
      int at = Math.floorMod(from + direction * i, n + 1);
      if (at < n && !items.get(at).isSeparator()) {
        return at;
      }
    }
    return -1;
  }

  /** The next item after {@code from} whose text starts with {@code letter}; -1 for none. */
  static int startingWith(List<Item> items, int from, String letter) {
    String start = letter.toLowerCase(Locale.ROOT);
    int n = items.size();
    for (int i = 1; i <= n; i++) {
      int at = Math.floorMod(from + i, n);
      Item item = items.get(at);
      if (!item.isSeparator() && item.label().toLowerCase(Locale.ROOT).startsWith(start)) {
        return at;
      }
    }
    return -1;
  }
}
