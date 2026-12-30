package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.El;
import com.rethinkj.ui.timeline.NoteSequence;
import com.rethinkj.ui.timeline.NoteSequence.Note;
import com.rethinkj.ui.timeline.PianoRoll;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeSpan;
import com.rethinkj.ui.timeline.TimeViewport;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class DrumKeys {
  private final TimeViewport viewport = new TimeViewport(8);
  private final PianoRoll.State editor = new PianoRoll.State();
  private final NoteSequence notes;

  DrumKeys() {
    editor.topPitch(46);
    List<Note> hits = new ArrayList<>();
    for (int beat = 0; beat < 8; beat++) {
      hits.add(
          new Note("drum-" + beat, beat % 2 == 0 ? 36 : 38, new TimeSpan(beat, beat + 0.5), 110));
      hits.add(new Note(
          "hat-" + beat, beat % 4 == 3 ? 46 : 42, new TimeSpan(beat + 0.5, beat + 0.75), 72));
    }
    hits.add(new Note("clap", 39, new TimeSpan(5, 5.5), 90));
    notes = new NoteSequence(hits);
    editor.select(Set.of("drum-5", "clap"));
  }

  static El view(DrumKeys state) {
    return PianoRoll.pianoRoll(
        state.viewport,
        TimeGrid.beats(4, 4),
        state.notes,
        state.editor,
        null,
        state.drumKeys().rowHeight(22).playhead(3.875, null));
  }

  // docs:start piano-roll-drums
  private final Map<Integer, String> names =
      Map.of(36, "Kick", 38, "Snare", 39, "Hand clap", 42, "Closed hat", 46, "Open hat");

  private PianoRoll.Options drumKeys() {
    return PianoRoll.options().keyLabels(names::get).keyWidth(140);
  }
  // docs:end piano-roll-drums
}
