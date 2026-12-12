package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.testing.Elements.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ValueDiffTest {

  @Test
  void nullIsAValueAndShortenedChangesHaveAWholeDescription(@TempDir Path out) throws IOException {
    NeedsText.assumeLoaded();
    String longValue = "An order with a new shipping address";
    var app = new App<>(
            longValue,
            value -> col()
                .wFull()
                .hFull()
                .align(Style.Align.START)
                .children(
                    ValueDiff.changed(null, "").key("change"),
                    ValueDiff.inserted(null).key("added"),
                    ValueDiff.removed("").key("removed"),
                    ValueDiff.changed(value, "delivered").key("long")))
        .provide(Texts.CURRENT, value -> new GermanTexts());
    Script.run("size 164 132\nframe\nmove #long\nframe\nadvance 1\nframe", app, out);
    assertEquals("Geändert von NULL zu leer", find(app, "change").label());
    assertEquals("Eingefügt: NULL", find(app, "added").label());
    assertEquals("Entfernt: leer", find(app, "removed").label());
    assertTrue(
        app.tree()
            .dump()
            .contains("role=tooltip label=\"Geändert von " + longValue + " zu delivered\""),
        app.tree()::dump);
  }
}
