package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.Clipboard;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Shadow;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A button with text, an icon before its text, or an icon alone. A press runs its handler, and so
 * do Enter and Space while it is focused. Tab reaches it, but a press leaves the keyboard focus
 * where it is ({@link El#keepFocus}), so that the editor or grid a toolbar button acts on keeps it;
 * also a press on a button that is off. The text is in {@link Theme.Type#strong}, the medium
 * weight.
 *
 * <p>Primary and secondary buttons lie a hair above their surface ({@link
 * Theme.Elevation#control}), a little higher under the pointer; pressed, a button loses its shadow,
 * its rounded corners tighten to {@link Theme.Radii#small} and its content moves down by {@link
 * Theme.Sizes#stroke}, in the same box, so that a press shows in its shape and not in its color
 * alone. The focus ring lies {@link Theme.Sizes#ringGap} apart from every button.
 *
 * <p>What a button is beyond its variant, text and handler goes into {@link #options()}:
 *
 * <pre>{@code
 * Button.button(PRIMARY, "Run", state::run,
 *     Button.options().icon(Symbol.PLAY).state(state.running ? BUSY : READY))
 * Button.button(PRIMARY, "Drop table", state::drop,
 *     Button.options().tone(Button.Tone.DANGER))
 * Button.button(SECONDARY, "Commit", state::commit,
 *     Button.options().state(state.open() ? READY : DISABLED).shortcut(Key.CONTROL, "S"))
 * }</pre>
 *
 * <p>A button is off when its handler is null or its {@link Options#state} is {@link
 * State#DISABLED}, both alike: it takes no focus, shows no pointer cursor, draws in the disabled
 * colors, a press on it goes to its ancestors, and a tree dump says {@code disabled}. {@link
 * El#disabled(boolean)} on the element a button returns changes only the dump, not what it does.
 */
public final class Button {

  public enum Variant {
    /** The main action of a view, in the accent color. */
    PRIMARY,
    /** Any other action, on a raised surface with an edge. */
    SECONDARY,
    /** A quiet action that shows its surface only while hovered or pressed, as in toolbars. */
    GHOST
  }

  /** What a button's action does to what it acts on, which picks its colors with the variant. */
  public enum Tone {
    /** Any action, in the accent's and the surfaces' colors. */
    NEUTRAL,
    /**
     * An action that destroys something, as Drop table or Discard, in {@link Theme.Danger}'s
     * colors: a primary button filled red with white text, for the confirmation in a dialog; a
     * secondary one with red text and a red edge on the raised surface, beside other actions; a
     * ghost one with red text alone, in a toolbar or a row. Its focus ring is {@link
     * Theme.Danger#ring}. Off, a primary one is filled with {@link Theme.Danger#disabled}.
     */
    DANGER,
    /**
     * An action that confirms or applies something, as Commit or Apply: the icon of a secondary or
     * ghost button is in {@link Theme.Status#success}, and the button is else a neutral one, its
     * text too; a primary button looks as {@link #NEUTRAL}. The icon alone, since a status color
     * stands out 3:1 from a control's fills, enough for a symbol but not for text.
     */
    SUCCESS,
    /**
     * An action that calls for care: the icon of a secondary or ghost button is in {@link
     * Theme.Status#warning}, and the button is else a neutral one, as with {@link #SUCCESS}.
     */
    WARNING,
    /**
     * An action that stands out beside neutral ones, as Undo: the icon of a secondary or ghost
     * button is in {@link Theme.Accent#edge}, and the button is else a neutral one, as with {@link
     * #SUCCESS}.
     */
    ACCENT
  }

  /** Whether a button takes a press now. */
  public enum State {
    /** It takes a press, if it has a handler: the default. */
    READY,
    /**
     * Its action runs. A {@link Progress#spinner} in the text's color, or a {@link Progress#ring}
     * with {@link Options#progress}, stands in place of its icon, or, without one, over the middle
     * of its text, which keeps its place unseen so that the button keeps its width; with {@link
     * Options#busyText} it stands before that text instead. It takes no press, but keeps its
     * colors, its place in the order of Tab and the focus, so that nothing jumps when the work
     * ends; Enter and Space on it do nothing and reach no other handler. A button is busy also
     * without a handler. A tree dump says {@code busy}, WAI-ARIA's {@code aria-busy}, which a
     * script selects as {@code role=button busy}.
     */
    BUSY,
    /** Off, exactly as with a null handler while the view keeps its handler (see {@link Button}). */
    DISABLED
  }

  /** How high a button is; its icon and text keep their size. */
  public enum Size {
    /**
     * {@link Theme.Sizes#controlSmall} high, with narrower padding and the small radius, for a
     * dense row.
     */
    SMALL,
    /** {@link Theme.Sizes#control} high, as a text field: the default. */
    REGULAR,
    /**
     * {@link Theme.Sizes#controlLarge} high, with wider padding, for the one action of an empty
     * view or a welcome page.
     */
    LARGE
  }

  /** How a button's {@link Options#subtitle} sits beside or below its title. */
  public enum Subtitle {
    /**
     * After the title on the same line, in {@link Theme.Type#body} and muted text, keeping the
     * button's height: the default. On a primary button, whose fill the muted color does not
     * stand out from, and on one that is off, it takes the title's color.
     */
    INLINE,
    /**
     * Below the title in {@link Theme.Type#small}, aligned to the start and growing the button to
     * fit both lines.
     */
    STACKED
  }

  /** The shrink weight of an inline subtitle so it ellipsizes before the title starts to shrink. */
  private static final float SUBTITLE_SHRINK = 1e9f;

  // The Escape that last disarmed a confirming button here, which a dialog then does not take.
  private static final ThreadLocal<Key> DISARMED_BY = new ThreadLocal<>();

  /** The colors and shadows of a button: at rest, hovered and pressed, its edge, text and ring. */
  record Look(
      int fill,
      int hover,
      int pressed,
      Theme.Face face,
      int text,
      int ring,
      List<Shadow> rest,
      List<Shadow> lifted) {
    Look(
        int fill,
        int hover,
        int pressed,
        int edge,
        int text,
        int ring,
        List<Shadow> rest,
        List<Shadow> lifted) {
      this(fill, hover, pressed, new Theme.Face(edge), text, ring, rest, lifted);
    }

    void paint(Theme theme, El box) {
      box.fill(fill)
          .border(theme.size().stroke(), face.side())
          .borderColors(face.top(), face.side(), face.bottom(), face.side())
          .background(face.shade())
          .shadow(rest);
    }
  }

  private Button() {}

  /** What a button is beyond its variant, text and handler; {@link #options()} is a plain one. */
  public static final class Options {
    private Icon icon;
    boolean iconOnly; // an adaptive toolbar dropped the label
    private El mark;
    private String subtitle;
    private Subtitle subtitleLayout = Subtitle.INLINE;
    private State state = State.READY;
    private String busyText;
    private double progress = Double.NaN;
    private Tone tone = Tone.NEUTRAL;
    private Size size = Size.REGULAR;
    private Key shortcut;
    private Side openSide;
    private Style.Align openAlign;
    private Side tipSide;
    private String tipDescription;
    private Confirm confirm;
    private String confirmText;

    private Options() {}

    /**
     * An icon before the text, muted beside the text of a neutral secondary or ghost button, in
     * the tone's color with {@link Tone#SUCCESS}, {@link Tone#WARNING} or {@link Tone#ACCENT}, else
     * in the text's color; null for none. Not for {@link #icon(Variant, Icon, String, Runnable,
     * Options)}, whose icon is a parameter of its own.
     */
    public Options icon(Icon icon) {
      this.icon = icon;
      return this;
    }

    /**
     * An element shown before the text in place of an icon, such as a square {@link Avatar}; null
     * for none. Takes precedence over {@link #icon(Icon)} when both are set. Not for {@link
     * #icon(Variant, Icon, String, Runnable, Options)}, which shows no text.
     */
    public Options mark(El mark) {
      this.mark = mark;
      return this;
    }

    /**
     * Secondary text shown after the title on the same line ({@link Subtitle#INLINE}), such as a
     * model's reasoning level; null or empty for none. Included in the tree-dump label and
     * tooltips. Not for {@link #icon(Variant, Icon, String, Runnable, Options)}, which shows no
     * text.
     */
    public Options subtitle(String text) {
      return subtitle(text, Subtitle.INLINE);
    }

    /**
     * Secondary text shown after or below the title; null or empty for none. Included in the
     * tree-dump label and tooltips. Not for {@link #icon(Variant, Icon, String, Runnable,
     * Options)}, which shows no text.
     */
    public Options subtitle(String text, Subtitle layout) {
      this.subtitleLayout = Objects.requireNonNull(layout, "layout");
      this.subtitle = text;
      return this;
    }

    /** Whether it takes a press, is busy or is off: {@link State}. */
    public Options state(State state) {
      this.state = Objects.requireNonNull(state, "state");
      return this;
    }

    /**
     * The text a busy button shows after its spinner, such as {@code "Saving…"}, while the tree
     * dump keeps its own text as its label; null, the default, hides the text under the spinner.
     * The button is as wide as the wider of both texts in either state, so that becoming busy moves
     * nothing beside it. An icon button, which shows no text, shows none.
     */
    public Options busyText(String text) {
      this.busyText = text;
      return this;
    }

    /**
     * How far the work of a busy button has come, from 0 to 1, clamped: a {@link Progress#ring}
     * stands in place of its spinner and fills as the value grows, as while a download runs. NaN,
     * the default, keeps the spinner, for work whose length is not known.
     */
    public Options progress(double fraction) {
      this.progress = fraction;
      return this;
    }

    public Options tone(Tone tone) {
      this.tone = Objects.requireNonNull(tone, "tone");
      return this;
    }

    public Options size(Size size) {
      this.size = Objects.requireNonNull(size, "size");
      return this;
    }

    /**
     * The key combination that runs the button's action elsewhere, shown after its text in a
     * tooltip as a menu writes it ({@link Menu#shortcutText}): {@code shortcut(Key.CONTROL |
     * Key.SHIFT, "C")} shows {@code Ctrl+Shift+C}. It only shows: the app binds the key where it
     * binds its other keys, as with {@link Menu#shortcuts}. A button with text then shows that
     * tooltip whether its text is cut short or not.
     *
     * @param modifiers a combination of {@link Key#SHIFT}, {@link Key#CONTROL}, {@link Key#ALT}
     *     and {@link Key#META}
     * @param key the key's name, as {@link Key} lists them: {@code C}, {@code F5}, {@code Delete}
     */
    public Options shortcut(int modifiers, String key) {
      this.shortcut = Menu.Item.combination(modifiers, key);
      return this;
    }

    /** As {@link #shortcut(int, String)}; null for none. */
    Options shortcut(Key key) {
      this.shortcut = key;
      return this;
    }

    /**
     * Which side of a {@link #menu} or {@link #split} button its menu opens on, and how it lines up
     * along that side ({@link El#side}); where it does not fit there, it falls back to the other
     * side. Overrides {@link Menu.State#opens(Side)}; when unset, the menu opens on the state's
     * side (below by default) at {@link Style.Align#START}.
     */
    public Options opens(Side side, Style.Align align) {
      this.openSide = Objects.requireNonNull(side, "side");
      this.openAlign = Objects.requireNonNull(align, "align");
      return this;
    }

    /**
     * Requires a second press to run the button's action, showing {@link Texts#confirm()} in {@link
     * Tone#DANGER} while armed; null for no confirmation. The first press arms the button and does
     * not run its handler; a second press within {@link Theme.Motion#confirm} seconds disarms it
     * and runs the handler. Pressing Escape or Tab, pressing elsewhere outside the button, letting
     * the timeout expire, or the button coming back after it left the view disarms it; the Escape
     * that disarms it does not also dismiss a {@link Dialog}, {@link Drawer} or {@link Popover}
     * around it. A text button is as wide as the wider of its text and
     * the confirmation text, so that arming moves nothing; an {@link #icon} button keeps its size
     * and shows the confirmation text in a tooltip's panel. The tree-dump label changes to {@link
     * Texts#confirmLabel(String)} while armed. In a {@link Toolbar}'s overflow menu, the first pick
     * arms the entry in place with the confirmation text (keeping the menu open and the entry
     * highlighted) and a second pick within the timeout runs the handler; Escape, closing the menu,
     * moving the highlight to another item, or the timeout disarms it.
     */
    public Options confirm(Confirm confirm) {
      return confirm(confirm, null);
    }

    /**
     * As {@link #confirm(Confirm)}, showing {@code text} (such as {@code "Delete?"}) while armed;
     * null or empty falls back to {@link Texts#confirm()}.
     */
    public Options confirm(Confirm confirm, String text) {
      this.confirm = confirm;
      this.confirmText = text;
      return this;
    }

    /** Which side of the button its tooltip opens on; null for the default. */
    Options tipSide(Side side) {
      this.tipSide = side;
      return this;
    }

    /** Secondary text shown below the label in the tooltip; null for none. */
    Options tipDescription(String description) {
      this.tipDescription = description;
      return this;
    }

    /** A copy, for a toolbar that gives it its item's icon. */
    Options copy() {
      Options copy = new Options();
      copy.icon = icon;
      copy.iconOnly = iconOnly;
      copy.mark = mark;
      copy.subtitle = subtitle;
      copy.subtitleLayout = subtitleLayout;
      copy.state = state;
      copy.busyText = busyText;
      copy.progress = progress;
      copy.tone = tone;
      copy.size = size;
      copy.shortcut = shortcut;
      copy.openSide = openSide;
      copy.openAlign = openAlign;
      copy.tipSide = tipSide;
      copy.tipDescription = tipDescription;
      copy.confirm = confirm;
      copy.confirmText = confirmText;
      return copy;
    }

    boolean canCompact() {
      return mark == null && !hasSubtitle();
    }

    /** Whether the options carry a non-empty subtitle. */
    boolean hasSubtitle() {
      return subtitle != null && !subtitle.isEmpty();
    }

    /** Whether the options stack a subtitle below the title. */
    boolean isStacked() {
      return hasSubtitle() && subtitleLayout == Subtitle.STACKED;
    }

    /** Whether the options turn a button off. */
    boolean off() {
      return state == State.DISABLED;
    }

    /** The tooltip's options: the shortcut on keycaps, side and description, if any. */
    private Tooltip.Options tip() {
      Tooltip.Options tip = Tooltip.options().shortcut(shortcut);
      if (tipSide != null) {
        tip.side(tipSide, Style.Align.CENTER);
      }
      if (tipDescription != null) {
        tip.description(tipDescription);
      }
      return tip;
    }
  }

  public static Options options() {
    return new Options();
  }

  /**
   * @param text what the button says, also its label
   * @param onPress runs when the button is pressed; null disables the button
   */
  public static El button(Variant variant, String text, Runnable onPress) {
    return button(variant, text, onPress, options());
  }

  /**
   * A button with an icon before its text.
   *
   * @param icon before the text; null for none
   * @param text what the button says, also its label
   * @param onPress runs when the button is pressed; null disables the button
   */
  public static El button(Variant variant, Icon icon, String text, Runnable onPress) {
    return button(variant, text, onPress, options().icon(icon));
  }

  /**
   * A button with its options.
   *
   * @param text what the button says, also its label (joined with its subtitle, if any)
   * @param onPress runs when the button is pressed; null disables the button unless it is busy
   * @param options its icon or mark, subtitle, state, busy text, progress, tone, size, shortcut and
   *     confirmation
   */
  public static El button(Variant variant, String text, Runnable onPress, Options options) {
    if (options.iconOnly) {
      return icon(variant, options.icon, text, onPress, options.copy().icon(null));
    }
    Theme theme = Theme.CURRENT.get();
    State state = state(options, onPress);
    boolean stacked = options.isStacked();
    String fullLabel = fullLabel(text, options);
    boolean armed = armed(options, state, fullLabel);
    Tone tone = armed ? Tone.DANGER : options.tone;
    Look look = look(theme, variant, tone, state != State.DISABLED);
    String confirmText = armed ? confirmText(options) : null;
    String accessibleLabel = armed ? Texts.CURRENT.get().confirmLabel(fullLabel) : fullLabel;
    float vPad = stacked
        ? Math.max(theme.size().stroke(), verticalPadding(theme, options.size))
        : theme.size().stroke();
    El button = frame(theme, look, options.size, accessibleLabel, state == State.DISABLED, stacked)
        .padding(vPad, padding(theme, options.size))
        .gap(theme.space().s());
    boolean busy = state == State.BUSY;
    boolean showBusyText = busy && options.busyText != null;
    String shown = showBusyText ? options.busyText : armed ? confirmText : fullLabel;
    El label = showBusyText
        ? label(theme, look, options.busyText)
        : armed
            ? label(theme, look, confirmText)
            : content(theme, variant, state, look, text, options);
    if ((showBusyText || armed) && stacked) {
      // Unseen and without width, the stacked lines keep the button's height while it is busy or
      // armed.
      label = row()
          .center()
          .minSize(0, 0)
          .children(label, plainContent(theme, text, options).w(0).opacity(0));
    }
    if (options.confirm != null) {
      // The other state's text lies unseen and without height, so that arming and disarming move
      // nothing beside the button, as a press outside it would hit a moved neighbor.
      El other = armed ? plainContent(theme, text, options) : text(theme, confirmText(options));
      label = col()
          .minSize(0, 0)
          .children(row().center().minSize(0, 0).child(label), other.h(0).opacity(0));
    }
    boolean hasLeading = options.mark != null || options.icon != null;
    // The spinner stands in the icon's or mark's place.
    El lead = busy
        ? spinner(theme, variant, look, options.progress)
        : options.mark != null
            ? options.mark.shrink(0)
            : options.icon == null ? null : icon(theme, variant, tone, state, look, options.icon);
    if (options.busyText != null) {
      El now = row().gap(theme.space().s()).center().minSize(0, 0);
      if (lead != null) {
        now.child(lead);
      }
      // The other state's content lies unseen under this one and without height, so that the
      // button is as wide as the wider of both, at whatever scale the window draws it.
      El other = row().gap(theme.space().s()).h(0).opacity(0).minSize(0, 0);
      if (!busy) {
        other.child(el().w(theme.size().icon()).shrink(0)); // the spinner's room
      } else if (options.mark != null) {
        other.child(options.mark.shrink(0));
      } else if (options.icon != null) {
        other.child(icon(theme, variant, options.tone, state, look, options.icon));
      }
      // Without an ellipsis: cut short by a narrow view, it would show the tooltip of a cut text.
      other.child(busy ? plainContent(theme, text, options) : text(theme, options.busyText));
      button.child(col().minSize(0, 0).child(now.child(label)).child(other));
    } else if (busy && !hasLeading) {
      // Over the middle of the text, which keeps its place unseen: the width stays. Out of the
      // flow and without a place of its own, it lies where the button centers its content,
      // whatever size the view gives the button.
      lead.style().position = Style.Position.ABSOLUTE;
      button.child(label.opacity(0)).child(lead);
    } else {
      if (lead != null) {
        button.child(lead);
      }
      button.child(label);
    }
    Runnable press = press(options, state, fullLabel, armed, onPress);
    El tipped = busy ? busy(theme, look, button) : enable(theme, look, button, press);
    if (armed) {
      arm(theme, tipped, options.confirm, fullLabel, el());
    }
    // Where the view makes the button narrower than its text, the text ends in an ellipsis and
    // shows whole in a tooltip, which a shortcut always shows.
    return options.shortcut == null
        ? Tooltip.whenShortened(tipped, shown)
        : Tooltip.tooltip(tipped, accessibleLabel, options.tip());
  }

  /**
   * A square button with an icon alone, such as a toolbar's or a card's header's. The label names
   * it in a tree dump and in a tooltip that shows after the theme's delay under the pointer or the
   * keyboard's focus.
   *
   * @param label what the button does, such as "Add connection"
   * @param onPress runs when the button is pressed; null disables the button
   */
  public static El icon(Variant variant, Icon icon, String label, Runnable onPress) {
    return icon(variant, icon, label, onPress, options());
  }

  /**
   * A square button with an icon alone and its options: busy, a spinner, or a ring with a
   * progress, stands in place of the icon; on a secondary or ghost button a tone other than {@link
   * Tone#NEUTRAL} colors the icon, else it is muted unless the button is primary; a shortcut
   * follows the label in its tooltip; with {@link Options#confirm}, an armed one turns to {@link
   * Tone#DANGER} and shows the confirmation text in a tooltip's panel, keeping its size.
   *
   * @param label what the button does, such as "Add connection"
   * @param onPress runs when the button is pressed; null disables the button unless it is busy
   * @param options its state, progress, tone, size, shortcut and confirmation; no icon, which is
   *     {@code icon}, no mark and no subtitle; a busy text does not show
   */
  public static El icon(
      Variant variant, Icon icon, String label, Runnable onPress, Options options) {
    Theme theme = Theme.CURRENT.get();
    if (options.icon != null) {
      throw new IllegalArgumentException(
          "an icon button's icon is its parameter, not an option: " + options.icon);
    }
    if (options.mark != null) {
      throw new IllegalArgumentException("an icon button shows an icon alone and takes no mark");
    }
    if (options.hasSubtitle()) {
      throw new IllegalArgumentException(
          "an icon button shows no text and takes no subtitle: " + options.subtitle);
    }
    State state = state(options, onPress);
    boolean armed = armed(options, state, label);
    Tone tone = armed ? Tone.DANGER : options.tone;
    Look look = look(theme, variant, tone, state != State.DISABLED);
    String accessibleLabel = armed ? Texts.CURRENT.get().confirmLabel(label) : label;
    El button = frame(theme, look, options.size, accessibleLabel, state == State.DISABLED)
        .w(height(theme, options.size));
    if (state == State.BUSY) {
      return Tooltip.tooltip(
          busy(theme, look, button.child(spinner(theme, variant, look, options.progress))),
          label,
          options.tip());
    }
    button.child(icon(theme, variant, tone, state, look, icon));
    El enabled = enable(theme, look, button, press(options, state, label, armed, onPress));
    if (armed) {
      // As a copy button's confirmation: the panel stands in for the tooltip and keeps the time.
      return arm(
          theme, enabled, options.confirm, label, Tooltip.panel(theme, confirmText(options)));
    }
    return Tooltip.tooltip(enabled, accessibleLabel, options.tip());
  }

  /** The full label of a button: its text joined with its subtitle, if any. */
  private static String fullLabel(String text, Options options) {
    return options.hasSubtitle()
        ? (text.isEmpty() ? options.subtitle : text + " " + options.subtitle)
        : text;
  }

  /** Whether a confirming button is armed now; clears it if it is no longer ready. */
  private static boolean armed(Options options, State state, String id) {
    if (options.confirm == null) {
      return false;
    }
    if (state != State.READY) {
      options.confirm.disarm(id);
      return false;
    }
    return options.confirm.armed(id);
  }

  private static String confirmText(Options options) {
    return options.confirmText != null && !options.confirmText.isEmpty()
        ? options.confirmText
        : Texts.CURRENT.get().confirm();
  }

  /** The press handler of a button: arms a confirming one on the first press, runs on the second. */
  private static Runnable press(
      Options options, State state, String id, boolean armed, Runnable onPress) {
    if (state != State.READY) {
      return null;
    }
    if (options.confirm == null) {
      return onPress;
    }
    Confirm confirm = options.confirm;
    return armed
        ? () -> {
          confirm.disarm(id);
          onPress.run();
        }
        : () -> confirm.arm(id);
  }

  /**
   * Disarms an armed button on Escape, Tab, a press outside it, its coming back after it left the
   * view, or the confirm timeout, which runs on {@code shown}, an overlay that appears with the
   * arming.
   */
  private static El arm(Theme theme, El button, Confirm confirm, String id, El shown) {
    return button
        .onAnyKeyDown(k -> {
          if ((k.name().equals("Escape") || k.name().equals("Tab")) && confirm.armed(id)) {
            confirm.disarm(id);
            DISARMED_BY.set(k);
          }
        })
        .onKeyFirst(
            k -> { // focused, it takes the Escape that disarmed it
              if (!k.name().equals("Escape")) {
                return false;
              }
              DISARMED_BY.remove();
              return true;
            })
        .onPressOutside(() -> confirm.disarm(id))
        .onShownFor(0, () -> confirm.shown(id, Confirm.TIMED)) // also in rows of a virtual list
        .overlay(shown
            .key("confirm")
            .keepFocus()
            .onResize((width, height) -> confirm.shown(id, Confirm.SIZED)) // before the next input
            .onShownFor(theme.motion().confirm(), () -> confirm.disarm(id)));
  }

  /**
   * Whether {@code key} disarmed a confirming button, so that a dialog around it stays open: a
   * button keeps the focus where it is, so the key goes on to the dialog.
   */
  static boolean disarmed(Key key) {
    if (key != DISARMED_BY.get()) {
      return false;
    }
    DISARMED_BY.remove(); // an app may send the same key again
    return true;
  }

  /** The state a button shows: busy with or without a handler, else off without one. */
  private static State state(Options options, Runnable onPress) {
    return options.state == State.BUSY
        ? State.BUSY
        : onPress == null ? State.DISABLED : options.state;
  }

  private static float height(Theme theme, Size size) {
    return switch (size) {
      case SMALL -> theme.size().controlSmall();
      case REGULAR -> theme.size().control();
      case LARGE -> theme.size().controlLarge();
    };
  }

  private static float padding(Theme theme, Size size) {
    return switch (size) {
      case SMALL -> theme.space().m();
      case REGULAR -> theme.space().l();
      case LARGE -> theme.space().xl();
    };
  }

  private static float verticalPadding(Theme theme, Size size) {
    return switch (size) {
      case SMALL -> theme.space().xs();
      case REGULAR -> theme.space().s();
      case LARGE -> theme.space().m();
    };
  }

  private static float radius(Theme theme, Size size) {
    return size == Size.SMALL ? theme.radius().small() : theme.radius().medium();
  }

  private static El content(
      Theme theme, Variant variant, State state, Look look, String text, Options options) {
    El title = label(theme, look, text);
    if (!options.hasSubtitle()) {
      return title;
    }
    int color = subtitleColor(theme, variant, state, look);
    if (options.subtitleLayout == Subtitle.STACKED) {
      El sub = text(theme.type().small(), options.subtitle).color(color).ellipsis();
      return col().gap(theme.space().xs()).minSize(0, 0).children(title, sub);
    }
    El sub =
        text(theme.type().body(), options.subtitle).color(color).ellipsis().shrink(SUBTITLE_SHRINK);
    return row()
        .gap(theme.space().s())
        .align(Style.Align.CENTER)
        .minSize(0, 0)
        .children(title, sub);
  }

  private static El plainContent(Theme theme, String text, Options options) {
    El title = text(theme, text);
    if (!options.hasSubtitle()) {
      return title;
    }
    if (options.subtitleLayout == Subtitle.STACKED) {
      return col()
          .gap(theme.space().xs())
          .minSize(0, 0)
          .children(title, text(theme.type().small(), options.subtitle));
    }
    return row()
        .gap(theme.space().s())
        .minSize(0, 0)
        .children(title, text(theme.type().body(), options.subtitle));
  }

  /**
   * Muted on secondary and ghost buttons; on primary and disabled buttons the look's text color,
   * where muted text would lose contrast on the accent fill or look enabled when off.
   */
  private static int subtitleColor(Theme theme, Variant variant, State state, Look look) {
    return variant == Variant.PRIMARY || state == State.DISABLED
        ? look.text()
        : theme.text().muted();
  }

  private static El label(Theme theme, Look look, String text) {
    return text(theme, text).color(look.text()).ellipsis();
  }

  private static El text(Theme theme, String text) {
    return text(theme.type().strong(), text);
  }

  private static El text(Theme.TextStyle style, String text) {
    return El.text(text).font(style.font().get()).fontSize(style.size()).minSize(0, 0);
  }

  /**
   * An icon in the text's color on a primary button, on one that destroys and on one that is off,
   * in the tone's color with a tone of a status or the accent, else muted beside the text, which it
   * leaves the weight.
   */
  private static El icon(
      Theme theme, Variant variant, Tone tone, State state, Look look, Icon icon) {
    int color;
    if (variant == Variant.PRIMARY || state == State.DISABLED) {
      color = look.text();
    } else {
      color = switch (tone) {
        case NEUTRAL -> theme.text().muted();
        case DANGER -> look.text();
        case SUCCESS -> theme.status().success();
        case WARNING -> theme.status().warning();
        case ACCENT -> theme.accent().edge();
      };
    }
    Icon.Variant shown = state == State.DISABLED ? Icon.Variant.DISABLED : Icon.Variant.NORMAL;
    return Icon.Picture.color(Icon.icon(icon, shown), color);
  }

  /** The spinner of a busy button, or its ring with a progress, in its text's color. */
  private static El spinner(Theme theme, Variant variant, Look look, double progress) {
    int track = variant == Variant.PRIMARY
        ? theme.border().trackOnAccent()
        : theme.border().track();
    // The ring is keyed, so that an icon or a spinner in its place later is another element:
    // else its part done, which springs, would fade out over that.
    return Double.isNaN(progress)
        ? Progress.spinner(theme, theme.size().icon(), look.text(), track)
        : Progress.ring(theme, theme.size().icon(), progress, look.text(), track)
            .key("progress");
  }

  /** Makes a button busy: focusable, but Enter, Space and the pointer press nothing. */
  private static El busy(Theme theme, Look look, El button) {
    return ring(theme, look, button.busy(true))
        // Enter and Space do nothing, and go no further: to a dialog's default button, say.
        .onKey(k -> k.modifiers() == 0 && (k.name().equals("Enter") || k.name().equals("Space")));
  }

  /**
   * A quiet square button with the close icon ({@link Symbol#DISMISS}), keyed {@code "close"} and
   * labeled with {@link Texts#close}, as used by {@link Callout}, {@link Drawer} and {@link
   * Toasts}.
   *
   * @param onClose runs when the button is pressed; null disables it
   */
  public static El close(Runnable onClose) {
    return close(onClose, Size.REGULAR);
  }

  /** As {@link #close(Runnable)}, at the given button size. */
  static El close(Runnable onClose, Size size) {
    return icon(
            Variant.GHOST,
            Symbol.DISMISS,
            Texts.CURRENT.get().close(),
            onClose,
            options().size(size))
        .key("close");
  }

  /**
   * Which confirming button is armed for a second press: the app keeps one. One instance can serve
   * several buttons that have distinct labels; buttons with the same label keep instances of their
   * own.
   */
  public static final class Confirm {
    private String armed; // the label of the button that waits for a second press, or null
    // The ways that told an appearance of the armed button since it was armed: a timer, layout.
    static final int TIMED = 1;
    static final int SIZED = 2;
    private int shown;

    /** Whether the button with this label is armed now. */
    boolean armed(String id) {
      return id != null && id.equals(armed);
    }

    void arm(String id) {
      armed = id;
      shown = 0;
    }

    /** Notes an appearance of the armed button: a second one, after it left the view, disarms it. */
    void shown(String id, int way) {
      if (!armed(id)) {
        return;
      }
      if ((shown & way) != 0) {
        armed = null;
      }
      shown |= way;
    }

    void disarm(String id) {
      if (id != null && id.equals(armed)) {
        armed = null;
      }
    }
  }

  /** What a {@link #copy} button copied last, which it confirms for a moment: the app keeps one. */
  public static final class Copied {
    private String what; // the label and text of the button that waits to be confirmed, or null

    /** Whether the button with this label and text confirms a copy now. */
    boolean shows(String label, String text) {
      return (label + '\n' + text).equals(what);
    }
  }

  /**
   * A quiet square button with the copy icon, the label in a dump and in a tooltip, that writes
   * {@code text} to the clipboard. With {@code copied}, the button then shows a check mark in the
   * success color and a tooltip that says Copied, for {@code motion().confirm()} seconds of the
   * app's clock; null for no confirmation.
   */
  public static El copy(Clipboard clipboard, String text, String label, Copied copied) {
    return copy(clipboard, text, label, copied, Size.REGULAR);
  }

  /** As {@link #copy(Clipboard, String, String, Copied)}, at the given button size. */
  static El copy(Clipboard clipboard, String text, String label, Copied copied, Size size) {
    Theme theme = Theme.CURRENT.get();
    boolean done = copied != null && copied.shows(label, text);
    String what = label + '\n' + text;
    Look look = look(theme, Variant.GHOST, Tone.NEUTRAL, true);
    Runnable press = () -> {
      clipboard.write(text);
      if (copied != null) {
        copied.what = what;
      }
    };
    El button = enable(
        theme,
        look,
        frame(theme, look, size, label, false)
            .w(height(theme, size))
            .child(Icon.icon(
                done ? Symbol.CHECKMARK : Symbol.COPY,
                done ? Icon.Variant.SUCCESS : Icon.Variant.MUTED)),
        press);
    if (!done) {
      return Tooltip.tooltip(button, label);
    }
    // The confirmation is an overlay, whose time on the app's clock ends it.
    return button.overlay(Tooltip.panel(theme, Texts.CURRENT.get().copied())
        .key("copied")
        .keepFocus()
        .onShownFor(theme.motion().confirm(), () -> {
          if (what.equals(copied.what)) {
            copied.what = null;
          }
        }));
  }

  /**
   * An overlay that shows nothing and ends a copy's confirmation after its time, for copy buttons
   * in the rows of a list, whose overlays keep their time only while their row exists; null while
   * nothing is confirmed.
   */
  static El ending(Theme theme, Copied copied) {
    String what = copied.what;
    return what == null
        ? null
        : el().key("copied-" + what.hashCode())
            .keepFocus()
            .onShownFor(theme.motion().confirm(), () -> {
              if (what.equals(copied.what)) {
                copied.what = null;
              }
            });
  }

  /**
   * A toggle button with an icon alone, as in a toolbar: pressed in while {@code on}, with the
   * selection's tint and the icon in the accent's edge, else a ghost button. In a tree dump it is
   * {@code role=button} with {@code checked} or {@code checked=false}, as WAI-ARIA's {@code
   * aria-pressed}, and its label, which a tooltip shows too.
   *
   * @param label what it turns on, such as "Wrap lines"
   * @param onToggle told the new state; null disables the button
   */
  public static El toggleIcon(Icon icon, String label, boolean on, Consumer<Boolean> onToggle) {
    return toggleIcon(icon, label, on, onToggle, options());
  }

  /** As {@link #toggleIcon(Icon, String, boolean, Consumer)}, with button options. */
  static El toggleIcon(
      Icon icon, String label, boolean on, Consumer<Boolean> onToggle, Options options) {
    Theme theme = Theme.CURRENT.get();
    El button = icon(
            Variant.GHOST,
            icon,
            label,
            onToggle == null ? null : () -> onToggle.accept(!on),
            options)
        .checked(on);
    if (!on) {
      return button;
    }
    // A busy toggle keeps the selection tint without adding press feedback to its indicator.
    return options.state == State.BUSY
        ? button.fill(theme.grid().selected())
        : pressedIn(theme, button, onToggle != null && !options.off());
  }

  /**
   * A toggle button with an icon, if any, and text, which looks as {@link #toggleIcon} does.
   *
   * @param icon before the text; null for none
   * @param onToggle told the new state; null disables the button
   */
  public static El toggle(Icon icon, String text, boolean on, Consumer<Boolean> onToggle) {
    Theme theme = Theme.CURRENT.get();
    El button = button(
            Variant.GHOST, icon, text, onToggle == null ? null : () -> onToggle.accept(!on))
        .checked(on);
    return on ? pressedIn(theme, button, onToggle != null) : button;
  }

  /** A toggle button that is on: the tint of a selection, its icon in the accent's edge. */
  private static El pressedIn(Theme theme, El button, boolean enabled) {
    int fill = theme.grid().selected();
    button.fill(fill);
    for (El child : button.children()) {
      if (child.label() != null) { // the icon, which has its name; a picture keeps its colors
        Icon.Picture.color(child, enabled ? theme.accent().edge() : theme.text().disabled());
      }
    }
    return enabled
        ? button
            .whenHovered(e -> e.fill(over(fill, theme.surface().hover())))
            .whenPressed(e -> pressed(theme, e.fill(over(fill, theme.surface().pressed()))))
        : button;
  }

  /**
   * A split button: the main action, and beside it a chevron that opens a menu of related ones,
   * as Run with Run selection and Explain. Each half is a button of its own, {@code role=button}
   * with the text and with {@code "More " + text} as their labels, and Tab reaches both; the menu
   * opens below the whole. Enter, Space, Arrow Down and Arrow Up on the chevron open it with the
   * first enabled item highlighted, Arrow Up with the last, as WAI-ARIA's menu button has it.
   *
   * @param icon before the text; null for none
   * @param onPress runs the main action; null disables it, and with no enabled item the chevron
   * @param state whether the menu is open, which the chevron toggles
   * @param items the menu's items
   */
  public static El split(
      Variant variant,
      Icon icon,
      String text,
      Runnable onPress,
      Menu.State state,
      List<Menu.Item> items) {
    return split(variant, text, onPress, state, items, options().icon(icon));
  }

  /**
   * A split button with its options. Busy, the main half is busy as a {@link #button} is, and the
   * chevron still opens the menu, whose items the app enables as it sees fit (a Cancel, say). Off
   * ({@link State#DISABLED}), both halves are off and there is no menu: one that was open closes.
   * The tone and the size apply to both halves, the shortcut to the main one.
   *
   * @param options the main half's icon or mark, subtitle, state, busy text, progress and shortcut,
   *     the tone and size of both, and where the menu opens
   */
  public static El split(
      Variant variant,
      String text,
      Runnable onPress,
      Menu.State state,
      List<Menu.Item> items,
      Options options) {
    Theme theme = Theme.CURRENT.get();
    boolean off = options.state == State.DISABLED;
    boolean any = !off && items.stream().anyMatch(Menu.Item::isEnabled);
    boolean stacked = options.isStacked();
    float radius = radius(theme, options.size);
    El main = button(variant, text, onPress, options).key("main").radius(radius, 0, 0, radius);
    // A view that makes the split narrower cuts the main half's text, not the chevron off.
    main.shrink(1).style().minWidth = Len.ZERO;
    Look look = look(theme, variant, options.tone, any);
    Runnable toggle = any ? state::toggle : null;
    El more = frame(theme, look, options.size, Texts.CURRENT.get().moreOf(text), !any, stacked)
        .key("arrow")
        .w(height(theme, options.size) - theme.space().xs())
        .radius(0, radius, radius, 0)
        .child(Icon.icon(Select.OPENS).color(look.text()));
    if (variant == Variant.SECONDARY) { // the main half's right edge lies between the two
      more.style().borderLeft = Len.ZERO;
    }
    more = enable(theme, look, more, toggle);
    if (any) {
      more.expanded(state.isOpen());
      if (state.isOpen()) {
        held(theme, more, look);
      }
      more.onKey(Menu.opener(state, more.onKey(), toggle));
      more.dismissGroup(state); // the whole split, its anchor, has no press of its own
    }
    El whole = row().key("split").shrink(0).child(main);
    if (variant == Variant.PRIMARY) {
      whole.child(el().w(theme.size().stroke())
          .hFull()
          .fill(look(theme, variant, options.tone, true).pressed()));
    }
    whole.child(more);
    if (off) { // off, it has no menu, or one left open would still choose
      state.close();
      return whole;
    }
    return options.openSide != null
        ? Menu.dropdown(whole, state, items, options.openSide, options.openAlign)
        : Menu.dropdown(whole, state, items);
  }

  /**
   * A button that opens a menu below it, with a chevron after its text, as Export with CSV and
   * JSON: unlike a {@link #split} button it has no action of its own. Enter, Space, Arrow Down and
   * Arrow Up open the menu with the first enabled item highlighted, Arrow Up with the last; while
   * it is open the button stays pressed in. In a tree dump it is {@code role=button} with {@code
   * expanded} or {@code expanded=false}.
   *
   * @param state whether the menu is open, which the button toggles
   * @param items the menu's items; with none enabled the button is off
   */
  public static El menu(Variant variant, String text, Menu.State state, List<Menu.Item> items) {
    return menu(variant, text, state, items, options());
  }

  /**
   * A menu button with its options. Busy or off, it opens nothing, and a menu that was open
   * closes.
   *
   * @param options its icon or mark, subtitle, state, busy text, progress, tone, size, shortcut and
   *     where the menu opens
   */
  public static El menu(
      Variant variant, String text, Menu.State state, List<Menu.Item> items, Options options) {
    Theme theme = Theme.CURRENT.get();
    Runnable toggle = items.stream().anyMatch(Menu.Item::isEnabled) ? state::toggle : null;
    State shown = state(options, toggle);
    Look look = look(theme, variant, options.tone, shown != State.DISABLED);
    // The chevron takes the text's color with the danger tone; a status's or the accent's tone is
    // for the button's own icon.
    Tone chevron = options.tone == Tone.DANGER ? Tone.DANGER : Tone.NEUTRAL;
    El button = button(variant, text, toggle, options)
        .child(options.iconOnly ? null : icon(theme, variant, chevron, shown, look, Select.OPENS));
    if (shown != State.READY) {
      state.close();
      return button;
    }
    button.expanded(state.isOpen());
    if (state.isOpen()) {
      held(theme, button, look);
    }
    return options.openSide != null
        ? Menu.dropdown(button, state, items, options.openSide, options.openAlign)
        : Menu.dropdown(button, state, items);
  }

  /**
   * A square secondary button of the regular size that shows {@code content}, such as a swatch,
   * without a label or a tooltip, so that a {@link Form#field} names it.
   *
   * @param onPress runs when the button is pressed; null disables the button
   */
  static El showing(El content, Runnable onPress) {
    Theme theme = Theme.CURRENT.get();
    Look look = look(theme, Variant.SECONDARY, Tone.NEUTRAL, onPress != null);
    El button = frame(theme, look, Size.REGULAR, null, onPress == null)
        .w(height(theme, Size.REGULAR))
        .child(content);
    return enable(theme, look, button, onPress);
  }

  /**
   * The menu entry of a button that a toolbar has no room for: its state, tone and shortcut as a
   * menu shows them.
   */
  static Menu.Item entry(String label, Icon icon, Runnable onPress, Options options) {
    return entry(label, icon, onPress, options, false, null);
  }

  /**
   * The menu entry of a button that a toolbar has no room for: its state, tone, confirmation and
   * shortcut as a menu shows them. While {@code highlighted} is false, a confirming entry disarms
   * so closing the menu or moving the highlight cancels it; while armed it shows its confirmation
   * text and passes a timeout overlay to {@code onArmed}.
   */
  static Menu.Item entry(
      String label,
      Icon icon,
      Runnable onPress,
      Options options,
      boolean highlighted,
      Consumer<El> onArmed) {
    State state = state(options, onPress);
    String id = fullLabel(label, options);
    boolean armed = highlighted && armed(options, state, id);
    if (!highlighted && options.confirm != null) {
      options.confirm.disarm(id);
    }
    Runnable choose = press(options, state, id, armed, onPress);
    if (choose != null && options.confirm != null && !armed) {
      Runnable arm = choose;
      choose = (Menu.KeepOpen) arm::run;
    }
    Menu.Item entry = Menu.item(armed ? confirmText(options) : label, choose);
    if (icon != null) {
      entry = entry.icon(icon);
    }
    if (options.tone == Tone.DANGER || options.confirm != null) {
      entry = entry.danger();
    }
    if (armed && onArmed != null) {
      Confirm confirm = options.confirm;
      onArmed.accept(el().key("confirm-" + id)
          .onResize((width, height) -> confirm.shown(id, Confirm.SIZED)) // it has no size to change
          .onShownFor(Theme.CURRENT.get().motion().confirm(), () -> confirm.disarm(id)));
    }
    return options.shortcut == null ? entry : entry.shortcut(Menu.shortcutText(options.shortcut));
  }

  /** A button's box: role, label, height, corners, fill, edge and shadow. */
  private static El frame(Theme theme, Look look, Size size, String label, boolean off) {
    return frame(theme, look, size, label, off, false);
  }

  /** A button's box; a stacked button grows to fit both lines with the size's height as minimum. */
  private static El frame(
      Theme theme, Look look, Size size, String label, boolean off, boolean stacked) {
    El box = row()
        .role("button")
        .label(label)
        .disabled(off)
        // A press leaves the focus in the editor or grid the button acts on, also on one that is
        // off, which would else pass the press to an ancestor that takes the focus.
        .keepFocus()
        .shrink(0)
        .center()
        // Room for the content to move down while pressed, in the same box.
        .padding(theme.size().stroke(), 0)
        .radius(radius(theme, size))
        .motion(theme.motion().feedback());
    look.paint(theme, box);
    if (stacked) {
      box.style().minHeight = Len.px(height(theme, size));
    } else {
      box.h(height(theme, size));
    }
    return box;
  }

  /** Focusable by the keyboard, with its ring apart from it. */
  private static El ring(Theme theme, Look look, El button) {
    return button
        .focusable()
        // The surface behind the button shows between it and its ring.
        .focusRing(look.ring())
        .focusRingGap(theme.size().ringGap());
  }

  /** Makes a button pressable, unless {@code onPress} is null. */
  static El enable(Theme theme, Look look, El button, Runnable onPress) {
    if (onPress == null) {
      return button;
    }
    return ring(theme, look, button)
        .cursor(Cursor.POINTER)
        .onPress(onPress)
        .whenHovered(e -> e.fill(look.hover()).shadow(look.lifted()))
        .whenPressed(e -> pressed(theme, e.fill(look.pressed())));
  }

  /**
   * A pressed button's shape: no shadow, its rounded corners tightened to the small radius, and
   * its content one stroke lower in the same box.
   */
  private static El pressed(Theme theme, El button) {
    float[] corners = button.radii();
    float small = theme.radius().small();
    float stroke = theme.size().stroke();
    // Top + bottom stays twice the rest padding, so re-applying pressed (as in held) is idempotent.
    float rest =
        (button.style().paddingTop.pixelsOrZero() + button.style().paddingBottom.pixelsOrZero())
            / 2;
    button.style().paddingTop = Len.px(rest + stroke);
    button.style().paddingBottom = Len.px(Math.max(0, rest - stroke));
    return button
        .background(null)
        .shadow()
        .radius(
            Math.min(corners[0], small),
            Math.min(corners[1], small),
            Math.min(corners[2], small),
            Math.min(corners[3], small));
  }

  /**
   * A button that stays pressed in while its menu is open, also under the pointer, and shows no
   * tooltip over the menu.
   */
  static void held(Theme theme, El button, Look look) {
    Consumer<El> in = e -> pressed(theme, e.fill(look.pressed()));
    in.accept(button);
    button.whenHovered(in).whenHoveredFor(0, null).whenFocusVisibleFor(0, null);
  }

  static Look look(Theme theme, Variant variant, Tone tone, boolean enabled) {
    Theme.Surfaces s = theme.surface();
    List<Shadow> rest = theme.elevation().control();
    List<Shadow> lifted = theme.elevation().controlHover();
    List<Shadow> none = List.of();
    if (!enabled) {
      int text = theme.text().disabled();
      return switch (variant) {
        // A pale tint of its fill, so that it still reads as the main action.
        case PRIMARY -> {
          int fill = tone == Tone.DANGER ? theme.danger().disabled() : theme.disabledAccent();
          int label = tone == Tone.DANGER ? text : theme.text().onDisabledAccent();
          yield new Look(fill, fill, fill, 0, label, 0, none, none);
        }
        case SECONDARY ->
          new Look(s.panel(), s.panel(), s.panel(), theme.border().control(), text, 0, none, none);
        case GHOST -> new Look(0, 0, 0, 0, text, 0, none, none);
      };
    }
    if (tone == Tone.DANGER) {
      Theme.Danger d = theme.danger();
      return switch (variant) {
        case PRIMARY ->
          new Look(
              d.color(),
              d.hover(),
              d.pressed(),
              Theme.primaryFace(d.color()),
              d.onColor(),
              d.ring(),
              rest,
              lifted);
        case SECONDARY ->
          new Look(
              s.raised(),
              over(s.raised(), s.hover()),
              over(s.raised(), s.pressed()),
              d.edge(),
              d.text(),
              d.ring(),
              rest,
              lifted);
        case GHOST -> new Look(0, s.hover(), s.pressed(), 0, d.text(), d.ring(), none, none);
      };
    }
    int ring = theme.accent().edge();
    return switch (variant) {
      case PRIMARY ->
        new Look(
            theme.accent().color(),
            theme.accent().hover(),
            theme.accent().pressed(),
            Theme.primaryFace(theme.accent().color()),
            theme.text().onAccent(),
            ring,
            rest,
            lifted);
      case SECONDARY ->
        new Look(
            s.raised(),
            over(s.raised(), s.hover()),
            over(s.raised(), s.pressed()),
            theme.secondaryFace(),
            theme.text().primary(),
            ring,
            rest,
            lifted);
      // The overlays are translucent, so a ghost button shows whatever it lies on.
      case GHOST ->
        new Look(0, s.hover(), s.pressed(), 0, theme.text().primary(), ring, none, none);
    };
  }
}
