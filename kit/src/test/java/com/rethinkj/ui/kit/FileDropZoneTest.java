package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.kit.FileDropZone.fileDropZone;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.FileDialog;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileDropZoneTest {

  private final FileDropZone.State zone = new FileDropZone.State();
  private final List<List<Path>> batches = new ArrayList<>();
  private final List<String> errors = new ArrayList<>();
  private boolean disabled;
  private App<FileDropZoneTest> app;

  @BeforeEach
  void setUp() {
    NeedsText.assumeLoaded();
    FileDialog dialog = FileDialog.open("Attach files").many();
    app = new App<>(
        this,
        _ -> col()
            .wFull()
            .hFull()
            .child(fileDropZone(app, dialog, zone, disabled ? null : batches::add, errors::add)
                .key("files")));
  }

  private El target() {
    return app.tree().children().getFirst();
  }

  private El circle() {
    return target().children().getFirst().children().getFirst();
  }

  private void settle() {
    app.frame();
    app.advance(1);
    app.frame();
  }

  @Test
  void leavingAndDroppingClearTheHighlightAndOnlyFilesReachTheApp() {
    app.resize(280, 180, 1);
    app.frame();
    int edge = target().borderColor();
    int tint = circle().fill();
    float height = target().height();
    app.fileDragOver(100, 40);
    settle();
    assertEquals(Theme.DARK.accent().edge(), target().borderColor());
    assertEquals(Theme.DARK.accent().edge(), circle().fill());
    assertEquals(height, target().height());
    app.fileDragLeave();
    settle();
    assertEquals(edge, target().borderColor());
    assertEquals(tint, circle().fill());

    app.fileDragOver(100, 40);
    app.fileDrop(100, 40, List.of(), "not a file");
    settle();
    assertEquals(edge, target().borderColor());
    assertTrue(batches.isEmpty());

    List<Path> files = List.of(Path.of("Q4 results.csv"), Path.of("Änderungen.txt"));
    app.fileDragOver(100, 40);
    settle();
    app.fileDrop(100, 40, files, null);
    settle();
    assertEquals(List.of(files), batches);
    assertEquals(edge, target().borderColor());
  }

  @Test
  void tabEnterSpaceAndClickOpenTheDialogAndOnlyChoicesDeliverFiles(@TempDir Path out)
      throws IOException {
    Script.run("""
        size 280 150
        frame
        key Tab
        frame
        dialog "a.csv" "b.csv"
        key Enter
        frame
        await
        dialog cancel
        key Space
        frame
        await
        dialog "c.csv"
        press role=button label="Choose files"
        frame
        await
        dialog error "No file portal"
        key Space
        frame
        await
        frame
        """, app, out);
    assertEquals(
        List.of(List.of(Path.of("a.csv"), Path.of("b.csv")), List.of(Path.of("c.csv"))), batches);
    assertEquals(List.of("No file portal"), errors);
  }

  @Test
  void disablingDuringADragClearsTheHighlightAndStopsAllInput(@TempDir Path out)
      throws IOException {
    app.provide(Texts.CURRENT, _ -> new GermanTexts());
    Script.run("size 160 170\nframe\ndrop over #files\nframe\nadvance 1\nframe", app, out);
    assertEquals("Dateien auswählen", target().label());
    assertTrue(target().dump().contains("Dateien hier ablegen"));
    disabled = true;
    app.invalidate();
    Script.run("""
        frame
        press #files
        key Tab
        key Enter
        drop #files "ignored.csv"
        frame
        advance 1
        frame
        """, app, out);
    assertTrue(target().dump().contains("disabled"));
    assertFalse(target().isFocusable());
    assertNull(app.focused());
    assertEquals(Theme.DARK.border().subtle(), target().borderColor());
    assertTrue(batches.isEmpty());
    disabled = false;
    app.invalidate();
    settle();
    assertEquals(Theme.DARK.border().control(), target().borderColor());
  }
}
