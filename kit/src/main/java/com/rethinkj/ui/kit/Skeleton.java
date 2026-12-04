package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;

/**
 * Loading placeholders that hold the shape and size of content while it arrives, preventing layout
 * shifts when asynchronous data replaces them: a single text line ({@link #line}), a stack of
 * lines ({@link #lines}), a rectangle for media or cards ({@link #rect}), and a circle for avatars
 * or icons ({@link #circle}). None takes focus or input.
 *
 * <p>Every shape is filled with {@link Theme.Surfaces#pressed}, a translucent neutral tone that
 * steps gently off panels, cards, bands, raised controls and popups in both {@link Theme#DARK} and
 * {@link Theme#LIGHT}. It pulses smoothly in opacity over {@link Theme.Motion#progress} seconds
 * ({@link El#cycle}), starting at full opacity at phase 0 so headless renders without an {@link
 * com.rethinkj.ui.App} show the resting skeleton deterministically.
 *
 * <p>Lines take the height of {@link Theme.Type#body} with {@link Theme.Radii#small} corners,
 * rectangles take {@link Theme.Radii#medium} corners, and circles are rounded to half their size.
 * Fixed-size shapes do not shrink; chain {@link El#w}, {@link El#h}, {@link El#wFull}, {@link
 * El#grow} or {@link El#radius} to adapt a shape to its slot.
 *
 * <p>In a tree dump each skeleton (and the outer column of {@link #lines}) is {@code role=status}
 * with {@code busy} and {@link Texts#busy} ({@code "Loading"}) as its label, unless the view sets
 * another label.
 *
 * <pre>{@code
 * Card.card(
 *     row().gap(theme.space().m()).align(Style.Align.CENTER).children(
 *         Skeleton.circle(40),
 *         col().gap(theme.space().s()).grow(1).children(
 *             Skeleton.line(140),
 *             Skeleton.line(96))),
 *     Skeleton.lines(3).wFull())
 * }</pre>
 */
public final class Skeleton {

  /** Share of the container width taken by the trailing line of a multi-line {@link #lines}. */
  private static final float LAST_LINE_WIDTH = 0.6f;

  /** Lowest opacity multiplier reached halfway through a pulse cycle. */
  private static final float MIN_OPACITY = 0.45f;

  private Skeleton() {}

  /**
   * A single text-line placeholder of {@code width} logical pixels and {@link Theme.Type#body}
   * height, with {@link Theme.Radii#small} corners.
   *
   * @param width width in logical pixels, 0 or more
   */
  public static El line(float width) {
    Theme theme = Theme.CURRENT.get();
    return pulse(theme, bar(theme, theme.type().body().size()).w(width));
  }

  /**
   * A vertical stack of {@code count} text-line placeholders, spaced by {@link Theme.Spacing#s},
   * {@link Theme.Sizes#field} wide unless the view sets a width, as a {@link Progress} bar, so that
   * it keeps its width in a popover that sizes itself to its content; like the other shapes it
   * does not shrink. {@code .wFull()} fills a column, {@code .grow(1).shrink(1)} the rest of a
   * row. When {@code count} is greater than 1, the last line is
   * shorter (60 % width) to suggest the end of a paragraph.
   *
   * @param count number of lines
   */
  public static El lines(int count) {
    Theme theme = Theme.CURRENT.get();
    float height = theme.type().body().size();
    El stack = col().w(theme.size().field()).shrink(0).gap(theme.space().s());
    stack.style().minWidth = Len.ZERO;
    for (int i = 0; i < count; i++) {
      El line = bar(theme, height);
      if (count > 1 && i == count - 1) {
        line.style().width = Len.percent(LAST_LINE_WIDTH);
      } else {
        line.wFull();
      }
      stack.child(line);
    }
    return pulse(theme, stack);
  }

  /**
   * A rectangular placeholder of exact dimensions, with {@link Theme.Radii#medium} corners, for
   * images, charts or embedded panels.
   *
   * @param width width in logical pixels, 0 or more
   * @param height height in logical pixels, 0 or more
   */
  public static El rect(float width, float height) {
    Theme theme = Theme.CURRENT.get();
    return pulse(
        theme,
        el().size(width, height)
            .shrink(0)
            .radius(theme.radius().medium())
            .fill(theme.surface().pressed()));
  }

  /**
   * A circular placeholder of {@code size} diameter, for avatars or icons.
   *
   * @param size diameter in logical pixels, 0 or more
   */
  public static El circle(float size) {
    Theme theme = Theme.CURRENT.get();
    return pulse(
        theme,
        el().size(size, size).shrink(0).radius(size / 2).fill(theme.surface().pressed()));
  }

  private static El bar(Theme theme, float height) {
    return el().h(height)
        .shrink(0)
        .radius(theme.radius().small())
        .fill(theme.surface().pressed());
  }

  private static El pulse(Theme theme, El element) {
    return element
        .role("status")
        .label(Texts.CURRENT.get().busy())
        .busy(true)
        .cycle(theme.motion().progress(), (e, phase) -> {
          double wave = 0.5 + 0.5 * Math.cos(2 * Math.PI * phase);
          e.opacity(e.opacity() * (float) (MIN_OPACITY + (1 - MIN_OPACITY) * wave));
        });
  }
}
