package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Button.Variant.GHOST;
import static com.rethinkj.ui.kit.Button.Variant.PRIMARY;
import static com.rethinkj.ui.kit.Button.Variant.SECONDARY;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Badge;
import com.rethinkj.ui.kit.Button;
import com.rethinkj.ui.kit.Callout;
import com.rethinkj.ui.kit.ComboBox;
import com.rethinkj.ui.kit.CommandPalette;
import com.rethinkj.ui.kit.Dialog;
import com.rethinkj.ui.kit.Drawer;
import com.rethinkj.ui.kit.FilterList;
import com.rethinkj.ui.kit.FilterTree;
import com.rethinkj.ui.kit.HuePicker;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Markdown;
import com.rethinkj.ui.kit.MarkdownDocument;
import com.rethinkj.ui.kit.Menu;
import com.rethinkj.ui.kit.MenuBar;
import com.rethinkj.ui.kit.Popover;
import com.rethinkj.ui.kit.Prop;
import com.rethinkj.ui.kit.Properties;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.TextField;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Toast;
import com.rethinkj.ui.kit.Toasts;
import com.rethinkj.ui.kit.Tooltip;
import java.util.ArrayList;
import java.util.List;

/** The examples of the pages about menus, dialogs and other overlays. */
final class Overlays {

  final Menu.State options = new Menu.State();
  final Menu.State context = new Menu.State();
  final MenuBar.State bar = new MenuBar.State();
  final Popover.State filterPopover = new Popover.State();
  final Popover.State modelPopover = new Popover.State();
  final FilterList.State modelFilter = new FilterList.State();
  String model = "Atlas mini";
  final Popover.State branchPopover = new Popover.State();
  final FilterTree.State branchTree = new FilterTree.State().open("Local", "Local/feat/");
  String branch = "main";
  final CommandPalette.State palette = new CommandPalette.State();
  App<?> app; // set by whoever makes the app
  boolean autocommit = true;
  boolean renaming;
  boolean editing;
  boolean inspecting;
  boolean restarting = true;
  boolean dropping = true;
  boolean prompting = true;
  boolean connecting;
  boolean addingProperty;
  String connection = "prod-eu";
  String draft = ""; // the name in the drawer, written to connection on Save
  final List<String> properties = new ArrayList<>();
  int property;
  String value = "";
  final ComboBox.State propertyBox = new ComboBox.State();
  static final List<String> PROPERTIES = List.of("sslmode", "connectTimeout", "applicationName");
  String name = "orders";
  String newName = "";
  String tableName = "orders";
  String dropped;
  final Toasts toasts = new Toasts();
  Toasts.Handle export;
  String filter = "";
  String said = "";
  String pattern = "(order";
  final MarkdownDocument changes = Markdown.parse("""
      ### Version 2.4
      - Tooltips show any content
      - Keys on keycaps in tooltips
      - Errors at fields in their color
      """);

  void run() {
    said = "run";
  }

  void toggleAutocommit() {
    autocommit = !autocommit;
  }

  void csv() {
    said = "csv";
  }

  void open() {
    said = "open";
  }

  void copy() {
    said = "copy";
  }

  void newQuery() {
    said = "new";
  }

  void exit() {
    said = "exit";
  }

  void undo() {
    said = "undo";
  }

  void filter(String value) {
    filter = value;
  }

  void refresh() {
    said = "refresh";
  }

  void update() {
    said = "update";
  }

  void pattern(String value) {
    pattern = value;
  }

  void newName(String value) {
    newName = value;
  }

  void startRename() {
    newName = name;
    renaming = true;
  }

  void rename() {
    name = newName;
    renaming = false;
  }

  void cancel() {
    renaming = false;
  }

  void startEdit() {
    draft = connection;
    editing = true;
  }

  void saveEdit() {
    connection = draft;
    editing = false;
  }

  void cancelEdit() {
    editing = false;
  }

  void toggleInspect() {
    inspecting = !inspecting;
  }

