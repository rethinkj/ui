package com.rethinkj.ui;

import java.util.Arrays;

/**
 * A scope's fields as one text ({@link App#scopeText}): the text and, per field in tree order, its
 * row and ordinal, where it starts, how many lines come before it, and the field itself outside
 * the rows of a virtual list.
 */
final class ScopeIndex {
  private final String text;
  private final int size;
  private final int[] rows;
  private final int[] ordinals;
  private final int[] starts;
  private final int[] lines;
  private final El[] fields;

  private ScopeIndex(Builder builder) {
    text = builder.text.toString();
    size = builder.size;
    rows = builder.rows;
    ordinals = builder.ordinals;
    starts = builder.starts;
    lines = builder.lines;
    fields = builder.fields;
  }

  String text() {
    return text;
  }

  boolean isEmpty() {
    return size == 0;
  }

  El field(int i) {
    return fields[i];
  }

  int start(int i) {
    return starts[i];
  }

  int line(int i) {
    return lines[i];
  }

  private int end(int i) {
    return i + 1 < size ? starts[i + 1] - 1 : text.length();
  }

  /** The first field that ends at or after {@code offset}, else the last. */
  int fieldAt(int offset) {
    int lo = 0;
    int hi = size - 1;
    while (lo < hi) {
      int mid = (lo + hi) >>> 1;
      if (end(mid) < offset) {
        lo = mid + 1;
      } else {
        hi = mid;
      }
    }
    return lo;
  }

  /** {@code offset} as a position in field {@code i}, on a grapheme boundary. */
  ScopePosition position(int i, int offset) {
    String field = text.substring(starts[i], end(i));
    int local = Math.clamp((long) offset - starts[i], 0, field.length());
    return new ScopePosition(rows[i], ordinals[i], new Graphemes(field).snap(local));
  }

  /**
   * {@code position} as an index into the text, or where its field would sit if it is empty or
   * gone from its row.
   */
  int offset(ScopePosition position) {
    int i = slot(position.row(), position.field());
    if (i >= 0) {
      return starts[i] + Math.min(position.offset(), end(i) - starts[i]);
    }
    int at = ~i;
    return at < size ? starts[at] : text.length();
  }

  /** The field at {@code (row, ordinal)}, or -1. */
  int indexOf(int row, int ordinal) {
    int i = slot(row, ordinal);
    return i >= 0 ? i : -1;
  }

  /** The text of the field {@code position} is in, or null if it is not in the index. */
  String fieldText(ScopePosition position) {
    int i = indexOf(position.row(), position.field());
    return i < 0 ? null : text.substring(starts[i], end(i));
  }

  /** One row's range in the scope text. */
  record RowSpan(String text, int start, int end, int fields) {
    boolean contains(int from, int to) {
      return from >= start && from < to && to <= end;
    }

    /** Overlapping matches count. A match never extends into the next row. */
    int occurrencesBefore(String selected, int offset) {
      int count = 0;
      for (int i = text.indexOf(selected, start, end);
          i >= 0 && i < offset;
          i = text.indexOf(selected, i + 1, end)) {
        count++;
      }
      return count;
    }

    /** The start of the zero-based occurrence, or -1 if it no longer exists. */
    int occurrence(String selected, int ordinal) {
      int at = text.indexOf(selected, start, end);
      for (int n = 0; at >= 0 && n < ordinal; n++) {
        at = text.indexOf(selected, at + 1, end);
      }
      return at;
    }
  }

  /** The span of {@code row}, or null when it has no fields in the index. */
  RowSpan rowSpan(int row) {
    int first = slot(row, 0);
    if (first < 0) {
      first = ~first;
    }
    if (first >= size || rows[first] != row) {
      return null;
    }
    int after = slot(row + 1, 0);
    if (after < 0) {
      after = ~after;
    }
    return new RowSpan(text, starts[first], end(after - 1), after - first);
  }

  /** The field at {@code (row, ordinal)}, or {@code ~insertionPoint} if it is not in the index. */
  private int slot(int row, int ordinal) {
    int lo = 0;
    int hi = size - 1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      int cmp = rows[mid] != row ? Integer.compare(rows[mid], row) : ordinals[mid] - ordinal;
      if (cmp == 0) {
        return mid;
      }
      if (cmp < 0) {
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return ~lo;
  }

  /** Appends each field directly to the arrays the index searches. */
  static final class Builder {
    private final StringBuilder text = new StringBuilder();
    private int size;
    private int line;
    private int[] rows = new int[16];
    private int[] ordinals = new int[rows.length];
    private int[] starts = new int[rows.length];
    private int[] lines = new int[rows.length];
    private El[] fields = new El[rows.length];

    void add(int row, int ordinal, El field, String part) {
      if (size == rows.length) {
        int capacity = size + size / 2;
        rows = Arrays.copyOf(rows, capacity);
        ordinals = Arrays.copyOf(ordinals, capacity);
        starts = Arrays.copyOf(starts, capacity);
        lines = Arrays.copyOf(lines, capacity);
        fields = Arrays.copyOf(fields, capacity);
      }
      if (size > 0) {
        text.append('\n');
        line++;
      }
      rows[size] = row;
      ordinals[size] = ordinal;
      starts[size] = text.length();
      lines[size] = line;
      fields[size] = ScopePosition.inRows(row) ? null : field;
      size++;
      text.append(part);
      for (int i = part.indexOf('\n'); i >= 0; i = part.indexOf('\n', i + 1)) {
        line++;
      }
    }

    ScopeIndex build() {
      return new ScopeIndex(this);
    }
  }
}
