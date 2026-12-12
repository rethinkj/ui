package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A short text, or any content, that shows below an element, centered on it, once the pointer has
 * rested on the element for {@link Theme.Motion#tooltipDelay}, and goes when the pointer leaves or
 * presses; and likewise once the keyboard has given the element the focus, with its ring, for as
 * long, until the focus leaves or a key goes down. Once one has shown, the tooltip of the next
 * element the pointer comes to within the delay shows at once, as along a toolbar, unless a press
 * came between ({@link El#whenHoveredFor}). It
 * needs no state: the app's clock carries the delay ({@link El#whenHoveredFor}, {@link
 * El#whenFocusVisibleFor}), and an idle window wakes for it without drawing frames meanwhile. Where
 * there is no room below, it shows above, and where it would cover the element, beside it. Where
 * the pointer rests on an element with a tooltip inside another, also in the rows of a list
 * inside it, only the inner one shows ({@link El#givesWayInside}), and the whole text of a cut
 * label ({@link #whenShortened}) counts as one.
 *
 * <p>Text shows on a lightly tinted surface, light in a dark theme and dark in a light one.
 * The title and the muted description below it wrap at {@link Theme.Sizes#tooltip}. Its {@link
 * Options} add the description, the action's key combination on keycaps at the end of the title
 * row, and a {@link Callout.Kind} with the callout's icon and tint, for an error at a field.
 * Content of the view's own keeps the theme's popup surface and colors.
 *
 * <pre>{@code
 * Tooltip.tooltip(run, "Run statement", Tooltip.options().shortcut(Key.CONTROL, "Enter"))
 * Tooltip.tooltip(field, "Unclosed group", Tooltip.options().kind(Callout.Kind.DANGER))
 * Tooltip.tooltip(update, () -> changes(state))
 * }</pre>
 *
 * <p>In a tree dump it is an overlay of the element, {@code role=tooltip} with its text as the
 * label.
 */
public final class Tooltip {

  private Tooltip() {}

  /** What a tooltip shows beyond its text, and where; {@link #options()} is a plain one. */
  public static final class Options {
    private Key shortcut;
    private String description;
    private Callout.Kind kind;
    private Side side = Side.BOTTOM;
    private Style.Align align = Style.Align.CENTER;

    private Options() {}

    /**
     * The key combination of the anchor's action, after the text on keycaps, its keys named as a
     * menu writes them ({@link Menu#shortcutText}). It only shows: the app binds the key where it
     * binds its other keys.
     *
     * @param modifiers a combination of {@link Key#SHIFT}, {@link Key#CONTROL}, {@link Key#ALT}
     *     and {@link Key#META}
     * @param key the key's name, as {@link Key} lists them: {@code C}, {@code F5}, {@code Enter}
     */
    public Options shortcut(int modifiers, String key) {
      return shortcut(Menu.Item.combination(modifiers, key));
    }

    /** As {@link #shortcut(int, String)}; null for none. */
    Options shortcut(Key key) {
      this.shortcut = key;
      return this;
    }

    /** A text below, muted, that wraps as the text does; null, the default, for none. */
    public Options description(String text) {
      this.description = text;
      return this;
    }

    /**
     * Shows the kind's icon before the text on the tint of a {@link Callout} of that kind: {@link
     * Callout.Kind#DANGER} for an error at a field. Null, the default, for a plain tooltip.
     */
    public Options kind(Callout.Kind kind) {
      this.kind = kind;
      return this;
    }

    /** Where it shows beside the anchor, and how it lines up with it: below and centered. */
    public Options side(Side side, Style.Align align) {
      Objects.requireNonNull(side, "side");
      this.align = Objects.requireNonNull(align, "align");
      this.side = side;
      return this;
    }
  }

  public static Options options() {
    return new Options();
  }

  /**
   * Gives {@code anchor} a tooltip, in place of any other {@link El#whenHoveredFor} and {@link
   * El#whenFocusVisibleFor} look it has.
   *
   * @return the anchor
   */
  public static El tooltip(El anchor, String text) {
    return tooltip(anchor, text, options());
  }

  /** As {@link #tooltip(El, String)}, with a shortcut, a description, a kind or another side. */
  public static El tooltip(El anchor, String text, Options options) {
    Objects.requireNonNull(text, "text");
    Theme theme = Theme.CURRENT.get();
    return tooltip(theme, anchor, () -> panel(theme, text, options));
  }

  /**
   * A tooltip with content of the view's own in place of a text, such as a short document of what
   * an update brings. {@code content} builds it once the tooltip is due, and again for each frame
   * it shows; it may return null for none. Give the content its width; a tooltip takes no input
   * and goes as the pointer leaves the anchor, so what is to be scrolled or pressed belongs in a
   * {@link Popover}.
   */
  public static El tooltip(El anchor, Supplier<El> content) {
    return tooltip(anchor, content, options());
  }

  /** As {@link #tooltip(El, Supplier)}, with a shortcut, a description, a kind or another side. */
  public static El tooltip(El anchor, Supplier<El> content, Options options) {
    Objects.requireNonNull(content, "content");
    Theme theme = Theme.CURRENT.get();
    return tooltip(theme, anchor, () -> {
      El shown = content.get();
      return shown == null ? null : panel(theme, shown, null, options);
    });
  }

  /**
   * A tooltip with the whole text of an anchor whose text may be cut short ({@link El#ellipsis}):
   * as {@link #tooltip}, but it shows only while a text of the anchor ends in an ellipsis.
   */
  public static El whenShortened(El anchor, String text) {
    Theme theme = Theme.CURRENT.get();
    Consumer<El> show = e -> showWhole(theme, e, text);
    return anchor
        .whenHoveredFor(theme.motion().tooltipDelay(), show)
        .whenFocusVisibleFor(theme.motion().tooltipDelay(), show);
  }

  /**
   * Attaches the overlay of {@link #whenShortened} to {@code anchor} at once and hides the tooltip
   * of {@code instead}: for a look of another element, such as a toast that shows its cut message
   * while its Close button has the focus.
   */
  static void showWholeInstead(Theme theme, El anchor, String text, El instead) {
    instead.overlays().stream().filter(o -> KEY.equals(o.key())).forEach(o -> o.opacity(0));
    showWhole(theme, anchor, text);
  }

  private static void showWhole(Theme theme, El anchor, String text) {
    if (anchor.overlays().stream().noneMatch(o -> WHOLE.equals(o.key()) || KEY.equals(o.key()))) {
      anchor.overlay(whole(theme, text));
    }
  }

  /**
   * The overlay of {@link #whenShortened} at once, without a delay: for an anchor the keys
   * highlight without giving it the focus, as a menu's item.
   */
  static El whole(Theme theme, String text) {
    return panel(theme, text).key(WHOLE).whenShortened().givesWayInside();
  }

  private static El tooltip(Theme theme, El anchor, Supplier<El> panel) {
    Consumer<El> show = e -> show(e, panel);
    return anchor
        .whenHoveredFor(theme.motion().tooltipDelay(), show)
        .whenFocusVisibleFor(theme.motion().tooltipDelay(), show);
  }

  /**
   * A hover-only tooltip whose text is read when the delay is due; null means none. A virtual
   * row can decide from its laid-out text then, without an overlay or a focus look on every row.
   */
  static El whenHovered(Theme theme, El anchor, Supplier<String> text) {
    return anchor.whenHoveredFor(
        theme.motion().tooltipDelay(),
        e -> show(e, () -> {
          String tip = text.get();
          return tip == null ? null : panel(theme, tip);
        }));
  }

  private static void show(El anchor, Supplier<El> panel) {
    // One for both looks, and none over the tooltip of an element inside, whose look came first.
    if (anchor.overlays().stream().noneMatch(o -> KEY.equals(o.key())) && !showsInside(anchor)) {
      El shown = panel.get();
      if (shown != null) {
        // A tooltip the view gives stands in place of the one with the anchor's whole text.
        anchor.overlays().stream().filter(o -> WHOLE.equals(o.key())).forEach(o -> o.opacity(0));
        anchor.overlay(shown.givesWayInside()); // of nested tooltips, the inner one shows
      }
    }
  }

  /**
   * Whether an element inside {@code el} shows a tooltip; a cut text's whole one only where
   * layout has already run, as in the rows of a virtual list.
   */
  private static boolean showsInside(El el) {
    for (El child : el.children()) {
      if (child.opacity() == 0) {
        continue; // the view hides it, and what it holds
      }
      for (El overlay : child.overlays()) {
        boolean tip = KEY.equals(overlay.key()) || WHOLE.equals(overlay.key()) && shortened(child);
        if (tip && overlay.opacity() > 0) { // the view may hide one it attached itself
          return true;
        }
      }
      if (showsInside(child)) {
        return true;
      }
    }
    return false;
  }

  /** Whether a text of {@code el}, or of an element inside it, ends in an ellipsis. */
  private static boolean shortened(El el) {
    return el.text() != null && el.text().shortened()
        || el.children().stream().anyMatch(Tooltip::shortened);
  }

  private static final String KEY = "tooltip";
  private static final String WHOLE = "whole-text"; // the key of a cut text's tooltip

  /** The tooltip's overlay, for components that decide in their own look whether it shows. */
  static El panel(Theme theme, String text) {
    return panel(theme, text, options());
  }

  /**
   * The tooltip's panel alone, for a view that decides itself where and when it shows, such as
   * a message at the caret ({@link El#atCaret}) as an overlay of a field.
   */
  public static El panel(String text, Options options) {
    return panel(Theme.CURRENT.get(), text, options);
  }

  /** As {@link #panel(Theme, String)}, with a shortcut, a description, a kind or another side. */
  static El panel(Theme theme, String text, Options options) {
    return panel(theme, null, text, options);
  }

  private static El wrapping(Theme theme, El text) {
    text.style().minWidth = Len.ZERO;
    text.wrapText().ellipsis().style().maxWidth = Len.px(theme.size().tooltip());
    return text;
  }

  private static El panel(Theme theme, El content, String title, Options options) {
    boolean custom = content != null;
    Theme.TooltipStyle style = theme.tooltipStyle(options.kind, custom);
    El words = custom
        ? content
        : wrapping(
            theme,
            label(Label.Variant.SMALL, title)
                .font(theme.type().strong().font().get())
                .color(style.title()));
    boolean details = options.description != null;
    if (options.shortcut != null) {
      words = row()
          .align(Style.Align.CENTER)
          .gap(theme.space().m())
          .child(words)
          .child(Kbd.kbd(theme, options.shortcut));
      if (!custom && details) {
        words.justify(Style.Content.SPACE_BETWEEN);
      }
    }
    if (details) {
      words = col()
          .gap(custom ? theme.space().xs() : theme.space().s())
          .child(words)
          .child(wrapping(
              theme, label(Label.Variant.SMALL, options.description).color(style.description())));
    }
    El panel = row()
        .key(KEY)
        .role("tooltip")
        .label(title)
        .inert() // it only shows, also content of the view's own with links
        .align(Style.Align.START)
        .gap(theme.space().s())
        .fill(style.fill())
        .border(theme.size().stroke(), style.edge())
        .shadow(style.shadow())
        .motion(theme.motion().fade());
    if (custom) {
      panel
          .padding(theme.space().s(), theme.space().m())
          .radius(theme.radius().medium())
          .side(options.side, options.align, theme.space().s());
    } else {
      // Let the column and the text inside shrink beside an icon and fixed-width keycaps.
      words.style().minWidth = Len.ZERO;
      float gap = theme.space().s() + theme.space().xs();
      panel
          .padding(details ? gap + theme.size().stroke() : gap, theme.space().l())
          .radius(theme.radius().medium() + theme.space().xs())
          .side(options.side, options.align, gap);
    }
    if (options.kind != null) {
      panel.child(Icon.icon(
              Callout.symbol(options.kind), Icon.Variant.MUTED, theme.size().icon())
          .color(style.mark()));
    }
    return panel.child(words);
  }
}
