package com.rethinkj.ui;

import java.util.Objects;

/**
 * A user-provided WGSL fragment shader painted as an element's background ({@link
 * Background#shader(Shader, float[], Background)}).
 *
 * <p>The WGSL source must define one function:
 *
 * <pre>{@code
 * fn shade(position: vec2f, size: vec2f) -> vec4f
 * }</pre>
 *
 * <ul>
 *   <li>{@code position} is the pixel's center in logical pixels from the top-left corner of the
 *       element's padding box (inside its border).
 *   <li>{@code size} is the width and height of the padding box in logical pixels.
 *   <li>The return value is a straight (non-premultiplied) sRGB color with channels in {@code
 *       0..1}; values outside {@code 0..1} are clamped.
 *   <li>{@code shade} must not {@code discard}: that would drop the element's fill and border in
 *       that pixel too. Return a transparent color instead.
 *   <li>Up to 16 floats passed to {@link Background#shader} are available in the framework-declared
 *       uniform {@code values: array<vec4f, 4>}, where {@code values[0].x} is the first float,
 *       {@code values[0].y} the second, and so on; unused entries are {@code 0.0}.
 * </ul>
 *
 * <p>The framework converts the returned color from sRGB to linear light, premultiplies it by its
 * alpha, mixes it over the element's {@link El#fill}, and masks it to the element's rounded inner
 * corners, border, arc, clip and opacity, just as a gradient background is masked. On the CPU
 * renderer and in headless mode, the shader is not run and the {@link Background.Program#fallback}
 * background is drawn instead.
 *
 * <p>The WGSL source is compiled on the GPU the first time the shader is drawn for a target format
 * and cached by its source text. It is compiled together with the renderer's own WGSL, so names of
 * its own besides {@code shade} need a prefix that keeps them apart. Invalid WGSL throws a {@link com.rethinkj.ui.gpu.GpuException}
 * carrying the shader compiler's message.
 *
 * @param source the WGSL source defining {@code fn shade(position: vec2f, size: vec2f) -> vec4f}
 */
public record Shader(String source) {

  public Shader {
    Objects.requireNonNull(source, "source");
    if (source.isBlank()) {
      throw new IllegalArgumentException("A shader's WGSL source must not be blank.");
    }
  }
}
