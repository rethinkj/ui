package com.rethinkj.ui.sql;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.FieldState;
import com.rethinkj.ui.Highlighter;
import com.rethinkj.ui.Spans;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.testing.NeedsText;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * The tokens of {@link Sql}, line by line with the state the lines before left, without the native
 * libraries, and the brackets it marks, as a field that laid it out pairs them.
 */
class SqlTest {

  private static final Theme.Code C = new Theme.Code(1, 2, 3, 4, 5, 0, 0);
  private static final Sql SQL = new Sql(C);

  /** The tokens of the lines as "text:kind" with the kinds 1 to 5 of {@link #C}, line by line. */
  private static List<String> tokens(String... lines) {
    return tokens(SQL, lines);
  }

  private static List<String> tokens(Sql sql, String... lines) {
    List<String> out = new ArrayList<>();
    Object state = null;
    for (String line : lines) {
      Spans spans = new Spans(line.length());
      state = sql.line(line, state, spans);
      StringBuilder tokens = new StringBuilder();
      for (String range : spans.toString().split("\n")) {
        if (range.isEmpty()) {
          continue;
        }
        String[] parts = range.split(" ");
        String[] at = parts[1].split("-");
        tokens
            .append(tokens.isEmpty() ? "" : " ")
            .append(line, Integer.parseInt(at[0]), Integer.parseInt(at[1]))
            .append(':')
            .append(parts[2]);
      }
      out.add(tokens.toString());
    }
    return out;
  }

  @Test
  void keywordsNumbersAndOperators() {
    assertEquals(
        List.of("select:1 ,:5 1.5:3 ,:5 .5:3 ,:5 2e-3:3 from:1 (:5 =:5 ):5 ;:5"),
        tokens("select id, 1.5, .5, 2e-3 from t(a = b);"));
    assertEquals(
        List.of("SELECT:1 ,:5 Order:1 ::5 ::5"),
        tokens("SELECT selected, Order::text_x"),
        "words that only start like keywords are none");
  }

  @Test
  void mySqlHasBackticksHashCommentsAndBackslashEscapes() {
    Sql mysql = new Sql(C, Sql.Dialect.MYSQL);
    assertEquals(
        List.of("SELECT:1 FROM:1 # Kommentar:4"),
        tokens(mysql, "SELECT `select` FROM `order` # Kommentar"),
        "a keyword in backticks is none");
    assertEquals(
        List.of("select:1 'it\\'s':2 ,:5 \"a\\\"b\":2 ,:5 ;:5"),
        tokens(mysql, "select 'it\\'s', \"a\\\"b\", `a``b`;"),
        "the backslash escapes a quote, double quotes are strings, a doubled backtick is one");
    assertEquals(
        List.of("select:1 'a\\:2", "b':2 ,:5", ",:5 1:3"),
        tokens(mysql, "select 'a\\", "b', `c", "d`, 1"),
        "a string and an identifier in backticks go on across lines");
    assertEquals(
        List.of("/* a /* b */:4 select:1"),
        tokens(mysql, "/* a /* b */ select"),
        "block comments do not nest");
    assertEquals(
        List.of("select:1 #:5 from:1"),
        tokens("select `a` # from"),
        "PostgreSQL keeps # as an operator and has no backticks");
  }

  @Test
  void mySqlStartsALineCommentWithDoubleMinusOnlyBeforeASpaceOrTheEnd() {
    Sql mysql = new Sql(C, Sql.Dialect.MYSQL);
    assertEquals(List.of("SELECT:1 5:3 -:5 -:5 2:3"), tokens(mysql, "SELECT 5--2"));
    assertEquals(
        List.of("SELECT:1 5:3 -- 2:4", "--:4", "--\tb:4"),
        tokens(mysql, "SELECT 5 -- 2", "--", "x --\tb"));
    assertEquals(List.of("SELECT:1 5:3 --2:4"), tokens("SELECT 5--2"), "PostgreSQL takes -- alone");
  }

  @Test
  void stringsWithDoubledQuotesAndQuotedIdentifiers() {
    assertEquals(
        List.of("WHERE:1 =:5 'it''s':2 AND:1 =:5 '':2"),
        tokens("WHERE \"select\" = 'it''s' AND \"a\"\"b\" = ''"));
    assertEquals(
        List.of("'one:2", "two'':2", "three':2 ;:5"),
        tokens("'one", "two''", "three';"),
        "a string across lines");
  }

  @Test
  void escapeStringsTakeTheBackslashToo() {
    assertEquals(
        List.of("SELECT:1 E'It\\'s':2 ,:5 e'a\\\\':2 ,:5 e'b''c':2 ):5 AS:1"),
        tokens("SELECT E'It\\'s', e'a\\\\', e'b''c') AS x"));
    assertEquals(
        List.of("SELECT:1 'a\\':2 ,:5 'b':2"),
        tokens("SELECT 'a\\', E 'b'"),
        "a plain string and an E that a space parts from the quote take the backslash as itself");
    assertEquals(
        List.of("E'a:2", "it\\'s':2 ):5"),
        tokens("E'a", "it\\'s')"),
        "an escape string across lines");
    assertNotEquals(
        SQL.line("E'a", null, new Spans(3)),
        SQL.line("'a", null, new Spans(2)),
        "a state of its own");
    assertEquals(
        List.of("SELECT:1 'a\\'':2 ,:5 1:3"),
        tokens(new Sql(C, Sql.Dialect.MYSQL), "SELECT E'a\\'', 1"),
        "MySQL has no escape strings: E is a word and every string takes the backslash");
  }

