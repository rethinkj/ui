package com.rethinkj.ui.editor;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.editor.CodeEditor.codeEditor;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Formatted;
import com.rethinkj.ui.Highlighter;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Spans;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The format command of {@link CodeEditor} with a formatter of an app's own language. */
class CodeEditorFormatTest {

  @TempDir
  Path out;

  static final class Doc {
    String text = "db.c.insertMany({ a: 1 })";
    final CodeEditor.State editor = new CodeEditor.State();
    App<Doc> app;
  }

  /** A language whose parser says more about the problem than its kind. */
  private static final Highlighter LANGUAGE = new Highlighter() {
    @Override
    public Object line(String line, Object state, Spans out) {
      return null;
    }

    @Override
    public Function<String, Formatted> formatter() {
      return text -> new Formatted(
          null,
          new Formatted.Problem(
              16, 17, Formatted.Kind.UNEXPECTED, "insertMany needs an array of documents"));
    }
  };

  @Test
  void aProblemWithItsOwnMessageShowsItInPlaceOfTheKitsText() throws IOException {
    NeedsText.assumeLoaded();
    Doc doc = new Doc();
    App<Doc> app = new App<>(
        doc,
        state -> col()
            .wFull()
            .hFull()
            .padding(12)
            .child(codeEditor(state.app, state.text, state.editor, LANGUAGE, value -> {})
                .key("code")
                .lines(4)
                .wFull()));
    doc.app = app;
    app.textRendering(TextRendering.LINUX);
    Script.run("""
        size 480 160 scale 2
        frame
        focus #code
        key L control alt
        frame
        snap s
        """, app, out);
    String tree = Files.readString(out.resolve("s.tree.txt"));
    assertTrue(tree.contains("squiggle 16-17"), tree);
    assertTrue(
        tree.contains("role=tooltip label=\"insertMany needs an array of documents\""), tree);
  }
}
