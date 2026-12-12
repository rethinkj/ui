package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.testing.Elements.find;
import static com.rethinkj.ui.testing.Elements.labeled;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.render.Pixels;
import com.rethinkj.ui.render.Png;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The small parts ({@link Parts}): badges, a breadcrumb, a toolbar with a split and a toggle
 * button, properties and a popover's form, by scripts and the dump; stored images.
 */
class PartsTest implements NeedsText {

  @TempDir
  Path out;

  private static Theme theme(String name) {
    return name.equals("dark") ? Theme.DARK : Theme.LIGHT;
  }

  /** Runs the steps in a window of this size and compares the snap {@code parts-<name>-…}. */
  private String check(
      String name,
      String theme,
      int scale,
      int width,
      int height,
      Function<Parts, El> view,
      String steps)
      throws IOException {
    App<Parts> app = new Parts(theme(theme)).app(view);
    String image = "parts-" + name + "-" + theme + "-" + scale + "x";
    Script.run(
        "size " + width + " " + height + " scale " + scale + "\nframe\nframe\n" + steps
            + "\nadvance 1\nframe\nsnap " + image,
        app,
        out);
    String tree = Files.readString(out.resolve(image + ".tree.txt"));
    Golden.assertMatches(image, Png.decode(Files.readAllBytes(out.resolve(image + ".png"))), tree);
    return tree;
  }

  @ParameterizedTest(name = "{0} at {1}x")
  @CsvSource({"dark, 2", "light, 2"})
  void looksAsStored(String theme, int scale) throws IOException {
    check("badges", theme, scale, 560, 400, Parts::badges, "");
    check("detail", theme, scale, 720, 420, Parts::detail, "");
    check("detail-narrow", theme, scale, 330, 420, Parts::detail, "");
    check(
        "popover",
        theme,
        scale,
        720,
        420,
        Parts::detail,
        "press #filter\nframe\nadvance 0.25\nframe");
  }

  private App<Parts> run(int width, String steps) throws IOException {
    App<Parts> app = new Parts(Theme.DARK).app(Parts::detail);
    Script.run(
        "size " + width + " 420\nframe\nframe\nadvance 1\nframe\n" + steps
            + "\nframe\nadvance 1\nframe",
        app,
        out);
    return app;
  }

  private static App<Parts> more(App<Parts> app, Path out, int width, String steps)
      throws IOException {
    Script.run("size " + width + " 420\n" + steps + "\nframe\nadvance 1\nframe", app, out);
    return app;
  }

  @Test
  void prioritiesKeepTheLastActionReachableAndControlsKeepTheirKeys() throws IOException {
    Toolbar.State tools = new Toolbar.State();
    List<String> log = new ArrayList<>();
    App<Object> app = new App<>(
        new Object(),
        ignored -> col()
            .wFull()
            .hFull()
            .child(Toolbar.toolbar(
                tools,
                "Tools",
                List.of(
                    Toolbar.control(
                        TextField.searchField("", "Search", log::add).w(120),
                        Menu.item("Find", () -> log.add("find"))),
                    Toolbar.text(Symbol.PIN, "Keep selection", () -> log.add("keep")),
                    Toolbar.text(Symbol.PLAY, "Run now", () -> log.add("run")).priority(3)))));
    Script.run("size 500 80\nframe\nframe\nkey Tab\nkey ArrowRight\nframe", app, out);
    assertTrue(app.focused().isEditable(), app.tree().dump());
    Script.run("key Tab\nkey ArrowRight\nframe", app, out);
    assertEquals("Run now", app.focused().label());
    Script.run("size 186 80\nframe\nframe\nadvance 0.3\nframe", app, out);
    assertEquals(
        Theme.DARK.size().control(), labeled(app, "Run now").width(), app.tree().dump());
    assertEquals("Run now", app.focused().label());
    assertFalse(app.tree().dump().contains("#more "));
    Script.run("size 64 80\nframe\nframe\nadvance 0.3\nframe\nkey Enter\nframe", app, out);
    assertEquals(List.of("run"), log);
    assertFalse(app.tree().dump().contains("Keep selection"));
    Script.run(
        "key ArrowRight\nframe\nkey Enter\nframe\nadvance 0.3\nframe\npress role=menuitem label=\"Find\"\nframe",
        app,
        out);
    assertEquals(List.of("run", "find"), log);
    Script.run("size 500 80\nframe\nframe\nadvance 0.3\nframe", app, out);
    assertTrue(labeled(app, "Run now").width() > Theme.DARK.size().control());
  }

