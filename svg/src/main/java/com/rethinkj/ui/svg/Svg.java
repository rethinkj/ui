package com.rethinkj.ui.svg;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Vector;
import com.rethinkj.ui.render.Pixels;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A parsed SVG graphic implementing {@link Vector}, parsed and rasterized in pure Java with no
 * native libraries or {@code java.desktop} / {@code java.xml} dependencies.
 *
 * <p>Supports standard icon SVGs: {@code viewBox}, {@code <path>} (all commands including
 * elliptical arcs), {@code <rect>}, {@code <circle>}, {@code <ellipse>}, {@code <line>}, {@code
 * <polyline>}, {@code <polygon>}, {@code <g>}, nested {@code <svg>}, {@code <defs>}, {@code
 * <symbol>}, {@code <use>}, {@code <clipPath>}, {@code <linearGradient>}, {@code <radialGradient>},
 * {@code transform}, inline {@code style}, {@code fill}, {@code stroke} (width, caps, joins, miter
 * limit, dash arrays), {@code opacity}, {@code currentColor} and percentage lengths.
 *
 * <p>Keep a parsed {@code Svg} in your app's state and pass the same instance to {@code
 * El.vector(svg)} or {@code Icon.vector(svg, label)} so the atlas caches its rasterized bitmaps.
 */
public final class Svg implements Vector {

  sealed interface Node permits Group, Shape {}

  record ClipItem(Path path, Transform transform, Rasterizer.FillRule fillRule) {}

  record Group(Transform transform, double opacity, List<ClipItem> clipPaths, List<Node> children)
      implements Node {}

  @SuppressWarnings("java:S6218") // never compared or hashed
  record Shape(
      Path path,
      Transform transform,
      Paint fill,
      double fillOpacity,
      Rasterizer.FillRule fillRule,
      Paint stroke,
      double strokeOpacity,
      double strokeWidth,
      Stroker.Cap lineCap,
      Stroker.Join lineJoin,
      double miterLimit,
      double[] dashArray,
      double dashOffset,
      double opacity,
      List<ClipItem> clipPaths)
      implements Node {}

  private final float width;
  private final float height;
  private final double viewX;
  private final double viewY;
  private final double viewWidth;
  private final double viewHeight;
  private final Transform outer; // the root's transform, outside the viewBox mapping
  private final List<Node> nodes;
  private final boolean usesCurrentColor;
  private final boolean monochrome;
  private volatile Svg monochromeView;

  private Svg(
      float width,
      float height,
      double viewX,
      double viewY,
      double viewWidth,
      double viewHeight,
      Transform outer,
      List<Node> nodes,
      boolean usesCurrentColor,
      boolean monochrome) {
    this.width = width;
    this.height = height;
    this.viewX = viewX;
    this.viewY = viewY;
    this.viewWidth = viewWidth;
    this.viewHeight = viewHeight;
    this.outer = outer;
    this.nodes = nodes;
    this.usesCurrentColor = usesCurrentColor;
    this.monochrome = monochrome;
  }

  /**
   * Parses an SVG document from UTF-8 bytes.
   *
   * @throws IllegalArgumentException if the bytes are not a valid SVG document
   */
  public static Svg parse(byte[] bytes) {
    Objects.requireNonNull(bytes, "bytes");
    return parse(new String(bytes, StandardCharsets.UTF_8));
  }

  /**
   * Parses an SVG document string.
   *
   * @throws IllegalArgumentException if the text is not a valid SVG document
   */
  public static Svg parse(String xml) {
    Objects.requireNonNull(xml, "xml");
    Xml.Node root = Xml.parse(xml);
    if (!root.tag().equals("svg")) {
      throw new IllegalArgumentException(
          "Expected an <svg> root element, found <" + root.tag() + ">.");
    }
    return new Parser(root).build();
  }

  @Override
  public float width() {
    return width;
  }

  @Override
  public float height() {
    return height;
  }

  @Override
  public boolean usesCurrentColor() {
    return monochrome || usesCurrentColor;
  }

  /**
   * Returns a monochrome view of this graphic where every non-transparent fill and stroke uses
   * {@code currentColor}, keeping the paint's alpha including the alpha ramp of gradients. Useful
   * for single-color SVG icons that hardcode a color (such as black or {@code #212121}) instead of
   * {@code currentColor}. Returns the same instance on each call, so the atlas keeps its bitmaps
   * even when a view calls it on every build.
   */
  public Svg monochrome() {
    if (monochrome) {
      return this;
    }
    Svg view = monochromeView;
    if (view == null) {
      view = new Svg(width, height, viewX, viewY, viewWidth, viewHeight, outer, nodes, true, true);
      monochromeView = view;
    }
    return view;
  }

  /** Rasterizes this graphic into {@code width} by {@code height} pixels with black as currentColor. */
  public Pixels rasterize(int width, int height) {
    return rasterize(width, height, Colors.BLACK);
  }

  @Override
  public Pixels rasterize(int width, int height, int currentColor) {
    if (width <= 0 || height <= 0) {
      throw new IllegalArgumentException(
          "Target size must be positive; got " + width + "x" + height + ".");
    }
    // The viewBox meets the intrinsic viewport (xMidYMid meet), which stretches to the raster.
    double scale = Math.min(this.width / viewWidth, this.height / viewHeight);
    double tx = (this.width - viewWidth * scale) * 0.5 - viewX * scale;
    double ty = (this.height - viewHeight * scale) * 0.5 - viewY * scale;
    double sx = width / (double) this.width;
    double sy = height / (double) this.height;
    Transform rootTransform = new Transform(sx, 0, 0, sy, 0, 0)
        .multiply(outer)
        .multiply(new Transform(scale, 0, 0, scale, tx, ty));
    return new Rasterizer(width, height).render(nodes, rootTransform, currentColor, monochrome);
  }

