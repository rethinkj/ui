package com.rethinkj.ui;

import java.text.BreakIterator;
import java.util.Locale;
import java.util.function.IntPredicate;

/** The words a field selects by double-click and crosses with Ctrl+Arrow or Ctrl+Delete. */
abstract sealed class WordBoundaries {
  final String text;
  final Graphemes graphemes;

  private WordBoundaries(String text) {
    this.text = text;
    graphemes = new Graphemes(text);
  }

  /** The start of the word at or before the caret. */
  abstract int left(int at);

  /** The end of the current or next word on Linux, the start of the next word on Windows. */
  abstract int right(int at, boolean ends);

  /** A double-click at the end of the text selects the last segment. */
  final SelectionRange at(int hit) {
    return text.isEmpty()
        ? new SelectionRange(0, 0)
        : segment(Math.clamp(hit, 0, text.length() - 1));
  }

  abstract SelectionRange segment(int index);

  /** A segment between word boundaries is a word if it contains a letter or digit. */
  static final class Prose extends WordBoundaries {
    Prose(String text) {
      super(text);
    }

    private BreakIterator words() {
      BreakIterator words = BreakIterator.getWordInstance(Locale.ROOT);
      words.setText(text);
      return words;
    }

    private boolean isWord(int from, int to) {
      for (int i = from; i < to; ) {
        int c = text.codePointAt(i);
        if (Character.isLetterOrDigit(c)) {
          return true;
        }
        i += Character.charCount(c);
      }
      return false;
    }

    private static int start(BreakIterator words, int at) {
      return words.isBoundary(at) ? at : words.preceding(at);
    }

    @Override
    int left(int at) {
      BreakIterator words = words();
      while (at > 0) {
        int start = words.preceding(at);
        if (isWord(start, words.following(start))) {
          return graphemes.snap(start);
        }
        at = start;
      }
      return 0;
    }

    @Override
    int right(int at, boolean ends) {
      BreakIterator words = words();
      if (!ends && at < text.length()) {
        at = words.following(at);
      }
      while (at < text.length()) {
        int end = words.following(at);
        if (isWord(start(words, at), end)) {
          return graphemes.snapUp(ends ? end : at);
        }
        at = end;
      }
      return text.length();
    }

    @Override
    SelectionRange segment(int index) {
      BreakIterator words = words();
      return new SelectionRange(
          graphemes.snap(start(words, index)), graphemes.snapUp(words.following(index)));
    }
  }

  /** Classify each grapheme by its first code point, including a mark that stands on its own. */
  static final class Code extends WordBoundaries {
    private final IntPredicate word;

    Code(String text, String extra) {
      super(text);
      word = c -> CodeWords.isWordChar(c, extra);
    }

    @Override
    int left(int at) {
      return backOver(backOver(at, word.negate()), word);
    }

    @Override
    int right(int at, boolean ends) {
      return ends
          ? forwardOver(forwardOver(at, word.negate()), word)
          : forwardOver(forwardOver(at, word), word.negate());
    }

    @Override
    SelectionRange segment(int index) {
      int at = graphemes.snap(index);
      int c = text.codePointAt(at);
      if (word.test(c)) {
        return run(at, word);
      }
      if (blank(c)) {
        return run(at, Code::blank);
      }
      return new SelectionRange(at, graphemes.next(at));
    }

    private static boolean blank(int codePoint) {
      return codePoint == ' ' || codePoint == '\t';
    }

    private SelectionRange run(int at, IntPredicate kind) {
      return new SelectionRange(backOver(at, kind), forwardOver(at, kind));
    }

    private int backOver(int at, IntPredicate kind) {
      while (at > 0) {
        int previous = graphemes.previous(at);
        if (!kind.test(text.codePointAt(previous))) {
          break;
        }
        at = previous;
      }
      return at;
    }

    private int forwardOver(int at, IntPredicate kind) {
      while (at < text.length() && kind.test(text.codePointAt(at))) {
        at = graphemes.next(at);
      }
      return at;
    }
  }
}
