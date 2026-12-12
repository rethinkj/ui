package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.testing.Golden;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Menus of the workbench ({@link Bench}): the File menu as a dropdown with a submenu, the context
 * menu of the tables, the menu of a button in a scrolled panel in the window's corner, and the
 * select of encodings; with the keys, the pointer and stored images in both themes.
 */
class MenuTest {

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  /** Runs these steps of a script in the workbench's window of 360 by 240. */
  private void run(App<?> app, String steps) throws IOException {
    Script.run("size 360 240\n" + steps, app, out);
  }

  @ParameterizedTest(name = "{0} at {1}x")
  @CsvSource({"dark, 2", "light, 2"})
  void theFileMenuOpensBelowItsButtonWalksIntoItsSubmenuAndCloses(String theme, int scale)
      throws IOException {
    App<Bench> app = Bench.assertScript("menu", theme, scale, out, "submenu");
    String open = Bench.tree(out, "menu", theme, scale, "open");
    assertTrue(
        open.contains("\noverlay bottom start gap 2 on #file role=button label=\"File\""), open);
    assertTrue(open.contains("  el #menu role=menu "), open);
    assertTrue(open.contains(" focused\n"), "the menu took the focus");
    String submenu = Bench.tree(out, "menu", theme, scale, "submenu");
    assertTrue(
        submenu.contains(
            "\noverlay right start gap 5 on #item-3 role=menuitem" + " label=\"Export\""),
        submenu);
    String dismissed = Bench.tree(out, "menu", theme, scale, "dismissed");
    assertFalse(dismissed.contains("overlay"), dismissed);
    assertTrue(dismissed.contains("\"Exported as JSON · orders · UTF-8 · wrap\""), dismissed);
    assertTrue(dismissed.contains("label=\"File\""), dismissed);
    assertFalse(app.state().file.isOpen());
  }

  @ParameterizedTest(name = "{0} at {1}x")
  @CsvSource({"dark, 2", "light, 2"})
  void aSecondaryPressOnARowOpensItsContextMenuWhereLettersJump(String theme, int scale)
      throws IOException {
    App<Bench> app = Bench.assertScript("context", theme, scale, out, "open");
    String open = Bench.tree(out, "context", theme, scale, "open");
    assertTrue(open.contains("\noverlay at "), open);
    assertTrue(open.contains(" bottom start on #tables role=list label=\"Tables\""), open);
    String typed = Bench.tree(out, "context", theme, scale, "typed");
    assertTrue(typed.contains("label=\"Drop table\""), typed);
    assertFalse(app.state().tables.isOpen(), "Escape closed it");
    assertEquals(2, app.state().selected);
    assertEquals("tables", app.focused().key(), "the focus went back to the list");
  }

  @ParameterizedTest(name = "{0} at {1}x")
  @CsvSource({"dark, 2"})
  void aMenuInTheCornerFlipsAboveAndToTheLeftOfItsButtonAndIsDrawnWhole(String theme, int scale)
      throws IOException {
    Bench.assertScript("corner", theme, scale, out);
    String open = Bench.tree(out, "corner", theme, scale, "open");
    String[] lines = open.split("\n");
    int at = 0;
    while (!lines[at].startsWith("overlay ")) {
      at++;
    }
    String anchor = lines[at];
    String menu = lines[at + 1];
    float[] button = rect(anchor);
    float[] box = rect(menu);
    assertTrue(box[1] + box[3] <= button[1], "above the button: " + anchor + " / " + menu);
    assertEquals(button[0] + button[2], box[0] + box[2], 0.01, "its right edge at the button's");
    assertTrue(
        box[0] >= 0 && box[1] >= 0 && box[0] + box[2] <= 360 && box[1] + box[3] <= 240,
        "inside the window: " + menu);
  }

