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

  /** Whether this is the same backdrop as last time, remembering this one if it changed. */
  boolean unchanged(Scene scene, TextureView target, float scale, long budget) {
    Scene.Backdrop next = scene.backdrop();
    long dataSize = (long) next.instances() * Scene.STRIDE;
    long clipSize = (long) next.clips() * Scene.CLIP_STRIDE;
    MemorySegment data = scene.data().asSlice(0, dataSize);
    MemorySegment table = scene.clips().asSlice(0, clipSize);
    if (fits(target)
        && this.scale == scale
        && next.equals(end)
        && MemorySegment.mismatch(bytes, 0, dataSize, data, 0, dataSize) == -1
        && MemorySegment.mismatch(bytes, dataSize, dataSize + clipSize, table, 0, clipSize) == -1
        && sameImages(scene.images())) {
      return true;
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
    return false;
  }

  private boolean sameImages(List<Image> current) {
    for (int i = 0; i < images.size(); i++) {
      if (images.get(i) != current.get(i)) {
        return false;
      }
    }
    return true;
  }
}