  // ---- SVG document parser -----------------------------------------------------------------

  private record StyleState(
      String fill, // as specified: url(#...) resolves against the shape's viewport
      double fillOpacity,
      Rasterizer.FillRule fillRule,
      String stroke, // as specified: url(#...) resolves against the shape's viewport
      double strokeOpacity,
      String strokeWidth, // as specified: a percentage resolves against the shape's viewport
      Stroker.Cap lineCap,
      Stroker.Join lineJoin,
      double miterLimit,
      String dashArray, // as specified, or null for none
      String dashOffset, // as specified
      Integer color) {

    static final StyleState INITIAL = new StyleState(
        "black",
        1.0,
        Rasterizer.FillRule.NONZERO,
        "none",
        1.0,
        "1",
        Stroker.Cap.BUTT,
        Stroker.Join.MITER,
        4.0,
        null,
        "0",
        null);
  }

  private static final class Parser {
    private static final List<ClipItem> EMPTY_CLIP =
        List.of(new ClipItem(Path.parse(""), Transform.IDENTITY, Rasterizer.FillRule.NONZERO));

    private record ClipDef(List<ClipItem> items, boolean objectBoundingBox) {}

    private final Xml.Node root;
    private final Map<String, Xml.Node> byId = new HashMap<>();
    private final Map<Xml.Node, Xml.Node> parents = new IdentityHashMap<>();
    private Map<String, Paint> gradients = new HashMap<>();
    private Map<String, ClipDef> clipPaths = new HashMap<>();
    private final Css css = new Css();
    // Nearest viewport size: 100% for lengths and for a nested <svg> or <symbol>.
    private double viewportWidth;
    private double viewportHeight;
    private boolean usesCurrentColor;

    Parser(Xml.Node root) {
      this.root = root;
      indexIdsAndStyles(root);
    }

    Svg build() {
      double[] vb = parseViewBox(root.attr("viewBox"));
      Double attrW = parseLength(root.attr("width"));
      Double attrH = parseLength(root.attr("height"));
      double vw;
      double vh;
      double vx = 0;
      double vy = 0;
      if (vb.length == 4) {
        vx = vb[0];
        vy = vb[1];
        vw = vb[2];
        vh = vb[3];
      } else if (attrW != null && attrH != null && attrW > 0 && attrH > 0) {
        vw = attrW;
        vh = attrH;
      } else {
        throw new IllegalArgumentException(
            "An <svg> element needs a positive viewBox or positive width and height.");
      }
      if (!(vw > 0 && vh > 0)) {
        throw new IllegalArgumentException(
            "SVG viewBox dimensions must be positive; got " + vw + "x" + vh + ".");
      }
      this.viewportWidth = vw;
      this.viewportHeight = vh;
      parseDefs(root);
      float logicalW = (float) (attrW != null && attrW > 0 ? attrW : vw);
      float logicalH = (float) (attrH != null && attrH > 0 ? attrH : vh);

      List<Xml.Node> ancestors = new ArrayList<>();
      Map<String, String> rootAttrs = mergedAttrs(root, ancestors);
      StyleState rootStyle = applyStyle(StyleState.INITIAL, rootAttrs);
      ancestors.add(root);
      List<Node> rootChildren = parseChildren(root, rootStyle, ancestors, new HashSet<>());
      List<Node> nodes = List.of(new Group(
          Transform.IDENTITY,
          parseOpacity(rootAttrs.get("opacity"), 1.0),
          resolveClipPath(rootAttrs.get("clip-path"), rootChildren),
          rootChildren));
      return new Svg(
          logicalW,
          logicalH,
          vx,
          vy,
          vw,
          vh,
          Transform.parse(rootAttrs.get("transform")),
          nodes,
          usesCurrentColor,
          false);
    }

    private void indexIdsAndStyles(Xml.Node node) {
      String id = node.attr("id");
      if (id != null && !id.isEmpty()) {
        byId.putIfAbsent(id, node);
      }
      if (node.tag().equals("style")) {
        css.addStylesheet(node.text());
      }
      for (Xml.Node child : node.children()) {
        parents.put(child, node);
        indexIdsAndStyles(child);
      }
    }

    private void parseDefs(Xml.Node node) {
      String tag = node.tag();
      if (tag.equals("linearGradient") || tag.equals("radialGradient")) {
        String id = node.attr("id");
        if (id != null && !id.isEmpty()) {
          Paint grad = parseGradient(node, new HashSet<>());
          if (grad != null) {
            gradients.put(id, grad);
          }
        }
      } else if (tag.equals("clipPath")) {
        String id = node.attr("id");
        if (id != null && !id.isEmpty()) {
          List<ClipItem> items = new ArrayList<>();
          Transform clipTransform =
              Transform.parse(mergedAttrs(node, ancestorsOf(node)).get("transform"));
          collectClipItems(node, clipTransform, items, new HashSet<>());
          boolean objectBoundingBox = "objectBoundingBox".equals(node.attr("clipPathUnits"));
          // A clip path with nothing to draw clips its element away.
          clipPaths.put(id, new ClipDef(items.isEmpty() ? EMPTY_CLIP : items, objectBoundingBox));
        }
      }
      for (Xml.Node child : node.children()) {
        parseDefs(child);
      }
    }

