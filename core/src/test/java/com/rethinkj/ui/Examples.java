package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.layout.Flex;
import com.rethinkj.ui.motion.Spring;
import com.rethinkj.ui.render.Pixels;
import com.rethinkj.ui.text.Font;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** Views shared by tests. */
public final class Examples {

  private Examples() {}

  /**
   * The switch as a program: {@code --script <file> --out <folder>} runs a script against it, and
   * with {@code list}, {@code rows}, {@code bars}, {@code field}, {@code field-rows} or {@code
   * overlay} before that against the list, the million rows, the million rows with scrollbars, the
   * text field, the fields in rows or the menus and the dialog.
   */
  public static void main(String[] args) throws IOException {
    String view = args.length > 0 && !args[0].startsWith("--") ? args[0] : "";
    App<?> app = switch (view) {
      case "list" -> new App<>(new Object(), s -> list());
      case "rows" -> new App<>(new Object(), s -> rows());
      case "bars" -> new App<>(new Object(), s -> bars());
      case "field" -> new App<>(new Form(), Examples::form);
      case "field-rows" -> new App<>(new Names(), Examples::fieldRows);
      case "folds" -> new App<>(new Folds(), Examples::folds);
      case "blocks" -> new App<>(new Blocks(), Examples::blocks);
      case "overlay" -> new App<>(new Menus(), Examples::overlays);
      case "shapes" -> new App<>(new Object(), s -> shapes());
      default -> new App<>(new Lights(), Examples::lights);
    };
    app.textRendering(TextRendering.LINUX); // as the stored images
    if (!Script.handle(view.isEmpty() ? args : Arrays.copyOfRange(args, 1, args.length), app)) {
      System.err.println("There is no window yet. Run with --script <file> --out <folder>.");
    }
  }

  private static final String[] TABLES = {
    "accounts", "addresses", "audit_log", "carts", "categories", "customers", "deliveries",
    "discounts", "employees", "inventory", "invoices", "order_items", "orders", "payments",
    "products", "refunds", "reviews", "sessions", "shipments", "suppliers"
  };

  /** Twenty tables of a database in a rounded scroll area, more than fit into it. */
  public static El list() {
    El list = col()
        .key("list")
        .role("list")
        .scroll()
        .grow(1)
        .padding(8)
        .gap(4)
        .radius(12)
        .fill(0xFF1C1C22);
    for (int i = 1; i <= 20; i++) {
      list.child(row()
          .key("row-" + i)
          .role("listitem")
          .label(TABLES[i - 1])
          .h(28)
          .padding(0, 8)
          .gap(8)
          .align(Style.Align.CENTER)
          .radius(6)
          .fill(i % 2 == 0 ? 0xFF26262E : 0xFF2E2E38)
          .children(
              el().size(14, 14).radius(7).fill(i % 3 == 0 ? 0xFF22C55E : 0xFF3B82F6),
              El.text(TABLES[i - 1]).fontSize(13).color(0xFFE4E4E7).grow(1),
              El.text(String.valueOf(i * 37 % 90 * 113))
                  .font(Font.mono())
                  .fontSize(12)
                  .color(0xFF8A8A99)));
    }
    return col().wFull().hFull().padding(16).fill(0xFF101014).child(list);
  }

  /**
   * A million rows of tables under a header, in a virtual list: only the rows in view and a few
   * around them exist.
   */
  public static El rows() {
    return rows(null);
  }

  /** The look of the scrollbars of {@link #bars}: thin gray thumbs that lighten under use. */
  public static final Scrollbars BARS =
      new Scrollbars(6, 2, 3, 24, 0xFF5A5A66, 0xFF7A7A88, 0xFFA1A1AA);

  /** The million rows of {@link #rows} with scrollbars that look as {@link #BARS} says. */
  public static El bars() {
    return rows(BARS);
  }

  private static El rows(Scrollbars bars) {
    El header = row()
        .h(28)
        .shrink(0)
        .padding(0, 12)
        .gap(12)
        .align(Style.Align.CENTER)
        .fill(0xFF26262E)
        .children(
            El.text("#").font(Font.mono()).fontSize(12).color(0xFF8A8A99).w(56),
            El.text("table").fontSize(12).color(0xFFA1A1AA).grow(1),
            El.text("rows").fontSize(12).color(0xFFA1A1AA));
    El grid = col()
        .key("rows")
        .role("grid")
        .grow(1)
        .fill(0xFF1C1C22)
        .rows(1_000_000, 28, Examples::tableRow)
        .scrollbars(bars);
    return col().wFull().hFull().padding(16).fill(0xFF101014).children(header, grid);
  }

  /** The row of {@link #rows} with this index. */
  private static El tableRow(int i) {
    String table = TABLES[i % TABLES.length];
    return row()
        .key("row-" + i)
        .role("row")
        .label(table)
        .padding(0, 12)
        .gap(12)
        .align(Style.Align.CENTER)
        .fill(i % 2 == 0 ? 0xFF1C1C22 : 0xFF22222A)
        .children(
            El.text(String.valueOf(i))
                .font(Font.mono())
                .fontSize(12)
                .color(0xFF8A8A99)
                .w(56),
            El.text(table).fontSize(13).color(0xFFE4E4E7).grow(1),
            El.text(String.valueOf(i * 37L % 90 * 113))
                .font(Font.mono())
                .fontSize(12)
                .color(0xFF8A8A99));
  }

  /** The state of the field example. */
  public static final class Form {
    public String name = "";
  }

  /** The state of the folded multi-line field example. */
  public static final class Folds {
    public String code =
        "SELECT id\nFROM (\n  SELECT id, total\n  FROM orders\n  WHERE total > 0\n) sub\nORDER BY id;";
    public final List<El.Fold> folds = new ArrayList<>(List.of(new El.Fold(1, 4)));
  }

  /** A multi-line field with a gutter, line background and a folded block. */
  public static El folds(Folds state) {
    return col()
        .wFull()
        .hFull()
        .padding(12)
        .fill(0xFF101014)
        .child(El.text(state.code)
            .editable(code -> state.code = code)
            .multiline()
            .key("code")
            .label("Query")
            .font(Font.mono())
            .fontSize(13)
            .color(0xFFE4E4E7)
            .caretColor(0xFF93C5FD)
            .selectionColor(0x803B82F6)
            .grow(1)
            .padding(6)
            .radius(6)
            .fill(0xFF1C1C22)
            .border(1, 0xFF3A3A40)
            .whenFocused(e -> e.border(1, 0xFF3B82F6))
            .gutter(
                line -> row()
                    .padding(0, 8, 0, 2)
                    .child(El.text(String.valueOf(line.index() + 1))
                        .font(Font.mono())
                        .fontSize(13)
                        .color(line.caret() ? 0xFFE4E4E7 : 0xFF6B7280)),
                el().border(0, 1, 0, 0, 0xFF2D2D36).margin(0, 8, 0, 0))
            .decorate((line, start, text, out) -> {
              if (line == 1) {
                out.lineBackground(0x203B82F6);
              }
            })
            .folds(state.folds, state.folds::remove)
            .lineEnds(line -> switch (line) {
              case 1 -> List.of(El.text("3 usages").fontSize(11).color(0xFF9CA3AF));
              case 6 -> List.of(El.text("indexed").fontSize(11).color(0xFF9CA3AF));
              default -> List.of();
            }));
  }

