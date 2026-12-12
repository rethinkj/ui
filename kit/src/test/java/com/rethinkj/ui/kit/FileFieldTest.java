package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.kit.FileField.fileField;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Dialogs;
import com.rethinkj.ui.El;
import com.rethinkj.ui.FileDialog;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.render.Png;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link FileField}: typing, clear button, {@link FileDialog} browse/cancel/error/starting folder,
 * {@link Form} invalid state, {@link Prop} binding.
 */
class FileFieldTest {

  private static final Theme T = Theme.DARK;

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  private static El find(El root, String role, String label) {
    if (role.equals(root.role()) && label.equals(root.label())) {
      return root;
    }
    for (El child : root.children()) {
      El found = find(child, role, label);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  @Test
  void typingClearBrowseCancelAndErrorUpdatePathState() throws IOException {
    final class State {
      App<State> app;
      String path = "";
      final List<String> errors = new ArrayList<>();
    }
    State state = new State();
    FileDialog dialog = FileDialog.save("Export").filter("CSV", "csv").fileName("orders.csv");
    App<State> app = new App<>(
            state,
            s -> col()
                .wFull()
                .hFull()
                .padding(T.space().l())
                .fill(T.surface().window())
                .child(fileField(
                    s.app,
                    dialog,
                    s.path,
                    v -> s.path = v,
                    FileField.options()
                        .placeholder("Output file")
                        .clearable()
                        .onError(s.errors::add))))
        .provide(Theme.CURRENT, s -> T);
    state.app = app;
    app.textRendering(TextRendering.LINUX);

    // Empty: Browse is present, Clear is hidden.
    Script.run("size 320 80 scale 2\nframe\n", app, out.resolve("init"));
    String empty = app.tree().dump();
    assertTrue(empty.contains("role=button label=\"Browse\""), empty);
    assertFalse(empty.contains("role=button label=\"Clear\""), empty);

    // Type a path; Clear appears, and pressing Clear empties it while keeping focus in the field.
    Script.run("""
        press role=textbox label="Output file"
        type "exports/orders.csv"
        frame
        advance 1
        frame
        """, app, out.resolve("type"));
    assertEquals("exports/orders.csv", state.path);
    assertTrue(
        app.tree().dump().contains("role=button label=\"Clear\""), app.tree().dump());

    // Tab moves to Clear then Browse, keeping the field's focused accent border.
    Script.run("key Tab\nframe\nadvance 1\nframe\n", app, out.resolve("tab-clear"));
    assertEquals("Clear", app.focused().label());
    assertEquals(T.accent().edge(), find(app.tree(), "textbox", "Output file").borderColor());

    Script.run("key Tab\nframe\nadvance 1\nframe\n", app, out.resolve("tab-browse"));
    assertEquals("Browse", app.focused().label());
    assertEquals(T.accent().edge(), find(app.tree(), "textbox", "Output file").borderColor());

    // Click Clear with pointer after returning focus to the field.
    Script.run("""
        focus role=textbox label="Output file"
        frame
        press role=button label="Clear"
        frame
        advance 1
        frame
        """, app, out.resolve("clear"));
    assertEquals("", state.path);
    assertFalse(
        app.tree().dump().contains("role=button label=\"Clear\""), app.tree().dump());
    assertEquals("Output file", app.focused().label());

    // Browse answered with a path writes it to state; cancel leaves it; error notifies onError.
    Script.run("""
        dialog "reports/q4.csv"
        press role=button label="Browse"
        frame
        await
        frame
        """, app, out.resolve("browse"));
    assertEquals(Path.of("reports", "q4.csv").toString(), state.path);

    Script.run("""
        dialog cancel
        press role=button label="Browse"
        frame
        await
        frame
        """, app, out.resolve("cancel"));
    assertEquals(Path.of("reports", "q4.csv").toString(), state.path);

    Script.run("""
        dialog error "No file portal"
        press role=button label="Browse"
        frame
        await
        frame
        """, app, out.resolve("error"));
    assertEquals(List.of("No file portal"), state.errors);
    assertEquals(Path.of("reports", "q4.csv").toString(), state.path);

    // Clear by key, after Browse had the focus, gives the focus back to the field.
    Script.run("""
        advance 1
        frame
        focus role=button label="Browse"
        frame
        focus role=button label="Clear"
        frame
        key Enter
        frame
        advance 1
        frame
        """, app, out.resolve("clear-key"));
    assertEquals("", state.path);
    assertEquals("Output file", app.focused().label());
  }

  @Test
  void startingFolderUsesExistingParentAndRejectsMultipleDialog() throws IOException {
    Path existingDir = Files.createDirectories(out.resolve("existing"));
    Path explicitDir = Files.createDirectories(out.resolve("explicit"));
    AtomicReference<FileDialog> seen = new AtomicReference<>();

    final class State {
      App<State> app;
      FileDialog dialog = FileDialog.open("Open");
      String path = existingDir.resolve("orders.csv").toString();
    }
    State state = new State();
    App<State> app = new App<>(
            state,
            s -> col()
                .padding(T.space().l())
                .child(fileField(s.app, s.dialog, s.path, v -> s.path = v)))
        .provide(Theme.CURRENT, s -> T);
    state.app = app;
    app.textRendering(TextRendering.LINUX);

    // Rejects a multi-select dialog immediately.
    assertThrows(
        IllegalArgumentException.class,
        () -> fileField(app, FileDialog.open("Open").many(), "", v -> {}));

    Dialogs spy = new Dialogs() {
      @Override
      public void file(
          FileDialog dialog, Consumer<FileDialog.Choice> onChoice, Consumer<String> onError) {
        seen.set(dialog);
        onChoice.accept(new FileDialog.Choice(List.of(), -1));
      }

      @Override
      public void message(
          com.rethinkj.ui.MessageBox box,
          java.util.function.IntConsumer onButton,
          Consumer<String> onError) {
        throw new AssertionError("unexpected message box");
      }
    };

    // Parent folder exists and dialog has no folder -> starts in parent.
    app.dialogs(spy);
    app.resize(320, 80, 1);
    app.frame();
    find(app.tree(), "button", "Browse").onPress().press(1, 0, 0, 0);
    assertEquals(existingDir, seen.get().folder());

    // Explicit folder on the dialog is preserved.
    state.dialog = FileDialog.open("Open").in(explicitDir);
    app.frame();
    find(app.tree(), "button", "Browse").onPress().press(1, 0, 0, 0);
    assertEquals(explicitDir, seen.get().folder());

    // Unparsable path (NUL byte) leaves dialog as is without throwing.
    state.dialog = FileDialog.open("Open");
    state.path = "bad\0path/file.csv";
    app.frame();
    find(app.tree(), "button", "Browse").onPress().press(1, 0, 0, 0);
    assertNull(seen.get().folder());
  }

  @Test
  void formInvalidAndPropMatchStoredView() throws IOException {
    final class State {
      App<State> app;
      String export = "exports/orders.csv";
      String invalid = "missing/file.csv";
      String locked = "archive/2025.csv";
    }
    State state = new State();
    FileDialog save = FileDialog.save("Export CSV").filter("CSV", "csv");
    FileDialog open = FileDialog.open("Import CSV").filter("CSV", "csv");
    App<State> app = new App<>(
            state,
            s -> col()
                .wFull()
                .hFull()
                .padding(T.space().l())
                .fill(T.surface().window())
                .child(Form.form(
                    Form.Labels.ABOVE,
                    Form.field(
                        "Export",
                        fileField(
                            s.app,
                            save,
                            Prop.of(() -> s.export, v -> s.export = v),
                            FileField.options().placeholder("Choose output").clearable())),
                    Form.field("Source", fileField(s.app, open, s.invalid, v -> s.invalid = v))
                        .error("File does not exist"),
                    Form.field(
                        "Archive",
                        fileField(
                            s.app,
                            open,
                            Prop.of(() -> s.locked, null),
                            FileField.options().clearable())))))
        .provide(Theme.CURRENT, s -> T);
    state.app = app;
    app.textRendering(TextRendering.LINUX);

    List<Path> files = Script.run("""
        size 224 190 scale 2
        frame
        snap view
        """, app, out.resolve("form"));
    String tree = Files.readString(files.get(1));
    assertTrue(tree.contains("role=textbox label=\"Source\"") && tree.contains("invalid"), tree);
    assertTrue(tree.contains("error=\"File does not exist\""), tree);
    assertTrue(tree.contains("role=textbox label=\"Archive\"") && tree.contains("disabled"), tree);
    Golden.assertMatches("file-field-dark-2x", Png.decode(Files.readAllBytes(files.get(0))), tree);

    // Invalid field keeps its danger border when focused and when its Browse button has focus.
    Script.run("""
        focus role=textbox label="Source"
        frame
        """, app, out.resolve("invalid-focus"));
    assertEquals(T.status().danger(), find(app.tree(), "textbox", "Source").borderColor());
    Script.run("key Tab\nframe\n", app, out.resolve("invalid-tab"));
    assertEquals("Browse", app.focused().label());
    assertEquals(T.status().danger(), find(app.tree(), "textbox", "Source").borderColor());
  }
}
