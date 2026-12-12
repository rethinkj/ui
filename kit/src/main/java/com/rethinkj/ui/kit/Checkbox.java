package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.Band;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Segment;
import java.util.ArrayList;
import java.util.List;

/**
 * A box with an optional label. The check mark extends through the open top right corner.
 * A press on the box or its text checks or clears it, as do Enter and Space while it has focus.
 * Tab reaches it. A press leaves the focus where it is, as a {@link Button}'s does.
 */
public final class Checkbox {

  private Checkbox() {}

  /**
   * A checkbox of a {@link Prop}, which a press flips; a null value shows as off. A prop that cannot
   * be written disables it.
   *
   * @param text shown beside it, also its label; null for none
   */
  public static El checkbox(Prop<Boolean> checked, String text) {
    Theme theme = Theme.CURRENT.get();
    boolean now = Boolean.TRUE.equals(checked.get());
    return Prop.shown(
        theme, checkbox(now, text, checked.writes() ? () -> checked.set(!now) : null), checked);
  }

  /** A checkbox without text; give it a label with {@code .label("...")}. */
  public static El checkbox(boolean checked, Runnable onToggle) {
    return checkbox(checked, null, onToggle);
  }

  /**
   * @param text shown beside the box, also its label; null for none
   * @param onToggle runs when the checkbox is pressed; null disables it
   */
  public static El checkbox(boolean checked, String text, Runnable onToggle) {
    return checkbox(checked, false, text, onToggle);
  }

  /** The mixed mark of a group of checkboxes with some, but not all, checked. */
  static El checkbox(boolean checked, boolean mixed, String text, Runnable onToggle) {
    Theme theme = Theme.CURRENT.get();
    boolean enabled = onToggle != null;
    boolean marked = checked || mixed;
    Theme.CheckColors colors = theme.checkColors(marked, enabled);
    float side = theme.size().checkbox();
    float stroke = theme.size().stroke();
    float edge = marked ? stroke * 1.25f : stroke;
    boolean open = checked && !mixed && side > 0;
    El box = el().size(side, side)
        .radius(theme.radius().small() + stroke / 2)
        .border(edge, colors.edge())
        .arc(0.225f, open ? 0.8f : 1)
        .motion(theme.motion().feedback());
    fill(box, open, colors.fill());
    if (open) {
      check(box, side, edge, colors);
    } else if (mixed && side > 0) {
      box.segmentSpace(16, 16)
          .segments(new Segment(4.5f, 8, 11.5f, 8, side * 2.2f / 16, colors.mark()));
    }
    El row = ControlRow.controlRow(
        theme, "checkbox", marked, text, onToggle, box, theme.radius().medium());
    if (enabled) {
      int hover = over(colors.fill(), theme.surface().hover());
      int pressed = over(colors.fill(), theme.surface().pressed());
      row.whenHovered(e -> fill(box, open, hover)).whenPressed(e -> fill(box, open, pressed));
    }
    return mixed ? row.checkedMixed() : row;
  }

  private static void fill(El box, boolean open, int color) {
    box.fill(color);
    if (open) {
      // Fill the gap in the arc up to the diagonal. The rest of the corner
      // shows whatever the checkbox sits on, including a highlighted row.
      box.bands(
          new Band(8, 1.25f, 8, 9.25f, 1.25f, 8, color),
          new Band(9.25f, 1.25f, 8, 14.75f, 6.75f, 8, color));
    }
  }

  private static void check(El box, float side, float edge, Theme.CheckColors colors) {
    // Round off the two ends of the frame. The mark tapers as it curves up past the corner.
    float unit = side / 16;
    List<Segment> lines = new ArrayList<>(8);
    if (edge > 0) {
      float inset = edge / (2 * unit);
      lines.add(new Segment(9.25f, inset, 9.25f, inset, edge, colors.edge()));
      lines.add(new Segment(16 - inset, 6.75f, 16 - inset, 6.75f, edge, colors.edge()));
    }
    int ink = colors.mark();
    lines.add(new Segment(3.9f, 7.88f, 5.35f, 9.2f, 2.1f * unit, ink));
    lines.add(new Segment(5.35f, 9.2f, 6.98f, 11.02f, 2.32f * unit, ink));
    lines.add(new Segment(6.98f, 11.02f, 9.28f, 8.05f, 2.32f * unit, ink));
    lines.add(new Segment(9.28f, 8.05f, 11.69f, 5.35f, 2.2f * unit, ink));
    lines.add(new Segment(11.69f, 5.35f, 14.22f, 2.92f, 2.08f * unit, ink));
    lines.add(new Segment(14.22f, 2.92f, 16.88f, 0.75f, 1.96f * unit, ink));
    box.segmentSpace(16, 16).segments(lines);
  }
}
