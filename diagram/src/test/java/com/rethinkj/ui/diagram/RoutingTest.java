package com.rethinkj.ui.diagram;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.diagram.Canvas.Edge;
import com.rethinkj.ui.diagram.Canvas.Marker;
import com.rethinkj.ui.diagram.Canvas.Node;
import com.rethinkj.ui.diagram.Canvas.Port;
import com.rethinkj.ui.diagram.Routing.Point;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The routes of edges: lanes of their own at one port and clear of nodes, edges on one line kept
 * apart, a loop on the free side, nodes avoided.
 */
class RoutingTest {

  // A stub of 24 and lanes 10 apart.
  private static final EdgeStyle STYLE = new EdgeStyle(24, 6, 10, 8, 4, 1, 2, 8, 0.6f);

  private static Edge edge(String key, String from, float fromY, String to, float toY) {
    return new Edge(key, null, new Port(from, fromY), new Port(to, toY), Marker.NONE, Marker.NONE);
  }

  @Test
  void edgesToOnePortTakeLanesOfTheirOwnAndJoinThere() {
    List<Node> nodes =
        List.of(new Node("a", null, 0, 0, 100, 100), new Node("b", null, 300, 0, 100, 100));
    List<Routing.Route> routes = Routing.route(
        nodes, List.of(edge("first", "a", 20, "b", 50), edge("second", "a", 80, "b", 50)), STYLE);

    // Out of a's right side and into b's left, through the gap between the stubs, 124 to 276,
    // a lane either side of its middle.
    assertEquals(
        List.of(new Point(100, 20), new Point(195, 20), new Point(195, 50), new Point(300, 50)),
        routes.get(0).points());
    assertEquals(
        List.of(new Point(100, 80), new Point(205, 80), new Point(205, 50), new Point(300, 50)),
        routes.get(1).points());

    // With different markers at the port, a marker's height apart around it, each with its own.
    routes = Routing.route(
        nodes,
        List.of(
            new Edge("first", null, new Port("a", 20), new Port("b", 50), Marker.NONE, Marker.ONE),
            new Edge(
                "second",
                null,
                new Port("a", 80),
                new Port("b", 50),
                Marker.NONE,
                Marker.ZERO_OR_ONE)),
        STYLE);
    assertEquals(new Point(300, 46), routes.get(0).points().getLast());
    assertEquals(new Point(300, 54), routes.get(1).points().getLast());

    // A small node half a lane beside the second lane, at 205: the second stays where it was, no
    // nearer to it, and the first moves to keep a lane between them.
    List<Node> blocked = List.of(nodes.get(0), nodes.get(1), new Node("c", null, 205, 60, 8, 10));
    routes = Routing.route(
        blocked, List.of(edge("first", "a", 20, "b", 50), edge("second", "a", 80, "b", 50)), STYLE);
    assertEquals(190, routes.get(0).points().get(1).x());
    assertEquals(200, routes.get(1).points().get(1).x());
  }

  @Test
  void edgesBetweenTheSamePointsStayApart() {
    List<Node> nodes =
        List.of(new Node("a", null, 0, 0, 100, 100), new Node("b", null, 300, 0, 100, 100));

    // The second bumps out below by a lane between its stubs.
    List<Routing.Route> routes = Routing.route(
        nodes, List.of(edge("first", "a", 50, "b", 50), edge("second", "a", 50, "b", 50)), STYLE);
    assertEquals(List.of(new Point(100, 50), new Point(300, 50)), routes.get(0).points());
    assertEquals(
        List.of(
            new Point(100, 50),
            new Point(124, 50),
            new Point(124, 60),
            new Point(276, 60),
            new Point(276, 50),
            new Point(300, 50)),
        routes.get(1).points());
    // Where a node lies a lane below the line: a lane above it.
    List<Node> blocked = List.of(nodes.get(0), nodes.get(1), new Node("c", null, 180, 55, 40, 20));
    routes = Routing.route(
        blocked, List.of(edge("first", "a", 50, "b", 50), edge("second", "a", 50, "b", 50)), STYLE);
    assertEquals(
        List.of(
            new Point(100, 50),
            new Point(124, 50),
            new Point(124, 40),
            new Point(276, 40),
            new Point(276, 50),
            new Point(300, 50)),
        routes.get(1).points());
    // From a port to the same port: around the node, over its top.
    assertEquals(
        List.of(
            new Point(100, 50),
            new Point(124, 50),
            new Point(124, -24),
            new Point(-24, -24),
            new Point(-24, 50),
            new Point(0, 50)),
        Routing.route(nodes, List.of(edge("self", "a", 50, "a", 50)), STYLE)
            .getFirst()
            .points());
  }

