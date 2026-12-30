package com.rethinkj.ui.timeline;

import com.rethinkj.ui.timeline.ClipLayout.Clip;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

/** An immutable set of notes indexed by ID, pitch and time. */
public final class NoteSequence {
  /** A note with a stable ID, MIDI pitch and velocity, in the time units of the project. */
  public record Note(String id, int pitch, TimeSpan span, int velocity) {
    public Note {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(span, "span");
      checkPitch(pitch);
      if (velocity < 0 || velocity > 127) {
        throw new IllegalArgumentException("Expected a velocity between 0 and 127");
      }
    }

    /** The same note with a new velocity. */
    public Note withVelocity(int value) {
      return new Note(id, pitch, span, value);
    }
  }

  private static final List<String> PITCHES =
      IntStream.range(0, 128).mapToObj(index -> Integer.toString(127 - index)).toList();

  private final List<Note> notes;
  private final Map<String, Note> byId = new LinkedHashMap<>();
  final ClipLayout layout;

  /** Takes a snapshot. IDs must be unique. Notes can overlap. */
  public NoteSequence(List<Note> notes) {
    this.notes = List.copyOf(notes);
    List<Clip> blocks = new ArrayList<>(this.notes.size());
    for (Note note : this.notes) {
      byId.put(note.id(), note);
      // Include velocity in the block snapshot so editing it elsewhere invalidates a pending drag.
      blocks.add(new Clip(
          note.id(), pitchId(note.pitch()), note.span(), Integer.toString(note.velocity())));
    }
    layout = new ClipLayout(PITCHES, blocks);
  }

  /** Notes in their original order. */
  public List<Note> notes() {
    return notes;
  }

  /** The note for this ID or null if absent. */
  public Note get(String id) {
    return byId.get(id);
  }

  /** A new sequence for a commit. Preview and cancel leave this instance untouched. */
  public NoteSequence apply(PianoRoll.Edit edit) {
    if (edit.phase() != ClipLane.Phase.COMMIT) {
      return this;
    }
    Map<String, Note> result = new LinkedHashMap<>(byId);
    for (int i = 0; i < edit.before().size(); i++) {
      Note note = edit.before().get(i);
      if (!note.equals(result.get(note.id()))) {
        throw new IllegalArgumentException("The edited note has changed");
      }
      if (edit.after().isEmpty()) {
        result.remove(note.id());
      } else {
        result.put(note.id(), edit.after().get(i));
      }
    }
    return new NoteSequence(List.copyOf(result.values()));
  }

  static int checkPitch(int pitch) {
    if (pitch < 0 || pitch > 127) {
      throw new IllegalArgumentException("Expected a pitch between 0 and 127");
    }
    return pitch;
  }

  static String pitchId(int pitch) {
    return PITCHES.get(127 - pitch);
  }

  Note at(Clip clip) {
    Note note = get(clip.id());
    // Only a move or trim preview can give the block a different time or pitch.
    if (clip.span().equals(note.span()) && clip.track().equals(pitchId(note.pitch()))) {
      return note;
    }
    return new Note(clip.id(), Integer.parseInt(clip.track()), clip.span(), note.velocity());
  }
}
