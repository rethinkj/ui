package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.Style;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/**
 * The steps of a wizard, with labels below a row of numbered circles. Check marks replace
 * completed numbers. A ring around the current number has one arc per step, with a thicker arc
 * for the current step. The app supplies the current index on each build and decides which steps
 * the user can visit. It also supplies the pages, validation and actions such as Back and Next.
 *
 * <p>Tab reaches the steps once, initially at the current step. Left and Right move the focus
 * between available steps, Home and End go to the ends, and Enter or Space requests a change.
 * A pointer press focuses the step and makes the same request.
 */
public final class Stepper {

  private Stepper() {}

  /** Keeps the keyboard position between builds, one per stepper. */
  public static final class State {
    private final Roving<Integer> keys = Roving.horizontal();

    private void navigation(Theme theme, El bar, Roving.Stops<Integer> stops, int current) {
      for (int index = 0; index < stops.size(); index++) {
        int stop = index;
        stops
            .get(stop)
            .focusable()
            .focusRing(theme.accent().edge())
            .focusRingGap(theme.size().ringGap())
            .onFocusIn(() -> keys.at(stop, stops.id(stop)));
      }
      if (!stops.contains(keys.active())) {
        keys.at(current);
      }
      keys.apply(bar, stops);
    }
  }

  /** A wizard that lets the user return to any completed step. */
  public static El stepper(List<String> steps, int current, State state, IntConsumer onSelect) {
    return stepper(steps, current, state, index -> index < current, onSelect);
  }

  /**
   * A wizard with its own rules for which steps the user can visit.
   *
   * @param steps short labels in order
   * @param current zero-based index of the current step, or the number of steps when all are
   *     complete. Earlier steps are complete and later ones pending.
   * @param state kept by the app between builds
   * @param canVisit tested at build time for each step other than the current one
   * @param onSelect receives the requested index. Only the app can change {@code current}.
   *     Pass null to show progress without navigation.
   */
  public static El stepper(
      List<String> steps, int current, State state, IntPredicate canVisit, IntConsumer onSelect) {
    if (steps.isEmpty() || current < 0 || current > steps.size()) {
      throw new IllegalArgumentException("Expected a step in the list or its end.");
    }
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    Theme.StepColors colors = theme.stepColors();
    El bar = row().role("navigation").label(texts.stepper()).wFull();
    Roving.Stops<Integer> stops = new Roving.Stops<>();
    boolean navigable = false;
    for (int index = 0; index < steps.size(); index++) {
      boolean allowed = index != current && onSelect != null && canVisit.test(index);
      El track = track(theme, colors, index, current, steps.size());
      El step = step(theme, texts, track, steps.get(index), index, current, allowed)
          .position(index + 1, steps.size());
      if (allowed || index == current) {
        stops.add(step, index);
      }
      if (allowed) {
        navigable = true;
        int target = index;
        step.cursor(Cursor.POINTER)
            .onPress(() -> onSelect.accept(target))
            .motion(theme.motion().feedback())
            .whenHovered(e -> e.fill(theme.surface().hover()))
            .whenPressed(e -> e.fill(theme.surface().pressed()));
      }
      bar.child(step);
    }
    if (navigable) {
      state.navigation(theme, bar, stops, current);
    }
    return bar.disabled(!navigable);
  }

  private static El step(
      Theme theme, Texts texts, El track, String text, int index, int current, boolean allowed) {
    boolean here = index == current;
    float gap = theme.space().s();
    El words = label(here ? Label.Variant.STRONG : Label.Variant.NORMAL, text)
        .color(
            here
                ? theme.text().primary()
                : allowed ? theme.text().label() : theme.text().muted())
        .ellipsis()
        .minSize(0, 0);
    El step = col()
        .key("step-" + index)
        .role("button")
        .label(text)
        .current(here)
        .disabled(!here && !allowed)
        .basis(0)
        .grow(1)
        .minSize(theme.size().controlSmall() + 2 * gap, 0)
        .gap(gap)
        .radius(theme.radius().medium())
        .children(track, row().padding(0, gap).justify(Style.Content.CENTER).child(words));
    if (!here) {
      step.value(index < current ? texts.stepCompleted() : texts.stepPending());
    }
    return Tooltip.whenShortened(step, text);
  }

  // Each step owns half of each adjoining line. Leave the outside halves blank so that the
  // circles stay centered above their labels, including at the ends.
  private static El track(Theme theme, Theme.StepColors colors, int index, int current, int count) {
    float stroke = theme.size().stroke();
    float side = theme.size().controlSmall() + 2 * theme.space().s();
    int left = index == 0
        ? Colors.TRANSPARENT
        : index <= current ? colors.completedLine() : colors.pendingLine();
    int right = index == count - 1
        ? Colors.TRANSPARENT
        : index < current ? colors.completedLine() : colors.pendingLine();
    El marker = el().size(side, side).shrink(0).center();
    if (index == current) {
      ring(theme, marker, side, current, count, colors.pendingLine());
    }
    marker.child(circle(theme, colors, index, current));
    return row()
        .center()
        .gap(index == current ? theme.space().s() + stroke : 0)
        .children(
            el().grow(1).h(stroke).radius(0, stroke, stroke, 0).fill(left),
            marker,
            el().grow(1).h(stroke).radius(stroke, 0, 0, stroke).fill(right));
  }

  private static El circle(Theme theme, Theme.StepColors colors, int index, int current) {
    float side = theme.size().controlSmall();
    El circle = el().size(side, side).radius(side / 2).center();
    if (index < current) {
      int success = theme.status().success();
      return circle
          .border(theme.size().stroke(), success)
          .child(Icon.icon(Symbol.CHECKMARK).color(success));
    }
    El number = label(Label.Variant.SMALL, Integer.toString(index + 1))
        .font(theme.type().strong().font().get())
        .fontFeatures("+tnum");
    if (index == current) {
      Theme.Accent accent = theme.accent();
      return circle
          .background(Background.linear(
              Len.ZERO, Len.ZERO, Len.ZERO, Len.percent(1), accent.color(), accent.pressed()))
          .child(number.color(theme.text().onAccent()));
    }
    return circle.border(theme.size().stroke(), colors.pendingCircle()).child(number);
  }

  private static void ring(
      Theme theme, El marker, float side, int current, int count, int pending) {
    float turn = 1f / count;
    for (int i = 0; i < count; i++) {
      boolean here = i == current;
      int color = here ? theme.accent().edge() : i < current ? theme.status().success() : pending;
      float extra = here ? theme.size().stroke() : 0;
      float diameter = side + 2 * extra;
      float width = theme.size().indicator() + extra;
      float gap = Math.min(here ? 0.030f : 0.022f, turn / 4);
      float start = (float) i / count + gap;
      float end = (i + 1f) / count - gap;
      El arc = el().absolute(-extra, -extra)
          .size(diameter, diameter)
          .radius(diameter / 2)
          .border(width, color)
          .arc(start, end - start);
      // Round the ends with dots only while the gap is wide enough for both halves.
      if (gap * Math.TAU * (diameter - width) > width) {
        arc.segments(cap(diameter, width, start, color), cap(diameter, width, end, color));
      }
      marker.child(arc);
    }
  }

  private static Segment cap(float diameter, float width, float turn, int color) {
    float radius = (diameter - width) / 2;
    float x = diameter / 2 + radius * (float) Math.sin(turn * Math.TAU);
    float y = diameter / 2 - radius * (float) Math.cos(turn * Math.TAU);
    return new Segment(x, y, x, y, width, color);
  }
}
