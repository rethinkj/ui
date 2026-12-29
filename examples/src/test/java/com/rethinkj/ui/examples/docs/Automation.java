package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;
import static com.rethinkj.ui.timeline.AutomationCurve.Shape.HOLD;

import com.rethinkj.ui.El;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.ValueRange;
import com.rethinkj.ui.timeline.AutomationCurve;
import com.rethinkj.ui.timeline.AutomationCurve.Point;
import com.rethinkj.ui.timeline.AutomationLane;
import com.rethinkj.ui.timeline.Ruler;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeViewport;
import java.util.List;
import java.util.Locale;

final class Automation {
  // docs:start automation-lane
  final TimeViewport viewport = new TimeViewport(24);
  final TimeGrid beats = TimeGrid.beats(4, 4);
  final AutomationLane.State selection = new AutomationLane.State();
  final ValueRange gain = ValueRange.stops(0.1, -60, -30, -18, -12, -6, 0, 6);
  double position = 14;
  AutomationCurve curve = new AutomationCurve(List.of(
      new Point(1, 0.18),
      new Point(4, 0.7, HOLD),
      new Point(7, 0.36),
      new Point(10, 0.65),
      new Point(12, 0.5),
      new Point(16, 0.9, HOLD),
      new Point(19, 0.45),
      new Point(20, 0.58),
      new Point(23, 0.15)));

  El lane() {
    return AutomationLane.automationLane(
        viewport,
        beats,
        selection,
        curve,
        this::edit,
        AutomationLane.options().playhead(position).format(this::decibels));
  }

  void edit(AutomationCurve updated) {
    curve = updated;
  }

  String decibels(double value) {
    return String.format(Locale.ROOT, "%+.1f dB", gain.valueAt(value));
  }
  // docs:end automation-lane

  Automation() {
    selection.select(5);
  }

  void seek(double time) {
    position = time;
  }

  static El view(Automation state) {
    Theme theme = Theme.CURRENT.get();
    return col()
        .wFull()
        .hFull()
        .padding(theme.space().l())
        .fill(theme.surface().panel())
        .child(row()
            .wFull()
            .center()
            .gap(theme.space().m())
            .child(label(Label.Variant.STRONG, "Volume"))
            .child(label(Label.Variant.SMALL, "Lead"))
            .child(el().grow(1))
            .child(label(Label.Variant.MONO, state.decibels(state.curve.valueAt(state.position)))
                .color(theme.accent().edge())))
        .child(el().h(theme.space().m()))
        .child(Ruler.ruler(state.viewport, state.beats, state.position, state::seek))
        .child(state.lane().h(124));
  }
}
