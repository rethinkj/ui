package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import java.util.Objects;

/**
 * A short label for a column type ({@code bigint}), a property ({@code PK}, {@code NOT NULL}),
 * a count or a status. A badge is a tinted pill by default. A {@link Variant#MINIMAL} badge
 * shows a colored dot beside plain text. Both can take a solid fill with {@link Options#strong}.
 * A badge can be pressable, have a leading icon or offer a cross to remove it. {@link
 * Theme.Badges#row} fits a row of a grid, tree or list. {@link Theme.Badges#toolbar} fits
 * beside controls in a toolbar or header.
 *
 * <pre>{@code
 * Badge.badge("bigint")
 * Badge.badge(Badge.Kind.ACCENT, "PK")
 * Badge.badge("Paid", Badge.options().kind(Badge.Kind.SUCCESS).variant(Badge.Variant.MINIMAL))
 * Badge.badge("status = paid",
 *     Badge.options().toolbar().onRemove(() -> state.filters.remove(filter)))
 * }</pre>
 *
 * <p>In a tree dump a badge that only shows has no role and its text as its label; a pressable
 * one is {@code role=button}, and the cross is {@code role=button} with the label {@code
 * Remove <text>}. Both keep the focus where it is when pressed ({@link El#keepFocus}), as they act
 * on something else, and Tab reaches them.
 */
public final class Badge {

  /** What a badge says about its subject, which picks its colors from {@link Theme.Badges}. */
  public enum Kind {
    NEUTRAL,
    ACCENT,
    SUCCESS,
    WARNING,
    DANGER
  }

  /** How the badge shows its kind. */
  public enum Variant {
    /** A pill with a light tint and colored text. */
    PILL,
    /** A colored dot or icon beside plain text, without a background. */
    MINIMAL
  }

  private Badge() {}

  /** What a badge looks like and does beyond its text; {@link #options()} is a quiet one. */
  public static final class Options {
    private Kind kind = Kind.NEUTRAL;
    private Variant variant = Variant.PILL;
    private boolean strong;
    private Icon icon;
    private boolean toolbar;
    private Runnable onPress;
    private Runnable onRemove;
    private boolean fit;

    private Options() {}

    public Options kind(Kind kind) {
      this.kind = Objects.requireNonNull(kind, "kind");
      return this;
    }

    /** A {@link Variant#PILL} by default, or {@link Variant#MINIMAL} for a status. */
    public Options variant(Variant variant) {
      this.variant = Objects.requireNonNull(variant, "variant");
      return this;
    }

    /** Fills either variant with the kind's solid color. */
    public Options strong() {
      this.strong = true;
      return this;
    }

    /** An icon before the text. On a minimal badge it replaces the dot. */
    public Options icon(Icon icon) {
      this.icon = icon;
      return this;
    }

    /** The height for a toolbar or a header instead of a row. */
    public Options toolbar() {
      this.toolbar = true;
      return this;
    }

    /** Makes the whole badge a button that runs {@code onPress}. */
    public Options onPress(Runnable onPress) {
      this.onPress = onPress;
      return this;
    }

    /** Puts a cross after the text that runs {@code onRemove}, as for a filter. */
    public Options onRemove(Runnable onRemove) {
      this.onRemove = onRemove;
      return this;
    }

    /** Narrower than its text where the line is, the text ending in an ellipsis. */
    Options fit() {
      this.fit = true;
      return this;
    }
  }

  public static Options options() {
    return new Options();
  }

  /** A quiet neutral badge for a row. */
  public static El badge(String text) {
    return badge(text, options());
  }

  /** A quiet badge of a kind for a row. */
  public static El badge(Kind kind, String text) {
    return badge(text, options().kind(kind));
  }

