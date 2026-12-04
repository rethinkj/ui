package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.kit.Workbench.dumpLine;
import static com.rethinkj.ui.kit.Workbench.find;
import static com.rethinkj.ui.kit.Workbench.x;
import static com.rethinkj.ui.kit.Workbench.y;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.render.Scene;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link TileGrid}: 2D keyboard navigation across wrapping widths and fixed columns, selection by
 * keyboard and pointer, scrolling in bounded containers, roles, typed/Prop overloads, and disabled
 * state.
 */
class TileGridTest {

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  private static int ring(Scene scene) {
    for (int i = scene.count() - 1; i >= 0; i--) {
      if (scene.get(i, Scene.BORDER_WIDTH) == Scene.RING && scene.get(i, Scene.FILL + 12) == 0) {
        return i;
      }
    }
    return -1;
  }

  private static List<TileGrid.Tile> tiles(int count) {
    List<TileGrid.Tile> list = new ArrayList<>(count);
    for (int i = 0; i < count; i++) {
      String name = "Tile " + i;
      list.add(TileGrid.tile(name, Label.label(name)));
    }
    return list;
  }

  @Test
  void wrapsNavigates2DSelectsAndFollowsResizedWidth() throws IOException {
    final class State {
      int selected = 0;
      final TileGrid.State grid = new TileGrid.State();
      final List<Integer> changes = new ArrayList<>();
    }
    State state = new State();
    Theme theme = Theme.DARK;
    App<State> app = new App<>(
            state,
            s -> col()
                .wFull()
                .hFull()
                .fill(theme.surface().window())
                .child(TileGrid.tileGrid(
                        tiles(8),
                        s.selected,
                        s.grid,
                        index -> {
                          s.changes.add(index);
                          s.selected = index;
                        },
                        TileGrid.options().tileWidth(100))
                    .key("grid")
                    .wFull()))
        .provide(Theme.CURRENT, s -> theme);
    app.textRendering(TextRendering.LINUX);

    // Width 360: inner wrap width = 360 - 2*4 = 352; floor((352 + 8) / (100 + 8)) = 3 columns.
    // Rows: [0, 1, 2], [3, 4, 5], [6, 7].
    Script.run("""
        size 360 260 scale 2
        frame
        """, app, out.resolve("mount"));
    assertNull(app.focused());
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=listbox label=\"Tiles\""), dump);
    String tile0 = dumpLine(app, "tile-0");
    assertTrue(
        tile0.contains("role=option label=\"Tile 0\"")
            && tile0.contains(" selected")
            && tile0.contains(" pos=1/8"),
        dump);
    assertFalse(dumpLine(app, "tile-4").contains(" selected"), dump);

    // Tab enters at the selected tile (tile-0); ArrowRight -> tile-1; ArrowDown -> tile-4; Enter
    // selects 4.
    Script.run("""
        key Tab
        frame
        key ArrowRight
        frame
        key ArrowDown
        frame
        """, app, out.resolve("move3"));
    assertEquals("tile-4", app.focused().key());
    assertEquals(0, state.selected);

    Script.run("""
        key Enter
        frame
        """, app, out.resolve("enter"));
    assertEquals(4, state.selected);
    assertEquals(List.of(4), state.changes);
    assertTrue(dumpLine(app, "tile-4").contains(" selected"), app.tree().dump());
    assertFalse(dumpLine(app, "tile-0").contains(" selected"), app.tree().dump());

    // Partial last row: from tile-2 (row 0, col 2), ArrowDown moves to tile-5, then ArrowDown
    // clamps into the partial last row at tile-7, and another ArrowDown stays on tile-7.
    Script.run("""
        key ArrowUp
        frame
        key ArrowRight
        frame
        key ArrowDown
        frame
        key ArrowDown
        frame
        key ArrowDown
        frame
        """, app, out.resolve("partial"));
    assertEquals("tile-7", app.focused().key());

    // Home -> tile-0, End -> tile-7, ArrowLeft -> tile-6, Space selects 6.
    Script.run("""
        key Home
        frame
        """, app, out.resolve("home"));
    assertEquals("tile-0", app.focused().key());
    Script.run("""
        key End
        frame
        key ArrowLeft
        frame
        key Space
        frame
        """, app, out.resolve("space"));
    assertEquals("tile-6", app.focused().key());
    assertEquals(6, state.selected);

    // Resize narrower to 240: inner wrap width = 232; floor((232 + 8) / 108) = 2 columns.
    // Rows: [0, 1], [2, 3], [4, 5], [6, 7]. From tile-0, ArrowDown must land on tile-2 (not
    // tile-3).
    Script.run("""
        size 240 320 scale 2
        frame
        key Home
        frame
        key ArrowDown
        frame
        """, app, out.resolve("narrow"));
    assertEquals("tile-2", app.focused().key());

    // Pointer press selects and focuses tile-5 without a ring; ArrowUp then moves by 2 columns to
    // tile-3 and shows the focus ring.
    Script.run("""
        press #tile-5
        frame
        """, app, out.resolve("press"));
    assertEquals(5, state.selected);
    assertEquals("tile-5", app.focused().key());
    assertEquals(-1, ring(app.scene()), "pointer press focuses without a ring");

    Script.run("""
        key ArrowUp
        frame
        """, app, out.resolve("press-arrow"));
    assertEquals("tile-3", app.focused().key());
    assertTrue(ring(app.scene()) >= 0, "arrow key after a pointer press shows the focus ring");

    // Pressing at an edge and hitting an arrow key that stays there still shows the ring.
    Script.run("""
        press #tile-0
        frame
        """, app, out.resolve("press-edge"));
    assertEquals("tile-0", app.focused().key());
    assertEquals(-1, ring(app.scene()));

    Script.run("""
        key ArrowUp
        frame
        """, app, out.resolve("press-edge-arrow"));
    assertEquals("tile-0", app.focused().key());
    assertTrue(ring(app.scene()) >= 0, "arrow key at an edge after a pointer press shows the ring");
  }

  @Test
  void fixedColumnsScrollsFocusedTileIntoViewAndSupportsTypedAndDisabledModes() throws IOException {
    final class State {
      String chosen = "B";
      final TileGrid.State grid = new TileGrid.State();
      final TileGrid.State disabled = new TileGrid.State();
    }
    State state = new State();
    List<String> values = List.of("A", "B", "C", "D", "E", "F", "G", "H");
    Theme theme = Theme.DARK;
    App<State> app = new App<>(
            state,
            s -> col()
                .wFull()
                .hFull()
                .gap(theme.space().m())
                .fill(theme.surface().window())
                .children(
                    TileGrid.tileGrid(
                            values,
                            Prop.of(() -> s.chosen, v -> s.chosen = v),
                            v -> TileGrid.tile("Item " + v, col().h(48).child(Label.label(v)))
                                .key("item-" + v),
                            s.grid,
                            TileGrid.options().columns(2))
                        .key("grid")
                        .label("Choices")
                        .h(120),
                    TileGrid.tileGrid(
                            values.subList(0, 2),
                            Prop.of(() -> s.chosen, null),
                            v -> TileGrid.tile("Readonly " + v, Label.label(v)),
                            s.disabled)
                        .key("readonly")))
        .provide(Theme.CURRENT, s -> theme)
        .provide(Texts.CURRENT, s -> new GermanTexts());
    app.textRendering(TextRendering.LINUX);

    // Tab lands on initially selected item B (index 1); End scrolls item H into view.
    Script.run("""
        size 320 260 scale 2
        frame
        key Tab
        frame
        """, app, out.resolve("fixed"));
    assertEquals("item-B", app.focused().key());
    assertTrue(dumpLine(app, "grid").contains("role=listbox label=\"Choices\""));
    String readonlyLine = dumpLine(app, "readonly");
    assertTrue(
        readonlyLine.contains("role=listbox label=\"Kacheln\"")
            && readonlyLine.contains(" disabled"),
        readonlyLine);

    // ArrowDown moves 2 columns (B -> D), End jumps to H and scrolls the container.
    Script.run("""
        key ArrowDown
        frame
        """, app, out.resolve("down"));
    assertEquals("item-D", app.focused().key());

    Script.run("""
        key End
        frame
        key Enter
        frame
        """, app, out.resolve("end"));
    assertEquals("item-H", app.focused().key());
    assertEquals("H", state.chosen);
    El grid = find(app, "grid");
    assertTrue(grid.scrollY() > 0, "bounded grid should scroll focused tile into view");
    assertTrue(y(app, app.focused()) + app.focused().height() <= y(app, grid) + grid.height());

    // Pressing disabled grid does nothing.
    Script.run("press label=\"Readonly A\" in #readonly\nframe\n", app, out.resolve("disabled"));
    assertEquals("H", state.chosen);
  }

  @Test
  void wrappingStrideFollowsLaidOutRowsAndReflowRevealsFocusedTile() throws IOException {
    // Case 1: tileWidth(16) is smaller than border + padding (20 px in Theme.DARK), so in a 120 px
    // grid (112 px inner width) 4 tiles fit per row instead of floor((112+8)/(16+8)) = 5.
    final class NarrowState {
      int selected = 0;
      final TileGrid.State grid = new TileGrid.State();
    }
    NarrowState narrow = new NarrowState();
    Theme theme = Theme.DARK;
    App<NarrowState> narrowApp = new App<>(
            narrow,
            s -> col()
                .wFull()
                .hFull()
                .fill(theme.surface().window())
                .child(TileGrid.tileGrid(
                        tiles(8),
                        s.selected,
                        s.grid,
                        i -> s.selected = i,
                        TileGrid.options().tileWidth(16))
                    .key("grid")
                    .wFull()))
        .provide(Theme.CURRENT, s -> theme);
    narrowApp.textRendering(TextRendering.LINUX);

    Script.run("""
        size 120 200 scale 2
        frame
        key Tab
        frame
        key ArrowDown
        frame
        """, narrowApp, out.resolve("small-tile-down"));
    assertEquals("tile-4", narrowApp.focused().key());
    El tile0 = find(narrowApp, "tile-0");
    El tile4 = find(narrowApp, "tile-4");
    assertEquals(x(narrowApp, tile0), x(narrowApp, tile4));
    assertTrue(y(narrowApp, tile4) > y(narrowApp, tile0));

    Script.run("""
        key ArrowUp
        frame
        """, narrowApp, out.resolve("small-tile-up"));
    assertEquals("tile-0", narrowApp.focused().key());

    // Case 4: narrowing a bounded grid pushes the focused last tile below the viewport; pressing
    // End again (or ArrowDown at the bottom edge) scrolls it back into view.
    final class ReflowState {
      int selected = 0;
      final TileGrid.State grid = new TileGrid.State();
    }
    ReflowState reflow = new ReflowState();
    List<TileGrid.Tile> tall = new ArrayList<>();
    for (int i = 0; i < 8; i++) {
      tall.add(TileGrid.tile("Tile " + i, col().h(32).child(Label.label("Tile " + i))));
    }
    App<ReflowState> reflowApp = new App<>(
            reflow,
            s -> col()
                .wFull()
                .hFull()
                .fill(theme.surface().window())
                .child(TileGrid.tileGrid(
                        tall,
                        s.selected,
                        s.grid,
                        i -> s.selected = i,
                        TileGrid.options().tileWidth(80))
                    .key("grid")
                    .wFull()
                    .h(120)))
        .provide(Theme.CURRENT, s -> theme);
    reflowApp.textRendering(TextRendering.LINUX);

    // Wide (360 px): 4 columns, 2 rows, fits in 120 px without scrolling; End focuses tile-7.
    Script.run("""
        size 360 200 scale 2
        frame
        key Tab
        frame
        key End
        frame
        size 120 200 scale 2
        frame
        """, reflowApp, out.resolve("reflow-out"));
    assertEquals("tile-7", reflowApp.focused().key());
    El grid = find(reflowApp, "grid");
    assertTrue(
        y(reflowApp, reflowApp.focused()) + reflowApp.focused().height()
            > y(reflowApp, grid) + grid.height(),
        "narrowing should push the focused last tile below the viewport");

    Script.run("""
        key End
        frame
        """, reflowApp, out.resolve("reflow-end"));
    assertEquals("tile-7", reflowApp.focused().key());
    grid = find(reflowApp, "grid");
    assertTrue(grid.scrollY() > 0, "End on already-focused tile should scroll it back into view");
    assertTrue(y(reflowApp, reflowApp.focused()) + reflowApp.focused().height()
        <= y(reflowApp, grid) + grid.height());

    // Widen back so scroll returns to 0, narrow again, and confirm ArrowDown at the edge reveals it
    // too.
    Script.run("""
        size 360 200 scale 2
        frame
        size 120 200 scale 2
        frame
        key ArrowDown
        frame
        """, reflowApp, out.resolve("reflow-down"));
    assertEquals("tile-7", reflowApp.focused().key());
    grid = find(reflowApp, "grid");
    assertTrue(grid.scrollY() > 0, "ArrowDown at bottom edge should scroll tile back into view");
    assertTrue(y(reflowApp, reflowApp.focused()) + reflowApp.focused().height()
        <= y(reflowApp, grid) + grid.height());
  }

  @Test
  void fixedColumnsWrapWhenNarrowAndKeepFocusAcrossRowChanges() throws IOException {
    // Case 2: columns(6) in a 144.5 px wide grid (fractional, as layout rounds the measured width)
    // wraps to fewer columns so no tile is clipped, and
    // End focuses a fully visible tile.
    final class NarrowFixedState {
      int selected = 0;
      final TileGrid.State grid = new TileGrid.State();
    }
    NarrowFixedState narrowFixed = new NarrowFixedState();
    Theme theme = Theme.DARK;
    App<NarrowFixedState> narrowApp = new App<>(
            narrowFixed,
            s -> col()
                .wFull()
                .hFull()
                .fill(theme.surface().window())
                .child(TileGrid.tileGrid(
                        tiles(8),
                        s.selected,
                        s.grid,
                        i -> s.selected = i,
                        TileGrid.options().columns(6))
                    .key("grid")
                    .wFull()))
        .provide(Theme.CURRENT, s -> theme);
    narrowApp.textRendering(TextRendering.LINUX);

    Script.run("""
        size 144.5 260 scale 2
        frame
        key Tab
        frame
        key End
        frame
        """, narrowApp, out.resolve("narrow-fixed"));
    El grid = find(narrowApp, "grid");
    float gridLeft = x(narrowApp, grid);
    float gridRight = gridLeft + grid.width();
    float gridTop = y(narrowApp, grid);
    float gridBottom = gridTop + grid.height();
    for (int i = 0; i < 8; i++) {
      El tile = find(narrowApp, "tile-" + i);
      assertTrue(
          x(narrowApp, tile) >= gridLeft && x(narrowApp, tile) + tile.width() <= gridRight,
          "tile-" + i + " should not be clipped horizontally");
    }
    assertTrue(
        y(narrowApp, find(narrowApp, "tile-5")) > y(narrowApp, find(narrowApp, "tile-0")),
        "6 columns at 144.5 px should wrap before tile-5");
    assertEquals("tile-7", narrowApp.focused().key());
    El focused = narrowApp.focused();
    assertTrue(
        x(narrowApp, focused) >= gridLeft
            && x(narrowApp, focused) + focused.width() <= gridRight
            && y(narrowApp, focused) >= gridTop
            && y(narrowApp, focused) + focused.height() <= gridBottom,
        "End should focus a tile that is fully visible");

    // ArrowUp steps by the wrapped 5-column stride from tile-7 to tile-2 directly above it.
    Script.run("""
        key ArrowUp
        frame
        """, narrowApp, out.resolve("narrow-fixed-up"));
    assertEquals("tile-2", narrowApp.focused().key());
    assertEquals(x(narrowApp, find(narrowApp, "tile-7")), x(narrowApp, find(narrowApp, "tile-2")));

    // Case 3: in fixed-column mode, inserting a tile before a keyed focused tile moves it to the
    // next row without losing focus, and Enter selects that tile rather than a neighbor.
    final class InsertState {
      final List<String> items = new ArrayList<>(List.of("A", "B", "C", "D"));
      String chosen = "A";
      final TileGrid.State grid = new TileGrid.State();
    }
    InsertState insert = new InsertState();
    App<InsertState> insertApp = new App<>(
            insert,
            s -> col()
                .wFull()
                .hFull()
                .fill(theme.surface().window())
                .child(TileGrid.tileGrid(
                        s.items,
                        s.chosen,
                        v -> TileGrid.tile("Item " + v, Label.label(v)).key("item-" + v),
                        s.grid,
                        v -> s.chosen = v,
                        TileGrid.options().columns(2))
                    .key("grid")
                    .wFull()))
        .provide(Theme.CURRENT, s -> theme);
    insertApp.textRendering(TextRendering.LINUX);

    Script.run("""
        size 300 220 scale 2
        frame
        key Tab
        frame
        key ArrowRight
        frame
        """, insertApp, out.resolve("insert-before"));
    assertEquals("item-B", insertApp.focused().key());
    float yBefore = y(insertApp, find(insertApp, "item-B"));

    insert.items.addFirst("Z");
    insertApp.invalidate();
    Script.run("""
        frame
        """, insertApp, out.resolve("insert-after"));
    assertEquals("item-B", insertApp.focused().key());
    assertTrue(
        y(insertApp, find(insertApp, "item-B")) > yBefore,
        "inserting before item-B should move it to the next row");

    Script.run("""
        key Enter
        frame
        """, insertApp, out.resolve("insert-enter"));
    assertEquals("B", insert.chosen);
  }

  @Test
  void rejectsInvalidOptions() {
    assertThrows(IllegalArgumentException.class, () -> TileGrid.options().tileWidth(0));
    assertThrows(IllegalArgumentException.class, () -> TileGrid.options().tileWidth(-10));
    assertThrows(IllegalArgumentException.class, () -> TileGrid.options().tileWidth(Float.NaN));
    assertThrows(IllegalArgumentException.class, () -> TileGrid.options().columns(0));
    assertThrows(IllegalArgumentException.class, () -> TileGrid.options().columns(-2));
  }
}
