package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import java.util.Objects;
import java.util.function.Supplier;

/** The content inside a menu item or list option; the component supplies its text and marks. */
final class PassiveContent {

  private PassiveContent() {}

  static Supplier<El> image(com.rethinkj.ui.Image image) {
    Objects.requireNonNull(image, "image");
    return () -> {
      float side = Theme.CURRENT.get().size().icon();
      return El.image(image).size(side, side).fit(com.rethinkj.ui.Image.Fit.CONTAIN);
    };
  }

  static int text(Theme theme, boolean enabled) {
    return enabled ? theme.text().primary() : theme.text().disabled();
  }

  static int muted(Theme theme, boolean enabled) {
    return enabled ? theme.text().muted() : theme.text().disabled();
  }

  static El leading(Theme theme, El child) {
    return el().w(theme.size().icon()).shrink(0).center().child(child);
  }

  /** A filter entry's custom element may be wider than an icon. */
  static El flexibleLeading(Theme theme, El child) {
    return el().minSize(theme.size().icon(), 0).shrink(0).center().child(child);
  }

  /** Align choices with the value and chevron in the field above them. */
  static El choice(Theme theme, El leading, El text, El... trailing) {
    float inset = theme.space().s();
    return row(theme, leading == null ? null : flexibleLeading(theme, leading), text, trailing)
        .padding(
            0,
            Math.max(0, Select.endPadding(theme) - inset),
            0,
            Math.max(0, theme.space().m() - inset))
        .gap(leading == null ? theme.space().m() : inset);
  }

  static El row(Theme theme, El leading, El text, El... trailing) {
    return El.row()
        .wFull()
        .hFull()
        .padding(0, theme.space().m())
        .gap(theme.space().m())
        .align(Style.Align.CENTER)
        .children(leading, text.grow(1))
        .children(trailing);
  }
}
