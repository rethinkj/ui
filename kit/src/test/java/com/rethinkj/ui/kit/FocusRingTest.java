package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Button.button;
import static com.rethinkj.ui.kit.Checkbox.checkbox;
import static com.rethinkj.ui.kit.DataGrid.dataGrid;
import static com.rethinkj.ui.kit.TextField.textField;
import static com.rethinkj.ui.kit.Toggle.toggle;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.Button.Variant;
import com.rethinkj.ui.kit.DataGrid.Align;
import com.rethinkj.ui.kit.DataGrid.Column;
import com.rethinkj.ui.render.Pixels;
import com.rethinkj.ui.render.Png;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Every focusable component draws its focus ring in its own theme, whatever the app's is. */
class FocusRingTest {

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
    NeedsText.assumeLoaded();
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
      float[] at = position(app.tree(), focused, 0, 0);
      assertNotNull(at, "focused: " + focused);
      // The middle of the ring's top edge, which is straight for every component, past its gap.
      Pixels pixels = app.render().pixels();
      int x = Math.round(at[0] + focused.width() / 2);
      int y = (int) Math.ceil(at[1] - focused.focusRingGap() - 2);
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
    NeedsText.assumeLoaded();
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
    Script.run("size 200 64 scale 2\nframe\nkey Tab\nframe\nsnap " + image, app, out);
    Golden.assertMatches(
        image,
        Png.decode(Files.readAllBytes(out.resolve(image + ".png"))),
        Files.readString(out.resolve(image + ".tree.txt")));
  }

  /** The window position of {@code target}'s top left corner, or null if it is not below. */
  private static float[] position(El el, El target, float parentX, float parentY) {
    float x = parentX + el.x();
    float y = parentY + el.y();
    if (el == target) {
      return new float[] {x, y};
    }
    for (El child : el.children()) {
      float[] found = position(child, target, x, y);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  private static String hex(int argb) {
    return String.format("%08X", argb);
  }
}