  /**
   * @param text what the badge says, also its label
   * @param options its kind, look, height and handlers
   */
  public static El badge(String text, Options options) {
    Theme theme = Theme.CURRENT.get();
    Theme.Badges b = theme.badge();
    Theme.Tone tone = tone(theme, options.kind);
    boolean minimal = options.variant == Variant.MINIMAL;
    int fill = options.strong ? tone.strong() : theme.badgeFill(tone, options.variant);
    int ink = options.strong ? tone.strongText() : tone.softText();
    float height = options.toolbar ? b.toolbar() : b.row();
    float side = minimal ? theme.space().s() : theme.space().m();
    float gap =
        minimal ? theme.space().s() + theme.size().stroke() : theme.space().xs();
    El badge = row()
        .label(text)
        .h(height)
        .shrink(0)
        .align(Style.Align.CENTER)
        .gap(gap)
        .padding(0, options.onRemove == null ? side : theme.space().xs(), 0, side)
        .radius(minimal ? theme.radius().small() + theme.size().stroke() : height / 2)
        .fill(fill)
        .motion(theme.motion().feedback());
    if (options.icon != null) {
      badge.child(Icon.Picture.color(
          Icon.icon(options.icon, Icon.Variant.MUTED, b.text().size()), ink));
    } else if (minimal) {
      float dot = b.text().size() * 7 / 12;
      badge.child(el().size(dot, dot)
          .shrink(0)
          .radius(dot / 2)
          .fill(options.strong ? ink : theme.badgeDot(tone)));
    }
    El label = El.text(text)
        .font(b.text().font().get())
        .fontSize(b.text().size())
        .color(minimal && !options.strong ? theme.text().primary() : ink);
    if (options.fit) {
      badge.shrink(1).minSize(0, 0);
      label.ellipsis().minSize(0, 0);
    }
    badge.child(label);
    if (options.onRemove != null) {
      float cross = height - 2 * theme.space().xs();
      badge.child(el().key("remove")
          .role("button")
          .label(Texts.CURRENT.get().remove(text))
          .size(cross, cross)
          .shrink(0)
          .center()
          .radius(theme.radius().small())
          .focusable()
          .keepFocus()
          .focusRing(theme.accent().edge())
          .cursor(Cursor.POINTER)
          .onPress(options.onRemove)
          .whenHovered(e -> e.fill(theme.surface().hover()))
          .whenPressed(e -> e.fill(theme.surface().pressed()))
          .child(Icon.icon(Symbol.DISMISS, Icon.Variant.MUTED, b.text().size()).color(ink)));
    }
    if (options.onPress != null) {
      int hover = options.strong ? over(fill, theme.surface().hover()) : deeper(tone.soft(), HOVER);
      int pressed =
          options.strong ? over(fill, theme.surface().pressed()) : deeper(tone.soft(), PRESSED);
      badge
          .role("button")
          .focusable()
          .keepFocus()
          .focusRing(theme.accent().edge())
          .cursor(Cursor.POINTER)
          .onPress(options.onPress)
          .whenHovered(e -> e.fill(hover))
          .whenPressed(e -> e.fill(pressed));
    }
    return badge;
  }

  // A pressable quiet badge deepens its tint under the pointer and while pressed, rather than
  // laying the hover over it, which would need a second fill.
  static final double HOVER = 1.4;
  static final double PRESSED = 1.8;

  /** The badge colors of {@code kind} in {@code theme}. */
  static Theme.Tone tone(Theme theme, Kind kind) {
    Theme.Badges b = theme.badge();
    return switch (kind) {
      case NEUTRAL -> b.neutral();
      case ACCENT -> b.accent();
      case SUCCESS -> b.success();
      case WARNING -> b.warning();
      case DANGER -> b.danger();
    };
  }

  /** A translucent color with its alpha times {@code factor}, at most opaque. */
  static int deeper(int argb, double factor) {
    int alpha = (int) Math.min(255, Math.round((argb >>> 24) * factor));
    return alpha << 24 | argb & 0xFFFFFF;
  }
}
