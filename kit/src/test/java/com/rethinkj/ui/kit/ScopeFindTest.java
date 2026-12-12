package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.testing.Elements.bounds;
import static com.rethinkj.ui.testing.Elements.find;
import static com.rethinkj.ui.testing.Elements.findInOverlays;
import static com.rethinkj.ui.testing.Elements.require;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Find follows matches in read-only fields even when their rows or columns leave the viewport. */
class ScopeFindTest implements NeedsText {
  @TempDir
  Path out;

  private App<Find.State> app;

  private void start(Supplier<El> view) {
    app = new App<>(new Find.State(), ignored -> view.get())
        .provide(Theme.CURRENT, ignored -> Theme.DARK);
    app.textRendering(TextRendering.LINUX);
  }

  private void run(String script) throws IOException {
    Script.run(script, app, out);
  }

  private static El readOnly(String value) {
    Theme.TextStyle body = Theme.CURRENT.get().prose().body();
    return El.text(value).editable(null).readOnly().font(body.font().get()).fontSize(body.size());
  }

  private El search(El scope) {
    return Find.find(app, scope.selectionScope(), app.state());
  }

  private static El page(El content) {
    return col().wFull().hFull().fill(Theme.CURRENT.get().surface().panel()).child(content);
  }

  private void assertCount(String expected) {
    El count = findInOverlays(app, "count");
    assertNotNull(count, () -> app.tree().dump());
    assertEquals(expected, count.text().string());
  }

