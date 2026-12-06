package com.rethinkj.ui.diagram;

import com.rethinkj.ui.diagram.Canvas.Edge;
import com.rethinkj.ui.diagram.Canvas.Marker;
import com.rethinkj.ui.diagram.Canvas.Node;
import com.rethinkj.ui.diagram.Canvas.Port;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.Set;

/**
 * Routes edges between the ports of nodes: a pure function from the nodes' boxes and the edges'
 * ports to orthogonal lines, in diagram coordinates.
 *
 * <p>Each edge leaves its nodes on the left or right side at its ports' heights, moved apart by a
 * marker's height where edges with different markers meet at one port, or less where that would
 * leave the node, and runs straight for {@link EdgeStyle#stub} before it bends, or where there is
 * less room, as far as its marker and a bend take. Of the shapes that allows, it takes the one
 * that crosses the fewest nodes, then one that keeps half a lane from the nodes it passes, then
 * the shortest, counting each bend as a stub's length: a straight line between ports at one
 * height with room for both markers, a Z through the gap between facing sides, a C around the
 * outer sides of two nodes above each other or of one node with itself, and where each of these
 * crosses a node or passes closer than half a lane to one, a detour with four bends along a row
 * above or below a node, its legs moved past the nodes they would cross: a stub past them, or
 * half a lane where only that is free. A channel, a detour's legs and its row keep a stub from the
 * nodes beside them, or lie in the middle of a narrower gap, within the room their markers and
 * bends need. A C with markers needs its ends at least a {@link EdgeStyle#marker} apart, so that
 * its markers do not lie on each other: one from a port to the same port goes around its node.
 * Where a C on either side costs as much, it goes on the side of its nodes where fewer other edges
 * end, on the right where as many do. A straight edge between the same two points as one before
 * it bumps out to the nearest depth, a lane at a time, below and then above, where it crosses no
 * more nodes than the line and lies on no other edge's line; where there is none, or the gap has
 * no room for its bends, it stays on the line.
 *
 * <p>Once routes have chosen their sides, vertical channels and detour legs that cross another
 * edge's end marker move within their bounds to the nearest position that clears it without adding
 * node crossings or losing node clearance. Then the runs between two bends that lie closer than
 * {@link EdgeStyle#lane} beside each other and overlap, also only at an end, as edges that meet at
 * one port do, are spread a lane apart: centered on where they wanted to be, ordered by their
 * shapes and with neighbors swapped where that crosses less, each within its bounds: clear of its
 * markers and bends and of the nodes and other edges' markers beside it. Where the bounds are too
 * narrow for that, they lie as far apart as the tightest allows. A route that spreading would make
 * cross a node or another edge's marker it did not cross keeps its place. Runs that end at a port
 * are not moved, so edges that meet at a port join there. While a single node moves, {@link
 * #reroute} routes only that node's edges, keeping all other routes in place and spreading the
 * rerouted runs around them.
 *
 * <p>Limits: the router does not search all paths, so an edge can still cross a node where the
 * shapes above find no free way; an edge can still cross another's end marker where its shape has
 * no free position clear of it (for instance where a gap is too narrow, or where a different side
 * or detour would be needed); and where the room beside a group of runs is narrower than the group,
 * they lie closer than a lane.
 */
final class Routing {

  private static final double HIT = 1e9; // what crossing a node costs, beyond any length
  // What markers on each other or a node closer than half a lane cost, beyond lengths.
  private static final double CRAMPED = 1e6;
  private static final double EPSILON = 1e-6;

  private Routing() {}

  /** A point of a route, in diagram coordinates. */
  record Point(double x, double y) {}

  /**
   * An edge's line from its {@code from} port to its {@code to} port: the ports, where it meets
   * the nodes' sides, and its bends between them; each run is horizontal or vertical.
   */
  record Route(List<Point> points) {}

  /**
   * Routes the edges among the nodes.
   *
   * @return a route for each edge in their order; null for one whose node is not among the nodes
   */
  static List<Route> route(List<Node> nodes, List<Edge> edges, EdgeStyle style) {
    Map<String, Node> byKey = byKey(nodes);
    Obstacles obstacles = new Obstacles(nodes, style.stub());
    double[][] fanned = fanned(byKey, edges, style);
    Path[] paths = new Path[edges.size()];
    Path[] others = new Path[edges.size()]; // the C on the other side, where it is as good
    Map<StraightLine, Integer> straights = new HashMap<>(); // per line, how many lie on it
    double[][] reaches = new double[edges.size()][]; // of the straight edges that bump out
    for (int i = 0; i < paths.length; i++) {
      Edge edge = edges.get(i);
      Node from = byKey.get(edge.from().node());
      Node to = byKey.get(edge.to().node());
      if (from == null || to == null) {
        continue;
      }
      double y1 = from.y() + edge.from().y() + fanned[i][0];
      double y2 = to.y() + edge.to().y() + fanned[i][1];
      double[] reach = {
        Edges.reach(edge.fromMarker()) * style.marker(),
        Edges.reach(edge.toMarker()) * style.marker()
      };
      Path best = routeEdge(from, y1, to, y2, reach, obstacles, style);
      if (best.xs.length == 2) {
        StraightLine line = new StraightLine(
            Math.min(best.xs[0], best.xs[1]), Math.max(best.xs[0], best.xs[1]), y1);
        if (straights.merge(line, 1, Integer::sum) > 1) {
          reaches[i] = reach; // to bump out once all edges have their routes
        }
      }
      paths[i] = best;
      if (best.sameSide()) {
        int side = -best.fromSide;
        Path other = bestChannel(from, y1, side, to, y2, side, reach, obstacles, style);
        if (other != null && other.sameSide() && Math.abs(other.cost - best.cost) <= EPSILON) {
          others[i] = other;
        }
      }
    }
    freeSides(paths, others, edges);
    Path[] straight = new Path[paths.length]; // of each edge that bumps out
    for (int i = 0; i < paths.length; i++) {
      if (reaches[i] != null) {
        straight[i] = paths[i];
        paths[i] = bumped(paths, i, paths.length, reaches[i], obstacles, style, null);
      }
    }
    Markers markers = Markers.of(paths, edges, style);
    avoidMarkers(paths, null, obstacles, markers, style);
    // Spreading can move another edge onto a bump: such a bump is chosen again among the spread
    // routes, and they are spread once more, a few times at most.
    for (int round = 0; round < 3; round++) {
      spread(paths, obstacles, markers, style);
      boolean again = false;
      for (int i = 0; i < paths.length; i++) {
        if (straight[i] != null
            && paths[i] != straight[i]
            && taken(paths[i], paths, style.lane())) {
          paths[i] = straight[i];
          paths[i] = bumped(paths, i, paths.length, reaches[i], obstacles, style, null);
          avoidMarkers(paths[i], i, obstacles, markers, style);
          again = true;
        }
      }
      if (!again) {
        break;
      }
    }
    List<Route> routes = new ArrayList<>(paths.length);
    for (int i = 0; i < paths.length; i++) {
      routes.add(paths[i] == null ? null : paths[i].route());
    }
    return routes;
  }

  private static Path routeEdge(
      Node from,
      double y1,
      Node to,
      double y2,
      double[] reach,
      Obstacles obstacles,
      EdgeStyle style) {
    // A detour is looked for only where no route through one channel is free and roomy.
    Path best = null;
    for (int[] sides : SIDES) {
      best =
          cheaper(best, bestChannel(from, y1, sides[0], to, y2, sides[1], reach, obstacles, style));
    }
    boolean detours = best == null || best.cost >= CRAMPED; // crosses a node, or cramped
    if (detours) {
      double need1 = reach[0] + style.radius();
      double need2 = reach[1] + style.radius();
      double stub = style.stub();
      double[] floors = new double[4];
      int[] order = {0, 1, 2, 3};
      for (int s = 0; s < 4; s++) {
        int fs = SIDES[s][0];
        int ts = SIDES[s][1];
        double fpx = fs > 0 ? from.x() + from.width() : from.x();
        double fqx = ts > 0 ? to.x() + to.width() : to.x();
        floors[s] = need1 + need2 + Math.abs(fpx + fs * need1 - (fqx + ts * need2)) + 4 * stub;
      }
      // Try the side pair with the lowest floor first so it tightens the limit for the others,
      // while keeping SIDES's tie-breaking order when costs are equal within EPSILON.
      for (int a = 1; a < 4; a++) {
        int idx = order[a];
        int b = a;
        while (b > 0 && floors[order[b - 1]] > floors[idx]) {
          order[b] = order[b - 1];
          b--;
        }
        order[b] = idx;
      }
      int bestSide = -1; // -1 for a channel route, which always wins ties against detours
      for (int k = 0; k < 4; k++) {
        int s = order[k];
        int[] sides = SIDES[s];
        double limit = best == null
            ? Double.POSITIVE_INFINITY
            : s < bestSide ? Math.nextUp(best.cost + EPSILON) : best.cost;
        Path candidate = bestDetour(
            from, y1, sides[0], to, y2, sides[1], reach, obstacles, style, floors[s], limit);
        if (candidate != null
            && (best == null
                || candidate.cost < best.cost - EPSILON
                || s < bestSide && candidate.cost <= best.cost + EPSILON)) {
          best = candidate;
          bestSide = s;
        }
      }
    }
    return best;
  }

  private static Map<String, Node> byKey(List<Node> nodes) {
    Map<String, Node> byKey = new HashMap<>();
    for (Node node : nodes) {
      byKey.putIfAbsent(node.key(), node);
    }
    return byKey;
  }

  /**
   * Routes only the edges attached to {@code moved} anew, keeping the route of every other edge
   * from {@code kept} in place and spreading the rerouted runs around them. Ends at a shared port
   * move apart as among {@code keptNodes}, the nodes the kept routes were routed among, so that a
   * rerouted end does not lie on a kept end with another marker.
   *
   * @return a route for each edge in their order; the kept {@link Route} for each edge not attached
   *     to {@code moved}, and null for a rerouted edge whose node is not among the nodes
   */
  static List<Route> reroute(
      List<Node> nodes,
      List<Edge> edges,
      EdgeStyle style,
      List<Node> keptNodes,
      List<Route> kept,
      String moved) {
    return new Rerouter(keptNodes, edges, style, kept, moved).reroute(nodes);
  }

  private record StraightLine(double x0, double x1, double y) {}

  /**
   * Holds the diagram-wide state that stays constant while one node is dragged, so each drag step
   * routes and spreads only that node's edges.
   */
  static final class Rerouter {
    final String moved;
    private final List<Node> keptNodes;
    private final List<Edge> edges;
    private final EdgeStyle style;
    private final Route[] keptRoutes;
    private final Map<String, Node> keptByKey;
    private final int movedIndex; // >= 0 when keptNodes has exactly one node with key == moved
    private final float movedWidth;
    private final float movedHeight;
    private final int[] movedEdges;
    private final double[][] fanned;
    private final Obstacles obstacles;
    private final Set<StraightLine> keptStraights;
    private final Map<String, int[]> keptEnds;
    private final KeptRuns keptVert;
    private final KeptRuns keptHoriz;
    private final Markers keptMarkers;
    // All horizontal runs (port stubs, straight edges, crossbars) of kept routes, built lazily when
    // a moved straight edge actually bumps off an occupied line.
    private double[] keptHorizAllY;
    private double[] keptHorizAllLo;
    private double[] keptHorizAllHi;

    Rerouter(
        List<Node> keptNodes, List<Edge> edges, EdgeStyle style, List<Route> kept, String moved) {
      this.moved = moved;
      this.keptNodes = keptNodes;
      this.edges = edges;
      this.style = style;
      this.keptRoutes = kept.toArray(new Route[0]);
      int[] tmpMoved = new int[8];
      int m = 0;
      Set<String> touchedNodes = new HashSet<>();
      for (int i = 0; i < edges.size(); i++) {
        Edge edge = edges.get(i);
        if (edge.from().node().equals(moved) || edge.to().node().equals(moved)) {
          if (m == tmpMoved.length) {
            tmpMoved = Arrays.copyOf(tmpMoved, m * 2);
          }
          tmpMoved[m++] = i;
          touchedNodes.add(edge.from().node());
          touchedNodes.add(edge.to().node());
        }
      }
      this.movedEdges = Arrays.copyOf(tmpMoved, m);
      if (m == 0) {
        this.keptByKey = Map.of();
        this.movedIndex = -1;
        this.movedWidth = 0;
        this.movedHeight = 0;
        this.fanned = null;
        this.obstacles = null;
        this.keptStraights = Set.of();
        this.keptEnds = Map.of();
        this.keptVert = KeptRuns.EMPTY;
        this.keptHoriz = KeptRuns.EMPTY;
        this.keptMarkers = Markers.EMPTY;
        return;
      }
      this.keptByKey = byKey(keptNodes);
      int foundMoved = -1;
      int movedCount = 0;
      for (int i = 0; i < keptNodes.size(); i++) {
        if (keptNodes.get(i).key().equals(moved)) {
          foundMoved = i;
          movedCount++;
        }
      }
      this.movedIndex = movedCount == 1 ? foundMoved : -1;
      if (this.movedIndex >= 0) {
        Node node = keptNodes.get(this.movedIndex);
        this.movedWidth = node.width();
        this.movedHeight = node.height();
        this.obstacles = new Obstacles(keptNodes, style.stub(), this.movedIndex);
      } else {
        this.movedWidth = 0;
        this.movedHeight = 0;
        this.obstacles = null;
      }
      this.fanned = fanned(keptByKey, edges, style);
      Set<StraightLine> straights = new HashSet<>();
      Map<String, int[]> ends = new HashMap<>();
      KeptRunsBuilder vertBuilder = new KeptRunsBuilder();
      KeptRunsBuilder horizBuilder = new KeptRunsBuilder();
      int mp = 0;
      for (int i = 0; i < edges.size(); i++) {
        if (mp < m && movedEdges[mp] == i) {
          mp++;
          continue;
        }
        Route route = keptRoutes[i];
        if (route == null) {
          continue;
        }
        List<Point> points = route.points();
        int n = points.size();
        Edge edge = edges.get(i);
        String fn = edge.from().node();
        String tn = edge.to().node();
        if (touchedNodes.contains(fn) || touchedNodes.contains(tn)) {
          int fromSide = n > 1 && points.get(1).x() < points.get(0).x() ? -1 : 1;
          int toSide = n > 1 && points.get(n - 2).x() < points.get(n - 1).x() ? -1 : 1;
          if (touchedNodes.contains(fn)) {
            ends.computeIfAbsent(fn, k -> new int[2])[fromSide > 0 ? 1 : 0]++;
          }
          if (touchedNodes.contains(tn)) {
            ends.computeIfAbsent(tn, k -> new int[2])[toSide > 0 ? 1 : 0]++;
          }
        }
        if (n == 2) {
          double x0 = points.get(0).x();
          double x1 = points.get(1).x();
          straights.add(
              new StraightLine(Math.min(x0, x1), Math.max(x0, x1), points.get(0).y()));
        } else if (n >= 4) {
          Path path = fixed(route);
          for (int run = 1; run + 2 < n; run++) {
            if ((run & 1) == 1) {
              double y0 = path.ys[run];
              double y1 = path.ys[run + 1];
              vertBuilder.add(path, run, path.xs[run], Math.min(y0, y1), Math.max(y0, y1));
            } else {
              double x0 = path.xs[run];
              double x1 = path.xs[run + 1];
              horizBuilder.add(path, run, path.ys[run], Math.min(x0, x1), Math.max(x0, x1));
            }
          }
        }
      }
      this.keptStraights = straights;
      this.keptEnds = ends;
      this.keptVert = vertBuilder.build();
      this.keptHoriz = horizBuilder.build();
      this.keptMarkers = Markers.forKept(keptRoutes, edges, movedEdges, style);
    }

    List<Route> reroute(List<Node> nodes) {
      int m = movedEdges.length;
      if (m == 0) {
        return new ReroutedList(keptRoutes, movedEdges, new Route[0]);
      }
      Obstacles obs;
      Node movedNode = null;
      Map<String, Node> stepByKey = null;
      if (obstacles != null
          && nodes.size() == keptNodes.size()
          && nodes.get(movedIndex).key().equals(moved)
          && Float.compare(nodes.get(movedIndex).width(), movedWidth) == 0
          && Float.compare(nodes.get(movedIndex).height(), movedHeight) == 0) {
        movedNode = nodes.get(movedIndex);
        obstacles.updateMoved(nodes, movedNode);
        obs = obstacles;
      } else {
        obs = new Obstacles(nodes, style.stub());
        stepByKey = byKey(nodes);
      }
      Path[] movedPaths = new Path[m];
      Path[] others = new Path[m];
      double[][] reaches = new double[m][];
      boolean anyOther = false;
      boolean anyBump = false;
      StraightLine[] stepStraights = null;
      int stepStraightCount = 0;
      for (int k = 0; k < m; k++) {
        int i = movedEdges[k];
        Edge edge = edges.get(i);
        Node from = nodeFor(edge.from().node(), movedNode, stepByKey);
        Node to = nodeFor(edge.to().node(), movedNode, stepByKey);
        if (from == null || to == null) {
          continue;
        }
        double y1 = from.y() + edge.from().y() + fanned[i][0];
        double y2 = to.y() + edge.to().y() + fanned[i][1];
        double[] reach = {
          Edges.reach(edge.fromMarker()) * style.marker(),
          Edges.reach(edge.toMarker()) * style.marker()
        };
        Path best = routeEdge(from, y1, to, y2, reach, obs, style);
        if (best.xs.length == 2) {
          StraightLine line = new StraightLine(
              Math.min(best.xs[0], best.xs[1]), Math.max(best.xs[0], best.xs[1]), y1);
          boolean duplicate = keptStraights.contains(line);
          if (!duplicate && stepStraights != null) {
            for (int s = 0; s < stepStraightCount; s++) {
              if (stepStraights[s].equals(line)) {
                duplicate = true;
                break;
              }
            }
          }
          if (duplicate) {
            reaches[k] = reach;
            anyBump = true;
          } else if (m > 1) {
            if (stepStraights == null) {
              stepStraights = new StraightLine[m];
            }
            stepStraights[stepStraightCount++] = line;
          }
        }
        movedPaths[k] = best;
        if (best.sameSide()) {
          int side = -best.fromSide;
          Path other = bestChannel(from, y1, side, to, y2, side, reach, obs, style);
          if (other != null && other.sameSide() && Math.abs(other.cost - best.cost) <= EPSILON) {
            others[k] = other;
            anyOther = true;
          }
        }
      }
      if (anyOther) {
        freeSidesMoved(movedPaths, others, edges, movedEdges, keptEnds);
      }
      Path[] straight = null;
      if (anyBump) {
        straight = new Path[m];
        for (int k = 0; k < m; k++) {
          if (reaches[k] != null) {
            straight[k] = movedPaths[k];
            movedPaths[k] = bumped(movedPaths, k, edges.size(), reaches[k], obs, style, this);
          }
        }
      }
      Markers markers = Markers.withMoved(keptMarkers, movedPaths, movedEdges, edges, style);
      avoidMarkers(movedPaths, movedEdges, obs, markers, style);
      for (int round = 0; round < 3; round++) {
        spreadMoved(movedPaths, obs, markers, style);
        if (!anyBump) {
          break;
        }
        boolean again = false;
        for (int k = 0; k < m; k++) {
          if (straight[k] != null
              && movedPaths[k] != straight[k]
              && takenMoved(movedPaths[k], movedPaths, style.lane())) {
            movedPaths[k] = straight[k];
            movedPaths[k] = bumped(movedPaths, k, edges.size(), reaches[k], obs, style, this);
            avoidMarkers(movedPaths[k], movedEdges[k], obs, markers, style);
            again = true;
          }
        }
        if (!again) {
          break;
        }
      }
      Route[] movedRoutes = new Route[m];
      for (int k = 0; k < m; k++) {
        movedRoutes[k] = movedPaths[k] == null ? null : movedPaths[k].route();
      }
      return new ReroutedList(keptRoutes, movedEdges, movedRoutes);
    }

