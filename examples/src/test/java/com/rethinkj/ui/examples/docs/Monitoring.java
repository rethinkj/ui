package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Button;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.DataGrid;
import com.rethinkj.ui.kit.GridFill;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.LineChart;
import com.rethinkj.ui.kit.Menu;
import com.rethinkj.ui.kit.Metric;
import com.rethinkj.ui.kit.Segmented;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Toolbar;
import java.util.List;

/** A small fleet of workers. */
final class Monitoring {
  private final LineChart.Samples load = new LineChart.Samples(61);
  private final LineChart.Samples queued = new LineChart.Samples(21);
  private final LineChart.Samples limit = new LineChart.Samples(4);
  private final DataGrid.Selection selection = new DataGrid.Selection(DataGrid.Mode.ROWS);
  private final Toolbar.State toolbar = new Toolbar.State();
  private boolean pinned = true;
  private int period;
  private int refreshes;

  Monitoring() {
    for (int second = 0; second <= 60; second++) {
      load.add(second, 56 + Math.sin(second / 5.0) * 21 + Math.cos(second / 1.7) * 8);
      if (second % 3 == 0) {
        queued.add(second, second == 18 ? Double.NaN : Math.round(9 + Math.cos(second / 6.0) * 6));
      }
    }
    limit.add(0, 35);
    limit.add(20, 52);
    limit.add(42, 44);
    limit.add(60, 44);
  }

  El metrics() {
    // docs:start metric
    Theme theme = Theme.CURRENT.get();
    int blue = theme.chart().color(0);
    El busy = Metric.metric(
        "Utilization",
        "42%",
        Metric.options()
            .variant(Metric.Variant.TILE)
            .trend("−3%", theme.status().success())
            .sparkline(load, LineChart.sparkOptions().range(0, 100).color(blue).area(false))
            .animate());
    El workers = Metric.metric(
        "Workers", "18", Metric.options().variant(Metric.Variant.LARGE).secondary("/ 24"));
    El waiting =
        Metric.metric("Queued", "4", Metric.options().color(theme.status().warning()));
    El rate = Metric.metric("Rate", "12/s", Metric.options().variant(Metric.Variant.INLINE));
    // docs:end metric
    return Frame.of(row()
        .wFull()
        .align(Style.Align.CENTER)
        .gap(theme.space().xl())
        .children(busy.grow(1), workers, waiting, rate));
  }

  // docs:start linked-charts
  private final LineChart.Crosshair cursor = new LineChart.Crosshair();
  private final LineChart.State usage = new LineChart.State(cursor);
  private final LineChart.State queue = new LineChart.State(cursor);

  El charts() {
    Theme theme = Theme.CURRENT.get();
    El history = LineChart.lineChart(
            List.of(
                new LineChart.Series("Load", load).color(theme.chart().color(2)),
                new LineChart.Series("Target", limit).color(theme.chart().color(3))),
            LineChart.options()
                .window(0, 60)
                .range(0, 100)
                .gradientArea()
                .reference(80, "High load", theme.status().warning())
                .event(24, "Worker added", theme.chart().color(1))
                .format(value -> Math.round(value) + "%")
                .formatX(time -> Math.round(time) + " s")
                .lineWidth(2)
                .crosshair(usage))
        .key("usage")
        .h(164);
    El backlog = LineChart.lineChart(
            List.of(new LineChart.Series("Queued", queued)),
            LineChart.options()
                .window(0, 60)
                .steps()
                .area()
                .formatX(time -> Math.round(time) + " s")
                .crosshair(queue))
        .h(116);
    return Frame.of(Card.card(history, Label.label(Label.Variant.STRONG, "Queued jobs"), backlog)
        .wFull());
  }
  // docs:end linked-charts

  // docs:start adaptive-card
  private El actions() {
    El range = Segmented.segmented(List.of("1 min", "5 min"), period, this::period);
    Menu.Item periods = Menu.submenu(
        "Period",
        List.of(
            Menu.item("1 min", this::minute).checked(period == 0),
            Menu.item("5 min", this::fiveMinutes).checked(period == 1)));
    return Card.toolbar(
        "Workers",
        null,
        toolbar,
        List.of(
            Toolbar.control(range, periods),
            Toolbar.spacer(),
            Toolbar.toggle(Symbol.PIN, "Pin group", pinned, this::pin).priority(1),
            Toolbar.text(Button.Variant.PRIMARY, Symbol.ARROW_CLOCKWISE, "Refresh", this::refresh)
                .priority(2)));
  }
  // docs:end adaptive-card

  private void period(int index) {
    period = index;
  }

  private void minute() {
    period(0);
  }

  private void fiveMinutes() {
    period(1);
  }

  private void pin(boolean on) {
    pinned = on;
  }

  private void refresh() {
    refreshes++;
  }

  private static final List<String> POOLS = List.of("Compute", "Storage", "Delivery");
  private static final int[] USAGE = {42, 16, 86, 24, 66, 94, 38, 31, 33, 54, 28, 17};
  private static final int[] CHANGE = {6, -12, 24, 6, -8, 8, -14, -18, 8, 15, 5, 4};

  private int usage(int row) {
    return (USAGE[row] + refreshes) % 101;
  }

  private long average() {
    return Math.round(java.util.stream.IntStream.range(0, USAGE.length)
        .filter(row -> row % 4 != 0)
        .map(this::usage)
        .average()
        .orElse(0));
  }

  private int change(int row) {
    return CHANGE[row] * (period + 1);
  }

  private String name(int row) {
    return row % 4 == 0 ? POOLS.get(row / 4) : "Worker " + (row - row / 4);
  }

  private DataGrid.Group group(int row) {
    return new DataGrid.Group("Pool · " + POOLS.get(row / 4), "3 workers");
  }

  El grid() {
    // docs:start grid-figures
    Theme theme = Theme.CURRENT.get();
    var columns = List.of(
        new DataGrid.Column("Worker", 128, DataGrid.DataType.TEXT, this::name).icon(Symbol.SERVER),
        new DataGrid.Column("Utilization", 122, DataGrid.DataType.INTEGER, row -> usage(row) + "%"),
        new DataGrid.Column("Change", 135, DataGrid.DataType.INTEGER, row -> change(row) + " pp"));
    int blue = theme.chart().color(0);
    El grid = DataGrid.dataGrid(
        columns,
        USAGE.length,
        DataGrid.options()
            .select(selection)
            .rowKey(row -> row)
            .missingRow(DataGrid.MissingRow.CLEAR)
            .frozen(1)
            .header(
                1,
                new DataGrid.Header(average() + "%")
                    .color(blue)
                    .sparkline(load, LineChart.sparkOptions().range(0, 100).color(blue)))
            .fill(
                1,
                GridFill.heatmap(this::usage, 0, 100)
                    .gradient(blue, theme.chart().color(2))
                    .intensity(0.35f)
                    .threshold(80, theme.status().warning()))
            .fill(2, GridFill.bars(this::change, -50, 50).scale(GridFill.Scale.SQRT))
            .rowStyle(row -> row % 4 == 0 ? DataGrid.RowStyle.CATEGORY : null)
            .indent(row -> row % 4 == 0 ? 0 : 1)
            .stickyGroup(pinned ? this::group : null));
    // docs:end grid-figures
    return Frame.of(Card.flush(actions(), grid.grow(1)).wFull().grow(1));
  }
}
