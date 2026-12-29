package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Waveform;
import com.rethinkj.ui.timeline.ClipLane;
import com.rethinkj.ui.timeline.ClipLayout;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import com.rethinkj.ui.timeline.Ruler;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeSpan;
import com.rethinkj.ui.timeline.TimeViewport;
import com.rethinkj.ui.timeline.Timeline;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

final class Clips {
  // docs:start clip-lane
  final TimeViewport viewport = new TimeViewport(24);
  final TimeGrid grid = TimeGrid.beats(4, 4);
  final ClipLane.State selection = new ClipLane.State();
  ClipLayout layout = new ClipLayout(
      List.of("Drums", "Bass", "Lead"),
      List.of(
          new Clip("beat", "Drums", new TimeSpan(0, 8), "Break"),
          new Clip("fill", "Drums", new TimeSpan(8, 12), "Fill"),
          new Clip("return", "Drums", new TimeSpan(14, 23), "Break 2"),
          new Clip("low", "Bass", new TimeSpan(4, 12), "Sub"),
          new Clip("rise", "Bass", new TimeSpan(12, 20), "Drive"),
          new Clip("theme", "Lead", new TimeSpan(2, 6), "Intro"),
          new Clip("take", "Lead", new TimeSpan(8, 16), "Take 1"),
          new Clip("tail", "Lead", new TimeSpan(18, 22), "Tail")));

  Timeline.Track track(int index) {
    String name = layout.tracks().get(index);
    int color = Theme.CURRENT.get().chart().color(index);
    El lane = ClipLane.clipLane(
        viewport,
        grid,
        layout,
        name,
        selection,
        this::edit,
        ClipLane.options().color(color).content(this::signal));
    return new Timeline.Track(name, header(name, color), lane);
  }

  void edit(ClipLane.Edit edit) {
    layout = layout.apply(edit);
  }
  // docs:end clip-lane

  private final Map<String, Waveform.State> drawings = new HashMap<>();
  private final Map<String, Waveform.Peaks> signals = new HashMap<>();
  private double position = 10.5;
  private TimeSpan loop = new TimeSpan(8, 16);

  Clips() {
    selection.select(Set.of("take"));
    for (Clip clip : layout.clips()) {
      drawings.put(clip.id(), new Waveform.State());
      signals.put(clip.id(), peaks(clip.id().hashCode(), layout.tracks().indexOf(clip.track())));
    }
  }

  static El view(Clips state) {
    return Timeline.timeline(
        state.viewport,
        state.grid,
        state.layout.tracks().size(),
        state::track,
        Timeline.options()
            .trackHeight(78)
            .headers(108, state.heading())
            .playhead(state.position, state::seek)
            .ruler(Ruler.options().loop(state.loop, state::setLoop)));
  }

  void seek(double time) {
    position = time;
  }

  void setLoop(TimeSpan span) {
    loop = span;
  }

  private El heading() {
    return col()
        .hFull()
        .justify(Style.Content.CENTER)
        .padding(0, Theme.CURRENT.get().space().l())
        .child(label(Label.Variant.STRONG, "Tracks"));
  }

  private El header(String name, int color) {
    Theme theme = Theme.CURRENT.get();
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
        .child(label(Label.Variant.STRONG, name));
  }

  // docs:start clip-waveform
  private El signal(Clip clip, TimeSpan visible) {
    Waveform.Peaks peaks = signals.get(clip.id());
    double framesPerBeat = peaks.frames() / clip.span().length();
    long start = (long) ((visible.start() - clip.span().start()) * framesPerBeat);
    long end =
        Math.min(peaks.frames(), Math.round((visible.end() - clip.span().start()) * framesPerBeat));
    int color = Theme.CURRENT.get().chart().color(layout.tracks().indexOf(clip.track()));
    return Waveform.waveform(
        peaks, drawings.get(clip.id()), Waveform.options().window(start, end).color(color));
  }
  // docs:end clip-waveform

  private static Waveform.Peaks peaks(int seed, int track) {
    Random noise = new Random(seed);
    float[] samples = new float[8192];
    for (int i = 0; i < samples.length; i++) {
      double age = (i % 1024) / 1024.0;
      double level = switch (track) {
        case 0 -> Math.exp(-age * 5);
        case 1 -> (0.32 + Math.sin(age * Math.PI) * 0.6) * (i / 1024 % 3 == 2 ? 0.45 : 1);
        default -> Math.pow(Math.sin(i * 0.0016), 2) * 0.78 + 0.06;
      };
      samples[i] = (float) ((noise.nextDouble() * 2 - 1) * level);
    }
    return Waveform.Peaks.of(samples);
  }
}
