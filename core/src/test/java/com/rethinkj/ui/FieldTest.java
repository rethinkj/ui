package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.Fields.field;
import static com.rethinkj.ui.Fields.focus;
import static com.rethinkj.ui.Fields.key;
import static com.rethinkj.ui.Fields.show;
import static com.rethinkj.ui.Fields.start;
import static com.rethinkj.ui.Fields.type;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.Fields.Model;
import com.rethinkj.ui.natives.PendingClipboard;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Editing a text field with the keyboard and the clipboard, its history, input methods, the app's
 * answers to edits, the blinking caret and the tree dump.
 */
class FieldTest {

  private static final int SHIFT = Key.SHIFT;
  private static final int CONTROL = Key.CONTROL;

  @BeforeEach
  void needsText() {
    TextLibraries.assumeLoaded();
  }

  // Keys

  @Test
  void typingGoesInAtTheCaretAndReplacesTheSelection() {
    App<Model> app = start("");
    focus(app);
    type(app, "hello");
    assertEquals("hello|", show(app));
    assertEquals("hello", app.state().value);
    key(app, "ArrowLeft", SHIFT);
    key(app, "ArrowLeft", SHIFT);
    assertEquals("hel|lo^", show(app));
    type(app, "p");
    assertEquals("help|", show(app));
    assertEquals(List.of("hello", "help"), app.state().edits, "one edit for each text input");
  }

  @Test
  void arrowsHomeAndEndMoveAndShiftSelects() {
    App<Model> app = start("hello world");
    focus(app);
    assertEquals("hello world|", show(app), "the caret starts at the end");
    key(app, "ArrowLeft");
    assertEquals("hello worl|d", show(app));
    key(app, "ArrowLeft", SHIFT);
    key(app, "ArrowLeft", SHIFT);
    assertEquals("hello wo|rl^d", show(app));
    key(app, "ArrowLeft");
    assertEquals("hello wo|rld", show(app), "without Shift: to the start of the selection");
    key(app, "ArrowRight", SHIFT);
    key(app, "ArrowRight");
    assertEquals("hello wor|ld", show(app), "to its end");
    key(app, "Home");
    assertEquals("|hello world", show(app));
    key(app, "End", SHIFT);
    assertEquals("^hello world|", show(app));
    key(app, "Home", CONTROL);
    assertEquals("|hello world", show(app));
    key(app, "End", CONTROL | SHIFT);
    assertEquals("^hello world|", show(app));
    key(app, "ArrowLeft", Key.ALT);
    assertEquals("^hello world|", show(app), "Alt+Left is not the field's");
  }

  @Test
  void controlMovesAndDeletesByWords() {
    App<Model> app = start("SELECT name FROM t");
    focus(app);
    key(app, "ArrowLeft", CONTROL);
    assertEquals("SELECT name FROM |t", show(app));
    key(app, "ArrowLeft", CONTROL);
    key(app, "ArrowLeft", CONTROL | SHIFT);
    assertEquals("SELECT |name ^FROM t", show(app));
    key(app, "ArrowRight", CONTROL);
    assertEquals(Editor.WORD_ENDS ? "SELECT name| FROM t" : "SELECT name |FROM t", show(app));
    key(app, "Home");
    key(app, "ArrowRight", CONTROL);
    key(app, "ArrowRight", CONTROL);
    assertEquals(Editor.WORD_ENDS ? "SELECT name| FROM t" : "SELECT name |FROM t", show(app));

    app = start("SELECT name FROM t");
    focus(app);
    for (int i = 0; i < 7; i++) {
      key(app, "ArrowLeft");
    }
    assertEquals("SELECT name| FROM t", show(app));
    key(app, "Backspace", CONTROL);
    assertEquals("SELECT | FROM t", show(app));
    key(app, "Delete", CONTROL);
    assertEquals(Editor.WORD_ENDS ? "SELECT | t" : "SELECT |FROM t", show(app));
  }