    private Node nodeFor(String key, Node movedNode, Map<String, Node> stepByKey) {
      if (stepByKey != null) {
        return stepByKey.get(key);
      }
      return key.equals(moved) ? movedNode : keptByKey.get(key);
    }

    private void spreadMoved(Path[] movedPaths, Obstacles obs, Markers markers, EdgeStyle style) {
      double[][][] placed = new double[movedPaths.length][][];
      int[] markerHits = new int[movedPaths.length];
      boolean any = false;
      for (int k = 0; k < movedPaths.length; k++) {
        if (movedPaths[k] != null) {
          placed[k] = new double[][] {movedPaths[k].xs.clone(), movedPaths[k].ys.clone()};
          markerHits[k] =
              movable(movedPaths[k]) ? markers.crossings(movedPaths[k], movedEdges[k]) : 0;
          any = true;
        }
      }
      if (!any) {
        return;
      }
      try {
        new Lanes(movedPaths, movedEdges, keptVert, keptHoriz, obs, markers, style.lane()).spread();
      } finally {
        keptVert.clearSlots();
        keptHoriz.clearSlots();
      }
      for (int k = 0; k < movedPaths.length; k++) {
        if (placed[k] != null) {
          int hits = movedPaths[k].hits;
          obs.price(movedPaths[k], style);
          if (movedPaths[k].hits > hits
              || movable(movedPaths[k])
                  && markers.crossings(movedPaths[k], movedEdges[k]) > markerHits[k]) {
            System.arraycopy(placed[k][0], 0, movedPaths[k].xs, 0, movedPaths[k].xs.length);
            System.arraycopy(placed[k][1], 0, movedPaths[k].ys, 0, movedPaths[k].ys.length);
            obs.price(movedPaths[k], style);
          }
        }
      }
    }

    boolean takenMoved(Path bump, Path[] movedPaths, double lane) {
      if (taken(bump, movedPaths, lane)) {
        return true;
      }
      if (keptHorizAllY == null) {
        buildKeptHorizAll();
      }
      if (keptHorizAllY.length == 0) {
        return false;
      }
      double y = bump.ys[2];
      double from = Math.min(bump.xs[2], bump.xs[3]);
      double to = Math.max(bump.xs[2], bump.xs[3]);
      double halfLane = lane / 2 - EPSILON;
      double toEps = to - EPSILON;
      double fromEps = from + EPSILON;
      int lo = lowerBound(keptHorizAllY, keptHorizAllY.length, Math.nextDown(y - halfLane));
      double hiLimit = Math.nextUp(y + halfLane);
      for (int i = lo; i < keptHorizAllY.length && keptHorizAllY[i] <= hiLimit; i++) {
        if (Math.abs(keptHorizAllY[i] - y) < halfLane
            && keptHorizAllLo[i] < toEps
            && keptHorizAllHi[i] > fromEps) {
          return true;
        }
      }
      return false;
    }

    private void buildKeptHorizAll() {
      int cap = 32;
      double[] ys = new double[cap];
      double[] los = new double[cap];
      double[] his = new double[cap];
      int n = 0;
      int mp = 0;
      int m = movedEdges.length;
      for (int i = 0; i < keptRoutes.length; i++) {
        if (mp < m && movedEdges[mp] == i) {
          mp++;
          continue;
        }
        Route route = keptRoutes[i];
        if (route == null) {
          continue;
        }
        List<Point> points = route.points();
        int pn = points.size();
        for (int run = 0; run + 1 < pn; run += 2) {
          if (n == cap) {
            cap *= 2;
            ys = Arrays.copyOf(ys, cap);
            los = Arrays.copyOf(los, cap);
            his = Arrays.copyOf(his, cap);
          }
          double x0 = points.get(run).x();
          double x1 = points.get(run + 1).x();
          ys[n] = points.get(run).y();
          los[n] = x0 <= x1 ? x0 : x1;
          his[n] = x0 <= x1 ? x1 : x0;
          n++;
        }
      }
      int[] perm = sortedOrder(ys, n);
      keptHorizAllY = new double[n];
      keptHorizAllLo = new double[n];
      keptHorizAllHi = new double[n];
      for (int i = 0; i < n; i++) {
        int src = perm[i];
        keptHorizAllY[i] = ys[src];
        keptHorizAllLo[i] = los[src];
        keptHorizAllHi[i] = his[src];
      }
    }
  }

  private static final class ReroutedList extends AbstractList<Route> implements RandomAccess {
    private final Route[] kept;
    private final int[] movedEdges;
    private final Route[] movedRoutes;

    ReroutedList(Route[] kept, int[] movedEdges, Route[] movedRoutes) {
      this.kept = kept;
      this.movedEdges = movedEdges;
      this.movedRoutes = movedRoutes;
    }

    @Override
    public int size() {
      return kept.length;
    }

    @Override
    public Route get(int index) {
      Objects.checkIndex(index, kept.length);
      int m = movedEdges.length;
      if (m == 0 || index < movedEdges[0] || index > movedEdges[m - 1]) {
        return kept[index];
      }
      if (m <= 8) {
        for (int k = 0; k < m; k++) {
          if (movedEdges[k] == index) {
            return movedRoutes[k];
          }
        }
        return kept[index];
      }
      int k = Arrays.binarySearch(movedEdges, index);
      return k >= 0 ? movedRoutes[k] : kept[index];
    }
  }

  /** Kept interior runs of one orientation, indexed by position for fast range queries. */
  private static final class KeptRuns {
    static final KeptRuns EMPTY = new KeptRuns(
        0, new double[0], new double[0], new double[0], new int[0], new Path[0], new int[0]);

    final int count;
    final double[] sPos;
    final double[] sSpanLo;
    final double[] sSpanHi;
    final int[] sId;
    final Path[] sPath;
    final int[] sRun;
    final int[] idToSlot;
    private int[] touchedIds = new int[16];
    private int touchedCount;

    KeptRuns(
        int count,
        double[] sPos,
        double[] sSpanLo,
        double[] sSpanHi,
        int[] sId,
        Path[] sPath,
        int[] sRun) {
      this.count = count;
      this.sPos = sPos;
      this.sSpanLo = sSpanLo;
      this.sSpanHi = sSpanHi;
      this.sId = sId;
      this.sPath = sPath;
      this.sRun = sRun;
      this.idToSlot = new int[count];
      Arrays.fill(idToSlot, -1);
    }

    void recordSlot(int id, int slot) {
      idToSlot[id] = slot;
      if (touchedCount == touchedIds.length) {
        touchedIds = Arrays.copyOf(touchedIds, touchedCount * 2);
      }
      touchedIds[touchedCount++] = id;
    }

    void clearSlots() {
      for (int i = 0; i < touchedCount; i++) {
        idToSlot[touchedIds[i]] = -1;
      }
      touchedCount = 0;
    }
  }

  private static final class KeptRunsBuilder {
    private int count;
    private double[] pos = new double[32];
    private double[] spanLo = new double[32];
    private double[] spanHi = new double[32];
    private Path[] paths = new Path[32];
    private int[] runs = new int[32];

    void add(Path path, int run, double p, double lo, double hi) {
      if (count == pos.length) {
        int cap = count * 2;
        pos = Arrays.copyOf(pos, cap);
        spanLo = Arrays.copyOf(spanLo, cap);
        spanHi = Arrays.copyOf(spanHi, cap);
        paths = Arrays.copyOf(paths, cap);
        runs = Arrays.copyOf(runs, cap);
      }
      pos[count] = p;
      spanLo[count] = lo;
      spanHi[count] = hi;
      paths[count] = path;
      runs[count] = run;
      count++;
    }

    KeptRuns build() {
      if (count == 0) {
        return KeptRuns.EMPTY;
      }
      int[] perm = sortedOrder(pos, count);
      double[] sPos = new double[count];
      double[] sSpanLo = new double[count];
      double[] sSpanHi = new double[count];
      int[] sId = new int[count];
      Path[] sPath = new Path[count];
      int[] sRun = new int[count];
      for (int i = 0; i < count; i++) {
        int src = perm[i];
        sPos[i] = pos[src];
        sSpanLo[i] = spanLo[src];
        sSpanHi[i] = spanHi[src];
        sId[i] = src;
        sPath[i] = paths[src];
        sRun[i] = runs[src];
      }
      return new KeptRuns(count, sPos, sSpanLo, sSpanHi, sId, sPath, sRun);
    }
  }

  /** Indices {@code 0..n-1} ordered by {@code values[i]} ascending, ties by index. */
  private static int[] sortedOrder(double[] values, int n) {
    Integer[] order = new Integer[n];
    for (int i = 0; i < n; i++) {
      order[i] = i;
    }
    Arrays.sort(order, Comparator.comparingDouble(i -> values[i])); // stable
    int[] perm = new int[n];
    for (int i = 0; i < n; i++) {
      perm[i] = order[i];
    }
    return perm;
  }

  /** A fixed path built from a kept route's points, with sides from its first and last runs. */
  private static Path fixed(Route route) {
    List<Point> points = route.points();
    int n = points.size();
    double[] xs = new double[n];
    double[] ys = new double[n];
    for (int i = 0; i < n; i++) {
      xs[i] = points.get(i).x();
      ys[i] = points.get(i).y();
    }
    int fromSide = n > 1 && xs[1] < xs[0] ? -1 : 1;
    int toSide = n > 1 && xs[n - 2] < xs[n - 1] ? -1 : 1;
    return new Path(fromSide, toSide, xs, ys);
  }

  /**
   * How far each edge's ends move along their nodes' sides, from and to: where edges with
   * different markers meet at one port, each kind of marker gets a place of its own, a marker's
   * height apart around the port and in the order of where their other ends lie, so that each
   * shows its own; edges with the same marker still join.
   */
  private static double[][] fanned(Map<String, Node> byKey, List<Edge> edges, EdgeStyle style) {
    double[][] fanned = new double[edges.size()][2];
    Map<List<Object>, List<int[]>> ports = new LinkedHashMap<>(); // per port: edge, end
    for (int i = 0; i < edges.size(); i++) {
      Edge edge = edges.get(i);
      if (!byKey.containsKey(edge.from().node()) || !byKey.containsKey(edge.to().node())) {
        continue; // not drawn
      }
      ports
          .computeIfAbsent(List.of(edge.from().node(), edge.from().y()), k -> new ArrayList<>())
          .add(new int[] {i, 0});
      ports
          .computeIfAbsent(List.of(edge.to().node(), edge.to().y()), k -> new ArrayList<>())
          .add(new int[] {i, 1});
    }
    for (Map.Entry<List<Object>, List<int[]>> port : ports.entrySet()) {
      List<int[]> ends = port.getValue();
      Map<Marker, double[]> others = new EnumMap<>(Marker.class); // sum and count of their y
      for (int[] end : ends) {
        Edge edge = edges.get(end[0]);
        Port other = end[1] == 0 ? edge.to() : edge.from();
        Node node = byKey.get(other.node());
        double[] where = others.computeIfAbsent(marker(edge, end[1]), k -> new double[2]);
        where[0] += node == null ? 0 : node.y() + other.y();
        where[1]++;
      }
      if (others.size() < 2) {
        continue;
      }
      List<Marker> order = new ArrayList<>(others.keySet()); // in their order, then by place
      order.sort(Comparator.comparingDouble(m -> others.get(m)[0] / others.get(m)[1]));
      // A marker's height apart around the port, moved along the side where they would leave the
      // node or reach its corner, and closer only where the side is too short for that.
      int count = order.size();
      double apart = style.marker();
      double center = 0; // from the port
      Node node = byKey.get(port.getKey().get(0));
      if (node != null) {
        double y = (Float) port.getKey().get(1);
        double top = Math.min(style.marker() / 4, node.height() / 2);
        double bottom = Math.max(node.height() - style.marker() / 4, top);
        double span = (count - 1) * apart;
        if (span > bottom - top) {
          apart = (bottom - top) / (count - 1);
          span = bottom - top;
        }
        center = Math.clamp(y, top + span / 2, bottom - span / 2) - y;
      }
      for (int[] end : ends) {
        int place = order.indexOf(marker(edges.get(end[0]), end[1]));
        fanned[end[0]][end[1]] = center + (place - (count - 1) / 2.0) * apart;
      }
    }
    return fanned;
  }

  private static Marker marker(Edge edge, int end) {
    return end == 0 ? edge.fromMarker() : edge.toMarker();
  }

  /**
   * Moves vertical channels and legs that cross another edge's end marker to the nearest position
   * within their bounds that crosses fewer markers without adding node crossings or cramping.
   */
  private static void avoidMarkers(
      Path[] paths, int[] edgeIndices, Obstacles obstacles, Markers markers, EdgeStyle style) {
    if (markers.isEmpty()) {
      return;
    }
    for (int p = 0; p < paths.length; p++) {
      Path path = paths[p];
      if (path != null && path.xs.length >= 4) {
        avoidMarkers(path, edgeIndices == null ? p : edgeIndices[p], obstacles, markers, style);
      }
    }
  }

  private static void avoidMarkers(
      Path path, int edgeIndex, Obstacles obstacles, Markers markers, EdgeStyle style) {
    if (markers.isEmpty() || path == null || path.xs.length < 4) {
      return;
    }
    int runs = path.xs.length - 1;
    double margin = style.lane() / 2;
    double search = Math.max(style.stub(), markers.maxReach + margin);
    for (int run = 1; run + 1 < runs; run += 2) {
      int origMarkerHits = markers.crossingsAround(path, edgeIndex, run, runs);
      if (origMarkerHits == 0) {
        continue;
      }
      double origX = path.xs[run];
      int origNodeHits = path.hits;
      double origCost = path.cost;
      boolean origCramped = origCost - origNodeHits * HIT >= CRAMPED;
      double[] bound = path.bounds[run];
      double lo = bound == null ? Double.NEGATIVE_INFINITY : bound[0];
      double hi = bound == null ? Double.POSITIVE_INFINITY : bound[1];
      double y0 = path.ys[run];
      double y1 = path.ys[run + 1];
      obstacles.clear(true, origX, y0, y1, search);
      double nodeBefore =
          obstacles.lastClearHit ? Double.NEGATIVE_INFINITY : obstacles.lastClearBefore;
      double nodeAfter =
          obstacles.lastClearHit ? Double.POSITIVE_INFINITY : obstacles.lastClearAfter;
      double safeLeft = Math.max(
          lo, origCramped && origX < nodeBefore + margin ? nodeBefore : nodeBefore + margin);
      double safeRight =
          Math.min(hi, origCramped && origX > nodeAfter - margin ? nodeAfter : nodeAfter - margin);

      double bestX = origX;
      int bestMarkerHits = origMarkerHits;
      int bestNodeHits = origNodeHits;
      boolean bestCramped = origCramped;
      double bestCost = origCost;
      double bestDist = 0;

      // The free gaps between the markers near the run, a half lane in from them where the gap
      // has room for that, in its middle where it does not.
      List<double[]> near = new ArrayList<>();
      markers.near(
          Math.max(safeLeft, origX - search) - markers.maxReach,
          Math.min(safeRight, origX + search),
          Math.min(y0, y1),
          Math.max(y0, y1),
          edgeIndex,
          near);
      near.sort(Comparator.comparingDouble(box -> box[0]));
      List<Double> candidates = new ArrayList<>();
      double end = Double.NEGATIVE_INFINITY;
      for (double[] box : near) {
        if (box[0] > end) {
          if (end == Double.NEGATIVE_INFINITY) {
            candidates.add(box[0] - margin);
          } else if (box[0] - end >= 2 * margin) {
            candidates.add(end + margin);
            candidates.add(box[0] - margin);
          } else {
            candidates.add((end + box[0]) / 2);
          }
        }
        end = Math.max(end, box[1]);
      }
      candidates.add(end + margin);
      for (double candidate : candidates) {
        double cand = Math.clamp(candidate, Math.min(safeLeft, safeRight), safeRight);
        if (cand == origX) {
          continue;
        }
        path.move(run, cand);
        int mHits = markers.crossingsAround(path, edgeIndex, run, runs);
        if (mHits < origMarkerHits) {
          obstacles.price(path, style);
          int nHits = path.hits;
          boolean cramped = path.cost - nHits * HIT >= CRAMPED;
          if (nHits <= origNodeHits && (!cramped || origCramped)) {
            double dist = Math.abs(cand - origX);
            boolean better = mHits < bestMarkerHits
                || mHits == bestMarkerHits
                    && (nHits < bestNodeHits
                        || nHits == bestNodeHits
                            && (!cramped && bestCramped
                                || cramped == bestCramped
                                    && (path.cost < bestCost - EPSILON
                                        || path.cost <= bestCost + EPSILON
                                            && dist < bestDist - EPSILON)));
            if (better) {
              bestX = cand;
              bestMarkerHits = mHits;
              bestNodeHits = nHits;
              bestCramped = cramped;
              bestCost = path.cost;
              bestDist = dist;
            }
          }
        }
      }
      path.move(run, bestX);
      if (bestX == origX) {
        path.hits = origNodeHits;
        path.cost = origCost;
      } else {
        path.hits = bestNodeHits;
        path.cost = bestCost;
      }
    }
  }

