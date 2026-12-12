package com.rethinkj.ui.editor;

import com.rethinkj.ui.Highlighter;
import com.rethinkj.ui.Spans;
import java.util.Objects;

/**
 * One revision on either side of a diff. Line indices, offsets and highlighter states all refer
 * to the same normalized text. A trailing line feed adds an empty line, but an empty file has none.
 */
final class DiffText {
  static final DiffText EMPTY = new DiffText("");

  private final String source;
  final String displayed;
  private final String[] lines;
  private LineIndex index;
  private Highlighter highlighter;
  private Object[] states;
  private int through;

  DiffText(String source) {
    this.source = source;
    displayed = LineIndex.displayed(source);
    lines = displayed.isEmpty() ? new String[0] : displayed.split("\n", -1);
  }

  boolean matches(String text) {
    return source.equals(text);
  }

  int count() {
    return lines.length;
  }

  String line(int index) {
    return lines[index];
  }

  /** UTF-16 offset of the line, clamped to the text for a hunk at either end. */
  int start(int line) {
    return index().start(line);
  }

  int end(int line) {
    return index().end(line);
  }

  int lineAt(int offset) {
    return index().at(offset);
  }

  private LineIndex index() {
    if (index == null) {
      index = LineIndex.forLines(displayed, lines);
    }
    return index;
  }

  /** The lines in [from, to), without the last line's separator. */
  String slice(int from, int to) {
    if (from == to) {
      return "";
    }
    return to == from + 1 ? line(from) : displayed.substring(start(from), end(to - 1));
  }

  /** Resume at the last known state when a preview needs a line farther down the file. */
  Object startState(Highlighter colors, int line) {
    if (colors == null || line == 0) {
      return null;
    }
    if (!Objects.equals(highlighter, colors)) {
      highlighter = colors;
      states = new Object[count()];
      through = 0;
    }
    while (through < line) {
      String raw = lines[through];
      states[through + 1] = colors.line(raw, states[through], new Spans(raw.length()));
      through++;
    }
    return states[line];
  }
}
