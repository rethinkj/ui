package com.rethinkj.ui.kit;

import com.rethinkj.ui.kit.DataGrid.Range;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/**
 * A selection in row order. Copying, editing and summaries can check their limits and then
 * visit the cells using the same ordering, even after sorting has split a selection into
 * thousands of ranges.
 */
final class GridRanges {
  private final Range[] starts;
  private final BitSet columns;

  GridRanges(List<Range> ranges, int columnCount) {
    starts = sorted(ranges);
    columns = new BitSet(columnCount);
    for (Range range : starts) {
      if (range.left() < columnCount) {
        columns.set(range.left(), (int) Math.min(range.right() + 1L, columnCount));
      }
    }
  }

  private static Range[] sorted(List<Range> ranges) {
    Range[] starts = ranges.toArray(Range[]::new);
    Arrays.sort(starts, Comparator.comparingInt(Range::top));
    return starts;
  }

  /** The size of a copy, including the empty fields between selected cells. */
  long cellCount() {
    return spans().count() * columns.cardinality();
  }

  int nextColumn(int from) {
    return columns.nextSetBit(from);
  }

  static Spans spans(List<Range> ranges) {
    return new Spans(sorted(ranges));
  }

  Spans spans() {
    return new Spans(starts);
  }

  /** Walks contiguous spans of selected rows without visiting individual rows. */
  static final class Spans {
    private final Range[] ranges;
    private int index;
    private int top;
    private int bottom;

    private Spans(Range[] ranges) {
      this.ranges = ranges;
    }

    boolean next() {
      if (index == ranges.length) {
        return false;
      }
      Range first = ranges[index++];
      top = first.top();
      bottom = first.bottom();
      while (index < ranges.length && ranges[index].top() <= bottom + 1L) {
        bottom = Math.max(bottom, ranges[index++].bottom());
      }
      return true;
    }

    int top() {
      return top;
    }

    int bottom() {
      return bottom;
    }

    long count() {
      long rows = 0;
      while (next()) {
        rows += bottom - top + 1L;
      }
      return rows;
    }
  }

  Cursor cursor() {
    return new Cursor();
  }

  /**
   * Visits each selected row once. A range enters and leaves once, and counts keep a column
   * selected until its last overlap ends. Only a caller that needs the cells pays for this sweep.
   */
  final class Cursor {
    private final Range[] ends = starts.clone();
    private final int[] coverage = new int[columns.length()];
    private int started;
    private int ended;
    private int row = -1;

    private Cursor() {
      Arrays.sort(ends, Comparator.comparingInt(Range::bottom));
    }

    /** The next selected row, skipping gaps, or -1 at the end. */
    int nextRow() {
      if (row == Integer.MAX_VALUE) {
        return -1;
      }
      row++;
      while (ended < started && ends[ended].bottom() < row) {
        change(ends[ended++], -1);
      }
      if (started == ended) {
        if (started == starts.length) {
          return -1;
        }
        row = starts[started].top();
      }
      while (started < starts.length && starts[started].top() == row) {
        change(starts[started++], 1);
      }
      return row;
    }

    private void change(Range range, int by) {
      int last = Math.min(range.right(), coverage.length - 1);
      for (int c = range.left(); c <= last; c++) {
        coverage[c] += by;
      }
    }

    /** Whether the cell in this column of the current row is selected. */
    boolean contains(int column) {
      return coverage[column] > 0;
    }
  }
}
