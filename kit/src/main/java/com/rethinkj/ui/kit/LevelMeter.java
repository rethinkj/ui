package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.Band;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One or more signal levels in decibels. Each channel has a three-zone bar, an optional peak
 * mark and a separate clip indicator. The app supplies readings at its own pace. The display
 * follows them immediately, without a spring or a timer. For peak hold and decay, keep a
 * {@link PeakHold} per channel or supply values from the app's own meter.
 *
 * <p>Bars grow upwards, or to the right with {@link Options#horizontal()}. Set the length with
 * {@link El#h} or {@link El#w} respectively. At the same height and scale the vertical bars line
 * up with a {@link Fader} without a readout.
 */
public final class LevelMeter {
  private static final ValueRange DEFAULT = ValueRange.stops(0.1, -60, -30, -18, -12, -6, 0, 6);

  private LevelMeter() {}

  /**
   * The readings of one channel in dB. NaN or negative infinity for silence, NaN to omit the
   * held peak. The clip indicator stays on for as long as the app reports it.
   */
  public record Channel(String label, double level, double peak, boolean clipped) {
    public Channel {
      Objects.requireNonNull(label, "label");
    }

    /** A reading without peak hold. The clip indicator lights at or above 0 dB. */
    public Channel(String label, double level) {
      this(label, level, Double.NaN, level >= 0);
    }
  }

  /**
   * Optional state on the UI thread. A higher reading takes effect immediately. The bar falls
   * at a constant rate, the peak mark at the same rate after the hold. A reading at or above
   * 0 dB latches the clip indicator until {@link #clearClip()}.
   */
  public static final class PeakHold {
    private final double hold;
    private final double fall;
    private double level = Double.NEGATIVE_INFINITY;
    private double peak = Double.NEGATIVE_INFINITY;
    private double left;
    private boolean clipped;

    /**
     * @param seconds how long a peak stays put, zero or more
     * @param decibelsPerSecond how fast the bar and released peak fall, greater than zero
     */
    public PeakHold(double seconds, double decibelsPerSecond) {
      if (!(seconds >= 0
          && Double.isFinite(seconds)
          && decibelsPerSecond > 0
          && Double.isFinite(decibelsPerSecond))) {
        throw new IllegalArgumentException(
            "Expected a finite nonnegative hold and positive fall rate");
      }
      hold = seconds;
      fall = decibelsPerSecond;
    }

    /**
     * Advances by the time since the last update, then takes a new reading. Pass negative
     * infinity between readings to let the display fall. A positive infinity uses the default
     * ceiling of +6 dB so the bar can fall again.
     */
    public void update(double decibels, double elapsedSeconds) {
      if (!(elapsedSeconds >= 0 && Double.isFinite(elapsedSeconds))) {
        throw new IllegalArgumentException("Elapsed time must be finite and nonnegative");
      }
      double reading = Double.isNaN(decibels) ? Double.NEGATIVE_INFINITY : decibels;
      if (reading == Double.POSITIVE_INFINITY) {
        reading = DEFAULT.max();
      }
      clipped |= reading >= 0;
      level = Math.max(reading, level - fall * elapsedSeconds);
      peak -= fall * Math.max(0, elapsedSeconds - left);
      left = Math.max(0, left - elapsedSeconds);
      if (reading >= peak) {
        peak = reading;
        left = hold;
      }
    }

    /** A snapshot on the default scale, with silence below -60 dB. */
    public Channel channel(String label) {
      return channel(label, DEFAULT);
    }

    /**
     * A snapshot for the view. Readings below the scale's minimum show as silence. Taking a
     * snapshot leaves the state intact, so another meter can show a different scale.
     */
    public Channel channel(String label, ValueRange scale) {
      return new Channel(
          label,
          level < scale.min() ? Double.NEGATIVE_INFINITY : level,
          peak < scale.min() ? Double.NEGATIVE_INFINITY : peak,
          clipped);
    }

    /** Clears only the clip indicator. */
    public void clearClip() {
      clipped = false;
    }
  }

  /** Direction, scale, divisions and clip reset for all channels together. */
  public static final class Options {
    private boolean horizontal;
    private boolean segmented;
    private ValueRange range = DEFAULT;
    private double warning = -12;
    private double hot = -3;
    private Runnable reset;

    private Options() {}

    /** Places the channels one above another, growing to the right. */
    public Options horizontal() {
      horizontal = true;
      return this;
    }

    /** Divides the bars into short strips. */
    public Options segmented() {
      segmented = true;
      return this;
    }

    /**
     * Sets the range and the two transitions between colors in dB. The meter uses the scale
     * continuously, ignoring its step and origin.
     */
    public Options scale(ValueRange range, double warning, double hot) {
      if (!(warning >= range.min() && warning < hot && hot <= range.max())) {
        throw new IllegalArgumentException("Expected increasing thresholds inside the range");
      }
      this.range = range;
      this.warning = warning;
      this.hot = hot;
      return this;
    }

    /** Makes the meter a single button to clear the app's clip indicators. */
    public Options onResetClip(Runnable reset) {
      this.reset = reset;
      return this;
    }
  }

  /** Vertical bars from -60 to +6 dB, with color changes at -12 and -3 dB. */
  public static Options options() {
    return new Options();
  }

  /** A meter with default {@link #options()}. */
  public static El levelMeter(List<Channel> channels) {
    return levelMeter(channels, options());
  }

  /** A bar for each channel in order, left to right or top to bottom. */
  public static El levelMeter(List<Channel> channels, Options options) {
    if (channels.isEmpty()) {
      throw new IllegalArgumentException("Expected at least one channel");
    }
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    float gap = theme.space().xs();
    float breadth = channels.size() * (theme.space().m() + gap) - gap;
    float least = channels.size() * (theme.size().indicator() + gap) - gap;
    float length = theme.size().field();
    boolean horizontal = options.horizontal;
    El meter = (horizontal ? col().size(length, breadth) : row().size(breadth, length))
        .role("group")
        .minSize(horizontal ? 0 : least, horizontal ? least : 0)
        .gap(gap)
        .radius(theme.radius().small());
    int index = 0;
    for (Channel channel : channels) {
      meter.child(bar(theme, texts, channel, options).key("channel-" + index++));
    }
    if (options.reset != null) {
      meter
          .role("button")
          .label(texts.clearClipping())
          .focusable()
          .focusRing(theme.accent().edge())
          .focusRingGap(theme.size().ringGap())
          .cursor(Cursor.POINTER)
          .onPress(options.reset);
    }
    return meter;
  }

  private static El bar(Theme theme, Texts texts, Channel channel, Options options) {
    boolean horizontal = options.horizontal;
    float inset = theme.size().controlSmall() / 2;
    float lampSize = theme.size().progress();
    El lamp = el().key("clip")
        .radius(theme.space().xs())
        .fill(channel.clipped() ? theme.status().danger() : theme.border().divider());
    if (horizontal) {
      lamp.w(lampSize).hFull();
    } else {
      lamp.h(lampSize).wFull();
    }
    El track = el().key("track")
        .grow(1)
        .basis(0)
        .minSize(0, 0)
        .radius(theme.space().xs())
        .clip()
        .fill(theme.border().divider())
        .segmentSpace(1, 1)
        .bands(zones(theme, channel, options));
    if (options.segmented) {
      track.child(el().absolute(0, 0)
          .wFull()
          .hFull()
          .background(Background.stripes(
              theme.surface().panel(),
              theme.size().stroke(),
              theme.space().s(),
              horizontal ? 90 : 0)));
    }
    if (channel.peak() > options.range.min()) {
      track.child(peak(theme, channel, options).value(texts.decibels(channel.peak())));
    }
    El bar = (horizontal ? row() : col())
        .role("meter")
        .label(channel.label())
        .value(texts.decibels(channel.level()))
        .invalid(channel.clipped())
        .grow(1)
        .basis(0)
        .minSize(0, 0)
        .gap(inset - lampSize);
    return horizontal
        ? bar.children(track, lamp.shrink(0))
        : bar.padding(0, 0, inset, 0).children(lamp.shrink(0), track);
  }

  private static List<Band> zones(Theme theme, Channel channel, Options options) {
    float level = (float) options.range.position(channel.level());
    float warm = (float) options.range.position(options.warning);
    float hot = (float) options.range.position(options.hot);
    List<Band> bands = new ArrayList<>(3);
    addZone(bands, options.horizontal, 0, Math.min(warm, level), theme.status().success());
    addZone(
        bands, options.horizontal, warm, Math.min(hot, level), theme.status().warning());
    addZone(bands, options.horizontal, hot, level, theme.status().danger());
    return bands;
  }

  private static void addZone(
      List<Band> bands, boolean horizontal, float from, float to, int color) {
    if (to > from) {
      bands.add(
          horizontal
              ? new Band(from, 0, 1, to, 0, 1, color)
              : new Band(0, 1 - to, 1 - from, 1, 1 - to, 1 - from, color));
    }
  }

  private static El peak(Theme theme, Channel channel, Options options) {
    float share = (float) options.range.position(channel.peak());
    float width = theme.size().indicator();
    El peak = el().key("peak").absolute(0, 0).fill(theme.text().primary());
    if (options.horizontal) {
      peak.w(width).hFull();
      peak.style().left = Len.percent(share);
      peak.style().marginLeft = Len.px(-width * share);
    } else {
      peak.h(width).wFull();
      peak.style().top = Len.percent(1 - share);
      peak.style().marginTop = Len.px(-width * (1 - share));
    }
    return peak;
  }
}