  private void assertBelowBar(float matchY) {
    float bottom = bounds(app, findInOverlays(app, "find")).bottom();
    assertTrue(
        matchY >= bottom,
        () -> "Match at " + matchY + " behind bar ending at " + bottom + "\n"
            + app.tree().dump());
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void findRevealsTheFirstRowBelowTheBarEvenInsideAnotherList(boolean nested) throws IOException {
    start(() -> {
      if (!nested) {
        return page(firstRowScope());
      }
      return page(col()
          .key("outer")
          .wFull()
          .hFull()
          .scrollbars(Theme.CURRENT.get().scrollbars())
          .rows(
              5,
              180,
              row -> row == 0
                  ? col().wFull().h(180).child(firstRowScope())
                  : col().h(180).child(El.text("Outer row " + row))));
    });
    run("""
        size 440 200 scale 2
        frame
        press text="Leading words on the first row ending with needle" at left+20
        frame
        key F control
        frame
        type "needle"
        frame""");
    assertBelowBar(bounds(app, find(app, "row0")).y());
    run("key Escape\nframe");
    assertEquals(
        0, require(app.tree(), "list").scrollY(), "closing Find removes the space above row 0");
  }

  private El firstRowScope() {
    Theme theme = Theme.CURRENT.get();
    El list = col()
        .key("list")
        .wFull()
        .grow(1)
        .minSize(0, 0)
        .padding(theme.space().m())
        .scrollbars(theme.scrollbars())
        .rows(30, 24, row -> {
          String text = switch (row) {
            case 0 -> "Leading words on the first row ending with needle";
            case 20 -> "Later row with needle here";
            default -> "Filler row " + row;
          };
          return col().child(readOnly(text).key("row" + row));
        });
    return search(col().wFull().grow(1).minSize(0, 0).child(list));
  }

  private El scrolled(El scope) {
    return col()
        .key("outer")
        .wFull()
        .hFull()
        .scroll()
        .child(El.el().h(120).shrink(0))
        .child(search(scope))
        .child(El.el().h(300).shrink(0));
  }

  /** Scroll the small scope 24 pixels past the top, then move to the second match. */
  private void stepInScrolledScope(String target) throws IOException {
    run("""
        size 300 220 scale 2
        frame
        press %s
        frame
        key F control
        frame
        type "needle"
        frame
        wheel #outer 0 144
        frame
        key Enter
        frame""".formatted(target));
  }

  @Test
  void aTinyListKeepsItsMatchBelowTheBarWhenTheOuterAreaMoves() throws IOException {
    start(() -> scrolled(col()
        .key("list")
        .wFull()
        .h(54)
        .shrink(0)
        .scrollbars(Theme.CURRENT.get().scrollbars())
        .rows(30, 24, row -> {
          String text = switch (row) {
            case 0 -> "another needle";
            case 1 -> "A row on the right ends with needle";
            default -> "Filler " + row;
          };
          return col().child(readOnly(text).key("row" + row));
        })));
    stepInScrolledScope("#row0 at left+5");
    assertBelowBar(bounds(app, find(app, "row1")).y());
  }

  @Test
  void aShortMultilineFieldAndItsOuterAreaScrollTogetherInBothDirections() throws IOException {
    StringBuilder lines = new StringBuilder("another needle\n");
    for (int i = 1; i < 25; i++) {
      lines
          .append(i == 15 ? "A line on the right ends with needle" : "Filler line " + i)
          .append('\n');
    }
    start(() -> {
      Theme theme = Theme.CURRENT.get();
      El field = readOnly(lines.toString())
          .key("field")
          .multiline()
          .wFull()
          .grow(1)
          .minSize(0, 0)
          .padding(4, 8, 4, 8)
          .border(1, theme.border().control())
          .scrollbars(theme.scrollbars());
      return scrolled(col().key("scope").wFull().h(60).shrink(0).child(field));
    });
    stepInScrolledScope("#field at left+10,top+10");
    assertSelectionBelowBar();
    run("wheel #outer 0 144\nframe\nkey Enter shift\nframe");
    assertSelectionBelowBar();
  }

  private void assertSelectionBelowBar() {
    El field = require(app.tree(), "field");
    assertFalse(field.text().selection().isEmpty(), () -> app.tree().dump());
    float textTop = bounds(app, field).y() + field.border(Side.TOP) + field.padding(Side.TOP);
    assertBelowBar(
        textTop + field.text().selection().getFirst().y() / field.text().scale());
  }

  @Test
  void findScrollsVerticallyAndSidewaysToUnbuiltCells() throws IOException {
    start(() -> page(search(El.row()
        .key("area")
        .scrollBoth()
        .w(360)
        .h(160)
        .child(col()
            .w(1000)
            .h(160)
            .child(col().key("list").grow(1).minSize(0, 0).rows(30, 24, ScopeFindTest::cells))))));
    run("""
        size 480 200 scale 2
        frame
        press #cell-1-0 at left+5
        frame
        key F control
        frame
        type "needle"
        frame""");
    assertCount("1 of 2");
    assertNull(find(app, "cell-20-8"), "row 20 column 8 is not built yet");

    run("key Enter\nframe");
    assertCount("2 of 2");
    El area = require(app.tree(), "area");
    assertTrue(area.scrollX() > 0);
    El target = require(app.tree(), "cell-20-8");
    assertFalse(target.text().selection().isEmpty());
    assertTrue(target.dump().contains("underline 6-12"), target::dump);
    var viewport = bounds(app, area);
    var cell = bounds(app, target);
    assertTrue(
        cell.x() >= viewport.x() && cell.right() <= viewport.right(),
        () -> app.tree().dump());

    run("key Escape\nframe\nclipboard \"stale\"\nkey C control\nframe");
    assertEquals("needle", app.clipboard().read());
    assertNull(find(app, "cell-1-0"), "row 1 column 0 left the built span");
    run("key F3\nframe\nclipboard \"stale\"\nkey C control\nframe");
    assertFalse(require(app.tree(), "cell-1-0").text().selection().isEmpty());
    assertEquals("needle", app.clipboard().read());
    assertEquals(0, require(app.tree(), "area").scrollX(), 0.5);
  }

  private static El cells(int index, float from, float to) {
    El row = El.row().key("row-" + index);
    for (int column = 0; column < 10; column++) {
      int left = column * 100;
      if (left + 100 <= from || left >= to) {
        continue;
      }
      if (row.children().isEmpty()) {
        row.padding(0, 0, 0, left);
      }
      boolean match = index == 1 && column == 0 || index == 20 && column == 8;
      String label = "R" + index + "C" + column + (match ? " needle" : " filler");
      row.child(readOnly(label)
          .multiline()
          .fitLines()
          .key("cell-" + index + "-" + column)
          .w(100)
          .h(24));
    }
    return row;
  }

  @Test
  void theNextMatchSurvivesAnEmptyFieldAtTheRememberedPosition() throws IOException {
    String[] fields = {"needle", "needle", "needle"};
    start(() -> {
      El scope = col().key("scope").wFull().grow(1).minSize(0, 0).gap(4);
      for (int i = 0; i < fields.length; i++) {
        scope.child(readOnly(fields[i]).key("f" + i));
      }
      return page(search(scope));
    });
    run("""
        size 480 200 scale 2
        frame
        press #f0 at left+5
        frame
        key F control
        frame
        type "needle"
        frame
        advance 1
        frame
        press #find-field at left+20
        frame""");
    assertCount("1 of 3");
    assertTrue(require(app.tree(), "f0").text().selection().isEmpty());

    fields[0] = "";
    app.invalidate();
    run("frame");
    assertCount("2 results");

    // The second field now starts at offset zero. Enter must visit it before the third.
    run("key Enter\nframe");
    assertCount("1 of 2");
    assertFalse(require(app.tree(), "f1").text().selection().isEmpty());
    assertTrue(require(app.tree(), "f2").text().selection().isEmpty());
  }
}
