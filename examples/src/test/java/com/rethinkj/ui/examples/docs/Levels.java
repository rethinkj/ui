package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.Fader;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.LevelMeter;
import com.rethinkj.ui.kit.Texts;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.ValueRange;
import java.util.List;

final class Levels {
  // docs:start level-meter
  private boolean clipped = true;

  private void clearClip() {
    clipped = false;
  }

  private El output() {
    List<LevelMeter.Channel> channels = List.of(
        new LevelMeter.Channel("Left", -2.5, 1.1, clipped),
        new LevelMeter.Channel("Right", -4.8, -0.5, false));
    return LevelMeter.levelMeter(
        channels, LevelMeter.options().segmented().onResetClip(this::clearClip));
  }
  // docs:end level-meter

  // docs:start level-hold
  private final LevelMeter.PeakHold peak = new LevelMeter.PeakHold(1.2, 20);

  private void updateLevel(double decibels, double elapsedSeconds) {
    peak.update(decibels, elapsedSeconds);
  }

  private El input() {
    return LevelMeter.levelMeter(
        List.of(peak.channel("Input")), LevelMeter.options().horizontal());
  }
  // docs:end level-hold

  Levels() {
    updateLevel(-2, 0);
    updateLevel(-15.8, 0.8);
  }

  private static final ValueRange GAIN =
      ValueRange.stops(0.1, -60, -30, -18, -12, -6, 0, 6).origin(0);
  private final double[] gains = {-3.4, -7.5, 0};

  private void setGain(int index, double value) {
    gains[index] = value;
  }

  private El strip(int index, String name, El meter) {
    Theme theme = Theme.CURRENT.get();
    El fader = Fader.fader(
            gains[index], GAIN, value -> setGain(index, value), Fader.options().scale())
        .label(name);
    return El.col()
        .align(Style.Align.CENTER)
        .gap(theme.space().s())
        .child(Label.label(Label.Variant.STRONG, name))
        .child(El.row().gap(theme.space().m()).children(fader, meter));
  }

  El view() {
    Theme theme = Theme.CURRENT.get();
    El drums = LevelMeter.levelMeter(
        List.of(
            new LevelMeter.Channel("Left", -10, -5, false),
            new LevelMeter.Channel("Right", -8, -4, false)),
        LevelMeter.options().segmented());
    El bass = LevelMeter.levelMeter(List.of(
        new LevelMeter.Channel("Left", -18, -10, false),
        new LevelMeter.Channel("Right", -21, -11, false)));
    return Frame.of(Card.card(
        El.row()
            .gap(theme.space().xxl())
            .child(strip(0, "Drums", drums))
            .child(strip(1, "Bass", bass))
            .child(strip(2, "Output", output())),
        El.row()
            .wFull()
            .align(Style.Align.CENTER)
            .gap(theme.space().m())
            .child(Label.label(Label.Variant.MUTED, "Input"))
            .child(input().grow(1).basis(0))
            .child(Label.label(
                Label.Variant.STRONG,
                Texts.CURRENT.get().decibels(peak.channel("Input").level())))));
  }
}
