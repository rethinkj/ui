package com.rethinkj.ui.kit;

import java.util.Arrays;

/**
 * An immutable signal with the extrema of aligned blocks. A query reads samples only at the two
 * edges of each column and covers the rest with successively larger blocks. Keep the samples for
 * zooming all the way in, but start the index at blocks of 32 to keep it small.
 */
final class PeakTable implements Waveform.Peaks {
  private static final int BLOCK = 32;

  private final float[] samples;
  private final int leaves;
  private final float[] lows;
  private final float[] highs;

  PeakTable(float[] signal) {
    samples = signal.clone();
    int blocks = samples.length / BLOCK;
    leaves = blocks < 2 ? 1 : Integer.highestOneBit(blocks - 1) << 1;
    lows = new float[leaves * 2];
    highs = new float[leaves * 2];
    Arrays.fill(lows, Float.POSITIVE_INFINITY);
    Arrays.fill(highs, Float.NEGATIVE_INFINITY);
    for (int i = 0; i < samples.length; i++) {
      if (!Float.isFinite(samples[i])) {
        samples[i] = 0;
      }
      if (i < blocks * BLOCK) {
        int node = leaves + i / BLOCK;
        lows[node] = Math.min(lows[node], samples[i]);
        highs[node] = Math.max(highs[node], samples[i]);
      }
    }
    for (int node = leaves - 1; node > 0; node--) {
      lows[node] = Math.min(lows[2 * node], lows[2 * node + 1]);
      highs[node] = Math.max(highs[2 * node], highs[2 * node + 1]);
    }
  }

  @Override
  public long frames() {
    return samples.length;
  }

  @Override
  public void read(long from, long to, float[] low, float[] high) {
    if (from < 0
        || from >= to
        || to > samples.length
        || low.length != high.length
        || low.length == 0
        || low.length > to - from) {
      throw new IllegalArgumentException(
          "Expected a nonempty interval and at most one column per frame");
    }
    int start = (int) from;
    for (int i = 0; i < low.length; i++) {
      int end = (int) (from + (to - from) * (i + 1) / low.length);
      readColumn(start, end, low, high, i);
      start = end;
    }
  }

  private void readColumn(int start, int end, float[] low, float[] high, int column) {
    float min = Float.POSITIVE_INFINITY;
    float max = Float.NEGATIVE_INFINITY;
    while (start < end && start % BLOCK != 0) {
      float sample = samples[start++];
      min = Math.min(min, sample);
      max = Math.max(max, sample);
    }
    while (end > start && end % BLOCK != 0) {
      float sample = samples[--end];
      min = Math.min(min, sample);
      max = Math.max(max, sample);
    }
    int left = leaves + start / BLOCK;
    int right = leaves + end / BLOCK;
    while (left < right) {
      if ((left & 1) != 0) {
        min = Math.min(min, lows[left]);
        max = Math.max(max, highs[left]);
        left++;
      }
      if ((right & 1) != 0) {
        right--;
        min = Math.min(min, lows[right]);
        max = Math.max(max, highs[right]);
      }
      left /= 2;
      right /= 2;
    }
    low[column] = min;
    high[column] = max;
  }
}
