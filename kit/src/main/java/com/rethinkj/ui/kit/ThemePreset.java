package com.rethinkj.ui.kit;

import static com.rethinkj.ui.Colors.BLACK;
import static com.rethinkj.ui.Colors.WHITE;
import static com.rethinkj.ui.Colors.alpha;
import static com.rethinkj.ui.Colors.mix;

import com.rethinkj.ui.Colors;

/**
 * A coordinated pair of dark and light themes for a window. A preset colors the frame, cards,
 * controls, editor and selections together. Keep the preset separate from the user's light or
 * dark setting so following the system keeps the same colors. See {@link ThemeChooser}.
 */
public enum ThemePreset {
  GRAPHITE(Palette.GRAPHITE_DARK, Palette.GRAPHITE_LIGHT),
  COBALT(Palette.COBALT_DARK, Palette.COBALT_LIGHT),
  MIDNIGHT_GOLD(Palette.MIDNIGHT_GOLD_DARK, Palette.MIDNIGHT_GOLD_LIGHT),
  IRIS(Palette.IRIS_DARK, Palette.IRIS_LIGHT),
  COPPER(Palette.COPPER_DARK, Palette.COPPER_LIGHT),
  CHERRY(Palette.CHERRY_DARK, Palette.CHERRY_LIGHT);

  /** The initial color preset of a new app shell. */
  public static final ThemePreset DEFAULT = GRAPHITE;

  private final Theme dark;
  private final Theme light;
  private final Theme compactDark;
  private final Theme compactLight;

  ThemePreset(Palette.Scheme dark, Palette.Scheme light) {
    this.dark = theme(Theme.DARK, dark);
    this.light = theme(Theme.LIGHT, light);
    compactDark = Theme.compact(this.dark);
    compactLight = Theme.compact(this.light);
  }

  /** The preset on dark surfaces. */
  public Theme dark() {
    return dark;
  }

  /** The preset on light surfaces. */
  public Theme light() {
    return light;
  }

  /** The dark theme with the smaller controls of {@link Theme#COMPACT_DARK}. */
  public Theme compactDark() {
    return compactDark;
  }

  /** The light theme with the smaller controls of {@link Theme#COMPACT_LIGHT}. */
  public Theme compactLight() {
    return compactLight;
  }

  private static Theme theme(Theme base, Palette.Scheme colors) {
    Theme.Surfaces surface = base.surface();
    Theme.Borders border = base.border();
    Theme.Code code = base.code();
    Theme.Grid grid = base.grid();
    Theme.Caption caption = base.caption();
    int panel = colors.panel();
    int button = colors.button();
    int onButton = Colors.contrast(button, WHITE) >= 4.5 ? WHITE : colors.window();
    int edge = colors.edge();
    int muted = colors.muted();
    int line = colors.line();
    int frame = Theme.buttonEdge(panel, muted);
    return base.withSurface(new Theme.Surfaces(
            colors.window(),
            panel,
            colors.raised(),
            colors.band(),
            surface.hover(),
            surface.pressed(),
            surface.scrim(),
            mix(panel, muted, 0.06),
            Theme.over(panel, surface.pressed()),
            colors.input(),
            colors.band(),
            colors.window(),
            Theme.segmentFill(colors.window(), button),
            colors.selection()))
        .withText(new Theme.TextColors(
            colors.text(),
            muted,
            base.text().disabled(),
            onButton,
            mix(colors.text(), muted, 0.5),
            base.text().onDisabledAccent()))
        .withBorder(new Theme.Borders(
            line,
            border.strong(),
            mix(panel, muted, 0.31),
            border.track(),
            border.divider(),
            border.trackOnAccent(),
            line,
            Theme.segmentEdge(colors.window(), button),
            mix(panel, line, 0.69),
            frame,
            frame))
        .withAccent(new Theme.Accent(
            button, mix(button, BLACK, 0.12), mix(button, BLACK, 0.24), alpha(edge, 0.25f), edge))
        .withStatus(new Theme.Status(
            base.status().danger(),
            base.status().warning(),
            base == Theme.DARK ? Palette.BLUE_743 : Palette.BLUE_391))
        .withCaption(new Theme.Caption(
            caption.closeHover(),
            caption.onClose(),
            caption.closePressed(),
            caption.height(),
            52,
            caption.button(),
            caption.glyph(),
            caption.glow(),
            caption.glowRadius()))
        .withGrid(new Theme.Grid(
            grid.rowHeight(),
            grid.minColumn(),
            grid.maxColumn(),
            grid.handle(),
            grid.mark(),
            colors.band(),
            panel,
            panel,
            colors.selection(),
            grid.selectedInactive(),
            edge,
            grid.cursorWidth()))
        .withCode(new Theme.Code(
            colors.keyword(),
            code.string(),
            code.number(),
            muted,
            code.operator(),
            code.line(),
            code.bracket(),
            code.match(),
            code.current(),
            code.occurrence(),
            code.block(),
            code.guide(),
            code.property(),
            code.note()));
  }
}