  /** The rectangle {@code x,y wxh} at the end of a dump's line, before its flags. */
  private static float[] rect(String line) {
    for (String word : line.split(" ")) {
      if (word.matches("-?[\\d.]+,-?[\\d.]+")) {
        int i = line.indexOf(" " + word + " ") + word.length() + 2;
        String[] size = line.substring(i).split(" ")[0].split("x");
        String[] at = word.split(",");
        return new float[] {
          Float.parseFloat(at[0]),
          Float.parseFloat(at[1]),
          Float.parseFloat(size[0]),
          Float.parseFloat(size[1])
        };
      }
    }
    throw new AssertionError("no rectangle in " + line);
  }

  @ParameterizedTest(name = "{0} at {1}x")
  @CsvSource({"dark, 2", "light, 2"})
  void aSelectOpensItsChoicesAsWideAsItselfAndChoosesWithTheKeys(String theme, int scale)
      throws IOException {
    App<Bench> app = Bench.assertScript("select", theme, scale, out, "open");
    String open = Bench.tree(out, "select", theme, scale, "open");
    assertTrue(
        open.contains(
            "\noverlay bottom stretch gap 2 on #encoding role=combobox" + " label=\"UTF-8\""),
        open);
    assertEquals(1, app.state().encoding, "Arrow Down and Enter chose UTF-16");
  }

  @Test
  void menusFadeInAndOutTakeNoInputWhileLeavingAndThenNothingIsDrawn() throws IOException {
    Bench bench = new Bench(Theme.DARK);
    App<Bench> app = bench.app();
    run(app, "frame\npress #file\nframe\n");
    El menu = app.tree().shownOverlays().getFirst();
    assertEquals(0, menu.opacity(), "it fades in from nothing");
    run(app, "advance 0.05\nframe\n");
    float half = app.tree().shownOverlays().getFirst().opacity();
    assertTrue(half > 0 && half < 1, "on its way: " + half);
    run(app, "advance 0.2\nframe\n");
    assertEquals(1, app.tree().shownOverlays().getFirst().opacity());
    assertFalse(app.isMoving());
    String item = null;
    for (String line : app.tree().dump().split("\n")) {
      item = line.contains("label=\"Open…\"") && item == null ? line : item;
    }
    float[] open = rect(item);

    run(app, "key Escape\nframe\n");
    assertFalse(bench.file.isOpen());
    assertTrue(app.isMoving(), "it fades out");
    assertTrue(app.tree().dump().contains(" role=menu ") && app.tree().dump().contains(" exiting"));
    app.pointerDown(open[0] + 10, open[1] + 10);
    app.pointerUp(open[0] + 10, open[1] + 10);
    app.frame();
    assertEquals("Ready", bench.status, "the press on Open… while it fades out chose nothing");
    app.advance(0.25);
    assertTrue(app.frame(), "the end of the fade");
    assertFalse(app.isMoving());
    assertTrue(app.tree().shownOverlays().isEmpty());
    assertFalse(app.frame(), "and then nothing is drawn");
    assertEquals(Double.POSITIVE_INFINITY, app.nextChange(), "an idle window waits for input");
  }

  @Test
  void aClosedSelectChoosesWithArrowsAndLettersAndOpensWithAltDown() throws IOException {
    Bench bench = new Bench(Theme.DARK);
    App<Bench> app = bench.app();
    run(app, "frame\nfocus #encoding\nkey ArrowDown\nkey ArrowDown\nframe\n");
    assertEquals(2, bench.encoding, "Down chooses the next, without opening");
    assertFalse(bench.encodings.isOpen());
    run(app, "key ArrowUp\nframe\n");
    assertEquals(1, bench.encoding);
    run(app, "key End\nkey ArrowDown\nframe\n");
    assertEquals(3, bench.encoding, "the last, where Down stays");
    run(app, "key U\nframe\n");
    assertEquals(0, bench.encoding, "the next that starts with U, around past the end");
    run(app, "key U\nframe\nkey I\nframe\n");
    assertEquals(2, bench.encoding, "UTF-16, then ISO-8859-1");
    assertTrue(app.tree().dump().contains("role=combobox label=\"ISO-8859-1\""));
    run(app, "key ArrowDown alt\nframe\n");
    assertTrue(bench.encodings.isOpen(), "Alt+Down opens it");
    assertEquals(2, bench.encodings.active(), "with the choice highlighted");
    run(app, "key ArrowDown\nkey ArrowUp alt\nframe\n");
    assertFalse(bench.encodings.isOpen(), "Alt+Up closes it");
    assertEquals(2, bench.encoding, "without choosing");
    assertEquals("encoding", app.focused().key());
  }

