package com.rethinkj.ui.svg;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.render.Pixels;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Analytical scanline area-coverage rasterizer with linear-light premultiplied compositing,
 * supporting non-zero and even-odd fill rules, solid and gradient paints, clip paths and group
 * opacity.
 */
final class Rasterizer {

  enum FillRule {
    NONZERO,
    EVENODD
  }

  private static final double[] LINEAR = new double[256];
  private static final double[] EMPTY_POINTS = new double[0];
  private static final double RECT_EPS = 1e-9;
  private static final Clip EMPTY_CLIP = new Clip(new Rect(0, 0, 0, 0), null);

  private record Rect(double minX, double minY, double maxX, double maxY) {
    boolean isEmpty() {
      return !(minX < maxX && minY < maxY);
    }

    Rect intersect(Rect other) {
      return new Rect(
          Math.max(minX, other.minX),
          Math.max(minY, other.minY),
          Math.min(maxX, other.maxX),
          Math.min(maxY, other.maxY));
    }
  }

  @SuppressWarnings("java:S6218") // never compared or hashed
  private record Clip(Rect rect, double[] mask) {
    boolean isEmpty() {
      return rect != null && rect.isEmpty();
    }
  }

  static {
    for (int i = 0; i < 256; i++) {
      LINEAR[i] = Colors.linear(i / 255.0);
    }
  }

  private final int width;
  private final int height;
  private final double[] area;
  private final double[] cover;
  private final double[] rowInitCover;

  Rasterizer(int width, int height) {
    this.width = width;
    this.height = height;
    this.area = new double[width * height];
    this.cover = new double[width * height];
    this.rowInitCover = new double[height];
  }

  /** Renders a list of drawing commands into straight sRGB {@link Pixels}. */
  Pixels render(
      List<Svg.Node> nodes, Transform rootTransform, int currentColor, boolean monochrome) {
    double[] target = new double[width * height * 4];
    renderNodes(nodes, rootTransform, currentColor, monochrome, null, target);
    return toPixels(target);
  }

  private void renderNodes(
      List<Svg.Node> nodes,
      Transform rootTransform,
      int currentColor,
      boolean monochrome,
      Clip clip,
      double[] target) {
    for (Svg.Node node : nodes) {
      switch (node) {
        case Svg.Group group -> {
          Transform groupTransform = rootTransform.multiply(group.transform());
          Clip nextClip = combineClip(clip, group.clipPaths(), rootTransform, group.transform());
          if (nextClip != null && nextClip.isEmpty()) {
            continue;
          }
          if (group.opacity() >= 0.9999) {
            renderNodes(
                group.children(), groupTransform, currentColor, monochrome, nextClip, target);
          } else if (group.opacity() > 0) {
            double[] layer = new double[width * height * 4];
            renderNodes(
                group.children(), groupTransform, currentColor, monochrome, nextClip, layer);
            compositeLayer(target, layer, group.opacity());
          }
        }
        case Svg.Shape shape ->
          renderShape(shape, rootTransform, currentColor, monochrome, clip, target);
      }
    }
  }

