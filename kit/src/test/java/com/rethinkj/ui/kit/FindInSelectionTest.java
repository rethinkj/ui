package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The lines a search in the selection keeps to ({@link Find}) as the text area is edited. */
class FindInSelectionTest {

  /** Finds "b" in the first two lines, then puts the caret at the start of the text area. */
  private static final String FIND_IN_THE_FIRST_TWO_LINES = """
      focus #notes
      key ArrowDown shift
      key ArrowDown shift
      key F control
      frame
      advance 0.25
      frame
      focus #find-field
      type "b"
      key L alt
      frame
      focus #notes
      key Home control""";

  @TempDir
  Path out;

  @BeforeEach
  void needsText() {
    TextLibraries.assumeLoaded();
  }

  static final class Doc {
    String text = "a\nb\nc";
    final Find.State find = new Find.State();
    App<Doc> app;

    String scope() {
      return text.substring(find.range.from(), find.range.to());
    }
  }

  @Test
  void typingAndDeletingKeepTheScopeOnItsLines() throws IOException {
    Doc doc = new Doc();
    App<Doc> app = app(doc);
    run(app, FIND_IN_THE_FIRST_TWO_LINES + "\ntype \"xx\"");
    assertEquals("xxa\nb\nc", doc.text);
    assertEquals("xxa\nb\n", doc.scope(), "typed in the first of its lines");
    run(app, "key Z control");
    assertEquals("a\nb\n", doc.scope(), "undone");
    run(app, "key Z control shift");
    assertEquals("xxa\nb\n", doc.scope(), "redone");

    run(app, "key Home control\nkey ArrowDown\nkey ArrowDown\nkey Backspace\nkey Backspace");
    assertEquals("xxa\nc", doc.text);
    assertEquals("xxa\n", doc.scope(), "its last line deleted");
    run(app, "key Z control");
    assertEquals("xxa\nb\n", doc.scope(), "and put back");
    run(app, "key Home control\nkey ArrowDown shift\nkey Delete");
    assertEquals("b\n", doc.scope(), "its first line deleted");
    run(app, "key Z control");
    assertEquals("xxa\nb\n", doc.scope(), "and put back");

    run(app, "key Home control\nkey ArrowDown\nkey End\ntype \"b\"");
    assertEquals("xxa\nbb\n", doc.scope(), "typed inside it");

    run(app, "key ArrowLeft\nkey End shift control\ntype \"q\"\nkey Enter\ntype \"c\"");
    assertEquals("xxa\nbq\nc", doc.text);
    assertEquals("xxa\nbq", doc.scope(), "deleted across its end, and the line after it stays out");

    run(app, "key Home control\nkey Enter\nkey ArrowUp\ntype \"z\"");
    assertEquals("z\nxxa\nbq\nc", doc.text);
    assertEquals("xxa\nbq", doc.scope(), "a line put above it");
  }

  @Test
  void anUndoOfDeletionsThatReachedItsEdgePutsThemBack() throws IOException {
    Doc doc = new Doc();
    App<Doc> app = app(doc);
    run(app, FIND_IN_THE_FIRST_TWO_LINES + "\nkey ArrowDown\nkey Delete\nkey Delete");
    assertEquals("a\nc", doc.text);
    assertEquals("a\n", doc.scope(), "its last line deleted with Delete");
    run(app, "key Z control");
    assertEquals("a\nb\n", doc.scope(), "and put back in one step");

    run(app, "key Home control\nkey ArrowDown\nkey Backspace\nkey Backspace");
    assertEquals("b\nc", doc.text);
    assertEquals("b\n", doc.scope(), "its first line deleted with Backspace");
    run(app, "key Z control");
    assertEquals("a\nb\n", doc.scope(), "and put back in one step");
  }

  @Test
  void undoRestoresIdenticalLinesOnEitherSideOfTheEndSeparately() throws IOException {
    Doc doc = new Doc();
    doc.text = "a\nb\nb\nz";
    App<Doc> app = app(doc);
    run(app, FIND_IN_THE_FIRST_TWO_LINES + "\nkey ArrowDown\nkey Delete\nkey Delete");
    run(app, "key Home\nkey Delete\nkey Delete");
    assertEquals("a\nz", doc.text);
    run(app, "key Z control");
    assertEquals("a\nb\nz", doc.text);
    assertEquals("a\n", doc.scope(), "the line after it stays out");
    run(app, "key Z control");
    assertEquals("a\nb\n", doc.scope());
  }

  @Test
  void undoRestoresTheLastLineAndItsLineFeedSeparately() throws IOException {
    Doc doc = new Doc();
    doc.text = "a\nbc\nz";
    App<Doc> app = app(doc);
    run(app, FIND_IN_THE_FIRST_TWO_LINES + "\nkey ArrowDown\nkey ArrowDown\nkey Backspace");
    run(app, "key Home\nkey Delete\nkey Delete\nkey Delete");
    assertEquals("a\n", doc.text);
    assertEquals("a\n", doc.scope(), "deleted after a line feed deleted at its end");
    run(app, "key Z control");
    assertEquals("a\nbcz", doc.text);
    assertEquals("a\nbc", doc.scope(), "bc put back");
    run(app, "key Z control");
    assertEquals("a\nbc\n", doc.scope(), "and then the line feed");
  }

