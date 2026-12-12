package com.rethinkj.ui.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Dialogs;
import com.rethinkj.ui.FileDialog;
import com.rethinkj.ui.MessageBox;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DocumentsTest {

  /**
   * Runs the example's {@code main} on {@code documents.txt}; see {@link Snaps#check}. A window
   * torn off is snapped under its title, as {@code query-documents-torn.png}.
   */
  @Test
  void theScriptShowsTheStoredFramesOfEachWindow() throws IOException {
    Files.deleteIfExists(Path.of("target/orders copy.sql"));
    Snaps.check("documents", Documents::main);
    assertTrue(Files.exists(Path.of("target/documents/query-documents-torn.png")));
    assertTrue(Files.exists(Path.of("target/documents/query-documents-light-torn.png")));
    assertTrue(
        Snaps.line("documents", "documents-opened", "#tab-5").contains("\"orders.sql\""),
        "a file the dialog chose, read into a new tab");
    assertTrue(Snaps.line("documents", "documents-opened", "role=status")
        .contains("label=\"Cannot open missing.md: it is not there\""));
    assertEquals(
        Files.readString(Path.of("src/test/resources/documents/orders.sql")),
        Files.readString(Path.of("target/orders copy.sql")),
        "Save As wrote the active document");
    assertTrue(
        Snaps.line("documents", "documents-dropped", "#tab-5").contains("\"orders copy.sql\""),
        "named after its file");
    assertTrue(
        Snaps.line("documents", "documents-dropped", "#tab-6").contains("\"notes ü.md\""),
        "the dropped file in a new tab");
  }

  /** A file too large, one the dialog could not show, and text dropped beside the editor. */
  @Test
  void whatCannotBeOpenedIsSaidInAToast(@TempDir Path folder) throws IOException {
    NeedsText.assumeLoaded();
    Path big = folder.resolve("big.txt");
    Files.write(big, new byte[(int) Documents.LIMIT + 1]);
    Documents s = new Documents();
    s.app =
        new App<>(s, d -> d.view(d.groups.main(), d.app)).provide(Theme.CURRENT, Documents::theme);
    Script.run("""
        size 640 360
        frame
        drop #tabs "%s"
        frame
        await
        frame
        snap big
        dialog error "No portal"
        key O control
        frame
        await
        frame
        snap failed
        drop 300,16 text "dropped text"
        frame
        snap text
        """.formatted(big.toString().replace("\\", "\\\\")), s.app, folder.resolve("out"));
    assertEquals(
        List.of("Cannot open big.txt: it is larger than 1024 KB"), toastsOf(folder, "big"));
    assertEquals(
        List.of("Cannot open big.txt: it is larger than 1024 KB", "No file dialog: No portal"),
        toastsOf(folder, "failed"));
    assertEquals("Dropped text", s.groups.main().active().activeTab().title);
    assertEquals("dropped text", s.groups.main().active().activeTab().text);
  }

  /**
   * Closing every tab of the first window leaves its bar empty, which a tab may be dropped on, and
   * the menus' keys go on working.
   */
  @Test
  void theFirstWindowStaysOpenWithEveryTabClosed(@TempDir Path folder) throws IOException {
    NeedsText.assumeLoaded();
    Documents s = new Documents();
    s.app =
        new App<>(s, d -> d.view(d.groups.main(), d.app)).provide(Theme.CURRENT, Documents::theme);
    Script.run("""
        size 640 360
        frame
        press 300,200
        frame
        key W control
        frame
        key W control
        frame
        key W control
        frame
        key W control
        frame
        key W control
        frame
        key W control
        frame
        snap empty
        """, s.app, folder.resolve("out"));
    assertTrue(s.groups.main().active().tabs().isEmpty());
    assertTrue(
        Files.readString(folder.resolve("out/empty.tree.txt")).contains("No documents"),
        "the empty state");
  }

  /** Files dropped together open in the order they came, whichever is read first. */
  @Test
  void droppedFilesOpenInTheirOrder(@TempDir Path folder) throws IOException {
    NeedsText.assumeLoaded();
    Path large = Files.writeString(folder.resolve("eins.txt"), "x".repeat(900_000));
    Path small = Files.writeString(folder.resolve("zwei.sql"), "SELECT 2;");
    Path tiny = Files.writeString(folder.resolve("drei.md"), "# 3");
    Documents s = new Documents();
    s.app =
        new App<>(s, d -> d.view(d.groups.main(), d.app)).provide(Theme.CURRENT, Documents::theme);
    String quoted = String.join(
        " ",
        java.util.stream.Stream.of(large, small, tiny)
            .map(p -> "\"" + p.toString().replace("\\", "\\\\") + "\"")
            .toList());
    Script.run("""
        size 640 360
        frame
        drop #tabs %s
        frame
        await
        frame
        snap dropped
        """.formatted(quoted), s.app, folder.resolve("out"));
    List<String> titles =
        s.groups.main().active().tabs().stream().map(d -> d.title).toList();
    assertEquals(
        List.of("eins.txt", "zwei.sql", "drei.md"),
        titles.subList(titles.size() - 3, titles.size()));
  }

  /** Each document keeps its caret and history across the tabs; they were one editor's. */
  @Test
  void eachDocumentKeepsItsCaretAndHistory(@TempDir Path folder) throws IOException {
    NeedsText.assumeLoaded();
    Documents s = new Documents();
    s.app =
        new App<>(s, d -> d.view(d.groups.main(), d.app)).provide(Theme.CURRENT, Documents::theme);
    Script.run("""
        size 640 360
        frame
        press 300,200
        key End control
        type "!"
        frame
        press role=tab label="Notes"
        frame
        snap notes
        press role=tab label="Readme"
        frame
        key Z control
        frame
        snap readme
        """, s.app, folder);
    String notes = Files.readString(folder.resolve("notes.tree.txt"));
    assertTrue(
        notes.contains("label=\"Notes\" placeholder=\"Empty\" \"Coffee, bread\"")
            && !notes.contains("caret 13"),
        "Notes' caret is its own, not Readme's: " + notes);
    assertEquals(
        "Tabs that move, tear off and dock.\nDrag one out of the bar.",
        s.groups.main().active().activeTab().text,
        "Readme's history came back with it");
  }

  /** Save As starts with the filter of the document's kind, which the dialog shows first. */
  @Test
  void saveAsOffersTheDocumentsOwnKindFirst() {
    Documents s = new Documents();
    s.app =
        new App<>(s, d -> d.view(d.groups.main(), d.app)).provide(Theme.CURRENT, Documents::theme);
    List<FileDialog> asked = new ArrayList<>();
    s.app.dialogs(new Dialogs() {
      @Override
      public void file(
          FileDialog dialog, Consumer<FileDialog.Choice> chosen, Consumer<String> failed) {
        asked.add(dialog);
      }

      @Override
      public void message(MessageBox box, IntConsumer pressed, Consumer<String> failed) {
        // This test asks for a file dialog only.
      }
    });
    Documents.Doc query = new Documents.Doc("Query", "SELECT 1;");
    Documents.Doc notes = new Documents.Doc("Notes", "Coffee");
    s.saveAs(query);
    s.saveAs(notes);
    assertEquals("Query.sql", asked.get(0).fileName());
    assertEquals("SQL", asked.get(0).filters().getFirst().name());
    assertEquals("Notes.txt", asked.get(1).fileName());
    assertEquals("Text", asked.get(1).filters().getFirst().name());
  }

  private static List<String> toastsOf(Path folder, String snap) throws IOException {
    return Files.readAllLines(folder.resolve("out").resolve(snap + ".tree.txt")).stream()
        .filter(l -> l.contains("role=status label=\""))
        .map(line -> line.substring(line.indexOf("label=\"") + 7, line.indexOf("\" ")))
        .toList();
  }
}
