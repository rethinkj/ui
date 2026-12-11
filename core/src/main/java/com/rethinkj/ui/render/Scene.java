package com.rethinkj.ui.render;

import com.rethinkj.ui.Background;
import com.rethinkj.ui.Band;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Image;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Scrollbars;
import com.rethinkj.ui.Segment;
import com.rethinkj.ui.Shader;
import com.rethinkj.ui.Shadow;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.Text;
import com.rethinkj.ui.Vector;
import com.rethinkj.ui.text.Atlas;
import com.rethinkj.ui.text.GlyphRun;
import com.rethinkj.ui.text.TextRendering;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * What to draw, as a flat list of instances in draw order and a table of clips. Both live in
 * native memory in a fixed layout, so the same bytes can be uploaded to the GPU; every renderer
 * reads this format. All numbers are 32 bits wide, in the byte order of the machine, and all
 * positions are window coordinates in logical pixels, x to the right and y down.
 *
 * <p>An instance is {@link #STRIDE} bytes, twenty-four 4-byte slots, and is one of twelve kinds,
 * told apart by the u32 at {@link #KIND}: a rounded rectangle ({@link #RECT}, 0), a glyph ({@link
 * #GLYPH}, 1), a shadow ({@link #SHADOW}, 2), an image ({@link #IMAGE}, 3), a line segment ({@link
 * #LINE}, 4), a squiggly underline ({@link #SQUIGGLE}, 5), a color glyph ({@link #COLOR_GLYPH}, 6),
 * a rounded rectangle with a gradient ({@link #GRADIENT}, 7), that gradient's stops ({@link
 * #STOPS}, 8), a rounded rectangle whose fill is drawn by a custom {@link Shader} on the GPU
 * ({@link #SHADER}, 9), a backdrop blur ({@link #BLUR}, 10) or a band between two lines ({@link
 * #BAND}, 11). All kinds share one ordered list, so boxes, text, shadows, images, lines, bands,
 * squiggles and blurs overlap in the order of the tree. The
 * byte offsets are the constants below. A rounded rectangle with a fill and a border:
 *
 * <pre>
 *  0  x            f32   left edge of the rectangle
 *  4  y            f32   top edge
 *  8  width        f32
 * 12  height       f32
 * 16  radius       f32   the top left corner's radius; renderers clamp each corner's to half the
 *                        shorter side
 * 20  borderWidth  f32   the top side's border, inside the rectangle, 0 for none
 * 24  clip         u32   index into the clip table, 0 for not clipped (an integer, not a float)
 * 28  kind         u32   0, RECT
 * 32  fill         f32 x 4   r, g, b, a
 * 48  border       f32 x 4   r, g, b, a
 * 64  radii        f32 x 3   the top right, bottom right and bottom left corners' radii
 * 76  arcStart     f32   where the arc starts, in turns clockwise from the top, from 0 to 1
 * 80  borders      f32 x 3   the right, bottom and left sides' borders
 * 92  arcGap       f32   the part of a turn the arc leaves out, 0 for none, 1 for all
 * </pre>
 *
 * <p>As a WGSL storage buffer that is {@code array<Instance>} with {@code struct Instance { rect:
 * vec4f, radius: f32, border_width: f32, clip: u32, kind: u32, fill: vec4f, border: vec4f, radii:
 * vec4f, borders: vec4f }}, the arc's start in {@code radii.w} and its gap in {@code borders.w}.
 * The instance was 64 bytes until corners and sides got values of their own: six more floats do
 * not fit into the sixteen slots, which a rectangle fills, and a table of shapes beside the clips
 * would cost a binding, an index and a second read per pixel to save 32 bytes per instance, a few
 * hundred kilobytes in a frame of thousands. The first 64 bytes kept their meaning, so a glyph has
 * nothing after them.
 *
 * <p>A rectangle's coverage of a pixel is that of its rounded rectangle, the radius of the corner
 * on the pixel's side of the center ({@code x > 0} right, {@code y > 0} below) standing for all
 * four. The fill shows inside the rectangle moved in by each side's border; a side of width 0 moves
 * it out by one physical pixel instead, so that the smoothed edge of a side without a border shows
 * no border color. That inner rectangle's corners have a radius across of {@code max(0, r -
 * left or right)} and one from top to bottom of {@code max(0, r - top or bottom)}, with the
 * borders' widths, 0 for a side without one, as CSS has it, each at most half the inner
 * rectangle's side; a corner whose two differ is a quarter of an
 * ellipse, whose distance renderers take as {@code (k - 1) k / |q / r|} with {@code q} the point
 * from the ellipse's center over its radii and {@code k = |q|}, the first-order distance. With
 * every border as wide, the inner rectangle is the outer one moved in by that width and its corners
 * are circles.
 *
 * <p>A rectangle with a gap above 0 ({@link El#arc}) shows only within an arc around its center:
 * its coverage is multiplied by the arc's, so a round one with a border is a ring cut off square at
 * both ends, and one with a fill a pie. A gap of 1 or more draws nothing. The arc has its bisector
 * at {@code b = (start + sweep / 2)} turns and half the angle {@code h = sweep / 2} turns, with
 * {@code sweep = 1 - gap}. For a pixel at {@code p} from the center, in logical pixels, {@code x =
 * |p.x cos(b) + p.y sin(b)|} is how far it lies to either side of the bisector and {@code y = p.x
 * sin(b) - p.y cos(b)} how far along it, {@code sin} and {@code cos} of turns. With {@code s =
 * sin(h)} and {@code c = max(cos(h), 0)}, for an arc of at most half a turn ({@code gap >= 0.5},
 * which every renderer decides on the stored gap, not on {@code cos(h)}, whose sign at half a turn
 * may round either way):
 *
 * <pre>
 * near     = -x c + y s   when x s + y c &gt;= 0, else -|p|   the edge on the pixel's side
 * far      =  x c + y s   when y c - x s &gt;= 0, else |p|    the other edge
 * edge(d)  = clamp(0.5 + d scale, 0, 1)
 * arc      = max(edge(near) + edge(far) - 1, 0)
 * </pre>
 *
 * <p>A wider arc is 1 less the coverage of its gap, which is narrower: the same with {@code -y} for
 * {@code y} and {@code max(-cos(h), 0)} for {@code c}. So each edge is smoothed as a straight one,
 * and an arc or a gap thinner than a pixel takes about as much of a pixel as it lies over, so that
 * a ring at 1 % shows a faint sliver and one at 99 % a faint gap, not a line of half coverage.
 * {@code sin} and {@code cos} are the angle brought into a quarter turn around 0 and then the terms
 * of their series up to {@code x^11} and {@code x^12}: arithmetic only, as for {@code erf} below,
 * so that every renderer computes the same edges far from the center. Near the center, where the
 * ramps of the edges meet and neither formula holds, the coverage is {@code sweep} up to half a
 * physical pixel away and the formula's from {@code sqrt(1/2)} of one on, as far as the four pixels
 * around a center on their corners lie: {@code sweep + (arc - sweep) clamp((2 |p| scale - 1) /
 * (sqrt(2) - 1), 0, 1)}. So it changes continuously with the pixel and with the sweep, also where
 * an arc becomes wider than half a turn, and a pie of an even size in physical pixels gets its
 * edges' coverage at its center, not a blend towards the sweep.
 *
 * <p>A glyph: a bitmap of coverage in an atlas page, drawn one texel to one physical pixel.
 *
 * <pre>
 *  0  x            f32   left edge of the bitmap on screen; x * scale is a whole number
 *  4  y            f32   top edge; y * scale is a whole number
 *  8  width        f32   the bitmap's width in texels / scale
 * 12  height       f32   its height in texels / scale
 * 16  atlas        u32   the bitmap's top left texel in its page: x | y &lt;&lt; 16
 * 20  atlasSize    u32   the bitmap's size in texels: width | height &lt;&lt; 16
 * 24  clip         u32   as for a rectangle
 * 28  kind         u32   1, GLYPH
 * 32  color       f32 x 4   r, g, b, a of the text
 * 48  page         u32   index into {@link #pages}
 * 52  lightShare   f32   0 to 1, how the coverage is corrected, see below
 * 56  darkGamma    f32   the exponent for text darker than its background, 1 or more
 * 60  lightGamma   f32   the exponent for text lighter than its background, 1 or more
 * </pre>
 *
 * <p>As WGSL: {@code struct Glyph { rect: vec4f, atlas: u32, atlas_size: u32, clip: u32, kind:
 * u32, color: vec4f, page: u32, light_share: f32, dark_gamma: f32, light_gamma: f32 }}, also 64
 * bytes; one shader can read both kinds from one buffer as {@code Instance} and {@code bitcast} the
 * slots that differ. {@code scale} is the physical pixels per logical pixel the renderer draws at.
 * The text was shaped and placed for it, so {@code x * scale} and {@code y * scale} round to the
 * physical pixel of the bitmap's top left texel, and the size in texels equals the size times the
 * scale: texel {@code (atlas.x + i, atlas.y + j)} covers physical pixel {@code (round(x * scale) +
 * i, round(y * scale) + j)}. It is read as it is, never filtered or resampled, and every texel
 * outside the bitmap but next to it is 0.
 *
 * <p>A texel holds coverage {@code a} from 0 to 1 ({@code r8unorm}). Text darker than its
 * background is thickened and lighter text thinned, as {@link TextRendering} explains; {@code
 * lightShare} says which, 0 for darker, 1 for lighter, and between for a blend of the two when the
 * background is not known:
 *
 * <pre>
 * dark     = 1 - pow(1 - a, darkGamma)
 * light    = pow(a, lightGamma)
 * coverage = mix(dark, light, lightShare) * clip coverage
 * output   = color * coverage, blended as a rectangle's fill
 * </pre>
 *
 * <p>A color glyph: a premultiplied RGBA bitmap in a color atlas page ({@link #colorPages}), drawn
 * one texel to one physical pixel in its own colors, with the alpha of the text color times the
 * element's opacity and no coverage correction. It shares the 64-byte layout of {@link #GLYPH}:
 *
 * <pre>
 *  0  x            f32   left edge of the bitmap on screen; x * scale is a whole number
 *  4  y            f32   top edge; y * scale is a whole number
 *  8  width        f32   the bitmap's width in texels / scale
 * 12  height       f32   its height in texels / scale
 * 16  atlas        u32   the bitmap's top left texel in its page: x | y &lt;&lt; 16
 * 20  atlasSize    u32   the bitmap's size in texels: width | height &lt;&lt; 16
 * 24  clip         u32   as for a rectangle
 * 28  kind         u32   6, COLOR_GLYPH
 * 32  color       f32 x 4   the alpha of the text color times the opacity, as o, o, o, o
 * 48  page         u32   index into {@link #colorPages}
 * 52  ...          as for a glyph, not read
 * </pre>
 *
 * <p>A texel is premultiplied linear color encoded to 8-bit sRGB and linear alpha ({@code
 * rgba8unorm}), as {@link Image} stores it, read as it is without filtering:
 *
 * <pre>
 * texel  = (linear(r), linear(g), linear(b), a)
 * output = texel * color * clip coverage, blended as a rectangle's fill
 * </pre>
 *
 * <p>A shadow ({@link El#shadow}): a rounded rectangle blurred with a Gaussian, as one layer of
 * CSS's {@code box-shadow}. The slots are a rectangle's, with the deviation in place of the border
 * width and no border:
 *
 * <pre>
 *  0  x            f32   left edge of the shape: the element's border box moved by the shadow's
 *                        offset and grown by its spread
 *  4  y            f32   top edge
 *  8  width        f32
 * 12  height       f32
 * 16  radius       f32   the top left corner's radius; renderers clamp each to half the shorter
 *                        side
 * 20  sigma        f32   the Gaussian's standard deviation, half the blur radius, 0 or more
 * 24  clip         u32   as for a rectangle
 * 28  kind         u32   2, SHADOW
 * 32  color       f32 x 4   r, g, b, a
 * 48  cutout      f32 x 4   the element's border box (x, y, width, height) to cut out of the
 *                           shadow when the element's fill is not opaque, or 0 for no cut
 * 64  radii       f32 x 3   the other corners' radii, as for a rectangle
 * 76  unused      f32       0
 * 80  cutRadii    f32 x 4   the cutout box's corner radii (top left, top right, bottom right,
 *                           bottom left), clamped to half its shorter side, or 0
 * </pre>
 *
 * <p>Its coverage of a pixel is the Gaussian around the pixel's center integrated over the shape,
 * with the pixel's own extent added to the blur: a box one physical pixel wide has the variance
 * 1/12 of a Gaussian, so the deviation is {@code s = sqrt(sigma^2 + 1 / (12 scale^2))}, and a
 * shadow without blur gets an edge about as soft as a rectangle's. With {@code P(t) = (1 + erf(t /
 * (s sqrt 2))) / 2}, the Gaussian's mass below {@code t}, the mass of a band of half width {@code
 * a} around the shape's center seen from {@code t} is {@code M(t, a) = P(t + a) - P(t - a)}. For a
 * pixel at {@code x, y} from the center of a shape of half size {@code w, h} and radius {@code r},
 * the shape is two boxes crossed, of half sizes {@code w, h - r} and {@code w - r, h}, whose blur
 * is exact, and four quarter disks at their corners:
 *
 * <pre>
 * coverage = M(x, w) M(y, h - r) + M(x, w - r) M(y, h) - M(x, w - r) M(y, h - r)
 *          + Q(x - (w - r), y - (h - r)) + Q(-x - (w - r), y - (h - r))
 *          + Q(x - (w - r), -y - (h - r)) + Q(-x - (w - r), -y - (h - r)),  at most 1
 * </pre>
 *
 * <p>{@code Q(u, v)} is the blur of the quarter disk of radius {@code r} at the origin towards
 * {@code +x, +y}, from the point {@code u, v}: 0 when the point is more than {@code 3 s} from the
 * disk's square, else the part of its height from {@code max(v - 3 s, 0)} to {@code min(v + 3 s,
 * r)} cut into eight slices of equal height, each the Gaussian's exact mass across the slice times
 * its mass along the disk's extent at the slice's middle height {@code m}: {@code (P(top - v) -
 * P(bottom - v)) (P(sqrt(r^2 - m^2) - u) - P(-u))}. {@code erf} is Abramowitz and Stegun's 7.1.28,
 * {@code 1 - (1 + 0.0705230784 a + 0.0422820123 a^2 + 0.0092705272 a^3 + 0.0001520143 a^4 +
 * 0.0002765672 a^5 + 0.0000430638 a^6)^-16} for {@code a = min(|x|, 4)}, with the sign of {@code
 * x}: within 3e-7 of it, and with nothing but arithmetic, so that the renderers need no {@code
 * exp}. Square corners are exact; the slices put rounded ones within 0.006 of the true blur in the
 * cases {@code ShadowTest} measures. Renderers draw a shadow over its shape grown by {@code 3 s} on
 * every side and leave out the rest, at most 0.14 % of its color.
 *
 * <p>A shape whose corners have different radii is the whole box with each rounded corner's square
 * of side {@code r} taken away and its quarter disk added back, in the order top left, top right,
 * bottom right, bottom left: {@code M(x, w) M(y, h) + sum over the corners with r > 0 of (Q(u, v) -
 * (P(w - x') - P(w - r - x')) (P(h - y') - P(h - r - y')))}, where {@code x', y'} is the point
 * mirrored into the corner's quadrant ({@code x' = -x} at the left, {@code y' = -y} at the top),
 * {@code u = x' - (w - r)} and {@code v = y' - (h - r)}; at most 1. That is the same blur as the
 * crossed boxes, which renderers keep for four equal radii.
 *
 * <p>When {@code cutout}'s width and height are positive, renderers multiply the shadow's coverage
 * by {@code 1 - cutoutCoverage}, where {@code cutoutCoverage} is a rounded rectangle's coverage of
 * {@code cutout} with {@code cutRadii}, so the shadow is cut out inside the element's border box
 * as in CSS and does not show through a translucent fill.
 *
 * <p>A backdrop blur ({@link El#backdropBlur}): blurs everything already drawn into the image
 * behind a rounded rectangle with a separable Gaussian over physical pixels (in linear
 * premultiplied RGBA). The slots are a rectangle's, with the deviation in {@link #SIGMA} and the
 * element's and its ancestors' opacity in {@code fill.a} ({@code FILL + 12}):
 *
 * <pre>
 *  0  x            f32   left edge of the shape: the element's border box as drawn
 *  4  y            f32   top edge
 *  8  width        f32
 * 12  height       f32
 * 16  radius       f32   the top left corner's radius; renderers clamp each to half the shorter
 *                        side
 * 20  sigma        f32   the Gaussian's standard deviation in logical pixels, half the blur radius
 * 24  clip         u32   as for a rectangle
 * 28  kind         u32   10, BLUR
 * 32  fill        f32 x 4   0, 0, 0, opacity (the element's and its ancestors', from 0 to 1)
 * 48  unused      f32 x 4   0
 * 64  radii       f32 x 3   the other corners' radii, as for a rectangle
 * 76  unused      f32 x 5   0
 * </pre>
 *
 * <p>With physical deviation {@code s = min(sigma * scale, 64)} and kernel radius {@code n =
 * ceil(3 s)}, both computed in 32-bit floats: if {@code s} or {@code opacity} is 0 or the shape is empty, renderers draw
 * nothing. Otherwise they convolve the image drawn so far horizontally, then vertically, with
 * normalized Gaussian weights {@code w(k) = exp(-k^2 / (2 s^2)) / sum_{j=-n}^{n} exp(-j^2 / (2
 * s^2))} for {@code k = -n..n}, clamping samples outside the image to the nearest edge pixel, and
 * replace each pixel {@code p} inside the shape and its clip with {@code mix(frame(p), blurred(p),
 * coverage(p) * opacity)}, where {@code coverage(p)} is a rectangle's rounded-corner coverage
 * times its clip coverage. The horizontal pass runs over the shape's columns and its rows grown by
 * {@code n} pixels above and below so the vertical pass has all of its inputs. Capping {@code s} at
 * 64 physical pixels keeps the kernel bounded so a huge radius cannot stall a frame.
 *
 * <p>An image ({@link El#image}): the texels of an {@link Image}, mapped onto a rectangle.
 *
 * <pre>
 *  0  x            f32   left edge of the rectangle the image's texels map onto
 *  4  y            f32   top edge
 *  8  width        f32
 * 12  height       f32
 * 16  size         u32   level 0's size in texels: width | height &lt;&lt; 16
 * 20  levels       u32   the number of levels, {@link Image#levels}
 * 24  clip         u32   as for a rectangle
 * 28  kind         u32   3, IMAGE
 * 32  color       f32 x 4   the opacity, o, o, o, o, that multiplies every texel; when {@code
 *                        mask} is 1, r, g, b, a of the mask color, linear premultiplied with
 *                        opacity
 * 48  image        u32   index into {@link #images}
 * 52  mask         u32   1 to fill the image's alpha shape with {@code color}, 0 for its own
 *                        colors
 * 56  unused       f32 x 10  0
 * </pre>
 *
 * <p>As WGSL it is read as an {@code Instance} too, with the size and the levels in the slots of
 * a glyph's atlas and atlas size. A texel is premultiplied linear color, as {@link Image} stores
 * it: red, green and blue decoded from sRGB, alpha divided by 255. The image is drawn where the
 * rectangle and its clip are, with the coverage of the rectangle with square corners and of its
 * clip, as a rectangle's: when {@code mask} is 1, {@code sample} becomes {@code (sample.a,
 * sample.a, sample.a, sample.a)} so {@code output = sample.a * color * coverage}; otherwise {@code
 * output = sample * color * coverage}, blended as a fill. A
 * rounded element gets a clip entry of where its rectangle shows its fill, with the border's inner
 * elliptic corners, and one whose image, {@link Image.Fit#COVER covering} it, reaches beyond its
 * content box gets a clip of its content box with square corners inside that.
 *
 * <p>The sample at a pixel, with {@code (px, py)} its center in physical pixels, {@code s} the
 * scale, {@code (w0, h0)} level 0's size and {@code (W, H) = (width s, height s)} the rectangle's
 * size in physical pixels:
 *
 * <pre>
 * one to one, when |W - w0| &lt; 0.001, |H - h0| &lt; 0.001 and x s and y s lie within 0.001 of a
 * whole number: the texel (floor(px) - floor(x s + 0.5), floor(py) - floor(y s + 0.5)) of level
 * 0, read as it is, clamped into the level
 *
 * otherwise:
 * ratio    = (w0 / W, h0 / H)                       texels per physical pixel
 * (u, v)   = ((px - x s) ratio.x, (py - y s) ratio.y)  the point on level 0, in texels
 * lod      = log2(max(ratio.x, ratio.y))
 * sample   = bilinear(0)                               when lod &lt;= 0, magnified
 *          = bilinear(levels - 1)                      when floor(lod) &gt;= levels - 1
 *          = mix(bilinear(k), bilinear(k + 1), lod - k) with k = floor(lod) otherwise
 * bilinear(k): on level k of (wk, hk), the point (u wk / w0 - 0.5, v hk / h0 - 0.5), its four
 *          texels around it clamped into the level, mixed by the fractions across, then down
 * </pre>
 *
 * <p>That is trilinear filtering of levels the image computed itself (see {@link Image}), with
 * the same formula in every renderer: it is continuous in the point and in {@code lod}, so the
 * small differences between the CPU's doubles and the GPU's floats move a pixel by little. A
 * photo shown at a fraction of its size samples the levels near its texels' size, and so neither
 * flickers as it moves nor frays at its edges.
 *
 * <p>A line segment ({@link El#segments}): a capsule, the points within half its width of the
 * straight line between two points.
 *
 * <pre>
 *  0  x1           f32   one end
 *  4  y1           f32
 *  8  x2           f32   the other end
 * 12  y2           f32
 * 16  width        f32   more than 0
 * 20  unused       f32   0
 * 24  clip         u32   as for a rectangle
 * 28  kind         u32   4, LINE
 * 32  color       f32 x 4   r, g, b, a
 * 48  unused       f32 x 12  0
 * </pre>
 *
 * <p>As WGSL it is read as an {@code Instance}, its ends in {@code rect} and its width in the
 * slot of a rectangle's radius. For a pixel whose center is {@code p}, with {@code a} and {@code
 * b} the ends, {@code d} is its distance from the line between them and {@code coverage(t) =
 * clamp(0.5 - t scale, 0, 1)} a rectangle's ramp:
 *
 * <pre>
 * when |p - a| &lt;= |p - b|, from a:
 * t        = clamp(dot(p - a, b - a) / dot(b - a, b - a), 0, 1), or 0 when a = b
 * d        = |p - a - (b - a) t|
 * otherwise the same from b, so that a far end costs no precision near the other:
 * t        = clamp(dot(p - b, a - b) / dot(b - a, b - a), 0, 1), or 0 when a = b
 * d        = |p - b + (b - a) t|
 * coverage = (coverage(d - width / 2) - coverage(d + width / 2)) * clip coverage
 * output   = color * coverage, blended as a rectangle's fill
 * </pre>
 *
 * <p>That is the part of a pixel-wide window across the pixel's center that the line covers, so a
 * line thinner than a pixel takes about as much of it as it lies over, never a whole pixel at its
 * middle; from a pixel wide on, the second term is 0 and its edges are a rectangle's. Renderers
 * draw it over the box around its ends grown by half its width and a physical pixel.
 *
 * <p>A band between two lines ({@link El#bands}): from {@code x1} to {@code x2}, what lies
 * between the line from {@code x1, top1} to {@code x2, top2} and the one from {@code x1, bottom1}
 * to {@code x2, bottom2}, whichever is above.
 *
 * <pre>
 *  0  x1           f32   left end
 *  4  top1         f32   one line's y at x1
 *  8  x2           f32   right end, more than x1
 * 12  top2         f32   that line's y at x2
 * 16  bottom1      f32   the other line's y at x1
 * 20  bottom2      f32   and at x2
 * 24  clip         u32   as for a rectangle
 * 28  kind         u32   11, BAND
 * 32  color       f32 x 4   r, g, b, a
 * 48  fade         f32   1 to fade to transparent at the bottom, else 0
 * 52  unused       f32 x 11  0
 * </pre>
 *
 * <p>As WGSL it is read as an {@code Instance}, {@code x1, top1, x2, top2} in {@code rect} and
 * the bottoms in {@code shape}. A pixel column belongs to it when {@code x1 * scale <= c < x2 *
 * scale}, with {@code c} the column's center in physical pixels and the products in 32-bit
 * floats, so that bands sharing an x meet without a seam or an overlap in every renderer. For a
 * pixel of such a column whose center is {@code p}, with {@code coverage(t) = clamp(0.5 - t
 * scale, 0, 1)}:
 *
 * <pre>
 * when p.x - x1 &lt;= x2 - p.x, from x1:
 * t        = clamp((p.x - x1) / (x2 - x1), 0, 1)
 * a        = top1 + (top2 - top1) t
 * b        = bottom1 + (bottom2 - bottom1) t
 * otherwise the same from x2, so that a far end costs no precision near the other:
 * t        = clamp((x2 - p.x) / (x2 - x1), 0, 1)
 * a        = top2 + (top1 - top2) t
 * b        = bottom2 + (bottom1 - bottom2) t
 * coverage = (coverage(p.y - max(a, b)) - coverage(p.y - min(a, b))) * clip coverage
 * if fading and a != b, multiply coverage by clamp((b - p.y) / (b - a), 0, 1)
 * output   = color * coverage, blended as a rectangle's fill
 * </pre>
 *
 * <p>That is how much of the pixel's height at the column's center lies between the lines, so the
 * top and bottom edges are smoothed and the sides are not. Renderers draw it over the box from
 * {@code x1} to {@code x2} and between its highest and lowest y, grown by a physical pixel.
 *
 * <p>A squiggly underline ({@link com.rethinkj.ui.Spans#squiggle}): a sine wave along {@code x}
 * between {@code x} and {@code x + width}, centered at {@code y}, antialiased by distance to the
 * curve.
 *
 * <pre>
 *  0  x            f32   left edge of the squiggle
 *  4  y            f32   vertical center of the wave
 *  8  width        f32   length of the squiggle, more than 0
 * 12  amplitude    f32   half the wave's height from trough to crest, 0 or more
 * 16  wavelength   f32   distance between crests, more than 0
 * 20  stroke       f32   thickness of the wave, more than 0
 * 24  clip         u32   as for a rectangle
 * 28  kind         u32   5, SQUIGGLE
 * 32  color       f32 x 4   r, g, b, a
 * 48  phase        f32   wave phase at x, in turns
 * 52  unused       f32 x 11  0
 * </pre>
 *
 * <p>As WGSL it is read as an {@code Instance}, its amplitude in {@code rect.w}, its wavelength
 * and stroke in {@code shape.xy} and its phase in {@code more.x}. For a pixel whose center is
 * {@code p}, with {@code (s, c)} the sine and cosine of {@code (p.x - x) / wavelength + phase}
 * turns (computed by the same series as an arc's) and {@code coverage(t) = clamp(0.5 - t scale, 0,
 * 1)}:
 *
 * <pre>
 * endCover = coverage(|p.x - (x + width / 2)| - width / 2)
 * waveY    = y + amplitude * s
 * slope    = 2 pi * amplitude / wavelength * c
 * d        = max(|p.y - waveY| / sqrt(1 + slope^2), |p.y - y| - amplitude)
 * coverage = (coverage(d - stroke / 2) - coverage(d + stroke / 2)) * endCover * clip coverage
 * output   = color * coverage, blended as a rectangle's fill
 * </pre>
 *
 * <p>The lower bound {@code |p.y - y| - amplitude} keeps the first-order distance valid outside
 * the wave's strip even for steep slopes, so coverage is 0 beyond {@code amplitude + stroke / 2}
 * and a physical pixel vertically and beyond {@code [x, x + width]} and a physical pixel
 * horizontally. Renderers draw it over that box.
 *
 * <p>A gradient or striped background ({@link Background.Linear}, {@link Background.Radial} or
 * {@link Background.Stripes} on {@link El#background(Background)}) is drawn as the fill of a
 * rounded rectangle, a {@link #GRADIENT}: one in the slots of a {@link #RECT}, drawn as one but
 * for its fill, which shows the gradient or stripes over the fill. Its {@link #STOPS} come right
 * after it and are not drawn by themselves; their positions are resolved on the element's padding
 * box. An image background ({@link Background.Picture}) is an ordinary {@link #IMAGE} instance
 * emitted right after the element's rectangle(s) and before its {@link El#image}, fitted in the
 * padding box and clipped to its inner corners:
 *
 * <pre>
 *  0  x1           f32   the start (linear), the center (radial) or the point nearest the origin
 *  4  y1           f32   where a stripe starts, as one does at the padding box's top left
 *                        (stripes), in logical pixels
 *  8  x2           f32   the end (linear), the horizontal radius (radial), more than 0, or the
 *                        unit normal across the stripes (stripes)
 * 12  y2           f32   the end (linear), the vertical radius (radial), more than 0, or the
 *                        unit normal across the stripes (stripes)
 * 16  shape        u32   LINEAR, 0, RADIAL, 1, or STRIPES, 2
 * 20  opacity      f32   the element's and its ancestors', which the rectangle's colors include
 * 24  clip         u32   0
 * 28  kind         u32   8, STOPS
 * 32  from        f32 x 4   r, g, b, a at the start, the center or of a stripe, without the opacity
 * 48  to          f32 x 4   r, g, b, a at the end or beyond the radii, without the opacity, or 0
 * 64  width        f32   the stripes' width in logical pixels (stripes), or 0
 * 68  period       f32   the stripes' width plus their gap in logical pixels (stripes), or 0
 * 72  unused      f32 x 6   0
 * </pre>
 *
 * <p>For the center {@code p} of a pixel, in logical pixels, the gradient's fill is:
 *
 * <pre>
 * linear:  d = (x2 - x1, y2 - y1),
 *          t = clamp(dot(p - (x1, y1), d) / dot(d, d), 0, 1), or 0 when dot(d, d) &lt;= 0
 *          s = t * t * (3 - 2 * t)
 * radial:  t = min(|((p.x - x1) / x2, (p.y - y1) / y2)|, 1)
 *          s = t * t * (3 - 2 * t)
 * stripes: u = dot(p - (x1, y1), (x2, y2)), h = 0.5 / scale, half a physical pixel,
 *          F(v) = floor(v / P) * W + clamp(v - floor(v / P) * P, 0, W) for width W and period P
 *          s = 1 - clamp((F(u + h) - F(u - h)) / (2 * h), 0, 1)
 * g        = from + (to - from) * s
 * fill     = g * opacity + rectangle's fill * (1 - g.a)
 * </pre>
 *
 * <p>A shader background ({@link Background.Program} on {@link El#background(Background)}) is a
 * {@link #SHADER} in the slots of a {@link #RECT}, carrying its index into {@link #shaders()}, the
 * count of fallback instances that immediately follow it, the element's opacity and its packed
 * border color in place of {@link #BORDER}:
 *
 * <pre>
 *  0  x            f32   left edge of the rectangle
 *  4  y            f32   top edge
 *  8  width        f32
 * 12  height       f32
 * 16  radius       f32   the top left corner's radius
 * 20  borderWidth  f32   the top side's border, inside the rectangle, 0 for none
 * 24  clip         u32   as for a rectangle
 * 28  kind         u32   9, SHADER
 * 32  fill         f32 x 4   r, g, b, a of the element's fill, linear premultiplied with opacity
 * 48  shaderIndex  u32   index into {@link #shaders()}
 * 52  fallback     u32   how many fallback instances immediately follow this one in bits 0-15,
 *                        and in bits 16-19 the sides (top, right, bottom, left) whose border
 *                        takes room but is not drawn: their color is transparent
 * 56  opacity      f32   the element's and its ancestors' opacity
 * 60  borderColor  u32   the border color as 0xAARRGGBB, or 0 for none
 * 64  radii        f32 x 3   the top right, bottom right and bottom left corners' radii
 * 76  arcStart     f32   as for a rectangle
 * 80  borders      f32 x 3   the right, bottom and left sides' borders; all four are the
 *                        layout's, also those of hidden sides
 * 92  arcGap       f32   as for a rectangle
 * </pre>
 *
 * <p>The CPU renderer ignores {@link #SHADER} and draws the fallback instances that follow it; the
 * GPU renderer draws the {@link #SHADER} with its compiled pipeline and uniform values, converts
 * {@code shade(position, size)} from straight sRGB to premultiplied linear color, mixes it over
 * {@code fill} with {@code opacity}, masks it by the rectangle's inner rounded corners, border,
 * arc and clip just as a {@link #GRADIENT} is masked, and skips the {@code fallback} instances.
 *
 * <p>Colors are linear and premultiplied by alpha, the opacity of the element and its ancestors
 * included. Blending happens in linear light, as in rune: that is what an sRGB render target does
 * on the GPU, and it keeps translucent edges from darkening. A pixel becomes {@code source + target
 * * (1 - source.a)}.
 *
 * <p>The clip table is {@link #clips()}, {@link #CLIP_STRIDE} bytes per entry: a rounded rectangle
 * outside of which an instance that refers to it is not drawn, and the entry it lies in.
 *
 * <pre>
 *  0  x        f32
 *  4  y        f32
 *  8  width    f32   0 or more; 0 clips everything away
 * 12  height   f32
 * 16  radii    f32 x 4   top left, top right, bottom right, bottom left, across
 * 32  parent   u32   the entry whose coverage this one's is taken with, an earlier one, or 0
 * 36  unused   u32 x 3   0
 * 48  radiiY   f32 x 4   top left, top right, bottom right, bottom left, from top to bottom
 * </pre>
 *
 * <p>As WGSL: {@code array<Clip>} with {@code struct Clip { rect: vec4f, radii: vec4f, parent:
 * u32, radii_y: vec4f }}, 64 bytes (WGSL aligns {@code radii_y} to offset 48). Each corner has a
 * radius across ({@code radii}) and one from top to bottom ({@code radiiY}); a corner whose two
 * differ is a quarter of an ellipse, measured by the same first-order distance as a rectangle's
 * inner fill. The scene scales each corner's pair down together to fit within half the clip's
 * width and height (making a corner with either radius 0 or less square), so a circular radius
 * becomes {@code min(r, width / 2, height / 2)}, and renderers clamp each axis to half the clip's
 * side. The table always has an entry 0, which stands for no clip: a rectangle from -1e9 to 1e9 on
 * both axes with radius 0 and no parent, so that applying it changes nothing and a renderer may
 * skip it or not.
 *
 * <p>A renderer computes how much of a pixel a rectangle covers, from 0 to 1, as the signed
 * distance from the pixel's center to the rectangle turned into a ramp one physical pixel wide
 * across the edge, and multiplies that by the same coverage of its clip; see {@link CpuRenderer}.
 * So the edge of a clip is smoothed like any other. A clip's coverage is that of its own rounded
 * rectangle, and then, as long as an entry has a parent other than 0 that comes before it, the
 * smaller of that and the parent's own coverage: the coverage of the intersection, whose signed
 * distance is the larger of the two.
 *
 * <p>An element whose overflow is not visible ({@link El#clip}, {@link El#scroll}) clips its
 * descendants, not itself, and a text element its text. When clips are nested, an entry's
 * rectangle is the intersection of the element's border box with the rectangle of the clip of its
 * ancestors, so that one entry per instance is enough to find its pixels. The intersection of two
 * rounded rectangles is not a rounded rectangle, so where the rounded corners of a clip around it
 * reach into that rectangle, as a card's around the square list that fills it, the entry's parent
 * is that clip; where they do not, which is nearly always, it has none and costs what a single
 * clip does. A corner that a clip around it cuts off has no radius, and where the element's own
 * rounded corner still shows, an entry of its whole box comes first as the parent. Instances that
 * lie entirely outside their clip's rectangle are left out.
 *
 * <p>A text element's glyphs come after its own fill and border. Its content box is snapped to
 * the physical pixel grid before the glyphs are placed: vertically to whole pixels, horizontally
 * to the grid of the glyph positions, quarter pixels at every scale (see {@link
 * com.rethinkj.ui.text.Font#shape}), or whole pixels at every scale for a font such as the icons
 * that is placed on {@link com.rethinkj.ui.text.Font#wholePixels whole pixels}. So text in a box
 * at a fractional position, moving or scrolled, is drawn from the same bitmaps as at a whole one.
 *
 * <p>Which correction a glyph gets depends on the background behind its text: the color set
 * with {@link El#textBackground}, or else the fills of the text element and its ancestors, each
 * over the ones before, as far as they reach an opaque one. With the background known, text with
 * a higher luminance than it is light, otherwise dark. Without it, the text color decides, biased
 * towards thickening: dark up to a CIE lightness L* of 60, light from 80, and a blend between.
 *
 * <p>A text field ({@link El#editable}) draws its text moved left by its {@link Text#scroll} and
 * clipped to its content box across and to its padding box from top to bottom, without rounded
 * corners; a {@link El#multiline multi-line} field, whose rows the text has already moved up by its
 * vertical scroll, to its content box both ways. Its selection is drawn as rectangles before the glyphs, and the line under a
 * composition and the caret after them, all ordinary rectangles with the field's clip and their
 * edges on whole physical pixels.
 *
 * <p>The thumbs of a scroll area's bars ({@link El#scrollbars}) are rounded rectangles too, drawn
 * after the area's children, where {@link El#horizontalBar} and {@link El#verticalBar} put them,
 * with the area's clip.
 *
 * <p>The focus ring is an ordinary instance too: a border {@link #RING} pixels wide just outside
 * the focused element's border box, or the element's {@link El#focusRingGap} beyond it, with each
 * rounded corner's radius grown by as much, drawn after the element and its children and clipped
 * like the element; the gap is the ring's transparent fill. Where the clips around the element or
 * the edges of the window (the root's box) would cut that ring, as around a grid that fills a
 * pane, the ring lies just inside the border box instead, with the element's radius, so that it
 * shows whole wherever the element does; when the element has a {@link El#focusRingGap} and the
 * color behind the element (the fills of its ancestors, as for text) is known, a strip of that
 * width in that color lies just inside the ring and under the element's content, as far as that
 * content leaves room on each side, so the ring stands out from a fill close to its own color. It is still clipped: an element
 * scrolled half out of its area shows half a ring, never one over what lies beside the area.
 *
 * <p>An element's backdrop blur comes right before its shadows (so it blurs neither its own
 * shadows nor its fill), followed by its shadows, the last of them first, so that the first lies
 * on top, as in CSS; all with the element's clip and opacity.
 *
 * <p>An element's bands and then its line segments come after its rectangle and its image and
 * before its text and children, in their order, from its border box as drawn, so they move with
 * its snapped edges, and in its segment space stretched over that box; with the clip it gives its
 * children and its opacity. The ends are not snapped.
 *
 * <p>A scene built for a scale ({@link #of(El, float)}) puts the boxes at rest on the physical
 * pixel grid: each edge of a border box at {@code round(x * scale)} physical pixels, halves up;
 * each side's border, the focus ring, its gap and sides of at most {@link #HAIRLINE} logical
 * pixels {@code max(1, floor(width * scale))} physical pixels wide; an edge on the content box of a parent with a
 * border on the inner edge of that border as drawn. Clips, shadows, thumbs (across their bar) and
 * the content boxes of text follow the snapped boxes. A box that a spring moves ({@link
 * El#isMoving}), and what is inside it, keeps its place between pixels. At scales 1 and 2 layout's
 * whole logical pixels are whole physical ones, and nothing moves.
 *
 * <p>Overlays ({@link El#overlay}) come after the whole tree, in the order of the root's {@link
 * El#shownOverlays}, each drawn as a tree of its own: from its position in the window, without
 * the clips or the opacity of its anchor's ancestors, with clips of its own. Before an overlay
 * with a {@link El#scrim}, a rectangle as large as clip entry 0 fills the window with it, at the
 * overlay's opacity. That is order and clip indices only, no other kind of instance.
 */
public final class Scene {

  /** Bytes per instance. */
  public static final int STRIDE = 24 * Float.BYTES;

  public static final int X = 0;
  public static final int Y = 4;
  public static final int WIDTH = 8;
  public static final int HEIGHT = 12;
  public static final int RADIUS = 16;
  public static final int BORDER_WIDTH = 20;
  public static final int CLIP = 24;
  public static final int KIND = 28;
  public static final int FILL = 32;
  public static final int BORDER = 48;
  public static final int RADIUS_TOP_RIGHT = 64;
  public static final int RADIUS_BOTTOM_RIGHT = 68;
  public static final int RADIUS_BOTTOM_LEFT = 72;
  public static final int BORDER_RIGHT = 80;
  public static final int BORDER_BOTTOM = 84;
  public static final int BORDER_LEFT = 88;
  public static final int ARC_START = 76;
  public static final int ARC_GAP = 92;

  /** The {@link #KIND} of a rounded rectangle. */
  public static final int RECT = 0;
  /** The {@link #KIND} of a glyph. */
  public static final int GLYPH = 1;
  /** The {@link #KIND} of a shadow. */
  public static final int SHADOW = 2;
  /** The {@link #KIND} of an image. */
  public static final int IMAGE = 3;
  /** The {@link #KIND} of a line segment. */
  public static final int LINE = 4;
  /** The {@link #KIND} of a squiggly underline. */
  public static final int SQUIGGLE = 5;
  /** The {@link #KIND} of a color glyph. */
  public static final int COLOR_GLYPH = 6;
  /**
   * The {@link #KIND} of a rounded rectangle whose fill shows a gradient over it, which the
   * {@link #STOPS} after it give.
   */
  public static final int GRADIENT = 7;
  /** The {@link #KIND} of the gradient of the {@link #GRADIENT} before it; drawn by itself never. */
  public static final int STOPS = 8;
  /**
   * The {@link #KIND} of a rounded rectangle whose fill is drawn by a custom {@link Shader} on the
   * GPU, followed by {@link #SHADER_FALLBACK} fallback instances for the CPU renderer.
   */
  public static final int SHADER = 9;
  /** The {@link #KIND} of a backdrop blur ({@link El#backdropBlur}). */
  public static final int BLUR = 10;
  /** The {@link #KIND} of a band between two lines ({@link El#bands}). */
  public static final int BAND = 11;

  /** Largest physical standard deviation of a {@link #BLUR}, in physical pixels. */
  static final float MAX_BLUR_SIGMA = 64;

  // The slots of a shader background that differ from a rectangle's (in place of BORDER).
  /** The slot of a {@link #SHADER} with its index into {@link #shaders()}, a u32. */
  public static final int SHADER_INDEX = 48;
  /**
   * The slot of a {@link #SHADER} with how many fallback instances follow it in its low 16 bits
   * and the sides whose border takes room but is not drawn above them, a u32.
   */
  public static final int SHADER_FALLBACK = 52;
  /** The slot of a {@link #SHADER} with the element's and its ancestors' opacity, an f32. */
  public static final int SHADER_OPACITY = 56;
  /** The slot of a {@link #SHADER} with its border color as 0xAARRGGBB, a u32 (0 for none). */
  public static final int SHADER_BORDER = 60;

  /** The slot of the {@link #STOPS} that says whether they are linear, radial or stripes. */
  public static final int GRADIENT_SHAPE = 16;
  /** The slot of the {@link #STOPS} with the opacity that the rectangle's colors include. */
  public static final int GRADIENT_OPACITY = 20;
  /** A linear gradient in {@link #GRADIENT_SHAPE}. */
  public static final int LINEAR = 0;
  /** An elliptical radial gradient in {@link #GRADIENT_SHAPE}. */
  public static final int RADIAL = 1;
  /** Repeating parallel stripes in {@link #GRADIENT_SHAPE}. */
  public static final int STRIPES = 2;
  /** The slot of {@link #STOPS} with the stripe width for {@link #STRIPES}, in logical pixels. */
  public static final int STRIPE_WIDTH = 64;
  /** The slot of {@link #STOPS} with the stripe period for {@link #STRIPES}, in logical pixels. */
  public static final int STRIPE_PERIOD = 68;

  // The slots of a squiggle that differ from a rectangle's.
  public static final int AMPLITUDE = 12;
  public static final int WAVELENGTH = 16;
  public static final int STROKE = 20;
  public static final int PHASE = 48;

  // The slots of a line segment that differ from a rectangle's: its other end and its width.
  public static final int X2 = 8;
  public static final int Y2 = 12;
  public static final int LINE_WIDTH = 16;

  // The slots of a band that differ from a line segment's: the other line's ends.
  public static final int BOTTOM1 = 16;
  public static final int BOTTOM2 = 20;
  public static final int BAND_FADE = 48;

  // The slots of an image that differ from a rectangle's.
  public static final int IMAGE_SIZE = 16;
  public static final int LEVELS = 20;
  public static final int IMAGE_INDEX = 48;
  public static final int IMAGE_MASK = 52;

  /** The slot of a shadow or backdrop blur that differs from a rectangle's: the Gaussian's deviation. */
  public static final int SIGMA = 20;

  // The slots of a shadow that carry the element's border box to cut out when its fill is not
  // opaque; width or height of 0 means no cut.
  public static final int SHADOW_CUT_X = 48;
  public static final int SHADOW_CUT_Y = 52;
  public static final int SHADOW_CUT_WIDTH = 56;
  public static final int SHADOW_CUT_HEIGHT = 60;
  /** The first of four slots holding a shadow cutout's corner radii (TL, TR, BR, BL). */
  public static final int SHADOW_CUT_RADII = 80;

  // The slots of a glyph that differ from a rectangle's.
  public static final int ATLAS = 16;
  public static final int ATLAS_SIZE = 20;
  public static final int COLOR = 32;
  public static final int PAGE = 48;
  public static final int LIGHT_SHARE = 52;
  public static final int DARK_GAMMA = 56;
  public static final int LIGHT_GAMMA = 60;

  /**
   * Bytes per entry of the clip table. Its fields are at {@link #X} to {@link #RADIUS}, the other
   * corners' radii across at {@code RADIUS + 4}, {@code + 8} and {@code + 12}, the parent at {@link
   * #CLIP_PARENT}, and the corners' radii from top to bottom at {@link #CLIP_RADII_Y} to {@code
   * CLIP_RADII_Y + 12}.
   */
  public static final int CLIP_STRIDE = 16 * Float.BYTES;

  /** The slot of a clip entry that holds the index of its parent, a u32. */
  public static final int CLIP_PARENT = 32;

  /**
   * The first of four slots of a clip entry that hold the corners' radii from top to bottom (top
   * left, top right, bottom right, bottom left).
   */
  public static final int CLIP_RADII_Y = 48;

  /** The width of the focus ring in logical pixels. */
  public static final float RING = 2;

  /**
   * The largest extent in logical pixels that a box's side is snapped as a hairline: as wide as
   * a border of that width (see {@link Scene}), not from edge to edge.
   */
  public static final float HAIRLINE = 2;

  private static final float NO_CLIP = 1e9f;
  // How far beyond the root a squiggle is drawn: within it a float holds a position to 1/500 px.
  private static final float FAR = 16384;
  private static final float[] NO_BORDER = new float[4];

  /** The sides in the order of a rectangle's borders. */
  private static final Side[] SIDES = {Side.TOP, Side.RIGHT, Side.BOTTOM, Side.LEFT};

  private static final float[] SQUARE = new float[4];

  private static final float[] SRGB_TO_LINEAR = new float[256];

  static {
    for (int i = 0; i < 256; i++) {
      SRGB_TO_LINEAR[i] = (float) Colors.linear(i / 255.0);
    }
  }

  private MemorySegment data = Arena.ofAuto().allocate(64L * STRIDE, Float.BYTES);
  private int count;
  // The slides of the element being added and its ancestors, which the scrollbars, laid out in
  // window coordinates, move by.
  private float slideX;
  private float slideY;
  private MemorySegment clips = Arena.ofAuto().allocate(8L * CLIP_STRIDE, Float.BYTES);
  private int clipCount;
  private El ring;
  private int ringColor;
  private float windowWidth = NO_CLIP; // the root's box, which the window shows
  private float windowHeight = NO_CLIP;
  private final Atlas atlas;
  private final TextRendering rendering;
  private float scale = Float.NaN; // physical pixels per logical one; NaN draws boxes unsnapped
  private final List<Image> images = new ArrayList<>();
  private final Map<Image, Integer> imageIndex = new IdentityHashMap<>();
  private final List<Background.Program> shaders = new ArrayList<>();
  private boolean hasBlur;
  // Vectors too large for an atlas page, rasterized as images; kept while the next frame draws
  // them.
  private Map<Raster, Image> rasters = new HashMap<>();
  private Map<Raster, Image> lastRasters = new HashMap<>();
  private long imageMemory = DEFAULT_IMAGE_MEMORY;

  /** The bytes of GPU memory a renderer keeps images in unless {@link #imageMemory} says. */
  public static final long DEFAULT_IMAGE_MEMORY = 256L << 20;

  /** An empty scene, for {@link #rect}; without text, so with an atlas of its own. */
  public Scene() {
    this(new Atlas(), TextRendering.platform());
    noClip();
  }

  private Scene(Atlas atlas, TextRendering rendering) {
    this.atlas = atlas;
    this.rendering = rendering;
  }

  private void noClip() {
    entry(-NO_CLIP, -NO_CLIP, 2 * NO_CLIP, 2 * NO_CLIP, SQUARE, SQUARE, 0);
  }

  /**
   * The scene of a tree that layout has placed. Elements that were not placed, or whose opacity
   * with that of their ancestors is 0, are left out, and so is what their ancestors clip away.
   */
  public static Scene of(El root) {
    return of(root, null, 0);
  }

  /**
   * The scene of a tree that layout has placed, for drawing at {@code scale}: its boxes at rest
   * are snapped to the physical pixel grid, see {@link Scene}.
   */
  public static Scene of(El root, float scale) {
    return of(root, null, 0, new Atlas(), TextRendering.platform(), scale);
  }

  /**
   * The scene of a tree with a focus ring around one of its elements, with glyphs in an atlas of
   * its own and the platform's {@link TextRendering}.
   *
   * @param ring the element with the ring, or null for none
   * @param ringColor the color of the ring as 0xAARRGGBB, unless the element sets its own ({@link
   *     El#focusRing(int)})
   */
  public static Scene of(El root, El ring, int ringColor) {
    return of(root, ring, ringColor, new Atlas(), TextRendering.platform());
  }

  /**
   * The scene of a tree, with its glyphs in {@code atlas}, rasterized as {@code rendering} says.
   * This starts a {@link Atlas#nextFrame frame} of the atlas, so the glyphs of an older scene of
   * the same atlas may be gone or lie in other pages: draw only the newest scene of an atlas.
   *
   * @param ring the element with the ring, or null for none
   * @param ringColor the color of the ring as 0xAARRGGBB, unless the element sets its own ({@link
   *     El#focusRing(int)})
   */
  public static Scene of(El root, El ring, int ringColor, Atlas atlas, TextRendering rendering) {
    return of(root, ring, ringColor, atlas, rendering, Float.NaN);
  }

  /**
   * The same, for drawing at {@code scale} physical pixels per logical pixel: the boxes at rest
   * are snapped to the physical pixel grid, as {@link Scene} says. Without a scale (NaN), every
   * box is drawn where layout put it.
   */
  public static Scene of(
      El root, El ring, int ringColor, Atlas atlas, TextRendering rendering, float scale) {
    return new Scene(atlas, rendering).refill(root, ring, ringColor, scale);
  }

  /**
   * Builds the scene of {@code root} in place of what this scene held, in the buffers it already
   * has, with its atlas and {@link TextRendering}. Once those buffers are large enough, refilling
   * the scene for each frame allocates no native memory. This starts a {@link Atlas#nextFrame
   * frame} of the atlas, drops the pages beyond its bytes that the frame did not use ({@link
   * Atlas#shrink}), takes the pages it dropped out of it ({@link Atlas#removeDropped}), and
   * overwrites what {@link #data()}, {@link #clips()}, {@link #images()} and {@link #shaders()}
   * returned before; {@link #imageMemory()} stays as set.
   *
   * @param ring the element with the focus ring, or null for none
   * @param ringColor the color of the ring as 0xAARRGGBB, unless the element sets its own ({@link
   *     El#focusRing(int)})
   * @param scale physical pixels per logical pixel, or NaN to draw boxes unsnapped
   * @return this scene
   */
  public Scene refill(El root, El ring, int ringColor, float scale) {
    data.asSlice(0, (long) count * STRIDE).fill((byte) 0); // as zeroed as a new allocation
    clips.asSlice(0, (long) clipCount * CLIP_STRIDE).fill((byte) 0);
    count = 0;
    clipCount = 0;
    slideX = 0; // also after a frame an exception cut short
    slideY = 0;
    images.clear();
    imageIndex.clear();
    shaders.clear();
    hasBlur = false;
    Map<Raster, Image> last = lastRasters;
    lastRasters = rasters;
    rasters = last;
    rasters.clear();
    noClip();
    this.scale = scale > 0 && Float.isFinite(scale) ? scale : Float.NaN;
    this.ring = ring;
    this.ringColor = ringColor;
    windowWidth = root.x() + root.width();
    windowHeight = root.y() + root.height();
    atlas.nextFrame();
    add(root, 0, 0, 1, 0, Float.NaN, 0, false, null);
    for (El overlay : root.shownOverlays()) {
      if (overlay.scrim() >>> 24 != 0 && overlay.opacity() > 0) {
        rect(
            -NO_CLIP,
            -NO_CLIP,
            2 * NO_CLIP,
            2 * NO_CLIP,
            0,
            0,
            overlay.scrim(),
            0,
            overlay.opacity(),
            0);
      }
      add(overlay, 0, 0, 1, 0, Float.NaN, 0, false, null);
    }
    atlas.shrink();
    movePages(GLYPH, atlas.removeDropped(false));
    movePages(COLOR_GLYPH, atlas.removeDropped(true));
    return this;
  }

  /** Moves the glyphs of a kind to the pages {@link Atlas#removeDropped} moved theirs to. */
  private void movePages(int kind, int[] moved) {
    for (int i = 0; moved.length > 0 && i < count; i++) {
      if (getInt(i, KIND) == kind) {
        data.set(ValueLayout.JAVA_INT, (long) i * STRIDE + PAGE, moved[getInt(i, PAGE)]);
      }
    }
  }

  /**
   * @param behind the luminance of what lies behind the element, NaN where it is not known
   * @param behindColor the opaque ARGB color behind the element, or 0 where it is not known
   * @param moving whether a spring moves an ancestor's box, so that this one is not snapped
   * @param box the parent's content box as layout put it and as drawn, null for a parent
   *     without a border, whose content box needs no mapping of its own
   */
  private void add(
      El el,
      float parentX,
      float parentY,
      float parentOpacity,
      int clip,
      float behind,
      int behindColor,
      boolean moving,
      ContentBox box) {
    // shortcut: opacity is multiplied into each instance, so overlapping descendants of a
    // translucent element show through each other; true group opacity needs an off-screen layer.
    float opacity = parentOpacity * el.opacity();
    if (!el.isPlaced() || opacity == 0) {
      return;
    }
    int first = count;
    int firstClip = clipCount;
    // where layout put it, and a slide drew it, which the children's positions add up from
    float x = parentX + el.x() + el.shownSlideX();
    float y = parentY + el.y() + el.shownSlideY();
    float outerSlideX = slideX;
    float outerSlideY = slideY;
    slideX += el.shownSlideX();
    slideY += el.shownSlideY();
    boolean free = moving || el.isMoving();
    // The box as drawn: its edges on whole physical pixels, unless a spring moves it.
    float left = x;
    float top = y;
    float width = el.width();
    float height = el.height();
    if (!free) {
      left = edgeX(x, box);
      top = edgeY(y, box);
      width = width > 0 && width <= HAIRLINE ? stroke(width) : edgeX(x + width, box) - left;
      height = height > 0 && height <= HAIRLINE ? stroke(height) : edgeY(y + height, box) - top;
    }
    float k = el.shownScale();
    float centerX = left + width / 2;
    float centerY = top + height / 2;
    int unscaled = 0;
    if (k != 1 && clip != 0) {
      // The ancestors' clip where the subtree sees it before scale() moves it, so that culling and
      // the clips inside are cut where the scaled subtree meets it.
      clip = entry(
          centerX + (clipGet(clip, X) - centerX) / k,
          centerY + (clipGet(clip, Y) - centerY) / k,
          clipGet(clip, WIDTH) / k,
          clipGet(clip, HEIGHT) / k,
          clipRadii(clip, RADIUS, k),
          clipRadii(clip, CLIP_RADII_Y, k),
          clipParent(clip));
      unscaled = clip;
    }
    float clipX = clipGet(clip, X);
    float clipY = clipGet(clip, Y);
    float clipRight = clipX + clipGet(clip, WIDTH);
    float clipBottom = clipY + clipGet(clip, HEIGHT);
    Style s = el.style();
    float[] borders = {
      stroke(el.border(Side.TOP)),
      stroke(el.border(Side.RIGHT)),
      stroke(el.border(Side.BOTTOM)),
      stroke(el.border(Side.LEFT))
    };
    boolean hasBorder = (borders[0] > 0 || borders[1] > 0 || borders[2] > 0 || borders[3] > 0)
        && el.borderColor() >>> 24 != 0;
    float[] radii = el.radii();
    boolean inside =
        left < clipRight && left + width > clipX && top < clipBottom && top + height > clipY;
    if (el.backdropBlur() > 0 && inside && width > 0 && height > 0) {
      blur(left, top, width, height, radii, el.backdropBlur() / 2, opacity, clip);
    }
    List<Shadow> shadows = el.shadows();
    boolean cutShadow = (el.fill() >>> 24) < 255 && width > 0 && height > 0;
    for (int i = shadows.size() - 1; i >= 0; i--) {
      shadow(shadows.get(i), left, top, width, height, radii, cutShadow, opacity, clip);
    }
    int[] colors = el.borderColors();
    // A transparent side is no border, as one transparent color is, and all of them none at all.
    boolean perSide = colors != null && (colors[0] | colors[1] | colors[2] | colors[3]) >>> 24 != 0;
    float[] shown = hasBorder ? borders : NO_BORDER; // the borders the rectangle draws
    if (perSide && inside) {
      float[] sides = borders.clone();
      for (int side = 0; side < 4; side++) {
        sides[side] = colors[side] >>> 24 != 0 ? sides[side] : 0;
      }
      shown = sides;
    }
    if (inside) {
      Background background = el.background();
      if (background instanceof Background.Program program) {
        int lastShader = shader(
            program, el, left, top, width, height, borders, shown, radii, colors, perSide,
            hasBorder, opacity, clip, free);
        int afterShader = count;
        paint(
            el,
            program.fallback(),
            left,
            top,
            width,
            height,
            borders,
            shown,
            radii,
            colors,
            perSide,
            hasBorder,
            opacity,
            clip,
            free);
        if (lastShader >= 0) {
          long slot = (long) lastShader * STRIDE + SHADER_FALLBACK;
          data.set(
              ValueLayout.JAVA_INT,
              slot,
              data.get(ValueLayout.JAVA_INT, slot) | (count - afterShader));
        }
      } else {
        paint(
            el,
            background,
            left,
            top,
            width,
            height,
            borders,
            shown,
            radii,
            colors,
            perSide,
            hasBorder,
            opacity,
            clip,
            free);
      }
    }
    int ringed = el != ring ? 0 : el.focusRing() != null ? el.focusRing() : ringColor;
    float ringWidth = stroke(RING);
    float gap = stroke(el.focusRingGap());
    float out = ringWidth + gap;
    // A clip or the window would cut the ring outside, as a pane does around a grid in it.
    boolean inset = ringed >>> 24 != 0
        && (left - out < Math.max(clipX, 0)
            || top - out < Math.max(clipY, 0)
            || left + width + out > Math.min(clipRight, windowWidth)
            || top + height + out > Math.min(clipBottom, windowHeight));
    if (inset
        && gap > 0
        && behindColor >>> 24 != 0
        && inside
        && width > 2 * ringWidth
        && height > 2 * ringWidth) {
      // The inner ring's gap, under the element's image and content, and on each side only as
      // far as that content leaves room.
      float[] room = new float[4];
      for (int c = 0; c < 4; c++) {
        room[c] = el.text() != null || el.image() != null || el.vector() != null
            ? borders[c] + el.padding(SIDES[c])
            : c % 2 == 0 ? height : width;
      }
      for (El child : el.children()) {
        if (child.isPlaced()) {
          room[0] = Math.min(room[0], child.y());
          room[1] = Math.min(room[1], el.width() - child.x() - child.width());
          room[2] = Math.min(room[2], el.height() - child.y() - child.height());
          room[3] = Math.min(room[3], child.x());
        }
      }
      float[] stripRadii = new float[4];
      float[] strip = new float[4];
      for (int c = 0; c < 4; c++) {
        stripRadii[c] = Math.max(0, radii[c] - ringWidth);
        // Whole physical pixels, rounded down, and one short of the content, whose glyphs can
        // reach a pixel beyond their line box, as the dots of an Ü do.
        float fit = Float.isNaN(scale)
            ? room[c] - ringWidth - 1
            : (float) ((Math.floor((room[c] - ringWidth) * (double) scale + 1e-3) - 1) / scale);
        strip[c] = Math.clamp(fit, 0, gap);
      }
      rect(
          left + ringWidth,
          top + ringWidth,
          width - 2 * ringWidth,
          height - 2 * ringWidth,
          stripRadii,
          strip,
          0,
          behindColor,
          opacity,
          clip);
    }
    if (el.image() != null && inside) {
      image(
          el.image(),
          el.fit(),
          el.maskColor(),
          left,
          top,
          width,
          height,
          borders[0] + el.padding(Side.TOP),
          borders[1] + el.padding(Side.RIGHT),
          borders[2] + el.padding(Side.BOTTOM),
          borders[3] + el.padding(Side.LEFT),
          shown,
          radii,
          opacity,
          clip,
          free);
    }
    if (el.vector() != null && inside) {
      vector(
          el.vector(),
          el.vectorColor(),
          el.fit(),
          left,
          top,
          width,
          height,
          borders[0] + el.padding(Side.TOP),
          borders[1] + el.padding(Side.RIGHT),
          borders[2] + el.padding(Side.BOTTOM),
          borders[3] + el.padding(Side.LEFT),
          shown,
          radii,
          opacity,
          clip,
          free);
    }
    int inner = clip;
    if (s.overflowX != Style.Overflow.VISIBLE || s.overflowY != Style.Overflow.VISIBLE) {
      inner = clip(left, top, left + width, top + height, radii, clip);
    }
    if (inner >= 0) { // else everything below is clipped away
      for (Band band : el.bands()) {
        band(band, el, left, top, width, height, opacity, inner);
      }
      for (Segment segment : el.segments()) {
        segment(segment, el, left, top, width, height, opacity, inner);
      }
      float content = contentBehind(el, opacity, behind);
      int contentColor = contentBehindColor(el, opacity, behindColor);
      if (el.text() != null) {
        for (El child : el.children()) {
          if (child.rangeBoxes() != null) {
            range(child, x, y, opacity, inner, clip, free);
          }
        }
        text(el, left, top, opacity, inner, clip, content);
      }
      ContentBox own = free ? null : contentBox(el, x, y, left, top, width, height);
      Text fieldText = el.text() != null && el.text().isField() ? el.text() : null;
      int blockClip = -2;
      for (El child : el.children()) {
        if (child.rangeBoxes() == null) {
          int childClip = inner;
          if (fieldText != null && fieldText.clipsToContent(child)) {
            if (blockClip == -2) {
              blockClip = fieldClip(el, left, top, inner);
            }
            if (blockClip < 0) {
              continue;
            }
            childClip = blockClip;
          }
          add(child, x, y, opacity, childClip, content, contentColor, free, own);
        }
      }
      if (fieldText != null && (!fieldText.blockSelection().isEmpty() || fieldText.hasHints())) {
        if (blockClip == -2) {
          blockClip = fieldClip(el, left, top, inner);
        }
        if (blockClip >= 0) {
          double scale = fieldText.scale();
          double boxLeft = (left + el.padding(Side.LEFT) + el.border(Side.LEFT)) * scale;
          double boxTop = (top + el.padding(Side.TOP) + el.border(Side.TOP)) * scale;
          double grid = fieldText.font().wholePixels() ? 1 : 4;
          boxLeft = Math.round(boxLeft * grid) / grid;
          boxTop = Math.round(boxTop);
          for (Text.Box tint : fieldText.blockSelection()) {
            box(tint, boxLeft, boxTop, scale, fieldText.selectionColor(), opacity, blockClip);
          }
          if (fieldText.hasHints() && fieldText.caret() != null) {
            box(
                fieldText.caret(),
                boxLeft,
                boxTop,
                scale,
                fieldText.caretColor(),
                opacity,
                blockClip);
          }
        }
      }
      if (el.scrollbars() != null) {
        thumb(el.horizontalBar(), false, el.scrollbars().radius(), opacity, inner, free);
        ticks(el, opacity, inner, free);
        thumb(el.verticalBar(), true, el.scrollbars().radius(), opacity, inner, free);
      }
    } else if (el.text() != null && near(el.text(), left, top, width, height, clip)) {
      // Glyphs of a field that never scrolls can still overhang into the enclosing clip.
      text(el, left, top, opacity, inner, clip, contentBehind(el, opacity, behind));
    }
    if (ringed >>> 24 != 0) {
      float l = left - out;
      float t = top - out;
      float r = left + width + out;
      float b = top + height + out;
      float[] ringRadii = new float[4];
      for (int c = 0; c < 4; c++) {
        ringRadii[c] = radii[c] > 0 ? radii[c] + out : 0;
      }
      if (inset) {
        l = left;
        t = top;
        r = left + width;
        b = top + height;
        ringRadii = radii;
      }
      if (l < clipRight && r > clipX && t < clipBottom && b > clipY) {
        rect(
            l,
            t,
            r - l,
            b - t,
            ringRadii,
            new float[] {ringWidth, ringWidth, ringWidth, ringWidth},
            0,
            ringed,
            opacity,
            clip);
      }
    }
    if (k != 1) {
      scale(first, firstClip, centerX, centerY, k, unscaled);
    }
    slideX = outerSlideX;
    slideY = outerSlideY;
  }

  /** The four corners' radii of a clip entry from {@code field} on, divided by {@code k}. */
  private float[] clipRadii(int clip, int field, float k) {
    float[] radii = new float[4];
    for (int c = 0; c < 4; c++) {
      radii[c] = clipGet(clip, field + 4 * c) / k;
    }
    return radii;
  }

  /**
   * Scales all instances in {@code [first, count)} and clips in {@code [firstClip, clipCount)} by
   * {@code k} around {@code cx, cy}. A clip whose parent lies outside the subtree gets {@code
   * unscaled}, the ancestors' clip it was cut against, as its parent, since {@link #reaching}
   * cannot compare it with the rounded clips further out, which are not scaled.
   */
  private void scale(int first, int firstClip, float cx, float cy, float k, int unscaled) {
    for (int i = first; i < count; i++) {
      long offset = (long) i * STRIDE;
      int kind = getInt(i, KIND);
      switch (kind) {
        case RECT, GRADIENT, SHADER -> {
          scalePoint(offset, X, Y, cx, cy, k);
          scaleFloat(offset, WIDTH, k);
          scaleFloat(offset, HEIGHT, k);
          scaleFloat(offset, RADIUS, k);
          scaleFloat(offset, RADIUS_TOP_RIGHT, k);
          scaleFloat(offset, RADIUS_BOTTOM_RIGHT, k);
          scaleFloat(offset, RADIUS_BOTTOM_LEFT, k);
          scaleFloat(offset, BORDER_WIDTH, k);
          scaleFloat(offset, BORDER_RIGHT, k);
          scaleFloat(offset, BORDER_BOTTOM, k);
          scaleFloat(offset, BORDER_LEFT, k);
        }
        case SHADOW, BLUR -> {
          scalePoint(offset, X, Y, cx, cy, k);
          scaleFloat(offset, WIDTH, k);
          scaleFloat(offset, HEIGHT, k);
          scaleFloat(offset, RADIUS, k);
          scaleFloat(offset, RADIUS_TOP_RIGHT, k);
          scaleFloat(offset, RADIUS_BOTTOM_RIGHT, k);
          scaleFloat(offset, RADIUS_BOTTOM_LEFT, k);
          scaleFloat(offset, SIGMA, k);
          if (kind == SHADOW) {
            scalePoint(offset, SHADOW_CUT_X, SHADOW_CUT_Y, cx, cy, k);
            scaleFloat(offset, SHADOW_CUT_WIDTH, k);
            scaleFloat(offset, SHADOW_CUT_HEIGHT, k);
            for (int c = 0; c < 4; c++) {
              scaleFloat(offset, SHADOW_CUT_RADII + 4 * c, k);
            }
          }
        }
        case IMAGE -> {
          scalePoint(offset, X, Y, cx, cy, k);
          scaleFloat(offset, WIDTH, k);
          scaleFloat(offset, HEIGHT, k);
        }
        case LINE -> {
          scalePoint(offset, X, Y, cx, cy, k);
          scalePoint(offset, X2, Y2, cx, cy, k);
          scaleFloat(offset, LINE_WIDTH, k);
        }
        case BAND -> {
          scalePoint(offset, X, Y, cx, cy, k);
          scalePoint(offset, X2, Y2, cx, cy, k);
          scalePoint(offset, BOTTOM1, BOTTOM2, cy, cy, k); // both are y
        }
        case SQUIGGLE -> {
          scalePoint(offset, X, Y, cx, cy, k);
          scaleFloat(offset, WIDTH, k);
          scaleFloat(offset, AMPLITUDE, k);
          scaleFloat(offset, WAVELENGTH, k);
          scaleFloat(offset, STROKE, k);
        }
        case STOPS -> {
          int shape = getInt(i, GRADIENT_SHAPE);
          scalePoint(offset, X, Y, cx, cy, k);
          if (shape == LINEAR) {
            scalePoint(offset, X2, Y2, cx, cy, k);
          } else if (shape == RADIAL) {
            scaleFloat(offset, WIDTH, k);
            scaleFloat(offset, HEIGHT, k);
          } else if (shape == STRIPES) {
            scaleFloat(offset, STRIPE_WIDTH, k);
            scaleFloat(offset, STRIPE_PERIOD, k);
          }
        }
        case GLYPH, COLOR_GLYPH -> {
          // shortcut: glyphs and icons keep their rasterized size and only move their centers, so
          // they are up to 1 - k too large mid-animation; rasterize at the scaled size if it shows.
          float halfW = data.get(ValueLayout.JAVA_FLOAT, offset + WIDTH) / 2;
          float halfH = data.get(ValueLayout.JAVA_FLOAT, offset + HEIGHT) / 2;
          float gx = cx + k * (data.get(ValueLayout.JAVA_FLOAT, offset + X) + halfW - cx) - halfW;
          float gy = cy + k * (data.get(ValueLayout.JAVA_FLOAT, offset + Y) + halfH - cy) - halfH;
          if (!Float.isNaN(scale)) {
            gx = Math.round(gx * scale) / scale;
            gy = Math.round(gy * scale) / scale;
          }
          put(offset + X, gx);
          put(offset + Y, gy);
        }
        default -> throw new AssertionError("unknown instance kind " + kind);
      }
    }
    for (int c = firstClip; c < clipCount; c++) {
      long offset = (long) c * CLIP_STRIDE;
      if (unscaled != 0 && c != unscaled && clipParent(c) < firstClip) {
        clips.set(ValueLayout.JAVA_INT, offset + CLIP_PARENT, unscaled);
      }
      clips.set(ValueLayout.JAVA_FLOAT, offset + X, cx + k * (clipGet(c, X) - cx));
      clips.set(ValueLayout.JAVA_FLOAT, offset + Y, cy + k * (clipGet(c, Y) - cy));
      for (int field = WIDTH; field < CLIP_PARENT; field += 4) { // the size and radii across
        clips.set(ValueLayout.JAVA_FLOAT, offset + field, clipGet(c, field) * k);
      }
      for (int field = CLIP_RADII_Y; field < CLIP_STRIDE; field += 4) {
        clips.set(ValueLayout.JAVA_FLOAT, offset + field, clipGet(c, field) * k);
      }
    }
  }

  private void scalePoint(long offset, int xField, int yField, float cx, float cy, float k) {
    put(offset + xField, cx + k * (data.get(ValueLayout.JAVA_FLOAT, offset + xField) - cx));
    put(offset + yField, cy + k * (data.get(ValueLayout.JAVA_FLOAT, offset + yField) - cy));
  }

  private void scaleFloat(long offset, int field, float k) {
    put(offset + field, data.get(ValueLayout.JAVA_FLOAT, offset + field) * k);
  }

  /** Cuts the last instance to the element's {@link El#arc}, if it has one. */
  private void arc(El el) {
    if (el.arcSweep() < 1) {
      long last = (long) (count - 1) * STRIDE;
      put(last + ARC_START, el.arcStart() - (float) Math.floor(el.arcStart()));
      put(last + ARC_GAP, 1 - el.arcSweep());
    }
  }

  /**
   * A line of an element from its border box's top left corner at {@code left, top}, unless it is
   * transparent or lies outside its clip.
   */
  private void segment(
      Segment segment,
      El el,
      float left,
      float top,
      float width,
      float height,
      float opacity,
      int clip) {
    float x1 = left + stretch(segment.x1(), width, el.segmentSpaceWidth());
    float y1 = top + stretch(segment.y1(), height, el.segmentSpaceHeight());
    float x2 = left + stretch(segment.x2(), width, el.segmentSpaceWidth());
    float y2 = top + stretch(segment.y2(), height, el.segmentSpaceHeight());
    // What the renderers draw: half the width and a pixel beyond the ends, under 2 logical
    // pixels at scales from 0.5.
    float reach = segment.width() / 2 + 2;
    float clipX = clipGet(clip, X);
    float clipY = clipGet(clip, Y);
    if (segment.color() >>> 24 == 0
        || Math.min(x1, x2) - reach >= clipX + clipGet(clip, WIDTH)
        || Math.max(x1, x2) + reach <= clipX
        || Math.min(y1, y2) - reach >= clipY + clipGet(clip, HEIGHT)
        || Math.max(y1, y2) + reach <= clipY) {
      return;
    }
    long offset = next();
    put(offset + X, x1);
    put(offset + Y, y1);
    put(offset + X2, x2);
    put(offset + Y2, y2);
    put(offset + LINE_WIDTH, segment.width());
    put(offset + LINE_WIDTH + 4, 0);
    data.set(ValueLayout.JAVA_INT, offset + CLIP, clip);
    data.set(ValueLayout.JAVA_INT, offset + KIND, LINE);
    color(offset + COLOR, segment.color(), opacity);
    for (int slot = COLOR + 16; slot < STRIDE; slot += 4) {
      put(offset + slot, 0);
    }
    count++;
  }

  /**
   * A coordinate of a {@link El#segmentSpace} {@code space} wide stretched over {@code size}
   * logical pixels, or the coordinate itself without a space; in doubles, so that what meets in
   * the space meets on the screen.
   */
  private static float stretch(float value, float size, float space) {
    return space > 0 ? (float) ((double) value * size / space) : value;
  }

  private void band(
      Band band, El el, float left, float top, float width, float height, float opacity, int clip) {
    float x1 = left + stretch(band.x1(), width, el.segmentSpaceWidth());
    float x2 = left + stretch(band.x2(), width, el.segmentSpaceWidth());
    float top1 = top + stretch(band.top1(), height, el.segmentSpaceHeight());
    float top2 = top + stretch(band.top2(), height, el.segmentSpaceHeight());
    float bottom1 = top + stretch(band.bottom1(), height, el.segmentSpaceHeight());
    float bottom2 = top + stretch(band.bottom2(), height, el.segmentSpaceHeight());
    float clipX = clipGet(clip, X);
    float clipY = clipGet(clip, Y);
    // A smoothed edge and a clip's reach a physical pixel, under 2 logical pixels from scale 0.5.
    if (band.color() >>> 24 == 0
        || !(x2 > x1)
        || !(Float.isFinite(x1)
            && Float.isFinite(x2)
            && Float.isFinite(top1)
            && Float.isFinite(top2)
            && Float.isFinite(bottom1)
            && Float.isFinite(bottom2)) // stretched beyond a float
        || x1 - 2 >= clipX + clipGet(clip, WIDTH)
        || x2 + 2 <= clipX
        || Math.min(Math.min(top1, top2), Math.min(bottom1, bottom2)) - 2
            >= clipY + clipGet(clip, HEIGHT)
        || Math.max(Math.max(top1, top2), Math.max(bottom1, bottom2)) + 2 <= clipY) {
      return;
    }
    long offset = next();
    put(offset + X, x1);
    put(offset + Y, top1);
    put(offset + X2, x2);
    put(offset + Y2, top2);
    put(offset + BOTTOM1, bottom1);
    put(offset + BOTTOM2, bottom2);
    data.set(ValueLayout.JAVA_INT, offset + CLIP, clip);
    data.set(ValueLayout.JAVA_INT, offset + KIND, BAND);
    color(offset + COLOR, band.color(), opacity);
    put(offset + BAND_FADE, el.fadesBands() ? 1 : 0);
    for (int slot = BAND_FADE + 4; slot < STRIDE; slot += 4) {
      put(offset + slot, 0);
    }
    count++;
  }

  /**
   * Emits the element's rectangle (fill, border and any gradient/stripes {@code background}) and
   * any {@link Background.Picture} or {@link Background.Graphic} background.
   */
  private void paint(
      El el,
      Background background,
      float left,
      float top,
      float width,
      float height,
      float[] borders,
      float[] shown,
      float[] radii,
      int[] colors,
      boolean perSide,
      boolean hasBorder,
      float opacity,
      int clip,
      boolean free) {
    boolean hasGradient = background instanceof Background.Linear
        || background instanceof Background.Radial
        || background instanceof Background.Stripes;
    if (perSide) {
      float[][] parts = sideParts(left, top, width, height, shown, colors, free);
      for (int side = 0; side < 4; side++) {
        float[] part = parts[side];
        int own = clip(part[0], part[1], part[2], part[3], SQUARE, clip);
        if (own >= 0) {
          rect(left, top, width, height, radii, shown, el.fill(), colors[side], opacity, own);
          arc(el);
          stops(background, left, top, width, height, borders, opacity, free);
        }
      }
    } else if (el.fill() >>> 24 != 0 || hasBorder || hasGradient) {
      rect(left, top, width, height, radii, shown, el.fill(), el.borderColor(), opacity, clip);
      arc(el);
      stops(background, left, top, width, height, borders, opacity, free);
    }
    if (background instanceof Background.Picture picture) {
      image(
          picture.image(),
          picture.fit(),
          0,
          left,
          top,
          width,
          height,
          borders[0],
          borders[1],
          borders[2],
          borders[3],
          shown,
          radii,
          opacity,
          clip,
          free);
    }
    if (background instanceof Background.Graphic graphic) {
      vector(
          graphic.vector(),
          graphic.color(),
          graphic.fit(),
          left,
          top,
          width,
          height,
          borders[0],
          borders[1],
          borders[2],
          borders[3],
          shown,
          radii,
          opacity,
          clip,
          free);
    }
  }

  /**
   * Four clipped sub-rectangles for per-side border colors: top rows, right half, bottom rows, left
   * half, so every pixel is drawn once. The cuts lie on physical pixels unless a spring moves the
   * element or the scene has no scale; shortcut: then a faint seam can show along them.
   */
  private float[][] sideParts(
      float left, float top, float width, float height, float[] sides, int[] colors, boolean free) {
    float bottom = top + height;
    float split = Math.min(top + sides[0], bottom);
    float end = Math.max(bottom - sides[2], split);
    // Between the inner edges of the left and the right border, so that each stays whole.
    float middle = colors[1] == colors[3] ? left + width : left + (sides[3] + width - sides[1]) / 2;
    if (!free) {
      middle = edge(middle);
    }
    return new float[][] {
      {left, top, left + width, split},
      {middle, split, left + width, end},
      {left, end, left + width, bottom},
      {left, split, middle, end}
    };
  }

  /**
   * Emits {@link #SHADER} instance(s) for a {@link Background.Program} unless its padding box is
   * empty, returning the index of the last emitted {@link #SHADER} instance, or -1 if none.
   */
  private int shader(
      Background.Program program,
      El el,
      float left,
      float top,
      float width,
      float height,
      float[] borders,
      float[] shown,
      float[] radii,
      int[] colors,
      boolean perSide,
      boolean hasBorder,
      float opacity,
      int clip,
      boolean free) {
    float l = left + borders[3];
    float t = top + borders[0];
    float r = left + width - borders[1];
    float b = top + height - borders[2];
    if (!free) {
      l = edge(l);
      t = edge(t);
      r = edge(r);
      b = edge(b);
    }
    if (!(r > l && b > t)) {
      return -1;
    }
    // The sides whose border takes room but is not drawn: shade counts from the padding box.
    int hidden = 0;
    for (int side = 0; side < 4; side++) {
      hidden |= shown[side] == 0 && borders[side] > 0 ? 1 << side : 0;
    }
    if (perSide) {
      int index = -1;
      int last = -1;
      float[][] parts = sideParts(left, top, width, height, shown, colors, free);
      for (int side = 0; side < 4; side++) {
        float[] part = parts[side];
        int own = clip(part[0], part[1], part[2], part[3], SQUARE, clip);
        if (own >= 0) {
          if (index < 0) {
            index = shaders.size();
            shaders.add(program);
          }
          shaderInstance(
              left,
              top,
              width,
              height,
              radii,
              borders,
              hidden,
              el.fill(),
              colors[side],
              opacity,
              own,
              index);
          arc(el);
          last = count - 1;
        }
      }
      return last;
    }
    int index = shaders.size();
    shaders.add(program);
    shaderInstance(
        left,
        top,
        width,
        height,
        radii,
        borders,
        hidden,
        el.fill(),
        hasBorder ? el.borderColor() : 0,
        opacity,
        clip,
        index);
    arc(el);
    return count - 1;
  }

  private void shaderInstance(
      float x,
      float y,
      float width,
      float height,
      float[] radii,
      float[] borders,
      int hidden,
      int fill,
      int border,
      float opacity,
      int clip,
      int shaderIndex) {
    long offset = next();
    put(offset + X, x);
    put(offset + Y, y);
    put(offset + WIDTH, width);
    put(offset + HEIGHT, height);
    radii(offset, radii);
    put(offset + BORDER_WIDTH, borders[0]);
    put(offset + BORDER_RIGHT, borders[1]);
    put(offset + BORDER_BOTTOM, borders[2]);
    put(offset + BORDER_LEFT, borders[3]);
    put(offset + ARC_START, 0);
    put(offset + ARC_GAP, 0);
    data.set(ValueLayout.JAVA_INT, offset + CLIP, clip);
    data.set(ValueLayout.JAVA_INT, offset + KIND, SHADER);
    color(offset + FILL, fill, opacity);
    data.set(ValueLayout.JAVA_INT, offset + SHADER_INDEX, shaderIndex);
    data.set(ValueLayout.JAVA_INT, offset + SHADER_FALLBACK, hidden << 16);
    put(offset + SHADER_OPACITY, opacity);
    data.set(ValueLayout.JAVA_INT, offset + SHADER_BORDER, border);
    count++;
  }

  /**
   * Turns the rectangle just added into a {@link #GRADIENT} with the given gradient or stripes
   * {@code background}, unless it is none, and adds its {@link #STOPS}: their positions resolved on
   * the padding box, snapped to the pixel grid unless a spring moves the element.
   */
  private void stops(
      Background background,
      float left,
      float top,
      float width,
      float height,
      float[] borders,
      float opacity,
      boolean free) {
    if (background == null
        || background instanceof Background.Picture
        || background instanceof Background.Graphic
        || background instanceof Background.Program) {
      return;
    }
    float l = left + borders[3];
    float t = top + borders[0];
    float r = left + width - borders[1];
    float b = top + height - borders[2];
    if (!free) {
      l = edge(l);
      t = edge(t);
      r = edge(r);
      b = edge(b);
    }
    // Without a padding box there is nothing to resolve a percentage on, and no fill to show.
    if (!(r > l && b > t)) {
      return;
    }
    float w = r - l;
    float h = b - t;
    data.set(ValueLayout.JAVA_INT, (long) (count - 1) * STRIDE + KIND, GRADIENT);
    long offset = next();
    for (int slot = BORDER + 16; slot < STRIDE; slot += 4) {
      put(offset + slot, 0);
    }
    switch (background) {
      case Background.Linear linear -> {
        put(offset + X, l + resolve(linear.x1(), w));
        put(offset + Y, t + resolve(linear.y1(), h));
        put(offset + WIDTH, l + resolve(linear.x2(), w));
        put(offset + HEIGHT, t + resolve(linear.y2(), h));
        data.set(ValueLayout.JAVA_INT, offset + GRADIENT_SHAPE, LINEAR);
        color(offset + FILL, linear.from(), 1);
        color(offset + BORDER, linear.to(), 1);
      }
      case Background.Radial radial -> {
        put(offset + X, l + resolve(radial.x(), w));
        put(offset + Y, t + resolve(radial.y(), h));
        put(offset + WIDTH, resolve(radial.radiusX(), w));
        put(offset + HEIGHT, resolve(radial.radiusY(), h));
        data.set(ValueLayout.JAVA_INT, offset + GRADIENT_SHAPE, RADIAL);
        color(offset + FILL, radial.inner(), 1);
        color(offset + BORDER, radial.outer(), 1);
      }
      case Background.Stripes stripes -> {
        double a = Math.toRadians(stripes.angle());
        double nx = -StrictMath.sin(a);
        double ny = StrictMath.cos(a);
        double period = (double) stripes.width() + stripes.gap();
        // The start of a stripe nearest the origin on the normal, not the padding box's corner:
        // the same stripes, but small floats however far the element lies, as when scrolled.
        double start = l * nx + t * ny;
        start -= Math.floor(start / period) * period;
        put(offset + X, (float) (start * nx));
        put(offset + Y, (float) (start * ny));
        put(offset + WIDTH, (float) nx);
        put(offset + HEIGHT, (float) ny);
        data.set(ValueLayout.JAVA_INT, offset + GRADIENT_SHAPE, STRIPES);
        color(offset + FILL, stripes.color(), 1);
        color(offset + BORDER, 0, 1);
        put(offset + STRIPE_WIDTH, stripes.width());
        put(offset + STRIPE_PERIOD, (float) period);
      }
      case Background.Picture _, Background.Graphic _, Background.Program _ ->
        throw new AssertionError("unreachable");
    }
    put(offset + GRADIENT_OPACITY, opacity);
    data.set(ValueLayout.JAVA_INT, offset + CLIP, 0);
    data.set(ValueLayout.JAVA_INT, offset + KIND, STOPS);
    count++;
  }

  private static float resolve(Len len, float extent) {
    return len.kind() == Len.Kind.PERCENT ? len.value() * extent : len.value();
  }

  /**
   * An image in a box inset from the element's border box (the padding box for a {@link
   * Background.Picture}, the content box for {@link El#image}): the rectangle that {@code fit}
   * gives it, snapped to the pixel grid unless a spring moves the element, clipped to where the
   * element's rectangle with the borders it draws ({@code shown}, a transparent side's 0) shows its
   * fill when the element is rounded, and to the inset box when the image reaches beyond it.
   */
  private void image(
      Image image,
      Image.Fit fit,
      int maskColor,
      float left,
      float top,
      float width,
      float height,
      float insetTop,
      float insetRight,
      float insetBottom,
      float insetLeft,
      float[] shown,
      float[] radii,
      float opacity,
      int clip,
      boolean free) {
    float l = left + insetLeft;
    float t = top + insetTop;
    float r = left + width - insetRight;
    float b = top + height - insetBottom;
    if (!free) {
      l = edge(l);
      t = edge(t);
      r = edge(r);
      b = edge(b);
    }
    if (!(r > l && b > t)) {
      return;
    }
    // The rectangle the texels map onto, by the fit.
    float x = l;
    float y = t;
    float w = r - l;
    float h = b - t;
    if (fit != Image.Fit.FILL) {
      float k = fit == Image.Fit.CONTAIN
          ? Math.min(w / image.width(), h / image.height())
          : Math.max(w / image.width(), h / image.height());
      float fitW = image.width() * k;
      float fitH = image.height() * k;
      x = l + (w - fitW) / 2;
      y = t + (h - fitH) / 2;
      w = fitW;
      h = fitH;
      if (!free) {
        w = edge(x + w) - edge(x);
        h = edge(y + h) - edge(y);
        x = edge(x);
        y = edge(y);
      }
    }
    boolean rounded = radii[0] > 0 || radii[1] > 0 || radii[2] > 0 || radii[3] > 0;
    boolean beyond = x < l || y < t || x + w > r || y + h > b;
    int own = clip;
    if (rounded) {
      own = paddingClip(left, top, width, height, shown, radii, clip);
      if (own < 0) {
        return;
      }
    }
    // Square as well where rounded: outside its bounds the elliptic distance is only a lower bound.
    if (beyond) {
      own = clip(l, t, r, b, SQUARE, own);
      if (own < 0) {
        return;
      }
    }
    float clipX = clipGet(own, X);
    float clipY = clipGet(own, Y);
    float clipRight = clipX + clipGet(own, WIDTH);
    float clipBottom = clipY + clipGet(own, HEIGHT);
    if (!(x < clipRight && x + w > clipX && y < clipBottom && y + h > clipY)) {
      return;
    }
    Integer index = imageIndex.get(image);
    if (index == null) {
      index = images.size();
      images.add(image);
      imageIndex.put(image, index);
    }
    long offset = next();
    put(offset + X, x);
    put(offset + Y, y);
    put(offset + WIDTH, w);
    put(offset + HEIGHT, h);
    data.set(ValueLayout.JAVA_INT, offset + IMAGE_SIZE, image.width() | image.height() << 16);
    data.set(ValueLayout.JAVA_INT, offset + LEVELS, image.levels());
    data.set(ValueLayout.JAVA_INT, offset + CLIP, own);
    data.set(ValueLayout.JAVA_INT, offset + KIND, IMAGE);
    boolean mask = maskColor != 0;
    color(offset + FILL, mask ? maskColor : Colors.WHITE, opacity);
    data.set(ValueLayout.JAVA_INT, offset + IMAGE_INDEX, index);
    data.set(ValueLayout.JAVA_INT, offset + IMAGE_MASK, mask ? 1 : 0);
    for (int slot = IMAGE_MASK + 4; slot < STRIDE; slot += 4) {
      put(offset + slot, 0);
    }
    count++;
  }

  private record Raster(Vector vector, int width, int height, int color) {}

  private static final int MOST_RASTER = 2048;

  /**
   * Appends a rasterized {@link Vector} fitted into the element's content box, cached in the atlas
   * as a color glyph (or as an image instance when larger than an atlas page).
   */
  private void vector(
      Vector vector,
      int currentColor,
      Image.Fit fit,
      float left,
      float top,
      float width,
      float height,
      float insetTop,
      float insetRight,
      float insetBottom,
      float insetLeft,
      float[] shown,
      float[] radii,
      float opacity,
      int clip,
      boolean free) {
    float l = left + insetLeft;
    float t = top + insetTop;
    float r = left + width - insetRight;
    float b = top + height - insetBottom;
    if (!free) {
      l = edge(l);
      t = edge(t);
      r = edge(r);
      b = edge(b);
    }
    if (!(r > l && b > t)) {
      return;
    }
    float x = l;
    float y = t;
    float w = r - l;
    float h = b - t;
    if (fit != Image.Fit.FILL) {
      float vw = vector.width();
      float vh = vector.height();
      float k = fit == Image.Fit.CONTAIN ? Math.min(w / vw, h / vh) : Math.max(w / vw, h / vh);
      float fitW = vw * k;
      float fitH = vh * k;
      x = l + (w - fitW) / 2;
      y = t + (h - fitH) / 2;
      w = fitW;
      h = fitH;
      if (!free) {
        w = edge(x + w) - edge(x);
        h = edge(y + h) - edge(y);
        x = edge(x);
        y = edge(y);
      }
    }
    boolean rounded = radii[0] > 0 || radii[1] > 0 || radii[2] > 0 || radii[3] > 0;
    boolean beyond = x < l || y < t || x + w > r || y + h > b;
    int own = clip;
    if (rounded) {
      own = paddingClip(left, top, width, height, shown, radii, clip);
      if (own < 0) {
        return;
      }
    }
    if (beyond) {
      own = clip(l, t, r, b, SQUARE, own);
      if (own < 0) {
        return;
      }
    }
    float clipX = clipGet(own, X);
    float clipY = clipGet(own, Y);
    float clipRight = clipX + clipGet(own, WIDTH);
    float clipBottom = clipY + clipGet(own, HEIGHT);
    if (!(x < clipRight && x + w > clipX && y < clipBottom && y + h > clipY)) {
      return;
    }
    float s = Float.isNaN(scale) ? 1f : scale;
    int pw = Math.max(1, Math.round(w * s));
    int ph = Math.max(1, Math.round(h * s));
    if (pw + 1 <= atlas.pageSize() && ph + 1 <= atlas.pageSize()) {
      Atlas.Slot slot = atlas.vector(vector, pw, ph, currentColor);
      if (!slot.isEmpty()) {
        glyph(x, y, pw / s, ph / s, slot, Colors.WHITE, opacity, own, 0);
      }
      return;
    }
    // shortcut: at most MOST_RASTER pixels a side, scaled up beyond; crop to the clip if too soft.
    float shrink = Math.min(1f, (float) MOST_RASTER / Math.max(pw, ph));
    int rw = Math.max(1, Math.round(pw * shrink));
    int rh = Math.max(1, Math.round(ph * shrink));
    Raster key = new Raster(vector, rw, rh, vector.usesCurrentColor() ? currentColor : 0);
    Image raster = rasters.computeIfAbsent(key, k -> {
      Image last = lastRasters.get(k);
      return last != null ? last : Image.of(vector.rasterize(rw, rh, currentColor), s * shrink);
    });
    // Stretched onto the rectangle fitted above, inside the clip found there.
    image(raster, Image.Fit.FILL, 0, x, y, w, h, 0, 0, 0, 0, shown, SQUARE, opacity, own, free);
  }

  /**
   * A clip of where the element's rectangle shows its fill, as the renderers find it (see {@link
   * Scene}): its border box moved in by each border, or out by a physical pixel on a side without
   * one, with the border's inner elliptic corners, inside {@code outer}; -1 when nothing is left
   * of it. Where that outset or clamping moves an ellipse off the outer corner's center, the
   * border box with its corners comes first, as the rectangle's own coverage does.
   */
  private int paddingClip(
      float left, float top, float width, float height, float[] borders, float[] radii, int outer) {
    boolean bordered = borders[0] > 0 || borders[1] > 0 || borders[2] > 0 || borders[3] > 0;
    // shortcut: without a scale the renderers' outset is unknown, so none: the image then never
    // covers the border, but can leave a sliver of the fill along a corner by a side without one.
    float pixel = scale > 0 ? 1 / scale : 0;
    float[] in = new float[4];
    boolean moved = false;
    for (int side = 0; side < 4; side++) {
      in[side] = borders[side] > 0 || !bordered ? borders[side] : -pixel;
      moved |= in[side] < 0;
    }
    float l = left + in[3];
    float t = top + in[0];
    float r = left + width - in[1];
    float b = top + height - in[2];
    if (!(r > l && b > t)) {
      return -1;
    }
    float most = Math.min(width, height) / 2;
    float halfW = (r - l) / 2;
    float halfH = (b - t) / 2;
    float[] rx = new float[4];
    float[] ry = new float[4];
    for (int c = 0; c < 4; c++) {
      float radius = Math.clamp(radii[c], 0, most);
      float across = radius - borders[c == 0 || c == 3 ? 3 : 1];
      float down = radius - borders[c < 2 ? 0 : 2];
      rx[c] = Math.clamp(across, 0, halfW);
      ry[c] = Math.clamp(down, 0, halfH);
      moved |= rx[c] > 0 && ry[c] > 0 && (across > halfW || down > halfH);
    }
    if (moved) {
      outer = clip(left, top, left + width, top + height, radii, outer);
      if (outer < 0) {
        return -1;
      }
    }
    return clip(l, t, r, b, rx, ry, outer);
  }

  /**
   * An element over a {@link El#range} of its parent's text, before the glyphs: its fill on each
   * row of the range, within the text's clip, and its focus ring around each, within the clip of
   * the text element itself, so that a link at the edge of a paragraph keeps its whole ring. Its
   * children are not drawn.
   */
  private void range(
      El el,
      float parentX,
      float parentY,
      float parentOpacity,
      int clip,
      int ringClip,
      boolean moving) {
    float opacity = parentOpacity * el.opacity();
    if (!el.isPlaced() || opacity == 0) {
      return;
    }
    float x = parentX + el.x(); // a range is drawn with its text, which a slide of its own leaves
    float y = parentY + el.y();
    boolean free = moving || el.isMoving();
    int ringed = el != ring ? 0 : el.focusRing() != null ? el.focusRing() : ringColor;
    float ringWidth = stroke(RING);
    for (Text.Box row : el.rangeBoxes()) {
      float left = x + row.x();
      float top = y + row.y();
      float width = row.width();
      float height = row.height();
      if (!free) {
        width = edge(left + width) - edge(left);
        height = edge(top + height) - edge(top);
        left = edge(left);
        top = edge(top);
      }
      if (el.fill() >>> 24 != 0) {
        rect(left, top, width, height, el.radius(), 0, el.fill(), 0, opacity, clip);
      }
      if (ringed >>> 24 != 0) {
        rect(
            left - ringWidth,
            top - ringWidth,
            width + 2 * ringWidth,
            height + 2 * ringWidth,
            el.radius() > 0 ? el.radius() + ringWidth : 0,
            ringWidth,
            0,
            ringed,
            opacity,
            ringClip);
      }
    }
  }

  /**
   * An edge at logical coordinate {@code v} on the physical pixel boundary nearest to it, halves
   * up, so that two boxes that share an edge in layout share it on screen.
   */
  private float edge(float v) {
    return Float.isNaN(scale) ? v : (float) (Math.floor(v * (double) scale + 0.5) / scale);
  }

  /**
   * The content box of an element with a border, as layout put it and as drawn: within its box
   * snapped to whole pixels, inside its borders of {@link #stroke} widths. Children whose edges lie
   * on it are snapped onto it, so that what fills a bordered box meets its border with no gap.
   */
  private record ContentBox(
      float left,
      float top,
      float right,
      float bottom,
      float snappedLeft,
      float snappedTop,
      float snappedRight,
      float snappedBottom) {}

  private ContentBox contentBox(
      El el, float x, float y, float left, float top, float width, float height) {
    float l = el.border(Side.LEFT);
    float t = el.border(Side.TOP);
    float r = el.border(Side.RIGHT);
    float b = el.border(Side.BOTTOM);
    if (Float.isNaN(scale) || l == 0 && t == 0 && r == 0 && b == 0) {
      return null;
    }
    return new ContentBox(
        x + l,
        y + t,
        x + el.width() - r,
        y + el.height() - b,
        left + stroke(l),
        top + stroke(t),
        left + width - stroke(r),
        top + height - stroke(b));
  }

  /** {@link #edge} across, onto the parent's drawn content box where it lies on it. */
  private float edgeX(float v, ContentBox box) {
    if (box != null) {
      if (Math.abs(v - box.left) < 1e-3f) {
        return box.snappedLeft;
      }
      if (Math.abs(v - box.right) < 1e-3f) {
        return box.snappedRight;
      }
    }
    return edge(v);
  }

  /** {@link #edge} from top to bottom, onto the parent's drawn content box where it lies on it. */
  private float edgeY(float v, ContentBox box) {
    if (box != null) {
      if (Math.abs(v - box.top) < 1e-3f) {
        return box.snappedTop;
      }
      if (Math.abs(v - box.bottom) < 1e-3f) {
        return box.snappedBottom;
      }
    }
    return edge(v);
  }

  /**
   * The width of a border, the focus ring or a hairline: whole physical pixels, rounded down as
   * browsers round border widths, and at least one when it is more than 0.
   */
  private float stroke(float width) {
    if (Float.isNaN(scale) || !(width > 0)) {
      return width;
    }
    return (float) (Math.max(1, Math.floor(width * (double) scale + 1e-3)) / scale);
  }

  /** Appends a backdrop blur for the rounded rectangle at {@code x, y}, with the element's clip. */
  private void blur(
      float x,
      float y,
      float width,
      float height,
      float[] radii,
      float sigma,
      float opacity,
      int clip) {
    long offset = next();
    put(offset + X, x);
    put(offset + Y, y);
    put(offset + WIDTH, width);
    put(offset + HEIGHT, height);
    radii(offset, radii);
    put(offset + SIGMA, sigma);
    data.set(ValueLayout.JAVA_INT, offset + CLIP, clip);
    data.set(ValueLayout.JAVA_INT, offset + KIND, BLUR);
    put(offset + FILL, 0);
    put(offset + FILL + 4, 0);
    put(offset + FILL + 8, 0);
    put(offset + FILL + 12, opacity);
    for (int slot = BORDER; slot < RADIUS_TOP_RIGHT; slot += 4) {
      put(offset + slot, 0);
    }
    for (int slot = ARC_START; slot < STRIDE; slot += 4) {
      put(offset + slot, 0);
    }
    count++;
    hasBlur = true;
  }

  /**
   * Appends the shadow of the rounded rectangle at {@code x, y}, unless it is empty, transparent
   * or outside its clip. The spread grows the radius as CSS's does: less where the radius is
   * smaller than the spread, so that a square corner stays square. When {@code cut} is true, the
   * element's own border box is stored so renderers cut it out of the shadow.
   */
  private void shadow(
      Shadow shadow,
      float x,
      float y,
      float width,
      float height,
      float[] radii,
      boolean cut,
      float opacity,
      int clip) {
    float spread = shadow.spread();
    float w = width + 2 * spread;
    float h = height + 2 * spread;
    if (shadow.color() >>> 24 == 0 || !(w > 0 && h > 0)) {
      return;
    }
    float[] grown = new float[4];
    for (int c = 0; c < 4; c++) {
      float r = Math.clamp(radii[c], 0, Math.min(width, height) / 2);
      float ratio = r / spread - 1;
      grown[c] = spread > r ? r + spread * (1 + ratio * ratio * ratio) : Math.max(r + spread, 0);
    }
    float left = x + shadow.x() - spread;
    float top = y + shadow.y() - spread;
    float sigma = shadow.blur() / 2;
    // What the renderers draw: 3 deviations beyond the shape, and the pixel's share of the
    // deviation and a pixel's margin, under 4 logical pixels at scales from 0.5.
    float reach = 3 * sigma + 4;
    float clipX = clipGet(clip, X);
    float clipY = clipGet(clip, Y);
    if (left - reach >= clipX + clipGet(clip, WIDTH)
        || left + w + reach <= clipX
        || top - reach >= clipY + clipGet(clip, HEIGHT)
        || top + h + reach <= clipY) {
      return;
    }
    long offset = next();
    put(offset + X, left);
    put(offset + Y, top);
    put(offset + WIDTH, w);
    put(offset + HEIGHT, h);
    radii(offset, grown);
    put(offset + SIGMA, sigma);
    data.set(ValueLayout.JAVA_INT, offset + CLIP, clip);
    data.set(ValueLayout.JAVA_INT, offset + KIND, SHADOW);
    color(offset + FILL, shadow.color(), opacity);
    put(offset + SHADOW_CUT_X, cut ? x : 0);
    put(offset + SHADOW_CUT_Y, cut ? y : 0);
    put(offset + SHADOW_CUT_WIDTH, cut ? width : 0);
    put(offset + SHADOW_CUT_HEIGHT, cut ? height : 0);
    put(offset + ARC_START, 0);
    for (int c = 0; c < 4; c++) {
      put(offset + SHADOW_CUT_RADII + 4L * c, cut ? radii[c] : 0);
    }
    count++;
  }

  /** The ticks of a field's marks along its vertical bar, under the thumb and snapped like it. */
  private void ticks(El el, float opacity, int clip, boolean free) {
    Scrollbars.Bar bar = el.verticalBar();
    if (bar == null) {
      return;
    }
    float x = free ? bar.trackX() : edge(bar.trackX());
    float width = free ? bar.trackWidth() : edge(bar.trackX() + bar.trackWidth()) - x;
    x += slideX;
    float clipY = clipGet(clip, Y);
    float clipBottom = clipY + clipGet(clip, HEIGHT);
    for (Scrollbars.Tick tick : el.verticalTicks()) {
      float y = free ? tick.y() : edge(tick.y());
      float height = free ? tick.height() : edge(tick.y() + tick.height()) - y;
      y += slideY;
      if (y < clipBottom && y + height > clipY) {
        rect(x, y, width, height, 0, 0, tick.color(), 0, opacity, clip);
      }
    }
  }

  /**
   * The thumb of a scroll area's bar, if it has one, in the area's clip. Its sides along the bar
   * are snapped, its ends are not: where it is along the bar and how long it is measure the scroll
   * offset, and they move with it as smoothly as a box that a spring moves.
   */
  private void thumb(
      Scrollbars.Bar bar, boolean vertical, float radius, float opacity, int clip, boolean free) {
    if (bar == null || bar.color() >>> 24 == 0) {
      return;
    }
    float x = free || !vertical ? bar.thumbX() : edge(bar.thumbX());
    float y = free || vertical ? bar.thumbY() : edge(bar.thumbY());
    float width = free || !vertical ? bar.thumbWidth() : edge(bar.thumbX() + bar.thumbWidth()) - x;
    float height =
        free || vertical ? bar.thumbHeight() : edge(bar.thumbY() + bar.thumbHeight()) - y;
    x += slideX;
    y += slideY;
    float clipX = clipGet(clip, X);
    float clipY = clipGet(clip, Y);
    if (x < clipX + clipGet(clip, WIDTH)
        && x + width > clipX
        && y < clipY + clipGet(clip, HEIGHT)
        && y + height > clipY) {
      rect(x, y, width, height, radius, 0, bar.color(), 0, opacity, clip);
    }
  }

  /**
   * The luminance behind an element's content: its fill over what lies behind the element, or NaN
   * where a background or partial arc makes it vary from point to point.
   */
  private static float contentBehind(El el, float opacity, float behind) {
    return el.background() != null
        ? Float.NaN
        : el.arcSweep() == 1 || el.fill() >>> 24 == 0
            ? over(el.fill(), opacity, behind)
            : el.arcSweep() == 0 ? behind : Float.NaN;
  }

  /** The luminance behind an element's content: its fill over what lies behind the element. */
  private static float over(int fill, float opacity, float behind) {
    float alpha = (fill >>> 24) / 255f * opacity;
    if (alpha == 0) {
      return behind;
    }
    // shortcut: only the fill of the element itself and its ancestors count; text over an earlier
    // sibling, an absolutely placed box, a border or outside a rounded corner gets the background
    // further up, or none. Paint the scene into a coarse grid of colors when that shows.
    float luminance = luminance(fill);
    return alpha == 1 ? luminance : luminance * alpha + behind * (1 - alpha);
  }

  /**
   * The opaque color behind an element's content: its fill over what lies behind the element, or 0
   * where it is not known, as when a background or partial arc makes it vary from point to point.
   */
  private static int contentBehindColor(El el, float opacity, int behind) {
    return el.background() != null
        ? 0
        : el.arcSweep() == 1 || el.fill() >>> 24 == 0
            ? overColor(el.fill(), opacity, behind)
            : el.arcSweep() == 0 ? behind : 0;
  }

  /**
   * The opaque color of {@code fill} at {@code opacity} over {@code behind}, or 0 when unknown.
   */
  private static int overColor(int fill, float opacity, int behind) {
    float alpha = (fill >>> 24) / 255f * opacity;
    if (alpha == 0) {
      return behind;
    }
    if (alpha == 1) {
      return fill;
    }
    if (behind == 0) {
      return 0;
    }
    return Colors.over(behind, opacity == 1 ? fill : Colors.alpha(fill, alpha));
  }

  /** Relative luminance of an sRGB color, ignoring its alpha: 0 for black, 1 for white. */
  private static float luminance(int argb) {
    return 0.2126f * SRGB_TO_LINEAR[argb >> 16 & 0xFF]
        + 0.7152f * SRGB_TO_LINEAR[argb >> 8 & 0xFF]
        + 0.0722f * SRGB_TO_LINEAR[argb & 0xFF];
  }

  /**
   * How far text of this color is corrected as light text: by its luminance against the
   * background's where that is known, else by its CIE lightness, biased towards thickening.
   */
  private static float lightShare(int color, float behind) {
    float luminance = luminance(color);
    if (!Float.isNaN(behind)) {
      return luminance > behind ? 1 : 0;
    }
    double lightness = luminance > 216 / 24389.0
        ? 116 * StrictMath.cbrt(luminance) - 16
        : luminance * 24389 / 27.0;
    return (float) Math.clamp((lightness - 60) / 20, 0, 1);
  }

  /**
   * Appends the glyphs of a text element, with the top left of its content box snapped to the grid
   * of its glyph positions.
   */
  private void text(El el, float x, float y, float opacity, int clip, int outer, float behind) {
    Text text = el.text();
    int color = text.isField() && text.placeholderShown() ? text.placeholderColor() : text.color();
    if (color >>> 24 == 0 && !text.isField() && !text.highlighted()) {
      return;
    }
    double scale = text.scale();
    double left = (x + el.padding(Side.LEFT) + el.border(Side.LEFT)) * scale;
    double top = (y + el.padding(Side.TOP) + el.border(Side.TOP)) * scale;
    double grid = text.font().wholePixels() ? 1 : 4;
    left = Math.round(left * grid) / grid;
    top = Math.round(top);
    float background = text.background() != 0 ? luminance(text.background()) : behind;
    float share = lightShare(color, background);
    double scroll = 0;
    boolean uncut = uncut(text);
    if (text.isField()) {
      clip = clip >= 0 ? fieldClip(el, x, y, clip) : -1;
      if (clip < 0 && !uncut) {
        return; // clipped away
      }
      scroll = text.scroll();
      if (clip >= 0) {
        double origin = (left - scroll) / scale;
        for (Text.Mark mark : text.marks()) {
          if (mark.squiggle()) {
            squiggle(
                mark.box(), left, top, origin, text.size(), scale, mark.color(), opacity, clip);
          } else {
            box(mark.box(), left, top, scale, mark.color(), mark.radius(), opacity, clip);
          }
        }
        for (Text.Box box : text.selection()) {
          box(box, left, top, scale, text.selectionColor(), opacity, clip);
        }
      }
    } else {
      for (Text.Mark mark : text.marks()) {
        box(mark.box(), left, top, scale, mark.color(), mark.radius(), opacity, clip);
      }
    }
    int glyphs = uncut ? outer : clip; // a tall glyph of a field that never scrolls is uncut
    float clipX = clipGet(glyphs, X);
    float clipY = clipGet(glyphs, Y);
    float clipRight = clipX + clipGet(glyphs, WIDTH);
    float clipBottom = clipY + clipGet(glyphs, HEIGHT);
    List<El> coloredRanges = null;
    if (!text.placeholderShown()) {
      for (El child : el.children()) {
        if (child.rangeFrom() >= 0
            && child.rangeTo() > child.rangeFrom()
            && child.rangeColor() != 0
            && child.isPlaced()
            && child.opacity() > 0) {
          if (coloredRanges == null) {
            coloredRanges = new ArrayList<>(1);
          }
          coloredRanges.add(child);
        }
      }
    }
    boolean drawn = color >>> 24 != 0 || text.highlighted() || coloredRanges != null;
    int shareOf = color; // the color `share` is for: a highlighter colors glyphs one by one
    List<Text.Line> lines = drawn ? text.lines() : List.of();
    for (int l = 0; l < lines.size(); l++) {
      Text.Line line = lines.get(l);
      GlyphRun run = line.glyphs();
      int[] colors = text.placeholderShown() ? null : line.colors();
      for (int i = 0; i < run.count(); i++) {
        int glyphColor = colors == null ? color : colors[i];
        if (coloredRanges != null) {
          int at = text.glyphOffset(l, i);
          for (int r = coloredRanges.size() - 1; r >= 0; r--) {
            El range = coloredRanges.get(r);
            if (at >= range.rangeFrom() && at < range.rangeTo()) {
              // As its fill does, the range's opacity fades its color in over the parent's.
              glyphColor = Colors.mix(glyphColor, range.rangeColor(), range.opacity());
              break;
            }
          }
        }
        if (glyphColor >>> 24 == 0) {
          continue;
        }
        if (glyphColor != shareOf) {
          shareOf = glyphColor;
          share = lightShare(glyphColor, background);
        }
        // On the quarter grid, as the line's start is; a fallback such as the icons on whole
        // pixels.
        double origin = left + line.x() + run.x(i) - scroll;
        if (run.font(i).wholePixels()) {
          origin = Math.round(origin);
        }
        double whole = Math.floor(origin);
        Atlas.Slot slot =
            atlas.glyph(run.font(i), run.pixelSize(), rendering.hinting(), run.glyph(i), (int)
                ((origin - whole) * 4));
        if (slot.isEmpty()) {
          continue;
        }
        float glyphX = (float) ((whole + slot.left()) / scale);
        float glyphY =
            (float) ((Math.round(top + line.baseline() + run.y(i)) - slot.top()) / scale);
        float width = (float) (slot.width() / scale);
        float height = (float) (slot.height() / scale);
        if (glyphX < clipRight
            && glyphX + width > clipX
            && glyphY < clipBottom
            && glyphY + height > clipY) {
          glyph(glyphX, glyphY, width, height, slot, glyphColor, opacity, glyphs, share);
        }
      }
    }
    if (clip >= 0) {
      if (text.composition() != null) {
        box(text.composition(), left, top, scale, text.color(), opacity, clip);
      }
      if (text.caret() != null && !text.hasHints()) {
        box(text.caret(), left, top, scale, text.caretColor(), opacity, clip);
      }
    }
  }

  /**
   * Whether a field shows all its rows and never scrolls, so that it draws as text does, uncut by
   * its box: a tall fallback glyph keeps the pixels that reach past its lines.
   */
  private static boolean uncut(Text text) {
    return text.isField() && text.wraps() && text.showsAllRows();
  }

  /**
   * Whether an {@link #uncut} field whose box lies outside {@code clip} is close enough to it,
   * within its font size, for an overhanging glyph to reach in; fields farther away are skipped.
   */
  private boolean near(Text text, float left, float top, float width, float height, int clip) {
    float reach = text.size();
    float clipX = clipGet(clip, X);
    float clipY = clipGet(clip, Y);
    return left - reach < clipX + clipGet(clip, WIDTH)
        && left + width + reach > clipX
        && top - reach < clipY + clipGet(clip, HEIGHT)
        && top + height + reach > clipY
        && uncut(text);
  }

  /**
   * The clip of a field's text: its content box across, its padding box from top to bottom, or
   * its content box both ways for a multi-line field, whose rows scroll by under its padding,
   * within {@code clip}; -1 when nothing is left of it.
   */
  private int fieldClip(El el, float x, float y, int clip) {
    boolean rows = el.text().multiline();
    // Out to whole physical pixels, so that the clip cuts no glyph that the box holds.
    return clip(
        outward(x + el.border(Side.LEFT) + el.padding(Side.LEFT), -1),
        outward(y + el.border(Side.TOP) + (rows ? el.padding(Side.TOP) : 0), -1),
        outward(x + el.width() - el.border(Side.RIGHT) - el.padding(Side.RIGHT), 1),
        outward(y + el.height() - el.border(Side.BOTTOM) - (rows ? el.padding(Side.BOTTOM) : 0), 1),
        SQUARE,
        clip);
  }

  /**
   * A rectangle of a field, in physical pixels from the content box at {@code left, top}, with its
   * edges rounded to whole physical pixels; left out when its clip leaves nothing of it.
   */
  private void box(
      Text.Box box, double left, double top, double scale, int argb, float opacity, int clip) {
    box(box, left, top, scale, argb, 0, opacity, clip);
  }

  private void box(
      Text.Box box,
      double left,
      double top,
      double scale,
      int argb,
      float radius,
      float opacity,
      int clip) {
    if (argb >>> 24 == 0 || !(box.width() > 0 && box.height() > 0)) {
      return;
    }
    double x0 = Math.round(left + box.x());
    double y0 = Math.round(top + box.y());
    double x1 = Math.max(Math.round(left + box.x() + box.width()), x0 + 1);
    double y1 = Math.max(Math.round(top + box.y() + box.height()), y0 + 1);
    float x = (float) (x0 / scale);
    float y = (float) (y0 / scale);
    float width = (float) ((x1 - x0) / scale);
    float height = (float) ((y1 - y0) / scale);
    float clipX = clipGet(clip, X);
    float clipY = clipGet(clip, Y);
    if (x < clipX + clipGet(clip, WIDTH)
        && x + width > clipX
        && y < clipY + clipGet(clip, HEIGHT)
        && y + height > clipY) {
      rect(x, y, width, height, radius, 0, argb, 0, opacity, clip);
    }
  }

  /**
   * A squiggly underline of a field, in physical pixels from the content box at {@code left, top},
   * with its wave phase anchored to {@code origin} (the text's left edge in logical pixels) so
   * adjacent pieces join seamlessly, and kept inside the row that {@code box} reaches down to the
   * bottom of; left out when its clip leaves nothing of it.
   */
  private void squiggle(
      Text.Box box,
      double left,
      double top,
      double origin,
      float fontSize,
      double scale,
      int argb,
      float opacity,
      int clip) {
    if (argb >>> 24 == 0 || !(box.width() > 0)) {
      return;
    }
    double x0 = Math.round(left + box.x());
    double x1 = Math.max(Math.round(left + box.x() + box.width()), x0 + 1);
    float stroke = (float) Math.max(1.0 / scale, fontSize / 12.0);
    float amplitude = (float) Math.max(1.0 / scale, fontSize / 12.0);
    float wavelength = amplitude * 6;
    // On the underline, raised where the row below it is too short, so that a field's last row
    // does not clip its lower lobes.
    float mid = (float) Math.min(
        (Math.round(top + box.y()) + stroke * scale / 2) / scale,
        (top + box.y() + box.height()) / scale - amplitude - stroke / 2);
    // What the renderers draw: amplitude, half the stroke and a pixel beyond, under 2 logical
    // pixels at scales from 0.5. Cut to that around the clip, and to FAR beyond the root, so
    // that the GPU's floats measure the phase from near the pixels drawn, not from far out.
    float reach = 2;
    float clipX = clipGet(clip, X);
    float clipY = clipGet(clip, Y);
    double from = Math.max(x0 / scale, Math.max(clipX, -FAR) - reach);
    double to =
        Math.min(x1 / scale, Math.min(clipX + clipGet(clip, WIDTH), windowWidth + FAR) + reach);
    if (to <= from
        || mid - amplitude - stroke / 2 - reach >= clipY + clipGet(clip, HEIGHT)
        || mid + amplitude + stroke / 2 + reach <= clipY) {
      return;
    }
    float x = (float) from;
    float width = (float) (to - from);
    double turns = (x - origin) / wavelength;
    float phase = (float) (turns - Math.floor(turns));
    long offset = next();
    put(offset + X, x);
    put(offset + Y, mid);
    put(offset + WIDTH, width);
    put(offset + AMPLITUDE, amplitude);
    put(offset + WAVELENGTH, wavelength);
    put(offset + STROKE, stroke);
    data.set(ValueLayout.JAVA_INT, offset + CLIP, clip);
    data.set(ValueLayout.JAVA_INT, offset + KIND, SQUIGGLE);
    color(offset + COLOR, argb, opacity);
    put(offset + PHASE, phase);
    for (int slot = PHASE + 4; slot < STRIDE; slot += 4) {
      put(offset + slot, 0);
    }
    count++;
  }

  /** {@code v} on the next physical pixel boundary in the direction of {@code sign}. */
  private float outward(float v, int sign) {
    if (Float.isNaN(scale)) {
      return v;
    }
    double p = v * (double) scale;
    return (float) ((sign < 0 ? Math.floor(p + 1e-3) : Math.ceil(p - 1e-3)) / scale);
  }

  private void glyph(
      float x,
      float y,
      float width,
      float height,
      Atlas.Slot slot,
      int color,
      float opacity,
      int clip,
      float lightShare) {
    long offset = next();
    put(offset + X, x);
    put(offset + Y, y);
    put(offset + WIDTH, width);
    put(offset + HEIGHT, height);
    data.set(ValueLayout.JAVA_INT, offset + ATLAS, slot.x() | slot.y() << 16);
    data.set(ValueLayout.JAVA_INT, offset + ATLAS_SIZE, slot.width() | slot.height() << 16);
    data.set(ValueLayout.JAVA_INT, offset + CLIP, clip);
    data.set(ValueLayout.JAVA_INT, offset + KIND, slot.color() ? COLOR_GLYPH : GLYPH);
    // A color glyph keeps its own colors and takes only the alpha of the text color.
    color(offset + COLOR, slot.color() ? color | 0x00FFFFFF : color, opacity);
    data.set(ValueLayout.JAVA_INT, offset + PAGE, slot.page());
    put(offset + LIGHT_SHARE, lightShare);
    put(offset + DARK_GAMMA, rendering.darkGamma());
    put(offset + LIGHT_GAMMA, rendering.lightGamma());
    count++;
  }

  /** The offset of the next instance, with room for it. */
  private long next() {
    long offset = (long) count * STRIDE;
    if (offset == data.byteSize()) {
      data = grow(data);
    }
    return offset;
  }

  /**
   * The clip of the rounded rectangle from {@code l, t} to {@code r, b} with circular corner radii
   * {@code radii} (top left, top right, bottom right, bottom left) inside {@code outer}, as an
   * entry of the table; -1 when nothing of it is left.
   */
  private int clip(float l, float t, float r, float b, float[] radii, int outer) {
    return clip(l, t, r, b, radii, radii, outer);
  }

  /**
   * The clip of the rounded rectangle from {@code l, t} to {@code r, b} with corner radii {@code
   * rx} across and {@code ry} from top to bottom (top left, top right, bottom right, bottom left)
   * inside the clip {@code outer}, as an entry of the table; -1 when nothing of it is left.
   *
   * <p>The entry's rectangle is the intersection of the two boxes. Where the rectangle lies
   * inside the outer box, the entry keeps its radii; a corner that the outer box cuts off gets
   * none, and where that leaves out some of a rounded corner of the rectangle, or the radii would
   * be scaled otherwise in the smaller box, an entry of the whole rectangle with its radii comes
   * first, as the entry's parent. The parent after that is the first clip out along {@code
   * outer}'s chain whose rounded corners reach into the box: the box lies inside every one of
   * them, so their straight edges cut nothing it does not cut, and the others add nothing. So an
   * entry needs no parent unless rounded corners around it cut it, and nesting costs nothing where
   * they do not.
   */
  private int clip(float l, float t, float r, float b, float[] rx, float[] ry, int outer) {
    float outerX = clipGet(outer, X);
    float outerY = clipGet(outer, Y);
    float outerRight = outerX + clipGet(outer, WIDTH);
    float outerBottom = outerY + clipGet(outer, HEIGHT);
    float x = Math.max(l, outerX);
    float y = Math.max(t, outerY);
    float width = Math.min(r, outerRight) - x;
    float height = Math.min(b, outerBottom) - y;
    if (!(width > 0 && height > 0)) {
      return -1;
    }
    float right = x + width;
    float bottom = y + height;
    int parent = reaching(outer, x, y, right, bottom);
    boolean cutLeft = l < outerX;
    boolean cutTop = t < outerY;
    boolean cutRight = r > outerRight;
    boolean cutBottom = b > outerBottom;
    if (!(cutLeft || cutTop || cutRight || cutBottom)) {
      return entry(x, y, width, height, rx, ry, parent);
    }
    boolean[] cut = {
      cutLeft || cutTop, cutTop || cutRight, cutRight || cutBottom, cutBottom || cutLeft
    };
    float[] keptX = new float[4];
    float[] keptY = new float[4];
    boolean whole = true; // whether the box with the kept radii is the rectangle within it
    float halfW = (r - l) / 2;
    float halfH = (b - t) / 2;
    float keptHalfW = width / 2;
    float keptHalfH = height / 2;
    for (int c = 0; c < 4; c++) {
      float crx = fitRadius(rx[c], ry[c], halfW, halfH);
      float cry = fitRadius(ry[c], rx[c], halfH, halfW);
      if (!(crx > 0 && cry > 0)) {
        crx = 0;
        cry = 0;
      }
      if (cut[c]) {
        whole &= !(crx != 0 && corner(l, t, r, b, c, crx, cry, x, y, right, bottom));
      } else {
        keptX[c] = rx[c];
        keptY[c] = ry[c];
        float krx = fitRadius(rx[c], ry[c], keptHalfW, keptHalfH);
        float kry = fitRadius(ry[c], rx[c], keptHalfH, keptHalfW);
        if (!(krx > 0 && kry > 0)) {
          krx = 0;
          kry = 0;
        }
        whole &= krx == crx && kry == cry;
      }
    }
    if (whole) {
      return entry(x, y, width, height, keptX, keptY, parent);
    }
    return entry(x, y, width, height, SQUARE, SQUARE, entry(l, t, r - l, b - t, rx, ry, parent));
  }

  /**
   * The first clip from {@code clip} out along its chain whose rounded corners reach into the box
   * from {@code l, t} to {@code r, b}, which lies inside each of them; 0 for none.
   */
  private int reaching(int clip, float l, float t, float r, float b) {
    for (int c = clip; c != 0; c = clipParent(c)) {
      float x = clipGet(c, X);
      float y = clipGet(c, Y);
      float right = x + clipGet(c, WIDTH);
      float bottom = y + clipGet(c, HEIGHT);
      for (int k = 0; k < 4; k++) {
        float rx = clipGet(c, RADIUS + 4 * k);
        float ry = clipGet(c, CLIP_RADII_Y + 4 * k);
        if (rx > 0 && ry > 0 && corner(x, y, right, bottom, k, rx, ry, l, t, r, b)) {
          return c;
        }
      }
    }
    return 0;
  }

  /**
   * Whether corner {@code c} (top left, top right, bottom right, bottom left) of the rectangle
   * from {@code x0, y0} to {@code x1, y1}, the {@code rx} by {@code ry} rectangle where its
   * rounded corner lies, reaches into the box from {@code l, t} to {@code r, b} or within a
   * physical pixel of it: the box's own smoothed edge covers some of a pixel up to half a pixel
   * beyond it. A scene without a scale takes a logical pixel, which is enough at scales of 0.5 and
   * more.
   */
  private boolean corner(
      float x0,
      float y0,
      float x1,
      float y1,
      int c,
      float rx,
      float ry,
      float l,
      float t,
      float r,
      float b) {
    float reach = scale > 0 ? 1 / scale : 1;
    float left = c == 0 || c == 3 ? x0 : x1 - rx;
    float top = c < 2 ? y0 : y1 - ry;
    return left < r + reach && left + rx > l - reach && top < b + reach && top + ry > t - reach;
  }

  /**
   * One half axis {@code a} of a corner whose other half axis is {@code b}, scaled down together
   * with {@code b} so that they fit within {@code halfA} and {@code halfB}; 0 when either is 0 or
   * less.
   */
  private static float fitRadius(float a, float b, float halfA, float halfB) {
    if (!(a > 0 && b > 0 && halfA > 0 && halfB > 0)) {
      return 0;
    }
    if (a == b) {
      return Math.min(a, Math.min(halfA, halfB));
    }
    if (a <= halfA && b <= halfB) {
      return a;
    }
    double ka = halfA / (double) a;
    double kb = halfB / (double) b;
    return ka <= kb ? halfA : Math.min(halfA, (float) (a * kb));
  }

  /** Appends an entry to the clip table, scaling each corner's radii to fit, and returns its index. */
  private int entry(
      float x, float y, float width, float height, float[] rx, float[] ry, int parent) {
    long offset = (long) clipCount * CLIP_STRIDE;
    if (offset == clips.byteSize()) {
      clips = grow(clips);
    }
    clips.set(ValueLayout.JAVA_FLOAT, offset + X, x);
    clips.set(ValueLayout.JAVA_FLOAT, offset + Y, y);
    clips.set(ValueLayout.JAVA_FLOAT, offset + WIDTH, width);
    clips.set(ValueLayout.JAVA_FLOAT, offset + HEIGHT, height);
    float halfW = width / 2;
    float halfH = height / 2;
    for (int c = 0; c < 4; c++) {
      float fx = fitRadius(rx[c], ry[c], halfW, halfH);
      float fy = fitRadius(ry[c], rx[c], halfH, halfW);
      if (!(fx > 0 && fy > 0)) {
        fx = 0;
        fy = 0;
      }
      clips.set(ValueLayout.JAVA_FLOAT, offset + RADIUS + 4 * c, fx);
      clips.set(ValueLayout.JAVA_FLOAT, offset + CLIP_RADII_Y + 4 * c, fy);
    }
    clips.set(ValueLayout.JAVA_INT, offset + CLIP_PARENT, parent);
    for (long at = CLIP_PARENT + 4L; at < CLIP_RADII_Y; at += 4) {
      clips.set(ValueLayout.JAVA_INT, offset + at, 0);
    }
    return clipCount++;
  }

  private static MemorySegment grow(MemorySegment segment) {
    MemorySegment grown = Arena.ofAuto().allocate(segment.byteSize() * 2, Float.BYTES);
    grown.copyFrom(segment);
    return grown;
  }

  /**
   * Appends a rounded rectangle.
   *
   * @param fill the fill color as 0xAARRGGBB
   * @param border the border color as 0xAARRGGBB
   */
  public void rect(
      float x,
      float y,
      float width,
      float height,
      float radius,
      float borderWidth,
      int fill,
      int border) {
    rect(x, y, width, height, radius, borderWidth, fill, border, 1, 0);
  }

  /**
   * Appends a rounded rectangle with a radius per corner and a border per side.
   *
   * @param radii top left, top right, bottom right, bottom left
   * @param borders top, right, bottom, left
   * @param fill the fill color as 0xAARRGGBB
   * @param border the border color as 0xAARRGGBB
   */
  public void rect(
      float x,
      float y,
      float width,
      float height,
      float[] radii,
      float[] borders,
      int fill,
      int border) {
    rect(x, y, width, height, radii, borders, fill, border, 1, 0);
  }

  private void rect(
      float x,
      float y,
      float width,
      float height,
      float radius,
      float borderWidth,
      int fill,
      int border,
      float opacity,
      int clip) {
    rect(
        x,
        y,
        width,
        height,
        new float[] {radius, radius, radius, radius},
        new float[] {borderWidth, borderWidth, borderWidth, borderWidth},
        fill,
        border,
        opacity,
        clip);
  }

  private void rect(
      float x,
      float y,
      float width,
      float height,
      float[] radii,
      float[] borders,
      int fill,
      int border,
      float opacity,
      int clip) {
    long offset = next();
    put(offset + X, x);
    put(offset + Y, y);
    put(offset + WIDTH, width);
    put(offset + HEIGHT, height);
    radii(offset, radii);
    put(offset + BORDER_WIDTH, borders[0]);
    put(offset + BORDER_RIGHT, borders[1]);
    put(offset + BORDER_BOTTOM, borders[2]);
    put(offset + BORDER_LEFT, borders[3]);
    put(offset + ARC_START, 0);
    put(offset + ARC_GAP, 0);
    data.set(ValueLayout.JAVA_INT, offset + CLIP, clip);
    data.set(ValueLayout.JAVA_INT, offset + KIND, RECT);
    color(offset + FILL, fill, opacity);
    color(offset + BORDER, border, opacity);
    count++;
  }

  /** The radii of the corners: top left, top right, bottom right, bottom left. */
  private void radii(long offset, float[] radii) {
    put(offset + RADIUS, radii[0]);
    put(offset + RADIUS_TOP_RIGHT, radii[1]);
    put(offset + RADIUS_BOTTOM_RIGHT, radii[2]);
    put(offset + RADIUS_BOTTOM_LEFT, radii[3]);
  }

  private void color(long offset, int argb, float opacity) {
    float alpha = (argb >>> 24) / 255f * opacity;
    put(offset, SRGB_TO_LINEAR[argb >> 16 & 0xFF] * alpha);
    put(offset + 4, SRGB_TO_LINEAR[argb >> 8 & 0xFF] * alpha);
    put(offset + 8, SRGB_TO_LINEAR[argb & 0xFF] * alpha);
    put(offset + 12, alpha);
  }

  /** An 8-bit sRGB value in linear light, as the colors of a scene are converted. */
  static float linear(int srgb) {
    return SRGB_TO_LINEAR[srgb];
  }

  private void put(long offset, float value) {
    data.set(ValueLayout.JAVA_FLOAT, offset, value);
  }

  public int count() {
    return count;
  }

  /** The instances, {@link #STRIDE} bytes each, in the byte order of the machine. */
  public MemorySegment data() {
    return data.asSlice(0, (long) count * STRIDE);
  }

  /**
   * One float of one instance; {@code field} is one of the offsets above, plus 4 per channel, but
   * not one of the u32 slots.
   */
  public float get(int instance, int field) {
    return data.get(ValueLayout.JAVA_FLOAT, (long) instance * STRIDE + field);
  }

  /**
   * One u32 slot of one instance: {@link #CLIP} or {@link #KIND}, of a glyph {@link #ATLAS},
   * {@link #ATLAS_SIZE} or {@link #PAGE}, of an image {@link #IMAGE_SIZE}, {@link #LEVELS},
   * {@link #IMAGE_INDEX} or {@link #IMAGE_MASK}, of stops {@link #GRADIENT_SHAPE}, and of a shader
   * {@link #SHADER_INDEX}, {@link #SHADER_FALLBACK} or {@link #SHADER_BORDER}.
   */
  public int getInt(int instance, int field) {
    return data.get(ValueLayout.JAVA_INT, (long) instance * STRIDE + field);
  }

  /** The images that image instances refer to by their {@link #IMAGE_INDEX}, each once. */
  public List<Image> images() {
    return images;
  }

  /** The shader backgrounds that {@link #SHADER} instances refer to by {@link #SHADER_INDEX}. */
  public List<Background.Program> shaders() {
    return shaders;
  }

  /** Whether this scene contains any {@link #BLUR} instance. */
  public boolean hasBlur() {
    return hasBlur;
  }

  /**
   * The bytes of GPU memory a renderer may keep images in, {@link #DEFAULT_IMAGE_MEMORY} unless
   * set; the GPU renderer gives up the images drawn least recently beyond it, never one of the
   * scene it draws.
   */
  public long imageMemory() {
    return imageMemory;
  }

  /** Sets {@link #imageMemory()}. */
  public Scene imageMemory(long bytes) {
    if (bytes < 0) {
      throw new IllegalArgumentException(
          "The image memory is " + bytes + " bytes; it must be 0" + " or more.");
    }
    imageMemory = bytes;
    return this;
  }

  /** The atlas pages that glyphs refer to by their {@link #PAGE}; see {@link Atlas.Page}. */
  public List<Atlas.Page> pages() {
    return atlas.pages();
  }

  /** The color atlas pages that color glyphs refer to by their {@link #PAGE}; see {@link Atlas.Page}. */
  public List<Atlas.Page> colorPages() {
    return atlas.colorPages();
  }

  /** How many bytes the atlas's pages may take; see {@link Atlas#maxBytes}. */
  long atlasBytes() {
    return atlas.maxBytes();
  }

  /** The index of the instance's entry in the clip table, 0 when it is not clipped. */
  public int clipOf(int instance) {
    return data.get(ValueLayout.JAVA_INT, (long) instance * STRIDE + CLIP);
  }

  /** The number of entries in the clip table, entry 0 included. */
  public int clipCount() {
    return clipCount;
  }

  /** The clip table, {@link #CLIP_STRIDE} bytes per entry, in the byte order of the machine. */
  public MemorySegment clips() {
    return clips.asSlice(0, (long) clipCount * CLIP_STRIDE);
  }

  /**
   * One float of one clip; {@code field} is one of {@link #X} to {@code RADIUS + 12}, or {@link
   * #CLIP_RADII_Y} to {@code CLIP_RADII_Y + 12}.
   */
  public float clipGet(int clip, int field) {
    return clips.get(ValueLayout.JAVA_FLOAT, (long) clip * CLIP_STRIDE + field);
  }

  /**
   * The entry whose coverage a clip's is taken with, an earlier one, or 0 for none; see {@link
   * #CLIP_PARENT}.
   */
  public int clipParent(int clip) {
    return clips.get(ValueLayout.JAVA_INT, (long) clip * CLIP_STRIDE + CLIP_PARENT);
  }
}
