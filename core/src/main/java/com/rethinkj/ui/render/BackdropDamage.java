package com.rethinkj.ui.render;

import static com.rethinkj.ui.render.Scene.STRIDE;
import static java.lang.foreign.ValueLayout.JAVA_FLOAT;
import static java.lang.foreign.ValueLayout.JAVA_INT;

import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.List;

/** Small regions of a saved backdrop that need drawing again, in physical pixels. */
final class BackdropDamage {
  // Bound both the search on a busy frame and the number of times we replay the instances.
  private static final int LOOKAHEAD = 8;
  // Count old and new instances separately. A bank of meters can change dozens of bars
  // and peak marks in a small area. The area and replay costs still limit the redraw.
  private static final int MAX_CHANGES = 256;
  private static final int MAX_AREAS = 8;
  private static final int MIN_PAINTED_PIXELS = 256 * 256;
  private static final int SOFTWARE_VERTEX_COST = 32;

  record Update(boolean fullDraw, List<Area> areas) {}

  static final Update FULL = new Update(true, List.of());
  static final Update UNCHANGED = new Update(false, List.of());

  record Area(int left, int top, int right, int bottom) {
    long pixels() {
      return (long) (right - left) * (bottom - top);
    }

    Area union(Area other) {
      return new Area(
          Math.min(left, other.left), Math.min(top, other.top),
          Math.max(right, other.right), Math.max(bottom, other.bottom));
    }
  }

  /**
   * Compare the visible area of overlapping boxes with the work to copy and update the window.
   * For a scene without a scrim allow two window areas, plus vertex work for each replay.
   * With a scrim we already copy the window. Count just the overlay, including shadows, against
   * the area budget for a partial draw and one replay. Require a minimum amount of work
   * to cover the extra pass even on small targets.
   */
  static boolean worthSaving(Scene scene, int width, int height, float scale) {
    Scene.Backdrop scrim = scene.backdrop();
    double window = (double) width * height;
    double vertices = (double) SOFTWARE_VERTEX_COST * scene.count();
    double pixels = scrim == null ? 2 * window + vertices * MAX_AREAS : window / 3 + vertices;
    double remainingArea = Math.max(MIN_PAINTED_PIXELS, pixels) / ((double) scale * scale);
    float right = width / scale;
    float bottom = height / scale;
    for (int i = scrim == null ? 0 : scrim.instances(); i < scene.count(); i++) {
      int kind = scene.getInt(i, Scene.KIND);
      if (kind == Scene.RECT || (scrim != null && kind == Scene.SHADOW)) {
        int clip = scene.clipOf(i);
        remainingArea -= span(scene, i, clip, Scene.X, Scene.WIDTH, right)
            * span(scene, i, clip, Scene.Y, Scene.HEIGHT, bottom);
        if (remainingArea <= 0) {
          return true;
        }
      }
    }
    return false;
  }

  private static double span(Scene scene, int i, int clip, int position, int size, float edge) {
    float start = scene.get(i, position);
    float from = scene.clipGet(clip, position);
    float low = Math.max(0, Math.max(start, from));
    float high =
        Math.min(edge, Math.min(start + scene.get(i, size), from + scene.clipGet(clip, size)));
    return Math.max(0, high - low);
  }

  private final int width;
  private final int height;
  private final float scale;
  private final long budget;
  private final long replayCost;
  private final List<Area> areas = new ArrayList<>();

  private BackdropDamage(int width, int height, float scale, long instances) {
    this.width = width;
    this.height = height;
    this.scale = scale;
    budget = (long) width * height / 3;
    // Each scissor still runs the vertex shader on every instance. Count that work in
    // pixels too, so very dense scenes favor fewer areas or a single full draw.
    replayCost = Math.max((long) width * height / 64, instances / 2);
  }

  /**
   * The areas to clear and redraw, or {@link #FULL} to draw directly. Only for complete runs
   * with the same clips and atlas contents, without images, custom shaders or blur.
   */
  static Update between(
      MemorySegment before, MemorySegment after, int width, int height, float scale) {
    BackdropDamage damage = new BackdropDamage(width, height, scale, after.byteSize() / STRIDE);
    if (!damage.collect(before, after)) {
      return FULL;
    }
    long cost = 0;
    for (Area area : damage.areas) {
      cost += area.pixels() + damage.replayCost;
    }
    return cost <= damage.budget ? new Update(false, List.copyOf(damage.areas)) : FULL;
  }

  /**
   * Skip equal runs. When a label gains a digit or a meter loses a segment, look a few
   * instances ahead for the next run. Any alignment is safe as long as every skipped or
   * replaced instance contributes its bounds, in both the old and the new scene.
   */
  private boolean collect(MemorySegment before, MemorySegment after) {
    long old = 0;
    long now = 0;
    int changes = 0;
    while (true) {
      long difference =
          MemorySegment.mismatch(before, old, before.byteSize(), after, now, after.byteSize());
      if (difference < 0) {
        return true;
      }
      long same = difference - difference % STRIDE;
      old += same;
      now += same;
      if (old == before.byteSize()) {
        return includeTail(after, now, changes);
      }
      if (now == after.byteSize()) {
        return includeTail(before, old, changes);
      }
      int shift = alignment(before, old, after, now);
      int removed = shift == 0 ? 1 : Math.max(0, shift);
      int added = shift == 0 ? 1 : Math.max(0, -shift);
      changes += removed + added;
      if (changes > MAX_CHANGES || !include(before, old, removed) || !include(after, now, added)) {
        return false;
      }
      old += removed * STRIDE;
      now += added * STRIDE;
    }
  }

