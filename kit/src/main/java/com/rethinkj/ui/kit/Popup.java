package com.rethinkj.ui.kit;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;

/** The common popup look; each owner supplies its content, placement and input behavior. */
final class Popup {

  private Popup() {}

  static El frame(Theme theme, El panel) {
    return surface(theme, panel).motion(theme.motion().fade());
  }

  /** Places a popup beside its anchor and slides it in from that side by {@code space().s()}. */
  static El side(Theme theme, El panel, Side side, Style.Align align, float gap) {
    return slide(theme, panel.side(side, align, gap), side);
  }

  /** Slides a popup from {@code side}'s anchor edge into place by {@code space().s()}. */
  static El slide(Theme theme, El panel, Side side) {
    float offset = theme.space().s();
    return switch (side) {
      case BOTTOM -> panel.slide(0, -offset);
      case TOP -> panel.slide(0, offset);
      case RIGHT -> panel.slide(-offset, 0);
      case LEFT -> panel.slide(offset, 0);
    };
  }

  /** The surface alone, for a popup whose surrounding element carries the fade. */
  static El surface(Theme theme, El panel) {
    return panel
        .radius(theme.radius().medium())
        .fill(theme.surface().popup())
        .border(theme.size().stroke(), theme.border().control())
        .shadow(theme.elevation().popup());
  }
}
