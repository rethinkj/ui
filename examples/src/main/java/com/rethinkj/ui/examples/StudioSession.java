package com.rethinkj.ui.examples;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.kit.LevelMeter;
import com.rethinkj.ui.kit.ValueField;
import com.rethinkj.ui.kit.Waveform;
import com.rethinkj.ui.timeline.AutomationCurve;
import com.rethinkj.ui.timeline.AutomationCurve.Point;
import com.rethinkj.ui.timeline.AutomationCurve.Shape;
import com.rethinkj.ui.timeline.AutomationLane;
import com.rethinkj.ui.timeline.ClipLane;
import com.rethinkj.ui.timeline.ClipLayout;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import com.rethinkj.ui.timeline.NoteSequence;
import com.rethinkj.ui.timeline.NoteSequence.Note;
import com.rethinkj.ui.timeline.PianoRoll;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeSpan;
import com.rethinkj.ui.timeline.TimeViewport;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/** The silent project in Studio. The transport runs on the app's clock, including in scripts. */
final class StudioSession {
  static final double PPQ = 960;
  static final int SLOWEST = 40;
  static final int FASTEST = 240;
  static final List<String> TRACKS = List.of("Drums", "Bass", "Air");
  static final int KEYS = TRACKS.size();
  static final int MAIN = KEYS + 1;

  final TimeViewport viewport = new TimeViewport(48 * PPQ);
  final ClipLane.State clips = new ClipLane.State();
  final PianoRoll.State piano = new PianoRoll.State();
  final AutomationLane.State automation = new AutomationLane.State();
  final ValueField.Draft tempoDraft = new ValueField.Draft();
  final Waveform.State detail = new Waveform.State();
  final Map<String, Waveform.State> drawings = new HashMap<>();
  final Map<String, Waveform.Peaks> sources = new HashMap<>();
  final List<Channel> channels = List.of(
      new Channel(TRACKS.get(0), -3.2, 0),
      new Channel(TRACKS.get(1), -5.8, -8),
      new Channel(TRACKS.get(2), -8.5, 28),
      new Channel("Keys", -2.4, -18),
      new Channel("Main", 0, 0));

  App<StudioSession> app;
  boolean dark = true;
  boolean triplets;
  boolean playing;
  int tempoField = 120;
  private int tempo = tempoField;
  double position = 10.5 * PPQ;
  TimeSpan loop = span(4, 16);
  private TimeSpan savedLoop;
  ClipLayout layout;
  NoteSequence sequence;
  AutomationCurve curve;
  private boolean tickPending;
  private double lastTime;
  private int serial;
  private ClipLane.Edit preview;
  private boolean editingNotes;
  private AutomationCurve beforeDrag;
  private final ArrayDeque<Snapshot> history = new ArrayDeque<>();
  private final ArrayDeque<Snapshot> future = new ArrayDeque<>();

  StudioSession() {
    viewport.show(span(0, 24));
    layout = new ClipLayout(
        TRACKS,
        List.of(
            clip("Pulse", 0, 0, 7.5),
            clip("Room", 0, 8, 15.5),
            clip("Fill", 0, 16, 20),
            clip("Break", 0, 22, 31),
            clip("Reprise", 0, 32, 46),
            clip("Sub", 1, 2, 8),
            clip("Drive", 1, 9, 15),
            clip("Sustain", 1, 16, 24),
            clip("Low", 1, 26, 34),
            clip("Return", 1, 36, 44),
            clip("Clouds", 2, 0, 5),
            clip("Shimmer", 2, 6, 14),
            clip("Wash", 2, 17, 23),
            clip("Swell", 2, 24, 39),
            clip("Tail", 2, 40, 48)));
    clips.select(Set.of("Shimmer"));
    curve = new AutomationCurve(List.of(
        new Point(0, 0.38),
        new Point(4 * PPQ, 0.76, Shape.HOLD),
        new Point(8 * PPQ, 0.48),
        new Point(11 * PPQ, 0.86),
        new Point(15 * PPQ, 0.64),
        new Point(19 * PPQ, 0.28),
        new Point(22 * PPQ, 0.72),
        new Point(32 * PPQ, 0.52),
        new Point(44 * PPQ, 0.8)));
    automation.select(3);
    sequence = exampleNotes();
    piano.topPitch(69);
    piano.select(Set.of("note-8", "note-9"));
  }

  private static TimeSpan span(double start, double end) {
    return new TimeSpan(start * PPQ, end * PPQ);
  }

