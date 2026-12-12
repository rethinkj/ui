package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The {@link CommandPalette} of kit's query editor ({@link Studio}): its commands from the menus,
 * the keys, the pointer, the last commands chosen, a source after a prefix, one that asks on
 * another thread, and the steps that preview a theme and ask for a name; with stored images.
 */
class CommandPaletteTest {

  @TempDir
  Path out;

  private App<Studio> app;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  private String run(String steps) throws IOException {
    if (app == null) {
      app = new Studio(Theme.DARK).app();
      steps = "size 720 400\nframe\npress #query\n" + steps;
    }
    Script.run(steps + "\nframe\nadvance 0.25\nframe\nsnap s", app, out);
    return Files.readString(out.resolve("s.tree.txt"));
  }

  @Test
  void theCommandsOfTheMenusWithTheirShortcuts() {
    Studio s = new Studio(Theme.DARK);
    List<FilterList.Entry> commands = CommandPalette.commands(s.menus());
    List<String> texts = commands.stream().map(FilterList.Entry::text).toList();
    assertEquals("File: New query", texts.getFirst());
    assertTrue(texts.contains("File: Export › SQL › Script › Schema and data"), texts.toString());
    assertTrue(texts.contains("View: Refresh"), texts.toString());
    FilterList.Entry close = commands.get(texts.indexOf("File: Close"));
    assertFalse(close.isEnabled(), "disabled as in the menu");
    assertEquals(Menu.shortcutText(new Key("W", Key.CONTROL, false)), close.shortcut());
    assertEquals(Menu.CHECKED, commands.get(texts.indexOf("View: Word wrap")).symbol());
    assertEquals(Symbol.ADD, commands.getFirst().symbol());
  }

  @Test
  void typingFindsACommandEnterRunsItAndTheFocusGoesBack() throws IOException {
    String tree = run("key P control shift");
    assertTrue(tree.contains("\noverlay edge top center gap 72 on "), tree);
    assertTrue(tree.contains("el #palette role=dialog label=\"Command palette\""), tree);
    assertTrue(line(tree, "role=textbox label=\"Command\"").contains(" focused"), tree);

    tree = run("type \"nq\"");
    assertEquals("File: New query", ComboBoxTest.options(tree).getFirst());
    assertTrue(line(tree, "#option-0").contains(" selected"), tree);

    tree = run("key Enter");
    assertEquals("New query", app.state().status);
    assertFalse(tree.contains("#palette"), tree);
    assertEquals("query", app.focused().key(), "back where it was");

    tree = run("key F1\nframe\nkey Escape");
    assertFalse(tree.contains("#palette"), tree);
    assertEquals("query", app.focused().key());
  }

  @Test
  void commandsThatMatchEquallyStayInTheMenusOrder() throws IOException {
    List<String> options = ComboBoxTest.options(run("key F1\nframe\ntype \"fi\""));
    List<String> all = CommandPalette.commands(app.state().menus()).stream()
        .map(FilterList.Entry::text)
        .filter(text -> text.startsWith("File: "))
        .toList();
    // Every command of File matches "fi" at its start alike: none comes first for being short.
    assertEquals(
        all.subList(0, 3), options.stream().filter(all::contains).limit(3).toList(), options + "");
  }

  @Test
  void disabledCommandsShowButTheKeysPassThem() throws IOException {
    String tree = run("key F1\nframe\ntype \"file c\"");
    List<String> options = ComboBoxTest.options(tree);
    assertEquals("File: Close", options.getFirst(), options.toString());
    assertTrue(line(tree, "#option-0").contains(" disabled"), tree);
    assertFalse(line(tree, "#option-0").contains(" selected"), "not highlighted: " + tree);
    assertTrue(line(tree, "#option-1").contains(" selected"), tree);
    run("key Enter");
    assertFalse(app.state().palette.isOpen(), "Enter ran the highlighted one, " + options.get(1));
  }

  @Test
  void thePointerHighlightsAndAPressRuns() throws IOException {
    run("key F1\nframe\ntype \"view\"");
    String tree = run("""
        move role=option label="View: Refresh"
        frame
        press role=option label="View: Refresh\"""");
    assertEquals("Refreshed", app.state().status, tree);
    tree = run("key F1\nframe\nadvance 0.25\nframe\npress 700,380");
    assertFalse(tree.contains("#palette"), "a press outside closes it: " + tree);
  }