  @Test
  void keysMoveTheHighlightAroundPastSeparatorsAndOpenAndCloseTheSubmenu() throws IOException {
    Bench bench = new Bench(Theme.DARK);
    App<Bench> app = bench.app();
    run(app, "frame\npress #file\nframe\n");
    assertEquals(-1, bench.file.active(), "opened by the pointer: nothing highlighted");
    run(app, "key ArrowUp\nframe\n");
    assertEquals(6, bench.file.active(), "around to the last item, which is disabled");
    run(app, "key ArrowDown\nframe\n");
    assertEquals(0, bench.file.active());
    run(app, "key End\nkey ArrowUp\nkey ArrowUp\nframe\n");
    assertEquals(3, bench.file.active(), "past the separator to Export");
    run(app, "key Enter\nframe\n");
    assertEquals(3, bench.file.submenu(), "Enter opens a submenu");
    assertEquals("submenu", app.focused().key(), "which takes the focus");
    run(app, "key ArrowLeft\nframe\n");
    assertEquals(-1, bench.file.submenu());
    assertEquals("menu", app.focused().key(), "and gives it back");
    run(app, "key W\nframe\nkey Enter\nframe\n");
    assertFalse(bench.wrap, "W went to Word wrap, Enter unchecked it");
    assertFalse(bench.file.isOpen());
    assertNull(app.focused(), "back where it was before the press that opened the menu");
    run(app, "press #file\nframe\nkey End\nkey Enter\nframe\n");
    assertTrue(bench.file.isOpen(), "Close is disabled: Enter does nothing");
    run(app, "key Tab\nframe\n");
    assertFalse(bench.file.isOpen(), "Tab closes it");
  }

  @Test
  void thePointerHighlightsAndASubmenuClosesAfterRestingOnAnotherItem() throws IOException {
    Bench bench = new Bench(Theme.DARK);
    App<Bench> app = bench.app();
    run(app, "frame\npress #file\nframe\nadvance 0.25\nframe\nmove label=\"Export\"\nframe\n");
    assertEquals(3, bench.file.active());
    assertEquals(-1, bench.file.submenu(), "not yet");
    assertEquals(app.time() + 0.3, app.nextChange(), 1e-9);
    run(app, "advance 0.3\nframe\n");
    assertEquals(3, bench.file.submenu());
    run(app, "advance 0.25\nframe\nmove label=\"JSON\"\nframe\n"); // after its fade
    assertEquals(3, bench.file.submenu(), "moving into the submenu keeps it");
    run(app, "move label=\"New query\"\nframe\nadvance 0.1\nframe\n");
    assertEquals(3, bench.file.submenu(), "passing over another item keeps it");
    run(app, "advance 0.25\nframe\n");
    assertEquals(-1, bench.file.submenu(), "resting on it closes it");
    run(app, "press label=\"Open…\"\nframe\n");
    assertEquals("Open", bench.status);
  }

  @Test
  void aPressOnTheMenuButtonWhileItIsOpenClosesItAndNothingElse() throws IOException {
    Bench bench = new Bench(Theme.LIGHT);
    App<Bench> app = bench.app();
    run(app, "frame\npress #file\nframe\npress #file\nframe\n");
    assertFalse(bench.file.isOpen());
    run(app, "press #file\nframe\npress #rename\nframe\n");
    assertFalse(bench.file.isOpen());
    assertFalse(bench.renaming, "the press that closed the menu pressed nothing");
  }

