package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.El;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.timeline.Ruler;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeSpan;
import com.rethinkj.ui.timeline.TimeViewport;

/** The same control in musical time and in seconds. */
final class Rulers {
  // docs:start ruler
  final TimeViewport viewport = new TimeViewport(24);
  final TimeGrid beats = TimeGrid.beats(4, 4);
  double position = 10.25;
  TimeSpan loop = new TimeSpan(4, 16);

  El bars() {
    return Ruler.ruler(
        viewport, beats, position, this::seek, Ruler.options().loop(loop, this::setLoop));
  }

  void seek(double time) {
    position = time;
  }

  void setLoop(TimeSpan span) {
    loop = span;
  }
  // docs:end ruler

  // docs:start ruler-ticks
  static TimeGrid sixteenths(boolean triplets) {
    int ticksPerQuarter = 960;
    int divisions = triplets ? 6 : 4;
    return TimeGrid.beats(4, divisions, ticksPerQuarter);
  }
  // docs:end ruler-ticks

  final TimeViewport recording = new TimeViewport(120);
  final TimeGrid seconds = TimeGrid.seconds(0.01);
  double elapsed = 63.75;

  Rulers() {
    recording.show(new TimeSpan(55, 67));
  }

  void scrub(double time) {
    elapsed = time;
  }

  static El view(Rulers state) {
    Theme theme = Theme.CURRENT.get();
    return col()
        .wFull()
        .hFull()
        .padding(theme.space().l())
        .gap(theme.space().l())
        .fill(theme.surface().panel())
        .child(scale("Bars and beats", state.beats.format(state.position), state.bars()))
        .child(scale(
            "Minutes and seconds",
            state.seconds.format(state.elapsed),
            Ruler.ruler(state.recording, state.seconds, state.elapsed, state::scrub)));
  }

  private static El scale(String title, String value, El ruler) {
    Theme theme = Theme.CURRENT.get();
    return col()
        .wFull()
        .gap(theme.space().s())
        .child(row()
            .wFull()
            .center()
            .child(label(Label.Variant.STRONG, title))
            .child(el().grow(1))
            .child(label(Label.Variant.MONO, value).color(theme.accent().edge())))
        .child(ruler.radius(theme.radius().small()).clip());
  }
}
