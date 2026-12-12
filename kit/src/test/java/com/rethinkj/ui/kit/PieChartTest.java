package com.rethinkj.ui.kit;

import static com.rethinkj.ui.kit.StructureTest.line;
import static com.rethinkj.ui.kit.StructureTest.rect;
import static com.rethinkj.ui.kit.Workbench.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.kit.PieChart.Slice;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PieChartTest {

  @BeforeEach
  void textLibraries() {
    TextLibraries.assumeLoaded();
  }

  @Test
  void theRingTakesPressesAndShowsTooltipsOnlyOnTheSliceUnderThePointer() {
    List<Integer> choices = new ArrayList<>();
    var app = new App<>(
        choices,
        state -> PieChart.pieChart(
            List.of(new Slice("Data", 2), new Slice("Missing", 0), new Slice("Logs", 6)),
            PieChart.options()
                .innerRadius(0.5)
                .center(El.el().size(24, 24).onPress(() -> state.add(-1)))
                .format(value -> (int) value + " GB")
                .select(state.isEmpty() ? -1 : state.getLast(), state::add)));
    app.resize(400, 240, 1);
    app.frame();
    String tree = app.tree().dump();
    assertFalse(tree.contains("Missing"));
    float[] box = rect(line(tree, "#slice-0"));
    assertEquals(box[2], box[3], tree);
    float radius = box[2] / 2;
    float x = box[0] + radius;
    float y = box[1] + radius;
    app.pointerMove(x - radius * 0.75f, y);
    app.frame();
    app.advance(1);
    app.frame();
    String tip = app.tree().dump();
    assertTrue(tip.contains("role=tooltip label=\"Logs\""), tip);
    assertTrue(tip.contains("text \"6 GB (75%)\""), tip);

    app.pointerMove(x, y);
    app.frame();
    app.advance(1);
    app.frame();
    assertFalse(app.tree().dump().contains("role=tooltip"));
    press(app, x, y);
    press(app, x, y - radius / 3);
    press(app, box[0] + 1, box[1] + 1);
    assertEquals(List.of(-1), choices, "only the center content took a press");
    press(app, x, y - radius * 0.75f);
    press(app, x + radius * 0.75f, y); // exactly on the second slice's start
    press(app, x - radius * 0.75f, y); // already selected
    assertEquals(List.of(-1, 0, 2), choices);
    assertTrue(line(app.tree().dump(), "#slice-2").contains(" selected"));
  }

  @Test
  void keysSkipMissingValuesAndOnlyUserChangesCallTheHandler() {
    List<Integer> choices = new ArrayList<>();
    int[] selected = {1};
    var app = new App<>(
        choices,
        state -> PieChart.pieChart(
            List.of(
                new Slice("A", Double.MAX_VALUE),
                new Slice("B", Double.NaN),
                new Slice("C", Double.MAX_VALUE)),
            PieChart.options().select(selected[0], index -> {
              selected[0] = index;
              state.add(index);
            })));
    app.resize(220, 380, 1);
    app.frame();
    assertTrue(line(app.tree().dump(), "#slice-2").contains("(50%)"));
    assertEquals(220, find(app, "slice-0").height());
    for (String key : List.of("Tab", "Enter", "ArrowLeft", "ArrowRight", "End", "Space", "Home")) {
      app.keyDown(new Key(key));
    }
    app.frame();
    assertEquals(List.of(0, 2, 0, 2, 0), choices);
    selected[0] = 2;
    app.invalidate();
    app.frame();
    assertTrue(line(app.tree().dump(), "#slice-2").contains(" selected"));
    assertEquals(5, choices.size());
  }

  @Test
  void hitTestingFollowsMovingBoundariesAndTheLastRemainingSliceFillsTheCircle() {
    List<Slice> slices = new ArrayList<>(List.of(new Slice("A", 1), new Slice("B", 3)));
    var app =
        new App<>(slices, PieChart::pieChart).provide(Texts.CURRENT, state -> new GermanTexts());
    app.resize(360, 240, 1);
    app.frame();
    float[] box = rect(line(app.tree().dump(), "#slice-0"));
    float x = box[0] + box[2] / 2;
    float y = box[1] + box[3] / 2;
    slices.set(0, new Slice("A", 9));
    app.invalidate();
    app.frame();
    app.advance(0.05);
    app.frame();
    float boundary = find(app, "slice-0").arcSweep();
    assertTrue(boundary > 0.25f && boundary < 0.75f);
    for (float offset : new float[] {-0.01f, 0.01f}) {
      double angle = (boundary + offset) * Math.TAU;
      app.pointerMove(x + (float) Math.sin(angle) * 70, y - (float) Math.cos(angle) * 70);
      app.frame();
      assertEquals(offset < 0 ? "slice-0" : "slice-1", app.hovered().key());
    }

    slices.set(0, new Slice("A", -1));
    app.invalidate();
    app.frame();
    assertNull(find(app, "slice-0"));
    assertTrue(line(app.tree().dump(), "#slice-1").contains("3 (100\u00a0%)"));
    assertEquals(1, find(app, "slice-1").arcSweep());
    app.pointerMove(x, y);
    app.keyDown(new Key("Tab"));
    app.frame();
    assertEquals("slice-1", app.hovered().key());
    assertNull(app.focused());

    slices.set(1, new Slice("B", Double.POSITIVE_INFINITY));
    app.invalidate();
    app.frame();
    assertTrue(app.tree().dump().contains("Keine Daten"));
    assertNull(find(app, "legend"));
  }

  private static void press(App<?> app, float x, float y) {
    app.pointerDown(x, y);
    app.pointerUp(x, y);
    app.frame();
  }
}