  @Test
  void aPressOnADropdownButtonInsideAPopoverOrDialogClosesItsMenu() throws IOException {
    final class InPopover {
      final Popover.State popover = new Popover.State();
      final Menu.State menu = new Menu.State();

      El view() {
        El content = Menu.dropdown(
            Button.button(Button.Variant.SECONDARY, "Actions", menu::toggle).key("actions"),
            menu,
            List.of(Menu.item("Copy", () -> {})));
        return col()
            .wFull()
            .hFull()
            .child(Popover.popover(
                Button.button(Button.Variant.SECONDARY, "Open", popover::toggle).key("open"),
                popover,
                "Options",
                content));
      }
    }
    InPopover inPopover = new InPopover();
    App<InPopover> popoverApp = new App<>(inPopover, InPopover::view);
    run(popoverApp, "frame\npress #open\nframe\nadvance 0.3\nframe\npress #actions\nframe\n");
    assertTrue(inPopover.popover.isOpen());
    assertTrue(inPopover.menu.isOpen());
    run(popoverApp, "press #actions\nframe\n");
    assertFalse(inPopover.menu.isOpen(), "second press closes the menu inside a popover");
    assertTrue(inPopover.popover.isOpen(), "the popover stays open");

    Menu.State dialogMenu = new Menu.State();
    App<Menu.State> dialogApp = new App<>(
        dialogMenu,
        s -> col()
            .wFull()
            .hFull()
            .overlay(Dialog.dialog(
                "Edit",
                Button.menu(
                        Button.Variant.SECONDARY, "More", s, List.of(Menu.item("Reset", () -> {})))
                    .key("more"),
                List.of(),
                () -> {})));
    run(dialogApp, "frame\npress #more\nframe\n");
    assertTrue(dialogMenu.isOpen());
    run(dialogApp, "press #more\nframe\n");
    assertFalse(dialogMenu.isOpen(), "second press closes the menu inside a dialog");
  }

  /** A menu of these items, open, in a window of its own; F2 makes the items those of {@code next}. */
  private static final class Changing {
    final Menu.State menu = new Menu.State();
    List<Menu.Item> items;
    List<Menu.Item> next;

    Changing(List<Menu.Item> items, List<Menu.Item> next) {
      this.items = items;
      this.next = next;
      menu.open();
    }

    El view() {
      return col().wFull().hFull().overlay(Menu.menu(menu, items)).onKey(k -> {
        if (!k.name().equals("F2")) {
          return false;
        }
        items = next;
        return true;
      });
    }
  }

  @Test
  void enterOnTheButtonOfADropdownOpensItsMenuOnTheFirstItemAndAPressOnNone() throws IOException {
    Menu.State state = new Menu.State();
    List<Menu.Item> items =
        List.of(Menu.item("Off", null), Menu.item("A", () -> {}), Menu.item("B", () -> {}));
    App<Menu.State> app = new App<>(
        state,
        s -> col()
            .wFull()
            .hFull()
            .child(Menu.dropdown(
                Button.button(Button.Variant.SECONDARY, "Open", s::toggle).key("open"), s, items)));
    run(app, "frame\nfocus #open\nkey Enter\nframe\n");
    assertEquals(1, state.active(), "the first enabled item");
    run(app, "key Escape\nframe\nkey Space\nframe\n");
    assertEquals(1, state.active());
    run(app, "key Escape\nframe\nkey ArrowUp\nframe\n");
    assertEquals(2, state.active(), "Arrow Up: the last");
    run(app, "key Escape\nframe\nkey ArrowDown\nframe\n");
    assertEquals(1, state.active());
    run(app, "key Escape\nframe\npress #open\nframe\n");
    assertTrue(state.isOpen());
    assertEquals(-1, state.active(), "the pointer highlights nothing");
  }

  /** A menu whose submenu Color shows a swatch before each hue's name, the chosen one checked. */
  static final class Colors {
    final Theme t;
    final Menu.State menu = new Menu.State();
    Theme.Hue hue = Theme.Hue.RED;

    Colors(Theme t) {
      this.t = t;
    }

    List<Menu.Item> items() {
      List<Menu.Item> colors = new ArrayList<>();
      colors.add(Menu.item("None", () -> hue = null)
          .leading(() -> Icon.icon(Symbol.PROHIBITED, Icon.Variant.MUTED))
          .checked(hue == null));
      for (Theme.Hue each : Theme.Hue.values()) {
        colors.add(Menu.item(HuePicker.name(each), () -> hue = each)
            .leading(() -> HuePicker.swatch(each))
            .checked(each == hue));
      }
      return List.of(
          Menu.item("Rename…", () -> {}).icon(Symbol.EDIT),
          Menu.submenu("Color", colors),
          Menu.item("Pinned", () -> {}).checked(true));
    }

