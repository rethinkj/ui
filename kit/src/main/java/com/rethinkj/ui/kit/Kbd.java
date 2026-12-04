package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A key or key combination shown as small keycaps, reusing {@link Menu#shortcutText}'s platform
 * naming and {@link Texts#CURRENT}:
 *
 * <pre>{@code
 * Kbd.kbd(new Key("P", Key.CONTROL | Key.SHIFT, false))
 * Kbd.kbd("Ctrl", "K")
 * }</pre>
 *
 * <p>Each keycap is a quiet neutral {@link Badge} in a non-shrinking row with {@link
 * Theme.Spacing#xs} between caps. The row's label is the combination joined with {@code "+"} (such
 * as {@code Ctrl+Shift+P}), and its first baseline is the baseline of the keycap text so it sits
 * cleanly on the baseline of body and small text in a {@link com.rethinkj.ui.Style.Align#BASELINE}
 * row.
 */
public final class Kbd {

  private Kbd() {}

  /**
   * Keycaps for {@code key}, formatted in platform modifier order ({@code Win}/{@code Super},
   * {@code Ctrl}, {@code Alt}, {@code Shift}) and translated through {@link Texts#key}.
   */
  public static El kbd(Key key) {
    return kbd(Theme.CURRENT.get(), key);
  }

  /**
   * Keycaps for the given English key names, each translated through {@link Texts#key} in the
   * order passed (as {@link Texts#keys} does).
   */
  public static El kbd(String... keys) {
    Objects.requireNonNull(keys, "keys");
    Texts texts = Texts.CURRENT.get();
    List<String> named = new ArrayList<>(keys.length);
    for (String key : keys) {
      named.add(texts.key(Objects.requireNonNull(key, "key")));
    }
    return caps(Theme.CURRENT.get(), named);
  }

  static El kbd(Theme theme, Key key) {
    Objects.requireNonNull(key, "key");
    return caps(theme, Menu.shortcutKeys(key));
  }

  /**
   * Keycaps for an already-formatted shortcut text (as {@link Menu#shortcutText} or {@link
   * Texts#keys} writes it), without translating again; dimmed when {@code enabled} is false.
   */
  static El shortcut(Theme theme, String text, boolean enabled) {
    El row = caps(theme, split(Objects.requireNonNull(text, "text")));
    return enabled ? row : row.opacity(Icon.Picture.DISABLED_OPACITY);
  }

  /**
   * Keycaps that hide whole where a row runs out of room, so the controls after them stay in the
   * row: where the keycaps no longer fit beside the zero-width spacer, they wrap onto a second
   * line that the clip cuts away. The slot gives way before anything else in the row, so the
   * text before it keeps its width while the keycaps hide.
   */
  static El fitting(Theme theme, String text, boolean enabled, float gap, float line) {
    return row()
        .wrap()
        .h(line)
        .minSize(0, 0)
        .shrink(1e9f) // so dominant a share of a row's shortfall that the rest keep their width
        .align(Style.Align.CENTER)
        .clip()
        .child(el().h(line))
        .child(shortcut(theme, text, enabled).margin(0, 0, 0, gap));
  }

  /** Splits a formatted shortcut on {@code '+'} between non-empty parts so {@code "+"} and {@code "Num +"} stay whole. */
  static List<String> split(String text) {
    if (text.isEmpty()) {
      return List.of();
    }
    List<String> parts = new ArrayList<>();
    int start = 0;
    for (int i = 0; i < text.length(); i++) {
      if (text.charAt(i) == '+' && i > start && i + 1 < text.length()) {
        parts.add(text.substring(start, i));
        start = i + 1;
      }
    }
    parts.add(text.substring(start));
    return parts;
  }

  private static El caps(Theme theme, List<String> keys) {
    El row = row().gap(theme.space().xs()).shrink(0);
    if (!keys.isEmpty()) {
      row.label(String.join("+", keys));
    }
    for (String key : keys) {
      row.child(Badge.badge(key));
    }
    return row;
  }
}