  @Test
  void changedMetricsFadeAndKeepDigitsAligned() throws IOException {
    String[] value = {"111"};
    App<Object> app = new App<>(
        new Object(),
        ignored -> col()
            .wFull()
            .hFull()
            .align(Style.Align.START)
            .child(Metric.metric(
                "Items",
                value[0],
                Metric.options().secondary("of 10,000 available").animate())));
    Script.run("size 120 64\nframe", app, out);
    float width = find(app, "value-111").width();
    value[0] = "888";
    app.invalidate();
    app.frame();
    assertTrue(find(app, "value-111").isExiting());
    Script.run("advance 1\nframe", app, out);
    assertFalse(app.tree().dump().contains("111"));
    assertEquals(width, find(app, "value-888").width());
    assertFalse(find(app, "value-888").text().shortened());
  }

  @Test
  void aNarrowToolbarMovesItsEndIntoAMenu() throws IOException {
    App<Parts> app = run(720, "");
    String wide = app.tree().dump();
    assertTrue(wide.contains("label=\"Export\""), wide);
    assertTrue(!wide.contains("label=\"More\""), "everything fits: " + wide);
    more(app, out, 330, "frame\nframe");
    String narrow = app.tree().dump();
    assertTrue(narrow.contains("role=button label=\"More\""), narrow);
    assertTrue(!narrow.contains("role=button label=\"Export\""), narrow);
    more(app, out, 330, """
        press role=button label="More"
        frame
        advance 0.25
        frame
        press role=menuitem label="Export"
        frame""");
    assertEquals("export", app.state().log.getLast(), "the menu runs the same action");
    more(app, out, 240, """
        frame
        frame
        frame
        advance 1
        frame
        press role=button label="More"
        frame
        advance 0.25
        frame
        press role=menuitem label="Wrap values"
        frame""");
    assertTrue(app.state().wrap, "a toggle as a checked item");
    more(app, out, 160, "frame\nframe");
    String smallest = app.tree().dump();
    assertTrue(smallest.contains("role=button label=\"More\""), smallest);
    assertFalse(smallest.contains("role=button label=\"Refresh\""), smallest);
    more(app, out, 160, """
        press role=button label="More"
        frame
        advance 0.25
        frame
        press role=menuitem label="Refresh"
        frame""");
    assertEquals("refresh", app.state().log.getLast(), "even the first item can move to More");
    more(app, out, 720, "frame\nframe");
    assertTrue(app.tree().dump().contains("role=button label=\"Wrap values\" "), "back");
    assertTrue(
        StructureTest.line(app.tree().dump(), "label=\"Wrap values\"").contains(" checked"),
        app.tree().dump());
    assertTrue(app.tree().dump().contains("role=link label=\"localhost\""), "the path expands too");
    assertFalse(app.tree().dump().contains("label=\"Hidden parts\""), app.tree().dump());
  }