    private Paint parseGradient(Xml.Node node, Set<String> seen) {
      String id = node.attr("id");
      if (id != null && !seen.add(id)) {
        return null;
      }
      // Follow href / xlink:href inheritance chain (nearest attribute wins).
      List<Xml.Node> chain = new ArrayList<>();
      Xml.Node cur = node;
      Set<Xml.Node> visited = new HashSet<>();
      while (cur != null && visited.add(cur)) {
        chain.add(cur);
        String ref = href(cur);
        cur = ref != null ? byId.get(ref) : null;
      }

      List<Paint.Stop> stops = List.of();
      for (Xml.Node link : chain) {
        List<Paint.Stop> parsed = parseStops(link);
        if (!parsed.isEmpty()) {
          stops = parsed;
          break;
        }
      }
      if (stops.isEmpty()) {
        return null;
      }

      boolean userSpace = "userSpaceOnUse".equals(chainAttr(chain, "gradientUnits"));
      Transform transform = Transform.parse(chainAttr(chain, "gradientTransform"));
      Paint.Spread spread = parseSpread(chainAttr(chain, "spreadMethod"));
      double wBase = userSpace ? viewportWidth : 1.0;
      double hBase = userSpace ? viewportHeight : 1.0;

      if (node.tag().equals("linearGradient")) {
        double x1 = length(chainAttr(chain, "x1"), wBase, 0.0);
        double y1 = length(chainAttr(chain, "y1"), hBase, 0.0);
        double x2 = length(chainAttr(chain, "x2"), wBase, wBase);
        double y2 = length(chainAttr(chain, "y2"), hBase, 0.0);
        return new Paint.LinearGradient(x1, y1, x2, y2, userSpace, transform, spread, stops);
      } else {
        double rBase = userSpace ? viewportDiagonal() : 1.0;
        double cx = length(chainAttr(chain, "cx"), wBase, 0.5 * wBase);
        double cy = length(chainAttr(chain, "cy"), hBase, 0.5 * hBase);
        double r = length(chainAttr(chain, "r"), rBase, 0.5 * rBase);
        double fx = length(chainAttr(chain, "fx"), wBase, cx);
        double fy = length(chainAttr(chain, "fy"), hBase, cy);
        return new Paint.RadialGradient(cx, cy, r, fx, fy, userSpace, transform, spread, stops);
      }
    }

    private List<Paint.Stop> parseStops(Xml.Node gradient) {
      List<Paint.Stop> stops = new ArrayList<>();
      List<Xml.Node> stopAncestors = null;
      Integer inheritedColor = null;
      double prevOffset = 0.0;
      for (Xml.Node child : gradient.children()) {
        if (!child.tag().equals("stop")) {
          continue;
        }
        if (stopAncestors == null) {
          stopAncestors = ancestorsOf(gradient);
          stopAncestors.add(gradient);
          inheritedColor = inheritedColor(stopAncestors);
        }
        Map<String, String> merged = mergedAttrs(child, stopAncestors);
        double offset = parseStopOffset(merged.get("offset"), prevOffset);
        offset = Math.clamp(offset, prevOffset, 1.0);
        prevOffset = offset;
        String colorStr = merged.get("stop-color");
        boolean isCurrent = colorStr != null && colorStr.trim().equalsIgnoreCase("currentcolor");
        int argb = Colors.BLACK;
        if (isCurrent) {
          Integer stopColor = applyColor(inheritedColor, merged);
          if (stopColor != null) {
            argb = stopColor;
            isCurrent = false;
          }
        } else if (colorStr != null) {
          Integer parsed = Paint.parseColor(colorStr);
          if (parsed != null) {
            argb = parsed;
          }
        }
        double opacity = parseOpacity(merged.get("stop-opacity"), 1.0);
        stops.add(new Paint.Stop(offset, argb, isCurrent, opacity));
      }
      stops.sort(Comparator.comparingDouble(Paint.Stop::offset));
      return stops;
    }

    private List<Xml.Node> ancestorsOf(Xml.Node node) {
      List<Xml.Node> chain = new ArrayList<>();
      for (Xml.Node parent = parents.get(node); parent != null; parent = parents.get(parent)) {
        chain.add(parent);
      }
      Collections.reverse(chain);
      return chain;
    }

    private Integer inheritedColor(List<Xml.Node> nodes) {
      Integer color = null;
      for (int i = 0; i < nodes.size(); i++) {
        color = applyColor(color, mergedAttrs(nodes.get(i), nodes.subList(0, i)));
      }
      return color;
    }

    private static Integer applyColor(Integer inherited, Map<String, String> attrs) {
      String colorAttr = attrs.get("color");
      if (colorAttr == null) {
        return inherited;
      }
      if (colorAttr.trim().equalsIgnoreCase("initial")) {
        return null; // the initial color is the one the graphic is rasterized with
      }
      // CSS Color: color: currentColor and color: inherit both keep the inherited color.
      Integer parsed = Paint.parseColor(colorAttr);
      return parsed != null ? parsed : inherited;
    }

