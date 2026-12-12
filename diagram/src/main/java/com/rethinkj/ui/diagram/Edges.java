package com.rethinkj.ui.diagram;

import static com.rethinkj.ui.El.el;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.diagram.Canvas.Edge;
import com.rethinkj.ui.diagram.Canvas.Emphasis;
import com.rethinkj.ui.diagram.Canvas.Marker;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Tooltip;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Draws a canvas's edges as its children, under its nodes. Each run of an edge is a band from the
 * middle of one bend to the middle of the next, as wide as {@link EdgeStyle#hit} or up to halfway
 * to the next run beside it, that shows the edge's tooltip, also over its bends, and holds a thin
 * rectangle, its line; a box as tall as a marker over it shows the tooltip too. Each bend is a
 * quarter of a ring, and a marker's bars, crow's foot and arrowhead are line segments of the band
 * at its end, its circle a ring filled with the canvas's color. All are children of the canvas
 * itself: a parent as large as an edge's bounds would take the pointer from the edges beneath it.
 *
 * <p>Limits: the pointer finds an edge by these rectangles, not by its distance from the lines, so
 * where two edges bend close together, the one drawn later can take the pointer from the other
 * near their bends.
 */
final class Edges {

  private Edges() {}

  /**
   * What the canvas shows: the diagram point at its top left, the zoom, and its size in logical
   * pixels.
   */
  record View(double left, double top, float zoom, float width, float height) {

    /** A diagram x in the canvas, rounded as the canvas rounds a node's edges. */
    float edge(double x) {
      return Math.round((x - left) * zoom);
    }

    /** A diagram coordinate in the canvas, where a line this wide is sharpest. */
    float line(double coordinate, double origin, float width) {
      return Math.round((coordinate - origin) * zoom - width / 2) + width / 2;
    }
  }

  // Where the parts of a marker lie from the node, in markers' lengths.
  private static final float NEAR = 0.75f;
  private static final float FAR = 1.25f;
  private static final float BEYOND_FOOT = 1.5f;
  private static final float CIRCLE = 1.75f;
  private static final float CIRCLE_RADIUS = 0.35f;
  static final float SPREAD = 0.5f; // half a bar's or crow's foot's height
  private static final float REACH = CIRCLE + CIRCLE_RADIUS; // the farthest a marker reaches
  // How far from its corner the middle of a bend lies along either run, in its radii.
  private static final float HALF_BEND = (float) (1 - Math.sqrt(0.5));

  /** How far a marker reaches from the node along its line, in markers' lengths. */
  static float reach(Marker marker) {
    return switch (marker) {
      case NONE -> 0;
      case ONE -> FAR;
      case ONE_OR_MANY -> BEYOND_FOOT;
      case ZERO_OR_ONE, ZERO_OR_MANY -> REACH;
      case ARROW -> 1;
    };
  }

  /**
   * Adds the edges with these routes, one for each, null for one that is not drawn. {@code taken}
   * holds the keys of the canvas's nodes, areas and edges, which no part of an edge may have.
   */
  static void add(
      El canvas,
      List<Edge> edges,
      List<Routing.Route> routes,
      View view,
      EdgeStyle style,
      Set<String> taken) {
    Theme theme = Theme.CURRENT.get();
    DiagramTexts texts = DiagramTexts.CURRENT.get();
    // A bend's arc cuts its corner, at most a radius from both runs.
    double reachDiag = (REACH * style.marker() * view.zoom()
            + style.radius() * view.zoom()
            + style.hit()
            + Math.max(style.width(), style.highlightedWidth()) / 2
            + 2)
        / view.zoom();
    double vLeft = view.left() - reachDiag;
    double vTop = view.top() - reachDiag;
    double vRight = view.left() + view.width() / view.zoom() + reachDiag;
    double vBottom = view.top() + view.height() / view.zoom() + reachDiag;
    int strong = theme.border().strong();
    int accent = theme.accent().color();
    int dimmedColor = Colors.mix(strong, theme.surface().window(), style.dimming());

    List<Drawn> dimmed = null;
    List<Drawn> normal = null;
    List<Drawn> highlighted = null;
    int edgeCount = edges.size();
    for (int i = 0; i < edgeCount; i++) {
      Routing.Route route = routes.get(i);
      if (route == null || !routeIntersects(route, vLeft, vTop, vRight, vBottom)) {
        continue;
      }
      Edge edge = edges.get(i);
      Emphasis emphasis = edge.emphasis();
      int color = switch (emphasis) {
        case NORMAL -> strong;
        case HIGHLIGHTED -> accent;
        case DIMMED -> dimmedColor;
      };
      Drawn shown = drawn(edge, route, view, style, color);
      if (shown == null) {
        continue;
      }
      switch (emphasis) {
        case DIMMED -> {
          if (dimmed == null) dimmed = new ArrayList<>();
          dimmed.add(shown);
        }
        case NORMAL -> {
          if (normal == null) normal = new ArrayList<>();
          normal.add(shown);
        }
        case HIGHLIGHTED -> {
          if (highlighted == null) highlighted = new ArrayList<>();
          highlighted.add(shown);
        }
      }
    }
    int total = (dimmed == null ? 0 : dimmed.size())
        + (normal == null ? 0 : normal.size())
        + (highlighted == null ? 0 : highlighted.size());
    if (total == 0) {
      return;
    }
    List<Drawn> drawn;
    if (dimmed == null && highlighted == null) {
      drawn = normal;
    } else if (normal == null && highlighted == null) {
      drawn = dimmed;
    } else if (dimmed == null && normal == null) {
      drawn = highlighted;
    } else {
      drawn = new ArrayList<>(total);
      if (dimmed != null) drawn.addAll(dimmed);
      if (normal != null) drawn.addAll(normal);
      if (highlighted != null) drawn.addAll(highlighted);
    }
    bands(drawn, style.hit());
    // The boxes over bends and markers first, under every edge's runs, so that a run's band takes
    // the pointer where they overlap.
    for (Drawn shown : drawn) {
      bendHovers(canvas, shown, taken);
      markerHovers(canvas, shown, view, style, taken);
    }
    for (Drawn shown : drawn) {
      add(canvas, shown, view, style, theme, texts, taken);
    }
  }

  /**
   * Whether the route's bounds reach the widened viewport in diagram coordinates: a cheap check
   * before {@link #drawn}, which keeps exactly the edges whose bounds reach the view, so that the
   * canvas's children, and with them hover and tooltips, stay the same.
   */
  private static boolean routeIntersects(
      Routing.Route route, double vLeft, double vTop, double vRight, double vBottom) {
    double minX = Double.POSITIVE_INFINITY;
    double minY = Double.POSITIVE_INFINITY;
    double maxX = Double.NEGATIVE_INFINITY;
    double maxY = Double.NEGATIVE_INFINITY;
    for (Routing.Point point : route.points()) {
      minX = Math.min(minX, point.x());
      minY = Math.min(minY, point.y());
      maxX = Math.max(maxX, point.x());
      maxY = Math.max(maxY, point.y());
    }
    return maxX >= vLeft && minX <= vRight && maxY >= vTop && minY <= vBottom;
  }

  /**
   * An edge as the canvas shows it: its route, its rounded points and their indices in the route,
   * the radius of each bend, its line, and how far the band along each run reaches across it,
   * towards lower and higher coordinates.
   */
  private static final class Drawn {
    private final Edge edge;
    private final Routing.Route route;
    private final float[][] points;
    private final int[] corners;
    private final float[] radii;
    private final float width;
    private final int color;
    private final float[][] bands;
    private final Tooltip.Options tooltipOptions;

    Drawn(
        Edge edge,
        Routing.Route route,
        float[][] points,
        int[] corners,
        float[] radii,
        float width,
        int color,
        float[][] bands) {
      this.edge = edge;
      this.route = route;
      this.points = points;
      this.corners = corners;
      this.radii = radii;
      this.width = width;
      this.color = color;
      this.bands = bands;
      this.tooltipOptions =
          edge.label() == null ? null : Tooltip.options().description(edge.description());
    }
  }

  /** An edge in the canvas, or null where it lies outside. */
  private static Drawn drawn(
      Edge edge, Routing.Route route, View view, EdgeStyle style, int color) {
    boolean highlighted = edge.emphasis() == Emphasis.HIGHLIGHTED;
    float width = highlighted ? style.highlightedWidth() : style.width();
    List<Integer> corners = new ArrayList<>();
    float[][] points = points(route, view, width, corners);
    int n = points.length;
    float reach = REACH * style.marker() * view.zoom() + style.hit() + width / 2;
    float minX = Float.POSITIVE_INFINITY;
    float minY = Float.POSITIVE_INFINITY;
    float maxX = Float.NEGATIVE_INFINITY;
    float maxY = Float.NEGATIVE_INFINITY;
    for (float[] point : points) {
      minX = Math.min(minX, point[0]);
      minY = Math.min(minY, point[1]);
      maxX = Math.max(maxX, point[0]);
      maxY = Math.max(maxY, point[1]);
    }
    if (maxX + reach < 0
        || maxY + reach < 0
        || minX - reach > view.width()
        || minY - reach > view.height()) {
      return null;
    }
    // Each bend's radius: the style's, but at most half of either run, and none where it turns
    // back.
    float[] radii = new float[n];
    for (int k = 1; k + 1 < n; k++) {
      if (turns(points[k - 1], points[k], points[k + 1])) {
        radii[k] = (float) Math.floor(Math.min(
            style.radius() * view.zoom(),
            Math.min(length(points[k - 1], points[k]), length(points[k], points[k + 1])) / 2));
      }
    }
    float half = Math.max(width, style.hit()) / 2;
    float[][] bands = new float[n - 1][];
    for (int k = 0; k + 1 < n; k++) {
      bands[k] = new float[] {half, half};
    }
    return new Drawn(
        edge,
        route,
        points,
        corners.stream().mapToInt(Integer::intValue).toArray(),
        radii,
        width,
        color,
        bands);
  }

  /**
   * Narrows the bands of runs that lie side by side to meet halfway between their lines, so that
   * each shows the tooltip of its own edge; runs on one line keep theirs.
   */
  private static void bands(List<Drawn> drawn, float hit) {
    for (boolean vertical : new boolean[] {true, false}) {
      List<float[]> runs = new ArrayList<>(); // across, low, high, edge, run
      for (int e = 0; e < drawn.size(); e++) {
        float[][] points = drawn.get(e).points;
        for (int k = 0; k + 1 < points.length; k++) {
          float[] a = points[k];
          float[] b = points[k + 1];
          int along = vertical ? 1 : 0;
          if (a[1 - along] == b[1 - along] && a[along] != b[along]) {
            runs.add(new float[] {
              a[1 - along], Math.min(a[along], b[along]), Math.max(a[along], b[along]), e, k
            });
          }
        }
      }
      runs.sort((r, s) -> Float.compare(r[0], s[0]));
      for (int i = 0; i < runs.size(); i++) {
        float[] r = runs.get(i);
        for (int j = i + 1; j < runs.size() && runs.get(j)[0] - r[0] < hit; j++) {
          float[] s = runs.get(j);
          float apart = s[0] - r[0];
          if (apart > 0 && s[1] < r[2] && s[2] > r[1]) {
            Drawn lower = drawn.get((int) r[3]);
            Drawn upper = drawn.get((int) s[3]);
            float[] below = lower.bands[(int) r[4]];
            float[] above = upper.bands[(int) s[4]];
            below[1] = Math.clamp(apart / 2, lower.width / 2, Math.max(below[1], lower.width / 2));
            above[0] = Math.clamp(apart / 2, upper.width / 2, Math.max(above[0], upper.width / 2));
          }
        }
      }
    }
  }

  private static void add(
      El canvas,
      Drawn shown,
      View view,
      EdgeStyle style,
      Theme theme,
      DiagramTexts texts,
      Set<String> taken) {
    Edge edge = shown.edge;
    float[][] points = shown.points;
    float[] radii = shown.radii;
    float width = shown.width;
    int color = shown.color;
    int n = points.length;
    float marker = style.marker() * view.zoom();
    // A marker's strokes no wider than its line or a fifth of it, but a pixel at least, so that its
    // bars keep a gap and its circle a hole when zoomed out, also where the line is highlighted.
    float stroke = Math.clamp(marker / 5, 1, width);
    // None where they would be too small to tell apart.
    boolean legible = marker >= style.smallestMarker();
    Marker fromMarker = legible ? edge.fromMarker() : Marker.NONE;
    Marker toMarker = legible ? edge.toMarker() : Marker.NONE;
    List<El> circles = null;
    for (int k = 0; k + 1 < n; k++) {
      float[] a = points[k];
      float[] b = points[k + 1];
      boolean vertical = a[0] == b[0];
      int along = vertical ? 1 : 0;
      float direction = Math.signum(b[along] - a[along]);
      // The band reaches over each bend to its middle, where the next run's band takes over; the
      // line in it reaches a pixel under its bends, or the smoothed ends of a bend leave a seam.
      float from = a[along] + direction * HALF_BEND * radii[k];
      float to = b[along] - direction * HALF_BEND * radii[k + 1];
      float low = Math.min(from, to);
      float length = Math.abs(to - from);
      float start = a[along] + direction * tucked(radii[k]);
      float end = b[along] - direction * tucked(radii[k + 1]);
      float across = a[1 - along];
      float before = shown.bands[k][0];
      float after = shown.bands[k][1];
      float originX = vertical ? across - before : low;
      float originY = vertical ? low : across - before;
      float bandW = vertical ? before + after : length;
      float bandH = vertical ? length : before + after;
      float lineAt = Math.min(start, end) - low;
      float lineLength = Math.abs(end - start);
      El band = el().absolute(originX, originY).size(bandW, bandH);
      band.child(
          vertical
              ? el().absolute(before - width / 2, lineAt)
                  .size(width, lineLength)
                  .fill(color)
              : el().absolute(lineAt, before - width / 2)
                  .size(lineLength, width)
                  .fill(color));
      List<Segment> marks = null;
      if (k == 0) {
        band.key(edge.key()).role("graphics-symbol").label(edge.label());
        switch (edge.emphasis()) {
          case HIGHLIGHTED -> band.value(texts.highlighted());
          case DIMMED -> band.value(texts.dimmed());
          case NORMAL -> {}
        }
        if (fromMarker != Marker.NONE) {
          marks = new ArrayList<>(2);
          if (circles == null) circles = new ArrayList<>(2);
          marker(fromMarker, a, b, marker, stroke, color, theme, marks, circles, originX, originY);
        }
      } else {
        band.key(key(taken, edge, "run-" + shown.corners[k]));
      }
      if (k == n - 2 && toMarker != Marker.NONE) {
        if (marks == null) marks = new ArrayList<>(2);
        if (circles == null) circles = new ArrayList<>(2);
        marker(toMarker, b, a, marker, stroke, color, theme, marks, circles, originX, originY);
      }
      if (marks != null && !marks.isEmpty()) {
        band.segments(marks);
      }
      if (edge.label() != null) {
        Tooltip.tooltip(band, edge.label(), shown.tooltipOptions);
      }
      canvas.child(band);
      // Where rounding merged several route segments into this run, each inner segment keeps a
      // hit band of its own over it, from where its corners lay before, so that a pan that snaps
      // a jog under a pixel flat keeps the key under the pointer. Such a jog keeps a box as wide
      // as its band was, reaching the pixel it spanned from the line towards its far corner.
      // shortcut: a pan the other way snaps the line onto the far corner's pixel instead, and the
      // pointer on the old jog still changes key; telling them apart needs the previous frame.
      int last = shown.corners[k + 1];
      if (edge.label() != null) {
        for (int j = shown.corners[k] + 1; j < last; j++) {
          float p = line(shown.route, j, along, view, width);
          float q = j + 1 == last ? to : line(shown.route, j + 1, along, view, width);
          float side = p == q ? jog(shown.route, j, 1 - along) : 0;
          float reach = side == 0 ? 0 : (before + after) / 2;
          float segmentLow = Math.clamp(Math.min(p, q) - reach, low, low + length);
          float segmentLength = Math.clamp(Math.max(p, q) + reach, low, low + length) - segmentLow;
          float boxAcross = side == 0 ? across - before : Math.min(across, across + side);
          float boxDepth = side == 0 ? before + after : 1;
          if (segmentLength > 0) {
            canvas.child(Tooltip.tooltip(
                el().key(key(taken, edge, "run-" + j))
                    .absolute(vertical ? boxAcross : segmentLow, vertical ? segmentLow : boxAcross)
                    .size(vertical ? boxDepth : segmentLength, vertical ? segmentLength : boxDepth),
                edge.label(),
                shown.tooltipOptions));
          }
        }
      }
    }
    for (int k = 1; k + 1 < n; k++) {
      if (radii[k] > 0) {
        canvas.child(bend(points[k - 1], points[k], points[k + 1], radii[k], width, color)
            .key(key(taken, edge, "bend-" + shown.corners[k])));
      }
    }
    if (circles != null) {
      for (El circle : circles) {
        canvas.child(circle);
      }
    }
  }

  /** An inner route corner's coordinate in the canvas on axis 0 for x or 1 for y, as drawn. */
  private static float line(Routing.Route route, int i, int axis, View view, float width) {
    Routing.Point corner = route.points().get(i);
    return axis == 0
        ? view.line(corner.x(), view.left(), width)
        : view.line(corner.y(), view.top(), width);
  }

  /** Which way the route goes on axis 0 for x or 1 for y from corner {@code i} to the next. */
  private static float jog(Routing.Route route, int i, int axis) {
    Routing.Point from = route.points().get(i);
    Routing.Point to = route.points().get(i + 1);
    return (float) Math.signum(axis == 0 ? to.x() - from.x() : to.y() - from.y());
  }

  /**
   * The route's points in the canvas, its ends on the nodes' edges and every line where it is
   * sharpest, without points that do not bend it; adds each point's index in {@link
   * Routing.Route#points()} to {@code indices}.
   */
  private static float[][] points(
      Routing.Route route, View view, float width, List<Integer> indices) {
    List<Routing.Point> corners = route.points();
    List<float[]> points = new ArrayList<>();
    for (int i = 0; i < corners.size(); i++) {
      Routing.Point corner = corners.get(i);
      boolean end = i == 0 || i == corners.size() - 1;
      float x = end ? view.edge(corner.x()) : view.line(corner.x(), view.left(), width);
      float y = view.line(corner.y(), view.top(), width);
      if (!points.isEmpty()) {
        float[] last = points.getLast();
        if (last[0] == x && last[1] == y) {
          continue;
        }
      }
      points.add(new float[] {x, y});
      indices.add(i);
    }
    // A point between runs in one direction does not bend the line.
    for (int k = 1; k + 1 < points.size(); ) {
      float[] a = points.get(k - 1);
      float[] b = points.get(k);
      float[] c = points.get(k + 1);
      boolean straight = (a[0] == b[0] && b[0] == c[0] || a[1] == b[1] && b[1] == c[1])
          && Math.signum(b[0] - a[0]) == Math.signum(c[0] - b[0])
          && Math.signum(b[1] - a[1]) == Math.signum(c[1] - b[1]);
      if (straight) {
        points.remove(k);
        indices.remove(k);
      } else {
        k++;
      }
    }
    if (points.size() == 1) {
      points.add(points.getFirst().clone()); // both ends in one place: a run of no length
      indices.add(indices.getFirst());
    }
    return points.toArray(float[][]::new);
  }

  /** The boxes over an edge's markers, where they are shown. */
  private static void markerHovers(
      El canvas, Drawn shown, View view, EdgeStyle style, Set<String> taken) {
    if (shown.edge.label() == null) {
      return;
    }
    float marker = style.marker() * view.zoom();
    if (marker < style.smallestMarker()) {
      return;
    }
    float stroke = Math.clamp(marker / 5, 1, shown.width);
    float[][] points = shown.points;
    int n = points.length;
    hover(
        canvas,
        shown,
        shown.edge.fromMarker(),
        points[0],
        points[1],
        marker,
        stroke,
        key(taken, shown.edge, "from-hover"));
    hover(
        canvas,
        shown,
        shown.edge.toMarker(),
        points[n - 1],
        points[n - 2],
        marker,
        stroke,
        key(taken, shown.edge, "to-hover"));
  }

  /**
   * Under the runs, a box over each bend too wide for the bands of its runs to reach its middle,
   * which shows the edge's tooltip there.
   */
  private static void bendHovers(El canvas, Drawn shown, Set<String> taken) {
    Edge edge = shown.edge;
    if (edge.label() == null) {
      return;
    }
    float[][] points = shown.points;
    for (int k = 1; k + 1 < points.length; k++) {
      float radius = shown.radii[k];
      // The bands of its runs as narrowed beside other runs.
      float[] before = shown.bands[k - 1];
      float[] after = shown.bands[k];
      float half = Math.min(Math.min(before[0], before[1]), Math.min(after[0], after[1]));
      if (HALF_BEND * radius <= half) {
        continue;
      }
      // The box between the points where the bend leaves its runs, which holds the whole arc.
      float[] corner = points[k];
      float inX = Math.signum(corner[0] - points[k - 1][0]);
      float inY = Math.signum(corner[1] - points[k - 1][1]);
      float outX = Math.signum(points[k + 1][0] - corner[0]);
      float outY = Math.signum(points[k + 1][1] - corner[1]);
      float x1 = corner[0] - inX * radius;
      float y1 = corner[1] - inY * radius;
      float x2 = corner[0] + outX * radius;
      float y2 = corner[1] + outY * radius;
      canvas.child(Tooltip.tooltip(
          el().key(key(taken, edge, "bend-hover-" + shown.corners[k]))
              .absolute(Math.min(x1, x2), Math.min(y1, y2))
              .size(Math.abs(x2 - x1), Math.abs(y2 - y1)),
          edge.label(),
          shown.tooltipOptions));
    }
  }

  /**
   * Over a marker at {@code end}, where the line from {@code next} meets the node, a box as tall
   * as the marker that shows the edge's tooltip too: the band along its run is no taller than
   * the others.
   */
  private static void hover(
      El canvas,
      Drawn shown,
      Marker marker,
      float[] end,
      float[] next,
      float size,
      float width,
      String key) {
    if (marker == Marker.NONE) {
      return;
    }
    float direction = Math.signum(next[0] - end[0]);
    float length = reach(marker) * size + width / 2 + 1; // and the pixel a bar may round to
    float half = SPREAD * size + width / 2;
    float left = direction < 0 ? end[0] - length : end[0];
    canvas.child(Tooltip.tooltip(
        el().key(key).absolute(left, end[1] - half).size(length, 2 * half),
        shown.edge.label(),
        shown.tooltipOptions));
  }

  /**
   * The key of a part of an edge: the edge's key, {@code /} and the part, with one more {@code /}
   * while a node, area or edge has it. A part has no {@code /}, so two parts never share a key.
   */
  private static String key(Set<String> taken, Edge edge, String part) {
    String key = edge.key() + "/" + part;
    if (taken.contains(key)) {
      StringBuilder alternative = new StringBuilder(key);
      do {
        key = alternative.append('/').toString();
      } while (taken.contains(key));
    }
    return key;
  }

  /** How far a run stops short of a bend with this radius: a pixel under it. */
  private static float tucked(float radius) {
    return Math.max(0, radius - 1);
  }

  /** Whether the line turns by a right angle at {@code b}, not back on itself. */
  private static boolean turns(float[] a, float[] b, float[] c) {
    return (a[0] == b[0]) != (b[0] == c[0]);
  }

  private static float length(float[] a, float[] b) {
    return Math.abs(b[0] - a[0]) + Math.abs(b[1] - a[1]);
  }

  /** A quarter of a ring whose middle runs from one run's end to the next run's start. */
  private static El bend(float[] a, float[] b, float[] c, float radius, float width, int color) {
    float inX = Math.signum(b[0] - a[0]);
    float inY = Math.signum(b[1] - a[1]);
    float outX = Math.signum(c[0] - b[0]);
    float outY = Math.signum(c[1] - b[1]);
    float centerX = b[0] - inX * radius + outX * radius;
    float centerY = b[1] - inY * radius + outY * radius;
    // From the center, the arc runs between the directions back along the outgoing run and along
    // the incoming one.
    float first = turn(-outX, -outY);
    float second = turn(inX, inY);
    float start = (first + 0.25f) % 1 == second ? first : second;
    float outer = radius + width / 2;
    return el().inert()
        .absolute(centerX - outer, centerY - outer)
        .size(2 * outer, 2 * outer)
        .radius(outer)
        .border(width, color)
        .arc(start, 0.25f);
  }

  /** A direction in turns clockwise from the top. */
  private static float turn(float x, float y) {
    if (y < 0) {
      return 0;
    }
    if (x > 0) {
      return 0.25f;
    }
    return y > 0 ? 0.5f : 0.75f;
  }

  /**
   * Adds the marker at {@code end}, where the line from {@code next} meets the node, as segments
   * of the band whose top left is at {@code originX}, {@code originY}, and its circle as a ring.
   */
  private static void marker(
      Marker marker,
      float[] end,
      float[] next,
      float size,
      float width,
      int color,
      Theme theme,
      List<Segment> marks,
      List<El> circles,
      float originX,
      float originY) {
    float direction = Math.signum(next[0] - end[0]);
    if (direction == 0) {
      direction = 1; // a run of no length: the line leaves to the right
    }
    float x = end[0] - originX;
    float y = end[1] - originY;
    float spread = SPREAD * size;
    switch (marker) {
      case NONE -> {}
      case ONE -> {
        bar(marks, x + direction * NEAR * size, y, spread, width, color);
        bar(marks, x + direction * FAR * size, y, spread, width, color);
      }
      case ZERO_OR_ONE -> {
        bar(marks, x + direction * NEAR * size, y, spread, width, color);
        circles.add(circle(end[0] + direction * CIRCLE * size, end[1], size, width, color, theme));
      }
      case ONE_OR_MANY -> {
        foot(marks, x, y, direction * size, spread, width, color);
        bar(marks, x + direction * BEYOND_FOOT * size, y, spread, width, color);
      }
      case ZERO_OR_MANY -> {
        foot(marks, x, y, direction * size, spread, width, color);
        circles.add(circle(end[0] + direction * CIRCLE * size, end[1], size, width, color, theme));
      }
      case ARROW -> {
        marks.add(new Segment(x, y, x + direction * size, y - spread, width, color));
        marks.add(new Segment(x, y, x + direction * size, y + spread, width, color));
      }
    }
  }

  private static void bar(
      List<Segment> marks, float x, float y, float spread, float width, int color) {
    float sharp = Math.round(x - width / 2) + width / 2;
    marks.add(new Segment(sharp, y - spread, sharp, y + spread, width, color));
  }

  /** A crow's foot: from a point {@code length} out on the line to the node, spread wide. */
  private static void foot(
      List<Segment> marks, float x, float y, float length, float spread, float width, int color) {
    marks.add(new Segment(x + length, y, x, y - spread, width, color));
    marks.add(new Segment(x + length, y, x, y + spread, width, color));
  }

  private static El circle(float x, float y, float size, float width, int color, Theme theme) {
    float radius = CIRCLE_RADIUS * size + width / 2;
    return el().inert()
        .absolute(x - radius, y - radius)
        .size(2 * radius, 2 * radius)
        .radius(radius)
        .fill(theme.surface().window())
        .border(width, color);
  }
}
