package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A {@link FilterList}'s custom leading content and entries found on another thread. */
class FilterListTest {

  @TempDir
  Path out;

  private String run(App<?> app, String steps) throws IOException {
    Script.run(steps + "\nframe\nadvance 1\nframe\nsnap s", app, out);
    return Files.readString(out.resolve("s.tree.txt"));
  }

  @Test
  void aWideLeadingElementLeavesRoomForTheTextShortcutAndCheck() throws IOException {
    NeedsText.assumeLoaded();
    Theme t = Theme.DARK;
    FilterList.Entries entries = FilterList.Entries.of(List.of(FilterList.entry(
            "A connection with a long descriptive name", () -> {})
        .leading(() -> el().key("lead").size(3 * t.size().icon(), t.size().icon()))
        .detail("driver")
        .shortcut("F1")
        .checked(true)));
    App<FilterList.State> app = new App<>(
        new FilterList.State(),
        s -> FilterList.list(
                t, s, FilterList.shown(s, entries), 4, t.size().control(), "Connections", e -> {})
            .wFull());
    String tree = run(app, "size 460 40");
    float[] lead = StructureTest.rect(StructureTest.line(tree, "#lead "));
    float[] name = StructureTest.rect(StructureTest.line(tree, "text \"A connection"));
    float[] detail = StructureTest.rect(StructureTest.line(tree, "text \"driver\""));
    float[] shortcut = StructureTest.rect(StructureTest.line(tree, "text \"F1\""));
    float[] check = StructureTest.rect(StructureTest.line(tree, "label=\"checkmark\""));
    float[] option = StructureTest.rect(StructureTest.line(tree, "#option-0 "));
    assertEquals(3 * t.size().icon(), lead[2], tree);
    assertTrue(name[0] >= lead[0] + lead[2] + t.space().m(), tree);
    assertTrue(name[2] > 0 && name[0] + name[2] <= detail[0] - t.space().m(), tree);
    assertTrue(shortcut[0] + shortcut[2] < check[0] && shortcut[1] < option[1] + option[3], tree);
    assertTrue(check[0] + check[2] <= option[0] + option[2] - t.space().m(), tree);
  }

  @Test
  void aLongShortcutHidesWholeSoTheNameAndRowActionsStayInsideANarrowList() throws IOException {
    NeedsText.assumeLoaded();
    Theme t = Theme.DARK;
    boolean[] removed = {false};
    FilterList.Entries entries =
        FilterList.Entries.of(List.of(FilterList.entry("Open Command Palette", () -> {})
            .shortcut("Strg+Umschalt+P")
            .actions(List.of(
                new FilterList.Action(Symbol.PIN, "Pin", () -> {}),
                new FilterList.Action(Symbol.DELETE, "Remove", () -> removed[0] = true)))));
    App<FilterList.State> app = new App<>(
        new FilterList.State(),
        s -> FilterList.list(
                t, s, FilterList.shown(s, entries), 4, t.size().control(), "Commands", e -> {})
            .wFull());
    String tree = run(app, "size 200 40 scale 2\nframe\npress role=button label=\"Remove\"");
    float[] option = StructureTest.rect(StructureTest.line(tree, "#option-0 "));
    float[] name = StructureTest.rect(StructureTest.line(tree, "text \"Open Command"));
    float[] remove = StructureTest.rect(StructureTest.line(tree, "role=button label=\"Remove\""));
    float[] caps = StructureTest.rect(StructureTest.line(tree, "label=\"Strg+Umschalt+P\""));
    assertTrue(name[2] > 0, tree);
    assertTrue(remove[0] + remove[2] <= option[0] + option[2], tree);
    assertTrue(caps[1] >= option[1] + option[3], "keycaps wrapped outside the row clip\n" + tree);
    assertTrue(removed[0], tree);
  }

  @Test
  void theDetailGivesWayToTheNameAndShowsWholeOnHover() throws IOException {
    NeedsText.assumeLoaded();
    String detail = "For complex work and everyday coding";
    String roomy = run(entryApp(detail), "size 220 40");
    String tree = run(entryApp(detail), "size 180 40\nframe\nmove #option-0");
    float[] before = StructureTest.rect(StructureTest.line(roomy, "text \"Opus 5.5\""));
    float[] name = StructureTest.rect(StructureTest.line(tree, "text \"Opus 5.5\""));
    float[] wider = StructureTest.rect(StructureTest.line(roomy, "text \"" + detail + "\""));
    float[] cut = StructureTest.rect(StructureTest.line(tree, "text \"" + detail + "\""));
    assertEquals(before[2], name[2], tree);
    assertTrue(cut[2] > 0 && cut[2] < wider[2], tree);
    assertTrue(tree.contains("role=tooltip label=\"Opus 5.5 — " + detail + "\""), tree);
  }

