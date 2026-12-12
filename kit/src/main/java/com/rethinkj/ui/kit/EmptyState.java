package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.kit.Icon.icon;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;

/** What a list or a page shows while it has nothing to show. */
public final class EmptyState {

  private EmptyState() {}

  /**
   * A centered icon in a tinted circle flanked by fading dots, a title, optional text and an
   * optional action, such as "No connections match" with a button that clears the filter. The
   * title and text wrap in narrow panels. A tree dump shows {@code role=status} with the title
   * as its label.
   *
   * @param text below the title; null for none
   * @param action a button below the text; null for none
   */
  public static El emptyState(Icon icon, String title, String text, El action) {
    Theme theme = Theme.CURRENT.get();
    El empty = col()
        .role("status")
        .label(title)
        .grow(1)
        .center()
        .padding(theme.space().xxl())
        .gap(theme.space().m())
        .child(illustration(theme, icon))
        .child(lines(label(Label.Variant.STRONG, title)));
    if (text != null) {
      empty.child(lines(label(Label.Variant.MUTED, text)));
    }
    if (action != null) {
      empty.child(action.margin(theme.space().s(), 0, 0, 0));
    }
    return empty;
  }

  private static El illustration(Theme theme, Icon symbol) {
    Theme.EmptyStateStyle style = theme.emptyStateStyle();
    float control = theme.size().control();
    float diameter = control + 2 * theme.space().m();
    El glyph = icon(symbol, Icon.Variant.NORMAL, control - theme.space().xs());
    El field = el().size(2 * control, 2 * control).shrink(0).center();
    field.child(el().size(diameter, diameter)
        .radius(diameter / 2)
        .fill(style.fill())
        .border(theme.size().stroke(), style.edge())
        .center()
        .child(Icon.Picture.color(glyph, style.ink())));

    // Cut an ellipse out of the grid and leave its center clear for the icon.
    float dot = 2 * theme.size().stroke();
    float step = (diameter + theme.size().stroke()) / 5;
    float origin = control - dot / 2;
    for (int x = -6; x <= 6; x++) {
      for (int y = -2; y <= 2; y++) {
        double distance = Math.hypot(x / 6.4, y / 3.1);
        if (distance <= 1 && Math.hypot(x, y) > 3) {
          field.child(el().absolute(origin + x * step, origin + y * step)
              .size(dot, dot)
              .radius(dot / 2)
              .fill(theme.emptyStateDot(distance)));
        }
      }
    }
    // Let the dots extend into the padding without widening a narrow list.
    float inset = theme.space().xxl();
    return el().inert()
        .alignSelf(Style.Align.STRETCH)
        .margin(0, -inset, 0, -inset)
        .padding(0, inset)
        .shrink(0)
        .center()
        .clip()
        .child(field);
  }

  /** As wide as the room there is, so that the text breaks there, each line in the middle. */
  private static El lines(El text) {
    return text.wFull().wrapText().textAlign(Style.Align.CENTER);
  }
}
