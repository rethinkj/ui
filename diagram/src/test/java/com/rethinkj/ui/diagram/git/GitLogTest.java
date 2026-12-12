package com.rethinkj.ui.diagram.git;

import static com.rethinkj.ui.El.col;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Headless;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.diagram.DiagramTexts;
import com.rethinkj.ui.diagram.GermanDiagramTexts;
import com.rethinkj.ui.diagram.git.Ref.Kind;
import com.rethinkj.ui.kit.Button;
import com.rethinkj.ui.kit.Menu;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link GitLog}: golden rendering with tree dump, selection and range keys, scrolling into view,
 * hover lane emphasis, incremental graph sync, and relative date formatting in English and German.
 */
class GitLogTest {

  private static final Instant NOW = Instant.parse("2026-11-24T14:30:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  @TempDir
  Path out;

  private static Commit commit(
      String id, List<String> parents, String author, long minutesAgo, String subject) {
    return new Commit(id, parents, subject, author, NOW.minus(Duration.ofMinutes(minutesAgo)));
  }

  private static List<Commit> sampleCommits() {
    return List.of(
        commit(
            "a41f9c2",
            List.of("7be3d10"),
            "Mara Lindqvist",
            38,
            "Show query duration in the status bar"),
        commit("9d2e6b1", List.of("c3a8f40"), "Jonas Weber", 124, "Export the diagram as SVG"),
        commit(
            "7be3d10",
            List.of("e5c1a77", "2f9b8d4"),
            "Priya Raman",
            190,
            "Merge branch 'fix/null-timestamps'"),
        commit(
            "6c0d5a8",
            List.of("b81e2f3"),
            "Aiko Tanaka",
            300,
            "Keep the last fifty statements per connection"),
        commit(
            "2f9b8d4",
            List.of("d47a1c9"),
            "Priya Raman",
            1500,
            "Render NULL timestamps as an empty cell"),
        commit(
            "c3a8f40",
            List.of("ff31b72"),
            "Jonas Weber",
            1620,
            "Route edges around frames on export"),
        commit(
            "b81e2f3",
            List.of("5ea9c61", "e5c1a77"),
            "Aiko Tanaka",
            2900,
            "Merge branch 'main' into feature/query-history"),
        commit(
            "e5c1a77",
            List.of("0b4c7e2", "88aa1f0"),
            "Luis Ortega",
            3100,
            "Merge branch 'release/0.9'"),
        commit(
            "d47a1c9",
            List.of("0b4c7e2"),
            "Priya Raman",
            4400,
            "Add a failing test for NULL timestamps"),
        commit(
            "88aa1f0",
            List.of("3e7d2b5"),
            "Luis Ortega",
            4700,
            "Fix crash when a connection drops mid-query"),
        commit(
            "5ea9c61",
            List.of("41d0e93"),
            "Aiko Tanaka",
            5900,
            "Search the history with fuzzy matching"),
        commit(
            "ff31b72",
            List.of("0b4c7e2"),
            "Jonas Weber",
            7300,
            "Add an export dialog for diagrams"),
        commit("0b4c7e2", List.of("6f2a0d8"), "Mara Lindqvist", 7500, "Bump wgpu-native to 24.0.3"),
        commit(
            "41d0e93",
            List.of("6f2a0d8"),
            "Aiko Tanaka",
            8900,
            "Store executed statements in a history table"),
        commit("3e7d2b5", List.of("a90c344"), "Luis Ortega", 11800, "Prepare release 0.9.0"),
        commit(
            "6f2a0d8",
            List.of("1d8e5f7"),
            "Mara Lindqvist",
            13300,
            "Speed up the first frame by caching glyph atlases"),
        commit("a90c344", List.of("1d8e5f7"), "Luis Ortega", 14600, "Freeze the 0.9 API"),
        commit(
            "1d8e5f7",
            List.of("c62b9e0", "4aa71d3"),
            "Mara Lindqvist",
            16100,
            "Merge branch 'feature/dark-mode'"),
        commit(
            "4aa71d3", List.of("92fe0b8"), "Priya Raman", 17400, "Follow the system's dark mode"),
        commit(
            "c62b9e0",
            List.of("5b3c1fa"),
            "Jonas Weber",
            18900,
            "Paginate result sets over 10,000 rows"),
        commit("92fe0b8", List.of("5b3c1fa"), "Priya Raman", 20200, "Add dark surface tokens"),
        commit(
            "5b3c1fa",
            List.of("e04d7a6"),
            "Luis Ortega",
            24600,
            "Reconnect automatically after sleep"),
        commit(
            "e04d7a6", List.of("7c19b2e"), "Mara Lindqvist", 27400, "Add a connection test button"),
        commit(
            "7c19b2e",
            List.of(),
            "Jonas Weber",
            30300,
            "Show column comments in the schema browser"));
  }

  private static List<Ref> sampleRefs() {
    return List.of(
        new Ref("main", Kind.HEAD, "a41f9c2"),
        new Ref("feature/er-export", Kind.BRANCH, "9d2e6b1"),
        new Ref("origin/feature/er-export", Kind.REMOTE, "9d2e6b1"),
        new Ref("origin/main", Kind.REMOTE, "7be3d10"),
        new Ref("feature/query-history", Kind.BRANCH, "6c0d5a8"),
        new Ref("release/0.9", Kind.BRANCH, "88aa1f0"),
        new Ref("origin/release/0.9", Kind.REMOTE, "88aa1f0"),
        new Ref("v0.9.1", Kind.TAG, "88aa1f0"),
        new Ref("v0.9.0", Kind.TAG, "3e7d2b5"),
        new Ref("v0.8.0", Kind.TAG, "5b3c1fa"));
  }

  private static final class Harness {
    final GitLog.State log = new GitLog.State(CLOCK);
    final List<Commit> commits;
    List<Ref> refs = sampleRefs();
    final List<String> opened = new ArrayList<>();
    Runnable onMore;
    int total = -1;
    Runnable onAction = () -> {};

    Harness() {
      this(sampleCommits());
    }

    Harness(List<Commit> commits) {
      this.commits = new ArrayList<>(commits);
    }

    El view() {
      Theme theme = Theme.CURRENT.get();
      return col()
          .wFull()
          .hFull()
          .fill(theme.surface().window())
          .padding(theme.space().l())
          .child(GitLog.gitLog(
                  log,
                  commits,
                  refs,
                  GitLog.options()
                      .onOpen(commit -> opened.add(commit.id()))
                      .onMore(onMore)
                      .total(total)
                      .status("1 ahead of origin/main"),
                  Button.button(
                      Button.Variant.SECONDARY,
                      Symbol.ARROW_DOWNLOAD,
                      "Fetch",
                      () -> onAction.run()))
              .grow(1));
    }
  }

  private static App<Harness> app(Harness harness) {
    App<Harness> app = new App<>(harness, Harness::view);
    app.provide(Theme.CURRENT, ignored -> Theme.DARK);
    app.textRendering(TextRendering.LINUX);
    return app;
  }

  private String step(App<?> app, String input) throws IOException {
    Script.run(input + "\nframe", app, out);
    return app.tree().dump();
  }

  private static Headless.Frame assertView(App<?> app, String name) {
    Headless.Frame frame = app.render();
    Golden.assertMatches("git-log-dark-" + name, frame.pixels(), frame.tree());
    return frame;
  }

  private static void assertCurrent(String tree, int index) {
    String line = rowLine(tree, index);
    assertTrue(line.contains("selected current pos=" + (index + 1) + "/24"), line);
  }

  @Test
  void rendersHistoryAsStoredWithTreeDumpAndDateTooltip() throws IOException {
    NeedsText.assumeLoaded();
    Harness harness = new Harness();
    App<Harness> app = app(harness);
    step(app, "size 960 571 scale 2\nframe\npress #row-3");
    Headless.Frame view = assertView(app, "view");
    assertTrue(view.tree().contains("label=\"" + harness.log.graph().text(3) + "\""), view.tree());

    // The stored hovered image shows the other lanes faded. Leaving restores them.
    step(app, "move #row-1");
    assertView(app, "hovered");
    step(app, "move 0,0");
    assertArrayEquals(
        view.pixels().rgba(), app.render().pixels().rgba(), "leaving should restore lanes");

    String tip = step(app, "move text=\"5 h ago\"\nframe\nadvance 0.6");
    assertTrue(tip.contains("role=tooltip label=\"Nov 24, 2026, 09:30\""), tip);
  }

  @Test
  void selectionRangeKeysScrollIntoViewAndEnterOpen() throws IOException {
    NeedsText.assumeLoaded();
    Harness harness = new Harness();
    App<Harness> app = app(harness);
    // About six rows fit, so the page keys, End and Home exercise scrolling into view.
    assertCurrent(step(app, "size 860 320 scale 2\nframe\npress #row-1"), 1);

    String range = step(app, "press #row-3 shift");
    assertTrue(rowLine(range, 1).contains("selected pos=2/24"), range);
    assertTrue(rowLine(range, 2).contains("selected pos=3/24"), range);
    assertCurrent(range, 3);
    assertCurrent(step(app, "key ArrowDown shift"), 4);
    assertCurrent(step(app, "key ArrowUp shift\nkey ArrowUp shift"), 2);

    String single = step(app, "key ArrowDown");
    assertCurrent(single, 3);
    assertFalse(rowLine(single, 2).contains("selected"), single);
    step(app, "key Enter");
    assertEquals(List.of("6c0d5a8"), harness.opened);

    assertCurrent(step(app, "key PageDown"), 8);
    assertCurrent(step(app, "key End"), 23);
    String scrolled = step(app, "wheel #rows 0 -400");
    assertFalse(scrolled.contains("#row-23 "), scrolled);
    assertCurrent(step(app, "key End"), 23);
    assertCurrent(step(app, "key PageUp"), 18);
    assertCurrent(step(app, "key Home"), 0);
    assertEquals(0, harness.log.cursor());
    assertEquals(0, harness.log.anchor());
    assertFalse(harness.log.hasRange());
  }

  @Test
  void filterJumpsMatchesHashPrefixAndGoToRef() throws IOException {
    NeedsText.assumeLoaded();
    Harness harness = new Harness();
    // A ref at an unloaded commit is left out of Go to ref; a subject naming a later hash is passed
    // over by the first jump for that hash.
    List<Ref> refs = new ArrayList<>(harness.refs);
    refs.add(new Ref("stale/unloaded", Kind.BRANCH, "deadbeef"));
    harness.refs = refs;
    harness.commits.set(
        14, commit("3e7d2b5", List.of("a90c344"), "Luis Ortega", 11800, "Prepare to undo a90c344"));

    App<Harness> app = app(harness);
    String filtered = step(app, """
        size 960 571 scale 2
        frame
        press #row-0
        frame
        key F control
        frame
        type "null"
        frame
        key F3
        frame
        advance 0.5
        """);
    assertView(app, "filtered");
    assertCurrent(filtered, 2);
    assertCurrent(step(app, "key F3"), 4);
    assertCurrent(step(app, "key F3"), 8);
    assertCurrent(step(app, "key F3"), 2);
    assertCurrent(step(app, "key F3 shift"), 8);
    assertCurrent(step(app, "key Enter shift"), 4);

    String authorJump = step(app, "key Escape\nframe\ntype \"ortega\"\nframe\nkey Enter");
    assertTrue(authorJump.contains("\"5 of 24\""), authorJump);
    assertCurrent(authorJump, 7);

    String hashJump = step(app, "key Escape\nframe\ntype \"a90c3\"\nframe\nkey Enter");
    assertTrue(hashJump.contains("\"2 of 24\""), hashJump);
    assertCurrent(hashJump, 16);

    String noMatches = step(app, "key Escape\nframe\ntype \"zzzzzz\"");
    assertTrue(noMatches.contains("\"No matches\""), noMatches);

    String refPopup = step(app, "key Escape\nframe\nkey G control");
    assertTrue(refPopup.contains("label=\"Go to ref\""), refPopup);
    assertFalse(refPopup.contains("stale/unloaded"), refPopup);

    String refJump = step(app, "type \"0.8\"\nframe\nkey Enter");
    assertFalse(refJump.contains("#palette"), refJump);
    assertCurrent(refJump, 21);
    assertEquals(21, harness.log.cursor());
    assertTrue(harness.opened.isEmpty(), "Enter in filter/palette should not call onOpen");
  }

  private static String rowLine(String tree, int index) {
    return rowLine(tree, "#row-" + index + " role=row");
  }

  @Test
  void stateAppendsToCachedGraphWhenHistoryGrowsAndRebuildsOtherwise() {
    GitLog.State state = new GitLog.State(CLOCK);
    List<Commit> commits = new ArrayList<>();
    commits.add(commit("c3", List.of("c2"), "Mara", 10, "Third"));
    commits.add(commit("c2", List.of("c1"), "Mara", 20, "Second"));

    CommitGraph first = state.syncGraph(commits);
    assertEquals(2, first.size());

    // Appending a new page reuses the same CommitGraph instance.
    commits.add(commit("c1", List.of(), "Mara", 30, "First"));
    CommitGraph second = state.syncGraph(commits);
    assertSame(first, second);
    assertEquals(3, second.size());

    // Replacing history rebuilds a fresh CommitGraph.
    List<Commit> replaced = List.of(commit("x1", List.of(), "Jonas", 5, "Other"));
    CommitGraph third = state.syncGraph(replaced);
    assertNotSame(second, third);
    assertEquals(1, third.size());
  }

  @Test
  void formatsDatesRefsAndCountsInEnglishAndGerman() {
    DiagramTexts en = DiagramTexts.ENGLISH;
    DiagramTexts de = new GermanDiagramTexts();

    assertEquals("just now", en.relativeDate(NOW.minusSeconds(20), CLOCK));
    assertEquals("gerade eben", de.relativeDate(NOW.minusSeconds(20), CLOCK));

    assertEquals("38 min ago", en.relativeDate(NOW.minus(Duration.ofMinutes(38)), CLOCK));
    assertEquals("vor 38 Min.", de.relativeDate(NOW.minus(Duration.ofMinutes(38)), CLOCK));

    assertEquals("2 h ago", en.relativeDate(NOW.minus(Duration.ofMinutes(124)), CLOCK));
    assertEquals("vor 2 Std.", de.relativeDate(NOW.minus(Duration.ofMinutes(124)), CLOCK));

    assertEquals("yesterday", en.relativeDate(NOW.minus(Duration.ofMinutes(1500)), CLOCK));
    assertEquals("gestern", de.relativeDate(NOW.minus(Duration.ofMinutes(1500)), CLOCK));

    assertEquals("3 days ago", en.relativeDate(NOW.minus(Duration.ofMinutes(4400)), CLOCK));
    assertEquals("vor 3 Tagen", de.relativeDate(NOW.minus(Duration.ofMinutes(4400)), CLOCK));

    assertEquals("Nov 16", en.relativeDate(NOW.minus(Duration.ofMinutes(11800)), CLOCK));
    assertEquals("16. Nov.", de.relativeDate(NOW.minus(Duration.ofMinutes(11800)), CLOCK));

    Instant prevYear = Instant.parse("2025-03-04T12:00:00Z");
    assertEquals("Mar 4, 2025", en.relativeDate(prevYear, CLOCK));
    assertEquals("4. März 2025", de.relativeDate(prevYear, CLOCK));

    ZonedDateTime tipTime = NOW.minus(Duration.ofMinutes(300)).atZone(ZoneOffset.UTC);
    assertEquals("Nov 24, 2026, 09:30", en.fullDate(tipTime));
    assertEquals("24. Nov. 2026, 09:30", de.fullDate(tipTime));

    // The filter and paging tests check the English labels in the UI.
    assertEquals("3 von 24", de.commitMatches(3, 24));
    assertEquals("Keine Treffer", de.noMatches());
    assertEquals("Gehe zu Referenz", de.goToRef());
    assertEquals("Remote branch", en.refKind(Kind.REMOTE));
    assertEquals("Remote-Branch", de.refKind(Kind.REMOTE));
    assertEquals("Ältere Commits werden geladen…", de.loadingCommits());
    assertEquals("12 von 24", de.commitsOf(12, 24));
  }

  @Test
  void appendingTwoPagesMatchesOneBuildAndKeepsSelectionAndScroll() throws IOException {
    NeedsText.assumeLoaded();
    List<Commit> all = sampleCommits();

    Harness whole = new Harness(all);
    String selectAndScroll = "size 960 360 scale 2\nframe\npress #row-3\nscroll #rows row 4";
    String expected = step(app(whole), selectAndScroll);

    Harness paged = new Harness(all.subList(0, 12));
    paged.total = all.size();
    paged.onAction = () -> paged.commits.addAll(all.subList(12, all.size()));
    App<Harness> app = app(paged);
    String before = step(app, selectAndScroll);
    String after = step(app, "press label=\"Fetch\"\nframe\nfocus #rows\nadvance 1");

    assertEquals(all.size(), paged.log.graph().size());
    for (int i = 0; i < all.size(); i++) {
      assertEquals(whole.log.graph().column(i), paged.log.graph().column(i), "column at " + i);
      assertEquals(whole.log.graph().color(i), paged.log.graph().color(i), "color at " + i);
      assertEquals(whole.log.graph().text(i), paged.log.graph().text(i), "graph text at " + i);
    }

    assertEquals(3, paged.log.cursor());
    assertEquals(3, paged.log.anchor());

    assertTrue(before.contains("label=\"12 of 24\""), before);
    assertTrue(after.contains("label=\"24 commits\""), after);
    assertEquals(
        rowLine(before, "#row-4 ").replace("pos=5/12", "pos=5/24"),
        rowLine(after, "#row-4 "),
        "scroll position should stay put when a page is appended");
    assertEquals(expected, after);
  }

  @Test
  void scrollingToEndAsksForMoreOncePerPageAndKeepsLoadingRowUnselectable() throws IOException {
    NeedsText.assumeLoaded();
    List<Commit> all = sampleCommits();
    Harness harness = new Harness(all.subList(0, 12));
    harness.total = all.size();
    List<Integer> askedAt = new ArrayList<>();
    harness.onMore = () -> askedAt.add(harness.commits.size());

    App<Harness> app = app(harness);
    step(app, "size 960 360 scale 2\nframe");
    assertTrue(askedAt.isEmpty());
    step(app, "scroll #rows row 12\nframe");
    assertView(app, "loading");

    step(app, """
        wheel #rows 0 200
        frame
        wheel #rows 0 -64
        frame
        wheel #rows 0 200
        frame
        frame
        press #row-11
        frame
        key ArrowDown
        key PageDown
        key End
        frame
        press #loading
        """);

    // Neither the keys nor a press move the selection onto the loading row.
    assertEquals(11, harness.log.cursor());
    assertEquals(11, harness.log.anchor());
    assertEquals(List.of(12), askedAt);

    harness.onAction = () -> harness.commits.addAll(all.subList(12, 18));
    String secondPage = step(app, """
        press label="Fetch"
        frame
        frame
        scroll #rows row 18
        frame
        frame
        wheel #rows 0 200
        frame
        """);
    assertEquals(List.of(12, 18), askedAt);
    assertTrue(secondPage.contains("label=\"18 of 24\""), secondPage);
    assertTrue(secondPage.contains("#loading role=row"), secondPage);

    harness.onAction = () -> {
      harness.commits.addAll(all.subList(18, all.size()));
      harness.onMore = null;
    };
    String complete = step(app, "press label=\"Fetch\"\nframe");
    assertEquals(List.of(12, 18), askedAt);
    assertTrue(complete.contains("label=\"24 commits\""), complete);
    assertFalse(complete.contains("#loading"), complete);
  }

  private static String rowLine(String tree, String prefix) {
    return tree.lines()
        .filter(line -> line.contains(prefix))
        .findFirst()
        .orElseThrow(() -> new AssertionError(prefix + " not found in:\n" + tree));
  }

  @Test
  void contextMenusScopeAndFirstParent() throws IOException {
    NeedsText.assumeLoaded();
    final class MenuHarness {
      final GitLog.State log = new GitLog.State(CLOCK);
      List<Commit> commits = sampleCommits();
      final List<Ref> refs = new ArrayList<>(sampleRefs());
      GitLog.Scope scope = GitLog.Scope.ALL;
      boolean firstParent;
      final List<String> events = new ArrayList<>();

      El view() {
        Theme theme = Theme.CURRENT.get();
        return col()
            .wFull()
            .hFull()
            .fill(theme.surface().window())
            .padding(theme.space().l())
            .child(GitLog.gitLog(
                    log,
                    commits,
                    refs,
                    GitLog.options()
                        .commitMenu(commit -> List.of(
                            Menu.item("Cherry-pick", () -> events.add("pick:" + commit.id())),
                            Menu.item("Copy hash", () -> events.add("copy:" + commit.id()))))
                        .rangeMenu((newer, older) -> List.of(Menu.item(
                            "Compare range",
                            () -> events.add("range:" + newer.id() + ".." + older.id()))))
                        .refMenu(ref -> List.of(Menu.item(
                            "Checkout " + ref.name(),
                            () -> events.add("ref:" + ref.kind() + ":" + ref.name()))))
                        .scope(scope, next -> {
                          scope = next;
                          events.add("scope:" + next.kind() + ":" + next.branch());
                        })
                        .firstParent(firstParent, on -> {
                          firstParent = on;
                          events.add("firstParent:" + on);
                        }),
                    Button.button(
                        Button.Variant.SECONDARY, Symbol.ARROW_DOWNLOAD, "Fetch", () -> {}))
                .grow(1));
      }
    }

    MenuHarness harness = new MenuHarness();
    harness.refs.add(new Ref("main", Kind.BRANCH, "a41f9c2")); // the branch HEAD is on
    App<MenuHarness> app = new App<>(harness, MenuHarness::view);
    app.provide(Theme.CURRENT, ignored -> Theme.DARK);
    app.textRendering(TextRendering.LINUX);

    // Commit menu includes commit items and per-ref submenu.
    String commitMenu = step(app, """
        size 960 571 scale 2
        frame
        frame
        press #row-3 right
        frame
        advance 0.3
        """);
    assertTrue(commitMenu.contains("role=menuitem label=\"Cherry-pick\""), commitMenu);
    assertTrue(
        commitMenu.contains("role=menuitem label=\"Branch feature/query-history\""), commitMenu);

    // Shift+F10 opened the commit menu for the focused row.
    String keyMenu = step(app, """
        press role=menuitem label="Cherry-pick"
        frame
        key F10 shift
        frame
        advance 0.3
        """);
    assertTrue(keyMenu.contains("role=menuitem label=\"Copy hash\""), keyMenu);

    // Secondary press inside the selected range kept the range and opened the range menu.
    String rangeMenu = step(app, """
        press role=menuitem label="Copy hash"
        frame
        press #row-1
        frame
        press #row-3 shift
        frame
        press #row-2 right
        frame
        advance 0.3
        """);
    assertTrue(rangeMenu.contains("role=menuitem label=\"Compare range\""), rangeMenu);
    assertTrue(harness.log.hasRange());
    assertEquals(1, harness.log.rangeStart());
    assertEquals(3, harness.log.rangeEnd());

    // Secondary press on a ref pill opened that ref's menu.
    String refMenu = step(app, """
        press role=menuitem label="Compare range"
        frame
        press label="HEAD → main" right
        frame
        advance 0.3
        """);
    assertTrue(refMenu.contains("role=menuitem label=\"Checkout main\""), refMenu);

    // Scope dropdown shows All branches (checked), Current branch, and local branches (no remotes).
    String scopeMenu = step(app, """
        press role=menuitem label="Checkout main"
        frame
        press role=button label="All branches"
        frame
        advance 0.3
        """);
    assertTrue(
        scopeMenu
            .lines()
            .anyMatch(line ->
                line.contains("role=menuitem label=\"All branches\"") && line.contains("checked")),
        scopeMenu);
    assertTrue(scopeMenu.contains("role=menuitem label=\"Current branch\""), scopeMenu);
    assertTrue(scopeMenu.contains("role=menuitem label=\"main\""), scopeMenu);
    assertTrue(scopeMenu.contains("role=menuitem label=\"feature/er-export\""), scopeMenu);
    assertFalse(scopeMenu.contains("role=menuitem label=\"origin/main\""), scopeMenu);

    // Updated header reflects Current branch and checked First parent toggle.
    String updated = step(app, """
        press role=menuitem label="feature/er-export"
        frame
        press role=button label="feature/er-export"
        frame
        advance 0.3
        frame
        press role=menuitem label="Current branch"
        frame
        press role=button label="First parent"
        """);
    assertTrue(updated.contains("role=button label=\"Current branch\""), updated);
    assertTrue(
        updated
            .lines()
            .anyMatch(line ->
                line.contains("role=button label=\"First parent\"") && line.contains("checked")),
        updated);

    assertEquals(
        List.of(
            "pick:6c0d5a8",
            "copy:6c0d5a8",
            "range:9d2e6b1..6c0d5a8",
            "ref:BRANCH:main",
            "scope:BRANCH:feature/er-export",
            "scope:CURRENT:null",
            "firstParent:true"),
        harness.events);

    // A long branch name leaves the header's tools and actions inside a narrow log.
    harness.scope =
        GitLog.Scope.branch("feature/a-branch-name-much-longer-than-the-header-has-room");
    String narrow = step(app, "size 680 571 scale 2\nframe\nframe\nadvance 1");
    assertTrue(narrow.contains("role=button label=\"More\""), narrow);
    assertTrue(narrow.contains("role=button label=\"Fetch\""), narrow);

    // Menu closes when the commit it opened on disappears from the history.
    assertTrue(step(app, "press #row-0 right\nframe\nadvance 0.3").contains("role=menu"));
    harness.commits = harness.commits.subList(1, harness.commits.size());
    app.invalidate();
    String afterRemove = step(app, "frame\nadvance 1");
    assertFalse(afterRemove.contains("role=menu"), afterRemove);
  }

  private static final Pattern BOUNDS = Pattern.compile(
      "\\s(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)\\s(\\d+(?:\\.\\d+)?)x(\\d+(?:\\.\\d+)?)");

  private static float[] bounds(String line) {
    Matcher m = BOUNDS.matcher(line);
    if (!m.find()) {
      throw new AssertionError("no bounds in: " + line);
    }
    return new float[] {
      Float.parseFloat(m.group(1)),
      Float.parseFloat(m.group(2)),
      Float.parseFloat(m.group(3)),
      Float.parseFloat(m.group(4))
    };
  }

  @Test
  void narrowHeaderMovesFilterAndColumnsScrollSideways() throws IOException {
    NeedsText.assumeLoaded();
    GitLog.State log = new GitLog.State(CLOCK);
    List<Commit> commits = sampleCommits();
    List<Ref> refs = sampleRefs();
    App<GitLog.State> app = new App<>(log, state -> {
      Theme theme = Theme.CURRENT.get();
      return col()
          .wFull()
          .hFull()
          .fill(theme.surface().window())
          .padding(theme.space().l())
          .child(GitLog.gitLog(
                  state,
                  commits,
                  refs,
                  GitLog.options().status("1 vor origin/main"),
                  Button.button(Button.Variant.SECONDARY, "Abrufen", () -> {}),
                  Button.button(Button.Variant.SECONDARY, "Pull", () -> {}),
                  Button.button(Button.Variant.SECONDARY, "Push", () -> {}),
                  Button.button(Button.Variant.SECONDARY, "Branch wechseln", () -> {}))
              .grow(1));
    });
    app.provide(Theme.CURRENT, ignored -> Theme.DARK);
    app.provide(DiagramTexts.CURRENT, ignored -> new GermanDiagramTexts());
    app.textRendering(TextRendering.LINUX);

    float minFilter = Theme.DARK.size().minTabGroup();

    // At 700 px empty, the filter still fits inline; typing a query shows the match count, which
    // would squeeze the field below its minimum, so it drops to the second row while keeping focus.
    String inline700 = step(app, """
        size 700 571 scale 2
        frame
        press #row-0
        """);
    float[] filterInline = bounds(rowLine(inline700, "role=textbox label=\"Commits filtern\""));
    float[] actionInline = bounds(rowLine(inline700, "role=button label=\"Branch wechseln\""));
    assertEquals(actionInline[1], filterInline[1], 1f, "empty filter should fit inline at 700");

    String typed700 = step(app, """
        key F control
        frame
        type "null"
        frame
        key Enter
        frame
        advance 0.5
        """);
    float[] filterTyped = bounds(rowLine(typed700, "role=textbox label=\"Commits filtern\""));
    float[] actionTyped = bounds(rowLine(typed700, "role=button label=\"Branch wechseln\""));
    assertTrue(filterTyped[1] > actionTyped[1], "filter should move below while typing at 700");
    assertTrue(rowLine(typed700, "role=textbox").contains("focused caret 4"), typed700);

    // At 680 px with four German actions: filter stays on the second header row and usably wide.
    String at680 = step(app, """
        size 680 571
        frame
        advance 0.5
        """);
    float[] filter680 = bounds(rowLine(at680, "role=textbox label=\"Commits filtern\""));
    float[] action680 = bounds(rowLine(at680, "role=button label=\"Branch wechseln\""));
    assertTrue(filter680[2] >= minFilter, "filter too narrow at 680: " + filter680[2]);
    assertTrue(filter680[1] > action680[1], "filter should sit below toolbar at 680");

    // At 556 px: no action is clipped, and the columns scroll sideways.
    String at556 = step(app, """
        size 556 571
        frame
        advance 0.5
        """);
    assertView(app, "narrow-556");
    float cardRight556 = 556 - Theme.DARK.space().l() - Theme.DARK.size().stroke();
    float[] action556 = bounds(rowLine(at556, "role=button label=\"Branch wechseln\""));
    assertTrue(
        action556[0] + action556[2] <= cardRight556,
        "last action clipped at 556: " + (action556[0] + action556[2]) + " > " + cardRight556);
    String table556 = rowLine(at556, "#table");
    assertTrue(table556.contains("thumb-x"), table556);
    float[] tableBounds = bounds(table556);

    // Scrolling sideways brings the Commit column header and hashes into the card together.
    String scrolled = step(app, "wheel #table 300 0");
    float[] headerX = bounds(rowLine(scrolled, "#header role=row"));
    float[] row0X = bounds(rowLine(scrolled, "#row-0 role=row"));
    assertEquals(headerX[0], row0X[0], 0.01f, "header and rows should scroll sideways together");
    float[] commitCol = bounds(rowLine(scrolled, "role=columnheader label=\"Commit\""));
    assertTrue(
        commitCol[0] >= tableBounds[0]
            && commitCol[0] + commitCol[2] <= tableBounds[0] + tableBounds[2],
        "Commit column should be inside the table after scrolling right: "
            + rowLine(scrolled, "role=columnheader label=\"Commit\""));

    // Widening back returns the filter inline without losing focus or flip-flopping.
    String wide = step(app, """
        size 960 571
        frame
        advance 0.5
        """);
    String wideStable = step(app, "");
    float[] filterWide = bounds(rowLine(wide, "role=textbox label=\"Commits filtern\""));
    float[] actionWide = bounds(rowLine(wide, "role=button label=\"Branch wechseln\""));
    assertEquals(actionWide[1], filterWide[1], 1f, "filter should return inline at 960");
    assertTrue(rowLine(wide, "role=textbox").contains("focused"), wide);
    assertEquals(wide, wideStable, "wide header should not flip-flop");

    // An action focused while the filter moves back inline keeps the focus; the field does not take
    // it.
    String moved = step(app, """
        size 680 571
        frame
        advance 0.5
        frame
        focus role=button label="Branch wechseln"
        frame
        size 960 571
        frame
        advance 0.5
        """);
    assertTrue(rowLine(moved, "role=button label=\"Branch wechseln\"").contains("focused"), moved);
    assertFalse(rowLine(moved, "role=textbox").contains("focused"), moved);
  }
}