  private static App<FilterList.State> entryApp(String detail) {
    Theme t = Theme.DARK;
    FilterList.Entries entries =
        FilterList.Entries.of(List.of(FilterList.entry("Opus 5.5", () -> {}).detail(detail)));
    return new App<>(
        new FilterList.State(),
        s -> FilterList.list(
                t, s, FilterList.shown(s, entries), 4, t.size().control(), "Models", e -> {})
            .wFull());
  }

  /** A finder that answers "two" at once and waits with every other text until it is let go. */
  static final class Finder {
    final CommandPalette.State palette = new CommandPalette.State();
    final CountDownLatch first = new CountDownLatch(1);
    final CountDownLatch last = new CountDownLatch(1);
    final CountDownLatch release = new CountDownLatch(1);
    final CountDownLatch interrupted = new CountDownLatch(2);
    App<Finder> app;

    List<FilterList.Entry> find(String text) {
      if (!text.equals("two")) {
        (text.equals("one") ? first : last).countDown();
        try {
          release.await();
        } catch (InterruptedException _) {
          interrupted.countDown();
        }
      }
      return List.of(FilterList.entry(text, () -> {}));
    }
  }

  /** More entries than {@link FilterList#PARALLEL}: scored in parts, a text that grows and a new one. */
  @Test
  void aLongListFindsTheBestMatchAsTheTextGrowsAndAnew() {
    String[] tables = {"orders", "order_items", "customers", "customer_notes", "invoices"};
    List<FilterList.Entry> entries = new ArrayList<>();
    for (int i = 0; entries.size() < 2 * FilterList.PARALLEL; i++) {
      String table = "s" + i / 50 + "." + tables[i % tables.length] + "_" + i / tables.length;
      for (String column : List.of("", ".id", ".status", ".note")) {
        entries.add(FilterList.entry(table + column, () -> {}));
      }
    }
    FilterList.Entries all = FilterList.Entries.of(entries);
    FilterList.State s = new FilterList.State();
    FilterList.shown(s, all);
    for (String typed : List.of("o", "or", "ord", "orderit")) {
      s.typed(typed, true);
      FilterList.shown(s, all);
    }
    assertEquals("s0.order_items_0", FilterList.shown(s, all).entry(0).text());
    s.typed("cnot", true);
    assertEquals("s0.customer_notes_0", FilterList.shown(s, all).entry(0).text());
  }

  @Test
  void aNewTextAndClosingTheListCancelTheSearchOnItsWay() throws Exception {
    NeedsText.assumeLoaded();
    Finder f = new Finder();
    f.app = new App<>(
        f,
        x -> col()
            .overlay(CommandPalette.palette(
                x.palette,
                List.of(),
                List.of(new CommandPalette.Source(
                    "@", "find", FilterList.Entries.background(x.app, "find", x::find))))));
    try {
      f.palette.open("@one");
      String tree = run(f.app, "size 480 320\nframe");
      assertTrue(f.first.await(5, TimeUnit.SECONDS));
      assertTrue(tree.contains("Loading…"), tree);
      tree = run(f.app, "key A control\nclipboard \"@two\"\nkey V control\nframe\nawait");
      assertEquals(List.of("two"), ComboBoxTest.options(tree), "the first one cancelled");
      run(f.app, "key A control\nclipboard \"@closed\"\nkey V control");
      assertTrue(f.last.await(5, TimeUnit.SECONDS));
      tree = run(f.app, "key Escape\nframe\nawait");
      assertFalse(f.palette.isOpen(), tree);
      assertFalse(tree.contains("role=listbox"), tree);
      assertTrue(
          f.interrupted.await(5, TimeUnit.SECONDS), "both waiting searches were interrupted");
    } finally {
      f.palette.close();
      f.release.countDown();
    }
  }