    private void collectClipItems(
        Xml.Node parent, Transform acc, List<ClipItem> out, Set<String> activeUse) {
      List<Xml.Node> childAncestors = ancestorsOf(parent);
      childAncestors.add(parent);
      for (Xml.Node child : parent.children()) {
        Map<String, String> childAttrs = mergedAttrs(child, childAncestors);
        Transform t = acc.multiply(Transform.parse(childAttrs.get("transform")));
        if (child.tag().equals("use")) {
          String ref = href(child);
          Xml.Node target = ref != null ? byId.get(ref) : null;
          if (target != null && activeUse.add(ref)) {
            double ux = length(child.attr("x"), viewportWidth, 0);
            double uy = length(child.attr("y"), viewportHeight, 0);
            Transform ut = (ux != 0 || uy != 0) ? t.multiply(Transform.translate(ux, uy)) : t;
            Path p = shapePath(target);
            if (p != null && !p.isEmpty()) {
              // Like parseNode: a <use> target is styled as a child of the <use>.
              childAncestors.add(child);
              Map<String, String> targetAttrs = mergedAttrs(target, childAncestors);
              childAncestors.removeLast();
              out.add(new ClipItem(
                  p,
                  ut.multiply(Transform.parse(targetAttrs.get("transform"))),
                  parseClipRule(targetAttrs)));
            }
            activeUse.remove(ref);
          }
          continue;
        }
        Path p = shapePath(child);
        if (p != null && !p.isEmpty()) {
          out.add(new ClipItem(p, t, parseClipRule(childAttrs)));
        }
      }
    }

    private List<Node> parseChildren(
        Xml.Node parent, StyleState parentStyle, List<Xml.Node> ancestors, Set<String> activeUse) {
      List<Node> out = new ArrayList<>();
      for (Xml.Node child : parent.children()) {
        Node parsed = parseNode(child, parentStyle, ancestors, activeUse);
        if (parsed != null) {
          out.add(parsed);
        }
      }
      return out;
    }

    private Node parseNode(
        Xml.Node elem, StyleState parentStyle, List<Xml.Node> ancestors, Set<String> activeUse) {
      String tag = elem.tag();
      if (tag.equals("defs")
          || tag.equals("symbol")
          || tag.equals("title")
          || tag.equals("desc")
          || tag.equals("metadata")
          || tag.equals("linearGradient")
          || tag.equals("radialGradient")
          || tag.equals("clipPath")
          || tag.equals("style")) {
        return null;
      }
      Map<String, String> attrs = mergedAttrs(elem, ancestors);
      if ("none".equalsIgnoreCase(attrs.get("display"))) {
        return null;
      }
      if (tag.equals("svg")) {
        return parseViewport(elem, attrs, Map.of(), parentStyle, ancestors, activeUse);
      }
      boolean hidden = "hidden".equalsIgnoreCase(attrs.get("visibility"))
          || "collapse".equalsIgnoreCase(attrs.get("visibility"));
      StyleState style = applyStyle(parentStyle, attrs);
      Transform transform = Transform.parse(attrs.get("transform"));
      double opacity = parseOpacity(attrs.get("opacity"), 1.0);
      String clipAttr = attrs.get("clip-path");

      if (tag.equals("g") || tag.equals("a")) {
        ancestors.add(elem);
        List<Node> children = parseChildren(elem, style, ancestors, activeUse);
        ancestors.removeLast();
        if (children.isEmpty()) {
          return null;
        }
        return new Group(transform, opacity, resolveClipPath(clipAttr, children), children);
      }

      if (tag.equals("use")) {
        String ref = href(elem);
        if (ref == null || !activeUse.add(ref)) {
          return null;
        }
        try {
          Xml.Node target = byId.get(ref);
          if (target == null) {
            return null;
          }
          double x = length(attrs.get("x"), viewportWidth, 0);
          double y = length(attrs.get("y"), viewportHeight, 0);
          Transform useTransform =
              (x != 0 || y != 0) ? transform.multiply(Transform.translate(x, y)) : transform;
          ancestors.add(elem);
          Node referenced;
          try {
            // A symbol's own display does not hide its instance: SVG 2 renders it as inline.
            referenced = target.tag().equals("symbol")
                ? parseViewport(
                    target, mergedAttrs(target, ancestors), attrs, style, ancestors, activeUse)
                : parseNode(target, style, ancestors, activeUse);
          } finally {
            ancestors.removeLast();
          }
          if (referenced == null) {
            return null;
          }
          List<Node> children = List.of(referenced);
          return new Group(useTransform, opacity, resolveClipPath(clipAttr, children), children);
        } finally {
          activeUse.remove(ref);
        }
      }

      if (hidden) {
        return null;
      }
      Path path = shapePath(elem);
      if (path == null || path.isEmpty()) {
        return null;
      }
      Paint fill = resolveCurrentColor(Paint.parse(style.fill(), gradients), style.color());
      Paint stroke = resolveCurrentColor(Paint.parse(style.stroke(), gradients), style.color());
      if (fill.usesCurrentColor() || stroke.usesCurrentColor()) {
        usesCurrentColor = true;
      }
      double diag = viewportDiagonal();
      return new Shape(
          path,
          transform,
          fill,
          style.fillOpacity(),
          style.fillRule(),
          stroke,
          style.strokeOpacity(),
          length(style.strokeWidth(), diag, 1.0),
          style.lineCap(),
          style.lineJoin(),
          style.miterLimit(),
          parseDashArray(style.dashArray(), diag),
          length(style.dashOffset(), diag, 0.0),
          opacity,
          resolveClipPath(clipAttr, path));
    }

