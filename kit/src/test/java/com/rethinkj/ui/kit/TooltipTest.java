package com.rethinkj.ui.kit;

import static com.rethinkj.ui.testing.Elements.bounds;
import static com.rethinkj.ui.testing.Elements.find;
import static com.rethinkj.ui.testing.Elements.labeled;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Text;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The tooltip of the workbench's help button ({@link Bench}): it shows after the pointer has
 * rested on the button, or the keyboard has focused it, for the theme's delay on the app's clock;
 * stored images.
 */
class TooltipTest implements NeedsText {

  @TempDir
  Path out;

  @Test
  void aConditionalHoverReadsTheLaidOutRowOnlyAfterTheDelay() throws IOException {
    Theme t = Theme.DARK;
    String whole = "a name too long for the row";
    int[] reads = {0};
    App<int[]> app = new App<>(
        reads,
        r -> El.col().wFull().hFull().rows(1, t.grid().rowHeight(), i -> {
          El text = Label.label(whole).ellipsis().minSize(0, 0).grow(1);
          return Tooltip.whenHovered(t, El.row().key("anchor").child(text), () -> {
            r[0]++;
            assertTrue(text.width() > 0, "the row's layout is available");
            return text.text().shortened() ? whole : null;
          });
        }));
    Script.run("size 60 120\nframe\nmove #anchor\nframe\nadvance 0.49\nframe", app, out);
    assertEquals(0, reads[0], "no measurements while waiting");
    assertFalse(app.tree().dump().contains("role=tooltip"));
    Script.run("advance 0.01\nframe", app, out);
    assertTrue(reads[0] > 0);
    assertEquals(whole, find(app, "anchor").overlays().getFirst().label());

    Script.run("size 600 120\nframe\nadvance 0.25\nframe", app, out);
    assertFalse(app.tree().dump().contains("role=tooltip"), "the text now fits");
    Script.run("size 60 120\nframe\npress #anchor\nframe\nadvance 1\nframe", app, out);
    assertFalse(app.tree().dump().contains("role=tooltip"), "a press keeps the tooltip away");
  }

  @Test
  void theNextAnchorShowsItsTooltipAtOnceUntilAPress() throws IOException {
    App<int[]> app = new App<>(
        new int[0],
        s -> El.row()
            .gap(40)
            .child(Tooltip.whenShortened(El.text("C").key("c"), "C"))
            .child(Tooltip.tooltip(El.el().key("a").size(20, 20), "A"))
            .child(Tooltip.tooltip(El.el().key("b").size(20, 20), "B"))
            .child(Tooltip.whenShortened(El.text("D is cut").ellipsis().w(20).key("d"), "D")));
    Script.run("size 240 100\nframe\nmove #c\nframe\nadvance 0.5\nframe\nmove #a\nframe", app, out);
    assertFalse(app.tree().dump().contains("role=tooltip"), "C's text fits: nothing showed");
    Script.run("advance 0.5\nframe", app, out);
    assertTrue(app.tree().dump().contains("role=tooltip label=\"A\""));
    Script.run("move #b\nframe", app, out);
    assertTrue(app.tree().dump().contains("role=tooltip label=\"B\""), "at once after A's");
    Script.run("press #b\nframe\nmove #a\nframe", app, out);
    assertFalse(app.tree().dump().contains("role=tooltip label=\"A\""), "a press ends that");
    Script.run("move #d\nframe\nadvance 0.5\nframe", app, out);
    assertTrue(app.tree().dump().contains("role=tooltip label=\"D\""));
    Script.run("move #a\nframe", app, out);
    assertTrue(app.tree().dump().contains("role=tooltip label=\"A\""), "at once after D's");
  }

  @Test
  void tabPassesTheFocusableContentOfATooltipBy() throws IOException {
    App<int[]> app = new App<>(
        new int[0],
        s -> El.col()
            .gap(2)
            .child(Tooltip.tooltip(
                El.el().key("anchor").size(20, 20).focusable(),
                () -> El.el().key("link").size(60, 20).focusable()))
            .child(El.el().key("below").size(40, 40).focusable()));
    Script.run("size 200 100\nframe\nfocus #anchor\nframe\nadvance 0.75\nframe", app, out);
    assertTrue(app.tree().dump().contains("#link"), "the tooltip shows");
    Script.run("key Tab\nframe", app, out);
    String dump = app.tree().dump();
    assertTrue(dump.lines().anyMatch(l -> l.contains("#below") && l.endsWith(" focused")), dump);
  }