  /** The state of the line blocks multi-line field example. */
  public static final class Blocks {
    public String code = """
        class Orders {
          /**
           * Sums active totals.
           */
          int sumPaid() {
            return total;
          }
        }""";
    public final El.Block doc = El.Block.replace(1, 3);
    public final El.Block vision = El.Block.insert(4);
    public final List<El.Block> blocks = new ArrayList<>(List.of(doc, vision));
    public final FieldState fieldState = new FieldState();
    public int usagesClicked;

    public void findActive() {
      int at = code.indexOf("active");
      if (at < 0) {
        return;
      }
      fieldState.select(at + "active".length(), at);
    }
  }

  /** A multi-line field with a replaced doc comment block, a clickable code vision block and find. */
  public static El blocks(Blocks state) {
    El bar = row()
        .gap(8)
        .align(Style.Align.CENTER)
        .children(
            row()
                .key("find")
                .role("button")
                .label("Find active")
                .padding(3, 8)
                .radius(4)
                .fill(0xFF26262E)
                .border(1, 0xFF3A3A40)
                .keepFocus()
                .onPress(state::findActive)
                .child(El.text("Find active").fontSize(11).color(0xFFE4E4E7)),
            El.text(state.usagesClicked > 0 ? "usages: " + state.usagesClicked : "ready")
                .key("status")
                .fontSize(11)
                .color(0xFF9CA3AF));
    El code = El.text(state.code)
        .editable(value -> state.code = value)
        .multiline()
        .fieldState(state.fieldState)
        .key("code")
        .label("Source")
        .font(Font.mono())
        .fontSize(13)
        .color(0xFFE4E4E7)
        .caretColor(0xFF93C5FD)
        .selectionColor(0x803B82F6)
        .grow(1)
        .padding(6)
        .radius(6)
        .fill(0xFF1C1C22)
        .border(1, 0xFF3A3A40)
        .whenFocused(e -> e.border(1, 0xFF3B82F6))
        .gutter(
            line -> row()
                .padding(0, 8, 0, 2)
                .child(El.text(String.valueOf(line.index() + 1))
                    .font(Font.mono())
                    .fontSize(13)
                    .color(line.caret() ? 0xFFE4E4E7 : 0xFF6B7280)),
            el().border(0, 1, 0, 0, 0xFF2D2D36).margin(0, 8, 0, 0))
        .blocks(
            state.blocks,
            block -> block.placement() == El.Block.Placement.REPLACE
                ? col()
                    .padding(4, 8)
                    .fill(0xFF232630)
                    .border(0, 0, 0, 2, 0xFF3B82F6)
                    .child(El.text("Sums active totals.").fontSize(12).color(0xFFC7D2FE))
                : row()
                    .padding(1, 0, 1, 16)
                    .child(El.text("2 usages")
                        .key("usages")
                        .fontSize(11)
                        .color(0xFF93C5FD)
                        .onPress(() -> state.usagesClicked++)),
            state.blocks::remove);
    return col().wFull().hFull().padding(12).gap(8).fill(0xFF101014).children(bar, code);
  }

  /** A text field for the name of a table, with a placeholder, in the middle of the window. */
  public static El form(Form form) {
    return col()
        .wFull()
        .hFull()
        .center()
        .fill(0xFF101014)
        .child(El.text(form.name)
            .editable(name -> form.name = name)
            .key("name")
            .label("Table name")
            .placeholder("Table name", 0xFF8A8A99)
            .color(0xFFE4E4E7)
            .caretColor(0xFF93C5FD)
            .selectionColor(0x803B82F6)
            .w(160)
            .h(28)
            .padding(0, 8)
            .radius(6)
            .fill(0xFF1C1C22)
            .border(1, 0xFF3A3A40)
            .whenFocused(e -> e.border(1, 0xFF3B82F6)));
  }

  /** The state of {@link #fieldRows}: a filter, and the names that edits gave rows. */
  public static final class Names {
    public String filter = "";
    public final Map<Integer, String> edited = new HashMap<>();

    public String name(int row) {
      return edited.getOrDefault(row, TABLES[row % TABLES.length]);
    }
  }

  /**
   * A thousand rows in a virtual list, each with a text field for the name of a table, under a
   * text field for a filter.
   */
  public static El fieldRows(Names names) {
    El filter = field(names.filter, f -> names.filter = f)
        .key("filter")
        .label("Filter")
        .placeholder("Filter", 0xFF8A8A99)
        .w(160)
        .shrink(0);
    El grid = col()
        .key("rows")
        .role("grid")
        .grow(1)
        .fill(0xFF1C1C22)
        .rows(
            1000,
            32,
            i -> row()
                .role("row")
                .padding(0, 8)
                .gap(8)
                .align(Style.Align.CENTER)
                .fill(i % 2 == 0 ? 0xFF1C1C22 : 0xFF22222A)
                .children(
                    El.text(String.valueOf(i))
                        .font(Font.mono())
                        .fontSize(12)
                        .color(0xFF8A8A99)
                        .w(32),
                    field(names.name(i), name -> names.edited.put(i, name))
                        .key("name-" + i)
                        .label("Name of row " + i)
                        .grow(1)));
    return col().wFull().hFull().padding(12).gap(8).fill(0xFF101014).children(filter, grid);
  }

  /** A text field as in {@link #form}, without a width. */
  private static El field(String value, Consumer<String> onEdit) {
    return El.text(value)
        .editable(onEdit)
        .color(0xFFE4E4E7)
        .caretColor(0xFF93C5FD)
        .selectionColor(0x803B82F6)
        .h(24)
        .padding(0, 6)
        .radius(4)
        .fill(0xFF16161B)
        .border(1, 0xFF3A3A40)
        .whenHovered(e -> e.fill(0xFF26262E))
        .whenFocused(e -> e.border(1, 0xFF3B82F6));
  }

  // ---- overlays ----------------------------------------------------------------------------

  /** The state of {@link #overlays}: the context menu and its row, the submenu and the dialog. */
  public static final class Menus {
    public boolean menu;
    public float x;
    public float y;
    public int row = -1;
    public boolean submenu;
    public boolean dialog;
    public String chosen = "nothing";
  }

