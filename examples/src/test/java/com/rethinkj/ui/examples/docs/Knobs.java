package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.Knob;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.ValueRange;
import java.util.Locale;

/** The controls of a stereo effect. */
final class Knobs {
  // docs:start knob
  private static final ValueRange GAIN = ValueRange.linear(-12, 12, 0.1).origin(0);
  private double gain = 4;

  private void setGain(double value) {
    gain = value;
  }

  private static String decibels(double value) {
    return String.format(Locale.ROOT, "%+.1f dB", value);
  }

  private El gainKnob() {
    return Knob.knob(gain, GAIN, this::setGain, Knob.options().ticks().readout(Knobs::decibels))
        .label("Gain");
  }
  // docs:end knob

  private static final ValueRange PAN = ValueRange.linear(-100, 100, 1).origin(0);
  private static final ValueRange PERCENT = ValueRange.linear(0, 100, 1);
  private double pan = -42;
  private double width = 100;
  private double send = 83;
  private double mix = 36;

  private void setPan(double value) {
    pan = value;
  }

  private void setWidth(double value) {
    width = value;
  }

  private void setSend(double value) {
    send = value;
  }

  private void setMix(double value) {
    mix = value;
  }

  private static String panLabel(double value) {
    return value == 0 ? "Center" : (int) Math.abs(value) + (value < 0 ? " L" : " R");
  }

  private static String percent(double value) {
    return (int) value + "%";
  }

  // docs:start knob-caption
  private static El control(El knob) {
    return El.col()
        .w(78)
        .align(Style.Align.CENTER)
        .gap(Theme.CURRENT.get().space().s())
        .child(Label.label(Label.Variant.MUTED, knob.label()))
        .child(knob);
  }
  // docs:end knob-caption

  El view() {
    Theme theme = Theme.CURRENT.get();
    Knob.Options percent = Knob.options().readout(Knobs::percent);
    El controls = El.row()
        .gap(theme.space().m())
        .child(control(gainKnob()))
        .child(control(
            Knob.knob(pan, PAN, this::setPan, Knob.options().ticks().readout(Knobs::panLabel))
                .label("Pan")))
        .child(control(Knob.knob(
                width,
                ValueRange.linear(0, 200, 1).origin(100),
                this::setWidth,
                Knob.options().ticks().readout(Knobs::percent))
            .label("Width")))
        .child(control(Knob.knob(send, PERCENT, this::setSend, percent).label("Send")))
        .child(control(Knob.knob(mix, PERCENT, this::setMix, percent).label("Mix")));
    return Frame.of(Card.card(controls));
  }
}
