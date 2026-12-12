package com.rethinkj.ui.examples;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.Variant.MUTED;
import static com.rethinkj.ui.kit.Label.label;
import static com.rethinkj.ui.kit.TitleBar.titleBar;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.editor.CodeEditor;
import com.rethinkj.ui.kit.AppIcon;
import com.rethinkj.ui.kit.Breadcrumb;
import com.rethinkj.ui.kit.Button;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.ComboBox;
import com.rethinkj.ui.kit.CommandPalette;
import com.rethinkj.ui.kit.Completion;
import com.rethinkj.ui.kit.DataGrid;
import com.rethinkj.ui.kit.DataGrid.Column;
import com.rethinkj.ui.kit.DataGrid.Filter;
import com.rethinkj.ui.kit.DataGrid.Mode;
import com.rethinkj.ui.kit.DataGrid.Selection;
import com.rethinkj.ui.kit.DataGrid.SortKey;
import com.rethinkj.ui.kit.DatePicker;
import com.rethinkj.ui.kit.DateRangePicker;
import com.rethinkj.ui.kit.GridChanges;
import com.rethinkj.ui.kit.Menu;
import com.rethinkj.ui.kit.NavList;
import com.rethinkj.ui.kit.Popover;
import com.rethinkj.ui.kit.Select;
import com.rethinkj.ui.kit.Split.Position;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.Tabs.Tab;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Toolbar;
import com.rethinkj.ui.render.GpuPresenter;
import com.rethinkj.ui.text.TextRendering;
import com.rethinkj.ui.window.Window;
import com.rethinkj.ui.window.WindowLoop;
import com.rethinkj.ui.window.Windows;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Every component of the kit in the arrangements a database tool has them in, one section at a
 * time, in the kit's two themes: the sections at the left, the chosen one at the right, and below
 * the sections a select that switches the theme, or follows the system's light or dark setting
 * ("System", where the window starts; the title bar's mark then shows the system's accent color).
 */
public final class Showcase {

  /** The themes to show. */
  enum Look {
    DARK("Dark", Theme.DARK),
    LIGHT("Light", Theme.LIGHT),
    /** The kit's dark or light theme, as the system is set, following it while the app runs. */
    SYSTEM("System", null);

    final String title;
    final Theme theme; // null for SYSTEM

    Look(String title, Theme theme) {
      this.title = title;
      this.theme = theme;
    }

    /** The name of the folder of a script's snaps in this look, as {@code dark}. */
    String slug() {
      return name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }
  }

  /** The sections, in the order of the list at the left. */
  enum Section {
    BUTTONS(
        "Buttons", "Buttons, toggles and checkboxes, at rest and in their states.", Symbol.CIRCLE),
    FIELDS("Text fields", "Fields in their states, and a form with selects.", Symbol.TEXT_T),
    MENUS(
        "Menus and overlays",
        "A dropdown, a context menu, tooltips, a dialog, combo boxes and the command palette.",
        Symbol.NAVIGATION),
    GRID(
        "Data grid",
        "A result set: numbers, dates, NULLs, long text, two sort keys.",
        Symbol.TABLE),
    TREE(
        "Tree",
        "The schema of three servers, with the columns of a table beside it.",
        Symbol.DATABASE),
    WORKBENCH("Tabs and split", "The frame of a database tool, in small.", Symbol.WINDOW),
    DETAILS(
        "Table details",
        "A table's path, tools, properties and columns, with a filter.",
        Symbol.DOCUMENT_TABLE),
    PROGRESS(
        "Progress",
        "Bars, a running bar, a line on a card's edge and spinners.",
        Symbol.ARROW_DOWNLOAD),
    TYPE("Typography", "The theme's text styles, figures and letterforms.", Symbol.TEXT_CASE_TITLE),
    COLOR("Color", "Every color of the theme, by group.", Symbol.SQUARE_MULTIPLE),
    CONTRAST("Contrast", "WCAG contrast of each color on each background.", Symbol.EYE),
    ICONS("Icons", "The named symbols of the icon font at the theme's size.", Symbol.STAR);

    final String title;
    final String description;
    final Symbol symbol;

    Section(String title, String description, Symbol symbol) {
      this.title = title;
      this.description = description;
      this.symbol = symbol;
    }
  }