  void closeInspect() {
    inspecting = false;
  }

  void restart() {
    restarting = false;
  }

  void cancelRestart() {
    restarting = false;
  }

  void dropTable() {
    dropping = false;
  }

  void cancelDrop() {
    dropping = false;
  }

  void tableName(String value) {
    tableName = value;
  }

  void renameTable() {
    name = tableName;
    prompting = false;
  }

  void cancelPrompt() {
    prompting = false;
  }

  void newConnection() {
    connection = "";
    properties.clear();
    connecting = true;
  }

  void draft(String name) {
    draft = name;
  }

  void connection(String name) {
    connection = name;
  }

  void connect() {
    connecting = false;
  }

  void cancelConnection() {
    connecting = false;
  }

  void addProperty() {
    property = 0;
    value = "";
    addingProperty = true;
  }

  void property(int index) {
    property = index;
  }

  void value(String text) {
    value = text;
  }

  void propertyAdded() {
    properties.add(PROPERTIES.get(property) + "=" + value);
    addingProperty = false;
  }

  void cancelProperty() {
    addingProperty = false;
  }

  void save() {
    renaming = false;
  }

  void test() {
    said = "test";
  }

  void drop() {
    dropped = "orders";
  }

  void restore() {
    said = "restore";
  }

  void dismiss() {
    dropped = null;
  }

  // docs:start toasts-handlers
  void saved() {
    toasts.show(Callout.Kind.SUCCESS, "Saved orders.sql");
  }

  void export() {
    export = toasts.progress("Exporting customers.csv…", 0.65);
  }

  void failed() {
    toasts.show(Callout.Kind.DANGER, "Export failed", "Retry", this::export);
  }
  // docs:end toasts-handlers

  void openExport() {
    said = "open-export";
  }

  void showInFolder() {
    said = "show-in-folder";
  }

  // docs:start toasts-structured
  void exported() {
    toasts.show(
        Callout.Kind.SUCCESS,
        "Export finished",
        Toasts.options()
            .text("Wrote 4,280 rows to customers.csv in the exports folder.")
            .action("Open", this::openExport)
            .action("Show in folder", this::showInFolder));
  }
  // docs:end toasts-structured

  void format() {
    said = "format";
  }

  void orders() {
    said = "orders";
  }

  void customers() {
    said = "customers";
  }

  void pin() {
    said = "pin";
  }

  void revenue() {
    said = "revenue";
  }

  // docs:start command-palette-refresh
  void dropTable(String table) { // a row action of an Entries.background source
    app.background("drop " + table, () -> drop(table), this::tableDropped, this::dropFailed);
  }

  void tableDropped(String table) { // back on the app's thread
    said = "dropped " + table;
    palette.refresh(); // the typed text is searched again; the highlighted entry stays
  }
  // docs:end command-palette-refresh

  void dropFailed(Exception error) {
    said = error.getMessage();
  }

  static String drop(String table) {
    return table;
  }

  void chooseModel(String chosen) {
    model = chosen;
    modelPopover.close();
  }

  static El menus(Overlays state) {
    // docs:start menu
    List<Menu.Item> items = List.of(
        Menu.item("Run selection", state::run).shortcut(Key.CONTROL, "Enter"),
        Menu.item("Autocommit", state::toggleAutocommit).checked(state.autocommit),
        Menu.separator(),
        Menu.submenu(
            "Export",
            List.of(Menu.item("CSV", state::csv), Menu.item("JSON", null)))); // null: disabled
    El button = Button.button(SECONDARY, "Options", state.options::toggle).key("options");
    El dropdown = Menu.dropdown(button, state.options, items);
    // docs:end menu
    // docs:start context-menu
    El row = row()
        .key("row")
        .padding(8)
        .child(Label.label("orders"))
        .role("listitem")
        .label("orders");
    El withMenu = Menu.contextMenu(
        row,
        state.context,
        List.of(Menu.item("Open", state::open), Menu.item("Copy name", state::copy)));
    // docs:end context-menu
    return Frame.of(dropdown, withMenu).onKey(Menu.shortcuts(items));
  }

