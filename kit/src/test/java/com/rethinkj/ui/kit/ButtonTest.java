package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Button.Variant.GHOST;
import static com.rethinkj.ui.kit.Button.Variant.PRIMARY;
import static com.rethinkj.ui.kit.Button.Variant.SECONDARY;
import static com.rethinkj.ui.kit.Button.button;
import static com.rethinkj.ui.kit.Theme.over;
import static com.rethinkj.ui.kit.Workbench.dumpLine;
import static com.rethinkj.ui.kit.Workbench.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The options of {@link Button}: off, busy, the tones, the shortcut, and the keys of the split and
 * menu buttons.
 */
class ButtonTest {

  private static final Theme T = Theme.DARK;

  @TempDir
  Path out;

  @BeforeEach
  void needsText() {
    TextLibraries.assumeLoaded();
  }

  static final class Clicks {
    int presses;
    int chosen;
    final Menu.State menu = new Menu.State();
    final Button.Confirm confirm = new Button.Confirm();

    void press() {
      presses++;
    }
  }

  private static App<Clicks> app(Function<Clicks, El> button) {
    App<Clicks> app = new App<>(new Clicks(), s -> row().padding(16).child(button.apply(s)));
    app.textRendering(TextRendering.LINUX);
    return app;
  }

  private void run(App<?> app, String steps) throws IOException {
    Script.run("size 320 200\nframe\n" + steps + "\nframe", app, out);
  }

  @Test
  void aTextTooLongForItsButtonEndsInAnEllipsisAndShowsWholeInATooltip() throws IOException {
    String text = "Export public.customer_addresses as CSV";
    App<Clicks> app = app(s -> row()
        .children(
            button(SECONDARY, text, s::press).key("narrow").w(120),
            button(SECONDARY, "Save", s::press).key("fits").w(120)));
    run(app, "move #narrow\nframe\nadvance 1\nframe");
    String dump = app.tree().dump();
    float[] button = StructureTest.rect(dumpLine(app, "narrow"));
    float[] label = StructureTest.rect(StructureTest.line(dump, "text \"" + text + "\""));
    assertEquals(120, button[2]);
    assertTrue(
        label[0] >= button[0] && label[0] + label[2] <= button[0] + button[2],
        "the text stays inside: " + dump);
    assertTrue(find(app, "narrow").children().getLast().text().shortened(), dump);
    assertTrue(dump.contains("role=tooltip label=\"" + text + "\""), dump);

    run(app, "move #fits\nframe\nadvance 1\nframe");
    assertFalse(app.tree().dump().contains("role=tooltip"), "a text that fits needs none");
  }

  @Test
  void aButtonThatIsOffIsAsOneWithoutAHandler() throws IOException {
    App<Clicks> off =
        app(s -> button(SECONDARY, "Save", s::press, Button.options().state(Button.State.DISABLED))
            .key("b"));
    App<Clicks> none = app(s -> button(SECONDARY, "Save", null).key("b"));
    run(off, "key Tab\nframe\npress #b\nkey Enter");
    run(none, "key Tab\nframe\npress #b\nkey Enter");
    assertEquals(none.tree().dump(), off.tree().dump());
    assertEquals(0, off.state().presses);
    assertTrue(dumpLine(off, "b").contains(" disabled"), dumpLine(off, "b"));
    assertFalse(dumpLine(off, "b").contains("focused"), dumpLine(off, "b"));
  }

  @Test
  void aPressOnAButtonThatIsOffLeavesTheFocusWhereItIs() throws IOException {
    App<Clicks> app = new App<>(
        new Clicks(),
        s -> row()
            .padding(16)
            .focusable()
            .key("pane")
            .child(El.el().focusable().key("editor").w(40).h(24))
            .child(button(SECONDARY, "Save", null).key("b")));
    app.textRendering(TextRendering.LINUX);
    run(app, "focus #editor\npress #b");
    assertEquals("editor", app.focused().key());
  }