  private Clip clip(String id, int track, double start, double end) {
    drawings.put(id, new Waveform.State());
    Random random = new Random(id.hashCode());
    float[] signal = new float[8192];
    for (int i = 0; i < signal.length; i++) {
      int pulse = i / 1024;
      double age = (i % 1024) / 1024.0;
      double level = switch (track) {
        case 0 -> Math.exp(-7 * age) + 0.24 * Math.exp(-12 * (age % 0.25));
        case 1 -> (0.18 + Math.sin(age * Math.PI) * 0.7) * (pulse % 3 == 2 ? 0.38 : 1);
        default -> 0.06 + 0.82 * Math.pow(Math.sin(i * 0.0007), 2);
      };
      signal[i] = (float) Math.clamp((random.nextDouble() * 2 - 1) * level, -1, 1);
    }
    sources.put(id, Waveform.Peaks.of(signal));
    return new Clip(id, TRACKS.get(track), span(start, end), id);
  }

  private static NoteSequence exampleNotes() {
    List<Note> notes = new ArrayList<>();
    Random random = new Random(317);
    for (int bar = 0; bar < 12; bar++) {
      for (int index = 0; index < 4; index++) {
        double start = 4.0 * bar + (index < 2 ? 0 : index - 0.5);
        double length = index < 2 ? 1.25 : 0.75;
        notes.add(new Note(
            "note-" + notes.size(),
            60 + index * 2 + random.nextInt(3),
            span(start, start + length),
            random.nextInt(48, 124)));
      }
    }
    return new NoteSequence(notes);
  }

  TimeGrid grid() {
    return TimeGrid.beats(4, triplets ? 6 : 4, PPQ);
  }

  void setGrid(int choice) {
    triplets = choice == 1;
  }

  void toggleTheme() {
    dark = !dark;
  }

  void toggleLoop() {
    if (loop == null) {
      setLoop(savedLoop == null ? viewport.visible() : savedLoop);
    } else {
      savedLoop = loop;
      loop = null;
    }
  }

  Consumer<TimeSpan> loopEditor() {
    // A canceled drag in an empty strip reports null to the original handler.
    TimeSpan disabled = savedLoop;
    return span -> {
      setLoop(span);
      if (span == null) {
        savedLoop = disabled;
      }
    };
  }

  void setLoop(TimeSpan span) {
    loop = span;
    savedLoop = null;
    if (playing && span != null && position >= span.end()) {
      seek(span.start());
    }
  }

  // docs:start studio-transport
  void seek(double ticks) {
    position = playing && loop != null && ticks >= loop.end() ? loop.start() : ticks;
    lastTime = app.time();
  }

  void togglePlay() {
    if (playing) {
      advance();
      playing = false;
      return;
    }
    if (loop != null && position >= loop.end()) {
      seek(loop.start());
    } else if (position == viewport.duration()) {
      seek(0);
    }
    playing = true;
    lastTime = app.time();
    scheduleTick();
  }

  private void scheduleTick() {
    if (playing && !tickPending) {
      tickPending = true;
      app.after(1.0 / 60, this::tick);
    }
  }

  private void tick() {
    tickPending = false;
    if (playing) {
      advance();
      scheduleTick();
    }
  }

  private void advance() {
    double now = app.time();
    position += (now - lastTime) * tempo * PPQ / 60;
    lastTime = now;
    if (loop != null && position >= loop.end()) {
      position = loop.start() + (position - loop.end()) % loop.length();
    } else if (position >= viewport.duration()) {
      position = viewport.duration();
      playing = false;
    }
  }
  // docs:end studio-transport

  void stop() {
    playing = false;
    seek(loop == null ? 0 : loop.start());
  }

  void setTempo(int beatsPerMinute) {
    tempoField = beatsPerMinute;
    if (beatsPerMinute < SLOWEST || beatsPerMinute > FASTEST) {
      return;
    }
    if (playing) {
      advance();
    }
    tempo = beatsPerMinute;
  }

  // docs:start studio-edit
  void editClips(ClipLane.Edit edit) {
    preview = edit.phase() == ClipLane.Phase.PREVIEW ? edit : null;
    if (edit.phase() == ClipLane.Phase.COMMIT) {
      remember(snapshot());
      layout = layout.apply(edit);
    }
  }

  void editNotes(PianoRoll.Edit edit) {
    editingNotes = edit.phase() == ClipLane.Phase.PREVIEW;
    if (edit.phase() == ClipLane.Phase.COMMIT) {
      remember(snapshot());
      sequence = sequence.apply(edit);
    }
  }
  // docs:end studio-edit

  void insertNote(int pitch, double time) {
    if (time >= viewport.duration()) {
      return;
    }
    remember(snapshot());
    List<Note> notes = new ArrayList<>(sequence.notes());
    String id = "added-" + serial++;
    notes.add(
        new Note(id, pitch, new TimeSpan(time, Math.min(time + PPQ, viewport.duration())), 96));
    sequence = new NoteSequence(notes);
    piano.select(Set.of(id));
  }

