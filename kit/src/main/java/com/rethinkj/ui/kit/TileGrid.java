package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.ScrollState;
import com.rethinkj.ui.render.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * A wrapping or fixed-column grid of selectable tiles with caller-supplied content, such as a
 * template picker, theme gallery, or asset browser. Each tile sits on a rounded raised surface
 * ({@link Theme.Surfaces#raised}) inside a subtle border ({@link Theme.Borders#subtle}), strengthens
 * its border on hover ({@link Theme.Borders#strong}), and marks the selected tile with an accent
 * outline ({@link Theme.Accent#edge}). When placed in a bounded container, the grid scrolls
 * vertically with the theme's scrollbars.
 *
 * <pre>{@code
 * class State {
 *   Template template = Template.BLANK;
 *   final TileGrid.State templates = new TileGrid.State();
 * }
 *
 * TileGrid.tileGrid(
 *     List.of(Template.values()),
 *     state.template,
 *     item -> TileGrid.tile(item.title, preview(item)),
 *     state.templates,
 *     value -> state.template = value,
 *     TileGrid.options().tileWidth(120))
 *     .label("Templates")
 * }</pre>
 *
 * <p>By default, tiles wrap to fit the container's width at a fixed tile width (four times {@link
 * Theme.Sizes#controlLarge}, or {@link Options#tileWidth}), and the grid measures its actual layout
 * width ({@link El#onResize}) so vertical arrow keys track the current column count as the
 * container resizes. With {@link Options#columns}, tiles fill a fixed number of columns per row
 * instead.
 *
 * <p>The grid is one stop for Tab, at the tile the keyboard last reached (initially the selected
 * tile, or the first when none is selected). Arrow Left and Right step along the tiles, Arrow Up
 * and Down move across rows by the current column count, Home and End jump to the first and last
 * tile, and Enter or Space selects the focused tile. A pointer press selects and focuses the
 * pressed tile. Passing a {@code null} handler disables the grid.
 *
 * <p>In a tree dump the grid is {@code role=listbox} (labeled from {@link Texts#tileGrid} unless
 * overridden with {@link El#label}) and each tile is {@code role=option} with its label, position,
 * {@code selected} when chosen, and key {@code tile-<index>} (or its custom {@link Tile#key}).
 */
public final class TileGrid {

  private TileGrid() {}

  /**
   * One selectable tile of a {@link TileGrid}.
   *
   * @param label accessible name of the tile in a tree dump
   * @param content caller-supplied element shown inside the tile
   * @param key custom element key for scripts and keeping its Tab stop; null for {@code
   *     tile-<index>}
   */
  public record Tile(String label, El content, String key) {

    public Tile {
      Objects.requireNonNull(label, "label");
      Objects.requireNonNull(content, "content");
    }

    /** A tile without a custom key (its key is {@code tile-<index>}). */
    public Tile(String label, El content) {
      this(label, content, null);
    }

    /** This tile with a custom element key for scripts and keeping its Tab stop. */
    public Tile key(String name) {
      return new Tile(label, content, name);
    }
  }

  /**
   * What a tile grid keeps between builds, held by the app, one per grid: its measured layout
   * width, column count, scroll offset, and the tile Tab reaches.
   */
  public static final class State {
    final ScrollState scroll = new ScrollState();
    private float width = Float.NaN;
    private int columns = 1;
    final Roving keys = new Roving(() -> columns);
  }

  /** Layout options for a {@link TileGrid}. */
  public static final class Options {
    private float tileWidth;
    private int columns;

    private Options() {}

    /**
     * Sets the width of each tile in logical pixels when the tiles wrap, which determines how many
     * fit on each row; defaults to four times {@link Theme.Sizes#controlLarge}. With {@link
     * #columns} the tiles share each row equally instead.
     */
    public Options tileWidth(float pixels) {
      if (!(pixels > 0 && Float.isFinite(pixels))) {
        throw new IllegalArgumentException("tileWidth must be positive and finite, was " + pixels);
      }
      this.tileWidth = pixels;
      return this;
    }

    /**
     * Arranges tiles in a fixed number of columns per row instead of wrapping to the container's
     * width.
     */
    public Options columns(int count) {
      if (count < 1) {
        throw new IllegalArgumentException("columns must be at least 1, was " + count);
      }
      this.columns = count;
      return this;
    }
  }

  /** A tile with an accessible label and caller-supplied content. */
  public static Tile tile(String label, El content) {
    return new Tile(label, content, null);
  }

  /** The default tile grid options: responsive wrapping with themed tile width. */
  public static Options options() {
    return new Options();
  }

  /** A wrapping grid of selectable tiles with the default options. */
  public static El tileGrid(List<Tile> tiles, int selected, State state, IntConsumer onSelect) {
    return tileGrid(tiles, selected, state, onSelect, options());
  }

  /**
   * Builds a selectable tile grid.
   *
   * @param tiles the tiles in reading order
   * @param selected index of the selected tile, or {@code -1} for none
   * @param state kept between builds by the app
   * @param onSelect told the index of the newly selected tile when it changes; null disables the
   *     grid
   * @param options wrapping tile width or fixed column count
   */
  public static El tileGrid(
      List<Tile> tiles, int selected, State state, IntConsumer onSelect, Options options) {
    Objects.requireNonNull(tiles, "tiles");
    Objects.requireNonNull(state, "state");
    Objects.requireNonNull(options, "options");

    Theme theme = Theme.CURRENT.get();
    boolean enabled = onSelect != null;
    float gap = theme.space().m();
    float ringPad = theme.size().ringGap() + Scene.RING;

    El root = col()
        .role("listbox")
        .label(Texts.CURRENT.get().tileGrid())
        .disabled(!enabled)
        .padding(ringPad)
        .scroll()
        .scrollState(state.scroll)
        .scrollbars(theme.scrollbars());
    root.style().minWidth = Len.ZERO;
    root.style().minHeight = Len.ZERO;

    int count = tiles.size();
    List<El> stops = new ArrayList<>(count);
    List<String> ids = new ArrayList<>(count);

    if (options.columns > 0) {
      int cols = options.columns;
      float inset =
          theme.space().m() + Math.max(theme.size().stroke(), theme.size().indicator());
      state.columns = cols;
      El grid = col().gap(gap);
      for (int start = 0; start < count; start += cols) {
        El line = row().gap(gap);
        for (int c = 0; c < cols; c++) {
          int index = start + c;
          if (index < count) {
            El cell = buildTile(
                theme,
                Objects.requireNonNull(tiles.get(index), "tile"),
                index,
                count,
                selected,
                state,
                onSelect,
                stops,
                ids);
            line.child(cell.grow(1).basis(0).minSize(0, 0));
          } else { // as wide as a tile, borders and padding included, so the columns line up
            line.child(el().grow(1).basis(0).minSize(0, 0).padding(0, inset).inert());
          }
        }
        grid.child(line);
      }
      root.child(grid);
    } else {
      float tileWidth =
          options.tileWidth > 0 ? options.tileWidth : 4 * theme.size().controlLarge();
      state.columns = columns(state.width, tileWidth, gap);
      El wrap = row().wrap().gap(gap).onResize((w, h) -> {
        state.width = w;
        state.columns = columns(w, tileWidth, gap);
      });
      for (int i = 0; i < count; i++) {
        El cell = buildTile(
                theme,
                Objects.requireNonNull(tiles.get(i), "tile"),
                i,
                count,
                selected,
                state,
                onSelect,
                stops,
                ids)
            .w(tileWidth)
            .shrink(0);
        wrap.child(cell);
      }
      root.child(wrap);
    }

    if (enabled && !stops.isEmpty()) {
      if (state.keys.active() == null && selected >= 0 && selected < ids.size()) {
        state.keys.at(selected, ids.get(selected));
      }
      state.keys.apply(root, stops, ids);
    }
    return root;
  }

  /**
   * A wrapping tile grid of typed values with the default options.
   *
   * @param values the selectable values (duplicates keep their first occurrence)
   * @param selected the chosen value, matched by {@code equals}; null or absent for none
   * @param tile builds each value's {@link Tile}
   * @param state kept between builds by the app
   * @param onSelect told the chosen value when it changes; null disables the grid
   */
  public static <T> El tileGrid(
      List<T> values,
      T selected,
      Function<? super T, Tile> tile,
      State state,
      Consumer<? super T> onSelect) {
    return tileGrid(values, selected, tile, state, onSelect, options());
  }

  /** A tile grid of typed values with the given layout options. */
  public static <T> El tileGrid(
      List<T> values,
      T selected,
      Function<? super T, Tile> tile,
      State state,
      Consumer<? super T> onSelect,
      Options options) {
    Objects.requireNonNull(values, "values");
    Objects.requireNonNull(tile, "tile");
    List<T> distinct = Choices.distinct(values);
    List<Tile> built = new ArrayList<>(distinct.size());
    for (T value : distinct) {
      built.add(Objects.requireNonNull(tile.apply(value), "tile"));
    }
    return tileGrid(
        built,
        Choices.index(distinct, selected),
        state,
        Choices.handler(distinct, onSelect),
        options);
  }

  /** A wrapping tile grid bound to a {@link Prop}; a read-only prop disables the grid. */
  public static <T> El tileGrid(
      List<T> values, Prop<T> selected, Function<? super T, Tile> tile, State state) {
    return tileGrid(values, selected, tile, state, options());
  }

  /** A tile grid bound to a {@link Prop} with the given layout options. */
  public static <T> El tileGrid(
      List<T> values,
      Prop<T> selected,
      Function<? super T, Tile> tile,
      State state,
      Options options) {
    Objects.requireNonNull(selected, "selected");
    Theme theme = Theme.CURRENT.get();
    return Prop.shown(
        theme,
        tileGrid(values, selected.get(), tile, state, selected.onChange(), options),
        selected);
  }

  /**
   * How many tiles of {@code tileWidth} separated by {@code gap} fit inside {@code width}; at least
   * one, also for a width not yet measured (NaN, which the cast makes 0).
   */
  static int columns(float width, float tileWidth, float gap) {
    return Math.max(1, (int) Math.floor((width + gap) / (tileWidth + gap)));
  }

  private static El buildTile(
      Theme theme,
      Tile tile,
      int index,
      int count,
      int selected,
      State state,
      IntConsumer onSelect,
      List<El> stops,
      List<String> ids) {
    boolean enabled = onSelect != null;
    boolean isSelected = index == selected;
    String key = tile.key() != null ? tile.key() : "tile-" + index;

    float stroke = theme.size().stroke();
    float outline = theme.size().indicator();
    float borderWidth = isSelected ? outline : stroke;
    float pad = theme.space().m() + (Math.max(stroke, outline) - borderWidth);
    int borderColor = isSelected
        ? (enabled ? theme.accent().edge() : theme.text().disabled())
        : theme.border().subtle();
    int baseFill = theme.surface().raised();

    El cell = col()
        .key(key)
        .role("option")
        .label(tile.label())
        .selected(isSelected)
        .position(index + 1, count)
        .radius(theme.radius().medium())
        .fill(baseFill)
        .border(borderWidth, borderColor)
        .padding(pad)
        .clip()
        .motion(theme.motion().feedback())
        .child(tile.content());
    cell.style().minWidth = Len.ZERO;

    if (!enabled) {
      return cell;
    }

    int hoverFill = Theme.over(baseFill, theme.surface().hover());
    int pressedFill = Theme.over(baseFill, theme.surface().pressed());
    cell.focusable()
        .focusRing(theme.accent().edge())
        .focusRingGap(theme.size().ringGap())
        .cursor(Cursor.POINTER)
        .onFocusIn(() -> state.keys.at(index, key))
        .onPress(() -> {
          state.keys.at(index, key);
          if (index != selected) {
            onSelect.accept(index);
          }
        });
    if (isSelected) {
      cell.whenHovered(e -> e.fill(hoverFill)).whenPressed(e -> e.fill(pressedFill));
    } else {
      cell.whenHovered(e -> e.fill(hoverFill).border(stroke, theme.border().strong()))
          .whenPressed(e -> e.fill(pressedFill).border(stroke, theme.border().strong()));
    }
    stops.add(cell);
    ids.add(key);
    return cell;
  }
}
