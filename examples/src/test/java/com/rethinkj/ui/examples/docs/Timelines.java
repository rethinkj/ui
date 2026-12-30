package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;
import static com.rethinkj.ui.timeline.AutomationCurve.Shape.HOLD;

import com.rethinkj.ui.El;
import com.rethinkj.ui.ScrollState;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.AutomationCurve;
import com.rethinkj.ui.timeline.AutomationCurve.Point;
import com.rethinkj.ui.timeline.AutomationLane;
import com.rethinkj.ui.timeline.Ruler;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeSpan;
import com.rethinkj.ui.timeline.TimeViewport;
import com.rethinkj.ui.timeline.Timeline;
import java.util.ArrayList;
import java.util.List;

final class Timelines {
  // docs:start timeline
  final TimeViewport viewport = new TimeViewport(24);
  final ScrollState tracks = new ScrollState();
  final TimeGrid beats = TimeGrid.beats(4, 4);
  final List<Parameter> parameters = parameters();
  double position = 9.5;
  TimeSpan loop = new TimeSpan(4, 16);

  static El view(Timelines state) {
    return Timeline.timeline(
        state.viewport,
        state.beats,
        state.parameters.size(),
        state::track,
        Timeline.options()
            .headers(136, state.corner())
            .trackHeight(72)
            .playlistWheel(state.tracks, state.beats.step())
            .coalesceWheelTurns()
            .playhead(state.position, state::seek)
            .ruler(Ruler.options().loop(state.loop, state::setLoop)));
  }

  Timeline.Track track(int index) {
    Parameter parameter = parameters.get(index);
    int color = Theme.CURRENT.get().chart().color(index);
    El lane = AutomationLane.automationLane(
            viewport,
            beats,
            parameter.selection,
            parameter.curve,
            parameter::update,
            AutomationLane.options().color(color))
        .hFull();
    return new Timeline.Track(parameter.name, header(parameter, color), lane);
  }

  void seek(double time) {
    position = time;
  }

  void setLoop(TimeSpan span) {
    loop = span;
  }
  // docs:end timeline

  El corner() {
    return col()
        .wFull()
        .hFull()
        .justify(Style.Content.CENTER)
        .padding(0, Theme.CURRENT.get().space().l())
        .child(label(Label.Variant.STRONG, "Parameters"));
  }

  El header(Parameter parameter, int color) {
    Theme theme = Theme.CURRENT.get();
    String value = Math.round(parameter.curve.valueAt(position) * 100) + "%";
    return row()
        .wFull()
        .hFull()
        .align(Style.Align.CENTER)
        .gap(theme.space().m())
        .padding(0, theme.space().l())
        .child(el().w(theme.space().s())
            .h(theme.size().controlLarge())
            .radius(theme.radius().small())
            .fill(color))
        .child(col()
            .gap(theme.space().s())
            .child(label(Label.Variant.STRONG, parameter.name))
            .child(label(Label.Variant.MONO, value).color(color)));
  }

  static final class Parameter {
    final String name;
    final AutomationLane.State selection = new AutomationLane.State();
    AutomationCurve curve;

    Parameter(String name, Point... points) {
      this.name = name;
      curve = new AutomationCurve(List.of(points));
    }

    void update(AutomationCurve updated) {
      curve = updated;
    }
  }

  static List<Parameter> parameters() {
    List<Parameter> tracks = new ArrayList<>();
    tracks.add(new Parameter(
        "Volume",
        new Point(1, 0.1),
        new Point(4, 0.74, HOLD),
        new Point(8, 0.38),
        new Point(12, 0.85),
        new Point(16, 0.76),
        new Point(22, 0.22)));
    tracks.add(new Parameter(
        "Cutoff",
        new Point(1, 0.8),
        new Point(5, 0.3),
        new Point(8, 0.45),
        new Point(11, 0.75),
        new Point(15, 0.29),
        new Point(19, 0.5),
        new Point(23, 0.89)));
    tracks.add(new Parameter(
        "Delay send",
        new Point(2, 0.14, HOLD),
        new Point(6, 0.55, HOLD),
        new Point(10, 0.83, HOLD),
        new Point(14, 0.33, HOLD),
        new Point(19, 0.62),
        new Point(22, 0.15)));
    return tracks;
  }
}