    El view() {
      return com.rethinkj.ui.El.row()
          .wFull()
          .hFull()
          .padding(t.space().l())
          .align(com.rethinkj.ui.Style.Align.START)
          .fill(t.surface().window())
          .child(Menu.dropdown(
              Button.button(Button.Variant.SECONDARY, "Connection", menu::toggle)
                  .key("open"),
              menu,
              items()));
    }
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({"dark", "light"})
  void aSubmenuShowsASwatchBeforeEachHueAndTheCheckAtTheChosenOnesEnd(String theme)
      throws IOException {
    Colors s = new Colors(theme.equals("dark") ? Theme.DARK : Theme.LIGHT);
    App<Colors> app = new App<>(s, Colors::view).provide(Theme.CURRENT, colors -> colors.t);
    app.focusRing(s.t.accent().edge());
    app.textRendering(com.rethinkj.ui.text.TextRendering.LINUX);
    String image = "menu-swatches-" + theme + "-2x";
    Script.run(
        "size 400 400 scale 2\nframe\npress #open\nframe\nadvance 1\nframe\n"
            + "press label=\"Color\"\nframe\nadvance 1\nframe\nsnap "
            + image,
        app,
        out);
    String tree = java.nio.file.Files.readString(out.resolve(image + ".tree.txt"));
    Golden.assertMatches(
        image,
        com.rethinkj.ui.render.Png.decode(
            java.nio.file.Files.readAllBytes(out.resolve(image + ".png"))),
        tree);
    String red = StructureTest.line(tree, "label=\"Red\"");
    assertTrue(red.endsWith(" checked"), red);
    // The swatch in the column of icons, the text after it, the check mark at the end.
    String after = tree.substring(tree.indexOf(red));
    String[] lines = after.lines().limit(7).toArray(String[]::new);
    assertTrue(lines[4].contains("text \"Red\""), after);
    assertTrue(lines[5].contains("label=\"checkmark\""), after);
    float[] swatch = StructureTest.rect(lines[3]);
    assertEquals(16, swatch[2], lines[3]);
    // An item checked without a leading element keeps its check in the column, as before.
    String pinned = tree.substring(tree.indexOf("label=\"Pinned\""));
    assertTrue(pinned.lines().skip(3).findFirst().orElseThrow().contains("checkmark"), pinned);
    run(app, "press label=\"Teal\"\nframe");
    assertEquals(Theme.Hue.TEAL, s.hue);
  }

  @Test
  void theCommandPaletteCarriesALeadingElementOverWithItsCheck() {
    Colors s = new Colors(Theme.DARK);
    List<FilterList.Entry> commands = CommandPalette.commands(s.items());
    FilterList.Entry red =
        commands.stream().filter(e -> e.text().equals("Color: Red")).findFirst().orElseThrow();
    assertTrue(red.leading() != null && red.checked() && red.symbol() == null, red.toString());
    FilterList.Entry pinned =
        commands.stream().filter(e -> e.text().equals("Pinned")).findFirst().orElseThrow();
    assertEquals(Menu.CHECKED, pinned.symbol());
    assertFalse(pinned.checked());
  }

