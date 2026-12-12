package com.rethinkj.ui.diagram;

import com.rethinkj.ui.diagram.Canvas.Node;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Spatial index for routing. Cells are about as large as a node. Large nodes and the one
 * being dragged are checked on every query so a drag never needs to rebuild the grid.
 */
final class NodeIndex {
  // The cells a node or a run may cover before it is checked against everything instead.
  private static final int MOST = 64;
  // The most cells a dense 2D array may have before falling back to the open-addressed table.
  private static final int MAX_DENSE = 16_384;
  private static final int[] EMPTY = {};

  final double[] left;
  final double[] top;
  final double[] right;
  final double[] bottom;
  private final int movedIndex;
  private final double invCell;
  private final Grid grid;
  private final int[] unfiled;
  private final int[] seen;
  private int visit;
  private int[] found = new int[16];

  NodeIndex(List<Node> nodes, int movedIndex) {
    this.movedIndex = movedIndex;
    int n = nodes.size();
    left = new double[n];
    right = new double[n];
    top = new double[n];
    bottom = new double[n];
    seen = new int[n];
    double extent = 0;
    for (int i = 0; i < n; i++) {
      Node node = nodes.get(i);
      setBounds(i, node);
      extent += Math.max(node.width(), node.height());
    }
    invCell = n == 0 ? 1 : 1 / Math.max(1, extent / n);
    Coverage coverage = new Coverage(n);
    unfiled = coverage.unfiled();
    grid = coverage.cellCount() <= MAX_DENSE ? new Dense(coverage) : new Sparse(coverage);
  }

  private void setBounds(int i, Node node) {
    left[i] = node.x();
    top[i] = node.y();
    right[i] = node.x() + node.width();
    bottom[i] = node.y() + node.height();
  }

  void updateMoved(Node node) {
    setBounds(movedIndex, node);
  }

  int size() {
    return left.length;
  }

  /** Cell ranges used only while building the grid. */
  private final class Coverage {
    final int[] firstX;
    final int[] lastX;
    final int[] firstY;
    final int[] lastY;
    final boolean[] skip;
    int minX = Integer.MAX_VALUE;
    int maxX = Integer.MIN_VALUE;
    int minY = Integer.MAX_VALUE;
    int maxY = Integer.MIN_VALUE;
    int skipped;

    Coverage(int n) {
      firstX = new int[n];
      lastX = new int[n];
      firstY = new int[n];
      lastY = new int[n];
      skip = new boolean[n];
      for (int i = 0; i < n; i++) {
        double x0 = cell(left[i]);
        double x1 = cell(right[i]);
        double y0 = cell(top[i]);
        double y1 = cell(bottom[i]);
        if (i == movedIndex || !filed(x0, x1, y0, y1, MOST)) {
          skip[i] = true;
          skipped++;
          continue;
        }
        firstX[i] = (int) x0;
        lastX[i] = (int) x1;
        firstY[i] = (int) y0;
        lastY[i] = (int) y1;
        minX = Math.min(minX, firstX[i]);
        maxX = Math.max(maxX, lastX[i]);
        minY = Math.min(minY, firstY[i]);
        maxY = Math.max(maxY, lastY[i]);
      }
      if (skipped == n) {
        minX = 0;
        maxX = -1;
        minY = 0;
        maxY = -1;
      }
    }

    long cellCount() {
      return ((long) maxX - minX + 1) * ((long) maxY - minY + 1);
    }

    int[] unfiled() {
      if (skipped == 0) return EMPTY;
      int[] result = new int[skipped];
      int next = 0;
      for (int i = 0; i < skip.length; i++) {
        if (skip[i]) result[next++] = i;
      }
      return result;
    }
  }

  private interface Grid {
    int occupied();

    int collect(int x0, int x1, int y0, int y1, int n);
  }

  /** A flat grid for nearby nodes, with a compact array of node indices in each occupied cell. */
  private final class Dense implements Grid {
    private final int minX;
    private final int minY;
    private final int maxX;
    private final int maxY;
    private final int width;
    private final int[][] cells;
    private final int occupied;