  @Test
  void backspaceAndDeleteRemoveWholeGraphemes() {
    App<Model> app = start("a😀b");
    focus(app);
    key(app, "Backspace");
    assertEquals("a😀|", show(app));
    key(app, "Backspace");
    assertEquals("a|", show(app), "the surrogate pair at once");

    app = start("éx");
    focus(app);
    key(app, "Home");
    key(app, "ArrowRight");
    assertEquals("é|x", show(app), "the letter and its mark are one step");
    key(app, "Home");
    key(app, "Delete");
    assertEquals("|x", show(app));

    app = start("👍🏽!");
    focus(app);
    key(app, "ArrowLeft");
    key(app, "ArrowLeft");
    assertEquals("|👍🏽!", show(app), "the emoji with its modifier is one step");
    key(app, "Delete");
    assertEquals("|!", show(app));

    app = start("ab");
    focus(app);
    key(app, "ArrowLeft", SHIFT);
    key(app, "Backspace");
    assertEquals("a|", show(app), "a selection goes first");
    key(app, "Home");
    key(app, "Backspace");
    key(app, "End");
    key(app, "Delete");
    assertEquals("a|", show(app), "nothing before the start or after the end");
  }

  @Test
  void enterAndEscapeGoOnToTheHandlersAndTypingKeysDoNot() {
    List<String> log = new ArrayList<>();
    App<List<String>> app = new App<>(
        log,
        l -> col()
            .onKey(k -> l.add("app " + k.name()))
            .child(El.text("x").editable(s -> {}).key("f").w(100).onKey(k -> {
              l.add("field " + k.name());
              return false;
            })));
    app.textRendering(TextRendering.LINUX);
    app.resize(200, 40, 1);
    app.frame();
    focus(app);
    for (String name : List.of("Enter", "Escape", "A", "Space", "ArrowLeft", "F5", "Numpad1")) {
      key(app, name);
    }
    key(app, "S", CONTROL);
    assertEquals(
        List.of(
            "field Enter",
            "app Enter",
            "field Escape",
            "app Escape",
            "field A",
            "field Space",
            "field ArrowLeft",
            "field F5",
            "app F5",
            "field Numpad1",
            "field S",
            "app S"),
        log);
  }

  @Test
  void tabMovesTheFocusAndSelectsTheFieldItEnters() {
    App<Model> app = start("abc");
    key(app, "Tab");
    assertEquals("f", app.focused().key());
    assertEquals("^abc|", show(app));
    key(app, "Tab");
    assertEquals("other", app.focused().key());
  }

  // Clipboard

  @Test
  void copyCutAndPasteGoThroughTheClipboard() {
    App<Model> app = start("hello world");
    focus(app);
    key(app, "A", CONTROL);
    key(app, "C", CONTROL);
    assertEquals("hello world", app.clipboard().read());
    assertEquals("^hello world|", show(app));
    key(app, "End");
    key(app, "V", CONTROL);
    assertEquals("hello worldhello world|", show(app));
    key(app, "A", CONTROL);
    key(app, "V", CONTROL | SHIFT);
    assertEquals("hello world|", show(app), "plain text replaces the selection");
    key(app, "Z", CONTROL);
    assertEquals("^hello worldhello world|", show(app));

    app = start("abc");
    focus(app);
    key(app, "ArrowLeft", SHIFT);
    key(app, "X", CONTROL);
    assertEquals("ab|", show(app));
    assertEquals("c", app.clipboard().read());
    key(app, "Home", SHIFT);
    key(app, "V", CONTROL);
    assertEquals("c|", show(app), "a paste replaces the selection");

    key(app, "C", CONTROL);
    key(app, "X", CONTROL);
    assertEquals("c", app.clipboard().read(), "without a selection neither copies");
    assertEquals("c|", show(app));
  }

  @Test
  void insertAndDeleteWithModifiersCopyPasteAndCut() {
    App<Model> app = start("abc");
    focus(app);
    key(app, "ArrowLeft", SHIFT);
    key(app, "Insert", CONTROL);
    assertEquals("c", app.clipboard().read());
    key(app, "Delete", SHIFT);
    assertEquals("ab|", show(app));
    key(app, "Insert", SHIFT);
    key(app, "Insert", SHIFT);
    assertEquals("abcc|", show(app));
  }

