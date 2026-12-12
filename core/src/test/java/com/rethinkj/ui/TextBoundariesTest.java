package com.rethinkj.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Caret stops and word selection in prose and code without native text libraries. */
class TextBoundariesTest {

  /** Every position {@code next} stops at, from the start. */
  private static List<Integer> stops(String text) {
    Graphemes graphemes = new Graphemes(text);
    List<Integer> stops = new ArrayList<>();
    for (int i = 0; i < text.length(); i = graphemes.next(i)) {
      stops.add(i);
    }
    stops.add(text.length());
    return stops;
  }

  @Test
  void theCaretStopsOnlyBetweenGraphemes() {
    assertEquals(List.of(0, 1, 3, 4), stops("a😀b"), "a surrogate pair is one");
    assertEquals(List.of(0, 2, 3), stops("éx"), "a letter with its combining mark");
    assertEquals(List.of(0, 4), stops("👍🏽"), "an emoji with a skin tone modifier");
    assertEquals(List.of(0, 5, 6), stops("👩‍💻!"), "a ZWJ sequence");
    assertEquals(List.of(0, 4), stops("🇩🇪"), "a flag of two regional indicators");
    assertEquals(List.of(0, 2, 3), stops("\r\nx"), "CR LF");

    assertEquals(1, new Graphemes("a😀b").previous(3));
    assertEquals(0, new Graphemes("👍🏽").previous(4));
    assertEquals(1, new Graphemes("a😀b").snap(2), "inside a pair goes to its start");
    assertEquals(0, new Graphemes("é").snap(1), "before the mark goes to the letter");
    assertEquals(3, new Graphemes("abc").snap(9));
  }

  @Test
  void wordsSkipSpacesAndPunctuation() {
    WordBoundaries prose = new WordBoundaries.Prose("SELECT name, id FROM t");
    assertEquals(13, prose.left(15));
    assertEquals(7, prose.left(13), "over the comma and the space");
    assertEquals(7, prose.left(9), "from inside a word to its start");
    assertEquals(0, prose.left(3));
    assertEquals(0, new WordBoundaries.Prose("  ").left(2));

    // Linux: to the end of the word; Windows: to the start of the next one.
    assertEquals(11, prose.right(6, true));
    assertEquals(15, prose.right(11, true));
    assertEquals(7, prose.right(0, false));
    assertEquals(13, prose.right(9, false));
    assertEquals(22, prose.right(21, false), "the last word goes to the end");
    assertEquals(3, new WordBoundaries.Prose("t  ").right(1, true), "no word left: the end");

    assertEquals(new SelectionRange(7, 11), prose.at(8));
    assertEquals(new SelectionRange(11, 12), prose.at(11), "the comma on its own");
    assertEquals(new SelectionRange(21, 22), prose.at(22), "past the end: the last");
    assertEquals(new SelectionRange(0, 0), new WordBoundaries.Prose("").at(0));
  }

  @Test
  void codeWordsEndAtPointsAndOtherPunctuation() {
    String sql = "FROM shop.public.orders_2026 o";
    WordBoundaries code = code(sql);
    assertEquals(new SelectionRange(10, 16), code.at(12), "a double press on public");
    assertEquals(
        new SelectionRange(5, 23),
        new WordBoundaries.Prose(sql).at(12),
        "text's words do not end at a point between letters");
    assertEquals(new SelectionRange(17, 28), code.at(20), "_ and digits belong to it");
    assertEquals(new SelectionRange(9, 10), code.at(9), "the point on its own");
    assertEquals(new SelectionRange(28, 29), code.at(28), "a space");
    assertEquals(new SelectionRange(1, 5), code("a  \t b").at(3), "spaces and tabs");
    assertEquals(new SelectionRange(0, 2), code("e\u0301.").at(1), "a mark with its letter");
    assertEquals(
        new SelectionRange(0, 3),
        code("a\uD835\uDC00").at(2),
        "inside a surrogate pair: the letter of the pair");
    assertEquals(new SelectionRange(0, 0), code("").at(0));

    assertEquals(17, code.left(28), "Control+Backspace after orders_2026");
    assertEquals(10, code.left(17), "over the point to the start of public");
    assertEquals(5, code.left(7), "from inside a word to its start");
    assertEquals(0, code("  ").left(2));
    assertEquals(0, code("(a").left(1), "nothing but punctuation before a word");

    // Linux: to the end of the word; Windows: to the start of the next one.
    assertEquals(9, code.right(5, true));
    assertEquals(16, code.right(9, true), "over the point to the end of public");
    assertEquals(10, code.right(5, false), "the start of public");
    assertEquals(17, code.right(12, false));
    assertEquals(sql.length(), code.right(29, false), "the last goes to the end");
    assertEquals(3, code("t  ").right(1, true), "no word left: the end");
  }

  @Test
  void codeWordsEndOnlyBetweenGraphemes() {
    assertEquals(2, code("❤️foo").left(5), "the variation selector stays with its heart");
    assertEquals(new SelectionRange(0, 4), code("👍🏽!").at(2), "the modifier with its emoji");
    assertEquals(new SelectionRange(0, 4), code("👍🏽!").at(0));
    assertEquals(new SelectionRange(0, 5), code("👩‍💻!").at(3), "a ZWJ sequence");
    assertEquals(new SelectionRange(1, 3), code(".e\u0301").at(2), "a mark with its letter");
    assertEquals(2, code(".\u0301a").left(3), "a mark after a point goes with it");
    assertEquals(new SelectionRange(0, 2), code(";\u200Dabc").at(0), "a joiner joins no letter");
    assertEquals(new SelectionRange(0, 2), code("a\u200D😀").at(0), "nor an emoji after one");
    assertEquals(new SelectionRange(0, 1), code("\n\u0301").at(0), "a line break takes no mark");

    Random random = new Random(3);
    String[] parts = {
      "a",
      "_",
      "1",
      ".",
      ";",
      " ",
      "\u0301",
      "\u0903",
      "\u200D",
      "\u200C",
      "\uFE0F",
      "❤️",
      "🇩🇪",
      "\u200B",
      "\u0600",
      "👍🏽",
      "\uD83C\uDFFD",
      "👩‍💻",
      "😀",
      "é",
      "\n",
      "\uDB40\uDC61"
    };
    for (int round = 0; round < 400; round++) {
      StringBuilder text = new StringBuilder();
      for (int n = random.nextInt(8); n > 0; n--) {
        text.append(parts[random.nextInt(parts.length)]);
      }
      String s = text.toString();
      WordBoundaries code = code(s);
      BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
      characters.setText(s);
      for (int at : stops(s)) {
        assertBoundary(characters, s, code.left(at));
        assertBoundary(characters, s, code.right(at, true));
        assertBoundary(characters, s, code.right(at, false));
        SelectionRange word = code.at(at);
        assertBoundary(characters, s, word.from());
        assertBoundary(characters, s, word.to());
        int c = at < s.length() ? s.codePointAt(at) : 'a';
        if (!CodeWords.isWordChar(c) && c != ' ') {
          // A grapheme that is no word is one on its own, exactly as long as the JDK's.
          assertEquals(
              new SelectionRange(at, characters.following(at)),
              word,
              () -> at + " in " + s.codePoints().boxed().toList());
        }
      }
    }
  }

  private static void assertBoundary(BreakIterator characters, String text, int at) {
    assertTrue(
        characters.isBoundary(at), () -> at + " in " + text.codePoints().boxed().toList());
  }

  private static WordBoundaries code(String text) {
    return new WordBoundaries.Code(text, "");
  }
}
