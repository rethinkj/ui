package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.testing.Elements.dumpLine;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StepperTest {

  @TempDir
  Path out;

  final Stepper.State steps = new Stepper.State();
  final List<Integer> requests = new ArrayList<>();
  int current = 1;

  @Test
  void keysAndPressesOnlyRequestAllowedStepsAndLeaveTheDecisionToTheApp() throws IOException {
    NeedsText.assumeLoaded();
    App<StepperTest> app = new App<>(
        this,
        state -> col()
            .children(
                Stepper.stepper(
                    List.of("Source", "Fields", "Options", "Review"),
                    state.current,
                    state.steps,
                    index -> index != 2,
                    state.requests::add),
                Button.button(Button.Variant.PRIMARY, "Next", () -> state.current++)
                    .key("next")));

    Script.run("""
        size 440 120
        frame
        press #step-2
        press #step-1
        frame
        key ArrowRight
        frame
        key Enter
        frame
        """, app, out);
    assertEquals(List.of(3), requests);
    assertTrue(dumpLine(app, "step-1").contains(" current"));
    assertEquals("step-3", app.focused().key());

    Script.run("""
        key Home
        frame
        key Space
        frame
        key Tab
        frame
        """, app, out);
    assertEquals(List.of(3, 0), requests);
    assertEquals("next", app.focused().key());

    Script.run("press #step-3\nframe\nkey ArrowLeft\nframe\n", app, out);
    assertEquals(List.of(3, 0, 3), requests);
    assertEquals("step-1", app.focused().key());
  }

  @Test
  void returningToTheFirstStepLeavesNoTabStopOrShortcutPastValidation() throws IOException {
    NeedsText.assumeLoaded();
    App<StepperTest> app = new App<>(
            this,
            state -> col()
                .wFull()
                .children(
                    Stepper.stepper(
                        List.of("Arbeitsbereich", "Zugriffsberechtigungen", "Überprüfung"),
                        state.current,
                        state.steps,
                        index -> state.current = index),
                    TextField.textField("", value -> {}).key("name")))
        .provide(Texts.CURRENT, state -> new GermanTexts());
    Script.run("size 300 120\nframe\nkey Tab\nframe\nadvance 1\nframe\n", app, out);
    assertTrue(app.tree().dump().contains("role=navigation label=\"Schritte\""));
    assertTrue(dumpLine(app, "step-0").contains("value=\"Erledigt\""));
    assertTrue(dumpLine(app, "step-2").contains("value=\"Ausstehend\""));
    assertEquals("step-1", app.focused().key());
    assertTrue(app.tree().dump().contains("role=tooltip label=\"Zugriffsberechtigungen\""));

    Script.run(
        "key ArrowLeft\nframe\nkey Enter\nframe\npress #step-1\nframe\nkey Tab\nframe", app, out);
    assertEquals(0, current);
    assertEquals("name", app.focused().key());
  }
}
