package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.Objects;

/**
 * How far work has come, or that it runs: a bar with a value, a bar that runs while the length of
 * the work is not known, a thin line along a card's edge, a bar with its name and a text, and a
 * ring and a spinner for small places such as a button, a tab or a row of a tree. None takes the
 * focus or input.
 *
 * <p>A bar has a gradient fill and a plain or diagonally hatched {@link Track}. It is
 * {@link Theme.Sizes#field} wide unless the view sets a width ({@code .wFull()} or
 * {@code .grow(1)} fills its row). The fill follows the value with {@link Theme.Motion#move}.
 * A {@link State} gives it the accent, danger, success or muted color.
 * A running bar ({@link #indeterminate()}) has a piece that
 * grows out of the track's start, sweeps along it and shrinks into its end, its front ahead of
 * its back, easing in and out, once per {@link Theme.Motion#progress} seconds ({@link El#cycle}):
 * a calm sweep, as Fluent's single sliding piece, with the stretch of Material's line. A bar and
 * a running bar with the same key are the same element: when the app learns the size of the
 * work, the piece springs from where it ran to the value instead of jumping.
 *
 * <p>In a tree dump a bar is {@code role=progressbar} with the value in whole percent, as {@code
 * value="42%"} (100% only once it is done), a running bar without a value, and one in {@link
 * State#ERROR} is {@code invalid}. The part done is the child {@code #fill}.
 *
 * <pre>{@code
 * labeled("orders.csv", state.done / state.size,
 *         mb(state.done) + " of " + mb(state.size) + " · " + left)
 *     .key("export")
 * }</pre>
 */
public final class Progress {

  /** What became of the work a bar shows. */
  public enum State {
    /** It runs: the accent. */
    NORMAL,
    /** It failed: the danger color, and {@code invalid} in a dump. */
    ERROR,
    /** It is done: the success color. */
    DONE,
    /** It waits for the user or was paused: muted. */
    PAUSED
  }

  /** The part of a bar outside its gradient fill. */
  public enum Track {
    /** A plain track, the default. */
    PLAIN,
    /** Diagonal stripes on the unfilled track. */
    HATCHED
  }

  private Progress() {}

  /**
   * A bar with a value.
   *
   * @param fraction how much is done, from 0 to 1, clamped; NaN is 0
   */
  public static El bar(double fraction) {
    return bar(fraction, State.NORMAL);
  }

  /** A bar with a value, colored by what became of the work. */
  public static El bar(double fraction, State state) {
    return bar(fraction, state, Track.PLAIN);
  }

  /** A bar with a value on the given track. */
  public static El bar(double fraction, Track track) {
    return bar(fraction, State.NORMAL, track);
  }

  /** A bar with a value, state and track. */
  public static El bar(double fraction, State state, Track track) {
    Theme theme = Theme.CURRENT.get();
    return states(barTrack(theme, clamp(fraction), state, track), fraction, state)
        .w(theme.size().field());
  }

  /** A bar that runs while the length of the work is not known. */
  public static El indeterminate() {
    return indeterminate(Track.PLAIN);
  }

  /** A bar that runs on the given track. */
  public static El indeterminate(Track track) {
    Theme theme = Theme.CURRENT.get();
    return barTrack(theme, Double.NaN, State.NORMAL, track)
        .role("progressbar")
        .w(theme.size().field());
  }

  /**
   * A line of {@link Theme.Sizes#indicator} along the whole width, with square ends and no track:
   * it lies flush along a card's edge, under a tab bar or a card's header, where it shows that
   * something loads without taking room from what is around it.
   */
  public static El line(double fraction) {
    return states(lineTrack(clamp(fraction)), fraction, State.NORMAL);
  }

  /** A {@link #line(double)} that runs while the length of the work is not known. */
  public static El line() {
    return lineTrack(Double.NaN).role("progressbar");
  }

