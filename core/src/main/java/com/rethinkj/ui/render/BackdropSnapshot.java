package com.rethinkj.ui.render;

import com.rethinkj.ui.Image;
import com.rethinkj.ui.gpu.TextureFormat;
import com.rethinkj.ui.gpu.TextureView;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.List;

/**
 * The part of the last scene drawn through a scrim. An app refills one scene in place, so keep
 * the bytes themselves. Instances name clips and images by index; both tables matter too.
 */
final class BackdropSnapshot {
  private Scene.Backdrop end;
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

  /** Remember this backdrop and determine how much of the previous one can be reused. */
  BackdropDamage.Update update(Scene scene, TextureView target, float scale, long budget) {
    Scene.Backdrop next = scene.backdrop();
    long dataSize = (long) next.instances() * Scene.STRIDE;
    long clipSize = (long) next.clips() * Scene.CLIP_STRIDE;
    MemorySegment data = scene.data().asSlice(0, dataSize);
    MemorySegment table = scene.clips().asSlice(0, clipSize);
    BackdropDamage.Update change = BackdropDamage.FULL;
    if (end != null && fits(target) && this.scale == scale && sameTables(scene, table)) {
      MemorySegment before = bytes.asSlice(0, (long) end.instances() * Scene.STRIDE);
      if (before.mismatch(data) == -1) {
        return BackdropDamage.UNCHANGED;
      }
      if (end.images() == 0) {
        change = BackdropDamage.between(before, data, width, height, scale);
      }
    }
    invalidate();
    width = target.width();
    height = target.height();
    format = target.format();
    this.scale = scale;
    if (bytes.byteSize() < dataSize + clipSize || bytes.byteSize() > budget) {
      long grown = Math.max(dataSize + clipSize, 2 * bytes.byteSize());
      bytes = Arena.ofAuto().allocate(Math.min(grown, budget));
    }
    bytes.copyFrom(data);
    bytes.asSlice(dataSize).copyFrom(table);
    images = next.images() == 0 ? List.of() : List.copyOf(scene.images().subList(0, next.images()));
    end = next;
    return change;
  }

  private boolean sameTables(Scene scene, MemorySegment table) {
    Scene.Backdrop next = scene.backdrop();
    if (end.clips() != next.clips() || end.images() != next.images()) {
      return false;
    }
    // The clips follow the previous instances, whose count may differ from this frame's.
    long offset = (long) end.instances() * Scene.STRIDE;
    if (bytes.asSlice(offset, table.byteSize()).mismatch(table) != -1) {
      return false;
    }
    List<Image> current = scene.images();
    for (int i = 0; i < images.size(); i++) {
      if (images.get(i) != current.get(i)) {
        return false;
      }
    }
    return true;
  }
}
