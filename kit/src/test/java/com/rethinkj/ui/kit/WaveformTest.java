package com.rethinkj.ui.kit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.render.Pixels;
import org.junit.jupiter.api.Test;

class WaveformTest {
  @Test
  void aWindowKeepsBothPolaritiesAndExcludesPeaksImmediatelyOutside() {
    float[] samples = new float[2049];
    samples[12] = -1;
    samples[13] = -0.5f;
    samples[257] = 0.75f;
    samples[810] = Float.NaN;
    samples[1024] = -0.25f;
    samples[2046] = 0.25f;
    samples[2047] = 1;
    Waveform.Peaks peaks = Waveform.Peaks.of(samples);
    samples[13] = 0;
    float[] low = new float[3];
    float[] high = new float[3];
    peaks.read(13, 2047, low, high);
    assertArrayEquals(new float[] {-0.5f, -0.25f, 0}, low);
    assertArrayEquals(new float[] {0.75f, 0, 0.25f}, high);
    assertThrows(IllegalArgumentException.class, () -> peaks.read(0, 2050, low, high));
  }

  @Test
  void aSingleFrameImpulseSurvivesReductionAndTheTransitionToIndividualSamples() {
    float[] samples = new float[257];
    samples[128] = 1;
    var peaks = Waveform.Peaks.of(samples);
    var app = new App<>(new Waveform.State(), state -> Waveform.waveform(peaks, state));
    for (int width : new int[] {7, 64, 250, 257, 512}) {
      app.resize(width, 40, 1);
      app.frame();
      Pixels pixels = app.render().pixels();
      for (int y : new int[] {3, 10, 16}) {
        boolean visible = false;
        for (int x = width / 2 - 2; x <= width / 2 + 2; x++) {
          visible |= (pixels.argb(x, y) >>> 24) > 0;
        }
        assertTrue(visible, "missing impulse at width " + width + " and y " + y);
      }
    }
  }

  @Test
  void nearlyLevelSignalsStayVisibleAcrossTheWholeWindowAtEveryHeight() {
    float[] samples = new float[128];
    for (int i = 0; i < samples.length; i++) {
      samples[i] = i % 2 == 0 ? 0.499f : 0.501f;
    }
    var peaks = Waveform.Peaks.of(samples);
    var app = new App<>(new Waveform.State(), state -> Waveform.waveform(peaks, state));
    for (int width : new int[] {32, 512}) {
      for (int height : new int[] {84, 40}) {
        app.resize(width, height, 1);
        app.frame();
        Pixels pixels = app.render().pixels();
        for (int x = 0; x < width; x++) {
          int above = pixels.argb(x, height / 4 - 1) >>> 24;
          int below = pixels.argb(x, height / 4) >>> 24;
          assertTrue(above + below >= 220, "faint trace at column " + x);
        }
      }
    }
  }

  @Test
  void movingThroughALongSignalOnlyReadsTheVisibleColumnsAndReusesAnUnchangedDrawing() {
    long first = 5_000_000_000L;
    long[] start = {first};
    int[] reads = {0};
    Waveform.Peaks peaks = new Waveform.Peaks() {
      @Override
      public long frames() {
        return first + 10_000;
      }

      @Override
      public void read(long from, long to, float[] low, float[] high) {
        reads[0]++;
        assertEquals(start[0], from);
        assertEquals(from + 5000, to);
        assertEquals(120, high.length);
        high[0] = 1;
      }
    };
    var app = new App<>(
        new Waveform.State(),
        state -> El.row()
            .wFull()
            .hFull()
            .child(Waveform.waveform(
                peaks, state, Waveform.options().window(start[0], start[0] + 5000))));
    app.resize(60, 40, 2);
    app.frame();
    app.invalidate();
    app.frame();
    assertEquals(1, reads[0]);
    start[0]++;
    app.invalidate();
    app.frame();
    assertEquals(2, reads[0]);
  }
}
