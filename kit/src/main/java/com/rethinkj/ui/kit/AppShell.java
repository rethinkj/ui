package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.vector;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Image;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.Vector;
import com.rethinkj.ui.WindowState;
import com.rethinkj.ui.render.Pixels;
import java.util.List;

/**
 * A frameless window with a decorated {@link TitleBar} above an inset workspace. Give the app
 * a {@link ThemePreset} through {@link Theme#CURRENT} to color the entire view, including its
 * menus and dialogs. {@link ThemePreset#DEFAULT} is Graphite.
 */
public final class AppShell {
  private AppShell() {}

  /** How the space between the title bar's controls and the frame around the cards look. */
  public enum Decoration {
    PLAIN,
    WAVE,
    ORBIT
  }

  /** A shell with the Orbit decoration and no extra title bar controls. */
  public static El appShell(El icon, String title, El content) {
    return appShell(icon, title, List.of(), List.of(), Decoration.ORBIT, content);
  }

  /**
   * The shell with the app's controls after the title and before the window buttons, as in
   * {@link TitleBar#titleBar(El, String, List, El, List)}. The decoration takes only the remaining
   * width and leaves it draggable. Pass a card, a row of cards or a {@link Split#cards} as content.
   */
  public static El appShell(
      El icon, String title, List<El> start, List<El> end, Decoration decoration, El content) {
    Theme theme = Theme.CURRENT.get();
    float gap = theme.space().m() + theme.space().xs();
    int window = theme.surface().window();
    El middle =
        ornament(theme, decoration).grow(1).basis(0).minSize(0, 0).hFull().inert();
    El brand =
        El.row().align(Style.Align.CENTER).gap(gap).padding(0, theme.space().m());
    if (icon != null) {
      float size = theme.space().xxl();
      brand.child(el().size(size, size).shrink(0).child(icon));
    }
    if (title != null && !title.isBlank()) {
      brand.child(Label.label(Label.Variant.SECTION, title)
          .ellipsis()
          .minSize(0, 0)
          .color(
              WindowState.CURRENT.get().active()
                  ? theme.text().primary()
                  : theme.text().muted()));
    }
    El header = TitleBar.titleBar(brand, null, null, start, middle, end).fill(0);
    El shell = col().wFull().hFull().fill(window);
    if (decoration == Decoration.ORBIT) {
      shell.background(
          Background.linear(Len.ZERO, Len.ZERO, Len.ZERO, Len.percent(0.7f), tint(theme), window));
    }
    return shell.children(
        header,
        col()
            .grow(1)
            .minSize(0, 0)
            .padding(0, gap, gap, gap)
            .child(content.grow(1).minSize(0, 0)));
  }

  /** A softly inset sidebar for Orbit, flush with the frame for the other decorations. */
  public static El sidebar(Decoration decoration, El... parts) {
    Theme theme = Theme.CURRENT.get();
    El sidebar = Card.flush(parts).shadow(List.of()).border(0, 0).radius(0).fill(0);
    if (decoration == Decoration.ORBIT) {
      sidebar
          .radius(theme.radius().large())
          .fill(Colors.mix(theme.surface().panel(), theme.surface().window(), 0.3))
          .border(theme.size().stroke(), theme.border().subtle());
    }
    return sidebar;
  }

  static int tint(Theme theme) {
    return Colors.mix(theme.surface().window(), theme.surface().navigation(), 0.5);
  }

  static El ornament(Theme theme, Decoration decoration) {
    if (decoration == Decoration.PLAIN) {
      return el();
    }
    int edge = theme.accent().edge();
    float strength = theme.caption().glow();
    return vector(decoration == Decoration.ORBIT ? Lines.ORBIT : Lines.WAVE)
        .fit(Image.Fit.FILL)
        .color(edge)
        .opacity(strength)
        .background(Background.radial(
            Len.percent(0.5f),
            Len.percent(0.5f),
            Len.percent(0.5f),
            Len.percent(1),
            Colors.alpha(edge, 0.3f),
            Colors.alpha(edge, 0)));
  }

  // The atlas caches each of these two masks at the size and color it was drawn at. Sample
  // columns so even a very short gap gets its own smooth curves, without stretching a bitmap.
  private enum Lines implements Vector {
    WAVE,
    ORBIT;

    @Override
    public float width() {
      return 1;
    }

    @Override
    public float height() {
      return 1;
    }

    @Override
    public boolean usesCurrentColor() {
      return true;
    }

    @Override
    public Pixels rasterize(int width, int height, int color) {
      byte[] pixels = new byte[width * height * 4];
      double rise = Math.min(1, width / (height * 4.0));
      for (int x = 0; x < width; x++) {
        double u = (x + 0.5) / width;
        double fade = Math.min(1, Math.min(u, 1 - u) * 5);
        double wave = Math.sin(Math.TAU * (u - 0.16));
        if (this == ORBIT) {
          ribbon(
              pixels,
              width,
              height,
              x,
              color,
              fade,
              0.29 + rise * 0.46 * wave,
              0.53 * Math.cos(Math.PI * (u + 0.07)),
              13);
          ribbon(
              pixels,
              width,
              height,
              x,
              color,
              fade * 0.8,
              0.84 - rise * 0.66 * Math.cos(Math.TAU * (u - 0.62)),
              0.31 * Math.sin(Math.TAU * (u - 0.16)),
              9);
        } else {
          ribbon(
              pixels,
              width,
              height,
              x,
              color,
              fade,
              0.5 + rise * (1.1 - 2.2 * u - 0.45 * Math.sin(Math.TAU * u)),
              0.46,
              13);
        }
      }
      return new Pixels(width, height, pixels);
    }

    private static void ribbon(
        byte[] pixels,
        int width,
        int height,
        int x,
        int color,
        double alpha,
        double center,
        double spread,
        int count) {
      double radius = height / 104.0;
      for (int i = 0; i < count; i++) {
        double y = height * (center + spread * (2.0 * i / (count - 1) - 1));
        int from = Math.max(0, (int) Math.floor(y - radius));
        int to = Math.min(height, (int) Math.ceil(y + radius));
        for (int row = from; row < to; row++) {
          double coverage = Math.min(row + 1.0, y + radius) - Math.max(row, y - radius);
          int offset = (row * width + x) * 4;
          pixels[offset] = (byte) Colors.red(color);
          pixels[offset + 1] = (byte) Colors.green(color);
          pixels[offset + 2] = (byte) Colors.blue(color);
          pixels[offset + 3] = (byte) Math.max(
              pixels[offset + 3] & 255, Math.round(Colors.alpha(color) * coverage * alpha));
        }
      }
    }
  }
}
