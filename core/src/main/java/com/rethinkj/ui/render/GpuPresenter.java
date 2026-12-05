package com.rethinkj.ui.render;

import com.rethinkj.ui.gpu.Device;
import com.rethinkj.ui.gpu.GpuException;
import com.rethinkj.ui.gpu.Instance;
import com.rethinkj.ui.gpu.Surface;
import com.rethinkj.ui.gpu.SurfaceFrame;
import com.rethinkj.ui.gpu.SurfaceSource;
import com.rethinkj.ui.gpu.TextureFormat;
import com.rethinkj.ui.window.Window;
import com.rethinkj.ui.window.WindowHandle;
import com.rethinkj.ui.window.WindowLoop;
import java.util.List;
import java.util.Objects;

/**
 * Shows frames in a {@link Window} (with {@link WindowLoop}) or on an external native surface
 * ({@link WindowHandle}), drawn by the {@link GpuRenderer}, on the platform's backend (Direct3D 12
 * on Windows, Vulkan on Linux).
 *
 * <pre>{@code
 * try (Window window = Window.open("Lights", 480, 320);
 *     GpuPresenter presenter = new GpuPresenter(window)) {
 *   WindowLoop.run(window, new App<>(state, View::lights), presenter);
 * }
 * }</pre>
 *
 * <p>A presenter created with {@link #GpuPresenter(WindowHandle, boolean)} presents to a
 * caller-owned native surface (such as a Wayland layer-shell panel or an embedded window) without
 * an SDL {@link Window}. The caller drives it by calling {@link #present} directly ({@link
 * WindowLoop#run} still needs a {@link Window}); the surface's pixel size is {@code width * scale}
 * by {@code height * scale} rounded to integers, and {@link #close} releases only the wgpu surface
 * and renderer without touching the native surface or display.
 *
 * <p>The presenters of one thread share one wgpu instance, adapter and device, with the shader,
 * a render pipeline per surface format and the images on the GPU: the first presenter makes them,
 * on an adapter that can present to its surface, and they are closed with the last presenter, or
 * with the last {@link Hold} from {@link #hold} if the app keeps the context open while no
 * presenter is open. A window that opens next to others, as one torn off during a drag, or while a
 * {@link Hold} is open, shows its first frame without making a device (60 to 240 ms) or compiling
 * the pipeline (about 130 ms on Direct3D 12). What belongs to one surface stays its own: the
 * surface and its configuration, the buffers of the instances and clips, and the texture of its
 * app's glyph atlas.
 *
 * <p>The first presenter of a thread takes the device and makes the surface when it draws its first
 * frame, or when one of its methods below first needs them, not when it is made: the app builds its
 * first frame meanwhile, while the device that {@link #prepare} started is being finished. So what
 * can fail there, wgpu-native that cannot be loaded, no adapter that can present to the surface, a
 * surface without an sRGB format or requested transparent alpha mode, is thrown by that first call.
 * A presenter made while another presenter of its thread is open, drawn yet or not, takes the
 * device when it is made, and throws there.
 *
 * <p>The surface has an sRGB format, {@code BGRA8_UNORM_SRGB} where the system offers it, so that
 * blending happens in linear light; is opaque to the compositor by default, or premultiplied-alpha
 * when {@code transparent} is requested, with a second pass that stores alpha times the
 * sRGB-encoded color, as compositors blend it; and presents in step with the display ({@code
 * FIFO}). It
 * is configured with the surface's size in physical pixels and configured again when that changes,
 * the scale included. While a {@link Window} is minimized or hidden, or the surface has no size,
 * nothing is drawn: a window asks for a redraw when it is restored.
 *
 * <p>When the surface reports that it is out of date, as it may several times in a row while the
 * window is resized, the frame stays {@link #pending}: the loop offers the newest frame again a
 * refresh later, and the presenter then reads the size again and configures the surface anew.
 * Nothing is submitted for a frame that cannot be shown, and the loop calls the presenter only when
 * there is something new. Text is drawn from the scene's glyph atlas, of which only what changed
 * since the last frame drawn goes to the GPU ({@link #atlasUploads}); the presenter is meant to be
 * the only renderer of its app's atlas.
 *
 * <p>When the device is lost (a driver update or reset, the GPU removed), presenting throws a
 * {@link GpuException} of kind {@code DEVICE_LOST} with wgpu's reason, in every window, which ends
 * the loop; the presenters close as usual afterwards, in any order. The windows do not go on with
 * a new device: on Direct3D 12 a window's surface cannot be configured for another device while
 * the lost one holds its swapchain (DXGI refuses a second one, "window is in use", and wgpu-native
 * ends the process when configuring fails), and releasing a lost device may end the process too.
 * An app that wants to go on opens new windows, whose presenters make a new device once the old
 * ones are closed.
 *
 * <p>Like the window or native surface, the presenter belongs to the thread that created it. Close
 * it before closing the window or destroying the native surface.
 */
