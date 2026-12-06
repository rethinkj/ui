package com.rethinkj.ui.kit;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.Vector;
import com.rethinkj.ui.text.Font;
import java.util.Objects;

/**
 * An icon value that any kit component can show: a {@link Symbol} from the bundled icon font, a
 * {@link Glyph} from an app's own font ({@link #glyph}), a {@link Picture} from an image ({@link
 * #image} or {@link #mask}), or a {@link Graphic} from a scalable {@link Vector} ({@link #vector}).
 * {@link #icon(Icon, Variant, float)} turns one into an element that is as wide and as high as its
 * size and does not shrink. In a row it lines up with the text beside it when the row centers its
 * children:
 *
 * <pre>{@code
 * row().gap(theme.space().s()).align(Style.Align.CENTER).children(
 *     icon(Symbol.TABLE, Icon.Variant.MUTED), label("orders"));
 * }</pre>
 *
 * <p>A {@link Symbol} uses the theme's {@link Theme.Type#icons}, by default {@link Font#icons()},
 * which needs the artifact {@code rethinkj-ui-icons} and is loaded when the first symbol is built.
 * A {@link Glyph} takes the variant's or component's color just as a symbol does. A {@link Picture}
 * takes the variant's or component's color when {@link Picture#mask} is true (filling its alpha
 * shape with that color), and otherwise keeps its own colors and dims to 40 % opacity while
 * disabled. A {@link Graphic} takes the variant's or component's color when {@link
 * Vector#usesCurrentColor} is true, and otherwise keeps its own colors and dims to 40 % opacity
 * while disabled. A symbol or glyph has no role; a picture or graphic is an image element ({@code
 * role=img}).
 * Its {@link #label} names it in a tree dump (for a symbol, its name in lower case, {@code
 * label="chevron_right"}); one that means something by itself, such as a button with no text, gets
 * a {@code label} on the element that takes the press.
 */
public sealed interface Icon permits Symbol, Icon.Glyph, Icon.Picture, Icon.Graphic {

  /** The color of an icon. */
  enum Variant {
    /** As the text of the interface. */
    NORMAL,
    /** As secondary text: marks and icons beside names. */
    MUTED,
    /** As the text of a control that cannot be used now. */
    DISABLED,
    /** A failure or an action that destroys. */
    DANGER,
    /** Something that needs attention. */
    WARNING,
    /** Something that worked or is ready. */
    SUCCESS,
    /** An action at hand, such as running a statement: in the accent's edge. */
    ACCENT
  }

  /**
   * One glyph of an app's own font, drawn at the icon's size and colored like a {@link Symbol}.
   *
   * @param font the font that holds the glyph
   * @param codePoint the Unicode code point of the glyph in {@code font}
   * @param label what names the icon in a tree dump
   */
  record Glyph(Font font, int codePoint, String label) implements Icon {

    /** The font size a glyph's advance is measured at. */
    private static final float MEASURED = 100;

    public Glyph {
      Objects.requireNonNull(font, "font");
      if (!Character.isValidCodePoint(codePoint)) {
        throw new IllegalArgumentException("not a Unicode code point: " + codePoint);
      }
      Objects.requireNonNull(label, "label");
    }
  }

  /**
   * An image shown as an icon, fitted whole inside the icon's square. When {@code mask} is true,
   * its alpha shape is filled with the variant's or component's color like a {@link Symbol};
   * otherwise it keeps its own colors and is drawn at 40 % opacity while disabled.
   *
   * @param image the image to show
   * @param label what names the icon in a tree dump
   * @param mask true to fill the image's alpha shape with the variant's or component's color; false
   *     to keep its own colors and dim while disabled
   */
  record Picture(com.rethinkj.ui.Image image, String label, boolean mask) implements Icon {

    /**
     * The opacity of a picture icon while disabled: 40 %, as {@link Theme.Danger#disabled} is its
     * color at 40 %.
     */
    static final float DISABLED_OPACITY = 0.4f;

    public Picture {
      Objects.requireNonNull(image, "image");
      Objects.requireNonNull(label, "label");
    }

    /** A picture icon in its own colors. */
    public Picture(com.rethinkj.ui.Image image, String label) {
      this(image, label, false);
    }

    /**
     * Sets the color of a symbol, glyph, masked picture, or current-color vector element and leaves
     * fixed-color pictures and vectors alone, which keep their own colors and dim only when
     * disabled.
     */
    static El color(El icon, int color) {
      if (icon.text() != null) {
        return icon.color(color);
      }
      if (icon.image() != null && icon.maskColor() != 0) {
        return fill(icon, color);
      }
      if (icon.vector() != null && icon.vector().usesCurrentColor()) {
        return icon.color(color);
      }
      return icon;
    }

    /**
     * Fills an image element's alpha shape with {@code color}. Core reads a mask color of 0 as the
     * image's own colors, so a fully transparent 0 becomes another fully transparent color.
     */
    static El fill(El image, int color) {
      return image.color(color == 0 ? 1 : color);
    }

    /**
     * Dims an image or fixed-color vector element to the opacity of a picture that is off; leaves
     * others alone.
     */
    static El off(El icon) {
      if (icon.image() != null || (icon.vector() != null && !icon.vector().usesCurrentColor())) {
        return icon.opacity(icon.opacity() * DISABLED_OPACITY);
      }
      return icon;
    }
  }

