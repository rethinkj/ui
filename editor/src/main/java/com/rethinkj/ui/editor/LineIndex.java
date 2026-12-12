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

  /** A diff already has the lines, so its index can use their lengths without scanning again. */
  static LineIndex forLines(String text, String[] lines) {
    LineIndex index = new LineIndex(text);
    index.starts = new int[Math.max(1, lines.length)];
    for (int i = 1; i < lines.length; i++) {
      index.starts[i] = index.starts[i - 1] + lines[i - 1].length() + 1;
    }
    return index;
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
    return at - startAt(text, at);
  }

  /** Block anchors and usage labels also need random access by line number. */
  private int[] starts() {
    if (starts == null) {
      starts = new int[lineCount(text)];
      for (int i = 1; i < starts.length; i++) {
        starts[i] = text.indexOf('\n', starts[i - 1]) + 1;
      }
    }
    return starts;
  }

  int count() {
    return starts().length;
  }

  int start(int line) {
    if (line <= 0) {
      return 0;
    }
    int[] offsets = starts();
    return line >= offsets.length ? text.length() : offsets[line];
  }

  int end(int line) {
    int[] offsets = starts();
    return line >= offsets.length - 1 ? text.length() : offsets[line + 1] - 1;
  }

  /** {@code text} as a field shows it, with each line break one line feed. */
  static String displayed(String text) {
    return text.replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace('\u2028', '\n')
        .replace('\u2029', '\n');
  }

  /** The start of the line that holds {@code at}. */
  static int startAt(String text, int at) {
    return text.lastIndexOf('\n', at - 1) + 1;
  }

  /** The end of the line that holds {@code at}: its line feed, or the end of the text. */
  static int endAt(String text, int at) {
    int feed = text.indexOf('\n', at);
    return feed < 0 ? text.length() : feed;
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
    return line < 0 ? text.length() : endAt(text, lineStart(text, line));
  }
}