public final class GpuPresenter implements WindowLoop.Presenter, AutoCloseable {

  /** The formats the surface may have, the most wanted first: sRGB, to blend in linear light. */
  private static final List<TextureFormat> FORMATS =
      List.of(TextureFormat.BGRA8_UNORM_SRGB, TextureFormat.RGBA8_UNORM_SRGB);

  private final Window window;
  private final WindowHandle handle;
  private final boolean transparent;
  private final List<TextureFormat> formats;
  /** How many presenters of this thread are open, ready or not. */
  private static final ThreadLocal<int[]> OPEN = ThreadLocal.withInitial(() -> new int[1]);

  // Null until the first frame or the first method that needs them; see ready().
  private GpuContext context;
  private Surface surface;
  private GpuRenderer renderer;
  private TextureFormat format;
  private Surface.AlphaMode alphaMode;
  private boolean pending;
  private boolean presented;
  private long drawNanos;
  /** True when the surface asked to be configured again, even if the size is the same. */
  private boolean stale = true;

  private long frames;
  private boolean closed;

  /**
   * A presenter for the window; the first of its thread makes nothing yet, see the class's
   * description.
   *
   * @throws IllegalStateException if the device that the thread's other windows share cannot
   *     present to this window
   */
  public GpuPresenter(Window window) {
    this(Objects.requireNonNull(window, "window"), null, false, FORMATS);
  }

  /**
   * A presenter for an external native surface; the first of its thread makes nothing yet, see the
   * class's description. The caller owns the native surface and display and drives presentation by
   * calling {@link #present} directly; {@link #close} releases only the wgpu surface and renderer.
   *
   * @param handle the native surface handles
   * @param transparent {@code true} to composite with premultiplied alpha ({@code PREMULTIPLIED},
   *     falling back to {@code INHERIT} or {@code AUTO} if offered); {@code false} for an opaque
   *     surface
   * @throws IllegalStateException if the device that the thread's other presenters share cannot
   *     present to this surface, or if {@code transparent} is {@code true} and the surface offers
   *     no transparent alpha mode
   */
  public GpuPresenter(WindowHandle handle, boolean transparent) {
    this(null, Objects.requireNonNull(handle, "handle"), transparent, FORMATS);
  }

  /**
   * Keeps the current thread's shared GPU context (instance, device and compiled pipelines) alive
   * while no presenter is open, so a presenter opened later on the same thread reuses them without
   * making a new device or compiling pipelines again.
   *
   * <p>The device is still created by the first presenter that draws on the thread (or adopted
   * from {@link #prepare}); once created, it stays alive until every presenter and every {@link
   * Hold} on the thread are closed. Close the returned handle on the thread that created it, after
   * the last presenter.
   *
   * @throws UnsatisfiedLinkError if wgpu-native cannot be loaded
   */
  public static Hold hold() {
    return new Hold(GpuContext.forWindows(), Thread.currentThread());
  }