  @Test
  void anItemWiderThanTheWindowEndsInAnEllipsisAndShowsWholeInATooltip() throws IOException {
    String path =
        "Production / Europe / Reporting / Quarterly / Finance / Controlling / Archive / Northwest";
    String primary = path + " / Primary";
    String secondary = path + " / Secondary";
    Menu.State state = new Menu.State();
    List<Menu.Item> folders = List.of(Menu.item(primary, () -> {}), Menu.item(secondary, () -> {}));
    List<Menu.Item> items =
        List.of(Menu.item("Rename…", () -> {}), Menu.submenu("Move to", folders));
    App<Menu.State> app = new App<>(
            state,
            s -> col()
                .wFull()
                .hFull()
                .fill(Theme.DARK.surface().window())
                .child(Menu.contextMenu(El.el().key("target").wFull().hFull(), s, items)))
        .provide(Theme.CURRENT, s -> Theme.DARK);
    app.textRendering(com.rethinkj.ui.text.TextRendering.LINUX);
    String image = "menu-cut-dark";
    Script.run(
        "size 640 240\nframe\npress 300,20 right\nframe\nadvance 1\nframe\n"
            + "press label=\"Move to\"\nframe\nadvance 1\nframe\nsnap cut\n"
            + "move #subitem-1\nframe\nadvance 1\nframe\nsnap hovered\n"
            + "key ArrowDown\nframe\nadvance 1\nframe\nsnap "
            + image,
        app,
        out);
    String cut = java.nio.file.Files.readString(out.resolve("cut.tree.txt"));
    assertTrue(cut.contains("label=\"" + secondary + "\""), "the label is the whole text");
    assertFalse(cut.contains("role=tooltip"), cut);
    String hovered = java.nio.file.Files.readString(out.resolve("hovered.tree.txt"));
    assertTrue(hovered.contains("role=tooltip label=\"" + secondary + "\""), hovered);
    String tree = java.nio.file.Files.readString(out.resolve(image + ".tree.txt"));
    assertTrue(tree.contains("role=tooltip label=\"" + primary + "\""), "the keys show it too");
    assertEquals(1, tree.split("role=tooltip", -1).length - 1, "not the pointer's as well");
    Golden.assertMatches(
        image,
        com.rethinkj.ui.render.Png.decode(
            java.nio.file.Files.readAllBytes(out.resolve(image + ".png"))),
        tree);
  }

  @Test
  void aMenuButtonAndSelectAtTheBottomOpenAboveWhenAskedEvenWhenTheyFitBelow() throws IOException {
    record View(Menu.State menu, Menu.State select) {}
    View state = new View(new Menu.State(), new Menu.State().opens(Side.TOP));
    List<Menu.Item> items =
        List.of(Menu.item("Rename connection", () -> {}), Menu.item("Duplicate", () -> {}));
    App<View> app = new App<>(
        state,
        s -> col()
            .wFull()
            .hFull()
            .justify(Style.Content.END)
            .padding(0, 20, 80, 20)
            .child(row()
                .wFull()
                .justify(Style.Content.END)
                .gap(16)
                .children(
                    Select.select(List.of("UTF-8", "UTF-16"), 0, s.select, i -> {})
                        .key("choice"),
                    Button.menu(
                            Button.Variant.SECONDARY,
                            "More",
                            s.menu,
                            items,
                            Button.options().opens(Side.TOP, Style.Align.END))
                        .key("actions"))));

    run(app, "frame\npress #actions\nframe\n");
    String[] menuLines = overlayLines(app.tree().dump());
    assertTrue(menuLines[0].contains("overlay top end gap 2 on #actions "), menuLines[0]);
    float[] button = rect(menuLines[0]);
    float[] box = rect(menuLines[1]);
    assertTrue(
        button[1] + button[3] + 2 + box[3] <= 240,
        "menu fits below, so it did not just flip: " + menuLines[0] + " / " + menuLines[1]);
    assertTrue(
        box[1] + box[3] <= button[1], "above the button: " + menuLines[0] + " / " + menuLines[1]);
    assertEquals(button[0] + button[2], box[0] + box[2], 0.01, "right edge aligned with button");
    assertTrue(
        box[0] < button[0],
        "wider menu extends left of the button: " + menuLines[0] + " / " + menuLines[1]);

    run(app, "key Escape\nframe\nadvance 0.3\nframe\npress #choice\nframe\n");
    String[] selectLines = overlayLines(app.tree().dump());
    assertTrue(selectLines[0].contains("overlay top stretch gap 2 on #choice "), selectLines[0]);
    float[] selectButton = rect(selectLines[0]);
    float[] selectBox = rect(selectLines[1]);
    assertTrue(
        selectButton[1] + selectButton[3] + 2 + selectBox[3] <= 240,
        "select list fits below: " + selectLines[0] + " / " + selectLines[1]);
    assertTrue(
        selectBox[1] + selectBox[3] <= selectButton[1],
        "above the select: " + selectLines[0] + " / " + selectLines[1]);
  }

