package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;

/**
 * A hairline across a column or upright in a row, as wide as {@link Theme.Sizes#stroke}. A
 * plain line uses {@link Theme.Borders#divider}. With a label, as between two ways of signing
 * in, the line fades from the label toward each end. It takes no input. In a tree dump it is
 * {@code role=separator}, with its label if it has one.
 */
public final class Divider {

  private Divider() {}

  /** A line across a column. */
  public static El divider() {
    Theme theme = Theme.CURRENT.get();
    return line(theme).role("separator");
  }

  /**
   * A centered label in small, muted semibold type between two fading lines. The label ends
   * in an ellipsis when space is short.
   */
  public static El divider(String label) {
    Theme theme = Theme.CURRENT.get();
    int ink = theme.labeledDivider();
    El words = label(Label.Variant.SMALL, label)
        .font(theme.type().strong().font().get())
        .ellipsis()
        .minSize(0, 0);
    return row()
        .role("separator")
        .label(label)
        .gap(theme.space().m() + theme.space().xs())
        .align(Style.Align.CENTER)
        .children(
            fade(theme, Colors.TRANSPARENT, ink), words, fade(theme, ink, Colors.TRANSPARENT));
  }

  private static El fade(Theme theme, int from, int to) {
    return el().h(theme.size().stroke())
        .grow(1)
        .background(Background.linear(Len.ZERO, Len.ZERO, Len.percent(1), Len.ZERO, from, to));
  }

  /** An upright line in a row, as high as the row. */
  public static El vertical() {
    Theme theme = Theme.CURRENT.get();
    return el().role("separator")
        .w(theme.size().stroke())
        .shrink(0)
        .fill(theme.border().divider())
        .alignSelf(Style.Align.STRETCH);
  }

  private static El line(Theme theme) {
    return el().h(theme.size().stroke()).shrink(0).fill(theme.border().divider());
  }
}
