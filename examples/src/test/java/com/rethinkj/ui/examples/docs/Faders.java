package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.Fader;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.ValueRange;
import java.util.Locale;

final class Faders {
  // docs:start fader
  private static final ValueRange LEVEL =
      ValueRange.stops(0.1, -60, -30, -18, -12, -6, 0, 6).origin(0);
  private double drums = -3.4;

  private void setDrums(double value) {
    drums = value;
  }

  private static String decibels(double value) {
    return String.format(Locale.ROOT, "%+.1f dB", value);
  }

  private El drumsFader() {
    return Fader.fader(
            drums, LEVEL, this::setDrums, Fader.options().scale().readout(Faders::decibels))
        .label("Drums")
        .h(212);
  }
  // docs:end fader

  private double bass = -7.5;
  private double vocals = 0;
  private double effects = -16.8;

  private void setBass(double value) {
    bass = value;
  }

  private void setVocals(double value) {
    vocals = value;
  }

  private void setEffects(double value) {
    effects = value;
  }

  private static El channel(El control) {
    return El.col()
        .w(84)
        .align(Style.Align.CENTER)
        .gap(Theme.CURRENT.get().space().m())
        .child(Label.label(Label.Variant.STRONG, control.label()))
        .child(control);
  }

  El view() {
    Fader.Options options = Fader.options().scale().readout(Faders::decibels);
    return Frame.of(Card.card(El.row()
        .gap(Theme.CURRENT.get().space().l())
        .child(channel(drumsFader()))
        .child(channel(Fader.fader(bass, LEVEL, this::setBass, options).h(212).label("Bass")))
        .child(
            channel(Fader.fader(vocals, LEVEL, this::setVocals, options).h(212).label("Vocals")))
        .child(channel(
            Fader.fader(effects, LEVEL, this::setEffects, options).h(212).label("Effects")))));
  }
}
