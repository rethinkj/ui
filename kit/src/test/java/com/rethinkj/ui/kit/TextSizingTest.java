package com.rethinkj.ui.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Measure;
import com.rethinkj.ui.Text;
import com.rethinkj.ui.testing.NeedsText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TextSizingTest {

  @ParameterizedTest
  @ValueSource(strings = {"", "a", "😀", "e\u0301", "👩🏽‍💻", "🇩🇪", "\r\n"})
  void theMinimumKeepsAWholeFirstGraphemeAndAcceptsEmptyText(String grapheme) {
    assertEquals(grapheme, TextSizing.least(grapheme));
    if (!grapheme.isEmpty()) {
      assertEquals(grapheme + Text.ELLIPSIS, TextSizing.least(grapheme + "rest"));
    }
  }

  @Test
  void aBuildMeasuresTextAtTheWindowsScale() {
    NeedsText.assumeLoaded();
    String words = "The quick brown fox jumps over the lazy dog, twice over and once more";
    float[] measured = {0};
    App<Object> app = new App<>(new Object(), state -> {
      measured[0] = TextSizing.natural(Label.label(Label.Variant.MUTED, words));
      return El.row().child(Label.label(Label.Variant.MUTED, words));
    });
    app.resize(800, 100, 1.25f);
    app.frame();
    El shown = app.tree().children().getFirst();
    assertEquals(1.25f, shown.text().scale());
    assertEquals(TextSizing.measured(shown), measured[0]);
  }

  /** Inter has no Arabic: only a font of the system has it, so this is skipped where none does. */
  @Test
  void aBuildMeasuresWithTheSystemsFontsWhereTheAppFallsBackToThem() {
    NeedsText.assumeLoaded();
    String words = "نص عربي";
    float[] measured = {0, 0};
    App<Object> app = new App<>(new Object(), state -> {
      measured[0] = TextSizing.natural(Label.label(Label.Variant.MUTED, words));
      measured[1] = TextSizing.minimum(Label.label(Label.Variant.MUTED, words));
      return El.row().child(Label.label(Label.Variant.MUTED, words));
    });
    app.systemFonts(true);
    app.resize(800, 100, 1);
    app.frame();
    El shown = app.tree().children().getFirst();
    float bundled = TextSizing.measured(Label.label(Label.Variant.MUTED, words));
    assumeTrue(TextSizing.measured(shown) != bundled, "Skipped: no system font has Arabic");
    assertEquals(TextSizing.measured(shown), measured[0]);
    assertEquals(
        shown
            .text()
            .measure(Float.NaN, Float.NaN, Measure.MIN_CONTENT, Measure.MAX_CONTENT)
            .width(),
        measured[1]);
  }
}
