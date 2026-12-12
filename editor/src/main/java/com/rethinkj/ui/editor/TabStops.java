package com.rethinkj.ui.editor;

/** The editor's fixed-column tab stops, including the offset mapping for highlighted lines. */
final class TabStops {
  private TabStops() {}

  static int advance(int column, char c, int tabSize) {
    return c == '\t' ? column + (tabSize - column % tabSize) : column + 1;
  }

  static int columns(String text, int from, int to, int tabSize) {
    int column = 0;
    for (int i = from; i < to; i++) {
      column = advance(column, text.charAt(i), tabSize);
    }
    return column;
  }

  static String expand(String raw, int tabSize) {
    return raw.indexOf('\t') < 0 ? raw : expand(raw, tabSize, null);
  }

  private static String expand(String raw, int tabSize, int[] offsets) {
    StringBuilder text = new StringBuilder(raw.length() + 8);
    for (int i = 0; i < raw.length(); i++) {
      int column = text.length();
      if (offsets != null) {
        offsets[i] = column;
      }
      char c = raw.charAt(i);
      if (c == '\t') {
        text.repeat(' ', advance(column, c, tabSize) - column);
      } else {
        text.append(c);
      }
    }
    if (offsets != null) {
      offsets[raw.length()] = text.length();
    }
    return text.toString();
  }

  /** Maps highlights from the original line to the expanded text. */
  static final class Expanded {
    final String text;
    private final int[] offsets;

    Expanded(String raw, int tabSize) {
      offsets = raw.indexOf('\t') < 0 ? null : new int[raw.length() + 1];
      text = offsets == null ? raw : expand(raw, tabSize, offsets);
    }

    int map(int rawIndex) {
      return offsets == null ? rawIndex : offsets[Math.clamp(rawIndex, 0, offsets.length - 1)];
    }
  }
}
