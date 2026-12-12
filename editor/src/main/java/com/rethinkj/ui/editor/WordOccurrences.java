package com.rethinkj.ui.editor;

import com.rethinkj.ui.CodeWords;
import com.rethinkj.ui.Spans;

/** The code word at the caret and its start in the displayed text, for marking other matches. */
record WordOccurrences(String word, int start, String extra) {
  /** A caret inside or next to a word, or a single whole word selected in either direction. */
  static WordOccurrences at(String text, int caret, int anchor, String extra) {
    int from = Math.clamp(Math.min(caret, anchor), 0, text.length());
    int to = Math.clamp(Math.max(caret, anchor), 0, text.length());
    if (from == to) {
      from = CodeWords.start(text, from, extra);
      to = CodeWords.end(text, to, extra);
    } else {
      if (!whole(text, from, to, extra)) {
        return null;
      }
      for (int i = from; i < to; i = text.offsetByCodePoints(i, 1)) {
        if (!CodeWords.isWordChar(text.codePointAt(i), extra)) {
          return null;
        }
      }
    }
    return from == to ? null : new WordOccurrences(text.substring(from, to), from, extra);
  }

  void highlight(String line, int lineStart, Spans out, int color) {
    int length = word.length();
    for (int at = line.indexOf(word); at >= 0; at = line.indexOf(word, at + length)) {
      if (lineStart + at != start && whole(line, at, at + length, extra)) {
        out.background(at, at + length, color);
      }
    }
  }

  private static boolean whole(String text, int from, int to, String extra) {
    return (from == 0 || !CodeWords.isWordChar(text.codePointBefore(from), extra))
        && (to == text.length() || !CodeWords.isWordChar(text.codePointAt(to), extra));
  }
}
