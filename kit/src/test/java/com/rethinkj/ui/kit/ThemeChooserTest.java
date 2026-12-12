package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.WindowPart;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ThemeChooserTest {

  private ThemePreset preset = ThemePreset.DEFAULT;
  private AppShell.Decoration decoration = AppShell.Decoration.ORBIT;

  private El view() {
    El choices = col()
        .children(
            ThemeChooser.themeChooser(preset, value -> preset = value).key("colors"),
            ThemeChooser.decorationChooser(decoration, value -> decoration = value));
    return AppShell.appShell(
        null, "Settings", List.of(), List.of(), decoration, Card.card(choices));
  }

  @Test
  void choosingAColorAndDecorationRebuildsTheSameWindow(@TempDir Path out) throws IOException {
    NeedsText.assumeLoaded();
    App<ThemeChooserTest> app = new App<>(this, ThemeChooserTest::view)
        .provide(Theme.CURRENT, state -> state.preset.dark())
        .provide(Texts.CURRENT, state -> new GermanTexts());
    Script.run("size 660 520\nframe", app, out);
    assertEquals(ThemePreset.GRAPHITE.dark().surface().window(), app.tree().fill());
    assertEquals(WindowPart.DRAG, app.windowPart(300, 24));
    assertEquals(WindowPart.CLOSE, app.windowPart(645, 24));
    Script.run("""
        size 660 520
        press role=radio label="Kobalt"
        frame
        focus #colors
        key ArrowRight
        frame
        key Tab
        key ArrowLeft
        frame
        """, app, out);
    assertEquals(ThemePreset.MIDNIGHT_GOLD, preset);
    assertEquals(AppShell.Decoration.WAVE, decoration);
    assertEquals(preset.dark().surface().window(), app.tree().fill());
    for (String name : List.of("Nachtgold", "Welle")) {
      assertTrue(app.tree()
          .dump()
          .lines()
          .anyMatch(line ->
              line.contains("role=radio label=\"" + name + "\"") && line.endsWith(" checked")));
    }
    assertFalse(ThemeChooser.themeChooser(Prop.of(() -> preset, null)).isFocusable());
  }

  @Test
  void presetTextStaysReadableInBothModes() {
    for (ThemePreset value : ThemePreset.values()) {
      for (Theme theme : List.of(value.dark(), value.light())) {
        Theme.Accent accent = theme.accent();
        for (int fill : List.of(accent.color(), accent.hover(), accent.pressed())) {
          assertTrue(Colors.contrast(theme.text().onAccent(), fill) >= 4.5, value.name());
        }
        assertTrue(
            Colors.contrast(theme.segmentText(), theme.surface().segment()) >= 4.5, value.name());
        Theme violet = theme.withAccent(Theme.Hue.VIOLET);
        assertTrue(
            Colors.contrast(violet.text().onAccent(), violet.accent().color()) >= 4.5,
            value.name());
        assertTrue(
            Colors.contrast(theme.text().muted(), theme.surface().window()) >= 4.5, value.name());
        assertTrue(
            Colors.contrast(theme.text().primary(), theme.surface().navigation()) >= 4.5,
            value.name());
      }
    }
  }
}
