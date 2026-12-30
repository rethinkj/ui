package com.rethinkj.ui.window;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.util.function.BooleanSupplier;
import java.util.function.LongUnaryOperator;

/**
 * Handwritten bindings for the Xlib and XSync calls the window makes on the X11 window SDL
 * created. Only X11 touches this class; it finds libX11 and libXext, which SDL has loaded, on
 * first use.
 *
 * <p>A resize of a window that draws with Vulkan is not in step with the window manager by
 * itself: the window manager resizes the window as the pointer moves, the app builds a swapchain
 * for a size the window has left by then, and the compositor shows the window at sizes the app
 * has not drawn. With {@code _NET_WM_SYNC_REQUEST} (EWMH) the window manager asks the app before
 * each step, holds the window's picture until the app has drawn the step, and then goes on. SDL
 * answers it only for OpenGL windows, so the window answers it itself ({@link
 * Window#drawn()}). What a resize uncovers before the app has drawn shows the window's
 * background, which SDL leaves {@code None}: whatever lay there, other windows' content
 * included.
 *
 * <p>Until its first frame the window has no content of its own either: the compositor would
 * show whatever its pixmap holds, other windows' content included, while the app starts its GPU.
 * Framed windows stay transparent to the compositor ({@code _NET_WM_WINDOW_OPACITY}) from before
 * they show until the first {@link Window#drawn()}. Frameless windows stay opaque with a solid
 * background pixel instead: on Mutter, mapping an undecorated window at opacity 0 leaves {@code
 * MetaWindowActorX11}'s cached paint volume without its drop shadow, and raising opacity later
 * does not invalidate it, leaving shadow trails when the window is moved.
 */
final class X11 {

  private X11() {}

