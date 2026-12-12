package com.rethinkj.ui.examples;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.kit.AppIcon;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.svg.Svg;
import com.rethinkj.ui.window.Window;
import com.rethinkj.ui.window.WindowIcon;

/**
 * Who an example is to the system: its app id, {@code com.rethinkj.ui.examples.<class>}, under
 * which the taskbar gives it a button of its own, and its icon, a rounded square of its color with
 * a symbol.
 */
final class Identity {

  // The examples' own colors, for their icons and marks. They are not the kit's: an app has a
  // color of its own, and the themes do not use these.

  /** Notes and Showcase. */
  static final int VIOLET = Colors.rgb(0x7C3AED);

  /** Documents and the orders of DataBrowser. */
  static final int BLUE = Colors.rgb(0x2563EB);

  /** Manual. */
  static final int TEAL = Colors.rgb(0x0F766E);

  /** Settings and Workbench. */
  static final int SLATE = Colors.rgb(0x475569);

  /** ConnectionDialog. */
  static final int GREEN = Colors.rgb(0x16A34A);

  /** The icon of LightSwitch. */
  static final int AMBER = Colors.rgb(0xD97706);

  /** The lamp of LightSwitch. */
  static final int YELLOW = Colors.rgb(0xFACC15);

  private Identity() {}

  private static final Svg LAYERS = Svg.parse("""
      <svg xmlns="http://www.w3.org/2000/svg" width="32" height="32" viewBox="0 0 32 32" fill="currentColor">
        <path d="M1 7.5 16 0 31 7.5 16 15Z"/>
        <path d="M1 11.6 16 19.1 31 11.6V17L16 24.5 1 17Z" opacity=".85"/>
        <path d="M1 20.5 16 28 31 20.5V25L16 32 1 25Z" opacity=".6"/>
      </svg>
      """);

  static El layers() {
    return El.vector(LAYERS).wFull().hFull().color(Theme.CURRENT.get().accent().edge());
  }

  /** Sets the example's identity and returns window options with its icon. */
  static Window.Options options(Class<?> example, String name, int color, Symbol symbol) {
    Window.identity("com.rethinkj.ui.examples." + example.getSimpleName(), name);
    return Window.options().icon(icon(color, symbol));
  }

  static WindowIcon icon(int color, Symbol symbol) {
    return WindowIcon.of(size -> AppIcon.appIcon(size, color, symbol));
  }
}