  /**
   * Twelve tables in a rounded scroll area, whose rows open a context menu at the pointer with the
   * secondary button. The menu sticks out of the list and has a clip of its own; its Export item
   * opens a submenu beside it, and its Delete item a modal dialog over a scrim. Below the list,
   * what was chosen last.
   */
  public static El overlays(Menus s) {
    El list = col()
        .key("list")
        .role("list")
        .label("Tables")
        .focusable()
        .scroll()
        .grow(1)
        .padding(6)
        .gap(4)
        .radius(12)
        .fill(0xFF1C1C22);
    for (int i = 0; i < 12; i++) {
      int at = i;
      list.child(row()
          .key("row-" + i)
          .role("listitem")
          .label(TABLES[i])
          .h(26)
          .shrink(0)
          .padding(0, 8)
          .align(Style.Align.CENTER)
          .radius(6)
          .fill(i == s.row ? 0xFF1E3A8A : i % 2 == 0 ? 0xFF26262E : 0xFF2E2E38)
          .onSecondaryPress((x, y) -> {
            s.menu = true;
            s.submenu = false;
            s.x = x;
            s.y = y;
            s.row = at;
          })
          .child(El.text(TABLES[i]).fontSize(13).color(0xFFE4E4E7)));
    }
    if (s.menu) {
      El export = menuItem("export", "Export", () -> s.submenu = !s.submenu);
      if (s.submenu) {
        export.overlay(menu("formats")
            .side(Side.RIGHT, Style.Align.START, 6)
            .onDismiss(() -> s.submenu = false)
            .children(
                menuItem("csv", "CSV", () -> chose(s, "csv")),
                menuItem("json", "JSON", () -> chose(s, "json"))));
      }
      list.overlay(menu("menu")
          .atPoint(s.x, s.y)
          .onDismiss(() -> s.menu = false)
          .onKey(k -> {
            if (!k.name().equals("Escape")) {
              return false;
            }
            s.menu = false;
            return true;
          })
          .children(
              menuItem("open", "Open", () -> chose(s, "open")),
              export,
              menuItem("delete", "Delete…", () -> {
                s.menu = false;
                s.dialog = true;
              })));
    }
    El root = col()
        .wFull()
        .hFull()
        .padding(16)
        .gap(8)
        .fill(0xFF101014)
        .children(list, El.text("Chose " + s.chosen).key("chosen").fontSize(12).color(0xFFA1A1AA));
    if (s.dialog) {
      Runnable close = () -> s.dialog = false;
      root.overlay(col()
          .key("dialog")
          .role("dialog")
          .label("Delete")
          .centerInWindow()
          .modal()
          .scrim(0x99000000)
          .onDismiss(close)
          .onKey(k -> {
            if (!k.name().equals("Escape")) {
              return false;
            }
            close.run();
            return true;
          })
          .padding(16)
          .gap(12)
          .radius(10)
          .fill(0xFF26262E)
          .border(1, 0xFF4A4A55)
          .shadow(new Shadow(0, 2, 4, 0, 0x73000000), new Shadow(0, 8, 24, 0, 0x80000000))
          .children(
              El.text("Delete " + TABLES[Math.max(s.row, 0)] + "?").fontSize(14).color(0xFFF4F4F5),
              row()
                  .gap(8)
                  .justify(Style.Content.END)
                  .children(
                      dialogButton("cancel", "Cancel", 0xFF3A3A44, close),
                      dialogButton("confirm", "Delete", 0xFFB91C1C, () -> {
                        s.dialog = false;
                        s.chosen = "delete " + TABLES[Math.max(s.row, 0)];
                      }))));
    }
    return root;
  }

  private static void chose(Menus s, String what) {
    s.chosen = what;
    s.menu = false;
    s.submenu = false;
  }

  /**
   * A menu's panel, rounded, with a clip of its own and the shadows of the kit's menus in its dark
   * theme.
   */
  private static El menu(String key) {
    return col()
        .key(key)
        .role("menu")
        .padding(4)
        .gap(2)
        .radius(8)
        .clip()
        .fill(0xFF2A2A33)
        .border(1, 0xFF4A4A55)
        .shadow(new Shadow(0, 1, 2, 0, 0x73000000), new Shadow(0, 4, 10, 0, 0x66000000));
  }

  private static El menuItem(String key, String text, Runnable onPress) {
    return row()
        .key(key)
        .role("menuitem")
        .label(text)
        .h(24)
        .padding(0, 10)
        .radius(4)
        .align(Style.Align.CENTER)
        .focusable()
        .onPress(onPress)
        .whenHovered(e -> e.fill(0xFF3B82F6))
        .child(El.text(text).fontSize(13).color(0xFFF4F4F5));
  }

  private static El dialogButton(String key, String text, int fill, Runnable onPress) {
    return row()
        .key(key)
        .role("button")
        .label(text)
        .h(28)
        .padding(0, 12)
        .radius(6)
        .align(Style.Align.CENTER)
        .fill(fill)
        .focusable()
        .onPress(onPress)
        .child(El.text(text).fontSize(13).color(0xFFF4F4F5));
  }

  /** The state of the switch example. */
  public static final class Lights {
    public boolean on;
  }

  /** The switch as an app: pressing it toggles the state. */
  public static El lights(Lights state) {
    return lightSwitch(state.on, () -> state.on = !state.on);
  }

  public static El lightSwitch(boolean on) {
    return lightSwitch(on, null);
  }

  /**
   * The switch from rune's README with its label beside it, which brightens while the lights are
   * on. The label is as wide for both texts, so that the switch stays where it is.
   */
  static El lightSwitch(boolean on, Runnable onPress) {
    return row()
        .wFull()
        .hFull()
        .center()
        .gap(12)
        .fill(0xFF101014)
        .children(
            toggle(on, onPress),
            El.text(on ? "Lights on" : "Lights off")
                .key("label")
                .w(72)
                .color(on ? 0xFFF4F4F5 : 0xFFA1A1AA)
                .motion(Spring.SNAP));
  }

  /** The switch as an app without its label, for tests that run without the text libraries. */
  public static El switchAlone(Lights state) {
    return switchAlone(state.on, () -> state.on = !state.on);
  }

  static El switchAlone(boolean on) {
    return switchAlone(on, null);
  }

  private static El switchAlone(boolean on, Runnable onPress) {
    return col().wFull().hFull().center().gap(16).fill(0xFF101014).child(toggle(on, onPress));
  }

  /** The switch with a badge beside it that is there while the lights are on. */
  public static El badged(Lights state) {
    El root = row()
        .wFull()
        .hFull()
        .center()
        .gap(12)
        .fill(0xFF101014)
        .child(toggle(state.on, () -> state.on = !state.on));
    if (state.on) {
      root.child(el().key("badge")
          .role("status")
          .label("On")
          .size(12, 12)
          .radius(6)
          .fill(0xFF22C55E)
          .motion(Spring.SNAP));
    }
    return root;
  }

  /**
   * Lays out a view for a window of this size and scale, with its text shaped for the scale, as
   * {@link Headless#render} does; returns the view.
   */
  public static El laidOut(El root, float width, float height, float scale) {
    El.scaleText(root, scale);
    Flex.layout(root, width, height);
    return root;
  }

  // ---- the views behind the stored text images ---------------------------------------------