  /** {@code int XChangeWindowAttributes(Display *, Window, unsigned long valuemask, XSetWindowAttributes *)} */
  static final FunctionDescriptor CHANGE_WINDOW_ATTRIBUTES =
      FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, JAVA_LONG, ADDRESS);
  /** {@code int XFlush(Display *)} */
  static final FunctionDescriptor FLUSH = FunctionDescriptor.of(JAVA_INT, ADDRESS);
  /** {@code Atom XInternAtom(Display *, const char *name, Bool only_if_exists)} */
  static final FunctionDescriptor INTERN_ATOM =
      FunctionDescriptor.of(JAVA_LONG, ADDRESS, ADDRESS, JAVA_INT);
  /** {@code Bool XQueryExtension(Display *, const char *, int *, int *, int *)} */
  static final FunctionDescriptor QUERY_EXTENSION =
      FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS);
  /** {@code int XConvertSelection(Display *, Atom, Atom, Atom, Window, Time)} */
  static final FunctionDescriptor CONVERT_SELECTION = FunctionDescriptor.of(
      JAVA_INT, ADDRESS, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG);
  /** {@code Status XGetWMProtocols(Display *, Window, Atom **protocols, int *count)} */
  static final FunctionDescriptor GET_WM_PROTOCOLS =
      FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, ADDRESS, ADDRESS);
  /** {@code Status XSetWMProtocols(Display *, Window, Atom *protocols, int count)} */
  static final FunctionDescriptor SET_WM_PROTOCOLS =
      FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, ADDRESS, JAVA_INT);
  /**
   * {@code int XChangeProperty(Display *, Window, Atom property, Atom type, int format, int mode,
   * const unsigned char *data, int nelements)}
   */
  static final FunctionDescriptor CHANGE_PROPERTY = FunctionDescriptor.of(
      JAVA_INT, ADDRESS, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT);
  /** {@code int XFree(void *)} */
  static final FunctionDescriptor FREE = FunctionDescriptor.of(JAVA_INT, ADDRESS);

  /** {@code XSyncValue}: {@code int hi; unsigned int lo;}, passed by value. */
  static final StructLayout SYNC_VALUE =
      MemoryLayout.structLayout(JAVA_INT.withName("hi"), JAVA_INT.withName("lo"));
  /** {@code XSyncCounter XSyncCreateCounter(Display *, XSyncValue initial)} */
  static final FunctionDescriptor SYNC_CREATE_COUNTER =
      FunctionDescriptor.of(JAVA_LONG, ADDRESS, SYNC_VALUE);
  /** {@code Status XSyncSetCounter(Display *, XSyncCounter, XSyncValue)} */
  static final FunctionDescriptor SYNC_SET_COUNTER =
      FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, SYNC_VALUE);
  /** {@code Status XSyncDestroyCounter(Display *, XSyncCounter)} */
  static final FunctionDescriptor SYNC_DESTROY_COUNTER =
      FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG);

  static final long CW_BACK_PIXEL = 1L << 1;
  static final long CW_BIT_GRAVITY = 1L << 4;
  static final int NORTH_WEST_GRAVITY = 1;
  static final long XA_CARDINAL = 6;
  static final int PROP_MODE_REPLACE = 0;

  /** {@code XSetWindowAttributes} on 64 bits: its size and the offsets of the fields set here. */
  static final long SET_WINDOW_ATTRIBUTES_SIZE = 112;

  static final long BACKGROUND_PIXEL = 8;
  static final long BIT_GRAVITY = 32;

  /** {@code XEvent} on 64 bits: its size, and the offsets of the fields read here. */
  static final long EVENT_SIZE = 192;

  static final long EVENT_TYPE = 0;
  static final int CONFIGURE_NOTIFY = 22;
  static final int SELECTION_CLEAR = 29;
  /** {@code XSelectionClearEvent}: Window window, Atom selection. */
  static final long CLEAR_WINDOW = 32;

  static final long CLEAR_SELECTION = 40;
  /** {@code XFixesSelectionNotifyEvent}: int subtype, Window owner, Atom selection. */
  static final long SELECTION_SUBTYPE = 40;

  static final long SELECTION_OWNER = 48;
  static final long SELECTION_ATOM = 56;
  static final long SELECTION_TIMESTAMP = 64;
  static final int SELECTION_NOTIFY = 31;
  /** {@code XSelectionEvent}: Window requestor, Atom selection, target, property, Time time. */
  static final long REQUESTOR = 32;

  static final long SELECTION = 40;
  static final long TARGET = 48;
  static final long PROPERTY = 56;
  static final long REQUEST_TIME = 64;
  static final int CLIENT_MESSAGE = 33;
  /** {@code XConfigureEvent.window} */
  static final long CONFIGURE_WINDOW = 40;
  /** {@code XClientMessageEvent}: window, message_type, format and data.l[0], each long. */
  static final long CLIENT_WINDOW = 32;

  static final long CLIENT_MESSAGE_TYPE = 40;
  static final long CLIENT_FORMAT = 48;
  static final long CLIENT_DATA = 56;

  static final int GENERIC_EVENT = 35;
  /** {@code XGenericEventCookie}: evtype, and data, which SDL has fetched when it calls the hook. */
  static final long COOKIE_EVTYPE = 36;

  static final long COOKIE_DATA = 48;
  static final int XI_BUTTON_PRESS = 4;
  /** {@code XIDeviceEvent.time} */
  static final long DEVICE_TIME = 40;

  // The atoms of the one display SDL opens, interned with the first window's counter.
  private static long wmProtocols;
  private static long syncRequest;

  private static final class H {
    static final SymbolLookup X11 = SymbolLookup.libraryLookup("libX11.so.6", Arena.global());

    static final MethodHandle CHANGE_WINDOW_ATTRIBUTES_H =
        bind(X11, "XChangeWindowAttributes", CHANGE_WINDOW_ATTRIBUTES);
    static final MethodHandle FLUSH_H = bind(X11, "XFlush", FLUSH);
    static final MethodHandle INTERN_ATOM_H = bind(X11, "XInternAtom", INTERN_ATOM);
    static final MethodHandle QUERY_EXTENSION_H = bind(X11, "XQueryExtension", QUERY_EXTENSION);
    static final MethodHandle CONVERT_SELECTION_H =
        bind(X11, "XConvertSelection", CONVERT_SELECTION);
    static final MethodHandle GET_WM_PROTOCOLS_H = bind(X11, "XGetWMProtocols", GET_WM_PROTOCOLS);
    static final MethodHandle SET_WM_PROTOCOLS_H = bind(X11, "XSetWMProtocols", SET_WM_PROTOCOLS);
    static final MethodHandle CHANGE_PROPERTY_H = bind(X11, "XChangeProperty", CHANGE_PROPERTY);
    static final MethodHandle FREE_H = bind(X11, "XFree", FREE);

    static MethodHandle bind(SymbolLookup library, String name, FunctionDescriptor d) {
      MemorySegment symbol =
          library.find(name).orElseThrow(() -> new UnsatisfiedLinkError("No function " + name));
      return Linker.nativeLinker().downcallHandle(symbol, d);
    }
  }

  private static final class Sync {
    static final SymbolLookup XEXT = SymbolLookup.libraryLookup("libXext.so.6", Arena.global());

    static final MethodHandle CREATE_COUNTER_H =
        H.bind(XEXT, "XSyncCreateCounter", SYNC_CREATE_COUNTER);
    static final MethodHandle SET_COUNTER_H = H.bind(XEXT, "XSyncSetCounter", SYNC_SET_COUNTER);
    static final MethodHandle DESTROY_COUNTER_H =
        H.bind(XEXT, "XSyncDestroyCounter", SYNC_DESTROY_COUNTER);
  }

  /**
   * Has the X server fill what a resize uncovers with this color, and keep what the window shows
   * at its top left, until the app draws the new size.
   */
  static void background(MemorySegment display, long window, int rgb) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment attributes = arena.allocate(SET_WINDOW_ATTRIBUTES_SIZE);
      attributes.set(JAVA_LONG, BACKGROUND_PIXEL, rgb & 0xFFFFFFL);
      attributes.set(JAVA_INT, BIT_GRAVITY, NORTH_WEST_GRAVITY);
      int _ = (int) H.CHANGE_WINDOW_ATTRIBUTES_H.invokeExact(
          display, window, CW_BACK_PIXEL | CW_BIT_GRAVITY, attributes);
      int _ = (int) H.FLUSH_H.invokeExact(display);
    } catch (Throwable t) {
      throw Sdl.failed(t);
    }
  }

  /**
   * Sets how opaque the compositor shows the window, from 0 for not at all to 0xFFFFFFFF for
   * fully. Without a compositor it does nothing.
   */
  static void opacity(MemorySegment display, long window, long opacity) {
    try (Arena arena = Arena.ofConfined()) {
      long property = atom(arena, display, "_NET_WM_WINDOW_OPACITY");
      int _ = (int) H.CHANGE_PROPERTY_H.invokeExact(
          display,
          window,
          property,
          XA_CARDINAL,
          32,
          PROP_MODE_REPLACE,
          arena.allocateFrom(JAVA_LONG, opacity),
          1);
      int _ = (int) H.FLUSH_H.invokeExact(display);
    } catch (Throwable t) {
      throw Sdl.failed(t);
    }
  }

  /**
   * Makes the counter the window manager waits on during a resize and adds {@code
   * _NET_WM_SYNC_REQUEST} to the window's protocols. Before the window is shown: Mutter reads
   * the counter only then.
   *
   * @return the counter, or 0 where the X server or libXext offer none
   */
  static long syncCounter(MemorySegment display, long window) {
    try (Arena arena = Arena.ofConfined()) {
      long counter;
      try {
        counter = (long) Sync.CREATE_COUNTER_H.invokeExact(display, arena.allocate(SYNC_VALUE));
      } catch (LinkageError _) {
        return 0; // no libXext; resizes stay unsynchronized
      }
      if (counter == 0) {
        return 0;
      }
      if (syncRequest == 0) {
        wmProtocols = atom(arena, display, "WM_PROTOCOLS");
        syncRequest = atom(arena, display, "_NET_WM_SYNC_REQUEST");
      }
      long property = atom(arena, display, "_NET_WM_SYNC_REQUEST_COUNTER");
      MemorySegment value = arena.allocateFrom(JAVA_LONG, counter); // format 32 is a long each
      int _ = (int) H.CHANGE_PROPERTY_H.invokeExact(
          display, window, property, XA_CARDINAL, 32, PROP_MODE_REPLACE, value, 1);
      // Added to the protocols SDL set (WM_DELETE_WINDOW, _NET_WM_PING).
      MemorySegment list = arena.allocate(ADDRESS);
      MemorySegment count = arena.allocate(JAVA_INT);
      long[] protocols = new long[0];
      if ((int) H.GET_WM_PROTOCOLS_H.invokeExact(display, window, list, count) != 0) {
        MemorySegment atoms = list.get(ADDRESS, 0);
        protocols = atoms.reinterpret(count.get(JAVA_INT, 0) * 8L).toArray(JAVA_LONG);
        int _ = (int) H.FREE_H.invokeExact(atoms);
      }
      long[] with = java.util.Arrays.copyOf(protocols, protocols.length + 1);
      with[protocols.length] = syncRequest;
      int _ = (int) H.SET_WM_PROTOCOLS_H.invokeExact(
          display, window, arena.allocateFrom(JAVA_LONG, with), with.length);
      return counter;
    } catch (Throwable t) {
      throw Sdl.failed(t);
    }
  }

  /**
   * The value a {@code _NET_WM_SYNC_REQUEST} asks the counter to reach, or -1 when the event is
   * no such request.
   */
  static long syncRequest(MemorySegment event) {
    return syncRequest(event, wmProtocols, syncRequest);
  }

  /** With the display's atoms {@code WM_PROTOCOLS} and {@code _NET_WM_SYNC_REQUEST}. */
  static long syncRequest(MemorySegment event, long wmProtocols, long syncRequest) {
    if (syncRequest == 0
        || event.get(JAVA_INT, EVENT_TYPE) != CLIENT_MESSAGE
        || event.get(JAVA_LONG, CLIENT_MESSAGE_TYPE) != wmProtocols
        || event.get(JAVA_INT, CLIENT_FORMAT) != 32
        || event.get(JAVA_LONG, CLIENT_DATA) != syncRequest) {
      return -1;
    }
    // EWMH: data.l[2] the low 32 bits, data.l[3] the high ones.
    long low = event.get(JAVA_LONG, CLIENT_DATA + 16);
    long high = event.get(JAVA_LONG, CLIENT_DATA + 24);
    return high << 32 | low & 0xFFFFFFFFL;
  }

  /**
   * The server time, in milliseconds, of a press of a button as XInput 2 reports it, or -1 when the
   * event is no such press.
   */
  static long press(MemorySegment event) {
    if (event.get(JAVA_INT, EVENT_TYPE) != GENERIC_EVENT
        || event.get(JAVA_INT, COOKIE_EVTYPE) != XI_BUTTON_PRESS) {
      return -1;
    }
    MemorySegment data = event.get(ADDRESS, COOKIE_DATA).reinterpret(DEVICE_TIME + 8);
    return data.address() != 0 ? data.get(JAVA_LONG, DEVICE_TIME) : -1;
  }

  /** Sets the counter, which tells the window manager that the window has drawn its new size. */
  static void setCounter(MemorySegment display, long counter, long value) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment v = arena.allocate(SYNC_VALUE);
      v.set(JAVA_INT, 0, (int) (value >>> 32));
      v.set(JAVA_INT, 4, (int) value);
      int _ = (int) Sync.SET_COUNTER_H.invokeExact(display, counter, v);
      int _ = (int) H.FLUSH_H.invokeExact(display);
    } catch (Throwable t) {
      throw Sdl.failed(t);
    }
  }

  static void destroyCounter(MemorySegment display, long counter) {
    try {
      int _ = (int) Sync.DESTROY_COUNTER_H.invokeExact(display, counter);
    } catch (Throwable t) {
      throw Sdl.failed(t);
    }
  }

  /**
   * SDL subscribes to XFixes selection changes. The first event of that extension is the
   * selection notification. Its number depends on the server.
   */
  static ClipboardOffers clipboardOffers(MemorySegment display) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment base = arena.allocate(JAVA_INT);
      int found = (int) H.QUERY_EXTENSION_H.invokeExact(
          display,
          arena.allocateFrom("XFIXES"),
          arena.allocate(JAVA_INT),
          base,
          arena.allocate(JAVA_INT));
      if (found == 0) {
        return null;
      }
      long clipboard = atom(arena, display, "CLIPBOARD");
      long targets = atom(arena, display, "TARGETS");
      return new ClipboardOffers(
          base.get(JAVA_INT, 0), clipboard, targets, time -> confirm(clipboard, targets, time));
    } catch (Throwable t) {
      throw Sdl.failed(t);
    }
  }

  /** Sends a second, timestamped TARGETS request on a window of our own, separate from SDL's. */
  private static long confirm(long clipboard, long targets, long time) {
    for (Window window : Window.all()) {
      if (window.isOpen()
          && window.backend() instanceof X11Backend
          && window.handle() instanceof WindowHandle.Xlib handle) {
        try {
          int _ = (int) H.CONVERT_SELECTION_H.invokeExact(
              handle.display(), clipboard, targets, targets, handle.window(), time);
          int _ = (int) H.FLUSH_H.invokeExact(handle.display());
          return handle.window();
        } catch (Throwable t) {
          throw Sdl.failed(t);
        }
      }
    }
    return 0;
  }

  /** X11 announces an owner before SDL has the new list of formats from its TARGETS reply. */
  static final class ClipboardOffers {
    private final int selectionNotify;
    private final long clipboard;
    private final long targets;
    private final LongUnaryOperator confirm;
    private long sdlWindow;
    private boolean ours;
    private long generation;
    private boolean external;
    private boolean awaitingFormats;
    private long confirmTime;
    private long requestor;

    ClipboardOffers(int selectionNotify, long clipboard, long targets, LongUnaryOperator confirm) {
      this.selectionNotify = selectionNotify;
      this.clipboard = clipboard;
      this.targets = targets;
      this.confirm = confirm;
    }

    void event(MemorySegment event, int type) {
      if (type == SELECTION_CLEAR && event.get(JAVA_LONG, CLEAR_SELECTION) == clipboard) {
        sdlWindow = event.get(JAVA_LONG, CLEAR_WINDOW);
        ours = false;
        change(false, 0);
      } else if (type == selectionNotify && event.get(JAVA_LONG, SELECTION_ATOM) == clipboard) {
        ownerChanged(event);
      } else if (type == SELECTION_NOTIFY
          && event.get(JAVA_LONG, SELECTION) == clipboard
          && event.get(JAVA_LONG, TARGET) == targets) {
        formatsReply(event);
      }
    }

    private void ownerChanged(MemorySegment event) {
      long owner = event.get(JAVA_LONG, SELECTION_OWNER);
      if (owner != 0 && owner == sdlWindow) {
        // SDL can take the selection back on a timeout without announcing a local copy.
        updated(true);
      } else if (!ours) {
        // Only SetSelectionOwner with a live owner can answer SDL's request for formats.
        boolean present = event.get(JAVA_INT, SELECTION_SUBTYPE) == 0 && owner != 0;
        change(present, event.get(JAVA_LONG, SELECTION_TIMESTAMP));
      }
    }

    private void change(boolean present, long time) {
      generation++;
      // Until an overlap is confirmed, SDL's reply may still be from an earlier owner.
      // Copying locally ends the offer, but cannot recall a request already sent.
      boolean outstanding = awaitingFormats || confirmTime != 0;
      confirmTime = present && outstanding ? time : 0;
      requestor = 0;
      external = present;
      awaitingFormats = present || outstanding;
    }

    void updated(boolean local) {
      if (local) {
        // SDL reports our own copy before XFixes echoes it. It needs no TARGETS reply.
        ours = true;
        change(false, 0);
      } else {
        awaitingFormats = false;
        confirmOverlap();
      }
    }

    /**
     * Two owners' replies to SDL can arrive in either order. Once SDL receives a reply, ask
     * the current owner to confirm the offer using the change's X server time. Do this at
     * the handoff so a later paste from a settled clipboard is synchronous.
     */
    void confirmOverlap() {
      if (!awaitingFormats && confirmTime != 0 && requestor == 0) {
        requestor = confirm.applyAsLong(confirmTime);
      }
    }

    void closed(long window) {
      if (requestor == window) {
        requestor = 0;
        confirmOverlap();
      }
    }

    BooleanSupplier pending() {
      long current = generation;
      return external && (awaitingFormats || confirmTime != 0)
          ? () -> current == generation && !awaitingFormats && confirmTime == 0
          : null;
    }

    private void formatsReply(MemorySegment event) {
      long property = event.get(JAVA_LONG, PROPERTY);
      long time = event.get(JAVA_LONG, REQUEST_TIME);
      long window = event.get(JAVA_LONG, REQUESTOR);
      if (time == 0 && window != requestor) {
        // SDL requests TARGETS with CurrentTime. An owner that declines it may still serve
        // text, but SDL sends no clipboard update for that reply.
        sdlWindow = window;
        if (awaitingFormats && property == 0) {
          updated(false);
          Window.wake();
        }
      } else if (requestor != 0
          && window == requestor
          && time == confirmTime
          && (property == targets || property == 0)) {
        confirmTime = 0;
        requestor = 0;
        Window.wake();
      }
    }
  }

  private static long atom(Arena arena, MemorySegment display, String name) throws Throwable {
    return (long) H.INTERN_ATOM_H.invokeExact(display, arena.allocateFrom(name), 0);
  }
}
