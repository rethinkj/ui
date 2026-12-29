package com.rethinkj.ui.examples;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.examples.StudioSession.KEYS;
import static com.rethinkj.ui.examples.StudioSession.MAIN;
import static com.rethinkj.ui.examples.StudioSession.TRACKS;
import static com.rethinkj.ui.kit.Button.Variant.GHOST;
import static com.rethinkj.ui.kit.Button.Variant.PRIMARY;
import static com.rethinkj.ui.kit.Label.Variant.MONO;
import static com.rethinkj.ui.kit.Label.Variant.SMALL;
import static com.rethinkj.ui.kit.Label.Variant.STRONG;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Band;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.examples.StudioSession.Channel;
import com.rethinkj.ui.kit.AppIcon;
import com.rethinkj.ui.kit.Button;
import com.rethinkj.ui.kit.Fader;
import com.rethinkj.ui.kit.Knob;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.LevelMeter;
import com.rethinkj.ui.kit.NumberField;
import com.rethinkj.ui.kit.Segmented;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.TitleBar;
import com.rethinkj.ui.kit.Toggle;
import com.rethinkj.ui.kit.ValueRange;
import com.rethinkj.ui.kit.Waveform;
import com.rethinkj.ui.render.GpuPresenter;
import com.rethinkj.ui.text.TextRendering;
import com.rethinkj.ui.timeline.AutomationLane;
import com.rethinkj.ui.timeline.ClipLane;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import com.rethinkj.ui.timeline.OverviewBar;
import com.rethinkj.ui.timeline.PianoRoll;
import com.rethinkj.ui.timeline.Ruler;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeSpan;
import com.rethinkj.ui.timeline.Timeline;
import com.rethinkj.ui.window.Window;
import com.rethinkj.ui.window.WindowLoop;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A silent studio with editable clips and notes on one clock, a clip inspector and a mixer. */
public final class Studio {
  private static final ValueRange GAIN =
      ValueRange.stops(0.1, -60, -30, -18, -12, -6, 0, 6).origin(0);
  private static final ValueRange PAN = ValueRange.linear(-100, 100, 1).origin(0);

  private final StudioSession state;
  private final Theme theme = Theme.CURRENT.get();
  private final TimeGrid grid;
  private final float header = 3 * theme.size().control();

  private Studio(StudioSession state) {
    this.state = state;
    grid = state.grid();
  }

  static App<StudioSession> app(StudioSession state) {
    state.app = new App<>(state, session -> new Studio(session).view())
        .provide(Theme.CURRENT, session -> session.dark ? Theme.DARK : Theme.LIGHT);
    return state.app;
  }

  public static void main(String[] args) throws IOException {
    App<StudioSession> app = app(new StudioSession());
    app.textRendering(TextRendering.LINUX);
    if (Script.handle(args, app)) {
      return;
    }
    app.textRendering(TextRendering.platform());
    Window.Options options = Identity.options(
            Studio.class, "Studio", Identity.VIOLET, Symbol.SPEAKER_2)
        .frameless()
        .minimumSize(960, 720);
    try (Window window = Window.open("Studio", 1440, 856, options);
        GpuPresenter presenter = new GpuPresenter(window)) {
      WindowLoop.run(window, app, presenter);
    }
  }

  private El view() {
    El title = TitleBar.titleBar(
        AppIcon.appIcon(16, Identity.VIOLET, Symbol.SPEAKER_2),
        "Studio",
        Button.icon(
            GHOST,
            state.dark ? Symbol.WEATHER_SUNNY : Symbol.WEATHER_MOON,
            state.dark ? "Light theme" : "Dark theme",
            state::toggleTheme));
    return col()
        .wFull()
        .hFull()
        .fill(theme.surface().window())
        .onKey(this::shortcut)
        .child(title)
        .child(transport())
        .child(row()
            .wFull()
            .grow(1)
            .minSize(0, 0)
            .child(editors())
            .child(col()
                .w(536)
                .hFull()
                .shrink(0)
                .clip()
                .border(0, 0, 0, theme.size().stroke(), theme.border().strong())
                .fill(theme.surface().panel())
                .child(inspector())
                .child(mixer())));
  }

  private boolean shortcut(Key key) {
    if (key.modifiers() == 0 && key.name().equals("Space")) {
      if (!key.repeat()) {
        state.togglePlay();
      }
      return true;
    }
    if (key.modifiers() == Key.CONTROL && key.name().equals("Z")) {
      state.undo();
      return true;
    }
    if (key.modifiers() == Key.CONTROL && key.name().equals("Y")) {
      state.redo();
      return true;
    }
    return false;
  }