  private void renderShape(
      Svg.Shape shape,
      Transform rootTransform,
      int currentColor,
      boolean monochrome,
      Clip parentClip,
      double[] target) {
    if (shape.opacity() <= 0 || shape.path().isEmpty()) {
      return;
    }
    Clip clip = combineClip(parentClip, shape.clipPaths(), rootTransform, shape.transform());
    if (clip != null && clip.isEmpty()) {
      return;
    }
    // A shape with both paints and an opacity is drawn whole into a layer, then faded once.
    boolean layered =
        shape.opacity() < 0.9999 && !shape.fill().isNone() && !shape.stroke().isNone();
    double[] into = layered ? new double[target.length] : target;
    double elementOpacity = layered ? 1 : shape.opacity();
    Transform full = rootTransform.multiply(shape.transform());
    double maxScale = Math.max(1e-3, full.maxScale());

    if (!shape.fill().isNone() && shape.fillOpacity() > 0) {
      Paint paint = monochrome ? monochromePaint(shape.fill()) : shape.fill();
      List<Path.Subpath> subs = shape.path().flatten(full, 0.15);
      double[] cov = rasterizeCoverage(subs, shape.fillRule(), clip);
      blendPaint(
          into,
          cov,
          paint,
          shape.fillOpacity() * elementOpacity * (monochrome ? alpha(shape.fill()) : 1),
          currentColor,
          shape.path(),
          full);
    }

    if (!shape.stroke().isNone() && shape.strokeOpacity() > 0 && shape.strokeWidth() > 0) {
      Paint paint = monochrome ? monochromePaint(shape.stroke()) : shape.stroke();
      List<Path.Subpath> userSubs = shape.path().flatten(Transform.IDENTITY, 0.15 / maxScale);
      List<Path.Subpath> strokeSubs = Stroker.stroke(
          userSubs,
          shape.strokeWidth(),
          shape.lineCap(),
          shape.lineJoin(),
          shape.miterLimit(),
          shape.dashArray(),
          shape.dashOffset(),
          full);
      double[] cov = rasterizeCoverage(strokeSubs, FillRule.NONZERO, clip);
      blendPaint(
          into,
          cov,
          paint,
          shape.strokeOpacity() * elementOpacity * (monochrome ? alpha(shape.stroke()) : 1),
          currentColor,
          shape.path(),
          full);
    }
    if (layered) {
      compositeLayer(target, into, shape.opacity());
    }
  }

  /** Replaces a paint's color with {@code currentColor} while keeping gradient alpha ramps. */
  private static Paint monochromePaint(Paint paint) {
    return switch (paint) {
      case Paint.LinearGradient g ->
        new Paint.LinearGradient(
            g.x1(),
            g.y1(),
            g.x2(),
            g.y2(),
            g.userSpace(),
            g.transform(),
            g.spread(),
            monochromeStops(g.stops()));
      case Paint.RadialGradient g ->
        new Paint.RadialGradient(
            g.cx(),
            g.cy(),
            g.r(),
            g.fx(),
            g.fy(),
            g.userSpace(),
            g.transform(),
            g.spread(),
            monochromeStops(g.stops()));
      case Paint.None _ -> paint;
      case Paint.CurrentColor _, Paint.Solid _ -> Paint.CURRENT_COLOR;
    };
  }

  private static List<Paint.Stop> monochromeStops(List<Paint.Stop> stops) {
    List<Paint.Stop> out = new ArrayList<>(stops.size());
    for (Paint.Stop stop : stops) {
      double stopOpacity =
          stop.currentColor() ? stop.opacity() : stop.opacity() * ((stop.argb() >>> 24) / 255.0);
      out.add(new Paint.Stop(stop.offset(), stop.argb(), true, stopOpacity));
    }
    return out;
  }

  /** The alpha a solid paint keeps when monochrome replaces its color, 1 for other paints. */
  private static double alpha(Paint paint) {
    return paint instanceof Paint.Solid solid ? (solid.argb() >>> 24) / 255.0 : 1;
  }

  private Clip combineClip(
      Clip existing,
      List<Svg.ClipItem> clipPaths,
      Transform rootTransform,
      Transform ownerTransform) {
    if (clipPaths.isEmpty()) {
      return existing;
    }
    Transform base = rootTransform.multiply(ownerTransform);
    if (clipPaths.size() == 1) {
      Svg.ClipItem item = clipPaths.getFirst();
      if (item.path().isEmpty()) {
        return EMPTY_CLIP;
      }
      List<Path.Subpath> subs = item.path().flatten(base.multiply(item.transform()), 0.15);
      Rect rect = asAxisAlignedRect(subs);
      if (rect != null) {
        Rect combined =
            existing != null && existing.rect() != null ? existing.rect().intersect(rect) : rect;
        return new Clip(combined, existing != null ? existing.mask() : null);
      }
      return combineMask(existing, rasterizeCoverage(subs, item.fillRule(), null));
    }
    double[] mask = new double[width * height];
    for (Svg.ClipItem item : clipPaths) {
      List<Path.Subpath> subs = item.path().flatten(base.multiply(item.transform()), 0.15);
      double[] cov = rasterizeCoverage(subs, item.fillRule(), null);
      for (int i = 0; i < mask.length; i++) {
        mask[i] = Math.max(mask[i], cov[i]);
      }
    }
    return combineMask(existing, mask);
  }