  @Test
  void theCommandsChosenLastComeFirst() throws IOException {
    run("key F1\nframe\ntype \"refresh\"\nframe\nkey Enter");
    run("key F1\nframe\ntype \"csv\"\nframe\nkey Enter");
    String tree = run("key F1");
    assertTrue(tree.contains("el #group-0 role=group label=\"Recently used\""), tree);
    List<String> options = ComboBoxTest.options(tree);
    assertEquals(List.of("File: Export › CSV", "View: Refresh"), options.subList(0, 2));
    assertTrue(tree.contains("role=group label=\"Other commands\""), tree);
    assertEquals(
        List.of("File: Export › CSV", "View: Refresh"), app.state().palette.recent());
  }

  @Test
  void aPrefixFindsTablesAndTheTextAfterItFilters() throws IOException {
    String tree = run("key F1\nframe\ntype \"@\"");
    assertEquals(Bench.TABLES.length, ComboBoxTest.options(tree).size());
    tree = run("type \"pay\"");
    assertEquals("payments", ComboBoxTest.options(tree).getFirst());
    assertTrue(tree.contains("\"shop.public.payments\""), "its path at the right: " + tree);
    run("key Enter");
    assertEquals("Open payments", app.state().status);
    assertTrue(app.state().palette.recent().isEmpty(), "a table is no command");
  }

  @Test
  void aSourceOnAnotherThreadShowsLoadingUntilItsAnswer() throws IOException {
    run("");
    app.state().server = text -> List.of(FilterList.entry("remote_" + text, () -> {}));
    String tree = run("key F1\nframe\ntype \"#ord\"");
    assertTrue(tree.contains("\"Loading…\""), tree);
    tree = run("await");
    assertEquals(List.of("remote_ord"), ComboBoxTest.options(tree));
    assertFalse(tree.contains("Loading"), tree);
    tree = run("key Escape");
    assertFalse(tree.contains("#palette"), tree);
  }

  @Test
  void previewFollowsTheHighlightedEntryWithoutRunningItOrTakingFocus() throws IOException {
    var state = new CommandPalette.State();
    List<String> choices = new ArrayList<>();
    List<FilterList.Entry> entries = new ArrayList<>(List.of(
        FilterList.entry("orders", () -> choices.add("orders")),
        FilterList.entry("users", () -> choices.add("users"))));
    var palette = new App<>(
        state,
        s -> col()
            .wFull()
            .hFull()
            .overlay(CommandPalette.palette(
                s,
                entries,
                List.of(),
                entry -> Button.button(
                    Button.Variant.PRIMARY,
                    "Show " + entry.text(),
                    () -> choices.add("preview")))));
    state.open();
    Script.run("size 760 340\nframe\nadvance 0.3\nframe", palette, out);
    assertTrue(palette.tree().dump().contains("Show orders"), palette.tree()::dump);
    Script.run("key ArrowDown\nframe", palette, out);
    assertTrue(palette.tree().dump().contains("Show users"));
    Script.run("move #option-0\nframe\nframe\npress #preview\nframe", palette, out);
    assertTrue(palette.tree().dump().contains("Show orders"), palette.tree()::dump);
    assertTrue(palette.focused().key().startsWith("query-"));
    palette.post(() -> entries.set(0, FilterList.entry("items", () -> choices.add("items"))));
    Script.run("await\nframe", palette, out);
    assertTrue(palette.tree().dump().contains("Show items"), palette.tree()::dump);
    Script.run("type \"zzz\"\nframe", palette, out);
    assertFalse(palette.tree().dump().contains("#preview"));
    Script.run("key A control\nkey Backspace\nframe\nsize 300 180\nframe", palette, out);
    assertFalse(palette.tree().dump().contains("#preview"));
    assertTrue(palette.tree().dump().contains("#option-0"));
    Script.run("size 750 175\nframe", palette, out);
    assertFalse(palette.tree().dump().contains("#preview"));
    Script.run("size 750 320\nframe", palette, out);
    assertTrue(palette.tree().dump().contains("#preview"));
    Script.run("key Escape\nframe", palette, out);
    assertFalse(state.isOpen());
    assertTrue(choices.isEmpty());
  }