  private El transport() {
    return row()
        .wFull()
        .shrink(0)
        .align(Style.Align.CENTER)
        .gap(theme.space().m())
        .padding(theme.space().m(), theme.space().l())
        .fill(theme.surface().panel())
        .border(0, 0, theme.size().stroke(), 0, theme.border().divider())
        .child(Button.button(
                PRIMARY,
                state.playing ? Symbol.PAUSE : Symbol.PLAY,
                state.playing ? "Pause" : "Play",
                state::togglePlay)
            .w(86))
        .child(Button.icon(GHOST, Symbol.STOP, "Stop", state::stop))
        .child(Toggle.toggle(state.loop != null, "Loop", state::toggleLoop))
        .child(rule())
        .child(label(MONO, grid.format(state.position))
            .key("position")
            .w(64)
            .color(theme.accent().edge())
            .textAlign(Style.Align.CENTER))
        .child(NumberField.numberField(
                "Tempo",
                state.tempoField,
                StudioSession.SLOWEST,
                StudioSession.FASTEST,
                1,
                state.tempoDraft,
                state::setTempo)
            .w(110))
        .child(label(SMALL, "BPM"))
        .child(rule())
        .child(label(SMALL, "Snap"))
        .child(
            Segmented.segmented(List.of("1/16", "1/16 T"), state.triplets ? 1 : 0, state::setGrid))
        .child(rule())
        .child(Button.icon(
            GHOST, Symbol.ARROW_UNDO, "Undo edit", state.canUndo() ? state::undo : null))
        .child(Button.icon(
            GHOST, Symbol.ARROW_REDO, "Redo edit", state.canRedo() ? state::redo : null))
        .child(el().grow(1))
        .child(label(SMALL, "Silent demo").ellipsis());
  }

  private El rule() {
    return el().w(theme.size().stroke())
        .h(theme.size().controlSmall())
        .margin(0, theme.space().s(), 0, theme.space().s())
        .fill(theme.border().divider());
  }

  // docs:start studio-editors
  private El editors() {
    El timeline = Timeline.timeline(
        state.viewport,
        grid,
        TRACKS.size() + 1,
        this::track,
        Timeline.options()
            .headers(header, caption("Tracks"))
            .trackHeight(72)
            .playhead(state.position, state::seek)
            .ruler(Ruler.options().loop(state.loop, state.loopEditor())));
    El piano = PianoRoll.pianoRoll(
        state.viewport,
        grid,
        state.sequence,
        state.piano,
        state::editNotes,
        PianoRoll.options()
            .color(color(KEYS))
            .playhead(state.position, state::seek)
            .rowHeight(20)
            .velocityLane(70)
            .onCreate(state::insertNote));
    return col()
        .grow(1)
        .basis(0)
        .minSize(0, 0)
        .hFull()
        .clip()
        .child(overview())
        .child(col().wFull().h(336).shrink(0).child(timeline))
        .child(col().wFull().grow(1).basis(0).minSize(0, 0).clip().child(piano));
  }
  // docs:end studio-editors

  private El caption(String text) {
    return col().wFull().hFull().center().child(label(STRONG, text));
  }

  private El overview() {
    List<Band> marks = new ArrayList<>();
    for (Clip clip : state.layout.clips()) {
      int track = TRACKS.indexOf(clip.track());
      float top = track * 4f + 1;
      marks.add(new Band(
          (float) clip.span().start(),
          top,
          top + 3,
          (float) clip.span().end(),
          top,
          top + 3,
          color(track)));
    }
    El map = el().segmentSpace((float) state.viewport.duration(), TRACKS.size() * 4f + 1)
        .bands(marks);
    return row()
        .wFull()
        .shrink(0)
        .align(Style.Align.CENTER)
        .child(label(SMALL, "Overview").w(header).textAlign(Style.Align.CENTER))
        .child(OverviewBar.overviewBar(state.viewport, grid, map).grow(1).basis(0));
  }

  private Timeline.Track track(int index) {
    if (index == KEYS) {
      El lane = AutomationLane.automationLane(
              state.viewport,
              grid,
              state.automation,
              state.curve,
              state::editCurve,
              AutomationLane.options()
                  .color(color(KEYS))
                  .format(Studio::trim)
                  .onGesture(state::gesture))
          .hFull();
      return new Timeline.Track("keys-level", header(KEYS, decibels(state.keysTrim())), lane);
    }
    String name = TRACKS.get(index);
    El clips = ClipLane.clipLane(
        state.viewport,
        grid,
        state.layout,
        name,
        state.clips,
        state::editClips,
        ClipLane.options().color(color(index)).content(this::signal));
    return new Timeline.Track(name, header(index, decibels(state.channels.get(index).gain)), clips);
  }

  private El header(int index, String value) {
    Channel channel = state.channels.get(index);
    return row()
        .wFull()
        .hFull()
        .clip()
        .align(Style.Align.CENTER)
        .gap(theme.space().m())
        .child(el().w(theme.space().s()).hFull().fill(color(index)))
        .child(col()
            .gap(theme.space().s())
            .grow(1)
            .minSize(0, 0)
            .child(label(STRONG, index == KEYS ? "Keys trim" : channel.name).ellipsis())
            .child(label(SMALL, value).ellipsis()));
  }

