package com.rethinkj.ui;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;
import java.util.function.IntToDoubleFunction;

/**
 * The heights of the rows of a {@link El#rows(int, RowHeights, java.util.function.IntFunction)
 * virtual list whose rows are as high as their content}: estimated until a row is built and laid
 * out, then as measured, kept from one build of the view to the next. The app keeps one per list
 * in its state, as it keeps the list's data, and passes it on every build.
 *
 * <p>The heights are in a Fenwick tree, so that where a row starts, which row is at a height and
 * how high all rows are together cost a logarithm of the number of rows; measuring a row costs as
 * much. A height measured at one width stays until the row is built again, at whatever width.
 *
 * <p>Without a key function, heights are kept by the row's index, and a change of the count keeps
 * those of the first rows: rows inserted, removed or moved anywhere but at the end leave the
 * heights at the indexes where they were, so that rows not built since have another row's height
 * and the offsets above the view are off by the difference until those rows are built again. Pass a
 * key function ({@link #RowHeights(IntToDoubleFunction, IntFunction)}) when rows can be inserted,
 * removed or reordered before the view: each measured height stays with its row's key, and the
 * list's scroll offset moves on the frame of the change so the row in view stays in place.
 *
 * <p>When a virtual list sits inside a {@link El#selectionScope selection scope} with a find bar,
 * {@link App#scopeText} reads every row, including rows that are not built. Pass a version function
 * ({@link #RowHeights(IntToDoubleFunction, IntFunction, IntFunction)}) returning a value that
 * changes (is not {@link Object#equals equal}) whenever anything the row shows as text changes:
 * core keeps each row's texts across builds while its key and version stay equal, instead of
 * building out-of-view rows on every build. A {@code MarkdownDocument} works for a row that only
 * shows one (each {@code next} returns a new object equal only to itself); a revision counter works
 * otherwise.
 */
public final class RowHeights {

  private final IntToDoubleFunction estimate;
  private final IntFunction<?> key;
  private final ScopeRows scopeRows;
  private int count;
  private double[] heights = new double[0];
  private double[] tree = new double[1]; // tree[i] holds a range of heights ending at row i - 1
  private int measuredFrom; // changed rows [measuredFrom, measuredTo) since the last unkeyed resize
  private int measuredTo;
  private Object[] keys = new Object[0]; // only used when key != null
  private int version;
  private int previousCount;
  private double[] previousTree;
  private int[] movedTo; // movedTo[oldRow] = newRow, or -1 when oldRow was removed

  /**
   * @param estimate the height of the row with this index, in logical pixels above 0, until it is
   *     built: from the length of its text, say
   */
  public RowHeights(IntToDoubleFunction estimate) {
    this.estimate = Objects.requireNonNull(estimate, "estimate");
    this.key = null;
    this.scopeRows = null;
  }

  /**
   * Keeps measured heights by each row's key rather than its index, and adjusts the list's scroll
   * offset when rows are inserted, removed or reordered so what is in view stays in place.
   *
   * @param estimate the height of the row with this index, in logical pixels above 0, until it is
   *     built: from the length of its text, say
   * @param key a unique, stable key identifying the row with this index, such as a message id;
   *     must not return {@code null}
   */
  public RowHeights(IntToDoubleFunction estimate, IntFunction<?> key) {
    this.estimate = Objects.requireNonNull(estimate, "estimate");
    this.key = Objects.requireNonNull(key, "key");
    this.scopeRows = null;
  }

  /**
   * Keeps measured heights by each row's key as {@link #RowHeights(IntToDoubleFunction,
   * IntFunction)} does, and also keeps the text of rows that are not built across view builds while
   * their version stays equal, so finding across a {@link El#selectionScope selection scope} does
   * not rebuild unchanged out-of-view rows on every build.
   *
   * @param estimate the height of the row with this index, in logical pixels above 0, until it is
   *     built: from the length of its text, say
   * @param key a unique, stable key identifying the row with this index, such as a message id;
   *     must not return {@code null}
   * @param version a value for the row with this index that changes (is not {@link Object#equals
   *     equal}) whenever anything the row shows as text changes: a {@code MarkdownDocument} for a
   *     row that only shows one, or a revision counter the app increments otherwise
   */
  public RowHeights(IntToDoubleFunction estimate, IntFunction<?> key, IntFunction<?> version) {
    this.estimate = Objects.requireNonNull(estimate, "estimate");
    this.key = Objects.requireNonNull(key, "key");
    this.scopeRows = new ScopeRows(Objects.requireNonNull(version, "version"));
  }

