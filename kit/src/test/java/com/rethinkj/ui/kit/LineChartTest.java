package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.kit.StructureTest.line;
import static com.rethinkj.ui.kit.StructureTest.rect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.DataGrid.Align;
import com.rethinkj.ui.kit.DataGrid.Column;
import com.rethinkj.ui.render.Png;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Layout, tree dump, stored look and point handling of {@link LineChart}. */
class LineChartTest {

  /** 2026-12-08 12:00:00 UTC, in epoch milliseconds. */
  private static final double START = 1_796_731_200_000.0;

  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneOffset.UTC);

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  @Test
  void drawsLinesAreaSparklinesAndCrosshair() throws IOException {
    Theme theme = Theme.DARK;
    LineChart.Samples connections = new LineChart.Samples(60);
    LineChart.Samples change = new LineChart.Samples(60);
    for (int second = 0; second < 61; second++) { // one more than fits: the first drops
      double x = START + second * 1000.0;
      boolean gap = second >= 30 && second < 34;
      connections.add(x, gap ? Double.NaN : 40 + 18 * Math.sin(second / 6.0) + second / 2.0);
      change.add(x, 12 * Math.cos(second / 4.0) - 3);
    }
    double[][] rates = {{3, 5, 4, 8, 6, 9, 12, 10}, {7, 6, 6, 5, 4, 4, 3, 2}};
    LineChart.State state = new LineChart.State();
    App<Object> app = new App<>(
        new Object(),
        ignored -> col()
            .wFull()
            .hFull()
            .padding(theme.space().l())
            .gap(theme.space().xl())
            .fill(theme.surface().panel())
            .child(LineChart.lineChart(
                    List.of(
                        new LineChart.Series("Connections", connections),
                        new LineChart.Series("Change", change)),
                    LineChart.options()
                        .area()
                        .format(v -> Ticks.plain(Math.round(v * 10) / 10.0))
                        .formatX(x -> TIME.format(Instant.ofEpochMilli((long) x)))
                        .crosshair(state))
                .key("chart")
                .label("Connections per second")
                .h(240))
            .child(DataGrid.dataGrid(
                    List.of(
                        new Column("table", 120, Align.LEFT, false, row -> "table_" + row),
                        new Column("rows per second", 200, Align.LEFT, false, row -> "")
                            .view(row -> LineChart.sparkline(LineChart.Samples.of(
                                    new double[] {0, 1, 2, 3, 4, 5, 6, 7}, rates[row]))
                                .key("spark-" + row)
                                .label("Rows per second"))),
                    2,
                    DataGrid.options())
                .h(76)));
    app.textRendering(TextRendering.LINUX);

    String image = "line-chart-dark-2x";
    Script.run(
        "size 560 360 scale 2\nframe\nframe\nmove #plot at right-60,top+40\nframe\nsnap " + image,
        app,
        out);

    String tree = Files.readString(out.resolve(image + ".tree.txt"));
    Golden.assertMatches(image, Png.decode(Files.readAllBytes(out.resolve(image + ".png"))), tree);

    assertNull(app.focused(), "a chart takes no focus");
    assertTrue(line(tree, "#chart").contains("role=figure label=\"Connections per second\""), tree);
    assertTrue(line(tree, "#series-0").contains("label=\"Connections\""), tree);
    assertTrue(line(tree, "#series-1").contains("label=\"Change\""), tree);
    assertTrue(
        line(tree, "#spark-0").contains("role=img")
            && line(tree, "#spark-0").endsWith("value=\"10\""),
        tree);
    // the panel stays inside the plot, left of the hairline near the right edge
    float[] plot = rect(line(tree, "#plot"));
    float[] panel = rect(line(tree, "#crosshair-panel"));
    float[] hair = rect(line(tree, "#crosshair "));
    assertTrue(panel[0] >= plot[0] && panel[0] + panel[2] <= hair[0], tree);
    assertTrue(line(tree, "#crosshair-panel").contains("label=\"12:00:"), tree);
  }

  @Test
  void ringBufferDropsOldestAndThinningKeepsSpikesAndGaps() {
    LineChart.Samples samples = new LineChart.Samples(3);
    for (int i = 0; i < 5; i++) {
      samples.add(i, i * 10);
    }
    assertEquals(3, samples.size());
    assertEquals(2, samples.x(0));
    assertEquals(40, samples.y(2));
    assertThrows(IllegalArgumentException.class, () -> samples.add(3, 0), "x goes back");
    assertThrows(IllegalArgumentException.class, () -> samples.add(Double.NaN, 0));
    assertEquals(3, samples.size(), "a refused point leaves the buffer as it was");

    LineChart.Samples many = new LineChart.Samples(10_000);
    for (int i = 0; i < 10_000; i++) {
      double y = i == 7_777 ? 1_000 : i >= 5_000 && i < 5_100 ? Double.NaN : Math.sin(i / 50.0);
      many.add(i, y);
    }
    LineChart.Line line =
        LineChart.Line.of(many, new Charts.Scale(0, 9_999), new Charts.Scale(-1, 1_000));
    assertTrue(line.size() <= 4 * LineChart.SECTIONS + 2, "thinned to " + line.size());
    float top = Float.MAX_VALUE;
    int gaps = 0;
    for (int i = 0; i < line.size(); i++) {
      if (Float.isNaN(line.ys()[i])) {
        gaps++;
      } else {
        top = Math.min(top, line.ys()[i]);
      }
    }
    assertEquals(0, top, "the one-sample spike stays");
    assertEquals(1, gaps, "the gap stays, once");
  }

  @Test
  void edgeCasesDrawWithoutBreaking() throws IOException {
    LineChart.Samples huge = new LineChart.Samples(4);
    huge.add(1e300, -1e308);
    huge.add(1e300, 1e308);
    huge.add(1e300, Double.POSITIVE_INFINITY);
    LineChart.Samples one = LineChart.Samples.of(new double[] {START}, new double[] {5});
    LineChart.Samples flat = LineChart.Samples.of(new double[] {1, 2, 3}, new double[] {7, 7, 7});
    LineChart.Samples tiny =
        LineChart.Samples.of(new double[] {0, Double.MIN_VALUE}, new double[] {1, 2});
    LineChart.Samples none =
        LineChart.Samples.of(new double[] {1, 2}, new double[] {Double.NaN, Double.NaN});
    LineChart.State state = new LineChart.State();
    App<Object> app = new App<>(
            new Object(),
            ignored -> col()
                .wFull()
                .hFull()
                .child(LineChart.lineChart(
                        List.of(new LineChart.Series("huge", huge)),
                        LineChart.options().area().crosshair(state))
                    .key("huge")
                    .h(80))
                .child(LineChart.lineChart(
                        List.of(new LineChart.Series("one", one)),
                        LineChart.options().area().range(0, 1))
                    .key("one")
                    .h(80))
                .child(LineChart.lineChart(List.of(new LineChart.Series("flat", flat)))
                    .key("flat")
                    .h(80))
                .child(LineChart.lineChart(List.of(new LineChart.Series("tiny", tiny)))
                    .key("tiny")
                    .h(60))
                .child(LineChart.lineChart(List.of(new LineChart.Series("none", none)))
                    .key("none")
                    .h(40))
                .child(LineChart.sparkline(one).key("spark-one"))
                .child(LineChart.sparkline(new LineChart.Samples(2)).key("spark-empty")))
        .provide(Texts.CURRENT, ignored -> new GermanTexts());
    Script.run(
        "size 400 400\nframe\nmove #plot in #huge at left+1,top+1\nframe\nleave\nframe", app, out);

    String dump = app.tree().dump();
    assertTrue(line(dump, "#series-0").contains("label=\"huge\""), dump);
    assertTrue(line(dump, "label=\"one\"").endsWith("value=\"5\""), dump);
    assertTrue(line(dump, "label=\"flat\"").endsWith("value=\"7\""), dump);
    assertTrue(dump.contains("\"Keine Daten\""), dump);
    assertTrue(line(dump, "#spark-one").endsWith("value=\"5\""), dump);
    assertFalse(line(dump, "#spark-empty").contains("value="), dump);
    assertFalse(dump.contains("#crosshair"), "the crosshair goes with the pointer");
    assertTrue(line(dump, "label=\"tiny\"").endsWith("value=\"2\""), dump);

    // the crosshair's panel: on the side with more room, else as far inside the plot as it fits
    assertEquals(58, LineChart.beside(50, 100, 300, 8));
    assertEquals(142, LineChart.beside(250, 100, 300, 8));
    assertEquals(20, LineChart.beside(60, 100, 120, 8), "no room on either side");
    assertEquals(0, LineChart.beside(60, 200, 120, 8), "wider than the plot");
  }
}