  /** Whether spreading can move a run of the path: a straight one has only runs at its ports. */
  private static boolean movable(Path path) {
    return path.xs.length > 2;
  }

  /**
   * Spreads the runs into lanes; a route that spreading would make cross a node or another edge's
   * end marker it did not cross keeps its place.
   */
  private static void spread(Path[] paths, Obstacles obstacles, Markers markers, EdgeStyle style) {
    double[][][] placed = new double[paths.length][][];
    int[] markerHits = new int[paths.length];
    boolean any = false;
    for (int i = 0; i < paths.length; i++) {
      if (paths[i] != null) {
        placed[i] = new double[][] {paths[i].xs.clone(), paths[i].ys.clone()};
        markerHits[i] = movable(paths[i]) ? markers.crossings(paths[i], i) : 0;
        any = true;
      }
    }
    if (!any) {
      return;
    }
    new Lanes(paths, null, null, null, obstacles, markers, style.lane()).spread();
    for (int i = 0; i < paths.length; i++) {
      if (placed[i] != null) {
        int hits = paths[i].hits;
        obstacles.price(paths[i], style);
        if (paths[i].hits > hits
            || movable(paths[i]) && markers.crossings(paths[i], i) > markerHits[i]) {
          System.arraycopy(placed[i][0], 0, paths[i].xs, 0, paths[i].xs.length);
          System.arraycopy(placed[i][1], 0, paths[i].ys, 0, paths[i].ys.length);
          obstacles.price(paths[i], style);
        }
      }
    }
  }

  // The sides an edge leaves its from and to nodes on, right (1) or left (-1), in the order that
  // decides between routes that cost as much.
  private static final int[][] SIDES = {{1, -1}, {-1, 1}, {1, 1}, {-1, -1}};

  /**
   * Puts each C that is as good on either side on the side of its nodes where fewer other edges
   * end, in the edges' order, on the right where as many do.
   */
  private static void freeSides(Path[] paths, Path[] others, List<Edge> edges) {
    Map<String, int[]> ends = new HashMap<>(); // per node: ends on the left, ends on the right
    for (int i = 0; i < paths.length; i++) {
      if (paths[i] != null && others[i] == null) {
        count(ends, edges.get(i), paths[i]);
      }
    }
    for (int i = 0; i < paths.length; i++) {
      if (others[i] == null) {
        continue;
      }
      Edge edge = edges.get(i);
      Path onRight = paths[i].fromSide > 0 ? paths[i] : others[i];
      Path onLeft = onRight == paths[i] ? others[i] : paths[i];
      paths[i] = ends(ends, edge, -1) < ends(ends, edge, 1) ? onLeft : onRight;
      count(ends, edge, paths[i]);
    }
  }

  private static void freeSidesMoved(
      Path[] movedPaths,
      Path[] others,
      List<Edge> edges,
      int[] movedEdges,
      Map<String, int[]> keptEnds) {
    Map<String, int[]> delta = new HashMap<>();
    for (int k = 0; k < movedPaths.length; k++) {
      if (movedPaths[k] != null && others[k] == null) {
        count(delta, edges.get(movedEdges[k]), movedPaths[k]);
      }
    }
    for (int k = 0; k < movedPaths.length; k++) {
      if (others[k] == null) {
        continue;
      }
      Edge edge = edges.get(movedEdges[k]);
      Path onRight = movedPaths[k].fromSide > 0 ? movedPaths[k] : others[k];
      Path onLeft = onRight == movedPaths[k] ? others[k] : movedPaths[k];
      int left = ends(keptEnds, edge, -1) + ends(delta, edge, -1);
      int right = ends(keptEnds, edge, 1) + ends(delta, edge, 1);
      movedPaths[k] = left < right ? onLeft : onRight;
      count(delta, edge, movedPaths[k]);
    }
  }

  private static void count(Map<String, int[]> ends, Edge edge, Path path) {
    ends.computeIfAbsent(edge.from().node(), k -> new int[2])[path.fromSide > 0 ? 1 : 0]++;
    ends.computeIfAbsent(edge.to().node(), k -> new int[2])[path.toSide > 0 ? 1 : 0]++;
  }

  private static int ends(Map<String, int[]> ends, Edge edge, int side) {
    int index = side > 0 ? 1 : 0;
    int[] from = ends.get(edge.from().node());
    int count = from == null ? 0 : from[index];
    if (!edge.to().node().equals(edge.from().node())) {
      int[] to = ends.get(edge.to().node());
      count += to == null ? 0 : to[index];
    }
    return count;
  }

  /**
   * The best straight or one-channel route that leaves {@code from} on side {@code fromSide} and
   * enters {@code to} on side {@code toSide}, or null for none: straight, or through a channel in
   * the middle of where it may lie, or where that crosses or passes close to a node, cleared into
   * its gap or beside one of the nodes there.
   */
  private static Path bestChannel(
      Node from,
      double y1,
      int fromSide,
      Node to,
      double y2,
      int toSide,
      double[] reach,
      Obstacles obstacles,
      EdgeStyle style) {
    double stub = style.stub();
    double px = fromSide > 0 ? from.x() + from.width() : from.x();
    double qx = toSide > 0 ? to.x() + to.width() : to.x();
    // A C needs its ends a marker apart where it has markers, so that they do not lie on each
    // other.
    double apart = reach[0] + reach[1] > 0 ? style.marker() : 0;
    boolean close = fromSide == toSide && Math.abs(y1 - y2) < Math.max(apart - EPSILON, EPSILON);
    Path best = null;
    double gap = fromSide * (qx - px);
    if (y1 == y2 && fromSide == -toSide && gap > 0) {
      best = new Path(fromSide, toSide, new double[] {px, qx}, new double[] {y1, y2});
      obstacles.price(best, style);
      if (apart > 0 && gap < reach[0] + reach[1] + style.marker() / 2) {
        best.cost += CRAMPED; // its markers would lie on each other: any other free way first
      }
    }
    // Where the channel may lie: far enough from each port for its marker and a bend; and where it
    // would like to, a stub from each.
    double need1 = reach[0] + style.radius();
    double need2 = reach[1] + style.radius();
    double lo = Math.max(
        fromSide > 0 ? px + need1 : Double.NEGATIVE_INFINITY,
        toSide > 0 ? qx + need2 : Double.NEGATIVE_INFINITY);
    double hi = Math.min(
        fromSide < 0 ? px - need1 : Double.POSITIVE_INFINITY,
        toSide < 0 ? qx - need2 : Double.POSITIVE_INFINITY);
    double wantLo = Math.max(
        fromSide > 0 ? px + Math.max(stub, need1) : Double.NEGATIVE_INFINITY,
        toSide > 0 ? qx + Math.max(stub, need2) : Double.NEGATIVE_INFINITY);
    double wantHi = Math.min(
        fromSide < 0 ? px - Math.max(stub, need1) : Double.POSITIVE_INFINITY,
        toSide < 0 ? qx - Math.max(stub, need2) : Double.POSITIVE_INFINITY);
    if (wantLo > wantHi) {
      wantLo = lo;
      wantHi = hi;
    }
    // Between facing ports at one height a channel is no shape of its own, only a straight line.
    if (lo <= hi && !(y1 == y2 && fromSide == -toSide) && !close) {
      hi = Math.max(lo, hi); // Math.clamp below throws on lo = 0.0, hi = -0.0
      double middle = Math.clamp(
          Double.isInfinite(wantLo)
              ? wantHi
              : Double.isInfinite(wantHi) ? wantLo : (wantLo + wantHi) / 2,
          lo,
          hi);
      Path through = channel(fromSide, px, y1, toSide, qx, y2, middle, lo, hi, obstacles, style);
      best = cheaper(best, through);
      if (through.cost >= CRAMPED) {
        double top = Math.min(y1, y2);
        double bottom = Math.max(y1, y2);
        if (through.hits == 0) {
          double cleared = Math.clamp(obstacles.clear(true, middle, top, bottom, stub), lo, hi);
          if (cleared != middle) {
            best = cheaper(
                best, channel(fromSide, px, y1, toSide, qx, y2, cleared, lo, hi, obstacles, style));
          }
        }
        if (best.cost >= CRAMPED) {
          // Of those that cost as much, the one nearest the middle.
          double margin = style.lane() / 2;
          Path beside = null;
          double distance = Double.POSITIVE_INFINITY;
          int n = obstacles.nodeCount;
          double[] nLeft = obstacles.nodeLeft;
          double[] nRight = obstacles.nodeRight;
          double[] nTop = obstacles.nodeTop;
          double[] nBottom = obstacles.nodeBottom;
          double[] raw = new double[16];
          int rawCount = 0;
          double loMin = lo - stub;
          double hiMax = hi + stub;
          for (int i = 0; i < n; i++) {
            if (nTop[i] - margin < bottom && nBottom[i] + margin > top) {
              double left = nLeft[i] - stub;
              if (left >= loMin && left <= hiMax) {
                if (rawCount == raw.length) {
                  raw = Arrays.copyOf(raw, rawCount * 2);
                }
                raw[rawCount++] = left;
              }
              double right = nRight[i] + stub;
              if (right >= loMin && right <= hiMax) {
                if (rawCount == raw.length) {
                  raw = Arrays.copyOf(raw, rawCount * 2);
                }
                raw[rawCount++] = right;
              }
            }
          }
          if (rawCount > 0) {
            Arrays.sort(raw, 0, rawCount);
            int u = 0;
            for (int i = 0; i < rawCount; i++) {
              if (u == 0 || Double.compare(raw[i], raw[u - 1]) != 0) {
                raw[u++] = raw[i];
              }
            }
            for (int i = 0; i < u; i++) {
              raw[i] = Math.clamp(obstacles.clear(true, raw[i], top, bottom, stub), lo, hi);
            }
            Arrays.sort(raw, 0, u);
            int xCount = 0;
            for (int i = 0; i < u; i++) {
              if (xCount == 0 || Double.compare(raw[i], raw[xCount - 1]) != 0) {
                raw[xCount++] = raw[i];
              }
            }
            Path scratch = new Path(fromSide, toSide, new double[4], new double[4]);
            scratch.bounds[1] = new double[] {lo, hi};
            scratch.xs[0] = px;
            scratch.xs[3] = qx;
            scratch.ys[0] = y1;
            scratch.ys[1] = y1;
            scratch.ys[2] = y2;
            scratch.ys[3] = y2;
            for (int i = 0; i < xCount; i++) {
              double x = raw[i];
              scratch.xs[1] = x;
              scratch.xs[2] = x;
              double off = Math.abs(x - middle);
              double limit = beside == null
                  ? Double.POSITIVE_INFINITY
                  : off < distance ? Math.nextUp(beside.cost + EPSILON) : beside.cost - EPSILON;
              if (obstacles.priceBelow(scratch, style, limit, 0)
                  && (beside == null
                      || scratch.cost < beside.cost - EPSILON
                      || scratch.cost <= beside.cost + EPSILON && off < distance)) {
                beside = scratch.copy();
                distance = off;
              }
            }
          }
          best = cheaper(best, beside);
        }
      }
    }
    return best;
  }

  /**
   * The best detour along a row above or below a node that leaves {@code from} on {@code fromSide}
   * and enters {@code to} on {@code toSide} and beats {@code limit}, or null for none.
   */
  private static Path bestDetour(
      Node from,
      double y1,
      int fromSide,
      Node to,
      double y2,
      int toSide,
      double[] reach,
      Obstacles obstacles,
      EdgeStyle style,
      double floor,
      double limit) {
    double stub = style.stub();
    double px = fromSide > 0 ? from.x() + from.width() : from.x();
    double qx = toSide > 0 ? to.x() + to.width() : to.x();
    double need1 = reach[0] + style.radius();
    double need2 = reach[1] + style.radius();
    double loY = Math.min(y1, y2);
    double hiY = Math.max(y1, y2);
    double spanY = hiY - loY;
    if (floor + spanY >= limit) {
      return null;
    }
    double[] rows = obstacles.rows;
    int rowCount = obstacles.rowCount;
    if (rowCount == 0) {
      return null;
    }
    // Check y-independent geometry and precompute port-stub obstacle facts once for all rows.
    double near1 = px + fromSide * need1;
    double near2 = qx + toSide * need2;
    double c1Init = px + fromSide * Math.max(stub, need1);
    double c2Init = qx + toSide * Math.max(stub, need2);
    boolean facing = fromSide == -toSide && fromSide * (qx - px) > 0;
    if (facing && fromSide * (c2Init - c1Init) < 0) {
      c1Init = near1;
      c2Init = near2;
      if (fromSide * (c2Init - c1Init) < 0) {
        return null; // between facing sides too close for its legs: it would run back over itself
      }
    }
    if (fromSide == toSide
        && spanY < Math.max(style.marker(), EPSILON)
        && Math.min(px, c1Init) < Math.max(qx, c2Init)
        && Math.min(qx, c2Init) < Math.max(px, c1Init)) {
      return null; // out of one side and back into it along the same run
    }
    double margin = style.lane() / 2;
    int nearFirst1 = obstacles.first(px, y1, near1, y1);
    int nearFirst2 = obstacles.first(qx, y2, near2, y2);
    boolean nearClose1 = obstacles.close(px, y1, near1, y1, margin);
    boolean nearClose2 = obstacles.close(qx, y2, near2, y2, margin);
    // Every valid detour leg starts at least at near1/near2, so any crossing or grazing on the
    // minimum stub is unavoidable for every row on this side pair.
    int minHits = (nearFirst1 >= 0 ? 1 : 0) + (nearFirst2 >= 0 ? 1 : 0);
    boolean minClose = nearClose1 || nearClose2;
    double penalty = minHits * HIT + (minClose ? CRAMPED : 0);
    if (floor + spanY + penalty >= limit) {
      return null;
    }
    int initFirst1 = c1Init == near1 ? nearFirst1 : obstacles.first(px, y1, c1Init, y1);
    int initFirst2 = c2Init == near2 ? nearFirst2 : obstacles.first(qx, y2, c2Init, y2);
    boolean initClose1 = c1Init == near1 ? nearClose1 : obstacles.close(px, y1, c1Init, y1, margin);
    boolean initClose2 = c2Init == near2 ? nearClose2 : obstacles.close(qx, y2, c2Init, y2, margin);

    double[] rowLo = obstacles.rowLo;
    double[] rowHi = obstacles.rowHi;
    // rowLo and rowHi are non-decreasing, so the vertical lower bound is unimodal (constant minimum
    // on [midLo, midHi], increasing outward on both sides). Walk it without boxing or sorting.
    int midLo = lowerBound(rowHi, rowCount, loY);
    int midHi = upperBound(rowLo, rowCount, hiY) - 1;

    Path scratch = new Path(fromSide, toSide, new double[6], new double[6]);
    scratch.bounds[1] = new double[2];
    scratch.bounds[3] = new double[2];
    double[] side1 = side(fromSide, px, need1);
    double[] side2 = side(toSide, qx, need2);

    Path best = null;
    int tested = 0;
    int[] strip1 = null;
    int[] hit1 = null;
    int[] strip2 = null;
    int[] hit2 = null;
    // The flat minimum region [midLo, midHi] first, in ascending row order; then outward from
    // midLo - 1 (down) and midHi + 1 (up), merged by bound, ties to the lower index.
    int flat = midLo;
    int left = midLo - 1;
    int right = Math.max(midHi + 1, midLo);
    double bLeft =
        left >= 0 ? floor + (loY - rowHi[left]) + (hiY - rowHi[left]) : Double.POSITIVE_INFINITY;
    double bRight = right < rowCount
        ? floor + (rowLo[right] - loY) + (rowLo[right] - hiY)
        : Double.POSITIVE_INFINITY;
    while (flat <= midHi || left >= 0 || right < rowCount) {
      int i;
      double b;
      if (flat <= midHi) {
        i = flat++;
        b = floor + spanY;
      } else if (left >= 0 && (right >= rowCount || bLeft <= bRight)) {
        i = left--;
        b = bLeft;
        bLeft = left >= 0
            ? floor + (loY - rowHi[left]) + (hiY - rowHi[left])
            : Double.POSITIVE_INFINITY;
      } else {
        i = right++;
        b = bRight;
        bRight = right < rowCount
            ? floor + (rowLo[right] - loY) + (rowLo[right] - hiY)
            : Double.POSITIVE_INFINITY;
      }
      if (best != null && b + penalty >= best.cost - EPSILON || b + penalty >= limit) {
        if (i <= midHi && i >= midLo) {
          flat = midHi + 1; // the rest of the flat region is no better; go on outward
          continue;
        }
        break;
      }
      if (tested == 2) {
        strip1 = obstacles.verticalStrip(c1Init, stub);
        hit1 = obstacles.verticalHitStrip(strip1, c1Init);
        strip2 = obstacles.verticalStrip(c2Init, stub);
        hit2 = obstacles.verticalHitStrip(strip2, c2Init);
      }
      tested++;
      double cut = best == null ? limit : Math.min(limit, best.cost - EPSILON);
      if (detourInto(
              scratch,
              fromSide,
              px,
              y1,
              toSide,
              qx,
              y2,
              i,
              rows[i],
              c1Init,
              c2Init,
              near1,
              near2,
              facing,
              side1,
              side2,
              initFirst1,
              initClose1,
              nearFirst1,
              nearClose1,
              initFirst2,
              initClose2,
              nearFirst2,
              nearClose2,
              strip1,
              hit1,
              strip2,
              hit2,
              obstacles,
              style,
              cut)
          && (best == null || scratch.cost < best.cost - EPSILON)) {
        best = scratch.copy();
      }
    }
    return best;
  }

  /** First index in sorted {@code a[0..len)} with {@code a[i] >= target}. */
  private static int lowerBound(double[] a, int len, double target) {
    int lo = 0;
    int hi = len;
    while (lo < hi) {
      int mid = (lo + hi) >>> 1;
      if (a[mid] < target) {
        lo = mid + 1;
      } else {
        hi = mid;
      }
    }
    return lo;
  }

