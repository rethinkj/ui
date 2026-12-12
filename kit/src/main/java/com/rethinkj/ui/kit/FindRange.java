package com.rethinkj.ui.kit;

import com.rethinkj.ui.FieldState;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.TextChange;
import com.rethinkj.ui.TextEdit;
import java.util.ArrayDeque;
import java.util.List;

/**
 * The lines selected when Find opened in a text field. An absent range has both offsets at -1.
 * Deleting all the selected lines leaves an empty range so undo can restore it.
 */
final class FindRange {
  private static final int HISTORY = 100; // as many undo steps as a text field retains

  private int from = -1;
  private int to = -1;
  private long revision;
  private String base;
  private final ArrayDeque<Deletion> head = new ArrayDeque<>();
  private final ArrayDeque<Deletion> tail = new ArrayDeque<>();
  private Deletion run;
  private boolean deleteKey;

  int from() {
    return from;
  }

  int to() {
    return to;
  }

  boolean nonEmpty() {
    return to > from;
  }

  void select(int start, int end) {
    from = start;
    to = end;
    head.clear();
    tail.clear();
    endRun();
  }

  void clear() {
    select(-1, -1);
  }

  void endRun() {
    run = null;
  }

  void caret(int caret, int anchor) {
    if (run != null && (caret != anchor || caret != run.at)) {
      endRun();
    }
  }

  /** Match the field's undo grouping. A movement key ends a step even at a line boundary. */
  void key(Key key) {
    int other = key.modifiers() & ~Key.SHIFT;
    deleteKey = switch (key.name()) {
      case "Delete" -> key.modifiers() == 0 || key.modifiers() == Key.CONTROL;
      case "Backspace" -> other == 0 || other == Key.CONTROL;
      case "ArrowLeft",
          "ArrowRight",
          "ArrowUp",
          "ArrowDown",
          "Home",
          "End",
          "PageUp",
          "PageDown" -> {
        endRun();
        yield false;
      }
      default -> false;
    };
  }

  /** Follow each edit, falling back to the changed span when the app set the text itself. */
  void follow(FieldState field, String text) {
    long since = revision;
    String previous = base;
    base = text;
    revision = field.revision(text);
    if (revision == since || to < 0) {
      return;
    }
    List<TextEdit> edits = field.editsSince(since, text);
    if (edits.isEmpty() && previous != null) {
      edits = List.of(difference(previous, text));
    }
    for (TextEdit edit : edits) {
      // Only a single edit is guaranteed to address the previous text.
      apply(edit, edits.size() == 1 ? previous : null, text);
    }
  }

  private void apply(TextEdit edit, String previous, String text) {
    boolean deleting = deleteKey;
    deleteKey = false;
    if (edit.text().isEmpty() && previous != null && edit.from() != edit.to()) {
      remember(edit.from(), edit.to(), previous, deleting);
    } else {
      endRun();
      if (edit.from() == edit.to() && restore(edit.from(), edit.text())) {
        return;
      }
    }
    from = follow(from, edit, true, text);
    to = follow(to, edit, false, text);
  }

  /** An undo can put back just part of the insertion when the deletion crossed an edge. */
  private boolean restore(int at, String text) {
    if (at == to && !tail.isEmpty() && tail.peek().matches(text)) {
      Deletion step = tail.pop();
      if (from == to) {
        from = at + step.before;
      }
      to = at + step.before + step.inside;
      return true;
    }
    if (at == from && !head.isEmpty() && head.peek().matches(text)) {
      from = at + head.pop().before;
      to += text.length();
      return true;
    }
    return at == to; // other text inserted at the end stays outside
  }

  private void remember(int at, int cut, String previous, boolean deleting) {
    if (!deleting || run == null || (at != run.at && cut != run.at)) {
      run = new Deletion();
    }
    run.add(at, cut, previous.substring(at, cut));
    run.before += Math.max(0, Math.min(cut, from) - at);
    run.inside += Math.max(0, Math.min(cut, to) - Math.max(at, from));

    if (at <= to && cut >= to) {
      if (head.peek() == run) {
        head.pop(); // the run crossed the whole range
      }
      push(tail, run);
    } else if (at <= from && cut >= from) {
      push(head, run);
    }
    if (!deleting) {
      endRun();
    }
  }

  private static void push(ArrayDeque<Deletion> history, Deletion step) {
    if (history.peek() != step) {
      history.push(step);
      if (history.size() > HISTORY) {
        history.removeLast();
      }
    }
  }

  /** One undo step. Backspace prepends and Delete appends without copying earlier fragments. */
  private static final class Deletion {
    private final ArrayDeque<String> parts = new ArrayDeque<>(1);
    private int at = -1;
    private int length;
    private int before;
    private int inside;

    void add(int start, int end, String text) {
      if (end == at) {
        parts.addFirst(text);
      } else {
        parts.addLast(text);
      }
      at = start;
      length += text.length();
    }

    boolean matches(String text) {
      if (text.length() != length) {
        return false;
      }
      int offset = 0;
      for (String part : parts) {
        if (!text.startsWith(part, offset)) {
          return false;
        }
        offset += part.length();
      }
      return true;
    }
  }

  /**
   * An offset in replaced text moves to the end of the replacement. A whole line inserted at
   * the start goes above the range. We check the line boundary in the final text, so a later
   * edit in the same batch can affect that check.
   */
  private static int follow(int offset, TextEdit edit, boolean start, String text) {
    int at = edit.from();
    int end = at + edit.text().length();
    boolean linesAbove = start
        && at == edit.to()
        && offset == at
        && edit.text().endsWith("\n")
        && (at == 0 || at <= text.length() && text.charAt(at - 1) == '\n');
    if (offset <= at && !linesAbove) {
      return offset;
    }
    return offset >= edit.to() ? offset - edit.to() + end : end;
  }

  private static TextEdit difference(String previous, String text) {
    TextChange change = TextChange.between(previous, text);
    return new TextEdit(
        change.start(), change.oldEnd(), text.substring(change.start(), change.newEnd()));
  }
}
