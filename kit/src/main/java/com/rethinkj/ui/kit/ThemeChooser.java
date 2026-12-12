package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * Window previews for choosing a {@link ThemePreset} in the current light or dark mode.
 * The app keeps the selection and supplies its theme to {@link Theme#CURRENT}. Each chooser
 * is one radio group with the keys of {@link Radio#radioGroup}. A null handler disables it.
 */
public final class ThemeChooser {
  private ThemeChooser() {}

  /** Preview all six presets. A press on a different one tells the app which to use. */
  public static El themeChooser(ThemePreset selected, Consumer<ThemePreset> onSelect) {
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    boolean dark = Colors.lightness(theme.surface().panel()) < 50;
    return choices(
            theme,
            List.of(ThemePreset.values()),
            selected,
            onSelect,
            texts::themePreset,
            preset -> preview(theme, dark ? preset.dark() : preset.light()))
        .label(texts.colorPreset());
  }

  /** Edit a preset through a property. A read-only property disables the chooser. */
  public static El themeChooser(Prop<ThemePreset> preset) {
    return Prop.shown(Theme.CURRENT.get(), themeChooser(preset.get(), preset.onChange()), preset);
  }

  /** Choose the shell's decoration independently of the color preset. */
  public static El decorationChooser(
      AppShell.Decoration selected, Consumer<AppShell.Decoration> onSelect) {
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    return choices(
            theme,
            List.of(AppShell.Decoration.values()),
            selected,
            onSelect,
            texts::decoration,
            decoration -> decoration(theme, decoration))
        .label(texts.windowDecoration());
  }

  private static <T> El choices(
      Theme theme,
      List<T> values,
      T selected,
      Consumer<T> onSelect,
      Function<T, String> name,
      Function<T, El> preview) {
    boolean enabled = onSelect != null;
    float gap = theme.space().l();
    float stroke = theme.size().indicator();
    int edge = enabled ? theme.accent().edge() : theme.text().disabled();
    El group = row()
        .role("radiogroup")
        .disabled(!enabled)
        .wrap()
        .gap(gap)
        .radius(theme.radius().large());
    int index = Choices.index(values, selected);
    IntConsumer change = Choices.handler(values, onSelect);
    for (int i = 0; i < values.size(); i++) {
      T value = values.get(i);
      String text = name.apply(value);
      boolean checked = i == index;
      float icon = theme.size().icon();
      El mark = checked
          ? el().size(icon, icon)
              .shrink(0)
              .radius(icon / 2)
              .center()
              .fill(enabled ? theme.accent().color() : theme.border().divider())
              .child(Icon.icon(
                      Symbol.CHECKMARK,
                      Icon.Variant.NORMAL,
                      icon - theme.space().s())
                  .color(enabled ? theme.text().onAccent() : theme.text().disabled()))
          : null;
      El caption = row()
          .h(theme.size().controlLarge())
          .padding(0, gap)
          .gap(theme.space().s())
          .align(Style.Align.CENTER)
          .children(
              label(checked ? Label.Variant.STRONG : Label.Variant.NORMAL, text)
                  .color(enabled ? theme.text().primary() : theme.text().disabled())
                  .ellipsis()
                  .grow(1)
                  .minSize(0, 0),
              mark);
      El tile = col()
          .role("radio")
          .label(text)
          .checked(checked)
          .basis(theme.size().field() - theme.space().xxl())
          .grow(1)
          .minSize(0, 0)
          .radius(theme.radius().large())
          .clip()
          .fill(checked ? theme.surface().navigation() : theme.surface().panel())
          .border(stroke, checked ? edge : theme.border().subtle())
          .children(preview.apply(value).inert(), caption);
      if (enabled) {
        tile.cursor(Cursor.POINTER)
            .onPress(Radio.choose(change, index, i))
            .whenHovered(
                item -> item.border(stroke, checked ? edge : theme.border().strong()))
            .whenPressed(
                item -> item.fill(Theme.over(item.fill(), theme.surface().pressed())));
      }
      group.child(tile);
    }
    return Radio.keys(theme, group, values.size(), index, change);
  }

  private static El preview(Theme theme, Theme sample) {
    Theme.Spacing space = theme.space();
    float dot = theme.size().dot();
    float gap = space.m();
    int muted = sample.text().muted();
    El title = row()
        .h(theme.size().controlSmall())
        .align(Style.Align.CENTER)
        .gap(space.s())
        .children(
            line(gap, gap, sample.accent().edge()),
            line(3 * gap, dot, sample.text().primary()),
            el().grow(1),
            line(dot, dot, muted),
            line(dot, dot, muted),
            line(dot, dot, muted));
    El sidebar = col()
        .gap(space.s())
        .padding(space.s(), 0)
        .children(
            line(4 * gap, dot, muted),
            row()
                .fill(sample.surface().navigation())
                .radius(theme.radius().small())
                .padding(space.s())
                .child(line(4 * gap, dot, sample.accent().edge())),
            line(3 * gap, dot, muted));
    El work = col()
        .grow(1)
        .basis(0)
        .minSize(0, 0)
        .clip()
        .fill(sample.surface().panel())
        .radius(theme.radius().small())
        .padding(gap)
        .gap(space.s())
        .children(
            row()
                .align(Style.Align.CENTER)
                .gap(space.s())
                .children(
                    line(3 * gap, dot, sample.code().keyword()),
                    line(2 * gap, dot, muted),
                    el().grow(1),
                    line(3 * gap, space.l(), sample.accent().color())),
            line(8 * gap, dot, muted),
            line(5 * gap, dot, muted));
    return col()
        .fill(sample.surface().window())
        .padding(0, gap, gap, gap)
        .children(title, row().h(5 * gap).gap(gap).children(sidebar, work));
  }

  private static El decoration(Theme theme, AppShell.Decoration decoration) {
    float gap = theme.space().m();
    float dot = theme.size().dot();
    int muted = theme.text().muted();
    El title = row()
        .h(theme.size().control())
        .gap(theme.space().s())
        .align(Style.Align.CENTER)
        .children(
            line(gap, gap, theme.accent().edge()),
            line(3 * gap, dot, theme.text().primary()),
            AppShell.ornament(theme, decoration).basis(0).grow(1).hFull().minSize(0, 0),
            line(dot, dot, muted),
            line(dot, dot, muted),
            line(dot, dot, muted));
    El sidebar = AppShell.sidebar(
            decoration,
            line(4 * gap, dot, muted),
            line(3 * gap, dot, theme.accent().edge()))
        .padding(gap)
        .gap(theme.space().s())
        .radius(theme.radius().small());
    El work = col()
        .grow(1)
        .basis(0)
        .minSize(0, 0)
        .clip()
        .fill(theme.surface().panel())
        .padding(gap)
        .gap(theme.space().s())
        .radius(theme.radius().small())
        .children(line(7 * gap, dot, muted), line(5 * gap, dot, muted));
    return col()
        .padding(0, gap, 0, gap)
        .fill(
            decoration == AppShell.Decoration.ORBIT
                ? AppShell.tint(theme)
                : theme.surface().window())
        .children(title, row().h(theme.size().controlLarge()).gap(gap).children(sidebar, work));
  }

  private static El line(float width, float height, int color) {
    return el().size(width, height).radius(height / 2).fill(color);
  }
}
