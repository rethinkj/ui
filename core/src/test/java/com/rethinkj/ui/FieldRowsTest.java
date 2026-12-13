package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.Fields.key;
import static com.rethinkj.ui.Fields.type;
import static com.rethinkj.ui.testing.Elements.bounds;
import static com.rethinkj.ui.testing.Elements.dumpLine;
import static com.rethinkj.ui.testing.Elements.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.Examples.Names;
import com.rethinkj.ui.testing.Elements.Bounds;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Text fields in the rows of virtual lists and in scroll areas, where both lines of work meet. */
class FieldRowsTest {

  @BeforeEach
  void needsText() {
    TextLibraries.assumeLoaded();
  }

  /** {@link Examples#fieldRows} at 280 by 200: the filter, and rows 0 to 7 exist. */
  private static App<Names> start() {
    App<Names> app = new App<>(new Names(), Examples::fieldRows);
    app.textRendering(TextRendering.LINUX);
    app.resize(280, 200, 1);
    app.frame();
    return app;
  }

  private static El list(App<?> app) {
    return find(app, "rows");
  }

  /** Presses the middle of the element with this key. */
  private static void press(App<?> app, String key) {
    Bounds box = bounds(app, find(app, key));
    Fields.press(app, box.x() + box.width() / 2, box.y() + box.height() / 2, 1, 0);
  }

  private static void scrollToRow(App<?> app, int row) {
    app.scrollToRow(list(app), row);
    app.frame();
  }

  private static void assertLineEnd(App<?> app, String key, String suffix) {
    String line = dumpLine(app, key);
    assertNotNull(line, key);
    assertTrue(line.endsWith(suffix), line);
  }

  @Test
  void typingInAFieldOfARowEditsThatRowAndTheDumpShowsIt() {
    App<Names> app = start();
    press(app, "name-1");
    assertSame(find(app, "name-1"), app.focused());
    key(app, "Home");
    type(app, "old_");
    assertEquals("old_addresses", app.state().name(1));
    assertEquals(1, app.state().edited.size(), "the other rows are as they were");
    assertEquals(
        "text #name-1 role=textbox label=\"Name of row 1\" \"old_addresses\" 60,80"
            + " 200x24 focused caret 4",
        dumpLine(app, "name-1"));
    assertLineEnd(app, "rows", " rows 0-7/1000");

    key(app, "Z", Key.CONTROL);
    assertEquals("addresses", app.state().name(1), "the field's history survived the rebuilds");
  }

  @Test
  void aFocusedFieldKeepsItsEditingStateWhileItsRowIsOutAndOthersDropTheirs() {
    App<Names> app = start();
    press(app, "name-0");
    type(app, "_x");
    press(app, "name-2");
    key(app, "Home");
    key(app, "ArrowRight", Key.SHIFT);
    key(app, "ArrowRight", Key.SHIFT);
    Editor zero = find(app, "name-0").editor();
    Editor two = find(app, "name-2").editor();
    assertEquals(2, two.caret());
    assertEquals(0, two.anchor());

    scrollToRow(app, 500);
    assertNull(app.focused(), "the focused row does not exist now");
    assertNull(find(app, "name-2"));
    assertFalse(app.tree().dump().contains("focused"));

    scrollToRow(app, 0);
    El field = find(app, "name-2");
    assertSame(field, app.focused(), "the focus came back with the row");
    assertSame(two, field.editor(), "and with it the field's editor");
    assertLineEnd(app, "name-2", " focused caret 2 anchor 0");
    assertNotSame(
        zero,
        find(app, "name-0").editor(),
        "an unfocused field's state went with its row, as everything else the app keeps of it");
    assertNotNull(field.text().caret(), "the caret shows at once");

    type(app, "AU");
    assertEquals("AUdit_log", app.state().name(2), "typing replaces the selection it had");

    scrollToRow(app, 500);
    assertNull(app.focused());
    type(app, "-");
    assertSame(find(app, "name-2"), app.focused(), "text brings the field's row back");
    assertEquals("AU-dit_log", app.state().name(2), "and goes in at its caret");
    scrollToRow(app, 500);
    key(app, "Backspace");
    assertEquals("AUdit_log", app.state().name(2), "as Backspace does");
    assertSame(find(app, "name-2"), app.focused());
  }

  @Test
  void aFocusedFieldInRowsTheListBuildsAnewShowsItsCaretAndSelectionAtOnce() {
    // Rows that are fields, without looks, so that scrolling builds rows without the view.
    int[] views = {0};
    App<Names> app = new App<>(new Names(), n -> {
      views[0]++;
      return col()
          .key("rows")
          .wFull()
          .hFull()
          .rows(
              1000,
              32,
              i -> El.text(n.name(i))
                  .editable(s -> n.edited.put(i, s))
                  .key("name-" + i)
                  .padding(0, 4));
    });
    app.textRendering(TextRendering.LINUX);
    app.resize(280, 200, 1);
    app.frame();
    press(app, "name-3");
    key(app, "Home");
    key(app, "ArrowRight", Key.SHIFT | Key.CONTROL);
    El before = find(app, "name-3");
    assertEquals(1, before.text().selection().size());
    int built = views[0];

    app.wheel(140, 100, 0, 130); // the list needs row 10, which it lacks, and keeps row 3
    assertTrue(app.frame());
    El field = find(app, "name-3");
    assertNotSame(before, field, "the list built its rows anew");
    assertEquals(built, views[0], "without the view");
    assertSame(field, app.focused());
    assertLineEnd(app, "name-3", " focused caret 5 anchor 0");
    assertNotNull(field.text().caret(), "the new element shows the caret");
    assertEquals(before.text().selection(), field.text().selection(), "and the selection");
  }

