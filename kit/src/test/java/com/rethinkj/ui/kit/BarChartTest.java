package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.StructureTest.line;
import static com.rethinkj.ui.kit.StructureTest.rect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.render.Png;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Layout, tree dump and stored look of {@link BarChart}. */
class BarChartTest {

  @TempDir
  Path out;

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  @Test
  void clicksAndKeysChooseIndividualSegmentsAndAnExternalSelectionJustShows() throws IOException {
    List<BarChart.Selection> choices = new java.util.ArrayList<>();
    var app = new App<>(
        choices,
        state -> BarChart.barChart(
                List.of("A", "B"),
                List.of(new BarChart.Series("X", 12, Double.NaN), new BarChart.Series("Y", 24, -6)),
                BarChart.options()
                    .stacked()
                    .horizontal()
                    .select(state.isEmpty() ? null : state.getLast(), state::add))
            .key("bars"));
    Script.run("size 380 160\nframe\nkey Tab\nkey Space\nframe", app, out);
    assertEquals(List.of(new BarChart.Selection(0, 0)), choices);
    Script.run("press #bar-0-1\nframe\nkey ArrowRight\nframe", app, out);
    assertEquals(
        List.of(
            new BarChart.Selection(0, 0),
            new BarChart.Selection(0, 1),
            new BarChart.Selection(1, 1)),
        choices);
    assertTrue(line(app.tree().dump(), "#bar-1-1").contains(" selected"));
    app.post(() -> choices.add(new BarChart.Selection(0, 1)));
    Script.run("await\nframe\npress #bar-0-1\nframe", app, out);
    assertTrue(line(app.tree().dump(), "#bar-0-1").contains(" selected"));
    assertEquals(4, choices.size(), "no feedback loop or repeat on a second click");
  }

  @Test
  void drawsGroupedStackedAndHorizontalBars() throws IOException {
    Theme theme = Theme.DARK;
    List<String> hours = List.of("08:00", "10:00", "12:00", "14:00");
    App<Object> app = new App<>(
        new Object(),
        ignored -> col()
            .wFull()
            .hFull()
            .padding(theme.space().l())
            .gap(theme.space().xl())
            .fill(theme.surface().panel())
            .child(row()
                .wFull()
                .h(200)
                .gap(theme.space().xl())
                .child(BarChart.barChart(
                        hours,
                        List.of(
                            new BarChart.Series("Reads", 120, 340, 280, Double.NaN),
                            new BarChart.Series("Writes", 40, 90, 150, 60)))
                    .key("grouped")
                    .label("Queries per hour"))
                .child(BarChart.barChart(
                        hours,
                        List.of(
                            new BarChart.Series("Inserts", 30, 55, 20, 45),
                            new BarChart.Series("Updates", 25, 30, 35, 15),
                            new BarChart.Series("Deletes", -10, -5, -25, -8)),
                        BarChart.options().stacked().format(v -> Ticks.plain(v) + "k"))
                    .key("stacked")
                    .label("Changes per hour")))
            .child(BarChart.barChart(
                    List.of("orders", "customers", "order_items_archive_2025", "products"),
                    List.of(new BarChart.Series("Rows", 1.25e6, 3.4e5, 2.1e6, 8e4)),
                    BarChart.options().horizontal())
                .key("horizontal")
                .label("Rows per table")
                .h(180)));
    app.textRendering(TextRendering.LINUX);

    String image = "bar-chart-dark-2x";
    Script.run("size 640 440 scale 2\nframe\nkey Tab\nframe\nsnap " + image, app, out);

    String tree = Files.readString(out.resolve(image + ".tree.txt"));
    Golden.assertMatches(image, Png.decode(Files.readAllBytes(out.resolve(image + ".png"))), tree);

    assertNull(app.focused(), "a chart takes no focus");
    assertTrue(line(tree, "#grouped").contains("role=figure label=\"Queries per hour\""), tree);
    assertTrue(
        line(tree, "#bar-1-0").contains("label=\"10:00, Reads\"")
            && line(tree, "#bar-1-0").endsWith(" value=\"340\""),
        tree);
    String grouped = tree.substring(tree.indexOf("#grouped"), tree.indexOf("#stacked"));
    assertFalse(grouped.contains("#bar-3-0 "), "NaN draws no bar");
    assertTrue(line(tree, "12:00, Deletes").endsWith(" value=\"-25k\""), tree);
    // the negative segment hangs below the positive ones of its stack
    float[] positive = rect(line(tree, "12:00, Inserts"));
    float[] negative = rect(line(tree, "12:00, Deletes"));
    assertTrue(negative[1] >= positive[1] + positive[3], tree);
    // a horizontal bar grows to the right from the zero line on the left
    float[] small = rect(line(tree, "products, Rows"));
    float[] large = rect(line(tree, "order_items_archive_2025, Rows"));
    assertTrue(Math.abs(small[0] - large[0]) < 0.5 && large[2] > 20 * small[2], tree);
  }

  @Test
  void extremeValuesDrawWithoutBreaking() throws IOException {
    App<Object> app = new App<>(
            new Object(),
            ignored -> col()
                .wFull()
                .hFull()
                .child(BarChart.barChart(
                        List.of("a"),
                        List.of(new BarChart.Series("x", 1e-310)),
                        BarChart.options().horizontal().range(0, 1e-310))
                    .key("tiny")
                    .h(80))
                .child(BarChart.barChart(
                        List.of("b"),
                        List.of(new BarChart.Series("x", 1e308), new BarChart.Series("y", 1e308)),
                        BarChart.options().stacked())
                    .key("huge")
                    .h(80))
                .child(BarChart.barChart(List.of(), List.of()).key("empty").h(40)))
        .provide(Texts.CURRENT, ignored -> new GermanTexts());
    Script.run("size 400 240\nframe", app, out);

    String dump = app.tree().dump();
    assertTrue(rect(line(dump, "label=\"a, x\""))[2] > 100, dump);
    assertTrue(rect(line(dump, "label=\"b, x\""))[3] > 10, dump);
    assertTrue(dump.contains("label=\"b, y\""), dump);
    assertTrue(dump.contains("\"Keine Daten\""), dump);
  }
}