  Theme.Hue hue = Theme.Hue.RED;

  void hue(Theme.Hue value) {
    hue = value;
  }

  /** Items with a swatch before their text; shown on the page, not run as an example. */
  static List<Menu.Item> colors(Overlays state) {
    // docs:start menu-leading
    List<Menu.Item> colors = new ArrayList<>();
    for (Theme.Hue each : Theme.Hue.values()) {
      colors.add(Menu.item(HuePicker.name(each), () -> state.hue(each))
          .leading(() -> HuePicker.swatch(each)) // built for each place the item shows
          .checked(each == state.hue)); // the check mark goes to the item's end
    }
    Menu.Item color = Menu.submenu("Color", colors);
    // docs:end menu-leading
    return List.of(color);
  }

  static El menuBar(Overlays state) {
    Theme theme = Theme.CURRENT.get();
    // docs:start menu-bar
    List<Menu.Item> menus = List.of(
        Menu.submenu(
            "&File",
            List.of(
                Menu.item("New query", state::newQuery).icon(Symbol.ADD).shortcut(Key.CONTROL, "N"),
                Menu.item("Exit", state::exit))),
        Menu.submenu("&Edit", List.of(Menu.item("Undo", state::undo).shortcut(Key.CONTROL, "Z"))));
    El root = col()
        .wFull()
        .hFull()
        .fill(theme.surface().window())
        .child(row().padding(4).child(MenuBar.menuBar(state.bar, menus)))
        .child(el().grow(1))
        .onKey(MenuBar.keys(state.bar, menus)) // Alt, F10, Alt+F, and Ctrl+N
        .onKeyUp(MenuBar.keysUp(state.bar, menus)); // Alt alone gives the bar the keys
    // docs:end menu-bar
    return root;
  }

  static El popover(Overlays state) {
    // docs:start popover
    El button = Button.button(SECONDARY, Symbol.FILTER, "Filter", state.filterPopover::toggle);
    El filter = Popover.form(
        button,
        state.filterPopover,
        "Add a filter",
        TextField.textField(state.filter, "status = 'paid'", state::filter).label("Condition"),
        List.of(
            Button.button(SECONDARY, "Cancel", state.filterPopover::close),
            Button.button(PRIMARY, "Add", state.filterPopover::close)));
    // docs:end popover
    return Frame.of(filter);
  }

  static El tooltip(Overlays state) {
    // docs:start tooltip
    El refresh = Tooltip.tooltip(
        Button.button(GHOST, Symbol.ARROW_CLOCKWISE, "Refresh", state::refresh).key("refresh"),
        "Refresh the schema",
        Tooltip.options()
            .shortcut(0, "F5")
            .description("Reads the tables, views and columns of the connection again."));
    // docs:end tooltip
    return Frame.of(refresh);
  }

  static El tooltipContent(Overlays state) {
    // docs:start tooltip-content
    El update = Tooltip.tooltip(
        Button.icon(GHOST, Symbol.ARROW_DOWNLOAD, "Update", state::update).key("update"),
        () -> Markdown.markdown(state.changes, Markdown.options())
            .padding(0)
            .w(240)
            .h(84));
    // docs:end tooltip-content
    return Frame.of(update);
  }

  static El tooltipKind(Overlays state) {
    // docs:start tooltip-kind
    El pattern = Tooltip.tooltip(
        TextField.invalid(TextField.textField(state.pattern, "Pattern", state::pattern)),
        "Unclosed group near index 6",
        Tooltip.options().kind(Callout.Kind.DANGER));
    // docs:end tooltip-kind
    return Frame.of(pattern.key("pattern"));
  }

