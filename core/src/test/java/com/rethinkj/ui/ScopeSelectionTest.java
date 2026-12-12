package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.Fields.key;
import static com.rethinkj.ui.Fields.press;
import static com.rethinkj.ui.testing.Elements.bounds;
import static com.rethinkj.ui.testing.Elements.find;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.testing.Elements.Bounds;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Extending, restoring and copying selections across read-only fields and virtual rows. */
class ScopeSelectionTest {
  private static final int COLUMNS = 8;
  private static final float COLUMN_WIDTH = 100;
  private static final float ROW_HEIGHT = 24;

  @BeforeEach
  void needsText() {
    TextLibraries.assumeLoaded();
  }

  private static void start(App<?> app, int width, int height) {
    app.textRendering(TextRendering.LINUX);
    app.resize(width, height, 1);
    app.frame();
  }

  private static El readOnly(String text, String key) {
    return El.text(text).editable(null).readOnly().key(key).size(180, 24);
  }

  private static void drag(App<?> app, float x, float y, float toX, float toY) {
    app.pointerDown(x, y);
    app.pointerMove(toX, toY);
    app.pointerUp(toX, toY);
    app.frame();
  }

  private static String copy(App<?> app) {
    return copy(app, "C");
  }

  private static String copy(App<?> app, String shortcut) {
    // A missed command must not pass by leaving the last copy on the clipboard.
    app.clipboard().write("stale");
    key(app, shortcut, Key.CONTROL);
    return app.clipboard().read();
  }

  private static El scrollToRow(App<?> app, int row) {
    app.scrollToRow(find(app, "list"), row);
    app.frame();
    return find(app, "list");
  }

  @Test
  void dragAndShiftPressExtendAcrossFieldsUntilAPressOutside() {
    App<Object> app = new App<>(
        new Object(),
        state -> col()
            .wFull()
            .hFull()
            .padding(10)
            .gap(12)
            .child(col()
                .key("scope")
                .selectionScope()
                .gap(12)
                .child(readOnly("alpha one", "f0").w(160).padding(0, 4))
                .child(col()
                    .selectionScope() // nested scope counts as the outermost one
                    .child(readOnly("beta two", "f1").w(160).padding(0, 4)))
                .child(readOnly("secret", "secret").masked().w(160).padding(0, 4))
                .child(readOnly("gamma three", "f2").w(160).padding(0, 4)))
            .child(el().key("outside").w(160).h(24)));
    start(app, 200, 220);

    // Drag through both halves of the gap, the nested field and the masked field.
    app.pointerDown(42, 22);
    app.pointerMove(42, 37); // gap closer to f0 than f1
    app.frame();
    assertFalse(find(app, "f1").editor().hasSelection(), "gap near f0 stays in f0");

    app.pointerMove(42, 43); // gap closer to f1 than f0
    app.frame();
    assertTrue(find(app, "f1").editor().hasSelection(), "gap near f1 enters f1");

    app.pointerMove(52, 130); // inside f2
    app.pointerUp(52, 130);
    app.frame();

    El f0 = find(app, "f0");
    El f2 = find(app, "f2");
    assertEquals("beta two", find(app, "f1").editor().selectedText());
    assertFalse(
        find(app, "secret").editor().hasSelection(),
        "a masked field never joins a scope selection");
    // Unfocused fields of the scope show their selection without a caret.
    assertSame(f2, app.focused());
    assertFalse(f0.text().selection().isEmpty(), "unfocused f0 shows its selection");
    assertNull(f0.text().caret(), "unfocused f0 shows no caret");

    String expected = "a one\nbeta two\ngamm";
    assertEquals(expected, copy(app));
    assertEquals(expected, copy(app, "Insert"), "Control+Insert also copies across fields");

    // The reverse drag also copies in tree order.
    drag(app, 52, 130, 42, 22);
    assertEquals("beta two", find(app, "f1").editor().selectedText());
    assertEquals(expected, copy(app));

    // Shift extends the selection from the same anchor.
    press(app, 42, 22, 1, 0);
    int anchor = find(app, "f0").editor().anchor();
    press(app, 48, 58, 1, Key.SHIFT); // into f1
    assertEquals(anchor, find(app, "f0").editor().anchor());
    assertTrue(find(app, "f1").editor().caret() > 0);
    press(app, 52, 130, 1, Key.SHIFT); // further into f2 from f0's anchor
    assertEquals("beta two", find(app, "f1").editor().selectedText());

    // A press outside the scope's fields clears the cross-field selection.
    press(app, 50, 166, 1, 0); // on #outside
    assertFalse(find(app, "f0").editor().hasSelection());
    assertFalse(find(app, "f2").editor().hasSelection());
    assertTrue(find(app, "f1").text().selection().isEmpty());
  }