    private Node parseViewport(
        Xml.Node elem,
        Map<String, String> elemAttrs,
        Map<String, String> useAttrs,
        StyleState parentStyle,
        List<Xml.Node> ancestors,
        Set<String> activeUse) {
      Double useW = parseLength(useAttrs.get("width"), viewportWidth);
      Double useH = parseLength(useAttrs.get("height"), viewportHeight);
      Double elemW = parseLength(elemAttrs.get("width"), viewportWidth);
      Double elemH = parseLength(elemAttrs.get("height"), viewportHeight);
      double w = useW != null ? useW : (elemW != null ? elemW : viewportWidth);
      double h = useH != null ? useH : (elemH != null ? elemH : viewportHeight);
      if (!(w > 0 && h > 0)) {
        return null;
      }

      double[] vb;
      try {
        vb = parseViewBox(elem.attr("viewBox"));
      } catch (IllegalArgumentException _) {
        vb = new double[0]; // a malformed viewBox is ignored, as are negative sizes below
      }
      if (vb.length == 4 && (vb[2] == 0 || vb[3] == 0)) {
        return null;
      }
      boolean mapped = vb.length == 4 && vb[2] > 0 && vb[3] > 0;
      Transform vbTransform = mapped
          ? viewBoxTransform(vb[0], vb[1], vb[2], vb[3], w, h, elem.attr("preserveAspectRatio"))
          : Transform.IDENTITY;

      double outerWidth = viewportWidth;
      double outerHeight = viewportHeight;
      Map<String, Paint> outerGradients = gradients;
      Map<String, ClipDef> outerClipPaths = clipPaths;
      viewportWidth = mapped ? vb[2] : w;
      viewportHeight = mapped ? vb[3] : h;
      ancestors.add(elem);
      List<Node> children;
      try {
        // Percentages in gradients and clip paths refer to the viewport of what references them.
        if ((viewportWidth != outerWidth || viewportHeight != outerHeight)
            && !(gradients.isEmpty() && clipPaths.isEmpty())) {
          gradients = new HashMap<>();
          clipPaths = new HashMap<>();
          parseDefs(root);
        }
        StyleState style = applyStyle(parentStyle, elemAttrs);
        children = parseChildren(elem, style, ancestors, activeUse);
      } finally {
        ancestors.removeLast();
        viewportWidth = outerWidth;
        viewportHeight = outerHeight;
        gradients = outerGradients;
        clipPaths = outerClipPaths;
      }
      if (children.isEmpty()) {
        return null;
      }

      List<Node> content = vbTransform.equals(Transform.IDENTITY)
          ? children
          : List.of(new Group(vbTransform, 1.0, List.of(), children));

      Transform elemTransform = Transform.parse(elemAttrs.get("transform"));
      double ex = length(elemAttrs.get("x"), viewportWidth, 0);
      double ey = length(elemAttrs.get("y"), viewportHeight, 0);
      Transform elemOffset =
          (ex != 0 || ey != 0) ? Transform.translate(ex, ey) : Transform.IDENTITY;
      double elemOpacity = parseOpacity(elemAttrs.get("opacity"), 1.0);
      String elemClipAttr = elemAttrs.get("clip-path");
      String overflow = elemAttrs.get("overflow");
      boolean clipViewport =
          overflow == null || !overflow.trim().matches("(?i)visible|auto"); // auto acts as visible
      List<ClipItem> viewportClip = clipViewport
          ? List.of(new ClipItem(
              Path.rect(0, 0, w, h, 0, 0), Transform.IDENTITY, Rasterizer.FillRule.NONZERO))
          : List.of();

      // A Group's clip list is a union of items transformed by the Group's transform, so the
      // viewport clip stays in viewport space (before vbTransform) and separate from elemClip.
      if (lookupClipPath(elemClipAttr) == null) {
        return new Group(elemTransform.multiply(elemOffset), elemOpacity, viewportClip, content);
      }
      // A nested <svg>'s x and y move its clip-path too, as in browsers; a <symbol>'s don't.
      boolean offsetClip = elem.tag().equals("svg");
      Group viewportGroup =
          new Group(offsetClip ? Transform.IDENTITY : elemOffset, 1.0, viewportClip, content);
      List<Node> elemChildren = List.of(viewportGroup);
      return new Group(
          offsetClip ? elemTransform.multiply(elemOffset) : elemTransform,
          elemOpacity,
          resolveClipPath(elemClipAttr, elemChildren),
          elemChildren);
    }

    private static Transform viewBoxTransform(
        double vx,
        double vy,
        double vw,
        double vh,
        double w,
        double h,
        String preserveAspectRatio) {
      String align = "xMidYMid";
      boolean slice = false;
      if (preserveAspectRatio != null && !preserveAspectRatio.isBlank()) {
        String[] parts = preserveAspectRatio.trim().split("\\s+");
        int i = parts[0].equals("defer") ? 1 : 0;
        if (i < parts.length) {
          align = parts[i];
          if (i + 1 < parts.length && parts[i + 1].equals("slice")) {
            slice = true;
          }
        }
      }
      if (align.equals("none")) {
        double sx = w / vw;
        double sy = h / vh;
        return new Transform(sx, 0, 0, sy, -vx * sx, -vy * sy);
      }
      if (!align.matches("x(Min|Mid|Max)Y(Min|Mid|Max)")) {
        align = "xMidYMid";
        slice = false;
      }
      double ax = alignFraction(align.substring(1, 4));
      double ay = alignFraction(align.substring(5, 8));
      double scale = slice ? Math.max(w / vw, h / vh) : Math.min(w / vw, h / vh);
      double tx = (w - vw * scale) * ax - vx * scale;
      double ty = (h - vh * scale) * ay - vy * scale;
      return new Transform(scale, 0, 0, scale, tx, ty);
    }