  public static final String SANS_SAMPLE = "Kunde Müller, Köln: 1.234,56 € (AVATAR)";
  public static final String MONO_SAMPLE = "SELECT id FROM kunden; -- ÄÖÜ != 0";

  /**
   * Text of 11 to 14 pixels in both fonts, dark on light and light on dark, for a window of 720 by
   * 176: the stored images text-sizes-1x and -2x.
   */
  public static El textSizes() {
    return row()
        .padding(8)
        .gap(8)
        .fill(0xFF808080)
        .children(textSheet(0xFF1A1A1A, 0xFFFFFFFF), textSheet(0xFFDCDCDC, 0xFF1E1F22));
  }

  /** Eight lines, 11 to 14 pixels in Inter and in JetBrains Mono, in a color on a background. */
  public static El textSheet(int color, int background) {
    El sheet = col().padding(8).gap(2).fill(background).grow(1);
    for (Font font : new Font[] {Font.sans(), Font.mono()}) {
      for (int size = 11; size <= 14; size++) {
        sheet.child(El.text(size + "  " + (font == Font.sans() ? SANS_SAMPLE : MONO_SAMPLE))
            .font(font)
            .fontSize(size)
            .color(color));
      }
    }
    return sheet;
  }

  /**
   * Gray text on white, in three columns, for a window of 480 by 104: the stored image
   * text-gray-on-light. On a parent's white fill, which the scene sees, so the text is thickened;
   * on a white box behind it that is not its ancestor, which the scene misses, so the biased rule
   * decides by the gray alone; and there again, but told with {@code textBackground}, which draws
   * it as the first column.
   */
  public static El grayOnLight() {
    El root = el().size(480, 104);
    root.child(el().absolute(0, 0).size(480, 104).fill(0xFFFFFFFF)); // not an ancestor of the text
    String[] titles = {"parent fill", "a box behind", "textBackground"};
    for (int column = 0; column < 3; column++) {
      El texts = col().absolute(160 * column, 0).padding(8).gap(2);
      if (column == 0) {
        texts.fill(0xFFFFFFFF);
      }
      texts.child(El.text(titles[column]).fontSize(11).color(0xFF1A1A1A));
      for (int gray : new int[] {0xFF6B6B6B, 0xFF808080, 0xFF999999, 0xFFAAAAAA}) {
        El text = El.text(String.format("#%06X Kunde Müller", gray & 0xFFFFFF))
            .fontSize(13)
            .color(gray);
        texts.child(column == 2 ? text.textBackground(0xFFFFFFFF) : text);
      }
      root.child(texts);
    }
    return root;
  }

  /**
   * Eight lines in a rounded scroll area 70 pixels high, for a window of 200 by 90: scrolled by
   * 13.25 pixels, the stored image text-scrolled.
   */
  public static El scrolledText() {
    El list = col().key("list").scroll().padding(6).gap(2).radius(10).h(70).fill(0xFF1C1C22);
    for (int i = 1; i <= 8; i++) {
      list.child(El.text("Zeile " + i + ": Größe & Söhne GmbH").color(0xFFE4E4E7));
    }
    return col().wFull().hFull().padding(10).fill(0xFF101014).child(list);
  }

  /**
   * Clips inside rounded clips, for a window of 260 by 180: a card whose corners each have a
   * radius of their own around a square list that fills it, of rows with an image and text, which
   * a script scrolls ({@code #nested-list}); three rounded boxes each sticking out of the one
   * around it, the innermost holding a photo larger than itself; and a square box of text that
   * fills a card rounded at one corner only.
   */
  public static El nestedClips() {
    Image disk = Image.of(disk(32));
    El list = col().key("nested-list").scroll().wFull().hFull().gap(2).fill(0xFFDBEAFE);
    for (int i = 1; i <= 12; i++) {
      list.child(row()
          .h(22)
          .padding(0, 6)
          .gap(6)
          .align(Style.Align.CENTER)
          .fill(i % 2 == 0 ? 0xFF3B82F6 : 0xFF1E3A8A)
          .children(
              El.image(disk).size(16, 16),
              El.text("Zeile " + i + ": Größe").fontSize(12).color(0xFFFFFFFF)));
    }
    El card = el().key("card")
        .absolute(8, 8)
        .size(120, 160)
        .radius(18, 4, 26, 10)
        .clip()
        .fill(0xFFFFFFFF)
        .child(list);
    El inner = el().absolute(-6, -4)
        .size(60, 50)
        .radius(12, 0, 20, 6)
        .clip()
        .fill(0xFFF59E0B)
        .child(El.image(Image.of(photo(80, 70))).absolute(-8, -8).size(80, 70));
    El middle = el().absolute(-10, 50)
        .size(72, 70)
        .radius(0, 22, 8, 16)
        .clip()
        .fill(0xFF10B981)
        .child(inner);
    El deep = el().key("deep")
        .absolute(140, 8)
        .size(110, 110)
        .radius(24, 6, 30, 28)
        .clip()
        .fill(0xFF6366F1)
        .children(
            El.text("Tief: drei Ecken").fontSize(12).color(0xFFFFFFFF).absolute(-4, 4), middle);
    El corner = el().absolute(140, 126)
        .size(110, 46)
        .radius(2, 2, 2, 22)
        .clip()
        .fill(0xFF111827)
        .child(el().size(110, 46)
            .clip()
            .fill(0xFF374151)
            .child(El.text("Ecke unten links").fontSize(13).color(0xFFFFFFFF).absolute(-3, 28)));
    return el().size(260, 180).fill(0xFFE5E7EB).children(card, deep, corner);
  }

  /**
   * Dark text on white and light text on near black at opacity 1, 0.6 and 0.3, for a window of
   * 336 by 76: the stored image text-opacity.
   */
  public static El textOpacity() {
    El root = row().padding(8).gap(8).fill(0xFF808080);
    for (int[] theme : new int[][] {{0xFF1A1A1A, 0xFFFFFFFF}, {0xFFDCDCDC, 0xFF1E1F22}}) {
      El panel = col().padding(8).gap(2).fill(theme[1]);
      for (float opacity : new float[] {1, 0.6f, 0.3f}) {
        panel.child(el().opacity(opacity)
            .child(El.text("Opazität " + opacity + ": Größe").color(theme[0])));
      }
      root.child(panel);
    }
    return root;
  }

