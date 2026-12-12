package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Button.button;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;

/**
 * A short message at the bottom of the window, in the middle, with an optional action such as
 * Undo, that closes itself after {@link Theme.Motion#toast} seconds of the app's clock. The app
 * attaches it while its state holds the message, usually to the root, and its close handler
 * clears that:
 *
 * <pre>{@code
 * root.overlay(state.dropped == null ? null
 *     : Toast.toast("Dropped " + state.dropped, "Undo", state::restore,
 *         () -> state.dropped = null));
 * }</pre>
 *
 * <p>An accent dot marks the message. A vertical line separates it from the optional action.
 * If the message exceeds two lines, hover over it or focus the action to read it in full.
 *
 * <p>The toast leaves the keyboard focus where it is ({@link El#keepFocus}), also when its action is
 * pressed, so that typing goes on; Tab reaches the action after everything else, and Escape there
 * closes it. A press elsewhere does not close it. An idle window waits for the time to pass
 * without drawing frames ({@link El#onShownFor}). In a tree dump it is an overlay {@code edge
 * bottom center}, {@code role=status} with the message as the label.
 */
public final class Toast {

  private Toast() {}

  /**
   * @param message what happened
   * @param action the text of the button that undoes or follows it up; null for none
   * @param onAction runs when the action is pressed, before {@code onClose}
   * @param onClose runs when the time is up, the action was pressed or Escape closes it
   */
  public static El toast(String message, String action, Runnable onAction, Runnable onClose) {
    return toast(message, action, onAction, onClose, 0);
  }

  /**
   * A toast that stays clear of what lies along the bottom of the window, such as a {@link
   * StatusBar} ({@link StatusBar#height}) or the footer of a card that reaches down to it ({@link
   * Card#footerHeight} with the space around the card): it lies {@code above} plus the theme's
   * gap above the window's bottom edge.
   *
   * @param above how high, in logical pixels, what it must not cover reaches up from the bottom
   */
  public static El toast(
      String message, String action, Runnable onAction, Runnable onClose, float above) {
    Theme theme = Theme.CURRENT.get();
    Theme.Spacing space = theme.space();
    float stroke = theme.size().stroke();
    float right = action == null ? space.l() + space.xs() : space.m() - stroke;
    El words = message(message);
    El toast = atBottom(theme, frame(theme, row(), message, onClose), above)
        .key("toast")
        .onShownFor(theme.motion().toast(), onClose)
        .pauseShownOnHover()
        .radius(Math.max(0, theme.radius().large() - space.xs()))
        .padding(space.s(), right, space.s(), space.l())
        .minSize(0, theme.size().control() + 2 * space.s())
        .align(Style.Align.CENTER)
        .child(dot(theme).margin(0, space.m(), 0, 0))
        .child(words);
    if (action != null) {
      toast.child(Divider.vertical()
          .alignSelf(Style.Align.CENTER)
          .h(theme.size().icon())
          .margin(0, stroke, 0, space.l()));
      toast
          .child(action(action, onAction, onClose))
          .whenFocusWithin(e -> Tooltip.showWhole(theme, words, message));
    }
    return toast;
  }

  private static El dot(Theme theme) {
    float size = theme.size().dot() + theme.space().xs();
    return el().size(2 * size, 2 * size)
        .shrink(0)
        .radius(size)
        .fill(theme.toastHalo())
        .center()
        .child(el().size(size, size).radius(size / 2).fill(theme.accent().edge()));
  }

  /** A compact toast shows at most two lines, with the full message in a tooltip. */
  static El message(String text) {
    return Tooltip.whenShortened(
        label(text).wrapText().maxLines(2).ellipsis().grow(1).minSize(0, 0), text);
  }

  /** A toast's box: popup surface with fade and slide, status role, label, focus kept and Escape to close. */
  static El frame(Theme theme, El content, String message, Runnable onClose) {
    return Popup.frame(theme, content)
        .slide(0, theme.space().m())
        .role("status")
        .label(message)
        .keepFocus()
        .onKey(k -> {
          if (!k.name().equals("Escape") || k.modifiers() != 0) {
            return false;
          }
          onClose.run();
          return true;
        });
  }

  /** Places a toast or stack at the bottom center of the window, clear of {@code above}. */
  static El atBottom(Theme theme, El overlay, float above) {
    return overlay
        .atWindowEdge(Side.BOTTOM, Style.Align.CENTER, above + theme.space().xl())
        .keepFocus();
  }

  /** The ghost action button of a toast, which runs its handler and then closes the toast. */
  static El action(String label, Runnable onAction, Runnable onClose) {
    return button(Button.Variant.GHOST, label, () -> {
          onAction.run();
          onClose.run();
        })
        .key("action");
  }
}
