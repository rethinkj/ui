package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Scrollbars;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.render.Scene;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * A modal panel in the middle of the window, over a scrim that darkens everything else: a title,
 * the content and a row of buttons at the bottom right. The app attaches it while its state says
 * it is open, usually to the root, and closes it in its handlers:
 *
 * <pre>{@code
 * El rename = button(PRIMARY, "Rename", state.name.isBlank() ? null : state::rename);
 * root.overlay(state.renaming ? Dialog.dialog("Rename table", field,
 *     List.of(button(SECONDARY, "Cancel", state::cancel), rename), rename, state::cancel)
 *     : null);
 * }</pre>
 *
 * <p>As it opens, the focus goes to the first element of its content that Tab reaches; where
 * there is none, as in a dialog that shows only {@link Properties}, to its default button, else
 * to its first button. Tab and Shift+Tab go around
 * inside it, and nothing outside it takes the pointer, the wheel or the keys. Escape and a press
 * on the scrim call {@code onDismiss}. Enter in a field presses the default button, if the dialog
 * has one and it is enabled; Enter on a focused button presses that button, and a multi-line field
 * that can be edited keeps Enter for its line breaks. When it closes, the focus goes back to where
 * it was, such as the button that opened it. In a tree dump it is an overlay {@code center modal
 * scrim}, {@code role=dialog} with its title as the label; the title, in {@link
 * Theme.Type#dialog}, is {@code role=heading} at {@code level=2}
 * with the title as its label.
 *
 * <p>{@link #options()} add an element before the title (a color mark, an icon), elements at the
 * head's end (a badge, a help or close button) and at the start of the row of buttons (a secondary
 * action, a status). The title ends in an ellipsis where the head has no room for it, with the
 * whole in a tooltip. The head comes last in the tree, drawn at the top: Tab goes through the
 * content, the buttons and then the head, and the dialog opens in its content.
 *
 * <p>The dialog is as wide and high as what it holds, up to the window less {@code space().xl()}
 * on each side, its margin. A view sizes it by sizing its content, as {@code field.w(320)}. Where
 * the content does not fit, it scrolls, with the theme's bars, between the head and the buttons,
 * which stay in view; up and down, and sideways for content wider than the window. A dialog that
 * fits shows no bar. The scroll area, {@code #dialog-content} in a tree dump, has room inside its
 * edges for the focus rings of what lies at them and for its bars, so rings show whole, and Page
 * Up and Page Down scroll it while the focus is on a button below it (see {@link
 * com.rethinkj.ui.App#keyDown(Key)}).
 *
 * <p>Its key is {@code dialog}. Two dialogs open at once, as a question over a dialog, are
 * siblings among the root's overlays and need keys of their own: chain {@code .key("discard")}
 * onto the second, which then lies over the first with its own scrim. While it is covered, the
 * {@link El#onKey} handlers of the first get no keys: Escape goes to the focused element of the
 * second, as a combo box that closes its list, and else calls the second's {@code onDismiss};
 * Enter acts in the second, never on the default button of the first. When the second closes, the
 * focus goes back to the element that had it before the second opened, found by its place among
 * its siblings: one before which the build that closes the second adds or removes siblings needs
 * a {@link El#key}.
 */
public final class Dialog {

  private Dialog() {}

  /**
   * A dialog without a default button: Enter in a field does nothing.
   *
   * @param title shown at the top, also the label
   * @param content what the dialog asks or shows
   * @param buttons the actions, in the order shown, the main one usually last
   * @param onDismiss runs on Escape and on a press outside the dialog
   */
  public static El dialog(String title, El content, List<El> buttons, Runnable onDismiss) {
    return dialog(title, content, buttons, onDismiss, options());
  }

  /**
   * A dialog whose default button Enter presses while the focus is in a field of the dialog, or
   * anywhere else in it that does not take Enter itself (see {@link #enterPresses}).
   *
   * @param title shown at the top, also the label
   * @param content what the dialog asks or shows
   * @param buttons the actions, in the order shown, the main one usually last; an empty list
   *     leaves their row out, for a dialog whose content has its own
   * @param defaultButton one of {@code buttons}, usually the main one; null for none
   * @param onDismiss runs on Escape and on a press outside the dialog
   * @throws IllegalArgumentException if {@code defaultButton} is not one of {@code buttons}
   */
  public static El dialog(
      String title, El content, List<El> buttons, El defaultButton, Runnable onDismiss) {
    return dialog(title, content, buttons, onDismiss, options().defaultButton(defaultButton));
  }

  /** What a dialog has beyond its title, content and buttons; {@link #options()} is a plain one. */
  public static final class Options {
    private El leading;
    private List<El> trailing = List.of();
    private List<El> start = List.of();
    private El defaultButton;

    private Options() {}

    /**
     * An element before the title, such as a color mark, an icon or an avatar of what the dialog
     * edits, centered on the title's line and {@code space().m()} before it; it keeps its size.
     * Null for none.
     */
    public Options leading(El leading) {
      this.leading = leading;
      return this;
    }

    /**
     * Elements at the end of the head, as a badge ("Read only") or a help or close button, in the
     * order shown; they keep their size and the title gives way before them. In the order of Tab
     * they come after the buttons (see {@link Dialog}), so the dialog still opens in its content.
     */
    public Options trailing(El... trailing) {
      this.trailing = List.of(Section.present(trailing));
      return this;
    }

    /**
     * Elements at the start of the row of buttons, in the order shown, as a secondary action
     * ("Test connection") or a status: they lie at the left and the buttons at the right. With no
     * buttons, the row is there for them alone.
     */
    public Options start(El... start) {
      this.start = List.of(Section.present(start));
      return this;
    }

    /**
     * The button that Enter presses while the focus is in a field of the dialog, or anywhere else
     * in it that does not take Enter itself (see {@link #enterPresses}); one of the dialog's
     * buttons, null for none.
     */
    public Options defaultButton(El defaultButton) {
      this.defaultButton = defaultButton;
      return this;
    }
  }

  public static Options options() {
    return new Options();
  }

  /**
   * A dialog with what {@code options} add: an element before the title, elements at the end of
   * the head and at the start of the row of buttons, and a default button.
   *
   * @param title shown at the top, also the label
   * @param content what the dialog asks or shows
   * @param buttons the actions, in the order shown, the main one usually last; an empty list
   *     leaves their row out unless the options give its start
   * @param onDismiss runs on Escape and on a press outside the dialog
   * @throws IllegalArgumentException if the default button is not one of {@code buttons}
   */
  public static El dialog(
      String title, El content, List<El> buttons, Runnable onDismiss, Options options) {
    Theme theme = Theme.CURRENT.get();
    El defaultButton = options.defaultButton;
    if (defaultButton != null && buttons.stream().noneMatch(b -> b == defaultButton)) {
      throw new IllegalArgumentException(
          "The default button must be one of the dialog's buttons, the same El.");
    }
    Predicate<Key> enter = defaultButton == null ? k -> false : enterPresses(defaultButton);
    if (content == null || !content.hasTabStop()) {
      // Nothing to type in: the dialog opens on its default button, else its first, not on what
      // the options put before the buttons.
      Stream.concat(Stream.ofNullable(defaultButton), buttons.stream())
          .filter(b -> b != null && b.isFocusable() && b.hasFocusable()) // itself, and shown
          .findFirst()
          .ifPresent(El::defaultFocus);
    }
    El head = head(theme, title, options.leading, options.trailing);
    El body = col()
        .gap(theme.space().l())
        .minSize(0, 0)
        .children(
            scrolling(theme, content).key("dialog-content"),
            buttons.isEmpty() && options.start.isEmpty() // no row, so no gap for it
                ? null
                : buttons(theme, options.start, buttons));
    El dialog = col()
        .key("dialog")
        .role("dialog")
        .label(title)
        .centerInWindow()
        .modal()
        .scrim(theme.surface().scrim())
        .onDismiss(onDismiss)
        .onKey(k -> {
          if (k.name().equals("Escape") && k.modifiers() == 0) {
            if (!Button.disarmed(k)) {
              onDismiss.run();
            }
            return true;
          }
          return enter.test(k);
        })
        .justify(Style.Content.END) // at the top, in reverse
        .margin(theme.space().xl()) // keeps a dialog as large as the window off its edges
        .padding(theme.space().xl())
        .gap(theme.space().l())
        .radius(theme.radius().large())
        .fill(theme.surface().raised())
        .border(theme.size().stroke(), theme.border().control())
        .shadow(theme.elevation().dialog())
        .motion(theme.motion().fade())
        .slide(0, theme.space().l())
        .children(body, head);
    // The head comes last in the tree, so that the focus opens in the content and Tab reaches a
    // close button in the head after the buttons; drawn at the top all the same.
    dialog.style().direction = Style.Direction.COLUMN_REVERSE;
    return dialog;
  }

  /** The head of a dialog or a drawer: an optional leading element, the title and trailing ones. */
  static El head(Theme theme, String title, El leading, List<El> trailing) {
    El head = row().gap(theme.space().m()).align(Style.Align.CENTER).shrink(0);
    if (leading != null) {
      head.child(leading.shrink(0));
    }
    head.child(Tooltip.whenShortened(
        El.text(title)
            .font(theme.type().dialog().font().get())
            .fontSize(theme.type().dialog().size())
            .color(theme.text().primary())
            .role("heading")
            .level(2)
            .label(title)
            .ellipsis()
            .minSize(0, 0),
        title));
    if (!trailing.isEmpty()) {
      head.child(El.el().grow(1));
    }
    for (El e : trailing) {
      head.child(e.shrink(0));
    }
    return head;
  }

  /**
   * A confirmation dialog: {@code title}, {@code message}, a Cancel button and the confirming
   * button {@code action} as the default button. The focus opens on {@code action}; Enter runs
   * {@code onConfirm}, and Escape and a press on the scrim run {@code onCancel}.
   *
   * <p>The buttons have the keys {@code cancel} and {@code ok}.
   *
   * @param title shown at the top, also the label
   * @param message what the dialog asks
   * @param action the confirming button's text
   * @param onConfirm runs when {@code action} is pressed; null disables it
   * @param onCancel runs on Cancel, Escape and a press on the scrim
   */
  public static El confirm(
      String title, String message, String action, Runnable onConfirm, Runnable onCancel) {
    El ok = Button.button(Button.Variant.PRIMARY, action, onConfirm).key("ok");
    return dialog(
        title, Label.label(message).wrapText(), List.of(cancel(onCancel), ok), ok, onCancel);
  }

  /**
   * A confirmation dialog for a destructive action: as {@link #confirm}, with {@code action} in
   * {@link Button.Tone#DANGER} and no default button, so Enter does not run {@code onConfirm} by
   * accident. The focus opens on Cancel, where Enter cancels; Escape and a press on the scrim run
   * {@code onCancel}.
   *
   * <p>The buttons have the keys {@code cancel} and {@code ok}.
   *
   * @param title shown at the top, also the label
   * @param message what the dialog warns about
   * @param action the destructive button's text
   * @param onConfirm runs when {@code action} is pressed; null disables it
   * @param onCancel runs on Cancel, Escape and a press on the scrim
   */
  public static El danger(
      String title, String message, String action, Runnable onConfirm, Runnable onCancel) {
    El ok = Button.button(
            Button.Variant.PRIMARY, action, onConfirm, Button.options().tone(Button.Tone.DANGER))
        .key("ok");
    return dialog(title, Label.label(message).wrapText(), List.of(cancel(onCancel), ok), onCancel);
  }

  /**
   * A dialog that asks for one line of text: {@code title}, a text field bound to {@code value}
   * ({@link TextField#textField(Prop)}) with {@code label} above it and as its accessible label, a
   * Cancel button and {@code action} as the default button. The focus opens in the field; Enter
   * runs {@code onSubmit} while it is not null, and Escape and a press on the scrim run {@code
   * onCancel}. Pass a null {@code onSubmit} to disable {@code action} while the value is not
   * ready, as {@code state.name.isBlank() ? null : state::rename}.
   *
   * <p>The field has the key {@code value}, and the buttons have the keys {@code cancel} and
   * {@code ok}.
   *
   * @param title shown at the top, also the label
   * @param label shown above the field, also the field's label
   * @param value bound to the field; a prop from an {@link Editing} shows its error below it
   * @param action the submitting button's text
   * @param onSubmit runs when {@code action} is pressed or on Enter in the field; null disables it
   * @param onCancel runs on Cancel, Escape and a press on the scrim
   */
  public static El prompt(
      String title,
      String label,
      Prop<String> value,
      String action,
      Runnable onSubmit,
      Runnable onCancel) {
    El field = Form.form(
        Form.Labels.ABOVE, Form.field(label, TextField.textField(value).key("value")));
    El ok = Button.button(Button.Variant.PRIMARY, action, onSubmit).key("ok");
    return dialog(title, field, List.of(cancel(onCancel), ok), ok, onCancel);
  }

  private static El cancel(Runnable onCancel) {
    return Button.button(Button.Variant.SECONDARY, Texts.CURRENT.get().cancel(), onCancel)
        .key("cancel");
  }

  /**
   * {@code content} in a scroll area that gives way where its panel is limited to the window, as
   * a dialog's or a popover's: no bar and no change of look while it fits. It has room for the
   * focus rings of what lies at its edges, which its clip would otherwise cut, and for its bars:
   * as much padding inside as margin outside, so the content keeps its place.
   */
  static El scrolling(Theme theme, El content) {
    float ring = ring(theme);
    Scrollbars bars = theme.scrollbars();
    // Along the right and the bottom, room for a bar's strip too, so that it lies beside the
    // content and its rings, not over them.
    float strip = Math.max(ring, bars.strip());
    return col()
        .scrollBoth()
        .scrollbars(bars)
        .minSize(0, 0)
        .padding(ring, strip, strip, ring)
        .margin(-ring, -strip, -strip, -ring)
        .child(content);
  }

  /** How far a focus ring reaches out of its element at most: a primary button's, with its gap. */
  static float ring(Theme theme) {
    return Scene.RING + theme.size().ringGap();
  }

  private static El buttons(Theme theme, List<El> start, List<El> buttons) {
    El row = row().gap(theme.space().m()).align(Style.Align.CENTER).shrink(0);
    if (start.isEmpty()) {
      return row.justify(Style.Content.END).children(buttons.toArray(El[]::new));
    }
    start.forEach(row::child);
    return row.child(El.el().grow(1)).children(buttons.toArray(El[]::new));
  }

  /**
   * A key handler that presses {@code button} on Enter without modifiers, for the element around a
   * form that has a default button, such as the root of a window that is a dialog itself: {@code
   * root.onKey(Dialog.enterPresses(connect))}. Keys reach it from the focused element up, after
   * the focused element: a focused button, checkbox or select presses itself on Enter, and a
   * multi-line field that can be edited takes Enter for a line break, so only Enter in a
   * single-line or read-only field, or with the focus elsewhere, reaches it. A repeat of a held
   * Enter presses nothing again; a disabled button (without a handler) is not pressed and the
   * handler does not take the key.
   *
   * @param button the button to press, from the same build of the view as the handler
   */
  public static Predicate<Key> enterPresses(El button) {
    Objects.requireNonNull(button, "button");
    return k -> {
      if (!k.name().equals("Enter") || k.modifiers() != 0 || button.onPress() == null) {
        return false;
      }
      if (!k.repeat()) {
        button.onPress().press(1, 0, button.width() / 2.0, button.height() / 2.0);
      }
      return true;
    };
  }
}
