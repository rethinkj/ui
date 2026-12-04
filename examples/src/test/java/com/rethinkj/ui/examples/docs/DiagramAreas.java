package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.text;
import static com.rethinkj.ui.diagram.Canvas.canvas;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.diagram.Canvas;
import com.rethinkj.ui.diagram.Canvas.Edge;
import com.rethinkj.ui.diagram.Canvas.Marker;
import com.rethinkj.ui.diagram.Canvas.Node;
import com.rethinkj.ui.diagram.Canvas.Port;
import com.rethinkj.ui.kit.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The example of the canvas page's areas: schema frames grouping tables with edges. */
final class DiagramAreas {

  private static final Set<String> AREA_KEYS = Set.of("public", "billing");

  // docs:start canvas-areas
  final Canvas.Viewport viewport = new Canvas.Viewport();
  final List<Node> areas = List.of(
      new Node("public", "public", 0, 0, 444, 128),
      new Node("billing", "billing", 524, 0, 192, 128));
  final List<Node> tables = new ArrayList<>(List.of(
      new Node("customers", "customers", 16, 40, 160, 72),
      new Node("orders", "orders", 268, 40, 160, 72),
      new Node("invoices", "invoices", 540, 40, 160, 72)));
  final List<Edge> edges = List.of(
      new Edge(
          "orders-customers",
          "orders_customer_fk",
          new Port("orders", 36),
          new Port("customers", 36),
          Marker.ZERO_OR_MANY,
          Marker.ONE),
      new Edge(
          "invoices-orders",
          "invoices_order_fk",
          new Port("invoices", 36),
          new Port("orders", 36),
          Marker.ZERO_OR_ONE,
          Marker.ONE));

  DiagramAreas() {
    viewport.fit();
  }

  static El view(DiagramAreas state) {
    return canvas(
            state.viewport, state.areas, state.tables, state.edges, DiagramAreas::item, state::move)
        .wFull()
        .hFull();
  }

  static El item(Node item, float zoom) {
    Theme theme = Theme.CURRENT.get();
    if (AREA_KEYS.contains(item.key())) {
      return col()
          .wFull()
          .hFull()
          .padding(theme.space().s() * zoom, theme.space().m() * zoom)
          .fill(Colors.alpha(theme.surface().panel(), 0.55f))
          .radius(theme.radius().large() * zoom)
          .border(theme.size().stroke(), theme.border().subtle())
          .child(text(item.label())
              .font(theme.type().strong().font().get())
              .fontSize(theme.type().small().size() * zoom)
              .color(theme.text().muted()));
    }
    return Diagrams.table(item, zoom);
  }

  void move(Node table) {
    tables.replaceAll(other -> other.key().equals(table.key()) ? table : other);
  }
  // docs:end canvas-areas
}