  /** First index in {@code Double.compare}-sorted {@code a[0..len)} with {@code compare >= 0}. */
  private static int lowerBoundCompare(double[] a, int len, double target) {
    int lo = 0;
    int hi = len;
    while (lo < hi) {
      int mid = (lo + hi) >>> 1;
      if (Double.compare(a[mid], target) < 0) {
        lo = mid + 1;
      } else {
        hi = mid;
      }
    }
    return lo;
  }

  /** First index in sorted {@code a[0..len)} with {@code a[i] > target}. */
  private static int upperBound(double[] a, int len, double target) {
    int lo = 0;
    int hi = len;
    while (lo < hi) {
      int mid = (lo + hi) >>> 1;
      if (a[mid] <= target) {
        lo = mid + 1;
      } else {
        hi = mid;
      }
    }
    return lo;
  }

  /**
   * Builds a detour along the row at {@code y} into {@code path} and prices it against {@code
   * cut}: out of each port by a stub, or as far beyond as it takes to pass the nodes its legs
   * would cross, its legs and crossbar centered in any narrower gap between the nodes beside them.
   * Returns false if invalid or guaranteed not to beat {@code cut}.
   */
  private static boolean detourInto(
      Path path,
      int fromSide,
      double px,
      double y1,
      int toSide,
      double qx,
      double y2,
      int rowIndex,
      double y,
      double c1,
      double c2,
      double near1,
      double near2,
      boolean facing,
      double[] side1,
      double[] side2,
      int initFirst1,
      boolean initClose1,
      int nearFirst1,
      boolean nearClose1,
      int initFirst2,
      boolean initClose2,
      int nearFirst2,
      boolean nearClose2,
      int[] strip1,
      int[] hit1,
      int[] strip2,
      int[] hit2,
      Obstacles obstacles,
      EdgeStyle style,
      double cut) {
    double stub = style.stub();
    double[] xs = path.xs;
    double[] ys = path.ys;
    xs[0] = px;
    xs[1] = c1;
    xs[2] = c1;
    xs[3] = c2;
    xs[4] = c2;
    xs[5] = qx;
    ys[0] = y1;
    ys[1] = y1;
    ys[2] = y;
    ys[3] = y;
    ys[4] = y2;
    ys[5] = y2;
    path.bounds[1][0] = side1[0];
    path.bounds[1][1] = side1[1];
    path.bounds[3][0] = side2[0];
    path.bounds[3][1] = side2[1];
    placeLeg(
        path,
        1,
        fromSide,
        near1,
        initFirst1,
        initClose1,
        nearFirst1,
        nearClose1,
        hit1,
        obstacles,
        style);
    placeLeg(
        path,
        3,
        toSide,
        near2,
        initFirst2,
        initClose2,
        nearFirst2,
        nearClose2,
        hit2,
        obstacles,
        style);
    if (facing) {
      // Between facing sides, its legs stay in order with room between them, also when spread.
      if (fromSide * (xs[3] - xs[1]) <= 0) {
        return false; // passing the nodes in the way turned them around
      }
      apartInto(path, near1, near2, style.lane());
    }
    // Lower bound on final geometric length: clearLeg can move each leg by at most stub (up to
    // twice, staying inside its bounds) and clearing the crossbar moves y by at most stub.
    if (cut < Double.POSITIVE_INFINITY) {
      double x1Lo = Math.max(path.bounds[1][0], xs[1] - 2 * stub);
      double x1Hi = Math.min(path.bounds[1][1], xs[1] + 2 * stub);
      double x2Lo = Math.max(path.bounds[3][0], xs[3] - 2 * stub);
      double x2Hi = Math.min(path.bounds[3][1], xs[3] + 2 * stub);
      double minHoriz = (fromSide > 0 ? x1Lo - px : px - x1Hi)
          + (toSide > 0 ? x2Lo - qx : qx - x2Hi)
          + Math.max(0, Math.max(x1Lo - x2Hi, x2Lo - x1Hi));
      double spanY = Math.abs(y1 - y2);
      double vert = Math.abs(y - y1) + Math.abs(y - y2);
      double minVert = Math.max(spanY, vert - 2 * stub);
      if (minHoriz + minVert + 4 * stub >= cut) {
        return false;
      }
    }
    double margin = style.lane() / 2;
    boolean clearCoversMargin = 2 * stub >= margin;
    // Keep each leg and the crossbar clear of the nodes beside them: a stub where they leave room,
    // midway between them where they do not.
    int leg1State =
        clearLeg(path, 1, xs[1] == c1 ? strip1 : null, obstacles, stub, margin, clearCoversMargin);
    int leg3State =
        clearLeg(path, 3, xs[3] == c2 ? strip2 : null, obstacles, stub, margin, clearCoversMargin);
    double row = ys[2];
    double cleared = obstacles.clearRow(rowIndex, xs[2], xs[3], stub);
    int skipMask = 0;
    if (cleared != row) {
      path.move(2, cleared);
      if (cut < Double.POSITIVE_INFINITY) {
        double x1Lo = Math.max(path.bounds[1][0], xs[1] - stub);
        double x1Hi = Math.min(path.bounds[1][1], xs[1] + stub);
        double x2Lo = Math.max(path.bounds[3][0], xs[3] - stub);
        double x2Hi = Math.min(path.bounds[3][1], xs[3] + stub);
        double minHoriz = (fromSide > 0 ? x1Lo - px : px - x1Hi)
            + (toSide > 0 ? x2Lo - qx : qx - x2Hi)
            + Math.max(0, Math.max(x1Lo - x2Hi, x2Lo - x1Hi));
        double vertNow = Math.abs(cleared - y1) + Math.abs(cleared - y2);
        if (minHoriz + vertNow + 4 * stub >= cut) {
          return false;
        }
      }
      leg1State = clearLeg(
          path, 1, xs[1] == c1 ? strip1 : null, obstacles, stub, margin, clearCoversMargin);
      leg3State = clearLeg(
          path, 3, xs[3] == c2 ? strip2 : null, obstacles, stub, margin, clearCoversMargin);
    } else if (obstacles.lastClearHit) {
      if (cut < HIT) {
        return false;
      }
    } else if (clearCoversMargin) {
      if (margin > 0
          && (row - obstacles.lastClearBefore < margin
              || obstacles.lastClearAfter - row < margin)) {
        if (cut < CRAMPED) {
          return false;
        }
      } else {
        skipMask |= (1 << 2);
      }
    }
    if ((leg1State == CLEAR_HIT || leg3State == CLEAR_HIT) && cut < HIT) {
      return false;
    }
    if ((leg1State == CLEAR_CLOSE || leg3State == CLEAR_CLOSE) && cut < CRAMPED) {
      return false;
    }
    if (leg1State == CLEAR_FREE) {
      skipMask |= (1 << 1);
    }
    if (leg3State == CLEAR_FREE) {
      skipMask |= (1 << 3);
    }
    if (xs[1] == c1 && initFirst1 < 0 && !initClose1
        || xs[1] == near1 && nearFirst1 < 0 && !nearClose1) {
      skipMask |= (1 << 0);
    }
    if (xs[3] == c2 && initFirst2 < 0 && !initClose2
        || xs[3] == near2 && nearFirst2 < 0 && !nearClose2) {
      skipMask |= (1 << 4);
    }
    return obstacles.priceBelow(path, style, cut, skipMask);
  }

  private static void apartInto(Path path, double near1, double near2, double lane) {
    double c1 = path.xs[1];
    double c2 = path.xs[3];
    double middle = (c1 + c2) / 2;
    double room = Math.min(lane, Math.abs(c2 - c1)) / 4;
    double side = Math.signum(c2 - c1);
    double a1 = near1;
    double b1 = middle - side * room;
    path.bounds[1][0] = Math.min(a1, b1);
    path.bounds[1][1] = Math.max(a1, b1);
    double a2 = near2;
    double b2 = middle + side * room;
    path.bounds[3][0] = Math.min(a2, b2);
    path.bounds[3][1] = Math.max(a2, b2);
  }

  private static final int CLEAR_UNKNOWN = 0;
  private static final int CLEAR_FREE = 1;
  private static final int CLEAR_CLOSE = 2;
  private static final int CLEAR_HIT = 3;

  /**
   * Moves a detour's leg within its bounds to keep {@code stub} from the nodes beside it where the
   * gap allows, or midway between them where it does not, never adding a node crossing. Returns
   * what the clearance query already proved about the final leg when it stayed put.
   */
  private static int clearLeg(
      Path path,
      int run,
      int[] strip,
      Obstacles obstacles,
      double stub,
      double margin,
      boolean clearCoversMargin) {
    double at = path.xs[run];
    double[] bound = path.bounds[run];
    double y0 = path.ys[run];
    double y1 = path.ys[run + 1];
    double cleared = strip != null
        ? obstacles.clearOnVerticalStrip(strip, at, y0, y1, stub)
        : obstacles.clear(true, at, y0, y1, stub);
    double target = Math.clamp(cleared, bound[0], bound[1]);
    if (target == at) {
      if (obstacles.lastClearHit) {
        return CLEAR_HIT;
      }
      if (clearCoversMargin && y0 != y1) {
        if (margin > 0
            && (at - obstacles.lastClearBefore < margin
                || obstacles.lastClearAfter - at < margin)) {
          return CLEAR_CLOSE;
        }
        return CLEAR_FREE;
      }
      return CLEAR_UNKNOWN;
    }
    // clear() only moves off 'at' when no node crosses the vertical leg at 'at', so its leg hits
    // before the move are 0; only the port stub needs counting.
    int port = run == 1 ? 0 : 5;
    double px = path.xs[port];
    double py = path.ys[port];
    int before = obstacles.count(px, py, at, py);
    int afterVert = obstacles.count(target, y0, target, y1);
    if (afterVert <= before && afterVert + obstacles.count(px, py, target, py) <= before) {
      path.move(run, target);
    }
    return CLEAR_UNKNOWN;
  }

  /** Overload for {@link #fitLeg}, which does not use the clearance status. */
  private static void clearLeg(Path path, int run, Obstacles obstacles, double stub) {
    clearLeg(path, run, null, obstacles, stub, 0, false);
  }

  /**
   * Places a detour's leg {@code run}: if it or its port run crosses or grazes a node, tries
   * {@code near} (as close to the port as its marker and bend allow), and if it still crosses a
   * node, moves it outwards past each node it crosses.
   */
  private static void placeLeg(
      Path path,
      int run,
      int side,
      double near,
      int initOutFirst,
      boolean initOutClose,
      int nearOutFirst,
      boolean nearOutClose,
      int[] hitStrip,
      Obstacles obstacles,
      EdgeStyle style) {
    int leg = hitStrip != null
        ? obstacles.firstOnVerticalStrip(hitStrip, path.ys[run], path.ys[run + 1])
        : obstacles.first(path.xs[run], path.ys[run], path.xs[run + 1], path.ys[run + 1]);
    int first = leg < 0 ? initOutFirst : initOutFirst < 0 ? leg : Math.min(leg, initOutFirst);
    if (first >= 0 || initOutClose) {
      double at = path.xs[run];
      path.move(run, near);
      if (nearOutFirst < 0
          && !nearOutClose
          && obstacles.first(path.xs[run], path.ys[run], path.xs[run + 1], path.ys[run + 1]) < 0) {
        return;
      }
      path.move(run, at);
    }
    for (int round = 0; first >= 0 && round <= obstacles.nodeCount; round++) {
      if (!past(path, run, side, first, obstacles, style)) {
        break;
      }
      first = crossed(path, run, obstacles);
    }
  }

  /**
   * Moves the vertical run {@code run} of a detour past node {@code first} on the port's side: a
   * stub beyond it, or where that crosses another node and half a lane does not, half a lane;
   * whether it moved.
   */
  private static boolean past(
      Path path, int run, int side, int first, Obstacles obstacles, EdgeStyle style) {
    Node node = obstacles.nodes.get(first);
    double edge = side > 0 ? node.x() + node.width() : node.x();
    double beyond = edge + side * style.stub();
    if (side * (beyond - path.xs[run]) <= 0) {
      return false; // not past it outwards
    }
    double at = path.xs[run];
    path.move(run, beyond);
    double close = edge + side * style.lane() / 2;
    if (crossed(path, run, obstacles) >= 0 && side * (close - at) > 0) {
      path.move(run, close);
      if (crossed(path, run, obstacles) >= 0) {
        path.move(run, beyond); // neither is free: on past the next node from there
      }
    }
    return true;
  }

  /** The first node that a detour's leg {@code run}, or the run from its port, crosses; -1. */
  private static int crossed(Path path, int run, Obstacles obstacles) {
    int port = run == 1 ? 0 : 5;
    int leg = obstacles.first(path.xs[run], path.ys[run], path.xs[run + 1], path.ys[run + 1]);
    int out = obstacles.first(path.xs[port], path.ys[port], path.xs[run], path.ys[port]);
    return leg < 0 ? out : out < 0 ? leg : Math.min(leg, out);
  }

  /**
   * Where the straight route {@code i} bumps out to, on a line that an earlier edge lies on: the
   * nearest depth, a lane at a time, below and then above, whose crossbar crosses no more nodes
   * than the line and lies on no other edge's horizontal run, and that keeps half a lane from the
   * nodes it passes where one does; the line itself where there is none.
   */
  private static Path bumped(
      Path[] paths,
      int i,
      int totalEdges,
      double[] reach,
      Obstacles obstacles,
      EdgeStyle style,
      Rerouter rerouter) {
    Path straight = paths[i];
    if (style.lane() <= 0) {
      return straight;
    }
    // Deep enough to pass every row of nodes and every other edge's line.
    double rows =
        obstacles.rowCount == 0 ? 0 : obstacles.rows[obstacles.rowCount - 1] - obstacles.rows[0];
    int deepest = totalEdges + 1 + (int) Math.ceil(rows / style.lane());
    Path fallback = null;
    for (int depth = 1; depth <= deepest; depth++) {
      Path chosen = null;
      for (int side : new int[] {1, -1}) {
        Path bump = bump(straight, side * depth, reach, obstacles, style);
        if (bump != null && bump.cost >= CRAMPED) {
          fitLeg(bump, 1, obstacles, style.stub());
          fitLeg(bump, 3, obstacles, style.stub());
          obstacles.price(bump, style);
        }
        boolean isTaken = bump != null
            && (rerouter != null
                ? rerouter.takenMoved(bump, paths, style.lane())
                : taken(bump, paths, style.lane()));
        if (bump != null && bump.hits <= straight.hits && !isTaken) {
          chosen = cheaper(chosen, bump);
        }
      }
      if (chosen != null) {
        if (chosen.cost - chosen.hits * HIT < CRAMPED) {
          return chosen; // clear of the nodes it passes, also along its legs
        }
        fallback = cheaper(fallback, chosen);
      }
    }
    return fallback != null ? fallback : straight;
  }

  /**
   * Moves a bump's leg that crosses a node as near its port as its bounds allow, where that crosses
   * none, and then into the gap between the nodes beside it.
   */
  private static void fitLeg(Path path, int run, Obstacles obstacles, double stub) {
    int port = run == 1 ? 0 : 5;
    double at = path.xs[run];
    double[] bounds = path.bounds[run];
    if (crossed(path, run, obstacles) >= 0) {
      boolean low = Math.abs(bounds[0] - path.xs[port]) < Math.abs(bounds[1] - path.xs[port]);
      path.move(run, bounds[low ? 0 : 1]);
      if (crossed(path, run, obstacles) >= 0) {
        path.move(run, at);
      }
    }
    clearLeg(path, run, obstacles, stub);
  }

  /** Whether a bump's crossbar lies within half a lane of another route's horizontal run. */
  private static boolean taken(Path bump, Path[] paths, double lane) {
    double y = bump.ys[2];
    double from = Math.min(bump.xs[2], bump.xs[3]);
    double to = Math.max(bump.xs[2], bump.xs[3]);
    double halfLane = lane / 2 - EPSILON;
    double toEps = to - EPSILON;
    double fromEps = from + EPSILON;
    for (Path path : paths) {
      if (path == null || path == bump) {
        continue;
      }
      double[] pxs = path.xs;
      double[] pys = path.ys;
      for (int run = 0; run + 1 < pxs.length; run += 2) { // the horizontal ones
        if (Math.abs(pys[run] - y) < halfLane) {
          double x0 = pxs[run];
          double x1 = pxs[run + 1];
          double lo = x0 <= x1 ? x0 : x1;
          double hi = x0 <= x1 ? x1 : x0;
          if (lo < toEps && hi > fromEps) {
            return true;
          }
        }
      }
    }
    return false;
  }

  /**
   * A straight route that bumps out by {@code count} lanes between its stubs, below where it is
   * positive and above where it is negative, as an edge on a line that others lie on already; or
   * null where the gap has no room for both markers and bends. Its legs stay on their halves of the
   * gap, so that spreading keeps them in order.
   */
  private static Path bump(
      Path straight, int count, double[] reach, Obstacles obstacles, EdgeStyle style) {
    double stub = style.stub();
    double px = straight.xs[0];
    double qx = straight.xs[1];
    double y = straight.ys[0];
    int side = straight.fromSide;
    double need1 = reach[0] + style.radius();
    double need2 = reach[1] + style.radius();
    double room = Math.abs(qx - px) - need1 - need2;
    if (room <= 0) {
      return null;
    }
    double leg1 = Math.max(stub, need1);
    double leg2 = Math.max(stub, need2);
    double c1 = px + side * Math.min(leg1, need1 + room / 3);
    double c2 = qx - side * Math.min(leg2, need2 + room / 3);
    double m = y + count * style.lane();
    Path path = new Path(
        side, straight.toSide, new double[] {px, c1, c1, c2, c2, qx}, new double[] {y, y, m, m, y, y
        });
    path.bounds(
        2,
        count > 0
            ? new double[] {y + style.lane(), Double.POSITIVE_INFINITY}
            : new double[] {Double.NEGATIVE_INFINITY, y - style.lane()});
    obstacles.price(path, style);
    apart(path, px + side * need1, qx - side * need2, style.lane());
    return path;
  }

