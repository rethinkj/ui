package com.rethinkj.ui.kit;

import static com.rethinkj.ui.kit.StructureTest.line;
import static com.rethinkj.ui.kit.StructureTest.rect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.testing.NeedsText;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FaderTest {
  @Test
  void groupedChangesApplyFineMovementFromTheLimitAndKeepTheRelease() {
    List<Double> changes = new ArrayList<>();
    var app = new App<>(
        changes,
        log -> El.row()
            .child(Fader.fader(
                    log.isEmpty() ? 50 : log.getLast(),
                    ValueRange.linear(0, 100, 1),
                    log::add,
                    Fader.options().coalesceDragChanges())
                .h(200)));
    app.resize(100, 240, 1);
    app.frame();
    app.pointerDown(20, 100);
    app.pointerMove(20, 82);
    app.pointerMove(20, -80);
    app.pointerMove(20, 100, Key.SHIFT);
    app.pointerUp(20, 118);
    app.frame();
    assertEquals(List.of(60.0, 90.0, 89.0), changes);
  }

  @Test
  void fineAdjustmentStartsAtTheThumbAfterDraggingBeyondTheTrack() {
    double[] gain = {50};
    var app = new App<>(
        gain,
        state -> El.row()
            .child(Fader.fader(state[0], ValueRange.linear(0, 100, 1), value -> state[0] = value)
                .h(200)));
    app.resize(100, 240, 1);
    app.frame();
    app.pointerDown(20, 100);
    app.pointerMove(20, -80);
    app.frame();
    assertEquals(100, gain[0]);
    app.pointerMove(20, 100, Key.SHIFT);
    app.pointerUp(20, 100);
    app.frame();
    assertEquals(90, gain[0]);
  }

  @Test
  void theThumbFollowsThePointerOnTheTaperAndKeepsItsGrabPositionPastAnEnd() {
    NeedsText.assumeLoaded();
    ValueRange gain = ValueRange.stops(0.1, -60, -12, 0, 6).origin(0);
    List<Double> changes = new ArrayList<>();
    var app = new App<>(
        changes,
        log -> El.row()
            .child(Fader.fader(
                    log.isEmpty() ? -12 : log.getLast(),
                    gain,
                    log::add,
                    Fader.options().scale().readout(value -> (int) value + " dB"))
                .h(220)));
    app.resize(200, 320, 1);
    app.frame();
    String tree = app.tree().dump();
    float[] thumb = rect(line(tree, "#thumb"));
    float[] zero = rect(line(tree, "text \"0\""));
    float x = thumb[0] + thumb[2] / 2;
    float y = thumb[1] + 2;
    app.pointerDown(x, 10);
    app.pointerUp(x, 10);
    app.frame();
    assertTrue(changes.isEmpty(), "a click in the slot does not set the gain");
    app.pointerDown(x, y);
    float third = (220 - 20 - 20) / 3f; // readout and cap are outside the travel
    app.pointerMove(x, y - third);
    app.frame();
    assertEquals(0.0, changes.getLast());
    float[] now = rect(line(app.tree().dump(), "#thumb"));
    assertEquals(zero[1] + zero[3] / 2, now[1] + now[3] / 2, 1);
    app.pointerMove(x, y - 3 * third);
    app.pointerMove(x, y - 2 * third);
    app.pointerUp(x, y);
    app.frame();
    assertEquals(List.of(0.0, 6.0, -12.0), changes);
  }
}