  /**
   * Line segments on a dark panel: horizontal and vertical ones on and between pixels, diagonal
   * ones thinner than a pixel and wide, a dot, translucent ones across each other, a crow's foot,
   * and lines that a rounded clip cuts.
   */
  public static El lines() {
    int ink = 0xFFE5E7EB;
    int accent = 0xFF60A5FA;
    El clipped = el().absolute(150, 60)
        .size(80, 50)
        .radius(12)
        .fill(0xFF26262E)
        .clip()
        .segments(
            new Segment(-10, 25, 90, 25, 3, accent),
            new Segment(-10, -10, 90, 60, 6, 0xFFF97316),
            new Segment(40, -20, 40, 70, 1, ink));
    return el().size(240, 120)
        .fill(0xFF1B1C1F)
        .segments(
            new Segment(8, 8.5f, 112, 8.5f, 1, ink),
            new Segment(8, 16, 112, 16, 1, ink),
            new Segment(8, 24, 112, 24, 0.5f, ink),
            new Segment(8, 32, 112, 32, 4, accent),
            new Segment(120.5f, 8, 120.5f, 52, 1, ink),
            new Segment(130, 8, 130, 52, 2, accent),
            new Segment(8, 44, 112, 112, 1, ink),
            new Segment(20, 44, 124, 112, 0.3f, ink),
            new Segment(40, 44, 100, 70, 8, 0x8060A5FA),
            new Segment(40, 70, 100, 44, 8, 0x80F97316),
            new Segment(150, 20, 150, 20, 6, ink),
            new Segment(170, 30, 200, 30, 1.5f, accent),
            new Segment(190, 30, 200, 20, 1.5f, accent),
            new Segment(190, 30, 200, 40, 1.5f, accent),
            new Segment(186, 22, 186, 38, 1.5f, accent))
        .child(clipped);
  }

  /**
   * Bands under lines ({@link El#bands}): on the left an area in logical pixels whose translucent
   * bands meet at fractional x, where a seam or an overlap would show; on the right, in a {@link
   * El#segmentSpace} stretched over an element that grows with the window, the area between a line
   * and its zero line, which the line crosses within some bands.
   */
  public static El bands() {
    int ink = 0xFFE5E7EB;
    int accent = 0xFF60A5FA;
    float[] xs = {4, 16.3f, 28.7f, 41.1f, 53.45f, 65.9f, 78.2f, 96};
    float[] ys = {60, 40, 48, 22, 30, 14, 26, 18};
    List<Band> area = new ArrayList<>();
    List<Segment> line = new ArrayList<>();
    for (int i = 0; i + 1 < xs.length; i++) {
      area.add(new Band(xs[i], ys[i], 76, xs[i + 1], ys[i + 1], 76, 0x6060A5FA));
      line.add(new Segment(xs[i], ys[i], xs[i + 1], ys[i + 1], 1.5f, accent));
    }
    float[] values = {30, 18, 34, 40, 12, 20, 38, 28, 16};
    List<Band> crossing = new ArrayList<>();
    List<Segment> trace = new ArrayList<>();
    trace.add(new Segment(0, 25, 100, 25, 1, ink));
    for (int i = 0; i + 1 < values.length; i++) {
      float x1 = i * 12.5f;
      float x2 = (i + 1) * 12.5f;
      crossing.add(new Band(x1, values[i], 25, x2, values[i + 1], 25, 0x8034D399));
      trace.add(new Segment(x1, values[i], x2, values[i + 1], 1.5f, 0xFF34D399));
    }
    return row()
        .wFull()
        .hFull()
        .padding(8)
        .gap(8)
        .fill(0xFF1B1C1F)
        .children(
            el().size(100, 84).radius(8).fill(0xFF26262E).clip().bands(area).segments(line),
            el().grow(1)
                .radius(8)
                .fill(0xFF26262E)
                .clip()
                .segmentSpace(100, 50)
                .bands(crossing)
                .segments(trace));
  }

  /**
   * Colored tiles and text behind frosted cards with {@link El#backdropBlur}: one with rounded
   * corners and a translucent fill, one at half opacity, one clipped by a rounded ancestor, and
   * one extending over transparent pixels.
   */
  public static El backdropBlur() {
    El backdrop = el().absolute(0, 0).size(248, 160).fill(0xFF14161D);
    int[] colors = {0xFF3B82F6, 0xFFF97316, 0xFF22C55E, 0xFFEC4899, 0xFFFACC15, 0xFF8B5CF6};
    for (int row = 0; row < 5; row++) {
      for (int col = 0; col < 8; col++) {
        if ((row + col) % 2 == 0) {
          backdrop.child(el().absolute(col * 31 + 3, row * 32 + 3)
              .size(24, 24)
              .radius(4)
              .fill(colors[(row * 3 + col) % colors.length]));
        }
      }
    }
    backdrop.children(
        El.text("Backdrop blur over bright tiles and text")
            .fontSize(12)
            .color(0xFFF8FAFC)
            .absolute(10, 34),
        El.text("0123456789 ABCDEF crisp behind glass")
            .fontSize(12)
            .color(0xFFFDE047)
            .absolute(10, 108));
    El card = el().absolute(14, 14)
        .size(112, 62)
        .radius(14)
        .backdropBlur(12)
        .fill(0x55FFFFFF)
        .border(1, 0x80FFFFFF)
        .padding(8)
        .child(El.text("Blur 12").fontSize(12).color(0xFF0F172A));
    El faded = el().absolute(14, 86)
        .size(112, 60)
        .radius(14)
        .backdropBlur(12)
        .opacity(0.5f)
        .fill(0x661E293B)
        .border(1, 0xCC94A3B8)
        .padding(8)
        .child(El.text("Opacity 0.5").fontSize(12).color(0xFFF8FAFC));
    El clipped = el().absolute(140, 14)
        .size(96, 62)
        .radius(16)
        .clip()
        .child(el().absolute(-16, -12)
            .size(128, 86)
            .radius(10)
            .backdropBlur(10)
            .fill(0x4D38BDF8)
            .border(1, 0x99BAE6FD)
            .child(El.text("Clipped").fontSize(12).color(0xFFF8FAFC).absolute(24, 20)));
    El overTransparent = el().absolute(204, 86)
        .size(84, 60)
        .radius(14)
        .backdropBlur(12)
        .fill(0x55FFFFFF)
        .border(1, 0x99FFFFFF)
        .padding(8)
        .child(El.text("Edge").fontSize(12).color(0xFF0F172A));
    return el().size(300, 160).children(backdrop, card, faded, clipped, overTransparent);
  }