  /** Appended or removed instances count against the same limit as the changes before them. */
  private boolean includeTail(MemorySegment data, long from, int changes) {
    long count = (data.byteSize() - from) / STRIDE;
    return count <= MAX_CHANGES - changes && include(data, from, (int) count);
  }

  /** Positive for a removal, negative for an insertion, zero to replace one instance. */
  private static int alignment(MemorySegment before, long old, MemorySegment after, long now) {
    int removed = ahead(before, old, after, now);
    if (removed != 0) {
      return removed;
    }
    int added = ahead(after, now, before, old);
    if (added != 0) {
      return -added;
    }
    // A longer label can shift everything after it. Try one more pair, the instances
    // equally far from the end. Both runs still have at least one instance.
    long extra = (before.byteSize() - old) - (after.byteSize() - now);
    if (Math.abs(extra) <= LOOKAHEAD * STRIDE || Math.abs(extra) > MAX_CHANGES * STRIDE) {
      return 0;
    }
    old += Math.max(0, extra);
    now += Math.max(0, -extra);
    return MemorySegment.mismatch(before, old, old + STRIDE, after, now, now + STRIDE) < 0
        ? (int) (extra / STRIDE)
        : 0;
  }

  private static int ahead(MemorySegment data, long from, MemorySegment other, long at) {
    for (int i = 1; i <= LOOKAHEAD; i++) {
      long offset = from + i * STRIDE;
      if (offset + STRIDE > data.byteSize()) {
        break;
      }
      if (MemorySegment.mismatch(data, offset, offset + STRIDE, other, at, at + STRIDE) < 0) {
        return i;
      }
    }
    return 0;
  }

  private boolean include(MemorySegment data, long offset, int count) {
    for (int i = 0; i < count; i++) {
      Area area = bounds(data, offset + i * STRIDE);
      if (area == null) {
        return false;
      }
      if (area.left < area.right && area.top < area.bottom && !merge(area)) {
        return false;
      }
    }
    return true;
  }

  private boolean merge(Area area) {
    for (int i = areas.size() - 1; i >= 0; i--) {
      Area other = areas.get(i);
      Area both = area.union(other);
      if (both.pixels() <= area.pixels() + other.pixels() + replayCost) {
        areas.remove(i);
        area = both;
      }
    }
    // More merges can lower the total cost, but they can only enlarge this area.
    if (areas.size() >= MAX_AREAS || area.pixels() + replayCost > budget) {
      return false;
    }
    areas.add(area);
    return true;
  }

  /**
   * Enclose the quad from vs_main, before clipping. Glyph sizes are physical. A shadow reaches
   * three deviations past its box, a line extends half its width past both ends, and bands have
   * four heights. For other kinds, including either half of a gradient, give up on the partial draw.
   */
  private Area bounds(MemorySegment data, long at) {
    float x = data.get(JAVA_FLOAT, at + Scene.X);
    float y = data.get(JAVA_FLOAT, at + Scene.Y);
    float right = data.get(JAVA_FLOAT, at + Scene.WIDTH);
    float bottom = data.get(JAVA_FLOAT, at + Scene.HEIGHT);
    switch (data.get(JAVA_INT, at + Scene.KIND)) {
      case Scene.GLYPH, Scene.COLOR_GLYPH -> {
        int size = data.get(JAVA_INT, at + Scene.ATLAS_SIZE);
        float left = (float) Math.floor(x * scale + 0.5f);
        float top = (float) Math.floor(y * scale + 0.5f);
        return pixels(left, top, left + (size & 0xFFFF), top + (size >>> 16));
      }
      case Scene.RECT -> {
        right += x;
        bottom += y;
      }
      case Scene.SHADOW -> {
        // The box already includes offset and spread. Include the pixel's variance as in vs_main.
        float sigma = data.get(JAVA_FLOAT, at + Scene.SIGMA);
        float reach = 3 * (float) Math.sqrt(sigma * sigma + 1 / (12 * scale * scale));
        // Even a small visible slice of a very large blur can lose precision at its edge.
        if (reach * scale > Math.max(width, height)) {
          return null;
        }
        right = x + right + reach;
        bottom = y + bottom + reach;
        x -= reach;
        y -= reach;
      }
      case Scene.LINE -> {
        float half = data.get(JAVA_FLOAT, at + Scene.LINE_WIDTH) / 2;
        if (!(half > 0)) {
          return null;
        }
        float left = Math.min(x, right) - half;
        float top = Math.min(y, bottom) - half;
        right = Math.max(x, right) + half;
        bottom = Math.max(y, bottom) + half;
        x = left;
        y = top;
      }
      case Scene.BAND -> {
        float from = data.get(JAVA_FLOAT, at + Scene.BOTTOM1);
        float to = data.get(JAVA_FLOAT, at + Scene.BOTTOM2);
        float top = Math.min(Math.min(y, bottom), Math.min(from, to));
        bottom = Math.max(Math.max(y, bottom), Math.max(from, to));
        y = top;
      }
      default -> {
        return null;
      }
    }
    float pad = 1 / scale;
    return pixels(
        (x - pad) * scale, (y - pad) * scale, (right + pad) * scale, (bottom + pad) * scale);
  }

  private Area pixels(float left, float top, float right, float bottom) {
    if (!Float.isFinite(left)
        || !Float.isFinite(top)
        || !Float.isFinite(right)
        || !Float.isFinite(bottom)) {
      return null;
    }
    // Leave one physical pixel for rounding in the vertex shader.
    return new Area(
        (int) Math.clamp(Math.floor(left) - 1, 0, width),
        (int) Math.clamp(Math.floor(top) - 1, 0, height),
        (int) Math.clamp(Math.ceil(right) + 1, 0, width),
        (int) Math.clamp(Math.ceil(bottom) + 1, 0, height));
  }
}
