package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.kit.StructureTest.line;
import static com.rethinkj.ui.kit.StructureTest.rect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.Histogram.Bin;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HistogramTest {

  @TempDir
  Path out;

  @Test
  void boundariesCountOnTheRightAndTheMaximumStaysInTheLastBin() {
    double[] values = {0.4, 0.1, Double.NaN, 0.3, Math.nextDown(0.3), Double.POSITIVE_INFINITY};
    assertEquals(
        List.of(new Bin(0.1, 0.2, 1), new Bin(0.2, 0.3, 1), new Bin(0.3, 0.4, 2)),
        Histogram.group(values, 0));
    double limit = Double.MAX_VALUE;
    assertEquals(
        List.of(new Bin(-limit, 0, 1), new Bin(0, limit, 3)),
        Histogram.group(new double[] {-limit, -0.0, 0, limit}, 2));
  }

  @Test
  void neighboringDoublesShareOneBinWithDistinctBounds() throws IOException {
    NeedsText.assumeLoaded();
    double next = Math.nextUp(1.0);
    var app = new App<>(
        new double[] {1, next},
        values -> Histogram.histogram(values, Histogram.options().bins(8)));
    Script.run("size 400 160\nframe", app, out);
    String tree = app.tree().dump();
    assertTrue(line(tree, "#bin-0").contains("label=\"[1, " + next + "]\""), tree);
    assertTrue(line(tree, "#bin-0").endsWith("value=\"2\""), tree);
  }

  @Test
  void rejectsInvalidCountsBoundsAndGaps() {
    var options = Histogram.options();
    assertThrows(IllegalArgumentException.class, () -> options.bins(0));
    assertThrows(IllegalArgumentException.class, () -> new Bin(0, 1, -1));
    assertThrows(IllegalArgumentException.class, () -> new Bin(0, Double.NaN, 1));
    var bins = List.of(new Bin(0, 1, 3), new Bin(2, 3, 4));
    assertThrows(IllegalArgumentException.class, () -> Histogram.histogram(bins));
  }

  @Test
  void adjacentBinsKeepTheirWidthsAndEvenAnEmptyIntervalHasATooltip() throws IOException {
    NeedsText.assumeLoaded();
    var bins = List.of(new Bin(0, 10, 2), new Bin(10, 30, 0), new Bin(30, 40, 1));
    var app = new App<>(
        bins,
        data -> Histogram.histogram(
                data, Histogram.options().formatX(x -> (long) x + " ms").format(n -> n + " hits"))
            .label("Latency"));
    Script.run("size 480 240\nframe\nmove #bin-1\nframe\nadvance 1\nframe", app, out);
    String tree = app.tree().dump();
    assertTrue(tree.contains("role=figure label=\"Latency\""), tree);
    assertTrue(tree.contains("role=tooltip label=\"[10 ms, 30 ms)\""), tree);
    assertTrue(tree.contains("text \"0 hits\""), tree);
    assertTrue(line(tree, "#bin-2").contains("label=\"[30 ms, 40 ms]\""), tree);
    float[] first = rect(line(tree, "#bin-0"));
    float[] middle = rect(line(tree, "#bin-1"));
    assertEquals(first[0] + first[2], middle[0], 1, tree);
    assertEquals(2 * first[2], middle[2], 1, tree);
    assertEquals(middle[0] + middle[2], rect(line(tree, "#bin-2"))[0], 1, tree);
  }

  @Test
  void constantValuesGetOneBarAndMissingValuesShowTheViewsEmptyText() throws IOException {
    NeedsText.assumeLoaded();
    var app = new App<>(
            new Object(),
            ignored -> col()
                .wFull()
                .hFull()
                .child(Histogram.histogram(7, 7, Double.NaN).h(130))
                .child(Histogram.histogram(Double.NEGATIVE_INFINITY, Double.NaN).h(60)))
        .provide(Texts.CURRENT, ignored -> new GermanTexts());
    Script.run("size 320 200\nframe", app, out);
    String tree = app.tree().dump();
    assertTrue(line(tree, "#bin-0").contains("label=\"7\""), tree);
    assertTrue(line(tree, "#bin-0").endsWith("value=\"2\""), tree);
    assertEquals(1, tree.lines().filter(line -> line.contains("#bin-")).count(), tree);
    assertTrue(tree.contains("\"Keine Daten\""), tree);
  }
}
