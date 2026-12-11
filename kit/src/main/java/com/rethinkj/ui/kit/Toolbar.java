package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A row of icon buttons, buttons, toggle buttons, menu buttons, split buttons, groups and a space
 * that grows, as above a grid or an editor. A group gathers tools that belong together on a tinted,
 * rounded surface of their own. What does not fit moves, from the end, into a menu behind a More
 * button ({@link Symbol#MORE_HORIZONTAL}), as the same actions: a toggle as a checked item, a menu
 * or split button as a submenu, a group between lines. The toolbar learns its width and the width
 * of each item from the layout ({@link El#onResize}) and keeps them in its {@link State}; the frame
 * that brings a new width already shows what fits it.
 *
 * <pre>{@code
 * Toolbar.toolbar(state.toolbar, "Query", List.of(
 *     Toolbar.split(
 *         Button.Variant.PRIMARY, Symbol.PLAY, "Run", state::run, state.runMenu, runItems),
 *     Toolbar.group(
 *         Toolbar.toggle(Symbol.PIN, "Keep results", state.keep, state::keep),
 *         Toolbar.button(Symbol.ARROW_CLOCKWISE, "Refresh", state::refresh)),
 *     Toolbar.spacer(),
 *     Toolbar.text(Symbol.ARROW_EXPORT_LTR, "Export", state::export)))
 * }</pre>
 *
 * <p>With {@link Item#priority} or {@link #control}, labels on icon buttons give way first,
 * then lower-priority items move into More. Embedded controls keep their own Tab stops and keys.
 *
 * <p>The action keys follow WAI-ARIA's toolbar: the toolbar is one stop for Tab, at the item it last had
 * (the first at first); Arrow Left and Right go to the previous and the next item, around the
 * ends, also through groups, Home and End to the first and the last, and Enter and Space press the
 * item. A press with the pointer leaves the focus where it was, as on any button. In a tree dump it
 * is {@code role=toolbar} with its label; its items are buttons with their labels, a toggle {@code
 * checked} or {@code checked=false}, a group {@code role=group} around its items, the More button
 * {@code label="More"}.
 */
public final class Toolbar {

  private Toolbar() {}

  private record Stop(String item, boolean arrow) {}

  private static final Stop MORE = new Stop("more", false);

  private enum Kind {
    BUTTON,
    TEXT,
    TOGGLE,
    MENU,
    SPLIT,
    CONTROL,
    GROUP,
    SPACER
  }

  /** One part of a toolbar; made by the static methods of {@link Toolbar}. */
  public static final class Item {
    final Kind kind;
    final String label;
    final Icon icon;
    final Button.Variant variant;
    final boolean on;
    final Runnable onPress;
    final Consumer<Boolean> onToggle;
    final Menu.State menu;
    final List<Menu.Item> items;
    final List<Item> members;
    final Button.Options options;
    private Integer priority;
    private El control;

    private Item(
        Kind kind,
        String label,
        Icon icon,
        Button.Variant variant,
        boolean on,
        Runnable onPress,
        Consumer<Boolean> onToggle,
        Menu.State menu,
        List<Menu.Item> items,
        List<Item> members,
        Button.Options options) {
      this.kind = kind;
      this.label = label;
      this.icon = icon;
      this.variant = variant;
      this.on = on;
      this.onPress = onPress;
      this.onToggle = onToggle;
      this.menu = menu;
      this.items = items;
      this.members = members;
      this.options = options;
    }

    /**
     * This button, menu button or split button with a button's options: its state, such as {@link
     * Button.State#BUSY}, its tone and shortcut. Its icon is the item's and its size the
     * toolbar's, whatever the options say. In the More menu, an item that is busy or off cannot be
     * chosen, a menu or split button that is off has no submenu, a confirming button's entry arms
     * on the first pick, and the tone and shortcut show as a menu shows them.
     *
     * @throws IllegalArgumentException for a toggle, a group or a spacer
     */
    public Item options(Button.Options options) {
      if (kind != Kind.BUTTON && kind != Kind.TEXT && kind != Kind.MENU && kind != Kind.SPLIT) {
        throw new IllegalArgumentException(
            "a " + kind.name().toLowerCase(Locale.ROOT) + " takes no button options");
      }
      return copy(options.copy());
    }

    private Item copy(Button.Options options) {
      Item copy = new Item(
          kind, label, icon, variant, on, onPress, onToggle, menu, items, members, options);
      copy.priority = priority;
      copy.control = control;
      return copy;
    }

    /**
     * Enables adaptive fitting. Higher numbers keep their place longer, ties favor the first item.
     * Other items have priority zero. Set priorities on group members individually.
     */
    public Item priority(int priority) {
      if (kind == Kind.SPACER || kind == Kind.GROUP) {
        throw new IllegalArgumentException("set priority on individual tools");
      }
      Item copy = copy(options);
      copy.priority = priority;
      return copy;
    }

    private boolean compactable() {
      return icon != null
          && (kind == Kind.TEXT || kind == Kind.MENU || kind == Kind.SPLIT)
          && (options == null || options.canCompact());
    }

    private Button.Options appearance(boolean compact) {
      Button.Options shown = with(icon);
      shown.iconOnly = compact;
      return shown;
    }

    /** The item's options, or plain ones, with this icon and the toolbar's size. */
    private Button.Options with(Icon icon) {
      return (options == null ? Button.options() : options.copy())
          .icon(icon)
          .size(Button.Size.REGULAR);
    }
  }

  /**
   * What a toolbar keeps between builds, which the app holds in its state, one per toolbar: the
   * widths layout gave it and its items, the menu of what does not fit and the item that Tab
   * reaches.
   */
  public static final class State {
    final Menu.State more = new Menu.State();
    final Fitting fitting = new Fitting();
    final Roving keys = new Roving();
    private List<String> overflow = List.of();
    private Stop restore;

    /** The menu of the items that do not fit. */
    public Menu.State more() {
      return more;
    }
  }

  /** A ghost button with an icon alone; its label shows in a tooltip. */
  public static Item button(Icon icon, String label, Runnable onPress) {
    return new Item(
        Kind.BUTTON,
        label,
        Objects.requireNonNull(icon, "icon"),
        Button.Variant.GHOST,
        false,
        onPress,
        null,
        null,
        null,
        null,
        null);
  }

  /** A ghost button with an icon, if any, and text. */
  public static Item text(Icon icon, String text, Runnable onPress) {
    return text(Button.Variant.GHOST, icon, text, onPress);
  }

  /** A button of a variant with an icon, if any, and text. */
  public static Item text(Button.Variant variant, Icon icon, String text, Runnable onPress) {
    return new Item(Kind.TEXT, text, icon, variant, false, onPress, null, null, null, null, null);
  }

  /** A toggle button with an icon alone ({@link Button#toggleIcon}). */
  public static Item toggle(Icon icon, String label, boolean on, Consumer<Boolean> onToggle) {
    return new Item(
        Kind.TOGGLE,
        label,
        Objects.requireNonNull(icon, "icon"),
        Button.Variant.GHOST,
        on,
        null,
        onToggle,
        null,
        null,
        null,
        null);
  }

  /**
   * A ghost button with an icon, if any, and text that opens a dropdown menu ({@link Button#menu});
   * in the More menu it becomes a submenu.
   */
  public static Item menu(Icon icon, String text, Menu.State menu, List<Menu.Item> items) {
    return new Item(
        Kind.MENU,
        text,
        icon,
        Button.Variant.GHOST,
        false,
        null,
        null,
        Objects.requireNonNull(menu, "menu"),
        List.copyOf(items),
        null,
        null);
  }

  /** A split button ({@link Button#split}): the main action and a menu of related ones. */
  public static Item split(
      Button.Variant variant,
      Icon icon,
      String text,
      Runnable onPress,
      Menu.State menu,
      List<Menu.Item> items) {
    return new Item(
        Kind.SPLIT,
        text,
        icon,
        variant,
        false,
        onPress,
        null,
        Objects.requireNonNull(menu, "menu"),
        List.copyOf(items),
        null,
        null);
  }

  /**
   * Tools that belong together, such as Wrap and Format, on a tinted, rounded surface of their
   * own, a little apart from the items beside it; the tools stand lower by the surface's padding.
   * In the More menu, lines set them apart from the other items.
   *
   * @param members icon buttons, buttons, toggles and menu buttons: no split button, spacer or
   *     group
   * @throws IllegalArgumentException for no members or one that a group cannot hold
   */
  public static Item group(Item... members) {
    if (members.length == 0) {
      throw new IllegalArgumentException("a group holds at least one item");
    }
    for (Item member : members) {
      if (member.kind != Kind.BUTTON
          && member.kind != Kind.TEXT
          && member.kind != Kind.TOGGLE
          && member.kind != Kind.MENU) {
        throw new IllegalArgumentException("a group holds buttons, toggles and menus, not a "
            + member.kind.name().toLowerCase(Locale.ROOT));
      }
    }
    return new Item(
        Kind.GROUP, null, null, null, false, null, null, null, null, List.of(members), null);
  }

  /**
   * A self-contained control, such as a search field or segmented choice, with its own Tab stop
   * and keys. Give it a natural or explicit width and an equivalent action or submenu for More.
   */
  public static Item control(El control, Menu.Item overflow) {
    Item item = new Item(
        Kind.CONTROL,
        Objects.requireNonNull(overflow.label(), "label"),
        null,
        null,
        false,
        null,
        null,
        null,
        List.of(overflow),
        null,
        null);
    item.control = Objects.requireNonNull(control, "control");
    return item;
  }

  /** A space that takes the room left over, which pushes the items after it to the end. */
  public static Item spacer() {
    return new Item(Kind.SPACER, null, null, null, false, null, null, null, null, null, null);
  }

  /**
   * @param label what the toolbar is for, its label in a tree dump
   */
  public static El toolbar(State state, String label, List<Item> items) {
    Theme theme = Theme.CURRENT.get();
    // The items with each group's members in its place, and the place of each one's group in
    // items, or -1: the members fit one by one, the first carrying its group's padding and margins.
    List<Item> flat = new ArrayList<>();
    List<Integer> groups = new ArrayList<>();
    for (int g = 0; g < items.size(); g++) {
      Item item = items.get(g);
      for (Item member : item.kind == Kind.GROUP ? item.members : List.of(item)) {
        flat.add(member);
        groups.add(item.kind == Kind.GROUP ? g : -1);
      }
    }
    boolean adaptive =
        flat.stream().anyMatch(item -> item.priority != null || item.kind == Kind.CONTROL);
    Form[] forms = fit(theme, state.fitting, flat, groups, adaptive);
    List<String> overflow = new ArrayList<>();
    for (int i = 0; i < forms.length; i++) {
      if (forms[i] == Form.HIDDEN && flat.get(i).kind != Kind.SPACER) {
        overflow.add(id(flat, i));
      }
    }
    if (adaptive && !overflow.equals(state.overflow)) {
      state.more.close(); // an open entry must not silently become another action
    }
    state.overflow = overflow;
    // The measuring layout may clip the focused item before it fits again.
    Stop[] focused = {null};
    El bar = state
        .fitting
        .row(theme, () -> state.restore = focused[0])
        .role("toolbar")
        .label(label);
    List<El> stops = new ArrayList<>();
    El group = null;
    List<Stop> ids = new ArrayList<>();
    int lastGroup = -1;
    for (int i = 0; i < flat.size(); i++) {
      if (forms[i] == Form.HIDDEN) {
        continue;
      }
      Item item = flat.get(i);
      int first = stops.size();
      El el = build(item, stops, forms[i] == Form.ICON);
      if (item.kind == Kind.SPACER) {
        bar.child(el);
        continue;
      }
      String id = id(flat, i);
      if (adaptive) {
        el.key("tool-" + i).motion(el.motion(), false);
        if (item.kind == Kind.CONTROL) {
          el.whenFocusWithin(e -> focused[0] = new Stop(id, false));
        }
        for (int j = first; j < stops.size(); j++) {
          ids.add(new Stop(id, j != first));
        }
        if (forms[i] == Form.FULL) {
          el.onResize(state.fitting.measure(id, i));
        }
      } else {
        el.onResize(state.fitting.measure(id, i));
      }
      if (groups.get(i) < 0) {
        bar.child(el);
        continue;
      }
      if (groups.get(i) != lastGroup) {
        lastGroup = groups.get(i);
        group = group(theme, i);
        if (adaptive) {
          group.key("group-" + lastGroup);
        }
        bar.child(group);
      }
      group.child(el.h(theme.size().control() - 2 * theme.space().xs())
          .radius(theme.radius().small()));
    }
    if (!overflow.isEmpty()) {
      List<Menu.Item> hidden = new ArrayList<>();
      El[] confirmTimer = {null};
      Integer previous = null; // the group of the last entry
      for (int i = 0; i < flat.size(); i++) {
        if (forms[i] != Form.HIDDEN) {
          continue;
        }
        Item item = flat.get(i);
        if (item.kind == Kind.SPACER) {
          continue;
        }
        int in = groups.get(i);
        if (previous != null && in != previous && (in >= 0 || previous >= 0)) {
          hidden.add(Menu.separator());
        }
        hidden.add(entry(item, state.more, hidden.size(), t -> confirmTimer[0] = t));
        previous = in;
      }
      El more = Button.icon(
              Button.Variant.GHOST,
              Symbol.MORE_HORIZONTAL,
              Texts.CURRENT.get().more(),
              state.more::toggle)
          .key("more")
          .onResize(state.fitting.measure("more"));
      stops.add(more);
      ids.add(MORE);
      bar.child(Menu.dropdown(more, state.more, hidden).overlay(confirmTimer[0]));
    } else {
      state.more.close(); // without its button, the menu would else open again when it returns
    }
    Stop restore = state.restore;
    state.restore = null;
    if (adaptive && restore != null) {
      if (overflow.contains(restore.item())) {
        restore = MORE;
      }
      if (ids.contains(restore)) {
        state.keys.at(restore);
      }
    }
    state.keys.apply(bar, stops, adaptive ? ids : null);
    if (adaptive && !stops.isEmpty()) {
      for (int i = 0; i < stops.size(); i++) {
        Stop id = ids.get(i);
        El stop = stops.get(i).whenFocused(e -> focused[0] = id);
        if (id.equals(restore)) {
          stop.autofocus(new Object());
        }
      }
      var move = bar.onKey();
      bar.onKey(key -> stops.stream().anyMatch(El::isFocused) && move.test(key));
    }
    return bar;
  }

  private enum Form {
    FULL,
    ICON,
    HIDDEN
  }

  private static Form[] fit(
      Theme theme, Fitting fitting, List<Item> items, List<Integer> groups, boolean adaptive) {
    int count = items.size();
    Form[] forms = new Form[count];
    java.util.Arrays.fill(forms, Form.FULL);
    if (!adaptive) {
      int shown = fitting.fit(
          theme,
          count,
          i -> items.get(i).kind == Kind.SPACER
              ? null
              : fitting.width(id(items, i), i)
                  + (opens(groups, i) ? 2 * theme.space().xs() + margins(theme, i) : 0));
      java.util.Arrays.fill(forms, shown, count, Form.HIDDEN);
      return forms;
    }
    float[] widths = new float[count];
    List<Integer> order = new ArrayList<>();
    for (int i = count - 1; i >= 0; i--) {
      if (items.get(i).kind != Kind.SPACER) {
        widths[i] = fitting.width(id(items, i), i);
        if (Float.isNaN(widths[i])) {
          return forms; // show all to measure new items
        }
        order.add(i);
      }
    }
    order.sort(java.util.Comparator.comparingInt(
        i -> Objects.requireNonNullElse(items.get(i).priority, 0)));
    float room = fitting.width();
    float icon = theme.size().control();
    for (int i : order) {
      if (used(theme, forms, groups, widths) <= room) {
        return forms;
      }
      Item item = items.get(i);
      float compact = item.kind == Kind.SPLIT
          ? 2 * icon
              - theme.space().xs()
              + (item.variant == Button.Variant.PRIMARY ? theme.size().stroke() : 0)
          : icon;
      if (item.compactable() && compact < widths[i]) {
        forms[i] = Form.ICON;
        widths[i] = compact;
      }
    }
    if (used(theme, forms, groups, widths) > room) {
      for (int i : order) {
        forms[i] = Form.HIDDEN;
        if (used(theme, forms, groups, widths) + icon + theme.space().xs() <= room) {
          break;
        }
      }
      // A wide control may have freed enough room to restore the most important labels.
      float left =
          room - used(theme, forms, groups, widths) - icon - theme.space().xs();
      for (int i : order.reversed()) {
        if (forms[i] == Form.ICON) {
          float extra = fitting.width(id(items, i), i) - widths[i];
          if (extra <= left) {
            forms[i] = Form.FULL;
            left -= extra;
          }
        }
      }
    }
    return forms;
  }

  /** Recount a group's padding only once, even if its first member moved into More. */
  private static float used(Theme theme, Form[] forms, List<Integer> groups, float[] widths) {
    float gap = theme.space().xs();
    float total = -gap;
    int group = -1;
    for (int i = 0; i < forms.length; i++) {
      if (forms[i] != Form.HIDDEN) {
        total += widths[i] + gap;
        if (groups.get(i) >= 0 && groups.get(i) != group) {
          group = groups.get(i);
          total += 2 * gap + margins(theme, i);
        }
      }
    }
    return total;
  }

  /** Whether the item is the first of its group. */
  private static boolean opens(List<Integer> groups, int i) {
    return groups.get(i) >= 0 && (i == 0 || !groups.get(i - 1).equals(groups.get(i)));
  }

  /** A group's margins: apart from the items before and after it, none at the start. */
  private static float margins(Theme theme, int first) {
    return (first == 0 ? 0 : theme.space().s()) + theme.space().s();
  }

  /** The surface of a group whose first item has this place, which its items go into. */
  private static El group(Theme theme, int first) {
    return El.row()
        .role("group")
        .h(theme.size().control())
        .shrink(0)
        .margin(0, theme.space().s(), 0, first == 0 ? 0 : theme.space().s())
        .padding(theme.space().xs())
        .gap(theme.space().xs())
        .align(Style.Align.CENTER)
        .radius(theme.radius().medium())
        .fill(theme.surface().hover());
  }

  /**
   * The key of an item's width in the state: its label, or its kind and place; apart from the More
   * button's key, also for an item labeled "more", and from an earlier item with the same label.
   */
  private static String id(List<Item> items, int i) {
    Item item = items.get(i);
    if (item.label == null) {
      return item.kind + "-" + i;
    }
    int same = 0;
    for (int j = 0; j < i; j++) {
      same += item.label.equals(items.get(j).label) ? 1 : 0;
    }
    return "label " + same + " " + item.label; // the count first: no label can make another's key
  }

  /** Builds an item; the elements Tab and the arrows reach go into {@code stops}. */
  private static El build(Item item, List<El> stops, boolean compact) {
    return switch (item.kind) {
      case BUTTON ->
        stop(
            stops, Button.icon(item.variant, item.icon, item.label, item.onPress, item.with(null)));
      case TEXT ->
        stop(
            stops, Button.button(item.variant, item.label, item.onPress, item.appearance(compact)));
      case TOGGLE -> stop(stops, Button.toggleIcon(item.icon, item.label, item.on, item.onToggle));
      case MENU ->
        stop(
            stops,
            Button.menu(item.variant, item.label, item.menu, item.items, item.appearance(compact)));
      case SPLIT -> {
        El split = Button.split(
            item.variant,
            item.label,
            item.onPress,
            item.menu,
            item.items,
            item.appearance(compact));
        stop(stops, split.children().getFirst());
        stop(stops, split.children().getLast());
        yield split;
      }
      case CONTROL -> El.row().shrink(0).child(item.control);
      case SPACER -> el().grow(1);
      case GROUP -> throw new IllegalStateException("a group's members are built in its place");
    };
  }

  /** Adds an element to the stops of the keys if it takes the focus: not one that is off. */
  private static El stop(List<El> stops, El el) {
    if (el.isFocusable()) {
      stops.add(el);
    }
    return el;
  }

  /** The menu entry of an item that does not fit, or null for a spacer. */
  private static Menu.Item entry(Item item, Menu.State menu, int at, Consumer<El> onArmed) {
    return switch (item.kind) {
      case BUTTON, TEXT ->
        Button.entry(
            item.label,
            item.icon,
            item.onPress,
            item.with(item.icon),
            menu.isOpen() && menu.active(0) == at,
            onArmed);
      case TOGGLE ->
        Menu.item(item.label, item.onToggle == null ? null : () -> item.onToggle.accept(!item.on))
            .checked(item.on);
      case MENU -> {
        item.menu.close(); // off the bar, its menu would else open again when it comes back
        // as the menu button, its entry opens no menu when busy, off or with nothing to choose
        Menu.Item button = Button.entry(item.label, item.icon, () -> {}, item.with(item.icon));
        if (!button.isEnabled() || item.items.stream().noneMatch(Menu.Item::isEnabled)) {
          yield Button.entry(item.label, item.icon, null, item.with(item.icon));
        }
        Menu.Item sub = Menu.submenu(item.label, item.items);
        sub = item.icon != null ? sub.icon(item.icon) : sub;
        yield button.dangerous() ? sub.danger() : sub;
      }
      case SPLIT -> {
        item.menu.close(); // off the bar, its menu would else open again when it comes back
        if (item.with(item.icon).off()) { // as the split button, its entry opens no menu
          yield Button.entry(item.label, item.icon, null, item.with(item.icon));
        }
        List<Menu.Item> all = new ArrayList<>();
        boolean active = menu.isOpen() && menu.submenu(0) == at && menu.active(1) == 0;
        all.add(Button.entry(
            item.label, item.icon, item.onPress, item.with(item.icon), active, onArmed));
        all.add(Menu.separator());
        all.addAll(item.items);
        yield Menu.submenu(item.label, all);
      }
      case CONTROL -> item.items.getFirst();
      case SPACER, GROUP -> null;
    };
  }
}