  /**
   * The shapes of corners and sides, on light and dark: borders of different widths with and
   * without rounded corners, a border on one side, four different radii, a clip with them over
   * text, a shadow under them and a focus ring with a gap around a button in the accent ({@code
   * #ringed}, which {@code shapes.txt} focuses).
   */
  public static El shapes() {
    int ink = 0xFF1F2937;
    int line = 0xFF2563EB;
    El light = el().absolute(0, 0)
        .size(240, 92)
        .fill(0xFFF5F5F4)
        .children(
            el().absolute(8, 8).size(40, 28).fill(0xFFDBEAFE).border(1, 2, 3, 4, ink),
            el().absolute(56, 8).size(40, 28).radius(8).fill(0xFFDBEAFE).border(1, 3, 1, 3, ink),
            el().absolute(104, 8).size(40, 28).fill(0xFFFFFFFF).border(0, 0, 2, 0, line),
            el().absolute(152, 8).size(40, 28).radius(10).fill(0xFFFFFFFF).border(0, 0, 2, 0, line),
            el().absolute(200, 8)
                .size(32, 28)
                .radius(14, 0, 14, 0)
                .fill(0xFFFFFFFF)
                .border(0, 1, 0, 1, ink),
            el().absolute(8, 46).size(40, 36).radius(0, 6, 16, 3).fill(0xFFF97316),
            el().absolute(56, 46)
                .size(40, 36)
                .radius(12, 2, 8, 0)
                .fill(0xFFFFFFFF)
                .border(2, ink),
            el().absolute(104, 46)
                .size(80, 38)
                .radius(14, 2, 10, 0)
                .clip()
                .children(
                    el().wFull().hFull().fill(0xFFE7E5E4),
                    el().absolute(-4, -4).size(30, 20).fill(0xFF60A5FA),
                    El.text("Ecken über Text, abgeschnitten")
                        .fontSize(13)
                        .color(ink)
                        .absolute(4, 12)),
            el().absolute(196, 50)
                .size(36, 30)
                .radius(12, 0, 12, 0)
                .fill(0xFFFFFFFF)
                .shadow(new Shadow(0, 3, 8, 0, 0x4D000000)));
    El dark = el().absolute(0, 92)
        .size(240, 60)
        .fill(0xFF1B1C1F)
        .children(
            el().absolute(12, 12).size(56, 28).fill(0xFF26262E).border(0, 0, 1, 0, 0xFF3F3F46),
            el().absolute(80, 12)
                .size(48, 28)
                .radius(6, 6, 0, 0)
                .fill(0xFF2D2E33)
                .border(1, 1, 0, 1, 0xFF52525B),
            el().key("ringed")
                .role("button")
                .label("Run")
                .focusable()
                .absolute(148, 14)
                .size(56, 24)
                .radius(6)
                .fill(0xFF3B82F6)
                .focusRing(0xFF60A5FA)
                .focusRingGap(2)
                .child(El.text("Run").fontSize(12).color(0xFFFFFFFF).absolute(16, 4)));
    return el().wFull().hFull().children(light, dark);
  }

  /**
   * Lines that end in an ellipsis where their box is too narrow, as the cells of a table: both
   * fonts in boxes of 150, 100, 61, 30 and 8 pixels, the 61 aligned right, and a word that fits,
   * dark on white and light on near black, for a window of 360 by 236: the stored images
   * text-ellipsis-1x and -2x.
   */
  public static El ellipsisText() {
    El root = row().padding(8).gap(8).fill(0xFF808080);
    for (int[] theme : new int[][] {{0xFF1A1A1A, 0xFFFFFFFF}, {0xFFDCDCDC, 0xFF1E1F22}}) {
      El panel = col().padding(6).gap(2).fill(theme[1]);
      for (float width : new float[] {150, 100, 61, 30, 8}) {
        for (boolean mono : new boolean[] {false, true}) {
          panel.child(row()
              .w(width)
              .h(18)
              .clip()
              .align(Style.Align.CENTER)
              .justify(width == 61 ? Style.Content.END : Style.Content.START)
              .child(El.text(mono ? MONO_SAMPLE : SANS_SAMPLE)
                  .font(mono ? Font.mono() : Font.sans())
                  .fontSize(13)
                  .color(theme[0])
                  .ellipsis()
                  .minSize(0, 0)));
        }
      }
      panel.child(row()
          .w(150)
          .h(18)
          .clip()
          .align(Style.Align.CENTER)
          .child(El.text("Köln").fontSize(13).color(theme[0]).ellipsis().minSize(0, 0)));
      root.child(panel);
    }
    return root;
  }

  /**
   * Text aligned in its box ({@link El#textAlign}): a wrapped paragraph at the start, in the center
   * and at the end, and numbers in cells aligned at the end, the narrow ones shortened with an
   * ellipsis, in both fonts, for a window of 360 by 172: the stored images text-align-1x and -2x.
   */
  public static El alignedText() {
    String paragraph = "No rows match the filter. Change it or clear it to see all orders.";
    El root = col().padding(8).gap(6).fill(0xFFFFFFFF);
    El paragraphs = row().gap(8);
    for (Style.Align align :
        new Style.Align[] {Style.Align.START, Style.Align.CENTER, Style.Align.END}) {
      paragraphs.child(el().w(108)
          .padding(4)
          .fill(0xFFF1F5F9)
          .child(El.text(paragraph)
              .fontSize(13)
              .color(0xFF1A1A1A)
              .wrapText()
              .textAlign(align)
              .wFull()));
    }
    root.child(paragraphs);
    for (String number : new String[] {"7", "1.234,56", "-98 765 432,10"}) {
      El cells = row().gap(8);
      for (float width : new float[] {140, 80, 44}) {
        for (boolean mono : new boolean[] {false, true}) {
          cells.child(row()
              .w(width / 2 + (mono ? 8 : 0))
              .h(18)
              .clip()
              .fill(0xFFF1F5F9)
              .align(Style.Align.CENTER)
              .child(El.text(number)
                  .font(mono ? Font.mono() : Font.sans())
                  .fontSize(13)
                  .color(0xFF1A1A1A)
                  .ellipsis()
                  .textAlign(Style.Align.END)
                  .wFull()
                  .minSize(0, 0)));
        }
      }
      root.child(cells);
    }
    return root;
  }

  /**
   * Wrapping read-only {@link El#fitLines} fields aligned at the start, in the center and at the
   * end ({@link El#textAlign}), each with a highlighted range link and a background mark, for a
   * window of 356 by 76: the stored image {@code field-text-align}.
   */
  public static El alignedFields() {
    String text = "See the docs for aligned rows and links.";
    int linkFrom = text.indexOf("docs");
    int linkTo = linkFrom + 4;
    int markFrom = text.indexOf("rows");
    int markTo = markFrom + 4;
    El root = row().padding(8).gap(8).fill(0xFFFFFFFF);
    for (Style.Align align :
        new Style.Align[] {Style.Align.START, Style.Align.CENTER, Style.Align.END}) {
      String key = align.name().toLowerCase(Locale.ROOT);
      root.child(el().w(108)
          .padding(6)
          .fill(0xFFF1F5F9)
          .child(El.text(text)
              .key(key)
              .editable(v -> {})
              .readOnly()
              .multiline()
              .wrapText()
              .fitLines()
              .fontSize(13)
              .color(0xFF1A1A1A)
              .selectionColor(0x553B82F6)
              .textAlign(align)
              .wFull()
              .highlight("link", (line, state, out) -> {
                out.color(linkFrom, linkTo, 0xFF2563EB);
                out.underline(linkFrom, linkTo, 0xFF2563EB);
                return null;
              })
              .decorate((line, start, content, out) -> out.background(markFrom, markTo, 0xFFFDE68A))
              .child(el().key(key + "-link")
                  .role("link")
                  .label("docs")
                  .range(linkFrom, linkTo)
                  .whenHovered(l -> l.fill(0x222563EB)))));
    }
    return root;
  }