  @Test
  void aCompositionEndsWhenItsRowScrollsOut() {
    App<Names> app = start();
    press(app, "name-3");
    app.textComposition("ni", -1);
    app.frame();
    assertLineEnd(app, "name-3", " focused caret 5 composing \"ni\"");

    scrollToRow(app, 300);
    scrollToRow(app, 0);
    assertLineEnd(app, "name-3", " focused caret 5");
    assertEquals("carts", app.state().name(3), "the composition was not committed");
  }

  @Test
  void tabEntersAFieldInARowSelectingItsTextAndComesBackToIt() {
    App<Names> app = start();
    press(app, "filter");
    key(app, "Tab");
    assertSame(find(app, "name-0"), app.focused());
    assertLineEnd(app, "name-0", " focused caret 8 anchor 0");

    key(app, "Tab", Key.SHIFT);
    assertSame(find(app, "filter"), app.focused());
    scrollToRow(app, 600);
    assertNull(find(app, "name-0"));
    key(app, "Tab");
    assertSame(find(app, "name-0"), app.focused(), "where the focus was in the list");
    assertEquals(0, list(app).scrollY(), "its row scrolled back into view");
    assertLineEnd(app, "name-0", " focused caret 8 anchor 0");
  }

  @Test
  void tabSkipsUnbuiltLineEndsStopAndPassiveRowsStayUnasked() {
    for (boolean reverse : new boolean[] {false, true}) {
      List<Integer> passiveCalls = new ArrayList<>();
      App<Object> app = new App<>(
          new Object(),
          ignored -> col()
              .size(280, 240)
              .children(
                  El.el().key("before").h(20).w(280).focusable(),
                  El.el().key("rows").h(200).w(280).rows(100, 28, i -> {
                    if (i == 50) {
                      return El.el()
                          .key("row50")
                          .h(28)
                          .child(El.text("hinted")
                              .editable(s -> {})
                              .multiline()
                              .w(280)
                              .h(28)
                              .readOnly()
                              .skipTab()
                              .lineEnds(line -> null)
                              .lineEndsTabStop());
                    } else if (i == 20) {
                      return El.el()
                          .key("row20")
                          .h(28)
                          .child(El.text("passive")
                              .editable(s -> {})
                              .multiline()
                              .w(280)
                              .h(28)
                              .readOnly()
                              .skipTab()
                              .lineEnds(line -> {
                                passiveCalls.add(line);
                                return null;
                              }));
                    } else {
                      return El.el().key("row" + i).h(28);
                    }
                  }),
                  El.el().key("after").h(20).w(280).focusable()));
      app.textRendering(TextRendering.LINUX);
      app.resize(280, 240, 1);
      app.frame();
      scrollToRow(app, reverse ? 99 : 0);
      assertNull(find(app, "row50"), "row50 should be unbuilt before Tab");
      app.focus(find(app, reverse ? "after" : "before"));
      app.frame();
      key(app, "Tab", reverse ? Key.SHIFT : 0);
      assertSame(
          find(app, reverse ? "before" : "after"),
          app.focused(),
          "Focus should skip row50 and land on outer element");
      assertTrue(passiveCalls.isEmpty(), "LineEnds of passive row20 should not be called");
    }
  }

  @Test
  void tabPassesThroughFoldedAndOffscreenLineEndsStops() {
    for (boolean reverse : new boolean[] {false, true}) {
      List<Integer> asked = new ArrayList<>();
      App<Object> app = new App<>(
          new Object(),
          ignored -> col()
              .size(280, 240)
              .children(
                  El.el().key("before").h(20).w(280).focusable(),
                  El.el().key("rows").h(200).w(280).rows(100, 28, i -> {
                    if (i == 50) {
                      return El.el()
                          .key("row50")
                          .h(28)
                          .child(El.text("line\n".repeat(9999) + "last")
                              .editable(s -> {})
                              .multiline()
                              .w(280)
                              .h(28)
                              .readOnly()
                              .skipTab()
                              .folds(List.of(new El.Fold(1, 9000)), f -> {})
                              .lineEnds(line -> {
                                asked.add(line);
                                if (line == 500 || line == 9999) {
                                  return List.of(El.text("stop").focusable());
                                }
                                return null;
                              })
                              .lineEndsTabStop());
                    } else {
                      return El.el().key("row" + i).h(28);
                    }
                  }),
                  El.el().key("after").h(20).w(280).focusable()));
      app.textRendering(TextRendering.LINUX);
      app.resize(280, 240, 1);
      app.frame();
      scrollToRow(app, reverse ? 99 : 0);
      assertNull(find(app, "row50"), "row50 should be unbuilt before Tab");
      app.focus(find(app, reverse ? "after" : "before"));
      app.frame();
      key(app, "Tab", reverse ? Key.SHIFT : 0);
      assertSame(find(app, reverse ? "before" : "after"), app.focused(), "Focus should skip row50");
      assertFalse(asked.isEmpty(), "the hinted row was actually laid out");
      assertFalse(asked.contains(500), "Should not ask for folded line 500");
      assertFalse(asked.contains(9999), "Should not ask for offscreen line 9999");
      assertTrue(asked.size() < 100, "Only a few visible lines should be asked, not all");
    }
  }
}
