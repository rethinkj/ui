package com.rethinkj.ui.kit;

import static com.rethinkj.ui.kit.Workbench.dumpLine;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.DataGrid.Status;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Editing in the grid ({@link DataGrid.Options#onCommit}) with the changes kept in a {@link
 * GridChanges}: the editor over a cell and its keys, the editors of the types, NULL, rows added
 * and deleted, pasting and clearing, undo, by scripts and the dump.
 */
class GridEditTest implements NeedsText {

  private static final Theme T = Theme.DARK;

  @TempDir
  Path out;

  private App<Ledger> start(Ledger ledger) throws IOException {
    App<Ledger> app = ledger.app();
    run(app, "frame\nfocus #ledger\nframe\nframe");
    return app;
  }

  private void run(App<?> app, String steps) throws IOException {
    Script.run("size 640 260\n" + steps, app, out);
  }

  private static String line(App<?> app, String key) {
    String line = dumpLine(app, key);
    assertNotNull(line, key + " in\n" + app.tree().dump());
    return line;
  }

  /**
   * edit.txt: the editors of text, a number, several lines and a list, a refused date with its
   * message, and rows changed, new, deleted and failed, with and without the selection.
   */
  @ParameterizedTest
  @ValueSource(strings = {"dark", "light"})
  void looksAsStored(String name) throws IOException {
    Ledger ledger = new Ledger(name.equals("dark") ? Theme.DARK : Theme.LIGHT, 40);
    ledger.changes.set(6, 3, "999.00");
    ledger.changes.error(6, 3, "violates check constraint");
    ledger.changes.set(7, 2, "12");
    App<Ledger> app = ledger.app();
    Path folder = out.resolve(name);
    String text = Files.readString(Path.of("src/test/resources/scripts/edit.txt"));
    List<Path> files = Script.run(text, app, folder).stream()
        .filter(f -> !f.toString().endsWith(".clipboard.txt"))
        .toList();
    Golden.assertSnaps("edit-" + name + "-", files, "choices", "states");
    assertEquals(4, files.size());
  }

  /** A failed cell says what is wrong in its tooltip, also when it was a change that failed. */
  @Test
  void aFailedCellShowsItsMessageInATooltip() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.changes.set(2, 2, "4");
    ledger.changes.error(ledger.changes.changes().getFirst(), 2, "qty must be even");
    App<Ledger> app = start(ledger);
    run(app, "move #cell-2-2\nframe\nadvance 1\nframe\nadvance 1\nframe");
    assertTrue(
        app.tree().dump().contains("role=tooltip label=\"qty must be even\""),
        app.tree().dump());
    assertTrue(line(app, "cell-2-2").contains("invalid"), line(app, "cell-2-2"));
  }

  /** The app's rows by key, each cell saying which row it is. */
  private static GridChanges.Rows keyed(long... keys) {
    return new GridChanges.Rows() {
      @Override
      public int count() {
        return keys.length;
      }

      @Override
      public long key(int row) {
        return keys[row];
      }

      @Override
      public int place(long key) {
        for (int i = 0; i < keys.length; i++) {
          if (keys[i] == key) {
            return i;
          }
        }
        return -1;
      }

      @Override
      public String cell(int row, int column) {
        return "row " + keys[row];
      }
    };
  }

  @Test
  void rowKeyFollowsAnEditWithoutSearchingUnchangedRowsAndTurningItOffDropsTheDraft()
      throws IOException {
    class Rows {
      long[] keys = java.util.stream.LongStream.range(0, 1000).toArray();
      boolean keyed = true;
      final List<Integer> reads = new ArrayList<>();
      final List<String> commits = new ArrayList<>();

      long key(int row) {
        reads.add(row);
        return keys[row];
      }
    }
    Rows rows = new Rows();
    rows.keys[999] = Long.MIN_VALUE;
    DataGrid.Selection selection = new DataGrid.Selection(DataGrid.Mode.CELLS);
    selection.select(999, 0);
    App<Rows> app = new App<>(
        rows,
        state -> DataGrid.dataGrid(
                List.of(
                    new DataGrid.Column("name", 160, DataGrid.DataType.TEXT, r -> "").editable()),
                state.keys.length,
                DataGrid.options()
                    .select(selection)
                    .rowKey(state.keyed ? state::key : null)
                    .appendRow()
                    .onInsertRow(after -> {
                      throw new AssertionError("editing an existing row");
                    })
                    .onCommit((row, column, value) -> {
                      state.commits.add(row + " " + value);
                      return null;
                    }))
            .key("grid")
            .wFull()
            .hFull());
    run(app, "frame\nfocus #grid\nframe\nkey F2\nframe");
    rows.reads.clear();
    run(app, "type \"draft\"\nframe");
    assertFalse(rows.reads.contains(500), "typing at the end scanned the middle of the grid");
    rows.keys[999] = rows.keys[997];
    rows.keys[997] = Long.MIN_VALUE;
    app.invalidate();
    run(app, "frame");
    assertEquals(997, selection.row());
    assertEquals(997, selection.editingRow());
    // A handler shortens the list and saves before the next build knows the new count.
    rows.keys = java.util.Arrays.copyOfRange(rows.keys, 3, rows.keys.length);
    assertTrue(selection.commitEdit());
    assertEquals(List.of("994 draft"), rows.commits);

    app.invalidate();
    run(app, "frame\nfocus #grid\ntype \"discard\"\nframe");
    assertEquals("discard", selection.draft());
    rows.keyed = false;
    app.invalidate();
    run(app, "frame");
    assertFalse(selection.isEditing());
    assertNull(selection.draft());
    assertEquals(List.of("994 draft"), rows.commits);
  }

  @Test
  void anOpenEditorFollowsItsRowWhenTheRowsMoveAndClosesWhenItsRowGoes() throws IOException {
    Ledger ledger = new Ledger(T, 2);
    ledger.changes.rows(keyed(10, 20));
    App<Ledger> app = start(ledger);
    run(app, "type \"edited 10\"\nframe");
    app.post(() -> ledger.changes.rows(keyed(20, 10))); // sorted while the editor is open
    run(app, "await\nframe");
    assertEquals(1, ledger.selection.editingRow(), "with its row");
    run(app, "key Enter control\nframe");
    assertEquals(
        List.of(10L), ledger.changes.changes().stream().map(c -> c.key()).toList());

    run(app, "key ArrowUp\ntype \"edited 20\"\nframe"); // on 20, the first row
    app.post(() -> {
      ledger.changes.rows(keyed(10, 30, 20)); // before the view knows of it
      assertTrue(ledger.selection.commitEdit());
    });
    run(app, "await\nframe");
    assertEquals(
        "edited 20", ledger.changes.cell(ledger.changes.rowOf(20), 1), ledger.log.toString());
    assertEquals("edited 10", ledger.changes.cell(0, 1), "10 keeps its own");

    assertEquals(2, ledger.selection.row(), "the cursor followed 20");
    run(app, "key ArrowUp\ntype \"lost\"\nframe"); // on 30
    app.post(() -> ledger.changes.rows(keyed(10, 20))); // filtered away
    run(app, "await\nframe");
    assertFalse(ledger.selection.isEditing(), "its row is gone, and the editor with it");
    assertEquals(2, ledger.changes.count(), "nothing written to another row");
  }

  /** The keys of the rows that a change updates or deletes, in order. */
  private static List<Long> changed(Ledger ledger) {
    return ledger.changes.changes().stream()
        .filter(c -> c.kind() != GridChanges.Kind.INSERT)
        .map(GridChanges.Change::key)
        .sorted()
        .toList();
  }

  private App<Ledger> keyedLedger(DataGrid.Mode mode, long... keys) throws IOException {
    Ledger ledger = new Ledger(T, keys.length, mode);
    ledger.changes.rows(keyed(keys));
    return start(ledger);
  }

  @Test
  void theSelectionFollowsItsRowsWhenTheAppSortsThemAndDeleteClearsThose() throws IOException {
    App<Ledger> app = keyedLedger(DataGrid.Mode.CELLS, 10, 20, 30, 40, 50);
    Ledger ledger = app.state();
    run(app, "press #cell-1-1\npress #cell-2-1 shift\nframe");
    app.post(() -> ledger.changes.rows(keyed(50, 40, 30, 20, 10))); // sorted descending
    run(app, "await\nframe");
    assertEquals(2, ledger.selection.row(), "the cursor on 30");
    assertEquals(3, ledger.selection.anchorRow(), "the anchor on 20");
    assertEquals(List.of(new DataGrid.Range(2, 1, 3, 1)), ledger.selection.ranges());
    assertTrue(line(app, "cell-3-1").contains(" selected"), line(app, "cell-3-1"));
    run(app, "key Delete\nframe");
    assertEquals(List.of(20L, 30L), changed(ledger));
  }

  @Test
  void aFilterThatTakesTheCursorsRowPutsItOnTheNearestRowLeft() throws IOException {
    App<Ledger> app = keyedLedger(DataGrid.Mode.CELLS, 10, 20, 30, 40, 50);
    Ledger ledger = app.state();
    run(app, "press #cell-1-1\npress #cell-2-1 shift\nframe"); // 20 and 30, the cursor on 30
    app.post(() -> ledger.changes.rows(keyed(10, 20, 40, 50)));
    run(app, "await\nframe");
    assertEquals(1, ledger.selection.row(), "on 20, which is left of the selection");
    assertEquals(List.of(new DataGrid.Range(1, 1, 1, 1)), ledger.selection.ranges());
    run(app, "key Delete\nframe");
    assertEquals(List.of(20L), changed(ledger));
  }

  /** Without keys the selection stays on its places, as the app does not move rows under it. */
  @Test
  void aGridWithoutKeysKeepsItsSelectionWhereItWas() throws IOException {
    int[] order = {0, 1, 2, 3, 4};
    DataGrid.Selection sel = new DataGrid.Selection(DataGrid.Mode.CELLS);
    App<int[]> app = new App<>(
        order,
        o -> com.rethinkj.ui.El.col()
            .wFull()
            .hFull()
            .child(DataGrid.dataGrid(
                    List.of(new DataGrid.Column(
                            "n", 80, DataGrid.DataType.TEXT, r -> String.valueOf(o[r]))
                        .editable()),
                    o.length,
                    DataGrid.options().select(sel).onCommit((r, c, v) -> null))
                .grow(1)));
    app.textRendering(TextRendering.LINUX);
    app.post(() -> {
      sel.select(1, 0);
      sel.extend(2, 0);
    });
    run(app, "frame\nawait\nframe");
    app.post(() -> {
      for (int i = 0; i < order.length; i++) {
        order[i] = 4 - i;
      }
    });
    run(app, "await\nframe");
    assertEquals(List.of(new DataGrid.Range(1, 0, 2, 0)), sel.ranges());
    assertEquals(2, sel.row());
  }

  @Test
  void handingTheEditorOnBeforeANewResultLeavesNothingForTheNewRows() throws IOException {
    Ledger ledger = new Ledger(T, 2);
    App<Ledger> app = start(ledger);
    run(app, "type \"draft of the old result\"\nframe");
    app.post(() -> {
      assertTrue(ledger.selection.commitEdit());
      ledger.changes.clear();
      ledger.changes.rows(keyed(30, 40));
      ledger.selection.reset();
    });
    run(app, "await\nframe");
    assertTrue(ledger.selection.commitEdit());
    assertTrue(ledger.changes.isEmpty());
  }

  @Test
  void enterOpensTheEditorOverTheCellTypingThenEnterHandsItOnAndGoesDown() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "key Enter\nframe");
    El editor = CellEditorTest.find(app, "editor");
    El cell = CellEditorTest.find(app, "cell-0-1");
    assertNotNull(editor, app.tree().dump());
    assertEquals(cell.x(), editor.x(), "over the cell");
    assertEquals(cell.width(), editor.width());
    assertTrue(line(app, "field").contains("\"Ada Lovelace\""), line(app, "field"));
    assertTrue(line(app, "field").endsWith("focused caret 12"), line(app, "field"));
    // The text starts where the cell's does: the frame's edge and padding make up the cell's.
    El field = CellEditorTest.find(app, "field");
    assertEquals(cell.x() + cell.children().getFirst().x(), editor.x() + field.x(), 0.01f);

    run(app, "type \" Jr.\"\nframe\nkey Enter\nframe");
    assertEquals(List.of("commit 0,1 Ada Lovelace Jr."), ledger.log);
    assertEquals("Ada Lovelace Jr.", ledger.changes.cell(0, 1));
    assertNull(CellEditorTest.find(app, "editor"));
    assertEquals(1, ledger.selection.row(), "a row down");
    assertEquals("ledger", app.focused().key(), "the grid has the focus back");
    assertTrue(line(app, "cell-0-1").contains("value=\"changed\""), line(app, "cell-0-1"));
    assertTrue(line(app, "row-0").contains("value=\"changed\""), line(app, "row-0"));
    assertNotNull(CellEditorTest.find(CellEditorTest.find(app, "row-0"), "mark"));
  }

  @Test
  void escapeClosesWithoutHandingOnAndTypingReplacesTheValue() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "key F2\ntype \"x\"\nkey Escape\nframe");
    assertNull(CellEditorTest.find(app, "editor"));
    assertTrue(ledger.log.isEmpty());

    run(app, "type \"Zoe\"\nframe"); // typing on the grid opens it with the text in place
    assertTrue(line(app, "field").contains("\"Zoe\""), line(app, "field"));
    assertEquals("field", app.focused().key());
    run(app, "key Tab\nframe");
    assertEquals(List.of("commit 0,1 Zoe"), ledger.log);
    assertEquals(2, ledger.selection.column(), "Tab goes a column on");
    run(app, "key F2\nkey Tab shift\nframe");
    assertEquals(1, ledger.selection.column(), "Shift+Tab goes back, also without a change");
    assertEquals(1, ledger.log.size(), "an unchanged value is not handed on");
  }

  @Test
  void tabAtTheEndOfARowGoesToTheNextAndShiftTabBack() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "key End\nframe\nkey F2\nkey Tab\nframe");
    assertEquals(1, ledger.selection.row());
    assertEquals(0, ledger.selection.column());
    run(app, "key Tab shift\nframe"); // on the grid: Tab is not the grid's
    run(app, "focus #ledger\nkey Home\nkey F2\nframe");
    assertNull(CellEditorTest.find(app, "editor"), "the id is not editable");
    run(app, "key ArrowRight\nkey F2\nkey Tab shift\nframe");
    assertEquals(0, ledger.selection.column());
  }

  @Test
  void aPressElsewhereHandsTheValueOnAndThePressGoesOn() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "key Enter\ntype \"!\"\nframe\npress #cell-3-2\nframe");
    assertEquals(List.of("commit 0,1 Ada Lovelace!"), ledger.log);
    assertEquals(3, ledger.selection.row(), "and the press selected the other cell");
    assertEquals(2, ledger.selection.column());
    assertNull(CellEditorTest.find(app, "editor"));
    // A press in the editor is the editor's.
    run(app, "key F2\nframe\npress #field\nframe");
    assertNotNull(CellEditorTest.find(app, "editor"));
    // A double press opens it.
    run(app, "key Escape\nframe\npress #cell-5-1\npress #cell-5-1 clicks 2\nframe");
    assertTrue(
        line(app, "field").contains("\"Radia Lovelace\"")
            || line(app, "field").contains(ledger.changes.cell(5, 1)),
        line(app, "field"));
  }

  @Test
  void numbersTakeOnlyWhatCanBeANumberAndAWrongDateKeepsTheEditorOpenWithAMessage()
      throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "key ArrowRight\ntype \"12\"\ntype \"a\"\nframe"); // qty, an integer
    assertTrue(line(app, "field").contains("\"12\""), line(app, "field"));
    run(app, "key Enter\nframe");
    assertEquals("commit 0,2 12", ledger.log.getLast());

    run(app, "key ArrowUp\nkey ArrowRight\ntype \"-3.5e2\"\nframe"); // amount, a decimal
    assertTrue(line(app, "field").contains("\"-3.5e2\""), line(app, "field"));
    run(app, "key Escape\nkey End\nkey ArrowLeft\ntype \"2026-02-30\"\nkey Enter\nframe");
    assertTrue(line(app, "editor").contains(" invalid"), line(app, "editor"));
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=alert label=\"Expected a date such as 2026-11-13\""), dump);
    assertEquals("commit 0,2 12", ledger.log.getLast(), "not handed on");
    run(app, "key Backspace\nkey Backspace\ntype \"28\"\nframe");
    assertFalse(app.tree().dump().contains("role=alert"), "an edit takes the message away");
    run(app, "key Enter\nframe");
    assertEquals("commit 0,6 2026-02-28", ledger.log.getLast());
  }

  @Test
  void theAppMayRefuseAValueAndTheEditorStaysOpenWithItsMessage() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.refuse = "Customer names are unique";
    App<Ledger> app = start(ledger);
    run(app, "type \"Grace Hopper\"\nkey Enter\nframe");
    assertTrue(line(app, "editor").contains(" invalid"), line(app, "editor"));
    assertTrue(app.tree().dump().contains("role=alert label=\"Customer names are unique\""));
    assertEquals("field", app.focused().key(), "the editor keeps the focus");
    run(app, "press #cell-4-4\nframe"); // a press elsewhere tries again and selects nothing
    assertEquals(0, ledger.selection.row());
    assertNotNull(CellEditorTest.find(app, "editor"));
    assertEquals("field", app.focused().key(), "the editor keeps the focus after the press");
    run(app, "key Backspace\nframe");
    assertEquals("Grace Hoppe", ledger.selection.draft(), "and the keys");
    run(app, "type \"r\"\nframe");
    ledger.refuse = null;
    run(app, "key Enter\nframe");
    assertEquals("Grace Hopper", ledger.changes.cell(0, 1));
    assertNull(CellEditorTest.find(app, "editor"));
  }

  /** At every scale a right-aligned editor is as wide as its text, which stays where it was. */
  @ParameterizedTest
  @ValueSource(floats = {1, 1.25f, 1.5f, 2})
  void aRightAlignedEditorHoldsItsWholeTextAtEveryScale(float scale) throws IOException {
    for (TextRendering rendering : List.of(TextRendering.LINUX, TextRendering.WINDOWS)) {
      rightAlignedEditor(scale, rendering);
    }
  }

  private void rightAlignedEditor(float scale, TextRendering rendering) throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = ledger.app();
    app.textRendering(rendering); // the Windows one hints natively: its advances follow the scale
    Script.run(
        "size 640 260 scale " + scale + "\nframe\nfocus #ledger\nframe\n"
            + "key ArrowDown\nkey ArrowRight\nkey ArrowRight\nframe\nkey Enter\nframe",
        app,
        out);
    El field = CellEditorTest.find(app, "field");
    El text = CellEditorTest.find(app, "cell-1-3").children().getFirst();
    assertNotNull(field, app.tree().dump());
    float right = rect(line(app, "field"))[2];
    String dump = app.tree().dump();
    String cell = dump.substring(dump.indexOf("#cell-1-3 "));
    float textRight = rect(cell.substring(cell.indexOf('\n') + 1))[2]; // the cell's text
    // With room for the caret after the text, as the field scrolls its text otherwise.
    assertTrue(
        field.width() >= text.width() + T.space().xs() - 0.5f,
        "the field "
            + field.width() + " wide, its text "
            + text.width() + " at " + scale + " with " + rendering);
    assertTrue(
        right >= textRight, "it ends where the cell's text ends: " + right + ", " + textRight);
  }

  /** The left and right edge of the first rectangle of a dump's line, in window coordinates. */
  private static float[] rect(String line) {
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            " (-?[0-9.]+),(-?[0-9.]+) ([0-9.]+)x([0-9.]+)")
        .matcher(line);
    assertTrue(m.find(), line);
    float x = Float.parseFloat(m.group(1));
    return new float[] {x, Float.parseFloat(m.group(2)), x + Float.parseFloat(m.group(3))};
  }

  /** What an app's Save does first: it takes the open editor's value, or stops at a refusal. */
  @Test
  void theAppTakesTheOpenEditorsValueFromOutsideOrIsToldOfARefusal() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    assertTrue(ledger.selection.commitEdit(), "no editor: nothing to take");
    run(app, "type \"Grace\"\nframe");
    assertTrue(ledger.selection.commitEdit());
    assertEquals(List.of("commit 0,1 Grace"), ledger.log);
    assertEquals("Grace", ledger.changes.cell(0, 1));
    assertFalse(ledger.selection.isEditing());
    run(app, "frame");
    assertNull(CellEditorTest.find(app, "editor"));
    assertEquals(0, ledger.selection.row(), "the cursor stays where it was");

    ledger.refuse = "Customer names are unique";
    run(app, "type \"Ada\"\nframe");
    assertFalse(ledger.selection.commitEdit(), "refused");
    assertTrue(ledger.selection.isEditing());
    assertEquals("Ada", ledger.selection.draft(), "what was typed stays");
    run(app, "frame");
    assertTrue(line(app, "editor").contains(" invalid"), line(app, "editor"));
    assertTrue(app.tree().dump().contains("role=alert label=\"Customer names are unique\""));
    assertEquals("field", app.focused().key(), "the editor keeps the focus");

    // A date the type refuses never reaches the app.
    ledger.refuse = null;
    run(app, "key Escape\nkey End\nkey ArrowLeft\ntype \"2026-02-30\"\nframe");
    int handed = ledger.log.size();
    assertFalse(ledger.selection.commitEdit());
    assertEquals(handed, ledger.log.size());
  }

  @Test
  void spaceSwitchesABooleanThroughNullWhereTheColumnAllowsIt() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "press #cell-1-4\nframe"); // "false"
    run(app, "key Space\nframe\nkey Space\nframe\nkey Space\nframe\nkey Enter\nframe");
    assertEquals(
        List.of("commit 1,4 true", "commit 1,4 null", "commit 1,4 false", "commit 1,4 true"),
        ledger.log,
        "Enter switches it too");
    assertNull(CellEditorTest.find(app, "editor"), "no editor");
    run(app, "type \"x\"\nframe");
    assertNull(CellEditorTest.find(app, "editor"), "letters do nothing");
  }

  @Test
  void anOpenEditorAndARefusedBooleanFollowLayoutChangesAndKeyedRows() throws IOException {
    Ledger ledger = new Ledger(T, 3);
    ledger.changes.rows(keyed(10, 20, 30));
    DataGrid.Layout layout = new DataGrid.Layout(
        ledger.columns().stream().map(DataGrid.Column::title).toList());
    ledger.layout = layout;
    ledger.more = o -> o.columns(ledger.layout);
    App<Ledger> app = start(ledger);

    // Open editor on customer (column 1): follows hide/move and removing the layout.
    run(app, "type \"Draft\"\nframe");
    app.post(() -> {
      layout.hide(0);
      layout.moveBefore(4, 2); // shown: customer(1), paid(4), qty(2), ...
    });
    run(app, "await\nframe");
    assertEquals(0, ledger.selection.editingColumn(), "customer moved to 0");
    app.post(() -> ledger.layout = null); // columns(null): all columns in their order
    run(app, "await\nframe");
    assertEquals(1, ledger.selection.editingColumn(), "back to 1 without the layout");
    run(app, "key Enter control\nframe");
    assertEquals("Draft", ledger.changes.cell(0, 1));

    // Refused boolean on paid (row 0 = key 10, column 4): follows layout, removal and keyed rows.
    ledger.refuse = "Locked";
    run(app, "press #cell-0-4\nkey Space\nframe");
    refusedOn(app, "cell-0-4");
    app.post(() -> ledger.layout = layout); // paid is shown at 1
    run(app, "await\nframe");
    refusedOn(app, "cell-0-1");
    app.post(() -> ledger.layout = null); // back to 4 without the layout
    run(app, "await\nframe");
    refusedOn(app, "cell-0-4");
    app.post(() -> ledger.changes.rows(keyed(30, 20, 10))); // row 10 moved to 2
    run(app, "await\nframe");
    refusedOn(app, "cell-2-4");

    app.post(() -> ledger.changes.rows(keyed(30, 20))); // row 10 is gone
    run(app, "await\nframe");
    refusedOn(app, null);
    run(app, "press #cell-0-4\nkey Space\nframe");
    refusedOn(app, "cell-0-4");
    app.post(() -> {
      layout.hide(4);
      ledger.layout = layout;
    });
    run(app, "await\nframe");
    refusedOn(app, null);
  }

  /** That {@code cell} alone shows as invalid, with the refused message; null for no message. */
  private static void refusedOn(App<Ledger> app, String cell) {
    String dump = app.tree().dump();
    List<String> invalid = dump.lines()
        .map(String::strip)
        .filter(l -> l.startsWith("el #cell-") && l.contains(" invalid"))
        .map(l -> l.split(" ")[1])
        .toList();
    boolean alert = dump.contains("role=alert label=\"Locked\"");
    assertEquals(cell == null ? "[] false" : "[#" + cell + "] true", invalid + " " + alert, dump);
  }

  @Test
  void anEnumerationChoosesFromAListThatTypingGoesThrough() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "press #cell-0-5\nframe\nkey Enter\nframe\nadvance 1\nframe");
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=menu"), dump);
    assertEquals("menu", app.focused().key());
    assertTrue(line(app, "item-0").contains("checked"), "the current choice: " + dump);
    run(app, "key ArrowDown\nkey Enter\nframe");
    assertEquals("commit 0,5 pending", ledger.log.getLast());
    assertEquals(1, ledger.selection.row(), "Enter goes down");
    assertEquals("ledger", app.focused().key());

    run(app, "type \"r\"\nframe\nadvance 1\nframe"); // typing opens it at what it starts with
    assertTrue(line(app, "item-3").contains(" current"), app.tree().dump());
    run(app, "key Escape\nframe\nadvance 1\nframe");
    assertFalse(app.tree().dump().contains("role=menu"));
    assertEquals("commit 0,5 pending", ledger.log.getLast(), "Escape changed nothing");
  }

  @Test
  void aRefusedChoiceLeavesTheListOpenOnItWithTheMessage() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.refuse = "Not now";
    App<Ledger> app = start(ledger);
    run(app, "press #cell-0-5\nframe\nkey Enter\nframe\nadvance 1\nframe");
    run(app, "press #item-1\nframe\nadvance 1\nframe"); // a press closes the list first
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=menu"), "the list stays open: " + dump);
    assertTrue(line(app, "item-1").contains(" current"), "on the refused choice: " + dump);
    assertTrue(dump.contains("role=alert label=\"Not now\""), dump);
    assertEquals(0, ledger.selection.row(), "the cursor stays");
  }

  @Test
  void anEmptyChoiceIsTheEmptyTextNotNull() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.choices = List.of("", "paid", "pending"); // a column that is not nullable
    App<Ledger> app = start(ledger);
    run(app, "press #cell-0-5\nframe\nkey Enter\nframe\nadvance 1\nframe");
    run(app, "press #item-0\nframe");
    assertEquals(List.of("commit 0,5 "), ledger.log, "the empty text, not null");

    Ledger longer = new Ledger(T, 40); // and in the field that filters a long one
    longer.choices = List.of("", "a", "b", "c", "d", "e", "f", "g", "h", "i");
    app = start(longer);
    run(app, "press #cell-0-5\nframe\nkey Enter\nframe\nadvance 1\nframe");
    run(app, "press #option-0\nframe");
    assertEquals(List.of("commit 0,5 "), longer.log, app.tree().dump());
  }

  @Test
  void deleteClearsToAnEmptyChoiceAndLeavesAColumnWithoutOne() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.choices = List.of("", "paid", "pending"); // a column that is not nullable
    App<Ledger> app = start(ledger);
    run(app, "press #cell-0-5\nframe\nkey Delete\nframe");
    assertEquals("", ledger.changes.cell(0, 5));

    Ledger without = new Ledger(T, 40);
    without.choices = List.of("paid", "pending");
    app = start(without);
    run(app, "press #cell-0-5\nframe\nkey Delete\nframe");
    assertTrue(without.changes.isEmpty(), without.changes.changes().toString());
  }

  /** More choices than a menu shows at once: the editor is a field that filters them. */
  @Test
  void aLongEnumerationFiltersItsChoicesAsTyped() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.choices = List.of(
        "paid",
        "pending",
        "shipped",
        "refunded",
        "returned",
        "cancelled",
        "on hold",
        "backordered",
        "disputed",
        "lost",
        "delivered",
        "archived");
    App<Ledger> app = start(ledger);
    run(app, "press #cell-0-5\nframe\nkey Enter\nframe\nadvance 1\nframe");
    assertEquals("field", app.focused().key(), "the field takes the keys");
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=listbox label=\"Choices of status\""), dump);
    assertTrue(line(app, "option-0").contains("selected"), "the current choice: " + dump);
    run(app, "type \"dlv\"\nframe");
    assertTrue(line(app, "option-0").contains("label=\"delivered\""), app.tree().dump());
    run(app, "key Enter\nframe");
    assertEquals("commit 0,5 delivered", ledger.log.getLast());
    assertEquals(1, ledger.selection.row(), "Enter goes down");

    run(app, "type \"ho\"\nframe\nadvance 1\nframe"); // typing opens it with the text
    assertTrue(line(app, "option-0").contains("label=\"on hold\""), app.tree().dump());
    run(app, "key Escape\nframe\nadvance 1\nframe");
    assertFalse(app.tree().dump().contains("role=listbox"));
    assertEquals("commit 0,5 delivered", ledger.log.getLast(), "Escape changed nothing");
    run(app, "key Enter\nframe\nadvance 1\nframe\nkey ArrowDown\nkey Tab\nframe");
    assertTrue(ledger.log.getLast().startsWith("commit 1,5 "), ledger.log.toString());
    assertEquals(6, ledger.selection.column(), "Tab goes right");
  }

  /** A long enumeration's entries outlive a build, and a kept one chooses through the newest. */
  @Test
  void aLongEnumerationKeepsItsFilterEntriesBetweenBuilds() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    // Mutable so DataGrid.Editing's List.copyOf creates a new list on every build.
    ledger.choices = new ArrayList<>(List.of(
        "paid",
        "pending",
        "shipped",
        "refunded",
        "returned",
        "cancelled",
        "on hold",
        "backordered",
        "disputed",
        "lost",
        "delivered",
        "archived"));
    int[] builds = {0};
    List<String> committed = new ArrayList<>();
    ledger.more = o -> {
      int build = ++builds[0];
      return o.onCommit((r, c, v) -> {
        committed.add(build + ":" + v);
        ledger.changes.set(r, c, v);
        return null;
      });
    };
    App<Ledger> app = start(ledger);
    run(app, "press #cell-0-5\nframe\nkey Enter\nframe\nadvance 1\nframe");
    List<FilterList.Entry> first = ledger.selection.edit.searchEntries;
    String[] lowered = ledger.selection.edit.search.lowered;
    int openedBuild = builds[0];
    assertNotNull(first);
    assertSame(first, ledger.selection.edit.search.source);

    run(app, "type \"dl\"\nframe\ntype \"v\"\nframe");
    assertTrue(builds[0] > openedBuild, "rebuilt while typing");
    assertSame(first, ledger.selection.edit.searchEntries);
    assertSame(first, ledger.selection.edit.search.source);
    assertSame(lowered, ledger.selection.edit.search.lowered);

    int latestBuild = builds[0];
    run(app, "press #option-0\nframe");
    assertEquals(List.of(latestBuild + ":delivered"), committed);

    run(app, "press #cell-1-5\nframe\nkey Enter\nframe\nadvance 1\nframe");
    assertNotSame(first, ledger.selection.edit.searchEntries, "a different cell value rebuilds");
  }

  @Test
  void controlZeroSetsNullInTheEditorAndAnEmptyEditorOfANumberIsNull() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "key End\nframe\nkey F2\nframe"); // note: NULL
    assertTrue(line(app, "field").contains("value=\"NULL\""), line(app, "field"));
    run(app, "type \"a\"\nkey Backspace\nframe");
    assertFalse(line(app, "field").contains("value=\"NULL\""), "empty text, not NULL");
    run(app, "key Enter\nframe");
    assertEquals("commit 0,7 ", ledger.log.getLast());
    run(app, "key ArrowUp\nkey F2\nkey 0 control\nframe");
    assertTrue(line(app, "field").contains("value=\"NULL\""), line(app, "field"));
    run(app, "key Enter\nframe");
    assertEquals("commit 0,7 null", ledger.log.getLast());

    run(app, """
        key Home
        key ArrowRight
        key ArrowRight
        key ArrowRight
        frame
        key F2
        frame
        key Backspace
        key Backspace
        key Backspace
        key Backspace
        key Backspace
        key Backspace
        key Enter
        frame""");
    assertEquals("commit 1,3 null", ledger.log.getLast(), "amount allows NULL");
    run(app, "key ArrowUp\nkey ArrowLeft\nframe\nkey F2\nframe\nkey Backspace\nkey Enter\nframe");
    assertTrue(app.tree().dump().contains("role=alert label=\"A value is required\""));
  }

  @Test
  void aNewRowsCellWithoutAValueShowsItsTextAndItsEditorCountsNullAsAChange() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.more = o -> o.noValueText("DEFAULT");
    App<Ledger> app = start(ledger);
    run(app, "press #cell-1-3\nframe\nkey Insert\nframe"); // a new row at 2
    assertEquals("DEFAULT", shown(app, "cell-2-3"));
    run(app, "key F2\nframe");
    assertTrue(line(app, "field").contains("value=\"DEFAULT\""), line(app, "field"));
    run(app, "key Enter\nframe");
    assertFalse(ledger.changes.hasValue(2, 3), "nothing typed: still no value");
    run(app, "key ArrowUp\nkey F2\nkey 0 control\nframe");
    assertTrue(line(app, "field").contains("value=\"NULL\""), line(app, "field"));
    run(app, "key Enter\nframe");
    assertEquals("commit 2,3 null", ledger.log.getLast());
    assertTrue(ledger.changes.hasValue(2, 3));
    assertEquals("NULL", shown(app, "cell-2-3"));
  }

  @Test
  void nullShownChangesHowANullCellAndItsEditorShowWithoutChangingCopy() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.more = o -> o.nullShown("(database null)").nullText("");
    App<Ledger> app = start(ledger);
    assertEquals("(database null)", shown(app, "cell-4-3"));
    app.clipboard().write("before");
    run(app, "press #cell-4-3\nframe\nkey C control\nframe");
    assertEquals("\"\"", app.clipboard().read());
    run(app, "key F2\nframe");
    assertTrue(line(app, "field").contains("value=\"(database null)\""), line(app, "field"));
    assertTrue(
        width(line(app, "field")) > width(line(app, "cell-4-3")),
        "the editor grows for the placeholder: " + line(app, "field"));
  }

  /** The width in a tree dump line, as in {@code 268,130 111x21}. */
  private static int width(String line) {
    var size = java.util.regex.Pattern.compile(" \\d+,\\d+ (\\d+)x\\d+").matcher(line);
    assertTrue(size.find(), line);
    return Integer.parseInt(size.group(1));
  }

  /** The text a cell shows. */
  private static String shown(App<?> app, String key) {
    return CellEditorTest.find(app, key).children().stream()
        .filter(e -> e.text() != null)
        .map(e -> e.text().string())
        .findFirst()
        .orElse(null);
  }

  @Test
  void deleteClearsTheSelectionAndControlZeroSetsItNullInOneChange() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, """
        press #cell-0-1
        down #cell-0-1
        move #cell-2-3
        up #cell-2-3
        frame
        key Delete
        frame""");
    // Customer is text without NULL: empty; qty is a number without NULL: left; amount NULL.
    assertEquals("", ledger.changes.cell(1, 1));
    assertEquals(Ledger.cell(1, 2), ledger.changes.cell(1, 2));
    assertNull(ledger.changes.cell(1, 3));
    run(app, "key Z control\nframe");
    assertEquals(Ledger.cell(1, 1), ledger.changes.cell(1, 1), "one step");
    assertEquals(Ledger.cell(0, 3), ledger.changes.cell(0, 3));
    run(app, "key 0 control\nframe");
    assertEquals(Ledger.cell(1, 1), ledger.changes.cell(1, 1), "not NULL in customer");
    assertNull(ledger.changes.cell(2, 3));
    run(app, "key Y control\nframe\nkey Z control\nkey Z control\nframe");
    assertTrue(ledger.changes.isEmpty(), ledger.changes.changes().toString());
  }

  @Test
  void externalCommandHandlersUseTheLatestGridAndLeaveAnOpenEditorAlone() throws IOException {
    Ledger ledger = new Ledger(T, 3);
    DataGrid.Commands commands = new DataGrid.Commands();
    DataGrid.Layout layout = new DataGrid.Layout(
        ledger.columns().stream().map(DataGrid.Column::title).toList());
    int[] selections = {0};
    ledger.more = o -> o.commands(commands).columns(layout).onSelect(() -> selections[0]++);
    Menu.Item copy = Menu.item("Copy", () -> commands.run(DataGrid.Command.COPY));
    Menu.Item headers =
        Menu.item("Copy with headers", () -> commands.run(DataGrid.Command.COPY_WITH_HEADERS));
    Menu.Item paste = Menu.item("Paste", () -> commands.run(DataGrid.Command.PASTE));
    Menu.Item all = Menu.item("Select all", () -> commands.run(DataGrid.Command.SELECT_ALL));
    assertFalse(commands.canRun(DataGrid.Command.COPY), "nothing built yet");
    commands.run(DataGrid.Command.COPY);
    App<Ledger> app = start(ledger);

    app.post(copy.onChoose());
    app.frame();
    assertEquals(Ledger.cell(0, 1), app.clipboard().read());
    assertEquals("ledger", app.focused().key());

    // Keep the same menu handlers while a new build hides and reorders columns.
    layout.hide(0);
    layout.moveBefore(2, 1);
    app.invalidate();
    app.frame();
    ledger.selection.select(0, 0); // qty, now the first shown column
    app.post(headers.onChoose());
    app.frame();
    assertEquals("qty\n1", app.clipboard().read());
    app.clipboard().write("8\tAnn\ninvalid\tBo");
    app.post(paste.onChoose());
    app.frame();
    assertEquals("8", ledger.changes.cell(0, 2));
    assertEquals(Ledger.cell(1, 2), ledger.changes.cell(1, 2), "invalid number left out");
    assertEquals("Ann", ledger.changes.cell(0, 1));
    assertEquals("Bo", ledger.changes.cell(1, 1));
    assertEquals(Ledger.cell(0, 0), ledger.changes.cell(0, 0), "hidden, read-only id");
    assertEquals(List.of(new DataGrid.Range(0, 0, 1, 1)), ledger.selection.ranges());
    assertEquals(1, selections[0], "the grid notified the pasted selection");

    ledger.changes.insert(2);
    app.invalidate();
    app.frame();
    app.post(all.onChoose());
    app.frame();
    assertEquals(4, ledger.selection.rowCount(), "the latest build's rows");
    assertEquals(2, selections[0]);
    assertEquals("ledger", app.focused().key());

    run(app, "press #cell-0-1\nkey F2\nframe\nkey A control\ntype \"Draft\"\nframe");
    List<DataGrid.Range> selected = ledger.selection.ranges();
    int notified = selections[0];
    int changed = ledger.changes.count();
    app.clipboard().write("keep");
    assertFalse(commands.canRun(DataGrid.Command.COPY));
    assertFalse(commands.canRun(DataGrid.Command.PASTE));
    assertFalse(commands.canRun(DataGrid.Command.SELECT_ALL));
    app.post(() -> {
      copy.onChoose().run();
      paste.onChoose().run();
      all.onChoose().run();
    });
    app.frame();
    assertEquals("keep", app.clipboard().read());
    assertTrue(ledger.selection.isEditing());
    assertEquals("Draft", ledger.selection.draft());
    assertEquals("field", app.focused().key());
    assertEquals(selected, ledger.selection.ranges());
    assertEquals(notified, selections[0]);
    assertEquals(changed, ledger.changes.count());

    run(app, "key Escape\nframe");
    ledger.more = o -> o.commands(commands).columns(layout).onPaste(null);
    app.invalidate();
    app.frame();
    assertTrue(commands.canRun(DataGrid.Command.COPY));
    assertFalse(commands.canRun(DataGrid.Command.PASTE), "no paste handler in the latest build");
    app.post(paste.onChoose());
    app.frame();
    assertEquals(changed, ledger.changes.count());

    ledger.more = o -> o.commands(commands).select(null);
    app.invalidate();
    app.frame();
    assertFalse(commands.canRun(DataGrid.Command.COPY), "the latest build is not selectable");
    app.post(copy.onChoose());
    app.frame();
    assertEquals("keep", app.clipboard().read());
  }

  @Test
  void pastingAndClearingAtTheRowCursorRespectTheCellLimit() throws IOException {
    Ledger ledger = new Ledger(T, 4, DataGrid.Mode.ROWS);
    List<DataGrid.CellValue> edits = new ArrayList<>();
    ledger.more = options -> options.copyLimit(0).onPaste(edits::addAll);
    App<Ledger> app = start(ledger);
    run(app, "press #cell-2-1\nframe\nclipboard \"Ann\"\nkey V control\nkey Delete\nframe");
    assertTrue(edits.isEmpty(), edits.toString());

    ledger.more = options -> options.copyLimit(1).onPaste(edits::addAll);
    app.invalidate();
    run(app, "frame\nkey V control\nkey Delete\nframe");
    assertEquals(
        List.of(new DataGrid.CellValue(2, 1, "Ann"), new DataGrid.CellValue(2, 1, "")), edits);
  }

  @Test
  void pastedTextGoesFromTheCursorOnAndASingleValueIntoEverySelectedCell() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, """
        clipboard "Ann\\t7\\n\\"B\\tC\\"\\tx\\n"
        press #cell-2-1
        frame
        key V control
        frame""");
    assertEquals("Ann", ledger.changes.cell(2, 1));
    assertEquals("7", ledger.changes.cell(2, 2));
    assertEquals("B\tC", ledger.changes.cell(3, 1));
    assertEquals(Ledger.cell(3, 2), ledger.changes.cell(3, 2), "x is no number");
    assertTrue(line(app, "cell-3-2").contains(" selected"), "the pasted part is selected");
    run(app, "clipboard \"9\"\nkey V control\nframe");
    assertEquals("9", ledger.changes.cell(2, 2));
    assertEquals("9", ledger.changes.cell(3, 2));
    assertEquals("9", ledger.changes.cell(2, 1), "text takes it too");
    run(app, "key Z control\nkey Z control\nframe");
    assertTrue(ledger.changes.isEmpty());
  }

  @Test
  void rowsAreAddedAfterTheCursorAndMarkedToBeDeletedAndTheChangesListThem() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "press #cell-1-1\nframe\nkey Insert\nframe");
    assertEquals(41, ledger.changes.rowCount());
    assertEquals(2, ledger.selection.row(), "on the new row");
    assertTrue(line(app, "row-2").contains("value=\"new\""), line(app, "row-2"));
    El number = CellEditorTest.find(app, "number-2");
    assertEquals("+", number.children().getFirst().text().string());
    run(app, "type \"Nina\"\nkey Enter\nframe");
    assertEquals("Nina", ledger.changes.cell(2, 1));
    run(app, "press #cell-5-1\nkey Delete control\nframe");
    assertTrue(line(app, "row-5").contains("value=\"deleted\""), line(app, "row-5"));
    run(app, "key F2\nframe");
    assertNull(CellEditorTest.find(app, "editor"), "a deleted row is not edited");
    assertEquals(
        List.of(GridChanges.Kind.DELETE, GridChanges.Kind.INSERT),
        ledger.changes.changes().stream().map(GridChanges.Change::kind).toList());
    assertEquals(4, ledger.changes.changes().getFirst().key(), "the row's key");
    assertEquals(2, ledger.changes.count());
    run(app, "key - control\nframe"); // again: the mark goes
    assertEquals(1, ledger.changes.count());
    run(app, "press #cell-2-1\nkey - control\nframe"); // a new row goes at once
    assertEquals(40, ledger.changes.rowCount());
  }

  @Test
  void anAppendedRowIsAddedWithItsFirstValue() throws IOException {
    Ledger ledger = new Ledger(T, 3);
    ledger.more = o -> o.appendRow();
    App<Ledger> app = start(ledger);
    El number = CellEditorTest.find(app, "number-3");
    assertEquals("*", number.children().getFirst().text().string());
    run(app, "press #cell-3-1\nframe\nkey F2\nkey Escape\nframe");
    assertEquals(3, ledger.changes.rowCount(), "nothing added without a value");
    run(app, "type \"Ivy\"\nkey Enter\nframe");
    assertEquals(4, ledger.changes.rowCount());
    assertEquals("Ivy", ledger.changes.cell(3, 1));
    assertEquals(Status.NEW, ledger.changes.rowStatus(3));
    assertEquals(4, ledger.selection.row(), "on the row to append again");
    assertNotNull(CellEditorTest.find(app, "number-4"));
  }

  @Test
  void selectAllIsUnavailableWithOnlyAnAppendRow() throws IOException {
    Ledger ledger = new Ledger(T, 0);
    DataGrid.Commands commands = new DataGrid.Commands();
    ledger.more = o -> o.commands(commands).appendRow();
    App<Ledger> app = start(ledger);
    assertFalse(commands.canRun(DataGrid.Command.SELECT_ALL));

    ledger.changes.insert(-1);
    app.invalidate();
    app.frame();
    assertTrue(commands.canRun(DataGrid.Command.SELECT_ALL));
  }

  @Test
  void altEnterOpensAFieldOfSeveralLinesWhereControlEnterHandsItOn() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "key ArrowDown\nkey End\nframe\nkey Enter\nframe\nadvance 1\nframe"); // a line break
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=dialog label=\"Edit note\""), dump);
    assertEquals("text", app.focused().key());
    run(app, "key End control\nkey Enter\ntype \"Thanks\"\nframe");
    assertTrue(app.tree().dump().contains("role=dialog"), "Enter breaks a line");
    run(app, "key Enter control\nframe");
    assertEquals("commit 1,7 Leave at the door\nCall first\nThanks", ledger.log.getLast());
    run(app, "advance 1\nframe");
    assertFalse(app.tree().dump().contains("role=dialog"));

    run(app, "key Home\nkey ArrowRight\nframe\nkey Enter alt\nframe\nadvance 1\nframe");
    assertTrue(app.tree().dump().contains("role=dialog label=\"Edit customer\""));
    run(app, "key Escape\nframe");
    assertEquals(1, ledger.log.size());
  }

  /** A value longer than its cell has a button in the editor that opens the field of lines. */
  @Test
  void aLongValueHasAButtonForTheFieldOfSeveralLines() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger);
    run(app, "key Enter\nframe");
    assertNull(CellEditorTest.find(app, "expand"), "Ada Lovelace fits the cell");
    run(app, "type \" and the analytical engine of Charles Babbage\"\nframe");
    El expand = CellEditorTest.find(app, "expand");
    El editor = CellEditorTest.find(app, "editor");
    assertNotNull(expand, app.tree().dump());
    assertTrue(expand.x() + expand.width() <= editor.x() + editor.width(), "inside the editor");
    run(app, "press #expand\nframe\nadvance 1\nframe");
    assertTrue(app.tree().dump().contains("role=dialog label=\"Edit customer\""));
    assertEquals("text", app.focused().key(), "the field of lines has the focus");
    run(app, "key Enter control\nframe");
    assertEquals(
        "commit 0,1 Ada Lovelace and the analytical engine of Charles Babbage",
        ledger.log.getLast());
  }

  @Test
  void theEditorKeepsItsTextCaretAndFocusWhileDataArrivesAndItsRowScrollsAway() throws IOException {
    Ledger ledger = new Ledger(T, 400);
    App<Ledger> app = start(ledger);
    run(app, "key F2\ntype \"!\"\nframe\nkey ArrowLeft\nframe");
    String field = line(app, "field");
    app.post(() -> ledger.log.add("data")); // a result arrives: the view is built again
    run(app, "await\nframe");
    assertEquals(field, line(app, "field"));
    assertEquals("field", app.focused().key());
    run(app, "wheel #rows 0 4000\nframe");
    assertNull(dumpLine(app, "field"), "its row is gone");
    run(app, "wheel #rows 0 -4000\nframe");
    assertEquals(field, line(app, "field"));
    assertEquals("field", app.focused().key());
    run(app, "type \"?\"\nkey Enter\nframe");
    assertEquals("commit 0,1 Ada Lovelace?!", ledger.log.getLast());
  }

  /**
   * Text typed while the editor's row is scrolled out of the rows that exist goes into its draft,
   * Backspace and Delete edit the draft rather than clear the selected cells, and the row comes
   * back into view; in an ordinary column and in a frozen one.
   */
  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void textTypedWhileTheEditorsRowIsScrolledAwayGoesIntoItsDraft(int frozen) throws IOException {
    Ledger ledger = new Ledger(T, 400);
    ledger.more = o -> o.frozen(frozen);
    App<Ledger> app = start(ledger);
    run(app, "key F2\nframe\nwheel #rows 0 4000\nframe");
    assertNull(dumpLine(app, "field"), "its row is gone");
    run(app, "type \"!?\"\nframe");
    assertEquals("Ada Lovelace!?", ledger.selection.draft());
    assertNotNull(dumpLine(app, "field"), "its row came back:\n" + app.tree().dump());
    run(app, "wheel #rows 0 4000\nframe\nkey Backspace\nframe");
    assertEquals("Ada Lovelace!", ledger.selection.draft());
    assertTrue(ledger.changes.isEmpty(), "no cell cleared");
    run(app, "wheel #rows 0 4000\nframe\nkey Delete\nframe");
    assertTrue(ledger.changes.isEmpty(), "no cell cleared");
    run(app, "wheel #rows 0 4000\nframe\nkey Enter\nframe");
    assertEquals("commit 0,1 Ada Lovelace!", ledger.log.getLast());
    assertEquals(1, ledger.selection.row(), "down from it");
  }

  @Test
  void anEditorOfTheAppsOwnTakesTheFocusAndTheGridsKeysEndIt() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.custom =
        (value, onChange) -> TextField.textField(value, onChange).key("mine").label("Own editor");
    App<Ledger> app = start(ledger);
    run(app, "key F2\nframe\nframe");
    assertEquals("mine", app.focused().key(), app.tree().dump());
    run(app, "key End\ntype \"!\"\nkey Enter\nframe");
    assertEquals("commit 0,1 Ada Lovelace!", ledger.log.getLast());
    assertEquals(1, ledger.selection.row());

    run(app, "key F2\nframe\nframe\nkey End\ntype \"?\"\nframe");
    app.post(() -> ledger.custom = null); // the app takes its editor away while it is open
    run(app, "await\nframe");
    assertNotNull(CellEditorTest.find(app, "field"), "the grid's own field takes over");
    assertEquals("Grace Lovelace?", ledger.selection.draft(), "with the draft");
  }

  /** The app adds a row in a handler and hands the editor of the row to append on at once. */
  @Test
  void theRowToAppendGoesAfterTheLastRowThereIsNow() throws IOException {
    Ledger ledger = new Ledger(T, 2);
    ledger.changes.rows(keyed(10, 20));
    ledger.more = o -> o.appendRow();
    App<Ledger> app = ledger.app();
    run(app, "frame\npress #cell-2-1\ntype \"appended\"\nframe");
    assertTrue(ledger.selection.isEditing(), app.tree().dump());
    app.post(() -> {
      ledger.changes.rows(keyed(10, 20, 30));
      assertTrue(ledger.selection.commitEdit());
    });
    run(app, "await\nframe");
    assertEquals(30, ledger.changes.key(2));
    assertTrue(ledger.changes.key(3) < 0, "the new row after row 30");
    assertEquals("appended", ledger.changes.cell(3, 1));
  }

  /** A grid of one typed or plain column over its changes. */
  private static App<Object> grid(
      DataGrid.Column column, GridChanges changes, DataGrid.Selection selection) {
    return new App<>(
        new Object(),
        x -> DataGrid.dataGrid(
                List.of(column.cell(changes.cell(0))),
                changes.rowCount(),
                DataGrid.options().select(selection).changes(changes))
            .key("grid")
            .wFull()
            .hFull());
  }

  @Test
  void aDateAndDateTimeCellPickThroughTheCalendarAndKeepTheTime() throws IOException {
    java.time.Clock fixed = java.time.Clock.fixed(
        java.time.Instant.parse("2026-11-22T10:00:00Z"), java.time.ZoneOffset.UTC);
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = ledger.app().provide(DatePicker.CLOCK, l -> fixed);
    run(app, "frame\nfocus #ledger\nframe\nframe");

    // Column 6 ("due", DataType.DATE), row 0 starts as "2026-01-01".
    run(app, "key End\nkey ArrowLeft\nkey F2\nframe\npress #calendar\nframe\nadvance 1\nframe");
    assertTrue(
        app.tree().dump().contains("role=grid label=\"January 2026\""),
        app.tree().dump());
    // Escape closes only the calendar, leaving the cell editor open.
    run(app, "key Escape\nframe\nadvance 1\nframe");
    assertFalse(app.tree().dump().contains("role=dialog"), app.tree().dump());
    assertTrue(ledger.selection.isEditing());

    // Open via Alt+ArrowDown, press Next month (must not trigger press-outside commit), pick day.
    run(app, """
        key ArrowDown alt
        frame
        advance 1
        frame
        press role=button label="Next month"
        frame
        press role=gridcell label="2026-02-14"
        frame""");
    assertEquals("commit 0,6 2026-02-14", ledger.log.getLast());
    assertFalse(ledger.selection.isEditing());

    // DATE_TIME column keeps its time (and uses 00:00 when empty/NULL).
    GridChanges changes = new GridChanges(2, (r, c) -> r == 0 ? "2026-11-13 14:30:15" : null);
    DataGrid.Selection sel = new DataGrid.Selection(DataGrid.Mode.CELLS);
    sel.select(0, 0);
    DataGrid.Column at = new DataGrid.Column(
            "at", 160, DataGrid.DataType.DATE_TIME, changes.cell(0))
        .editable()
        .nullable();
    App<Object> dt = grid(at, changes, sel).provide(DatePicker.CLOCK, x -> fixed);
    run(dt, """
        frame
        focus #grid
        frame
        key F2
        frame
        key ArrowDown alt
        frame
        advance 1
        frame
        press role=gridcell label="2026-11-20"
        frame""");
    assertEquals("2026-11-20 14:30:15", changes.cell(0, 0));

    run(dt, """
        key ArrowDown
        key F2
        frame
        key ArrowDown alt
        frame
        advance 1
        frame
        press role=gridcell label="2026-11-25"
        frame""");
    assertEquals("2026-11-25 00:00", changes.cell(1, 0));
  }

  /** A cell editor popup fades and slides in and out, and stays at its cell while it leaves. */
  @Test
  void cellEditorPopupsFadeAndSlideInAndOut() throws IOException {
    float offset = T.space().s();

    App<Ledger> app = new Ledger(T, 40).app();
    Script.run(
        "size 640 260 scale 2\nframe\nfocus #ledger\nframe\npress #cell-1-5\nframe", app, out);
    Script.run("key Enter\nframe", app, out);
    El menu = overlay(app, "menu");
    assertEquals(0, menu.opacity(), "starts transparent");
    assertEquals(-offset, menu.shownSlideY(), "starts slid toward the cell");

    Script.run("advance 0.05\nframe\nsnap enter", app, out);
    menu = overlay(app, "menu");
    assertTrue(menu.opacity() > 0 && menu.opacity() < 1, "mid-enter opacity: " + menu.opacity());
    assertTrue(
        menu.shownSlideY() > -offset && menu.shownSlideY() < 0,
        "mid-enter slide: " + menu.shownSlideY());

    Script.run("advance 0.25\nframe", app, out);
    menu = overlay(app, "menu");
    assertEquals(1, menu.opacity());
    assertEquals(0.0f, menu.shownSlideY());
    float restX = menu.x();
    float restY = menu.y();

    Script.run("key Escape\nframe\nadvance 0.05\nframe\nsnap exit", app, out);
    menu = overlay(app, "menu");
    assertTrue(menu.isExiting(), "fading out");
    assertTrue(menu.opacity() > 0 && menu.opacity() < 1, "mid-exit opacity: " + menu.opacity());
    assertTrue(
        menu.shownSlideY() > -offset && menu.shownSlideY() < 0,
        "mid-exit slide: " + menu.shownSlideY());
    assertEquals(restX, menu.x(), "leaving popup stays at its column");
    assertEquals(restY, menu.y(), "leaving popup stays at its row");

    String enterTree = Files.readString(out.resolve("enter.tree.txt"));
    String exitTree = Files.readString(out.resolve("exit.tree.txt"));
    assertTrue(enterTree.contains("role=menu") && !enterTree.contains(" exiting"), enterTree);
    assertTrue(exitTree.contains("role=menu") && exitTree.contains(" exiting"), exitTree);
    Script.run("advance 0.25\nframe", app, out);
    assertTrue(app.tree().shownOverlays().isEmpty());
    assertFalse(app.isMoving());
  }

  private static El overlay(App<?> app, String key) {
    return app.tree().shownOverlays().stream()
        .filter(e -> key.equals(e.key()))
        .findFirst()
        .orElseThrow(
            () -> new AssertionError("no overlay #" + key + " in\n" + app.tree().dump()));
  }
}