  static El dialog(Overlays state) {
    Theme theme = Theme.CURRENT.get();
    // docs:start dialog
    El open = Button.button(SECONDARY, "Rename…", state::startRename);
    El dialog = !state.renaming
        ? null
        : Dialog.dialog(
            "Rename table",
            TextField.textField(state.newName, "Name", state::newName).label("Name"),
            List.of(
                Button.button(SECONDARY, "Cancel", state::cancel),
                Button.button(PRIMARY, "Rename", state.newName.isBlank() ? null : state::rename)),
            state::cancel);
    El root = col() // the window: its background, some room, and the dialog over it
        .wFull()
        .hFull()
        .fill(theme.surface().window())
        .padding(theme.space().l())
        .gap(theme.space().m())
        .align(Style.Align.START)
        .children(Label.label(state.name), open)
        .overlay(dialog);
    // docs:end dialog
    return root;
  }

  /** A form dialog that asks for a property of the connection in a second dialog over it. */
  static El dialogStack(Overlays state) {
    Theme theme = Theme.CURRENT.get();
    El root = Frame.of(Button.button(SECONDARY, "New connection…", state::newConnection));
    // docs:start dialog-stack
    El connect = Button.button(PRIMARY, "Connect", state::connect);
    El form = !state.connecting
        ? null
        : Dialog.dialog(
            "New connection",
            col()
                .w(320)
                .gap(theme.space().m())
                .align(Style.Align.START)
                .children(
                    TextField.textField(state.connection, "Name", state::connection)
                        .label("Name"),
                    state.properties.isEmpty()
                        ? null
                        : Label.label(String.join(", ", state.properties)),
                    Button.button(SECONDARY, "Add property…", state::addProperty)
                        .key("add-property")), // the focus finds it after a line comes above
            List.of(Button.button(SECONDARY, "Cancel", state::cancelConnection), connect),
            connect,
            state::cancelConnection);
    El add = Button.button(PRIMARY, "Add", state.value.isBlank() ? null : state::propertyAdded);
    El property = !state.addingProperty
        ? null
        : Dialog.dialog(
                "Add property",
                col()
                    .gap(theme.space().m())
                    .children(
                        ComboBox.comboBox(
                            PROPERTIES, state.property, state.propertyBox, state::property),
                        TextField.textField(state.value, "Value", state::value).label("Value")),
                List.of(Button.button(SECONDARY, "Cancel", state::cancelProperty), add),
                add,
                state::cancelProperty)
            .key("property"); // the form has the key "dialog"
    root.overlay(form).overlay(property); // the second last, so that it lies on top
    // docs:end dialog-stack
    return root;
  }

  /** A dialog with what its options add; on the Dialog page, not run on a script. */
  static El dialogOptions(Overlays state) {
    // docs:start dialog-options
    El save = Button.button(PRIMARY, "Save", state::save);
    El dialog = Dialog.dialog(
        "Edit connection",
        TextField.textField(state.newName, "Name", state::newName).label("Name"),
        List.of(Button.button(SECONDARY, "Cancel", state::cancel), save),
        state::cancel,
        Dialog.options()
            .leading(HuePicker.swatch(Theme.Hue.RED)) // the connection's color
            .trailing(
                Badge.badge("Read only"),
                Button.icon(GHOST, Symbol.DISMISS, "Close", state::cancel))
            .start(Button.button(SECONDARY, "Test connection", state::test))
            .defaultButton(save));
    // docs:end dialog-options
    return Frame.of(Label.label(state.name)).overlay(dialog);
  }

  static El drawer(Overlays state) {
    Theme theme = Theme.CURRENT.get();
    // docs:start drawer
    El open = Button.button(SECONDARY, "Edit connection…", state::startEdit);
    El content = col()
        .gap(theme.space().m())
        .align(Style.Align.START)
        .children(
            TextField.textField(state.draft, "Name", state::draft).label("Name"),
            Button.button(PRIMARY, "Save", state::saveEdit));
    El drawer =
        !state.editing ? null : Drawer.drawer("Edit connection", content, state::cancelEdit);
    El root = col()
        .wFull()
        .hFull()
        .fill(theme.surface().window())
        .padding(theme.space().l())
        .gap(theme.space().m())
        .align(Style.Align.START)
        .children(Label.label(state.connection), open)
        .overlay(drawer);
    // docs:end drawer
    return root;
  }

