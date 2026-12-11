package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;
import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.Arrays;
import java.util.List;

/**
 * A surface set off from what it lies on, which holds what belongs together: a header with a title,
 * a description and actions at the right, any body, and buttons at the end ({@link Form#buttons}).
 * The children are stacked {@link Theme.Spacing#l} apart inside {@link Theme.Spacing#xl} of padding,
 * and the rounded corners ({@link Theme.Radii#large}) clip them:
 *
 * <pre>{@code
 * card(
 *     Card.header("Query history", "The last 50 statements",
 *         button(GHOST, "Clear", state::clear)),
 *     history,
 *     Form.buttons(button(SECONDARY, "Export…", state::export)))
 * }</pre>
 *
 * <p>A body that runs to the edges, such as a data grid, goes into a {@link #flush} card, whose
 * parts lie edge to edge and whose rounded corners clip them: a {@link #toolbar} at the top (with
 * {@link #spacer} where leading controls belong at the start), the body, a {@link #footer} at the
 * bottom, with a {@link Divider#divider} where a hairline belongs. A list with rounded rows, such
 * as a {@link Tree}, goes into it through {@link #inset}:
 *
 * <pre>{@code
 * Card.flush(
 *     Card.toolbar("orders", "1,000,000 rows", filter,
 *         button(PRIMARY, Symbol.PLAY, "Run", state::run)),
 *     Divider.divider(),
 *     grid.grow(1),
 *     Card.footer(label(MUTED, "Row 2 of 1,000,000"), label(MUTED, "18 ms")))
 * }</pre>
 *
 * <p>{@link Group} is a card whose body is rows, and {@link Tabs} a flush card whose first row is
 * the tab bar.
 *
 * <p>Cards lie on the window ({@link Theme.Surfaces#window}) on the panel's surface, lifted by
 * {@link Theme.Elevation#card}. They nest by their border: a card inside a card is {@link
 * Variant#OUTLINED}, on the same surface as the one around it, set off by its edge; its lift shows
 * little there. {@link Variant#FILLED} lies on the window, where it is a quieter card without edge
 * or lift; inside a card it would vanish. {@link Variant#ELEVATED} is for a card that lies above
 * others, as on a dashboard, and does not nest.
 *
 * <p>{@link #pressable} makes a whole card one press target, such as a connection in a list of
 * them, with an optional selected state.
 */
public final class Card {

  public enum Variant {
    /** The panel's surface with the subtle border and the card's lift: the default, which nests. */
    OUTLINED,
    /** The panel's surface without a visible edge or lift, quieter on the window. */
    FILLED,
    /** The panel's surface with the subtle border, lifted by {@link Theme.Elevation#popup}. */
    ELEVATED
  }

  /** The shrink factor of a footer's start, against the texts' 1. */
  private static final float START_SHRINK = 1e9f;

  /** Sentinel returned by {@link #spacer()}, replaced by a fresh growing element in a toolbar. */
  private static final El SPACER = el().grow(1);

  private Card() {}

  /** An {@link Variant#OUTLINED} card. */
  public static El card(El... content) {
    return card(Variant.OUTLINED, content);
  }

  public static El card(Variant variant, El... content) {
    Theme theme = Theme.CURRENT.get();
    return surface(theme, variant)
        .padding(theme.space().xl())
        .gap(theme.space().l())
        .children(content);
  }

  /**
   * An {@link Variant#OUTLINED} card without padding or gap, whose parts lie edge to edge and are
   * clipped by its rounded corners, such as a toolbar, a data grid and a footer. Null parts are
   * left out. It takes no minimum size from its parts, so that a list of rows in it scrolls inside
   * it; the part that fills the rest grows ({@code grid.grow(1)}).
   */
  public static El flush(El... parts) {
    Theme theme = Theme.CURRENT.get();
    El card = surface(theme, Variant.OUTLINED);
    for (El part : parts) {
      if (part == null) {
        continue;
      }
      // The part that grows fills the rest and gives way; the others keep their height.
      if (part.style().grow > 0) {
        part.style().minHeight = Len.ZERO;
      } else {
        part.shrink(0);
      }
      card.child(part);
    }
    card.style().minWidth = Len.ZERO;
    card.style().minHeight = Len.ZERO;
    return card;
  }

  /** A card's surface, edge, corners and lift, without padding. */
  static El surface(Theme theme, Variant variant) {
    El card = col().radius(theme.radius().large()).clip().motion(theme.motion().feedback(), false);
    return switch (variant) {
      case OUTLINED ->
        card.fill(theme.surface().panel())
            .border(theme.size().stroke(), theme.border().subtle())
            .shadow(theme.elevation().card());
      // The edge is there but transparent, so that the variants lay out alike.
      case FILLED -> card.fill(theme.surface().panel()).border(theme.size().stroke(), 0);
      case ELEVATED ->
        card.fill(theme.surface().panel())
            .border(theme.size().stroke(), theme.border().subtle())
            .shadow(theme.elevation().popup());
    };
  }