  /**
   * A bar under its name, with a text at the right beside the name, in muted text with tabular
   * figures, so that numbers that change do not shake. The whole is the progress bar of a dump,
   * labeled by the name.
   *
   * @param detail such as "12.4 MB of 80 MB · 20 s left"; null for the percentage
   */
  public static El labeled(String label, double fraction, String detail) {
    return labeled(label, fraction, detail, State.NORMAL);
  }

  /** A labeled bar colored by what became of the work. */
  public static El labeled(String label, double fraction, String detail, State state) {
    return labeled(label, fraction, detail, state, Track.PLAIN);
  }

  /** A labeled bar on the given track. */
  public static El labeled(String label, double fraction, String detail, Track track) {
    return labeled(label, fraction, detail, State.NORMAL, track);
  }

  /** A labeled bar with a state and track. */
  public static El labeled(String label, double fraction, String detail, State state, Track track) {
    Theme theme = Theme.CURRENT.get();
    Theme.TextStyle body = theme.type().body();
    El name = El.text(label)
        .font(body.font().get())
        .fontSize(body.size())
        .color(theme.text().primary())
        .ellipsis()
        .minSize(0, 0)
        .shrink(1);
    El text = El.text(detail == null ? percent(fraction) : detail)
        .font(body.font().get())
        .fontSize(body.size())
        .fontFeatures("+tnum")
        .color(state == State.ERROR ? theme.status().danger() : theme.text().muted())
        .shrink(0);
    El top =
        row().gap(theme.space().m()).align(Style.Align.CENTER).children(name, el().grow(1), text);
    El bar = barTrack(theme, clamp(fraction), state, track).wFull();
    return states(
            col()
                .gap(theme.space().s() + theme.space().xs())
                .w(theme.size().field())
                .children(top, bar),
            fraction,
            state)
        .label(label);
  }

  /**
   * A ring of {@link Theme.Sizes#icon} that fills clockwise from the top as the work goes on, for
   * a place too small for a bar, such as a button: the faint ring of a {@link #spinner}, and the
   * part done over it in the accent's edge, which follows the value with {@link
   * Theme.Motion#move}. In a tree dump it is a bar, {@code role=progressbar} with its value, and
   * the part done is {@code #fill}.
   *
   * @param fraction how much is done, from 0 to 1, clamped; NaN is 0
   */
  public static El ring(double fraction) {
    Theme theme = Theme.CURRENT.get();
    return ring(
        theme,
        theme.size().icon(),
        fraction,
        theme.accent().edge(),
        theme.border().track());
  }

  /** A ring in other colors, as on a primary button. */
  static El ring(Theme theme, float size, double fraction, int arc, int ring) {
    float width = size / 8; // as a spinner's
    El fill = el().key("fill")
        .absolute(0, 0)
        .size(size, size)
        .radius(size / 2)
        .border(width, arc)
        .arc(0, (float) clamp(fraction))
        .motion(theme.motion().move());
    return states(
        el().size(size, size)
            .shrink(0)
            .child(el().absolute(0, 0).size(size, size).radius(size / 2).border(width, ring))
            .child(fill),
        fraction,
        State.NORMAL);
  }

  /** A spinner of {@link Theme.Sizes#icon}, labeled "Loading". */
  public static El spinner() {
    Theme theme = Theme.CURRENT.get();
    return spinner(theme.size().icon());
  }

  /**
   * A spinner: a faint ring in {@link Theme.Borders#track}, which shows on every surface and
   * selection, round which a light arc in the accent's
   * edge runs once per {@link Theme.Motion#spin} seconds. The arc is four crescents, each the
   * ring's box with a border on one side alone, which tapers to nothing a quarter of a turn either
   * way; their opacities follow the light round, each fading into the next, so it moves smoothly
   * rather than from one spoke to the next. Labeled "Loading" unless the view sets another label.
   *
   * @param size the side, such as {@code size().icon()} for a button or a row
   */
  public static El spinner(float size) {
    Theme theme = Theme.CURRENT.get();
    return spinner(theme, size, theme.accent().edge(), theme.border().track());
  }

