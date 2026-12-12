package com.rethinkj.ui.editor;

import static com.rethinkj.ui.editor.LineIndex.endAt;
import static com.rethinkj.ui.editor.LineIndex.startAt;

/**
 * The line commands of {@link CodeEditor}, as edits of a text with line feeds: each replaces one
 * range, so that it is one step of the undo history, and says where the caret and the anchor go.
 * The lines a command acts on are the caret's, or those the selection touches; a selection that
 * ends at the start of a line leaves that line out, as editors do.
 */
final class LineEdits {

  private LineEdits() {}

  /** {@code from} to {@code to} of the text replaced by {@code text}; then the selection. */
  record Edit(int from, int to, String text, int caret, int anchor) {}

  /** Reverts one hunk in a single undo step, including the separator of inserted or removed lines. */
  static Edit revert(DiffText before, DiffText after, Diff.Hunk hunk) {
    String original = before.slice(hunk.oldStart(), hunk.oldEnd());
    int from = after.start(hunk.newStart());
    int to = from;
    if (hunk.kind() == Diff.Kind.MODIFIED) {
      to = after.end(hunk.newEnd() - 1);
    } else if (hunk.kind() == Diff.Kind.ADDED) {
      to = after.start(hunk.newEnd());
      if (hunk.newEnd() == after.count() && from > 0) {
        from--; // consume the preceding line feed at the end of the file
      }
    } else if (after.count() != 0) {
      original = hunk.newStart() < after.count() ? original + "\n" : "\n" + original;
    }
    return new Edit(from, to, original, from, from);
  }

  /** The selected lines, from the first line's start through the last line's content. */
  record Block(int from, int to) {}

  static Block block(String text, int caret, int anchor) {
    int from = Math.clamp(Math.min(caret, anchor), 0, text.length());
    int to = Math.clamp(Math.max(caret, anchor), 0, text.length());
    // The last selected character may be a line feed. The line after it is not selected.
    return new Block(startAt(text, from), endAt(text, Math.max(from, to - 1)));
  }

  /** A copy of the lines below them, selected as they were. */
  static Edit duplicate(String text, int caret, int anchor) {
    Block block = block(text, caret, anchor);
    String copy = "\n" + text.substring(block.from, block.to);
    int shift = copy.length();
    return new Edit(block.to, block.to, copy, caret + shift, anchor + shift);
  }

  /** The lines moved up ({@code -1}) or down ({@code 1}) past one line; null at the end. */
  static Edit move(String text, int caret, int anchor, int direction) {
    Block block = block(text, caret, anchor);
    String lines = text.substring(block.from, block.to);
    if (direction < 0) {
      if (block.from == 0) {
        return null;
      }
      int above = startAt(text, block.from - 1);
      String line = text.substring(above, block.from - 1);
      int shift = -(line.length() + 1);
      return new Edit(above, block.to, lines + "\n" + line, caret + shift, anchor + shift);
    }
    if (block.to == text.length()) {
      return null;
    }
    int below = endAt(text, block.to + 1);
    String line = text.substring(block.to + 1, below);
    int shift = line.length() + 1;
    return new Edit(block.from, below, line + "\n" + lines, caret + shift, anchor + shift);
  }

  /**
   * The lines deleted with their line feed; the caret on the line that takes their place, in its
   * column as far as that line reaches.
   */
  static Edit delete(String text, int caret, int anchor) {
    Block block = block(text, caret, anchor);
    int column = caret - startAt(text, caret);
    if (block.to < text.length()) { // the next line moves up into their place
      int next = endAt(text, block.to + 1) - (block.to + 1);
      int at = block.from + Math.min(column, next);
      return new Edit(block.from, block.to + 1, "", at, at);
    }
    if (block.from > 0) { // the last lines: the line feed before them goes, and the caret goes up
      int above = startAt(text, block.from - 1);
      int at = above + Math.min(column, block.from - 1 - above);
      return new Edit(block.from - 1, block.to, "", at, at);
    }
    return new Edit(0, block.to, "", 0, 0);
  }

  /**
   * The lines commented out with {@code prefix} and a space at the indent of the least indented
   * line that is not blank, or, when each line that is not blank is a comment, the prefix and a
   * space after it taken away. Blank lines stay as they are. Returns null when every line is
   * blank or the language has no line comment prefix.
   */
  static Edit comment(String text, int caret, int anchor, String prefix) {
    if (prefix == null) {
      return null;
    }
    Block block = block(text, caret, anchor);
    String[] lines = text.substring(block.from, block.to).split("\n", -1);
    int indent = Integer.MAX_VALUE;
    boolean uncomment = true;
    for (String line : lines) {
      int i = indent(line);
      if (i == line.length()) {
        continue; // blank
      }
      indent = Math.min(indent, i);
      uncomment &= line.startsWith(prefix, i);
    }
    if (indent == Integer.MAX_VALUE) {
      return null;
    }
    StringBuilder out = new StringBuilder();
    for (int n = 0; n < lines.length; n++) {
      String line = lines[n];
      int i = indent(line);
      if (n > 0) {
        out.append('\n');
      }
      if (i == line.length()) {
        out.append(line);
        continue;
      }

      // Each position already includes the edits above this line, as does out.length().
      int at = block.from + out.length() + (uncomment ? i : indent);
      int removed = 0;
      int added = 0;
      if (uncomment) {
        removed = prefix.length() + (line.startsWith(" ", i + prefix.length()) ? 1 : 0);
        out.append(line, 0, i).append(line, i + removed, line.length());
      } else {
        added = prefix.length() + 1;
        out.append(line, 0, indent).append(prefix).append(' ').append(line, indent, line.length());
      }
      caret = shifted(caret, at, removed, added);
      anchor = shifted(anchor, at, removed, added);
    }
    return new Edit(block.from, block.to, out.toString(), caret, anchor);
  }

  private static int shifted(int position, int at, int removed, int added) {
    return position < at ? position : position - Math.min(removed, position - at) + added;
  }

  private static int indent(String line) {
    int i = 0;
    while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
      i++;
    }
    return i;
  }
}