  void gesture(Drag.Phase phase) {
    if (phase == Drag.Phase.START) {
      beforeDrag = curve;
    } else if (phase == Drag.Phase.END || phase == Drag.Phase.CANCEL) {
      if (phase == Drag.Phase.END && !curve.equals(beforeDrag)) {
        remember(new Snapshot(layout, sequence, beforeDrag));
      }
      beforeDrag = null;
    }
  }

  void editCurve(AutomationCurve updated) {
    if (beforeDrag == null) {
      remember(snapshot());
    }
    curve = updated;
  }

  private record Snapshot(ClipLayout layout, NoteSequence sequence, AutomationCurve curve) {}

  private Snapshot snapshot() {
    return new Snapshot(layout, sequence, curve);
  }

  private void remember(Snapshot original) {
    if (history.size() >= 64) {
      history.removeLast();
    }
    history.push(original);
    future.clear();
  }

  boolean canUndo() {
    return !history.isEmpty() && !editingNotes && beforeDrag == null && preview == null;
  }

  boolean canRedo() {
    return !future.isEmpty() && !editingNotes && beforeDrag == null && preview == null;
  }

  void undo() {
    if (canUndo()) {
      future.push(snapshot());
      restore(history.pop());
    }
  }

  void redo() {
    if (canRedo()) {
      history.push(snapshot());
      restore(future.pop());
    }
  }

  private void restore(Snapshot project) {
    layout = project.layout();
    sequence = project.sequence();
    curve = project.curve();
    clips.select(Set.of());
    piano.select(Set.of());
    automation.select(-1);
  }

  Clip selectedClip() {
    if (clips.selected().size() != 1) {
      return null;
    }
    String id = clips.selected().iterator().next();
    if (preview != null) {
      for (Clip clip : preview.after()) {
        if (clip.id().equals(id)) {
          return clip;
        }
      }
    }
    return layout.get(id);
  }

  static double trim(double fraction) {
    return 12 * (fraction - 1);
  }

  double keysTrim() {
    return trim(curve.valueAt(position));
  }

  /** Illustrative meter readings for the current position, including when scrubbing while paused. */
  List<List<LevelMeter.Channel>> readings() {
    double[] amplitudes = new double[MAIN];
    for (Clip clip : layout.clips()) {
      if (contains(clip.span())) {
        int index = TRACKS.indexOf(clip.track());
        amplitudes[index] = Math.max(amplitudes[index], peakAt(clip));
      }
    }
    for (Note note : sequence.notes()) {
      if (contains(note.span())) {
        amplitudes[KEYS] = Math.max(amplitudes[KEYS], note.velocity() / 127.0);
      }
    }
    amplitudes[KEYS] *= Math.pow(10, keysTrim() / 20);
    List<List<LevelMeter.Channel>> result = new ArrayList<>();
    boolean anySolo = channels.stream().anyMatch(channel -> channel.solo);
    double left = 0;
    double right = 0;
    for (int index = 0; index < MAIN; index++) {
      Channel channel = channels.get(index);
      double level = anySolo && !channel.solo ? 0 : amplitudes[index];
      double first = level * channel.factor(-1);
      double second = level * channel.factor(1);
      left += first * first;
      right += second * second;
      result.add(channel.readings(first, second));
    }
    Channel main = channels.get(MAIN);
    result.add(main.readings(Math.sqrt(left) * main.factor(-1), Math.sqrt(right) * main.factor(1)));
    return result;
  }

  private boolean contains(TimeSpan span) {
    return position >= span.start() && position < span.end();
  }

  private double peakAt(Clip clip) {
    Waveform.Peaks peaks = sources.get(clip.id());
    long from =
        Math.min(peaks.frames() - 1, (long) (clip.span().position(position) * peaks.frames()));
    float[] low = new float[1];
    float[] high = new float[1];
    peaks.read(from, Math.min(from + 180, peaks.frames()), low, high);
    return Math.max(Math.abs(low[0]), Math.abs(high[0]));
  }

  static final class Channel {
    final String name;
    double gain;
    double pan;
    boolean muted;
    boolean solo;

    Channel(String name, double gain, double pan) {
      this.name = name;
      this.gain = gain;
      this.pan = pan;
    }

    void gain(double value) {
      gain = value;
    }

    void pan(double value) {
      pan = value;
    }

    void mute(boolean value) {
      muted = value;
    }

    void solo(boolean value) {
      solo = value;
    }

    private double factor(int side) {
      double balance = 1 + Math.min(0, side * pan / 100);
      return muted ? 0 : Math.pow(10, gain / 20) * balance;
    }

    private List<LevelMeter.Channel> readings(double left, double right) {
      return List.of(
          new LevelMeter.Channel(name + " left", 20 * Math.log10(left)),
          new LevelMeter.Channel(name + " right", 20 * Math.log10(right)));
    }
  }
}
