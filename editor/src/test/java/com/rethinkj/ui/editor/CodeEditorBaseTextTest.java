package com.rethinkj.ui.editor;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.editor.CodeEditor.codeEditor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Live VCS diff tracking via {@link CodeEditor.State#baseText}: gutter bars, scrollbar ticks,
 * hover widening without shifting line numbers, and the interactive hunk popover.
 */
class CodeEditorBaseTextTest {

  @TempDir
  Path out;

  static final class Doc {
    String text;
    final CodeEditor.State editor = new CodeEditor.State();
    App<Doc> app;
    boolean editable = true;

    Doc(String text) {
      this.text = text;
    }
  }

  private static App<Doc> app(Doc doc, int lines) {
    App<Doc> app = new App<>(
        doc,
        state -> col()
            .wFull()
            .hFull()
            .padding(12)
            .child(codeEditor(
                    state.app,
                    state.text,
                    state.editor,
                    null,
                    state.editable ? value -> state.text = value : null)
                .key("code")
                .lines(lines)
                .wFull()));
    doc.app = app;
    app.textRendering(TextRendering.LINUX);
    return app;
  }

  @Test
  void revertEditRestoresExactBaseTextAcrossAllHunkKindsAndBoundaries() {
    assertRevert("one\ntwo\nthree", "one\nTWO\nthree");
    assertRevert("one\ntwo\nthree", "one\nA\nB\nthree");
    assertRevert("one\ntwo\nthree\nfour", "one\nTWO\nfour");
    assertRevert("only", "CHANGED");

    // Added lines at start, middle, end, all lines, and trailing newline.
    assertRevert("keep", "added\nkeep");
    assertRevert("a\nb", "a\nadded1\nadded2\nb");
    assertRevert("a", "a\nadded");
    assertRevert("", "all\nadded");
    assertRevert("a\nb", "a\nb\n");

    // Deleted lines at start, middle, end, all lines, and trailing newline.
    assertRevert("gone\nkeep", "keep");
    assertRevert("a\ngone1\ngone2\nb", "a\nb");
    assertRevert("a\ngone", "a");
    assertRevert("a\nb", "");
    assertRevert("a\n", "a");
    assertRevert("a\ngone\n", "a\n");
  }

  private static void assertRevert(String baseText, String currentText) {
    String oldDisp = CodeEditor.displayed(baseText);
    String newDisp = CodeEditor.displayed(currentText);
    String[] oldLines = Diff.splitLines(oldDisp);
    String[] newLines = Diff.splitLines(newDisp);
    int[] newStarts = Diff.lineStarts(newLines);
    Diff diff = Diff.diffLines(oldLines, newLines);
    assertEquals(
        1, diff.hunks().size(), () -> "expected 1 hunk for " + baseText + " -> " + currentText);
    LineEdits.Edit edit = CodeEditor.revertEdit(
        oldLines, newLines, newStarts, newDisp, diff.hunks().getFirst());
    String reverted =
        newDisp.substring(0, edit.from()) + edit.text() + newDisp.substring(edit.to());
    assertEquals(oldDisp, reverted, () -> "reverting " + currentText + " -> " + baseText);
  }

  @Test
  void liveTypingAndUndo() throws IOException {
    TextLibraries.assumeLoaded();
    String base = "alpha\nbeta\ngamma";
    Doc doc = new Doc(base);
    doc.editor.baseText(base);
    assertEquals(base, doc.editor.baseText());
    App<Doc> app = app(doc, 6);

    // 1. Clean document matches base: no change bars.
    Script.run("size 520 200 scale 2\nframe\nsnap clean", app, out);
    String clean = Files.readString(out.resolve("clean.tree.txt"));
    assertNull(change(clean, 0), clean);
    assertNull(change(clean, 1), clean);
    assertNull(change(clean, 2), clean);

    // 2. Typing on line 0 immediately creates a MODIFIED bar; Ctrl+Z back to base clears it.
    Script.run("""
        size 520 200 scale 2
        focus #code
        type "!"
        frame
        snap typed
        key Z control
        frame
        snap undone
        """, app, out);
    assertEquals(base, doc.text);
    String typed = Files.readString(out.resolve("typed.tree.txt"));
    assertEquals("2x16", change(typed, 0), typed);
    assertNull(change(typed, 1), typed);
    String undone = Files.readString(out.resolve("undone.tree.txt"));
    assertNull(change(undone, 0), undone);
  }

  @Test
  void emptyLinesEofDeletionsClearingAndMergingMarkup() throws IOException {
    TextLibraries.assumeLoaded();
    String base = "alpha\nbeta\ngamma";
    Doc doc = new Doc("alpha\n\nbeta");
    doc.editor.baseText(base);
    App<Doc> app = app(doc, 6);

    // 3. Added empty line and EOF deletion render a full bar and a bottom 2x4 cap.
    Script.run("size 520 200 scale 2\nframe\nsnap blankAndEof", app, out);
    String blankAndEof = Files.readString(out.resolve("blankAndEof.tree.txt"));
    assertNull(change(blankAndEof, 0), blankAndEof);
    assertEquals("2x16", change(blankAndEof, 1), blankAndEof);
    assertEquals("2x4", change(blankAndEof, 2), blankAndEof);
    assertEquals(
        lineY(blankAndEof, 2) + 12,
        elementY(blankAndEof, 2, "change"),
        "EOF deletion renders as a bottom cap");

    // 4. Clearing baseText(null) removes all base bars; explicit markup layer still works.
    doc.editor.baseText(null);
    assertNull(doc.editor.baseText());
    app.invalidate();
    Script.run("size 520 200 scale 2\nframe\nsnap cleared", app, out);
    String cleared = Files.readString(out.resolve("cleared.tree.txt"));
    assertNull(change(cleared, 1), cleared);
    assertNull(change(cleared, 2), cleared);

    // 5. Explicit markup layer merges cleanly with baseText.
    doc.text = base;
    doc.editor.baseText("alpha\nOLD\ngamma");
    doc.editor.markup(
        "extra", base, List.of(new CodeEditor.Change(0, 5, CodeEditor.Change.Kind.ADDED)));
    app.invalidate();
    Script.run("size 520 200 scale 2\nframe\nsnap merged", app, out);
    String merged = Files.readString(out.resolve("merged.tree.txt"));
    assertEquals("2x16", change(merged, 0), merged);
    assertEquals("2x16", change(merged, 1), merged);
  }

  private static final String BASE = """
      line0
      old1
      line2
      gone3
      line4
      line5""";
  private static final String EDITED = """
      line0
      new1
      line2
      line4
      added5
      line5""";

  /** An editor showing {@link #EDITED} against {@link #BASE}. */
  private static Doc popoverDoc() {
    Doc doc = new Doc(EDITED);
    doc.editor.baseText(BASE);
    app(doc, 8);
    return doc;
  }

  /** Where line 1's change bar is centered, after a first frame. */
  private String change1Center(App<Doc> app) throws IOException {
    Script.run("size 560 260 scale 2\nframe\nsnap rest", app, out);
    return elementCenter(Files.readString(out.resolve("rest.tree.txt")), 1, "change");
  }

  @Test
  void hoverWidensBarWithoutShiftingGutter() throws IOException {
    TextLibraries.assumeLoaded();
    App<Doc> app = popoverDoc().app;

    // 1. Resting vs hovered: bar widens from 2x16 to 4x16 without shifting gutter or line numbers.
    String change1Center = change1Center(app);
    String rest = Files.readString(out.resolve("rest.tree.txt"));
    Script.run("size 560 260 scale 2\nmove " + change1Center + "\nframe\nsnap hovered", app, out);
    String hovered = Files.readString(out.resolve("hovered.tree.txt"));
    assertEquals("2x16", change(rest, 1), rest);
    assertEquals("4x16", change(hovered, 1), hovered);
    assertEquals(gutterWidth(rest), gutterWidth(hovered), "gutter width stays fixed on hover");
    assertEquals(lineNumberX(rest, 1), lineNumberX(hovered, 1), "line number stays put on hover");
    assertEquals(Cursor.POINTER, app.cursor());
  }

  @Test
  void popoverStepsBetweenHunksCopiesAndDismisses() throws IOException {
    TextLibraries.assumeLoaded();
    App<Doc> app = popoverDoc().app;
    String change1Center = change1Center(app);

    // 2. Click line 1 (hunk 0, MODIFIED): opens popover with prev disabled, next enabled, copy,
    // revert, and removed-lines preview ("old1").
    Script.run(
        "size 560 260 scale 2\npress " + change1Center + "\nframe\nadvance 0.5\nframe\nsnap hunk0",
        app,
        out);
    String hunk0 = Files.readString(out.resolve("hunk0.tree.txt"));
    assertTrue(hunk0.contains("role=dialog label=\"Change\""), hunk0);
    assertTrue(lineOfKey(hunk0, "change-prev").contains("disabled"), hunk0);
    assertFalse(lineOfKey(hunk0, "change-next").contains("disabled"), hunk0);
    assertTrue(hunk0.contains("#change-copy"), hunk0);
    assertTrue(hunk0.contains("#change-revert"), hunk0);
    assertTrue(hunk0.contains("#change-preview"), hunk0);
    assertTrue(hunk0.contains("\"old1\""), hunk0);

    // 3. Copy original writes "old1" to clipboard.
    Script.run("""
        size 560 260 scale 2
        press #change-copy
        frame
        """, app, out);
    assertEquals("old1", app.clipboard().read());

    // 4. Next hunk -> hunk 1 (DELETED "gone3"): prev & next both enabled, preview shows "gone3".
    Script.run("""
        size 560 260 scale 2
        press #change-next
        frame
        advance 0.5
        frame
        snap hunk1
        """, app, out);
    String hunk1 = Files.readString(out.resolve("hunk1.tree.txt"));
    assertTrue(hunk1.contains("role=dialog label=\"Change\""), hunk1);
    assertFalse(lineOfKey(hunk1, "change-prev").contains("disabled"), hunk1);
    assertFalse(lineOfKey(hunk1, "change-next").contains("disabled"), hunk1);
    assertTrue(hunk1.contains("#change-preview") && hunk1.contains("\"gone3\""), hunk1);

    // 5. Next hunk -> hunk 2 (ADDED "added5"): next disabled, no preview and no copy button.
    Script.run("""
        size 560 260 scale 2
        press #change-next
        frame
        advance 0.5
        frame
        snap hunk2
        """, app, out);
    String hunk2 = Files.readString(out.resolve("hunk2.tree.txt"));
    assertTrue(hunk2.contains("role=dialog label=\"Change\""), hunk2);
    assertFalse(lineOfKey(hunk2, "change-prev").contains("disabled"), hunk2);
    assertTrue(lineOfKey(hunk2, "change-next").contains("disabled"), hunk2);
    assertFalse(hunk2.contains("#change-preview"), hunk2);
    assertFalse(hunk2.contains("#change-copy"), hunk2);
    assertTrue(hunk2.contains("#change-revert"), hunk2);

    // 6. Prev hunk goes back to hunk 1, then Escape dismisses the popover.
    Script.run("""
        size 560 260 scale 2
        press #change-prev
        frame
        advance 0.5
        frame
        snap backTo1
        key Escape
        frame
        advance 0.5
        frame
        snap escaped
        """, app, out);
    String backTo1 = Files.readString(out.resolve("backTo1.tree.txt"));
    assertTrue(backTo1.contains("\"gone3\""), backTo1);
    String escaped = Files.readString(out.resolve("escaped.tree.txt"));
    assertFalse(escaped.contains("role=dialog label=\"Change\""), escaped);
  }

  @Test
  void revertIsOneUndoStepAndEditsOrOutsidePressesClosePopover() throws IOException {
    TextLibraries.assumeLoaded();
    Doc doc = popoverDoc();
    App<Doc> app = doc.app;
    String change1Center = change1Center(app);

    // 7. Open hunk 0 and press Revert: replaces "new1" with "old1", closes popover, and Ctrl+Z
    // undoes the revert back to "new1".
    Script.run(
        "size 560 260 scale 2\npress "
            + change1Center
            + "\nframe\nadvance 0.5\nframe\npress #change-revert\nframe\nadvance 0.5\nframe\nsnap"
            + " reverted",
        app,
        out);
    String expectedAfterRevert = """
        line0
        old1
        line2
        line4
        added5
        line5""";
    assertEquals(expectedAfterRevert, doc.text);
    String reverted = Files.readString(out.resolve("reverted.tree.txt"));
    assertFalse(reverted.contains("role=dialog label=\"Change\""), reverted);
    assertNull(change(reverted, 1), reverted);

    Script.run("""
        size 560 260 scale 2
        move 0,0
        focus #code
        key Z control
        frame
        snap revertUndone
        """, app, out);
    assertEquals(EDITED, doc.text);
    String revertUndone = Files.readString(out.resolve("revertUndone.tree.txt"));
    assertEquals("2x16", change(revertUndone, 1), revertUndone);

    // 8. Outside click dismisses an open popover, and edits removing a hunk also dismiss it.
    Script.run(
        "size 560 260 scale 2\npress "
            + change1Center
            + "\nframe\nadvance 0.5\nframe\npress 4,4\nframe\nadvance 0.5\nframe\nsnap outside",
        app,
        out);
    String outside = Files.readString(out.resolve("outside.tree.txt"));
    assertFalse(outside.contains("role=dialog label=\"Change\""), outside);

    Script.run(
        "size 560 260 scale 2\npress " + change1Center + "\nframe\nadvance 0.5\nframe", app, out);
    doc.text = BASE;
    app.invalidate();
    Script.run("size 560 260 scale 2\nframe\nadvance 0.5\nframe\nsnap autoClosed", app, out);
    String autoClosed = Files.readString(out.resolve("autoClosed.tree.txt"));
    assertFalse(autoClosed.contains("role=dialog label=\"Change\""), autoClosed);
  }

  @Test
  void readOnlyEditorHidesRevertButtonInChangePopover() throws IOException {
    TextLibraries.assumeLoaded();
    Doc doc = new Doc("one\nNEW\nthree");
    doc.editor.readOnly(true).baseText("one\nold\nthree");
    App<Doc> app = app(doc, 6);

    Script.run("""
        size 520 200 scale 2
        frame
        press #change
        frame
        advance 0.5
        frame
        snap readOnly
        """, app, out);
    String tree = Files.readString(out.resolve("readOnly.tree.txt"));
    assertTrue(tree.contains("role=dialog label=\"Change\""), tree);
    assertTrue(tree.contains("#change-prev"), tree);
    assertTrue(tree.contains("#change-next"), tree);
    assertTrue(tree.contains("#change-copy"), tree);
    assertTrue(tree.contains("#change-preview"), tree);
    assertFalse(tree.contains("#change-revert"), tree);

    // Also hides revert when onChange is null without readOnly(true).
    Doc disabledDoc = new Doc("one\nNEW\nthree");
    disabledDoc.editable = false;
    disabledDoc.editor.baseText("one\nold\nthree");
    App<Doc> disabledApp = app(disabledDoc, 6);
    Script.run("""
        size 520 200 scale 2
        frame
        press #change
        frame
        advance 0.5
        frame
        snap noOnChange
        """, disabledApp, out);
    String noOnChange = Files.readString(out.resolve("noOnChange.tree.txt"));
    assertTrue(noOnChange.contains("role=dialog label=\"Change\""), noOnChange);
    assertFalse(noOnChange.contains("#change-revert"), noOnChange);
  }

  @Test
  void steppingToOffscreenAndFoldedOffscreenHunksScrollsAndKeepsPopoverOpen() throws IOException {
    TextLibraries.assumeLoaded();
    StringBuilder base = new StringBuilder();
    StringBuilder edited = new StringBuilder();
    base.append("void first() {}\n");
    edited.append("void firstChanged() {}\n");
    base.append("void block() {\n");
    edited.append("void block() {\n");
    for (int i = 2; i <= 20; i++) {
      if (i == 18) {
        base.append("  int x = 1;\n");
        edited.append("  int x = 2;\n");
      } else {
        String line = "  int v" + i + " = " + i + ";\n";
        base.append(line);
        edited.append(line);
      }
    }
    base.append("}\n");
    edited.append("}\n");
    for (int i = 22; i <= 35; i++) {
      if (i == 34) {
        base.append("// old tail\n");
        edited.append("// new tail\n");
      } else {
        String line = "// filler " + i + "\n";
        base.append(line);
        edited.append(line);
      }
    }
    Doc doc = new Doc(edited.toString());
    doc.editor.baseText(base.toString()).folds(List.of(new El.Fold(1, 20)));
    App<Doc> app = app(doc, 5);

    Script.run("size 560 160 scale 2\nframe\nsnap initial", app, out);
    String initial = Files.readString(out.resolve("initial.tree.txt"));
    assertEquals(List.of(new El.Fold(1, 20)), doc.editor.folds());
    assertFalse(initial.contains("el #line-18 "), initial);

    // 1. Open popover on hunk 0 (line 0), then step next into folded hunk 1 (line 18):
    //    unfolds the block, scrolls to line 18's unfolded offset, and keeps the popover visible.
    String change0Center = elementCenter(initial, 0, "change");
    Script.run(
        "size 560 160 scale 2\npress "
            + change0Center
            + "\nframe\nadvance 0.5\nframe\npress #change-next\nframe\nadvance 0.5\nframe\nsnap"
            + " foldedHunk",
        app,
        out);
    String foldedHunk = Files.readString(out.resolve("foldedHunk.tree.txt"));
    assertTrue(doc.editor.folds().isEmpty(), "enclosing fold is opened");
    assertTrue(foldedHunk.contains("el #line-18 "), foldedHunk);
    assertTrue(foldedHunk.contains("role=dialog label=\"Change\""), foldedHunk);
    assertTrue(foldedHunk.contains("\"  int x = 1;\""), foldedHunk);

    // 2. Step next to plain offscreen hunk 2 (line 34): scrolls it into view and keeps popover.
    Script.run("""
        size 560 160 scale 2
        press #change-next
        frame
        advance 0.5
        frame
        snap offscreenHunk
        """, app, out);
    String offscreenHunk = Files.readString(out.resolve("offscreenHunk.tree.txt"));
    assertTrue(offscreenHunk.contains("el #line-34 "), offscreenHunk);
    assertTrue(offscreenHunk.contains("role=dialog label=\"Change\""), offscreenHunk);
    assertTrue(offscreenHunk.contains("\"// old tail\""), offscreenHunk);

    // 3. Step prev back to offscreen hunk 1 (line 18).
    Script.run("""
        size 560 160 scale 2
        press #change-prev
        frame
        advance 0.5
        frame
        snap backToHunk1
        """, app, out);
    String backToHunk1 = Files.readString(out.resolve("backToHunk1.tree.txt"));
    assertTrue(backToHunk1.contains("el #line-18 "), backToHunk1);
    assertTrue(backToHunk1.contains("role=dialog label=\"Change\""), backToHunk1);
    assertTrue(backToHunk1.contains("\"  int x = 1;\""), backToHunk1);
  }

  private static String cell(String tree, int line) {
    String start = "el #line-" + line + " ";
    int from = tree.indexOf(start);
    assertTrue(from >= 0, "Missing " + start + " in:\n" + tree);
    int next = tree.indexOf("el #line-", from + start.length());
    return next < 0 ? tree.substring(from) : tree.substring(from, next);
  }

  private static String change(String tree, int line) {
    return elementSize(tree, line, "change");
  }

  private static int[] elementBounds(String tree, int line, String key) {
    String prefix = "el #" + key + " ";
    String found =
        cell(tree, line).lines().filter(l -> l.contains(prefix)).findFirst().orElse(null);
    if (found == null) {
      return null;
    }
    return parseBounds(found);
  }

  private static int[] parseBounds(String line) {
    String[] parts = line.trim().split(" ");
    for (int i = 0; i + 1 < parts.length; i++) {
      int comma = parts[i].indexOf(',');
      int x = parts[i + 1].indexOf('x');
      if (comma > 0 && x > 0) {
        try {
          return new int[] {
            Integer.parseInt(parts[i].substring(0, comma)),
            Integer.parseInt(parts[i].substring(comma + 1)),
            Integer.parseInt(parts[i + 1].substring(0, x)),
            Integer.parseInt(parts[i + 1].substring(x + 1))
          };
        } catch (NumberFormatException _) {
          // continue scanning
        }
      }
    }
    throw new AssertionError("No bounds in: " + line);
  }

  private static String elementSize(String tree, int line, String key) {
    int[] b = elementBounds(tree, line, key);
    return b == null ? null : b[2] + "x" + b[3];
  }

  private static String elementCenter(String tree, int line, String key) {
    int[] b = elementBounds(tree, line, key);
    assertNotNull(b, "Missing #" + key + " on line " + line + ":\n" + tree);
    return (b[0] + b[2] / 2) + "," + (b[1] + b[3] / 2);
  }

  private static int elementY(String tree, int line, String key) {
    int[] b = elementBounds(tree, line, key);
    assertNotNull(b, "Missing #" + key + " on line " + line + ":\n" + tree);
    return b[1];
  }

  private static int lineY(String tree, int line) {
    String header = cell(tree, line).lines().findFirst().orElseThrow();
    return parseBounds(header)[1];
  }

  private static String gutterWidth(String tree) {
    String line = tree.lines()
        .filter(l -> l.contains("el #gutter "))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Missing #gutter:\n" + tree));
    return String.valueOf(parseBounds(line)[2]);
  }

  private static int lineNumberX(String tree, int line) {
    String needle = "text \"" + (line + 1) + "\" ";
    String found = cell(tree, line)
        .lines()
        .filter(l -> l.contains(needle))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Missing " + needle + ":\n" + tree));
    return parseBounds(found)[0];
  }

  private static String lineOfKey(String tree, String key) {
    String needle = "#" + key + " ";
    return tree.lines()
        .filter(l -> l.contains(needle))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Missing " + needle + ":\n" + tree));
  }
}