  @Test
  void aDropdownMenuSlidesFromItsAnchorSide() throws IOException {
    Menu.State state = new Menu.State();
    float offset = Theme.DARK.space().s();
    App<Menu.State> app = new App<>(
        state,
        s -> col()
            .padding(8)
            .child(Menu.dropdown(
                Button.button(Button.Variant.SECONDARY, "Open", s::toggle).key("open"),
                s,
                List.of(Menu.item("Rename", () -> {}), Menu.item("Delete", () -> {})))));

    // Below its anchor it starts space().s() closer to it and slides down into place.
    Script.run("size 360 240 scale 2\nframe\npress #open\nframe\n", app, out);
    El menu = app.tree().shownOverlays().getFirst();
    assertEquals(-offset, menu.shownSlideY());
    Script.run("advance 0.02\nframe\n", app, out);
    assertTrue(menu.shownSlideY() > -offset && menu.shownSlideY() < 0);
    Script.run("advance 0.25\nframe\n", app, out);
    assertEquals(0.0f, menu.shownSlideY());
  }

  @Test
  void closingAMenuFadesAndSlidesItsOpenSubmenuOutWithIt() throws IOException {
    Bench bench = new Bench(Theme.DARK);
    App<Bench> app = bench.app();
    Script.run("""
        size 360 240 scale 2
        frame
        press #file
        frame
        advance 0.25
        frame
        press label="Export"
        frame
        advance 0.25
        frame
        """, app, out);
    assertEquals(2, app.tree().shownOverlays().size());
    assertFalse(app.isMoving());
    String jsonLine = null;
    for (String line : app.tree().dump().split("\n")) {
      if (line.contains("label=\"JSON\"") && jsonLine == null) {
        jsonLine = line;
      }
    }
    float[] json = rect(jsonLine);

    // Tab closes the whole menu with its open submenu; both fade and slide out together.
    Script.run("key Tab\nframe\nadvance 0.05\nframe\n", app, out);
    assertFalse(bench.file.isOpen());
    assertTrue(app.isMoving());
    List<El> overlays = app.tree().shownOverlays();
    assertEquals(2, overlays.size());
    El menu = overlays.get(0);
    El submenu = overlays.get(1);
    assertEquals("menu", menu.key());
    assertEquals("submenu", submenu.key());
    assertTrue(menu.isExiting());
    assertTrue(submenu.isExiting());
    assertTrue(menu.opacity() > 0 && menu.opacity() < 1, "menu fading: " + menu.opacity());
    assertTrue(
        submenu.opacity() > 0 && submenu.opacity() < 1, "submenu fading: " + submenu.opacity());
    assertTrue(menu.shownSlideY() < 0, "menu sliding out: " + menu.shownSlideY());
    assertTrue(submenu.shownSlideX() < 0, "submenu sliding out: " + submenu.shownSlideX());

    // Neither takes input while leaving.
    app.pointerDown(json[0] + 10, json[1] + 10);
    app.pointerUp(json[0] + 10, json[1] + 10);
    app.frame();
    assertEquals("Ready", bench.status, "pressing the leaving submenu chose nothing");

    app.advance(0.25);
    assertTrue(app.frame(), "the end of the fade");
    assertFalse(app.isMoving());
    assertTrue(app.tree().shownOverlays().isEmpty());
    assertFalse(app.frame(), "and then nothing is drawn");
  }

  /** The first {@code overlay} line and the line of the overlay's root right after it. */
  private static String[] overlayLines(String dump) {
    String[] lines = dump.split("\n");
    for (int i = 0; i < lines.length - 1; i++) {
      if (lines[i].startsWith("overlay ")) {
        return new String[] {lines[i], lines[i + 1]};
      }
    }
    throw new AssertionError("no overlay in:\n" + dump);
  }
}