  private static Clip combineMask(Clip existing, double[] mask) {
    if (existing != null && existing.mask() != null) {
      double[] prev = existing.mask();
      for (int i = 0; i < mask.length; i++) {
        mask[i] *= prev[i];
      }
    }
    return new Clip(existing != null ? existing.rect() : null, mask);
  }

  /**
   * Returns the pixel-space bounds if {@code subs} is a single axis-aligned rectangle of four
   * distinct corners with horizontal and vertical edges, or {@code null} otherwise.
   */
  private static Rect asAxisAlignedRect(List<Path.Subpath> subs) {
    if (subs.size() != 1) {
      return null;
    }
    double[] raw = subs.getFirst().points();
    int rawCount = raw.length / 2;
    if (rawCount < 4) {
      return null;
    }
    double[] xs = new double[4];
    double[] ys = new double[4];
    int count = 0;
    for (int i = 0; i < rawCount; i++) {
      double x = raw[i * 2];
      double y = raw[i * 2 + 1];
      if (count > 0
          && Math.abs(x - xs[count - 1]) <= RECT_EPS
          && Math.abs(y - ys[count - 1]) <= RECT_EPS) {
        continue;
      }
      if (count == 4) {
        if (i == rawCount - 1
            && Math.abs(x - xs[0]) <= RECT_EPS
            && Math.abs(y - ys[0]) <= RECT_EPS) {
          break;
        }
        return null;
      }
      xs[count] = x;
      ys[count] = y;
      count++;
    }
    if (count != 4
        || (Math.abs(xs[3] - xs[0]) <= RECT_EPS && Math.abs(ys[3] - ys[0]) <= RECT_EPS)) {
      return null;
    }
    boolean prevHoriz = false;
    for (int i = 0; i < 4; i++) {
      int j = (i + 1) & 3;
      double dx = Math.abs(xs[j] - xs[i]);
      double dy = Math.abs(ys[j] - ys[i]);
      boolean horiz = dy <= RECT_EPS && dx > RECT_EPS;
      boolean vert = dx <= RECT_EPS && dy > RECT_EPS;
      if (!horiz && !vert) {
        return null;
      }
      if (i > 0 && horiz == prevHoriz) {
        return null;
      }
      prevHoriz = horiz;
    }
    double minX = Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3]));
    double maxX = Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3]));
    double minY = Math.min(Math.min(ys[0], ys[1]), Math.min(ys[2], ys[3]));
    double maxY = Math.max(Math.max(ys[0], ys[1]), Math.max(ys[2], ys[3]));
    return new Rect(minX, minY, maxX, maxY);
  }

  /** Analytical scanline area coverage for closed polygons (open subpaths are closed implicitly). */
  private double[] rasterizeCoverage(List<Path.Subpath> subpaths, FillRule fillRule, Clip clip) {
    Arrays.fill(area, 0.0);
    Arrays.fill(cover, 0.0);
    Arrays.fill(rowInitCover, 0.0);
    Rect clipRect = clip != null ? clip.rect() : null;
    for (Path.Subpath sub : subpaths) {
      double[] pts = clipRect != null ? clipToRect(sub.points(), clipRect) : sub.points();
      int n = pts.length / 2;
      if (n < 2) {
        continue;
      }
      for (int i = 0; i < n; i++) {
        int j = (i + 1) % n;
        addEdge(pts[i * 2], pts[i * 2 + 1], pts[j * 2], pts[j * 2 + 1]);
      }
    }
    double[] out = new double[width * height];
    double[] clipMask = clip != null ? clip.mask() : null;
    for (int py = 0; py < height; py++) {
      double running = rowInitCover[py];
      int row = py * width;
      double insideY = clipRect != null ? overlap(py, clipRect.minY(), clipRect.maxY()) : 1.0;
      for (int px = 0; px < width; px++) {
        int idx = row + px;
        double val = running + area[idx];
        running += cover[idx];
        // The fill rule applies to the winding over the part of the pixel inside the clip.
        double inside =
            clipRect != null ? insideY * overlap(px, clipRect.minX(), clipRect.maxX()) : 1.0;
        if (inside <= 0) {
          continue;
        }
        double winding = Math.abs(val) / inside;
        double c;
        if (fillRule == FillRule.NONZERO) {
          c = Math.min(1.0, winding) * inside;
        } else {
          double m = winding % 2.0;
          c = (m > 1.0 ? 2.0 - m : m) * inside;
        }
        if (clipMask != null) {
          c *= clipMask[idx];
        }
        out[idx] = c;
      }
    }
    return out;
  }

  /** The length of pixel {@code [p, p + 1]} that lies within {@code [min, max]}. */
  private static double overlap(int p, double min, double max) {
    return Math.clamp(Math.min(p + 1.0, max) - Math.max(p, min), 0.0, 1.0);
  }

  /** Clips a closed polygon (flat x, y pairs) to {@code rect} using Sutherland-Hodgman. */
  private static double[] clipToRect(double[] pts, Rect rect) {
    int n = pts.length / 2;
    if (n < 3) {
      return EMPTY_POINTS;
    }
    double minX = pts[0];
    double maxX = pts[0];
    double minY = pts[1];
    double maxY = pts[1];
    for (int i = 2; i < n * 2; i += 2) {
      double x = pts[i];
      double y = pts[i + 1];
      minX = Math.min(minX, x);
      maxX = Math.max(maxX, x);
      minY = Math.min(minY, y);
      maxY = Math.max(maxY, y);
    }
    if (maxX <= rect.minX() || minX >= rect.maxX() || maxY <= rect.minY() || minY >= rect.maxY()) {
      return EMPTY_POINTS;
    }
    if (minX >= rect.minX() && maxX <= rect.maxX() && minY >= rect.minY() && maxY <= rect.maxY()) {
      return pts;
    }
    double[] cur = pts;
    if (minX < rect.minX()) {
      cur = clipHalfPlane(cur, 0, rect.minX());
    }
    if (cur.length >= 6 && maxX > rect.maxX()) {
      cur = clipHalfPlane(cur, 1, rect.maxX());
    }
    if (cur.length >= 6 && minY < rect.minY()) {
      cur = clipHalfPlane(cur, 2, rect.minY());
    }
    if (cur.length >= 6 && maxY > rect.maxY()) {
      cur = clipHalfPlane(cur, 3, rect.maxY());
    }
    return cur;
  }

  private static double[] clipHalfPlane(double[] pts, int side, double bound) {
    int n = pts.length / 2;
    Path.DoubleList out = new Path.DoubleList();
    double ax = pts[(n - 1) * 2];
    double ay = pts[(n - 1) * 2 + 1];
    boolean aIn = isInside(ax, ay, side, bound);
    for (int i = 0; i < n; i++) {
      double bx = pts[i * 2];
      double by = pts[i * 2 + 1];
      boolean bIn = isInside(bx, by, side, bound);
      if (bIn) {
        if (!aIn) {
          addIntersection(out, ax, ay, bx, by, side, bound);
        }
        out.add(bx, by);
      } else if (aIn) {
        addIntersection(out, ax, ay, bx, by, side, bound);
      }
      ax = bx;
      ay = by;
      aIn = bIn;
    }
    return out.toArray();
  }

  private static boolean isInside(double x, double y, int side, double bound) {
    return switch (side) {
      case 0 -> x >= bound;
      case 1 -> x <= bound;
      case 2 -> y >= bound;
      default -> y <= bound;
    };
  }

  private static void addIntersection(
      Path.DoubleList out, double ax, double ay, double bx, double by, int side, double bound) {
    if (side <= 1) {
      double t = (bound - ax) / (bx - ax);
      out.add(bound, ay + t * (by - ay));
    } else {
      double t = (bound - ay) / (by - ay);
      out.add(ax + t * (bx - ax), bound);
    }
  }

  private void addEdge(double x0, double y0, double x1, double y1) {
    if (y0 == y1) {
      return;
    }
    double dir;
    double xa, ya, xb, yb;
    if (y1 > y0) {
      dir = 1.0;
      xa = x0;
      ya = y0;
      xb = x1;
      yb = y1;
    } else {
      dir = -1.0;
      xa = x1;
      ya = y1;
      xb = x0;
      yb = y0;
    }
    if (yb <= 0.0 || ya >= height) {
      return;
    }
    double dxdy = (xb - xa) / (yb - ya);
    if (ya < 0.0) {
      xa += -ya * dxdy;
      ya = 0.0;
    }
    if (yb > height) {
      xb += (height - yb) * dxdy;
      yb = height;
    }
    int firstRow = Math.max(0, (int) Math.floor(ya));
    int lastRow = Math.min(height - 1, (int) Math.ceil(yb) - 1);
    for (int py = firstRow; py <= lastRow; py++) {
      double ry0 = Math.max(ya, py);
      double ry1 = Math.min(yb, py + 1.0);
      double dy = ry1 - ry0;
      if (dy <= 0.0) {
        continue;
      }
      double rx0 = xa + (ry0 - ya) * dxdy;
      double rx1 = xa + (ry1 - ya) * dxdy;
      int row = py * width;
      double xMin = Math.min(rx0, rx1);
      double xMax = Math.max(rx0, rx1);
      if (xMax <= 0.0) {
        rowInitCover[py] += dir * dy;
        continue;
      }
      if (xMin >= width) {
        continue;
      }
      double span = xMax - xMin;
      if (span < 1e-12) {
        int px = (int) Math.floor(xMin);
        if (px < 0) {
          rowInitCover[py] += dir * dy;
        } else if (px < width) {
          double signedDy = dir * dy;
          area[row + px] += signedDy * ((px + 1.0) - xMin);
          cover[row + px] += signedDy;
        }
        continue;
      }
      if (xMin < 0.0) {
        double leftFrac = (Math.min(xMax, 0.0) - xMin) / span;
        rowInitCover[py] += dir * dy * leftFrac;
      }
      int c0 = Math.max(0, (int) Math.floor(xMin));
      int c1 = Math.min(width - 1, (int) Math.ceil(xMax) - 1);
      for (int px = c0; px <= c1; px++) {
        double sx0 = Math.max(xMin, px);
        double sx1 = Math.min(xMax, px + 1.0);
        double sdy = dir * dy * ((sx1 - sx0) / span);
        area[row + px] += sdy * ((px + 1.0) - 0.5 * (sx0 + sx1));
        cover[row + px] += sdy;
      }
    }
  }

  private void blendPaint(
      double[] target,
      double[] coverage,
      Paint paint,
      double opacity,
      int currentColor,
      Path shapePath,
      Transform fullTransform) {
    switch (paint) {
      case Paint.None _ -> {}
      case Paint.CurrentColor _ -> blendSolid(target, coverage, currentColor, opacity);
      case Paint.Solid solid -> blendSolid(target, coverage, solid.argb(), opacity);
      case Paint.LinearGradient g ->
        blendLinearGradient(target, coverage, g, opacity, currentColor, shapePath, fullTransform);
      case Paint.RadialGradient g ->
        blendRadialGradient(target, coverage, g, opacity, currentColor, shapePath, fullTransform);
    }
  }

  private void blendSolid(double[] target, double[] coverage, int argb, double opacity) {
    double a = ((argb >>> 24) / 255.0) * opacity;
    if (a <= 0) {
      return;
    }
    double r = LINEAR[(argb >>> 16) & 0xFF];
    double g = LINEAR[(argb >>> 8) & 0xFF];
    double b = LINEAR[argb & 0xFF];
    for (int i = 0; i < coverage.length; i++) {
      double cov = coverage[i];
      if (cov <= 0) {
        continue;
      }
      double sa = a * cov;
      double inv = 1.0 - sa;
      int at = i * 4;
      target[at] = r * sa + target[at] * inv;
      target[at + 1] = g * sa + target[at + 1] * inv;
      target[at + 2] = b * sa + target[at + 2] * inv;
      target[at + 3] = sa + target[at + 3] * inv;
    }
  }

  private void blendLinearGradient(
      double[] target,
      double[] coverage,
      Paint.LinearGradient grad,
      double opacity,
      int currentColor,
      Path shapePath,
      Transform fullTransform) {
    if (grad.stops().isEmpty()) {
      return;
    }
    Transform gradToPixel =
        gradientToPixel(grad.userSpace(), grad.transform(), shapePath, fullTransform);
    Transform pixelToGrad = gradToPixel.invert();
    if (pixelToGrad == null) {
      return;
    }
    double dx = grad.x2() - grad.x1();
    double dy = grad.y2() - grad.y1();
    double lenSq = dx * dx + dy * dy;
    double[] rgba = new double[4];
    for (int py = 0; py < height; py++) {
      double y = py + 0.5;
      int row = py * width;
      for (int px = 0; px < width; px++) {
        double cov = coverage[row + px];
        if (cov <= 0) {
          continue;
        }
        double x = px + 0.5;
        double gx = pixelToGrad.x(x, y);
        double gy = pixelToGrad.y(x, y);
        double t = lenSq <= 1e-12 ? 0.0 : ((gx - grad.x1()) * dx + (gy - grad.y1()) * dy) / lenSq;
        sampleStops(grad.stops(), spread(t, grad.spread()), currentColor, rgba);
        double sa = rgba[3] * opacity * cov;
        double inv = 1.0 - sa;
        int at = (row + px) * 4;
        target[at] = rgba[0] * sa + target[at] * inv;
        target[at + 1] = rgba[1] * sa + target[at + 1] * inv;
        target[at + 2] = rgba[2] * sa + target[at + 2] * inv;
        target[at + 3] = sa + target[at + 3] * inv;
      }
    }
  }

  private void blendRadialGradient(
      double[] target,
      double[] coverage,
      Paint.RadialGradient grad,
      double opacity,
      int currentColor,
      Path shapePath,
      Transform fullTransform) {
    if (grad.stops().isEmpty()) {
      return;
    }
    Transform gradToPixel =
        gradientToPixel(grad.userSpace(), grad.transform(), shapePath, fullTransform);
    Transform pixelToGrad = gradToPixel.invert();
    if (pixelToGrad == null) {
      return;
    }
    double r = grad.r();
    double cx = grad.cx();
    double cy = grad.cy();
    double fx = grad.fx();
    double fy = grad.fy();
    // Clamp focal point slightly inside the circle per SVG spec.
    double fdx = fx - cx;
    double fdy = fy - cy;
    double fDist = Math.hypot(fdx, fdy);
    if (r > 0 && fDist >= r) {
      double clamp = (r * 0.999) / fDist;
      fx = cx + fdx * clamp;
      fy = cy + fdy * clamp;
      fdx = fx - cx;
      fdy = fy - cy;
    }
    double rSq = r * r;
    double[] rgba = new double[4];
    for (int py = 0; py < height; py++) {
      double y = py + 0.5;
      int row = py * width;
      for (int px = 0; px < width; px++) {
        double cov = coverage[row + px];
        if (cov <= 0) {
          continue;
        }
        double x = px + 0.5;
        double gx = pixelToGrad.x(x, y);
        double gy = pixelToGrad.y(x, y);
        double t;
        if (r <= 1e-12) {
          t = 1.0;
        } else if (Math.abs(fdx) < 1e-9 && Math.abs(fdy) < 1e-9) {
          t = Math.hypot(gx - cx, gy - cy) / r;
        } else {
          double pxF = gx - fx;
          double pyF = gy - fy;
          double a = pxF * pxF + pyF * pyF;
          double b = 2.0 * (pxF * fdx + pyF * fdy);
          double c = fdx * fdx + fdy * fdy - rSq;
          double disc = Math.max(0.0, b * b - 4.0 * a * c);
          double denom = -b + Math.sqrt(disc);
          t = denom <= 1e-12 ? 1.0 : (2.0 * a) / denom;
        }
        sampleStops(grad.stops(), spread(t, grad.spread()), currentColor, rgba);
        double sa = rgba[3] * opacity * cov;
        double inv = 1.0 - sa;
        int at = (row + px) * 4;
        target[at] = rgba[0] * sa + target[at] * inv;
        target[at + 1] = rgba[1] * sa + target[at + 1] * inv;
        target[at + 2] = rgba[2] * sa + target[at + 2] * inv;
        target[at + 3] = sa + target[at + 3] * inv;
      }
    }
  }

  private static Transform gradientToPixel(
      boolean userSpace, Transform gradTransform, Path shapePath, Transform fullTransform) {
    if (userSpace) {
      return fullTransform.multiply(gradTransform);
    }
    Path.Bounds b = shapePath.bounds();
    Transform bbox = new Transform(b.width(), 0, 0, b.height(), b.minX(), b.minY());
    return fullTransform.multiply(bbox).multiply(gradTransform);
  }

  private static double spread(double t, Paint.Spread spread) {
    return switch (spread) {
      case PAD -> Math.clamp(t, 0.0, 1.0);
      case REPEAT -> {
        double m = t - Math.floor(t);
        yield Math.clamp(m, 0.0, 1.0);
      }
      case REFLECT -> {
        double m = t - 2.0 * Math.floor(t * 0.5);
        yield m > 1.0 ? 2.0 - m : m;
      }
    };
  }

  private static void sampleStops(
      List<Paint.Stop> stops, double t, int currentColor, double[] out) {
    Paint.Stop first = stops.getFirst();
    if (t <= first.offset() || stops.size() == 1) {
      stopColor(first, currentColor, out);
      return;
    }
    Paint.Stop last = stops.getLast();
    if (t >= last.offset()) {
      stopColor(last, currentColor, out);
      return;
    }
    for (int i = 1; i < stops.size(); i++) {
      Paint.Stop b = stops.get(i);
      if (t <= b.offset()) {
        Paint.Stop a = stops.get(i - 1);
        double span = b.offset() - a.offset();
        double f = span <= 1e-12 ? 1.0 : (t - a.offset()) / span;
        double[] ca = new double[4];
        double[] cb = new double[4];
        stopColor(a, currentColor, ca);
        stopColor(b, currentColor, cb);
        // SVG interpolates in sRGB (color-interpolation: sRGB), then this composites linearly.
        for (int c = 0; c < 3; c++) {
          double from = Colors.srgb(ca[c]);
          out[c] = Colors.linear(from + (Colors.srgb(cb[c]) - from) * f);
        }
        out[3] = ca[3] + (cb[3] - ca[3]) * f;
        return;
      }
    }
    stopColor(last, currentColor, out);
  }

  private static void stopColor(Paint.Stop stop, int currentColor, double[] out) {
    int argb = stop.currentColor() ? currentColor : stop.argb();
    out[0] = LINEAR[(argb >>> 16) & 0xFF];
    out[1] = LINEAR[(argb >>> 8) & 0xFF];
    out[2] = LINEAR[argb & 0xFF];
    out[3] = ((argb >>> 24) / 255.0) * stop.opacity();
  }

  private static void compositeLayer(double[] target, double[] layer, double opacity) {
    for (int i = 0; i < target.length; i += 4) {
      double la = layer[i + 3] * opacity;
      if (la <= 0) {
        continue;
      }
      double inv = 1.0 - la;
      target[i] = layer[i] * opacity + target[i] * inv;
      target[i + 1] = layer[i + 1] * opacity + target[i + 1] * inv;
      target[i + 2] = layer[i + 2] * opacity + target[i + 2] * inv;
      target[i + 3] = la + target[i + 3] * inv;
    }
  }

  /** Converts premultiplied linear RGBA back to straight 8-bit sRGB {@link Pixels}. */
  private Pixels toPixels(double[] premul) {
    byte[] rgba = new byte[width * height * 4];
    for (int i = 0; i < width * height; i++) {
      int at = i * 4;
      double a = Math.clamp(premul[at + 3], 0.0, 1.0);
      int alphaByte = (int) Math.round(a * 255.0);
      if (alphaByte == 0) {
        continue;
      }
      double invA = 1.0 / a;
      rgba[at] = toSrgbByte(premul[at] * invA);
      rgba[at + 1] = toSrgbByte(premul[at + 1] * invA);
      rgba[at + 2] = toSrgbByte(premul[at + 2] * invA);
      rgba[at + 3] = (byte) alphaByte;
    }
    return new Pixels(width, height, rgba);
  }

  private static byte toSrgbByte(double linear) {
    double clamped = Math.clamp(linear, 0.0, 1.0);
    return (byte) Math.clamp(Math.round(Colors.srgb(clamped) * 255.0), 0, 255);
  }
}
