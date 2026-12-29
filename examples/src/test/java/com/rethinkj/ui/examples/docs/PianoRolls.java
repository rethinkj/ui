package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.El;
import com.rethinkj.ui.timeline.NoteSequence;
import com.rethinkj.ui.timeline.NoteSequence.Note;
import com.rethinkj.ui.timeline.PianoRoll;
import com.rethinkj.ui.timeline.Ruler;
import com.rethinkj.ui.timeline.TimeGrid;
import com.rethinkj.ui.timeline.TimeSpan;
import com.rethinkj.ui.timeline.TimeViewport;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class PianoRolls {
  // docs:start piano-roll
  final TimeViewport viewport = new TimeViewport(16);
  final TimeGrid beats = TimeGrid.beats(4, 4);
  final PianoRoll.State editor = new PianoRoll.State();
  NoteSequence sequence = exampleNotes();
  double position = 6.5;
  TimeSpan loop = new TimeSpan(4, 12);
  int serial;

  static El view(PianoRolls state) {
    return PianoRoll.pianoRoll(
        state.viewport,
        state.beats,
        state.sequence,
        state.editor,
        state::edit,
        PianoRoll.options()
            .playhead(state.position, state::seek)
            .ruler(Ruler.options().loop(state.loop, state::setLoop))
            .velocityLane(84)
            .onCreate(state::insert));
  }

  void edit(PianoRoll.Edit edit) {
    sequence = sequence.apply(edit);
  }

  void insert(int pitch, double time) {
    if (time < viewport.duration()) {
      String id = "added-" + serial++;
      TimeSpan span = new TimeSpan(time, Math.min(time + 1, viewport.duration()));
      List<Note> notes = new ArrayList<>(sequence.notes());
      notes.add(new Note(id, pitch, span, 96));
      sequence = new NoteSequence(notes);
      editor.select(Set.of(id));
    }
  }

  void seek(double time) {
    position = time;
  }

  void setLoop(TimeSpan span) {
    loop = span;
  }
  // docs:end piano-roll

  PianoRolls() {
    editor.select(Set.of("a", "b", "c"));
  }

  private static NoteSequence exampleNotes() {
    return new NoteSequence(List.of(
        new Note("a", 68, new TimeSpan(4, 5.75), 111),
        new Note("b", 65, new TimeSpan(4, 5.75), 94),
        new Note("c", 61, new TimeSpan(4, 5.75), 75),
        new Note("d", 60, new TimeSpan(0, 3.75), 93),
        new Note("e", 64, new TimeSpan(0, 1.5), 56),
        new Note("f", 67, new TimeSpan(0.5, 1.5), 98),
        new Note("g", 64, new TimeSpan(2, 2.75), 68),
        new Note("h", 69, new TimeSpan(2.5, 3.75), 112),
        new Note("i", 65, new TimeSpan(6, 6.75), 53),
        new Note("j", 70, new TimeSpan(6.75, 7.5), 113),
        new Note("k", 68, new TimeSpan(8, 11.75), 76),
        new Note("l", 63, new TimeSpan(8, 9.5), 101),
        new Note("m", 60, new TimeSpan(8, 11.75), 64),
        new Note("n", 63, new TimeSpan(10, 11), 44),
        new Note("o", 71, new TimeSpan(11.25, 12), 127),
        new Note("p", 67, new TimeSpan(12, 13.75), 91),
        new Note("q", 64, new TimeSpan(12, 15.75), 73),
        new Note("r", 62, new TimeSpan(12, 13.75), 119),
        new Note("s", 69, new TimeSpan(14, 15.25), 104)));
  }
}
