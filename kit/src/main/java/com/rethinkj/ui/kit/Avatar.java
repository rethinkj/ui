package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import java.util.List;
import java.util.Locale;

/**
 * A round mark with initials or an icon. The same name picks the same hue from
 * {@link Theme.Badges#avatars} on every run. The default themes use that hue for a pastel fill,
 * a fine border and the initials or icon. In a tree dump it is {@code role=img} with the name
 * as its label.
 *
 * <pre>{@code
 * Avatar.avatar("prod-eu")                      // "PE" on a color of its own
 * Avatar.avatar("localhost", Symbol.SERVER, 20) // an icon instead of initials
 * }</pre>
 */
public final class Avatar {

  private Avatar() {}

  /** A mark with the name's initials, as high as a control. */
  public static El avatar(String name) {
    Theme theme = Theme.CURRENT.get();
    return avatar(name, null, theme.size().control());
  }

  /**
   * @param icon in place of the initials; null for the initials
   * @param size the diameter in logical pixels
   */
  public static El avatar(String name, Icon icon, float size) {
    Theme theme = Theme.CURRENT.get();
    Theme.AvatarStyle style = theme.avatarStyle(color(theme.badge().avatars(), name));
    El mark = row()
        .role("img")
        .label(name)
        .size(size, size)
        .shrink(0)
        .center()
        .radius(size / 2)
        .fill(style.fill())
        .border(style.stroke(), style.edge());
    if (icon != null) {
      return mark.child(Icon.Picture.color(
          Icon.icon(icon, Icon.Variant.NORMAL, Math.round(size * 0.6f)), style.ink()));
    }
    return mark.child(El.text(initials(name))
        .font(theme.type().heading().font().get())
        .fontSize(Math.round(size * 0.42f))
        .color(style.ink()));
  }

  /** The color of a name: the same for the same name, from its characters alone. */
  static int color(List<Integer> palette, String name) {
    return palette.get(Math.floorMod(name.hashCode(), palette.size()));
  }

  /**
   * The first letter or digit of each of the first two words, words being runs of letters and
   * digits: {@code prod-eu} is {@code PE}, {@code localhost} {@code L}.
   */
  static String initials(String name) {
    StringBuilder out = new StringBuilder();
    boolean inWord = false;
    for (int i = 0; i < name.length() && out.length() < 2; ) {
      int c = name.codePointAt(i);
      boolean letter = Character.isLetterOrDigit(c);
      if (letter && !inWord) {
        out.appendCodePoint(c);
      }
      inWord = letter;
      i += Character.charCount(c);
    }
    return out.toString().toUpperCase(Locale.ROOT);
  }
}