  @Test
  void filterListFiltersMovesChoosesKeepsFocusAndFocusesInPopover() throws IOException {
    NeedsText.assumeLoaded();
    FilterList.State listState = new FilterList.State();
    String[] chosen = {null};
    int[] enters = {0}; // Enter keys that reach the root, as a dialog's default button hears them
    FilterList.Entries entries = FilterList.Entries.of(List.of(
        FilterList.entry("Claude Opus", () -> chosen[0] = "Claude Opus"),
        FilterList.entry("Claude Sonnet", () -> chosen[0] = "Claude Sonnet"),
        FilterList.entry("GPT-5", () -> chosen[0] = "GPT-5")));

    App<FilterList.State> embedded = new App<>(
        listState,
        s -> col()
            .onKey(k -> k.name().equals("Enter") && ++enters[0] > 0)
            .child(FilterList.filterList(s, "Search models", entries).w(280)));
    String tree = run(embedded, """
        size 320 200
        frame
        press role=textbox label="Search models"
        frame
        type "cl"
        frame
        key ArrowDown
        frame
        key Enter""");
    assertEquals("cl", listState.text());
    assertEquals(List.of("Claude Opus", "Claude Sonnet"), ComboBoxTest.options(tree));
    assertEquals("Claude Sonnet", chosen[0], tree);
    assertTrue(StructureTest.line(tree, "role=textbox").contains(" focused"), tree);

    tree = run(embedded, "press role=option label=\"Claude Opus\"");
    assertEquals("Claude Opus", chosen[0], tree);
    assertTrue(StructureTest.line(tree, "role=textbox").contains(" focused"), tree);

    run(embedded, "type \"zzz\"\nframe\nkey Enter");
    assertEquals(0, enters[0], "Enter without a match stays in the field");

    Popover.State popover = new Popover.State();
    FilterList.State popList = new FilterList.State();
    App<Popover.State> inPopover = new App<>(
        popover,
        p -> col()
            .child(Popover.popover(
                Button.button(Button.Variant.SECONDARY, "Model", p::toggle),
                p,
                "Model",
                FilterList.filterList(popList, "Search models", entries).w(280))));
    tree = run(inPopover, "size 360 240\nframe\npress role=button label=\"Model\"");
    assertTrue(popover.isOpen(), tree);
    assertTrue(tree.contains("role=listbox label=\"Search models\""), tree);
    assertTrue(StructureTest.line(tree, "role=textbox").contains(" focused"), tree);

    run(inPopover, "key Escape");
    assertFalse(popover.isOpen());
  }

  /** Entries found on another thread under a name, which tells one source from another. */
  static final class Sources {
    final FilterList.State list = new FilterList.State();
    final List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
    String name = "tables";
    App<Sources> app;

    List<FilterList.Entry> find(String text) {
      String found = name + ":" + text;
      asked.add(found);
      return List.of(FilterList.entry(found, () -> {}));
    }
  }

  @Test
  void anotherSourceWithTheSameTextIsFilteredOrAskedAnew() throws IOException {
    FilterList.State s = new FilterList.State();
    s.typed("fi", true);
    List<FilterList.Entry> files = List.of(FilterList.entry("File: Exit", () -> {}));
    FilterList.Entries found =
        FilterList.Entries.by(text -> List.of(FilterList.entry("Find", () -> {})));
    assertEquals(
        "File: Exit", FilterList.shown(s, FilterList.Entries.of(files)).entry(0).text());
    assertEquals("Find", FilterList.shown(s, found).entry(0).text());
    assertEquals(
        "File: Exit", FilterList.shown(s, FilterList.Entries.of(files)).entry(0).text());

    NeedsText.assumeLoaded();
    Sources sources = new Sources();
    sources.list.typed("fi", true);
    sources.app = new App<>(
        sources,
        x -> col()
            .child(FilterList.filterList(
                x.list, "Search", FilterList.Entries.background(x.app, x.name, x::find))));
    String tree = run(sources.app, "size 320 200\nframe\nawait\nframe");
    assertEquals(List.of("tables:fi"), ComboBoxTest.options(tree));
    sources.name = "columns";
    sources.app.invalidate();
    tree = run(sources.app, "frame\nawait\nframe");
    assertEquals(List.of("columns:fi"), ComboBoxTest.options(tree));
    assertEquals(List.of("tables:fi", "columns:fi"), sources.asked, "each source asked once");
  }

  /** A background source over a mutable list of keyed entries, pausing on its second search. */
  static final class Refreshing {
    final FilterList.State list = new FilterList.State();
    final CopyOnWriteArrayList<String> items =
        new CopyOnWriteArrayList<>(List.of("alpha", "beta", "gamma"));
    final AtomicInteger calls = new AtomicInteger();
    final CountDownLatch started = new CountDownLatch(1);
    final CountDownLatch release = new CountDownLatch(1);
    App<Refreshing> app;

    List<FilterList.Entry> find(String text) {
      if (calls.incrementAndGet() == 2) {
        started.countDown();
        try {
          release.await();
        } catch (InterruptedException _) {
          Thread.currentThread().interrupt();
        }
      }
      return items.stream()
          .map(name -> FilterList.entry(name, () -> {}).key("key:" + name))
          .toList();
    }
  }

