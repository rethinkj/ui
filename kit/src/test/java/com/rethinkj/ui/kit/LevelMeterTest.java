package com.rethinkj.ui.kit;

import static com.rethinkj.ui.testing.Elements.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import java.util.List;
import org.junit.jupiter.api.Test;

class LevelMeterTest {

  @Test
  void aPeakHoldsThenFallsAndResetLeavesTheSignalIntact() {
    var hold = new LevelMeter.PeakHold(1, 12);
    hold.update(1, 0);
    hold.update(-30, 0.75);
    assertEquals(new LevelMeter.Channel("L", -8, 1, true), hold.channel("L"));
    hold.update(Double.NaN, 0.5);
    assertEquals(new LevelMeter.Channel("L", -14, -2, true), hold.channel("L"));
    App<LevelMeter.PeakHold> app = new App<>(
        hold,
        state -> El.row()
            .child(LevelMeter.levelMeter(
                List.of(state.channel("L")), LevelMeter.options().onResetClip(state::clearClip))));
    app.resize(100, 220, 1);
    app.frame();
    assertTrue(app.tree().dump().contains("invalid"));
    app.keyDown(new Key("Tab"));
    app.keyDown(new Key("Enter"));
    app.frame();
    assertFalse(app.tree().dump().contains("invalid"));
    assertEquals(new LevelMeter.Channel("L", -14, -2, false), hold.channel("L"));
    hold.update(Double.NEGATIVE_INFINITY, 5);
    assertEquals(Double.NEGATIVE_INFINITY, hold.channel("L").level());
    assertEquals(-74, hold.channel("L", ValueRange.linear(-96, 0, 1)).level());
    app.invalidate();
    app.frame();
    assertTrue(app.tree().dump().contains("−∞ dB"));
    hold.update(Double.POSITIVE_INFINITY, 0);
    assertEquals(6, hold.channel("L").level());
    hold.update(Double.NEGATIVE_INFINITY, 1);
    assertEquals(-6, hold.channel("L").level());
    assertThrows(IllegalArgumentException.class, () -> hold.update(0, -1));
  }

  @Test
  void aHorizontalBarUsesTheTaperAndChangesZonesWithoutLag() {
    double[] level = {-60};
    ValueRange scale = ValueRange.stops(0.1, -60, -12, 0);
    var app = new App<>(
        level,
        state -> El.col()
            .child(LevelMeter.levelMeter(
                List.of(new LevelMeter.Channel("In", state[0])),
                LevelMeter.options().horizontal().scale(scale, -12, -6))));
    app.resize(240, 40, 1);
    app.frame();
    assertEquals(0, find(app, "track").x());
    assertTrue(find(app, "track").bands().isEmpty());
    level[0] = -17.28394612;
    app.invalidate();
    app.frame();
    assertTrue(app.tree().dump().contains("-17.3 dB"));
    level[0] = -3;
    app.invalidate();
    app.frame();
    var bands = find(app, "track").bands();
    assertEquals(3, bands.size());
    assertEquals(0.5f, bands.getFirst().x2());
    assertEquals(0.75f, bands.getLast().x1());
    assertEquals(0.875f, bands.getLast().x2());
    assertEquals(Theme.DARK.status().danger(), bands.getLast().color());
    level[0] = Double.NaN;
    app.invalidate();
    app.frame();
    assertTrue(find(app, "track").bands().isEmpty());
  }
}