    Dense(Coverage coverage) {
      minX = coverage.minX;
      minY = coverage.minY;
      maxX = coverage.maxX;
      maxY = coverage.maxY;
      width = maxX - minX + 1;
      cells = new int[(int) coverage.cellCount()][];
      int[] counts = new int[cells.length];
      // Count first, then fill the exact-sized cell arrays in node order.
      file(coverage, counts, false);
      int used = 0;
      for (int i = 0; i < counts.length; i++) {
        if (counts[i] > 0) {
          cells[i] = new int[counts[i]];
          counts[i] = 0;
          used++;
        }
      }
      occupied = used;
      file(coverage, counts, true);
    }

    private void file(Coverage coverage, int[] counts, boolean fill) {
      for (int i = 0; i < size(); i++) {
        if (coverage.skip[i]) continue;
        for (int y = coverage.firstY[i]; y <= coverage.lastY[i]; y++) {
          int row = (y - minY) * width - minX;
          for (int x = coverage.firstX[i]; x <= coverage.lastX[i]; x++) {
            int slot = row + x;
            if (fill) cells[slot][counts[slot]] = i;
            counts[slot]++;
          }
        }
      }
    }

    @Override
    public int occupied() {
      return occupied;
    }

    @Override
    public int collect(int x0, int x1, int y0, int y1, int n) {
      int start = Math.max(x0, minX);
      int end = Math.min(x1, maxX);
      int lastRow = Math.min(y1, maxY);
      for (int y = Math.max(y0, minY); y <= lastRow; y++) {
        int row = (y - minY) * width - minX;
        for (int x = start; x <= end; x++) {
          n = add(n, cells[row + x]);
        }
      }
      return n;
    }
  }

  /** An open-addressed table for widely separated nodes. Queries do not box cell keys. */
  private final class Sparse implements Grid {
    private final long[] keys;
    private final int[][] cells;
    private final int occupied;

    Sparse(Coverage coverage) {
      Map<Long, List<Integer>> filed = new HashMap<>();
      for (int i = 0; i < size(); i++) {
        if (coverage.skip[i]) continue;
        for (int x = coverage.firstX[i]; x <= coverage.lastX[i]; x++) {
          for (int y = coverage.firstY[i]; y <= coverage.lastY[i]; y++) {
            filed.computeIfAbsent(key(x, y), ignored -> new ArrayList<>()).add(i);
          }
        }
      }
      occupied = filed.size();
      int capacity = Integer.highestOneBit(Math.max(1, occupied) * 2) * 2;
      keys = new long[capacity];
      cells = new int[capacity][];
      for (Map.Entry<Long, List<Integer>> entry : filed.entrySet()) {
        int slot = slot(entry.getKey());
        keys[slot] = entry.getKey();
        List<Integer> indices = entry.getValue();
        int[] in = new int[indices.size()];
        for (int k = 0; k < in.length; k++) in[k] = indices.get(k);
        cells[slot] = in;
      }
    }

    @Override
    public int occupied() {
      return occupied;
    }

    @Override
    public int collect(int x0, int x1, int y0, int y1, int n) {
      for (int x = x0; x <= x1; x++) {
        for (int y = y0; y <= y1; y++) {
          n = add(n, cells[slot(key(x, y))]);
        }
      }
      return n;
    }

    private int slot(long key) {
      int slot = (int) (key ^ (key >>> 32)) & (cells.length - 1);
      while (cells[slot] != null && keys[slot] != key) {
        slot = (slot + 1) & (cells.length - 1);
      }
      return slot;
    }

    private static long key(long x, long y) {
      // Multiply by an odd constant (a bijection on long) so that slot() spreads x and y across
      // the table instead of collapsing them to x ^ y.
      return ((x << 32) ^ (y & 0xFFFFFFFFL)) * 0x9E3779B97F4A7C15L;
    }
  }

