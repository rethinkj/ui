package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;
import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Style;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A focusable field that records a keyboard shortcut: while it has the focus, the next key that is
 * not a bare modifier, together with the held modifiers, becomes its value and is shown with {@link
 * Kbd}. When empty it shows {@link Texts#pressShortcut}.
 *
 * <pre>{@code
 * ShortcutField.shortcutField(state.saveShortcut, state::saveShortcut)
 * ShortcutField.shortcutField(editing.at(Settings.SAVE_SHORTCUT))
 * }</pre>
 *
 * <ul>
 *   <li><strong>Any non-modifier key</strong> (with or without modifiers) records the combination
 *       and calls {@code onChange}.
 *   <li><strong>Tab</strong> and <strong>Shift+Tab</strong> without other modifiers move the focus
 *       as usual for keyboard-only operation; modified Tab combinations (such as Ctrl+Tab) are
 *       recorded.
 *   <li><strong>Backspace</strong> or <strong>Delete</strong> without modifiers, or the trailing
 *       clear button shown while a value is set, clears the shortcut ({@code onChange.accept(null)}).
 *   <li><strong>Escape</strong> without modifiers is never recorded: the value stays and the key
 *       goes on, so that it cancels the dialog or popover the field is in.
 * </ul>
 *
 * <p>In a tree dump the field is {@code role=textbox} with its combination as {@link
 * Menu#shortcutText} writes it in {@code value="..."}. A {@link Form} names it after its field's
 * label; elsewhere give it a name with {@link El#label}. Passing a {@code null} handler or a
 * read-only {@link Prop} disables it.
 */
public final class ShortcutField {

  private ShortcutField() {}

  /**
   * @param value the current shortcut, or null when unset
   * @param onChange receives the recorded shortcut or null when cleared; null disables the field
   */
  public static El shortcutField(Key value, Consumer<Key> onChange) {
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    boolean enabled = onChange != null;
    String text = value != null ? Menu.shortcutText(value) : texts.pressShortcut();
    float xs = theme.space().xs();
    float s = theme.space().s();
    float m = theme.space().m();
    int fill = theme.surface().raised();
    El field = row()
        .role("textbox")
        .disabled(!enabled)
        .minSize(theme.size().field(), 0) // grows with a long combination, clips it when it can't
        .h(theme.size().control())
        .align(Style.Align.CENTER)
        .gap(s)
        .padding(0, value == null ? m : enabled ? xs : s, 0, value == null ? m : s)
        .radius(theme.radius().medium())
        .fill(fill)
        .motion(theme.motion().feedback());
    if (value != null) {
      field.value(text);
      field.child(row()
          .grow(1)
          .minSize(0, 0)
          .clip()
          .align(Style.Align.CENTER)
          .child(Kbd.kbd(theme, value)));
      if (enabled) {
        field.child(FieldActions.clearButton(theme, () -> onChange.accept(null))
            .shrink(0)
            .focusable()
            .focusRing(theme.accent().edge()));
      }
    } else {
      field.child(label(texts.pressShortcut())
          .color(enabled ? theme.text().muted() : theme.text().disabled())
          .ellipsis()
          .grow(1)
          .minSize(0, 0));
    }
    if (!enabled) {
      return TextField.edge(
          theme, field, theme.border().subtle(), theme.border().subtle());
    }
    int hover = over(fill, theme.surface().hover());
    int hoverEdge = TextField.hoverBorder(theme);
    return TextField.edge(theme, field, theme.border().control(), theme.border().control())
        .focusable()
        .focusRing(theme.accent().edge())
        .cursor(Cursor.POINTER)
        .whenHovered(e -> TextField.edge(theme, e.fill(hover), hoverEdge, hoverEdge))
        .whenFocusWithin(
            e -> TextField.edge(theme, e, theme.accent().color(), theme.accent().color()))
        .onKey(k -> key(field, k, value, onChange));
  }

  /**
   * A shortcut field of a {@link Prop}: its value, written back on each recorded or cleared
   * shortcut, with the error of its field when the prop comes from an {@link Editing}. A prop that
   * cannot be written disables it.
   */
  public static El shortcutField(Prop<Key> value) {
    Objects.requireNonNull(value, "value");
    Theme theme = Theme.CURRENT.get();
    return Prop.shown(theme, shortcutField(value.get(), value.onChange()), value);
  }

  private static boolean key(El field, Key k, Key current, Consumer<Key> onChange) {
    if (!field.isFocused()) {
      return false;
    }
    String name = k.name();
    if (name.equals("Tab") && (k.modifiers() & ~Key.SHIFT) == 0) {
      return false;
    }
    if (name.equals("Escape") && k.modifiers() == 0) {
      return false;
    }
    if (isModifier(name)) {
      return true;
    }
    if (k.repeat()) {
      return true;
    }
    if (k.modifiers() == 0 && (name.equals("Backspace") || name.equals("Delete"))) {
      if (current != null) {
        onChange.accept(null);
      }
      return true;
    }
    Key recorded = new Key(name, k.modifiers(), false);
    if (!recorded.equals(current)) {
      onChange.accept(recorded);
    }
    return true;
  }

  private static boolean isModifier(String name) {
    return switch (name) {
      case "Shift", "Control", "Alt", "Meta", "Unidentified" -> true;
      default -> false;
    };
  }
}
