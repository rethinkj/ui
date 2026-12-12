package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Button.button;
import static com.rethinkj.ui.kit.Checkbox.checkbox;
import static com.rethinkj.ui.kit.DataGrid.dataGrid;
import static com.rethinkj.ui.kit.TextField.textField;
import static com.rethinkj.ui.kit.Toggle.toggle;
import static com.rethinkj.ui.testing.Elements.bounds;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.Button.Variant;
import com.rethinkj.ui.kit.DataGrid.Align;
import com.rethinkj.ui.kit.DataGrid.Column;
import com.rethinkj.ui.render.Pixels;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Every focusable component draws its focus ring in its own theme, whatever the app's is. */
class FocusRingTest implements NeedsText {

  @TempDir
  Path out;

  /** The focusable components of the kit in one theme, on that theme's window color. */
  private static El panel(Theme t) {
    List<Column> columns = List.of(new Column("id", 60, Align.RIGHT, true, String::valueOf));
    return Theme.CURRENT.with(
        t,
        () -> col()
            .grow(1)
            .padding(t.space().xl())
            .gap(t.space().xl())
            .fill(t.surface().window())
            .children(
                button(Variant.SECONDARY, "Save", () -> {}),
                checkbox(false, "Read only", () -> {}),
                toggle(false, "Autocommit", () -> {}),
                textField("", v -> {}).label("Name"),
                dataGrid(
                        columns,
                        3,
                        DataGrid.options().select(new DataGrid.Selection(DataGrid.Mode.ROWS)))
                    .label("Rows")
                    .h(80)));
  }

  @Test
  void twoThemesOnScreenEachDrawTheirOwnRing() {
    App<Object> app = new App<>(
        new Object(), s -> row().wFull().hFull().children(panel(Theme.DARK), panel(Theme.LIGHT)));
    app.textRendering(TextRendering.LINUX);
    app.focusRing(0xFFFF00FF); // the app's color, which no component may show
    app.resize(640, 420, 1);
    app.frame();
    for (int i = 0; i < 10; i++) {
      app.keyDown(new Key("Tab", 0, false));
      app.frame();
      Theme t = i < 5 ? Theme.DARK : Theme.LIGHT;
      El focused = app.focused();
      var box = bounds(app, focused);
      // The middle of the ring's top edge, which is straight for every component, past its gap.
      Pixels pixels = app.render().pixels();
      int x = Math.round(box.x() + box.width() / 2);
      int y = (int) Math.ceil(box.y() - focused.focusRingGap() - 2);
      assertEquals(
          hex(t.accent().edge()),
          hex(pixels.argb(x, y)),
          "the ring of " + focused.role() + " in the " + (i < 5 ? "dark" : "light") + " theme");
    }
  }

  /** A primary button that fills a clip has its ring inside, apart from its fill by the surface. */
  @ParameterizedTest
  @ValueSource(strings = {"dark", "light"})
  void aClippedPrimaryButtonShowsItsInnerRingClearly(String name) throws IOException {
    Theme t = name.equals("dark") ? Theme.DARK : Theme.LIGHT;
    App<Object> app = new App<>(
            new Object(),
            s -> col()
                .wFull()
                .hFull()
                .padding(t.space().l())
                .fill(t.surface().window())
                .child(col()
                    .wFull()
                    .clip()
                    .fill(t.surface().window())
                    .child(button(Variant.PRIMARY, "Save", () -> {}).wFull())))
        .provide(Theme.CURRENT, s -> t);
    app.textRendering(TextRendering.LINUX);
    String image = "focus-ring-clipped-" + name + "-2x";
    Golden.assertSnaps(
        "", Script.run("size 200 64 scale 2\nframe\nkey Tab\nframe\nsnap " + image, app, out));
  }

  private static String hex(int argb) {
    return String.format("%08X", argb);
  }
}