  @Test
  void aPasteBetweenClipboardOwnersReplacesTheSelectionOnlyOnce() {
    var app = start("old");
    var clipboard = new Handoff();
    app.clipboard(clipboard);
    focus(app);
    key(app, "A", CONTROL);
    key(app, "V", CONTROL);
    app.keyUp(new Key("Control"));
    app.textComposition("", 0); // an input method hiding an already empty preedit
    app.frame();
    assertEquals(0, clipboard.reads);
    assertTrue(app.state().edits.isEmpty());
    clipboard.write("new");
    app.frame();
    app.frame();
    assertEquals(List.of("new"), app.state().edits);
    assertEquals(1, clipboard.reads);
    key(app, "Z", CONTROL);
    assertEquals("old", app.state().value);
  }

  @Test
  void anOldPasteCannotFollowFocusOrOverwriteLaterInput() {
    var app = start("old");
    var clipboard = new Handoff();
    app.clipboard(clipboard);
    focus(app);
    key(app, "Insert", SHIFT);
    key(app, "Tab");
    focus(app);
    clipboard.write("late");
    app.frame();
    assertEquals("old", app.state().value);

    clipboard.ready = false;
    key(app, "V", CONTROL | SHIFT);
    app.textInput("!");
    clipboard.write("late");
    app.frame();
    assertEquals("old!", app.state().value);

    clipboard.ready = false;
    key(app, "V", CONTROL);
    app.windowActive(false);
    app.windowActive(true);
    clipboard.write("late");
    app.frame();

    clipboard.ready = false;
    key(app, "V", CONTROL);
    app.state().value = "new";
    app.invalidate();
    clipboard.write("late");
    app.frame();
    assertEquals("new", app.state().value);

    clipboard.ready = false;
    key(app, "V", CONTROL);
    app.advance(2);
    clipboard.write("late");
    app.frame();
    assertEquals(0, clipboard.reads);
  }

  private static final class Handoff implements PendingClipboard {
    boolean ready;
    String text = "stale";
    int reads;

    @Override
    public BooleanSupplier pendingText() {
      return ready ? null : () -> ready;
    }

    @Override
    public String read() {
      reads++;
      return text;
    }

    @Override
    public void write(String value) {
      text = value;
      ready = true;
    }
  }

  @Test
  void pastedLineBreaksBecomeSpaces() {
    App<Model> app = start("");
    focus(app);
    app.clipboard().write("SELECT *\r\nFROM t\nWHERE x\r");
    key(app, "V", CONTROL);
    assertEquals("SELECT * FROM t WHERE x |", show(app));
    type(app, "\n");
    assertEquals("SELECT * FROM t WHERE x  |", show(app), "typed ones too");
  }

  // History

  @Test
  void undoAndRedoGoByRunsOfTypingAndDeletingAndByPastes() {
    App<Model> app = start("");
    focus(app);
    for (String letter : List.of("a", "b", "c")) {
      type(app, letter);
    }
    key(app, "Backspace");
    key(app, "Backspace");
    app.clipboard().write("XY");
    key(app, "V", CONTROL);
    assertEquals("aXY|", show(app));

    key(app, "Z", CONTROL);
    assertEquals("a|", show(app), "the paste");
    key(app, "Z", CONTROL);
    assertEquals("abc|", show(app), "both deletions at once");
    key(app, "Z", CONTROL);
    assertEquals("|", show(app), "the typing");
    key(app, "Z", CONTROL);
    assertEquals("|", show(app), "nothing left to undo");
    assertEquals("", app.state().value);

    key(app, "Y", CONTROL);
    assertEquals("abc|", show(app));
    key(app, "Z", CONTROL | SHIFT);
    assertEquals("a|", show(app));
    key(app, "Y", CONTROL);
    assertEquals("aXY|", show(app));
    key(app, "Y", CONTROL);
    assertEquals("aXY|", show(app), "nothing left to redo");

    key(app, "Z", CONTROL);
    type(app, "!");
    key(app, "Y", CONTROL);
    assertEquals("a!|", show(app), "a new edit drops what could be redone");
  }