  Look look;
  /** Whether the system is set to dark, as the window loop says; for {@link Look#SYSTEM}. */
  boolean systemDark;
  /** The system's accent color, 0 where it has none: the title bar's mark in the system look. */
  int systemAccent;

  Section section = Section.BUTTONS;
  final Menu.State lookMenu = new Menu.State();
  String said = ""; // what the last action did, in the status line

  // Buttons
  boolean autocommit = true;
  boolean readOnly;
  boolean nullText = true;
  boolean ssl = true;
  boolean savePassword;

  // Text fields
  String search = "";
  String table = "orders_2024";
  String alias = "monthly_revenue";
  LocalDate due = LocalDate.of(2026, 11, 28);
  final DatePicker.State duePicker = new DatePicker.State();
  LocalDateTime scheduled = LocalDateTime.of(2026, 11, 28, 14, 30);
  final DatePicker.State scheduledPicker = new DatePicker.State();
  DateRangePicker.Range period =
      new DateRangePicker.Range(LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 20));
  final DateRangePicker.State periodPicker = new DateRangePicker.State();
  String name = "Shop (local)";
  String host = "localhost";
  String port = "5432";
  String database = "shop";
  String user = "";
  int driver = 0;
  Sections.Isolation isolation = Sections.Isolation.READ_COMMITTED;
  final Menu.State driverMenu = new Menu.State();
  final Menu.State isolationMenu = new Menu.State();
  String sql = "SELECT name, total\nFROM orders\nWHERE total > 100\nORDER BY total DESC;";
  final CodeEditor.State sqlEditor = new CodeEditor.State();
  final Completion.State sqlCompletion = new Completion.State();
  App<Showcase> app; // puts a completion in place
  // Minified, so that Control+Alt+L has something to format.
  String json = "{\"id\":1042,\"customer\":\"Ada Lovelace\",\"paid\":true,"
      + "\"items\":[{\"sku\":\"A-17\",\"qty\":2},{\"sku\":\"B-03\",\"qty\":1}],\"note\":null}";
  final CodeEditor.State jsonEditor = new CodeEditor.State();

  // Menus and overlays
  final Menu.State options = new Menu.State();
  final ComboBox.State schemaBox = new ComboBox.State();
  int schema = 0;
  final ComboBox.State hostBox = new ComboBox.State();
  final ComboBox.State productBox = new ComboBox.State();
  Sections.Product product = Sections.PRODUCTS.get(0);
  String recentHost = "db.staging.internal";
  final CommandPalette.State palette = new CommandPalette.State();
  final Menu.State context = new Menu.State();
  boolean lineNumbers = true;
  boolean wordWrap;
  final String[] queries = Sections.SAVED.clone();
  int saved = 1; // the selected one of the queries
  boolean renaming;
  String rename = "";

  // Data grid
  List<SortKey> sort = List.of(new SortKey(1, false), new SortKey(3, true));
  List<Samples.Order> rows = Samples.sorted(sort);
  final Selection selection = new Selection(Mode.CELLS);
  final Menu.State gridMenu = new Menu.State();
  // Leaves out the refunded orders; the rows the filters keep, and the changes to them, by id.
  List<Filter> gridFilters =
      List.of(new Filter(6, new Filter.OneOf(List.of("paid", "pending", "shipped"))));
  List<Samples.Order> kept = keep();
  final GridChanges changes = new GridChanges(new GridChanges.Rows() {
    @Override
    public int count() {
      return kept.size();
    }

    @Override
    public long key(int row) {
      return kept.get(row).id();
    }

    @Override
    public int place(long key) {
      for (int row = 0; row < kept.size(); row++) {
        if (kept.get(row).id() == key) {
          return row;
        }
      }
      return -1;
    }

    @Override
    public String cell(int row, int column) {
      return Samples.orderColumns(kept).get(column).cell().apply(row);
    }
  });

  // Tree
  final List<Samples.Node> catalog = Samples.catalog();
  final Set<Samples.Node> open = new HashSet<>();
  Samples.Node node;
  final Selection columns = new Selection(Mode.ROWS);
  final Set<Samples.Node> nullableToggled = new HashSet<>(); // columns whose box was pressed

  // Tabs and split
  final Set<Samples.Node> benchOpen = new HashSet<>();
  Samples.Node benchNode;
  List<Tab> tabs = List.of(
      new Tab("Console", false, false),
      new Tab("customers.sql"),
      new Tab("orders by month.sql", true, true),
      new Tab("products.sql"));
  int tab = 2;
  Position sidebar = Position.first(200);
  Position editor = Position.share(0.42f);
  String query = """
      SELECT date_trunc('month', o.created_at) AS month,
             count(*) AS orders,
             sum(o.amount) AS total
      FROM orders o
      WHERE o.status <> 'refunded'
      GROUP BY 1
      ORDER BY 1 DESC;""";
  final CodeEditor.State queryEditor = new CodeEditor.State();
  final Selection results = new Selection(Mode.ROWS);

  // Table details
  List<String> path = List.of("localhost", "shop", "public", "orders");
  final Breadcrumb.State crumbs = new Breadcrumb.State();
  final Button.Copied copied = new Button.Copied(); // the copy a property's button confirms
  final Toolbar.State tools = new Toolbar.State();
  final Menu.State runMenu = new Menu.State();
  final Popover.State filter = new Popover.State();
  boolean wrapValues;
  boolean showSystem;
  String filterColumn = "status";
  String filterValue = "paid";
  List<String> filters = new java.util.ArrayList<>(List.of("total > 100"));

  /**
   * The smallest window, narrow enough that the path and the toolbar of Table details give way
   * into menus, as the narrow step of showcase.txt shows them.
   */
  static final float MIN_WIDTH = 620;

  static final float MIN_HEIGHT = 480;

  // Progress
  static final double SIZE = 80; // megabytes of the made-up download
  double downloaded; // megabytes so far
  boolean downloading;
  boolean failed;
  private int download; // counts the downloads, so that a step of an old one does nothing

  /** Starts the made-up download: 4 MB each quarter of a second of the app's clock. */
  boolean isNullable(Samples.Node column) {
    boolean sample = column.name.equals("shipped_at") || column.name.equals("note");
    return sample != nullableToggled.contains(column);
  }

  void toggleNullable(Samples.Node column) {
    if (!nullableToggled.add(column)) {
      nullableToggled.remove(column);
    }
  }

  void startDownload() {
    downloaded = 0;
    failed = false;
    downloading = true;
    int run = ++download;
    for (int step = 1; step <= SIZE / 4; step++) { // all at once, so a long advance runs them all
      app.after(0.25 * step, () -> {
        if (run == download) {
          downloaded = Math.min(SIZE, downloaded + 4);
          downloading = downloaded < SIZE;
          taskbar();
        }
      });
    }
    taskbar();
  }

  /** Lets the download fail where it is. */
  void failDownload() {
    download++;
    downloading = false;
    failed = true;
    taskbar();
  }

  /**
   * The download on the window's taskbar button as well: a bar while it runs, red where it
   * failed, none once it is done. A script has no taskbar button.
   */
  private void taskbar() {
    Windows.Handle handle = app == null ? null : app.windows().of(app);
    Window window = handle == null ? null : handle.window();
    if (window != null) {
      float done = (float) (downloaded / SIZE);
      window.progress(
          failed
              ? Window.Progress.ERROR
              : downloading ? Window.Progress.NORMAL : Window.Progress.NONE,
          done);
    }
  }

  Showcase(Look look) {
    this.look = look;
    changeSome();
    List<Samples.Node> orders = Samples.path(catalog, "localhost", "shop", "public", "orders");
    open.addAll(orders);
    open.add(catalog.get(1)); // staging, whose databases are not known yet
    node = orders.getLast();
    columns.select(2, 0);
    List<Samples.Node> shop = Samples.path(catalog, "localhost", "shop", "public");
    benchOpen.addAll(shop);
    benchNode = shop.getLast().find("orders");
    results.select(1, 0);
  }

  Theme theme() {
    return look == Look.SYSTEM ? (systemDark ? Theme.DARK : Theme.LIGHT) : look.theme;
  }

  void show(Section value) {
    section = value;
  }

  void look(Look value) {
    look = value;
  }

  /** The look's name, and for the system's which theme it is now. */
  String lookTitle() {
    return look == Look.SYSTEM ? "System (" + (systemDark ? "dark" : "light") + ")" : look.title;
  }

  void sort(List<SortKey> keys) {
    sort = keys;
    rows = Samples.sorted(keys);
    kept = keep();
  }

  void gridFilters(List<Filter> next) {
    gridFilters = next;
    kept = keep();
  }

  /** The rows the filters keep, as the app's own filtering, which the grid leaves to it. */
  private List<Samples.Order> keep() {
    List<Column> columns = Samples.orderColumns(rows);
    return java.util.stream.IntStream.range(0, rows.size())
        .filter(row -> gridFilters.stream()
            .allMatch(gridFilter ->
                gridFilter.matches(columns.get(gridFilter.column()).cell().apply(row))))
        .mapToObj(rows::get)
        .toList();
  }

  /** A row in each state: a changed customer, a new row, a deleted row and a refused amount. */
  void changeSome() {
    changes.set(1, 1, "Ada King");
    changes.insert(2);
    changes.set(3, 1, "Grace Hopper");
    changes.delete(List.of(new DataGrid.Range(5, 0, 5, DataGrid.Range.ALL)));
    changes.set(7, 3, "-12.00");
    changes.error(7, 3, "violates check constraint");
  }

  void toggle(Set<Samples.Node> nodes, Samples.Node node, boolean open) {
    if (open) {
      nodes.add(node);
    } else {
      nodes.remove(node);
    }
  }

  void startRename() {
    rename = queries[saved];
    renaming = true;
  }

  void say(String what) {
    said = what;
  }

  /** The app in a look, as {@link #main} runs it and the tests drive it. */
  static App<Showcase> app(Look look) {
    App<Showcase> app =
        new App<>(new Showcase(look), Showcase::view).provide(Theme.CURRENT, Showcase::theme);
    app.state().app = app;
    // A script's images are stored, so they must not depend on the platform.
    app.textRendering(TextRendering.LINUX);
    return app;
  }

  public static void main(String[] args) throws IOException {
    App<Showcase> app = app(Look.DARK);
    if (Script.handle(args, app)) {
      return;
    }
    app.textRendering(TextRendering.platform());
    Showcase state = app.state();
    state.look = Look.SYSTEM; // the window follows the system until another look is chosen
    Window.Options options = Identity.options(
            Showcase.class, "Showcase", Identity.VIOLET, Symbol.SHAPES)
        .frameless()
        .minimumSize(MIN_WIDTH, MIN_HEIGHT);
    try (Window window = Window.open("Showcase", 1100, 720, options);
        GpuPresenter presenter = new GpuPresenter(window)) {
      new WindowLoop(window, app, presenter)
          .appearance(appearance -> {
            state.systemDark = appearance.dark();
            state.systemAccent = appearance.accent();
          })
          .run();
    }
  }

  static El view(Showcase state) {
    Theme theme = Theme.CURRENT.get();
    // docs:start showcase-sidebar
    El nav = NavList.navList(
            List.of(Section.values()),
            state.section,
            section -> NavList.item(section.symbol, section.title),
            state::show)
        .key("sections")
        .label("Sections")
        .grow(1);
    El sidebar = Card.flush(
            Card.inset(nav),
            col()
                .padding(0, theme.space().m(), theme.space().m(), theme.space().m())
                .gap(theme.space().s())
                .child(label(MUTED, "Theme"))
                .child(Select.select(
                        List.of(Look.values()),
                        state.look,
                        look -> look.title,
                        state.lookMenu,
                        state::look)
                    .key("look")
                    .label("Theme")
                    .wFull()))
        .w(200)
        .shrink(0);
    // docs:end showcase-sidebar
    El root = col()
        .wFull()
        .hFull()
        .fill(theme.surface().window())
        .child(titleBar(
            AppIcon.appIcon(
                16,
                state.look == Look.SYSTEM && state.systemAccent != 0
                    ? state.systemAccent
                    : theme.accent().color(),
                Symbol.SHAPES),
            "Showcase · " + state.lookTitle()))
        .child(row()
            .grow(1)
            .minSize(0, 0)
            .padding(0, theme.space().m(), theme.space().m(), theme.space().m())
            .gap(theme.space().m())
            .child(sidebar)
            .child(Sections.section(state)));
    return root.onKey(CommandPalette.keys(state.palette))
        .overlay(Sections.dialog(state))
        .overlay(Sections.palette(state));
  }
}