  static El drawerInspector(Overlays state) {
    Theme theme = Theme.CURRENT.get();
    // docs:start drawer-inspector
    El inspect = Button.button(SECONDARY, Symbol.PANEL_RIGHT, "Inspect", state::toggleInspect);
    El details = Properties.properties(
        List.of(
            Properties.property("Order", "1042").mono(),
            Properties.property("Customer", "Ada Lovelace"),
            Properties.property("Product", "Keyboard"),
            Properties.property("Amount", "149.70").mono(),
            Properties.property("Status", "paid")),
        null);
    El drawer = !state.inspecting
        ? null
        : Drawer.drawer(
            "Order #1042", details, state::closeInspect, Drawer.options().modal(false));
    El root = col()
        .wFull()
        .hFull()
        .fill(theme.surface().window())
        .padding(theme.space().l())
        .gap(theme.space().m())
        .align(Style.Align.START)
        .children(Label.label("Order #1042 — Ada Lovelace"), inspect)
        .overlay(drawer);
    // docs:end drawer-inspector
    return root;
  }

  static El dialogConfirm(Overlays state) {
    // docs:start dialog-confirm
    El dialog = !state.restarting
        ? null
        : Dialog.confirm(
            "Restart server",
            "Restart the server to apply the new settings?",
            "Restart",
            state::restart,
            state::cancelRestart);
    // docs:end dialog-confirm
    return Frame.of(Label.label(state.name)).overlay(dialog);
  }

  static El dialogDanger(Overlays state) {
    // docs:start dialog-danger
    El dialog = !state.dropping
        ? null
        : Dialog.danger(
            "Drop table",
            "Drop \"orders\" and all its rows? This cannot be undone.",
            "Drop",
            state::dropTable,
            state::cancelDrop);
    // docs:end dialog-danger
    return Frame.of(Label.label(state.name)).overlay(dialog);
  }

  static El dialogPrompt(Overlays state) {
    // docs:start dialog-prompt
    Prop<String> name = Prop.of(() -> state.tableName, state::tableName);
    El dialog = !state.prompting
        ? null
        : Dialog.prompt(
            "Rename table",
            "Name",
            name,
            "Rename",
            state.tableName.isBlank() ? null : state::renameTable,
            state::cancelPrompt);
    // docs:end dialog-prompt
    return Frame.of(Label.label(state.name)).overlay(dialog);
  }

  static El toast(Overlays state) {
    Theme theme = Theme.CURRENT.get();
    // docs:start toast
    El drop = Button.button(SECONDARY, "Drop orders", state::drop);
    El root = col()
        .wFull()
        .hFull()
        .fill(theme.surface().window())
        .padding(theme.space().l())
        .align(Style.Align.START)
        .child(drop)
        .overlay(
            state.dropped == null
                ? null
                : Toast.toast("Dropped " + state.dropped, "Undo", state::restore, state::dismiss));
    // docs:end toast
    return root;
  }

  static El toasts(Overlays state) {
    Theme theme = Theme.CURRENT.get();
    // docs:start toasts
    El root = col()
        .wFull()
        .hFull()
        .fill(theme.surface().window())
        .padding(theme.space().l())
        .align(Style.Align.START)
        .child(row()
            .gap(theme.space().s())
            .children(
                Button.button(SECONDARY, "Save", state::saved),
                Button.button(SECONDARY, "Export", state::export),
                Button.button(SECONDARY, "Fail", state::failed)))
        .overlay(state.toasts.view());
    // docs:end toasts
    return root.onKey(key -> {
      if (key.name().equals("F6") && key.modifiers() == 0) {
        state.exported();
        return true;
      }
      return false;
    });
  }

  /** A model an app offers, as the filter list's example lists them. */
  record Model(String name, String group, String context, Symbol symbol) {}

