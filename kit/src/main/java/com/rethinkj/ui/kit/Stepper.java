package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/**
 * The steps of a wizard in order, with a check mark for each completed step, the current number
 * in the accent and the pending numbers outlined. The app supplies the current index on each
 * build and decides which steps the user can visit. It also supplies the pages, validation and
 * actions such as Back and Next.
 *
 * <p>Tab reaches the steps once, initially at the current step. Left and Right move the focus
 * between available steps, Home and End go to the ends, and Enter or Space requests a change.
 * A pointer press focuses the step and makes the same request.
 */
public final class Stepper {

  private Stepper() {}

  /** Keeps the keyboard position between builds, one per stepper. */
  public static final class State {
    private final Roving keys = new Roving();

    private void navigation(Theme theme, El bar, List<El> stops, List<Integer> ids, int current) {
      for (int index = 0; index < stops.size(); index++) {
        int stop = index;
        stops
            .get(stop)
            .focusable()
            .focusRing(theme.accent().edge())
            .onFocusIn(() -> keys.at(stop, ids.get(stop)));
      }
      if (!ids.contains(keys.active())) {
        keys.at(current);
      }
      keys.apply(bar, stops, ids);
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
    El bar = row()
        .role("navigation")
        .label(texts.stepper())
        .wFull()
        .gap(theme.space().s())
        .align(Style.Align.CENTER);
    List<El> stops = new ArrayList<>();
    List<Integer> ids = new ArrayList<>();
    boolean navigable = false;
    for (int index = 0; index < steps.size(); index++) {
      if (index > 0) {
        bar.child(connector(theme, index <= current));
      }
      boolean allowed = index != current && onSelect != null && canVisit.test(index);
      El step = step(theme, texts, steps.get(index), index, current, allowed)
          .position(index + 1, steps.size());
      if (allowed || index == current) {
        stops.add(step);
        ids.add(index);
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
      state.navigation(theme, bar, stops, ids, current);
    }
    return bar.disabled(!navigable);
  }

  private static El connector(Theme theme, boolean completed) {
    return el().grow(1)
        .h(theme.size().indicator())
        .fill(completed ? theme.status().success() : theme.border().control());
  }

  private static El step(
      Theme theme, Texts texts, String text, int index, int current, boolean allowed) {
    boolean here = index == current;
    El words = label(here ? Label.Variant.STRONG : Label.Variant.NORMAL, text)
        .color(here || allowed ? theme.text().primary() : theme.text().muted())
        .ellipsis()
        .minSize(0, 0);
    El step = row()
        .key("step-" + index)
        .role("button")
        .label(text)
        .current(here)
        .disabled(!here && !allowed)
        .h(theme.size().control())
        .minSize(
            theme.size().controlSmall() + 2 * theme.space().s() + theme.space().m(), 0)
        .padding(0, theme.space().s())
        .gap(theme.space().m())
        .align(Style.Align.CENTER)
        .radius(theme.radius().medium())
        .children(marker(theme, index, current), words);
    if (!here) {
      step.value(index < current ? texts.stepCompleted() : texts.stepPending());
    }
    return Tooltip.whenShortened(step, text);
  }

  private static El marker(Theme theme, int index, int current) {
    float side = theme.size().controlSmall();
    El circle = el().size(side, side).shrink(0).radius(side / 2).center();
    if (index < current) {
      Theme.Tone success = theme.badge().success();
      return circle
          .fill(success.soft())
          .child(Icon.icon(Symbol.CHECKMARK).color(success.softText()));
    }
    El number = label(Label.Variant.SMALL, Integer.toString(index + 1));
    if (index == current) {
      return circle.fill(theme.accent().color()).child(number.color(theme.text().onAccent()));
    }
    return circle.border(theme.size().stroke(), theme.border().strong()).child(number);
  }
}
