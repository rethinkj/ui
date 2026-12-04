package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Radio groups, segmented controls, number fields and sliders, by keys and the pointer. */
class ChoiceTest {

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  private static void run(App<?> app, String steps) throws IOException {
    Script.run("size 400 560\nframe\n" + steps + "\nframe", app, Path.of("target/choice-test"));
  }

  @Test
  void theArrowsChooseAroundTheEndsAndAPressChoosesWhatItIsOn() throws IOException {
    Sheets s = new Sheets(Theme.DARK);
    App<Sheets> app = s.app(Sheets::choices);
    run(app, "focus role=radiogroup label=\"Line endings\"\nkey ArrowUp");
    assertEquals(2, s.endings, "around from the first to the last");
    run(app, "key ArrowDown\nframe\nkey End\nframe\nkey Home\nframe\nkey ArrowRight");
    assertEquals(1, s.endings);
    run(app, "press role=radio label=\"As in the file\"");
    assertEquals(2, s.endings);
    assertTrue(
        StructureTest.line(app.tree().dump(), "label=\"As in the file\"").endsWith(" checked"));

    run(app, "press role=radio label=\"System\"");
    assertEquals(2, s.theme, "the press chooses System");
    assertEquals("Line endings", app.focused().label(), "and leaves the focus where it was");
    run(app, "focus role=radio label=\"System\"\nframe\nkey ArrowRight");
    assertEquals(0, s.theme, "from System around to Light");
  }

  @Test
  void aNumberFieldStepsInsideItsRangeAndShowsATypedNumberOutsideItAsInvalid() throws IOException {
    Sheets s = new Sheets(Theme.DARK);
    App<Sheets> app = s.app(Sheets::choices);
    run(app, "focus role=spinbutton\nkey ArrowUp\nframe\nkey PageUp");
    assertEquals(15, s.tabSize, "5, then ten steps");
    run(app, "key PageUp");
    assertEquals(16, s.tabSize, "kept at the end of the range");
    String dump = app.tree().dump();
    assertTrue(StructureTest.line(dump, "label=\"Increase\"").contains(" disabled"), dump);
    run(app, "press role=button label=\"Increase\"");
    assertEquals(16, s.tabSize);
    assertEquals(
        "spinbutton", app.focused().role(), "a press on the disabled button keeps the focus too");
    run(app, "key A control\ntype \"x\"");
    assertEquals(16, s.tabSize, "a letter is refused");
    run(app, "key A control\ntype \"40\"");
    assertEquals(40, s.tabSize);
    assertTrue(StructureTest.line(app.tree().dump(), "role=spinbutton").contains(" invalid"));
    run(app, "press role=button label=\"Decrease\"");
    assertEquals(16, s.tabSize, "the button steps back into the range");
    assertEquals("spinbutton", app.focused().role(), "and leaves the focus in the field");
    run(app, "key Tab");
    assertEquals("slider", app.focused().role(), "Tab skips the arrows");
    run(app, "key Tab shift");
    assertEquals("spinbutton", app.focused().role(), "and comes straight back to the field");
  }

  @Test
  void aSliderFollowsTheKeysAndADragAndSaysItsValue() throws IOException {
    Sheets s = new Sheets(Theme.DARK);
    App<Sheets> app = s.app(Sheets::choices);
    run(app, "focus role=slider\nkey ArrowRight\nframe\nkey End");
    assertEquals(16, s.fontSize);
    run(app, "key PageDown\nframe\nkey Home");
    assertEquals(11, s.fontSize);
    assertTrue(StructureTest.line(app.tree().dump(), "role=slider").contains(" value=\"11\""));
    float[] r = StructureTest.rect(StructureTest.line(app.tree().dump(), "role=slider"));
    float y = r[1] + r[3] / 2;
    run(
        app,
        "down " + (r[0] + 8) + "," + y + "\nmove " + (r[0] + r[2] / 2) + "," + y + "\nmove "
            + (r[0] + r[2] - 8) + "," + y + "\nup " + (r[0] + r[2] - 8) + "," + y);
    assertEquals(16, s.fontSize, "dragged from one end to the other");
    run(app, "press " + (r[0] + 8) + "," + y);
    assertEquals(11, s.fontSize, "a press on the track puts the knob there");
    run(app, "focus role=slider\nkey Space\nframe\nkey Enter");
    assertEquals(11, s.fontSize, "Space and Enter press nothing");
  }

