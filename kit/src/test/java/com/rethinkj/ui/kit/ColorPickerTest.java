package com.rethinkj.ui.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ColorPickerTest {
  private final ColorPicker.State picker = new ColorPicker.State();

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  private static void run(App<?> app, String steps) throws IOException {
    Script.run(
        "size 400 360\nframe\n" + steps + "\nframe", app, Path.of("target/color-picker-test"));
  }

  @Test
  void hueAtGrayAndSaturationAtBlackSurviveAndDragsClampToTheEdges() throws IOException {
    List<Integer> colors = new ArrayList<>();
    colors.add(0x80000000);
    App<List<Integer>> app = new App<>(
        colors,
        values -> El.col()
            .wFull()
            .hFull()
            .padding(12)
            .child(
                ColorPicker.colorPicker(values.getLast(), picker, values::add).w(300)));
    run(app, """
        key Tab
        key End
        key Tab
        key ArrowRight
        press role=slider label="Hue"
        key Enter
        key Space""");
    assertEquals(List.of(0x80000000), colors, "hue and saturation alone do not change black");
    run(app, "key Tab shift\nkey ArrowUp");
    assertEquals(0x80000303, colors.getLast(), "the middle of the hue strip was cyan");
    run(app, """
        down role=slider label="Saturation and brightness"
        move 360,0
        move 360,40
        move 360,0
        up 360,0""");
    assertEquals(0x8000FFFF, colors.getLast());
    assertEquals(5, colors.size(), "returning to cyan reports it again, releasing does not");
    run(app, "press role=slider label=\"Saturation and brightness\"");
    assertEquals(0x80408080, colors.getLast());
    assertTrue(
        app.tree().dump().contains("label=\"Hex\" \"#80408080\""), app.tree().dump());
  }

  @Test
  void editsKeepInvalidDraftsAndUpdateTheOtherFieldsOnAValidColor() throws IOException {
    Editing<Integer> editing = Editing.of(Colors.WHITE);
    App<Editing<Integer>> app = new App<>(
            editing, model -> El.col().child(ColorPicker.colorPicker(model.root(), picker)))
        .provide(Texts.CURRENT, ignored -> new GermanTexts());
    run(app, """
        focus role=textbox label="Hex"
        key A control
        type "#803a"
        """);
    assertFalse(editing.valid());
    assertEquals(Colors.WHITE, editing.value());
    assertTrue(app.tree().dump().contains("Erwartet wird #RRGGBB oder #AARRGGBB"));
    run(app, "type \"69bd\"");
    assertTrue(editing.valid());
    assertEquals(0x803A69BD, editing.value());
    String dump = app.tree().dump();
    assertTrue(dump.contains("label=\"Rot\" \"58\""), dump);
    assertTrue(dump.contains("label=\"Grün\" \"105\""), dump);
    assertTrue(dump.contains("label=\"Blau\" \"189\""), dump);
    run(app, "focus role=textbox label=\"Grün\"\nkey A control\nclipboard \"256\"\nkey V control");
    assertFalse(editing.valid());
    assertEquals(0x803A69BD, editing.value());
    run(app, "key Backspace");
    assertTrue(editing.valid());
    assertEquals(0x803A19BD, editing.value());
    assertTrue(app.tree().dump().contains("label=\"Hex\" \"#803A19BD\""));
    run(app, "type \"6\"");
    assertFalse(editing.valid());
    assertEquals(0x803A19BD, editing.value(), "25 is the last valid value on the way to 256");
    run(app, "key A control\nkey Delete");
    assertFalse(editing.valid());
    editing.reset();
    app.invalidate();
    run(app, "");
    assertTrue(editing.valid());
    assertTrue(app.tree().dump().contains("label=\"Grün\" \"255\""));
  }

  @Test
  void aReadOnlyColorHasNoTabStops() throws IOException {
    App<Integer> app = new App<>(
        Colors.BLACK,
        color -> El.col().child(ColorPicker.colorPicker(Prop.of(() -> color, null), picker)));
    run(app, "press role=slider label=\"Hue\"\nkey Tab");
    assertNull(app.focused());
    assertTrue(StructureTest.line(app.tree().dump(), "role=group").contains(" disabled"));
  }
}
