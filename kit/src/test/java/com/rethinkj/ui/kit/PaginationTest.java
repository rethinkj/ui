package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.testing.Elements.bounds;
import static com.rethinkj.ui.testing.Elements.find;
import static com.rethinkj.ui.testing.Elements.labeled;
import static com.rethinkj.ui.testing.Elements.require;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PaginationTest {

  @TempDir
  Path out;

  private final Pagination.State picker = new Pagination.State();
  private final List<Integer> requests = new ArrayList<>();
  private int page = 1;
  private int count = 12;
  private boolean enabled = true;
  private Pagination.Variant variant = Pagination.Variant.PLAIN;
  private App<PaginationTest> app;

  @BeforeEach
  void setup() {
    NeedsText.assumeLoaded();
    app = new App<>(
        this,
        state -> col()
            .wFull()
            .hFull()
            .child(Pagination.pagination(
                page, count, picker, enabled ? this::request : null, variant)));
    app.textRendering(TextRendering.LINUX);
  }

  private void request(int number) {
    requests.add(number);
    page = number;
  }

  private void run(String steps) throws IOException {
    Script.run(steps + "\nframe", app, out);
  }

  @Test
  void oneTabStopStepsWithoutWrappingAndPicksOnlyOnConfirmation() throws IOException {
    run("""
        size 300 340
        frame
        press label="Previous page"
        key Tab
        key ArrowLeft
        key ArrowRight
        frame
        key End
        frame
        key ArrowRight
        key Enter
        frame
        key ArrowUp
        frame
        key Enter
        """);
    assertEquals(List.of(2, 12, 11), requests, app.tree().dump());
    assertEquals("page", app.focused().key());
    run("""
        key Home
        frame
        press label="Next page"
        frame
        press #page
        frame
        advance 0.3
        frame
        press role=option label="6"
        frame
        press label="Previous page"
        """);
    assertEquals(List.of(2, 12, 11, 1, 2, 6, 5), requests, app.tree().dump());
  }

  @Test
  void aNarrowBarCanJumpAcrossBillionsOfPages() throws IOException {
    count = Integer.MAX_VALUE;
    app.provide(Texts.CURRENT, state -> new GermanTexts());
    run("size 420 260\nframe\nsize 172 260");
    El next = labeled(app, "Nächste Seite");
    assertTrue(bounds(app, next).right() <= 172, app.tree().dump());
    run("""
        key Tab
        key Space
        frame
        type "2147483648"
        frame
        key Enter
        """);
    assertTrue(app.tree().dump().contains("invalid"), app.tree().dump());
    assertTrue(app.focused().width() < 172, app.tree().dump());
    assertTrue(requests.isEmpty());
    run("""
        key A control
        type "2147483647"
        frame
        key Enter
        frame
        key ArrowRight
        frame
        key Enter
        """);
    assertEquals(List.of(Integer.MAX_VALUE), requests, app.tree().dump());
    assertTrue(app.tree().dump().contains("label=\"2147483647\""), app.tree().dump());
    run("key Escape");
    run("press label=\"Vorherige Seite\"");
    assertEquals(Integer.MAX_VALUE - 1, page);
  }

  @Test
  void fewerResultsClampThePageAndCloseAnUnavailablePicker() throws IOException {
    variant = Pagination.Variant.PROGRESS;
    page = 20;
    run("size 300 300\nframe\npress label=\"Next page\"\npress #page");
    assertTrue(app.tree().dump().contains("Page 12 of 12"));
    float width = require(app.tree(), "page").width() - 2 * Theme.DARK.size().stroke();
    assertEquals(width, require(app.tree(), "progress").width(), 1);
    for (int pages : new int[] {1, 0, 3}) {
      count = pages;
      enabled = pages != 3;
      app.invalidate();
      run("frame\npress #page\npress label=\"Previous page\"\nkey Tab");
      String tree = app.tree().dump();
      assertFalse(tree.contains("role=listbox"), tree);
      assertNull(find(app, "progress"), tree);
      assertTrue(tree.contains(pages == 0 ? "No results" : "Page " + pages + " of " + pages), tree);
      assertNull(app.focused(), tree);
    }
    assertTrue(requests.isEmpty());
  }
}
