package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.El;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.ScatterChart;
import com.rethinkj.ui.kit.ScatterChart.Point;
import java.util.List;

final class Scatter {
  // docs:start scatter-chart
  private final ScatterChart.State hover = new ScatterChart.State();

  El latency() {
    var reads = new ScatterChart.Series(
        "Reads",
        new Point(46, 22, 370),
        new Point(12, 8, 80),
        new Point(28, 17, 240),
        new Point(37, 10, 110),
        new Point(21, 12, 180),
        new Point(51, 15, 120),
        new Point(81, 36, 470),
        new Point(55, 26, 190),
        new Point(84, 55, 310));
    var writes = new ScatterChart.Series(
        "Writes",
        new Point(63, 49, 350),
        new Point(24, 28, 130),
        new Point(36, 34, 260),
        new Point(53, 38, 90),
        new Point(42, 44, 160),
        new Point(73, 58, 210),
        new Point(78, 70, 120),
        new Point(89, 68, 420),
        new Point(66, 34, 60));
    El chart = ScatterChart.scatterChart(
            List.of(reads, writes),
            ScatterChart.options()
                .window(0, 100)
                .range(0, 80)
                .formatX(load -> Math.round(load) + "%")
                .format(latency -> Math.round(latency) + " ms")
                .bubbles()
                .hover(hover))
        .label("Query latency by CPU load")
        .h(240);
    return Card.card(
            Card.header("Query latency by CPU load", "Bubble area shows queries per second"), chart)
        .wFull();
  }
  // docs:end scatter-chart

  El view() {
    return Frame.of(latency());
  }
}