  // ---- fallback fonts ---------------------------------------------------------------------

  private static Font hebrew;
  private static Font thai;
  private static Font emoji;
  private static Font cbdtEmoji;

  /** Noto Sans Hebrew from the test resources, opened on first use. */
  public static synchronized Font hebrew() {
    if (hebrew == null) {
      hebrew = Font.resource(Examples.class, "/fonts/NotoSansHebrew-Regular.ttf");
    }
    return hebrew;
  }

  /** Noto Sans Thai from the test resources, opened on first use. */
  public static synchronized Font thai() {
    if (thai == null) {
      thai = Font.resource(Examples.class, "/fonts/NotoSansThai-Regular.ttf");
    }
    return thai;
  }

  /** Twemoji Mozilla (COLR version 0 subset) from the test resources, opened on first use. */
  public static synchronized Font emoji() {
    if (emoji == null) {
      emoji = Font.resource(Examples.class, "/fonts/TwemojiMozilla-Subset.ttf");
    }
    return emoji;
  }

  /** Inter falling back to {@link #emoji()} for color emoji. */
  public static Font emojiChain() {
    return Font.sans().withFallback(emoji());
  }

  /** Noto Color Emoji (CBDT bitmap subset) from the test resources, opened on first use. */
  public static synchronized Font cbdtEmoji() {
    if (cbdtEmoji == null) {
      cbdtEmoji = Font.resource(Examples.class, "/fonts/NotoColorEmoji-Subset.ttf");
    }
    return cbdtEmoji;
  }

  /** Inter falling back to {@link #cbdtEmoji()} for CBDT bitmap color emoji. */
  public static Font cbdtEmojiChain() {
    return Font.sans().withFallback(cbdtEmoji());
  }

  /**
   * Text with CBDT color bitmap emoji scaled to two sizes beside normal text, colored text and
   * reduced opacity, in a window of 280 by 92.
   */
  public static El cbdtColorEmoji() {
    Font chain = cbdtEmojiChain();
    return col()
        .wFull()
        .hFull()
        .padding(10)
        .gap(6)
        .fill(0xFFFFFFFF)
        .children(
            El.text("Release ready 🎉 great work 👍 😀")
                .font(chain)
                .fontSize(14)
                .color(0xFF1A1A1A),
            El.text("Larger 😀 🎉 👍").font(chain).fontSize(22).color(0xFF1A1A1A),
            row()
                .gap(12)
                .children(
                    El.text("Colored 😀 🎉").font(chain).fontSize(14).color(0xFF2563EB),
                    El.text("Faded 👍 😀")
                        .font(chain)
                        .fontSize(14)
                        .color(0xFF1A1A1A)
                        .opacity(0.45f)));
  }

  /**
   * Steps of a script for {@link #colorEmoji} in a window of 280 by 112: types text with color
   * emoji and selects across normal text and two emoji.
   */
  public static final String COLOR_EMOJI_SCRIPT = """
      press #name
      type "Hello 😀🎉 ok 👍"
      key Home
      key ArrowRight
      key ArrowRight
      key ArrowRight
      key ArrowRight
      key ArrowRight shift
      key ArrowRight shift
      key ArrowRight shift
      key ArrowRight shift
      key ArrowRight shift
      key ArrowRight shift
      """;

  /**
   * Text with COLR version 0 color emoji next to normal text (including colored text and reduced
   * opacity) and an editable field for selecting over them, in a window of 280 by 112.
   */
  public static El colorEmoji(Form form) {
    Font chain = emojiChain();
    return col()
        .wFull()
        .hFull()
        .padding(10)
        .gap(6)
        .fill(0xFFFFFFFF)
        .children(
            El.text("Release ready 🎉 great work 👍 😀")
                .font(chain)
                .fontSize(14)
                .color(0xFF1A1A1A),
            row()
                .gap(12)
                .children(
                    El.text("Colored 😀 🎉").font(chain).fontSize(14).color(0xFF2563EB),
                    El.text("Faded 👍 😀")
                        .font(chain)
                        .fontSize(14)
                        .color(0xFF1A1A1A)
                        .opacity(0.45f)),
            El.text(form.name)
                .editable(name -> form.name = name)
                .key("name")
                .label("Message")
                .font(chain)
                .fontSize(14)
                .color(0xFF1A1A1A)
                .padding(6, 8)
                .radius(6)
                .border(1, 0xFFD4D4D8)
                .fill(0xFFF8FAFC)
                .wFull());
  }

  /**
   * Inter, falling back to JetBrains Mono for its symbols, box drawing and arrows, to Noto Sans
   * Hebrew and to Noto Sans Thai: the chain of the stored images fallback-*.
   */
  public static Font fallbackChain() {
    return Font.sans().withFallback(Font.mono(), hebrew(), thai());
  }

  /**
   * Lines in fallback fonts, dark on white, for a window of 360 by 156: the stored images
   * fallback-1x and -2x. JetBrains Mono's box drawing and math after Inter, and Inter's stars
   * and circled digits after JetBrains Mono; Hebrew, right to left within its run, around a
   * number, whose digits stay in order; Thai, with marks above and below its letters; and Chinese,
   * which no font of the chain has, as Inter's "not defined" glyph.
   */
  public static El fallbackText() {
    Font chain = fallbackChain();
    El sheet = col().padding(8).gap(2).fill(0xFFFFFFFF).wFull().hFull();
    for (String line : new String[] {
      "Kunden ├─ Bestellungen ∀ id ∈ ℕ ✕",
      "Kunde: שלום עולם, Tel Aviv",
      "הזמנה 1234 נשלחה",
      "ลูกค้า: สมชาย ใจดี",
      "中文 fehlt"
    }) {
      sheet.child(El.text(line).font(chain).fontSize(13).color(0xFF1A1A1A));
    }
    sheet.child(El.text("SELECT '★ ① ♥' AS note; -- ✓")
        .font(Font.mono().withFallback(Font.sans()))
        .fontSize(13)
        .color(0xFF1A1A1A));
    return sheet;
  }

  /**
   * Steps of a script for {@link #fallbackField} in a window of 240 by 80: Inter, JetBrains Mono,
   * Thai and Hebrew typed, a selection from Inter into JetBrains Mono, the caret after it.
   */
  public static final String FALLBACK_FIELD = """
      press #name
      type "id ├─ ไม้ שלום"
      key Home
      key ArrowRight
      key ArrowRight
      key ArrowRight shift
      key ArrowRight shift
      key ArrowRight shift
      """;

  /** A text field as in {@link #form}, 200 wide, in the fonts of {@link #fallbackChain}. */
  public static El fallbackField(Form form) {
    return col()
        .wFull()
        .hFull()
        .center()
        .fill(0xFF101014)
        .child(field(form.name, name -> form.name = name)
            .key("name")
            .label("Name")
            .font(fallbackChain())
            .w(200));
  }

