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

  /** A menu has room for one inset around its rounded items. */
  static El menu(Theme theme, El panel) {
    frame(theme, panel).radius(itemRadius(theme) + theme.space().s());
    if (theme.material() == null) {
      panel.fill(theme.menuFill()).border(theme.size().stroke(), theme.menuEdge());
    }
    return panel;
  }

  static float itemRadius(Theme theme) {
    return Math.max(0, theme.radius().medium() - theme.size().stroke());
  }

  static int menuHighlight(Theme theme, boolean current) {
    if (theme.material() != null) {
      return theme.material().highlight();
    }
    return current ? theme.openTint() : theme.menuHighlight();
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
    Theme.Material material = theme.material();
    return panel
        .radius(theme.radius().medium())
        .fill(material != null ? material.tint() : theme.surface().popup())
        .border(theme.size().stroke(), edge(theme))
        .backdropBlur(material != null ? material.blur() : 0)
        .shadow(theme.elevation().popup());
  }

  /** The hairline border color of a popup: translucent when the material is on. */
  static int edge(Theme theme) {
    return theme.material() != null ? theme.material().edge() : theme.border().control();
  }

  /** The fill of a highlighted row in a popup's list: translucent when the material is on. */
  static int highlight(Theme theme) {
    return theme.material() != null
        ? theme.material().highlight()
        : theme.surface().highlight();
  }
}