  @Test
  void refreshReRunsABackgroundSourceWithoutLoadingAndKeepsTheHighlight() throws Exception {
    Refreshing r = new Refreshing();
    r.app = new App<>(r, x -> {
      FilterList.shown(x.list, FilterList.Entries.background(x.app, "items", x::find));
      return col();
    });
    r.app.resize(320, 200, 1);
    try {
      r.app.frame();
      r.app.await(Duration.ofSeconds(5));
      r.app.frame();
      assertEquals(
          List.of("alpha", "beta", "gamma"),
          r.list.shown.entries().stream().map(FilterList.Entry::text).toList());
      assertEquals("alpha", r.list.shown.entry(r.list.highlight).text());

      // Move the highlight down once, to an entry that is not the best.
      assertTrue(
          FilterList.key(new Key("ArrowDown", 0, false), r.list, CommandPalette.ROWS, _ -> {}));
      assertEquals("beta", r.list.shown.entry(r.list.highlight).text());

      // Remove another entry and refresh: old rows stay without Loading… while the search runs.
      r.items.remove("alpha");
      r.list.refresh();
      r.app.invalidate();
      r.app.frame();
      assertTrue(r.started.await(5, TimeUnit.SECONDS));
      assertFalse(r.list.shown.loading());
      assertEquals("beta", r.list.shown.entry(r.list.highlight).text());

      // Once the refreshed search finishes, the removed row is gone and beta stays highlighted.
      r.release.countDown();
      r.app.await(Duration.ofSeconds(5));
      r.app.frame();
      assertEquals(
          List.of("beta", "gamma"),
          r.list.shown.entries().stream().map(FilterList.Entry::text).toList());
      assertEquals("beta", r.list.shown.entry(r.list.highlight).text());
      assertFalse(r.list.shown.loading());
    } finally {
      r.list.cancel();
      r.release.countDown();
    }
  }

  @Test
  void scrollingByKeyKeepsTheHighlightUnderARestingPointerUntilThePointerMoves()
      throws IOException {
    NeedsText.assumeLoaded();
    FilterList.State listState = new FilterList.State();
    String[] chosen = {null};
    List<FilterList.Entry> items = new ArrayList<>();
    for (int i = 0; i < 30; i++) {
      String name = "Item " + i;
      items.add(FilterList.entry(name, () -> chosen[0] = name));
    }
    FilterList.Entries entries = FilterList.Entries.of(items);
    App<FilterList.State> app = new App<>(
        listState, s -> col().child(FilterList.filterList(s, "Search", entries).w(280)));

    String rested = run(app, """
        size 320 320
        frame
        press role=textbox label="Search"
        frame
        move #option-2""");
    assertTrue(StructureTest.line(rested, "#option-2 ").contains(" selected"), rested);
    float[] at = StructureTest.rect(StructureTest.line(rested, "#option-2 "));

    String scrolled = run(app, "key End\nframe\nkey Enter");
    assertEquals("Item 29", chosen[0], scrolled);
    assertTrue(StructureTest.line(scrolled, "#option-29 ").contains(" selected"), scrolled);

    int x = Math.round(at[0] + at[2] / 2) + 2;
    int y = Math.round(at[1] + at[3] / 2);
    String moved = run(app, "move " + x + "," + y + "\nframe\nkey Enter");
    String hovered = StructureTest.line(moved, " hovered");
    assertTrue(hovered.contains("role=option") && hovered.contains(" selected"), moved);
    assertFalse(StructureTest.line(moved, "#option-29 ").contains(" selected"), moved);
    assertNotEquals("Item 29", chosen[0], moved);
  }

  @Test
  void theWheelAtARestingPointerAfterAScaleChangeHighlightsTheRowUnderIt() throws IOException {
    NeedsText.assumeLoaded();
    List<FilterList.Entry> items = new ArrayList<>();
    for (int i = 0; i < 30; i++) {
      items.add(FilterList.entry("Item " + i, () -> {}));
    }
    FilterList.Entries entries = FilterList.Entries.of(items);
    App<FilterList.State> app = new App<>(
        new FilterList.State(),
        s -> col().child(FilterList.filterList(s, "Search", entries).w(280)));

    String open = run(app, "size 320 320\nframe\npress role=textbox label=\"Search\"");
    float[] at = StructureTest.rect(StructureTest.line(open, "#option-3 "));
    int x = Math.round(at[0] + at[2] / 2);
    int y = Math.round(at[1] + at[3] / 2);
    run(app, "move " + x + "," + y + "\nframe\nkey End");

    // The pointer keeps its physical pixel, which the window now reports at 1/1.25 of its place.
    String wheeled =
        run(app, "size 320 320 scale 1.25\nframe\nwheel " + x / 1.25f + "," + y / 1.25f + " 0 -40");
    String hovered = StructureTest.line(wheeled, " hovered");
    assertTrue(hovered.contains("role=option") && hovered.contains(" selected"), wheeled);
    assertFalse(StructureTest.line(wheeled, "#option-29 ").contains(" selected"), wheeled);
  }
}