  @Test
  void changeThemePreviewsAsTheKeysGoAndEscapeTakesItBack() throws IOException {
    run("key F1\nframe\ntype \"theme\"\nframe\nkey Enter");
    Studio s = app.state();
    String tree = run("");
    assertEquals(List.of("Dark", "Light"), ComboBoxTest.options(tree));
    assertTrue(line(tree, "#option-0").contains(" selected"), "the current one: " + tree);
    run("key ArrowDown");
    assertSame(Theme.LIGHT, s.t, "previewed");
    run("key Escape");
    assertSame(Theme.DARK, s.t, "and taken back");

    run("key F1\nframe\ntype \"theme\"\nframe\nkey Enter\nframe\ntype \"li\"\nframe\nkey Enter");
    assertSame(Theme.LIGHT, s.t);
    assertFalse(s.palette.isOpen());
  }

  @Test
  void aStepAsksForAText() throws IOException {
    run("key F1\nframe\ntype \"rename\"\nframe\nkey Enter");
    String tree = run("");
    assertTrue(tree.contains("role=textbox label=\"The query's new name\" \"orders\""), tree);
    assertFalse(tree.contains("role=listbox"), tree);
    run("type \"_2026\"\nframe\nkey Enter");
    assertEquals("Renamed to orders_2026", app.state().status);
    assertNull(app.state().cleared);
  }

  /** A source whose entry loads tables into the list while the palette stays open. */
  static final class Loader {
    final CommandPalette.State palette = new CommandPalette.State();
    final List<String> tables = new java.util.ArrayList<>();
    String opened;
    int closes;

    List<FilterList.Entry> find(String text) {
      List<FilterList.Entry> found = new java.util.ArrayList<>();
      for (int i = 0; i < tables.size(); i++) {
        String key = "s" + i + "." + tables.get(i);
        found.add(FilterList.entry(tables.get(i), () -> opened = key).key(key));
      }
      found.add(FilterList.entry("Read tables", () -> tables.addAll(List.of("orders", "orders")))
          .keepsOpen(true));
      return found;
    }
  }

  @Test
  void anEntryThatKeepsItOpenLoadsEntriesKeepsTheFieldFocusedAndClosingTells() throws IOException {
    Loader l = new Loader();
    l.palette.onClose(() -> l.closes++);
    App<Loader> loader = new App<>(
        l,
        x -> col()
            .overlay(CommandPalette.palette(
                x.palette,
                List.of(),
                List.of(
                    new CommandPalette.Source("@", "a table", FilterList.Entries.by(x::find))))));
    l.palette.open("@");
    Script.run("size 480 320 scale 2\nframe\nkey Enter\nframe\nsnap s", loader, out);
    String tree = Files.readString(out.resolve("s.tree.txt"));
    assertTrue(l.palette.isOpen(), tree);
    assertEquals(List.of("orders", "orders", "Read tables"), ComboBoxTest.options(tree));
    assertTrue(line(tree, "#option-0").contains(" selected"), "the best of the new: " + tree);
    Script.run("key ArrowDown\nframe\nkey Enter\nframe", loader, out);
    assertEquals("s1.orders", l.opened, "the second, though both read the same");
    assertEquals(1, l.closes);
    assertNull(l.palette.list.shown, "the entries let go");

    l.palette.open("@");
    loader.invalidate();
    Script.run(
        "frame\nadvance 1\nframe\npress role=option label=\"Read tables\"\nframe\nsnap s",
        loader,
        out);
    tree = Files.readString(out.resolve("s.tree.txt"));
    assertEquals(5, ComboBoxTest.options(tree).size(), tree);
    assertTrue(line(tree, "role=textbox").contains(" focused"), "the field has the keys: " + tree);
    Script.run("key Escape\nframe", loader, out);
    assertFalse(l.palette.isOpen(), "Escape closes it after a press, too");
    assertEquals(2, l.closes);
  }