  static final List<Model> MODELS = List.of(
      new Model("Atlas", "Hosted", "200k", Symbol.LIGHTBULB),
      new Model("Atlas mini", "Hosted", "200k", Symbol.FLASH),
      new Model("Comet", "Hosted", "1M", Symbol.STAR),
      new Model("Pine 8B", "On this computer", "32k", Symbol.FLASH));

  static El filterList(Overlays state) {
    // docs:start filter-list
    List<FilterList.Entry> entries = new ArrayList<>();
    for (Model model : MODELS) {
      entries.add(FilterList.entry(model.name(), () -> state.chooseModel(model.name()))
          .symbol(model.symbol())
          .detail(model.context())
          .group(model.group())
          .checked(model.name().equals(state.model)));
    }
    El button = Button.button(SECONDARY, state.model, state.modelPopover::toggle);
    El picker = Popover.popover(
        button,
        state.modelPopover,
        "Choose a model",
        FilterList.filterList(state.modelFilter, "Search models", FilterList.Entries.of(entries))
            .w(280));
    // docs:end filter-list
    return Frame.of(picker);
  }

  void updateProject() {
    said = "update";
    branchPopover.close();
  }

  void commitChanges() {
    said = "commit";
    branchPopover.close();
  }

  void newBranch() {
    said = "new-branch";
    branchPopover.close();
  }

  void checkout(String target) {
    branch = target;
    branchPopover.close();
  }

  void renameBranch(String target) {
    said = "rename:" + target;
    branchPopover.close();
  }

  void deleteBranch(String target) {
    said = "delete:" + target;
    branchPopover.close();
  }

  void branchSettings() {
    said = "settings";
  }

  private List<Menu.Item> branchMenu(String target) {
    return List.of(
        Menu.item("Checkout", () -> checkout(target)),
        Menu.item("Rename…", () -> renameBranch(target)),
        Menu.separator(),
        Menu.item("Delete", () -> deleteBranch(target)).danger());
  }

  static El filterTree(Overlays state) {
    // docs:start filter-tree
    List<Menu.Item> fieldActions = List.of(
        Menu.item("Collapse all", state.branchTree::collapseAll).icon(Symbol.CHEVRON_DOUBLE_UP),
        Menu.item("Settings", state::branchSettings).icon(Symbol.SETTINGS));
    List<FilterTree.Row> rows = List.of(
        FilterTree.action("Update project", state::updateProject)
            .icon(Symbol.ARROW_SYNC)
            .shortcut("Ctrl+T"),
        FilterTree.action("Commit…", state::commitChanges).icon(Symbol.CHECKMARK),
        FilterTree.separator(),
        FilterTree.action("New branch…", state::newBranch).icon(Symbol.ADD),
        FilterTree.branch(
            "Local",
            List.of(
                FilterTree.action("main", () -> state.checkout("main"))
                    .icon(Symbol.BRANCH)
                    .meta(() -> state.branch.equals("main")
                        ? Badge.badge(Badge.Kind.ACCENT, "current")
                        : null)
                    .submenu(state.branchMenu("main")),
                FilterTree.branch(
                    "feat/",
                    List.of(
                        FilterTree.action("auth", () -> state.checkout("feat/auth"))
                            .icon(Symbol.BRANCH)
                            .submenu(state.branchMenu("feat/auth")),
                        FilterTree.action("search", () -> state.checkout("feat/search"))
                            .icon(Symbol.BRANCH)
                            .submenu(state.branchMenu("feat/search")))))),
        FilterTree.branch(
            "Remote",
            List.of(FilterTree.action("origin/main", () -> state.checkout("origin/main"))
                .icon(Symbol.BRANCH)
                .submenu(state.branchMenu("origin/main")))));
    El trigger = Button.button(SECONDARY, Symbol.BRANCH, state.branch, state.branchPopover::toggle);
    El switcher = Popover.popover(
        trigger,
        state.branchPopover,
        "Branches",
        FilterTree.filterTree(state.branchTree, "Search branches", rows, fieldActions)
            .w(300));
    // docs:end filter-tree
    return Frame.of(switcher);
  }