  @Test
  void aDisabledChoiceTakesNoFocusAndSaysSo() throws IOException {
    App<Object> app = new App<>(
        new Object(),
        x -> col()
            .children(
                Radio.radioGroup(List.of("A", "B"), 0, null),
                Segmented.segmented(List.of("C", "D"), 0, null),
                NumberField.numberField(1, 0, 2, 1, null),
                Slider.slider(1, 0, 2, 1, null),
                NavList.navList(List.of(NavList.item("E")), 0, null)));
    run(app, "key Tab");
    assertEquals(null, app.focused());
    String dump = app.tree().dump();
    for (String role : List.of("radiogroup", "slider", "listbox")) {
      assertTrue(StructureTest.line(dump, "role=" + role).contains(" disabled"), role);
    }
    assertTrue(StructureTest.line(dump, "role=spinbutton").contains(" disabled"), dump);
  }

  @Test
  void aNumberFieldTakesEveryIntAndRefusesWhatIsBeyond() throws IOException {
    int[] value = {0};
    App<Object> app = new App<>(
        new Object(),
        x -> col()
            .child(NumberField.numberField(
                value[0], Integer.MIN_VALUE, Integer.MAX_VALUE, 1, v -> value[0] = v)));
    for (int typed : new int[] {Integer.MAX_VALUE, Integer.MIN_VALUE}) {
      // Pasted: typed one character at a time, a lone "-" is no number and refused.
      run(app, "focus role=spinbutton\nkey A control\nclipboard \"" + typed + "\"\nkey V control");
      assertEquals(typed, value[0]);
    }
    run(app, "key A control\nclipboard \"2147483648\"\nkey V control");
    assertEquals(Integer.MIN_VALUE, value[0], "beyond an int: refused");
    run(app, "key ArrowDown");
    assertEquals(Integer.MIN_VALUE, value[0], "a step stays at the end");
  }

  @Test
  void aNumberFieldWithADraftTakesANegativeNumberTypedFromTheStart() throws IOException {
    int[] value = {10};
    ValueField.Draft draft = new ValueField.Draft();
    App<Object> app = new App<>(
        new Object(),
        x -> col()
            .child(NumberField.numberField(null, value[0], -20, 20, 1, draft, v -> value[0] = v)));
    run(app, "focus role=spinbutton\nkey A control\ntype \"-\"");
    String field = StructureTest.line(app.tree().dump(), "role=spinbutton");
    assertTrue(field.contains("\"-\" ") && field.contains(" invalid"), field);
    assertEquals(10, value[0], "no number yet: the app keeps its own");
    run(app, "type \"5\"");
    assertEquals(-5, value[0]);
    run(app, "key ArrowUp");
    assertTrue(StructureTest.line(app.tree().dump(), "role=spinbutton").contains("\"-4\" "));
  }

  /** A drag compares with what it reported last, not with where it began. */
  @Test
  void aSliderDragReportsEachNewStopOnceAndComesBackToWhereItBegan() throws IOException {
    int[] value = {0};
    List<Integer> told = new ArrayList<>();
    App<Object> app = new App<>(
        new Object(),
        x -> col()
            .child(Slider.slider(value[0], 0, 100, 10, v -> {
                  value[0] = v;
                  told.add(v);
                })
                .w(200)));
    run(app, "down 8,12\nmove 100,12\nframe\nmove 101,12\nframe\nmove 8,12\nup 8,12");
    assertEquals(List.of(50, 0), told, "101 is in the stop of 100, and 8 is the start");
    assertEquals(0, value[0]);
  }

  @Test
  void aSliderWithOptionsSnapsToDetentsShowsItsReadoutAndKeepsSlotPressesApart()
      throws IOException {
    int[] value = {100};
    int[] leadingPresses = {0};
    App<Object> app = new App<>(
        new Object(),
        x -> col()
            .child(Slider.slider(
                    value[0],
                    50,
                    200,
                    5,
                    v -> value[0] = v,
                    Slider.options()
                        .detents(25, 100, 133, 200, 250)
                        .readout(v -> v + "%")
                        .leading(Button.icon(
                            Button.Variant.GHOST,
                            Symbol.ARROW_UNDO,
                            "Reset",
                            () -> leadingPresses[0]++)))
                .label("Zoom")
                .w(260)));
    run(app, "focus role=slider\nkey PageUp");
    assertEquals(133, value[0], "PageUp jumps to the next detent, even off the step grid");
    assertTrue(app.tree().dump().contains("\"133%\""), "readout updates with the value");
    run(app, "key PageUp");
    assertEquals(200, value[0], "out-of-range detents are ignored");
    run(app, "key PageDown\nframe\nkey PageDown\nframe\nkey PageDown");
    assertEquals(85, value[0], "past the first detent, PageDown falls back to a page move");
    run(app, "key ArrowRight");
    assertEquals(90, value[0], "arrows still move by step");
    run(app, "key Home");
    assertEquals(50, value[0]);
    run(app, "key End");
    assertEquals(200, value[0]);
    run(app, "press role=button label=\"Reset\"");
    assertEquals(1, leadingPresses[0], "the leading slot takes its own press");
    assertEquals(200, value[0], "pressing a slot does not move the knob");
    run(app, "focus role=button label=\"Reset\"\nkey Home");
    assertEquals(200, value[0], "a key for a focused slot is not the slider's");
    // The rail is the 4px-tall track inside the slider; pressing 4px past 133 snaps magnetically.
    float[] rail = StructureTest.rect(StructureTest.line(app.tree().dump(), "x4"));
    float xNear133 = rail[0] + rail[2] * (133 - 50) / 150f + 4;
    run(app, "press " + xNear133 + "," + (rail[1] + rail[3] / 2));
    assertEquals(133, value[0], "pointer press near a detent snaps magnetically to it");

    int[] offGrid = {9};
    App<Object> ends = new App<>(
        new Object(),
        x -> col()
            .child(Slider.slider(
                offGrid[0], 0, 10, 3, v -> offGrid[0] = v, Slider.options().detents(10))));
    run(ends, "focus role=slider\nkey PageUp\nframe\nkey End");
    assertEquals(10, offGrid[0], "End does not drop a detent at max back to the last stop");
  }