  @Test
  void aSourceMarkedEverywhereFollowsCommandsForTypedTextOnly() throws IOException {
    CommandPalette.State palette = new CommandPalette.State();
    String[] chosen = {null};
    List<FilterList.Entry> commands = List.of(
        FilterList.entry("File: Open", () -> chosen[0] = "cmd:open"),
        FilterList.entry("File: Export", () -> chosen[0] = "cmd:export"),
        FilterList.entry("View: Refresh", () -> chosen[0] = "cmd:refresh"));
    List<FilterList.Entry> tables = List.of(
        FilterList.entry("orders", () -> chosen[0] = "table:orders"),
        FilterList.entry("payments", () -> chosen[0] = "table:payments"),
        FilterList.entry("order_archive", () -> chosen[0] = "table:archive").group("Archive"));
    List<FilterList.Entry> prefixOnly =
        List.of(FilterList.entry("open_line", () -> chosen[0] = "line:open"));
    List<CommandPalette.Source> sources = List.of(
        new CommandPalette.Source("@", "to open a table", FilterList.Entries.of(tables))
            .everywhere("Tables"),
        new CommandPalette.Source(
                "#",
                "to run a saved query",
                FilterList.Entries.by(text ->
                    List.of(FilterList.entry("query_" + text, () -> chosen[0] = "q:" + text))))
            .everywhere("Queries"),
        new CommandPalette.Source(
                "$",
                "to run a script",
                FilterList.Entries.by(text ->
                    List.of(FilterList.entry("query_" + text, () -> chosen[0] = "s:" + text))))
            .everywhere("Scripts"),
        new CommandPalette.Source(":", "to go to a line", FilterList.Entries.of(prefixOnly)));
    App<CommandPalette.State> mixed =
        new App<>(palette, p -> col().overlay(CommandPalette.palette(p, commands, sources)));

    // Blank text lists commands alone without headings or sources.
    palette.open();
    String tree = run(mixed, "size 560 400");
    assertEquals(List.of("File: Open", "File: Export", "View: Refresh"), rows(tree));

    // Whitespace-only text still lists commands alone.
    tree = run(mixed, "type \"  \"");
    assertEquals(List.of("File: Open", "File: Export", "View: Refresh"), rows(tree));

    // Typed text without a prefix shows matching commands, then everywhere sources in order,
    // keeping an entry's own group and skipping sources not marked everywhere.
    palette.open("o");
    mixed.invalidate();
    tree = run(mixed, "");
    assertEquals(
        List.of(
            "[Commands]",
            "File: Open",
            "File: Export",
            "[Tables]",
            "orders",
            "[Archive]",
            "order_archive",
            "[Queries]",
            "query_o",
            "[Scripts]",
            "query_o"),
        rows(tree));

    // Choosing a source entry runs it and does not remember it as a recent command.
    run(mixed, "press role=option label=\"orders\"");
    assertEquals("table:orders", chosen[0]);
    assertFalse(palette.isOpen());
    assertTrue(palette.recent().isEmpty(), "a source entry is not remembered as a command");

    // The same entry in two sources: the highlight stays in the one the keys moved it to.
    palette.open("o");
    mixed.invalidate();
    run(mixed, "key End\nframe\nkey Enter");
    assertEquals("s:o", chosen[0]);

    // Choosing a command remembers it; mixed mode then keeps Recently used / Other commands.
    palette.open("o");
    mixed.invalidate();
    run(mixed, "key Enter");
    assertEquals("cmd:open", chosen[0]);
    assertEquals(List.of("File: Open"), palette.recent());

    palette.open("o");
    mixed.invalidate();
    tree = run(mixed, "");
    assertEquals(
        List.of(
            "[Recently used]",
            "File: Open",
            "[Other commands]",
            "File: Export",
            "[Tables]",
            "orders",
            "[Archive]",
            "order_archive",
            "[Queries]",
            "query_o",
            "[Scripts]",
            "query_o"),
        rows(tree));

    // '>' lists commands alone, and a source's own prefix lists that source alone as before.
    palette.open(">o");
    mixed.invalidate();
    tree = run(mixed, "");
    assertEquals(
        List.of("[Recently used]", "File: Open", "[Other commands]", "File: Export"), rows(tree));

    palette.open("@o");
    mixed.invalidate();
    tree = run(mixed, "");
    assertEquals(List.of("orders", "[Archive]", "order_archive"), rows(tree));
  }

