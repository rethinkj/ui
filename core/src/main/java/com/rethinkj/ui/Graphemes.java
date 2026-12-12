package com.rethinkj.ui;

import java.text.BreakIterator;
import java.util.Locale;

/**
 * Grapheme boundaries for one caret move, word scan or selection. The JDK iterator reads all its
 * text when set. Use it only where adjacent characters can join, on a window that starts and ends
 * at certain boundaries. A scan reuses that window while it stays inside it.
 */
final class Graphemes {
  private static final int CONTEXT = 64;

  private final String text;
  private BreakIterator chars;
  private int from;
  private int to;

  Graphemes(String text) {
    this.text = text;
  }

  static BreakIterator iterator(String text) {
    BreakIterator chars = BreakIterator.getCharacterInstance(Locale.ROOT);
    chars.setText(text);
    return chars;
  }

  /** The boundary at or before the offset, clamped to the text. */
  int snap(int index) {
    int at = Math.clamp(index, 0, text.length());
    if (knownBreak(at)) {
      return at;
    }
    around(at);
    return chars.isBoundary(at - from) ? at : from + chars.preceding(at - from);
  }

  /** The boundary at or after the offset. */
  int snapUp(int index) {
    int at = snap(index);
    return at == index ? at : next(at);
  }

  /** The preceding boundary, or the start. */
  int previous(int index) {
    if (index <= 0) {
      return 0;
    }
    if (index > from && chars != null && chars.current() == index - from) {
      return from + chars.previous();
    }
    if (knownBreak(index - 1)) {
      return index - 1;
    }
    around(index - 1);
    return from + chars.preceding(index - from);
  }

  /** The following boundary, or the end. */
  int next(int index) {
    if (index >= text.length()) {
      return text.length();
    }
    if (index < to && chars != null && chars.current() == index - from) {
      return from + chars.next();
    }
    if (knownBreak(index + 1)) {
      return index + 1;
    }
    around(index + 1);
    return from + chars.following(index - from);
  }

  private void around(int at) {
    if (from < at && at < to) {
      return;
    }
    from = Math.max(0, at - CONTEXT);
    while (!knownBreak(from)) {
      from--;
    }
    to = Math.clamp((long) at + CONTEXT, 0, text.length());
    while (!knownBreak(to)) {
      to++;
    }
    chars = iterator(text.substring(from, to));
  }

  private boolean knownBreak(int at) {
    if (at == 0 || at == text.length()) {
      return true;
    }
    char before = text.charAt(at - 1);
    char after = text.charAt(at);
    // Only CR and LF can join in ASCII. A line feed also separates adjacent non-ASCII text.
    if ((before < 128 && after < 128) || before == '\n' || after == '\n') {
      return before != '\r' || after != '\n';
    }
    return certainBreak(text, at);
  }

  /**
   * Whether graphemes break at {@code at} whatever the text around it, so that the text on either
   * side can be segmented alone: no rule of Unicode's grapheme clusters joins the two characters
   * there, which are no mark, format or control character, surrogate, Hangul jamo, modifier letter
   * or one of the few letters that join (UAX #29).
   */
  static boolean certainBreak(String text, int at) {
    return at > 0 && at < text.length() && plain(text.charAt(at - 1)) && plain(text.charAt(at));
  }

  private static boolean plain(char c) {
    return switch (Character.getType(c)) {
      case Character.NON_SPACING_MARK,
          Character.ENCLOSING_MARK,
          Character.COMBINING_SPACING_MARK,
          Character.FORMAT,
          Character.CONTROL,
          Character.SURROGATE,
          Character.PRIVATE_USE,
          Character.UNASSIGNED,
          Character.MODIFIER_LETTER,
          Character.LINE_SEPARATOR,
          Character.PARAGRAPH_SEPARATOR -> false;
      default ->
        !(c >= 0x1100 && c <= 0x11FF
            || c >= 0xA960 && c <= 0xA97F
            || c >= 0xD7B0 && c <= 0xD7FF
            || c == 0x0D4E
            || c == 0x0E33
            || c == 0x0EB3);
    };
  }
}