  @Test
  void dollarQuotedStrings() {
    assertEquals(
        List.of("AS:1 $fn$ BEGIN 'x' $$:2", "  RETURN 1; -- no:2", "$fn$:2 LANGUAGE:1 ;:5"),
        tokens("AS $fn$ BEGIN 'x' $$", "  RETURN 1; -- no", "$fn$ LANGUAGE plpgsql;"));
    assertEquals(List.of("$$x$$:2 =:5 $1:3"), tokens("$$x$$ = $1"), "a parameter is a number");
  }

  @Test
  void commentsNestAndGoOnAcrossLines() {
    assertEquals(List.of("AS:1 -- x 'y':4"), tokens("AS -- x 'y'"));
    assertEquals(
        List.of("/* a /* b */:4", "c */:4 SELECT:1"), tokens("/* a /* b */", "c */ SELECT"));
    Object state = SQL.line("/* open", null, new Spans(7));
    assertEquals(state, SQL.line("still", state, new Spans(5)), "the same state, equal");
    assertNull(SQL.line("end */", state, new Spans(6)));
  }

  /** The pair at the caret in a field that has laid out and highlighted the text. */
  private static int[] matching(Highlighter highlighter, String text, int caret) {
    FieldState state = new FieldState();
    Supplier<El> field = () -> {
      El f = El.text(text).editable(value -> {}).multiline().fieldState(state);
      return highlighter == null ? f : f.highlight(highlighter, highlighter);
    };
    App<Object> app = new App<>(new Object(), model -> field.get());
    app.resize(400, 200, 1);
    app.frame();
    return field.get().matchingBracket(caret);
  }

  @Test
  void bracketsMatchAcrossNestingOutsideStringsAndComments() {
    NeedsText.assumeLoaded();
    String text = "f(a, (b), [c])";
    assertArrayEquals(new int[] {1, 13}, matching(SQL, text, 2), "after the caret's left");
    assertArrayEquals(new int[] {13, 1}, matching(SQL, text, 14), "before the caret");
    assertArrayEquals(new int[] {5, 7}, matching(SQL, text, 5), "the one after the caret");
    assertArrayEquals(new int[0], matching(SQL, text, 3));
    assertArrayEquals(new int[] {0}, matching(SQL, "(a", 0), "no partner");
    String quoted = "SELECT f(')')";
    assertArrayEquals(new int[] {8, 12}, matching(SQL, quoted, 9), "not the one in the string");
    assertArrayEquals(new int[0], matching(SQL, quoted, 11), "the one in the string pairs none");
    assertArrayEquals(new int[] {10, 8}, matching(null, quoted, 11), "without a highlighter: all");
    assertArrayEquals(new int[] {1, 8}, matching(SQL, "f(E'\\')')", 1), "past an escaped quote");
    String commented = "f(a -- )\n/* ( */ )";
    assertArrayEquals(new int[] {1, 17}, matching(SQL, commented, 2), "across comments");
    Sql mysql = new Sql(C, Sql.Dialect.MYSQL);
    assertArrayEquals(
        new int[] {1, 10}, matching(mysql, "f(`)` # )\n)", 2), "MySQL's identifiers, comments");
  }

  @Test
  void lineByLineAfterEachEditColorsAsOnePassOverTheWholeText() {
    String[] sources = {
      "SELECT 'a\nb''c' AS x",
      "SELECT $tag$a\nb$tag$ FROM x",
      "SELECT /* a\n/* b */\nc */ FROM x",
      "SELECT \"a\nb\" FROM x",
      "SELECT E'a\\\nb\\'c' AS x"
    };
    for (String source : sources) {
      for (int at = 0; at <= source.length(); at++) {
        for (String insert : new String[] {"'", "\"", "$t$", "/*", "*/", "\\", "E"}) {
          sameAsOnePass(source.substring(0, at) + insert + source.substring(at));
        }
        if (at < source.length() && source.charAt(at) != '\n') {
          sameAsOnePass(source.substring(0, at) + source.substring(at + 1));
        }
      }
    }
  }

  private static void sameAsOnePass(String source) {
    Spans whole = new Spans(source.length());
    Object wholeState = SQL.line(source, null, whole);
    int[] expected = colors(whole, source.length());
    int[] actual = new int[source.length()];
    Object state = null;
    int start = 0;
    for (String line : source.split("\n", -1)) {
      Spans spans = new Spans(line.length());
      state = SQL.line(line, state, spans);
      System.arraycopy(colors(spans, line.length()), 0, actual, start, line.length());
      start += line.length() + 1;
    }
    for (int i = 0; i < source.length(); i++) {
      if (source.charAt(i) == '\n') {
        expected[i] = 0;
      }
    }
    assertArrayEquals(expected, actual, source);
    assertEquals(wholeState, state, source);
  }

  /** The color of each character, from the text of {@link Spans#toString}. */
  private static int[] colors(Spans spans, int length) {
    int[] out = new int[length];
    for (String line : spans.toString().split("\n")) {
      if (line.isEmpty()) {
        continue;
      }
      String[] parts = line.split(" ");
      String[] range = parts[1].split("-");
      Arrays.fill(
          out,
          Integer.parseInt(range[0]),
          Integer.parseInt(range[1]),
          Integer.parseInt(parts[2], 16));
    }
    return out;
  }
}