  /**
   * Thread-bound handle returned by {@link #hold} that keeps the thread's shared GPU context alive
   * while no presenter is open.
   */
  public static final class Hold implements AutoCloseable {

    private final GpuContext context;
    private final Thread owner;
    private boolean closed;

    private Hold(GpuContext context, Thread owner) {
      this.context = context;
      this.owner = owner;
    }

    /**
     * Releases this hold on the thread's shared GPU context; if no presenter or other hold remains
     * open on the thread, the instance, device and compiled pipelines are closed. Closing again
     * does nothing.
     *
     * @throws IllegalStateException if called from a thread other than the one that created this
     *     hold
     */
    @Override
    public void close() {
      if (Thread.currentThread() != owner) {
        throw new IllegalStateException("The GPU hold belongs to the thread \""
            + owner.getName()
            + "\"; it cannot be closed on the thread \""
            + Thread.currentThread().getName()
            + "\".");
      }
      if (!closed) {
        closed = true;
        context.release();
      }
    }
  }

  /**
   * Starts making what the first presenter needs, the device and the pipeline, on a thread of its
   * own, so that it is ready when that presenter draws: {@link Window#open} calls this, and the
   * work then overlaps with opening the window. An app may call it sooner, as at the start of its
   * {@code main}, to overlap it with its own start as well, unless {@code main} runs a script
   * instead ({@link com.rethinkj.ui.Script#handle}), which would make a device it never uses. Does nothing while that work runs or a
   * presenter is open; never needed, and what fails there is thrown by the presenter instead.
   */
  public static void prepare() {
    GpuContext.prepare();
  }

  /**
   * Closes what {@link #prepare} made if no presenter took it, after waiting for it to be made.
   * {@link Window} calls this when its last window closes, so that a window opened later gets a
   * device of its own, as without {@link #prepare}.
   */
  public static void discardPrepared() {
    GpuContext.discardPrepared();
  }

  /** With the surface formats to choose from, the most wanted first; for the tests. */
  GpuPresenter(Window window, List<TextureFormat> formats) {
    this(Objects.requireNonNull(window, "window"), null, false, formats);
  }

  private GpuPresenter(
      Window window, WindowHandle handle, boolean transparent, List<TextureFormat> formats) {
    this.window = window;
    this.handle = handle;
    this.transparent = transparent;
    this.formats = List.copyOf(formats);
    int[] open = OPEN.get();
    if (open[0] > 0) {
      ready(); // Windows.open closes the window again if this throws; then it is not counted
    }
    open[0]++;
  }

  /**
   * Takes the thread's context and makes the surface and the renderer, once.
   *
   * @throws UnsatisfiedLinkError if wgpu-native cannot be loaded
   * @throws com.rethinkj.ui.gpu.GpuException if there is no adapter that can present to the surface
   * @throws IllegalStateException if the surface offers no sRGB format, if a transparent surface
   *     offers no transparent alpha mode, or if the device that the thread's other presenters share
   *     cannot present to this surface
   */
  private void ready() {
    if (context != null) {
      return;
    }
    checkOpen();
    WindowHandle surfaceHandle = window != null ? window.handle() : handle;
    GpuContext taken = GpuContext.forWindows();
    Surface made = null;
    try {
      made = taken.instance().createSurface("window", source(surfaceHandle));
      choose(taken.deviceFor(made), made);
      renderer = new GpuRenderer(taken);
    } catch (RuntimeException | Error e) {
      if (made != null && !made.isClosed()) {
        made.close();
      }
      taken.release();
      throw e;
    }
    surface = made;
    context = taken;
  }

