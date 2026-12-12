package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.El;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.Heatmap;
import java.util.List;

final class Activity {

  private Activity() {}

  static El view() {
    // docs:start heatmap
    El activity = Heatmap.heatmap(
            List.of("08:00", "10:00", "12:00", "14:00", "16:00", "18:00", "20:00"),
            List.of(
                new Heatmap.Row("Mon", 18, 54, 72, 85, 68, 34, 12),
                new Heatmap.Row("Tue", 32, 83, 91, 73, 52, 23, 8),
                new Heatmap.Row("Wed", 21, 65, 78, Double.NaN, 81, 49, 18),
                new Heatmap.Row("Thu", 12, 42, 57, 79, 96, 63, 26),
                new Heatmap.Row("Fri", 24, 76, 62, 48, 29, 11, 0)),
            Heatmap.options().range(0, 100).format(value -> Math.round(value) + "%"))
        .label("CPU usage by weekday and hour")
        .h(200);
    El card = Card.card(Card.header("CPU usage", "Primary database, last week"), activity);
    // docs:end heatmap
    return Frame.of(card.wFull());
  }
}
