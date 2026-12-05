package com.rethinkj.ui.text;

import static java.lang.foreign.ValueLayout.JAVA_BYTE;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Vector;
import com.rethinkj.ui.render.Pixels;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.ref.Cleaner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Glyph bitmaps for drawing, rasterized once and kept in square pages, which a GPU renderer uploads
 * as textures: coverage pages of 8-bit coverage (1 byte per texel) and color pages of premultiplied
 * RGBA (4 bytes per texel). A glyph is identified by everything that changes its bitmap: font, size
 * in physical pixels, hinting, glyph id and quarter-pixel offset.
 *
 * <p>Glyphs are packed into rows (shelves) whose heights are multiples of 4 texels, but for a last
 * shelf that takes the rows left where only that rounding would keep a glyph out, each glyph with
 * one empty texel to its right and below it, so that no glyph's texels touch another's. The atlas
 * is bounded in entries and in bytes (counting real bytes across both kinds of pages). Beyond the
 * number of entries, the least recently used ones are forgotten, and their texels are reused once
 * nothing in their page is left. When a glyph fits into no page of its kind and another page would
 * exceed the bytes, the page of that kind used least recently is emptied for it; if there is none
 * to empty, pages of the other kind are {@linkplain Page#isDropped dropped}, those used least
 * recently first, until the new page fits. None of this touches a glyph used since the last {@link
 * #nextFrame}: the current frame may need more than the bounds, and then the atlas grows beyond
 * them, until {@link #shrink} drops the pages a later frame no longer uses. {@link #removeDropped}
 * then takes the dropped pages out of the lists, so that a renderer needs no more layers than the
 * pages that hold texels.
 *
 * <p>Each page records the region that changed since it was last {@link Page#takeChanged taken},
 * so that a renderer uploads only that.
 *
 * <p>An atlas is not thread-safe: it belongs to one {@link com.rethinkj.ui.App} or one render, and
 * the thread that draws it.
 */
public final class Atlas {

  /** The side of a page in texels when the constructor is not told otherwise. */
  public static final int PAGE_SIZE = 1024;

  /**
   * Where a glyph's bitmap lies in the atlas, in texels, and where it lies relative to the glyph's
   * origin, in physical pixels; one texel covers one physical pixel.
   *
   * @param page the index of the page in {@link #pages} or, when {@code color} is true, in {@link
   *     #colorPages}, or -1 for a glyph without ink, such as a space, or one too large for a page
   * @param left how far the bitmap's left edge lies right of the origin
   * @param top how far the bitmap's top edge lies above the baseline
   * @param color whether the slot lies in a color page ({@link #colorPages}) rather than a coverage
   *     page ({@link #pages})
   */
  public record Slot(
      int page, int x, int y, int width, int height, int left, int top, boolean color) {

    /** Whether there is nothing to draw. */
    public boolean isEmpty() {
      return page < 0;
    }
  }

  /** A rectangle of texels; empty when its width is 0. */
  public record Region(int x, int y, int width, int height) {

    public static final Region EMPTY = new Region(0, 0, 0, 0);

    public boolean isEmpty() {
      return width == 0;
    }
  }

  /**
   * One page: {@link #size} by {@link #size} texels, rows from the top, in native memory. A
   * coverage page ({@link #bytesPerTexel} 1, WebGPU {@code r8unorm}) holds one unsigned byte per
   * texel from 0 (none) to 255 (all). A color page ({@link #bytesPerTexel} 4, WebGPU {@code
   * rgba8unorm}) holds four bytes per texel: red, green and blue premultiplied by alpha in linear
   * light and encoded to 8-bit sRGB, and linear alpha from 0 to 255. Every texel next to a glyph's
   * bitmap is 0, so that sampling at its edge never picks up another; glyphs that were forgotten
   * may stay elsewhere.
   */
  public static final class Page {

    // Frees a page's texels once the page is unreachable; a dropped page frees them at once.
    private static final Cleaner CLEANER = Cleaner.create();

    private final int size;
    private final int bytesPerTexel;
    private MemorySegment pixels;
    private Cleaner.Cleanable free;
    private final List<int[]> shelves = new ArrayList<>(); // y, height, next free x
    private int bottom; // where the next shelf starts
    private int live; // entries whose texels lie here
    private long used; // the frame this page was last used in
    private int changedLeft;
    private int changedTop;
    private int changedRight;
    private int changedBottom;

    private Page(int size, int bytesPerTexel) {
      this.size = size;
      this.bytesPerTexel = bytesPerTexel;
      allocate();
      clearChanged();
    }

    private void allocate() {
      Arena arena = Arena.ofShared();
      pixels = arena.allocate((long) size * size * bytesPerTexel);
      free = CLEANER.register(this, arena::close);
    }

    public int size() {
      return size;
    }

    /** Bytes per texel: 1 for a coverage page, 4 for a color page. */
    public int bytesPerTexel() {
      return bytesPerTexel;
    }

    /**
     * Whether the atlas gave up this page's memory to make room for a page of the other kind: it
     * holds no texels, no slot refers to it, and {@link #pixels} is empty, until the atlas takes the
     * page up again for new glyphs of its kind. The page keeps its place, so that the indices of
     * the pages after it stay what slots already handed out say, until {@link
     * Atlas#removeDropped} takes it out.
     */
    public boolean isDropped() {
      return pixels.byteSize() == 0;
    }

    /**
     * The texels, read-only, {@code size * size * bytesPerTexel} bytes, none when dropped. The
     * segment is valid until the page is dropped or its atlas is no longer reachable; read it while
     * holding the page.
     */
    public MemorySegment pixels() {
      return pixels.asReadOnly();
    }

    /** The coverage of one texel on a coverage page, 0 to 255. */
    public int coverage(int x, int y) {
      return pixels.get(JAVA_BYTE, (long) y * size + x) & 0xFF;
    }

    /**
     * One texel of a color page as 0xAARRGGBB: linear alpha, and red, green and blue premultiplied
     * by alpha in linear light and encoded to 8-bit sRGB.
     */
    public int color(int x, int y) {
      long at = ((long) y * size + x) * 4;
      return (pixels.get(JAVA_BYTE, at + 3) & 0xFF) << 24
          | (pixels.get(JAVA_BYTE, at) & 0xFF) << 16
          | (pixels.get(JAVA_BYTE, at + 1) & 0xFF) << 8
          | (pixels.get(JAVA_BYTE, at + 2) & 0xFF);
    }

    /** The bounding box of the texels written since the last {@link #takeChanged}. */
    public Region changed() {
      return changedRight <= changedLeft
          ? Region.EMPTY
          : new Region(
              changedLeft, changedTop, changedRight - changedLeft, changedBottom - changedTop);
    }

    /**
     * {@link #changed}, and forgets it: the next call returns only what is written after this one.
     * A new page has nothing changed; a renderer uploads the region of each page it draws from
     * before drawing.
     */
    public Region takeChanged() {
      Region region = changed();
      clearChanged();
      return region;
    }

    private void clearChanged() {
      changedLeft = Integer.MAX_VALUE;
      changedTop = Integer.MAX_VALUE;
      changedRight = 0;
      changedBottom = 0;
    }

    /**
     * Finds room for a rectangle, or returns null; the position as {x, y}. A shelf's height is
     * the rectangle's rounded up to a multiple of 4, except that where only that rounding keeps
     * the rectangle out, the last shelf takes the rows that are left, as a page whose side is no
     * multiple of 4 has.
     */
    private int[] place(int width, int height) {
      if (width > size) {
        return null;
      }
      int rounded = (height + 3) & ~3;
      int[] taller = null;
      int[] last = null; // a last shelf lower than rounded but high enough
      for (int[] shelf : shelves) {
        if (shelf[2] + width <= size) {
          if (shelf[1] == rounded) {
            return take(shelf, width);
          }
          if (taller == null && shelf[1] > rounded) {
            taller = shelf;
          }
          if (last == null && shelf[1] >= height && shelf[1] < rounded) {
            last = shelf;
          }
        }
      }
      if (bottom + rounded <= size) {
        return take(shelf(rounded), width);
      }
      if (taller != null) {
        return take(taller, width);
      }
      if (last == null && bottom + height <= size) {
        last = shelf(size - bottom);
      }
      return last == null ? null : take(last, width);
    }

    /** A new shelf of this height below the others. */
    private int[] shelf(int height) {
      int[] shelf = {bottom, height, 0};
      shelves.add(shelf);
      bottom += height;
      return shelf;
    }

    private static int[] take(int[] shelf, int width) {
      int[] at = {shelf[2], shelf[0]};
      shelf[2] += width;
      return at;
    }

    /** Writes a bitmap at {x, y}, with an empty column to its right and an empty row below. */
    private void write(int x, int y, Font.Bitmap bitmap) {
      int width = bitmap.width();
      int height = bitmap.height();
      int rowBytes = width * bytesPerTexel;
      for (int row = 0; row <= height; row++) {
        long at = ((long) (y + row) * size + x) * bytesPerTexel;
        if (row < height) {
          MemorySegment.copy(bitmap.pixels(), row * rowBytes, pixels, JAVA_BYTE, at, rowBytes);
          pixels.asSlice(at + rowBytes, bytesPerTexel).fill((byte) 0);
        } else {
          pixels.asSlice(at, (long) (width + 1) * bytesPerTexel).fill((byte) 0);
        }
      }
      changedLeft = Math.min(changedLeft, x);
      changedTop = Math.min(changedTop, y);
      changedRight = Math.max(changedRight, x + width + 1);
      changedBottom = Math.max(changedBottom, y + height + 1);
    }

    /** Frees the texels; {@link #takeUp} takes the page up again. */
    private void drop() {
      shelves.clear();
      bottom = 0;
      live = 0;
      pixels = MemorySegment.NULL;
      free.clean();
      clearChanged();
    }

    /** Allocates the texels of a dropped page again and empties it. */
    private void takeUp() {
      allocate();
      reset();
    }

    /** Empties the page: all texels 0, which the next upload has to take whole. */
    private void reset() {
      shelves.clear();
      bottom = 0;
      live = 0;
      pixels.fill((byte) 0);
      changedLeft = 0;
      changedTop = 0;
      changedRight = size;
      changedBottom = size;
    }
  }

  private record VectorKey(Vector vector, int width, int height, int color) {}

  private static final double[] LINEAR = new double[256];

  static {
    for (int i = 0; i < 256; i++) {
      LINEAR[i] = Colors.linear(i / 255.0);
    }
  }

  private static final class Entry {
    Slot slot;
    long used;
    Entry prev;
    Entry next;
    final GlyphBucket bucket;
    final long glyphKey;
    final VectorKey vectorKey;

    Entry(Slot slot, GlyphBucket bucket, long glyphKey) {
      this.slot = slot;
      this.bucket = bucket;
      this.glyphKey = glyphKey;
      this.vectorKey = null;
    }

    Entry(Slot slot, VectorKey vectorKey) {
      this.slot = slot;
      this.bucket = null;
      this.glyphKey = 0;
      this.vectorKey = vectorKey;
    }
  }

  /** Open-addressed glyph lookup table for one (font, pixelSize, hinting) combination. */
  private static final class GlyphBucket {
    private static final long EMPTY = -1L;

    final Font font;
    final int pixelSizeBits;
    final TextRendering.Hinting hinting;
    private long[] keys;
    private Entry[] values;
    private int count;

    GlyphBucket(Font font, int pixelSizeBits, TextRendering.Hinting hinting) {
      this.font = font;
      this.pixelSizeBits = pixelSizeBits;
      this.hinting = hinting;
      this.keys = new long[64];
      Arrays.fill(this.keys, EMPTY);
      this.values = new Entry[64];
    }

    private static int mix(long key) {
      int h = (int) (key ^ (key >>> 32));
      h ^= h >>> 16;
      h *= 0x7feb352d;
      h ^= h >>> 15;
      return h;
    }

    Entry get(long key) {
      long[] ks = keys;
      int mask = ks.length - 1;
      for (int i = mix(key) & mask; ; i = (i + 1) & mask) {
        long k = ks[i];
        if (k == key) {
          return values[i];
        }
        if (k == EMPTY) {
          return null;
        }
      }
    }

    void put(long key, Entry entry) {
      if ((count + 1) * 2 > keys.length) {
        grow();
      }
      int mask = keys.length - 1;
      for (int i = mix(key) & mask; ; i = (i + 1) & mask) {
        long k = keys[i];
        if (k == EMPTY) {
          keys[i] = key;
          values[i] = entry;
          count++;
          return;
        }
        if (k == key) {
          values[i] = entry;
          return;
        }
      }
    }

    void remove(long key) {
      long[] ks = keys;
      Entry[] vs = values;
      int mask = ks.length - 1;
      for (int i = mix(key) & mask; ; i = (i + 1) & mask) {
        long k = ks[i];
        if (k == EMPTY) {
          return;
        }
        if (k == key) {
          count--;
          int gap = i;
          int j = (i + 1) & mask;
          while (ks[j] != EMPTY) {
            int home = mix(ks[j]) & mask;
            if (((gap - home) & mask) < ((j - home) & mask)) {
              ks[gap] = ks[j];
              vs[gap] = vs[j];
              gap = j;
            }
            j = (j + 1) & mask;
          }
          ks[gap] = EMPTY;
          vs[gap] = null;
          return;
        }
      }
    }

    private void grow() {
      long[] oldKeys = keys;
      Entry[] oldValues = values;
      int cap = oldKeys.length * 2;
      long[] nextKeys = new long[cap];
      Arrays.fill(nextKeys, EMPTY);
      Entry[] nextValues = new Entry[cap];
      int mask = cap - 1;
      for (int i = 0; i < oldKeys.length; i++) {
        long k = oldKeys[i];
        if (k != EMPTY) {
          int slot = mix(k) & mask;
          while (nextKeys[slot] != EMPTY) {
            slot = (slot + 1) & mask;
          }
          nextKeys[slot] = k;
          nextValues[slot] = oldValues[i];
        }
      }
      keys = nextKeys;
      values = nextValues;
    }
  }

  private final int pageSize;
  private final long maxBytes;
  private final int maxEntries;
  private final List<Page> pages = new ArrayList<>();
  private final List<Page> colorPages = new ArrayList<>();
  private final List<GlyphBucket> glyphBuckets = new ArrayList<>();
  private GlyphBucket lastBucket;
  private final Map<VectorKey, Entry> vectorEntries = new HashMap<>();
  // Intrusive LRU list: head is least recently used, tail is most recently used.
  private Entry head;
  private Entry tail;
  private int entryCount;
  private long frame;

  /** Pages of {@link #PAGE_SIZE} texels, up to 16 MiB of them and 16384 glyphs. */
  public Atlas() {
    this(PAGE_SIZE, 16L << 20, 16384);
  }

  /**
   * @param pageSize the side of a page in texels
   * @param maxBytes how many bytes the pages may take, at least one page's
   * @param maxEntries how many glyphs the atlas keeps, at least 1
   */
  public Atlas(int pageSize, long maxBytes, int maxEntries) {
    if (pageSize < 16
        || pageSize > 8192
        || maxBytes < (long) pageSize * pageSize
        || maxEntries < 1) {
      throw new IllegalArgumentException("an atlas needs pages of 16 to 8192 texels, room for one"
          + " page and one entry, was " + pageSize + ", " + maxBytes + ", " + maxEntries);
    }
    this.pageSize = pageSize;
    this.maxBytes = maxBytes;
    this.maxEntries = maxEntries;
  }

  /**
   * Starts a frame: glyphs used before may be evicted from now on, those used after this call not
   * until the next one. A scene calls this when it is built. It also starts a frame of the fonts'
   * caches of shaped runs, which keep the runs of the last two frames that shaped text.
   */
  public void nextFrame() {
    frame++;
    Font.nextFrame();
  }

  /**
   * While the pages take more than the bytes, {@linkplain Page#isDropped drops} those this frame
   * has not used, those used least recently first, so that the pages a frame needed beyond the
   * bytes go with the first frame that no longer uses them. A scene calls this once it is built,
   * before {@link #removeDropped}.
   */
  public void shrink() {
    while (bytes() > maxBytes) {
      int coverage = leastRecentlyUsedPage(pages);
      int color = leastRecentlyUsedPage(colorPages);
      if (coverage < 0 && color < 0) {
        return;
      }
      boolean dropColor =
          coverage < 0 || color >= 0 && colorPages.get(color).used < pages.get(coverage).used;
      int index = dropColor ? color : coverage;
      forget(dropColor, index);
      pages(dropColor).get(index).drop();
    }
  }

  /**
   * Takes the {@linkplain Page#isDropped dropped} pages of a kind out of its list: the pages after
   * them move down, and so do the slots the atlas keeps for their glyphs. A scene calls this once
   * it is built, and moves its own glyphs with the result.
   *
   * @param color the color pages rather than the coverage pages
   * @return for each page of the list before, its index now, or -1 for a dropped page; empty if no
   *     page was dropped
   */
  public int[] removeDropped(boolean color) {
    List<Page> list = pages(color);
    int[] moved = new int[list.size()];
    int kept = 0;
    for (int i = 0; i < list.size(); i++) {
      moved[i] = list.get(i).isDropped() ? -1 : kept++;
    }
    if (kept == list.size()) {
      return new int[0];
    }
    list.removeIf(Page::isDropped);
    for (Entry entry = head; entry != null; entry = entry.next) { // no entry lies in a dropped page
      Slot slot = entry.slot;
      if (slot.color() == color && !slot.isEmpty() && moved[slot.page()] != slot.page()) {
        entry.slot = new Slot(
            moved[slot.page()],
            slot.x(),
            slot.y(),
            slot.width(),
            slot.height(),
            slot.left(),
            slot.top(),
            color);
      }
    }
    return moved;
  }

  private GlyphBucket bucket(Font font, float pixelSize, TextRendering.Hinting hinting) {
    int sizeBits = Float.floatToIntBits(pixelSize);
    GlyphBucket b = lastBucket;
    if (b != null && b.font == font && b.pixelSizeBits == sizeBits && b.hinting == hinting) {
      return b;
    }
    for (int i = 0; i < glyphBuckets.size(); i++) {
      GlyphBucket candidate = glyphBuckets.get(i);
      if (candidate.font == font
          && candidate.pixelSizeBits == sizeBits
          && candidate.hinting == hinting) {
        lastBucket = candidate;
        return candidate;
      }
    }
    GlyphBucket created = new GlyphBucket(font, sizeBits, hinting);
    glyphBuckets.add(created);
    lastBucket = created;
    return created;
  }

  /**
   * The slot of a glyph, rasterized and stored if it is not there yet. It stays where it is at
   * least until the next {@link #nextFrame}.
   *
   * @param pixelSize the size in physical pixels, as {@link GlyphRun#pixelSize}
   * @param quarter how many quarter pixels right of a whole pixel the glyph's origin lies, 0 to 3
   */
  public Slot glyph(
      Font font, float pixelSize, TextRendering.Hinting hinting, int glyph, int quarter) {
    if (quarter < 0 || quarter > 3) {
      throw new IllegalArgumentException("quarter must be from 0 to 3, was " + quarter);
    }
    GlyphBucket bucket = bucket(font, pixelSize, hinting);
    long packed = (Integer.toUnsignedLong(glyph) << 2) | quarter;
    Entry entry = bucket.get(packed);
    if (entry != null) {
      if (entry.used != frame) {
        entry.used = frame;
        moveToLast(entry);
        if (!entry.slot.isEmpty()) {
          pages(entry.slot.color()).get(entry.slot.page()).used = frame;
        }
        if (entryCount > maxEntries) {
          trim();
        }
      }
      return entry.slot;
    }
    entry = new Entry(store(font.rasterize(glyph, pixelSize, hinting, quarter)), bucket, packed);
    bucket.put(packed, entry);
    linkLast(entry);
    entryCount++;
    entry.used = frame;
    if (!entry.slot.isEmpty()) {
      pages(entry.slot.color()).get(entry.slot.page()).used = frame;
    }
    if (entryCount > maxEntries) {
      trim();
    }
    return entry.slot;
  }

  /** The side of each page in texels. */
  public int pageSize() {
    return pageSize;
  }

  /**
   * The slot of a rasterized {@link Vector} at {@code width} by {@code height} physical pixels,
   * rasterized and stored in a color page if it is not cached yet. Returns an empty slot if the
   * bitmap does not fit in a page.
   */
  public Slot vector(Vector vector, int width, int height, int color) {
    int keyColor = vector.usesCurrentColor() ? color : 0;
    VectorKey key = new VectorKey(vector, width, height, keyColor);
    Entry entry = vectorEntries.get(key);
    if (entry == null) {
      if (width <= 0 || height <= 0 || width + 1 > pageSize || height + 1 > pageSize) {
        return new Slot(-1, 0, 0, 0, 0, 0, 0, true);
      }
      Pixels pixels = vector.rasterize(width, height, color);
      byte[] premul = premultiplied(pixels.rgba());
      entry = new Entry(
          store(new Font.Bitmap(0, 0, pixels.width(), pixels.height(), premul, true)), key);
      vectorEntries.put(key, entry);
      linkLast(entry);
      entryCount++;
    } else if (entry.used != frame) {
      moveToLast(entry);
    }
    entry.used = frame;
    if (!entry.slot.isEmpty()) {
      pages(entry.slot.color()).get(entry.slot.page()).used = frame;
    }
    if (entryCount > maxEntries) {
      trim();
    }
    return entry.slot;
  }

  private static byte[] premultiplied(byte[] rgba) {
    byte[] out = rgba.clone();
    for (int at = 0; at < out.length; at += 4) {
      int alpha = out[at + 3] & 0xFF;
      if (alpha != 255) {
        if (alpha == 0) {
          out[at] = 0;
          out[at + 1] = 0;
          out[at + 2] = 0;
        } else {
          double a = alpha / 255.0;
          for (int c = 0; c < 3; c++) {
            out[at + c] = (byte) Math.clamp(
                Math.round(Colors.srgb(LINEAR[out[at + c] & 0xFF] * a) * 255), 0, 255);
          }
        }
      }
    }
    return out;
  }

  /**
   * The coverage pages, which slots and glyph instances refer to by index; the list grows, and
   * loses its {@linkplain Page#isDropped dropped} pages to {@link #removeDropped}.
   */
  public List<Page> pages() {
    return Collections.unmodifiableList(pages);
  }

  /**
   * The color pages, which color slots and color glyph instances refer to by index; the list grows,
   * and loses its {@linkplain Page#isDropped dropped} pages to {@link #removeDropped}.
   */
  public List<Page> colorPages() {
    return Collections.unmodifiableList(colorPages);
  }

  private List<Page> pages(boolean color) {
    return color ? colorPages : pages;
  }

  /** How many bytes the pages may take, beyond which only a frame that needs more takes them. */
  public long maxBytes() {
    return maxBytes;
  }

  /** The number of glyphs kept. */
  public int size() {
    return entryCount;
  }

  /** The bytes the pages take, across both coverage and color pages; a dropped page takes none. */
  public long bytes() {
    long bytes = 0;
    for (Page page : pages) {
      bytes += page.pixels.byteSize();
    }
    for (Page page : colorPages) {
      bytes += page.pixels.byteSize();
    }
    return bytes;
  }

  private Slot store(Font.Bitmap bitmap) {
    boolean color = bitmap.color();
    int width = bitmap.width() + 1;
    int height = bitmap.height() + 1;
    // shortcut: a glyph larger than a page is not drawn; give it a page of its own when text that
    // large is needed.
    if (bitmap.width() == 0 || bitmap.height() == 0 || width > pageSize || height > pageSize) {
      return new Slot(-1, 0, 0, 0, 0, bitmap.left(), bitmap.top(), color);
    }
    List<Page> list = pages(color);
    int index = -1;
    int[] at = null;
    for (int i = 0; i < list.size() && at == null; i++) {
      Page page = list.get(i);
      if (page.isDropped()) {
        continue;
      }
      if (page.live == 0 && !page.shelves.isEmpty()) {
        page.reset(); // everything in it was forgotten
      }
      at = page.place(width, height);
      index = i;
    }
    if (at == null) {
      int bytesPerTexel = color ? 4 : 1;
      long pageBytes = (long) pageSize * pageSize * bytesPerTexel;
      index = bytes() + pageBytes <= maxBytes ? -1 : leastRecentlyUsedPage(list);
      if (index < 0) {
        int other;
        while (bytes() + pageBytes > maxBytes
            && (other = leastRecentlyUsedPage(pages(!color))) >= 0) {
          forget(!color, other);
          pages(!color).get(other).drop();
        }
        index = add(list, bytesPerTexel);
      } else {
        forget(color, index);
        list.get(index).reset();
      }
      at = list.get(index).place(width, height);
      if (at == null) {
        // An empty page holds any bitmap that is no larger than it; should one not fit anyway,
        // the glyph is left out as one larger than a page is.
        return new Slot(-1, 0, 0, 0, 0, bitmap.left(), bitmap.top(), color);
      }
    }
    Page page = list.get(index);
    page.write(at[0], at[1], bitmap);
    page.live++;
    return new Slot(
        index, at[0], at[1], bitmap.width(), bitmap.height(), bitmap.left(), bitmap.top(), color);
  }

  /** A new page in {@code list}, in the place of a dropped one if there is one; its index. */
  private int add(List<Page> list, int bytesPerTexel) {
    for (int i = 0; i < list.size(); i++) {
      Page page = list.get(i);
      if (page.isDropped()) {
        page.takeUp();
        return i;
      }
    }
    list.add(new Page(pageSize, bytesPerTexel));
    return list.size() - 1;
  }

  /**
   * The page of {@code list} used longest ago and not in this frame, or -1 if every page is in use
   * or dropped.
   */
  private int leastRecentlyUsedPage(List<Page> list) {
    int oldest = -1;
    for (int i = 0; i < list.size(); i++) {
      if (!list.get(i).isDropped()
          && list.get(i).used < frame
          && (oldest < 0 || list.get(i).used < list.get(oldest).used)) {
        oldest = i;
      }
    }
    return oldest;
  }

  private void linkLast(Entry entry) {
    Entry last = tail;
    entry.prev = last;
    entry.next = null;
    tail = entry;
    if (last == null) {
      head = entry;
    } else {
      last.next = entry;
    }
  }

  private void unlink(Entry entry) {
    Entry prev = entry.prev;
    Entry next = entry.next;
    if (prev == null) {
      head = next;
    } else {
      prev.next = next;
    }
    if (next == null) {
      tail = prev;
    } else {
      next.prev = prev;
    }
    entry.prev = null;
    entry.next = null;
  }

  private void moveToLast(Entry entry) {
    if (entry != tail) {
      unlink(entry);
      linkLast(entry);
    }
  }

  private void removeEntry(Entry entry) {
    unlink(entry);
    entryCount--;
    if (entry.bucket != null) {
      entry.bucket.remove(entry.glyphKey);
    } else {
      vectorEntries.remove(entry.vectorKey);
    }
  }

  /** Forgets every glyph of a page. */
  private void forget(boolean color, int index) {
    for (Entry entry = head; entry != null; ) {
      Entry next = entry.next;
      if (entry.slot.color() == color && entry.slot.page() == index) {
        removeEntry(entry);
      }
      entry = next;
    }
  }

  /** Forgets the least recently used glyphs beyond the bound, as far as this frame allows. */
  private void trim() {
    while (entryCount > maxEntries && head != null) {
      Entry entry = head;
      if (entry.used == frame) {
        return; // so is everything after it
      }
      removeEntry(entry);
      if (!entry.slot.isEmpty()) {
        pages(entry.slot.color()).get(entry.slot.page()).live--;
      }
    }
  }
}
