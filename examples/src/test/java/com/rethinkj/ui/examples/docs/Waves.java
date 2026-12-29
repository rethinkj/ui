package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Waveform;
import java.util.Random;

final class Waves {
  // docs:start waveform
  private final Waveform.Peaks peaks;
  private final Waveform.State overview = new Waveform.State();
  private final Waveform.State detail = new Waveform.State();

  Waves(float[] samples) {
    peaks = Waveform.Peaks.of(samples);
  }

  private El signal() {
    return Waveform.waveform(peaks, overview).h(84).label("Full signal");
  }

  private El closeUp(long first, long end) {
    return Waveform.waveform(
            peaks,
            detail,
            Waveform.options()
                .window(first, end)
                .color(Theme.CURRENT.get().chart().color(1)))
        .h(64)
        .label("Detail");
  }
  // docs:end waveform

  Waves() {
    this(transients());
  }

  private static float[] transients() {
    Random noise = new Random(43);
    float[] samples = new float[48000];
    for (int i = 0; i < samples.length; i++) {
      int age = i % 6000;
      double attack = Math.min(1, age / 18.0);
      double decay = Math.exp(-age / 1680.0);
      double level = switch (i / 6000) {
        case 0, 4 -> 1;
        case 2, 6 -> 0.72;
        default -> 0.35;
      };
      double wave = Math.sin(age * 0.23) * 0.62
          + Math.sin(age * 0.47) * 0.22
          + (noise.nextDouble() - 0.5) * 0.42;
      samples[i] = (float) (level * attack * decay * wave);
    }
    return samples;
  }

  private static El caption(String name, String unit) {
    return El.row()
        .wFull()
        .align(Style.Align.CENTER)
        .child(Label.label(Label.Variant.STRONG, name))
        .child(El.el().grow(1))
        .child(Label.label(Label.Variant.SMALL, unit));
  }

  El view() {
    return Frame.of(Card.card(
            caption("Transients", "48,000 frames"),
            signal(),
            caption("Attack", "Frames 24,000–24,127"),
            closeUp(24000, 24128))
        .wFull());
  }
}