  /**
   * Bounds the legs of a route with four bends between facing sides to their own sides of the
   * middle between them, with room between, so that spreading keeps them in order and apart: the
   * first from {@code near1}, the second up to {@code near2}.
   */
  private static void apart(Path path, double near1, double near2, double lane) {
    double c1 = path.xs[1];
    double c2 = path.xs[3];
    double middle = (c1 + c2) / 2;
    double room = Math.min(lane, Math.abs(c2 - c1)) / 4;
    double side = Math.signum(c2 - c1);
    path.bounds(1, ordered(near1, middle - side * room));
    path.bounds(3, ordered(near2, middle + side * room));
  }

  private static double[] ordered(double a, double b) {
    return new double[] {Math.min(a, b), Math.max(a, b)};
  }

  /** The one that costs less, the first where both cost as much. */
  private static Path cheaper(Path first, Path second) {
    if (second == null) {
      return first;
    }
    return first == null || second.cost < first.cost - EPSILON ? second : first;
  }

  /** Where a channel next to a stub that leaves {@code x} on {@code side} may lie. */
  private static double[] side(int side, double x, double stub) {
    return side > 0
        ? new double[] {x + stub, Double.POSITIVE_INFINITY}
        : new double[] {Double.NEGATIVE_INFINITY, x - stub};
  }

  /** A Z or C through a vertical channel at {@code x}. */
  private static Path channel(
      int fromSide,
      double px,
      double y1,
      int toSide,
      double qx,
      double y2,
      double x,
      double lo,
      double hi,
      Obstacles obstacles,
      EdgeStyle style) {
    Path path =
        new Path(fromSide, toSide, new double[] {px, x, x, qx}, new double[] {y1, y1, y2, y2});
    path.bounds(1, new double[] {lo, hi});
    obstacles.price(path, style);
    return path;
  }

  /**
   * A route while it is chosen and spread: its points and, for each run between two bends, where
   * that run may lie.
   */
  static final class Path {
    final int fromSide;
    final int toSide;
    final double[] xs;
    final double[] ys;
    final double[][] bounds;
    int hits;
    double cost;

    Path(int fromSide, int toSide, double[] xs, double[] ys) {
      this.fromSide = fromSide;
      this.toSide = toSide;
      this.xs = xs;
      this.ys = ys;
      this.bounds = new double[xs.length - 1][];
    }

    /** Whether it is a C: out of one side and back into the same side through one channel. */
    boolean sameSide() {
      return fromSide == toSide && xs.length == 4;
    }

    void bounds(int run, double[] bounds) {
      this.bounds[run] = bounds;
    }

    /** Whether a run is vertical: a route leaves its port horizontally and turns at each bend. */
    boolean vertical(int run) {
      return run % 2 == 1;
    }

    /** Where a run lies across its direction: its x when vertical, its y when horizontal. */
    double position(int run) {
      return vertical(run) ? xs[run] : ys[run];
    }

    void move(int run, double position) {
      if (vertical(run)) {
        xs[run] = position;
        xs[run + 1] = position;
      } else {
        ys[run] = position;
        ys[run + 1] = position;
      }
    }

    /** How far a run reaches along its direction: from, to. */
    double[] span(int run) {
      double[] along = vertical(run) ? ys : xs;
      return new double[] {
        Math.min(along[run], along[run + 1]), Math.max(along[run], along[run + 1])
      };
    }

    /**
     * Whether the run that meets this one at its end at {@code point} leaves towards lower
     * coordinates across this one: to the left of a vertical run, above a horizontal one.
     */
    boolean towardsLow(int run, int point) {
      int other = point == run ? point - 1 : point + 1;
      return vertical(run) ? xs[other] < xs[point] : ys[other] < ys[point];
    }

    Path copy() {
      Path copy = new Path(fromSide, toSide, xs.clone(), ys.clone());
      for (int i = 0; i < bounds.length; i++) {
        if (bounds[i] != null) {
          copy.bounds[i] = bounds[i].clone();
        }
      }
      copy.hits = hits;
      copy.cost = cost;
      return copy;
    }

    Route route() {
      List<Point> points = new ArrayList<>(xs.length);
      for (int i = 0; i < xs.length; i++) {
        points.add(new Point(xs[i], ys[i]));
      }
      return new Route(List.copyOf(points));
    }
  }

  /** How often the runs of two paths cross each other, not counting where they only touch. */
  static int crossings(Path a, Path b) {
    if (a == b) {
      return 0;
    }
    return crossVH(a, b) + crossVH(b, a);
  }

  /** Crossings of vertical runs of {@code v} with horizontal runs of {@code h}. */
  private static int crossVH(Path v, Path h) {
    int count = 0;
    double[] vxs = v.xs;
    double[] vys = v.ys;
    double[] hxs = h.xs;
    double[] hys = h.ys;
    for (int vi = 1; vi + 1 < vxs.length; vi += 2) {
      double x = vxs[vi];
      double y0 = vys[vi];
      double y1 = vys[vi + 1];
      double yLo = (y0 <= y1 ? y0 : y1) + EPSILON;
      double yHi = (y0 <= y1 ? y1 : y0) - EPSILON;
      if (yLo >= yHi) {
        continue;
      }
      for (int hi = 0; hi + 1 < hxs.length; hi += 2) {
        double y = hys[hi];
        if (y > yLo && y < yHi) {
          double x0 = hxs[hi];
          double x1 = hxs[hi + 1];
          double xLo = x0 <= x1 ? x0 : x1;
          double xHi = x0 <= x1 ? x1 : x0;
          if (x > xLo + EPSILON && x < xHi - EPSILON) {
            count++;
          }
        }
      }
    }
    return count;
  }

  /**
   * The nodes, filed by the cells of a grid about as large as a node, so that a run is checked
   * only against the nodes near it; and the rows a detour may take, above and below each node.
   */
  static final class Obstacles {
    // The cells a node or a run may cover before it is checked against everything instead.
    private static final int MOST = 64;
    // The most cells a dense 2D array may have before falling back to the open-addressed table.
    private static final int MAX_DENSE = 16_384;
    private static final int[] EMPTY = {};

    List<Node> nodes;
    final int nodeCount;
    final double[] nodeLeft;
    final double[] nodeTop;
    final double[] nodeRight;
    final double[] nodeBottom;
    final double[] rows; // each once, in order (valid up to rowCount)
    // How far clear() can move each row, up and down: a stub from the nearest node edges beyond it.
    final double[] rowLo;
    final double[] rowHi;
    int rowCount;
    private final double stub;
    // Index of the single moving node during a drag (-1 for full routing). Kept in large[] rather
    // than the spatial grid so the grid and static row strips stay unchanged across drag steps.
    private final int movedIndex;
    private final double[] baseRows;
    private final double[] baseRowLo;
    private final double[] baseRowHi;
    private final double[] staticTops;
    private final double[] staticBottoms;
    private int ins0 = -1;
    private int ins1 = -1;
    private final int[][] insStrips = new int[2][]; // the strips of the moved node's rows
    private boolean rowsValid;
    private double lastMovedY;
    private final double cell;
    private final double invCell;
    // Dense 2D grid when all filed nodes fit in MAX_DENSE cells; null when using the hash table.
    private final int[][] dense;
    private final int minCx;
    private final int maxCx;
    private final int minCy;
    private final int maxCy;
    private final int gridW;
    // The nodes in each cell, in an open-addressed table by the cell's key, so that a lookup
    // boxes nothing: an empty slot has no nodes. Only allocated when dense == null.
    private final long[] keys;
    private final int[][] cells;
    private final int count; // of the cells with nodes
    private final int[] large;
    private final int[] seen; // the visit that last saw each node
    private int visit;
    private final int[][] rowStrips; // lazily built horizontal node strips for baseRows[i]
    private final byte[] rowStripSeen; // builds rowStrips[i] on 2nd clear of base row i
    private int[] stripBuf = new int[32];
    boolean lastClearHit;
    double lastClearBefore;
    double lastClearAfter;

    Obstacles(List<Node> nodes, double stub) {
      this(nodes, stub, -1);
    }

    Obstacles(List<Node> nodes, double stub, int movedIndex) {
      this.nodes = nodes;
      this.stub = stub;
      this.movedIndex = movedIndex;
      int n = nodes.size();
      this.nodeCount = n;
      nodeLeft = new double[n];
      nodeTop = new double[n];
      nodeRight = new double[n];
      nodeBottom = new double[n];
      int staticCount = movedIndex >= 0 ? n - 1 : n;
      double[] rawRows = new double[staticCount * 2];
      double[] tops = new double[staticCount];
      double[] bottoms = new double[staticCount];
      double size = 0;
      int si = 0;
      for (int i = 0; i < n; i++) {
        Node node = nodes.get(i);
        double x = node.x();
        double y = node.y();
        double w = node.width();
        double h = node.height();
        nodeLeft[i] = x;
        nodeTop[i] = y;
        nodeRight[i] = x + w;
        nodeBottom[i] = y + h;
        size += Math.max(w, h);
        if (i != movedIndex) {
          tops[si] = y;
          bottoms[si] = y + h;
          rawRows[si * 2] = y - stub;
          rawRows[si * 2 + 1] = y + h + stub;
          si++;
        }
      }
      Arrays.sort(rawRows);
      int unique = 0;
      for (int i = 0; i < rawRows.length; i++) {
        if (unique == 0 || Double.compare(rawRows[i], rawRows[unique - 1]) != 0) {
          rawRows[unique++] = rawRows[i];
        }
      }
      baseRows = unique == rawRows.length ? rawRows : Arrays.copyOf(rawRows, unique);
      Arrays.sort(tops);
      Arrays.sort(bottoms);
      staticTops = movedIndex >= 0 ? tops : null;
      staticBottoms = movedIndex >= 0 ? bottoms : null;
      baseRowLo = new double[baseRows.length];
      baseRowHi = new double[baseRows.length];
      rowStrips = new int[baseRows.length][];
      rowStripSeen = new byte[baseRows.length];
      int t = 0;
      int b = 0;
      for (int i = 0; i < baseRows.length; i++) {
        double y = baseRows[i];
        while (t < tops.length && tops[t] < y) {
          t++;
        }
        while (b < bottoms.length && bottoms[b] <= y) {
          b++;
        }
        baseRowLo[i] = t < tops.length ? Math.min(y, tops[t] - stub) : y;
        baseRowHi[i] = b > 0 ? Math.max(y, bottoms[b - 1] + stub) : y;
      }
      if (movedIndex >= 0) {
        rows = new double[baseRows.length + 2];
        rowLo = new double[baseRows.length + 2];
        rowHi = new double[baseRows.length + 2];
        rowCount = 0;
      } else {
        rows = baseRows;
        rowLo = baseRowLo;
        rowHi = baseRowHi;
        rowCount = baseRows.length;
      }
      cell = Math.max(1, n == 0 ? 1 : size / n);
      invCell = 1.0 / cell;
      seen = new int[n];

      int[] cx0 = new int[n];
      int[] cx1 = new int[n];
      int[] cy0 = new int[n];
      int[] cy1 = new int[n];
      boolean[] isLarge = new boolean[n];
      int largeCount = 0;
      int loX = Integer.MAX_VALUE;
      int hiX = Integer.MIN_VALUE;
      int loY = Integer.MAX_VALUE;
      int hiY = Integer.MIN_VALUE;
      for (int i = 0; i < n; i++) {
        if (i == movedIndex) {
          isLarge[i] = true;
          largeCount++;
          continue;
        }
        double left = cell(nodeLeft[i]);
        double right = cell(nodeRight[i]);
        double top = cell(nodeTop[i]);
        double bottom = cell(nodeBottom[i]);
        if (!filed(left, right, top, bottom, MOST)) {
          isLarge[i] = true;
          largeCount++;
          continue;
        }
        int lx = (int) left;
        int rx = (int) right;
        int ty = (int) top;
        int by = (int) bottom;
        cx0[i] = lx;
        cx1[i] = rx;
        cy0[i] = ty;
        cy1[i] = by;
        if (lx < loX) loX = lx;
        if (rx > hiX) hiX = rx;
        if (ty < loY) loY = ty;
        if (by > hiY) hiY = by;
      }
      if (largeCount == 0) {
        large = EMPTY;
      } else {
        large = new int[largeCount];
        int k = 0;
        for (int i = 0; i < n; i++) {
          if (isLarge[i]) {
            large[k++] = i;
          }
        }
      }
      if (loX > hiX) {
        minCx = 0;
        maxCx = -1;
        minCy = 0;
        maxCy = -1;
        gridW = 0;
        dense = new int[0][];
        keys = null;
        cells = null;
        count = 0;
        return;
      }
      long spanW = (long) hiX - loX + 1;
      long spanH = (long) hiY - loY + 1;
      if (spanW * spanH <= MAX_DENSE) {
        minCx = loX;
        maxCx = hiX;
        minCy = loY;
        maxCy = hiY;
        gridW = (int) spanW;
        int totalCells = (int) (spanW * spanH);
        int[] counts = new int[totalCells];
        int occupied = 0;
        for (int i = 0; i < n; i++) {
          if (isLarge[i]) {
            continue;
          }
          for (int cy = cy0[i]; cy <= cy1[i]; cy++) {
            int rowOff = (cy - minCy) * gridW - minCx;
            for (int cx = cx0[i]; cx <= cx1[i]; cx++) {
              if (counts[rowOff + cx]++ == 0) {
                occupied++;
              }
            }
          }
        }
        dense = new int[totalCells][];
        for (int idx = 0; idx < totalCells; idx++) {
          if (counts[idx] > 0) {
            dense[idx] = new int[counts[idx]];
            counts[idx] = 0;
          }
        }
        for (int i = 0; i < n; i++) {
          if (isLarge[i]) {
            continue;
          }
          for (int cy = cy0[i]; cy <= cy1[i]; cy++) {
            int rowOff = (cy - minCy) * gridW - minCx;
            for (int cx = cx0[i]; cx <= cx1[i]; cx++) {
              int idx = rowOff + cx;
              dense[idx][counts[idx]++] = i;
            }
          }
        }
        keys = null;
        cells = null;
        count = occupied;
      } else {
        minCx = 0;
        maxCx = -1;
        minCy = 0;
        maxCy = -1;
        gridW = 0;
        dense = null;
        Map<Long, List<Integer>> filed = new HashMap<>();
        for (int i = 0; i < n; i++) {
          if (isLarge[i]) {
            continue;
          }
          for (long x = cx0[i]; x <= cx1[i]; x++) {
            for (long y = cy0[i]; y <= cy1[i]; y++) {
              filed.computeIfAbsent(key(x, y), k -> new ArrayList<>()).add(i);
            }
          }
        }
        int capacity =
            Integer.highestOneBit(Math.max(1, filed.size()) * 2) * 2; // at most half full
        count = filed.size();
        keys = new long[capacity];
        cells = new int[capacity][];
        for (Map.Entry<Long, List<Integer>> entry : filed.entrySet()) {
          int slot = slot(entry.getKey());
          while (cells[slot] != null) {
            slot = (slot + 1) & (capacity - 1);
          }
          keys[slot] = entry.getKey();
          List<Integer> list = entry.getValue();
          int[] arr = new int[list.size()];
          for (int k = 0; k < arr.length; k++) {
            arr[k] = list.get(k);
          }
          cells[slot] = arr;
        }
      }
    }

    private int[] found = new int[16];

    /** Updates the single moving node's coordinates and refreshes {@link #rows} in place. */
    void updateMoved(List<Node> currentNodes, Node movedNode) {
      this.nodes = currentNodes;
      double x = movedNode.x();
      double y = movedNode.y();
      double w = movedNode.width();
      double h = movedNode.height();
      nodeLeft[movedIndex] = x;
      nodeTop[movedIndex] = y;
      nodeRight[movedIndex] = x + w;
      nodeBottom[movedIndex] = y + h;
      if (rowsValid && Double.compare(y, lastMovedY) == 0) {
        return;
      }
      rowsValid = true;
      lastMovedY = y;
      double mTop = y;
      double mBottom = y + h;
      double r0 = mTop - stub;
      double r1 = mBottom + stub;
      double rA = Double.compare(r0, r1) <= 0 ? r0 : r1;
      double rB = Double.compare(r0, r1) <= 0 ? r1 : r0;
      int baseLen = baseRows.length;
      int p0 = lowerBoundCompare(baseRows, baseLen, rA);
      boolean add0 = p0 == baseLen || Double.compare(baseRows[p0], rA) != 0;
      int p1 = lowerBoundCompare(baseRows, baseLen, rB);
      boolean add1 =
          Double.compare(rA, rB) != 0 && (p1 == baseLen || Double.compare(baseRows[p1], rB) != 0);
      ins0 = add0 ? p0 : -1;
      ins1 = add1 ? p1 + (add0 ? 1 : 0) : -1;
      int out = 0;
      if (p0 > 0) {
        System.arraycopy(baseRows, 0, rows, 0, p0);
        System.arraycopy(baseRowLo, 0, rowLo, 0, p0);
        System.arraycopy(baseRowHi, 0, rowHi, 0, p0);
        out = p0;
      }
      if (add0) {
        insertMovedRow(out++, rA);
      }
      int mid = p1 - p0;
      if (mid > 0) {
        System.arraycopy(baseRows, p0, rows, out, mid);
        System.arraycopy(baseRowLo, p0, rowLo, out, mid);
        System.arraycopy(baseRowHi, p0, rowHi, out, mid);
        out += mid;
      }
      if (add1) {
        insertMovedRow(out++, rB);
      }
      int tail = baseLen - p1;
      if (tail > 0) {
        System.arraycopy(baseRows, p1, rows, out, tail);
        System.arraycopy(baseRowLo, p1, rowLo, out, tail);
        System.arraycopy(baseRowHi, p1, rowHi, out, tail);
        out += tail;
      }
      rowCount = out;
      insStrips[0] = null;
      insStrips[1] = null;
      double topRow = mTop - stub;
      for (int i = lowerBound(rows, rowCount, topRow); i < rowCount && rows[i] <= mTop; i++) {
        if (topRow < rowLo[i]) {
          rowLo[i] = topRow;
        }
      }
      double bottomRow = mBottom + stub;
      for (int i = lowerBound(rows, rowCount, mBottom); i < rowCount && rows[i] < bottomRow; i++) {
        if (bottomRow > rowHi[i]) {
          rowHi[i] = bottomRow;
        }
      }
    }

    private void insertMovedRow(int out, double y) {
      rows[out] = y;
      int t = lowerBound(staticTops, staticTops.length, y);
      int b = upperBound(staticBottoms, staticBottoms.length, y);
      rowLo[out] = t < staticTops.length ? Math.min(y, staticTops[t] - stub) : y;
      rowHi[out] = b > 0 ? Math.max(y, staticBottoms[b - 1] + stub) : y;
    }

