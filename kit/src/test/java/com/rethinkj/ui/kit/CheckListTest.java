package com.rethinkj.ui.kit;

import static com.rethinkj.ui.kit.Workbench.dumpLine;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CheckListTest {

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  private static final class State {
    final CheckList.State list = new CheckList.State();
    Set<Integer> selected = Set.of(1, 2, 5);
  }

  @Test
  void selectAllChangesOnlyEnabledMatchesAndKeepsTheTotal() throws IOException {
    State state = new State();
    App<State> app = new App<>(
            state,
            s -> CheckList.checkList(
                List.of(1, 2, 3, 4, 5, 1),
                s.selected,
                s.list,
                next -> s.selected = next,
                CheckList.<Integer>options()
                    .text(i -> i == 5 ? "Table" : "View " + i)
                    .disabled(i -> i == 2 || i == 4)
                    .search("Suchen")))
        .provide(Texts.CURRENT, _ -> new GermanTexts());
    Script.run("size 200 240\nframe\nfocus #search\ntype \" VIEW \"\nframe", app, out);
    assertTrue(dumpLine(app, "all").contains("checked=mixed"));
    assertTrue(dumpLine(app, "all").contains("Alle Treffer"));
    assertTrue(dumpLine(app, "count").contains("3 von 5"));
    Script.run("press #all\nframe", app, out);
    assertEquals(Set.of(1, 2, 3, 5), state.selected);
    assertFalse(dumpLine(app, "all").contains("checked=mixed"));
    Script.run("press #all\nframe", app, out);
    assertEquals(Set.of(2, 5), state.selected);
    assertTrue(dumpLine(app, "all").contains("checked=false"));
    Script.run("type \"none\"\nframe", app, out);
    assertTrue(dumpLine(app, "all").contains("disabled"));
    assertTrue(dumpLine(app, "empty").contains(new GermanTexts().noResults()));
    Script.run("key Escape\nframe", app, out);
    assertEquals("", state.list.text());
    assertTrue(dumpLine(app, "count").contains("2 von 5"));
  }

  @Test
  void keysReachDistantRowsAndSkipDisabledOnes() throws IOException {
    State state = new State();
    List<Integer> values = IntStream.range(0, 1000).boxed().toList();
    App<State> app = new App<>(
        state,
        s -> El.col()
            .wFull()
            .hFull()
            .child(CheckList.checkList(
                values,
                s.selected,
                s.list,
                next -> s.selected = next,
                CheckList.<Integer>options().disabled(i -> i == 1 || i == 999))));
    Script.run("size 220 160\nframe", app, out);
    assertNull(dumpLine(app, "item-998"));
    Script.run("focus #item-0\nkey ArrowDown\nframe", app, out);
    assertEquals("item-2", app.focused().key());
    Script.run("key End\nframe", app, out);
    assertEquals("item-998", app.focused().key());
    Script.run("key Space\nframe\nkey Home\nframe", app, out);
    assertTrue(state.selected.contains(998));
    assertEquals("item-0", app.focused().key());
    Script.run("press #all\nframe", app, out);
    assertEquals(999, state.selected.size());
    assertFalse(state.selected.contains(999));
  }
}
