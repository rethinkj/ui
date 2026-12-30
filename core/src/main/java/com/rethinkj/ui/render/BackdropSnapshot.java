package com.rethinkj.ui.render;

import com.rethinkj.ui.Image;
import com.rethinkj.ui.gpu.TextureFormat;
import com.rethinkj.ui.gpu.TextureView;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.List;

/**
 * The saved part of the last scene. An app refills one scene in place, so keep
 * the bytes themselves. Instances name clips and images by index; both tables matter too.
 */
final class BackdropSnapshot {
  private Scene.Backdrop end;
  private Scene.Backdrop scrim;
  private MemorySegment bytes = MemorySegment.NULL;
  private List<Image> images = List.of();
  private float scale;
  private int width;
  private int height;
  private TextureFormat format;

  void invalidate() {
    end = null;
  }

  private boolean fits(TextureView target) {
    return width == target.width() && height == target.height() && format == target.format();
  }

  private boolean matches(TextureView target, float scale) {
    return end != null && this.scale == scale && fits(target);
  }

  /** A fading scrim changes the entire window. Choose the saved part again once it settles. */
  private boolean sameScrim(Scene scene) {
    long old = (long) (scrim.instances() - 1) * Scene.STRIDE;
    long now = (long) (scene.backdrop().instances() - 1) * Scene.STRIDE;
    return MemorySegment.mismatch(
            bytes, old, old + Scene.STRIDE, scene.data(), now, now + Scene.STRIDE)
        < 0;
  }

  /** Keep drawing the overlay separately while the same scrim is visible. */
  boolean backgroundOnly(Scene scene, TextureView target, float scale) {
    return scrim != null && scrim.equals(end) && matches(target, scale) && sameScrim(scene);
  }

  /** The part selected by the last update, which may have stopped at the scrim. */
  int instances() {
    return end.instances();
  }

  /** Remember this backdrop and determine how much of the previous one can be reused. */
  BackdropDamage.Update update(
      Scene scene,
      Scene.Backdrop next,
      TextureView target,
      float scale,
      long budget,
      boolean ready) {
    Scene.Backdrop current = scene.backdrop();
    boolean comparable = matches(target, scale);
    boolean overlay =
        comparable && scrim != null && current != null && next.instances() > current.instances();
    // Include the overlay only over a still background at capture time. Once saved,
    // small changes on either side of the scrim can share the same partial draw.
    int fixed = overlay && !ready ? current.instances() : 0;
    BackdropDamage.Update change =
        comparable ? compare(scene, end, next, fixed) : BackdropDamage.FULL;
    if (overlay && change.fullDraw() && sameScrim(scene)) {
      // Try the dimmed background on its own. Before the first capture there are
      // no saved pixels to discard, so we can compare just the two backgrounds.
      next = current;
      if (!ready) {
        change = compare(scene, scrim, current, 0);
      }
    }
    scrim = current;
    if (change != BackdropDamage.UNCHANGED || !next.equals(end)) {
      remember(scene, next, target, scale, budget);
    }
    return change;
  }

  private BackdropDamage.Update compare(
      Scene scene, Scene.Backdrop previous, Scene.Backdrop next, int fixedInstances) {
    if (!sameTables(scene, previous, next)) {
      return BackdropDamage.FULL;
    }
    MemorySegment before = bytes.asSlice(0, (long) previous.instances() * Scene.STRIDE);
    MemorySegment data = scene.data().asSlice(0, (long) next.instances() * Scene.STRIDE);
    long first = before.mismatch(data);
    if (first < 0) {
      return BackdropDamage.UNCHANGED;
    }
    if (first < (long) fixedInstances * Scene.STRIDE || previous.images() != 0) {
      return BackdropDamage.FULL;
    }
    return BackdropDamage.between(before, data, width, height, scale);
  }

  private void remember(
      Scene scene, Scene.Backdrop next, TextureView target, float scale, long budget) {
    long dataSize = (long) next.instances() * Scene.STRIDE;
    long clipSize = (long) next.clips() * Scene.CLIP_STRIDE;
    invalidate();
    width = target.width();
    height = target.height();
    format = target.format();
    this.scale = scale;
    if (bytes.byteSize() < dataSize + clipSize || bytes.byteSize() > budget) {
      long grown = Math.max(dataSize + clipSize, 2 * bytes.byteSize());
      bytes = Arena.ofAuto().allocate(Math.min(grown, budget));
    }
    bytes.copyFrom(scene.data().asSlice(0, dataSize));
    bytes.asSlice(dataSize).copyFrom(scene.clips().asSlice(0, clipSize));
    images = next.images() == 0 ? List.of() : List.copyOf(scene.images().subList(0, next.images()));
    end = next;
  }

  private boolean sameTables(Scene scene, Scene.Backdrop previous, Scene.Backdrop next) {
    if (previous.clips() != next.clips() || previous.images() != next.images()) {
      return false;
    }
    // Even when comparing just the backgrounds, the clips follow all the saved instances.
    long offset = (long) end.instances() * Scene.STRIDE;
    MemorySegment table = scene.clips().asSlice(0, (long) next.clips() * Scene.CLIP_STRIDE);
    if (bytes.asSlice(offset, table.byteSize()).mismatch(table) != -1) {
      return false;
    }
    List<Image> current = scene.images();
    for (int i = 0; i < previous.images(); i++) {
      if (images.get(i) != current.get(i)) {
        return false;
      }
    }
    return true;
  }
}
