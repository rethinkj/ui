package com.rethinkj.ui.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.render.Png;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The structural pieces as {@link Sheets} lays them out, compared with the stored images {@code
 * structure-<view>-<theme>-<scale>x}: cards in their variants, nested, flush and pressable; a
 * section with a group of rows of every kind and dividers; a form with labels beside and above;
 * and the choices settings need with a callout and an empty state.
 */
class StructureTest implements NeedsText {

  @TempDir
  Path out;

  @ParameterizedTest(name = "{0} at {1}x")
  @CsvSource({"dark, 2", "light, 2"})
  void looksAsStored(String theme, int scale) throws IOException {
    check("cards", theme, scale, 640, 432, Sheets::cards);
    check("rows", theme, scale, 520, 656, Sheets::rows);
    check("form", theme, scale, 640, 268, Sheets::form);
    check("form-groups", theme, scale, 720, 470, Sheets::formGroups);
    check("choices", theme, scale, 400, 560, Sheets::choices);
    String tree = check("callouts", theme, scale, 560, 480, Sheets::callouts);
    // In the card of 400, the buttons went below the text, at its right; elsewhere beside it.
    float[] text = rect(line(tree, "text \"Three rows"));
    float[] commit = rect(line(tree, "label=\"Commit\""));
    assertTrue(commit[1] >= text[1] + text[3], "below the text: " + tree);
    float[] note = rect(line(tree, "#narrow role=note"));
    float trailing = Theme.DARK.space().l();
    assertTrue(
        Math.abs(commit[0] + commit[2] - (note[0] + note[2] - trailing)) <= 1,
        "at the right: " + tree);
    float[] open = rect(line(tree, "label=\"Open\""));
    float[] answered = rect(line(tree, "text \"The server answered"));
    assertTrue(open[0] >= answered[0] + answered[2], "beside the text: " + tree);
    float[] signIn = rect(line(tree, "label=\"Sign in\""));
    float[] paused = rect(line(tree, "text \"Changes stay local"));
    assertTrue(signIn[0] >= paused[0] + paused[2], "neutral beside the text: " + tree);
  }

  @Test
  void narrowRowsWrapTheirTextAndKeepTheirControlsWhole() throws IOException {
    String tree = check("rows-narrow", "dark", 1, 284, 700, Sheets::rows);
    // The controls keep their widths, and each row's text ends before its control.
    assertTrue(tree.contains("role=combobox label=\"JetBrains Mono\" "), tree);
    assertEquals("160x28", size(line(tree, "role=combobox")));
    assertEquals("100x28", size(line(tree, "role=spinbutton")));
    String title = line(tree, "text \"Columns per tab stop\"");
    String field = line(tree, "role=spinbutton");
    assertTrue(right(title) <= left(field), title + " / " + field);
    assertTrue(height(title) > 16, "the description wraps: " + title);
  }

