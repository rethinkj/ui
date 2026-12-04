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
 * title, a text that wraps and optional actions at the right ({@link Theme#callout}). Two
 * appearances are offered through {@link Variant}: {@link Variant#TINTED} (the default), a soft
 * tint of the kind's color inside a matching hairline, and {@link Variant#NEUTRAL}, a quiet
 * neutral surface with the card's lift and the icon in a tinted badge. The actions stand beside
 * the text while that leaves the text at least {@link Theme.Sizes#field} wide, and below it at the
 * right otherwise, as in a narrow dialog, under each other where they do not fit in a row there.
 * In a tree dump it is {@code role=note} with the title as its label.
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
     * A soft tint of the kind's color inside a matching hairline ({@link Theme.CalloutTone#fill}
     * and {@link Theme.CalloutTone#border}): the default, for highlighted notices and Markdown
     * alerts.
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

  private Callout() {}

  /**
   * A {@link Variant#TINTED} callout.
   *
   * @param text below the title, wrapping; null for none
   * @param actions buttons at the right, in the order shown: beside the text, or below it where
   *     beside it the text would be narrower than {@link Theme.Sizes#field}, and under each other
   *     where below it they do not fit in a row
   */
  public static El callout(Kind kind, String title, String text, El... actions) {
    return callout(Variant.TINTED, kind, title, text, actions);
  }

  /**
   * A callout in the given visual {@link Variant}.
   *
   * @param variant {@link Variant#TINTED} or {@link Variant#NEUTRAL}
   * @param text below the title, wrapping; null for none
   * @param actions buttons at the right, in the order shown: beside the text, or below it where
   *     beside it the text would be narrower than {@link Theme.Sizes#field}, and under each other
   *     where below it they do not fit in a row
   */
  public static El callout(Variant variant, Kind kind, String title, String text, El... actions) {
    Objects.requireNonNull(variant, "variant");
    Objects.requireNonNull(kind, "kind");
    Theme theme = Theme.CURRENT.get();
    El body = text == null
        ? null
        : label(Label.Variant.MUTED, text)
            .color(
                variant == Variant.TINTED
                    ? theme.callout().text()
                    : theme.text().muted())
            .wrapText();
    return frame(variant, kind, symbol(kind), title, body, actions);
  }

  /**
   * The tinted callout's frame — icon, title, optional body element and optional actions — shared
   * with {@link Markdown} alerts.
   */
  static El frame(Kind kind, Icon symbol, String title, El body, El... actions) {
    return frame(Variant.TINTED, kind, symbol, title, body, actions);
  }

  /** The callout's frame in the given variant. */
  static El frame(Variant variant, Kind kind, Icon symbol, String title, El body, El... actions) {
    Theme theme = Theme.CURRENT.get();
    Theme.Callouts callouts = theme.callout();
    Theme.CalloutTone tone = callouts.of(kind);
    boolean singleLine = body == null;
    El words = col()
        .grow(1)
        .gap(theme.space().xs())
        .child(label(Label.Variant.STRONG, title).wrapText());
    words.style().minWidth = Len.ZERO;
    if (body != null) {
      words.child(body);
    }
    El glyph = Icon.Picture.color(icon(symbol), tone.mark());
    El lead = variant == Variant.TINTED
        ? glyph
        : row()
            .size(theme.size().control(), theme.size().control())
            .shrink(0)
            .center()
            .radius(theme.radius().medium())
            .fill(tone.badge())
            .border(theme.size().stroke(), tone.badgeBorder())
            .child(glyph);
    El callout = row()
        .role("note")
        .label(title)
        .padding(theme.space().l(), theme.space().xl())
        .gap(theme.space().l())
        .align(singleLine ? Style.Align.CENTER : Style.Align.START)
        .radius(
            variant == Variant.TINTED ? theme.radius().medium() : theme.radius().large())
        .fill(variant == Variant.TINTED ? tone.fill() : callouts.surface())
        .border(
            theme.size().stroke(),
            variant == Variant.TINTED ? tone.border() : callouts.surfaceBorder())
        .child(lead);
    if (variant == Variant.NEUTRAL) {
      callout.shadow(theme.elevation().card());
    }
    if (actions.length == 0) {
      return callout.child(words);
    }
    // The text and the actions in a row that wraps: the text's basis is the least it may have
    // beside them, so the actions go below it, at the right, exactly when it would get less.
    // Below it, too narrow for them in a row, they shrink and wrap under each other.
    El buttons = row()
        .wrap()
        .justify(Style.Content.END)
        .gap(theme.space().m())
        .align(Style.Align.CENTER)
        .alignSelf(Style.Align.CENTER)
        .children(actions);
    buttons.style().marginLeft = Len.AUTO;
    return callout.child(row()
        .wrap()
        .grow(1)
        .minSize(0, 0)
        .align(singleLine ? Style.Align.CENTER : Style.Align.START)
        .gap(theme.space().m())
        .children(words.basis(theme.size().field()), buttons));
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