  /** As many rows as the list has; keeps the heights of the rows that stay. */
  void count(int rows) {
    if (key == null) {
      if (rows == count) {
        return;
      }
      if (count == 0) {
        double[] kept = new double[rows];
        for (int i = 0; i < rows; i++) {
          kept[i] = estimated(i);
        }
        heights = kept;
        tree = buildTree(heights, rows);
      } else {
        resize(rows);
      }
      count = rows;
      measuredFrom = rows;
      measuredTo = 0;
      return;
    }
    boolean same = rows == count;
    for (int i = 0; same && i < rows; i++) { // without allocating on the builds that change nothing
      same = keys[i].equals(key.apply(i));
    }
    if (same) {
      return;
    }
    Object[] nextKeys = new Object[rows];
    for (int i = 0; i < rows; i++) {
      nextKeys[i] = key.apply(i);
      if (nextKeys[i] == null) {
        throw new IllegalStateException(
            "The key function of RowHeights returned null for row " + i);
      }
    }
    int offset = retainedOffset(nextKeys);
    Map<Object, Integer> oldIndex = null;
    if (offset < 0) {
      oldIndex = HashMap.newHashMap(count);
      for (int i = 0; i < count; i++) {
        oldIndex.putIfAbsent(keys[i], i);
      }
    }
    double[] kept = new double[rows];
    int[] nextMovedTo = new int[count];
    Arrays.fill(nextMovedTo, -1);
    for (int i = 0; i < rows; i++) {
      int old = oldIndex == null ? i - offset : oldIndex.getOrDefault(nextKeys[i], -1);
      if (old >= 0 && old < count) {
        kept[i] = heights[old];
        if (nextMovedTo[old] < 0) {
          nextMovedTo[old] = i;
        }
      } else {
        kept[i] = estimated(i);
      }
    }
    if (scopeRows != null) {
      scopeRows.dropRemoved(keys, nextMovedTo);
    }
    previousCount = count;
    previousTree = tree;
    movedTo = nextMovedTo;
    heights = kept;
    keys = nextKeys;
    count = rows;
    tree = buildTree(heights, rows);
    version++;
  }

  /** Where all the old keys start after an append or prepend, or -1 for any other change. */
  private int retainedOffset(Object[] nextKeys) {
    int added = nextKeys.length - count;
    if (added <= 0) {
      return -1;
    }
    if (Arrays.equals(keys, 0, count, nextKeys, 0, count)) {
      return 0;
    }
    return Arrays.equals(keys, 0, count, nextKeys, added, nextKeys.length) ? added : -1;
  }

  private double estimated(int row) {
    return Math.max(estimate.applyAsDouble(row), 1);
  }

  private void resize(int rows) {
    int capacity = heights.length;
    if (rows > capacity) {
      capacity = Math.clamp(capacity + capacity / 10L, rows, Integer.MAX_VALUE - 1);
    } else if (rows <= capacity / 2) {
      capacity = rows;
    }
    double[] kept = capacity == heights.length ? heights : Arrays.copyOf(heights, capacity);
    for (int i = count; i < rows; i++) {
      kept[i] = estimated(i);
    }
    heights = kept; // release the old heights before allocating a larger tree
    if (tree.length != capacity + 1) {
      tree = Arrays.copyOf(tree, capacity + 1);
    }
    // Adding measurement deltas can round differently than a fresh sum at a row boundary.
    // Rebuild the measured range and its ancestors, then extend the tree with the new rows.
    int retained = Math.min(count, rows);
    for (int i = measuredFrom + 1; i > 0 && i <= retained; i += i < measuredTo ? 1 : i & -i) {
      sumRange(tree, heights, i);
    }
    for (int i = count + 1; i <= rows; i++) {
      sumRange(tree, heights, i);
    }
  }