  @Test
  void movingTheCaretEndsARunAndUndoRestoresTheSelection() {
    App<Model> app = start("");
    focus(app);
    type(app, "a");
    type(app, "b");
    key(app, "ArrowLeft");
    type(app, "c");
    assertEquals("ac|b", show(app));
    key(app, "Z", CONTROL);
    assertEquals("a|b", show(app));
    key(app, "Z", CONTROL);
    assertEquals("|", show(app));

    app = start("hello");
    focus(app);
    key(app, "ArrowLeft", SHIFT);
    key(app, "ArrowLeft", SHIFT);
    type(app, "p");
    key(app, "Z", CONTROL);
    assertEquals("hel|lo^", show(app), "the selection as it was");
  }

  @Test
  void theHistoryIsBounded() {
    App<Model> app = start("");
    focus(app);
    for (int i = 0; i < Editor.HISTORY + 20; i++) {
      type(app, "x");
      key(app, "ArrowLeft"); // each letter a step of its own
      key(app, "ArrowRight");
    }
    for (int i = 0; i < Editor.HISTORY + 20; i++) {
      key(app, "Z", CONTROL);
    }
    assertEquals("x".repeat(20), app.state().value, "the oldest steps are gone");
  }

  // The app's answer

  @Test
  void theFieldShowsWhatTheAppMakesOfAnEdit() {
    App<Model> app = start("12");
    app.state().accept = s -> s.replaceAll("\\D", "");
    focus(app);
    type(app, "a");
    assertEquals("12|", show(app), "a letter at the end, dropped");
    key(app, "ArrowLeft");
    type(app, "x");
    assertEquals("1|2", show(app), "in the middle");
    type(app, "3");
    assertEquals("13|2", show(app));
    app.clipboard().write("4a5");
    key(app, "V", CONTROL);
    assertEquals("1345|2", show(app), "what is left of a paste");

    app = start("");
    app.state().accept = String::toUpperCase;
    focus(app);
    type(app, "ab");
    key(app, "Home");
    type(app, "x");
    assertEquals("X|AB", show(app), "changed throughout");
  }

  @Test
  void anEditTheAppRefusesLeavesTheFieldAsItWas() {
    App<Model> app = start("abc");
    app.state().accept = s -> s.length() <= 3 ? s : null;
    focus(app);
    key(app, "ArrowLeft");
    key(app, "ArrowLeft", SHIFT);
    type(app, "XY");
    assertEquals("a|b^c", show(app), "caret and selection as before");
    assertEquals("abc", app.state().value);
    key(app, "Z", CONTROL);
    assertEquals("a|b^c", show(app), "and no step to undo");
    type(app, "X");
    assertEquals("aX|c", show(app));
  }

  @Test
  void anUndoOrRedoTheAppRefusesLeavesTheHistoryAsItWas() {
    App<Model> app = start("a");
    focus(app);
    type(app, "b");
    app.state().accept = s -> null;
    key(app, "Z", CONTROL);
    assertEquals("ab|", show(app), "the undo refused");
    app.state().accept = s -> s;
    key(app, "Y", CONTROL);
    assertEquals("ab|", show(app), "nothing to redo");
    key(app, "Z", CONTROL);
    assertEquals("a|", show(app), "the step is still there to undo");

    app.state().accept = s -> null;
    key(app, "Y", CONTROL);
    assertEquals("a|", show(app), "the redo refused");
    app.state().accept = s -> s;
    key(app, "Z", CONTROL);
    assertEquals("a|", show(app), "nothing to undo");
    key(app, "Y", CONTROL);
    assertEquals("ab|", show(app), "the step is still there to redo");
  }

  @Test
  void editsBetweenTwoFramesEachGetTheAppsAnswer() {
    // Input that reaches the app between two frames, as from a fast burst of keys or during a
    // slow frame: the letter is refused, and what comes after it still builds on the digits.
    App<Model> app = start("");
    app.state().accept = s -> s.chars().allMatch(Character::isDigit) ? s : null;
    focus(app);
    app.textInput("8");
    app.textInput("a");
    app.textInput("8");
    app.frame();
    assertEquals("88|", show(app));
    assertEquals(List.of("8", "8a", "88"), app.state().edits);

    app.textInput("x");
    app.keyDown(new Key("Backspace"));
    app.textInput("9");
    app.frame();
    assertEquals("89|", show(app), "the Backspace after the refused letter took a digit");
    key(app, "Z", CONTROL);
    assertEquals("8|", show(app));
    key(app, "Z", CONTROL);
    assertEquals("88|", show(app));
  }

