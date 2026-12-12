package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Icon.icon;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.Objects;

/**
 * A note inside a view, such as "Restart to apply" below the settings it concerns: an icon, a
 * title, optional body text or custom content, optional actions at the right and an optional close
 * button ({@link Theme#callout}). Two appearances are offered through {@link Variant}: {@link
 * Variant#TINTED} (the default), a soft tint with a ring around the icon, and
 * {@link Variant#NEUTRAL}, a quiet neutral surface with the card's lift and the icon in a tinted
 * badge.
 *
 * <p>The actions stand beside the text while that leaves the text at least {@link Theme.Sizes#field}
 * wide, and below it at the right otherwise, as in a narrow dialog, under each other where they do
 * not fit in a row there. A close button ({@link Options#onClose}) stays anchored at the trailing
 * top corner even when the actions wrap below the text. What goes beyond kind, title, plain text
 * and actions goes into {@link #options()}:
 *
 * <pre>{@code
 * Callout.callout(
 *     Callout.Kind.INFO,
 *     "Sync paused",
 *     Callout.options()
 *         .variant(Callout.Variant.NEUTRAL)
 *         .text("Changes stay local until you sign in again.")
 *         .icon(Symbol.ARROW_SYNC)
 *         .onClose(state::dismiss)
 *         .actions(Button.button(SECONDARY, "Sign in", state::signIn)))
 * }</pre>
 *
 * <p>In a tree dump it is {@code role=note} with the title as its label.
 */
public final class Callout {

  /** What the note is about, which sets its icon and color. */
  public enum Kind {
    /** Something to know, in the theme's blue. */
    INFO,
    /** Something that needs attention, in {@link Theme.Status#warning}. */
    WARNING,
    /** A failure, in {@link Theme.Status#danger}. */
    DANGER,
    /** Something that went well, in {@link Theme.Status#success}. */
    SUCCESS
  }

  /** How the callout sits on its surface. */
  public enum Variant {
    /**
     * A soft tint with a circular badge and a fine ring around the icon. The default for
     * highlighted notices and Markdown alerts.
     */
    TINTED,
    /**
     * A quiet neutral surface ({@link Theme.Callouts#surface} inside {@link
     * Theme.Callouts#surfaceBorder}) lifted by {@link Theme.Elevation#card}, with the icon in a
     * tinted badge ({@link Theme.CalloutTone#badge} and {@link Theme.CalloutTone#badgeBorder}):
     * calmer beside controls or when several notices appear.
     */
    NEUTRAL
  }

  /**
   * What a callout sets beyond its kind and title: visual variant, plain text or custom body,
   * custom icon, close button and action buttons; {@link #options()} is a tinted callout with the
   * kind's icon and no body, actions or close button.
   */
  public static final class Options {
    private Variant variant = Variant.TINTED;
    private String text;
    private El body;
    private Icon icon;
    private Runnable onClose;
    private El[] actions = new El[0];

    private Options() {}

    /** Visual appearance: {@link Variant#TINTED} (the default) or {@link Variant#NEUTRAL}. */
    public Options variant(Variant variant) {
      this.variant = Objects.requireNonNull(variant, "variant");
      return this;
    }

    /**
     * Plain wrapping text below the title; null or empty for none. Replaces any {@link #body(El)}
     * previously set on these options.
     */
    public Options text(String text) {
      this.text = text;
      this.body = null;
      return this;
    }

    /**
     * Custom body element below the title, such as links, inline code or a progress bar; null for
     * none. Replaces any {@link #text(String)} previously set on these options.
     */
    public Options body(El body) {
      this.body = body;
      this.text = null;
      return this;
    }

    /** Custom leading icon in place of the kind's default symbol; null keeps the kind's icon. */
    public Options icon(Icon icon) {
      this.icon = icon;
      return this;
    }

    /**
     * Shows a close button ({@link Button#close}) anchored at the trailing top corner, staying
     * there even when actions wrap below the text; null, the default, for none.
     */
    public Options onClose(Runnable onClose) {
      this.onClose = onClose;
      return this;
    }

    /**
     * Action buttons at the right, in the order shown; null entries are left out, so conditional
     * expressions like {@code canRetry ? button(...) : null} compose cleanly.
     */
    public Options actions(El... actions) {
      this.actions = actions == null ? new El[0] : Section.present(actions);
      return this;
    }
  }

  private Callout() {}

  /** Default options: {@link Variant#TINTED}, the kind's icon, no body, actions or close button. */
  public static Options options() {
    return new Options();
  }

  /** A {@link Variant#TINTED} callout with a title alone. */
  public static El callout(Kind kind, String title) {
    return callout(kind, title, options());
  }

  /**
   * A {@link Variant#TINTED} callout.
   *
   * @param text below the title, wrapping; null or empty for none
   * @param actions buttons at the right, in the order shown (null entries are left out): beside
   *     the text, or below it where beside it the text would be narrower than {@link
   *     Theme.Sizes#field}, and under each other where below it they do not fit in a row
   */
  public static El callout(Kind kind, String title, String text, El... actions) {
    return callout(kind, title, options().text(text).actions(actions));
  }