    private static double alignFraction(String position) {
      return switch (position) {
        case "Min" -> 0.0;
        case "Max" -> 1.0;
        default -> 0.5;
      };
    }

    /**
     * If an ancestor set an explicit {@code color="#..."} attribute, {@code currentColor} resolves
     * to that color; otherwise it remains dynamic and comes from the element's {@code El.color}.
     */
    private static Paint resolveCurrentColor(Paint paint, Integer explicitColor) {
      if (explicitColor != null && paint instanceof Paint.CurrentColor) {
        return new Paint.Solid(explicitColor);
      }
      return paint;
    }

    private ClipDef lookupClipPath(String attr) {
      if (attr == null || attr.isBlank() || attr.equalsIgnoreCase("none")) {
        return null;
      }
      String s = attr.trim();
      if (s.regionMatches(true, 0, "url(", 0, 4)) {
        int close = s.indexOf(')');
        if (close > 4) {
          String ref = s.substring(4, close).trim();
          if ((ref.startsWith("\"") && ref.endsWith("\""))
              || (ref.startsWith("'") && ref.endsWith("'"))) {
            ref = ref.substring(1, ref.length() - 1).trim();
          }
          if (ref.startsWith("#")) {
            return clipPaths.get(ref.substring(1));
          }
        }
      }
      return null;
    }

    private List<ClipItem> resolveClipPath(String attr, Path path) {
      ClipDef def = lookupClipPath(attr);
      if (def == null) {
        return List.of();
      }
      return def.objectBoundingBox() ? mapClipToBounds(def.items(), path.bounds()) : def.items();
    }

    private List<ClipItem> resolveClipPath(String attr, List<Node> children) {
      ClipDef def = lookupClipPath(attr);
      if (def == null) {
        return List.of();
      }
      return def.objectBoundingBox()
          ? mapClipToBounds(def.items(), boundsOf(children))
          : def.items();
    }

    private static List<ClipItem> mapClipToBounds(List<ClipItem> items, Path.Bounds bounds) {
      if (bounds == null || !(bounds.width() > 0 && bounds.height() > 0)) {
        return EMPTY_CLIP;
      }
      Transform bbox =
          new Transform(bounds.width(), 0, 0, bounds.height(), bounds.minX(), bounds.minY());
      List<ClipItem> mapped = new ArrayList<>(items.size());
      for (ClipItem item : items) {
        mapped.add(new ClipItem(item.path(), bbox.multiply(item.transform()), item.fillRule()));
      }
      return mapped;
    }

    private static Path.Bounds boundsOf(List<Node> nodes) {
      double minX = Double.POSITIVE_INFINITY;
      double minY = Double.POSITIVE_INFINITY;
      double maxX = Double.NEGATIVE_INFINITY;
      double maxY = Double.NEGATIVE_INFINITY;
      for (Node node : nodes) {
        Path.Bounds child = switch (node) {
          case Shape shape -> transformBounds(shape.path().bounds(), shape.transform());
          case Group group -> {
            Path.Bounds inner = boundsOf(group.children());
            yield inner != null ? transformBounds(inner, group.transform()) : null;
          }
        };
        if (child != null) {
          minX = Math.min(minX, child.minX());
          minY = Math.min(minY, child.minY());
          maxX = Math.max(maxX, child.maxX());
          maxY = Math.max(maxY, child.maxY());
        }
      }
      return Double.isFinite(minX) ? new Path.Bounds(minX, minY, maxX, maxY) : null;
    }

    private static Path.Bounds transformBounds(Path.Bounds b, Transform t) {
      if (t.equals(Transform.IDENTITY)) {
        return b;
      }
      double x0 = t.x(b.minX(), b.minY());
      double y0 = t.y(b.minX(), b.minY());
      double x1 = t.x(b.maxX(), b.minY());
      double y1 = t.y(b.maxX(), b.minY());
      double x2 = t.x(b.minX(), b.maxY());
      double y2 = t.y(b.minX(), b.maxY());
      double x3 = t.x(b.maxX(), b.maxY());
      double y3 = t.y(b.maxX(), b.maxY());
      return new Path.Bounds(
          Math.min(Math.min(x0, x1), Math.min(x2, x3)),
          Math.min(Math.min(y0, y1), Math.min(y2, y3)),
          Math.max(Math.max(x0, x1), Math.max(x2, x3)),
          Math.max(Math.max(y0, y1), Math.max(y2, y3)));
    }