    private int baseRowIndex(int rowIndex) {
      int base = rowIndex;
      if (ins0 >= 0) {
        if (rowIndex == ins0) {
          return -1;
        }
        if (rowIndex > ins0) {
          base--;
        }
      }
      if (ins1 >= 0) {
        if (rowIndex == ins1) {
          return -1;
        }
        if (rowIndex > ins1) {
          base--;
        }
      }
      return base;
    }

    private int nextVisit() {
      int v = ++visit;
      if (v == 0) {
        Arrays.fill(seen, 0);
        v = ++visit;
      }
      return v;
    }

    private boolean crossesNode(double minX, double maxX, double minY, double maxY, int i) {
      return maxX > nodeLeft[i] && minX < nodeRight[i] && maxY > nodeTop[i] && minY < nodeBottom[i];
    }

    private boolean besideNode(
        double minX, double maxX, double minY, double maxY, double across, double along, int i) {
      return maxX > nodeLeft[i] - across
          && minX < nodeRight[i] + across
          && maxY > nodeTop[i] - along
          && minY < nodeBottom[i] + along;
    }

    private static final int[] DETOUR_RUN_ORDER = {2, 1, 3, 0, 4};

    /**
     * Counts the nodes a path crosses and prices it: by those, then by whether it passes closer
     * than half a lane to a node, then by length and bends.
     */
    void price(Path path, EdgeStyle style) {
      priceBelow(path, style, Double.POSITIVE_INFINITY, 0);
    }

    /**
     * Prices {@code path} if its cost can stay below {@code limit}; stops early and returns false
     * as soon as the lower bound reaches {@code limit}. Bits set in {@code skipMask} denote runs
     * already proven to cross no node and pass no closer than half a lane to any.
     */
    boolean priceBelow(Path path, EdgeStyle style, double limit, int skipMask) {
      double[] xs = path.xs;
      double[] ys = path.ys;
      int runs = xs.length - 1;
      double length = 0;
      for (int r = 0; r < runs; r++) {
        length += Math.abs(xs[r + 1] - xs[r]) + Math.abs(ys[r + 1] - ys[r]);
      }
      double base = length + (xs.length - 2) * style.stub();
      if (base >= limit) {
        return false;
      }
      int hits = 0;
      boolean close = false;
      double margin = style.lane() / 2;
      int[] order = runs == 5 ? DETOUR_RUN_ORDER : null;
      for (int step = 0; step < runs; step++) {
        int r = order != null ? order[step] : step;
        if ((skipMask & (1 << r)) != 0) {
          continue;
        }
        double minX = Math.min(xs[r], xs[r + 1]);
        double maxX = Math.max(xs[r], xs[r + 1]);
        double minY = Math.min(ys[r], ys[r + 1]);
        double maxY = Math.max(ys[r], ys[r + 1]);
        boolean horiz = ys[r] == ys[r + 1];
        double across = horiz ? 0 : margin;
        double along = horiz ? margin : 0;
        int n = candidates(
            cell(minX - margin), cell(maxX + margin), cell(minY - margin), cell(maxY + margin));
        for (int k = 0; k < n; k++) {
          int i = found[k];
          if (crossesNode(minX, maxX, minY, maxY, i)) {
            hits++;
            if (hits * HIT + (close ? CRAMPED : 0) + base >= limit) {
              return false;
            }
          } else if (!close && margin > 0 && besideNode(minX, maxX, minY, maxY, across, along, i)) {
            close = true;
            if (hits * HIT + CRAMPED + base >= limit) {
              return false;
            }
          }
        }
      }
      path.hits = hits;
      path.cost = hits * HIT + (close ? CRAMPED : 0) + base;
      return true;
    }

    /**
     * Whether the run from one point to the other passes closer than {@code margin} beside a node
     * without crossing it.
     */
    boolean close(double x1, double y1, double x2, double y2, double margin) {
      if (margin <= 0) {
        return false;
      }
      double minX = Math.min(x1, x2);
      double maxX = Math.max(x1, x2);
      double minY = Math.min(y1, y2);
      double maxY = Math.max(y1, y2);
      boolean horiz = y1 == y2;
      double across = horiz ? 0 : margin;
      double along = horiz ? margin : 0;
      int n = candidates(
          cell(minX - margin), cell(maxX + margin), cell(minY - margin), cell(maxY + margin));
      for (int k = 0; k < n; k++) {
        int i = found[k];
        if (!crossesNode(minX, maxX, minY, maxY, i)
            && besideNode(minX, maxX, minY, maxY, across, along, i)) {
          return true;
        }
      }
      return false;
    }

    /**
     * Where a vertical or horizontal run at {@code at}, reaching from {@code from} to {@code to}
     * along it, keeps a stub from the nodes beside it where they leave room, or lies midway
     * between them where they do not; {@code at} where it crosses a node.
     */
    double clear(boolean vertical, double at, double from, double to, double stub) {
      lastClearHit = false;
      double lo = Math.min(from, to);
      double hi = Math.max(from, to);
      double[] alongLo = vertical ? nodeTop : nodeLeft;
      double[] alongHi = vertical ? nodeBottom : nodeRight;
      double[] acrossLo = vertical ? nodeLeft : nodeTop;
      double[] acrossHi = vertical ? nodeRight : nodeBottom;
      double before = Double.NEGATIVE_INFINITY;
      double after = Double.POSITIVE_INFINITY;
      int n = candidates(
          cell(vertical ? at - 2 * stub : lo),
          cell(vertical ? at + 2 * stub : hi),
          cell(vertical ? lo : at - 2 * stub),
          cell(vertical ? hi : at + 2 * stub));
      for (int k = 0; k < n; k++) {
        int i = found[k];
        if (hi <= alongLo[i] || lo >= alongHi[i]) {
          continue;
        }
        double ac = acrossLo[i];
        double acEnd = acrossHi[i];
        if (at > ac && at < acEnd) {
          lastClearHit = true;
          return at;
        }
        if (acEnd <= at) {
          if (acEnd > before) before = acEnd;
        } else {
          if (ac < after) after = ac;
        }
      }
      lastClearBefore = before;
      lastClearAfter = after;
      return clearBetween(at, before, after, stub);
    }

    /**
     * All node indices (sorted ascending) whose horizontal span overlaps {@code [at - 2*stub, at +
     * 2*stub]}, for repeated vertical queries along a fixed leg x-coordinate.
     */
    int[] verticalStrip(double at, double stub) {
      double loX = at - 2 * stub;
      double hiX = at + 2 * stub;
      int n = 0;
      if (dense != null) {
        double dLeft = cell(loX);
        double dRight = cell(hiX);
        if (filed(dLeft, dRight, minCy, maxCy, Math.max(MOST, count))) {
          for (int i : large) {
            if (nodeRight[i] > loX && nodeLeft[i] < hiX) {
              if (n == stripBuf.length) stripBuf = Arrays.copyOf(stripBuf, n * 2);
              stripBuf[n++] = i;
            }
          }
          int cx0 = (int) Math.max((long) dLeft, minCx);
          int cx1 = (int) Math.min((long) dRight, maxCx);
          if (cx0 <= cx1 && minCy <= maxCy) {
            int v = nextVisit();
            for (int cy = minCy; cy <= maxCy; cy++) {
              int rowOff = (cy - minCy) * gridW - minCx;
              for (int cx = cx0; cx <= cx1; cx++) {
                int[] in = dense[rowOff + cx];
                if (in == null) continue;
                for (int i : in) {
                  if (seen[i] != v) {
                    seen[i] = v;
                    if (nodeRight[i] > loX && nodeLeft[i] < hiX) {
                      if (n == stripBuf.length) stripBuf = Arrays.copyOf(stripBuf, n * 2);
                      stripBuf[n++] = i;
                    }
                  }
                }
              }
            }
          }
          if (n == 0) return EMPTY;
          int[] result = Arrays.copyOf(stripBuf, n);
          Arrays.sort(result);
          return result;
        }
      }
      for (int i = 0; i < nodeCount; i++) {
        if (nodeRight[i] > loX && nodeLeft[i] < hiX) {
          if (n == stripBuf.length) stripBuf = Arrays.copyOf(stripBuf, n * 2);
          stripBuf[n++] = i;
        }
      }
      return n == 0 ? EMPTY : Arrays.copyOf(stripBuf, n);
    }

    /** Subset of a sorted vertical strip whose horizontal span strictly contains {@code at}. */
    int[] verticalHitStrip(int[] strip, double at) {
      int n = 0;
      for (int i : strip) {
        if (at > nodeLeft[i] && at < nodeRight[i]) {
          if (n == stripBuf.length) stripBuf = Arrays.copyOf(stripBuf, n * 2);
          stripBuf[n++] = i;
        }
      }
      return n == 0 ? EMPTY : Arrays.copyOf(stripBuf, n);
    }

    /** First node in a sorted vertical hit strip whose vertical span overlaps {@code [y0, y1]}. */
    int firstOnVerticalStrip(int[] hitStrip, double y0, double y1) {
      double minY = y0 <= y1 ? y0 : y1;
      double maxY = y0 <= y1 ? y1 : y0;
      for (int i : hitStrip) {
        if (maxY > nodeTop[i] && minY < nodeBottom[i]) {
          return i;
        }
      }
      return -1;
    }

    /** Same as {@link #clear(boolean, double, double, double, double)} for a vertical strip. */
    double clearOnVerticalStrip(int[] strip, double at, double y0, double y1, double stub) {
      lastClearHit = false;
      double lo = y0 <= y1 ? y0 : y1;
      double hi = y0 <= y1 ? y1 : y0;
      double before = Double.NEGATIVE_INFINITY;
      double after = Double.POSITIVE_INFINITY;
      for (int i : strip) {
        if (hi <= nodeTop[i] || lo >= nodeBottom[i]) {
          continue;
        }
        double ac = nodeLeft[i];
        double acEnd = nodeRight[i];
        if (at > ac && at < acEnd) {
          lastClearHit = true;
          return at;
        }
        if (acEnd <= at) {
          if (acEnd > before) before = acEnd;
        } else {
          if (ac < after) after = ac;
        }
      }
      lastClearBefore = before;
      lastClearAfter = after;
      return clearBetween(at, before, after, stub);
    }

    /**
     * Same as {@link #clear(boolean, double, double, double, double)} for {@code rows[rowIndex]},
     * lazily caching the horizontal strip of nodes near that row on repeated queries.
     */
    double clearRow(int rowIndex, double from, double to, double stub) {
      double at = rows[rowIndex];
      int baseIdx = movedIndex >= 0 ? baseRowIndex(rowIndex) : rowIndex;
      int[] strip;
      if (baseIdx < 0) {
        int slot = rowIndex == ins0 ? 0 : 1;
        strip = insStrips[slot];
        if (strip == null) {
          strip = buildRowStrip(at, stub);
          insStrips[slot] = strip;
        }
      } else {
        strip = rowStrips[baseIdx];
      }
      if (strip == null) {
        if (rowStripSeen[baseIdx] == 0) {
          rowStripSeen[baseIdx] = 1;
          return clear(false, at, from, to, stub);
        }
        strip = buildRowStrip(at, stub);
        rowStrips[baseIdx] = strip;
      }
      lastClearHit = false;
      double lo = from <= to ? from : to;
      double hi = from <= to ? to : from;
      double before = Double.NEGATIVE_INFINITY;
      double after = Double.POSITIVE_INFINITY;
      for (int i : strip) {
        if (hi <= nodeLeft[i] || lo >= nodeRight[i]) {
          continue;
        }
        double ac = nodeTop[i];
        double acEnd = nodeBottom[i];
        if (at > ac && at < acEnd) {
          lastClearHit = true;
          return at;
        }
        if (acEnd <= at) {
          if (acEnd > before) before = acEnd;
        } else {
          if (ac < after) after = ac;
        }
      }
      if (movedIndex >= 0) {
        int i = movedIndex;
        // As if in the strip: only where it lies within two stubs of the row.
        if (hi > nodeLeft[i]
            && lo < nodeRight[i]
            && nodeBottom[i] > at - 2 * stub
            && nodeTop[i] < at + 2 * stub) {
          double ac = nodeTop[i];
          double acEnd = nodeBottom[i];
          if (at > ac && at < acEnd) {
            lastClearHit = true;
            return at;
          }
          if (acEnd <= at) {
            if (acEnd > before) before = acEnd;
          } else {
            if (ac < after) after = ac;
          }
        }
      }
      lastClearBefore = before;
      lastClearAfter = after;
      return clearBetween(at, before, after, stub);
    }

    private static double clearBetween(double at, double before, double after, double stub) {
      double lo = before + stub;
      double hi = after - stub;
      // Math.max: lo = 0.0 and hi = -0.0 pass the check but make Math.clamp throw.
      return lo <= hi ? Math.clamp(at, lo, Math.max(lo, hi)) : (before + after) / 2;
    }

    private int[] buildRowStrip(double at, double stub) {
      double loY = at - 2 * stub;
      double hiY = at + 2 * stub;
      int n = 0;
      if (dense != null) {
        double dTop = cell(loY);
        double dBottom = cell(hiY);
        if (filed(minCx, maxCx, dTop, dBottom, Math.max(MOST, count))) {
          for (int i : large) {
            if (i != movedIndex && nodeBottom[i] > loY && nodeTop[i] < hiY) {
              if (n == stripBuf.length) stripBuf = Arrays.copyOf(stripBuf, n * 2);
              stripBuf[n++] = i;
            }
          }
          int cy0 = (int) Math.max((long) dTop, minCy);
          int cy1 = (int) Math.min((long) dBottom, maxCy);
          if (cy0 <= cy1 && minCx <= maxCx) {
            int v = nextVisit();
            for (int cy = cy0; cy <= cy1; cy++) {
              int rowOff = (cy - minCy) * gridW - minCx;
              for (int cx = minCx; cx <= maxCx; cx++) {
                int[] in = dense[rowOff + cx];
                if (in == null) continue;
                for (int i : in) {
                  if (seen[i] != v) {
                    seen[i] = v;
                    if (nodeBottom[i] > loY && nodeTop[i] < hiY) {
                      if (n == stripBuf.length) stripBuf = Arrays.copyOf(stripBuf, n * 2);
                      stripBuf[n++] = i;
                    }
                  }
                }
              }
            }
          }
          return n == 0 ? EMPTY : Arrays.copyOf(stripBuf, n);
        }
      }
      for (int i = 0; i < nodeCount; i++) {
        if (i != movedIndex && nodeBottom[i] > loY && nodeTop[i] < hiY) {
          if (n == stripBuf.length) stripBuf = Arrays.copyOf(stripBuf, n * 2);
          stripBuf[n++] = i;
        }
      }
      return n == 0 ? EMPTY : Arrays.copyOf(stripBuf, n);
    }

    /** How many nodes the run from one point to the other crosses. */
    int count(double x1, double y1, double x2, double y2) {
      double minX = Math.min(x1, x2);
      double maxX = Math.max(x1, x2);
      double minY = Math.min(y1, y2);
      double maxY = Math.max(y1, y2);
      int n = candidates(cell(minX), cell(maxX), cell(minY), cell(maxY));
      int hits = 0;
      for (int k = 0; k < n; k++) {
        if (crossesNode(minX, maxX, minY, maxY, found[k])) {
          hits++;
        }
      }
      return hits;
    }

    /** The index of the first node, in the nodes' order, that the run crosses; -1 for none. */
    int first(double x1, double y1, double x2, double y2) {
      double minX = Math.min(x1, x2);
      double maxX = Math.max(x1, x2);
      double minY = Math.min(y1, y2);
      double maxY = Math.max(y1, y2);
      int n = candidates(cell(minX), cell(maxX), cell(minY), cell(maxY));
      int first = -1;
      for (int k = 0; k < n; k++) {
        int i = found[k];
        if ((first < 0 || i < first) && crossesNode(minX, maxX, minY, maxY, i)) {
          first = i;
        }
      }
      return first;
    }

    /**
     * Collects into {@link #found}, once each, the nodes that may lie in the cells from {@code
     * left} to {@code right} and {@code top} to {@code bottom}, and returns how many: every node
     * where those cells are too many to look up one by one.
     */
    private int candidates(double left, double right, double top, double bottom) {
      if (!filed(left, right, top, bottom, Math.max(MOST, count))) {
        if (found.length < nodeCount) {
          found = new int[nodeCount];
        }
        for (int i = 0; i < nodeCount; i++) {
          found[i] = i;
        }
        return nodeCount;
      }
      int n = 0;
      for (int i : large) {
        n = found(n, i);
      }
      int v = nextVisit();
      if (dense != null) {
        int cx0 = (int) Math.max((long) left, minCx);
        int cx1 = (int) Math.min((long) right, maxCx);
        int cy0 = (int) Math.max((long) top, minCy);
        int cy1 = (int) Math.min((long) bottom, maxCy);
        for (int cy = cy0; cy <= cy1; cy++) {
          int rowOff = (cy - minCy) * gridW - minCx;
          for (int cx = cx0; cx <= cx1; cx++) {
            n = found(n, dense[rowOff + cx], v);
          }
        }
        return n;
      }
      for (long x = (long) left; x <= (long) right; x++) {
        for (long y = (long) top; y <= (long) bottom; y++) {
          n = found(n, cell(key(x, y)), v);
        }
      }
      return n;
    }

    private int found(int n, int[] in, int visit) {
      if (in != null) {
        for (int i : in) {
          if (seen[i] != visit) {
            seen[i] = visit;
            n = found(n, i);
          }
        }
      }
      return n;
    }

    private int found(int n, int i) {
      if (n == found.length) {
        found = Arrays.copyOf(found, n * 2);
      }
      found[n] = i;
      return n + 1;
    }

    /** The nodes in the cell with this key; null for none. */
    private int[] cell(long key) {
      int slot = slot(key);
      while (cells[slot] != null && keys[slot] != key) {
        slot = (slot + 1) & (cells.length - 1);
      }
      return cells[slot];
    }

    private int slot(long key) {
      return (int) (key ^ (key >>> 32)) & (cells.length - 1);
    }

    /** The index of the cell a coordinate lies in, as a whole number. */
    private double cell(double coordinate) {
      return Math.floor(coordinate * invCell);
    }