  @Test
  void aChangeByTheAppKeepsTheCaretNearItsTextAndEndsTheHistory() {
    App<Model> app = start("");
    focus(app);
    type(app, "world");
    key(app, "Home");
    app.state().value = "hello world"; // say, from a button
    app.frame(); // nothing asked for a rebuild yet
    key(app, "ArrowRight");
    assertEquals("hello w|orld", show(app), "the caret stayed before the w");
    key(app, "Z", CONTROL);
    assertEquals("hello world", app.state().value, "the history was of another text");
  }

  // Limits

  @Test
  void theMaximumLengthCutsWhatIsTypedAtAWholeGrapheme() {
    App<Model> app = start("", f -> f.maxLength(5), 1);
    focus(app);
    type(app, "abcdefg");
    assertEquals("abcde|", show(app));
    type(app, "x");
    assertEquals("abcde|", show(app));
    key(app, "ArrowLeft", SHIFT);
    key(app, "ArrowLeft", SHIFT);
    type(app, "👍🏽!");
    assertEquals("abc👍🏽|", show(app), "two code points take the room of the two selected");

    app = start("", f -> f.maxLength(2), 1);
    focus(app);
    type(app, "a👍🏽");
    assertEquals("a|", show(app), "the emoji's two code points do not fit into one");

    app = start("toolong", f -> f.maxLength(3), 1);
    focus(app);
    type(app, "x");
    assertEquals("toolong|", show(app), "a longer string from the app stays");
    key(app, "Backspace");
    assertEquals("toolon|", show(app));
  }

  @Test
  void aReadOnlyFieldSelectsAndCopiesButDoesNotChange() {
    App<Model> app = start("hello", El::readOnly, 1);
    key(app, "Tab");
    assertEquals("^hello|", show(app));
    key(app, "C", CONTROL);
    assertEquals("hello", app.clipboard().read());
    key(app, "ArrowLeft");
    key(app, "ArrowRight", SHIFT);
    assertEquals("^h|ello", show(app));
    type(app, "x");
    for (String name : List.of("Backspace", "Delete")) {
      key(app, name);
    }
    for (String name : List.of("X", "V", "Z", "Y")) {
      key(app, name, CONTROL);
    }
    app.textComposition("ni", -1);
    app.frame();
    assertEquals("^h|ello", show(app));
    assertEquals(List.of(), app.state().edits);
    assertNull(app.inputArea(), "no text input for a field that takes none");
    assertNotNull(field(app).text().caret(), "it shows the caret, for selecting with keys");
  }

  @Test
  void aDisabledFieldTakesNeitherFocusNorPresses() {
    List<String> log = new ArrayList<>();
    App<List<String>> app = new App<>(
        log,
        l -> col()
            .onPress(() -> l.add("parent"))
            .child(El.text("x").editable(null).key("f").w(100).h(20)));
    app.textRendering(TextRendering.LINUX);
    app.resize(200, 40, 1);
    app.frame();
    key(app, "Tab");
    assertNull(app.focused());
    app.pointerDown(20, 10);
    app.pointerUp(20, 10);
    app.frame();
    assertNull(app.focused());
    assertEquals(List.of("parent"), log);
    app.pointerMove(20, 10);
    app.frame();
    assertEquals(Cursor.DEFAULT, app.cursor());
    assertTrue(app.tree().dump().contains("text #f role=textbox \"x\" 0,0 100x20 disabled\n"));
  }

  // Input methods

  @Test
  void aCompositionIsShownButNotPutIntoTheString() {
    App<Model> app = start("ab");
    focus(app);
    app.textComposition("ni", -1);
    app.frame();
    assertEquals("ab", app.state().value);
    assertEquals("ab|", show(app));
    El field = field(app);
    assertEquals(4, field.text().lines().getFirst().glyphs().count(), "a, b, n and i");
    assertNotNull(field.text().composition(), "underlined");
    assertTrue(
        app.tree().dump().contains("focused caret 2 composing \"ni\"\n"),
        app.tree().dump());
    assertEquals(field.text().x(4), field.text().caret().x(), "the caret after it");

    app.textComposition("nihon", 2);
    app.frame();
    assertEquals(field(app).text().x(4), field(app).text().caret().x(), "at its cursor");
    key(app, "Backspace");
    assertEquals("ab", app.state().value, "the input method has the keys");

    app.textInput("日本"); // committed
    app.textComposition("", -1);
    app.frame();
    assertEquals("ab日本|", show(app));
    assertNull(field(app).text().composition());
    assertFalse(app.tree().dump().contains("composing"));
  }

