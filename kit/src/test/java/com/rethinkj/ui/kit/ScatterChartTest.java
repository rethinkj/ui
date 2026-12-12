package com.rethinkj.ui.kit;

import static com.rethinkj.ui.kit.StructureTest.line;
import static com.rethinkj.ui.kit.Workbench.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.ScatterChart.Point;
import com.rethinkj.ui.kit.ScatterChart.Series;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScatterChartTest {
  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  @Test
  void unorderedPointsKeepTheirIndexesAndOnlyVisiblePointsSetTheScale() throws IOException {
    var points = new Series(
        "Read",
        new Point(9, -5),
        new Point(2, 5),
        new Point(2, -5),
        new Point(-1, 1000),
        new Point(Double.NaN, 0),
        new Point(4, Double.POSITIVE_INFINITY));
    var app = new App<>(
        points,
        series -> ScatterChart.scatterChart(
                List.of(series), ScatterChart.options().window(0, 10))
            .label("Read times"));
    Script.run("size 360 200\nframe\nkey Tab\nframe", app, out);
    String tree = app.tree().dump();
    assertNull(app.focused());
    assertTrue(tree.contains("role=figure label=\"Read times\""), tree);
    assertTrue(line(tree, "#point-0-0").endsWith("value=\"(9, -5)\""), tree);
    assertEquals(3, tree.lines().filter(l -> l.contains("#point-")).count(), tree);
    assertNull(find(app, "legend"));
    El right = find(app, "point-0-0");
    El top = find(app, "point-0-1");
    El bottom = find(app, "point-0-2");
    assertTrue(right.x() > top.x());
    assertEquals(top.x(), bottom.x());
    assertEquals(right.y(), bottom.y());
    assertTrue(bottom.y() - top.y() > find(app, "plot").height() / 2);
  }

  @Test
  void overlappingBubblesShareAnAreaScaleAndASingleTooltip() throws IOException {
    int color = Theme.DARK.chart().color(3);
    var small = new Series("A", new Point(5, 6, 1), new Point(1, 11, 100)).color(color);
    var large = new Series("B", new Point(5, 6, 4), new Point(10, 0, 4));
    var app = new App<>(
            new ScatterChart.State(),
            state -> ScatterChart.scatterChart(
                List.of(small, large),
                ScatterChart.options()
                    .bubbles()
                    .hover(state)
                    .window(0, 10)
                    .range(0, 10)
                    .formatX(x -> Math.round(x) + "%")
                    .format(y -> Math.round(y) + " ms")))
        .provide(Texts.CURRENT, ignored -> new GermanTexts());
    Script.run("size 420 220\nframe\nmove #point-0-0\nframe", app, out);
    El dot = find(app, "point-0-0");
    assertEquals(2 * dot.width(), find(app, "point-1-0").width());
    assertEquals(Theme.DARK.space().xxl(), find(app, "point-1-0").width());
    assertEquals(color, dot.fill());
    assertEquals(
        color, find(app, "legend").children().getFirst().children().getFirst().fill());
    assertEquals(
        "B (5% | 6 ms) · Größe 4\nA (5% | 6 ms) · Größe 1",
        dot.overlays().getFirst().label());
    Script.run("move #point-1-1 at right-2\nframe", app, out);
    assertEquals(
        "B (10% | 0 ms) · Größe 4", find(app, "point-1-1").overlays().getFirst().label());
    Script.run("leave\nframe", app, out);
    assertFalse(app.tree().dump().contains("role=tooltip"));
  }

  @Test
  void constantCoordinatesHaveAFinitePositionAndInvalidBubblesLeaveNoData() throws IOException {
    var invalid = new Series(
        "Missing",
        new Point(1, 2, 0),
        new Point(2, 1, -1),
        new Point(3, 0, Double.NaN),
        new Point(4, -1, Double.POSITIVE_INFINITY));
    var app = new App<>(
        invalid,
        series -> El.col()
            .wFull()
            .hFull()
            .children(
                ScatterChart.scatterChart(
                        List.of(new Series("Only", List.of(new Point(Double.MIN_VALUE, 0)))))
                    .h(150),
                ScatterChart.scatterChart(
                        List.of(series), ScatterChart.options().bubbles())
                    .h(60),
                ScatterChart.scatterChart(List.of()).h(60)));
    Script.run("size 340 280\nframe", app, out);
    El plot = find(app, "plot");
    El dot = find(app, "point-0-0");
    assertEquals(plot.width() / 2, dot.x() + dot.width() / 2, 1);
    assertEquals(plot.height() / 2, dot.y() + dot.height() / 2, 1);
    assertEquals(2, app.tree().dump().lines().filter(l -> l.contains("No data")).count());
    assertThrows(IllegalArgumentException.class, () -> ScatterChart.options().window(1, 1));
    assertThrows(IllegalArgumentException.class, () -> ScatterChart.options().range(0, Double.NaN));
  }
}