  /**
   * A callout in the given visual {@link Variant}.
   *
   * @param variant {@link Variant#TINTED} or {@link Variant#NEUTRAL}
   * @param text below the title, wrapping; null or empty for none
   * @param actions buttons at the right, in the order shown (null entries are left out): beside
   *     the text, or below it where beside it the text would be narrower than {@link
   *     Theme.Sizes#field}, and under each other where below it they do not fit in a row
   */
  public static El callout(Variant variant, Kind kind, String title, String text, El... actions) {
    return callout(kind, title, options().variant(variant).text(text).actions(actions));
  }

  /** A callout configured through {@code options}; null for the defaults. */
  public static El callout(Kind kind, String title, Options options) {
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(title, "title");
    if (options == null) { // callout(kind, title, null) resolves here, meaning no text
      options = options();
    }
    Theme theme = Theme.CURRENT.get();
    El body = options.body != null
        ? options.body
        : options.text == null || options.text.isEmpty()
            ? null
            : label(Label.Variant.MUTED, options.text)
                .color(
                    options.variant == Variant.TINTED
                        ? theme.callout().text()
                        : theme.text().muted())
                .wrapText();
    Icon icon = options.icon != null ? options.icon : symbol(kind);
    return frame(options.variant, kind, icon, title, body, options.onClose, options.actions);
  }

  /**
   * The callout's frame — icon, title, optional body element and optional actions — shared with
   * {@link Markdown} alerts.
   */
  static El frame(Variant variant, Kind kind, Icon symbol, String title, El body, El... actions) {
    return frame(variant, kind, symbol, title, body, null, actions);
  }

  /** The callout's frame in the given variant, with optional close button and actions. */
  static El frame(
      Variant variant,
      Kind kind,
      Icon symbol,
      String title,
      El body,
      Runnable onClose,
      El... actions) {
    Theme theme = Theme.CURRENT.get();
    Theme.Callouts callouts = theme.callout();
    Theme.CalloutTone tone = callouts.of(kind);
    boolean singleLine = body == null;
    boolean tinted = variant == Variant.TINTED;
    El words = col()
        .grow(1)
        .gap(tinted ? theme.space().s() : theme.space().xs())
        .child(label(Label.Variant.STRONG, title).wrapText());
    words.style().minWidth = Len.ZERO;
    if (body != null) {
      words.child(body);
    }
    El glyph = Icon.Picture.color(icon(symbol), tone.mark());
    El[] present = actions == null ? new El[0] : Section.present(actions);
    El callout = row()
        .role("note")
        .label(title)
        .gap(theme.space().l())
        .align(singleLine ? Style.Align.CENTER : Style.Align.START)
        .radius(theme.radius().large());
    if (tinted) {
      Theme.CalloutStyle style = theme.calloutStyle(kind);
      callout
          .padding(theme.space().l())
          .fill(present.length == 0 ? style.fill() : style.actionFill())
          .child(halo(theme, style, glyph, singleLine));
    } else {
      float trailing = onClose == null ? theme.space().xl() : theme.space().l();
      callout
          .padding(theme.space().l(), trailing, theme.space().l(), theme.space().xl())
          .fill(callouts.surface())
          .border(theme.size().stroke(), callouts.surfaceBorder())
          .shadow(theme.elevation().card())
          .child(row()
              .size(theme.size().control(), theme.size().control())
              .shrink(0)
              .center()
              .radius(theme.radius().medium())
              .fill(tone.badge())
              .border(theme.size().stroke(), tone.badgeBorder())
              .child(glyph));
    }
    if (present.length == 0) {
      callout.child(words);
    } else {
      // The text and the actions in a row that wraps: the text's basis is the least it may have
      // beside them, so the actions go below it, at the right, exactly when it would get less.
      // Below it, too narrow for them in a row, they shrink and wrap under each other.
      El buttons = row()
          .wrap()
          .justify(Style.Content.END)
          .gap(theme.space().m())
          .align(Style.Align.CENTER)
          .alignSelf(Style.Align.CENTER)
          .children(present);
      buttons.style().marginLeft = Len.AUTO;
      callout.child(row()
          .wrap()
          .grow(1)
          .minSize(0, 0)
          .align(singleLine ? Style.Align.CENTER : Style.Align.START)
          .gap(theme.space().m())
          .children(words.basis(theme.size().field()), buttons));
    }
    if (onClose != null) {
      El close = Button.close(onClose, Button.Size.SMALL).shrink(0);
      if (present.length > 0) { // stays at the top when the actions wrap below the title
        close.alignSelf(Style.Align.START);
      }
      callout.child(close);
    }
    return callout;
  }

  private static El halo(Theme theme, Theme.CalloutStyle style, El glyph, boolean singleLine) {
    float inset = theme.space().s();
    float center = theme.size().icon() + 2 * inset;
    float diameter = center + 2 * inset;
    return row()
        .size(diameter, diameter)
        .shrink(0)
        .margin(singleLine ? 0 : theme.space().xs(), 0, 0, 0)
        .radius(diameter / 2)
        .border(theme.size().stroke(), style.ring())
        .center()
        .child(row()
            .size(center, center)
            .center()
            .radius(center / 2)
            .fill(style.center())
            .child(glyph));
  }

  /** The icon of a kind, also a {@link Tooltip}'s of that kind. */
  static Symbol symbol(Kind kind) {
    return switch (kind) {
      case INFO -> Symbol.INFO;
      case WARNING -> Symbol.WARNING;
      case DANGER -> Symbol.ERROR_CIRCLE;
      case SUCCESS -> Symbol.CHECKMARK_CIRCLE;
    };
  }
}