  @Test
  void manyEdgesBetweenTheSamePointsInANarrowGapKeepTheirLegsApart() {
    List<Node> nodes =
        List.of(new Node("a", null, 0, 0, 100, 28), new Node("b", null, 160, 0, 100, 28));
    List<Edge> keys = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      keys.add(new Edge(
          "fk" + i,
          null,
          new Port("a", 14),
          new Port("b", 14),
          Marker.ZERO_OR_MANY,
          Marker.ZERO_OR_ONE));
    }

    // The three that bump out nest, each with legs of its own, though the gap has room for no lane.
    Set<Double> legs = new HashSet<>();
    for (Routing.Route route : Routing.route(nodes, keys, STYLE).subList(1, 4)) {
      legs.add(route.points().get(1).x());
      legs.add(route.points().get(3).x());
    }
    assertEquals(6, legs.size(), legs.toString());
  }

  @Test
  void aBumpKeepsOffAnotherEdgesLine() {
    List<Node> nodes =
        List.of(new Node("a", null, 0, 0, 120, 28), new Node("b", null, 240, 0, 120, 28));
    List<Edge> keys = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      keys.add(new Edge(
          "fk" + i,
          null,
          new Port("a", 14),
          new Port("b", 14),
          Marker.ZERO_OR_MANY,
          Marker.ZERO_OR_ONE));
    }
    keys.add(new Edge("other", null, new Port("a", 14), new Port("b", 14), Marker.ONE, Marker.ONE));
    List<Routing.Route> routes = Routing.route(nodes, keys, STYLE);

    // The other markers end 8 above the three: the bumps go a lane below, then two, not onto it.
    assertEquals(10, routes.get(3).points().getFirst().y());
    assertEquals(28, routes.get(1).points().get(2).y());
    assertEquals(38, routes.get(2).points().get(2).y());
  }

  @Test
  void anEdgeTooShortForItsMarkersGoesAround() {
    List<Node> nodes =
        List.of(new Node("a", null, 0, 0, 100, 40), new Node("b", null, 130, 0, 100, 40));
    Edge edge =
        new Edge("e", null, new Port("a", 20), new Port("b", 20), Marker.ZERO_OR_MANY, Marker.ONE);

    // 30 apart, with markers of 8 reaching 16.8 and 10: out of a's right side into the gap as far
    // toward its middle as the marker and bend allow, over b and into its far side.
    double leg =
        100.0 + (double) (Edges.reach(Marker.ZERO_OR_MANY) * STYLE.marker()) + STYLE.radius();
    assertEquals(
        List.of(
            new Point(100, 20),
            new Point(leg, 20),
            new Point(leg, -24),
            new Point(254, -24),
            new Point(254, 20),
            new Point(230, 20)),
        Routing.route(nodes, List.of(edge), STYLE).getFirst().points());
  }

  @Test
  void aSelfReferenceLoopsOnTheFreeSide() {
    List<Node> nodes =
        List.of(new Node("a", null, 0, 0, 100, 100), new Node("b", null, 300, 0, 100, 100));
    Edge loop = edge("parent", "a", 50, "a", 80);

    // Alone, on the right.
    assertEquals(
        List.of(new Point(100, 50), new Point(124, 50), new Point(124, 80), new Point(100, 80)),
        Routing.route(nodes, List.of(loop), STYLE).getFirst().points());
    // With an edge to b on the right, on the left; the other edge runs straight.
    List<Routing.Route> routes =
        Routing.route(nodes, List.of(loop, edge("out", "a", 20, "b", 20)), STYLE);
    assertEquals(
        List.of(new Point(0, 50), new Point(-24, 50), new Point(-24, 80), new Point(0, 80)),
        routes.get(0).points());
    assertEquals(List.of(new Point(100, 20), new Point(300, 20)), routes.get(1).points());
  }

  @Test
  void anEdgeGoesAroundANodeInTheWay() {
    List<Node> nodes = List.of(
        new Node("a", null, 0, 0, 100, 40),
        new Node("between", null, 200, 60, 100, 80),
        new Node("b", null, 400, 160, 100, 40));
    Routing.Route route =
        Routing.route(nodes, List.of(edge("e", "a", 20, "b", 20)), STYLE).getFirst();

    // Not through the gap's middle, 250, which crosses the node in between, but a stub before it.
    assertEquals(
        List.of(new Point(100, 20), new Point(176, 20), new Point(176, 180), new Point(400, 180)),
        route.points());
  }

  @Test
  void aDetourMovesItsLegsPastTheNodesInTheWay() {
    List<Node> nodes = List.of(
        new Node("a", null, 0, 80, 100, 40),
        new Node("above", null, -40, 55, 180, 24),
        new Node("below", null, -40, 121, 180, 24),
        new Node("between", null, 230, 80, 40, 40),
        new Node("b", null, 400, 80, 100, 40));
    Routing.Route route =
        Routing.route(nodes, List.of(edge("e", "a", 20, "b", 20)), STYLE).getFirst();

    // Straight on would cross the node between; the row above a, past the node above it.
    assertEquals(
        List.of(
            new Point(100, 100),
            new Point(164, 100),
            new Point(164, 56),
            new Point(376, 56),
            new Point(376, 100),
            new Point(400, 100)),
        route.points());

    // With a node a stub past the node above: the leg centered in the narrow gap between them.
    List<Node> narrow = new ArrayList<>(nodes);
    narrow.add(new Node("narrow", null, 155, 90, 30, 20));
    route = Routing.route(narrow, List.of(edge("e", "a", 20, "b", 20)), STYLE).getFirst();
    assertEquals(147.5, route.points().get(1).x());
  }

  @Test
  void anEdgeKeepsClearOfNeighboringNodesInANarrowGap() {
    EdgeStyle style = EdgeStyle.DEFAULT; // stub 30, lane 10
    // Two nodes stacked at the layout's minimum gap, 32: a detour between them lies midway, not
    // 2 px from one of them.
    List<Node> stacked = List.of(
        new Node("from", null, 0, 100, 240, 128),
        new Node("top", null, 320, 0, 240, 176),
        new Node("bottom", null, 320, 208, 240, 152),
        new Node("to", null, 640, 100, 240, 128));
    Routing.Route route =
        Routing.route(stacked, List.of(edge("e", "from", 60, "to", 60)), style).getFirst();
    assertEquals(192, route.points().get(2).y(), 1e-6);

    // A port aligned with a passing node's bottom border (as with collapsed cards) detours into
    // the gap instead of running along the border.
    List<Node> collapsed = List.of(
        new Node("from", null, 0, 8, 240, 32),
        new Node("top", null, 320, 0, 240, 32),
        new Node("bottom", null, 320, 64, 240, 32),
        new Node("to", null, 640, 21, 240, 32));
    route = Routing.route(collapsed, List.of(edge("e", "from", 16, "to", 11.5f)), style)
        .getFirst();
    assertEquals(48, route.points().get(2).y(), 1e-6);

    // Side-by-side nodes at the layout's minimum gap, 32: a detour's vertical leg and a self-loop's
    // channel center in the gap instead of running 2 px beside the neighbor.
    List<Node> sideBySide = List.of(
        new Node("from", null, 0, 0, 240, 128),
        new Node("beside", null, 272, 0, 240, 128),
        new Node("to", null, 544, 0, 240, 128));
    route = Routing.route(sideBySide, List.of(edge("e", "from", 60, "to", 60)), style)
        .getFirst();
    assertEquals(256, route.points().get(1).x(), 1e-6);

    Routing.Route loop = Routing.route(
            sideBySide, List.of(edge("self", "from", 40, "from", 80)), style)
        .getFirst();
    double loopX = loop.points().get(1).x();
    assertTrue(loopX <= 0 - style.lane() / 2
        || loopX >= 240 + style.lane() / 2 && loopX <= 272 - style.lane() / 2);

    // Three edges between the same ports of collapsed cards, with cards above and below the line:
    // the third bumps out past the lower card, its legs in the gaps beside it, not on its border.
    List<Node> between = List.of(
        new Node("a", null, 0, 182, 240, 32),
        new Node("b", null, 544, 182, 240, 32),
        new Node("top", null, 272, 144, 240, 32),
        new Node("bottom", null, 272, 208, 240, 32));
    Edge again =
        new Edge("e", null, new Port("b", 16), new Port("a", 16), Marker.ONE_OR_MANY, Marker.ONE);
    List<Point> third =
        Routing.route(between, List.of(again, again, again), style).getLast().points();
    assertEquals(248, third.get(2).y(), 1e-6);
    assertEquals(258.5, third.get(4).x(), 1e-6);

    // With a 4 px further right, the leg there first crosses the lower card, then moves clear.
    List<Node> closer = new ArrayList<>(between);
    closer.set(0, new Node("a", null, 4, 182, 240, 32));
    third = Routing.route(closer, List.of(again, again, again), style).getLast().points();
    assertEquals(248, third.get(2).y(), 1e-6);

    // A Z whose channel would cross a node keeps to the edge of where it may lie, half a lane
    // beside the node, rather than going around: the cleared position is held to its bounds.
    List<Node> narrowZ = List.of(
        new Node("a", null, 0, 0, 100, 40),
        new Node("b", null, 134, 200, 100, 40),
        new Node("c", null, 90, 80, 23, 80));
    Edge z = new Edge("e", null, new Port("a", 20), new Port("b", 20), Marker.NONE, Marker.ONE);
    assertEquals(
        118,
        Routing.route(narrowZ, List.of(z), STYLE).getFirst().points().get(1).x());
  }

  @Test
  void rerouteSpreadsMovedRunsAroundKeptOnesAndBumpsOffKeptLines() {
    Node a = new Node("a", null, 0, 0, 100, 100);
    Node b = new Node("b", null, 300, 0, 100, 100);
    Node c = new Node("c", null, 40, 200, 100, 100);
    List<Edge> edges = List.of(edge("kept", "a", 20, "b", 50), edge("moved", "c", 20, "b", 50));
    List<Routing.Route> before = Routing.route(List.of(a, b, c), edges, STYLE);
    assertEquals(200, before.get(0).points().get(1).x());

    // Move c into a's column so moved wants the same channel at x = 200: kept stays at 200 and
    // moved spreads a lane beside it.
    List<Node> aligned = List.of(a, b, c.movedTo(0, 100));
    List<Routing.Route> rerouted =
        Routing.reroute(aligned, edges, STYLE, List.of(a, b, c), before, "c");
    assertSame(before.get(0), rerouted.get(0));
    assertEquals(STYLE.lane(), Math.abs(rerouted.get(1).points().get(1).x() - 200), 1e-6);

    // Even when listed before a kept straight edge, a rerouted edge that lands on its line bumps
    // off it instead of lying on it.
    List<Edge> straight = List.of(edge("moved", "c", 50, "b", 50), edge("kept", "a", 50, "b", 50));
    List<Routing.Route> straightBefore = Routing.route(List.of(a, b, c), straight, STYLE);
    List<Routing.Route> bumped = Routing.reroute(
        List.of(a, b, c.movedTo(0, 0)), straight, STYLE, List.of(a, b, c), straightBefore, "c");
    assertSame(straightBefore.get(1), bumped.get(1));
    assertEquals(6, bumped.get(0).points().size());
    assertEquals(60, bumped.get(0).points().get(2).y());

    // Ends with other markers at a shared port keep their places from before the move, though c
    // now lies above a, so that the rerouted end does not lie on the kept one.
    List<Edge> marked = List.of(
        new Edge("kept", null, new Port("a", 20), new Port("b", 50), Marker.NONE, Marker.ONE),
        new Edge(
            "moved", null, new Port("c", 20), new Port("b", 50), Marker.NONE, Marker.ZERO_OR_ONE));
    List<Routing.Route> fannedBefore = Routing.route(List.of(a, b, c), marked, STYLE);
    List<Routing.Route> fanned = Routing.reroute(
        List.of(a, b, c.movedTo(40, -300)), marked, STYLE, List.of(a, b, c), fannedBefore, "c");
    assertEquals(
        fannedBefore.get(1).points().getLast().y(),
        fanned.get(1).points().getLast().y(),
        1e-6);
  }

  @Test
  void reusedRerouterMatchesFreshRerouteAcrossDragSteps() {
    int rows = 6;
    int cols = 6;
    Random random = new Random(13);
    List<Node> nodes = new ArrayList<>();
    for (int r = 0; r < rows; r++) {
      for (int c = 0; c < cols; c++) {
        nodes.add(
            new Node("n" + r + "_" + c, null, c * 220, r * 140, 120, 60 + ((r + c) % 3) * 20));
      }
    }
    int movedIdx = nodes.size();
    Node dragged = new Node("d", null, 330, 210, 120, 80);
    nodes.add(dragged);

    Marker[] markers = Marker.values();
    List<Edge> edges = new ArrayList<>();
    // Kept straight edges on shared lines and shared ports with different markers.
    edges.add(edge("ks1", "n1_1", 30, "n1_2", 30));
    edges.add(edge("ks2", "n1_1", 30, "n1_2", 30));
    edges.add(new Edge(
        "km1", null, new Port("n2_1", 30), new Port("n2_2", 30), Marker.ONE, Marker.ZERO_OR_MANY));
    edges.add(
        new Edge("km2", null, new Port("n2_1", 30), new Port("n2_2", 30), Marker.NONE, Marker.ONE));
    for (int i = 0; i < 120; i++) {
      int r1 = random.nextInt(rows);
      int c1 = random.nextInt(cols);
      int r2 = Math.clamp(r1 + random.nextInt(3) - 1, 0, rows - 1);
      int c2 = Math.clamp(c1 + random.nextInt(3) - 1, 0, cols - 1);
      if (r1 == r2 && c1 == c2) {
        c2 = (c2 + 1) % cols;
      }
      edges.add(new Edge(
          "e" + i,
          null,
          new Port("n" + r1 + "_" + c1, 10 + random.nextInt(3) * 20),
          new Port("n" + r2 + "_" + c2, 10 + random.nextInt(3) * 20),
          markers[random.nextInt(markers.length)],
          markers[random.nextInt(markers.length)]));
    }
    // Attached edges: self-loop C, same-port self-loop, shared port with different markers,
    // duplicate straight lines, and edges spanning across the grid.
    edges.add(edge("d_loop", "d", 20, "d", 60));
    // A missing endpoint leaves an empty slot between the moving edges.
    edges.add(edge("unloaded", "n0_0", 40, "missing", 30));
    edges.add(edge("d_self", "d", 40, "d", 40));
    edges.add(edge("d_straight1", "d", 30, "n1_2", 30));
    edges.add(edge("d_straight2", "d", 30, "n1_2", 30));
    edges.add(new Edge(
        "d_fan",
        null,
        new Port("d", 30),
        new Port("n2_2", 30),
        Marker.ZERO_OR_ONE,
        Marker.ONE_OR_MANY));
    edges.add(edge("d_nw", "d", 15, "n0_0", 25));
    edges.add(edge("d_se", "d", 65, "n5_5", 35));
    edges.add(edge("d_cross", "n4_0", 30, "d", 50));

    List<Routing.Route> base = Routing.route(nodes, edges, STYLE);
    Routing.Rerouter rerouter = new Routing.Rerouter(nodes, edges, STYLE, base, "d");

    // 20 positions: in gaps, aligned with rows/straight lines, purely horizontal step, over and
    // beside other nodes, and outside the initial grid bounds.
    double[][] positions = {
      {220, 140}, // exact overlay on n1_1 (lands straight edges on ks1/ks2)
      {300, 140}, // purely horizontal move (same y as previous step)
      {335, 142}, // grazing beside n1_1 / n1_2
      {440, 280}, // directly over n2_2
      {110, 70},
      {550, 350},
      {0, 140},
      {224, 280},
      {660, 420},
      {780, 420}, // purely horizontal move
      {125, 280}, // narrow gap beside n2_0
      {880, 560},
      {-180, -120}, // outside top-left of initial grid
      {1400, 900}, // outside bottom-right of initial grid
      {440, 0},
      {440, 700},
      {220, 420},
      {660, 140},
      {330, 210}, // back to start
      {510, 275},
    };
    for (double[] pos : positions) {
      List<Node> step = new ArrayList<>(nodes);
      step.set(movedIdx, dragged.movedTo(pos[0], pos[1]));
      List<Routing.Route> reused = rerouter.reroute(step);
      List<Routing.Route> fresh = Routing.reroute(step, edges, STYLE, nodes, base, "d");
      assertEquals(fresh, reused);
      for (int i = 0; i < edges.size(); i++) {
        Edge edge = edges.get(i);
        if (!edge.from().node().equals("d") && !edge.to().node().equals("d")) {
          assertSame(base.get(i), reused.get(i));
        }
      }
    }
  }

  @Test
  void zeroStubRoutesPastNodesTouchingAtNegativeZero() {
    EdgeStyle zeroStub = new EdgeStyle(0, 6, 10, 8, 4, 1, 2, 8, 0.6f);
    List<Edge> edges = List.of(edge("e", "from", 20, "to", 20));
    List<Node> atZero = List.of(
        new Node("from", null, 0, 0, 100, 40),
        new Node("top", null, 200, -40, 100, 40),
        new Node("bottom", null, 200, 0.0, 100, 40),
        new Node("to", null, 400, 0, 100, 40));
    List<Node> atNegZero = List.of(
        atZero.get(0), atZero.get(1), new Node("bottom", null, 200, -0.0, 100, 40), atZero.get(3));

    assertEquals(
        Routing.route(atZero, edges, zeroStub).getFirst().points(),
        Routing.route(atNegZero, edges, zeroStub).getFirst().points());

    // Side by side, so the channel between the ports runs from 0.0 to -0.0.
    EdgeStyle noRoom = new EdgeStyle(0, 0, 10, 8, 4, 1, 2, 8, 0.6f);
    List<Node> sideBySide = List.of(
        new Node("left", null, -100, 0, 100, 40), new Node("right", null, -0.0, 0, 100, 40));
    assertDoesNotThrow(
        () -> Routing.route(sideBySide, List.of(edge("e", "left", 10, "right", 30)), noRoom));
  }

  @Test
  void edgesAvoidOtherEdgesMarkers() {
    EdgeStyle style = EdgeStyle.DEFAULT;
    Node left = new Node("left", null, 0, 0, 240, 128);
    Node right = new Node("right", null, 272, 0, 240, 128);
    Edge marked = new Edge(
        "marked",
        null,
        new Port("left", 64),
        new Port("right", 64),
        Marker.NONE,
        Marker.ZERO_OR_ONE);

    // A C around one card in a 32 px gap does not pass the ZERO_OR_ONE circle on the neighbor.
    List<Routing.Route> loopRoutes = Routing.route(
        List.of(left, right), List.of(edge("loop", "left", 24, "left", 104), marked), style);
    assertClearsToMarker(loopRoutes.get(0), loopRoutes.get(1), Marker.ZERO_OR_ONE, style);

    // A Z channel clears a circle when a position nearby keeps the same length.
    Node target = new Node("target", null, 272, 160, 240, 128);
    List<Routing.Route> zRoutes = Routing.route(
        List.of(left, right, target), List.of(edge("z", "left", 24, "target", 40), marked), style);
    assertEquals(4, zRoutes.get(0).points().size());
    assertClearsToMarker(zRoutes.get(0), zRoutes.get(1), Marker.ZERO_OR_ONE, style);

    // Two channels that dodge one circle keep lanes of their own.
    List<Routing.Route> twoZ = Routing.route(
        List.of(left, right, target),
        List.of(edge("z", "left", 24, "target", 40), edge("z2", "left", 48, "target", 64), marked),
        style);
    assertClearsToMarker(twoZ.get(0), twoZ.get(2), Marker.ZERO_OR_ONE, style);
    assertClearsToMarker(twoZ.get(1), twoZ.get(2), Marker.ZERO_OR_ONE, style);
    assertTrue(
        Math.abs(twoZ.get(0).points().get(1).x() - twoZ.get(1).points().get(1).x()) >= 2);

    // A Z finds the narrow gap between two circles, with room for their strokes.
    Node wide = new Node("wide", null, 285, 0, 240, 128);
    Node below = new Node("below", null, 280, 160, 240, 128);
    Edge fromLeft = new Edge(
        "s1", null, new Port("left", 60), new Port("wide", 60), Marker.ZERO_OR_ONE, Marker.NONE);
    Edge toWide = new Edge(
        "s2", null, new Port("left", 84), new Port("wide", 84), Marker.NONE, Marker.ZERO_OR_ONE);
    List<Routing.Route> gap = Routing.route(
        List.of(left, wide, below),
        List.of(fromLeft, toWide, edge("z", "left", 24, "below", 40)),
        style);
    assertEquals(262.5, gap.get(2).points().get(1).x());

    // Lane spreading does not move a clear run onto a circle.
    Node far = new Node("far", null, -16, 160, 240, 128);
    List<Routing.Route> spreadRoutes = Routing.route(
        List.of(left, right, far),
        List.of(edge("z1", "far", 24, "right", 24), edge("z2", "far", 104, "right", 44), marked),
        style);
    assertClearsToMarker(spreadRoutes.get(0), spreadRoutes.get(2), Marker.ZERO_OR_ONE, style);
    assertClearsToMarker(spreadRoutes.get(1), spreadRoutes.get(2), Marker.ZERO_OR_ONE, style);

    // Dragging a node keeps its rerouted edge clear of a kept edge's marker.
    List<Node> before = List.of(left, right, target.movedTo(272, 320));
    List<Edge> zEdges = List.of(edge("z", "left", 24, "target", 40), marked);
    List<Routing.Route> kept = Routing.route(before, zEdges, style);
    List<Routing.Route> rerouted =
        Routing.reroute(List.of(left, right, target), zEdges, style, before, kept, "target");
    assertClearsToMarker(rerouted.get(0), rerouted.get(1), Marker.ZERO_OR_ONE, style);
  }

  private static void assertClearsToMarker(
      Routing.Route route, Routing.Route other, Marker marker, EdgeStyle style) {
    List<Point> otherPts = other.points();
    Point end = otherPts.getLast();
    Point prev = otherPts.get(otherPts.size() - 2);
    int side = prev.x() < end.x() ? -1 : 1;
    double reach = Edges.reach(marker) * style.marker();
    double halfY = Edges.SPREAD * style.marker();
    double mLeft = side > 0 ? end.x() : end.x() - reach;
    double mRight = side > 0 ? end.x() + reach : end.x();
    double mTop = end.y() - halfY;
    double mBottom = end.y() + halfY;
    List<Point> pts = route.points();
    for (int r = 0; r + 1 < pts.size(); r++) {
      int run = r;
      Point a = pts.get(r);
      Point b = pts.get(r + 1);
      double minX = Math.min(a.x(), b.x());
      double maxX = Math.max(a.x(), b.x());
      double minY = Math.min(a.y(), b.y());
      double maxY = Math.max(a.y(), b.y());
      assertFalse(
          maxX >= mLeft && minX <= mRight && maxY >= mTop && minY <= mBottom,
          () -> "run " + run + " (" + a + " -> " + b + ") intersects marker [" + mLeft + ".."
              + mRight + "] x [" + mTop + ".." + mBottom + "]");
    }
  }
}
