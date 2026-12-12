package com.rethinkj.ui.svg;

import java.util.ArrayList;
import java.util.List;

/** A stroke's alternating dash and gap lengths in user space, starting over for each subpath. */
final class DashPattern {
  static final DashPattern SOLID = new DashPattern(new double[0], 0);

  private final double[] lengths;
  private final double offset;

  private DashPattern(double[] lengths, double offset) {
    this.lengths = lengths;
    this.offset = offset;
  }

  /** Takes ownership of the nonnegative lengths resolved against the shape's viewport. */
  static DashPattern of(double[] lengths, double offset) {
    if (lengths.length % 2 != 0) {
      // An odd list alternates between dashes and gaps on its second pass.
      double[] twice = new double[lengths.length * 2];
      System.arraycopy(lengths, 0, twice, 0, lengths.length);
      System.arraycopy(lengths, 0, twice, lengths.length, lengths.length);
      lengths = twice;
    }
    double period = 0;
    for (double length : lengths) {
      period += length;
    }
    return period > 0 ? new DashPattern(lengths, ((offset % period) + period) % period) : SOLID;
  }

  List<Path.Subpath> apply(List<Path.Subpath> paths) {
    if (lengths.length == 0) {
      return paths;
    }
    double skip = offset;
    int first = 0;
    // A percentage offset of one whole period may round into the last gap.
    while (skip >= lengths[first] - 1e-9) {
      skip -= lengths[first];
      first = (first + 1) % lengths.length;
    }
    List<Path.Subpath> result = new ArrayList<>();
    for (Path.Subpath path : paths) {
      split(path, first, lengths[first] - skip, result);
    }
    return result;
  }

  private void split(Path.Subpath sub, int index, double remaining, List<Path.Subpath> result) {
    double[] pts = sub.points();
    int count = pts.length / 2;
    if (count < 2) {
      return;
    }
    boolean startedDrawing = index % 2 == 0;
    int firstDashIndex = result.size();
    Path.DoubleList dash = startedDrawing ? new Path.DoubleList() : null;
    if (dash != null) {
      dash.add(pts[0], pts[1]);
    }
    int segCount = sub.closed() ? count : count - 1;
    for (int i = 0; i < segCount; i++) {
      double x0 = pts[i * 2];
      double y0 = pts[i * 2 + 1];
      int j = (i + 1) % count;
      double x1 = pts[j * 2];
      double y1 = pts[j * 2 + 1];
      double segLen = Math.hypot(x1 - x0, y1 - y0);
      if (segLen <= 1e-9) {
        continue;
      }
      double walked = 0;
      while (walked + remaining < segLen - 1e-9) {
        walked += remaining;
        double t = walked / segLen;
        double px = x0 + (x1 - x0) * t;
        double py = y0 + (y1 - y0) * t;
        if (dash != null) {
          dash.add(px, py);
          result.add(new Path.Subpath(dash.toArray(), false));
          dash = null;
        } else {
          dash = new Path.DoubleList();
          dash.add(px, py);
        }
        index = (index + 1) % lengths.length;
        remaining = lengths[index];
      }
      remaining -= (segLen - walked);
      if (dash != null) {
        dash.add(x1, y1);
      }
    }
    if (dash == null || dash.size() < 2) {
      return;
    }
    if (!sub.closed() || !startedDrawing) {
      result.add(new Path.Subpath(dash.toArray(), false));
    } else if (result.size() == firstDashIndex) {
      result.add(sub); // a single dash covers the closed path
    } else {
      // One dash crosses the closing vertex. Join its ends so the stroker draws a join there.
      double[] last = dash.toArray();
      double[] first = result.get(firstDashIndex).points();
      double[] merged = new double[last.length + first.length - 2];
      System.arraycopy(last, 0, merged, 0, last.length);
      System.arraycopy(first, 2, merged, last.length, first.length - 2);
      result.set(firstDashIndex, new Path.Subpath(merged, false));
    }
  }
}