  /** A spinner in other colors, as on a primary button. */
  static El spinner(Theme theme, float size, int arc, int ring) {
    float width = size / 8; // 2 at 16, the stroke of the icons drawn for 16
    double period = theme.motion().spin();
    El spinner = el().role("progressbar")
        .label(Texts.CURRENT.get().busy())
        .size(size, size)
        .shrink(0)
        .child(el().absolute(0, 0).size(size, size).radius(size / 2).border(width, ring));
    // top, right, bottom, left: each a border on one side of the ring's box, which tapers to
    // nothing a quarter of a turn either way; a box with two sides would light three quarters
    for (int i = 0; i < 4; i++) {
      double at = i / 4.0;
      spinner.child(el().absolute(0, 0)
          .size(size, size)
          .radius(size / 2)
          .border(
              i == 0 ? width : 0, i == 1 ? width : 0, i == 2 ? width : 0, i == 3 ? width : 0, arc)
          .cycle(period, (e, phase) -> {
            double away = Math.abs(((phase - at) % 1 + 1.5) % 1 - 0.5); // 0 to 1/2 of a turn
            e.opacity((float) Math.max(0, Math.cos(Math.PI * away * 2)));
          }));
    }
    return spinner;
  }

  /**
   * The value in whole percent, as a dump has it: 100% only at 1, so that a bar shows that it is
   * not quite done.
   */
  public static String percent(double fraction) {
    double f = clamp(fraction);
    return (f >= 1 ? 100 : Math.min(99, Math.round(f * 100))) + "%";
  }

  private static double clamp(double fraction) {
    return Double.isNaN(fraction) ? 0 : Math.clamp(fraction, 0.0, 1.0);
  }

  private static El states(El el, double fraction, State state) {
    return el.role("progressbar").value(percent(fraction)).invalid(state == State.ERROR);
  }

  private static El barTrack(Theme theme, double fraction, State state, Track track) {
    Objects.requireNonNull(track, "track");
    boolean hatched = track == Track.HATCHED;
    float height = theme.size().progress() + (hatched ? theme.size().stroke() : 0);
    Theme.ProgressColors colors = theme.progressColors(state);
    El bar = el().h(height).shrink(0).radius(height / 2).clip().fill(colors.track());
    if (hatched) {
      bar.background(
          Background.stripes(colors.stripe(), theme.space().xs(), theme.space().s(), -55));
    }
    return bar.child(piece(theme, fraction)
        .radius(height / 2)
        .fill(colors.fill())
        .background(Background.linear(
            Len.ZERO, Len.ZERO, Len.percent(1), Len.ZERO, colors.start(), colors.end())));
  }

  private static El lineTrack(double fraction) {
    Theme theme = Theme.CURRENT.get();
    return el().h(theme.size().indicator())
        .wFull()
        .shrink(0)
        .clip()
        .child(piece(theme, fraction).fill(theme.accent().edge()));
  }

  // The same #fill goes from a running piece (NaN) to a measured fraction without jumping.
  private static El piece(Theme theme, double fraction) {
    El fill = el().key("fill").absolute(0, 0).hFull().motion(theme.motion().move());
    if (Double.isNaN(fraction)) {
      fill.wFull().cycle(theme.motion().progress(), (e, phase) -> {
        // The front leads the back by a fifth of the pass, both easing in and out.
        double front = ease(Math.min(1, phase / 0.8));
        double back = ease(Math.max(0, (phase - 0.2) / 0.8));
        float w = e.width();
        e.place(e.x() + (float) (back * w), e.y(), (float) ((front - back) * w), e.height());
      });
    } else {
      fill.style().width = Len.percent((float) fraction);
    }
    return fill;
  }

  /** Cubic easing in and out, from 0 to 1. */
  private static double ease(double x) {
    return x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2;
  }
}