  /** A background source for mixed-mode tests: answers "two" immediately, blocks otherwise. */
  static final class MixedFinder {
    final CommandPalette.State palette = new CommandPalette.State();
    final CountDownLatch first = new CountDownLatch(1);
    final CountDownLatch last = new CountDownLatch(1);
    final CountDownLatch release = new CountDownLatch(1);
    final CountDownLatch interrupted = new CountDownLatch(1);
    final CountDownLatch answer = new CountDownLatch(1);
    App<MixedFinder> app;

    List<FilterList.Entry> find(String text) {
      if (!text.equals("two")) {
        (text.equals("one") ? first : last).countDown();
        try {
          (text.equals("one") ? answer : release).await();
        } catch (InterruptedException _) {
          interrupted.countDown();
        }
      }
      return List.of(FilterList.entry("remote_" + text, () -> {}));
    }
  }

  @Test
  void aBackgroundSourceMarkedEverywhereLoadsAfterCommandsAndCancelsOnClose() throws Exception {
    MixedFinder f = new MixedFinder();
    List<FilterList.Entry> commands = List.of(
        FilterList.entry("Action one", () -> {}),
        FilterList.entry("Another one", () -> {}),
        FilterList.entry("Action two", () -> {}));
    f.app = new App<>(
        f,
        x -> col()
            .overlay(CommandPalette.palette(
                x.palette,
                commands,
                List.of(
                    new CommandPalette.Source(
                            "#",
                            "to ask the server",
                            FilterList.Entries.background(x.app, "ask", x::find))
                        .everywhere("Server"),
                    // a source that answers anew on every build, with nothing
                    new CommandPalette.Source(
                            "!", "to find nothing", FilterList.Entries.by(_ -> new ArrayList<>()))
                        .everywhere("Nothing")))));
    try {
      f.palette.open("one");
      String tree = run(f.app, "size 560 400");
      assertTrue(f.first.await(5, TimeUnit.SECONDS));
      assertEquals(List.of("[Commands]", "Action one", "Another one"), rows(tree));
      assertTrue(tree.contains("\"Loading…\""), tree);

      // A command picked while the source loads stays highlighted once it answers.
      run(f.app, "key ArrowDown");
      f.answer.countDown();
      tree = run(f.app, "await");
      assertEquals(
          List.of("[Commands]", "Action one", "Another one", "[Server]", "remote_one"), rows(tree));
      assertTrue(line(tree, "label=\"Another one\"").contains("selected"), tree);

      tree = run(f.app, "key A control\nclipboard \"two\"\nkey V control\nframe\nawait");
      assertEquals(List.of("[Commands]", "Action two", "[Server]", "remote_two"), rows(tree));
      assertFalse(tree.contains("Loading"), tree);

      run(f.app, "key A control\nclipboard \"closed\"\nkey V control");
      assertTrue(f.last.await(5, TimeUnit.SECONDS));
      // A result picked while the source looks for the next text stays picked until it answers.
      tree = run(f.app, "key End");
      assertTrue(line(tree, "label=\"remote_two\"").contains("selected"), tree);
      tree = run(f.app, "key Escape\nframe\nawait");
      assertFalse(f.palette.isOpen(), tree);
      assertTrue(f.interrupted.await(5, TimeUnit.SECONDS), "the waiting search was interrupted");
    } finally {
      f.palette.close();
      f.answer.countDown();
      f.release.countDown();
    }
  }

  @ParameterizedTest(name = "{0} at {1}x")
  @CsvSource({"dark, 2", "light, 2"})
  void itLooksLikeAMenu(String theme, int scale) throws IOException {
    Studio.assertScript("palette", theme, scale, 720, 400, out, "commands");
    String typed = Studio.tree(out, "palette", theme, scale, "typed");
    assertTrue(ComboBoxTest.options(typed).getFirst().startsWith("File: Export"), typed);
  }