  @Test
  void aSelectionFollowsKeyedRowsWithMultipleFields() {
    record Item(int id, String title, String body) {}
    List<Item> items = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      items.add(new Item(i, "Title " + i, "Body " + i + " text"));
    }
    RowHeights heights = new RowHeights(i -> 48, i -> items.get(i).id());
    App<List<Item>> app = new App<>(
        items,
        list -> col()
            .wFull()
            .hFull()
            .selectionScope()
            .child(col()
                .key("list")
                .grow(1)
                .minSize(0, 0)
                .rows(
                    list.size(),
                    heights,
                    i -> col()
                        .padding(4)
                        .child(readOnly(list.get(i).title(), "title").size(200, 20))
                        .child(readOnly("hidden", "secret").masked().size(200, 1))
                        .child(readOnly(list.get(i).body(), "body").size(200, 20)))));
    start(app, 240, 160);

    El list = find(app, "list");
    Bounds body = bounds(app, find(list.children().get(1), "body"));
    press(app, body.x() + 28, body.y() + 10, 1, 0);

    // Shift+click a title when the anchor row is no longer built.
    list = scrollToRow(app, 40);
    assertTrue(list.firstRow() > 1, "row 1 is no longer built");
    El row40 = list.children().get(40 - list.firstRow());
    Bounds title = bounds(app, find(row40, "title"));
    press(app, title.x() + 30, title.y() + 10, 1, Key.SHIFT);

    String expected = copy(app);
    List<String> lines = expected.lines().toList();
    // Row 1 body + 38 full rows (2..39, 2 fields each = 76) + Row 40 title = 78 lines.
    assertEquals(78, lines.size(), "all unmasked fields across rows 1..40: " + lines.size());
    assertEquals("y 1 text", lines.getFirst());
    assertEquals("Title 2", lines.get(1));
    assertEquals("Body 2 text", lines.get(2));
    assertEquals("Title 20", lines.get(37));
    assertEquals("Body 39 text", lines.get(76));
    assertTrue(lines.getLast().startsWith("Tit"), lines.getLast());
    assertFalse(expected.contains("hidden"), "masked fields are excluded");

    // Prepending three items moves the selected rows to 4 through 43.
    items.add(0, new Item(-3, "New -3", "New body -3"));
    items.add(1, new Item(-2, "New -2", "New body -2"));
    items.add(2, new Item(-1, "New -1", "New body -1"));
    app.invalidate();
    app.frame();
    assertEquals(expected, copy(app), "selection follows keyed rows after prepend");

