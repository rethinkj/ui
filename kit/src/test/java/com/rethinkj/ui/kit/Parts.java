package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Clipboard;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.kit.Badge.Kind;
import com.rethinkj.ui.text.TextRendering;
import java.util.ArrayList;
import java.util.List;

/**
 * Views of the small parts, for their tests: badges in every kind and look, a breadcrumb, a
 * toolbar, properties and a popover. The state is the fields of this class, which the handlers
 * change.
 */
final class Parts {

  final Theme t;
  final Clipboard clipboard = Clipboard.inMemory();
  final Button.Copied copied = new Button.Copied();
  final Breadcrumb.State crumbs = new Breadcrumb.State();
  final Toolbar.State tools = new Toolbar.State();
  final Menu.State run = new Menu.State();
  final Popover.State filter = new Popover.State();
  final List<String> path =
      new ArrayList<>(List.of("localhost", "shop", "public", "orders_by_customer_and_month"));
  final List<String> filters = new ArrayList<>(List.of("status = paid", "total > 100"));
  final List<String> log = new ArrayList<>();
  boolean wrap;
  String column = "status";

  Parts(Theme t) {
    this.t = t;
  }

  App<Parts> app(java.util.function.Function<Parts, El> view) {
    App<Parts> app = new App<>(this, view).provide(Theme.CURRENT, parts -> parts.t);
    app.focusRing(t.accent().edge());
    app.textRendering(TextRendering.LINUX);
    return app;
  }

  private El page(El... content) {
    return col()
        .wFull()
        .hFull()
        .padding(t.space().l())
        .gap(t.space().l())
        .fill(t.surface().window())
        .children(content);
  }

  /** Every kind quiet and strong, with an icon, at both heights, and in a selected row. */
  El badges() {
    El sheet = col().gap(t.space().m());
    for (Kind kind : Kind.values()) {
      String name = kind.name().toLowerCase(java.util.Locale.ROOT);
      sheet.child(row()
          .gap(t.space().s())
          .align(Style.Align.CENTER)
          .children(
              Badge.badge(kind, name),
              Badge.badge(name, Badge.options().kind(kind).strong()),
              Badge.badge(
                  name,
                  Badge.options().kind(kind).variant(Badge.Variant.MINIMAL).icon(Symbol.KEY)),
              Badge.badge(name, Badge.options().kind(kind).toolbar()),
              Badge.badge(
                  name, Badge.options().kind(kind).toolbar().strong().icon(Symbol.CHECKMARK)),
              Badge.badge(name, Badge.options().kind(kind).variant(Badge.Variant.MINIMAL))));
    }
    // Rows of a grid at its height, at rest and selected, with badges in them.
    Theme.Grid g = t.grid();
    El grid = col()
        .children(
            gridRow(g.row(), "id"),
            gridRow(g.selected(), "customer_id"),
            gridRow(g.selectedInactive(), "created_at"));
    El filters = row().gap(t.space().s()).align(Style.Align.CENTER);
    for (String f : this.filters) {
      filters.child(Badge.badge(
              f,
              Badge.options().toolbar().icon(Symbol.FILTER).onRemove(() -> this.filters.remove(f)))
          .key("filter-" + f));
    }
    filters.child(Badge.badge(
            "Add filter",
            Badge.options()
                .toolbar()
                .kind(Kind.ACCENT)
                .icon(Symbol.ADD)
                .onPress(() -> log.add("add")))
        .key("add"));
    El avatars = row().gap(t.space().s()).align(Style.Align.CENTER);
    for (String server : List.of("localhost", "staging", "prod-eu", "analytics", "replica 2")) {
      avatars.child(Avatar.avatar(server));
    }
    avatars
        .child(Avatar.avatar("localhost", Symbol.SERVER, 20))
        .child(Avatar.avatar("prod-eu", null, 32));
    return page(Card.card(sheet), Card.card(grid, filters, avatars));
  }