  static El palette(Overlays state) {
    Theme theme = Theme.CURRENT.get();
    // docs:start command-palette
    List<Menu.Item> menus = List.of(Menu.submenu(
        "Query",
        List.of(
            Menu.item("Run", state::run).shortcut(Key.CONTROL, "Enter"),
            Menu.item("Format", state::format))));
    List<FilterList.Entry> tables = List.of(
        FilterList.entry("orders", state::orders).symbol(Symbol.TABLE).detail("public"),
        FilterList.entry("customers", state::customers).symbol(Symbol.TABLE));
    El root = col() // the root: without focus, only it gets the keys
        .wFull()
        .hFull()
        .fill(theme.surface().window())
        .padding(theme.space().l())
        .child(Label.label("Control+Shift+P opens the palette."))
        .onKey(Menu.shortcuts(menus).or(CommandPalette.keys(state.palette)))
        .overlay(CommandPalette.palette(
            state.palette,
            CommandPalette.commands(menus),
            List.of(new CommandPalette.Source("@", "to open a table", FilterList.Entries.of(tables))
                .everywhere("Tables"))));
    // docs:end command-palette
    return root;
  }

  // docs:start command-palette-preview
  El tablePreview(FilterList.Entry entry) {
    Theme theme = Theme.CURRENT.get();
    String fields = entry.text().equals("orders") ? "id, amount, status" : "id, name, email";
    return col()
        .gap(theme.space().s())
        .children(
            Label.label(Label.Variant.STRONG, entry.text()),
            Label.label(Label.Variant.MONO, "SELECT " + fields).ellipsis(),
            Label.label(Label.Variant.MONO, "FROM " + entry.text()).ellipsis(),
            Label.label(Label.Variant.MONO, "LIMIT 50").ellipsis());
  }

  El paletteWithPreview() {
    List<FilterList.Entry> tables = List.of(
        FilterList.entry("orders", this::orders).symbol(Symbol.TABLE),
        FilterList.entry("customers", this::customers).symbol(Symbol.TABLE));
    return col()
        .wFull()
        .hFull()
        .fill(Theme.CURRENT.get().surface().window())
        .onKey(CommandPalette.keys(palette))
        .overlay(CommandPalette.palette(palette, tables, List.of(), this::tablePreview));
  }
  // docs:end command-palette-preview

  static El paletteScopes(Overlays state) {
    Theme theme = Theme.CURRENT.get();
    // docs:start command-palette-scopes
    List<Menu.Item> menus = List.of(Menu.submenu(
        "Query",
        List.of(
            Menu.item("Run", state::run).shortcut(Key.CONTROL, "Enter"),
            Menu.item("Format", state::format))));
    List<FilterList.Entry> tables = List.of(
        FilterList.entry("orders", state::orders)
            .symbol(Symbol.TABLE)
            .detail("public")
            .actions(List.of(new FilterList.Action(Symbol.PIN, "Pin", state::pin))),
        FilterList.entry("customers", state::customers).symbol(Symbol.TABLE).detail("public"));
    List<FilterList.Entry> queries =
        List.of(FilterList.entry("monthly_revenue", state::revenue).symbol(Symbol.DOCUMENT));
    El root = col()
        .wFull()
        .hFull()
        .fill(theme.surface().window())
        .padding(theme.space().l())
        .child(Label.label("Control+Shift+P opens the palette; Tab switches scopes."))
        .onKey(Menu.shortcuts(menus).or(CommandPalette.keys(state.palette)))
        .overlay(CommandPalette.palette(
            state.palette,
            CommandPalette.commands(menus),
            List.of(
                new CommandPalette.Source("@", "to open a table", FilterList.Entries.of(tables))
                    .scope("Tables"),
                new CommandPalette.Source("#", "to open a query", FilterList.Entries.of(queries))
                    .scope("Queries"))));
    // docs:end command-palette-scopes
    return root;
  }
}
