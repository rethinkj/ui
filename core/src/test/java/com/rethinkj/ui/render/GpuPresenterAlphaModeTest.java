package com.rethinkj.ui.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.rethinkj.ui.gpu.Surface.AlphaMode;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link GpuPresenter#alphaMode} choice for opaque and transparent surfaces; needs no natives. */
class GpuPresenterAlphaModeTest {

  @Test
  void choosesAlphaModeForOpaqueAndTransparentSurfaces() {
    // Opaque: OPAQUE if offered, else AUTO.
    assertEquals(
        AlphaMode.OPAQUE,
        GpuPresenter.alphaMode(List.of(AlphaMode.OPAQUE, AlphaMode.PREMULTIPLIED), false));
    assertEquals(AlphaMode.AUTO, GpuPresenter.alphaMode(List.of(AlphaMode.PREMULTIPLIED), false));
    assertEquals(AlphaMode.AUTO, GpuPresenter.alphaMode(List.of(), false));

    // Transparent: PREMULTIPLIED, then INHERIT, then AUTO.
    assertEquals(
        AlphaMode.PREMULTIPLIED,
        GpuPresenter.alphaMode(
            List.of(AlphaMode.OPAQUE, AlphaMode.INHERIT, AlphaMode.PREMULTIPLIED, AlphaMode.AUTO),
            true));
    assertEquals(
        AlphaMode.INHERIT,
        GpuPresenter.alphaMode(List.of(AlphaMode.OPAQUE, AlphaMode.INHERIT, AlphaMode.AUTO), true));
    assertEquals(
        AlphaMode.AUTO, GpuPresenter.alphaMode(List.of(AlphaMode.OPAQUE, AlphaMode.AUTO), true));

    // Transparent fails if only OPAQUE (or no supported transparent mode) is offered.
    assertThrows(
        IllegalStateException.class, () -> GpuPresenter.alphaMode(List.of(AlphaMode.OPAQUE), true));
    assertThrows(
        IllegalStateException.class,
        () -> GpuPresenter.alphaMode(List.of(AlphaMode.OPAQUE, AlphaMode.UNPREMULTIPLIED), true));
    assertThrows(IllegalStateException.class, () -> GpuPresenter.alphaMode(List.of(), true));
  }
}
