package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.testing.Elements.find;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.text.Font;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Elements over a range of a field's text ({@link El#range}), a field as high as its rows ({@link
 * El#fitLines}) and Tab passing a field by ({@link El#skipTab}): a read-only paragraph in
 * JetBrains Mono at 14, whose characters advance 8.5, 80 wide, so nine characters a row.
 */
class RangeTest {

  private static final String TEXT = "see the link here and more";
  private final List<String> pressed = new ArrayList<>();

  @BeforeEach
  void needsText() {
    TextLibraries.assumeLoaded();
  }

  private App<Object> app() {
    App<Object> app = new App<>(
        new Object(),
        s -> col()
            .padding(10)
            .children(
                el().key("before").focusable().size(10, 10),
                El.text(TEXT)
                    .editable(e -> {})
                    .readOnly()
                    .multiline()
                    .wrapText()
                    .fitLines()
                    .skipTab()
                    .key("p")
                    .font(Font.mono())
                    .fontSize(14)
                    .w(80)
                    .child(el().key("link")
                        .role("link")
                        .label("link here")
                        .range(8, 17)
                        .focusable()
                        .cursor(Cursor.POINTER)
                        .onPress(() -> pressed.add("link"))
                        .whenHovered(l -> l.fill(0x330000FF))),
                el().key("after").focusable().size(10, 10)));
    app.textRendering(TextRendering.LINUX);
    app.resize(200, 200, 1);
    app.frame();
    return app;
  }

  @Test
  void theFieldIsAsHighAsItsRowsAndTheRangeLiesOverItsRows() {
    App<Object> app = app();
    El p = find(app.tree(), "p");
    El link = find(app.tree(), "link");
    // "see the " / "link here " / "and more": three rows of 18 pixels.
    assertEquals(3 * 18, p.height(), app.tree().dump());
    // "link here" wraps: "see the " ends the first row, so it lies on the second, from 0 to 76.5.
    assertEquals(
        List.of(new Text.Box(0, 0, 76.5f, 18)), link.rangeBoxes(), app.tree().dump());
    assertEquals(0, link.x());
    assertEquals(18, link.y());
  }

  @Test
  void aRangeOverTwoRowsIsHitOnlyOnItsRows() {
    App<Object> app = new App<>(
        new Object(),
        s -> col()
            .padding(10)
            .children(El.text("abcdefgh ijklmnop")
                .editable(e -> {})
                .readOnly()
                .multiline()
                .wrapText()
                .fitLines()
                .key("p")
                .font(Font.mono())
                .fontSize(14)
                .w(80)
                .child(el().key("link").range(4, 13).onPress(() -> pressed.add("link")))));
    app.textRendering(TextRendering.LINUX);
    app.resize(200, 200, 1);
    app.frame();
    El link = find(app.tree(), "link");
    // "efgh " on the first row from 34 to its end at 76.5, "ijkl" on the second from 0.
    assertEquals(
        List.of(new Text.Box(34, 0, 42.5f, 18), new Text.Box(0, 18, 34, 18)),
        link.rangeBoxes(),
        app.tree().dump());
    app.pointerDown(10 + 4, 10 + 9); // "a": the field's
    app.pointerUp(10 + 4, 10 + 9);
    app.pointerDown(10 + 60, 10 + 18 + 9); // after "ijkl", inside the bounding box
    app.pointerUp(10 + 60, 10 + 18 + 9);
    app.frame();
    assertEquals(List.of(), pressed);
    app.pointerDown(10 + 40, 10 + 9); // "f"
    app.pointerUp(10 + 40, 10 + 9);
    app.frame();
    assertEquals(List.of("link"), pressed);
  }

  @Test
  void theLastRangeColorsEachClusterOverTheFieldsOwnColor() {
    String text = "a\u0301bcde"; // The first glyph takes two UTF-16 units.
    int black = 0xFF000000;
    int red = 0xFFFF0000;
    int blue = 0xFF0000FF;
    Highlighter expected = (line, state, out) -> {
      out.color(2, 3, red).color(3, 5, Colors.mix(black, blue, 0.5));
      return null;
    };
    byte[] pixels = Areas.start(text, f -> f.color(black).highlight(1, expected), 1)
        .render()
        .pixels()
        .rgba();
    for (int end : new int[] {3, 5}) { // The red range ends at the blue one or overlaps it.
      App<?> app = Areas.start(
          text,
          f -> f.color(black)
              .children(
                  el().range(2, end).color(red), el().range(3, 5).color(blue).opacity(0.5f)),
          1);
      assertArrayEquals(pixels, app.render().pixels().rgba());
    }
  }

  @Test
  void tabReachesTheRangeAndPassesTheFieldByAndEnterPressesIt() {
    App<Object> app = app();
    app.keyDown(new Key("Tab"));
    app.frame();
    assertEquals("before", app.focused().key());
    app.keyDown(new Key("Tab"));
    app.frame();
    assertEquals("link", app.focused().key(), "the field is passed by");
    app.keyDown(new Key("Enter"));
    app.frame();
    assertEquals(List.of("link"), pressed);
    app.keyDown(new Key("Tab"));
    app.frame();
    assertEquals("after", app.focused().key());
    // A press still focuses the field, for selecting.
    app.pointerDown(10 + 4, 20 + 9);
    app.pointerUp(10 + 4, 20 + 9);
    app.frame();
    assertEquals("p", app.focused().key());
  }

  @Test
  void theRangeIsHoveredWithThePointerCursorAndItsLineIsInTheDump() {
    App<Object> app = app();
    app.pointerMove(10 + 20, 20 + 18 + 9);
    app.frame();
    assertEquals(Cursor.POINTER, app.cursor());
    String dump = app.tree().dump();
    assertTrue(dump.contains("el #link role=link label=\"link here\" 10,38 76.5x18 hovered"), dump);
  }
}
