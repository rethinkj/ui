package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.El;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.Histogram;
import java.util.List;

/** Response times from individual requests or a server's summary. */
final class ResponseTimes {
  private ResponseTimes() {}

  static El view() {
    // docs:start histogram
    double[] times = {
      10, 17, 20, 22, 23, 24, 28, 29, 30, 30, 31, 32, 32, 33, 35, 36, 37, 39, 40, 42, 43, 45, 46,
      47, 49, 50, 51, 53, 54, 57, 59, 62, 65, 68, 69, 72, 76, 80, 84, 87, 94, 110
    };
    El chart = Histogram.histogram(
            times, Histogram.options().bins(10).formatX(value -> Math.round(value) + " ms"))
        .label("Response times")
        .h(200);
    El card = Card.card(Card.header("Response times", "Requests by duration"), chart);
    // docs:end histogram
    return Frame.of(card.wFull());
  }

  static El summary() {
    // docs:start histogram-bins
    var bins = List.of(
        new Histogram.Bin(0, 50, 25),
        new Histogram.Bin(50, 100, 16),
        new Histogram.Bin(100, 200, 1));
    return Histogram.histogram(
            bins, Histogram.options().formatX(value -> Math.round(value) + " ms"))
        .label("Response times")
        .h(200);
    // docs:end histogram-bins
  }
}
