package com.rethinkj.ui.kit;

import static com.rethinkj.ui.kit.Workbench.dumpLine;
import static com.rethinkj.ui.kit.Workbench.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Background;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Script;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HeatmapTest {

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  @Test
  void onlyFiniteCellsSetTheScaleAndZeroKeepsItsColor() throws IOException {
    var app = new App<>(
            new Object(),
            ignored -> Heatmap.heatmap(
                List.of("A", "B", "C"),
                List.of(
                    new Heatmap.Row("Mon", -Double.MAX_VALUE, 0, Double.MAX_VALUE),
                    new Heatmap.Row("Tue", Arrays.asList(null, Double.POSITIVE_INFINITY)))))
        .provide(Texts.CURRENT, ignored -> new GermanTexts());
    Script.run("size 300 140\nframe\nmove #cell-1-0\nframe\nadvance 0.5\nframe", app, out);

    int low = find(app, "cell-0-0").fill();
    int high = find(app, "cell-0-2").fill();
    assertNotEquals(low, high);
    assertEquals(Colors.mix(low, high, 0.5), find(app, "cell-0-1").fill());
    assertTrue(dumpLine(app, "cell-0-1").endsWith("value=\"0\""));
    for (int column = 0; column < 3; column++) {
      var missing = find(app, "cell-1-" + column);
      assertInstanceOf(Background.Stripes.class, missing.background());
      assertTrue(dumpLine(app, missing.key()).endsWith("value=\"Keine Daten\""));
    }
    String tree = app.tree().dump();
    assertTrue(tree.contains("role=tooltip label=\"Tue, A\""), tree);
    assertTrue(tree.contains("text \"Keine Daten\""), tree);
  }

  @Test
  void fixedRangeClampsOnlyTheColorAndNarrowHeadingsKeepTheirCells() throws IOException {
    var options = Heatmap.options().range(10, 30).format(value -> (int) value + " ms");
    assertThrows(IllegalArgumentException.class, () -> options.range(1, 1));
    assertThrows(IllegalArgumentException.class, () -> options.range(0, Double.POSITIVE_INFINITY));
    var app = new App<>(
        new Object(),
        ignored -> Heatmap.heatmap(
            List.of("First", "Second", "Third", "Last reading"),
            List.of(new Heatmap.Row("Wednesday morning", 0, 10, 30, 42)),
            options));
    Script.run(
        "size 180 110\nframe\nwheel #plot 0 1000\nframe\nmove #cell-0-3\nframe\nadvance 0.5\nframe",
        app,
        out);

    var plot = find(app, "plot");
    var last = find(app, "cell-0-3");
    assertTrue(plot.width() > 100 && last.width() > 0);
    assertTrue(plot.scrollX() > 0);
    assertEquals(plot.width() + plot.scrollX(), last.x() + last.width(), 1);
    assertTrue(find(app, "columns").children().getLast().text().shortened());
    assertEquals(find(app, "cell-0-0").fill(), find(app, "cell-0-1").fill());
    assertEquals(find(app, "cell-0-2").fill(), last.fill());
    assertNotEquals(find(app, "cell-0-0").fill(), last.fill());
    String tree = app.tree().dump();
    assertTrue(tree.contains("role=tooltip label=\"Wednesday morning, Last reading\""), tree);
    assertTrue(tree.contains("text \"42 ms\""), tree);
    assertTrue(tree.contains("text \"10 ms\"") && tree.contains("text \"30 ms\""), tree);
  }

  @Test
  void uniformDataGetsOneSwatchAndValuesOutsideTheMatrixDoNotCount() throws IOException {
    var app = new App<>(
        new Object(),
        ignored ->
            Heatmap.heatmap(List.of("Mon", "Tue"), List.of(new Heatmap.Row("Reads", 7, 7, 99))));
    Script.run("size 220 100\nframe", app, out);
    var legend = find(app, "legend");
    assertEquals(2, legend.children().size());
    assertEquals(find(app, "cell-0-0").fill(), legend.children().getFirst().fill());
    assertTrue(legend.dump().contains("\"7\""));

    var empty = new App<>(
        new Object(),
        ignored ->
            Heatmap.heatmap(List.of("Mon"), List.of(new Heatmap.Row("Reads", Double.NaN, 99))));
    Script.run("size 220 100\nframe", empty, out);
    assertTrue(empty.tree().dump().contains("\"No data\""));
    assertNull(find(empty, "legend"));
  }
}
