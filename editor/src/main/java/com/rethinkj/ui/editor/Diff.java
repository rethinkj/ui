package com.rethinkj.ui.editor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A line-by-line diff between two strings, with changed character ranges inside paired modified
 * lines: the data model of {@link DiffView}. The app supplies both texts; the framework holds no
 * version control state.
 *
 * <p>Lines are compared after normalizing line breaks ({@code \r\n}, {@code \r}, U+2028, U+2029) to
 * {@code \n}, matching how {@link CodeEditor} displays a string. An empty string has zero lines;
 * any non-empty string splits on {@code \n} keeping trailing empty lines so 0-based line indices
 * match the editor's lines.
 *
 * <p>Line alignment uses Myers' {@code O(ND)} algorithm bounded to edit distance {@link
 * #MAX_DISTANCE}. When the remaining middle between the common prefix and common suffix requires a
 * greater distance, it falls back to a single {@link Kind#MODIFIED} hunk covering that middle,
 * without changed words.
 *
 * @param oldLineCount number of lines in the original text (0 when empty)
 * @param newLineCount number of lines in the modified text (0 when empty)
 * @param hunks changed regions in ascending line order, separated by at least one unchanged line
 */
public record Diff(int oldLineCount, int newLineCount, List<Hunk> hunks) {

  /**
   * Maximum Myers edit distance (in lines) before falling back to a single {@link Kind#MODIFIED}
   * hunk for the remaining middle between the common prefix and common suffix.
   */
  public static final int MAX_DISTANCE = 2_000;

  /** Maximum Myers edit distance (in tokens) for intraline changes on a paired modified line. */
  private static final int MAX_LINE_DISTANCE = 256;

  public Diff {
    if (oldLineCount < 0 || newLineCount < 0) {
      throw new IllegalArgumentException(
          "line counts must be 0 or more, were " + oldLineCount + " and " + newLineCount);
    }
    hunks = List.copyOf(Objects.requireNonNull(hunks, "hunks"));
  }

  /** What changed in a {@link Hunk}. */
  public enum Kind {
    /** Lines added in the new text ({@code oldStart == oldEnd}). */
    ADDED,
    /** Lines removed from the old text ({@code newStart == newEnd}). */
    DELETED,
    /** Lines replaced between old and new text ({@code oldEnd > oldStart && newEnd > newStart}). */
    MODIFIED
  }

  /**
   * A non-empty changed character range {@code [from, to)} within a line (UTF-16 offsets).
   *
   * @param from start offset, 0 or more
   * @param to end offset, strictly greater than {@code from}
   */
  public record Span(int from, int to) {
    public Span {
      if (from < 0 || to <= from) {
        throw new IllegalArgumentException(
            "span must have 0 <= from < to, were " + from + " and " + to);
      }
    }
  }

  /**
   * Intraline changes for one paired line inside a {@link Kind#MODIFIED} hunk.
   *
   * @param oldLine 0-based line index in the original text
   * @param newLine 0-based line index in the modified text
   * @param oldSpans changed character ranges within {@code oldLine}
   * @param newSpans changed character ranges within {@code newLine}
   */
  public record LineChange(int oldLine, int newLine, List<Span> oldSpans, List<Span> newSpans) {
    public LineChange {
      if (oldLine < 0 || newLine < 0) {
        throw new IllegalArgumentException(
            "line indices must be 0 or more, were " + oldLine + " and " + newLine);
      }
      oldSpans = List.copyOf(Objects.requireNonNull(oldSpans, "oldSpans"));
      newSpans = List.copyOf(Objects.requireNonNull(newSpans, "newSpans"));
    }
  }

  /**
   * One contiguous changed region: lines {@code [oldStart, oldEnd)} in the original text correspond
   * to lines {@code [newStart, newEnd)} in the modified text.
   *
   * @param kind whether lines were added, deleted or modified
   * @param oldStart first old line (0-based, inclusive)
   * @param oldEnd end old line (0-based, exclusive)
   * @param newStart first new line (0-based, inclusive)
   * @param newEnd end new line (0-based, exclusive)
   * @param lineChanges intraline changes for paired lines in a {@link Kind#MODIFIED} hunk
   */
  public record Hunk(
      Kind kind, int oldStart, int oldEnd, int newStart, int newEnd, List<LineChange> lineChanges) {
    public Hunk {
      Objects.requireNonNull(kind, "kind");
      if (oldStart < 0 || oldEnd < oldStart || newStart < 0 || newEnd < newStart) {
        throw new IllegalArgumentException("invalid hunk ranges: old [" + oldStart + "," + oldEnd
            + "), new [" + newStart + "," + newEnd + ")");
      }
      lineChanges = List.copyOf(Objects.requireNonNull(lineChanges, "lineChanges"));
    }
  }

  /** Computes the line diff between {@code oldText} and {@code newText}. */
  public static Diff lines(String oldText, String newText) {
    Objects.requireNonNull(oldText, "oldText");
    Objects.requireNonNull(newText, "newText");
    String[] oldLines = splitLines(CodeEditor.displayed(oldText));
    String[] newLines = splitLines(CodeEditor.displayed(newText));
    return diffLines(oldLines, newLines);
  }

  /**
   * Computes {@link CodeEditor.Change} marks between {@code oldText} and {@code newText}, with
   * UTF-16 offsets in {@code newText} as {@link CodeEditor} displays it (normalized to {@code \n}
   * line feeds).
   */
  public static List<CodeEditor.Change> changes(String oldText, String newText) {
    Objects.requireNonNull(oldText, "oldText");
    Objects.requireNonNull(newText, "newText");
    String displayed = CodeEditor.displayed(newText);
    String[] oldLines = splitLines(CodeEditor.displayed(oldText));
    String[] newLines = splitLines(displayed);
    Diff diff = diffLines(oldLines, newLines);
    if (diff.hunks.isEmpty()) {
      return List.of();
    }
    return diff.changes(displayed, lineStarts(newLines));
  }

  /**
   * Converts this diff's hunks into {@link CodeEditor.Change} marks with UTF-16 offsets in {@code
   * newText} (normalized to {@code \n} line feeds as {@link CodeEditor} displays it).
   *
   * <p>Added and modified hunks span from their first line's start to the start of the line after
   * their last (or the text's end), so empty changed lines keep {@code to > from}. Deleted hunks
   * emit a point mark ({@code from == to}) at {@code newStart}, or at the text's end when lines
   * were removed after the last line.
   */
  public List<CodeEditor.Change> changes(String newText) {
    Objects.requireNonNull(newText, "newText");
    if (hunks.isEmpty()) {
      return List.of();
    }
    String displayed = CodeEditor.displayed(newText);
    return changes(displayed, lineStarts(splitLines(displayed)));
  }

  List<CodeEditor.Change> changes(String displayed, int[] starts) {
    if (hunks.isEmpty()) {
      return List.of();
    }
    int len = displayed.length();
    List<CodeEditor.Change> out = new ArrayList<>(hunks.size());
    for (Hunk h : hunks) {
      int from = lineOffset(starts, len, h.newStart());
      switch (h.kind()) {
        case ADDED ->
          out.add(new CodeEditor.Change(
              from, lineOffset(starts, len, h.newEnd()), CodeEditor.Change.Kind.ADDED));
        case MODIFIED ->
          out.add(new CodeEditor.Change(
              from, lineOffset(starts, len, h.newEnd()), CodeEditor.Change.Kind.MODIFIED));
        case DELETED -> out.add(new CodeEditor.Change(from, from, CodeEditor.Change.Kind.DELETED));
      }
    }
    return List.copyOf(out);
  }

  static String[] splitLines(String displayed) {
    return displayed.isEmpty() ? new String[0] : displayed.split("\n", -1);
  }

  /** Where each line starts in its normalized text, and one past the end after the last line. */
  static int[] lineStarts(String[] lines) {
    int[] starts = new int[lines.length + 1];
    for (int i = 0; i < lines.length; i++) {
      starts[i + 1] = starts[i] + lines[i].length() + 1;
    }
    return starts;
  }

  /** UTF-16 offset of {@code line} in a normalized text of {@code length}, clamped to the text. */
  static int lineOffset(int[] starts, int length, int line) {
    if (line <= 0) {
      return 0;
    }
    if (line >= starts.length - 1) {
      return length;
    }
    return Math.min(starts[line], length);
  }

  static Diff diffLines(String[] oldLines, String[] newLines) {
    int oldLen = oldLines.length;
    int newLen = newLines.length;
    int prefix = 0;
    while (prefix < oldLen && prefix < newLen && oldLines[prefix].equals(newLines[prefix])) {
      prefix++;
    }
    int oldEnd = oldLen;
    int newEnd = newLen;
    while (oldEnd > prefix
        && newEnd > prefix
        && oldLines[oldEnd - 1].equals(newLines[newEnd - 1])) {
      oldEnd--;
      newEnd--;
    }
    if (prefix == oldEnd && prefix == newEnd) {
      return new Diff(oldLen, newLen, List.of());
    }
    if (prefix == oldEnd) {
      return new Diff(
          oldLen, newLen, List.of(new Hunk(Kind.ADDED, prefix, prefix, prefix, newEnd, List.of())));
    }
    if (prefix == newEnd) {
      return new Diff(
          oldLen,
          newLen,
          List.of(new Hunk(Kind.DELETED, prefix, oldEnd, prefix, prefix, List.of())));
    }
    int n = oldEnd - prefix;
    int m = newEnd - prefix;
    Map<String, Integer> ids = HashMap.newHashMap(n + m);
    int[] oldIds = new int[n];
    for (int i = 0; i < n; i++) {
      oldIds[i] = ids.computeIfAbsent(oldLines[prefix + i], k -> ids.size());
    }
    int[] newIds = new int[m];
    for (int i = 0; i < m; i++) {
      newIds[i] = ids.computeIfAbsent(newLines[prefix + i], k -> ids.size());
    }
    var edits = Myers.diff(oldIds, newIds, MAX_DISTANCE);
    if (edits.isEmpty()) { // Both middles have lines, but they are too far apart to pair.
      Hunk middle = new Hunk(Kind.MODIFIED, prefix, oldEnd, prefix, newEnd, List.of());
      return new Diff(oldLen, newLen, List.of(middle));
    }
    List<Hunk> hunks = new ArrayList<>(edits.get().size());
    for (Myers.Edit edit : edits.get()) {
      hunks.add(hunk(
          oldLines,
          newLines,
          prefix + edit.oldFrom(),
          prefix + edit.oldTo(),
          prefix + edit.newFrom(),
          prefix + edit.newTo()));
    }
    return new Diff(oldLen, newLen, hunks);
  }

  private static Hunk hunk(
      String[] oldLines, String[] newLines, int oldStart, int oldEnd, int newStart, int newEnd) {
    if (oldStart == oldEnd) {
      return new Hunk(Kind.ADDED, oldStart, oldEnd, newStart, newEnd, List.of());
    }
    if (newStart == newEnd) {
      return new Hunk(Kind.DELETED, oldStart, oldEnd, newStart, newEnd, List.of());
    }
    int oldCount = oldEnd - oldStart;
    int newCount = newEnd - newStart;
    List<LineChange> changes = new ArrayList<>();
    if (oldCount == 1 && newCount == 1) {
      LineChange lc = intraline(oldStart, newStart, oldLines[oldStart], newLines[newStart]);
      if (lc != null) {
        changes.add(lc);
      }
    } else if ((long) oldCount * newCount <= 64) {
      pairLines(oldLines, newLines, oldStart, oldCount, newStart, newCount, changes);
    } else {
      int pairs = Math.min(oldCount, newCount);
      for (int i = 0; i < pairs; i++) {
        LineChange lc =
            intraline(oldStart + i, newStart + i, oldLines[oldStart + i], newLines[newStart + i]);
        if (lc != null) {
          changes.add(lc);
        }
      }
    }
    return new Hunk(Kind.MODIFIED, oldStart, oldEnd, newStart, newEnd, changes);
  }

  /** Minimum non-whitespace character similarity (0..1) required to emit intraline spans. */
  private static final double MIN_SIMILARITY = 0.35;

  /**
   * Monotonically pairs lines inside a small {@link Kind#MODIFIED} hunk by maximum intraline
   * similarity so an inserted or deleted line beside a modified line does not misalign pairs.
   */
  private static void pairLines(
      String[] oldLines,
      String[] newLines,
      int oldStart,
      int oldCount,
      int newStart,
      int newCount,
      List<LineChange> out) {
    LineChange[][] grid = new LineChange[oldCount][newCount];
    double[][] score = new double[oldCount][newCount];
    for (int i = 0; i < oldCount; i++) {
      for (int j = 0; j < newCount; j++) {
        LineChange lc =
            intraline(oldStart + i, newStart + j, oldLines[oldStart + i], newLines[newStart + j]);
        if (lc != null) {
          grid[i][j] = lc;
          score[i][j] = similarity(oldLines[oldStart + i], newLines[newStart + j], lc);
        }
      }
    }
    double[][] dp = new double[oldCount + 1][newCount + 1];
    for (int i = oldCount - 1; i >= 0; i--) {
      for (int j = newCount - 1; j >= 0; j--) {
        double best = Math.max(dp[i + 1][j], dp[i][j + 1]);
        if (grid[i][j] != null) {
          best = Math.max(best, score[i][j] + dp[i + 1][j + 1]);
        }
        dp[i][j] = best;
      }
    }
    int i = 0;
    int j = 0;
    while (i < oldCount && j < newCount) {
      if (grid[i][j] != null && dp[i][j] == score[i][j] + dp[i + 1][j + 1]) {
        out.add(grid[i][j]);
        i++;
        j++;
      } else if (dp[i + 1][j] >= dp[i][j + 1]) {
        i++;
      } else {
        j++;
      }
    }
  }

  private static double similarity(String oldText, String newText, LineChange lc) {
    int oldNonWs = nonWhitespaceCount(oldText);
    int newNonWs = nonWhitespaceCount(newText);
    int denom = Math.max(oldNonWs, newNonWs);
    if (denom == 0) {
      return 0;
    }
    int oldChanged = 0;
    for (Span s : lc.oldSpans()) {
      oldChanged += nonWhitespaceCount(oldText, s.from(), s.to());
    }
    int newChanged = 0;
    for (Span s : lc.newSpans()) {
      newChanged += nonWhitespaceCount(newText, s.from(), s.to());
    }
    int shared = Math.min(oldNonWs - oldChanged, newNonWs - newChanged);
    return (double) Math.max(0, shared) / denom;
  }

  private static int nonWhitespaceCount(String text) {
    return nonWhitespaceCount(text, 0, text.length());
  }

  private static int nonWhitespaceCount(String text, int from, int to) {
    int count = 0;
    for (int i = from; i < to; i++) {
      char c = text.charAt(i);
      // A surrogate pair counts once, as tokenize keeps it in one token.
      if (c != ' ' && c != '\t' && !Character.isLowSurrogate(c)) {
        count++;
      }
    }
    return count;
  }

  /**
   * Computes word/token-level intraline spans for two paired lines, returning null when the lines
   * are identical or share too little non-whitespace text to be meaningfully paired.
   */
  private static LineChange intraline(int oldLine, int newLine, String oldText, String newText) {
    if (oldText.equals(newText)) {
      return null;
    }
    int[] oldTok = tokenize(oldText);
    int[] newTok = tokenize(newText);
    int oldCount = oldTok.length / 2;
    int newCount = newTok.length / 2;
    int prefix = 0;
    while (prefix < oldCount
        && prefix < newCount
        && tokenEquals(oldText, oldTok, prefix, newText, newTok, prefix)) {
      prefix++;
    }
    int oldEnd = oldCount;
    int newEnd = newCount;
    while (oldEnd > prefix
        && newEnd > prefix
        && tokenEquals(oldText, oldTok, oldEnd - 1, newText, newTok, newEnd - 1)) {
      oldEnd--;
      newEnd--;
    }
    if (prefix == oldEnd && prefix == newEnd) {
      return null;
    }
    int n = oldEnd - prefix;
    int m = newEnd - prefix;
    List<Myers.Edit> edits;
    if (n == 0 || m == 0) {
      edits = List.of(new Myers.Edit(0, n, 0, m));
    } else {
      Map<String, Integer> ids = HashMap.newHashMap(n + m);
      int[] oldIds = new int[n];
      for (int i = 0; i < n; i++) {
        String tok = oldText.substring(oldTok[(prefix + i) * 2], oldTok[(prefix + i) * 2 + 1]);
        oldIds[i] = ids.computeIfAbsent(tok, k -> ids.size());
      }
      int[] newIds = new int[m];
      for (int i = 0; i < m; i++) {
        String tok = newText.substring(newTok[(prefix + i) * 2], newTok[(prefix + i) * 2 + 1]);
        newIds[i] = ids.computeIfAbsent(tok, k -> ids.size());
      }
      edits = Myers.diff(oldIds, newIds, MAX_LINE_DISTANCE)
          .orElseGet(() -> List.of(new Myers.Edit(0, n, 0, m)));
    }
    List<Span> oldSpans = new ArrayList<>(edits.size());
    List<Span> newSpans = new ArrayList<>(edits.size());
    for (Myers.Edit edit : edits) {
      int of = prefix + edit.oldFrom();
      int ot = prefix + edit.oldTo();
      int nf = prefix + edit.newFrom();
      int nt = prefix + edit.newTo();
      if (ot > of) {
        oldSpans.add(new Span(oldTok[of * 2], oldTok[(ot - 1) * 2 + 1]));
      }
      if (nt > nf) {
        newSpans.add(new Span(newTok[nf * 2], newTok[(nt - 1) * 2 + 1]));
      }
    }
    if (oldSpans.isEmpty() && newSpans.isEmpty()) {
      return null;
    }
    LineChange lc = new LineChange(oldLine, newLine, oldSpans, newSpans);
    if (similarity(oldText, newText, lc) < MIN_SIMILARITY) {
      return null;
    }
    return lc;
  }

  /**
   * Splits a line into alternating [from, to) token boundaries: word runs (letters, digits, '_'),
   * horizontal whitespace runs, and single punctuation characters.
   */
  private static int[] tokenize(String line) {
    int len = line.length();
    if (len == 0) {
      return new int[0];
    }
    int[] out = new int[Math.min(len * 2, 32)];
    int count = 0;
    int i = 0;
    while (i < len) {
      int start = i;
      char c = line.charAt(i);
      if (c == ' ' || c == '\t') {
        while (i < len && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
          i++;
        }
      } else if (Character.isLetterOrDigit(c) || c == '_') {
        while (i < len && (Character.isLetterOrDigit(line.charAt(i)) || line.charAt(i) == '_')) {
          i++;
        }
      } else {
        i += Character.charCount(line.codePointAt(i));
      }
      if (count + 2 > out.length) {
        out = Arrays.copyOf(out, out.length * 2);
      }
      out[count++] = start;
      out[count++] = i;
    }
    return Arrays.copyOf(out, count);
  }

  private static boolean tokenEquals(String a, int[] aTok, int ai, String b, int[] bTok, int bi) {
    int aStart = aTok[ai * 2];
    int aLen = aTok[ai * 2 + 1] - aStart;
    int bStart = bTok[bi * 2];
    int bLen = bTok[bi * 2 + 1] - bStart;
    return aLen == bLen && a.regionMatches(aStart, b, bStart, aLen);
  }
}
