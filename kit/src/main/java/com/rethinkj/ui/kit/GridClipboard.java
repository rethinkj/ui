package com.rethinkj.ui.kit;

import com.rethinkj.ui.kit.DataGrid.Build;
import com.rethinkj.ui.kit.DataGrid.Column;
import com.rethinkj.ui.kit.DataGrid.Copy;
import com.rethinkj.ui.kit.DataGrid.Range;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/** The grid's tab-separated clipboard format and synchronous copy limits. */
final class GridClipboard {
  private GridClipboard() {}

  static void copy(Build b, boolean headers) {
    List<Range> ranges = new ArrayList<>();
    for (Range range : b.sel.ranges()) { // without the row to append, which has no cells
      if (range.top() < b.rowCount) {
        ranges.add(new Range(
            range.top(), range.left(), Math.min(range.bottom(), b.rowCount - 1), range.right()));
      }
    }
    if (ranges.isEmpty()) {
      return;
    }
    GridRanges selection = new GridRanges(ranges, b.columns.size());
    long cells = selection.cellCount();
    if (cells > b.o.copyLimit || unloaded(b, selection)) {
      if (b.o.onLargeCopy != null) {
        b.o.onLargeCopy.accept(new Copy(ranges, headers, cells), b.o.copyLimit);
      }
      return;
    }
    b.o.clipboard.write(
        encode(b.columns, selection, headers, b.o.nullText, b.o.tree == null ? null : b::pending));
  }

  private static boolean unloaded(Build b, GridRanges selection) {
    if (b.o.loaded == null) {
      return false;
    }
    GridRanges.Spans spans = selection.spans();
    while (spans.next()) {
      for (int row = spans.top(); row <= spans.bottom(); row++) {
        if (!b.pending(row) && !b.o.loaded.test(row)) {
          return true;
        }
      }
    }
    return false;
  }

  static String encode(
      List<Column> columns,
      GridRanges selection,
      boolean headers,
      String nullText,
      IntPredicate skip) {
    GridRanges.Cursor selected = selection.cursor();
    int firstColumn = selection.nextColumn(0);
    StringBuilder out = new StringBuilder();
    if (headers) {
      for (int c = firstColumn; c >= 0; c = selection.nextColumn(c + 1)) {
        field(out, c == firstColumn, columns.get(c).title());
      }
    }
    boolean first = !headers; // an empty first line still ends in a line feed
    int lastLine = out.length();
    for (int r = selected.nextRow(); r >= 0; r = selected.nextRow()) {
      if (!first) {
        out.append('\n');
      }
      first = false;
      lastLine = out.length();
      boolean skipped = skip != null && skip.test(r);
      for (int c = firstColumn; c >= 0; c = selection.nextColumn(c + 1)) {
        String value = null;
        if (!skipped && selected.contains(c)) {
          value = columns.get(c).cell().apply(r);
          value = value == null ? nullText : value;
        }
        field(out, c == firstColumn, value == null ? "" : value);
      }
    }
    if (out.length() == lastLine && firstColumn >= 0 && selection.nextColumn(firstColumn + 1) < 0) {
      out.append("\"\""); // a last line of one empty field, which would read as no line
    }
    return out.toString();
  }

  private static void field(StringBuilder out, boolean first, String value) {
    if (!first) {
      out.append('\t');
    }
    if (value.indexOf('\t') < 0
        && value.indexOf('\n') < 0
        && value.indexOf('\r') < 0
        && value.indexOf('"') < 0) {
      out.append(value);
    } else {
      out.append('"').append(value.replace("\"", "\"\"")).append('"');
    }
  }

  /** A paste over the limit is rejected in full, even if its first fields would fit. */
  static List<List<String>> parse(String text, long limit) {
    List<List<String>> rows = new ArrayList<>();
    if (text.isEmpty()) {
      return rows;
    }
    List<String> fields = new ArrayList<>();
    int start = 0;
    while (true) {
      if (limit <= 0) {
        return List.of();
      }
      limit--;
      int after = afterQuote(text, start);
      int end = after;
      while (end < text.length() && !separator(text.charAt(end))) {
        end++;
      }
      String value = text.substring(after, end);
      if (after > start) {
        String quoted = text.substring(start + 1, after - 1).replace("\"\"", "\"");
        value = value.isEmpty() ? quoted : quoted + value;
      }
      fields.add(value);
      if (end == text.length()) {
        rows.add(fields);
        return rows;
      }
      char separator = text.charAt(end);
      start = end + 1;
      if (separator == '\t') {
        continue;
      }
      rows.add(fields);
      if (separator == '\r' && start < text.length() && text.charAt(start) == '\n') {
        start++;
      }
      if (start == text.length()) {
        return rows;
      }
      fields = new ArrayList<>();
    }
  }

  private static boolean separator(char ch) {
    return ch == '\t' || ch == '\r' || ch == '\n';
  }

  /** An unmatched opening quote is ordinary text. A doubled quote stays inside the field. */
  private static int afterQuote(String text, int start) {
    if (start < text.length() && text.charAt(start) == '"') {
      int quote = text.indexOf('"', start + 1);
      while (quote >= 0) {
        if (quote + 1 == text.length() || text.charAt(quote + 1) != '"') {
          return quote + 1;
        }
        quote = text.indexOf('"', quote + 2);
      }
    }
    return start;
  }
}