  @Test
  void theFirstFrameAfterAResizeShowsWhatFits() throws IOException {
    App<Parts> app = new Parts(Theme.DARK).app(Parts::detail);
    String wide = resized(app, 720);
    assertFalse(wide.contains("label=\"More\""), wide);
    assertFalse(wide.contains("label=\"Hidden parts\""), wide);
    String narrow = resized(app, 330);
    assertTrue(narrow.contains("role=button label=\"More\""), narrow);
    assertFalse(narrow.contains("role=button label=\"Export\""), narrow);
    assertTrue(narrow.contains("role=button label=\"Hidden parts\""), narrow);
    String back = resized(app, 720);
    assertTrue(back.contains("role=button label=\"Export\""), back);
    assertFalse(back.contains("label=\"More\""), back);
    assertFalse(back.contains("label=\"Hidden parts\""), back);
  }

  /** The tree of the first frame at this width, which the next frame leaves as it is. */
  private String resized(App<Parts> app, int width) throws IOException {
    Script.run("size " + width + " 420\nframe", app, out);
    String first = app.tree().dump();
    Script.run("frame", app, out);
    assertEquals(first, app.tree().dump(), "settled in the first frame at " + width);
    return first;
  }

  @Test
  void theToolbarIsOneStopAndTheArrowsGoThroughIt() throws IOException {
    App<Parts> app = run(720, "focus role=link label=\"localhost\"\nkey Tab\nframe");
    assertEquals("Refresh", app.focused().label(), "Tab reaches the first item");
    more(app, out, 720, "key ArrowRight\nframe");
    assertEquals("Run", app.focused().label());
    more(app, out, 720, "key ArrowRight\nkey ArrowRight\nframe");
    assertEquals("Wrap values", app.focused().label(), "past the split's chevron");
    more(app, out, 720, "key Space\nframe");
    assertTrue(app.state().wrap, "Space presses it");
    more(app, out, 720, "key End\nframe");
    assertEquals("Export", app.focused().label());
    more(app, out, 720, "key ArrowRight\nframe");
    assertEquals("Refresh", app.focused().label(), "around the end");
    more(app, out, 720, "key Tab\nframe");
    assertEquals("filter", app.focused().key(), "Tab leaves the toolbar");
    more(app, out, 720, "key Tab shift\nframe");
    assertEquals("Refresh", app.focused().label(), "and comes back where it was");
  }

  @Test
  void theSplitButtonRunsAndOpensItsMenu() throws IOException {
    App<Parts> app = run(720, "press #main\nframe");
    assertEquals("run", app.state().log.getLast());
    more(app, out, 720, """
        press label="More Run"
        frame
        advance 0.25
        frame
        press role=menuitem label="Explain"
        frame""");
    assertEquals("explain", app.state().log.getLast());
  }