    // Scroll back to the remapped anchor row (now row 4) and verify it shows its selection again.
    list = scrollToRow(app, 4);
    El movedRow = list.children().get(4 - list.firstRow());
    assertFalse(
        find(movedRow, "title").editor().hasSelection(), "title before anchor is unselected");
    assertTrue(find(movedRow, "body").editor().hasSelection(), "remapped anchor body is selected");
    assertFalse(find(movedRow, "body").text().selection().isEmpty());
  }

  @Test
  void footersFollowAllVirtualRowsInCopyOrder() {
    App<Object> app = new App<>(
        new Object(),
        state -> col()
            .wFull()
            .hFull()
            .selectionScope()
            .child(readOnly("Header text", "header").w(200))
            .child(col()
                .key("list")
                .grow(1)
                .minSize(0, 0)
                .rows(20, 32, i -> readOnly("Row " + i + " text", "row").size(200, 32)))
            .child(readOnly("Footer one", "footer1").w(200))
            .child(readOnly("Footer two", "footer2").w(200)));
    start(app, 240, 220);

    // Anchor in row 2 and extend to the first footer after the anchor scrolls out of view.
    Bounds row2 = bounds(app, find(app, "list").children().get(2));
    press(app, row2.x() + 28, row2.y() + 12, 1, 0);
    El list = scrollToRow(app, 19);
    assertTrue(list.firstRow() > 2, "row 2 is no longer built");
    Bounds footer1 = bounds(app, find(app, "footer1"));
    press(app, footer1.x() + 36, footer1.y() + 12, 1, Key.SHIFT);

    assertFalse(find(app, "header").editor().hasSelection(), "header stays unselected");
    El row19 = find(app, "list").children().getLast();
    assertTrue(row19.editor().hasSelection(), "last row before footer is selected");
    assertFalse(row19.text().selection().isEmpty());
    assertTrue(find(app, "footer1").editor().hasSelection(), "footer1 is selected");
    assertFalse(find(app, "footer2").editor().hasSelection(), "footer2 stays unselected");

    List<String> downLines = copy(app).lines().toList();
    assertEquals(19, downLines.size(), "rows 2..19 plus footer1: " + downLines);
    assertTrue(downLines.getFirst().endsWith("2 text"), downLines.getFirst());
    assertEquals("Row 3 text", downLines.get(1));
    assertEquals("Row 19 text", downLines.get(17));
    assertTrue(downLines.getLast().startsWith("Foo"), "footer copied last: " + downLines.getLast());

    // Scrolling back up shows row 2 selected and rows before it unselected.
    list = scrollToRow(app, 0);
    assertFalse(list.children().get(1).editor().hasSelection(), "row 1 before anchor unselected");
    assertTrue(list.children().get(2).editor().hasSelection(), "rebuilt row 2 stays selected");
    assertFalse(list.children().get(2).text().selection().isEmpty());

    // Dragging upward from footer2 into row 19 copies in tree order: row 19, footer1, footer2.
    list = scrollToRow(app, 19);
    Bounds lastRow = bounds(app, list.children().getLast());
    Bounds footer2 = bounds(app, find(app, "footer2"));
    drag(app, footer2.x() + 36, footer2.y() + 12, lastRow.x() + 28, lastRow.y() + 12);
    List<String> upLines = copy(app).lines().toList();
    assertEquals(List.of(" 19 text", "Footer one", "Foote"), upLines);
  }

  @Test
  void aSelectionFollowsFieldsByKeyOrFieldStateUntilAnEndpointLeaves() {
    // "b" has no key, only a FieldState, which the selection follows as well.
    FieldState beta = new FieldState();
    record Item(String key, String text) {}
    List<Item> items = new ArrayList<>(List.of(
        new Item("a", "Alpha one"), new Item("b", "Beta two"), new Item("c", "Gamma three")));
    App<List<Item>> app = new App<>(items, list -> {
      El scope = col().key("scope").selectionScope().gap(8);
      for (Item item : list) {
        El field = El.text(item.text()).editable(null).readOnly().w(180).h(24).padding(0, 4);
        scope.child(item.key().equals("b") ? field.fieldState(beta) : field.key(item.key()));
      }
      return col().wFull().hFull().padding(10).child(scope);
    });
    start(app, 220, 200);

    // Drag across "a" (y 10..34) into "b" (y 42..66).
    drag(app, 42, 22, 46, 54);
    String expected = "a one\nBeta ";
    assertEquals(expected, copy(app));

    // Insert a keyed field before the selection.
    items.add(0, new Item("pre", "Inserted zero"));
    app.invalidate();
    app.frame();
    assertFalse(find(app, "pre").editor().hasSelection(), "inserted field is not selected");
    assertTrue(find(app, "pre").text().selection().isEmpty());
    assertTrue(find(app, "a").editor().hasSelection(), "anchor field stays selected");
    assertFalse(find(app, "a").text().selection().isEmpty());
    assertTrue(beta.editor.hasSelection(), "end field stays selected");
    assertFalse(find(app, "c").editor().hasSelection(), "trailing field stays unselected");
    assertEquals(expected, copy(app), "Ctrl+C copies the same fields after insert");

    // Removing the inserted field keeps the selection on "a" and "b".
    items.remove(0);
    app.invalidate();
    app.frame();
    assertTrue(find(app, "a").editor().hasSelection());
    assertTrue(beta.editor.hasSelection());
    assertFalse(find(app, "c").editor().hasSelection());
    assertEquals(expected, copy(app), "Ctrl+C copies the same fields after remove");

    // Removing an endpoint clears the selection.
    items.remove(0);
    app.invalidate();
    app.frame();
    assertFalse(beta.editor.hasSelection(), "selection ends when anchor leaves");
    assertTrue(beta.editor.element().text().selection().isEmpty());
  }

  @Test
  void aScopeInsideAVirtualRowFollowsItsFieldsWhenAnotherIsInserted() {
    List<String> keys = new ArrayList<>(List.of("a", "b"));
    App<List<String>> app = new App<>(
        keys,
        list -> col()
            .wFull()
            .hFull()
            .child(col().key("list").grow(1).minSize(0, 0).rows(3, 100, i -> {
              El scope = col().selectionScope().gap(8);
              for (String key : list) {
                scope.child(readOnly("Field " + key, key));
              }
              return scope;
            })));
    start(app, 220, 300);
    Bounds first = bounds(app, find(app, "a"));
    Bounds second = bounds(app, find(app, "b"));
    drag(app, first.x() + 20, first.y() + 12, second.x() + 30, second.y() + 12);
    String expected = "ld a\nField";
    assertEquals(expected, copy(app));
    keys.add(0, "pre");
    app.invalidate();
    app.frame();
    assertFalse(find(app, "pre").editor().hasSelection(), "inserted field is not selected");
    assertEquals(expected, copy(app), "Ctrl+C copies the same fields after insert");
  }

  private static El line(int number) {
    return readOnly("line " + number, "l" + number);
  }

  private static El inScope(El list) {
    return col()
        .wFull()
        .hFull()
        .child(col()
            .key("scope")
            .selectionScope()
            .grow(1)
            .minSize(0, 0)
            .child(list.key("list").grow(1).minSize(0, 0)));
  }

  private static El nestedList(int count, RowHeights outer, Supplier<El> inner) {
    return inScope(col()
        .rows(
            count,
            outer,
            row -> row == 1
                ? col().children(readOnly("head", "head"), inner.get())
                : readOnly("message " + row, "m" + row)));
  }

  @Test
  void selectingTextInANestedListBuildsTheRowAndScrollsItIntoView() {
    RowHeights outer = new RowHeights(i -> 30);
    RowHeights inner = new RowHeights(i -> 30);
    App<Object> app = new App<>(
        new Object(),
        state -> nestedList(3, outer, () -> col().rows(200, inner, ScopeSelectionTest::line)));
    start(app, 220, 160);

    El scope = find(app, "scope");
    String all = app.scopeText(scope);
    assertTrue(all.startsWith("message 0\nhead\nline 0\nline 1\n"), all);
    assertTrue(all.endsWith("\nline 199\nmessage 2"), all);

    int at = all.indexOf("line 150");
    assertNull(find(app, "l150"), "row 150 is not built yet");
    app.select(scope, at + 8, at + 5); // "150"
    app.frame();
    El field = find(app, "l150");
    assertNotNull(field, "row 150 scrolled into view and built");
    assertEquals("150", field.editor().selectedText());

    assertEquals("150", copy(app));
  }

  @Test
  void selectionFollowsTheKeyOfANestedRow() {
    List<Integer> lines = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      lines.add(i);
    }
    RowHeights inner = new RowHeights(i -> 30, lines::get);
    App<Object> app = new App<>(
        new Object(),
        state -> nestedList(
            30,
            new RowHeights(i -> 30),
            () -> col().rows(lines.size(), inner, index -> line(lines.get(index)))));
    start(app, 220, 160);
    String all = app.scopeText(find(app, "scope"));
    int at = all.indexOf("line 30");
    app.select(find(app, "scope"), at + 7, at + 5); // "30"
    app.frame();

    lines.add(10, 100); // above the selection
    lines.remove(Integer.valueOf(50)); // below it
    app.invalidate();
    app.frame();
    assertEquals("30", find(app, "l30").editor().selectedText());

    scrollToRow(app, 20);
    assertNull(find(app, "head"), "the row with the inner list is out of view");
    lines.remove(Integer.valueOf(5)); // above the selection, in a row not built
    app.invalidate();
    app.frame();
    assertEquals("30", copy(app));
  }

  @Test
  void scopeTextSelectAndDecorateSpanFieldsAndVirtualRows() {
    record Selection(int caret, int anchor) {}
    List<Selection> reports = new ArrayList<>();
    int[] mark = {0, 0};
    App<StringBuilder> app = new App<>(
        new StringBuilder("tail"),
        tail -> col()
            .wFull()
            .hFull()
            .child(col()
                .key("scope")
                .selectionScope()
                .onSelect((caret, anchor) -> reports.add(new Selection(caret, anchor)))
                .grow(1)
                .minSize(0, 0)
                .decorate((line, start, text, out) -> {
                  int end = start + text.length();
                  if (mark[1] > start && mark[0] < end) {
                    int a = Math.max(mark[0], start) - start;
                    int b = Math.min(mark[1], end) - start;
                    out.background(a, b, 0x44FFCC00);
                    out.underline(a, b, 0xFFFFCC00);
                  }
                })
                .child(readOnly("lead", "lead"))
                .child(readOnly("hidden", "hidden").masked())
                .child(readOnly("", "empty"))
                .child(col().key("list").grow(1).minSize(0, 0).rows(30, 30, i -> {
                  El field = El.text("row " + i + " item")
                      .editable(null)
                      .readOnly()
                      .multiline()
                      .fitLines()
                      .key("r" + i)
                      .w(180);
                  if (i == 0) {
                    field.decorate((line, start, text, out) -> out.background(0, 3, 0x2200FF00));
                  }
                  return field;
                }))
                .child(readOnly(tail.toString(), "tail"))));
    app.textRendering(TextRendering.LINUX);
    app.resize(220, 160, 2);
    app.frame();

    El scope = find(app, "scope");
    String all = app.scopeText(scope);
    assertTrue(all.startsWith("lead\nrow 0 item\n"), all);
    assertFalse(all.contains("hidden"), "masked fields are excluded");
    assertTrue(all.endsWith("\nrow 29 item\ntail"), all);

    // Both the scope and row zero decorate this range.
    int row0Start = all.indexOf("row 0 item");
    mark[0] = row0Start + 6; // "item"
    mark[1] = row0Start + 10;
    app.invalidate();
    app.frame();
    El r0 = find(app, "r0");
    assertTrue(r0.text().marks().size() >= 3, "own background plus scope background and underline");
    assertArrayEquals(new int[] {6, 10}, r0.text().underlined());

    // Selecting a match brings its row into view and applies the decoration.
    int row25Start = all.indexOf("row 25 item");
    assertNull(find(app, "r25"), "row 25 is not built yet");
    mark[0] = row25Start + 4;
    mark[1] = row25Start + 11; // "25 item"
    app.select(find(app, "scope"), mark[1], mark[0]);
    app.frame();

    El r25 = find(app, "r25");
    assertNotNull(r25, "row 25 scrolled into view and built");
    assertEquals("25 item", r25.editor().selectedText());
    assertArrayEquals(new int[] {4, 11}, r25.text().underlined());

    assertEquals("25 item", copy(app));
    Selection match = new Selection(mark[1], mark[0]);
    assertEquals(List.of(match), reports);

    app.state().append('!');
    app.invalidate();
    app.frame();
    assertEquals(List.of(match, match), reports, "new scope text at unchanged offsets");
  }

  private static El columns(String area, String list, int rows, float height) {
    return row()
        .key(area)
        .scrollBoth()
        .size(220, height)
        .child(col()
            .size(COLUMNS * COLUMN_WIDTH, height)
            .child(col()
                .key(list)
                .grow(1)
                .minSize(0, 0)
                .rows(rows, ROW_HEIGHT, ScopeSelectionTest::cells)));
  }

  private static El cells(int index, float from, float to) {
    El line = row().key("row-" + index);
    for (int column = 0; column < COLUMNS; column++) {
      float left = column * COLUMN_WIDTH;
      if (left + COLUMN_WIDTH > from && left < to) {
        if (line.children().isEmpty()) {
          line.padding(0, 0, 0, left);
        }
        line.child(readOnly("R" + index + "C" + column + " text", "cell-" + index + "-" + column)
            .w(COLUMN_WIDTH));
      }
    }
    return line;
  }

  @Test
  void scrollingSidewaysKeepsSelectionsAcrossVirtualColumns() {
    App<Object> app =
        new App<>(new Object(), state -> columns("area", "list", 6, 120).selectionScope());
    start(app, 220, 120);

    assertNull(find(app, "cell-1-4"), "trailing columns are outside the initial span");

    // Drag from row 1 col 0 into row 2 col 1.
    drag(app, 30, ROW_HEIGHT + 12, COLUMN_WIDTH + 45, 2 * ROW_HEIGHT + 12);
    assertTrue(find(app, "cell-1-0").editor().hasSelection());
    assertFalse(find(app, "cell-2-2").editor().hasSelection());

    String expected = copy(app);
    List<String> lines = expected.lines().toList();
    assertEquals(10, lines.size(), "row 1 cols 0..7 + row 2 cols 0..1: " + lines);
    assertEquals("R1C4 text", lines.get(4), "unbuilt column in row 1 copied");
    assertEquals("R2C0 text", lines.get(8));

    // Scroll sideways far enough that both anchor (col 0) and end (col 1) leave the built span.
    app.wheel(100, 60, 480, 0);
    app.frame();
    assertNull(find(app, "cell-1-0"), "anchor column left the built span");
    assertTrue(find(app, "cell-1-4").editor().hasSelection(), "row 1 stays highlighted");
    assertFalse(find(app, "cell-2-3").editor().hasSelection(), "row 2 after the end");
    assertEquals(expected, copy(app), "Ctrl+C copies the same while scrolled");

    // Scrolling back restores both endpoint highlights.
    app.wheel(100, 60, -480, 0);
    app.frame();
    assertTrue(find(app, "cell-1-0").editor().hasSelection());
    assertTrue(find(app, "cell-2-1").editor().hasSelection());
    assertFalse(find(app, "cell-2-2").editor().hasSelection());
    assertEquals(expected, copy(app), "Ctrl+C is unchanged after scrolling back");

    // Shift+click while scrolled sideways extends from the unbuilt anchor column.
    app.wheel(100, 60, 480, 0);
    app.frame();
    Bounds cell = bounds(app, find(app, "cell-2-5"));
    press(app, cell.x() + 45, cell.y() + 12, 1, Key.SHIFT);
    assertTrue(find(app, "cell-2-5").editor().hasSelection(), "row 2 col 5 is the new end");
    assertFalse(find(app, "cell-2-6").editor().hasSelection());
    List<String> extended = copy(app).lines().toList();
    assertEquals(14, extended.size(), "row 1 cols 0..7 + row 2 cols 0..5: " + extended);
    assertEquals(lines.get(0), extended.get(0), "anchor offset in unbuilt col 0 preserved");
  }

  private static El rowWithNestedList(int index, float from, float to) {
    El line = row().key("row-" + index);
    if (index != 1) {
      return from < 100 ? line.child(readOnly("outer " + index, "o-" + index).w(100)) : line;
    }
    if (from < 240) {
      line.child(readOnly("lead", "lead").w(100))
          .child(col()
              .key("inner-col")
              .size(140, 96)
              .child(col()
                  .key("inner")
                  .grow(1)
                  .minSize(0, 0)
                  .rows(40, 24, row -> readOnly("inner " + row, "in-" + row).w(140))));
    }
    if (to > 1400) {
      line.child(col().key("gap").w(from < 240 ? 1160 : 1400))
          .child(readOnly("tail value", "tail").w(140));
    }
    return line;
  }

  @Test
  void columnsOutsideTheViewportCountAllFieldsInANestedList() {
    App<Object> app = new App<>(
        new Object(),
        state -> row()
            .key("area")
            .scrollBoth()
            .selectionScope()
            .size(200, 160)
            .child(col()
                .size(1600, 160)
                .child(col()
                    .key("list")
                    .grow(1)
                    .minSize(0, 0)
                    .rows(3, 96, ScopeSelectionTest::rowWithNestedList))));
    start(app, 200, 160);

    assertNull(find(app, "in-30"), "trailing inner rows are not built");
    assertNull(find(app, "tail"), "the field after the inner list lies sideways out");

    El scope = find(app, "area");
    String all = app.scopeText(scope);
    assertTrue(all.contains("lead\ninner 0\n"), all);
    assertTrue(all.contains("inner 39\ntail value"), all);

    int tailAt = all.indexOf("tail value");
    app.select(scope, tailAt + 10, tailAt + 5); // "value"
    app.frame();
    assertNull(find(app, "in-0"), "the inner list scrolled sideways out");
    assertEquals("value", find(app, "tail").editor().selectedText());
    assertEquals("value", copy(app));

    int innerAt = all.indexOf("inner 30\n");
    app.select(find(app, "area"), innerAt + 8, innerAt + 6); // "30"
    app.frame();
    assertEquals("30", find(app, "in-30").editor().selectedText());
    assertEquals("30", copy(app));
  }

  @Test
  void aNewlyVisibleColumnInANestedListShowsItsPartOfTheSelection() {
    RowHeights outer = new RowHeights(i -> i == 1 ? 120 : 28);
    App<Object> app = new App<>(
        new Object(),
        state -> inScope(col()
            .rows(
                3,
                outer,
                index -> index == 1
                    ? col()
                        .key("outer-1")
                        .children(
                            readOnly("head", "head"),
                            columns("inner-area", "inner", 3, 72),
                            readOnly("after", "after"))
                    : readOnly("outer " + index, "o-" + index))));
    start(app, 220, 200);

    assertNotNull(find(app, "cell-1-1"), "cell 1,1 is built");
    assertNull(find(app, "cell-1-5"), "trailing columns are outside the initial span");

    El scope = find(app, "scope");
    String all = app.scopeText(scope);
    assertTrue(all.contains("R0C7 text\nR1C0 text"), all);
    assertTrue(all.contains("R2C7 text\nafter"), all);

    int cellAt = all.indexOf("R1C1 text");
    app.select(scope, cellAt + 9, cellAt + 5); // "text"
    app.frame();
    El cell = find(app, "cell-1-1");
    assertNotNull(cell);
    assertEquals("text", cell.editor().selectedText());

    assertEquals("text", copy(app));

    // Span across to an unbuilt column, then scroll the inner spans list sideways to attach it.
    int endAt = all.indexOf("R1C5 text");
    app.select(find(app, "scope"), cellAt + 5, endAt + 4); // "text" .. "R1C5"
    app.frame();
    app.wheel(100, 80, 480, 0);
    app.frame();
    El attached = find(app, "cell-1-5");
    assertNotNull(attached, "column 5 scrolled into view and attached");
    assertEquals("R1C5", attached.editor().selectedText());
  }
}
