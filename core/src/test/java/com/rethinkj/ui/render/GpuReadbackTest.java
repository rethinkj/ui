package com.rethinkj.ui.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

class GpuReadbackTest {

  @Test
  void convertsPaddedRowsToStraightAlphaInLinearLight() {
    int stride = GpuRenderer.bytesPerRow(3);
    ByteBuffer stored = ByteBuffer.allocate(2 * stride);
    stored.putInt(0x20406080).putInt(0x20406040).putInt(0x60402080);
    stored.position(stride);
    stored.putInt(0xABCDEF00).putInt(0xABCDEFFF).putInt(0x000D0101);

    Pixels image = GpuRenderer.straight(stored.array(), 3, 2);

    assertEquals(0x802F5A85, image.argb(0, 0));
    assertEquals(0x40447DB6, image.argb(1, 0));
    assertEquals(0x80855A2F, image.argb(2, 0));
    assertEquals(0, image.argb(0, 1));
    assertEquals(0xFFABCDEF, image.argb(1, 1));
    assertEquals(0x0100FF4F, image.argb(2, 1));
  }
}
