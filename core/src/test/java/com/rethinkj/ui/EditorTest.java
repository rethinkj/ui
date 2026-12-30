package com.rethinkj.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** How selections and the undo history follow edits and transformations by the app. */
class EditorTest {
  @Test
  void codeWordsKeepAnIsolatedMarkSeparateFromTheZeroWidthSpaceBeforeIt() {
    String value = "\u200B\u0301name";
    Editor editor = new Editor(El.text(value).editable(ignored -> {}).codeWords());
    editor.press(1, 1, 2, false);
    assertEquals("\u0301name", editor.selectedText());

    editor.select(value.length(), value.length());
    Clipboard clipboard = Clipboard.inMemory();
    editor.key(
        new Key("ArrowLeft", Key.CONTROL, false), clipboard, field -> field.paste(clipboard));
    assertEquals(1, editor.caret());
  }

  @Test
  void positionsFollowTheTextAroundThem() {
    assertEquals(2, TextChange.between("12a", "12").map(3), "a refused letter at the end");
    assertEquals(1, TextChange.between("1a2", "12").map(2), "a refused letter in the middle");
    assertEquals(
        3, TextChange.between("abc", "ABC").map(3), "changed throughout: the end stays the end");
    assertEquals(2, TextChange.between("abc", "ABC").map(2));
    assertEquals(0, TextChange.between("abc", "").map(0), "cleared");
    assertEquals(
        5, TextChange.between("ab", "xyzab").map(2), "text put before: the caret keeps its place");
    assertEquals(1, TextChange.between("ab", "abxyz").map(1), "text put after");
  }

  @Test
  void aSingleLineTakesLineBreaksAsSpaces() {
    assertEquals("a b c d e", Editor.singleLine("a\r\nb\nc\rd e"));
  }

  private static final class TestField {
    String value;
    final int max;
    final Editor editor;

    TestField(String value, int max) {
      this.value = value;
      this.max = max;
      this.editor = new Editor(element());
    }

    El element() {
      return El.text(value).editable(v -> value = v).maxLength(max);
    }

    void attach() {
      editor.attach(element());
    }
  }

  @Test
  void aFullyRejectedInsertionPreservesUndoAndRedoInSingleAndBatch() {
    for (boolean batch : List.of(false, true)) {
      TestField field = new TestField("a", 2);
      field.attach();

      field.editor.request(1, 1, "b", 2, 2, false);
      field.attach();
      assertEquals("ab", field.value);

      field.editor.request(1, 2, "c", 2, 2, false);
      field.attach();
      assertEquals("ac", field.value);

      field.editor.undo();
      field.attach();
      assertEquals("ab", field.value);

      if (batch) {
        List<TextEdit> edits = List.of(new TextEdit(0, 0, "x"), new TextEdit(1, 1, "y"));
        field.editor.request(edits, 4, 0, false);
      } else {
        field.editor.request(0, 0, "x", 3, 1, false);
      }
      field.attach();
      assertEquals("ab", field.value);
      assertEquals(2, field.editor.caret());
      assertEquals(0, field.editor.anchor());

      field.editor.redo();
      field.attach();
      assertEquals("ac", field.value);

      field.editor.undo();
      field.attach();
      assertEquals("ab", field.value);

      field.editor.undo();
      field.attach();
      assertEquals("a", field.value);
    }
  }

  @Test
  void fullyRejectedInsertionWithUppercaseTransformSurvivesUndoRedoInSingleAndBatch() {
    for (boolean batch : List.of(false, true)) {
      TestField field = new TestField("ab", 2);
      field.editor.attach(El.text(field.value)
          .editable(value -> field.value = value.toUpperCase(java.util.Locale.ROOT))
          .maxLength(2));
      if (batch) {
        field.editor.request(
            List.of(new TextEdit(0, 0, "x"), new TextEdit(1, 1, "y")), 2, 2, false);
      } else {
        field.editor.request(0, 0, "x", 2, 2, false);
      }
      field.attach();
      assertEquals("AB", field.value);
      field.editor.undo();
      field.attach();
      assertEquals("ab", field.value);
      field.editor.redo();
      field.attach();
      assertEquals("AB", field.value);
    }
  }
}
