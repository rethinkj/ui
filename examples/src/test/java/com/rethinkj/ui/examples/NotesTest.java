package com.rethinkj.ui.examples;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class NotesTest {

  /**
   * Runs the example's {@code main} on {@code notes.txt}; see {@link Snaps#check}. The note's
   * window is snapped under its title, as {@code groceries-notes-torn.png}.
   */
  @Test
  void theScriptShowsTheStoredFramesOfEachWindow() throws IOException {
    Snaps.check("notes", Notes::main);
    assertTrue(Files.exists(Path.of("target/notes/groceries-notes-torn.png")));
    assertTrue(
        Snaps.line("notes", "notes-edited", "#text-Groceries").contains("Coffee, bread, milk"),
        "the row shows the edit of the note's window");

    Path lightOut = Path.of("target/notes-light");
    Snaps.clear(lightOut);
    Notes notes = new Notes();
    notes.theme = Theme.LIGHT;
    notes.app = new App<>(notes, Notes::view).provide(Theme.CURRENT, Notes::theme);
    notes.app.textRendering(TextRendering.LINUX);
    Script.run(Snaps.script("notes"), notes.app, lightOut);
    Snaps.comparePair(lightOut, "notes-row", "notes-row-light");
    Snaps.comparePair(lightOut, "notes-torn", "notes-torn-light");
    Snaps.comparePair(lightOut, "groceries-notes-torn", "groceries-notes-torn-light");
  }
}
