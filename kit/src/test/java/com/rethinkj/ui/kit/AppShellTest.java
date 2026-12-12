package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.WindowPart;
import com.rethinkj.ui.render.Pixels;
import com.rethinkj.ui.testing.NeedsText;
import java.util.List;
import org.junit.jupiter.api.Test;

class AppShellTest implements NeedsText {

  private int tabs;
  private final App<AppShellTest> app = new App<>(this, AppShellTest::view)
      .provide(Theme.CURRENT, state -> ThemePreset.DEFAULT.dark());

  private El view() {
    El strip = el().w(tabs * 100).hFull().onPress(() -> {});
    El actions = el().w(tabs * 30).hFull();
    return AppShell.appShell(
        null, null, List.of(strip), List.of(actions), AppShell.Decoration.ORBIT, el());
  }

  private Pixels render(int width, int count) {
    tabs = count;
    app.resize(width, 120, 1);
    app.invalidate();
    app.frame();
    return app.render().pixels();
  }

  @Test
  void orbitStaysCenteredAsControlsChangeAndCanShowThroughTabs() {
    Pixels one = render(1000, 1);
    Pixels four = render(1000, 4);
    Pixels wide = render(1200, 4);
    // Compare the strip clear of both sets of controls, relative to the window center.
    for (int x = 460; x < 640; x++) {
      for (int y = 0; y < 52; y++) {
        assertEquals(one.argb(x, y), four.argb(x, y));
        assertEquals(one.argb(x, y), wide.argb(x + 100, y));
      }
    }
    Pixels covered = render(1200, 6);
    assertEquals(covered.argb(0, 26), covered.argb(600, 26));
    assertNotEquals(wide.argb(600, 26), covered.argb(600, 26));
    app.provide(AppShell.ORBIT_BEHIND_TABS, state -> true);
    assertNotEquals(covered.argb(600, 26), render(1200, 6).argb(600, 26));
    assertEquals(WindowPart.CONTROL, app.windowPart(600, 26));
    assertEquals(WindowPart.DRAG, app.windowPart(680, 26));
  }
}
