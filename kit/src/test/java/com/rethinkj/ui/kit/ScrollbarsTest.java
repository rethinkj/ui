package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A list with the theme's scrollbars, {@code .scrollbars(theme.scrollbars())}: stored images of its
 * thumb at rest, under the pointer and dragged.
 */
class ScrollbarsTest implements NeedsText {

  private static final String[] TABLES = {
    "accounts",
    "addresses",
    "audit_log",
    "carts",
    "categories",
    "customers",
    "deliveries",
    "discounts",
    "employees",
    "inventory"
  };

  /**
   * Forty rows of tables that a press selects, in a framed list of 216 by 176 at 12,12 in a window
   * of 240 by 200.
   */
  static El view(Theme t, int[] selected) {
    El list = col()
        .key("tables")
        .role("list")
        .label("Tables")
        .grow(1)
        .padding(t.space().s())
        .radius(t.radius().large())
        .fill(t.surface().panel())
        .border(t.size().stroke(), t.border().subtle())
        .rows(40, t.size().control(), i -> {
          int fill = i == selected[0] ? t.grid().selected() : t.surface().panel();
          El r = row()
              .key("table-" + i)
              .role("listitem")
              .label(TABLES[i % TABLES.length])
              .padding(0, t.space().m())
              .align(Style.Align.CENTER)
              .radius(t.radius().medium())
              .fill(fill)
              .onPress(() -> selected[0] = i)
              .child(Label.label(TABLES[i % TABLES.length] + "_" + i));
          return r.whenHovered(e -> e.fill(Theme.over(fill, t.surface().hover())));
        })
        .scrollbars(t.scrollbars());
    return col()
        .wFull()
        .hFull()
        .padding(t.space().l())
        .fill(t.surface().window())
        .child(list);
  }

  @Test
  void looksAsStored(@TempDir Path out) throws IOException {
    int[] selected = {1};
    App<int[]> app = new App<>(selected, state -> view(Theme.DARK, state));
    app.textRendering(TextRendering.LINUX);
    String script = Files.readString(Path.of("src/test/resources/scripts/scrollbars.txt"));
    List<Path> files = Script.run("size 240 200 scale 2\n" + script, app, out);
    Golden.assertSnaps("scrollbars-dark-2x-", files, "rest", "hovered", "dragged");
    assertEquals(1, selected[0], "a press on the bar selects no row");
  }
}
