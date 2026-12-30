package com.rethinkj.ui.kit;

import static com.rethinkj.ui.testing.Elements.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.testing.NeedsText;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class KnobTest {
  @Test
  void aRunOfMovesKeepsReversalsAtTheLimitAndReportsEvenAfterAKey() {
    List<Object> events = new ArrayList<>();
    double[] now = {50};
    var app = new App<>(
        now,
        state -> El.col()
            .child(Knob.knob(
                state[0],
                ValueRange.linear(0, 100, 1),
                value -> {
                  state[0] = value;
                  events.add(value);
                },
                Knob.options().coalesceDragChanges().onGesture(events::add))));
    app.resize(200, 200, 1);
    app.frame();
    app.pointerDown(20, 20);
    app.pointerMove(20, 0);
    app.pointerMove(20, -400);
    app.pointerMove(20, -380, Key.SHIFT);
    app.pointerMove(30, -380);
    app.frame();
    assertEquals(List.of(Drag.Phase.START, 60.0, 99.0), events);
    app.keyDown(new Key("Home"));
    app.pointerMove(20, -360);
    app.pointerMove(20, -380); // back to the last drag value, replacing the key's value
    app.keyDown(new Key("Escape"));
    app.frame();
    assertEquals(List.of(Drag.Phase.START, 60.0, 99.0, 0.0, 99.0, 50.0, Drag.Phase.CANCEL), events);
  }

  @Test
  void shiftSlowsOnlyNewMovementAndEscapeRestoresThePressValueBeforeClosingTheGesture() {
    List<Object> events = new ArrayList<>();
    double[] now = {50};
    ValueRange range = ValueRange.linear(0, 100, 1);
    var app = new App<>(
        now,
        state -> El.col()
            .child(Knob.knob(
                state[0],
                range,
                value -> {
                  state[0] = value;
                  events.add(value);
                },
                Knob.options().onGesture(events::add))));
    app.resize(200, 200, 1);
    app.frame();
    app.pointerDown(20, 20);
    app.pointerMove(20, 0);
    app.frame();
    assertEquals(60, now[0]);
    app.pointerMove(20, 0, Key.SHIFT);
    for (int i = 1; i <= 20; i++) {
      app.pointerMove(20, -i, Key.SHIFT);
    }
    app.frame();
    assertEquals(61, now[0]);
    app.pointerMove(20, -40);
    app.keyDown(new Key("Escape"));
    app.pointerUp(20, -40);
    app.frame();
    assertEquals(List.of(Drag.Phase.START, 60.0, 61.0, 71.0, 50.0, Drag.Phase.CANCEL), events);
    assertEquals(50, now[0]);
    events.clear();
    app.pointerDown(20, 20);
    app.pointerMove(20, 40);
    app.pointerUp(20, 60);
    app.frame();
    assertEquals(List.of(Drag.Phase.START, 40.0, 30.0, Drag.Phase.END), events);
  }

  @Test
  void keyboardAndDoublePressUseTheScaleAndSkipReadOnlyProps() {
    NeedsText.assumeLoaded();
    double[] gain = {0.2};
    ValueRange range = ValueRange.linear(-12, 12, 0.1).origin(0);
    var app = new App<>(
        gain,
        state -> El.row()
            .child(Knob.knob(Prop.of(() -> state[0], null), range).key("locked"))
            .child(Knob.knob(
                    Prop.of(() -> state[0], value -> state[0] = value),
                    range,
                    Knob.options().readout(value -> String.format(Locale.ROOT, "%+.1f dB", value)))
                .key("gain")));
    app.resize(240, 160, 1);
    app.frame();
    float width = find(app, "gain").width();
    app.keyDown(new Key("Tab"));
    app.keyDown(new Key("ArrowUp"));
    app.frame();
    assertEquals("gain", app.focused().key());
    assertEquals(0.3, gain[0]);
    app.keyDown(new Key("End"));
    app.frame();
    assertTrue(app.tree().dump().contains("value=\"+12.0 dB\""));
    assertEquals(width, find(app, "gain").width());
    float x = find(app, "gain").x() + width / 2;
    app.pointerDown(x, 20);
    app.pointerUp(x, 20);
    app.frame();
    assertEquals(12, gain[0], "a single click never jumps");
    app.pointerDown(x, 20, 2, 0);
    app.pointerUp(x, 20);
    app.frame();
    assertEquals(0, gain[0]);
  }

  @Test
  void reversingAtAnEndRespondsImmediatelyAndTheTransportKeepsItsShortcuts() {
    List<String> keys = new ArrayList<>();
    double[] value = {90};
    var app = new App<>(
        value,
        state -> El.col()
            .onKey(key -> keys.add(key.name()))
            .child(Knob.knob(state[0], ValueRange.linear(0, 100, 1), next -> state[0] = next)));
    app.resize(200, 200, 1);
    app.frame();
    app.pointerDown(20, 20);
    app.pointerMove(20, -180);
    app.pointerUp(20, -160);
    app.frame();
    assertEquals(90, value[0]);
    app.keyDown(new Key("Space"));
    app.keyDown(new Key("Enter"));
    app.frame();
    assertEquals(List.of("Space", "Enter"), keys);
    assertEquals(90, value[0]);
  }

  @Test
  void arrowKeysKeepAdvancingWhenTheAppStoresTheGainAsAFloat() {
    float[] gain = {-12};
    ValueRange range = ValueRange.linear(-60, 6, 0.1);
    var app = new App<>(
        gain,
        state -> El.col().child(Knob.knob(state[0], range, value -> state[0] = (float) value)));
    app.resize(200, 100, 1);
    app.frame();
    app.keyDown(new Key("Tab"));
    for (int i = 0; i < 5; i++) {
      app.keyDown(new Key("ArrowUp"));
    }
    app.frame();
    assertEquals(-11.5f, gain[0]);
    app.keyDown(new Key("PageDown"));
    app.frame();
    assertEquals(-12.5f, gain[0]);

    float linear = (float) Math.pow(10, -6.0 / 20);
    double decibels = 20 * Math.log10(linear);
    assertEquals(-5.9, range.move(decibels, 1));
    assertEquals(-6.1, range.move(decibels, -1));
  }

  @Test
  void aTaperGivesTheSameTravelToEachIntervalAndBothEndsRemainReachable() {
    double[] stops = {-60, -12, 0, 6};
    ValueRange scale = ValueRange.stops(5, stops).origin(0);
    stops[1] = -24;
    assertEquals(-12, scale.valueAt(1.0 / 3));
    assertEquals(0.5, scale.position(-6));
    assertEquals(6, scale.snap(5.8));
    assertEquals(5, scale.move(6, -1));
    assertEquals(6, scale.move(5, 1));
    assertThrows(IllegalArgumentException.class, () -> ValueRange.stops(1, 0, 1, 1));
    assertThrows(IllegalArgumentException.class, () -> ValueRange.linear(0, 1, Double.NaN));
    assertThrows(IllegalArgumentException.class, () -> scale.origin(7));
  }
}