  @Test
  void aCancelledCompositionLeavesTheSelectionAsItWas() {
    App<Model> app = start("abc");
    focus(app);
    key(app, "Home", SHIFT);
    app.textComposition("x", -1);
    app.frame();
    assertEquals(1, field(app).text().lines().getFirst().glyphs().count(), "in place of abc");
    assertTrue(field(app).text().selection().isEmpty());
    app.textComposition("", -1);
    app.frame();
    assertEquals("|abc^", show(app));
    assertEquals(3, field(app).text().lines().getFirst().glyphs().count());
    assertEquals(List.of(), app.state().edits);

    app.textComposition("x", -1);
    app.frame();
    key(app, "Tab"); // the focus moves on: the composition ends
    assertEquals("abc", field(app).text().string());
    assertEquals(3, field(app).text().lines().getFirst().glyphs().count());
  }

  @Test
  void keysDoNotReachKeyHandlersWhileComposing() {
    List<String> keys = new ArrayList<>();
    App<Model> app = start(
        "ab",
        f -> f.onKey(k -> {
          keys.add(k.name());
          return k.name().equals("Enter");
        }),
        1);
    focus(app);
    app.textComposition("ni", -1);
    app.frame();
    key(app, "Enter");
    key(app, "Escape");
    assertEquals(
        List.of(), keys, "the input method takes keys before key handlers while composing");

    app.textInput("你");
    app.textComposition("", -1);
    app.frame();
    key(app, "Enter");
    assertEquals(List.of("Enter"), keys, "once composition ends, key handlers run again");
  }

  @Test
  void aFieldMadeReadOnlyEndsItsComposition() {
    boolean[] readOnly = {false};
    App<Model> app = start("ab", f -> readOnly[0] ? f.readOnly() : f, 1);
    focus(app);
    app.textComposition("ni", -1);
    app.frame();
    readOnly[0] = true;
    app.invalidate();
    app.frame();
    assertNull(field(app).text().composition());
    assertFalse(app.tree().dump().contains("composing"));
    key(app, "ArrowLeft");
    assertEquals("a|b", show(app), "the field has the keys again");
    assertEquals(List.of(), app.state().edits);
  }

  // The caret's blinking

  @Test
  void theCaretBlinksOnTheAppsClockAndOnlyThatDrawsFrames() {
    App<Model> app = start("abc");
    assertEquals(Double.POSITIVE_INFINITY, app.nextChange(), "nothing blinks without focus");
    focus(app);
    assertNotNull(field(app).text().caret());
    assertEquals(App.BLINK, app.nextChange());

    List<Double> drawn = new ArrayList<>();
    for (int i = 1; i <= 16; i++) {
      app.advance(0.125);
      if (app.frame()) {
        drawn.add(app.time());
      }
    }
    assertEquals(List.of(0.5, 1.0, 1.5, 2.0), drawn, "a frame for each change, none between");
    assertNotNull(field(app).text().caret(), "on at 2 seconds");
    app.advance(0.625);
    app.frame();
    assertNull(field(app).text().caret(), "off at 2.625");
    assertEquals(3.0, app.nextChange());

    type(app, "d");
    assertNotNull(field(app).text().caret(), "on again after a change");
    assertEquals(3.125, app.nextChange());

    key(app, "Tab");
    assertNull(field(app).text().caret());
    assertEquals(Double.POSITIVE_INFINITY, app.nextChange());
  }

