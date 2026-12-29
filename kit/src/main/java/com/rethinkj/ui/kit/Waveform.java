package com.rethinkj.ui.kit;

import com.rethinkj.ui.Band;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Measure;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.WindowState;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One channel of a signal, with its zero line halfway up. Each column spans the lowest and
 * highest samples in its part of the visible interval, so even one frame's peak shows. Zoomed
 * in to one frame per column or closer, a line joins the samples.
 *
 * <p>Keep the {@link Peaks} with the signal and a {@link State} per display. Stack two views
 * with the same window for stereo. The waveform fills its parent by default and takes no input.
 * Give it a height and an {@link El#label} for its {@code role=img} in the tree dump.
 */
public final class Waveform {
  private Waveform() {}

  /** An immutable source of peak readings for a single channel, in frames from zero. */
  public interface Peaks {
    /** The number of frames. */
    long frames();

    /**
     * Writes the minimum and maximum of each of the equally spaced columns in {@code [from, to)}.
     * Column boundaries round down to whole frames. Both arrays have one entry per column, with
     * at least one column and at most one per frame. A single frame's two readings are equal.
     * Called during layout, so read from memory without waiting for a file or a worker.
     */
    void read(long from, long to, float[] low, float[] high);

    /**
     * Copies and indexes one channel, with full scale at -1 and 1 and nonfinite samples taken
     * as silence. Build this once, off the UI thread for a long signal.
     */
    static Peaks of(float[] samples) {
      return new PeakTable(samples);
    }
  }

  /** Drawing options. By default the whole signal is shown at unity gain in the first chart color. */
  public static final class Options {
    private long from;
    private long to = -1;
    private double gain = 1;
    private Integer color;

    private Options() {}

    /** Shows only these frames, first included and last excluded. Both ends must be in the signal. */
    public Options window(long from, long to) {
      if (from < 0 || from > to) {
        throw new IllegalArgumentException("Expected 0 <= from <= to");
      }
      this.from = from;
      this.to = to;
      return this;
    }

    /** Multiplies the displayed amplitudes by a finite nonnegative factor. */
    public Options gain(double factor) {
      if (!(factor >= 0 && Double.isFinite(factor))) {
        throw new IllegalArgumentException("Expected a finite nonnegative gain");
      }
      gain = factor;
      return this;
    }

    /** Gives the signal its own color as 0xAARRGGBB. */
    public Options color(int argb) {
      color = argb;
      return this;
    }
  }

  /** Options for the full signal. */
  public static Options options() {
    return new Options();
  }

  /** Caches the last drawing at the measured size. Keep one per waveform in the app state. */
  public static final class State {
    private Peaks source;

    private record Window(long from, long to, int columns, float height) {}

    private Window window;
    private double gain;
    private int ink;
    private float stroke;
    private List<Band> bands = List.of();
    private List<Segment> lines = List.of();

    private void draw(Peaks peaks, Window view, double factor, int color, float weight) {
      if (source == peaks
          && view.equals(window)
          && gain == factor
          && ink == color
          && stroke == weight) {
        return;
      }
      float[] low = new float[view.columns()];
      float[] high = new float[view.columns()];
      peaks.read(view.from(), view.to(), low, high);
      source = peaks;
      window = view;
      gain = factor;
      ink = color;
      stroke = weight;
      if (view.columns() == view.to() - view.from()) {
        lines = samples(low);
        bands = List.of();
      } else {
        envelope(low, high);
      }
    }

    private float y(float sample) {
      double value = Float.isFinite(sample) ? sample * gain : 0;
      return (float) (0.5 - Math.clamp(value, -1, 1) / 2);
    }

    private List<Segment> samples(float[] values) {
      int columns = values.length;
      if (columns == 1) {
        float at = y(values[0]);
        return List.of(new Segment(0, at, 1, at, stroke, ink));
      }
      List<Segment> trace = new ArrayList<>(columns + 1);
      float previous = y(values[0]);
      // Extend the terminal samples to the window edges without reading past a trim.
      trace.add(new Segment(0, previous, 0.5f, previous, stroke, ink));
      for (int i = 1; i < columns; i++) {
        float next = y(values[i]);
        trace.add(new Segment(i - 0.5f, previous, i + 0.5f, next, stroke, ink));
        previous = next;
      }
      trace.add(new Segment(columns - 0.5f, previous, columns, previous, stroke, ink));
      return List.copyOf(trace);
    }

    private void envelope(float[] low, float[] high) {
      int columns = low.length;
      float minimum = Math.min(1, stroke / window.height());
      List<Band> spans = new ArrayList<>(columns);
      List<Segment> joins = new ArrayList<>();
      float previousTop = 0;
      float previousBottom = 1;
      for (int i = 0; i < columns; i++) {
        float top = y(high[i]);
        float bottom = y(low[i]);
        // Preserve the weight of the trace when the extrema are less than a stroke apart.
        if (top != 0.5f || bottom != 0.5f) {
          float extra = Math.max(0, minimum - (bottom - top)) / 2;
          spans.add(
              new Band(i, top - extra, bottom + extra, i + 1f, top - extra, bottom + extra, ink));
        }
        // Just above one frame per column, a column can contain a lone sample. Connect
        // disjoint spans so a one-frame impulse still reaches down to the surrounding signal.
        if (previousBottom < top) {
          joins.add(new Segment(i - 0.5f, previousBottom, i + 0.5f, top, stroke, ink));
        } else if (bottom < previousTop) {
          joins.add(new Segment(i - 0.5f, previousTop, i + 0.5f, bottom, stroke, ink));
        }
        previousTop = top;
        previousBottom = bottom;
      }
      bands = List.copyOf(spans);
      lines = List.copyOf(joins);
    }
  }

  /** The full signal at unity gain. */
  public static El waveform(Peaks peaks, State state) {
    return waveform(peaks, state, options());
  }

  /** The signal in the chosen frame window. An empty interval shows just the zero line. */
  public static El waveform(Peaks peaks, State state, Options options) {
    Objects.requireNonNull(peaks, "peaks");
    Objects.requireNonNull(state, "state");
    Objects.requireNonNull(options, "options");
    Theme theme = Theme.CURRENT.get();
    long frames = peaks.frames();
    long end = options.to < 0 ? frames : options.to;
    if (frames < 0 || end > frames) {
      throw new IllegalArgumentException("Window outside the signal");
    }
    El view = El.el()
        .role("img")
        .clip()
        .minSize(0, 0)
        .wFull()
        .hFull()
        .segmentSpace(1, 1)
        .segments(
            new Segment(0, 0.5f, 1, 0.5f, theme.size().stroke(), theme.border().strong()));
    long from = options.from;
    if (from < end) {
      int ink = options.color == null ? theme.chart().color(0) : options.color;
      double gain = options.gain;
      float stroke = theme.size().stroke();
      float scale = WindowState.CURRENT.get().scale();
      El signal = El.el().wFull().hFull();
      // The final layout knows the width even in a virtual row or a single headless frame.
      signal.measure(new Measure() {
        @Override
        public Size measure(
            float knownWidth, float knownHeight, float availableWidth, float availableHeight) {
          return new Size(0, 0);
        }

        @Override
        public void placed(float width, float height) {
          if (width <= 0 || height <= 0) {
            return;
          }
          // No band is narrower than a pixel. Bound the work for an oversized offscreen view.
          int pixels = (int) Math.clamp(width * scale, 1, 16384);
          int columns = (int) Math.min(pixels, end - from);
          state.draw(peaks, new State.Window(from, end, columns, height), gain, ink, stroke);
          signal.segmentSpace(columns, 1).bands(state.bands).segments(state.lines);
        }
      });
      view.child(signal);
    }
    return view;
  }
}