  /**
   * Runs the view in a window of this size and compares the snap with {@code
   * structure-<name>-<theme>-<scale>x}.
   *
   * @return the snap's tree
   */
  private String check(
      String name, String theme, int scale, int width, int height, Function<Sheets, El> view)
      throws IOException {
    App<Sheets> app = new Sheets(theme.equals("dark") ? Theme.DARK : Theme.LIGHT).app(view);
    String image = "structure-" + name + "-" + theme + "-" + scale + "x";
    Script.run(
        "size " + width + " " + height + " scale " + scale + "\nframe\nsnap " + image, app, out);
    String tree = Files.readString(out.resolve(image + ".tree.txt"));
    Golden.assertMatches(image, Png.decode(Files.readAllBytes(out.resolve(image + ".png"))), tree);
    return tree;
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"dark", "light"})
  void aNarrowFormWrapsItsRowOfFields(String theme) throws IOException {
    String tree = check("form-groups-narrow", theme, 1, 340, 368, Sheets::formGroupsNarrow);
    assertTrue(left(line(tree, "#beside-port")) < left(line(tree, "#beside-host")) + 72, tree);
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"dark", "light"})
  void aWarningStandsWhereAnErrorWouldAndLeavesTheFieldValid(String theme) throws IOException {
    String tree = check("form-warning", theme, 2, 560, 220, Sheets::formWarning);
    String driver = line(tree, "#driver");
    assertTrue(driver.contains("warning=\"42.7.15 is 1 day old"), driver);
    assertFalse(driver.contains(" invalid"), driver);
    assertFalse(tree.contains("The version the connection loads"), "in place of the help");
    // In a row, the warning lies below the row as an error does, and an error wins over it.
    float[] host = rect(line(tree, "#host"));
    float[] warning = rect(line(tree, "text \"Outside the local network"));
    assertTrue(warning[1] >= host[1] + host[3], tree);
    String port = line(tree, "#port");
    assertTrue(port.contains("invalid error=\"Digits only\"") && !port.contains("warning="), port);
    assertFalse(tree.contains("Ports below 1024"), tree);
  }

  @Test
  void aNarrowDividerShortensItsTextAndKeepsItsFullLabel() {
    String label = "New messages since yesterday";
    App<Object> app =
        new App<>(new Object(), state -> El.col().wFull().child(Divider.divider(label)));
    app.resize(96, 40, 1);
    app.frame();
    El divider = app.tree().children().getFirst();
    assertEquals(label, divider.label());
    El words = divider.children().stream()
        .filter(child -> child.text() != null)
        .findFirst()
        .orElseThrow();
    assertTrue(words.text().shortened());
    assertTrue(words.x() + words.width() <= divider.width());
  }

  @Test
  void theDotsKeepTheNaturalWidthOfAnEmptyStateWithAShortTitle() {
    Theme theme = Theme.DARK;
    App<Object> app = new App<>(
            new Object(),
            state -> El.col()
                .wFull()
                .align(Style.Align.START)
                .child(EmptyState.emptyState(Symbol.FOLDER, "Empty", null, null)))
        .provide(Theme.CURRENT, state -> theme);
    app.resize(300, 200, 1);
    app.frame();
    assertEquals(
        2 * (theme.size().control() + theme.space().xxl()),
        app.tree().children().getFirst().width());
  }

  @Test
  void aPathWithoutSpacesBreaksInsideACalloutAndAnEmptyState() throws IOException {
    String text = "Cannot read the connections in"
        + " /a/very/long/path/without/any/space/connections.json: it is not valid JSON.";
    for (El view : new El[] {
      Callout.callout(Callout.Kind.DANGER, "Cannot read the connections", text),
      EmptyState.emptyState(Symbol.DATABASE, "No connections", text, null)
    }) {
      App<Object> app = new App<>(new Object(), s -> El.col().size(260, 400).child(view));
      Script.run("size 260 400\nframe\nsnap path", app, out);
      String tree = Files.readString(out.resolve("path.tree.txt"));
      float[] path = rect(line(tree, "text \"Cannot read the connections in"));
      assertTrue(path[3] > 40, "on three lines or more: " + path[3]);
      tree.lines().filter(l -> l.strip().startsWith("text ")).forEach(l -> {
        float[] r = rect(l.strip());
        assertTrue(r[0] >= 0 && r[0] + r[2] <= 260, "inside the box of 260: " + l.strip());
      });
    }
  }

  @Test
  void aCalloutTooNarrowForItsActionsInARowStacksThemAtItsRight() throws IOException {
    int[] presses = new int[2];
    App<int[]> app = new App<>(
        presses,
        p -> El.col()
            .w(160)
            .child(Callout.callout(
                Callout.Kind.WARNING,
                "The update was not applied",
                "Files were in use, as by a virus scanner.",
                Button.button(Button.Variant.SECONDARY, "Try again", () -> p[0]++),
                Button.button(Button.Variant.SECONDARY, "Dismiss", () -> p[1]++))));
    Script.run("""
        size 300 400
        frame
        press role=button label="Try again"
        press role=button label="Dismiss"
        frame
        snap narrow
        """, app, out);
    String tree = Files.readString(out.resolve("narrow.tree.txt"));
    float[] note = rect(line(tree, "role=note"));
    float[] again = rect(line(tree, "label=\"Try again\""));
    float[] dismiss = rect(line(tree, "label=\"Dismiss\""));
    for (float[] button : new float[][] {again, dismiss}) {
      assertTrue(button[0] >= note[0] && button[0] + button[2] <= note[0] + note[2], tree);
      assertTrue(button[1] >= note[1] && button[1] + button[3] <= note[1] + note[3], tree);
    }
    assertTrue(dismiss[1] >= again[1] + again[3], "below each other: " + tree);
    assertEquals(again[0] + again[2], dismiss[0] + dismiss[2], 0.5f, "at the right: " + tree);
    assertEquals(1, presses[0]);
    assertEquals(1, presses[1]);
  }

  @Test
  void calloutOptionsSupportCustomBodyIconPinnedCloseAndNullActions() throws IOException {
    int[] closed = new int[1];
    App<int[]> app = new App<>(
        closed,
        c -> El.col()
            .w(260)
            .gap(8)
            .children(
                Callout.callout(
                        Callout.Kind.WARNING,
                        "Sync paused",
                        Callout.options()
                            .variant(Callout.Variant.NEUTRAL)
                            .icon(Symbol.ARROW_SYNC)
                            .body(Label.label(Label.Variant.MONO, "retry in 30s"))
                            .onClose(() -> c[0]++)
                            .actions(
                                null,
                                Button.button(Button.Variant.SECONDARY, "Retry now", () -> {})))
                    .key("rich"),
                Callout.callout(
                        Callout.Kind.INFO,
                        "Sync paused",
                        Callout.options()
                            .onClose(() -> {})
                            .actions(Button.button(Button.Variant.SECONDARY, "Sign in", () -> {})))
                    .key("bare"),
                Callout.callout(Callout.Kind.INFO, "Empty body", "", (El) null).key("empty"),
                Callout.callout(Callout.Kind.INFO, "Empty body", null).key("none"),
                Callout.callout(Callout.Kind.INFO, "Empty body").key("plain"),
                Card.flush(
                    Card.toolbar(
                        "Title", null, null, Button.button(Button.Variant.GHOST, "Go", () -> {})),
                    Card.header("Sub", null, (El) null),
                    Card.footer(null, (El) null))));
    Script.run("""
        size 300 560
        frame
        press role=button label="Close" in #rich
        frame
        snap options
        """, app, out);
    String tree = Files.readString(out.resolve("options.tree.txt"));
    assertEquals(1, closed[0]);
    assertTrue(tree.contains("label=\"arrow_sync\""), tree);
    assertTrue(tree.contains("text \"retry in 30s\""), tree);
    // Close button stays anchored at the top right even when the action wraps below the body.
    float[] close = rect(line(tree, "label=\"Close\""));
    float[] title = rect(line(tree, "text \"Sync paused\""));
    float[] retry = rect(line(tree, "label=\"Retry now\""));
    assertTrue(retry[1] > title[1] + title[3], "action wrapped below title: " + tree);
    assertTrue(close[1] < retry[1], "close stays pinned at top right: " + tree);
    // Without a body too, the close button stays at the top when the action wraps.
    float[] bare = rect(line(tree, "#bare role=note"));
    float[] bareClose = rect(tree.lines()
        .dropWhile(l -> !l.contains("#bare role=note"))
        .filter(l -> l.contains("label=\"Close\""))
        .findFirst()
        .orElseThrow());
    assertTrue(bareClose[1] - bare[1] < 16, "close at the top without a body: " + tree);
    // Empty text and null actions leave the same height as a title-only callout.
    assertEquals(
        height(line(tree, "#plain role=note")), height(line(tree, "#empty role=note")), 0.5f, tree);
    assertEquals(
        height(line(tree, "#plain role=note")), height(line(tree, "#none role=note")), 0.5f, tree);
  }

  static String line(String tree, String part) {
    return tree.lines().filter(l -> l.contains(part)).findFirst().orElseThrow().strip();
  }

  /** The rectangle {@code x,y wxh} of a dump's line, after its quoted parts. */
  static float[] rect(String line) {
    String plain = line.replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"");
    var m = java.util.regex.Pattern.compile(" (-?[\\d.]+),(-?[\\d.]+) ([\\d.]+)x([\\d.]+)")
        .matcher(plain);
    assertTrue(m.find(), line);
    return new float[] {
      Float.parseFloat(m.group(1)),
      Float.parseFloat(m.group(2)),
      Float.parseFloat(m.group(3)),
      Float.parseFloat(m.group(4))
    };
  }

  private static String size(String line) {
    float[] r = rect(line);
    return Math.round(r[2]) + "x" + Math.round(r[3]);
  }

  private static float left(String line) {
    return rect(line)[0];
  }

  private static float right(String line) {
    float[] r = rect(line);
    return r[0] + r[2];
  }

  private static float height(String line) {
    return rect(line)[3];
  }
}
