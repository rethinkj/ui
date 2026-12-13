package com.rethinkj.ui.kit;

import static com.rethinkj.ui.Colors.BLACK;
import static com.rethinkj.ui.Colors.WHITE;
import static com.rethinkj.ui.Colors.alpha;
import static com.rethinkj.ui.Colors.mix;
import static com.rethinkj.ui.kit.Palette.*;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Context;
import com.rethinkj.ui.Scrollbars;
import com.rethinkj.ui.Shadow;
import com.rethinkj.ui.motion.Spring;
import com.rethinkj.ui.text.Font;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The values the kit's components read, named for what they are for rather than for how they look:
 * {@code text().muted()}, not "gray 500". Components take no color, size or spring of their own,
 * so a theme decides all of them.
 *
 * <p>A theme is immutable. {@link #DARK} and {@link #LIGHT} are a plain neutral default; an app
 * copies one and changes what it needs with the {@code with} methods:
 *
 * <pre>{@code
 * Theme violet = Theme.DARK.withAccent(Theme.Hue.VIOLET);
 * Theme brand = Theme.LIGHT.withAccent(new Theme.Accent(brand, brandHover, brandPressed));
 * }</pre>
 *
 * <p>The look is made of layers: the window's background ({@link Surfaces#window}), cards on it
 * ({@link Surfaces#panel}) lifted by {@link Elevation#card}, quiet bands inside a card such as a
 * tab bar, a grid's header and a footer ({@link Surfaces#band}), recessed fields ({@link
 * Surfaces#input}), buttons with a soft shadow ({@link Elevation#control}) and popups ({@link Surfaces#popup}).
 * Hairlines ({@link Borders#subtle}) edge cards and dividers ({@link Borders#divider}) separate
 * content. Radii go by
 * rank: cards {@link Radii#large}, controls {@link Radii#medium}, small parts {@link Radii#small}.
 * The full accent fills primary buttons and switches that are on. Its lighter {@link Accent#edge}
 * draws outlines, the focus ring and the active tab's line.
 *
 * <p>Components read the theme of {@link #CURRENT}, which the app provides from its state ({@link
 * com.rethinkj.ui.App#provide}). Focusable components draw their focus ring in {@code accent().edge()} of their
 * theme ({@link com.rethinkj.ui.El#focusRing(int)}); a primary button, whose fill is the accent,
 * draws it {@link Sizes#ringGap} away ({@link com.rethinkj.ui.El#focusRingGap}), so that the
 * surface behind the button lies between the two.
 *
 * <p>The scrollbars are core's {@link Scrollbars}, which any scroll area or list takes as they are:
 * {@code col().scroll().scrollbars(theme.scrollbars())}. Their thumbs stand out 3:1 from the
 * surfaces and the grid's rows they lie on.
 *
 * <p>Menus, tooltips and dialogs use the shadows of {@link #elevation}. Menus use a finer
 * border and a tint of the panel. Opt into translucent, blurred floating surfaces with
 * {@link #withMaterial(Material)}. By default, floating surfaces are opaque.
 *
 * <p>Colors are 0xAARRGGBB ({@link Colors}), sizes logical pixels. The default themes are written
 * with the colors of {@link Palette}.
 *
 * @param material translucent material for floating surfaces, or {@code null} for the default
 *     opaque look
 */
public record Theme(
    Surfaces surface,
    TextColors text,
    Borders border,
    Accent accent,
    Status status,
    Spacing space,
    Radii radius,
    Type type,
    Sizes size,
    Motion motion,
    Grid grid,
    Scrollbars scrollbars,
    Elevation elevation,
    Code code,
    Caption caption,
    Prose prose,
    Badges badge,
    Danger danger,
    Callouts callout,
    Diff diff,
    Lanes lanes,
    Chat chat,
    Series series,
    Material material,
    Chart chart) {

  /** A theme whose charts look as {@link Chart#DARK} or {@link Chart#LIGHT}. */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code,
      Caption caption,
      Prose prose,
      Badges badge,
      Danger danger,
      Callouts callout,
      Diff diff,
      Lanes lanes,
      Chat chat,
      Series series,
      Material material) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        lightness(surface.raised()) < 0.5 ? Chart.DARK : Chart.LIGHT);
  }

  /** A theme whose floating surfaces are opaque ({@code material == null}). */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code,
      Caption caption,
      Prose prose,
      Badges badge,
      Danger danger,
      Callouts callout,
      Diff diff,
      Lanes lanes,
      Chat chat,
      Series series) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        null);
  }

  /** A theme whose data series look as {@link Series#DARK} or {@link Series#LIGHT}. */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code,
      Caption caption,
      Prose prose,
      Badges badge,
      Danger danger,
      Callouts callout,
      Diff diff,
      Lanes lanes,
      Chat chat) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        lightness(surface.raised()) < 0.5 ? Series.DARK : Series.LIGHT);
  }

  /** A theme whose chat messages look as {@link Chat#DARK} or {@link Chat#LIGHT}. */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code,
      Caption caption,
      Prose prose,
      Badges badge,
      Danger danger,
      Callouts callout,
      Diff diff,
      Lanes lanes) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        lightness(surface.raised()) < 0.5 ? Chat.DARK : Chat.LIGHT);
  }

  /** A theme whose graph lanes look as {@link Lanes#DARK} or {@link Lanes#LIGHT}. */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code,
      Caption caption,
      Prose prose,
      Badges badge,
      Danger danger,
      Callouts callout,
      Diff diff) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lightness(surface.raised()) < 0.5 ? Lanes.DARK : Lanes.LIGHT);
  }

  /** A theme whose diff views look as {@link Diff#DARK} or {@link Diff#LIGHT}. */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code,
      Caption caption,
      Prose prose,
      Badges badge,
      Danger danger,
      Callouts callout) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        lightness(surface.raised()) < 0.5 ? Diff.DARK : Diff.LIGHT);
  }

  /** A theme whose callouts look as {@link Callouts#DARK} or {@link Callouts#LIGHT}. */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code,
      Caption caption,
      Prose prose,
      Badges badge,
      Danger danger) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        lightness(surface.raised()) < 0.5 ? Callouts.DARK : Callouts.LIGHT);
  }

  /** A theme whose destructive actions look as {@link Danger#DARK} or {@link Danger#LIGHT}. */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code,
      Caption caption,
      Prose prose,
      Badges badge) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        lightness(surface.raised()) < 0.5 ? Danger.DARK : Danger.LIGHT);
  }

  /**
   * A theme whose colors for code are {@link Code#DARK} on a dark raised surface and {@link
   * Code#LIGHT} on a light one, with {@link Caption#DARK} or {@link Caption#LIGHT} and {@link
   * Prose#DARK} or {@link Prose#LIGHT} by the same rule.
   */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        lightness(surface.raised()) < 0.5 ? Code.DARK : Code.LIGHT,
        lightness(surface.raised()) < 0.5 ? Caption.DARK : Caption.LIGHT);
  }

  /** A theme with the {@link Caption} and {@link Prose} of its lightness, as above. */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        lightness(surface.raised()) < 0.5 ? Caption.DARK : Caption.LIGHT);
  }

  /** A theme whose documents look as {@link Prose#DARK} or {@link Prose#LIGHT}, as above. */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code,
      Caption caption) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        lightness(surface.raised()) < 0.5 ? Prose.DARK : Prose.LIGHT);
  }

  /** A theme whose badges look as {@link Badges#DARK} or {@link Badges#LIGHT}, as above. */
  public Theme(
      Surfaces surface,
      TextColors text,
      Borders border,
      Accent accent,
      Status status,
      Spacing space,
      Radii radius,
      Type type,
      Sizes size,
      Motion motion,
      Grid grid,
      Scrollbars scrollbars,
      Elevation elevation,
      Code code,
      Caption caption,
      Prose prose) {
    this(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        lightness(surface.raised()) < 0.5 ? Badges.DARK : Badges.LIGHT);
  }

  /**
   * The colors of a {@link Badge} of one kind. A quiet pill uses {@code softText} on a tint of
   * the panel. A strong badge uses {@code strongText} on {@code strong}.
   *
   * @param soft translucent tint for the badge and its pointer feedback, with a contrast of
   *     1.08:1 or more on each surface and about 1.2:1 on a card in a dark theme
   * @param softText the quiet badge's text and icon, 4.5:1 on its fill over the surfaces, the
   *     grid's rows and its selection
   * @param strong opaque, the strong badge's fill
   * @param strongText the strong badge's text and icon, 4.5:1 on {@code strong}
   */
  public record Tone(int soft, int softText, int strong, int strongText) {}

  /**
   * How {@link Badge}s look: a {@link Tone} per kind and two heights.
   *
   * @param neutral types and properties, such as {@code bigint} or {@code NOT NULL}
   * @param accent what is chosen or stands out, such as a primary key
   * @param success what is well
   * @param warning what needs care
   * @param danger what failed or destroys
   * @param row the height of a badge in a row of a grid, a tree or a list, which it fits without
   *     changing the row's height
   * @param toolbar the height of a badge in a toolbar or a header, beside controls
   * @param text the badge's type, smaller than the body's
   * @param avatars the hues an {@link Avatar} picks from by name. The default palette and
   *     foreground give tinted avatars. Changing either uses these colors as solid fills.
   * @param onAvatar the color for initials and icons on the solid fills, 4.5:1 on each
   */
  public record Badges(
      Tone neutral,
      Tone accent,
      Tone success,
      Tone warning,
      Tone danger,
      float row,
      float toolbar,
      TextStyle text,
      List<Integer> avatars,
      int onAvatar) {

    public Badges {
      if (avatars.isEmpty()) {
        throw new IllegalArgumentException("at least one color for avatars");
      }
      avatars = List.copyOf(avatars);
    }

    private static final TextStyle TEXT = new TextStyle(Font::sansMedium, 12);
    private static final List<Integer> AVATARS = List.of(
        BLUE_490,
        VIOLET_478,
        PURPLE_490,
        PINK_491,
        RED_493,
        ORANGE_488,
        AMBER_491,
        GREEN_492,
        TEAL_490);

    /** For dark surfaces. */
    public static final Badges DARK = new Badges(
        new Tone(alpha(WHITE, 0.01f), GRAY_853, GRAY_395, WHITE),
        new Tone(alpha(BLUE_496, 0.07f), BLUE_782, BLUE_496, WHITE),
        new Tone(alpha(GREEN_735, 0.03f), GREEN_826, GREEN_452, WHITE),
        new Tone(alpha(AMBER_745, 0.03f), AMBER_835, AMBER_745, GRAY_108),
        new Tone(alpha(RED_649, 0.035f), RED_803, RED_457, WHITE),
        18,
        22,
        TEXT,
        AVATARS,
        WHITE);

    /** For light surfaces. */
    public static final Badges LIGHT = new Badges(
        new Tone(alpha(GRAY_407, 0.1f), GRAY_314, GRAY_407, WHITE),
        new Tone(alpha(BLUE_447, 0.12f), BLUE_366, BLUE_447, WHITE),
        new Tone(alpha(GREEN_389, 0.13f), GREEN_333, GREEN_389, WHITE),
        new Tone(alpha(AMBER_622, 0.17f), AMBER_327, AMBER_735, GRAY_108),
        new Tone(alpha(RED_395, 0.12f), RED_345, RED_395, WHITE),
        18,
        22,
        TEXT,
        AVATARS,
        WHITE);
  }

  /**
   * The colors of a {@link Callout} of one kind. The tinted variant takes its surface and
   * circular icon surround from this tone. The neutral variant uses the badge on its own surface.
   *
   * @param fill opaque, the base tint for the callout and its matching tooltip
   * @param border opaque, the icon ring for a custom tone and the border of a custom tooltip
   * @param mark the icon's color, 3:1 on {@code fill} and on {@code badge}
   * @param badge opaque, the neutral callout's icon badge fill
   * @param badgeBorder opaque, the neutral callout's icon badge hairline border
   */
  public record CalloutTone(int fill, int border, int mark, int badge, int badgeBorder) {}

  /**
   * The {@link Callout.Variant#TINTED} callout has a soft tint and a ring around its icon.
   * The {@link Callout.Variant#NEUTRAL} callout draws a quiet neutral surface ({@code surface}
   * inside {@code surfaceBorder}) with the icon in a tinted badge ({@link CalloutTone#badge} and
   * {@link CalloutTone#badgeBorder}). The built-in tints are mixed so primary text, body text,
   * prose links and inline code keep 4.5:1, icons and focus rings keep 3:1, and secondary
   * buttons keep their outline. {@code info} uses the theme's blue and stays the same when the
   * accent changes ({@link #withAccent}).
   *
   * @param info something to know
   * @param warning something that needs attention
   * @param danger a failure
   * @param success something that went well
   * @param text the text below the title in a tinted callout, 4.5:1 on every fill and on inline
   *     code over it; the title is the primary text
   * @param surface opaque, the fill of a neutral callout
   * @param surfaceBorder opaque, the hairline border of a neutral callout
   */
  public record Callouts(
      CalloutTone info,
      CalloutTone warning,
      CalloutTone danger,
      CalloutTone success,
      int text,
      int surface,
      int surfaceBorder) {

    /** For dark surfaces. */
    public static final Callouts DARK = new Callouts(
        tone(
            Colors.over(GRAY_083, alpha(BLUE_447, 0.035f)),
            Colors.over(GRAY_083, alpha(BLUE_694, 0.16f)),
            BLUE_694,
            Colors.over(GRAY_099, alpha(BLUE_496, 0.12f)),
            0.14f),
        tone(
            Colors.over(GRAY_083, alpha(AMBER_384, 0.045f)),
            Colors.over(GRAY_083, alpha(AMBER_745, 0.16f)),
            AMBER_745,
            Colors.over(GRAY_099, alpha(AMBER_745, 0.08f)),
            0.14f),
        tone(
            Colors.over(GRAY_083, alpha(RED_395, 0.045f)),
            Colors.over(GRAY_083, alpha(RED_649, 0.16f)),
            RED_649,
            Colors.over(GRAY_099, alpha(RED_649, 0.09f)),
            0.14f),
        tone(
            Colors.over(GRAY_083, alpha(GREEN_389, 0.05f)),
            Colors.over(GRAY_083, alpha(GREEN_735, 0.16f)),
            GREEN_735,
            Colors.over(GRAY_099, alpha(GREEN_735, 0.08f)),
            0.14f),
        GRAY_747,
        GRAY_099,
        GRAY_157);

    /** For light surfaces. */
    public static final Callouts LIGHT = new Callouts(
        tone(
            Colors.over(WHITE, alpha(BLUE_447, 0.09f)),
            Colors.over(WHITE, alpha(BLUE_447, 0.28f)),
            BLUE_447,
            Colors.over(WHITE, alpha(BLUE_447, 0.12f)),
            0.18f),
        tone(
            Colors.over(WHITE, alpha(AMBER_622, 0.13f)),
            Colors.over(WHITE, alpha(AMBER_622, 0.38f)),
            AMBER_384,
            Colors.over(WHITE, alpha(AMBER_622, 0.16f)),
            0.18f),
        tone(
            Colors.over(WHITE, alpha(RED_395, 0.09f)),
            Colors.over(WHITE, alpha(RED_395, 0.28f)),
            RED_395,
            Colors.over(WHITE, alpha(RED_395, 0.11f)),
            0.18f),
        tone(
            Colors.over(WHITE, alpha(GREEN_389, 0.10f)),
            Colors.over(WHITE, alpha(GREEN_389, 0.30f)),
            GREEN_389,
            Colors.over(WHITE, alpha(GREEN_389, 0.12f)),
            0.18f),
        GRAY_375,
        WHITE,
        GRAY_883);

    private static CalloutTone tone(
        int fill, int border, int mark, int badge, float badgeBorderAlpha) {
      return new CalloutTone(
          fill, border, mark, badge, Colors.over(badge, alpha(mark, badgeBorderAlpha)));
    }

    /** The tone of a kind. */
    public CalloutTone of(Callout.Kind kind) {
      return switch (kind) {
        case INFO -> info;
        case WARNING -> warning;
        case DANGER -> danger;
        case SUCCESS -> success;
      };
    }
  }

  /**
   * Translucent tints for diff views ({@code DiffView}) laid over the editor's raised surface:
   * calm line backgrounds for added, removed and modified lines, stronger tints of the same hue
   * behind changed words inside modified lines, and a neutral filler fill for alignment blocks.
   * Primary text and every syntax token of {@link Code} keep 4.5:1 contrast on each line tint and
   * on each word tint laid over its line tint.
   *
   * @param added translucent, behind added lines
   * @param addedWord translucent, laid over {@code added} behind changed words in added lines
   * @param removed translucent, behind removed lines
   * @param removedWord translucent, laid over {@code removed} behind changed words in removed lines
   * @param modified translucent, behind modified lines
   * @param modifiedWord translucent, laid over {@code modified} behind changed words in modified
   *     lines
   * @param filler translucent, for alignment filler blocks where the other side has extra lines
   */
  public record Diff(
      int added,
      int addedWord,
      int removed,
      int removedWord,
      int modified,
      int modifiedWord,
      int filler) {

    /** For dark surfaces. */
    public static final Diff DARK = new Diff(
        alpha(GREEN_492, 0.07f),
        alpha(GREEN_492, 0.18f),
        alpha(RED_493, 0.06f),
        alpha(RED_493, 0.16f),
        alpha(BLUE_496, 0.05f),
        alpha(BLUE_496, 0.14f),
        alpha(GRAY_298, 0.20f));

    /** For light surfaces. */
    public static final Diff LIGHT = new Diff(
        alpha(GREEN_823, 0.35f),
        alpha(GREEN_823, 0.6f),
        alpha(RED_803, 0.35f),
        alpha(RED_803, 0.6f),
        alpha(BLUE_918, 0.8f),
        alpha(BLUE_782, 0.5f),
        alpha(GRAY_773, 0.22f));
  }

  /**
   * The colors of parallel lanes, such as branches in a commit graph, indexed modulo the list's
   * size. Each color stands out 3:1 or more from the window, the panel and a selected row in both
   * default themes.
   *
   * @param colors opaque lane colors in order, at least one
   */
  public record Lanes(List<Integer> colors) {

    public Lanes {
      if (colors.isEmpty()) {
        throw new IllegalArgumentException("at least one lane color");
      }
      colors = List.copyOf(colors);
    }

    /** For dark surfaces. */
    public static final Lanes DARK = new Lanes(List.of(
        BLUE_694, VIOLET_700, TEAL_700, PINK_702, AMBER_745, GREEN_702, PURPLE_702, ORANGE_702));

    /** For light surfaces. */
    public static final Lanes LIGHT = new Lanes(List.of(
        BLUE_447, VIOLET_478, TEAL_490, PINK_491, AMBER_491, GREEN_492, PURPLE_490, ORANGE_488));
  }

  /**
   * How {@link com.rethinkj.ui.kit.Chat} messages look: the fill of a user message's bubble and
   * the largest share of the message's width it may take before wrapping.
   *
   * @param bubble opaque fill of a user message's bubble, on which primary, muted and selected
   *     text keep 4.5:1 contrast
   * @param bubbleWidth maximum fraction of the message's width a user bubble takes, in {@code (0,
   *     1]}
   */
  public record Chat(int bubble, float bubbleWidth) {

    public Chat {
      if (!(bubbleWidth > 0 && bubbleWidth <= 1)) {
        throw new IllegalArgumentException("bubble width must be in (0, 1]: " + bubbleWidth);
      }
    }

    /** For dark surfaces. */
    public static final Chat DARK = new Chat(GRAY_157, 0.8f);

    /** For light surfaces. */
    public static final Chat LIGHT = new Chat(GRAY_968, 0.8f);
  }

  /**
   * Muted colors for data series, such as segments of a {@link Meter} or lines of a chart, indexed
   * modulo the list's size ({@link #color(int)}). {@code text} keeps 4.5:1 contrast on each fill.
   *
   * @param colors opaque series fills in order, at least one
   * @param text opaque, the text drawn on the series fills, 4.5:1 on each
   */
  public record Series(List<Integer> colors, int text) {

    public Series {
      if (colors.isEmpty()) {
        throw new IllegalArgumentException("at least one series color");
      }
      colors = List.copyOf(colors);
    }

    /** For dark surfaces. */
    public static final Series DARK =
        new Series(List.of(GRAY_451, RED_370, TEAL_431, VIOLET_389), WHITE);

    /** For light surfaces. */
    public static final Series LIGHT =
        new Series(List.of(GRAY_414, RED_444, TEAL_480, VIOLET_438), WHITE);

    /** The fill at {@code index}, wrapped modulo the list's size. */
    public int color(int index) {
      return colors.get(Math.floorMod(index, colors.size()));
    }
  }

  /**
   * The colors of a chart, such as a {@link BarChart}'s bars and {@link LineChart}'s lines and areas.
   * Series {@code i} takes {@link #color(int) color(i)}, wrapped modulo the list's size. Each color
   * stands out 3:1 or more from the window, the panel and the raised surface in both default
   * themes, and neighbors in the list tell apart in color, also for the common forms of color
   * blindness.
   *
   * @param colors opaque series colors in order, at least one
   * @param area the opacity of an area filled in a series color, such as under a line, in {@code
   *     [0, 1]}
   */
  public record Chart(List<Integer> colors, float area) {

    public Chart {
      if (colors.isEmpty()) {
        throw new IllegalArgumentException("at least one chart color");
      }
      if (!(area >= 0 && area <= 1)) {
        throw new IllegalArgumentException("area must be in [0, 1]: " + area);
      }
      colors = List.copyOf(colors);
    }

    /** For dark surfaces. */
    public static final Chart DARK =
        new Chart(List.of(BLUE_619, ORANGE_621, TEAL_616, VIOLET_616, GREEN_648, PINK_608), 0.22f);

    /** For light surfaces. */
    public static final Chart LIGHT =
        new Chart(List.of(BLUE_496, ORANGE_522, TEAL_512, VIOLET_474, GREEN_518, PINK_488), 0.16f);

    /** The color of series {@code index}, wrapped modulo the list's size. */
    public int color(int index) {
      return colors.get(Math.floorMod(index, colors.size()));
    }
  }

  /**
   * Optional translucent material for floating surfaces (menus, popovers, command palettes, toasts
   * and other popups): a tinted fill over a blurred backdrop, edged by a translucent hairline, with
   * a translucent list highlight so highlighted rows stay tinted over the glass. Pass to {@link
   * #withMaterial(Material)}; {@code null} keeps the default opaque look.
   *
   * @param tint the translucent fill of floating surfaces
   * @param edge their hairline border
   * @param highlight the translucent mark of the highlighted entry in their lists
   * @param blur the radius of their backdrop blur ({@link com.rethinkj.ui.El#backdropBlur})
   */
  public record Material(int tint, int edge, int highlight, float blur) {

    /** For dark themes: popup surface at 94 % opacity with a 16 px backdrop blur. */
    public static final Material DARK =
        new Material(alpha(GRAY_157, 0.94f), alpha(WHITE, 0.10f), alpha(WHITE, 0.02f), 16);

    /** For light themes: popup surface at 76 % opacity with a 24 px backdrop blur. */
    public static final Material LIGHT =
        new Material(alpha(WHITE, 0.76f), alpha(BLACK, 0.10f), alpha(GRAY_773, 0.57f), 24);
  }

  /**
   * How a document looks that {@link Markdown} shows, on a card ({@link Surfaces#panel}): its
   * type, the colors of links, inline code and quotes, and how wide its text runs. Spaces between
   * blocks come from {@link Spacing}, code blocks from the raised surface and the subtle border.
   *
   * @param body paragraphs, lists, quotes, tables and {@link com.rethinkj.ui.kit.Chat#composer}
   * @param headings the headings of levels 1 to 6, in this order
   * @param emphasis emphasized ({@code *italic*}) text
   * @param strong strong ({@code **bold**}) text in body copy
   * @param strongEmphasis text that is both strong and emphasized ({@code ***bold italic***})
   * @param headingStrong strong text inside a heading or the header row of a table
   * @param tableHeader the header row of a table
   * @param mono code blocks, definition terms and inline code (inline code keeps the surrounding
   *     text's size and takes only this style's font)
   * @param monoStrong inline code inside strong text, a heading or a table header
   * @param link the text of links, 4.5:1 on the panel and on {@code code}
   * @param code translucent, behind inline code, laid over the panel
   * @param quote the line along the left of a quote
   * @param measure the widest the column of blocks runs, for lines that stay easy to read
   */
  public record Prose(
      TextStyle body,
      List<TextStyle> headings,
      Supplier<Font> emphasis,
      Supplier<Font> strong,
      Supplier<Font> strongEmphasis,
      Supplier<Font> headingStrong,
      Supplier<Font> tableHeader,
      TextStyle mono,
      Supplier<Font> monoStrong,
      int link,
      int code,
      int quote,
      float measure) {

    public Prose {
      Objects.requireNonNull(body, "body");
      Objects.requireNonNull(headings, "headings");
      if (headings.size() != 6) {
        throw new IllegalArgumentException("a style for each of the six levels of headings");
      }
      headings = List.copyOf(headings);
      Objects.requireNonNull(emphasis, "emphasis");
      Objects.requireNonNull(strong, "strong");
      Objects.requireNonNull(strongEmphasis, "strongEmphasis");
      Objects.requireNonNull(headingStrong, "headingStrong");
      Objects.requireNonNull(tableHeader, "tableHeader");
      Objects.requireNonNull(mono, "mono");
      Objects.requireNonNull(monoStrong, "monoStrong");
    }

    private static final TextStyle BODY = new TextStyle(Font::sans, 14);
    private static final List<TextStyle> HEADINGS = List.of(
        new TextStyle(Font::sansSemibold, 26), new TextStyle(Font::sansSemibold, 20),
        new TextStyle(Font::sansSemibold, 17), new TextStyle(Font::sansSemibold, 15),
        new TextStyle(Font::sansSemibold, 14), new TextStyle(Font::sansSemibold, 13));
    private static final TextStyle MONO = new TextStyle(Font::mono, 12);

    /** For a dark panel. */
    public static final Prose DARK = new Prose(
        BODY,
        HEADINGS,
        Font::sansItalic,
        Font::sansSemibold,
        Font::sansBoldItalic,
        Font::sansBold,
        Font::sansMedium,
        MONO,
        Font::monoBold,
        BLUE_694,
        alpha(WHITE, 0.024f),
        GRAY_311,
        720);

    /** For a light panel. */
    public static final Prose LIGHT = new Prose(
        BODY,
        HEADINGS,
        Font::sansItalic,
        Font::sansSemibold,
        Font::sansBoldItalic,
        Font::sansBold,
        Font::sansMedium,
        MONO,
        Font::monoBold,
        BLUE_403,
        alpha(BLACK, 0.08f),
        GRAY_805,
        720);
  }

  /**
   * Whether a color is light, from 0 to 1: the luma of its sRGB values as they are, not in linear
   * light, which is all the shorter constructors need to tell a dark theme's color from a light
   * one's.
   */
  private static double lightness(int argb) {
    return (0.2126 * Colors.red(argb) + 0.7152 * Colors.green(argb) + 0.0722 * Colors.blue(argb))
        / 255;
  }

  /**
   * The colors of code in an editor ({@code CodeEditor} and the language modules' highlighters):
   * text colors for the kinds of token, each 4.5:1 on the field's raised surface, also hovered and
   * on the caret's line, and translucent backgrounds laid over that surface.
   *
   * @param keyword words of the language, such as {@code SELECT}
   * @param string literal strings
   * @param number literal numbers
   * @param comment comments
   * @param operator operators, brackets and punctuation
   * @param line translucent, behind the line of the caret, and the selection a find keeps to
   * @param bracket translucent, behind the bracket at the caret and the one that matches it
   * @param match translucent, behind each match of a find ({@link Find})
   * @param current translucent, behind the current match of a find, stronger than {@code match}
   * @param occurrence translucent, behind the other occurrences of the word at the caret
   * @param block translucent, over the gutter's band on the lines of a block the app marks
   *     ({@code CodeEditor.State.block}), such as the statement that would run, beside a line in
   *     the accent's edge; it stays blue with another accent
   * @param guide the thin lines at each step of indentation in the white space that starts a line
   * @param property the names of an object's members, such as the keys of JSON
   * @param note translucent, behind whole lines of a {@code CodeEditor.Highlight.Tone.NOTE}
   *     highlight, distinct from occurrences, find matches and diff tints
   */
  public record Code(
      int keyword,
      int string,
      int number,
      int comment,
      int operator,
      int line,
      int bracket,
      int match,
      int current,
      int occurrence,
      int block,
      int guide,
      int property,
      int note) {

    /** For dark surfaces. */
    public static final Code DARK = new Code(
        VIOLET_782,
        GREEN_823,
        ORANGE_806,
        GRAY_747,
        CYAN_843,
        alpha(WHITE, 0.016f),
        alpha(WHITE, 0.047f),
        alpha(AMBER_323, 0.376f),
        alpha(AMBER_467, 0.267f),
        alpha(WHITE, 0.03f),
        alpha(BLUE_496, 0.05f),
        alpha(WHITE, 0.02f),
        BLUE_782,
        alpha(VIOLET_478, 0.10f));

    /** For light surfaces. */
    public static final Code LIGHT = new Code(
        VIOLET_362,
        GREEN_378,
        ORANGE_380,
        GRAY_386,
        CYAN_363,
        alpha(BLACK, 0.063f),
        alpha(BLACK, 0.15f),
        alpha(AMBER_768, 0.25f),
        alpha(AMBER_720, 0.38f),
        alpha(BLACK, 0.11f),
        alpha(BLUE_447, 0.22f),
        alpha(BLACK, 0.25f),
        BLUE_366,
        alpha(VIOLET_782, 0.35f));

    /**
     * The colors of code with the note tint of {@link #DARK} where the caret's line is light on
     * dark, else of {@link #LIGHT}.
     */
    public Code(
        int keyword,
        int string,
        int number,
        int comment,
        int operator,
        int line,
        int bracket,
        int match,
        int current,
        int occurrence,
        int block,
        int guide,
        int property) {
      this(
          keyword,
          string,
          number,
          comment,
          operator,
          line,
          bracket,
          match,
          current,
          occurrence,
          block,
          guide,
          property,
          alpha(line, 1) == WHITE ? DARK.note : LIGHT.note);
    }

    /**
     * The colors of code with members' names in the color of strings, which they are in JSON, so
     * that they read on whatever surface the strings do.
     */
    public Code(
        int keyword,
        int string,
        int number,
        int comment,
        int operator,
        int line,
        int bracket,
        int match,
        int current,
        int occurrence,
        int block,
        int guide) {
      this(
          keyword,
          string,
          number,
          comment,
          operator,
          line,
          bracket,
          match,
          current,
          occurrence,
          block,
          guide,
          string);
    }

    /**
     * The colors of code with the tint of a marked block and the guides of {@link #DARK} where the
     * caret's line is light on dark, else of {@link #LIGHT}, and members' names in the color of
     * strings.
     */
    public Code(
        int keyword,
        int string,
        int number,
        int comment,
        int operator,
        int line,
        int bracket,
        int match,
        int current,
        int occurrence) {
      this(
          keyword,
          string,
          number,
          comment,
          operator,
          line,
          bracket,
          match,
          current,
          occurrence,
          alpha(line, 1) == WHITE ? DARK.block : LIGHT.block,
          alpha(line, 1) == WHITE ? DARK.guide : LIGHT.guide);
    }

    /**
     * The colors of code with the backgrounds of a find, of a word's occurrences, the tint of a
     * marked block and the guides of {@link #DARK} where the caret's line is light on dark, else of
     * {@link #LIGHT}, and members' names in the color of strings.
     */
    public Code(
        int keyword, int string, int number, int comment, int operator, int line, int bracket) {
      this(
          keyword,
          string,
          number,
          comment,
          operator,
          line,
          bracket,
          alpha(line, 1) == WHITE ? DARK.match : LIGHT.match,
          alpha(line, 1) == WHITE ? DARK.current : LIGHT.current,
          alpha(line, 1) == WHITE ? DARK.occurrence : LIGHT.occurrence);
    }
  }

  /**
   * Background layers, from the bottom up, and the overlays that a control lays over its
   * background while the pointer is over it or it is pressed.
   *
   * @param window behind everything: the page the cards lie on, and the title bar
   * @param panel a card or a sidebar on the window
   * @param raised the surface of a dialog and the base for raised controls
   * @param band a quiet band inside a card: a tab bar, a footer, the header of a grid
   * @param hover translucent, over a control's background while the pointer is over it
   * @param pressed translucent, over a control's background while it is pressed
   * @param scrim translucent, over the whole window under a modal dialog
   * @param popup a palette, a popover, a custom tooltip or a toast, above everything else
   * @param highlight opaque, the item of a popup's list under the pointer or the keys: a neutral
   *     tone apart from the accent's tint, which marks a selection
   * @param input the recessed surface of an editable field or select
   * @param inputHover that surface under the pointer
   * @param segmentTrack the track behind the options of a segmented control
   * @param segment the chosen option
   * @param navigation the current page in a navigation list without keyboard focus
   */
  public record Surfaces(
      int window,
      int panel,
      int raised,
      int band,
      int hover,
      int pressed,
      int scrim,
      int popup,
      int highlight,
      int input,
      int inputHover,
      int segmentTrack,
      int segment,
      int navigation) {

    private Surfaces withSegment(int fill) {
      return new Surfaces(
          window,
          panel,
          raised,
          band,
          hover,
          pressed,
          scrim,
          popup,
          highlight,
          input,
          inputHover,
          segmentTrack,
          fill,
          navigation);
    }

    /** Surfaces with raised inputs and segments, and a neutral current page. */
    public Surfaces(
        int window,
        int panel,
        int raised,
        int band,
        int hover,
        int pressed,
        int scrim,
        int popup,
        int highlight) {
      this(
          window,
          panel,
          raised,
          band,
          hover,
          pressed,
          scrim,
          popup,
          highlight,
          raised,
          over(raised, hover),
          band,
          raised,
          over(panel, pressed));
    }

    /** Surfaces whose popups are raised and highlight an item with the pressed overlay. */
    public Surfaces(
        int window, int panel, int raised, int band, int hover, int pressed, int scrim) {
      this(window, panel, raised, band, hover, pressed, scrim, raised, over(raised, pressed));
    }
  }

  /**
   * @param primary most text
   * @param muted secondary text: hints, captions, values beside their names
   * @param disabled the text of a control that cannot be used now
   * @param onAccent text and marks on the accent color
   * @param label a field's label, a step back from its value
   * @param onDisabledAccent the text of a disabled primary button
   */
  public record TextColors(
      int primary, int muted, int disabled, int onAccent, int label, int onDisabledAccent) {
    /** Text colors with primary field labels and one disabled text color. */
    public TextColors(int primary, int muted, int disabled, int onAccent) {
      this(primary, muted, disabled, onAccent, primary, disabled);
    }
  }

  /**
   * @param subtle the edges of cards and disabled fields, menu separators and lines between group rows
   * @param strong the edge of a checkbox or radio button that is off
   * @param control opaque, the edge of controls that their text names, the sides of a secondary
   *     button with different top and bottom colors, and the edge of popovers and dialogs. Also
   *     the fill of a {@link Meter}'s track and the base color for a {@link Progress} bar's track
   * @param track translucent, a faint line that keeps one contrast on every surface, band and
   *     selection it lies on: a {@link Progress#spinner}'s ring
   * @param divider a plain {@link Divider} and the hairline under a tab bar, above a card's
   *     footer and between a split's parts. It has at least 1.2:1 contrast on every surface,
   *     stronger than {@code subtle}, which a raised surface would almost hide
   * @param trackOnAccent translucent, a spinner's ring on a primary button's fill, the accent's or
   *     a dangerous one's, from which the arc in the button's text color stands out 3:1
   * @param input the frame of an input or select at rest
   * @param segment the edge of a selected segment
   * @param row the line between data rows
   * @param top the upper edge of a secondary button, or the whole frame when equal to {@code bottom}
   * @param bottom its lower edge
   */
  public record Borders(
      int subtle,
      int strong,
      int control,
      int track,
      int divider,
      int trackOnAccent,
      int input,
      int segment,
      int row,
      int top,
      int bottom) {

    private Borders withSegment(int edge) {
      return new Borders(
          subtle, strong, control, track, divider, trackOnAccent, input, edge, row, top, bottom);
    }

    /** Borders with uniform button and field frames, and subtle segment edges and row lines. */
    public Borders(int subtle, int strong, int control, int track, int divider, int trackOnAccent) {
      this(
          subtle,
          strong,
          control,
          track,
          divider,
          trackOnAccent,
          control,
          subtle,
          subtle,
          control,
          control);
    }

    /** Borders whose track on the accent is white at 12 %, for white text on the accent. */
    public Borders(int subtle, int strong, int control, int track, int divider) {
      this(subtle, strong, control, track, divider, alpha(WHITE, 0.12f));
    }

    /** Borders whose dividers are {@code subtle}. */
    public Borders(int subtle, int strong, int control, int track) {
      this(subtle, strong, control, track, subtle);
    }

    /** Borders whose track is {@code strong} at 35 % in a dark theme, 40 % in a light one. */
    public Borders(int subtle, int strong, int control) {
      this(subtle, strong, control, alpha(strong, lightness(subtle) < 0.5 ? 0.35f : 0.4f));
    }
  }

  /** A copy of a line {@code dx} to its right: a sharp shadow, as a tree's guide of a level. */
  static Shadow lineCopy(float dx, int color) {
    return new Shadow(dx, 0, 0, 0, color);
  }

  /**
   * The color of the main action and of what is on, with its hover and pressed variants.
   *
   * @param selection translucent, behind selected text
   * @param edge the accent's lighter tone for lines and outlines: the focus ring, the active tab's
   *     line, the edge of a selected card, the mark of a navigation list's selected item; it
   *     stands out 3:1 from the surfaces and the grid's selection, which the full accent does not
   *     on a dark surface
   * @param edgeMuted translucent, a quieter {@code edge} for the active tab's line in a tab group
   *     that is not the active one ({@link Tabs.Options#active})
   */
  public record Accent(int color, int hover, int pressed, int selection, int edge, int edgeMuted) {

    /** An accent whose muted edge is {@code edge} translucent for its lightness. */
    public Accent(int color, int hover, int pressed, int selection, int edge) {
      this(
          color,
          hover,
          pressed,
          selection,
          edge,
          alpha(edge, lightness(edge) > 0.5 ? 0.18f : 0.45f));
    }

    /** An accent whose selection is its color at 40 % opacity and whose edge is its color. */
    public Accent(int color, int hover, int pressed) {
      this(color, hover, pressed, alpha(color, 0.4f), color);
    }
  }

  /**
   * A hue an app chooses its accent from instead of writing the accent's colors: {@code
   * theme.withAccent(Theme.Hue.VIOLET)} takes the {@link Accent} of this hue made for the theme's
   * lightness, {@link #dark()} or {@link #light()}. Each holds the rules of the default themes in
   * both of them (white text 4.5:1 on the accent, its hover and pressed; the accent 3:1 on cards
   * and controls; the edge 3:1 on every surface, the grid's selection and a progress bar's track;
   * hover and pressed each darker by 2 L* or more), which {@code ThemeTest} checks.
   *
   * <p>{@link #BLUE} is the default themes' accent. The others are made by one rule: in a dark
   * theme the accent is the hue's fill of {@link Palette} at about L* 49 (an {@link Avatar}'s
   * base color), hover and pressed that color with 12 % and 24 % less light ({@link Colors#mix} with
   * black, which keeps the hue), the selection the accent at 40 %, and the edge the hue's tone at
   * L* 70; in a light theme the accent is the dark one with 25 % less light and its own edge, hover
   * and pressed as before, the selection at 35 %, as the default's.
   *
   * <p>The grid's selection, links, the tint of a changed cell and badges keep their own colors.
   */
  public enum Hue {
    BLUE(
        new Accent(
            BLUE_496, BLUE_469, BLUE_430, alpha(BLUE_496, 0.4f), BLUE_694, alpha(BLUE_694, 0.18f)),
        new Accent(
            BLUE_447,
            BLUE_391,
            BLUE_335,
            alpha(BLUE_447, 0.35f),
            BLUE_447,
            alpha(BLUE_447, 0.45f))),
    VIOLET(VIOLET_478, VIOLET_700),
    PURPLE(PURPLE_490, PURPLE_702),
    PINK(PINK_491, PINK_702),
    RED(RED_493, RED_702),
    ORANGE(ORANGE_488, ORANGE_702),
    AMBER(AMBER_491, AMBER_701),
    GREEN(GREEN_492, GREEN_702),
    TEAL(TEAL_490, TEAL_700),
    GRAY(GRAY_477, GRAY_700);

    private final Accent dark;
    private final Accent light;

    Hue(Accent dark, Accent light) {
      this.dark = dark;
      this.light = light;
    }

    Hue(int fill, int edge) {
      this(
          new Accent(
              fill,
              mix(fill, BLACK, 0.12),
              mix(fill, BLACK, 0.24),
              alpha(fill, 0.4f),
              edge,
              alpha(edge, 0.18f)),
          light(mix(fill, BLACK, 0.25)));
    }

    private static Accent light(int fill) {
      return new Accent(
          fill,
          mix(fill, BLACK, 0.12),
          mix(fill, BLACK, 0.24),
          alpha(fill, 0.35f),
          fill,
          alpha(fill, 0.45f));
    }

    /** The accent of this hue for a dark theme. */
    public Accent dark() {
      return dark;
    }

    /** The accent of this hue for a light theme. */
    public Accent light() {
      return light;
    }
  }

  /**
   * The colors of a button whose action destroys something ({@link Button.Tone#DANGER}), in each
   * of its variants: a primary one is {@code onColor} on {@code color}, a secondary one {@code
   * text} on the raised surface inside {@code edge}, a ghost one {@code text} alone. The defaults
   * are {@link Hue#RED}'s accent of the theme's lightness, so the same rules hold: {@code onColor}
   * 4.5:1 on {@code color}, {@code hover} and {@code pressed}, each darker by 2 L* or more.
   *
   * @param text the text and icon of a secondary or ghost button, 4.5:1 on the surfaces and their
   *     hover and pressed overlays
   * @param edge a secondary button's edge, 3:1 on the surfaces
   * @param ring the focus ring of such a button, 3:1 on the surfaces; a primary one draws it
   *     {@link Sizes#ringGap} away, as with the accent
   * @param disabled the fill of a primary one that is off: a pale tint of {@code color}, so that it
   *     still reads as the main action
   */
  public record Danger(
      int color, int hover, int pressed, int onColor, int text, int edge, int ring, int disabled) {

    /** Colors whose primary button, off, is filled with {@code color} at 40 % opacity. */
    public Danger(int color, int hover, int pressed, int onColor, int text, int edge, int ring) {
      this(color, hover, pressed, onColor, text, edge, ring, alpha(color, 0.4f));
    }

    /** For dark surfaces. */
    public static final Danger DARK = of(Hue.RED.dark(), RED_649);

    /** For light surfaces. */
    public static final Danger LIGHT = of(Hue.RED.light(), RED_377);

    /** From an accent: its fills, white on them, its edge for edge and ring, its selection off. */
    private static Danger of(Accent red, int text) {
      return new Danger(
          red.color(),
          red.hover(),
          red.pressed(),
          WHITE,
          text,
          red.edge(),
          red.edge(),
          red.selection());
    }
  }

  /** Colors of text and marks that report a state. */
  public record Status(int danger, int warning, int success) {}

  /** Steps of space between and inside elements. */
  public record Spacing(float xs, float s, float m, float l, float xl, float xxl) {}

  /**
   * @param small small controls, such as a checkbox
   * @param medium buttons
   * @param large panels and cards
   */
  public record Radii(float small, float medium, float large) {}

  /**
   * A font and its size. The font is supplied when text is built, so that a theme can be made
   * and read without loading FreeType and HarfBuzz.
   */
  public record TextStyle(Supplier<Font> font, float size) {}

  /**
   * The type scale, from a stat figure and a page's title down to code. Headings come in four
   * styles: {@code title} over a page, {@code dialog} over a dialog, {@code section} over a section
   * of a page, {@code heading} over a card. Titles, headings and stat figures are semibold, strong
   * text medium.
   *
   * @param body the text of the interface and of controls
   * @param mono code, identifiers and values that line up
   * @param heading titles of cards, in a card's header and its toolbar
   * @param title the title of a page, such as a page of settings
   * @param strong the body's size in a heavier weight: the titles of a grid's columns and the text
   *     of buttons
   * @param dialog the title of a dialog
   * @param small secondary text that stands beside what it is about and gives way to it: the
   *     details of a status bar, the kind of a completion, the count of a find bar; the regular
   *     weight, so that it recedes, where a badge's text is medium to hold on its fill
   * @param section the heading of a section of a page
   * @param stat a large figure that leads a stat or quota card
   * @param icons the font of an {@link Icon}'s {@link Symbol}s, sized to {@link Sizes#icon} or the
   *     size the view gives
   * @param count the font of the count an {@link AppIcon#count} draws, sized to the image
   * @param group the heading over a group of form fields
   */
  public record Type(
      TextStyle body,
      TextStyle mono,
      TextStyle heading,
      TextStyle title,
      TextStyle strong,
      TextStyle dialog,
      TextStyle small,
      TextStyle section,
      TextStyle stat,
      Supplier<Font> icons,
      Supplier<Font> count,
      TextStyle group) {
    /** A type scale whose form groups use strong text. */
    public Type(
        TextStyle body,
        TextStyle mono,
        TextStyle heading,
        TextStyle title,
        TextStyle strong,
        TextStyle dialog,
        TextStyle small,
        TextStyle section,
        TextStyle stat,
        Supplier<Font> icons,
        Supplier<Font> count) {
      this(body, mono, heading, title, strong, dialog, small, section, stat, icons, count, strong);
    }
  }

  /**
   * @param control the height of a button and a text field
   * @param checkbox the side of a checkbox's box and of a tab's close button
   * @param switchWidth the width of a toggle's track
   * @param switchHeight the height of a toggle's track
   * @param stroke the width of a border, and of the line between the parts of a split
   * @param field the width of a text field, unless the view gives it another
   * @param handle the width of the strip along a split's line that takes the pointer
   * @param step how far an arrow key moves a split's line
   * @param icon the side of an {@link Icon}, unless the view gives it another; the icons are
   *     sharpest at a size they are drawn for (see {@link Symbol})
   * @param indicator the thickness of the line that marks the active tab, and of a {@link
   *     LineChart}'s lines
   * @param ringGap the gap between a button and its focus ring, in which what lies behind the
   *     button shows, so that the ring in the accent's edge stands out from the accent's fill and
   *     reads as a ring, not as the edge of a button
   * @param progress the thickness of a plain {@link Progress} bar. A hatched track adds one
   *     stroke. The line along a card's edge uses {@code indicator}.
   * @param palette the width of a {@link CommandPalette}
   * @param dot the diameter of the dot that marks a modified tab
   * @param paletteTop the distance of a {@link CommandPalette} from the window's top
   * @param paletteField the height of a {@link CommandPalette}'s query field
   * @param paletteRow the height of a {@link CommandPalette}'s rows
   * @param controlSmall the height of a {@link Button.Size#SMALL} button, as in a dense row
   * @param controlLarge the height of a {@link Button.Size#LARGE} button, as the one action of an
   *     empty view
   * @param tooltip the widest the text and the description of a {@link Tooltip} grow before they
   *     wrap; its padding, icon and keycaps come on top
   * @param drawer the width of a {@link Drawer} along the left or right edge, unless its content
   *     sets one
   * @param minTabGroup the least width and height of a group in a split of {@link TabGroups}
   */
  public record Sizes(
      float control,
      float checkbox,
      float switchWidth,
      float switchHeight,
      float stroke,
      float field,
      float handle,
      float step,
      float icon,
      float indicator,
      float ringGap,
      float progress,
      float palette,
      float dot,
      float paletteTop,
      float paletteField,
      float paletteRow,
      float controlSmall,
      float controlLarge,
      float tooltip,
      float drawer,
      float minTabGroup) {

    /** Sizes whose split tab groups have a minimum of 120. */
    public Sizes(
        float control,
        float checkbox,
        float switchWidth,
        float switchHeight,
        float stroke,
        float field,
        float handle,
        float step,
        float icon,
        float indicator,
        float ringGap,
        float progress,
        float palette,
        float dot,
        float paletteTop,
        float paletteField,
        float paletteRow,
        float controlSmall,
        float controlLarge,
        float tooltip,
        float drawer) {
      this(
          control,
          checkbox,
          switchWidth,
          switchHeight,
          stroke,
          field,
          handle,
          step,
          icon,
          indicator,
          ringGap,
          progress,
          palette,
          dot,
          paletteTop,
          paletteField,
          paletteRow,
          controlSmall,
          controlLarge,
          tooltip,
          drawer,
          120);
    }

    /** Sizes whose drawers are 360 wide. */
    public Sizes(
        float control,
        float checkbox,
        float switchWidth,
        float switchHeight,
        float stroke,
        float field,
        float handle,
        float step,
        float icon,
        float indicator,
        float ringGap,
        float progress,
        float palette,
        float dot,
        float paletteTop,
        float paletteField,
        float paletteRow,
        float controlSmall,
        float controlLarge,
        float tooltip) {
      this(
          control,
          checkbox,
          switchWidth,
          switchHeight,
          stroke,
          field,
          handle,
          step,
          icon,
          indicator,
          ringGap,
          progress,
          palette,
          dot,
          paletteTop,
          paletteField,
          paletteRow,
          controlSmall,
          controlLarge,
          tooltip,
          360);
    }

    /** Sizes whose tooltips wrap their text at 320. */
    public Sizes(
        float control,
        float checkbox,
        float switchWidth,
        float switchHeight,
        float stroke,
        float field,
        float handle,
        float step,
        float icon,
        float indicator,
        float ringGap,
        float progress,
        float palette,
        float dot,
        float paletteTop,
        float paletteField,
        float paletteRow,
        float controlSmall,
        float controlLarge) {
      this(
          control,
          checkbox,
          switchWidth,
          switchHeight,
          stroke,
          field,
          handle,
          step,
          icon,
          indicator,
          ringGap,
          progress,
          palette,
          dot,
          paletteTop,
          paletteField,
          paletteRow,
          controlSmall,
          controlLarge,
          320);
    }

    /** Sizes with small buttons 4 lower than {@code control} and large ones 8 higher. */
    public Sizes(
        float control,
        float checkbox,
        float switchWidth,
        float switchHeight,
        float stroke,
        float field,
        float handle,
        float step,
        float icon,
        float indicator,
        float ringGap,
        float progress,
        float palette,
        float dot,
        float paletteTop,
        float paletteField,
        float paletteRow) {
      this(
          control,
          checkbox,
          switchWidth,
          switchHeight,
          stroke,
          field,
          handle,
          step,
          icon,
          indicator,
          ringGap,
          progress,
          palette,
          dot,
          paletteTop,
          paletteField,
          paletteRow,
          control - 4,
          control + 8,
          320);
    }

    /** Sizes with a command palette 72 from the window's top, its field 32 and its rows 28 high. */
    public Sizes(
        float control,
        float checkbox,
        float switchWidth,
        float switchHeight,
        float stroke,
        float field,
        float handle,
        float step,
        float icon,
        float indicator,
        float ringGap,
        float progress,
        float palette,
        float dot) {
      this(
          control,
          checkbox,
          switchWidth,
          switchHeight,
          stroke,
          field,
          handle,
          step,
          icon,
          indicator,
          ringGap,
          progress,
          palette,
          dot,
          72,
          32,
          28);
    }

    /** Sizes with the dot of a modified tab 4 wide. */
    public Sizes(
        float control,
        float checkbox,
        float switchWidth,
        float switchHeight,
        float stroke,
        float field,
        float handle,
        float step,
        float icon,
        float indicator,
        float ringGap,
        float progress,
        float palette) {
      this(
          control,
          checkbox,
          switchWidth,
          switchHeight,
          stroke,
          field,
          handle,
          step,
          icon,
          indicator,
          ringGap,
          progress,
          palette,
          4);
    }

    /** Sizes with a command palette 560 wide. */
    public Sizes(
        float control,
        float checkbox,
        float switchWidth,
        float switchHeight,
        float stroke,
        float field,
        float handle,
        float step,
        float icon,
        float indicator,
        float ringGap,
        float progress) {
      this(
          control,
          checkbox,
          switchWidth,
          switchHeight,
          stroke,
          field,
          handle,
          step,
          icon,
          indicator,
          ringGap,
          progress,
          560);
    }

    /** Sizes with progress bars 5 thick. */
    public Sizes(
        float control,
        float checkbox,
        float switchWidth,
        float switchHeight,
        float stroke,
        float field,
        float handle,
        float step,
        float icon,
        float indicator,
        float ringGap) {
      this(
          control,
          checkbox,
          switchWidth,
          switchHeight,
          stroke,
          field,
          handle,
          step,
          icon,
          indicator,
          ringGap,
          5);
    }

    /** Sizes with a gap of 2 between a primary button and its ring. */
    public Sizes(
        float control,
        float checkbox,
        float switchWidth,
        float switchHeight,
        float stroke,
        float field,
        float handle,
        float step,
        float icon,
        float indicator) {
      this(
          control,
          checkbox,
          switchWidth,
          switchHeight,
          stroke,
          field,
          handle,
          step,
          icon,
          indicator,
          2);
    }

    /**
     * Sizes with text fields 200 wide, a split's handle 7 wide, steps of 16, icons 16 and a tab's
     * line 2 thick.
     */
    public Sizes(
        float control, float checkbox, float switchWidth, float switchHeight, float stroke) {
      this(control, checkbox, switchWidth, switchHeight, stroke, 200);
    }

    /** Sizes with a split's handle 7 wide, steps of 16, icons 16 and a tab's line 2 thick. */
    public Sizes(
        float control,
        float checkbox,
        float switchWidth,
        float switchHeight,
        float stroke,
        float field) {
      this(control, checkbox, switchWidth, switchHeight, stroke, field, 7, 16, 16, 2);
    }
  }

  /**
   * @param feedback colors that answer the pointer and a change of state
   * @param move parts that travel, such as a toggle's knob
   * @param submenuDelay seconds the pointer rests on a menu's item before its submenu opens, or
   *     the open one closes
   * @param tooltipDelay seconds the pointer rests on an element, or the keyboard's focus stays on
   *     it, before its tooltip shows
   * @param fade how menus, tooltips, dialogs and toasts fade in as they open and out as they close
   * @param toast seconds a {@link Toast} stays before it closes itself
   * @param progress seconds a {@link Progress#indeterminate} bar takes for one pass along its track
   * @param spin seconds a {@link Progress#spinner} takes to go round once
   * @param confirm seconds a {@link Button#copy} button shows that it copied, and a confirming
   *     {@link Button} stays armed for a second press
   */
  public record Motion(
      Spring feedback,
      Spring move,
      double submenuDelay,
      double tooltipDelay,
      Spring fade,
      double toast,
      double progress,
      double spin,
      double confirm) {

    /** Motion whose copy and confirming buttons wait 1.5 seconds. */
    public Motion(
        Spring feedback,
        Spring move,
        double submenuDelay,
        double tooltipDelay,
        Spring fade,
        double toast,
        double progress,
        double spin) {
      this(feedback, move, submenuDelay, tooltipDelay, fade, toast, progress, spin, 1.5);
    }

    /** Motion with a running bar's pass of 2 seconds and a spinner's turn of 1.2 seconds. */
    public Motion(
        Spring feedback,
        Spring move,
        double submenuDelay,
        double tooltipDelay,
        Spring fade,
        double toast) {
      this(feedback, move, submenuDelay, tooltipDelay, fade, toast, 2, 1.2);
    }

    /** Motion with submenus after 0.3 seconds, tooltips after half a second, quick fades. */
    public Motion(Spring feedback, Spring move) {
      this(feedback, move, 0.3, 0.5);
    }

    /** Motion with quick fades and toasts that stay five seconds. */
    public Motion(Spring feedback, Spring move, double submenuDelay, double tooltipDelay) {
      this(feedback, move, submenuDelay, tooltipDelay, Spring.INSTANT, 5);
    }
  }

  /**
   * The data grid's sizes and backgrounds. Its lines are {@link Borders#subtle}, its selected
   * rows and cells are a tint without an edge, and its hovered
   * rows and header cells lay {@link Surfaces#hover} and {@link Surfaces#pressed} over these. The
   * {@link Tree} takes its row height and the colors of its selected rows from here too.
   *
   * @param rowHeight the height of a row and of the header
   * @param minColumn the narrowest a column can be made by dragging its edge or fitting it
   * @param maxColumn the widest a double press on a column's edge fits it to its content
   * @param handle the width of the strip around a header cell's right edge that resizes it
   * @param mark the size of the sort arrows in the header
   * @param header the background of the header, a quiet band
   * @param row the background of the rows, and of the grid below the last one
   * @param stripe the background of every other row; the row's color for none
   * @param selected the selected rows or cells while the grid has the keyboard focus
   * @param selectedInactive the selected rows or cells while the focus is elsewhere
   * @param cursor the outline of the cell the cursor is on while the grid has the focus, which
   *     stands out 3:1 from the rows and the selection
   * @param cursorWidth the width of that outline
   * @param changed laid over a cell whose value was changed and is not yet written, translucent;
   *     the mark at the start of its row is {@link Accent#edge}. These four tints lie on the rows
   *     and stripes, not on the selection, which shows alone where it is; muted text keeps 4.5:1
   *     on them, which in linear light leaves a dark theme little alpha
   * @param added laid over a new row, translucent; its mark is {@link Status#success}
   * @param deleted laid over a row marked to be deleted, translucent; its mark is {@link
   *     Status#danger}, and its text is muted and struck through
   * @param error laid over a cell whose change failed, translucent, inside a line of {@link
   *     Status#danger}
   */
  public record Grid(
      float rowHeight,
      float minColumn,
      float maxColumn,
      float handle,
      float mark,
      int header,
      int row,
      int stripe,
      int selected,
      int selectedInactive,
      int cursor,
      float cursorWidth,
      int changed,
      int added,
      int deleted,
      int error) {

    /**
     * A grid whose changed, new, deleted and failed rows and cells are tinted as the default
     * theme of its lightness tints them.
     */
    public Grid(
        float rowHeight,
        float minColumn,
        float maxColumn,
        float handle,
        float mark,
        int header,
        int row,
        int stripe,
        int selected,
        int selectedInactive,
        int cursor,
        float cursorWidth) {
      this(
          rowHeight,
          minColumn,
          maxColumn,
          handle,
          mark,
          header,
          row,
          stripe,
          selected,
          selectedInactive,
          cursor,
          cursorWidth,
          lightness(row) < 0.5 ? alpha(BLUE_694, 0.03f) : alpha(BLUE_447, 0.11f),
          lightness(row) < 0.5 ? alpha(GREEN_735, 0.03f) : alpha(GREEN_389, 0.11f),
          lightness(row) < 0.5 ? alpha(RED_649, 0.03f) : alpha(RED_395, 0.094f),
          lightness(row) < 0.5 ? alpha(RED_649, 0.04f) : alpha(RED_395, 0.14f));
    }
  }

  /**
   * The shadows under what lies above the rest ({@link com.rethinkj.ui.El#shadow}), each a tight
   * one that darkens the edge and a wide one that shows the height, the first on top. A dark theme
   * needs them stronger and tighter than a light one: a shadow shows little on a dark surface, and
   * a wide one only grays it. The renderer mixes them in linear light, where a shadow shows about
   * half as much as the same alpha in CSS.
   *
   * @param card cards on the window, lifted a little, and custom tooltips
   * @param popup menus, text tooltips and a select's list
   * @param dialog dialogs, above the scrim
   * @param control primary and secondary buttons at rest, lifted a hair above their surface; a
   *     pressed one has none
   * @param controlHover such a button under the pointer, a little higher
   */
  public record Elevation(
      List<Shadow> card,
      List<Shadow> popup,
      List<Shadow> dialog,
      List<Shadow> control,
      List<Shadow> controlHover) {

    public Elevation {
      card = List.copyOf(card);
      popup = List.copyOf(popup);
      dialog = List.copyOf(dialog);
      control = List.copyOf(control);
      controlHover = List.copyOf(controlHover);
    }

    /** Elevation with flat buttons. */
    public Elevation(List<Shadow> card, List<Shadow> popup, List<Shadow> dialog) {
      this(card, popup, dialog, List.of(), List.of());
    }
  }

  /**
   * A frameless window's own title bar ({@link TitleBar}) and the buttons at its right, which draw
   * no fill at rest.
   *
   * @param closeHover the close button's fill under the pointer, the red of the system's own
   * @param onClose the close button's cross on that fill and on {@code closePressed}
   * @param closePressed the close button's fill while it is pressed, a lighter red, as the
   *     system's
   * @param height the height of the bar and its buttons, 32 as Windows 11 draws its own
   * @param tall the height of a bar with a field in its middle, such as a search
   * @param button the width of a minimize, maximize or close button, 46 as Windows 11's
   * @param glyph the size of the buttons' glyphs, whose drawing of the icon font is made for it
   * @param glow the most alpha, from 0 to 1, of {@link TitleBar#glow} at its strongest point near
   *     the app icon, less for a color that would leave muted text below 4.5:1 over it
   * @param glowRadius the horizontal reach of {@link TitleBar#glow} in logical pixels
   */
  public record Caption(
      int closeHover,
      int onClose,
      int closePressed,
      float height,
      float tall,
      float button,
      float glyph,
      float glow,
      float glowRadius) {

    /** The dark theme's title bar. */
    public static final Caption DARK =
        new Caption(RED_436, WHITE, RED_485, 32, 40, 46, 12, 0.16f, 480);

    /** The light theme's title bar. */
    public static final Caption LIGHT =
        new Caption(RED_436, WHITE, RED_485, 32, 40, 46, 12, 0.20f, 480);

    /** A caption with the default glow ({@link #DARK}'s strength and reach). */
    public Caption(
        int closeHover,
        int onClose,
        int closePressed,
        float height,
        float tall,
        float button,
        float glyph) {
      this(
          closeHover,
          onClose,
          closePressed,
          height,
          tall,
          button,
          glyph,
          DARK.glow,
          DARK.glowRadius);
    }

    /** A caption of Windows 11's sizes whose close button is pressed in a lighter red. */
    public Caption(int closeHover, int onClose) {
      this(closeHover, onClose, Theme.over(closeHover, alpha(WHITE, 0.12f)), 32, 40, 46, 12);
    }
  }

  /** The frame of a secondary button. Custom themes can give its edges different colors. */
  record Face(int top, int side, int bottom) {
    Face(int edge) {
      this(edge, edge, edge);
    }
  }

  Face secondaryFace() {
    int side = border.top() == border.bottom() ? border.top() : border.control();
    return new Face(border.top(), side, border.bottom());
  }

  static int buttonEdge(int panel, int muted) {
    return mix(panel, muted, lightness(panel) < 0.5 ? 0.088 : 0.31);
  }

  int buttonFill() {
    return lightness(surface.panel()) < 0.5 ? mix(surface.raised(), text.muted(), 0.016) : WHITE;
  }

  int disabledControl() {
    return mix(surface.panel(), text.muted(), lightness(surface.panel()) < 0.5 ? 0.02 : 0.06);
  }

  int badgeFill(Tone tone, Badge.Variant variant) {
    if (variant == Badge.Variant.MINIMAL) {
      return Colors.TRANSPARENT;
    }
    int panel = surface.panel();
    return mix(over(panel, tone.soft()), panel, 0.16);
  }

  int badgeDot(Tone tone) {
    int panel = surface.panel();
    if (lightness(panel) < 0.5) {
      return mix(tone.softText(), tone.strong(), 0.30);
    }
    // A bright fill such as amber would fade into a selected row on a light theme.
    return mix(
        tone.softText(), tone.strong(), Colors.contrast(panel, tone.strong()) < 3 ? 0.22 : 0.54);
  }

  record ProgressColors(int track, int stripe, int fill, int start, int end) {}

  ProgressColors progressColors(Progress.State state) {
    int panel = surface.panel();
    boolean dark = lightness(panel) < 0.5;
    int track = border.control();
    // Some dark themes have bright control borders. Keep the track behind the gradient.
    if (dark && Colors.contrast(panel, track) > 2) {
      track = mix(panel, text.muted(), 0.07);
    }
    int stripe = dark ? mix(track, panel, 0.65) : mix(track, text.primary(), 0.15);
    int color = switch (state) {
      case NORMAL -> accent.edge();
      case ERROR -> status.danger();
      case DONE -> status.success();
      case PAUSED -> text.muted();
    };
    // Translucent stops let the fill animate when the state changes.
    int start = state == Progress.State.NORMAL
        ? alpha(dark ? accent.color() : text.primary(), dark ? 0.58f : 0.62f)
        : alpha(dark ? panel : text.primary(), 0.36f);
    if (Colors.contrast(over(color, start), track) < 3) {
      start = Colors.TRANSPARENT;
    }
    int end = dark ? alpha(text.primary(), 0.31f) : Colors.TRANSPARENT;
    return new ProgressColors(track, stripe, color, start, end);
  }

  record AvatarStyle(int fill, int edge, float stroke, int ink) {}

  AvatarStyle avatarStyle(int hue) {
    // Keep an application's custom fills and foreground together.
    if (badge.onAvatar() != WHITE || !badge.avatars().equals(Badges.AVATARS)) {
      return new AvatarStyle(hue, Colors.TRANSPARENT, 0, badge.onAvatar());
    }
    int panel = surface.panel();
    boolean dark = lightness(panel) < 0.5;
    return new AvatarStyle(
        mix(panel, hue, dark ? 0.19 : 0.14),
        mix(panel, hue, dark ? 0.55 : 0.39),
        size.stroke(),
        mix(hue, text.primary(), dark ? 0.50 : 0.34));
  }

  int toastHalo() {
    return mix(surface.popup(), accent.edge(), 0.16);
  }

  record EmptyStateStyle(int fill, int edge, int ink) {}

  EmptyStateStyle emptyStateStyle() {
    int panel = surface.panel();
    boolean dark = lightness(panel) < 0.5;
    return new EmptyStateStyle(
        mix(panel, accent.edge(), dark ? 0.072 : 0.066),
        mix(panel, accent.edge(), dark ? 0.12 : 0.135),
        accentText(dark, panel));
  }

  int emptyStateDot(double distance) {
    // The dots also sit directly on a window, whose background differs from a panel's.
    return alpha(accent.edge(), (float) (0.072 + 0.37 * (1 - distance)));
  }

  record DropZoneStyle(
      int background, int circle, int outline, int arrow, int action, int dots, boolean over) {
    int dot(double distance) {
      return alpha(dots, (float) ((over ? 0.205 : 0.065) + 0.46 * (1 - distance)));
    }
  }

  DropZoneStyle dropZoneStyle(boolean enabled, boolean over) {
    int panel = surface.panel();
    int hue = enabled ? accent.edge() : text.disabled();
    int action = enabled ? accentText(lightness(panel) < 0.5, panel) : text.disabled();
    return new DropZoneStyle(
        over ? mix(panel, hue, 0.09) : panel,
        over ? hue : mix(panel, hue, 0.066),
        mix(panel, hue, over ? 0.88 : 0.135),
        over ? panel : action,
        action,
        hue,
        over);
  }

  record CalloutStyle(int fill, int actionFill, int center, int ring) {}

  CalloutStyle calloutStyle(Callout.Kind kind) {
    CalloutTone tone = callout.of(kind);
    boolean light = lightness(callout.surface()) > 0.5;
    Callouts defaults = light ? Callouts.LIGHT : Callouts.DARK;
    // Keep an application's custom surface and badge paired with its icon.
    if (!tone.equals(defaults.of(kind))) {
      return new CalloutStyle(tone.fill(), tone.fill(), tone.badge(), tone.border());
    }
    int mark = tone.mark();
    int base = mix(tone.fill(), mark, light ? 0.025 : 0.014);
    int fill = mix(base, mark, light ? 0.008 : 0.009);
    int soft = mix(tone.fill(), callout.surface(), light ? 0.38 : 0.47);
    // On dark surfaces a secondary button needs the deeper tint to keep its outline visible.
    return new CalloutStyle(
        fill,
        light ? fill : tone.fill(),
        mix(soft, mark, light ? 0.126 : 0.146),
        mix(soft, mark, light ? 0.27 : 0.22));
  }

  record TooltipStyle(
      int fill, int edge, int title, int description, int mark, List<Shadow> shadow) {}

  TooltipStyle tooltipStyle(Callout.Kind kind, boolean custom) {
    // A view's own content already has colors for this theme. Only invert the kit's text panels.
    boolean light = lightness(surface.panel()) < 0.5;
    Theme inverse = light ? LIGHT : DARK;
    Theme base = custom ? this : inverse;
    CalloutTone tone = kind == null ? null : base.callout.of(kind);
    int fill = tone == null ? base.surface.popup() : tone.fill();
    int title = base.text.primary();
    int description = tone == null ? base.text.muted() : base.callout.text();
    int mark = tone == null ? accent.color() : tone.mark();
    if (custom) {
      int edge = tone == null ? border.control() : tone.border();
      return new TooltipStyle(fill, edge, title, description, mark, elevation.card());
    }
    fill = mix(fill, mark, light ? 0.088 : 0.034);
    return new TooltipStyle(
        fill,
        mix(fill, title, 0.09),
        title,
        mix(description, title, 0.14),
        mark,
        base.elevation.popup());
  }

  record KeycapColors(int fill, int edge, int bottom, int ink) {
    static final float DISABLED_OPACITY = 0.64f;
  }

  KeycapColors keycapColors() {
    int panel = surface.panel();
    int ink = text.primary();
    boolean dark = lightness(panel) < 0.5;
    return new KeycapColors(
        mix(panel, ink, dark ? 0.025 : 0.065),
        mix(panel, ink, dark ? 0.095 : 0.27),
        mix(panel, ink, dark ? 0.15 : 0.37),
        mix(panel, ink, dark ? 0.75 : 0.935));
  }

  KeycapColors shortcutKeycapColors() {
    int input = surface.input();
    int edge = accent.edge();
    int fill = mix(input, edge, 0.125);
    return new KeycapColors(
        fill,
        mix(input, edge, 0.43),
        mix(input, edge, 0.65),
        accentText(lightness(input) < 0.5, fill));
  }

  static int segmentFill(int track, int accent) {
    // A bright accent on a dark track needs a lighter touch to keep the label legible.
    double amount = lightness(track) < 0.5 ? 0.25 : 0.14;
    if (Colors.contrast(WHITE, accent) < 4.5) {
      amount = 0.10;
    }
    return mix(track, accent, amount);
  }

  static int segmentEdge(int track, int accent) {
    return mix(track, accent, 0.46);
  }

  int segmentText() {
    return accentText(lightness(surface.segmentTrack()) < 0.5, surface.segment());
  }

  /** The line next to a divider's label, before it fades out toward the edge. */
  int labeledDivider() {
    int panel = surface.panel();
    return mix(panel, text.muted(), lightness(panel) < 0.5 ? 0.26 : 0.57);
  }

  int breadcrumbText() {
    return accentText(lightness(surface.panel()) < 0.5, surface.panel());
  }

  private int accentText(boolean dark, int background) {
    int ink =
        dark ? mix(accent.edge(), text.primary(), 0.34) : mix(accent.color(), text.primary(), 0.19);
    return Colors.contrast(ink, background) >= 4.5 ? ink : text.primary();
  }

  float breadcrumbDot() {
    return size.dot() * 0.75f;
  }

  int sliderTrack() {
    return mix(surface.panel(), text.muted(), 0.30);
  }

  /** Checkboxes and radio buttons share the same outline and accent tint. */
  float checkStroke(boolean marked) {
    return marked ? size.stroke() * 1.25f : size.stroke();
  }

  record CheckColors(int fill, int edge, int mark) {}

  CheckColors checkColors(boolean marked, boolean enabled) {
    if (!enabled) {
      return new CheckColors(
          marked ? disabledControl() : surface.raised(), border.divider(), text.disabled());
    }
    if (!marked) {
      return new CheckColors(surface.raised(), border.strong(), Colors.TRANSPARENT);
    }
    int panel = surface.panel();
    boolean dark = lightness(panel) < 0.5;
    int fill = mix(panel, accent.color(), dark ? 0.18 : 0.10);
    int edge = mix(panel, accent.edge(), dark ? 0.76 : 0.80);
    int mark =
        dark ? mix(accent.edge(), text.primary(), 0.24) : mix(accent.color(), text.primary(), 0.18);
    return new CheckColors(fill, edge, mark);
  }

  record SwitchColors(int track, int edge, int knob, float opacity) {}

  SwitchColors switchColors(boolean on, boolean enabled) {
    float opacity = enabled ? 1 : 0.34f;
    if (on) {
      return new SwitchColors(accent.color(), Colors.TRANSPARENT, text.onAccent(), opacity);
    }
    int panel = surface.panel();
    int muted = text.muted();
    int edge = mix(panel, muted, lightness(panel) < 0.5 ? 0.76 : 0.88);
    return new SwitchColors(mix(panel, muted, 0.05), edge, muted, opacity);
  }

  /** An open menu button and the highlighted current choice in a select. */
  int openTint() {
    return mix(surface.panel(), accent.edge(), lightness(surface.panel()) < 0.5 ? 0.105 : 0.13);
  }

  record StepColors(int completedLine, int pendingLine, int pendingCircle) {}

  StepColors stepColors() {
    int panel = surface.panel();
    return new StepColors(
        mix(panel, status.success(), 0.75),
        mix(panel, text.muted(), 0.2),
        mix(panel, text.muted(), 0.6));
  }

  record TabTint(int active, int idle, int hover, int pressed) {}

  /** An opaque selected tab and translucent inactive tabs over the window background. */
  TabTint titleTabTint(Hue hue) {
    int panel = surface.panel();
    int edge = (lightness(surface.raised()) < 0.5 ? hue.dark() : hue.light()).edge();
    boolean dark = lightness(panel) < 0.5;
    int selected = dark ? mix(panel, edge, 0.66) : edge;
    int idle = dark ? mix(panel, edge, 0.32) : edge;
    return new TabTint(
        mix(panel, selected, 0.19), alpha(idle, 0.07f), alpha(idle, 0.13f), alpha(idle, 0.17f));
  }

  int menuFill() {
    return lightness(surface.panel()) < 0.5
        ? mix(surface.panel(), text.muted(), 0.032)
        : surface.panel();
  }

  int menuEdge() {
    return mix(surface.panel(), text.muted(), lightness(surface.panel()) < 0.5 ? 0.105 : 0.19);
  }

  int menuHighlight() {
    return mix(surface.panel(), text.muted(), lightness(surface.panel()) < 0.5 ? 0.082 : 0.12);
  }

  float buttonGap() {
    return (space.s() + space.m()) / 2;
  }

  float chevronSize() {
    return Math.max(size.stroke(), size.icon() - space.xs());
  }

  int disabledAccent() {
    return Colors.over(
        surface.panel(), alpha(accent.color(), lightness(surface.panel()) < 0.5 ? 0.08f : 0.10f));
  }

  private static final Spacing SPACE = new Spacing(2, 4, 8, 12, 16, 24);
  private static final Radii RADIUS = new Radii(4, 7, 12);
  private static final Type TYPE = new Type(
      new TextStyle(Font::sans, 13),
      new TextStyle(Font::mono, 12),
      new TextStyle(Font::sansSemibold, 16),
      new TextStyle(Font::sansSemibold, 23),
      new TextStyle(Font::sansMedium, 13),
      new TextStyle(Font::sansSemibold, 16),
      new TextStyle(Font::sans, 12),
      new TextStyle(Font::sansSemibold, 15),
      new TextStyle(Font::sansSemibold, 28),
      Font::icons,
      Font::sansBold,
      new TextStyle(Font::sansSemibold, 14));

  private static Sizes sizes(float control, float switchWidth, float switchHeight) {
    return new Sizes(
        control,
        16,
        switchWidth,
        switchHeight,
        1,
        200,
        7,
        16,
        16,
        2,
        2,
        5,
        560,
        4,
        72,
        32,
        28,
        20,
        32,
        320,
        360,
        120);
  }

  private static final Sizes SIZE = sizes(28, 32, 18);
  private static final Motion MOTION =
      new Motion(Spring.INSTANT, Spring.SNAP, 0.3, 0.5, Spring.INSTANT, 5, 2, 1.2, 1.5);

  /*
   * The rules the default themes follow; ThemeTest holds them to these.
   *
   * Layers. The window is the page, darker than the cards in both themes; cards (panel) lie on it,
   * bands (a tab bar, a grid's header, a footer) are a quiet step inside a card, and controls
   * (raised) a step above it, white in the light theme, where a control is told apart by its edge.
   * Popups are a step lighter again in the dark theme, so that a menu stands apart from the card
   * behind it, and white in the light one, told apart by their edge and shadow. The item under the
   * pointer or the keys in a popup's list (highlight) is a neutral gray 6 L* or more from the
   * popup, with primary, muted and danger text 4.5:1 on it. The accent's tint marks a selection.
   * In the light theme panels and buttons share a white base. Hairlines (subtle) are a
   * low-contrast step from the card, a
   * button's edge (control) a little more. A divider, the hairline that separates content on a
   * surface, stands out 1.2:1 or more from every surface it is drawn on: in the dark theme it is
   * the button's edge, in the light one the step it needs on the gray window.
   *
   * Hover and pressed. A neutral gray laid over the surface, mixed in linear light both by
   * Theme.over and by the renderer, so every component gives the same color: hover 4 L* or more
   * from the surface, pressed 3 L* or more beyond hover. In the dark theme a lighter gray near the
   * surfaces at 25 % and 45 %; in the light one a gray (L* 77) at 33 % and 57 %, which darkens the
   * gray window by as much as the rules ask, as it does the white surfaces.
   *
   * Accent. One blue: white text on it at 4.5:1. Its edge, the tone of lines, outlines and the
   * focus ring, 3:1 on every surface and on the grid's selection: a lighter blue in the dark
   * theme, the accent itself in the light one. The gap around a primary button keeps the ring
   * on that surface. Text selection uses the accent at 40 % (dark) and 35 % (light).
   *
   * Text. Primary and muted at least 4.5:1 on every surface, band, hover, pressed and selection
   * they meet, also the window's hover and pressed; disabled from 2.5:1 to 3.5:1 on window, panel
   * and raised, legible but clearly below muted (in the light theme, whose window and raised
   * surface are far apart, that leaves it little room). Status colors 4.5:1 on the surfaces and on the grid's selection.
   *
   * Edges and marks. The strong border, the accent as a fill of what is on, the grid's cursor and
   * the scrollbar's thumb at rest at least 3:1 on the surfaces they lie on.
   *
   * Selection in lists. Focused: a calm tint of the accent, primary text at 9:1 or more. Without
   * the focus: the same lightness with little color, apart from the hover by 4 L* or more, and
   * from every surface it lies on (window, panel, the grid's rows) at least as much as the dark
   * theme's cards stand out from its window.
   *
   * Shadows. Cards a little, popups more, dialogs most; the light theme with about twice the alpha
   * a CSS shadow has, as the renderer mixes in linear light.
   *
   * Caption. The close button of a window's own title bar turns the red of Windows 11's under the
   * pointer, in both themes, with a white cross at 4.5:1 or more. The optional project color glow
   * keeps primary and muted text and the caption buttons' glyphs readable at its strongest point
   * for every hue.
   *
   * Controls are 28 pixels high by default and 24 in compact themes. Both keep data rows at
   * 24 and body text at 13. Headings are semibold, column titles and buttons medium.
   *
   * Palette. Every color is one of Palette's, named by its hue and its L* times ten, or one of
   * them at an alpha: alpha(GRAY_298, 0.25f) is the dark theme's hover. Tokens that share a color
   * name the same entry, as the band and the grid's header do.
   * The accents are those of Hue.BLUE; Hue's other accents follow the rules above in both themes.
   */

  /** Neutral grays with a blue accent, light text on dark surfaces. */
  public static final Theme DARK = new Theme(
      new Surfaces(
          GRAY_047,
          GRAY_107,
          GRAY_122,
          GRAY_151,
          alpha(GRAY_298, 0.25f),
          alpha(GRAY_298, 0.45f),
          alpha(BLACK, 0.6f),
          GRAY_157,
          over(GRAY_157, alpha(GRAY_298, 0.36f)),
          GRAY_063,
          GRAY_111,
          GRAY_059,
          segmentFill(GRAY_059, BLUE_496),
          BLUE_190),
      new TextColors(GRAY_954, GRAY_702, GRAY_437, WHITE, GRAY_797, GRAY_524),
      new Borders(
          GRAY_198,
          GRAY_547,
          GRAY_283,
          alpha(GRAY_477, 0.35f),
          GRAY_283,
          alpha(WHITE, 0.12f),
          GRAY_265,
          segmentEdge(GRAY_059, BLUE_496),
          GRAY_156,
          buttonEdge(GRAY_107, GRAY_702),
          buttonEdge(GRAY_107, GRAY_702)),
      Hue.BLUE.dark(),
      new Status(RED_649, AMBER_745, GREEN_735),
      SPACE,
      RADIUS,
      TYPE,
      SIZE,
      MOTION,
      new Grid(24, 32, 480, 6, 12, GRAY_151, GRAY_107, GRAY_107, BLUE_202, GRAY_240, BLUE_743, 1),
      new Scrollbars(6, 2, 3, 24, GRAY_568, GRAY_655, GRAY_759),
      new Elevation(
          List.of(
              new Shadow(0, 1, 2, 0, alpha(BLACK, 0.2f)),
              new Shadow(0, 2, 4, 0, alpha(BLACK, 0.1f))),
          List.of(
              new Shadow(0, 1, 3, 0, alpha(BLACK, 0.28f)),
              new Shadow(0, 6, 16, 0, alpha(BLACK, 0.46f))),
          List.of(
              new Shadow(0, 2, 4, 0, alpha(BLACK, 0.6f)),
              new Shadow(0, 12, 32, 0, alpha(BLACK, 0.6f))),
          List.of(new Shadow(0, 1, 1, 0, alpha(BLACK, 0.24f))),
          List.of(new Shadow(0, 1, 2.4f, 0, alpha(BLACK, 0.42f)))),
      Code.DARK,
      Caption.DARK);

  /** Neutral grays with a blue accent, dark text on light surfaces. */
  public static final Theme LIGHT = new Theme(
      new Surfaces(
          GRAY_927,
          WHITE,
          WHITE,
          GRAY_972,
          alpha(GRAY_773, 0.33f),
          alpha(GRAY_773, 0.57f),
          alpha(BLACK, 0.35f),
          WHITE,
          over(WHITE, alpha(GRAY_773, 0.57f)),
          GRAY_975,
          GRAY_960,
          GRAY_951,
          segmentFill(GRAY_951, BLUE_447),
          BLUE_940),
      new TextColors(GRAY_117, SLATE_386, GRAY_604, WHITE, GRAY_330, GRAY_552),
      new Borders(
          GRAY_915,
          GRAY_501,
          GRAY_833,
          alpha(GRAY_547, 0.37f),
          GRAY_805,
          alpha(WHITE, 0.12f),
          GRAY_811,
          segmentEdge(GRAY_951, BLUE_447),
          GRAY_948,
          buttonEdge(WHITE, SLATE_386),
          buttonEdge(WHITE, SLATE_386)),
      Hue.BLUE.light(),
      new Status(RED_395, AMBER_384, GREEN_389),
      SPACE,
      RADIUS,
      TYPE,
      SIZE,
      MOTION,
      new Grid(24, 32, 480, 6, 12, GRAY_972, WHITE, WHITE, BLUE_926, GRAY_873, BLUE_447, 1),
      new Scrollbars(6, 2, 3, 24, GRAY_501, GRAY_423, GRAY_327),
      new Elevation(
          List.of(
              new Shadow(0, 1, 2, 0, alpha(BLUE_140, 0.12f)),
              new Shadow(0, 3, 10, 0, alpha(BLUE_140, 0.04f))),
          List.of(
              new Shadow(0, 1, 3, 0, alpha(BLACK, 0.16f)),
              new Shadow(0, 6, 16, 0, alpha(BLACK, 0.16f))),
          List.of(
              new Shadow(0, 2, 6, 0, alpha(BLACK, 0.25f)),
              new Shadow(0, 16, 40, 0, alpha(BLACK, 0.3f))),
          List.of(new Shadow(0, 1, 1, 0, alpha(BLACK, 0.09f))),
          List.of(new Shadow(0, 1, 2.4f, 0, alpha(BLACK, 0.18f)))),
      Code.LIGHT,
      Caption.LIGHT);

  static Theme compact(Theme base) {
    return base.withSize(sizes(24, 28, 16))
        .withRadius(new Radii(4, 6, 10))
        .withType(new Type(
            TYPE.body(),
            TYPE.mono(),
            TYPE.group(),
            TYPE.title(),
            TYPE.strong(),
            TYPE.dialog(),
            TYPE.small(),
            TYPE.section(),
            TYPE.stat(),
            TYPE.icons(),
            TYPE.count(),
            TYPE.group()));
  }

  /** The dark theme with 24-pixel controls, smaller switches, corners and card headings. */
  public static final Theme COMPACT_DARK = compact(DARK);

  /** The light counterpart of {@link #COMPACT_DARK}. */
  public static final Theme COMPACT_LIGHT = compact(LIGHT);

  /**
   * The theme the kit's components read, {@link #DARK} unless the app gives another: {@code
   * app.provide(Theme.CURRENT, Settings::theme)} for the whole view, or {@code
   * Theme.CURRENT.with(theme, () -> sidebar(state))} for a part of it, built inside. The view's
   * own code reads it with {@code Theme.CURRENT.get()}.
   */
  public static final Context<Theme> CURRENT = new Context<>(DARK);

  public Theme withSurface(Surfaces surface) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withText(TextColors text) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withBorder(Borders border) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  /** A new accent also retints the default segment fill and edge, preserving custom ones. */
  public Theme withAccent(Accent accent) {
    int track = surface.segmentTrack();
    return new Theme(
        surface.segment() == segmentFill(track, this.accent.color())
            ? surface.withSegment(segmentFill(track, accent.color()))
            : surface,
        text,
        border.segment() == segmentEdge(track, this.accent.color())
            ? border.withSegment(segmentEdge(track, accent.color()))
            : border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  /**
   * This theme with the accent of a {@link Hue}: its {@link Hue#dark()} accent where the theme's
   * raised surface is dark, else its {@link Hue#light()} one. A preset with dark text on a
   * light accent switches to white text where the hue would make it hard to read.
   */
  public Theme withAccent(Hue hue) {
    Theme result = withAccent(lightness(surface.raised()) < 0.5 ? hue.dark() : hue.light());
    if (text.onAccent() != WHITE
        && Colors.contrast(text.onAccent(), result.accent().pressed()) < 4.5) {
      return result.withText(new TextColors(
          text.primary(),
          text.muted(),
          text.disabled(),
          WHITE,
          text.label(),
          text.onDisabledAccent()));
    }
    return result;
  }

  public Theme withStatus(Status status) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withSpace(Spacing space) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withRadius(Radii radius) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withType(Type type) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withSize(Sizes size) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withMotion(Motion motion) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withGrid(Grid grid) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withScrollbars(Scrollbars scrollbars) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withCode(Code code) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withElevation(Elevation elevation) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withProse(Prose prose) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withBadge(Badges badge) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withDanger(Danger danger) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withCaption(Caption caption) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withCallout(Callouts callout) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withDiff(Diff diff) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withLanes(Lanes lanes) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withChat(Chat chat) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withSeries(Series series) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withMaterial(Material material) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  public Theme withChart(Chart chart) {
    return new Theme(
        surface,
        text,
        border,
        accent,
        status,
        space,
        radius,
        type,
        size,
        motion,
        grid,
        scrollbars,
        elevation,
        code,
        caption,
        prose,
        badge,
        danger,
        callout,
        diff,
        lanes,
        chat,
        series,
        material,
        chart);
  }

  /**
   * The color {@code overlay} gives when laid over the opaque color {@code base}, such as a
   * control's background with the {@link Surfaces#hover} overlay on it: {@link Colors#over}. It
   * mixes in linear light, as the renderer blends a translucent fill, so a component that draws
   * the overlay translucent and one that fills with this color look the same.
   */
  public static int over(int base, int overlay) {
    return Colors.over(base, overlay);
  }
}