  private El gridRow(int fill, String name) {
    return row()
        .h(t.grid().rowHeight())
        .fill(fill)
        .padding(0, t.space().m())
        .gap(t.space().s())
        .align(Style.Align.CENTER)
        .children(
            label(Label.Variant.MONO, name).w(110),
            Badge.badge("bigint"),
            Badge.badge(Kind.ACCENT, "PK"),
            Badge.badge(Kind.WARNING, "NOT NULL"),
            Badge.badge("12", Badge.options().strong()));
  }

  /** The path as crumbs, each with its level's icon and going up to it, the schema with tables. */
  List<Breadcrumb.Crumb> trail() {
    Symbol[] levels = {Symbol.SERVER, Symbol.DATABASE, Symbol.FOLDER, Symbol.TABLE};
    List<Breadcrumb.Crumb> trail = new ArrayList<>();
    for (int i = 0; i < path.size(); i++) {
      int at = i;
      Breadcrumb.Crumb crumb = Breadcrumb.crumb(path.get(i), () -> up(at)).icon(levels[i]);
      trail.add(i == 2 ? crumb.children(this::tables) : crumb);
    }
    return trail;
  }

  void up(int index) {
    log.add("crumb " + path.get(index));
    path.subList(index + 1, path.size()).clear();
  }

  List<Menu.Item> tables() {
    return List.of(
        Menu.item("customers", () -> log.add("table customers")).icon(Symbol.TABLE),
        Menu.item("orders_by_customer_and_month", () -> log.add("table orders"))
            .icon(Symbol.TABLE));
  }

  /** A breadcrumb and a toolbar in a card's head, over properties, with a popover's form. */
  El detail() {
    El filterButton = Button.button(
            Button.Variant.SECONDARY, Symbol.FILTER, "Filter", filter::toggle)
        .key("filter");
    El form = Popover.form(
        filterButton,
        filter,
        "Filter rows",
        col()
            .gap(t.space().m())
            .children(Form.form(
                Form.Labels.ABOVE,
                Form.field(
                    "Column",
                    TextField.textField(column, "Column", v -> column = v).key("column")))),
        List.of(
            Button.button(Button.Variant.SECONDARY, "Cancel", filter::close),
            Button.button(Button.Variant.PRIMARY, "Apply", () -> {
                  log.add("apply " + column);
                  filter.close();
                })
                .key("apply")));
    El head = col()
        .gap(t.space().s())
        .children(
            Breadcrumb.breadcrumb(crumbs, trail()).key("crumbs"),
            row()
                .gap(t.space().s())
                .align(Style.Align.CENTER)
                .children(
                    Toolbar.toolbar(
                            tools,
                            "Table",
                            List.of(
                                Toolbar.button(
                                    Symbol.ARROW_CLOCKWISE, "Refresh", () -> log.add("refresh")),
                                Toolbar.split(
                                    Button.Variant.PRIMARY,
                                    Symbol.PLAY,
                                    "Run",
                                    () -> log.add("run"),
                                    run,
                                    List.of(
                                        Menu.item("Run selection", () -> log.add("run selection")),
                                        Menu.item("Explain", () -> log.add("explain")))),
                                Toolbar.group(
                                    Toolbar.toggle(
                                        Symbol.TEXT_T, "Wrap values", wrap, on -> wrap = on),
                                    Toolbar.button(Symbol.COPY, "Copy", () -> log.add("copy"))),
                                Toolbar.spacer(),
                                Toolbar.text(
                                    Symbol.ARROW_EXPORT_LTR, "Export", () -> log.add("export"))))
                        .key("tools"),
                    form));
    El props = Properties.groups(
        List.of(
            Properties.group(
                "Table",
                List.of(
                    Properties.property("Schema", "public"),
                    Properties.property("Rows", "1,000,000"),
                    Properties.property("Owner", "shop_admin"),
                    Properties.property(
                        "Comment",
                        "Every order a customer placed, by month, for the reports of the sales team"))),
            Properties.group(
                "Storage",
                List.of(
                    Properties.property("Size", "128 MB"),
                    Properties.property("Tablespace", "pg_default").mono()))),
        clipboard,
        copied);
    return page(Card.card(head), Card.card(props).grow(1));
  }
}