  /** Collects nearby nodes once each. Read them with {@link #candidate} before the next query. */
  int candidates(double minX, double maxX, double minY, double maxY) {
    return collect(cell(minX), cell(maxX), cell(minY), cell(maxY));
  }

  int candidate(int index) {
    return found[index];
  }

  private int collect(double x0, double x1, double y0, double y1) {
    if (!filed(x0, x1, y0, y1, Math.max(MOST, grid.occupied()))) {
      return all();
    }
    if (++visit == 0) {
      Arrays.fill(seen, 0);
      visit++;
    }
    int n = 0;
    for (int i : unfiled) n = add(n, i);
    return grid.collect((int) x0, (int) x1, (int) y0, (int) y1, n);
  }

  private int all() {
    if (found.length < size()) found = new int[size()];
    for (int i = 0; i < size(); i++) found[i] = i;
    return size();
  }

  private int add(int n, int[] in) {
    if (in != null) {
      for (int i : in) {
        if (seen[i] != visit) {
          seen[i] = visit;
          n = add(n, i);
        }
      }
    }
    return n;
  }

  private int add(int n, int i) {
    if (n == found.length) found = Arrays.copyOf(found, n * 2);
    found[n] = i;
    return n + 1;
  }

  /** A sorted strip for repeated checks along a vertical leg, including the moving node. */
  int[] verticalStrip(double at, double stub) {
    return strip(true, at - 2 * stub, at + 2 * stub);
  }

  /** A cacheable horizontal strip. The moving node is checked separately on each drag step. */
  int[] rowStrip(double at, double stub) {
    return strip(false, at - 2 * stub, at + 2 * stub);
  }

  private int[] strip(boolean vertical, double lo, double hi) {
    int count;
    if (grid instanceof Dense dense) {
      count = vertical
          ? collect(cell(lo), cell(hi), dense.minY, dense.maxY)
          : collect(dense.minX, dense.maxX, cell(lo), cell(hi));
    } else {
      count = all();
    }
    double[] start = vertical ? left : top;
    double[] end = vertical ? right : bottom;
    int n = 0;
    for (int k = 0; k < count; k++) {
      int i = found[k];
      if ((vertical || i != movedIndex) && end[i] > lo && start[i] < hi) found[n++] = i;
    }
    if (n == 0) return EMPTY;
    int[] strip = Arrays.copyOf(found, n);
    if (vertical && grid instanceof Dense) Arrays.sort(strip);
    return strip;
  }

  /** Subset of a sorted vertical strip whose horizontal span strictly contains {@code at}. */
  int[] verticalHitStrip(int[] strip, double at) {
    int n = 0;
    for (int i : strip) {
      if (at > left[i] && at < right[i]) n = add(n, i);
    }
    return n == 0 ? EMPTY : Arrays.copyOf(found, n);
  }

  /** First node in a sorted vertical hit strip whose vertical span overlaps {@code [y0, y1]}. */
  int firstOnVerticalStrip(int[] hitStrip, double y0, double y1) {
    double minY = y0 <= y1 ? y0 : y1;
    double maxY = y0 <= y1 ? y1 : y0;
    for (int i : hitStrip) {
      if (maxY > top[i] && minY < bottom[i]) {
        return i;
      }
    }
    return -1;
  }

  /** The index of the cell a coordinate lies in, as a whole number. */
  private double cell(double coordinate) {
    return Math.floor(coordinate * invCell);
  }

  /**
   * Whether the cells from {@code left} to {@code right} and {@code top} to {@code bottom}
   * are at most {@code most} and lie where a cell's key can tell them apart.
   */
  private static boolean filed(double left, double right, double top, double bottom, int most) {
    return Math.max(Math.abs(left), Math.abs(right)) < 1 << 30
        && Math.max(Math.abs(top), Math.abs(bottom)) < 1 << 30
        && (right - left + 1) * (bottom - top + 1) <= most;
  }
}
