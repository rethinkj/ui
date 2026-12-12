package com.rethinkj.ui.kit;

import com.rethinkj.ui.kit.DataGrid.Range;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Walks selected rows in order. A sort can split a rectangle into thousands of ranges. Each
 * enters and leaves once, and counts keep a column selected until the last overlap ends.
 */
final class GridRanges {
  private final Range[] starts;
  private final Range[] ends;
  private final int[] coverage;
  private int started;
  private int ended;
  private int row = -1;

  GridRanges(List<Range> ranges, int columns) {
    starts = ranges.toArray(Range[]::new);
    ends = starts.clone();
    Arrays.sort(starts, Comparator.comparingInt(Range::top));
    Arrays.sort(ends, Comparator.comparingInt(Range::bottom));
    coverage = new int[columns];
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