  @Test
  void theBreadcrumbGoesUpOpensWhatIsInsideAndShortens() throws IOException {
    App<Parts> app = run(720, "");
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=navigation label=\"Breadcrumb\""), dump);
    assertTrue(
        StructureTest.line(dump, "label=\"orders_by_customer_and_month\"").contains("role=link")
            && StructureTest.line(dump, "label=\"orders_by_customer_and_month\"")
                .contains(" current"),
        dump);
    more(app, out, 720, "press role=button label=\"Inside public\"\nframe\nadvance 0.25\nframe");
    assertTrue(
        StructureTest.line(app.tree().dump(), "label=\"Inside public\"").contains(" expanded"),
        app.tree().dump());
    more(app, out, 720, "press role=menuitem label=\"customers\"\nframe");
    assertEquals("table customers", app.state().log.getLast());
    more(app, out, 720, "focus role=link label=\"localhost\"\nframe");
    more(app, out, 720, "key Tab shift\nkey Tab\nframe");
    assertEquals("localhost", app.focused().label(), "one stop, at the first part");
    more(app, out, 720, "key ArrowRight\nframe");
    assertEquals("shop", app.focused().label());
    more(app, out, 720, "key Enter\nframe\nframe");
    assertEquals("crumb shop", app.state().log.getLast());
    assertEquals(2, app.state().path.size());

    App<Parts> narrow = run(200, "frame");
    String shortened = narrow.tree().dump();
    assertTrue(shortened.contains("role=button label=\"Hidden parts\""), shortened);
    assertTrue(!shortened.contains("label=\"localhost\""), shortened);
    assertTrue(
        StructureTest.line(shortened, "label=\"orders_by_customer_and_month\"")
            .contains(" current"),
        "the current part stays even when it is wider than the breadcrumb: " + shortened);
    more(narrow, out, 200, """
        press label="Hidden parts"
        frame
        advance 0.25
        frame
        press role=menuitem label="localhost"
        frame""");
    assertEquals("crumb localhost", narrow.state().log.getLast());
  }

  @Test
  void theBreadcrumbsTabStopStaysOnItsPartWhileTheEllipsisComesAndGoes() throws IOException {
    App<Parts> app =
        run(720, "focus role=link label=\"localhost\"\nkey ArrowRight\nframe\nkey ArrowRight");
    assertEquals("public", app.focused().label());
    assertEquals("public", tabStop(app, 420), "the ellipsis came before it");
    assertEquals("public", tabStop(app, 720), "and went");
    assertEquals("localhost", tabStop(app, 480), "public went into it: the part visited before");
    assertEquals("localhost", tabStop(app, 720));
    more(app, out, 720, "key ArrowRight\nframe\nkey ArrowRight\nframe\nkey Enter\nframe");
    assertEquals("Inside public", tabStop(app, 720), "public became the current place");
    more(app, out, 720, "key ArrowLeft\nframe");
    assertEquals("Inside public", tabStop(app, 300), "shop went into it: the one visited before");
  }

  /** The focused element at this width, after asserting that Tab comes back to it from outside. */
  private String tabStop(App<Parts> app, int width) throws IOException {
    Script.run("size " + width + " 420\nframe\nframe\nadvance 1\nframe", app, out);
    String focused = app.focused().label();
    Script.run("key Tab shift\nframe\nkey Tab\nframe", app, out);
    assertEquals(focused, app.focused().label(), "the stop for Tab at " + width);
    return focused;
  }

  @Test
  void aBreadcrumbFitsItsTextAsShapedAtTheWindowsScale() throws IOException {
    List<Breadcrumb.Crumb> crumbs = List.of(
        Breadcrumb.crumb("Projects", () -> {}),
        Breadcrumb.crumb("shared-internationalization-and-localization-settings", null));
    App<Breadcrumb.State> app = new App<>(
        new Breadcrumb.State(), s -> col().w(410).child(Breadcrumb.breadcrumb(s, crumbs)));
    Script.run("size 450 40 scale 1.25\nframe\nframe\nframe", app, out);
    String dump = app.tree().dump();
    assertTrue(
        dump.contains("label=\"Hidden parts\""),
        "shaped at 1.25 the path is wider than at 1, so Projects gives way: " + dump);
  }

  @Test
  void aBreadcrumbHidesItsMiddleBeforeItsStart() throws IOException {
    Theme t = Theme.DARK;
    List<Breadcrumb.Crumb> crumbs = List.of(
        Breadcrumb.crumb("first", () -> {}),
        Breadcrumb.crumb("middle", () -> {}),
        Breadcrumb.crumb("current", null));
    float[] width = {400};
    App<Breadcrumb.State> app = new App<>(
        new Breadcrumb.State(), s -> col().w(width[0]).child(Breadcrumb.breadcrumb(s, crumbs)));
    Script.run("size 400 100\nframe\nframe", app, out);
    Breadcrumb.State state = app.state();
    width[0] = (float)
        Math.ceil(Breadcrumb.width(t, crumbs.get(0), false, state.text(t, crumbs.get(0), false))
            + Breadcrumb.moreWidth(t)
            + Breadcrumb.width(t, crumbs.get(2), true, state.text(t, crumbs.get(2), true))
            + 2 * t.space().xs());
    app.invalidate();
    Script.run("frame\nframe", app, out);
    String dump = app.tree().dump();
    assertTrue(dump.contains("label=\"first\""), dump);
    assertFalse(dump.contains("label=\"middle\""), dump);
    width[0] -= t.space().xs();
    app.invalidate();
    Script.run("frame\nframe", app, out);
    dump = app.tree().dump();
    assertFalse(dump.contains("label=\"first\""), dump);
    assertTrue(dump.contains("label=\"current\""), dump);
  }

  @Test
  void propertiesSayTheirValuesAndCopyThem() throws IOException {
    App<Parts> app = run(720, "move label=\"Rows\"\nframe");
    String dump = app.tree().dump();
    more(app, out, 720, "press label=\"Copy Rows\"\nframe");
    assertTrue(
        StructureTest.line(dump, "role=listitem label=\"Rows\"").contains("value=\"1,000,000\""),
        dump);
    assertEquals("1,000,000", app.state().clipboard.read());
    String copied = app.tree().dump();
    assertTrue(copied.contains("role=tooltip label=\"Copied\""), copied);
    assertTrue(copied.contains("text label=\"checkmark\""), "a check for a moment");
    more(app, out, 720, "advance 2\nframe\nadvance 1\nframe");
    assertTrue(!app.tree().dump().contains("label=\"checkmark\""), "the copy icon back");
    more(app, out, 720, "press label=\"Owner\"\nframe");
    assertTrue(
        app.focused() == null
            || app.focused().isEditable() == false
            || "shop_admin".equals(app.focused().text().string()),
        "a press selects in the value");
  }

  private static void pressPopoverPadding(App<?> app) {
    El popover = app.tree().shownOverlays().stream()
        .filter(el -> "popover".equals(el.key()))
        .findFirst()
        .orElseThrow();
    float x = popover.x() + 4;
    float y = popover.y() + 4;
    app.pointerDown(x, y);
    app.pointerUp(x, y);
    app.frame();
  }

  @Test
  void thePopoverTakesTheFocusAndGivesItBack() throws IOException {
    App<Parts> app = run(720, "focus #filter\nkey Enter\nframe\nadvance 0.25\nframe");
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=dialog label=\"Filter rows\""), dump);
    assertEquals("column", app.focused().key(), "the first field has the focus");
    pressPopoverPadding(app);
    assertEquals("popover", app.focused().key(), "a press on its padding keeps the focus in it");
    more(app, out, 720, "key Escape\nframe\nadvance 0.25\nframe");
    assertTrue(!app.state().filter.isOpen());
    assertEquals("filter", app.focused().key(), "back on the button");
    more(app, out, 720, "press #filter\nframe\nadvance 0.25\nframe\npress #apply\nframe");
    assertEquals("apply status", app.state().log.getLast());
    more(app, out, 720, "press #filter\nframe\nadvance 0.25\nframe\npress 700,400\nframe");
    assertTrue(!app.state().filter.isOpen(), "a press outside closes it");
  }

  @Test
  void aRemovableBadgeHasACrossAndAPressableOneIsAButton() throws IOException {
    App<Parts> app = new Parts(Theme.DARK).app(Parts::badges);
    Script.run("""
        size 560 360
        frame
        press label="Remove status = paid"
        frame
        press #add
        frame""", app, out);
    assertEquals(java.util.List.of("total > 100"), app.state().filters);
    assertEquals("add", app.state().log.getLast());
    assertEquals(null, app.focused(), "neither takes the focus from a press");
    String dump = app.tree().dump();
    assertTrue(StructureTest.line(dump, "label=\"Add filter\"").contains("role=button"), dump);
    assertTrue(!StructureTest.line(dump, "label=\"bigint\"").contains("role="), dump);
  }

  @Test
  void anAvatarHasTheInitialsAndTheColorOfItsName() throws IOException {
    assertEquals("PE", Avatar.initials("prod-eu"));
    assertEquals("L", Avatar.initials("localhost"));
    assertEquals("R2", Avatar.initials("replica 2"));
    assertEquals("", Avatar.initials("--"));
    int hue = Avatar.color(Theme.DARK.badge().avatars(), "staging");
    for (Theme theme : List.of(Theme.DARK, Theme.LIGHT)) {
      assertEquals(
          theme.avatarStyle(hue).fill(),
          Theme.CURRENT.with(theme, () -> Avatar.avatar("staging").fill()),
          "the same name keeps its hue across themes");
    }
    App<Parts> app = new Parts(Theme.DARK).app(Parts::badges);
    Script.run("size 560 400\nframe", app, out);
    String dump = app.tree().dump();
    assertTrue(StructureTest.line(dump, "label=\"staging\"").contains("role=img"), dump);
    assertTrue(dump.contains("text \"PE\""), dump);
  }

  @Test
  void aToolbarThatChangesLeavesTheFocusWhereTabTookIt() throws IOException {
    final class Tools {
      final Toolbar.State toolbar = new Toolbar.State();
      boolean first = true;

      El view() {
        List<Toolbar.Item> items = new ArrayList<>();
        if (first) {
          items.add(Toolbar.text(null, "A", () -> {}));
        }
        items.add(Toolbar.text(null, "B", () -> {}));
        return col()
            .wFull()
            .hFull()
            .children(
                Toolbar.toolbar(toolbar, "Tools", items),
                TextField.textField("", "Editor", v -> {}).key("editor"))
            .onKey(k -> {
              if (!k.name().equals("F2")) {
                return false;
              }
              first = false;
              return true;
            });
      }
    }
    App<Tools> app = new App<>(new Tools(), Tools::view);
    Script.run("size 400 200\nframe\nframe\nkey Tab\nkey ArrowRight\nkey Tab\nframe\n", app, out);
    assertEquals("editor", app.focused().key());
    Script.run("key F2\nframe\nframe\n", app, out);
    assertEquals("editor", app.focused().key(), "the toolbar's change moved nothing");
    Script.run("key Tab shift\nkey End\nframe\n", app, out);
    assertEquals("B", app.focused().label(), "the keys still move in the toolbar");
  }

  @Test
  void toolbarMenuItemWorksInGroupAndBecomesSubmenuInMore() throws IOException {
    final class MenuBar {
      final Toolbar.State toolbar = new Toolbar.State();
      final Menu.State branchMenu = new Menu.State();
      String chosen;

      El view() {
        return col()
            .wFull()
            .hFull()
            .child(Toolbar.toolbar(
                toolbar,
                "History",
                List.of(
                    Toolbar.text(null, "Refresh", () -> {}),
                    Toolbar.group(Toolbar.menu(
                        Symbol.BRANCH,
                        "All branches",
                        branchMenu,
                        List.of(
                            Menu.item("All branches", () -> chosen = "all").checked(true),
                            Menu.item("main", () -> chosen = "main")))))));
      }
    }

    MenuBar state = new MenuBar();
    App<MenuBar> app = new App<>(state, MenuBar::view);
    Script.run("""
        size 360 180
        frame
        frame
        press role=button label="All branches"
        frame
        advance 0.3
        frame
        press role=menuitem label="main"
        frame
        """, app, out);
    assertEquals("main", state.chosen);

    Script.run("""
        size 120 180
        frame
        frame
        advance 1
        frame
        press role=button label="More"
        frame
        advance 0.3
        frame
        """, app, out);
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=menuitem label=\"All branches\""), dump);
    assertFalse(state.branchMenu.isOpen());

    state.chosen = null;
    Script.run("""
        press role=menuitem label="All branches"
        frame
        advance 0.3
        frame
        press role=menuitem label="main"
        frame
        """, app, out);
    assertEquals("main", state.chosen, "the submenu in More chooses");
  }

  @Test
  void escapeClosesAPopoverWithNothingToFocusInItAndGivesTheFocusBack() throws IOException {
    Popover.State state = new Popover.State();
    App<Popover.State> app = new App<>(
        state,
        s -> col()
            .wFull()
            .hFull()
            .child(Popover.popover(
                Button.button(Button.Variant.SECONDARY, "Details", s::toggle).key("details"),
                s,
                "Details",
                Label.label("Read-only information"))));
    Script.run("size 400 200\nframe\n", app, out);
    assertTrue(
        StructureTest.line(app.tree().dump(), "#details ").contains(" expanded=false"),
        app.tree().dump());
    Script.run("focus #details\nkey Enter\nframe\n", app, out);
    assertEquals("popover", app.focused().key(), "the popover itself took the focus");
    String open = StructureTest.line(app.tree().dump(), "#details ");
    assertTrue(open.contains(" expanded") && !open.contains("expanded=false"), open);
    Script.run("key Escape\nframe\nadvance 1\nframe\n", app, out);
    assertFalse(state.isOpen());
    assertEquals("details", app.focused().key());
    assertTrue(
        StructureTest.line(app.tree().dump(), "#details ").contains(" expanded=false"),
        app.tree().dump());
  }

  @Test
  void aBlankPressInAPopoverWithOnlySkipTabContentKeepsTheFocus() throws IOException {
    Popover.State state = new Popover.State();
    App<Popover.State> app = new App<>(
        state,
        s -> col()
            .wFull()
            .hFull()
            .child(Popover.popover(
                Button.button(Button.Variant.SECONDARY, "Details", s::toggle).key("details"),
                s,
                "Details",
                TextField.textField("shop_admin", "Owner", null)
                    .readOnly()
                    .skipTab()
                    .key("owner"))));
    Script.run(
        "size 400 200\nframe\nfocus #details\nkey Enter\nframe\nadvance 0.25\nframe\n", app, out);
    assertEquals("owner", app.focused().key(), "opening focuses the read-only field");
    pressPopoverPadding(app);
    assertEquals("popover", app.focused().key(), "a press on its padding keeps the focus in it");
    Script.run("key Escape\nframe\nadvance 1\nframe\n", app, out);
    assertFalse(state.isOpen(), "Escape closes it");
    assertEquals("details", app.focused().key(), "and gives the focus back");
  }

  @Test
  void theContentOfAFlushPopoverMeetsItsBorder() throws IOException {
    Theme theme = Theme.DARK;
    Popover.State state = new Popover.State();
    App<Popover.State> app = new App<>(
        state,
        s -> col()
            .wFull()
            .hFull()
            .padding(theme.space().l())
            .fill(theme.surface().window())
            .child(Popover.flush(
                Button.button(Button.Variant.SECONDARY, "Picker", s::toggle).key("picker"),
                s,
                Side.BOTTOM,
                Style.Align.START,
                "Picker",
                col()
                    .key("body")
                    .w(120)
                    .h(40)
                    .fill(theme.accent().color())
                    .child(El.el().h(20))
                    .child(Divider.divider().key("sep")))));
    // at 1.5 the content's edges fall between pixels, where it must still meet the border
    Script.run(
        "size 300 200 scale 1.5\nframe\npress #picker\nframe\nadvance 0.25\nframe\nsnap flush\n",
        app,
        out);
    String dump = app.tree().dump();
    float[] panel = StructureTest.rect(StructureTest.line(dump, "#popover "));
    float[] sep = StructureTest.rect(StructureTest.line(dump, "#sep "));
    Pixels image = Png.decode(Files.readAllBytes(out.resolve("flush.png")));
    int left = Math.round(panel[0] * 1.5f); // the border's column and row, 1 pixel wide at 1.5
    int top = Math.round(panel[1] * 1.5f);
    int accent = theme.accent().color();
    assertEquals(accent, image.argb(left + 1, top + 15), "the fill meets the left border");
    assertEquals(accent, image.argb(left + 30, top + 1), "the fill meets the top border");
    assertNotEquals(accent, image.argb(left + 30, top), "the top border stays visible");
    assertNotEquals(accent, image.argb(left + 2, top + 1), "the rounded corner stays visible");
    int divider = Math.round(sep[1] * 1.5f);
    assertEquals(
        image.argb(left + 30, divider), image.argb(left + 1, divider), "the divider meets it");
  }

  @Test
  void aMenuInAPopoverClosesFirstAndCanCloseItsPopover() throws IOException {
    final class Switcher {
      final Popover.State popover = new Popover.State();
      final Menu.State menu = new Menu.State();
      final List<String> branches = List.of("main", "release");
      String chosen;
      int outsidePresses;

      void rebase(String branch) {
        chosen = branch;
        popover.close();
      }

      El view() {
        El list = NavList.navList(
                branches.size(),
                index -> NavList.item(branches.get(index))
                    .key("row-" + index)
                    .contextMenu(
                        menu,
                        List.of(Menu.submenu(
                            "More",
                            List.of(
                                Menu.item("Rebase", () -> rebase(branches.get(index))),
                                Menu.item("Delete", null))))),
                0,
                index -> {})
            .key("list")
            .w(180)
            .h(120);
        return col()
            .wFull()
            .hFull()
            .padding(16)
            .children(
                Popover.popover(
                    Button.button(Button.Variant.SECONDARY, "Branches", popover::toggle)
                        .key("branches"),
                    popover,
                    "Branches",
                    list),
                Button.button(Button.Variant.SECONDARY, "Outside", () -> outsidePresses++)
                    .key("outside")
                    .absolute(400, 270)); // away from the popover and its menus
      }
    }
    Switcher state = new Switcher();
    App<Switcher> app = new App<>(state, Switcher::view);
    String openMenu = """
        press #row-1 right
        frame
        advance 0.25
        frame
        press role=menuitem label="More"
        frame
        advance 0.25
        frame
        """;
    Script.run(
        "size 500 320\nframe\nfocus #branches\nkey Enter\nframe\nadvance 0.25\nframe\n"
            + openMenu
            + "press role=menuitem label=\"Delete\"\nframe\n",
        app,
        out);
    assertTrue(state.popover.isOpen(), "a press in the submenu keeps the popover");
    assertEquals(0, state.menu.submenu());
    assertEquals("submenu", app.focused().key());

    Script.run("key Escape\nframe\nadvance 0.25\nframe\n", app, out);
    assertEquals(-1, state.menu.submenu(), "Escape closes the submenu first");
    assertTrue(state.menu.isOpen());
    assertEquals("menu", app.focused().key());
    Script.run("key Escape\nframe\nadvance 0.25\nframe\n", app, out);
    assertFalse(state.menu.isOpen(), "the next Escape closes the menu");
    assertTrue(state.popover.isOpen());
    assertEquals("list", app.focused().key());
    Script.run("key Escape\nframe\nadvance 0.25\nframe\n", app, out);
    assertFalse(state.popover.isOpen(), "the next Escape closes the popover");
    assertEquals("branches", app.focused().key());

    Script.run(
        "key Enter\nframe\nadvance 0.25\nframe\n"
            + openMenu
            + "press role=menuitem label=\"Rebase\"\nframe\nadvance 1\nframe\n",
        app,
        out);
    assertEquals("release", state.chosen);
    assertFalse(state.menu.isOpen());
    assertFalse(state.popover.isOpen(), "an item's handler closes the popover too");
    assertTrue(app.tree().shownOverlays().isEmpty());
    assertEquals("branches", app.focused().key());

    Script.run(
        "key Enter\nframe\nadvance 0.25\nframe\n"
            + openMenu
            + "press #outside\nframe\nadvance 1\nframe\n",
        app,
        out);
    assertFalse(state.menu.isOpen());
    assertFalse(state.popover.isOpen(), "a press outside closes the menu and the popover");
    assertTrue(app.tree().shownOverlays().isEmpty());
    assertEquals(0, state.outsidePresses);
  }
}