  @Test
  void focusedReadOnlyTextBlinksOnlyWithASelectionAndHomeAndEndScrollTheAreaAroundIt() {
    App<Object> app = new App<>(new Object(), s -> {
      El area = col().key("area").scroll().size(150, 60);
      for (int i = 0; i < 10; i++) {
        area.child(El.text("line " + i)
            .editable(e -> {})
            .readOnly()
            .multiline()
            .fitLines()
            .key("p" + i)
            .shrink(0));
      }
      El log = El.text("a\nb\nc\nd\ne\nf")
          .editable(e -> {})
          .readOnly()
          .multiline()
          .key("log")
          .size(150, 30)
          .shrink(0);
      return col().children(area, log); // a read-only field that scrolls itself, as a diff does
    });
    app.textRendering(TextRendering.LINUX);
    app.resize(200, 80, 1);
    app.frame();
    El paragraph = app.tree().children().getFirst().children().get(1);
    app.focus(paragraph);
    app.frame();
    assertEquals("p1", app.focused().key());
    assertNull(
        app.focused().text().caret(), "a read-only field shows no caret without a selection");
    assertEquals(Double.POSITIVE_INFINITY, app.nextChange(), "and blinks none");
    for (int i = 0; i < 4; i++) {
      app.advance(App.BLINK);
      assertFalse(app.frame(), "an idle app draws nothing");
    }

    key(app, "End", CONTROL);
    El area = app.tree().children().getFirst();
    assertTrue(area.scrollY() > 0, "Control+End scrolls the area to its end");
    assertFalse(area.canScroll(false, 1));
    key(app, "Home");
    assertEquals(0, app.tree().children().getFirst().scrollY(), "Home to its start");
    assertEquals(Double.POSITIVE_INFINITY, app.nextChange(), "the caret moved nowhere to show");

    key(app, "End", SHIFT); // a selection, with its caret
    assertNotNull(app.focused().text().caret());
    assertEquals(app.time() + App.BLINK, app.nextChange(), "which blinks");
    app.advance(App.BLINK);
    assertTrue(app.frame());
    assertNull(app.focused().text().caret());

    app.focus(app.tree().children().get(1));
    app.frame();
    key(app, "End");
    assertTrue(app.focused().scrollY() > 0, "End scrolls a field that scrolls itself to its end");
    assertNull(app.focused().text().caret());
  }

  @Test
  void endShowsTheBottomOfRowsAndWrappedLinesThatMeasureTallerThanEstimated() {
    RowHeights heights = new RowHeights(row -> 20); // half of what the rows measure
    String words = "a bbbbbbbbbbbb cc dddddddddddd e ffffffffffff ".repeat(4);
    App<Object> app = new App<>(
        new Object(),
        s -> col()
            .children(
                col()
                    .key("list")
                    .size(100, 100)
                    .rows(50, heights, row -> el().key("row-" + row).h(40).focusable()),
                El.text((words + "\n").repeat(40))
                    .editable(e -> {})
                    .readOnly()
                    .multiline()
                    .wrapText()
                    .key("doc")
                    .size(100, 60)));
    app.textRendering(TextRendering.LINUX);
    app.resize(120, 200, 1);
    app.frame();
    El list = app.tree().children().getFirst();
    app.focus(list.children().getFirst());
    app.frame();
    key(app, "End");
    list = app.tree().children().getFirst();
    assertTrue(list.scrollY() > 0);
    assertFalse(list.canScroll(false, 1), "a list without a ScrollState at its measured end");

    app.focus(app.tree().children().get(1));
    app.frame();
    key(app, "End");
    assertTrue(app.focused().scrollY() > 0);
    assertFalse(app.focused().canScroll(false, 1), "a wrapped field at its laid-out end");
  }

