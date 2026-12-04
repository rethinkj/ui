package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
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