  private static double[] buildTree(double[] heights, int rows) {
    double[] built = new double[rows + 1];
    for (int i = 1; i <= rows; i++) { // the tree in one pass
      built[i] += heights[i - 1];
      int step = i & -i;
      if (step <= rows - i) {
        built[i + step] += built[i];
      }
    }
    return built;
  }

  private static void sumRange(double[] tree, double[] heights, int i) {
    // Sum the earlier ranges from left to right as buildTree does. For 8 they end at 4, 6 and 7.
    double sum = 0;
    for (int step = (i & -i) >>> 1; step > 0; step >>= 1) {
      sum += tree[i - step];
    }
    tree[i] = sum + heights[i - 1];
  }

  /** Incremented each time {@link #count} updates the keyed rows, so a scroll offset moves once. */
  int version() {
    return version;
  }

  /**
   * Translates a scroll offset from before the last keyed change to the new rows so the row at
   * {@code oldY} stays in place, or the next surviving row starts at the top if it was removed.
   */
  double moved(double oldY) {
    if (previousTree == null || previousCount == 0 || count == 0) {
      return oldY;
    }
    int oldRow = at(previousTree, previousCount, oldY);
    if (oldRow >= previousCount) {
      return oldY;
    }
    int target = movedTo[oldRow];
    if (target >= 0) {
      double within = Math.max(0, oldY - top(previousTree, previousCount, oldRow));
      return top(target) + within;
    }
    for (int i = oldRow + 1; i < previousCount; i++) {
      if (movedTo[i] >= 0) {
        return top(movedTo[i]);
      }
    }
    return oldY;
  }

  /** The key of a row, or null without a key function or outside the rows. */
  Object key(int row) {
    return key == null || row < 0 || row >= count ? null : keys[row];
  }

  /** Selection data for this view, or null for a list without a row version. */
  ScopeRows.Snapshot scopeRows() {
    return scopeRows == null ? null : scopeRows.snapshot(keys);
  }

  /** The index of the row with this key, or -1. */
  int indexOf(Object rowKey) {
    for (int i = 0; key != null && i < count; i++) {
      if (keys[i].equals(rowKey)) {
        return i;
      }
    }
    return -1;
  }

  /** The number of rows. */
  public int count() {
    return count;
  }

  /** The height of a row: as measured, or as estimated before. */
  public double height(int row) {
    if (row >= count) {
      throw new ArrayIndexOutOfBoundsException(row);
    }
    return heights[row];
  }

  /**
   * Sets a row's height as layout measured it.
   *
   * @return how much higher it is than before, negative when lower
   */
  double measured(int row, double height) {
    double delta = height - height(row);
    if (delta != 0) {
      heights[row] = height;
      if (key == null) {
        measuredFrom = Math.min(measuredFrom, row);
        measuredTo = Math.max(measuredTo, row + 1);
      }
      for (int i = row + 1; i > 0 && i <= count; i += i & -i) {
        tree[i] += delta;
      }
    }
    return delta;
  }

  /** Where a row starts below the first: the heights of the rows before it together. */
  public double top(int row) {
    return top(tree, count, row);
  }

  private static double top(double[] tree, int count, int row) {
    double sum = 0;
    for (int i = Math.clamp(row, 0, count); i > 0; i -= i & -i) {
      sum += tree[i];
    }
    return sum;
  }

  /** The heights of all rows together. */
  public double total() {
    return top(count);
  }

  /**
   * The row at this distance below the start of the first: the last one that starts at it or
   * above it, from 0 to the number of rows, which is past the last.
   */
  public int at(double y) {
    return at(tree, count, y);
  }

  private static int at(double[] tree, int count, double y) {
    if (y < 0) {
      return 0;
    }
    int row = 0;
    double left = y;
    for (int step = Integer.highestOneBit(Math.max(count, 1)); step > 0; step >>= 1) {
      int next = row + step;
      if (next <= count && tree[next] <= left) {
        row = next;
        left -= tree[next];
      }
    }
    // The descent subtracts where top adds: at a row's top, rounding can land on its neighbor.
    if (row > 0 && top(tree, count, row) > y) {
      row--;
    } else if (row < count && top(tree, count, row + 1) <= y) {
      row++;
    }
    return Math.min(row, count);
  }
}