  @Test
  void aSliderDragStillHitsADetentWhenTheReadoutWidensMidDrag() throws IOException {
    int[] value = {0};
    App<Object> app = new App<>(
        new Object(),
        x -> col()
            .child(Slider.slider(
                    value[0],
                    0,
                    100,
                    1,
                    v -> value[0] = v,
                    Slider.options()
                        .detents(85)
                        .readout(v -> v == 0 ? "Mute" : v == 100 ? "Max" : v + " decibels"))
                .w(240)));
    run(app, "");
    float[] startRail = StructureTest.rect(StructureTest.line(app.tree().dump(), "x4"));
    float y = startRail[1] + startRail[3] / 2;
    // Start dragging from min ("Mute") into the middle so the readout widens and narrows the rail.
    run(
        app,
        "down " + startRail[0] + "," + y + "\nmove " + (startRail[0] + startRail[2] / 2) + "," + y);
    float[] narrowRail = StructureTest.rect(StructureTest.line(app.tree().dump(), "x4"));
    assertTrue(
        narrowRail[2] < startRail[2],
        "readout widening mid-drag narrows the rail: " + narrowRail[2] + " vs " + startRail[2]);
    // Drag onto the visible 85 detent tick on the narrowed rail and release.
    float detentX = narrowRail[0] + narrowRail[2] * 85 / 100f;
    run(app, "move " + detentX + "," + y + "\nup " + detentX + "," + y);
    assertEquals(
        85, value[0], "dragging onto the shown detent selects it despite the narrower rail");
  }

  @Test
  void aSliderDragWithQueuedMovesMapsAgainstTheDrawnTrackWidth() throws IOException {
    int[] value = {0};
    App<Object> app = new App<>(
        new Object(),
        x -> col()
            .child(Slider.slider(
                    value[0],
                    0,
                    100,
                    1,
                    v -> value[0] = v,
                    Slider.options()
                        .detents(85)
                        .readout(v -> v == 0 ? "Mute" : v == 100 ? "Max" : v + " decibels"))
                .w(240)));
    run(app, "");
    float[] rail = StructureTest.rect(StructureTest.line(app.tree().dump(), "x4"));
    float y = rail[1] + rail[3] / 2;
    float tickX = rail[0] + rail[2] * 85 / 100f;
    // Queue the whole drag in one frame: the first move selects 85 and narrows the track,
    // which has not been drawn yet, so the next move must still map against the drawn rail.
    run(
        app,
        String.join(
            "\n",
            "down " + (tickX - 16) + "," + y,
            "move " + (tickX - 4) + "," + y,
            "move " + tickX + "," + y,
            "up " + tickX + "," + y));
    assertEquals(
        85, value[0], "queued moves in one frame keep mapping against the drawn track width");
  }

  /** As WAI-ARIA's radio group: with none checked, Space checks the first; then nothing more. */
  @Test
  void spaceChecksTheFirstChoiceOfAGroupWithoutOne() throws IOException {
    for (boolean segmented : new boolean[] {false, true}) {
      int[] selected = {-1};
      List<Integer> told = new ArrayList<>();
      App<Object> app = new App<>(new Object(), x -> {
        IntConsumer choose = i -> {
          selected[0] = i;
          told.add(i);
        };
        List<String> choices = List.of("A", "B");
        return col()
            .child(
                segmented
                    ? Segmented.segmented(choices, selected[0], choose)
                    : Radio.radioGroup(choices, selected[0], choose));
      });
      run(app, "key Tab\nkey Space\nframe\nkey Space");
      assertEquals(List.of(0), told, segmented ? "segmented" : "radio");
    }
  }
}
