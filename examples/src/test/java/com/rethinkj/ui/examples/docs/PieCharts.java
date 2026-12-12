package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.El;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.PieChart;
import com.rethinkj.ui.kit.Theme;
import java.util.List;

/** Query and storage shares for one database. */
final class PieCharts {

  // docs:start pie-chart
  private int selected = -1;

  private void select(int index) {
    selected = index;
  }

  private El storage() {
    List<PieChart.Slice> slices = List.of(
        new PieChart.Slice("Data", 64),
        new PieChart.Slice("Indexes", 40),
        new PieChart.Slice("Logs", 16).color(Theme.CURRENT.get().chart().color(3)));
    double total = slices.stream().mapToDouble(PieChart.Slice::value).sum();
    String name = selected < 0 ? "Total" : slices.get(selected).name();
    double size = selected < 0 ? total : slices.get(selected).value();
    El center = El.col()
        .center()
        .child(Label.label(Label.Variant.STAT, gigabytes(size)))
        .child(Label.label(Label.Variant.SMALL, name));
    return PieChart.pieChart(
            slices,
            PieChart.options()
                .innerRadius(0.64)
                .center(center)
                .format(PieCharts::gigabytes)
                .select(selected, this::select))
        .label("Storage")
        .h(244);
  }

  private static String gigabytes(double size) {
    return (long) size + " GB";
  }
  // docs:end pie-chart

  El view() {
    // docs:start pie-chart-plain
    El queries = PieChart.pieChart(List.of(
            new PieChart.Slice("Reads", 720),
            new PieChart.Slice("Writes", 240),
            new PieChart.Slice("Other", 120)))
        .label("Queries")
        .h(244);
    // docs:end pie-chart-plain
    return Frame.of(El.row()
        .wFull()
        .gap(Theme.CURRENT.get().space().l())
        .child(Card.card(Card.header("Queries", "Last hour"), queries).grow(1).basis(0))
        .child(
            Card.card(Card.header("Storage", "By file type"), storage()).grow(1).basis(0)));
  }
}