  /**
   * A space that takes the room left over in a {@link #toolbar}: actions before it sit at the
   * start, after the title and secondary text; actions after it sit at the end.
   */
  public static El spacer() {
    return SPACER;
  }

  /**
   * The top row of a {@link #flush} card: its title as a heading in {@link Theme.Type#heading}
   * (level 3 in a tree dump), a secondary text beside it in muted text, such as a count of rows,
   * and the actions at the right, such as a filter field and buttons, inside the card's padding.
   * With {@link #spacer()} among the actions, what comes before it sits at the start, right after
   * the title and secondary text, and what comes after it sits at the end; without a spacer, all
   * actions sit at the end. Where the bar is too narrow for all of it, the title is shortened with
   * an ellipsis first, and what follows it moves along; the actions keep their size. Its minimum
   * height fits a control-height action inside its vertical padding, so toolbars with and without
   * buttons align.
   *
   * @param title the heading at the start; null for none
   * @param secondary beside the title; null for none
   * @param actions in the order shown
   */
  public static El toolbar(String title, String secondary, El... actions) {
    Theme theme = Theme.CURRENT.get();
    El bar = row()
        .padding(theme.space().m(), theme.space().xl())
        .gap(theme.space().m())
        .align(Style.Align.CENTER);
    bar.style().minHeight = Len.px(theme.size().control() + 2 * theme.space().m());
    if (title != null) {
      Theme.TextStyle style = theme.type().heading();
      bar.child(El.text(title)
          .font(style.font().get())
          .fontSize(style.size())
          .color(theme.text().primary())
          .role("heading")
          .level(3)
          .ellipsis()
          .minSize(0, 0));
    }
    if (secondary != null) {
      bar.child(label(Label.Variant.MUTED, secondary).shrink(0));
    }
    El[] present = Section.present(actions);
    if (!Arrays.asList(present).contains(SPACER)) {
      bar.child(el().grow(1));
    }
    for (El action : present) {
      bar.child(action == SPACER ? el().grow(1) : action.shrink(0));
    }
    return bar;
  }

  /**
   * An adaptive {@link Toolbar} with an optional title and secondary text. The heading uses up
   * to a third of the row, leaving the remaining width for controls and actions. Use
   * {@link Toolbar.Item#priority} to keep important actions visible.
   */
  public static El toolbar(
      String title, String secondary, Toolbar.State state, List<Toolbar.Item> items) {
    Theme theme = Theme.CURRENT.get();
    El heading =
        row().align(Style.Align.CENTER).gap(theme.space().s()).minSize(0, 0).clip();
    if (title != null) {
      heading.child(label(Label.Variant.HEADING, title)
          .role("heading")
          .level(3)
          .ellipsis()
          .minSize(0, 0));
    }
    if (secondary != null) {
      heading.child(label(Label.Variant.MUTED, secondary).ellipsis().minSize(0, 0));
    }
    heading.style().maxWidth = Len.percent(1f / 3);
    return row()
        .padding(theme.space().m(), theme.space().xl())
        .gap(theme.space().m())
        .align(Style.Align.CENTER)
        .clip()
        .children(
            heading.children().isEmpty() ? null : heading,
            Toolbar.toolbar(state, title, items).basis(0));
  }

  /**
   * An optional filter bar below a toolbar, inside the card's side padding and apart from the
   * content below it. Returns null for no filters, so a card leaves the whole row out.
   */
  public static El filters(El filters) {
    Theme theme = Theme.CURRENT.get();
    return filters == null
        ? null
        : row()
            .padding(0, theme.space().xl(), theme.space().m(), theme.space().xl())
            .child(filters);
  }

  /** The height of a {@link #footer}, for what has to stay clear of it, as a {@link Toast}. */
  public static float footerHeight() {
    Theme theme = Theme.CURRENT.get();
    return theme.size().control() + theme.space().s() + theme.size().stroke();
  }

