package com.rethinkj.ui.kit;

import static com.rethinkj.ui.kit.Workbench.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.DataGrid.Align;
import com.rethinkj.ui.kit.DataGrid.Column;
import com.rethinkj.ui.kit.DataGrid.Fit;
import com.rethinkj.ui.testing.Golden;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Columns fitted to their content once per result ({@link DataGrid.Options#fitColumns}), driven
 * by scripts on {@link Orders}: when the fit comes, with rows loaded in pages, after {@link
 * Fit#reset}, around a resize by hand and hidden columns, within the theme's limits, at scale 2,
 * with 300 columns, and a stored image.
 */
class GridFitTest {

  private static final Theme T = Theme.DARK;

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  /** Every column in view: the grid is 1084 by 224 at 8,8. */
  private void run(App<?> app, String steps) throws IOException {
    Script.run("size 1100 240\n" + steps, app, out);
  }

  private static Orders fitted(Orders orders, Fit fit) {
    orders.more = orders.more.andThen(o -> o.fitColumns(fit))::apply;
    return orders;
  }

  private static List<String> resizes(Orders orders) {
    return orders.log.stream().filter(l -> l.startsWith("resize")).toList();
  }

  /** How many cells of the column that exist have a text that ends in an ellipsis. */
  private static int shortened(App<?> app, int column) {
    int count = 0;
    El rows = find(app, "rows");
    for (int i = 0; i < rows.children().size(); i++) {
      for (El part : find(app, "cell-" + (rows.firstRow() + i) + "-" + column).children()) {
        count += part.text() != null && part.text().shortened() ? 1 : 0;
      }
    }
    return count;
  }

  @Test
  void adaptiveHeadersSpendOnlySpareRoomOnTypesAndKeepOneTabStop() throws IOException {
    Fit fit = new Fit();
    Orders orders = fitted(Orders.typed(T, 3), fit);
    orders.more = orders.more.andThen(o -> o.adaptiveHeaders()
        .filters(List.of(new DataGrid.Filter(1, new DataGrid.Filter.NullCheck(false))), f -> {}))
        ::apply;
    App<Orders> app = new App<>(
            orders,
            state -> El.col()
                .wFull()
                .hFull()
                .child(state.grid().key("orders").grow(1))
                .child(El.el().key("after").h(20).focusable()))
        .provide(Theme.CURRENT, state -> T);
    orders.app = app;
    Script.run("size 382 210\nframe\nkey Tab\nframe", app, out);
    assertEquals("orders", app.focused().key());
    assertTrue(find(app, "content").width() <= find(app, "orders").width(), app.tree()::dump);
    assertEquals(0, shortened(app, 2));
    assertFalse(find(app, "column-1").dump().contains("\"integer\""));
    assertTrue(find(app, "column-1").dump().contains("#filter-1"));
    assertTrue(find(app, "column-0").dump().contains("sort=ascending"));
    Script.run("key ArrowRight\nframe\nkey ArrowUp alt\nframe", app, out);
    assertTrue(
        app.tree().dump().contains("role=dialog label=\"customer_id integer\""), app.tree()::dump);
    Script.run("key Escape\nframe\nkey Tab\nframe", app, out);
    assertEquals("after", app.focused().key());
    Script.run("move #column-1\nframe\nadvance 1\nframe", app, out);
    assertTrue(app.tree().dump().contains("role=tooltip label=\"customer_id integer\""));
    float compact = orders.widths[1];
    Script.run("size 800 210\nframe", app, out);
    assertEquals(compact, orders.widths[1], "resizing the window does not refit");
    app.post(fit::reset);
    Script.run("await\nframe", app, out);
    assertTrue(orders.widths[1] > compact);
    assertTrue(find(app, "column-1").dump().contains("\"integer\""));
  }

  @Test
  void everyColumnIsFittedOnceInTheFrameThatBuiltItsRows() throws IOException {
    Fit fit = new Fit();
    Orders orders = fitted(new Orders(T, 1_000_000), fit);
    App<Orders> app = orders.app();
    run(app, "frame"); // its handler runs after layout, and the view is built with the widths
    assertFalse(fit.isPending());
    assertEquals(7, resizes(orders).size(), "" + orders.log);
    for (int c = 0; c < 6; c++) {
      assertEquals(0, shortened(app, c), "column " + c + " whole");
      assertTrue(orders.widths[c] >= T.grid().minColumn(), "" + orders.widths[c]);
    }
    assertEquals(T.grid().maxColumn(), orders.widths[6], "the note is longer than allowed");
    assertTrue(shortened(app, 6) > 0);
    assertFalse(app.tree().dump().contains("#fit-"), "nothing more to fit");

    float[] widths = orders.widths.clone();
    run(app, "wheel #rows 0 4000\nframe\nkey ArrowDown\nframe\nframe");
    assertEquals(7, resizes(orders).size(), "once per result, also where other rows come");
    assertTrue(Arrays.equals(widths, orders.widths));

    // A double press on an edge measures as the fit did.
    run(app, "wheel #rows 0 -4000\nframe\npress #resize-2\npress #resize-2 clicks 2\nframe");
    assertEquals("resize 2 " + widths[2], orders.log.getLast());
  }

  @Test
  void atScaleTwoTheFittedColumnsShowTheirTextWhole() throws IOException {
    Orders orders = fitted(new Orders(T, 1_000_000), new Fit());
    App<Orders> app = orders.app();
    Script.run("size 1100 240 scale 2\nframe\nframe", app, out);
    for (int c = 0; c < 6; c++) {
      assertEquals(0, shortened(app, c), "column " + c + " whole at scale 2");
    }
  }

  @Test
  void withRowsInPagesTheFitWaitsForTheFirstPageAndHeadersAloneAreNoReason() throws IOException {
    Fit fit = new Fit();
    Orders orders = fitted(Orders.cells(T), fit);
    orders.loaded = 0;
    App<Orders> app = orders.app();
    run(app, "frame\nframe\nframe\nframe");
    assertTrue(fit.isPending(), "nothing to measure but placeholders");
    assertEquals(List.of(), resizes(orders));
    assertTrue(orders.log.getFirst().startsWith("rows 0-"), "the app was asked for the rows");

    app.post(() -> orders.loaded = 1000); // the first page arrives
    run(app, "await\nframe"); // the frame that shows the page fits to it
    assertFalse(fit.isPending());
    assertEquals(7, resizes(orders).size(), "" + orders.log);
    assertEquals(0, shortened(app, 2));

    Fit empty = new Fit();
    Orders none = fitted(new Orders(T, 0), empty);
    App<Orders> noneApp = none.app();
    run(noneApp, "frame\nframe\nframe");
    assertEquals(List.of(), resizes(none), "no rows: the headers alone");
    noneApp.post(() -> none.count = 40);
    run(noneApp, "await\nframe\nframe");
    assertFalse(empty.isPending());
    assertEquals(7, resizes(none).size(), "" + none.log);
  }

  @Test
  void scrolledOffRowsStillLoadingTheFitRunsOnceTheRowsInViewLoad() throws IOException {
    Fit fit = new Fit();
    Orders orders = fitted(Orders.cells(T), fit);
    boolean[] further = {false}; // only the rows scrolled to load, those at the top never do
    orders.more = orders.more.andThen(
        o -> o.loading(i -> further[0] && i >= 100, (first, last) -> {}))::apply;
    App<Orders> app = orders.app();
    run(app, "frame\nframe\nwheel #rows 0 4000\nframe\nframe");
    assertTrue(find(app, "rows").firstRow() >= 100, "scrolled past the top rows");
    assertTrue(fit.isPending());

    app.post(() -> further[0] = true);
    run(app, "await\nframe\nframe\nframe");
    assertFalse(fit.isPending(), "fitted to the rows in view");
    assertEquals(7, resizes(orders).size(), "" + orders.log);
    assertFalse(app.tree().dump().contains("#fit-"), "nothing more to fit");
  }

  @Test
  void aResetWithFewerRowsThanTheViewShowedFitsToTheRowsShownThen() throws IOException {
    Fit fit = new Fit();
    Orders orders = fitted(Orders.cells(T), fit);
    App<Orders> app = orders.app();
    run(app, "frame\nframe");
    assertFalse(fit.isPending());
    run(app, "wheel #rows 0 4000\nframe\nframe");
    assertTrue(find(app, "rows").firstRow() >= 100, "scrolled past the rows that stay");
    app.post(() -> {
      fit.reset(); // a refresh with other columns, its pages still to come
      orders.loaded = 0;
    });
    run(app, "await\nframe\nframe");
    assertTrue(fit.isPending());
    app.post(() -> {
      orders.count = 100; // fewer rows than those the fit looked at, loaded at once
      orders.loaded = 1000;
    });
    run(app, "await\nframe\nframe\nframe");
    assertFalse(fit.isPending(), "fitted to the rows that stay");
    assertTrue(resizes(orders).size() > 7, "" + orders.log);
  }

  @Test
  void aResetFitsEveryColumnAgainAsForANewResult() throws IOException {
    Fit fit = new Fit();
    Orders orders = fitted(new Orders(T, 1_000_000), fit);
    App<Orders> app = orders.app();
    run(app, "frame\nframe");
    float[] widths = orders.widths.clone();
    app.post(() -> {
      Arrays.fill(orders.widths, 90); // a new result, with the widths the app starts with
      orders.selection.reset();
      fit.reset();
    });
    run(app, "await\nframe\nframe");
    assertEquals(14, resizes(orders).size());
    assertTrue(Arrays.equals(widths, orders.widths), Arrays.toString(orders.widths));
  }

  @Test
  void aColumnResizedByHandBeforeTheFitIsLeftAloneUntilAReset() throws IOException {
    Fit fit = new Fit();
    Orders orders = fitted(Orders.cells(T), fit);
    orders.loaded = 0;
    App<Orders> app = orders.app();
    // The email's edge, at 8 + numbers + 64 + 140 + 200, dragged about 30 to the left.
    run(app, "frame\nframe");
    float edge = 8 + find(app, "numbers").width() + 404;
    run(app, "down #resize-2\nmove " + (edge - 30) + ",19\nup " + (edge - 30) + ",19\nframe");
    float dragged = orders.widths[2];
    assertTrue(dragged < 175, "" + dragged);
    int told = orders.log.size();
    app.post(() -> orders.loaded = 1000);
    run(app, "await\nframe\nframe");
    assertFalse(fit.isPending());
    assertEquals(dragged, orders.widths[2], "left as the user made it");
    assertNotEquals(140, orders.widths[1], "the others fitted");
    assertTrue(orders.log.subList(told, orders.log.size()).stream()
        .noneMatch(l -> l.startsWith("resize 2 ")));

    app.post(fit::reset);
    run(app, "await\nframe\nframe");
    assertTrue(orders.widths[2] > 200, "fitted after a reset: " + orders.widths[2]);
  }

  @Test
  void theFitTakesTheThemesLimits() throws IOException {
    Fit fit = new Fit();
    Orders orders = fitted(new Orders(T, 1_000_000), fit);
    orders.widths[0] = 300; // a column of short numbers is narrowed down to them
    App<Orders> app = orders.app();
    run(app, "frame\nframe");
    assertTrue(
        orders.widths[0] >= T.grid().minColumn() && orders.widths[0] < 64, "" + orders.widths[0]);
    assertEquals(T.grid().maxColumn(), orders.widths[6]);
  }

  @Test
  void theDetailsOfCellsAreMeasuredWithTheirValues() throws IOException {
    Orders orders = fitted(Orders.detailed(T, 8), new Fit());
    App<Orders> app = orders.app();
    Script.run("size 1600 240\nframe\nframe", app, out);
    El cell = find(app, "cell-1-5");
    assertEquals(2, cell.children().size(), "EUR and the amount, both whole");
    assertEquals(0, shortened(app, 5));
  }

  @Test
  void fitAllColumnsFromTheHeaderMenuFitsEachAsItsOwnFitWouldAlsoWithoutRows() throws IOException {
    Orders fitted = fitted(new Orders(T, 1_000_000), new Fit());
    run(fitted.app(), "frame\nframe");
    Orders orders = new Orders(T, 1_000_000);
    orders.widths[2] = 40; // the email narrowed by hand
    App<Orders> app = orders.app();
    String fitAll = """
        press #column-1 right
        frame
        advance 1
        frame
        press label="Fit all columns"
        frame
        """;
    run(app, "frame\nframe");
    Arrays.fill(orders.reads, 0);
    run(app, fitAll);
    assertTrue(Arrays.equals(fitted.widths, orders.widths), Arrays.toString(orders.widths));
    // The note is as wide as the theme allows from its second row on: the rows after go unread.
    assertTrue(orders.reads[6] + 5 < orders.reads[5], Arrays.toString(orders.reads));

    Orders none = new Orders(T, 0);
    App<Orders> noneApp = none.app();
    run(noneApp, "frame\n" + fitAll);
    assertEquals(7, resizes(none).size(), "the headers alone: " + none.log);
    assertTrue(none.widths[6] < 240, "the note's header is short: " + none.widths[6]);
  }

  /** Inter has no Arabic: only a font of the system has it, so this is skipped where none does. */
  @Test
  void theFitMeasuresWithTheSystemsFontsWhereTheAppFallsBackToThem() throws IOException {
    String words = "نص عربي طويل";
    float[] width = {T.grid().minColumn()};
    App<Object> app = new App<>(
            new Object(),
            state -> DataGrid.dataGrid(
                List.of(new Column("x", width[0], Align.LEFT, false, i -> words)),
                3,
                DataGrid.options().fitColumns(new Fit()).onResize((c, w) -> width[0] = w)))
        .provide(Theme.CURRENT, state -> T);
    app.systemFonts(true);
    Script.run("size 600 200\nframe\nframe", app, out);
    El shown = find(app, "cell-0-0").children().getFirst();
    float bundled = TextSizing.measured(Label.label(Label.Variant.MUTED, words));
    assumeTrue(TextSizing.measured(shown) != bundled, "Skipped: no system font has Arabic");
    float padding = 2 * T.space().s() + T.size().stroke();
    assertEquals((float) Math.ceil(TextSizing.measured(shown)) + padding, width[0]);
  }

  @Test
  void withoutAResizeHandlerTheOptionThrowsAsTheWidthsAreTheApps() {
    List<Column> columns = List.of(new Column("id", 64, DataGrid.Align.RIGHT, true, i -> "1"));
    IllegalStateException e = assertThrows(
        IllegalStateException.class,
        () -> DataGrid.dataGrid(columns, 3, DataGrid.options().fitColumns(new Fit())));
    assertTrue(e.getMessage().contains("onResize"), e.getMessage());
  }

  // Images

  /** fit.txt. */
  @ParameterizedTest
  @CsvSource({"dark, 2", "light, 2"})
  void looksAsStored(String name, int scale) throws IOException {
    Orders orders =
        fitted(Orders.typed(name.equals("dark") ? Theme.DARK : Theme.LIGHT, 8), new Fit());
    App<Orders> app = orders.app();
    String script = Files.readString(Path.of("src/test/resources/scripts/fit.txt"));
    List<Path> files = Script.run("size 720 240 scale " + scale + "\n" + script, app, out);
    Golden.assertSnaps("grid-fit-" + name + "-" + scale + "x-", files);
    assertEquals(2, files.size());
  }
}
