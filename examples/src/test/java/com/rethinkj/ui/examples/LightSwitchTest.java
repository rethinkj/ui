package com.rethinkj.ui.examples;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class LightSwitchTest {

  /** Runs the example's {@code main} on {@code light-switch.txt}; see {@link Snaps#check}. */
  @Test
  void theScriptShowsTheStoredFrames() throws IOException {
    Snaps.check("light-switch", LightSwitch::main);
    assertTrue(
        Snaps.line("light-switch", "light-switch-off", "role=switch").endsWith(" checked=false"));
    assertTrue(
        Snaps.line("light-switch", "light-switch-on", "role=switch").endsWith(" checked"),
        "a press leaves the focus where it was: nowhere");

    Path lightOut = Path.of("target/light-switch-light");
    Snaps.clear(lightOut);
    App<LightSwitch> app =
        new App<>(new LightSwitch(), LightSwitch::view).provide(Theme.CURRENT, s -> Theme.LIGHT);
    app.textRendering(TextRendering.LINUX);
    Script.run(Snaps.script("light-switch"), app, lightOut);
    Snaps.comparePair(lightOut, "light-switch-on", "light-switch-on-light");
  }
}