  @Test
  void scopeTabsAndTrailingRowActionsWorkAndMatchStoredImage() throws IOException {
    CommandPalette.State palette = new CommandPalette.State();
    List<String> events = new ArrayList<>();
    List<FilterList.Entry> commands = List.of(
        FilterList.entry("Query: Run", () -> events.add("cmd:run")).shortcut("Ctrl+Enter"),
        FilterList.entry("Query: Format", () -> events.add("cmd:format")));
    List<FilterList.Entry> tables = List.of(
        FilterList.entry("orders", () -> events.add("open:orders"))
            .symbol(Symbol.TABLE)
            .detail("public")
            .actions(List.of(
                new FilterList.Action(Symbol.PIN, "Pin orders", () -> events.add("pin:orders")))),
        FilterList.entry("customers", () -> events.add("open:customers"))
            .symbol(Symbol.TABLE)
            .detail("public")
            .actions(List.of(new FilterList.Action(
                Symbol.PIN, "Pin customers", () -> events.add("pin:customers")))));
    List<FilterList.Entry> queries =
        List.of(FilterList.entry("monthly_revenue", () -> events.add("open:monthly_revenue"))
            .symbol(Symbol.DOCUMENT));
    List<CommandPalette.Source> sources = List.of(
        new CommandPalette.Source("@", "to open a table", FilterList.Entries.of(tables))
            .scope("Tables"),
        new CommandPalette.Source("#", "to open a query", FilterList.Entries.of(queries))
            .scope("Queries"));
    App<CommandPalette.State> target = new App<>(
            palette,
            p -> col()
                .wFull()
                .hFull()
                .fill(Theme.CURRENT.get().surface().window())
                .onKey(CommandPalette.keys(p))
                .overlay(CommandPalette.palette(p, commands, sources)))
        .provide(Theme.CURRENT, s -> Theme.DARK);
    target.textRendering(TextRendering.LINUX);

    String script = Files.readString(Path.of("src/test/resources/scripts/palette-scopes.txt"));
    Path dir = out.resolve("scopes");
    List<Path> files = Script.run(script, target, dir);
    Golden.assertSnaps("palette-scopes-dark-2x-", files, "tables");

    String tablesTree = Files.readString(dir.resolve("tables.tree.txt"));
    assertTrue(tablesTree.contains("role=radiogroup label=\"Scope\""), tablesTree);
    assertTrue(line(tablesTree, "role=radio label=\"Tables\"").contains(" checked"), tablesTree);
    assertEquals(List.of("orders", "customers"), ComboBoxTest.options(tablesTree));

    String commandsTree = Files.readString(dir.resolve("commands.tree.txt"));
    assertTrue(
        line(commandsTree, "role=radio label=\"Commands\"").contains(" checked"), commandsTree);
    assertEquals(List.of("Query: Run", "Query: Format"), ComboBoxTest.options(commandsTree));

    String pinnedTree = Files.readString(dir.resolve("pinned.tree.txt"));
    assertTrue(pinnedTree.contains("#palette"), "action leaves palette open: " + pinnedTree);
    assertTrue(
        line(pinnedTree, "role=textbox").contains(" focused"),
        "action keeps field focused: " + pinnedTree);

    String chosenTree = Files.readString(dir.resolve("chosen.tree.txt"));
    assertFalse(chosenTree.contains("#palette"), "Enter chose the row: " + chosenTree);
    assertFalse(palette.isOpen());
    assertEquals(List.of("pin:orders", "open:orders"), events);
  }

