package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.testing.NeedsText;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Bars, running bars, lines, spinners and a busy button: what a dump says and how they move. */
class ProgressTest {

  /** What the views show. */
  static final class Shown {
    double fraction = Double.NaN; // running
    boolean busy = true;
    int pressed;
  }

  private static void run(App<?> app, String steps) throws IOException {
    Script.run("size 320 200\nframe\n" + steps + "\nframe", app, Path.of("target/progress-test"));
  }

  @Test
  void theValueIsInWholePercentAndHundredOnlyWhenDone() {
    assertEquals("0%", Progress.percent(Double.NaN));
    assertEquals("0%", Progress.percent(-1));
    assertEquals("42%", Progress.percent(0.42));
    assertEquals("99%", Progress.percent(0.999));
    assertEquals("100%", Progress.percent(1));
    assertEquals("100%", Progress.percent(7));
  }

  @Test
  void theGradientChangesColorSmoothlyWhenWorkFails() {
    Progress.State[] state = {Progress.State.NORMAL};
    App<Progress.State[]> app = new App<>(
        state, s -> col().child(Progress.bar(0.5, s[0], Progress.Track.HATCHED).w(100)));
    app.resize(100, 20, 1);
    app.frame();
    int running = app.render().pixels().argb(25, 2);
    state[0] = Progress.State.ERROR;
    app.invalidate();
    app.frame();
    app.advance(0.05);
    app.frame();
    int changing = app.render().pixels().argb(25, 2);
    app.advance(1);
    app.frame();
    assertNotEquals(running, changing);
    assertNotEquals(app.render().pixels().argb(25, 2), changing);
  }

  @Test
  void aDumpSaysRoleValueAndStateAndNothingTakesTheFocus() throws IOException {
    NeedsText.assumeLoaded();
    App<Object> app = new App<>(
        new Object(),
        s -> col()
            .gap(8)
            .children(
                Progress.bar(0.42).key("bar").label("Export"),
                Progress.bar(0.5, Progress.State.ERROR).key("failed"),
                Progress.indeterminate().key("running"),
                Progress.labeled("orders.csv", 0.25, "20 MB of 80 MB").key("labeled"),
                Progress.spinner().key("spinner")));
    run(app, "key Tab");
    String dump = app.tree().dump();
    assertTrue(StructureTest.line(dump, "#bar").contains("role=progressbar label=\"Export\""));
    assertTrue(StructureTest.line(dump, "#bar").endsWith(" value=\"42%\""), dump);
    assertTrue(StructureTest.line(dump, "#failed").endsWith(" invalid value=\"50%\""), dump);
    assertFalse(StructureTest.line(dump, "#running").contains("value="), dump);
    assertTrue(
        StructureTest.line(dump, "#labeled").contains("role=progressbar label=\"orders.csv\""),
        dump);
    assertTrue(
        StructureTest.line(dump, "#spinner").contains("role=progressbar label=\"Loading\" "), dump);
    assertNull(app.focused(), "none takes the focus");
    assertTrue(app.isMoving(), "the running bar and the spinner go round");
  }

  @Test
  void aBusyButtonKeepsItsPlaceForTabButTakesNoPress() throws IOException {
    NeedsText.assumeLoaded();
    Shown s = new Shown();
    App<Shown> app = new App<>(
        s,
        st -> col()
            .child(Button.button(
                    Button.Variant.PRIMARY,
                    "Run",
                    () -> st.pressed++,
                    Button.options()
                        .icon(Symbol.PLAY)
                        .state(st.busy ? Button.State.BUSY : Button.State.READY)
                        .progress(st.fraction))
                .key("run")));
    run(app, "key Tab\nframe\nkey Enter\nframe\npress role=button busy");
    assertEquals(0, s.pressed);
    assertEquals("run", app.focused().key());
    String dump = app.tree().dump();
    assertTrue(StructureTest.line(dump, "#run").contains(" busy"), dump);
    assertTrue(dump.contains("role=progressbar label=\"Loading\""), dump);

    // With a progress, a ring stands in place of the spinner.
    s.fraction = 0.75;
    app.invalidate();
    run(app, "");
    dump = app.tree().dump();
    assertFalse(dump.contains("label=\"Loading\""), dump);
    assertTrue(
        dump.lines().anyMatch(l -> l.contains("role=progressbar ") && l.endsWith(" value=\"75%\"")),
        dump);

    s.busy = false;
    app.invalidate();
    run(app, "press role=button label=\"Run\"");
    assertEquals(1, s.pressed);
    assertFalse(StructureTest.line(app.tree().dump(), "#run").contains(" busy"));
    assertFalse(app.isMoving(), "no spinner, nothing goes round");
  }

  @Test
  void theIconOfADoneDownloadShowsWithoutTheRingOverIt() throws IOException {
    NeedsText.assumeLoaded();
    Shown s = new Shown();
    s.fraction = 0.6;
    App<Shown> app = new App<>(
        s,
        st -> col()
            .child(Button.icon(
                Button.Variant.GHOST,
                Symbol.ARROW_DOWNLOAD,
                "Download update",
                () -> {},
                Button.options()
                    .state(st.busy ? Button.State.BUSY : Button.State.READY)
                    .progress(st.fraction))));
    run(app, "advance 1");
    s.busy = false;
    app.invalidate();
    app.frame();
    String dump = app.tree().dump();
    assertFalse(dump.contains("exiting"), dump);
  }

  @Test
  void enterOnABusyButtonDoesNotPressADialogsDefaultButton() throws IOException {
    NeedsText.assumeLoaded();
    int[] saved = {0};
    App<Object> app = new App<>(new Object(), x -> {
      El refresh = Button.button(
              Button.Variant.SECONDARY,
              "Refresh",
              () -> {},
              Button.options().state(Button.State.BUSY))
          .key("refresh");
      El save = Button.button(Button.Variant.PRIMARY, "Save", () -> saved[0]++);
      return col()
          .wFull()
          .hFull()
          .overlay(Dialog.dialog("Edit", refresh, java.util.List.of(save), save, () -> {}));
    });
    run(app, "focus #refresh\nframe\nkey Enter\nkey Space\nframe");
    assertEquals("refresh", app.focused().key());
    assertEquals(0, saved[0]);
  }
}