    /**
     * Whether the cells from {@code left} to {@code right} and {@code top} to {@code bottom}
     * are at most {@code most} and lie where a cell's key can tell them apart.
     */
    private static boolean filed(double left, double right, double top, double bottom, int most) {
      return Math.max(Math.abs(left), Math.abs(right)) < 1 << 30
          && Math.max(Math.abs(top), Math.abs(bottom)) < 1 << 30
          && (right - left + 1) * (bottom - top + 1) <= most;
    }

    private static long key(long x, long y) {
      // Multiply by an odd constant (a bijection on long) so that slot() spreads x and y across
      // the table instead of collapsing them to x ^ y.
      return ((x << 32) ^ (y & 0xFFFFFFFFL)) * 0x9E3779B97F4A7C15L;
    }
  }

  /**
   * The end markers of routed edges, sorted by their left edge so a run checks only the markers
   * whose horizontal reach overlaps it. An optional read-only {@code base} holds the kept markers
   * during a drag so each drag step only indexes the markers of the moved edges.
   */
  private static final class Markers {
    static final Markers EMPTY = new Markers(
        null,
        0,
        0,
        new double[0],
        new double[0],
        new double[0],
        new double[0],
        new double[0],
        new int[0],
        new int[0]);

    private final Markers base;
    final double maxReach;
    final int count;
    final double[] left;
    final double[] right;
    final double[] top;
    final double[] bottom;
    final double[] endX;
    final int[] side;
    final int[] owner; // edge index, or -1 where several edges share the exact same marker box
    // The markers by their top, so that a horizontal run checks only those in its row.
    private final int[] byTop;
    private final double[] tops;
    private final double height; // the same for every marker

    private Markers(
        Markers base,
        double maxReach,
        int count,
        double[] left,
        double[] right,
        double[] top,
        double[] bottom,
        double[] endX,
        int[] side,
        int[] owner) {
      this.base = base;
      this.maxReach = maxReach;
      this.count = count;
      this.left = left;
      this.right = right;
      this.top = top;
      this.bottom = bottom;
      this.endX = endX;
      this.side = side;
      this.owner = owner;
      byTop = sortedOrder(top, count);
      tops = new double[count];
      for (int i = 0; i < count; i++) {
        tops[i] = top[byTop[i]];
      }
      height = count == 0 ? 0 : bottom[0] - top[0];
    }

    boolean isEmpty() {
      return count == 0 && (base == null || base.isEmpty());
    }

    static Markers of(Path[] paths, List<Edge> edges, EdgeStyle style) {
      if (style.marker() <= 0) {
        return EMPTY;
      }
      Builder builder = new Builder(paths.length, style);
      for (int i = 0; i < paths.length; i++) {
        Path path = paths[i];
        if (path != null) {
          Edge edge = edges.get(i);
          int last = path.xs.length - 1;
          builder.add(edge.fromMarker(), path.xs[0], path.ys[0], path.fromSide, i);
          builder.add(edge.toMarker(), path.xs[last], path.ys[last], path.toSide, i);
        }
      }
      return builder.build(null);
    }

    static Markers forKept(
        Route[] keptRoutes, List<Edge> edges, int[] movedEdges, EdgeStyle style) {
      if (style.marker() <= 0) {
        return EMPTY;
      }
      int m = movedEdges.length;
      Builder builder = new Builder(Math.max(16, edges.size() - m), style);
      int mp = 0;
      for (int i = 0; i < edges.size(); i++) {
        if (mp < m && movedEdges[mp] == i) {
          mp++;
          continue;
        }
        Route route = keptRoutes[i];
        if (route == null) {
          continue;
        }
        List<Point> points = route.points();
        int n = points.size();
        if (n < 2) {
          continue;
        }
        Edge edge = edges.get(i);
        int fromSide = points.get(1).x() < points.get(0).x() ? -1 : 1;
        int toSide = points.get(n - 2).x() < points.get(n - 1).x() ? -1 : 1;
        builder.add(edge.fromMarker(), points.get(0).x(), points.get(0).y(), fromSide, i);
        builder.add(edge.toMarker(), points.get(n - 1).x(), points.get(n - 1).y(), toSide, i);
      }
      return builder.build(null);
    }

    static Markers withMoved(
        Markers kept, Path[] movedPaths, int[] movedEdges, List<Edge> edges, EdgeStyle style) {
      if (style.marker() <= 0) {
        return kept;
      }
      Builder builder = new Builder(Math.max(4, movedPaths.length * 2), style);
      for (int k = 0; k < movedPaths.length; k++) {
        Path path = movedPaths[k];
        if (path != null) {
          int edgeIndex = movedEdges[k];
          Edge edge = edges.get(edgeIndex);
          int last = path.xs.length - 1;
          builder.add(edge.fromMarker(), path.xs[0], path.ys[0], path.fromSide, edgeIndex);
          builder.add(edge.toMarker(), path.xs[last], path.ys[last], path.toSide, edgeIndex);
        }
      }
      return builder.build(kept.isEmpty() ? null : kept);
    }

    private boolean isForeign(int k, int edgeIndex, Path path, int run, int runs) {
      // Not the edge's own, nor one at the port a run at an end leaves from.
      return owner[k] != edgeIndex
          && !(run == 0 && side[k] == path.fromSide && endX[k] == path.xs[0])
          && !(run == runs - 1 && side[k] == path.toSide && endX[k] == path.xs[runs]);
    }

    int crossings(Path path, int edgeIndex) {
      if (isEmpty()) {
        return 0;
      }
      int total = 0;
      int runs = path.xs.length - 1;
      for (int r = 0; r < runs; r++) {
        total += crossingsOnRun(path, edgeIndex, r, runs);
      }
      return total;
    }

    int crossingsAround(Path path, int edgeIndex, int run, int runs) {
      return crossingsOnRun(path, edgeIndex, run - 1, runs)
          + crossingsOnRun(path, edgeIndex, run, runs)
          + crossingsOnRun(path, edgeIndex, run + 1, runs);
    }

    private int crossingsOnRun(Path path, int edgeIndex, int r, int runs) {
      double x0 = path.xs[r];
      double x1 = path.xs[r + 1];
      double y0 = path.ys[r];
      double y1 = path.ys[r + 1];
      double minX = x0 <= x1 ? x0 : x1;
      double maxX = x0 <= x1 ? x1 : x0;
      double minY = y0 <= y1 ? y0 : y1;
      double maxY = y0 <= y1 ? y1 : y0;
      return crossingsInBox(minX, maxX, minY, maxY, edgeIndex, path, r, runs);
    }

    private int crossingsInBox(
        double minX,
        double maxX,
        double minY,
        double maxY,
        int edgeIndex,
        Path path,
        int r,
        int runs) {
      int hits =
          base == null ? 0 : base.crossingsInBox(minX, maxX, minY, maxY, edgeIndex, path, r, runs);
      if (count == 0) {
        return hits;
      }
      if (maxX - minX > maxY - minY) {
        for (int j = lowerBound(tops, count, minY - height - EPSILON);
            j < count && tops[j] < maxY - EPSILON;
            j++) {
          int k = byTop[j];
          if (right[k] > minX + EPSILON
              && left[k] < maxX - EPSILON
              && bottom[k] > minY + EPSILON
              && isForeign(k, edgeIndex, path, r, runs)) {
            hits++;
          }
        }
        return hits;
      }
      int k = lowerBound(left, count, minX - maxReach - EPSILON);
      // Lanes may place a run up to EPSILON past its bound, onto a marker's edge.
      for (; k < count && left[k] < maxX - EPSILON; k++) {
        if (right[k] > minX + EPSILON
            && bottom[k] > minY + EPSILON
            && top[k] < maxY - EPSILON
            && isForeign(k, edgeIndex, path, r, runs)) {
          hits++;
        }
      }
      return hits;
    }

    /**
     * Adds the box, as {left, right}, of each other edge's marker that lies from {@code minX} to
     * {@code maxX} across and reaches into the rows from {@code minY} to {@code maxY}.
     */
    void near(
        double minX, double maxX, double minY, double maxY, int edgeIndex, List<double[]> out) {
      if (base != null) {
        base.near(minX, maxX, minY, maxY, edgeIndex, out);
      }
      for (int k = lowerBound(left, count, minX - EPSILON); k < count && left[k] < maxX; k++) {
        if (owner[k] != edgeIndex && bottom[k] >= minY && top[k] <= maxY) {
          out.add(new double[] {left[k], right[k]});
        }
      }
    }

    void tightenBounds(
        boolean vertical,
        double at,
        double spanLo,
        double spanHi,
        double curLo,
        double curHi,
        double margin,
        int edgeIndex,
        double[] out) {
      if (base != null) {
        base.tightenBounds(vertical, at, spanLo, spanHi, curLo, curHi, margin, edgeIndex, out);
      }
      if (count == 0) {
        return;
      }
      if (vertical) {
        int split = lowerBound(left, count, at);
        double hiLimit = Math.min(curHi, out[1]) + margin;
        for (int k = split; k < count && left[k] < hiLimit; k++) {
          if (owner[k] != edgeIndex && top[k] < spanHi && bottom[k] > spanLo) {
            double u = left[k] - margin;
            if (u < out[1]) {
              out[1] = u;
            }
            break;
          }
        }
        double loLimit = Math.max(curLo, out[0]) - margin - maxReach - EPSILON;
        for (int k = split - 1; k >= 0 && left[k] > loLimit; k--) {
          if (owner[k] != edgeIndex && right[k] <= at && top[k] < spanHi && bottom[k] > spanLo) {
            double c = right[k] + margin;
            if (c > out[0]) {
              out[0] = c;
              loLimit = Math.max(curLo, out[0]) - margin - maxReach - EPSILON;
            }
          }
        }
      } else {
        int k = lowerBound(left, count, spanLo - maxReach - EPSILON);
        for (; k < count && left[k] < spanHi; k++) {
          if (owner[k] != edgeIndex && right[k] > spanLo) {
            if (bottom[k] <= at) {
              double c = bottom[k] + margin;
              if (c > out[0]) {
                out[0] = c;
              }
            } else if (top[k] >= at) {
              double u = top[k] - margin;
              if (u < out[1]) {
                out[1] = u;
              }
            }
          }
        }
      }
    }

    private static final class Builder {
      private final float markerSize;
      private final double halfY;
      private final double pad;
      private int count;
      private double maxReach;
      private double[] left;
      private double[] right;
      private double[] top;
      private double[] bottom;
      private double[] endX;
      private int[] side;
      private int[] owner;

      Builder(int initialCapacity, EdgeStyle style) {
        this.markerSize = style.marker();
        // A circle's stroke and a run's stroke reach half a line's width beyond them each.
        this.pad = style.width();
        this.halfY = Edges.SPREAD * markerSize + pad;
        int cap = Math.max(8, initialCapacity);
        this.left = new double[cap];
        this.right = new double[cap];
        this.top = new double[cap];
        this.bottom = new double[cap];
        this.endX = new double[cap];
        this.side = new int[cap];
        this.owner = new int[cap];
      }

      void add(Marker marker, double ex, double ey, int s, int edgeIndex) {
        if (marker == Marker.NONE) {
          return;
        }
        double reach = Edges.reach(marker) * markerSize;
        if (reach <= 0) {
          return;
        }
        if (reach + pad > maxReach) {
          maxReach = reach + pad;
        }
        if (count == left.length) {
          int cap = count * 2;
          left = Arrays.copyOf(left, cap);
          right = Arrays.copyOf(right, cap);
          top = Arrays.copyOf(top, cap);
          bottom = Arrays.copyOf(bottom, cap);
          endX = Arrays.copyOf(endX, cap);
          side = Arrays.copyOf(side, cap);
          owner = Arrays.copyOf(owner, cap);
        }
        left[count] = s > 0 ? ex : ex - reach - pad;
        right[count] = s > 0 ? ex + reach + pad : ex;
        top[count] = ey - halfY;
        bottom[count] = ey + halfY;
        endX[count] = ex;
        side[count] = s;
        owner[count] = edgeIndex;
        count++;
      }

      Markers build(Markers base) {
        if (count == 0) {
          return base == null ? EMPTY : base;
        }
        int[] order = new int[count];
        for (int i = 0; i < count; i++) {
          order[i] = i;
        }
        if (count <= 32) {
          insertionSort(order, 0, count);
        } else {
          mergeSort(order, new int[count], 0, count);
        }
        double[] sLeft = new double[count];
        double[] sRight = new double[count];
        double[] sTop = new double[count];
        double[] sBottom = new double[count];
        double[] sEndX = new double[count];
        int[] sSide = new int[count];
        int[] sOwner = new int[count];
        int u = 0;
        for (int i = 0; i < count; i++) {
          int src = order[i];
          if (u > 0
              && sLeft[u - 1] == left[src]
              && sRight[u - 1] == right[src]
              && sTop[u - 1] == top[src]
              && sBottom[u - 1] == bottom[src]
              && sEndX[u - 1] == endX[src]
              && sSide[u - 1] == side[src]) {
            if (sOwner[u - 1] != owner[src]) {
              sOwner[u - 1] = -1;
            }
            continue;
          }
          sLeft[u] = left[src];
          sRight[u] = right[src];
          sTop[u] = top[src];
          sBottom[u] = bottom[src];
          sEndX[u] = endX[src];
          sSide[u] = side[src];
          sOwner[u] = owner[src];
          u++;
        }
        double effectiveMaxReach = base == null ? maxReach : Math.max(maxReach, base.maxReach);
        return new Markers(
            base, effectiveMaxReach, u, sLeft, sRight, sTop, sBottom, sEndX, sSide, sOwner);
      }

      private int compare(int a, int b) {
        int c = Double.compare(left[a], left[b]);
        if (c != 0) return c;
        c = Double.compare(top[a], top[b]);
        if (c != 0) return c;
        c = Double.compare(right[a], right[b]);
        if (c != 0) return c;
        return Integer.compare(side[a], side[b]);
      }

      private void insertionSort(int[] a, int lo, int hi) {
        for (int i = lo + 1; i < hi; i++) {
          int v = a[i];
          int j = i;
          while (j > lo && compare(a[j - 1], v) > 0) {
            a[j] = a[j - 1];
            j--;
          }
          a[j] = v;
        }
      }

      private void mergeSort(int[] a, int[] tmp, int lo, int hi) {
        if (hi - lo <= 16) {
          insertionSort(a, lo, hi);
          return;
        }
        int mid = (lo + hi) >>> 1;
        mergeSort(a, tmp, lo, mid);
        mergeSort(a, tmp, mid, hi);
        int i = lo;
        int j = mid;
        int t = lo;
        while (i < mid && j < hi) {
          tmp[t++] = compare(a[i], a[j]) <= 0 ? a[i++] : a[j++];
        }
        while (i < mid) tmp[t++] = a[i++];
        while (j < hi) tmp[t++] = a[j++];
        System.arraycopy(tmp, lo, a, lo, hi - lo);
      }
    }
  }

  /** Spreads the runs between bends that lie on each other into lanes of their own. */
  private static final class Lanes {
    private final double lane;
    private final int movable; // indices below this may move; the rest stay where they lie
    private final int[] edgeIndices;
    private final KeptRuns keptVert;
    private final KeptRuns keptHoriz;
    private final Markers markers;
    private final double[] markerBoundsBuf = new double[2];
    private int count;
    private int[] runPathIdx;
    private Path[] runPath;
    private int[] runIndex;
    private boolean[] runVertical;
    private int[] runOrder; // tie-break order matching full-array layout (movable, then kept by id)
    private double[] pos;
    private double[] preferred;
    private double[] boundLo;
    private double[] boundHi;
    private boolean[] hasKey;
    private byte[] keyKind;
    private double[] key1;
    private double[] key2;
    private int[] group; // the group head of each run
    private int[] nextMember; // intrusive linked list of members per group (-1 = end)
    private int[] tailMember;
    private int[] groupSize;
    // Indices of movable vertical and horizontal runs, in ascending index order.
    private final int[] vertRuns;
    private final int[] horizRuns;
    // Pass in which each movable path last had any run moved (1-based; 0 = untouched).
    private final int[] pathMovedPass;
    private int currentPass;
    // Reusable scratch buffers for place().
    private int[] orderBuf = new int[16];
    private int[] byBoundsBuf = new int[16];
    private int[] sortTmp = new int[16];
    private double[] earliestBuf = new double[16];
    private double[] latestBuf = new double[16];
    private double[] atBuf = new double[16];

    Lanes(
        Path[] paths,
        int[] edgeIndices,
        KeptRuns keptVert,
        KeptRuns keptHoriz,
        Obstacles obstacles,
        Markers markers,
        double lane) {
      this.lane = lane;
      this.edgeIndices = edgeIndices;
      this.keptVert = keptVert;
      this.keptHoriz = keptHoriz;
      this.markers = markers;
      int mov = 0;
      int vTot = 0;
      int hTot = 0;
      for (int p = 0; p < paths.length; p++) {
        Path path = paths[p];
        if (path == null) {
          continue;
        }
        int runsInPath = Math.max(0, path.xs.length - 3);
        if (runsInPath == 0) {
          continue;
        }
        mov += runsInPath;
        vTot += (runsInPath + 1) >>> 1; // runs 1, 3, ...
        hTot += runsInPath >>> 1; // runs 2, 4, ...
      }
      this.movable = mov;
      this.count = mov;
      int cap = keptVert == null ? mov : Math.max(16, mov * 2);
      runPathIdx = new int[cap];
      runPath = new Path[cap];
      runIndex = new int[cap];
      runVertical = new boolean[cap];
      runOrder = new int[cap];
      pos = new double[cap];
      preferred = new double[cap];
      boundLo = new double[cap];
      boundHi = new double[cap];
      hasKey = new boolean[cap];
      keyKind = new byte[cap];
      key1 = new double[cap];
      key2 = new double[cap];
      group = new int[cap];
      nextMember = new int[cap];
      tailMember = new int[cap];
      groupSize = new int[cap];
      vertRuns = new int[vTot];
      horizRuns = new int[hTot];
      pathMovedPass = new int[paths.length];

      int idx = 0;
      int vi = 0;
      int hi = 0;
      for (int p = 0; p < paths.length; p++) {
        Path path = paths[p];
        if (path != null) {
          for (int run = 1; run + 2 < path.xs.length; run++) {
            boolean vert = (run & 1) == 1;
            runPathIdx[idx] = p;
            runPath[idx] = path;
            runIndex[idx] = run;
            runVertical[idx] = vert;
            runOrder[idx] = idx;
            if (vert) {
              vertRuns[vi++] = idx;
            } else {
              horizRuns[hi++] = idx;
            }
            idx++;
          }
        }
      }
      for (int i = 0; i < mov; i++) {
        double at = runVertical[i] ? runPath[i].xs[runIndex[i]] : runPath[i].ys[runIndex[i]];
        pos[i] = at;
        preferred[i] = at;
        computeBounds(i, obstacles);
        ensureKey(i);
        group[i] = i;
        nextMember[i] = -1;
        tailMember[i] = i;
        groupSize[i] = 1;
      }
    }

