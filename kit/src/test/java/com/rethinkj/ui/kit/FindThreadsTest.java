package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The searches of the find bar ({@link Find}) on another thread, in a text area. */
class FindThreadsTest {

  private static final String OPEN_AND_TYPE_NEEDLE = """
      frame
      focus #notes
      key F control
      frame
      advance 0.25
      frame
      focus #find-field
      type "needle\"""";

  @TempDir
  Path out;

  @BeforeEach
  void needsText() {
    TextLibraries.assumeLoaded();
  }

  static final class Doc {
    String text;
    boolean scope;
    final Find.State find = new Find.State();
    App<Doc> app;

    Doc(String text) {
      this.text = text;
    }
  }

  private static App<Doc> app(Doc doc) {
    App<Doc> app = new App<>(doc, state -> {
      El field = TextField.textArea(state.text, "Notes", v -> state.text = v)
          .wrapText(false)
          .key("notes")
          .lines(6)
          .wFull();
      El target =
          state.scope ? col().wFull().hFull().selectionScope().child(field.readOnly()) : field;
      return col().wFull().hFull().padding(12).child(Find.find(state.app, target, state.find));
    });
    doc.app = app;
    app.textRendering(TextRendering.LINUX);
    return app;
  }

  /** Runs the steps and returns the text area's line of the tree after them. */
  private String run(App<Doc> app, String script) throws IOException {
    Script.run("size 640 240\n" + script + "\nframe\nadvance 0.25\nframe\nsnap s", app, out);
    return Files.readString(out.resolve("s.tree.txt"))
        .lines()
        .filter(l -> l.contains("#notes "))
        .findFirst()
        .orElseThrow();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void closedBarF3FinishesBackgroundJumpAcrossBuilds(boolean scope) throws Exception {
    Doc doc = new Doc(("x".repeat(60) + "\n").repeat(500_000) + "needle");
    doc.scope = scope;
    App<Doc> app = app(doc);
    run(app, "frame\nfocus #notes");
    doc.find.query = "needle";
    run(app, "key F3");
    app.await(Duration.ofSeconds(10));
    app.frame();
    assertEquals(doc.text.length() - 6, Math.min(doc.find.caret, doc.find.anchor));
    assertEquals(doc.text.length(), Math.max(doc.find.caret, doc.find.anchor));
    run(app, "key C control");
    assertEquals("needle", app.clipboard().read());
  }

  @Test
  void aClosedBackgroundJumpThenEditIgnoresStaleJumpOffsets() throws Exception {
    Doc doc = new Doc(("x".repeat(60) + "\n").repeat(500_000) + "needle");
    doc.scope = true;
    App<Doc> app = app(doc);
    run(app, "frame\nfocus #notes");
    doc.find.query = "needle";
    Find.next(doc.find);
    assertNotNull(doc.find.jump, "background jump starts before any delivery frame");
    doc.text = "NEW" + doc.text;
    app.invalidate();
    app.frame();
    app.await(Duration.ofSeconds(10));
    app.frame();
    assertEquals(doc.find.caret, doc.find.anchor, "no selection after stale jump");
    run(app, "key C control");
    assertEquals("", app.clipboard().read(), "clipboard remains empty");
  }

  @Test
  void aJumpOnAnotherThreadSelectsNothingOnceTheTextChanged() throws Exception {
    Doc doc = new Doc(("x".repeat(60) + "\n").repeat(500_000) + "needle");
    App<Doc> app = app(doc);
    run(app, OPEN_AND_TYPE_NEEDLE);
    assertNotNull(doc.find.jump, "the jump takes longer than a frame");
    String before = run(app, "focus #notes\ntype \"NEW\"");
    app.await(Duration.ofSeconds(10));
    app.frame();
    assertEquals(before, run(app, ""), "the jump's offsets were those of the text before");
  }

  @Test
  void aCountOnAnotherThreadForAnOlderTextIsReplaced() throws Exception {
    Doc doc = new Doc("x \n".repeat(100_000));
    App<Doc> app = app(doc);
    run(app, OPEN_AND_TYPE_NEEDLE);
    assertNotNull(doc.find.work, "counting on another thread");
    doc.text = "needle\n" + doc.text;
    app.invalidate();
    app.frame();
    app.await(Duration.ofSeconds(10));
    app.frame();
    assertEquals(doc.text, doc.find.searched);
    assertEquals(1, doc.find.matches.count());
    assertTrue(doc.find.matches.complete());
  }
}
