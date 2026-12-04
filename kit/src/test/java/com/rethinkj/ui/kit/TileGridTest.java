package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.kit.Workbench.dumpLine;
import static com.rethinkj.ui.kit.Workbench.find;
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
  void rejectsInvalidOptions() {
    assertThrows(IllegalArgumentException.class, () -> TileGrid.options().tileWidth(0));
    assertThrows(IllegalArgumentException.class, () -> TileGrid.options().tileWidth(-10));
    assertThrows(IllegalArgumentException.class, () -> TileGrid.options().tileWidth(Float.NaN));
    assertThrows(IllegalArgumentException.class, () -> TileGrid.options().columns(0));
    assertThrows(IllegalArgumentException.class, () -> TileGrid.options().columns(-2));
  }
}
