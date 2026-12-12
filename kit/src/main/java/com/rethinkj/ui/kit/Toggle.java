package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Segment;

/**
 * An on/off switch, with an optional text beside it. A press on the switch or on its text flips
 * it, and so do Enter and Space while it has the focus. Tab reaches it; a press leaves the focus
 * where it is, as a {@link Button}'s does.
 */
public final class Toggle {

  private Toggle() {}

  /**
   * A toggle of a {@link Prop}, which a press flips; a null value shows as off. A prop that cannot
   * be written disables it.
   *
   * @param text shown beside it, also its label; null for none
   */
  public static El toggle(Prop<Boolean> on, String text) {
    Theme theme = Theme.CURRENT.get();
    boolean now = Boolean.TRUE.equals(on.get());
    return Prop.shown(theme, toggle(now, text, on.writes() ? () -> on.set(!now) : null), on);
  }

  /** A switch without text; give it a label with {@code .label("...")}. */
  public static El toggle(boolean on, Runnable onToggle) {
    return toggle(on, null, onToggle);
  }

  /**
   * @param text shown beside the switch, also its label; null for none
   * @param onToggle runs when the switch is pressed; null disables it
   */
  public static El toggle(boolean on, String text, Runnable onToggle) {
    Theme theme = Theme.CURRENT.get();
    El track = track(theme, on, onToggle != null);
    float radius = theme.size().switchHeight() / 2 + theme.space().xs();
    El row = ControlRow.controlRow(theme, "switch", on, text, onToggle, track, radius);
    if (onToggle != null) {
      int hover =
          on ? theme.accent().hover() : over(track.fill(), theme.surface().hover());
      int pressed =
          on ? theme.accent().pressed() : over(track.fill(), theme.surface().pressed());
      row.whenHovered(e -> track.fill(hover)).whenPressed(e -> track.fill(pressed));
    }
    return row;
  }

  /** The track with its knob, which takes no input: the element around it does. */
  static El track(Theme theme, boolean on, boolean enabled) {
    float width = theme.size().switchWidth();
    float height = theme.size().switchHeight();
    float stroke = theme.size().stroke();
    float inset = Math.min(on ? theme.space().xs() : theme.space().s(), height / 4);
    float side = height - 2 * inset;
    Theme.SwitchColors colors = theme.switchColors(on, enabled);
    El knob = el().size(side, side)
        .radius(side / 2)
        .fill(colors.knob())
        .absolute((on ? width - inset - side : inset) - stroke, inset - stroke)
        .motion(theme.motion().move());
    if (on && side > 0) {
      // Draw the mark in the knob's own coordinates so a switch needs no icon font.
      int ink = theme.accent().color();
      float weight = Math.max(stroke, side / 14);
      knob.segmentSpace(14, 14)
          .segments(
              new Segment(4, 7, 6, 9, weight, ink), new Segment(6, 9, 10.5f, 4.5f, weight, ink));
    }
    return el().size(width, height)
        .radius(height / 2)
        .fill(colors.track())
        .border(stroke, colors.edge())
        .opacity(colors.opacity())
        .motion(theme.motion().feedback())
        .child(knob);
  }
}