  @Test
  void aBusyTextShowsAfterTheSpinnerAndTheButtonKeepsItsWidth() throws IOException {
    boolean[] busy = {false};
    App<Clicks> app = app(s -> row()
        .child(button(
                PRIMARY,
                "Save",
                busy[0] ? null : s::press,
                Button.options()
                    .state(busy[0] ? Button.State.BUSY : Button.State.READY)
                    .busyText("Saving…"))
            .key("b"))
        .child(Button.menu(
                SECONDARY,
                "Export",
                s.menu,
                List.of(Menu.item("CSV", () -> {})),
                Button.options()
                    .state(busy[0] ? Button.State.BUSY : Button.State.READY)
                    .busyText("Exporting…"))
            .key("menu")));
    String size = "size 320 200 scale 1.25\nframe\n"; // where a text may round a pixel wider
    Script.run(size, app, out);
    float ready = StructureTest.rect(dumpLine(app, "b"))[2];
    float menu = StructureTest.rect(dumpLine(app, "menu"))[2];
    busy[0] = true;
    app.invalidate();
    // Past the spring of a change of width, which would else hide it.
    Script.run(size + "key Tab\nframe\nkey Enter\nframe\nadvance 1\nframe", app, out);
    String line = dumpLine(app, "b");
    assertTrue(line.contains("label=\"Save\"") && line.contains(" busy"), line);
    assertTrue(line.contains("focused"), "busy also without a handler: " + line);
    assertTrue(app.tree().dump().contains("text \"Saving…\""), app.tree().dump());
    assertEquals(ready, StructureTest.rect(line)[2], "the wider text's width in both states");
    assertEquals(menu, StructureTest.rect(dumpLine(app, "menu"))[2], "also with a chevron");
    assertEquals(0, app.state().presses);
  }