    private int addKeptRun(boolean vert, KeptRuns kept, int sIdx) {
      int slot = count++;
      if (slot == runPath.length) {
        int cap = runPath.length * 2;
        runPathIdx = Arrays.copyOf(runPathIdx, cap);
        runPath = Arrays.copyOf(runPath, cap);
        runIndex = Arrays.copyOf(runIndex, cap);
        runVertical = Arrays.copyOf(runVertical, cap);
        runOrder = Arrays.copyOf(runOrder, cap);
        pos = Arrays.copyOf(pos, cap);
        preferred = Arrays.copyOf(preferred, cap);
        boundLo = Arrays.copyOf(boundLo, cap);
        boundHi = Arrays.copyOf(boundHi, cap);
        hasKey = Arrays.copyOf(hasKey, cap);
        keyKind = Arrays.copyOf(keyKind, cap);
        key1 = Arrays.copyOf(key1, cap);
        key2 = Arrays.copyOf(key2, cap);
        group = Arrays.copyOf(group, cap);
        nextMember = Arrays.copyOf(nextMember, cap);
        tailMember = Arrays.copyOf(tailMember, cap);
        groupSize = Arrays.copyOf(groupSize, cap);
      }
      runPathIdx[slot] = -1;
      runPath[slot] = kept.sPath[sIdx];
      runIndex[slot] = kept.sRun[sIdx];
      runVertical[slot] = vert;
      runOrder[slot] = movable + kept.sId[sIdx];
      double at = kept.sPos[sIdx];
      pos[slot] = at;
      preferred[slot] = at;
      boundLo[slot] = at;
      boundHi[slot] = at;
      hasKey[slot] = false;
      group[slot] = slot;
      nextMember[slot] = -1;
      tailMember[slot] = slot;
      groupSize[slot] = 1;
      return slot;
    }

    private void merge(int i, int j) {
      int keep = group[i];
      int gone = group[j];
      for (int k = gone; k >= 0; k = nextMember[k]) {
        group[k] = keep;
      }
      nextMember[tailMember[keep]] = gone;
      tailMember[keep] = tailMember[gone];
      groupSize[keep] += groupSize[gone];
      groupSize[gone] = 0;
      place(keep);
    }

    void spread() {
      if (lane <= 0 || movable == 0) {
        return;
      }
      double limit = lane - EPSILON;
      // Each merge joins two groups and a pass without one ends it, so there are at most as many
      // passes as runs.
      boolean merged = true;
      currentPass = 0;
      while (merged) {
        currentPass++;
        merged = false;
        int prevPass = currentPass - 1;
        // Walk movable runs in exact original index order i = 0..movable-1, scanning only same-
        // orientation j > i (since vertical and horizontal runs never merge).
        int vPos = 0;
        int hPos = 0;
        for (int i = 0; i < movable; i++) {
          boolean vert = runVertical[i];
          int[] same = vert ? vertRuns : horizRuns;
          int startJ = vert ? ++vPos : ++hPos;
          int sameLen = same.length;
          boolean iTouched = currentPass == 1 || pathMovedPass[runPathIdx[i]] >= prevPass;
          for (int sj = startJ; sj < sameLen; sj++) {
            int j = same[sj];
            if (!iTouched && pathMovedPass[runPathIdx[j]] < prevPass) {
              continue;
            }
            if (group[i] != group[j] && nearSameOrientation(i, j, vert, limit)) {
              merge(i, j);
              iTouched = true;
              merged = true;
            }
          }
          // Kept runs never move, so on pass > 1 they can only merge with an iTouched run.
          // Query by current pos[i] and always take the lowest id >= minId so place() moving
          // pos[i] mid-scan still matches a linear scan over all kept runs in path order.
          if (keptVert != null && iTouched) {
            KeptRuns kept = vert ? keptVert : keptHoriz;
            if (kept.count > 0) {
              Path a = runPath[i];
              int ra = runIndex[i];
              double[] aa = vert ? a.ys : a.xs;
              double a0 = aa[ra];
              double a1 = aa[ra + 1];
              double aLo = a0 <= a1 ? a0 : a1;
              double aHi = a0 <= a1 ? a1 : a0;
              int minId = 0;
              while (true) {
                double p = pos[i];
                int lo = lowerBound(kept.sPos, kept.count, Math.nextDown(p - limit));
                int hi = upperBound(kept.sPos, kept.count, Math.nextUp(p + limit));
                int bestId = Integer.MAX_VALUE;
                int bestSIdx = -1;
                for (int sIdx = lo; sIdx < hi; sIdx++) {
                  int id = kept.sId[sIdx];
                  if (id < minId || id >= bestId) {
                    continue;
                  }
                  if (Math.abs(p - kept.sPos[sIdx]) < limit
                      && aLo <= kept.sSpanHi[sIdx] + EPSILON
                      && kept.sSpanLo[sIdx] <= aHi + EPSILON) {
                    int slot = kept.idToSlot[id];
                    if (slot < 0 || group[i] != group[slot]) {
                      bestId = id;
                      bestSIdx = sIdx;
                    }
                  }
                }
                if (bestSIdx < 0) {
                  break;
                }
                int slot = kept.idToSlot[bestId];
                if (slot < 0) {
                  slot = addKeptRun(vert, kept, bestSIdx);
                  kept.recordSlot(bestId, slot);
                }
                merge(i, slot);
                merged = true;
                minId = bestId + 1;
              }
            }
          }
        }
      }
    }

    private boolean nearSameOrientation(int i, int j, boolean vert, double limit) {
      if (Math.abs(pos[i] - pos[j]) >= limit) {
        return false;
      }
      Path a = runPath[i];
      Path b = runPath[j];
      if (a == b) {
        return false; // a route's own runs need no lanes apart
      }
      int ra = runIndex[i];
      int rb = runIndex[j];
      double[] aa = vert ? a.ys : a.xs;
      double[] bb = vert ? b.ys : b.xs;
      double a0 = aa[ra];
      double a1 = aa[ra + 1];
      double aLo = a0 <= a1 ? a0 : a1;
      double aHi = a0 <= a1 ? a1 : a0;
      double b0 = bb[rb];
      double b1 = bb[rb + 1];
      double bLo = b0 <= b1 ? b0 : b1;
      double bHi = b0 <= b1 ? b1 : b0;
      return aLo <= bHi + EPSILON && bLo <= aHi + EPSILON;
    }

    private void ensureKey(int i) {
      if (hasKey[i]) {
        return;
      }
      hasKey[i] = true;
      Path path = runPath[i];
      int run = runIndex[i];
      double[] along = runVertical[i] ? path.ys : path.xs;
      boolean forward = along[run] <= along[run + 1];
      int startPoint = forward ? run : run + 1;
      int endPoint = forward ? run + 1 : run;
      boolean startLow = path.towardsLow(run, startPoint);
      boolean endLow = path.towardsLow(run, endPoint);
      double start = along[startPoint];
      double end = along[endPoint];
      if (!startLow && !endLow) {
        keyKind[i] = 0;
        key1[i] = start - end;
        key2[i] = start;
      } else if (startLow && !endLow) {
        keyKind[i] = 1;
        key1[i] = -start;
        key2[i] = -end;
      } else if (!startLow) {
        keyKind[i] = 2;
        key1[i] = end;
        key2[i] = start;
      } else {
        keyKind[i] = 3;
        key1[i] = end - start;
        key2[i] = start;
      }
    }

    private int compareKey(int i, int j) {
      int c = keyKind[i] - keyKind[j];
      if (c != 0) return c;
      double a1 = key1[i];
      double b1 = key1[j];
      if (a1 != b1) return a1 < b1 ? -1 : 1;
      double a2 = key2[i];
      double b2 = key2[j];
      if (a2 != b2) return a2 < b2 ? -1 : 1;
      return Integer.compare(runOrder[i], runOrder[j]);
    }

    private int compareBounds(int i, int j) {
      double al = boundLo[i];
      double bl = boundLo[j];
      if (al != bl) return al < bl ? -1 : 1;
      double ah = boundHi[i];
      double bh = boundHi[j];
      if (ah != bh) return ah < bh ? -1 : 1;
      return compareKey(i, j);
    }

    private void ensureScratch(int n) {
      if (orderBuf.length < n) {
        int cap = Math.max(n, orderBuf.length * 2);
        orderBuf = new int[cap];
        byBoundsBuf = new int[cap];
        sortTmp = new int[cap];
        earliestBuf = new double[cap];
        latestBuf = new double[cap];
        atBuf = new double[cap];
      }
    }

    private void sortByKey(int[] a, int n) {
      if (n <= 32) {
        for (int k = 1; k < n; k++) {
          int v = a[k];
          int j = k;
          while (j > 0 && compareKey(a[j - 1], v) > 0) {
            a[j] = a[j - 1];
            j--;
          }
          a[j] = v;
        }
        return;
      }
      mergeSort(a, 0, n, false);
    }

    private void sortByBounds(int[] a, int n) {
      if (n <= 32) {
        for (int k = 1; k < n; k++) {
          int v = a[k];
          int j = k;
          while (j > 0 && compareBounds(a[j - 1], v) > 0) {
            a[j] = a[j - 1];
            j--;
          }
          a[j] = v;
        }
        return;
      }
      mergeSort(a, 0, n, true);
    }

    private void mergeSort(int[] a, int lo, int hi, boolean byBounds) {
      if (hi - lo <= 16) {
        for (int k = lo + 1; k < hi; k++) {
          int v = a[k];
          int j = k;
          while (j > lo && (byBounds ? compareBounds(a[j - 1], v) : compareKey(a[j - 1], v)) > 0) {
            a[j] = a[j - 1];
            j--;
          }
          a[j] = v;
        }
        return;
      }
      int mid = (lo + hi) >>> 1;
      mergeSort(a, lo, mid, byBounds);
      mergeSort(a, mid, hi, byBounds);
      int i = lo;
      int j = mid;
      int t = lo;
      while (i < mid && j < hi) {
        int cmp = byBounds ? compareBounds(a[i], a[j]) : compareKey(a[i], a[j]);
        sortTmp[t++] = cmp <= 0 ? a[i++] : a[j++];
      }
      while (i < mid) sortTmp[t++] = a[i++];
      while (j < hi) sortTmp[t++] = a[j++];
      System.arraycopy(sortTmp, lo, a, lo, hi - lo);
    }

    /**
     * Places a group's runs in order around the middle of where they wanted to be, each within its
     * own bounds, a lane apart, or as far apart as the tightest of their bounds allows.
     */
    private void place(int head) {
      int n = groupSize[head];
      ensureScratch(n);
      int[] order = orderBuf;
      int idx = 0;
      for (int k = head; k >= 0; k = nextMember[k]) {
        ensureKey(k);
        order[idx++] = k;
      }
      sortByKey(order, n);
      double spacing = spacing(order, n);
      // By where they may lie instead, where that keeps them further apart than their shapes'
      // order. Skipping when spacing already reached lane, since no order can exceed lane.
      if (spacing < lane - EPSILON) {
        int[] byBounds = byBoundsBuf;
        System.arraycopy(order, 0, byBounds, 0, n);
        sortByBounds(byBounds, n);
        double other = spacing(byBounds, n);
        if (other > spacing + EPSILON) {
          order = byBounds;
          spacing = other;
        }
      }
      boolean possible = spacing >= 0;
      spacing = Math.max(spacing, 0);
      // Where each may lie at the earliest and at the latest with that spacing before and after.
      double[] earliest = earliestBuf;
      double[] latest = latestBuf;
      for (int k = 0; k < n; k++) {
        int run = order[k];
        earliest[k] = k == 0 ? boundLo[run] : Math.max(boundLo[run], earliest[k - 1] + spacing);
      }
      for (int k = n - 1; k >= 0; k--) {
        int run = order[k];
        latest[k] = k == n - 1 ? boundHi[run] : Math.min(boundHi[run], latest[k + 1] - spacing);
      }
      double center = 0;
      for (int k = 0; k < n; k++) {
        center += preferred[order[k]];
      }
      center /= n;
      double[] at = atBuf;
      for (int k = 0; k < n; k++) {
        int run = order[k];
        double target = center + (k - (n - 1) / 2.0) * spacing;
        at[k] = possible
            ? Math.clamp(target, earliest[k], Math.max(earliest[k], latest[k]))
            : Math.clamp(target, boundLo[run], Math.max(boundLo[run], boundHi[run]));
        move(run, at[k]);
      }
      // The order of different shapes may still cross where the other does not: swap neighbors
      // that then cross each other less, where both fit.
      boolean better = true;
      for (int pass = 0; better && pass < n; pass++) {
        better = false;
        for (int k = 0; k + 1 < n; k++) {
          int a = order[k];
          int b = order[k + 1];
          if (a >= movable || b >= movable || !fits(a, at[k + 1]) || !fits(b, at[k])) {
            continue;
          }
          int before = crossings(runPath[a], runPath[b]);
          if (before == 0) {
            continue;
          }
          runPath[a].move(runIndex[a], at[k + 1]);
          runPath[b].move(runIndex[b], at[k]);
          if (crossings(runPath[a], runPath[b]) < before) {
            pos[a] = at[k + 1];
            pos[b] = at[k];
            pathMovedPass[runPathIdx[a]] = currentPass;
            pathMovedPass[runPathIdx[b]] = currentPass;
            order[k] = b;
            order[k + 1] = a;
            better = true;
          } else {
            runPath[a].move(runIndex[a], at[k]);
            runPath[b].move(runIndex[b], at[k + 1]);
          }
        }
      }
    }

    /**
     * How far apart the runs can lie in this order within their bounds, up to a lane; -1 where
     * their bounds do not allow the order at all.
     */
    private double spacing(int[] order, int n) {
      if (!fits(order, n, 0)) {
        return -1;
      }
      if (fits(order, n, lane)) {
        return lane;
      }
      double low = 0;
      double high = lane;
      for (int step = 0; step < 32; step++) {
        double middle = (low + high) / 2;
        if (fits(order, n, middle)) {
          low = middle;
        } else {
          high = middle;
        }
      }
      return low;
    }

    /** Whether the runs fit their bounds in this order, at least {@code spacing} apart. */
    private boolean fits(int[] order, int n, double spacing) {
      double at = Double.NEGATIVE_INFINITY;
      for (int k = 0; k < n; k++) {
        int i = order[k];
        at = Math.max(boundLo[i], at + spacing);
        if (at > boundHi[i] + EPSILON) {
          return false;
        }
      }
      return true;
    }

    private boolean fits(int i, double position) {
      return position >= boundLo[i] - EPSILON && position <= boundHi[i] + EPSILON;
    }

    private void move(int i, double position) {
      if (i >= movable) {
        return;
      }
      if (pos[i] != position) {
        pos[i] = position;
        runPath[i].move(runIndex[i], position);
        pathMovedPass[runPathIdx[i]] = currentPass;
      }
    }

    /**
     * Where a run may lie: within its path's bounds, and between the nearest nodes beside it,
     * half a lane clear of them, but never so that it excludes where it lies now.
     */
    private void computeBounds(int i, Obstacles obstacles) {
      Path path = runPath[i];
      int run = runIndex[i];
      double[] own = path.bounds[run];
      double lo = own == null ? Double.NEGATIVE_INFINITY : own[0];
      double hi = own == null ? Double.POSITIVE_INFINITY : own[1];
      boolean vertical = runVertical[i];
      double at = pos[i];
      double[] along = vertical ? path.ys : path.xs;
      double s0 = along[run];
      double s1 = along[run + 1];
      double spanLo = s0 <= s1 ? s0 : s1;
      double spanHi = s0 <= s1 ? s1 : s0;
      double clear = Double.NEGATIVE_INFINITY;
      double until = Double.POSITIVE_INFINITY;
      double margin = lane / 2;
      double spanHiPlus = spanHi + margin;
      double spanLoMinus = spanLo - margin;
      int n = obstacles.nodeCount;
      double[] alongLo = vertical ? obstacles.nodeTop : obstacles.nodeLeft;
      double[] alongHi = vertical ? obstacles.nodeBottom : obstacles.nodeRight;
      double[] acrossLo = vertical ? obstacles.nodeLeft : obstacles.nodeTop;
      double[] acrossHi = vertical ? obstacles.nodeRight : obstacles.nodeBottom;
      for (int k = 0; k < n; k++) {
        double from = alongLo[k];
        double to = alongHi[k];
        if (from >= spanHiPlus && from > spanLoMinus || to <= spanLoMinus && to < spanHiPlus) {
          continue; // not beside the run
        }
        double near = acrossLo[k];
        double far = acrossHi[k];
        if (far <= at) {
          double c = far + margin;
          if (c > clear) clear = c;
        } else if (near >= at) {
          double u = near - margin;
          if (u < until) until = u;
        }
      }
      double from = Math.min(clear, at);
      double to = Math.max(until, at);
      boundLo[i] = Math.max(lo, from);
      boundHi[i] = Math.min(hi, to);
      if (markers != null && !markers.isEmpty()) {
        int edgeIndex = edgeIndices == null ? runPathIdx[i] : edgeIndices[runPathIdx[i]];
        markerBoundsBuf[0] = Double.NEGATIVE_INFINITY;
        markerBoundsBuf[1] = Double.POSITIVE_INFINITY;
        markers.tightenBounds(
            vertical, at, spanLo, spanHi, boundLo[i], boundHi[i], 0, edgeIndex, markerBoundsBuf);
        // Never past where the run lies, so that a run on a marker keeps its place.
        double markerLo = markerBoundsBuf[0] < at ? markerBoundsBuf[0] : at;
        double markerHi = markerBoundsBuf[1] > at ? markerBoundsBuf[1] : at;
        if (markerLo > boundLo[i]) boundLo[i] = markerLo;
        if (markerHi < boundHi[i]) boundHi[i] = markerHi;
      }
    }
  }
}
