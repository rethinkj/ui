package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link Kbd} on the baselines of text, and {@link ShortcutField} recording and clearing. */
class ShortcutFieldTest {

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  @Test
  void recordsCombinationCancelsOnEscapeAndClearsOnBackspace() throws IOException {
    final class State {
      Key shortcut;
      int escapes; // Escape keys that went on to the field's ancestors
    }
    State state = new State();
    Theme theme = Theme.DARK;
    App<State> app = new App<>(
            state,
            s -> col()
                .wFull()
                .hFull()
                .padding(theme.space().l())
                .gap(theme.space().m())
                .fill(theme.surface().window())
                .onKey(k -> k.name().equals("Escape") && ++s.escapes > 0)
                .children(
                    row()
                        .align(Style.Align.BASELINE)
                        .gap(theme.space().s())
                        .children(
                            Label.label("Press"),
                            Kbd.kbd(new Key("K", Key.CONTROL, false)),
                            Label.label("to search")),
                    row()
                        .align(Style.Align.BASELINE)
                        .gap(theme.space().s())
                        .children(
                            Label.label(Label.Variant.SMALL, "Press"),
                            Kbd.kbd("Ctrl", "Shift", "P"),
                            Label.label(Label.Variant.SMALL, "for commands")),
                    ShortcutField.shortcutField(s.shortcut, k -> s.shortcut = k).key("shortcut")))
        .provide(Theme.CURRENT, s -> theme);
    app.focusRing(theme.accent().edge());
    app.textRendering(TextRendering.LINUX);

    String script = Files.readString(Path.of("src/test/resources/scripts/shortcut-field.txt"));
    Path dir = out.resolve("dark2");
    List<Path> files = Script.run(script, app, dir);
    Golden.assertSnaps("shortcut-field-dark-2x-", files, "recorded");

    String recorded = Files.readString(dir.resolve("recorded.tree.txt"));
    String recordedField = line(recorded, "#shortcut");
    assertTrue(recordedField.contains("role=textbox"), recordedField);
    assertTrue(recordedField.contains("value=\"Ctrl+Shift+K\""), recordedField);
    assertTrue(recordedField.endsWith(" focused"), recordedField);
    assertTrue(recorded.contains("role=button label=\"Clear\""), recorded);

    assertEquals(1, state.escapes);
    String tabbed = Files.readString(dir.resolve("tabbed.tree.txt"));
    assertTrue(line(tabbed, "#shortcut").contains("value=\"Ctrl+Shift+K\""), tabbed);
    assertTrue(line(tabbed, "role=button label=\"Clear\"").endsWith(" focused"), tabbed);

    String cleared = Files.readString(dir.resolve("cleared.tree.txt"));
    String clearedField = line(cleared, "#shortcut");
    assertFalse(clearedField.contains("value="), clearedField);
    assertTrue(cleared.contains("Press a shortcut"), cleared);
    assertTrue(clearedField.endsWith(" focused"), clearedField);
    assertNull(state.shortcut);
  }

  @Test
  void splitsFormattedShortcutsWithoutRetranslating() {
    assertEquals(List.of("Ctrl", "N"), Kbd.split("Ctrl+N"));
    assertEquals(List.of("Ctrl", "+"), Kbd.split("Ctrl++"));
    assertEquals(List.of("+"), Kbd.split("+"));
    assertEquals(List.of("Num +"), Kbd.split("Num +"));
    assertEquals(List.of("Ctrl", "Num +"), Kbd.split("Ctrl+Num +"));
    assertEquals(List.of("Strg", "Umschalt", "N"), Kbd.split("Strg+Umschalt+N"));
    assertEquals(List.of(), Kbd.split(""));

    var german = Kbd.shortcut(Theme.DARK, "Strg+Umschalt+N", true);
    assertEquals("Strg+Umschalt+N", german.label());
    assertEquals(3, german.children().size());
    assertEquals(1f, german.opacity());

    var dimmed = Kbd.shortcut(Theme.DARK, "Ctrl++", false);
    assertEquals("Ctrl++", dimmed.label());
    assertEquals(
        List.of("Ctrl", "+"), dimmed.children().stream().map(c -> c.label()).toList());
    assertEquals(Icon.Picture.DISABLED_OPACITY, dimmed.opacity());
  }

  private static String line(String dump, String token) {
    return dump.lines().filter(l -> l.contains(token)).findFirst().orElseThrow().strip();
  }
}