  @ParameterizedTest(name = "{0} at {1}x")
  @CsvSource({"dark, 2", "light, 2"})
  void showsBelowItsAnchorAfterTheDelay(String theme, int scale) throws IOException {
    Bench.assertScript("tooltip", theme, scale, out, "shown");
    String waiting = Bench.tree(out, "tooltip", theme, scale, "waiting");
    assertFalse(waiting.contains("overlay"), waiting);
    assertTrue(waiting.contains("label=\"?\""), waiting);
    String shown = Bench.tree(out, "tooltip", theme, scale, "shown");
    assertTrue(
        shown.contains("\noverlay bottom center gap 6 on #help role=button label=\"?\""), shown);
    assertTrue(shown.contains(" role=tooltip label=\"Keyboard shortcuts\" "), shown);
  }

  @Test
  void showsWhenTheKeyboardFocusedItsAnchorAndGoesWithAKey() throws IOException {
    App<Bench> app = Bench.assertScript("keytip", "dark", 2, out);
    String shown = Bench.tree(out, "keytip", "dark", 2, "shown");
    assertTrue(
        shown.contains("\noverlay bottom center gap 6 on #help role=button label=\"?\""), shown);
    assertTrue(shown.contains(" label=\"?\" ") && shown.contains(" focused\n"), shown);
    String size = "size 360 240 scale 2\n";
    Script.run(size + "key A\nframe\nadvance 0.25\nframe\n", app, out); // it fades out
    assertFalse(app.tree().dump().contains("role=tooltip"), "a key hid it");
    Script.run(
        size + "advance 1\nframe\nkey Tab shift\nkey Tab\nframe\nadvance 0.5\nframe\n", app, out);
    assertTrue(app.tree().dump().contains("role=tooltip"), "back with the focus");
    Script.run(size + "key Tab\nframe\nadvance 0.25\nframe\n", app, out);
    assertFalse(app.tree().dump().contains("role=tooltip"), "the focus left");
  }

  @Test
  void aNarrowTooltipKeepsTheShortcutInsideItsPadding() throws IOException {
    App<int[]> app = new App<>(
        new int[0],
        state -> El.col()
            .child(Tooltip.tooltip(
                El.el().key("save").size(40, 20),
                "Save notification_preferences.json",
                Tooltip.options()
                    .kind(Callout.Kind.INFO)
                    .shortcut(Key.CONTROL, "S")
                    .description("Write your changes to the current file."))));
    Script.run("size 200 180\nframe\nmove #save\nframe\nadvance 1\nframe", app, out);
    El panel = find(app, "save").overlays().getFirst();
    float end = bounds(app, panel).right() - panel.padding(Side.RIGHT) - panel.border(Side.RIGHT);
    assertEquals(end, bounds(app, labeled(panel, "Ctrl+S")).right(), 1);
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"line\n", "word ", "i\n"})
  void aLongTextShowsTheLinesThatFitInTheWindowAndEndsInAnEllipsis(String part) throws IOException {
    String tip = part.repeat(500);
    App<int[]> app = new App<>(
        new int[0],
        s -> El.col()
            .padding(40)
            .child(Tooltip.tooltip(
                El.el().key("a").size(40, 20), tip, Tooltip.options().description("below"))));
    Script.run("size 560 240\nframe\nmove #a\nframe\nadvance 1\nframe", app, out);
    El panel = find(app, "a").overlays().getFirst();
    assertTrue(panel.y() >= 0 && panel.y() + panel.height() <= 240, "in the window");
    El words = panel.children().getFirst(); // the text, and the description below it
    float end = panel.height() - panel.padding(Side.BOTTOM) - panel.border(Side.BOTTOM);
    assertTrue(words.y() + words.height() <= end, "the description too ends in the panel");
    Text text = words.children().getFirst().text();
    assertTrue(text.shortened());
    assertTrue(text.lines().getLast().width() > 0, "the last line shows its ellipsis");
  }
}