  @Test
  void arrowKeysInFocusedReadOnlyTextScrollByALineAndShiftSelectsFromTheHiddenCaret() {
    App<Object> app = new App<>(new Object(), s -> {
      El list = col()
          .size(150, 40)
          .rows(
              40,
              20,
              row -> El.text("line " + row)
                  .editable(e -> {})
                  .readOnly()
                  .multiline()
                  .fitLines()
                  .key("row-" + row));
      El log = El.text("a\nb\nc\nd\ne\nf")
          .editable(e -> {})
          .readOnly()
          .multiline()
          .size(150, 30)
          .shrink(0);
      El page =
          col().scroll().size(150, 60).children(list.shrink(0), el().h(200).shrink(0));
      return col().children(page, log);
    });
    app.textRendering(TextRendering.LINUX);
    app.resize(200, 100, 1);
    app.frame();
    app.focus(app.tree().children().get(1));
    app.frame();
    El log = app.focused();
    double line = log.text().lineHeight() / log.text().scale();
    key(app, "ArrowDown");
    assertEquals(line, app.focused().scrollY(), 0.01, "Down scrolls a field that scrolls itself");
    assertNull(app.focused().text().caret(), "and moves no caret");
    key(app, "ArrowDown", SHIFT);
    assertEquals(0, app.focused().editor().anchor(), "Shift+Down selects from the hidden caret");
    assertEquals(2, app.focused().editor().caret());
    key(app, "ArrowUp");
    assertEquals(0, app.focused().scrollY(), 0.01, "Up scrolls back, the selection stays");
    assertEquals(2, app.focused().editor().caret());

    app.focus(app.tree().children().getFirst().children().getFirst().children().getFirst());
    app.frame();
    key(app, "ArrowRight");
    assertEquals(0, app.focused().editor().caret(), "Right moves no caret, nothing scrolls so");
    for (int i = 0; i < 20; i++) {
      key(app, "ArrowDown");
    }
    assertEquals(
        20 * line,
        app.tree().children().getFirst().children().getFirst().scrollY(),
        0.01,
        "Down scrolls the area around it, also once the focused row is out of range");
    for (int i = 0; i < 60; i++) { // to the list's end, then the page's: the list leaves the window
      key(app, "ArrowDown");
    }
    assertTrue(app.tree().children().getFirst().scrollY() > 60);
    key(app, "ArrowDown", SHIFT);
    assertEquals("row-0", app.focused().key(), "Shift brings the row back");
    assertEquals(0, app.focused().editor().anchor(), "to select from its hidden caret");
    assertTrue(app.focused().editor().caret() > 0);
  }

  @Test
  void anInactiveWindowShowsNoCaretAndDrawsNothingUntilItIsActiveAgain() {
    App<Model> app = start("abc");
    focus(app);
    key(app, "End");
    key(app, "ArrowLeft", SHIFT); // a selection, which stays
    String before = app.tree().dump();
    assertTrue(before.contains("focused caret 2 anchor 3"), before);
    assertNotNull(field(app).text().caret());
    assertEquals(1, field(app).text().selection().size());

    app.windowActive(false);
    app.advance(0.2);
    assertTrue(app.frame(), "the caret goes off at once");
    assertNull(field(app).text().caret());
    assertEquals(1, field(app).text().selection().size(), "the selection stays");
    assertSame(field(app), app.focused(), "and so does the focus");
    assertEquals(Double.POSITIVE_INFINITY, app.nextChange(), "nothing blinks");
    for (int i = 0; i < 10; i++) {
      app.advance(0.3);
      assertFalse(app.frame(), "an idle inactive app draws nothing");
      assertNull(field(app).text().caret());
    }

    app.windowActive(true);
    app.advance(0.1); // 3.3 seconds: off in the old rhythm, but the caret starts afresh
    assertTrue(app.frame());
    assertNotNull(field(app).text().caret(), "on at once when the window is active again");
    assertEquals(app.time() + App.BLINK, app.nextChange());
    assertEquals(before, app.tree().dump(), "focus, caret and selection as they were");
  }

  // What the window needs

  @Test
  void theInputAreaIsTheFocusedFieldWithItsCaret() {
    App<Model> app = start("abc");
    assertNull(app.inputArea());
    focus(app);
    App.InputArea area = app.inputArea();
    El field = field(app);
    assertEquals(new App.InputArea(10, 10, 100, 24, 4 + field.text().x(3), false), area);
    key(app, "Tab");
    assertNull(app.inputArea(), "a focusable box takes no text");

    App<Object> plain =
        new App<>(new Object(), s -> el().size(10, 10).focusable().onText(t -> {}));
    plain.resize(20, 20, 1);
    plain.frame();
    plain.focus(plain.tree());
    plain.frame();
    assertEquals(
        new App.InputArea(0, 0, 10, 10, 0, false), plain.inputArea(), "but one with onText");
  }
}
