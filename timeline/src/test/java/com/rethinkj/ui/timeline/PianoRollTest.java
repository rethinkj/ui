package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.testing.Elements.find;
import static com.rethinkj.ui.testing.Elements.role;
import static com.rethinkj.ui.testing.Elements.x;
import static com.rethinkj.ui.timeline.ClipLane.Phase.CANCEL;
import static com.rethinkj.ui.timeline.ClipLane.Phase.COMMIT;
import static com.rethinkj.ui.timeline.ClipLane.Phase.PREVIEW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.timeline.NoteSequence.Note;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PianoRollTest {
  private final TimeViewport viewport = new TimeViewport(16);
  private final PianoRoll.State state = new PianoRoll.State();
  private NoteSequence notes = new NoteSequence(List.of(
      new Note("upper", 72, new TimeSpan(2, 4), 105),
      new Note("lower", 65, new TimeSpan(2, 5), 84)));
  private final List<PianoRoll.Edit> edits = new ArrayList<>();
  private final List<Integer> heard = new ArrayList<>();
  private final List<Note> duplicated = new ArrayList<>();
  private final List<Object> inserted = new ArrayList<>();
  private float height = 20;
  private double position;

  private void apply(PianoRoll.Edit edit) {
    edits.add(edit);
    notes = notes.apply(edit);
  }

  private App<PianoRollTest> open() {
    return open(PianoRoll.options());
  }

  private App<PianoRollTest> open(PianoRoll.Options options) {
    NeedsText.assumeLoaded();
    var app = new App<>(
        this,
        view -> PianoRoll.pianoRoll(
            viewport,
            TimeGrid.beats(4, 4),
            notes,
            state,
            this::apply,
            options
                .playhead(position, time -> position = time)
                .rowHeight(height)
                .onAudition(heard::add)
                .onDuplicate(duplicated::addAll)
                .onCreate((pitch, time) -> {
                  inserted.add(pitch);
                  inserted.add(time);
                })));
    app.resize(724, 312, 1);
    app.frame();
    return app;
  }

  @Test
  void dragAndTransposeKeepNoteIdsIntervalsAndVelocity() {
    state.select(Set.of("upper", "lower"));
    var app = open();
    NoteSequence original = notes;
    app.pointerDown(199, 42);
    app.pointerMove(238, 82);
    app.frame();
    assertSame(original, notes);
    assertTrue(find(app, "upper").dump().contains("A#4"));
    app.pointerUp(238, 82);
    app.frame();
    assertEquals(
        List.of(PREVIEW, COMMIT), edits.stream().map(PianoRoll.Edit::phase).toList());
    assertEquals(new Note("upper", 70, new TimeSpan(3, 5), 105), notes.get("upper"));
    assertEquals(new Note("lower", 63, new TimeSpan(3, 6), 84), notes.get("lower"));
    app.keyDown(new Key("ArrowUp", Key.SHIFT, false));
    app.keyDown(new Key("ArrowDown", Key.ALT, false));
    app.frame();
    assertEquals(82, notes.get("upper").pitch());
    assertEquals(75, notes.get("lower").pitch());
    assertEquals(104, notes.get("upper").velocity());
    assertEquals(83, notes.get("lower").velocity());
    assertEquals(45, state.scroll().topRow());
  }

  @Test
  void keysFollowTheSelectionAcrossAuditionAndScrolling() {
    state.select(Set.of("upper"));
    var app = open();
    app.pointerDown(164, 16);
    app.pointerUp(164, 16);
    app.keyDown(new Key("ArrowUp", Key.SHIFT, false));
    app.keyDown(new Key("Delete"));
    app.frame();
    assertEquals(2, position);
    assertTrue(edits.isEmpty());
    app.pointerDown(30, 82);
    app.pointerUp(30, 82);
    app.keyDown(new Key("ArrowUp"));
    app.keyDown(new Key("D", Key.CONTROL, false));
    app.frame();
    assertEquals(List.of(70), heard);
    assertEquals(73, notes.get("upper").pitch());
    assertEquals(List.of(notes.get("upper")), duplicated);
    assertEquals(54, state.scroll().topRow());
    app.wheel(250, 180, 0, 900);
    app.frame();
    assertTrue(state.scroll().topRow() > 80);
    app.keyDown(new Key("ArrowDown", Key.SHIFT, false));
    app.frame();
    assertEquals(61, notes.get("upper").pitch());
    assertEquals(66, state.scroll().topRow());
    app.keyDown(new Key("Delete"));
    app.frame();
    assertEquals(List.of(notes.get("lower")), notes.notes());
  }

  @Test
  void pagingTheGridAndRepeatingATransposeRevealTheNewNote() {
    var app = open();
    NoteSequence original = notes;
    app.pointerDown(199, 42);
    app.pointerUp(199, 42);
    app.keyDown(new Key("PageDown"));
    app.frame();
    assertTrue(state.scroll().topRow() > 55);
    app.keyDown(new Key("ArrowUp"));
    app.frame();
    assertEquals(54, state.scroll().topRow());
    notes = original;
    viewport.show(new TimeSpan(8, 16));
    app.invalidate();
    app.keyDown(new Key("End"));
    app.frame();
    assertTrue(state.scroll().topRow() > 100);
    app.keyDown(new Key("ArrowUp"));
    app.frame();
    assertEquals(73, notes.get("upper").pitch());
    assertEquals(54, state.scroll().topRow());
    assertEquals(2, viewport.visible().start());
    viewport.show(new TimeSpan(0, 2));
    app.invalidate();
    app.keyDown(new Key("ArrowRight"));
    app.frame();
    assertTrue(viewport.visible().overlaps(notes.get("upper").span()));
  }

  @Test
  void germanVelocityHeadingFitsBesideTheLaneAndKeepsTheFullControlName() {
    var app = open(PianoRoll.options().velocityLane(80));
    app.provide(TimelineTexts.CURRENT, view -> new GermanTimelineTexts());
    app.invalidate();
    app.frame();
    var lane = find(app, "velocity");
    var caption =
        find(app.tree(), item -> item.text() != null && item.text().string().equals("Anschlag"));
    assertEquals("Anschlagstärke", lane.label());
    assertTrue(x(app, caption) >= 0 && x(app, caption) + caption.width() <= x(app, lane));
    assertTrue(find(app, "upper").dump().contains("Anschlagstärke 105"));
  }

  @Test
  void velocityDragMovesAGroupTogetherWithOneCommitAndRestoresItOnEscape() {
    state.select(Set.of("upper", "lower"));
    var app = open(PianoRoll.options().velocityLane(141));
    NoteSequence original = notes;
    app.pointerDown(164, 200);
    app.pointerMove(164, 150);
    app.frame();
    assertSame(original, notes);
    assertEquals(PianoRoll.Action.VELOCITY, edits.getFirst().action());
    assertEquals(
        List.of(127, 106), edits.getFirst().after().stream().map(Note::velocity).toList());
    assertTrue(find(app, "velocity").dump().contains("106 – 127"));
    app.keyDown(new Key("Escape"));
    app.pointerUp(164, 150);
    app.frame();
    assertSame(original, notes);
    assertTrue(find(app, "velocity").dump().contains("84 – 105"));
    app.pointerDown(164, 221);
    app.pointerMove(164, 231);
    app.pointerMove(164, 200);
    app.pointerMove(164, 251);
    app.pointerUp(164, 311);
    app.frame();
    assertEquals(
        List.of(PREVIEW, CANCEL, PREVIEW, PREVIEW, COMMIT),
        edits.stream().map(PianoRoll.Edit::phase).toList());
    assertEquals(75, edits.get(3).after().getFirst().velocity());
    assertEquals(new Note("upper", 72, new TimeSpan(2, 4), 21), notes.get("upper"));
    assertEquals(0, notes.get("lower").velocity());
  }

  @Test
  void velocityHitFollowsZoomAndCancelsIfTheNoteChangesElsewhere() {
    var app = open(PianoRoll.options().velocityLane(141));
    app.wheel(244, 230, 0, -160, Key.CONTROL);
    app.frame();
    assertEquals(new TimeSpan(2, 10), viewport.visible());
    app.pointerDown(85, 221);
    app.pointerUp(85, 221);
    app.keyDown(new Key("ArrowUp"));
    app.frame();
    assertEquals(Set.of("lower"), state.selected());
    assertEquals(new Note("lower", 65, new TimeSpan(2, 5), 85), notes.get("lower"));
    app.pointerDown(85, 200, 1, Key.SHIFT);
    app.pointerMove(85, 210);
    app.frame();
    assertEquals(Set.of("upper", "lower"), state.selected());
    assertEquals(PREVIEW, edits.getLast().phase());
    assertTrue(find(app, "velocity").dump().contains("75 – 95"));
    notes = new NoteSequence(List.of(notes.get("upper").withVelocity(25), notes.get("lower")));
    app.invalidate();
    app.frame();
    assertTrue(find(app, "velocity").dump().contains("25 – 85"));
    app.pointerUp(85, 220);
    app.frame();
    assertEquals(CANCEL, edits.getLast().phase());
    assertEquals(25, notes.get("upper").velocity());
  }

  @Test
  void velocityPressEndsWhenSelectionOrNotesChangeBeforeMotion() {
    var app = open(PianoRoll.options().velocityLane(141));
    app.pointerDown(164, 200);
    app.keyDown(new Key("Escape"));
    app.pointerMove(164, 150);
    app.pointerUp(164, 150);
    app.frame();
    assertTrue(state.selected().isEmpty());
    assertTrue(edits.isEmpty());
    app.pointerDown(164, 221);
    app.frame();
    notes = new NoteSequence(List.of(notes.get("upper")));
    app.invalidate();
    app.frame();
    app.pointerMove(164, 160);
    app.pointerUp(164, 160);
    app.frame();
    assertTrue(edits.isEmpty());
  }

  @Test
  void changingVelocityInAnotherViewWhileTrimmingCancelsTheGesture() {
    var app = open();
    app.pointerDown(242, 42);
    app.pointerMove(302, 42);
    app.frame();
    assertEquals(PianoRoll.Action.TRIM_END, edits.getFirst().action());
    notes = new NoteSequence(List.of(notes.get("upper").withVelocity(25), notes.get("lower")));
    app.invalidate();
    app.frame();
    app.pointerUp(342, 42);
    app.frame();
    assertEquals(CANCEL, edits.getLast().phase());
    assertEquals(new Note("upper", 72, new TimeSpan(2, 4), 25), notes.get("upper"));
  }

  @Test
  void namedKeysShowCutLabelsOnHoverAndStillAuditionByPitch() {
    String hat = "Closed hi-hat with the shoulder of the stick";
    state.topPitch(47);
    var options = PianoRoll.options().keyLabels(pitch -> switch (pitch) {
      case 42 -> hat;
      case 38 -> "Snare";
      case 36 -> " ";
      default -> null;
    });
    var app = open(options);
    app.provide(TimelineTexts.CURRENT, view -> new GermanTimelineTexts());
    app.invalidate();
    app.frame();
    assertEquals("H2", role(find(app, "pitch-47"), "button").label());
    assertEquals("C2", role(find(app, "pitch-36"), "button").label());
    assertEquals("Snare", role(find(app, "pitch-38"), "button").label());
    var key = role(find(app, "pitch-42"), "button");
    assertEquals(hat, key.label());
    assertTrue(key.dump().contains("value=\"F#2\""));
    app.pointerMove(30, 222);
    app.frame();
    app.advance(1);
    app.frame();
    assertFalse(app.tree().dump().contains("role=tooltip"));
    app.pointerMove(30, 142);
    app.frame();
    app.advance(1);
    app.frame();
    assertTrue(app.tree().dump().contains("role=tooltip label=\"" + hat + "\""));
    app.pointerDown(30, 142);
    app.pointerUp(30, 142);
    app.frame();
    assertEquals(List.of(42), heard);
    options.keyLabels(null);
    app.invalidate();
    app.frame();
    assertEquals("F#2", role(find(app, "pitch-42"), "button").label());
  }

  @Test
  void changingKeyWidthKeepsTheRulerGridAndVelocityLaneAligned() {
    var options = PianoRoll.options().velocityLane(80);
    assertThrows(IllegalArgumentException.class, () -> options.keyWidth(0));
    assertThrows(IllegalArgumentException.class, () -> options.keyWidth(Float.NaN));
    var app = open(options.keyWidth(0.4f));
    assertEquals(x(app, find(app, "lane")), x(app, find(app, "velocity")));
    options.keyWidth(16);
    app.invalidate();
    app.frame();
    var sharp = role(find(app, "pitch-70"), "button");
    assertTrue(sharp.children().getFirst().width() < sharp.width(), "the white end stays visible");
    app.focus(sharp);
    app.frame();
    app.advance(1);
    app.frame();
    assertTrue(app.tree().dump().contains("role=tooltip label=\"A#4\""));
    options.keyWidth(148);
    app.invalidate();
    app.frame();
    assertFalse(app.tree().dump().contains("role=tooltip"), "the pitch now fits");
    assertEquals(576, viewport.width());
    assertEquals(148, x(app, find(app, "velocity")));
    float quarter = 148 + viewport.width() / 4;
    app.wheel(quarter, 102, 0, -160, Key.CONTROL);
    app.frame();
    assertEquals(new TimeSpan(2, 10), viewport.visible());
    app.pointerDown(132, 102);
    app.pointerUp(132, 102);
    app.pointerDown(quarter, 102, 2, 0);
    app.pointerUp(quarter, 102);
    app.frame();
    assertEquals(List.of(69), heard);
    assertEquals(List.of(69, 4.0), inserted);
  }

  @Test
  void keyboardAndGridStayAlignedAcrossVerticalZoomAndUseTheSamePitch() {
    var app = open();
    app.pointerDown(30, 102);
    app.pointerUp(30, 102);
    app.frame();
    height = 30;
    app.invalidate();
    app.frame();
    app.pointerDown(322, 137, 2, 0);
    app.pointerUp(322, 137);
    app.frame();
    assertEquals(List.of(69), heard);
    assertEquals(List.of(69, 6.0), inserted);
    assertEquals("C4", TimelineTexts.ENGLISH.pitch(60));
    assertEquals("H4", new GermanTimelineTexts().pitch(71));
    assertThrows(IllegalArgumentException.class, () -> new Note("x", 128, new TimeSpan(0, 1), 100));
  }
}
