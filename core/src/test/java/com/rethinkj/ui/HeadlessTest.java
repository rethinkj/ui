package com.rethinkj.ui;

import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
import org.junit.jupiter.api.Test;

class HeadlessTest {

  @Test
  void rendersTheSwitchOff() {
    TextLibraries.assumeLoaded();
    Headless.Frame frame =
        Headless.render(Examples.lightSwitch(false), 200, 120, 1, TextRendering.LINUX);
    Golden.assertMatches("switch-off", frame.pixels(), frame.tree());
  }

  @Test
  void rendersLineSegments() {
    Headless.Frame frame = Headless.render(Examples.lines(), 240, 120, 1);
    Golden.assertMatches("lines", frame.pixels(), frame.tree());
  }

  @Test
  void rendersBandsAndASegmentSpaceThatStretchesWithItsElement() {
    Headless.Frame frame = Headless.render(Examples.bands(), 240, 100, 1);
    Golden.assertMatches("bands", frame.pixels(), frame.tree());
    Headless.Frame wide = Headless.render(Examples.bands(), 320, 100, 1);
    Golden.assertMatches("bands-wide", wide.pixels(), wide.tree());
  }

  @Test
  void rendersBackdropBlur() {
    TextLibraries.assumeLoaded();
    Headless.Frame frame =
        Headless.render(Examples.backdropBlur(), 300, 160, 1, TextRendering.LINUX);
    Golden.assertMatches("backdrop-blur", frame.pixels(), frame.tree());
  }

  @Test
  void rendersImages() {
    TextLibraries.assumeLoaded();
    Headless.Frame frame = Headless.render(Examples.images(1), 320, 220, 1, TextRendering.LINUX);
    Golden.assertMatches("images", frame.pixels(), frame.tree());
  }
}