    private StyleState applyStyle(StyleState base, Map<String, String> attrs) {
      String fill = base.fill();
      double fillOpacity = base.fillOpacity();
      Rasterizer.FillRule fillRule = base.fillRule();
      String stroke = base.stroke();
      double strokeOpacity = base.strokeOpacity();
      String strokeWidth = base.strokeWidth();
      Stroker.Cap lineCap = base.lineCap();
      Stroker.Join lineJoin = base.lineJoin();
      double miterLimit = base.miterLimit();
      String dashArray = base.dashArray();
      String dashOffset = base.dashOffset();
      Integer color = applyColor(base.color(), attrs);

      String fillAttr = attrs.get("fill");
      if (Paint.parse(fillAttr, gradients) != null) {
        fill = fillAttr;
      }
      if (attrs.containsKey("fill-opacity")) {
        fillOpacity = parseOpacity(attrs.get("fill-opacity"), fillOpacity);
      }
      String fr = attrs.get("fill-rule");
      if (fr != null) {
        if (fr.trim().equalsIgnoreCase("evenodd")) {
          fillRule = Rasterizer.FillRule.EVENODD;
        } else if (fr.trim().equalsIgnoreCase("nonzero")) {
          fillRule = Rasterizer.FillRule.NONZERO;
        }
      }

      String strokeAttr = attrs.get("stroke");
      if (Paint.parse(strokeAttr, gradients) != null) {
        stroke = strokeAttr;
      }
      if (attrs.containsKey("stroke-opacity")) {
        strokeOpacity = parseOpacity(attrs.get("stroke-opacity"), strokeOpacity);
      }
      if (attrs.containsKey("stroke-width")) {
        Double sw = parseLength(attrs.get("stroke-width"), 1.0);
        if (sw != null && sw >= 0) {
          strokeWidth = attrs.get("stroke-width");
        }
      }
      String lc = attrs.get("stroke-linecap");
      if (lc != null) {
        lineCap = switch (lc.trim().toLowerCase(Locale.ROOT)) {
          case "round" -> Stroker.Cap.ROUND;
          case "square" -> Stroker.Cap.SQUARE;
          case "butt" -> Stroker.Cap.BUTT;
          default -> lineCap;
        };
      }
      String lj = attrs.get("stroke-linejoin");
      if (lj != null) {
        lineJoin = switch (lj.trim().toLowerCase(Locale.ROOT)) {
          case "round" -> Stroker.Join.ROUND;
          case "bevel" -> Stroker.Join.BEVEL;
          case "miter" -> Stroker.Join.MITER;
          default -> lineJoin;
        };
      }
      if (attrs.containsKey("stroke-miterlimit")) {
        double ml = parseNumberOr(attrs.get("stroke-miterlimit"), miterLimit);
        if (ml >= 1.0) {
          miterLimit = ml;
        }
      }
      String da = attrs.get("stroke-dasharray");
      if (da != null) {
        if (da.trim().equalsIgnoreCase("none")) {
          dashArray = null;
        } else if (parseDashArray(da, 1.0).length > 0) {
          dashArray = da;
        }
      }
      if (parseLength(attrs.get("stroke-dashoffset"), 1.0) != null) {
        dashOffset = attrs.get("stroke-dashoffset");
      }

      return new StyleState(
          fill,
          fillOpacity,
          fillRule,
          stroke,
          strokeOpacity,
          strokeWidth,
          lineCap,
          lineJoin,
          miterLimit,
          dashArray,
          dashOffset,
          color);
    }

    private Path shapePath(Xml.Node elem) {
      return switch (elem.tag()) {
        case "path" -> Path.parse(elem.attr("d"));
        case "rect" -> {
          double x = length(elem.attr("x"), viewportWidth, 0);
          double y = length(elem.attr("y"), viewportHeight, 0);
          double w = length(elem.attr("width"), viewportWidth, 0);
          double h = length(elem.attr("height"), viewportHeight, 0);
          Double rxAttr = parseLength(elem.attr("rx"), viewportWidth);
          Double ryAttr = parseLength(elem.attr("ry"), viewportHeight);
          double rx = rxAttr != null ? rxAttr : (ryAttr != null ? ryAttr : 0);
          double ry = ryAttr != null ? ryAttr : (rxAttr != null ? rxAttr : 0);
          yield Path.rect(x, y, w, h, rx, ry);
        }
        case "circle" ->
          Path.circle(
              length(elem.attr("cx"), viewportWidth, 0),
              length(elem.attr("cy"), viewportHeight, 0),
              length(elem.attr("r"), viewportDiagonal(), 0));
        case "ellipse" ->
          Path.ellipse(
              length(elem.attr("cx"), viewportWidth, 0),
              length(elem.attr("cy"), viewportHeight, 0),
              length(elem.attr("rx"), viewportWidth, 0),
              length(elem.attr("ry"), viewportHeight, 0));
        case "line" ->
          Path.line(
              length(elem.attr("x1"), viewportWidth, 0),
              length(elem.attr("y1"), viewportHeight, 0),
              length(elem.attr("x2"), viewportWidth, 0),
              length(elem.attr("y2"), viewportHeight, 0));
        case "polyline" -> Path.poly(Transform.parseNumbers(orEmpty(elem.attr("points"))), false);
        case "polygon" -> Path.poly(Transform.parseNumbers(orEmpty(elem.attr("points"))), true);
        default -> null;
      };
    }

    private Map<String, String> mergedAttrs(Xml.Node elem, List<Xml.Node> ancestors) {
      String inlineStyle = elem.attr("style");
      if (css.isEmpty() && (inlineStyle == null || inlineStyle.isBlank())) {
        return elem.attrs();
      }
      Map<String, String> merged = new LinkedHashMap<>(elem.attrs());
      // Cascade: stylesheet, inline style, then their !important declarations in the same order.
      css.apply(elem, ancestors, merged, false);
      merged.putAll(Css.parseDeclarations(inlineStyle, false));
      css.apply(elem, ancestors, merged, true);
      merged.putAll(Css.parseDeclarations(inlineStyle, true));
      return merged;
    }