  /** Chooses the surface's format and alpha mode for the adapter of {@code device}. */
  private void choose(Device device, Surface surface) {
    Surface.Capabilities capabilities = surface.capabilities(device);
    format = formats.stream()
        .filter(capabilities.formats()::contains)
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("The window's surface offers no sRGB"
            + " format, only " + capabilities.formats() + "; the renderer blends in linear"
            + " light and needs one of " + formats + "."));
    alphaMode = alphaMode(capabilities.alphaModes(), transparent);
  }

  /**
   * Picks the surface's composite alpha mode from what the surface advertises. An opaque presenter
   * uses {@code OPAQUE} where offered and {@code AUTO} otherwise; a transparent one prefers {@code
   * PREMULTIPLIED}, then {@code INHERIT}, then {@code AUTO}, and fails if none of those is offered.
   */
  static Surface.AlphaMode alphaMode(List<Surface.AlphaMode> offered, boolean transparent) {
    if (!transparent) {
      return offered.contains(Surface.AlphaMode.OPAQUE)
          ? Surface.AlphaMode.OPAQUE
          : Surface.AlphaMode.AUTO;
    }
    if (offered.contains(Surface.AlphaMode.PREMULTIPLIED)) {
      return Surface.AlphaMode.PREMULTIPLIED;
    }
    if (offered.contains(Surface.AlphaMode.INHERIT)) {
      return Surface.AlphaMode.INHERIT;
    }
    if (offered.contains(Surface.AlphaMode.AUTO)) {
      return Surface.AlphaMode.AUTO;
    }
    throw new IllegalStateException("The surface offers no transparent alpha mode, only "
        + offered
        + "; transparent presentation needs PREMULTIPLIED, INHERIT or AUTO.");
  }

  /** The surface's source for the window's handles. */
  private static SurfaceSource source(WindowHandle handle) {
    return switch (handle) {
      case WindowHandle.Win32(var hwnd, var hinstance) ->
        new SurfaceSource.WindowsHwnd(hinstance.address(), hwnd.address());
      case WindowHandle.Xlib(var display, long window) ->
        new SurfaceSource.XlibWindow(display.address(), window);
      case WindowHandle.Wayland(var display, var wlSurface) ->
        new SurfaceSource.WaylandSurface(display.address(), wlSurface.address());
    };
  }

  @Override
  public void present(Scene scene, float width, float height, float scale) {
    checkOpen();
    ready();
    pending = false;
    presented = false;
    drawNanos = 0;
    int pixelWidth = window != null ? window.pixelWidth() : Math.round(width * scale);
    int pixelHeight = window != null ? window.pixelHeight() : Math.round(height * scale);
    if (pixelWidth <= 0
        || pixelHeight <= 0
        || (window != null && (window.isMinimized() || window.isHidden()))) {
      return; // nothing to draw into; the window asks for a redraw when it is restored or shown
    }
    Device device = context.device(surface);
    Surface.Configuration configuration = surface.configuration();
    if (configuration == null
        || stale
        || configuration.width() != pixelWidth
        || configuration.height() != pixelHeight) {
      surface.configure(
          device,
          new Surface.Configuration(
              format, pixelWidth, pixelHeight, Surface.PresentMode.FIFO, alphaMode));
      stale = false;
    }
    SurfaceFrame frame = surface.acquireFrame();
    if (frame == null) {
      switch (surface.lastStatus()) {
        // The surface tried once more after configuring itself with the old size; the window's
        // size is read again when the loop offers the frame the next time.
        case OUTDATED, LOST -> {
          stale = true;
          pending = true;
        }
        case TIMEOUT -> pending = true;
        // Hidden: the window asks for a redraw when it shows again.
        case OCCLUDED -> {}
        default ->
          throw new IllegalStateException(
              "The window's surface gave no frame to draw" + " into: " + surface.lastStatus());
      }
      return;
    }
    long start = System.nanoTime();
    try {
      if (transparent) {
        renderer.drawForCompositor(scene, frame.view(), scale);
      } else {
        renderer.draw(scene, frame.view(), scale);
      }
    } catch (RuntimeException | Error e) {
      frame.close(); // gives the texture back, so the next present can acquire one
      throw e;
    }
    drawNanos = System.nanoTime() - start;
    frame.present();
    presented = true;
    frames++;
    if (frame.isSuboptimal()) {
      stale = true;
    }
  }

  @Override
  public boolean pending() {
    return pending;
  }

  @Override
  public boolean presented() {
    return presented;
  }

  /**
   * The time the renderer took to record and submit the frame's commands; configuring the
   * surface, waiting for a frame to draw into and presenting it are left out, as that is where
   * the display holds the frame back.
   */
  @Override
  public long drawNanos() {
    return drawNanos;
  }

  /** How many frames were drawn and presented. */
  public long frames() {
    return frames;
  }

  /**
   * How many times a region of a glyph atlas page went to the GPU: each page whole when it first
   * appears, then only what changed in it, and nothing in frames whose text needs no new glyphs.
   */
  public long atlasUploads() {
    ready();
    return renderer.atlasWrites();
  }

  /**
   * How many images went to the GPU for this window: each when it is first drawn on the device,
   * which the presenters of a thread share, and again only when it is drawn after the renderer
   * gave it up to stay within the scene's {@link Scene#imageMemory} or after a closing presenter
   * dropped images that no remaining presenter showed.
   */
  public long imageUploads() {
    ready();
    return renderer.imageUploads();
  }

  /** What draws, as wgpu describes the adapter. */
  public String adapter() {
    ready();
    return renderer.adapter();
  }

  /** The format of the window's surface, such as {@code BGRA8_UNORM_SRGB}. */
  public String surfaceFormat() {
    ready();
    return format.name();
  }

  /**
   * The wgpu instance shared by all presenters of this thread, for creating additional {@link
   * Surface}s of the app's own on the same thread.
   *
   * <p>The instance and everything made on it belong to this presenter's thread and stay valid only
   * while this presenter is open: do not close the returned instance, and close any surfaces,
   * pipelines and buffers created on it before closing the presenter (the last presenter of the
   * thread closes the instance and everything made on it). Calling this method initializes the
   * thread's device if not yet created, throwing the same exceptions as the first {@link #present};
   * for a surface of the app's own, check {@link Surface#capabilities(Device)} since the device was
   * chosen for this presenter's surface. After {@link GpuException.Kind#DEVICE_LOST}, see the class
   * description.
   *
   * @throws IllegalStateException if this presenter is closed, or if the surface cannot be set up
   *     as on the first {@link #present}
   * @throws GpuException if no adapter can present to this presenter's surface
   * @throws UnsatisfiedLinkError if wgpu-native cannot be loaded
   */
  public Instance instance() {
    checkOpen();
    ready();
    return context.instance();
  }

  /**
   * The wgpu device shared by all presenters of this thread, for creating shader modules,
   * pipelines, buffers and textures of the app's own on the same thread.
   *
   * <p>Its thread, lifetime and exceptions are those of {@link #instance}: do not close it, and
   * close what was created on it before closing the presenter.
   *
   * @throws IllegalStateException if this presenter is closed, or if the surface cannot be set up
   *     as on the first {@link #present}
   * @throws GpuException if no adapter can present to this presenter's surface
   * @throws UnsatisfiedLinkError if wgpu-native cannot be loaded
   */
  public Device device() {
    checkOpen();
    ready();
    return context.device(surface);
  }

  /** How many pipelines the shared context holds, one per surface format; for the tests. */
  int pipelines() {
    ready();
    return context.pipelines();
  }

  private void checkOpen() {
    if (closed) {
      throw new IllegalStateException("The GPU presenter is closed.");
    }
  }

  /**
   * Releases the wgpu surface and what the renderer made for it, without touching the window or
   * caller-owned native surface, and drops GPU images that no remaining presenter on the thread
   * shows. When no other presenter or {@link Hold} remains open on the thread, this also releases
   * the device and the instance. Closing it again does nothing.
   */
  @Override
  public void close() {
    if (!closed) {
      closed = true;
      OPEN.get()[0]--;
      if (context == null) {
        return; // it made nothing
      }
      try {
        renderer.close();
        if (!surface.isClosed()) {
          surface.close();
        }
      } finally {
        context.release();
      }
    }
  }
}
