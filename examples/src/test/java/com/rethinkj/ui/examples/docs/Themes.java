package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Badge;
import com.rethinkj.ui.kit.Button;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.HuePicker;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Menu;
import com.rethinkj.ui.kit.Segmented;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.render.GpuPresenter;
import com.rethinkj.ui.window.SystemAppearance;
import com.rethinkj.ui.window.Window;
import com.rethinkj.ui.window.WindowLoop;
import java.util.List;

// docs:start theming
/** An app whose user picks dark, light or the system's look, and an accent. */
final class Themes {

  enum Mode {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System");

    final String text;

    Mode(String text) {
      this.text = text;
    }
  }

  Mode mode = Mode.SYSTEM; // the user's choice; keep it with the app's settings
  Theme.Hue accent = Theme.Hue.BLUE;
  boolean systemDark = true; // what the system asks for, told by the loop

  Theme theme() {
    boolean dark = mode == Mode.SYSTEM ? systemDark : mode == Mode.DARK;
    return (dark ? Theme.DARK : Theme.LIGHT).withAccent(accent); // the hue's dark or light tone
  }

  void mode(Mode value) {
    mode = value;
  }

  void accent(Theme.Hue hue) {
    accent = hue;
  }

  /** Told the system's look at the start and on each change of the system's setting. */
  void appearance(SystemAppearance look) {
    if (look.scheme() != SystemAppearance.Scheme.UNKNOWN) {
      systemDark = look.dark(); // changes the look only in System mode
    }
  }

  static El view(Themes state) {
    Theme theme = Theme.CURRENT.get(); // the one the app provides
    El settings = Card.card(
            Label.label("Appearance"),
            Segmented.segmented(List.of(Mode.values()), state.mode, mode -> mode.text, state::mode)
                .key("mode"),
            Label.label("Accent"),
            HuePicker.huePicker(state.accent, state::accent).key("accent"))
        .gap(theme.space().m());
    return Frame.of(settings);
  }

  public static void main(String[] args) {
    Themes state = new Themes();
    // Each build of the view reads the theme the state chooses, so a new choice shows at once.
    App<Themes> app = new App<>(state, Themes::view).provide(Theme.CURRENT, Themes::theme);
    try (Window window = Window.open("Themes", 420, 260, Window.options());
        GpuPresenter presenter = new GpuPresenter(window)) {
      new WindowLoop(window, app, presenter).appearance(state::appearance).run();
    }
  }
}
// docs:end theming

/** An open menu using {@link Theme.Material} over colorful tiles and text. */
final class TranslucentMaterial {

  final Menu.State actions = new Menu.State();

  String chosen;

  void choose(String action) {
    chosen = action;
  }

  static Theme theme(boolean dark) {
    // docs:start material
    // opt into translucent, blurred floating surfaces; pass null to return to the opaque look
    Theme theme = dark
        ? Theme.DARK.withMaterial(Theme.Material.DARK)
        : Theme.LIGHT.withMaterial(Theme.Material.LIGHT);
    // docs:end material
    return theme;
  }

  static El view(TranslucentMaterial state) {
    Theme theme = Theme.CURRENT.get();
    List<Menu.Item> items = List.of(
        Menu.item("Run query", () -> state.choose("run")).icon(Symbol.PLAY).shortcut("Ctrl+Enter"),
        Menu.item("Format SQL", () -> state.choose("format"))
            .icon(Symbol.CODE)
            .shortcut("Ctrl+Shift+F"),
        Menu.separator(),
        Menu.item("Export CSV", () -> state.choose("export")).icon(Symbol.ARROW_DOWNLOAD),
        Menu.item("Copy link", () -> state.choose("copy")).icon(Symbol.COPY));
    El trigger = Button.button(Button.Variant.SECONDARY, "Actions", state.actions::toggle)
        .key("actions");
    El tiles = row()
        .wFull()
        .gap(theme.space().m())
        .children(
            tile(theme, 0, "Orders", "14,280 rows"),
            tile(theme, 5, "Alerts", "3 open"),
            tile(theme, 7, "Synced", "99.8 %"));
    El summary = Card.card(
            row()
                .gap(theme.space().s())
                .align(Style.Align.CENTER)
                .children(
                    Badge.badge(
                        "PRIMARY", Badge.options().kind(Badge.Kind.ACCENT).strong()),
                    Badge.badge(
                        "REPLICA", Badge.options().kind(Badge.Kind.WARNING).strong()),
                    Badge.badge(
                        "LAG 12 ms", Badge.options().kind(Badge.Kind.DANGER).strong())),
            Label.label("SELECT id, total FROM orders WHERE region = 'eu'"),
            Label.label(Label.Variant.MUTED, "Updated two seconds ago on cluster prod-eu"))
        .wFull()
        .gap(theme.space().s());
    return Frame.of(Menu.dropdown(trigger, state.actions, items), tiles, summary);
  }

  private static El tile(Theme theme, int avatarIndex, String heading, String detail) {
    int fill = theme.badge().avatars().get(avatarIndex);
    int onFill = theme.badge().onAvatar();
    return col()
        .grow(1)
        .radius(theme.radius().large())
        .fill(fill)
        .padding(theme.space().m())
        .gap(theme.space().xs())
        .children(
            Label.label(Label.Variant.STRONG, heading).color(onFill),
            Label.label(Label.Variant.SMALL, detail).color(onFill));
  }
}
