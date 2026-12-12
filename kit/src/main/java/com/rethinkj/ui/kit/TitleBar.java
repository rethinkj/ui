package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.WindowPart;
import com.rethinkj.ui.WindowState;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The title bar of a frameless window ({@code Window.options().frameless()}): an optional leading
 * part such as a main menu button, the app's icon, the title, the app's own parts at the start,
 * such as a menu bar ({@link MenuBar#menuBar}), an optional field in the middle, such as a search
 * ({@link #search}), the app's actions at the end, and minimize, maximize and close buttons, on
 * the window's background. The system moves the window by the bar, double-clicks maximize it, and
 * acts on the buttons ({@link El#windowPart}); the app's parts take their presses, as they have
 * handlers.
 *
 * <pre>{@code
 * col().wFull().hFull().children(
 *     TitleBar.titleBar(AppIcon.appIcon(16, color, Symbol.DATABASE), "Workbench"), content)
 * }</pre>
 *
 * <p>The bar reads the window's state ({@link WindowState#CURRENT}): while the window is
 * maximized the maximize button shows Restore, and while it is inactive the title and the
 * buttons' glyphs are muted, as the system's are. The buttons are lighter under the pointer and
 * darker while pressed, the close button red with a white cross under the pointer and a lighter
 * red while pressed ({@link Theme.Caption}). Minimize and close say what they do in a tooltip;
 * maximize has none, since Windows 11 shows its snap layouts there.
 *
 * <p>In a narrow window the middle gives way first, then the title and the start parts whose text
 * ends in an ellipsis, such as a {@link Button#menu}, shorten together, and what still does not fit
 * of the start is cut, then of the actions; a gap that moves the window and the buttons keep their width. The
 * bar is {@link Theme.Caption#height} high, or {@link Theme.Caption#tall} with a field in the
 * middle, and each button {@link Theme.Caption#button} wide. In a tree dump the buttons are {@code
 * role=button} with the labels {@code Minimize}, {@code Maximize} (or {@code Restore} while
 * maximized) and {@code Close}.
 */
public final class TitleBar {

  private TitleBar() {}

  /**
   * A title bar with the app's icon, its title and its actions.
   *
   * @param icon before the title, in a square of the theme's icon size, such as {@link
   *     AppIcon#appIcon}; null for none
   * @param title the window's title; null or blank for none
   * @param end the app's actions, such as icon buttons ({@link Button#icon}), before the window's
   *     buttons
   */
  public static El titleBar(El icon, String title, El... end) {
    return titleBar(icon, title, List.of(), null, Arrays.asList(end));
  }

  /**
   * A title bar with parts of the app's own at the start, in the middle and at the end.
   *
   * @param icon before the title, in a square of the theme's icon size, such as {@link
   *     AppIcon#appIcon}; null for none
   * @param title the window's title; null or blank for none
   * @param start after the title (or at the bar's leading edge with neither icon nor title), such
   *     as a menu bar or compact header switchers, or {@code List.of()}; its parts sit {@link
   *     Theme.Spacing#s} apart and the gaps between them move the window
   * @param center in the middle of the space between the start and the end, such as {@link
   *     #search}, which makes the bar {@link Theme.Caption#tall} and gives way first in a narrow
   *     window; null for none
   * @param end the app's actions, such as icon buttons ({@link Button#icon}), before the window's
   *     buttons, or {@code List.of()}
   */
  public static El titleBar(El icon, String title, List<El> start, El center, List<El> end) {
    return titleBar(null, icon, title, start, center, end);
  }

  /**
   * A title bar with an optional leading part before the icon and title, and parts of the app's own
   * at the start, in the middle and at the end.
   *
   * @param leading before the icon and title at the bar's leading inset, such as a main menu
   *     button; in a narrow window it shortens as a start part does; null for none
   * @param icon before the title, in a square of the theme's icon size, such as {@link
   *     AppIcon#appIcon}; null for none
   * @param title the window's title; null or blank for none
   * @param start after the title (or at the bar's leading edge with neither leading part, icon nor
   *     title), such as a menu bar or compact header switchers, or {@code List.of()}; its parts sit
   *     {@link Theme.Spacing#s} apart and the gaps between them move the window
   * @param center in the middle of the space between the start and the end, such as {@link
   *     #search}, which makes the bar {@link Theme.Caption#tall} and gives way first in a narrow
   *     window; null for none
   * @param end the app's actions, such as icon buttons ({@link Button#icon}), before the window's
   *     buttons, or {@code List.of()}
   */
  public static El titleBar(
      El leading, El icon, String title, List<El> start, El center, List<El> end) {
    El lead = controls(leading, icon, title, start);
    if (center != null) {
      // Basis 0 lets the middle shrink away to nothing before any start part or the title yields.
      lead.child(row()
          .grow(1)
          .basis(0)
          .hFull()
          .minSize(0, 0)
          .align(Style.Align.CENTER)
          .justify(Style.Content.CENTER)
          .clip()
          .child(center));
    }
    Theme.Caption caption = Theme.CURRENT.get().caption();
    return bar(lead, center == null ? caption.height() : caption.tall(), end, 0);
  }

  static El controls(El leading, El icon, String title, List<El> start) {
    Theme theme = Theme.CURRENT.get();
    float inset = theme.space().m();
    float gap = theme.space().s();
    El lead = row().hFull().minSize(0, 0).align(Style.Align.CENTER).clip();
    if (leading != null) {
      lead.child(shortening(leading).margin(0, 0, 0, inset));
    }
    if (icon != null) {
      float side = theme.size().icon();
      lead.child(el().size(side, side).shrink(0).margin(0, 0, 0, inset).child(icon));
    }
    if (title != null && !title.isBlank()) {
      lead.child(label(Label.Variant.STRONG, title)
          .color(
              WindowState.CURRENT.get().active()
                  ? theme.text().primary()
                  : theme.text().muted())
          .ellipsis()
          .minSize(0, 0)
          .margin(0, 0, 0, inset));
    }
    float before = inset;
    for (El part : start) {
      if (part != null) {
        lead.child(shortening(part).margin(0, 0, 0, before));
        before = gap;
      }
    }
    return lead;
  }

  static El bar(El lead, float height, List<El> end, int actionFill) {
    Theme theme = Theme.CURRENT.get();
    WindowState window = WindowState.CURRENT.get();
    int glyph = window.active() ? theme.text().primary() : theme.text().muted();
    El bar = row()
        .wFull()
        .h(height)
        .shrink(0)
        .align(Style.Align.CENTER)
        .fill(theme.surface().window())
        .windowPart(WindowPart.DRAG);
    // The lead gives way before the actions. A gap to drag and the window buttons keep their width.
    El gap = el().w(theme.space().xxl()).shrink(0);
    if (actionFill != 0) {
      gap.hFull().fill(actionFill);
    }
    bar.child(lead.grow(1).basis(0)).child(gap);
    List<El> actions = end.stream().filter(Objects::nonNull).toList();
    if (!actions.isEmpty()) {
      // The room before the window's buttons is cut with the actions, not kept beside them.
      bar.child(row()
          .fill(actionFill)
          .hFull()
          .align(Style.Align.CENTER)
          .minSize(0, 0)
          .clip()
          .child(row()
              .gap(theme.space().xs())
              .align(Style.Align.CENTER)
              .shrink(0)
              .children(actions.toArray(El[]::new)))
          .child(el().w(theme.space().xl()).shrink(0)));
    }
    Texts texts = Texts.CURRENT.get();
    El restore = glyph(theme, window.maximized() ? Symbol.SQUARE_MULTIPLE : Symbol.MAXIMIZE, glyph);
    return bar.child(Tooltip.tooltip(
            button(
                theme,
                WindowPart.MINIMIZE,
                texts.minimize(),
                height,
                glyph(theme, Symbol.SUBTRACT, glyph)),
            texts.minimize()))
        .child(button(
            theme,
            WindowPart.MAXIMIZE,
            window.maximized() ? texts.restore() : texts.maximize(),
            height,
            restore))
        .child(Tooltip.tooltip(close(theme, height, glyph), texts.close()));
  }

  /**
   * A soft wash of a project color for a title bar's {@link El#background(Background)}: a radial
   * gradient centered at the bar's top edge above the icon's place at the bar's leading edge
   * ({@link Theme.Spacing#m} plus half of {@link Theme.Sizes#icon}; it does not move with a leading
   * part), reaching {@link Theme.Caption#glowRadius} across the bar and fading to transparent at
   * its bottom edge so there is no seam. At the center the color has
   * {@link Theme.Caption#glow} opacity, or less where a color much lighter or darker than the
   * theme's hues would leave muted text below 4.5:1 over it; the rim is the same color at alpha 0.
   * It stays unchanged while the window is inactive.
   *
   * <pre>{@code
   * TitleBar.titleBar(icon, title).background(TitleBar.glow(projectColor))
   * }</pre>
   *
   * @param color the project's color as 0xAARRGGBB, as given to {@link AppIcon#appIcon}
   */
  public static Background.Radial glow(int color) {
    Theme theme = Theme.CURRENT.get();
    Theme.Caption caption = theme.caption();
    int window = theme.surface().window();
    float strength = caption.glow();
    // The inactive title is muted text, which has the least contrast to spare.
    while (strength > 0
        && Colors.contrast(theme.text().muted(), Colors.over(window, Colors.alpha(color, strength)))
            < 4.5) {
      strength -= 0.01f;
    }
    return new Background.Radial(
        Len.px(theme.space().m() + theme.size().icon() / 2),
        Len.ZERO,
        Len.px(caption.glowRadius()),
        Len.percent(1),
        Colors.alpha(color, Math.max(0, strength)),
        Colors.alpha(color, 0));
  }

  /**
   * A field for the middle of a title bar that searches or runs the app's commands, such as by
   * opening a {@link CommandPalette}: a search icon and {@code placeholder} in muted text, and the
   * shortcut that does the same as keycaps at the right. In a tree dump it is {@code role=button}
   * with the placeholder as its label.
   *
   * @param shortcut the key combination that does the same, such as {@code "Ctrl+Shift+P"}; null
   *     for none
   * @param onPress runs when the field is pressed
   */
  public static El search(String placeholder, String shortcut, Runnable onPress) {
    Theme theme = Theme.CURRENT.get();
    int fill = theme.surface().raised();
    float space = theme.space().m();
    El field = row()
        .role("button")
        .label(placeholder)
        .h(theme.size().control())
        .minSize(0, 0)
        .align(Style.Align.CENTER)
        .gap(space)
        .padding(0, space, 0, space)
        .radius(theme.radius().medium())
        .fill(fill)
        .border(theme.size().stroke(), theme.border().control())
        .clip()
        .focusable()
        .keepFocus() // the focus stays where it was, for the palette to give back
        .focusRing(theme.accent().edge())
        .cursor(Cursor.POINTER)
        .onPress(onPress)
        .whenHovered(b -> b.fill(Theme.over(fill, theme.surface().hover())))
        .whenPressed(b -> b.fill(Theme.over(fill, theme.surface().pressed())))
        .child(Icon.icon(Symbol.SEARCH, Icon.Variant.MUTED))
        .child(label(Label.Variant.MUTED, placeholder));
    if (shortcut != null) {
      // Where the shortcut does not fit, it wraps onto a second line, which the field cuts away;
      // then the field cuts the placeholder.
      field.child(
          Kbd.fitting(theme, shortcut, true, theme.space().xxl(), theme.size().control())
              .grow(1)
              .justify(Style.Content.END));
    }
    return field;
  }

  /** A part whose text ends in an ellipsis, as a button's: it shortens, and below that is cut. */
  private static El shortening(El part) {
    return hasEllipsis(part) ? part.shrink(1).minSize(0, 0).clip() : part;
  }

  private static boolean hasEllipsis(El el) {
    if (el.text() != null && el.text().ellipsis()) {
      return true;
    }
    return el.children().stream().anyMatch(TitleBar::hasEllipsis);
  }

  private static El glyph(Theme theme, Symbol symbol, int color) {
    return Icon.icon(symbol, Icon.Variant.NORMAL, theme.caption().glyph()).color(color);
  }

  /**
   * A caption button, lighter under the pointer and darker while pressed, as the system's are.
   * The system acts on it; the handler, which does nothing, makes it the press's target, so that
   * it shows the press.
   */
  private static El button(Theme theme, WindowPart part, String label, float height, El glyph) {
    return el().role("button")
        .label(label)
        .size(theme.caption().button(), height)
        .shrink(0)
        .center()
        .windowPart(part)
        .child(glyph)
        .onPress(() -> {})
        .whenHovered(b -> b.fill(theme.surface().hover()))
        .whenPressed(b -> b.fill(theme.surface().pressed()));
  }

  /** The close button, red with a white cross under the pointer, as the system's is. */
  private static El close(Theme theme, float height, int color) {
    El cross = glyph(theme, Symbol.DISMISS, color);
    return button(theme, WindowPart.CLOSE, Texts.CURRENT.get().close(), height, cross)
        .whenHovered(b -> {
          b.fill(theme.caption().closeHover());
          cross.color(theme.caption().onClose());
        })
        .whenPressed(b -> {
          b.fill(theme.caption().closePressed());
          cross.color(theme.caption().onClose());
        });
  }
}