  private El signal(Clip clip, TimeSpan visible) {
    Waveform.Peaks peaks = state.sources.get(clip.id());
    long from = (long) (clip.span().position(visible.start()) * peaks.frames());
    long to = (long) Math.ceil(clip.span().position(visible.end()) * peaks.frames());
    return Waveform.waveform(
        peaks,
        state.drawings.get(clip.id()),
        Waveform.options().window(from, to).color(color(TRACKS.indexOf(clip.track()))));
  }

  private El inspector() {
    El box = col()
        .wFull()
        .h(188)
        .shrink(0)
        .clip()
        .padding(theme.space().l())
        .gap(theme.space().m())
        .border(0, 0, theme.size().stroke(), 0, theme.border().strong());
    Clip clip = state.selectedClip();
    if (clip == null) {
      String message = state.clips.selected().isEmpty()
          ? "Select a clip to inspect its waveform"
          : state.clips.selected().size() + " clips selected";
      return box.center().child(label(Label.Variant.MUTED, message));
    }
    int color = color(TRACKS.indexOf(clip.track()));
    El waveform = el().wFull()
        .grow(1)
        .minSize(0, 0)
        .clip()
        .radius(theme.radius().small())
        .fill(theme.surface().input())
        .child(Waveform.waveform(
                state.sources.get(clip.id()), state.detail, Waveform.options().color(color))
            .label(clip.label()));
    double share = clip.span().position(state.position);
    if (share >= 0 && share < 1) {
      El marker = el().absolute(0, 0)
          .w(theme.size().indicator())
          .hFull()
          .fill(theme.text().primary());
      marker.style().left = Len.percent((float) share);
      waveform.child(marker);
    }
    return box.child(row()
            .wFull()
            .align(Style.Align.CENTER)
            .child(label(STRONG, "Selected clip"))
            .child(el().grow(1))
            .child(label(SMALL, clip.track()).color(color)))
        .child(waveform)
        .child(row()
            .wFull()
            .align(Style.Align.CENTER)
            .child(label(STRONG, clip.label()).key("clip-name"))
            .child(el().grow(1))
            .child(label(
                    MONO,
                    grid.format(clip.span().start()) + " – "
                        + grid.format(clip.span().end()))
                .key("clip-span")));
  }

  private El mixer() {
    El channels = row().wFull().grow(1).basis(0).minSize(0, 0).clip();
    List<List<LevelMeter.Channel>> readings = state.readings();
    for (int index = 0; index < state.channels.size(); index++) {
      channels.child(strip(index, readings.get(index)));
    }
    return col()
        .wFull()
        .grow(1)
        .minSize(0, 0)
        .child(row()
            .wFull()
            .align(Style.Align.CENTER)
            .padding(theme.space().l())
            .child(label(STRONG, "Mixer"))
            .child(el().grow(1))
            .child(label(SMALL, "Stereo · dB")))
        .child(channels);
  }

  // docs:start studio-strip
  private El strip(int index, List<LevelMeter.Channel> readings) {
    Channel channel = state.channels.get(index);
    El pan = Knob.knob(channel.pan, PAN, channel::pan, Knob.options().ticks().readout(Studio::pan))
        .label(channel.name + " pan");
    El fader = Fader.fader(channel.gain, GAIN, channel::gain, Fader.options().scale())
        .label(channel.name + " gain")
        .hFull();
    El meter = LevelMeter.levelMeter(
            readings, LevelMeter.options().segmented().scale(GAIN, -12, -3))
        .hFull();
    return col()
        .key("strip-" + channel.name)
        .grow(1)
        .basis(0)
        .minSize(0, 0)
        .hFull()
        .clip()
        .align(Style.Align.CENTER)
        .gap(theme.space().m())
        .fill(index == MAIN ? theme.surface().band() : theme.surface().panel())
        .border(0, 0, 0, theme.size().stroke(), theme.border().divider())
        .child(el().wFull().h(theme.space().s()).fill(color(index)))
        .child(label(STRONG, channel.name))
        .child(pan)
        .child(row().grow(1).basis(0).minSize(0, 0).gap(theme.space().s()).children(fader, meter))
        .child(label(MONO, decibels(channel.gain)))
        .child(switches(channel, index == MAIN));
  }
  // docs:end studio-strip

  private El switches(Channel channel, boolean main) {
    El actions = row()
        .gap(theme.space().s())
        .padding(0, 0, theme.space().l(), 0)
        .child(
            Button.toggle(null, "M", channel.muted, channel::mute).label("Mute " + channel.name));
    if (!main) {
      actions.child(
          Button.toggle(null, "S", channel.solo, channel::solo).label("Solo " + channel.name));
    }
    return actions;
  }

  private int color(int index) {
    return index == MAIN ? theme.accent().edge() : theme.chart().color(index);
  }

  private static String pan(double value) {
    return value == 0 ? "Center" : (int) Math.abs(value) + (value < 0 ? " L" : " R");
  }

  private static String decibels(double value) {
    return String.format(Locale.ROOT, "%+.1f dB", value);
  }

  private static String trim(double value) {
    return decibels(StudioSession.trim(value));
  }
}