  /**
   * A scalable {@link Vector} graphic shown as an icon, fitted whole inside the icon's square.
   * When {@link Vector#usesCurrentColor} is true it takes the variant's or component's color like a
   * {@link Symbol}; otherwise it keeps its own colors and dims to 40 % opacity while disabled.
   *
   * @param vector the vector graphic to show
   * @param label what names the icon in a tree dump
   */
  record Graphic(Vector vector, String label) implements Icon {

    public Graphic {
      Objects.requireNonNull(vector, "vector");
      Objects.requireNonNull(label, "label");
    }
  }

  /** What names this icon in a tree dump. */
  String label();

  /** One glyph of an app's own font as an icon. */
  static Glyph glyph(Font font, int codePoint, String label) {
    return new Glyph(font, codePoint, label);
  }

  /** An image as an icon, keeping its own colors and dimmed while disabled. */
  static Picture image(com.rethinkj.ui.Image image, String label) {
    return new Picture(image, label);
  }

  /**
   * A one-color image as an icon whose alpha shape is filled with the variant's or component's
   * color, including the disabled color.
   */
  static Picture mask(com.rethinkj.ui.Image image, String label) {
    return new Picture(image, label, true);
  }

  /** A scalable vector graphic as an icon. */
  static Graphic vector(Vector vector, String label) {
    return new Graphic(vector, label);
  }

  /** The icon in the text color, {@link Theme.Sizes#icon} high. */
  static El icon(Icon icon) {
    return icon(icon, Variant.NORMAL);
  }

  /** The icon in the variant's color, {@link Theme.Sizes#icon} high. */
  static El icon(Icon icon, Variant variant) {
    Theme theme = Theme.CURRENT.get();
    return icon(icon, variant, theme.size().icon());
  }

  /**
   * The icon in the variant's color, {@code size} logical pixels wide and high: for a {@link
   * Symbol}, the drawing {@link Symbol#codePoint} picks for that size; for a {@link Glyph}, that
   * glyph centered in a square of {@code size}; for a {@link Picture}, the image fitted inside that
   * square with {@link com.rethinkj.ui.Image.Fit#CONTAIN}, filled with the variant's color when
   * {@link Picture#mask} is true and otherwise dimmed while {@link Variant#DISABLED}; for a {@link
   * Graphic}, the vector fitted with {@link com.rethinkj.ui.Image.Fit#CONTAIN}, colored when {@link
   * Vector#usesCurrentColor} is true and otherwise dimmed while {@link Variant#DISABLED}.
   */
  static El icon(Icon icon, Variant variant, float size) {
    Objects.requireNonNull(icon, "icon");
    Objects.requireNonNull(variant, "variant");
    Theme theme = Theme.CURRENT.get();
    int color = switch (variant) {
      case NORMAL -> theme.text().primary();
      case MUTED -> theme.text().muted();
      case DISABLED -> theme.text().disabled();
      case DANGER -> theme.status().danger();
      case WARNING -> theme.status().warning();
      case SUCCESS -> theme.status().success();
      case ACCENT -> theme.accent().edge();
    };
    return switch (icon) {
      case Symbol symbol -> {
        String text = Character.toString(symbol.codePoint(size));
        Font font = theme.type().icons().get();
        float advance = font.shape(text, Glyph.MEASURED, 1).width() / Glyph.MEASURED;
        El el = El.text(text)
            .label(symbol.label())
            .font(font)
            .fontSize(size / Math.max(1, advance))
            .color(color)
            .shrink(0);
        // The bundled font's symbols are one em wide, as wide as the size. Another font's symbol
        // takes that width: a wider one shrinks to it, a narrower one lies in its middle.
        yield advance == 1 ? el : el.w(size).textAlign(Style.Align.CENTER);
      }
      case Glyph glyph -> {
        String text = Character.toString(glyph.codePoint());
        Font font = glyph.font();
        // The glyph's advance and the font's line fit the square and lie in its middle, which
        // centers the drawing of an icon font whose glyphs fill the em square, as most do.
        float line = font.ascent() + font.descent() + font.lineGap();
        float advance = font.shape(text, Glyph.MEASURED, 1).width() / Glyph.MEASURED;
        float fontSize = size / Math.max(1, Math.max(line, advance));
        yield El.text(text)
            .label(glyph.label())
            .font(font)
            .fontSize(fontSize)
            .color(color)
            .size(size, size)
            .padding((size - line * fontSize) / 2, 0)
            .textAlign(Style.Align.CENTER)
            .shrink(0);
      }
      case Picture picture -> {
        El el = El.image(picture.image())
            .fit(com.rethinkj.ui.Image.Fit.CONTAIN)
            .label(picture.label())
            .size(size, size)
            .shrink(0);
        if (picture.mask()) {
          yield Picture.fill(el, color);
        }
        yield variant == Variant.DISABLED ? Picture.off(el) : el;
      }
      case Graphic graphic -> {
        El el = El.vector(graphic.vector())
            .fit(com.rethinkj.ui.Image.Fit.CONTAIN)
            .label(graphic.label())
            .size(size, size)
            .shrink(0);
        if (graphic.vector().usesCurrentColor()) {
          yield el.color(color);
        }
        yield variant == Variant.DISABLED ? Picture.off(el) : el;
      }
    };
  }
}
