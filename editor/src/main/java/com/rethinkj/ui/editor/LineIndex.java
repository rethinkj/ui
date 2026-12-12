package com.rethinkj.ui.editor;

import java.util.Arrays;

/** Maps zero-based lines and UTF-16 offsets in one displayed text, with LF line breaks. */
final class LineIndex {
  private final String text;
  private int[] starts;
  private int lastOffset;
  private int lastLine;

  LineIndex(String text) {
    this.text = text;
  }

  /** For caret movement, scan only the characters crossed. A status bar needs no array per edit. */
  int at(int offset) {
    int at = Math.clamp(offset, 0, text.length());
    if (starts != null) {
      int line = Arrays.binarySearch(starts, at);
      return line >= 0 ? line : -line - 2;
    }
    if (at < lastOffset) {
      lastLine -= breaks(text, at, lastOffset);
    } else {
      lastLine += breaks(text, lastOffset, at);
    }
    lastOffset = at;
    return lastLine;
  }

  int column(int offset) {
    int at = Math.clamp(offset, 0, text.length());
    return at - LineEdits.lineStart(text, at);
  }

  /** Block anchors and usage labels also need random access by line number. */
  int count() {
    if (starts == null) {
      starts = new int[lineCount(text)];
      for (int i = 1; i < starts.length; i++) {
        starts[i] = text.indexOf('\n', starts[i - 1]) + 1;
      }
    }
    return starts.length;
  }

  int start(int line) {
    return line >= count() ? text.length() : starts[line];
  }

  int end(int line) {
    return line >= count() - 1 ? text.length() : starts[line + 1] - 1;
  }

  /** One-off lookups, such as a command on a text the editor has not built yet. */
  static int lineCount(String text) {
    return 1 + breaks(text, 0, text.length());
  }

  static int lineOf(String text, int offset) {
    return breaks(text, 0, Math.min(offset, text.length()));
  }

  private static int breaks(String text, int from, int to) {
    int count = 0;
    for (int i = from; i < to; i++) {
      if (text.charAt(i) == '\n') {
        count++;
      }
    }
    return count;
  }

  static int lineStart(String text, int line) {
    int start = 0;
    for (int i = 0; i < line; i++) {
      int feed = text.indexOf('\n', start);
      if (feed < 0) {
        return text.length();
      }
      start = feed + 1;
    }
    return start;
  }

  static int lineEnd(String text, int line) {
    return line < 0 ? text.length() : LineEdits.lineEnd(text, lineStart(text, line));
  }
}