    private static Rasterizer.FillRule parseClipRule(Map<String, String> attrs) {
      String cr = attrs.get("clip-rule");
      return cr != null && cr.trim().equalsIgnoreCase("evenodd")
          ? Rasterizer.FillRule.EVENODD
          : Rasterizer.FillRule.NONZERO;
    }

    private static String href(Xml.Node node) {
      String raw = node.attr("href");
      if (raw == null) {
        raw = node.attr("xlink:href");
      }
      if (raw == null) {
        return null;
      }
      String s = raw.trim();
      return s.startsWith("#") ? s.substring(1) : null;
    }

    private static String chainAttr(List<Xml.Node> chain, String name) {
      for (Xml.Node node : chain) {
        String v = node.attr(name);
        if (v != null && !v.isBlank()) {
          return v;
        }
      }
      return null;
    }

    private static Paint.Spread parseSpread(String value) {
      if (value == null) {
        return Paint.Spread.PAD;
      }
      return switch (value.trim().toLowerCase(Locale.ROOT)) {
        case "reflect" -> Paint.Spread.REFLECT;
        case "repeat" -> Paint.Spread.REPEAT;
        default -> Paint.Spread.PAD;
      };
    }

    private static double parseStopOffset(String raw, double fallback) {
      if (raw == null || raw.isBlank()) {
        return fallback;
      }
      String s = raw.trim();
      if (s.endsWith("%")) {
        try {
          return Double.parseDouble(s.substring(0, s.length() - 1).trim()) / 100.0;
        } catch (NumberFormatException _) {
          return fallback;
        }
      }
      return parseNumberOr(s, fallback);
    }

    private static double[] parseViewBox(String raw) {
      if (raw == null || raw.isBlank()) {
        return new double[0]; // none
      }
      List<Double> nums = Transform.parseNumbers(raw);
      if (nums.size() != 4) {
        throw new IllegalArgumentException("Invalid SVG viewBox \"" + raw + "\".");
      }
      return new double[] {nums.get(0), nums.get(1), nums.get(2), nums.get(3)};
    }

    private double viewportDiagonal() {
      return Math.sqrt((viewportWidth * viewportWidth + viewportHeight * viewportHeight) * 0.5);
    }

    private static Double parseLength(String raw) {
      return parseLength(raw, Double.NaN);
    }

    private static Double parseLength(String raw, double percentBase) {
      if (raw == null || raw.isBlank()) {
        return null;
      }
      String s = raw.trim().toLowerCase(Locale.ROOT);
      if (s.endsWith("%")) {
        if (!Double.isFinite(percentBase)) {
          return null;
        }
        try {
          double v =
              Double.parseDouble(s.substring(0, s.length() - 1).trim()) * percentBase / 100.0;
          return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException _) {
          return null;
        }
      }
      double unit = 1.0;
      if (s.endsWith("px")) {
        s = s.substring(0, s.length() - 2).trim();
      } else if (s.endsWith("pt")) {
        s = s.substring(0, s.length() - 2).trim();
        unit = 96.0 / 72.0;
      } else if (s.endsWith("em") || s.endsWith("rem")) {
        s = s.substring(0, s.endsWith("rem") ? s.length() - 3 : s.length() - 2).trim();
        unit = 16.0;
      } else if (s.endsWith("pc")) {
        s = s.substring(0, s.length() - 2).trim();
        unit = 16.0;
      } else if (s.endsWith("in") || s.endsWith("cm") || s.endsWith("mm")) {
        unit = s.endsWith("in") ? 96.0 : s.endsWith("cm") ? 96.0 / 2.54 : 96.0 / 25.4;
        s = s.substring(0, s.length() - 2).trim();
      }
      try {
        double v = Double.parseDouble(s) * unit;
        return Double.isFinite(v) ? v : null;
      } catch (NumberFormatException _) {
        return null;
      }
    }

    /** The dash lengths, or none when {@code raw} is empty or an entry is invalid. */
    private static double[] parseDashArray(String raw, double percentBase) {
      if (raw == null || raw.isBlank()) {
        return new double[0];
      }
      String[] tokens = raw.trim().split("[\\s,]+");
      double[] arr = new double[tokens.length];
      for (int i = 0; i < tokens.length; i++) {
        Double v = parseLength(tokens[i], percentBase);
        if (v == null || v < 0) {
          return new double[0];
        }
        arr[i] = v;
      }
      return arr;
    }

    private static double length(String raw, double percentBase, double fallback) {
      Double v = parseLength(raw, percentBase);
      return v != null ? v : fallback;
    }

    private static double parseNumberOr(String raw, double fallback) {
      Double v = parseLength(raw);
      return v != null ? v : fallback;
    }

    private static double parseOpacity(String raw, double fallback) {
      if (raw == null || raw.isBlank()) {
        return fallback;
      }
      String s = raw.trim();
      try {
        double v = s.endsWith("%")
            ? Double.parseDouble(s.substring(0, s.length() - 1).trim()) / 100.0
            : Double.parseDouble(s);
        return Double.isFinite(v) ? Math.clamp(v, 0.0, 1.0) : fallback;
      } catch (NumberFormatException _) {
        return fallback;
      }
    }

    private static String orEmpty(String s) {
      return s == null ? "" : s;
    }
  }
}