  @Test
  void scopeTabsPreserveQueryCaretAndSecondaryPressDoesNotChoose() throws IOException {
    CommandPalette.State palette = new CommandPalette.State();
    List<String> events = new ArrayList<>();
    List<FilterList.Entry> commands = List.of(
        FilterList.entry("Open orders", () -> events.add("cmd:orders")),
        FilterList.entry(
            "Ask name",
            () ->
                palette.ask(CommandPalette.Stage.input("Name", "", v -> events.add("ask:" + v)))));
    List<FilterList.Entry> tables =
        List.of(FilterList.entry("orders", () -> events.add("table:orders"))
            .onSecondaryPress((x, y) -> events.add("secondary:orders")));
    List<FilterList.Entry> queries =
        List.of(FilterList.entry("orders_daily", () -> events.add("query:orders_daily")));
    List<FilterList.Entry> lines = List.of(FilterList.entry("line 1", () -> events.add("line:1")));
    CommandPalette.Source tableSource = new CommandPalette.Source(
            "@", "to open a table", FilterList.Entries.of(tables))
        .scope("Tables")
        .everywhere("Tables");
    assertEquals("Tables", tableSource.scope(), "everywhere preserves scope");
    assertThrows(IllegalArgumentException.class, () -> tableSource.scope("  "));
    assertThrows(
        NullPointerException.class, () -> new FilterList.Action(Symbol.PIN, null, () -> {}));

    List<CommandPalette.Source> sources = List.of(
        tableSource,
        new CommandPalette.Source("#", "to open a query", FilterList.Entries.of(queries))
            .scope("Queries"),
        new CommandPalette.Source(":", "to go to a line", FilterList.Entries.of(lines)));
    App<CommandPalette.State> target =
        new App<>(palette, p -> col().overlay(CommandPalette.palette(p, commands, sources)));

    // Type query, switch via Tab and Shift+Tab wrapping around, verify caret stays at the end.
    palette.open();
    String tree = run(target, "size 560 320\nframe\ntype \"ord\"");
    assertTrue(line(tree, "role=radio label=\"Commands\"").contains(" checked"), tree);

    tree = run(target, "key Tab");
    assertEquals("@ord", palette.text());
    assertTrue(line(tree, "role=radio label=\"Tables\"").contains(" checked"), tree);
    assertTrue(line(tree, "role=textbox").contains(" focused caret 4"), tree);
    run(target, "key Z control"); // the switch is an edit of the field
    assertEquals("ord", palette.text());
    run(target, "key Tab");

    // Secondary press on the option runs only onSecondaryPress, keeping palette open & focused.
    tree = run(target, "press role=option label=\"orders\" right");
    assertEquals(List.of("secondary:orders"), events);
    assertTrue(palette.isOpen());
    assertTrue(line(tree, "role=textbox").contains(" focused"), tree);

    // Clicking a scope tab switches prefix, keeps query and focus, and places caret at end.
    tree = run(target, "press role=radio label=\"Queries\"");
    assertEquals("#ord", palette.text());
    assertTrue(line(tree, "role=radio label=\"Queries\"").contains(" checked"), tree);
    assertTrue(line(tree, "role=textbox").contains(" focused caret 4"), tree);
    tree = run(target, "type \"e\"");
    assertEquals("#orde", palette.text());
    assertEquals(List.of("orders_daily"), ComboBoxTest.options(tree));

    // Tab from last scope wraps to Commands; Shift+Tab wraps back to Queries.
    tree = run(target, "key Tab");
    assertEquals("orde", palette.text());
    assertTrue(line(tree, "role=radio label=\"Commands\"").contains(" checked"), tree);
    tree = run(target, "key Tab shift");
    assertEquals("#orde", palette.text());
    assertTrue(line(tree, "role=radio label=\"Queries\"").contains(" checked"), tree);

    // Unscoped source leaves all scope tabs unchecked; Tab moves to Commands keeping query.
    palette.open(":12");
    target.invalidate();
    tree = run(target, "");
    assertTrue(
        tree.lines()
            .filter(l -> l.contains("role=radio "))
            .allMatch(l -> l.contains("checked=false")),
        tree);
    tree = run(target, "key Tab");
    assertEquals("12", palette.text());
    assertTrue(line(tree, "role=radio label=\"Commands\"").contains(" checked"), tree);

    // A Stage hides the scope tabs.
    palette.open("Ask");
    target.invalidate();
    tree = run(target, "key Enter");
    assertFalse(tree.contains("role=radiogroup"), tree);
  }

  private String run(App<?> target, String steps) throws IOException {
    Script.run(steps + "\nframe\nadvance 0.25\nframe\nsnap s", target, out);
    return Files.readString(out.resolve("s.tree.txt"));
  }

  private static List<String> rows(String tree) {
    return tree.lines()
        .filter(l -> l.contains("role=group label=\"") || l.contains("role=option label=\""))
        .map(l -> {
          int start = l.indexOf("label=\"") + 7;
          String label = l.substring(start, l.indexOf('"', start));
          return l.contains("role=group") ? "[" + label + "]" : label;
        })
        .toList();
  }

  private static String line(String tree, String part) {
    return tree.lines().filter(l -> l.contains(part)).findFirst().orElse("");
  }
}
