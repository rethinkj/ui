package com.rethinkj.ui.examples;

import static com.rethinkj.ui.examples.StudioSession.PPQ;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.timeline.TimeSpan;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StudioTest {
  @Test
  void bothThemesShowTheSameStudio() throws IOException {
    Snaps.check("studio", Studio::main);
  }

  @Test
  void transportLoopsOnTheAppClockAndBothEditorsFollowTheSameZoom(@TempDir Path out)
      throws IOException {
    NeedsText.assumeLoaded();
    StudioSession state = new StudioSession();
    App<StudioSession> app = Studio.app(state);
    Script.run("""
        size 960 720
        frame
        press role=switch label="Loop"
        frame
        down 174,116
        move 310,116
        frame
        key Escape
        up 310,116
        frame
        press role=switch label="Loop"
        frame
        press role=button label="Play"
        frame
        advance 3.75
        frame
        press role=button label="Pause"
        frame
        press role=radio label="1/16 T"
        frame
        wheel #velocity 0 -160 control
        frame
        """, app, out);
    assertEquals(new TimeSpan(4 * PPQ, 16 * PPQ), state.loop);
    assertEquals(6 * PPQ, state.position);
    assertFalse(state.playing);
    assertEquals(160, state.grid().step());
    assertEquals(new TimeSpan(6 * PPQ, 18 * PPQ), state.viewport.visible());
    Script.run("""
        focus role=spinbutton label="Tempo"
        key A control
        type "90"
        frame
        press role=button label="Play"
        frame
        advance 2
        frame
        press role=button label="Pause"
        frame
        """, app, out);
    assertEquals(9 * PPQ, state.position);
    var markers =
        app.tree().dump().lines().filter(line -> line.contains("#playhead ")).toList();
    assertEquals(5, markers.size());
    assertEquals(
        1,
        markers.stream()
            .map(line -> line.substring(0, line.indexOf(',')).strip())
            .distinct()
            .count());
    Script.run("""
        press role=button label="Play"
        frame
        press 420,140
        frame
        advance 0.5
        frame
        """, app, out);
    assertEquals(4.75 * PPQ, state.position);
    state.setLoop(new TimeSpan(PPQ, 3 * PPQ));
    assertEquals(PPQ, state.position);
    state.toggleLoop();
    state.seek(9 * PPQ);
    state.toggleLoop();
    assertEquals(PPQ, state.position);
  }

  @Test
  void clipInspectorUndoAndSoloFollowTheEdits(@TempDir Path out) throws IOException {
    NeedsText.assumeLoaded();
    StudioSession state = new StudioSession();
    App<StudioSession> app = Studio.app(state);
    var original = state.layout;
    Script.run("""
        size 1440 856
        frame
        down #Shimmer
        move 460,337
        frame
        """, app, out);
    assertSame(original, state.layout);
    assertEquals(7 * PPQ, state.selectedClip().span().start());
    Script.run("""
        move 494,337
        up 494,337
        frame
        """, app, out);
    assertEquals(8 * PPQ, state.layout.get("Shimmer").span().start());
    assertTrue(app.tree().dump().contains("#clip-span \"3.1 – 5.1\""));
    Script.run("key Z control\nframe\n", app, out);
    assertSame(original, state.layout);
    assertFalse(state.canUndo());
    Script.run("""
        key Y control
        frame
        press role=button label="Solo Keys"
        frame
        """, app, out);
    assertEquals(8 * PPQ, state.layout.get("Shimmer").span().start());
    var readings = state.readings();
    assertEquals(Double.NEGATIVE_INFINITY, readings.getFirst().getFirst().level());
    assertEquals(
        readings.get(StudioSession.KEYS).getFirst().level(),
        readings.get(StudioSession.MAIN).getFirst().level(),
        0.001);
  }
}