  /**
   * The bottom row of a {@link #flush} card: a quiet band ({@link Theme.Surfaces#band}) with a
   * hairline along its top, {@code start} at the left and the rest at the right, as status texts
   * in muted labels.
   *
   * <p>Where the card is too narrow for it all, {@code start} gives way first, down to any minimum
   * width the app gave it or to nothing (a text is shortened to one line with an {@link
   * El#ellipsis ellipsis}). Then the texts at the end are shortened to one line with an ellipsis,
   * in proportion to their widths, down to any minimum width set on them, while the other parts at
   * the end, such as buttons, keep their size and stay inside the card; a text at the end that the
   * app gives {@code shrink(0)} keeps its size too. If the line still does not fit, {@code start}
   * yields below its minimum width (down to nothing) before anything overflows. Only where the
   * card is narrower than what still keeps its size at the end, with the footer's padding and
   * gaps, do those parts run past its edge.
   *
   * @param start at the left; null for none
   * @param end at the right, in the order shown
   */
  public static El footer(El start, El... end) {
    Theme theme = Theme.CURRENT.get();
    El row = row()
        .h(footerHeight())
        .shrink(0)
        .padding(0, theme.space().xl())
        .gap(theme.space().l())
        .align(Style.Align.CENTER)
        .fill(theme.surface().band())
        .border(theme.size().stroke(), 0, 0, 0, theme.border().divider());
    if (start != null) {
      // So dominant a share of the shrinking that the texts at the end keep their width, to the
      // last bit of a float, until the start reaches its minimum.
      if (Len.AUTO.equals(start.style().minWidth)) {
        start.style().minWidth = Len.ZERO;
      }
      start.style().minHeight = Len.ZERO;
      start.style().minYields = true;
      if (isStatusText(start)) {
        start.ellipsis().maxLines(1);
      }
      row.child(start.shrink(START_SHRINK));
    }
    row.child(el().grow(1));
    for (El part : Section.present(end)) {
      // A status text, not a field or a link; one the app gives shrink(0) stays as it is.
      if (isStatusText(part) && part.style().shrink > 0) {
        if (Len.AUTO.equals(part.style().minWidth)) {
          part.style().minWidth = Len.ZERO;
        }
        // The footer is one line high, so a text that wraps is cut to one line too.
        row.child(part.ellipsis().maxLines(1));
      } else {
        row.child(part.shrink(0));
      }
    }
    return row;
  }

  private static boolean isStatusText(El part) {
    return part.text() != null
        && !part.isFocusable()
        && !part.isEditable()
        && part.onPress() == null;
  }

  /**
   * The body of a {@link #flush} card that is a list with rounded rows, such as a {@link Tree} or a
   * {@link NavList}: inset by {@link Theme.Spacing#s}, so that the rows' corners lie inside the
   * card's. It grows to fill the card.
   */
  public static El inset(El list) {
    Theme theme = Theme.CURRENT.get();
    El body = col().grow(1).padding(theme.space().s()).child(list.grow(1));
    body.style().minHeight = Len.ZERO;
    return body;
  }

  /**
   * The top of a card: its title in {@link Theme.Type#heading} with a description in muted text
   * below that wraps, and the actions at the right, centered on the text. The title is a heading of
   * level 3 in a tree dump, below a page's title and a section's heading.
   *
   * @param description below the title; null for none
   * @param actions buttons or a menu button, in the order shown
   */
  public static El header(String title, String description, El... actions) {
    Theme theme = Theme.CURRENT.get();
    El text = col()
        .grow(1)
        .gap(theme.space().xs())
        .child(label(Label.Variant.HEADING, title).role("heading").level(3));
    text.style().minWidth = Len.ZERO;
    if (description != null) {
      text.child(label(Label.Variant.MUTED, description).wrapText());
    }
    El header = row().gap(theme.space().m()).align(Style.Align.CENTER).child(text);
    for (El action : Section.present(actions)) {
      header.child(action.shrink(0));
    }
    return header;
  }

  /**
   * Makes a card one press target: the pointer and Enter or Space while it has the focus run
   * {@code onPress}, and it shows hover and pressed looks, the hover and pressed overlays laid
   * over its fill. Controls inside it, such as a menu button, keep their own presses. A selected
   * card has the {@link Theme.Accent#edge} edge. In a tree dump the card is {@code role=button}
   * with the label, and {@code selected} and {@code disabled} as they are.
   *
   * @param card a card of this class
   * @param label what the card stands for, such as a connection's name
   * @param selected whether the card is the selected one of its kind
   * @param onPress runs when the card is pressed; null disables it, which takes it out of the
   *     focus order and leaves its content to the app to draw as disabled
   * @return the card
   */
  public static El pressable(El card, String label, boolean selected, Runnable onPress) {
    Theme theme = Theme.CURRENT.get();
    card.role("button").label(label).selected(selected).disabled(onPress == null);
    if (selected) {
      card.border(theme.size().stroke(), theme.accent().edge());
    }
    if (onPress == null) {
      return card;
    }
    int fill = card.fill();
    boolean opaque = fill >>> 24 == 0xFF;
    int hover = opaque ? over(fill, theme.surface().hover()) : theme.surface().hover();
    int pressed =
        opaque ? over(fill, theme.surface().pressed()) : theme.surface().pressed();
    return card.focusable()
        .keepFocus()
        .focusRing(theme.accent().edge())
        .cursor(Cursor.POINTER)
        .onPress(onPress)
        .whenHovered(e -> e.fill(hover))
        .whenPressed(e -> e.fill(pressed));
  }
}
