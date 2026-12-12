package com.rethinkj.ui.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Bounded Myers alignment shared by the diff viewer and positions tracked across text edits. */
final class Myers {
  private Myers() {}

  /** One contiguous replacement, in half-open offsets of the two sequences. */
  record Edit(int oldFrom, int oldTo, int newFrom, int newTo) {}

  @FunctionalInterface
  interface Match {
    boolean at(int oldIndex, int newIndex);
  }

  static Optional<List<Edit>> diff(int[] before, int[] after, int limit) {
    return diff(before.length, after.length, limit, (x, y) -> before[x] == after[y]);
  }

  /**
   * Returns edits in ascending order, or an empty optional if the distance exceeds the limit.
   * Equal sequences have a successful alignment with no edits.
   */
  static Optional<List<Edit>> diff(int n, int m, int limit, Match match) {
    if (Math.abs(n - m) > limit) {
      return Optional.empty();
    }
    int maxDistance = Math.clamp((long) n + m, 0, limit);
    int[][] trace = new int[maxDistance + 1][];
    for (int d = 0; d <= maxDistance; d++) {
      // At distance d, entry i is the furthest x on diagonal x - y = 2i - d.
      int[] current = new int[d + 1];
      trace[d] = current;
      for (int i = 0; i <= d; i++) {
        int k = 2 * i - d;
        int x = d == 0 ? 0 : Math.max(insert(trace[d - 1], i, k, m), delete(trace[d - 1], i, n));
        if (x < 0) {
          current[i] = -1;
          continue;
        }
        int y = x - k;
        while (x < n && y < m && match.at(x, y)) {
          x++;
          y++;
        }
        current[i] = x;
        if (x == n && y == m) {
          return Optional.of(edits(trace, d, n, m));
        }
      }
    }
    return Optional.empty();
  }

  // Each step returns the new x, or -1 if it would leave the grid or start off the path.
  private static int insert(int[] previous, int i, int k, int m) {
    return i < previous.length && previous[i] >= 0 && previous[i] - k <= m ? previous[i] : -1;
  }

  private static int delete(int[] previous, int i, int n) {
    return i > 0 && previous[i - 1] >= 0 && previous[i - 1] < n ? previous[i - 1] + 1 : -1;
  }

  private static List<Edit> edits(int[][] trace, int distance, int n, int m) {
    List<Edit> reversed = new ArrayList<>();
    int x = n;
    int y = m;
    int oldTo = n;
    int newTo = m;
    for (int d = distance; d > 0; d--) {
      int k = x - y;
      int i = (k + d) / 2;
      int down = insert(trace[d - 1], i, k, m);
      int right = delete(trace[d - 1], i, n);
      int startX = Math.max(down, right);
      int startY = startX - k;
      if (x > startX) { // A run of matches separates adjacent edits.
        if (x != oldTo || y != newTo) {
          reversed.add(new Edit(x, oldTo, y, newTo));
        }
        oldTo = startX;
        newTo = startY;
      }
      // Prefer an insertion on a tie so repeated text aligns consistently.
      x = down >= right ? startX : startX - 1;
      y = down >= right ? startY - 1 : startY;
    }
    if (distance > 0) {
      reversed.add(new Edit(x, oldTo, y, newTo));
    }
    return reversed.reversed();
  }
}
