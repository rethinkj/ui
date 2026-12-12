package com.rethinkj.ui.kit;

import static com.rethinkj.ui.kit.Workbench.dumpLine;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.DataGrid.Column;
import com.rethinkj.ui.kit.DataGrid.Filter;
import com.rethinkj.ui.kit.DataGrid.Layout;
import com.rethinkj.ui.kit.DataGrid.SortKey;
import com.rethinkj.ui.testing.Golden;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The columns a grid shows ({@link DataGrid.Options#columns}): the chooser, the header's context
 * menu, moving a column by its header, and the handlers told columns among all of them.
 */
class GridColumnsTest {

  private static final Theme T = Theme.DARK;

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  /** The ledger with a layout of its columns, the chooser's button above it, sorting, freezing. */
  private static App<Ledger> start(Ledger ledger, Path out) throws IOException {
    Layout layout = new Layout(ledger.columns().stream().map(Column::title).toList());
    int[] frozen = {1};
    ledger.filtering = true;
    ledger.more = o -> o.columns(layout)
        .frozen(frozen[0])
        .sort(ledger.sort, keys -> ledger.sort = keys)
        .onResize((c, w) -> ledger.log.add("resize " + c))
        .onFreeze(n -> frozen[0] = n);
    ledger.top = () -> DataGrid.columnsButton(layout);
    ledger.layout = layout;
    App<Ledger> app = ledger.app();
    Script.run("size 640 260\nframe\nfocus #ledger\nframe\nframe", app, out);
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

  @Test
  void theChooserHidesShowsAndMovesColumnsAndTheGridSpeaksOfAllOfThem() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger, out);
    run(app, "press #columns-button\nframe\nadvance 1\nframe");
    assertTrue(
        app.tree().dump().contains("role=dialog label=\"Columns\""), app.tree().dump());
    assertEquals("show-0", app.focused().key());
    run(app, "press #show-2\nframe"); // qty hidden
    assertEquals(List.of(0, 1, 3, 4, 5, 6, 7), ints(ledger.layout.shownColumns()));
    assertEquals("amount", find(app, "column-2").label(), "the header shows amount there");
    run(
        app,
        "focus #show-5\nkey ArrowUp alt\nkey ArrowUp alt\nframe"); // status before paid, amount
    assertEquals(List.of(0, 1, 2, 5, 3, 4, 6, 7), ledger.layout.order());
    assertEquals("show-5", app.focused().key());
    run(app, "key Escape\nframe\nadvance 1\nframe");
    assertFalse(app.tree().dump().contains("role=dialog label=\"Columns\""), "closed");

    // Handlers count all the columns: amount is 3 wherever it is shown.
    run(app, "press #column-3\nframe"); // the header cell at place 3 is amount now
    assertEquals(List.of(new SortKey(3, false)), ledger.sort);
    run(app, """
        move #column-3
        frame
        press #filter-3
        frame
        advance 1
        frame
        type "5"
        key Tab
        type "50"
        key Enter
        frame""");
    assertEquals(List.of(new Filter(3, new Filter.Between("5", "50"))), ledger.filters);
    run(app, """
        focus #ledger
        key Home
        key ArrowRight
        key ArrowRight
        key ArrowRight
        frame
        key F2
        frame
        key Backspace
        key Enter
        frame""");
    assertTrue(ledger.log.getLast().startsWith("commit 0,3 "), ledger.log.toString());
  }

  @Test
  void theHeadersMenuSortsHidesFreezesFitsAndOpensTheChooser() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger, out);
    run(app, "press #column-2 right\nframe\nadvance 1\nframe");
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=menuitem label=\"Sort descending\""), dump);
    run(app, "press label=\"Sort descending\"\nframe\nadvance 1\nframe");
    assertEquals(List.of(new SortKey(2, true)), ledger.sort);
    run(app, """
        press #column-2 right
        frame
        advance 1
        frame
        press label="Freeze up to here"
        frame
        advance 1
        frame""");
    assertTrue(line(app, "column-2").contains("el #column-2"), "still shown");
    run(app, """
        press #column-1 right
        frame
        advance 1
        frame
        press label="Fit width"
        frame
        advance 1
        frame""");
    assertEquals("resize 1", ledger.log.getLast());
    run(app, """
        press #column-1 right
        frame
        advance 1
        frame
        press label="Hide column"
        frame
        advance 1
        frame""");
    assertTrue(ledger.layout.isHidden(1));
    run(app, """
        press #column-1 right
        frame
        advance 1
        frame
        press label="Columns…"
        frame
        advance 1
        frame""");
    assertTrue(app.tree().dump().contains("role=dialog label=\"Columns\""));
    run(app, "press label=\"Show all\"\nframe");
    assertFalse(ledger.layout.isHidden(1));
  }

  @Test
  void aColumnHiddenFromTheHeaderLeavesTheSelectionOnItsColumns() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.selection.select(0, 3); // amount
    App<Ledger> app = start(ledger, out);
    run(app, """
        press #column-1 right
        frame
        advance 1
        frame
        press label="Hide column"
        frame
        focus #ledger
        key Delete
        frame""");
    assertTrue(ledger.layout.isHidden(1));
    assertEquals(2, ledger.selection.column(), "amount, shown second now");
    var change = ledger.changes.changes().getFirst();
    assertEquals(List.of(3), List.copyOf(change.values().keySet()), "amount cleared, not paid");
  }

  @Test
  void anOpenEditorStaysOnItsColumnWhenAnEarlierOneIsHiddenAndClosesWithItsOwn()
      throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.selection.select(0, 6); // due, with note after it
    App<Ledger> app = start(ledger, out);
    run(app, "type \"2027-01-01\"\nframe");
    app.post(() -> ledger.layout.hide(1));
    run(app, "await\nframe");
    assertEquals(5, ledger.selection.editingColumn());
    app.post(() -> assertTrue(ledger.selection.commitEdit()));
    run(app, "await\nframe");
    var change = ledger.changes.changes().getFirst();
    assertEquals("2027-01-01", change.values().get(6), "due, not note");

    run(app, "key ArrowRight\ntype \"left behind\"\nframe"); // the note, shown sixth
    assertEquals("left behind", ledger.selection.draft());
    app.post(() -> ledger.layout.hide(7));
    run(app, "await\nframe");
    assertFalse(ledger.selection.isEditing(), "its column is gone, and so is the editor");
    assertEquals(-1, ledger.selection.row(), "and the cursor, which was on it");
    assertEquals(1, ledger.changes.count(), "nothing written to a neighbor");
    assertEquals(1, ledger.changes.changes().getFirst().values().size());
  }

  @Test
  void aMovedColumnTakesItsPartOfTheSelectionAlong() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    ledger.selection.select(1, 2);
    ledger.selection.extend(2, 4); // qty, amount and paid; the cursor on paid
    App<Ledger> app = start(ledger, out);
    app.post(() -> ledger.layout.moveBefore(3, -1)); // amount to the end
    run(app, "await\nframe");
    assertEquals(
        List.of(new DataGrid.Range(1, 2, 2, 3), new DataGrid.Range(1, 7, 2, 7)),
        ledger.selection.ranges());
    assertEquals(3, ledger.selection.column(), "paid");
    assertEquals(2, ledger.selection.anchorColumn(), "qty");
    run(app, "key Delete\nframe");
    var change = ledger.changes.changes();
    assertEquals(List.of(1, 2), change.stream().map(c -> (int) c.key()).toList());
    assertEquals(List.of(3, 4), List.copyOf(change.getFirst().values().keySet()));
  }

  @Test
  void compactMenusKeepCellActionsAndBothSectionsOnTheOriginalColumn() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    var app = start(ledger, out);
    var base = ledger.more;
    ledger.more = o -> base.apply(o)
        .compactMenus(true)
        .contextMenu(
            ledger.menu,
            (r, c) -> List.of(Menu.item("Visit " + r + "," + c, () -> {})),
            (r, c) -> List.of(Menu.item("Reload " + r + "," + c, () -> {})));
    app.invalidate();
    run(app, """
        frame
        press #column-1 right
        frame
        advance 1
        frame
        press label="Column layout"
        frame
        advance 1
        frame
        press label="Hide column"
        frame
        advance 1
        frame
        press #cell-2-1 right
        frame
        advance 1
        frame""");
    String menu = app.tree().dump();
    assertTrue(menu.contains("label=\"Visit 2,2\""), menu);
    assertTrue(menu.indexOf("Visit 2,2") < menu.indexOf("label=\"Paste\""), menu);
    assertTrue(menu.contains("label=\"Reload 2,2\""), menu);
    assertFalse(menu.contains("label=\"Insert row\""), menu);
    run(app, """
        press label="Rows"
        frame
        advance 1
        frame
        press label="Insert row"
        frame""");
    assertEquals(41, ledger.changes.rowCount());
  }

  @Test
  void actionsArrivingAfterCopyCannotRetargetAnOpenRowMenu() throws IOException {
    var ledger = new Ledger(T, 10);
    boolean[] ready = {false};
    ledger.more = o -> o.compactMenus(true)
        .contextMenu(
            ledger.menu,
            (r, c) -> ready[0] ? List.of(Menu.item("Visit", () -> {})) : List.of(),
            (r, c) -> List.of());
    var app = ledger.app().provide(Texts.CURRENT, _ -> new GermanTexts());
    run(
        app,
        "frame\npress #cell-1-1 right\nframe\nadvance 1\nframe\npress label=\"Zeilen\"\nframe");
    assertTrue(ledger.menu.submenu() >= 0);
    ready[0] = true;
    app.invalidate();
    run(app, "frame\nkey Enter\nframe");
    assertTrue(ledger.menu.isOpen());
    assertEquals(-1, ledger.menu.active());
    assertEquals(-1, ledger.menu.submenu());
    assertEquals(10, ledger.changes.rowCount());
  }

  /** The keyboard reaches the header's menu of the cursor's column through the cells' menu. */
  @Test
  void theCellsMenuHasTheHeadersMenuOfTheCursorsColumn() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger, out);
    run(app, "key F10 shift\nframe\nadvance 1\nframe");
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=menuitem label=\"Column customer\""), dump);
    run(app, "key End\nkey ArrowRight\nframe\nadvance 1\nframe");
    assertTrue(
        app.tree().dump().contains("role=menuitem label=\"Sort descending\""),
        app.tree().dump());
    run(app, "press label=\"Sort descending\"\nframe\nadvance 1\nframe");
    assertEquals(List.of(new SortKey(1, true)), ledger.sort);
  }

  @Test
  void aHeaderCellDraggedAlongTheHeaderMovesItsColumn() throws IOException {
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger, out);
    float y = 8 + 30 + 12; // in the header, below the button's row
    run(app, "down #column-5\nmove 300," + y + "\nframe");
    assertNotNull(find(app, "marker"), app.tree().dump());
    assertTrue(line(app, "column-5").contains(" grabbed"), line(app, "column-5"));
    run(app, "up 300," + y + "\nframe");
    assertEquals(List.of(0, 1, 2, 5, 3, 4, 6, 7), ledger.layout.order(), "before amount");
    assertEquals(List.of(), ledger.sort, "a drag sorts nothing");
  }

  /**
   * The chooser opened from a header cell fades and slides in and out without jumping, and its
   * anchor widens nothing once that column is hidden.
   */
  @Test
  void theHeadersColumnChooserFadesAndSlidesInAndOut() throws IOException {
    float offset = T.space().s();
    Ledger ledger = new Ledger(T, 40);
    App<Ledger> app = start(ledger, out);
    Script.run("""
        size 1000 420 scale 2
        frame
        press #column-7 right
        frame
        advance 0.25
        frame
        press label="Columns…"
        frame""", app, out);
    com.rethinkj.ui.El chooser = chooserOverlay(app);
    assertEquals(0, chooser.opacity(), "starts transparent");
    assertEquals(-offset, chooser.shownSlideY(), "starts slid toward the header");

    Script.run("advance 0.05\nframe", app, out);
    chooser = chooserOverlay(app);
    assertTrue(chooser.opacity() > 0 && chooser.opacity() < 1, "mid-enter: " + chooser.opacity());
    assertTrue(
        chooser.shownSlideY() > -offset && chooser.shownSlideY() < 0,
        "mid-enter slide: " + chooser.shownSlideY());

    Script.run("advance 0.25\nframe", app, out);
    chooser = chooserOverlay(app);
    assertEquals(1, chooser.opacity());
    assertEquals(0.0f, chooser.shownSlideY());
    float restX = chooser.x();
    float restY = chooser.y();

    Script.run("key Escape\nframe\nadvance 0.05\nframe", app, out);
    chooser = chooserOverlay(app);
    assertTrue(chooser.isExiting(), "fading out");
    assertTrue(chooser.opacity() > 0 && chooser.opacity() < 1, "mid-exit: " + chooser.opacity());
    assertTrue(
        chooser.shownSlideY() > -offset && chooser.shownSlideY() < 0,
        "mid-exit slide: " + chooser.shownSlideY());
    assertEquals(restX, chooser.x(), "leaving chooser stays at its header");
    assertEquals(restY, chooser.y(), "leaving chooser stays below the header");

    Script.run("advance 0.25\nframe", app, out);
    assertTrue(app.tree().shownOverlays().isEmpty());

    app.post(() -> ledger.layout.hide(7));
    run(app, "await\nframe");
    String dump = app.tree().dump();
    assertTrue(
        dump.lines().anyMatch(line -> line.contains("#chooser-anchor") && line.endsWith(" 0x0")),
        dump);
  }

  private static com.rethinkj.ui.El chooserOverlay(App<?> app) {
    return app.tree().shownOverlays().stream()
        .filter(e -> "chooser".equals(e.key()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no #chooser in\n" + app.tree().dump()));
  }

  /** columns.txt: the chooser open, and a column dragged along the header with its line. */
  @ParameterizedTest
  @ValueSource(strings = {"dark", "light"})
  void looksAsStored(String name) throws IOException {
    Ledger ledger = new Ledger(name.equals("dark") ? Theme.DARK : Theme.LIGHT, 40);
    App<Ledger> app = start(ledger, out.resolve("start"));
    String text = Files.readString(Path.of("src/test/resources/scripts/columns.txt"));
    List<Path> files = Script.run(text, app, out.resolve(name)).stream()
        .filter(f -> !f.toString().endsWith(".clipboard.txt"))
        .toList();
    Golden.assertSnaps("columns-" + name + "-", files, "chooser");
    assertEquals(2, files.size());
  }

  private static List<Integer> ints(int[] values) {
    return java.util.Arrays.stream(values).boxed().toList();
  }

  private static com.rethinkj.ui.El find(App<?> app, String key) {
    return CellEditorTest.find(app, key);
  }
}