  @Test
  void aShortcutShowsAfterTheLabelInTheTooltip() throws IOException {
    App<Clicks> app = app(s -> row()
        .child(Button.icon(
                GHOST,
                Symbol.HISTORY,
                "History",
                s::press,
                Button.options().shortcut(Key.CONTROL, "H"))
            .key("icon"))
        .child(button(
                SECONDARY,
                "Commit",
                s::press,
                Button.options().shortcut(Key.CONTROL | Key.SHIFT, "C"))
            .key("text")));
    run(app, "move #icon\nframe\nadvance 1\nframe");
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=tooltip label=\"History\""), dump);
    assertTrue(dump.contains("text \"Ctrl\"") && dump.contains("text \"H\""), dump); // keycaps
    run(app, "move #text\nframe\nadvance 1\nframe");
    dump = app.tree().dump();
    assertTrue(
        dump.contains(" label=\"Ctrl+Shift+C\" ") && dump.contains("text \"Shift\""),
        "also where the text fits: " + dump);
  }

  @Test
  void aBusyIconButtonShowsASpinnerAndTakesNoPress() throws IOException {
    App<Clicks> app = app(s -> Button.icon(
            GHOST,
            Symbol.ARROW_CLOCKWISE,
            "Refresh",
            s::press,
            Button.options().state(Button.State.BUSY))
        .key("b"));
    run(app, "key Tab\nframe\nkey Enter\nkey Space\npress #b");
    String line = dumpLine(app, "b");
    assertTrue(line.contains("label=\"Refresh\"") && line.contains(" busy"), line);
    assertTrue(line.contains("focused"), line);
    assertEquals(0, app.state().presses);
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=progressbar"), dump);
    assertFalse(dump.contains("arrow_clockwise"), "the spinner in the icon's place: " + dump);
  }

  @Test
  void theDangerToneColorsEachVariant() throws IOException {
    Theme.Danger d = T.danger();
    Theme.Surfaces s = T.surface();
    App<Clicks> app = app(c -> row()
        .child(button(PRIMARY, "Drop", c::press, danger()).key("p"))
        .child(button(SECONDARY, "Discard", c::press, danger()).key("s"))
        .child(button(GHOST, "Delete", c::press, danger()).key("g"))
        .child(button(PRIMARY, "Off", c::press, danger().state(Button.State.DISABLED))
            .key("o")));
    run(app, "");
    El primary = find(app, "p");
    assertEquals(d.color(), primary.fill());
    assertEquals(d.onColor(), primary.children().getFirst().text().color());
    assertEquals(d.ring(), (int) primary.focusRing());
    El secondary = find(app, "s");
    assertEquals(s.raised(), secondary.fill());
    assertEquals(d.text(), secondary.children().getFirst().text().color());
    assertEquals(d.text(), find(app, "g").children().getFirst().text().color());
    assertEquals(
        T.text().disabled(), find(app, "o").children().getFirst().text().color());
    run(app, "move #p\nframe\nadvance 1");
    assertEquals(d.hover(), find(app, "p").fill());
    run(app, "move #s\nframe\nadvance 1");
    assertEquals(over(s.raised(), s.hover()), find(app, "s").fill());
  }

  @Test
  void statusAndAccentTonesColorTheIconOfSecondaryAndGhostButtonsAlone() throws IOException {
    Map<Button.Tone, Integer> tones = Map.of(
        Button.Tone.SUCCESS, T.status().success(),
        Button.Tone.WARNING, T.status().warning(),
        Button.Tone.ACCENT, T.accent().edge());
    for (var tone : tones.entrySet()) {
      Function<Symbol, Button.Options> with =
          icon -> Button.options().tone(tone.getKey()).icon(icon);
      App<Clicks> app = app(c -> row()
          .child(button(PRIMARY, "Run", c::press, with.apply(Symbol.PLAY)).key("p"))
          .child(
              button(SECONDARY, "Apply", c::press, with.apply(Symbol.CHECKMARK)).key("s"))
          .child(button(GHOST, "Off", null, with.apply(Symbol.CHECKMARK)).key("o"))
          .child(Button.icon(GHOST, Symbol.ARROW_UNDO, "Undo", c::press, with.apply(null))
              .key("i"))
          .child(Button.menu(
                  GHOST, "Export", c.menu, List.of(Menu.item("CSV", c::press)), with.apply(null))
              .key("m")));
      run(app, "");
      El primary = find(app, "p");
      assertEquals(T.accent().color(), primary.fill());
      assertEquals(T.text().onAccent(), primary.children().getFirst().text().color());
      El secondary = find(app, "s");
      assertEquals(tone.getValue(), secondary.children().get(0).text().color());
      assertEquals(T.text().primary(), secondary.children().get(1).text().color());
      assertEquals(T.accent().edge(), (int) secondary.focusRing());
      assertEquals(
          T.text().disabled(), find(app, "o").children().getFirst().text().color());
      assertEquals(tone.getValue(), find(app, "i").children().getFirst().text().color());
      assertEquals(T.text().muted(), find(app, "m").children().getLast().text().color());
    }
  }

  @Test
  void enterAndSpaceShowTheButtonPressedWhileHeld() throws IOException {
    App<Clicks> app = app(c -> button(SECONDARY, "Save", c::press).key("b"));
    run(app, "key Tab\nframe\nkey Space down\nframe\nadvance 1");
    Theme.Surfaces s = T.surface();
    assertEquals(over(s.raised(), s.pressed()), find(app, "b").fill());
    assertEquals(1, app.state().presses);
    run(app, "key Space up\nframe\nadvance 1");
    assertEquals(s.raised(), find(app, "b").fill());
  }

  private static App<Clicks> split(Button.Options o) {
    return app(c -> Button.split(
        SECONDARY,
        "Run",
        c::press,
        c.menu,
        List.of(
            Menu.item("Run selection", () -> c.chosen = 1),
            Menu.item("Explain", () -> c.chosen = 2),
            Menu.separator(),
            Menu.item("Profile", null)),
        o));
  }

  @Test
  void theKeysOnTheChevronOpenItsMenuAtTheFirstOrLastItem() throws IOException {
    App<Clicks> app = split(Button.options());
    run(app, "focus #arrow\nkey ArrowDown");
    assertTrue(app.state().menu.isOpen());
    assertEquals(0, app.state().menu.active());
    run(app, "advance 1\nframe\nkey Escape\nframe\nfocus #arrow\nkey ArrowUp");
    assertTrue(app.state().menu.isOpen());
    assertEquals(1, app.state().menu.active(), "the last enabled item, past a disabled one");
    run(app, "advance 1\nframe\nkey Enter");
    assertEquals(2, app.state().chosen);
    run(app, "advance 1\nframe\nfocus #arrow\nkey Enter");
    assertEquals(0, app.state().menu.active(), "Enter: the first");
    run(app, "advance 1\nframe\nkey Escape\nframe\nfocus #arrow\nkey Space");
    assertEquals(0, app.state().menu.active(), "Space: the first");
    run(app, "advance 1\nframe\nkey Escape\nframe\npress #arrow");
    assertTrue(app.state().menu.isOpen());
    assertEquals(-1, app.state().menu.active(), "the pointer: none");
    run(app, "advance 1\nframe\npress #main\nframe");
    assertFalse(app.state().menu.isOpen(), "a press on the main half closes the menu");
    assertEquals(0, app.state().presses, "and presses nothing");
  }

  @Test
  void aBusySplitButtonIsBusyInItsMainHalfAndStillOpensItsMenu() throws IOException {
    App<Clicks> app = split(Button.options().state(Button.State.BUSY));
    run(app, "press #main\nkey Enter");
    assertEquals(0, app.state().presses);
    assertTrue(dumpLine(app, "main").contains(" busy"), dumpLine(app, "main"));
    run(app, "press #arrow");
    assertTrue(app.state().menu.isOpen());
  }

  @Test
  void aSplitButtonTurnedOffWhileItsMenuIsOpenClosesItAndChoosesNothing() throws IOException {
    boolean[] off = {false};
    App<Clicks> app = app(c -> Button.split(
        SECONDARY,
        "Run",
        c::press,
        c.menu,
        List.of(Menu.item("Explain", () -> c.chosen = 2)),
        Button.options().state(off[0] ? Button.State.DISABLED : Button.State.READY)));
    run(app, "press #arrow\nframe\nadvance 1");
    assertTrue(app.state().menu.isOpen());
    off[0] = true;
    app.invalidate();
    run(app, "key ArrowDown\nkey Enter");
    assertEquals(0, app.state().chosen, "the menu is gone with its items");
    assertFalse(app.state().menu.isOpen());
    run(app, "advance 1"); // past the fade
    assertFalse(app.tree().dump().contains("role=menu"), app.tree().dump());
  }

  @Test
  void aMenuButtonOpensItsMenuAndIsOffWithoutAnEnabledItem() throws IOException {
    App<Clicks> app = app(c -> row()
        .child(Button.menu(
                SECONDARY,
                "Export",
                c.menu,
                List.of(
                    Menu.item("CSV", () -> c.chosen = 1), Menu.item("JSON", () -> c.chosen = 2)))
            .key("export"))
        .child(Button.menu(SECONDARY, "Import", new Menu.State(), List.of(Menu.item("CSV", null)))
            .key("import")));
    run(app, "focus #export\nkey ArrowDown\nframe\nadvance 1");
    assertTrue(app.state().menu.isOpen());
    assertEquals(0, app.state().menu.active(), "Arrow Down: the first item");
    assertTrue(dumpLine(app, "export").contains(" expanded"), dumpLine(app, "export"));
    run(app, "key Enter");
    assertEquals(1, app.state().chosen);
    assertTrue(dumpLine(app, "import").contains(" disabled"), dumpLine(app, "import"));
  }

  @Test
  void theMoreMenuOfAToolbarShowsItsButtonsOptions() throws IOException {
    Toolbar.State tools = new Toolbar.State();
    App<Clicks> app = app(c -> Toolbar.toolbar(
            tools,
            "Query",
            List.of(
                Toolbar.button(Symbol.ADD, "Add", c::press),
                Toolbar.text(Symbol.PLAY, "Run", c::press)
                    .options(Button.options().state(Button.State.BUSY)),
                Toolbar.split(
                        Button.Variant.GHOST,
                        null,
                        "Explain",
                        c::press,
                        c.menu,
                        List.of(Menu.item("Plan", () -> c.chosen = 1)))
                    .options(Button.options().state(Button.State.DISABLED))))
        .w(72));
    run(
        app,
        "frame\nadvance 1\nframe\npress role=button label=\"More\"\nframe\nadvance 0.25\nframe");
    String dump = app.tree().dump();
    assertTrue(StructureTest.line(dump, "role=menuitem label=\"Run\"").contains(" disabled"), dump);
    assertTrue(
        StructureTest.line(dump, "role=menuitem label=\"Explain\"").contains(" disabled"),
        "off, a split button's entry opens no submenu: " + dump);
  }

  @Test
  void aConfirmButtonInAToolbarsMoreMenuArmsOnFirstPickRunsOnSecondAndDisarms() throws IOException {
    Toolbar.State tools = new Toolbar.State();
    App<Clicks> app = new App<>(
            new Clicks(),
            c -> row()
                .wFull()
                .hFull()
                .padding(16)
                .fill(T.surface().window())
                .child(Toolbar.toolbar(
                        tools,
                        "Query",
                        List.of(
                            Toolbar.button(Symbol.ADD, "Add", c::press),
                            Toolbar.text(Symbol.PLAY, "Run", () -> c.chosen++),
                            Toolbar.button(Symbol.DELETE, "Delete", c::press)
                                .options(Button.options().confirm(c.confirm, "Delete?")),
                            Toolbar.text(Symbol.ARROW_CLOCKWISE, "Reset", c::press)
                                .options(Button.options().confirm(c.confirm))))
                    .grow(0)
                    .w(72)))
        .provide(Theme.CURRENT, s -> T);
    app.focusRing(T.accent().edge());
    app.textRendering(TextRendering.LINUX);

    String size = "size 260 200 scale 2\n";
    Path dir = out.resolve("confirm");
    List<Path> files = Script.run(
        size
            + "frame\nadvance 1\nframe\n"
            + "press role=button label=\"More\"\nframe\nadvance 0.25\nframe\n"
            + "press role=menuitem label=\"Delete\"\nframe\nadvance 0.25\nframe\n"
            + "snap armed",
        app,
        dir);
    Golden.assertSnaps("toolbar-overflow-confirm-dark-2x-", files, "armed");

    assertEquals(0, app.state().presses, "first pick arms without running");
    assertTrue(tools.more().isOpen(), "menu stays open while armed");
    String armedTree = Files.readString(dir.resolve("armed.tree.txt"));
    String armedItem = StructureTest.line(armedTree, "role=menuitem label=\"Delete?\"");
    assertTrue(armedItem.contains(" current"), "armed entry stays highlighted: " + armedItem);
    El deleteItem = find(app, "more").overlays().getFirst().children().get(1);
    assertEquals(
        T.danger().text(),
        deleteItem.children().getFirst().children().get(1).text().color());

    // Second pick runs the handler and closes the menu.
    Script.run(
        size + "press role=menuitem label=\"Delete?\"\nframe\nadvance 0.25\nframe", app, out);
    assertEquals(1, app.state().presses);
    assertFalse(tools.more().isOpen());

    // Escape closes the menu and disarms.
    Script.run(
        size
            + "press role=button label=\"More\"\nframe\nadvance 0.25\nframe\n"
            + "press role=menuitem label=\"Delete\"\nframe\n"
            + "key Escape\nframe\n"
            + "press role=button label=\"More\"\nframe\nadvance 0.25\nframe",
        app,
        out);
    assertEquals(1, app.state().presses);
    assertTrue(
        app.tree().dump().contains("role=menuitem label=\"Delete\""), app.tree().dump());

    // Moving the highlight to another item disarms while keeping the menu open.
    Script.run(
        size
            + "press role=menuitem label=\"Delete\"\nframe\n"
            + "move role=menuitem label=\"Run\"\nframe",
        app,
        out);
    assertTrue(tools.more().isOpen());
    assertTrue(
        app.tree().dump().contains("role=menuitem label=\"Delete\""), app.tree().dump());

    // Letting the confirm timeout expire disarms without closing the menu or running.
    Script.run(
        size
            + "press role=menuitem label=\"Delete\"\nframe\n"
            + "advance "
            + (T.motion().confirm() + 0.1)
            + "\nframe",
        app,
        out);
    assertEquals(1, app.state().presses);
    assertTrue(tools.more().isOpen());
    assertTrue(
        app.tree().dump().contains("role=menuitem label=\"Delete\""), app.tree().dump());

    // Keyboard: Enter arms with the default confirm text, Space confirms and closes.
    Script.run(size + "key ArrowDown\nframe\nkey Enter\nframe", app, out);
    assertEquals(1, app.state().presses);
    assertTrue(tools.more().isOpen());
    String resetArmed = StructureTest.line(app.tree().dump(), "role=menuitem label=\"Confirm?\"");
    assertTrue(resetArmed.contains(" current"), resetArmed);
    app.keyDown(new Key("Enter", 0, true)); // a held Enter does not confirm
    assertEquals(1, app.state().presses);

    Script.run(size + "key Space\nframe", app, out);
    assertEquals(2, app.state().presses);
    assertFalse(tools.more().isOpen());
  }

  @Test
  void aSubtitleJoinsTheLabelAndCutsBeforeTheTitleInANarrowView() throws IOException {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Button.icon(GHOST, Symbol.FLASH, "Model", () -> {}, Button.options().subtitle("High")));

    App<Clicks> app = app(c -> col()
        .gap(4)
        .children(
            row()
                .gap(4)
                .children(
                    button(
                            SECONDARY,
                            "Opus 5.5",
                            c::press,
                            Button.options().subtitle("High").shortcut(Key.CONTROL, "M"))
                        .key("inline"),
                    button(
                            SECONDARY,
                            "Opus 5.5",
                            c::press,
                            Button.options().subtitle("Extended thinking"))
                        .key("narrow")
                        .w(110),
                    button(
                            SECONDARY,
                            "Opus 5.5",
                            c::press,
                            Button.options().subtitle("Extended thinking"))
                        .key("tiny")
                        .w(56)),
            row()
                .gap(4)
                .align(Style.Align.START)
                .children(
                    button(
                            PRIMARY,
                            "Sonnet 4",
                            c::press,
                            Button.options().subtitle("Fast", Button.Subtitle.STACKED))
                        .key("stacked"),
                    button(
                            PRIMARY,
                            "Sonnet 4",
                            c::press,
                            Button.options()
                                .subtitle("Fast", Button.Subtitle.STACKED)
                                .state(Button.State.BUSY)
                                .busyText("Saving…"))
                        .key("stackedBusy"),
                    button(SECONDARY, "Haiku", null, Button.options().subtitle("Off"))
                        .key("off"),
                    Button.split(
                            SECONDARY,
                            "Deploy",
                            c::press,
                            c.menu,
                            List.of(Menu.item("Staging", c::press)),
                            Button.options().subtitle("Prod deployment", Button.Subtitle.STACKED))
                        .w(80),
                    button(
                            SECONDARY,
                            "Build",
                            c::press,
                            Button.options().subtitle("Release").state(Button.State.BUSY))
                        .key("busy"))));
    run(app, "press role=button label=\"Opus 5.5 High\"\nmove #narrow\nframe\nadvance 1\nframe");
    assertEquals(1, app.state().presses);
    String dump = app.tree().dump();
    assertTrue(
        dumpLine(app, "inline").contains("label=\"Opus 5.5 High\""), dumpLine(app, "inline"));
    assertTrue(
        dumpLine(app, "stacked").contains("label=\"Sonnet 4 Fast\""), dumpLine(app, "stacked"));
    assertTrue(
        dump.contains("role=tooltip label=\"Opus 5.5 Extended thinking\""),
        "shortened tooltip shows title and subtitle: " + dump);

    List<El> narrowParts = find(app, "narrow").children().getFirst().children();
    assertFalse(narrowParts.get(0).text().shortened(), "title stays whole while subtitle cuts");
    assertTrue(narrowParts.get(1).text().shortened(), "subtitle cuts first");
    List<El> tinyParts = find(app, "tiny").children().getFirst().children();
    assertTrue(tinyParts.get(0).text().shortened(), "title cuts when no room remains");

    assertEquals(T.text().muted(), narrowParts.get(1).text().color());
    assertEquals(
        T.text().onAccent(),
        find(app, "stacked").children().getFirst().children().get(1).text().color());
    assertEquals(
        T.text().disabled(),
        find(app, "off").children().getFirst().children().get(1).text().color());
    assertEquals(
        0f, find(app, "busy").children().getFirst().opacity(), "busy hides title and subtitle");
    float stackedHeight = StructureTest.rect(dumpLine(app, "stacked"))[3];
    assertTrue(stackedHeight > T.size().control(), "stacked grows taller: " + stackedHeight);
    assertEquals(
        stackedHeight,
        StructureTest.rect(dumpLine(app, "stackedBusy"))[3],
        "a busy text keeps a stacked button's height");
    assertEquals(
        StructureTest.rect(dumpLine(app, "main"))[3],
        StructureTest.rect(dumpLine(app, "arrow"))[3],
        "split chevron matches stacked main height");
    float[] split = StructureTest.rect(dumpLine(app, "split"));
    float[] arrow = StructureTest.rect(dumpLine(app, "arrow"));
    assertEquals(split[0] + split[2], arrow[0] + arrow[2], "a narrow split keeps its chevron");

    run(app, "down #stacked\nframe\nadvance 1\nframe");
    assertEquals(
        stackedHeight,
        StructureTest.rect(dumpLine(app, "stacked"))[3],
        "pressing a stacked button keeps its height");

    run(app, "up #stacked\nmove #inline\nframe\nadvance 1\nframe");
    assertTrue(
        app.tree().dump().contains("role=tooltip label=\"Opus 5.5 High\""),
        "shortcut tooltip shows title and subtitle: " + app.tree().dump());
  }

  @Test
  void aMarkReplacesTheIconBeforeTheTextAndYieldsToTheSpinnerWhenBusy() throws IOException {
    assertThrows(
        IllegalArgumentException.class,
        () -> Button.icon(
            GHOST,
            Symbol.ADD,
            "Add",
            () -> {},
            Button.options().mark(Avatar.avatar("Shop", null, T.size().icon()))));

    App<Clicks> app = app(c -> row()
        .gap(4)
        .children(
            button(
                    GHOST,
                    "hooricode",
                    c::press,
                    Button.options()
                        .icon(Symbol.FOLDER)
                        .mark(Avatar.avatar("hooricode", null, T.size().icon())
                            .radius(T.radius().small())))
                .key("marked"),
            button(
                    GHOST,
                    "hooricode",
                    c::press,
                    Button.options()
                        .mark(Avatar.avatar("hooricode", null, T.size().icon()))
                        .state(Button.State.BUSY))
                .key("busy")));
    run(app, "press #marked");
    assertEquals(1, app.state().presses);
    String dump = app.tree().dump();
    assertTrue(dump.contains("role=img label=\"hooricode\""), "mark shows before text: " + dump);
    assertFalse(dump.contains("label=\"folder\""), "mark takes precedence over icon: " + dump);
    El busy = find(app, "busy");
    assertEquals(
        "progressbar", busy.children().getFirst().role(), "spinner replaces mark when busy");
  }

  @Test
  void aConfirmButtonArmsOnFirstPressRunsOnSecondAndDisarmsOnEscapeTabOutsideOrTimeout()
      throws IOException {
    App<Clicks> app = app(c -> row()
        .gap(8)
        .children(
            button(SECONDARY, "Delete", c::press, Button.options().confirm(c.confirm, "Delete?"))
                .key("del"),
            button(PRIMARY, "Reset", c::press, Button.options().confirm(c.confirm))
                .key("reset"),
            button(SECONDARY, "Other", () -> {}).key("other")));
    Script.run("size 320 200 scale 2\nframe", app, out);
    float width = StructureTest.rect(dumpLine(app, "del"))[2];
    Script.run("size 320 200 scale 2\npress #del\nframe", app, out);
    assertEquals(0, app.state().presses);
    assertEquals(width, StructureTest.rect(dumpLine(app, "del"))[2], "arming moves nothing");
    assertTrue(dumpLine(app, "del").contains("label=\"Confirm Delete\""), dumpLine(app, "del"));
    assertTrue(app.tree().dump().contains("text \"Delete?\""), app.tree().dump());
    El armed = find(app, "del");
    assertEquals(
        T.danger().text(),
        armed
            .children()
            .getFirst()
            .children()
            .getFirst()
            .children()
            .getFirst()
            .text()
            .color());
    assertEquals(T.danger().ring(), (int) armed.focusRing());

    Script.run("size 320 200 scale 2\npress #del\nframe", app, out);
    assertEquals(1, app.state().presses);
    assertTrue(dumpLine(app, "del").contains("label=\"Delete\""), dumpLine(app, "del"));

    // Timeout disarms without running the handler.
    Script.run(
        "size 320 200 scale 2\npress #del\nframe\nadvance "
            + (T.motion().confirm() + 0.1)
            + "\nframe",
        app,
        out);
    assertEquals(1, app.state().presses);
    assertTrue(dumpLine(app, "del").contains("label=\"Delete\""), dumpLine(app, "del"));

    // Escape disarms.
    Script.run("size 320 200 scale 2\npress #del\nframe\nkey Escape\nframe", app, out);
    assertTrue(dumpLine(app, "del").contains("label=\"Delete\""), dumpLine(app, "del"));

    // Press outside disarms.
    Script.run("size 320 200 scale 2\npress #del\nframe\npress #other\nframe", app, out);
    assertTrue(dumpLine(app, "del").contains("label=\"Delete\""), dumpLine(app, "del"));

    // Default confirm text, primary danger fill, Tab disarms, and Enter/Space arm and confirm.
    Script.run(
        "size 320 200 scale 2\nfocus #reset\nframe\nkey Enter\nframe\nadvance 0.3\nframe",
        app,
        out);
    assertEquals(1, app.state().presses);
    assertTrue(dumpLine(app, "reset").contains("label=\"Confirm Reset\""), dumpLine(app, "reset"));
    assertTrue(app.tree().dump().contains("text \"Confirm?\""), app.tree().dump());
    assertEquals(T.danger().color(), find(app, "reset").fill());

    Script.run("size 320 200 scale 2\nkey Tab\nframe", app, out);
    assertTrue(dumpLine(app, "reset").contains("label=\"Reset\""), dumpLine(app, "reset"));

    Script.run(
        "size 320 200 scale 2\nfocus #reset\nframe\nkey Space\nframe\nkey Space\nframe", app, out);
    assertEquals(2, app.state().presses);
    assertTrue(dumpLine(app, "reset").contains("label=\"Reset\""), dumpLine(app, "reset"));
  }

  @Test
  void aConfirmIconButtonKeepsItsSizeAndShowsItsConfirmationTextInAPanel() throws IOException {
    App<Clicks> app = app(c -> Button.icon(
            GHOST,
            Symbol.DELETE,
            "Delete row",
            c::press,
            Button.options().confirm(c.confirm, "Delete?"))
        .key("del"));
    Script.run("size 320 200 scale 2\nframe\npress #del\nframe\nadvance 0.5\nframe", app, out);
    assertEquals(0, app.state().presses);
    String armedLine = dumpLine(app, "del");
    assertTrue(armedLine.contains("label=\"Confirm Delete row\""), armedLine);
    assertEquals(T.size().control(), StructureTest.rect(armedLine)[2]);
    assertEquals(
        T.danger().text(), find(app, "del").children().getFirst().text().color());
    assertTrue(app.tree().dump().contains("\"Delete?\""), app.tree().dump());

    Script.run("size 320 200 scale 2\npress #del\nframe\nadvance 0.5\nframe", app, out);
    assertEquals(1, app.state().presses);
    assertTrue(dumpLine(app, "del").contains("label=\"Delete row\""), dumpLine(app, "del"));
  }

  @Test
  void escapeOnAnArmedConfirmButtonInADialogOnlyDisarmsIt() throws IOException {
    App<Clicks> app = new App<>(
        new Clicks(),
        c -> row()
            .wFull()
            .hFull()
            .overlay(Dialog.dialog(
                "Drivers",
                row()
                    .gap(8)
                    .children(
                        button(SECONDARY, "Other", () -> {}).key("other"),
                        Button.icon(
                                GHOST,
                                Symbol.DELETE,
                                "Delete",
                                c::press,
                                Button.options().confirm(c.confirm, "Delete?"))
                            .key("del")),
                List.of(button(SECONDARY, "Close", () -> c.chosen++).key("close")),
                () -> c.chosen++)));
    app.textRendering(TextRendering.LINUX);

    String size = "size 320 200 scale 2\n";
    // Pointer press arms while focus stays on #other: first Escape only disarms, second dismisses.
    Script.run(size + "frame\nadvance 0.25\nframe\npress #del\nframe", app, out);
    assertEquals(0, app.state().presses);
    assertEquals(0, app.state().chosen);
    assertTrue(dumpLine(app, "del").contains("label=\"Confirm Delete\""), dumpLine(app, "del"));

    Script.run(size + "key Escape\nframe", app, out);
    assertEquals(0, app.state().chosen, "first Escape only disarms");
    assertTrue(dumpLine(app, "del").contains("label=\"Delete\""), dumpLine(app, "del"));

    Script.run(size + "key Escape\nframe", app, out);
    assertEquals(1, app.state().chosen, "second Escape dismisses the dialog");

    // Keyboard arming on the focused button also consumes the disarming Escape.
    Script.run(size + "focus #del\nframe\nkey Enter\nframe\nkey Escape\nframe", app, out);
    assertEquals(0, app.state().presses);
    assertEquals(1, app.state().chosen, "first Escape on focused confirm only disarms");
    assertTrue(dumpLine(app, "del").contains("label=\"Delete\""), dumpLine(app, "del"));

    Script.run(size + "key Escape\nframe", app, out);
    assertEquals(2, app.state().chosen, "second Escape dismisses the dialog");
  }

  @Test
  void anArmedConfirmButtonDisarmsWhenItReturnsAfterLeavingTheView() throws IOException {
    boolean[] shown = {true};
    App<Clicks> app = new App<>(
        new Clicks(),
        c -> row()
            .wFull()
            .hFull()
            .padding(16)
            .focusable()
            .onKey(k -> {
              if (k.modifiers() == 0 && k.name().equals("T")) {
                shown[0] = !shown[0];
                return true;
              }
              return false;
            })
            .child(
                shown[0]
                    ? button(
                            SECONDARY,
                            "Revert all",
                            c::press,
                            Button.options().confirm(c.confirm, "Revert?"))
                        .key("revert")
                    : null));
    app.textRendering(TextRendering.LINUX);

    String size = "size 320 200 scale 2\n";
    // Arm, hide via key, wait past the confirm timeout, and show again: disarmed on return.
    Script.run(
        size
            + "frame\npress #revert\nframe\n"
            + "key T\nframe\n"
            + "advance "
            + (T.motion().confirm() + 0.1)
            + "\nframe\n"
            + "key T\nframe",
        app,
        out);
    assertEquals(0, app.state().presses);
    assertTrue(dumpLine(app, "revert").contains("label=\"Revert all\""), dumpLine(app, "revert"));
    assertFalse(dumpLine(app, "revert").contains("Confirm"), dumpLine(app, "revert"));

    // Disarmed in the frame of its return, before any input after it; a press only arms it again.
    Script.run(size + "advance 0.25\nframe\npress #revert\nframe", app, out);
    assertEquals(0, app.state().presses);
    assertTrue(
        dumpLine(app, "revert").contains("label=\"Confirm Revert all\""), dumpLine(app, "revert"));
  }

  private static Button.Options danger() {
    return Button.options().tone(Button.Tone.DANGER);
  }
}