  @Test
  void undoRestoresSuccessiveSelectionsAcrossTheEnd() throws IOException {
    Doc doc = new Doc();
    doc.text = "a\nbcd\nuvw";
    App<Doc> app = app(doc);
    run(app, FIND_IN_THE_FIRST_TWO_LINES + "\nkey ArrowDown\nkey ArrowDown\nkey Backspace");
    String deleteTwo = "key ArrowLeft\nkey ArrowRight shift\nkey ArrowRight shift\nkey Delete";
    run(app, deleteTwo + "\n" + deleteTwo);
    assertEquals("a\nbw", doc.text);
    run(app, "key Z control");
    assertEquals("a\nbc", doc.scope(), "each step put back");
    run(app, "key Z control");
    assertEquals("a\nbcd", doc.scope());
    run(app, "key Z control");
    assertEquals("a\nbcd\n", doc.scope());
  }

  @Test
  void copyKeepsADeletionRunAndRedoEndsIt() throws IOException {
    Doc doc = new Doc();
    App<Doc> app = app(doc);
    run(
        app,
        FIND_IN_THE_FIRST_TWO_LINES
            + "\nkey ArrowDown\nkey Delete\nkey F3\nkey C control\nkey Delete");
    assertEquals("a\nc", doc.text);
    run(app, "key Z control");
    assertEquals("a\nb\n", doc.scope(), "keys that keep the field's step between them");
    run(app, "key Delete\nkey Z control\nkey Z control shift\nkey Delete\nkey Z control");
    assertEquals("a\n\n", doc.scope(), "a Delete after a redo, a step of its own");
  }

  @Test
  void cutAndDeleteAreSeparateUndoSteps() throws IOException {
    Doc doc = new Doc();
    App<Doc> app = app(doc);
    run(app, FIND_IN_THE_FIRST_TWO_LINES + "\nkey ArrowDown\nkey ArrowRight shift");
    run(app, "key Delete shift\nkey Delete\nkey Z control");
    assertEquals("a\n\nc", doc.text);
    assertEquals("a\n\n", doc.scope(), "a Delete after a cut, a step of its own");
  }

  @Test
  void anUndoOfDeletingAllItsLinesPutsThemBack() throws IOException {
    String[] deletions = {
      "key ArrowDown shift\nkey ArrowDown shift\nkey Delete",
      "key Delete\nkey Delete\nkey Delete\nkey Delete",
      "key ArrowDown\nkey ArrowDown\nkey Backspace\nkey Backspace\nkey Backspace\nkey Backspace",
      "key ArrowUp\nkey ArrowDown shift\nkey ArrowDown shift\nkey ArrowDown shift\nkey Delete",
      "key ArrowLeft\nkey Delete\nkey Delete\nkey Delete\nkey Delete\nkey Delete"
    };
    for (String deletion : deletions) {
      Doc doc = new Doc();
      doc.text = "a\nb\nc\nd";
      App<Doc> app = app(doc);
      run(app, "focus #notes\nkey ArrowDown\n" + FIND_IN_THE_FIRST_TWO_LINES);
      assertEquals("b\nc\n", doc.scope());
      run(app, "key ArrowDown\n" + deletion);
      assertEquals("", doc.scope(), deletion);
      run(app, "key Z control");
      assertEquals("a\nb\nc\nd", doc.text, deletion);
      assertEquals("b\nc\n", doc.scope(), deletion);
      assertTrue(doc.find.inSelection(), deletion);
    }

    Doc doc = new Doc();
    doc.text = "a\nb\nc\nd";
    App<Doc> app = app(doc);
    run(app, "focus #notes\nkey ArrowDown\n" + FIND_IN_THE_FIRST_TWO_LINES);
    run(app, "key ArrowDown\nkey ArrowDown shift\nkey Delete shift\nkey Delete\nkey Delete");
    assertEquals("a\nd", doc.text);
    run(app, "key Z control\nkey Z control");
    assertEquals("a\nb\nc\nd", doc.text);
    assertEquals("b\nc\n", doc.scope(), "its first line cut, then the others deleted");
  }

  @Test
  void anEditTheAppChangesKeepsTheScopeOnItsLines() throws IOException {
    Doc doc = new Doc();
    App<Doc> app = app(doc);
    run(app, FIND_IN_THE_FIRST_TWO_LINES + "\ntype \"y\"");
    assertEquals("Ya\nb\nc", doc.text);
    assertEquals("Ya\nb\n", doc.scope());
  }

  /** A text area whose app writes a typed y as Y. */
  private static App<Doc> app(Doc doc) {
    App<Doc> app = new App<>(
        doc,
        s -> col()
            .wFull()
            .hFull()
            .padding(12)
            .child(Find.find(
                s.app,
                TextField.textArea(s.text, "Notes", v -> s.text = v.replace('y', 'Y'))
                    .key("notes")
                    .lines(6)
                    .wFull(),
                s.find)));
    doc.app = app;
    app.textRendering(TextRendering.LINUX);
    return app;
  }

  private void run(App<Doc> app, String script) throws IOException {
    Script.run("size 640 240 scale 2\nframe\n" + script + "\nframe", app, out);
  }
}
