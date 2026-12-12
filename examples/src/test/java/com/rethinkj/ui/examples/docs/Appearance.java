package com.rethinkj.ui.examples.docs;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.kit.AppShell;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.ThemeChooser;
import com.rethinkj.ui.kit.ThemePreset;
import java.util.List;

// docs:start appearance
final class Appearance {
  ThemePreset preset = ThemePreset.DEFAULT;
  AppShell.Decoration decoration = AppShell.Decoration.ORBIT;

  App<Appearance> app() {
    return new App<>(this, Appearance::view).provide(Theme.CURRENT, state -> state.preset.dark());
  }

  void choose(ThemePreset value) {
    preset = value;
  }

  void decorate(AppShell.Decoration value) {
    decoration = value;
  }

  El view() {
    El settings = Card.card(
        ThemeChooser.themeChooser(preset, this::choose),
        ThemeChooser.decorationChooser(decoration, this::decorate));
    return AppShell.appShell(null, "Appearance", List.of(), List.of(), decoration, settings);
  }
}
// docs:end appearance