  /** Lighter while the pointer is over it, darker while it is pressed, and a hand as the cursor. */
  private static El toggle(boolean on, Runnable onPress) {
    El knob = el().key("knob")
        .size(18, 18)
        .radius(9)
        .fill(0xFFFFFFFF)
        .absolute(on ? 18 : 2, 2)
        .motion(Spring.SNAP);
    return el().key("switch")
        .role("switch")
        .label("Lights")
        .checked(on)
        .size(38, 22)
        .radius(11)
        .fill(on ? 0xFF3B82F6 : 0xFF3A3A40)
        .whenHovered(e -> e.fill(on ? 0xFF60A5FA : 0xFF4A4A52))
        .whenPressed(e -> e.fill(on ? 0xFF2563EB : 0xFF2C2C31))
        .cursor(Cursor.POINTER)
        .focusable()
        .onPress(onPress)
        .motion(Spring.SNAP)
        .child(knob);
  }

  // ---- images ----------------------------------------------------------------------------------

  /**
   * A made-up photo: smooth colors with fine diagonal stripes, which alias where an image is
   * sampled badly, and a dark frame of one pixel, which a sampler that reads one texel off shows.
   */
  public static Pixels photo(int width, int height) {
    byte[] rgba = new byte[width * height * 4];
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        int at = (y * width + x) * 4;
        double u = (double) x / width;
        double v = (double) y / height;
        boolean stripe = ((x + y) / 2) % 2 == 0;
        boolean frame = x == 0 || y == 0 || x == width - 1 || y == height - 1;
        int r = frame ? 20 : (int) (40 + 180 * u + (stripe ? 30 : 0));
        int g = frame ? 30 : (int) (60 + 150 * v + (stripe ? 0 : 25));
        int b = frame ? 60 : (int) (200 - 120 * u * v);
        rgba[at] = (byte) Math.min(r, 255);
        rgba[at + 1] = (byte) Math.min(g, 255);
        rgba[at + 2] = (byte) Math.min(b, 255);
        rgba[at + 3] = (byte) 0xFF;
      }
    }
    return new Pixels(width, height, rgba);
  }

  /**
   * A disk in two colors on transparency, with an edge that fades over a quarter of its radius
   * and a translucent ring: alpha at every level from 0 to 255.
   */
  public static Pixels disk(int size) {
    byte[] rgba = new byte[size * size * 4];
    double radius = size / 2.0;
    for (int y = 0; y < size; y++) {
      for (int x = 0; x < size; x++) {
        int at = (y * size + x) * 4;
        double d = Math.hypot(x + 0.5 - radius, y + 0.5 - radius) / radius;
        double alpha = d < 0.75 ? 1 : d < 1 ? (1 - d) * 4 : 0;
        if (d > 0.4 && d < 0.5) {
          alpha = 0.35;
        }
        boolean left = x < size / 2;
        rgba[at] = (byte) (left ? 0xF5 : 0x22);
        rgba[at + 1] = (byte) (left ? 0x9E : 0xC5);
        rgba[at + 2] = (byte) (left ? 0x0B : 0x5E);
        rgba[at + 3] = (byte) Math.round(alpha * 255);
      }
    }
    return new Pixels(size, size, rgba);
  }

  private static final Map<String, Image> IMAGES = new HashMap<>();

  /** An image of the test, made once: making the levels of a large one takes a moment. */
  public static Image image(String name, Pixels pixels, float scale) {
    return IMAGES.computeIfAbsent(name + "@" + scale, key -> Image.of(pixels, scale));
  }

  /**
   * Images in a window of 320 by 220 at {@code scale}: one to one, magnified, made smaller, and
   * 4000 pixels made 60 and 100, with alpha over text and under text, in rounded clips with a
   * radius per corner, at half opacity, fitted to cover and to contain, translucent on light and
   * dark, and drawn as color masks (one to one, minified, and magnified at half opacity).
   */
  public static El images(float scale) {
    int s = Math.round(scale * 2);
    Image exact = image("exact-" + s, photo(20 * s, 15 * s), scale);
    Image tiny = image("tiny", photo(10, 8), 1);
    Image medium = image("medium", photo(400, 300), 1);
    Image huge = image("huge", photo(4000, 2000), 1);
    Image disk = image("disk", disk(48), 1);
    Image maskExact = image("mask-exact-" + s, disk(12 * s), scale);
    Image maskSmall = image("mask-small", disk(16), 1);
    El light = el().absolute(0, 0)
        .size(160, 220)
        .fill(0xFFF5F5F4)
        .children(
            El.image(exact).absolute(8, 8).key("exact"),
            El.image(tiny).absolute(56, 8).size(80, 64).key("magnified"),
            El.image(medium).absolute(8, 80).size(80, 60).key("smaller"),
            El.image(huge).absolute(92, 80).size(60, 30).key("huge"),
            El.text("Unter dem Bild").fontSize(13).color(0xFF1F2937).absolute(8, 150),
            El.image(disk).absolute(20, 140).size(36, 36).key("over-text"),
            El.image(disk).absolute(92, 120).key("disk"),
            El.text("Über dem Bild").fontSize(13).color(0xFF111827).absolute(84, 136),
            El.image(medium)
                .absolute(8, 186)
                .size(60, 28)
                .radius(10, 2, 14, 0)
                .fit(Image.Fit.COVER)
                .key("cover"),
            El.image(medium)
                .absolute(76, 186)
                .size(76, 28)
                .fit(Image.Fit.CONTAIN)
                .fill(0xFFE7E5E4)
                .radius(6)
                .key("contain"));
    El dark = el().absolute(160, 0)
        .size(160, 220)
        .fill(0xFF1B1C1F)
        .children(
            El.image(disk).absolute(8, 8).key("disk-dark"),
            El.image(maskExact).absolute(16, 60).color(0xFFA78BFA).key("mask-exact"),
            El.image(disk).absolute(64, 8).size(72, 72).opacity(0.5f).key("half"),
            El.image(medium)
                .absolute(8.5f, 90.25f)
                .size(70.5f, 52.3f)
                .radius(16)
                .key("rounded"),
            el().absolute(84, 90)
                .size(68, 50)
                .radius(12)
                .clip()
                .child(El.image(huge).absolute(-16, 0).size(100, 50).key("clipped")),
            El.text("SELECT 1").font(Font.mono()).fontSize(12).color(0xFFE4E5E9).absolute(10, 154),
            El.image(disk).absolute(40, 146).size(30, 30).key("over-mono"),
            El.image(disk).absolute(10, 180).size(32, 32).color(0xFF38BDF8).key("mask"),
            El.image(maskSmall)
                .absolute(48, 180)
                .size(32, 32)
                .color(0xFFF43F5E)
                .opacity(0.5f)
                .key("mask-half"),
            El.image(tiny)
                .absolute(90, 150)
                .size(62, 62)
                .radius(31)
                .opacity(0.75f)
                .key("round"));
    return el().wFull().hFull().children(light, dark);
  }
}
