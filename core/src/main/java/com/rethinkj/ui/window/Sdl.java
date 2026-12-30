package com.rethinkj.ui.window;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BOOLEAN;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_FLOAT;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

import com.rethinkj.ui.natives.Natives;
import com.rethinkj.ui.render.Pixels;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

/**
 * Handwritten bindings for the part of SDL 3 that the window uses, written against SDL 3.4.
 *
 * <p>The descriptors are constants, so that GraalVM native image can register them. The method
 * handles live in nested holders: {@link H} for what opening a window and its first frame need,
 * the others by topic. Each is initialized on its first call and only then binds its handles and
 * loads the library through {@link Natives}; nothing in this class loads it. Struct offsets are
 * written out by hand from SDL's headers, for 64-bit platforms.
 */
final class Sdl {

  private Sdl() {}

  static final int INIT_VIDEO = 0x20;

  // SDL_WindowFlags
  static final long WINDOW_FULLSCREEN = 0x1;
  static final long WINDOW_HIDDEN = 0x8;
  static final long WINDOW_BORDERLESS = 0x10;
  static final long WINDOW_RESIZABLE = 0x20;
  static final long WINDOW_MINIMIZED = 0x40;
  static final long WINDOW_MAXIMIZED = 0x80;
  static final long WINDOW_INPUT_FOCUS = 0x200;
  static final long WINDOW_HIGH_PIXEL_DENSITY = 0x2000;

  // SDL_HitTestResult
  static final int HITTEST_NORMAL = 0;
  static final int HITTEST_DRAGGABLE = 1;
  static final int HITTEST_RESIZE_TOPLEFT = 2;
  static final int HITTEST_RESIZE_TOP = 3;
  static final int HITTEST_RESIZE_TOPRIGHT = 4;
  static final int HITTEST_RESIZE_RIGHT = 5;
  static final int HITTEST_RESIZE_BOTTOMRIGHT = 6;
  static final int HITTEST_RESIZE_BOTTOM = 7;
  static final int HITTEST_RESIZE_BOTTOMLEFT = 8;
  static final int HITTEST_RESIZE_LEFT = 9;

  // SDL_EventAction
  static final int ADDEVENT = 0;

  // SDL_EventType
  static final int EVENT_FIRST = 0;
  static final int EVENT_LAST = 0xFFFF;
  static final int EVENT_SYSTEM_THEME_CHANGED = 0x108;
  static final int EVENT_WINDOW_SHOWN = 0x202;
  static final int EVENT_WINDOW_EXPOSED = 0x204;
  static final int EVENT_WINDOW_MOVED = 0x205;
  static final int EVENT_WINDOW_RESIZED = 0x206;
  static final int EVENT_WINDOW_PIXEL_SIZE_CHANGED = 0x207;
  static final int EVENT_WINDOW_MINIMIZED = 0x209;
  static final int EVENT_WINDOW_MAXIMIZED = 0x20A;
  static final int EVENT_WINDOW_RESTORED = 0x20B;
  static final int EVENT_WINDOW_MOUSE_ENTER = 0x20C;
  static final int EVENT_WINDOW_MOUSE_LEAVE = 0x20D;
  static final int EVENT_WINDOW_FOCUS_GAINED = 0x20E;
  static final int EVENT_WINDOW_FOCUS_LOST = 0x20F;
  static final int EVENT_WINDOW_CLOSE_REQUESTED = 0x210;
  static final int EVENT_WINDOW_HIT_TEST = 0x211;
  static final int EVENT_WINDOW_DISPLAY_CHANGED = 0x213;
  static final int EVENT_WINDOW_DISPLAY_SCALE_CHANGED = 0x214;
  static final int EVENT_DISPLAY_CURRENT_MODE_CHANGED = 0x156;
  static final int EVENT_WINDOW_LAST = 0x21A;
  static final int EVENT_KEY_DOWN = 0x300;
  static final int EVENT_KEY_UP = 0x301;
  static final int EVENT_TEXT_EDITING = 0x302;
  static final int EVENT_TEXT_INPUT = 0x303;
  static final int EVENT_MOUSE_MOTION = 0x400;
  static final int EVENT_MOUSE_BUTTON_DOWN = 0x401;
  static final int EVENT_MOUSE_BUTTON_UP = 0x402;
  static final int EVENT_MOUSE_WHEEL = 0x403;
  static final int EVENT_CLIPBOARD_UPDATE = 0x900;
  static final int EVENT_DROP_FILE = 0x1000;
  static final int EVENT_DROP_TEXT = 0x1001;
  static final int EVENT_DROP_BEGIN = 0x1002;
  static final int EVENT_DROP_COMPLETE = 0x1003;
  static final int EVENT_DROP_POSITION = 0x1004;

  // Mouse buttons and wheel direction
  static final int BUTTON_LEFT = 1;
  static final int BUTTON_MIDDLE = 2;
  static final int BUTTON_RIGHT = 3;
  static final int BUTTON_X1 = 4;
  static final int BUTTON_X2 = 5;
  static final int MOUSEWHEEL_FLIPPED = 1;

  // SDL_SystemCursor
  static final int SYSTEM_CURSOR_DEFAULT = 0;
  static final int SYSTEM_CURSOR_TEXT = 1;
  static final int SYSTEM_CURSOR_CROSSHAIR = 3;
  static final int SYSTEM_CURSOR_NWSE_RESIZE = 5;
  static final int SYSTEM_CURSOR_NESW_RESIZE = 6;
  static final int SYSTEM_CURSOR_EW_RESIZE = 7;
  static final int SYSTEM_CURSOR_NS_RESIZE = 8;
  static final int SYSTEM_CURSOR_NOT_ALLOWED = 10;
  static final int SYSTEM_CURSOR_POINTER = 11;

  // SDL_Keymod
  static final int KMOD_SHIFT = 0x0003;
  static final int KMOD_CTRL = 0x00C0;
  static final int KMOD_ALT = 0x0300;
  static final int KMOD_GUI = 0x0C00;
  static final int KMOD_CAPS = 0x2000;

  // Window properties
  static final String PROP_WINDOW_WIN32_HWND_POINTER = "SDL.window.win32.hwnd";
  static final String PROP_WINDOW_WIN32_INSTANCE_POINTER = "SDL.window.win32.instance";
  static final String PROP_WINDOW_X11_DISPLAY_POINTER = "SDL.window.x11.display";
  static final String PROP_WINDOW_X11_WINDOW_NUMBER = "SDL.window.x11.window";
  static final String PROP_WINDOW_WAYLAND_DISPLAY_POINTER = "SDL.window.wayland.display";
  static final String PROP_WINDOW_WAYLAND_SURFACE_POINTER = "SDL.window.wayland.surface";
  static final String PROP_TEXTINPUT_TYPE_NUMBER = "SDL.textinput.type";
  // SDL_TextInputType
  static final int TEXTINPUT_TYPE_TEXT_PASSWORD_HIDDEN = 4;

  // SDL_PixelFormat: bytes R, G, B, A in memory on little-endian machines, as Pixels holds them
  static final int PIXELFORMAT_ABGR8888 = 0x16762004;
  // SDL_Surface: SDL_SurfaceFlags flags, SDL_PixelFormat format, int w, h, pitch, void *pixels
  static final long SURFACE_PITCH = 16;
  static final long SURFACE_PIXELS = 24;

  // SDL_FlashOperation
  static final int FLASH_CANCEL = 0;
  static final int FLASH_BRIEFLY = 1;
  static final int FLASH_UNTIL_FOCUSED = 2;

  // SDL_SystemTheme
  static final int SYSTEM_THEME_UNKNOWN = 0;
  static final int SYSTEM_THEME_LIGHT = 1;
  static final int SYSTEM_THEME_DARK = 2;

  // SDL_FileDialogType
  static final int FILEDIALOG_OPENFILE = 0;
  static final int FILEDIALOG_SAVEFILE = 1;
  static final int FILEDIALOG_OPENFOLDER = 2;
  static final String PROP_FILE_DIALOG_FILTERS_POINTER = "SDL.filedialog.filters";
  static final String PROP_FILE_DIALOG_NFILTERS_NUMBER = "SDL.filedialog.nfilters";
  static final String PROP_FILE_DIALOG_WINDOW_POINTER = "SDL.filedialog.window";
  static final String PROP_FILE_DIALOG_LOCATION_STRING = "SDL.filedialog.location";
  static final String PROP_FILE_DIALOG_MANY_BOOLEAN = "SDL.filedialog.many";
  static final String PROP_FILE_DIALOG_TITLE_STRING = "SDL.filedialog.title";
  // SDL_DialogFileFilter: const char *name, const char *pattern
  static final long FILTER_SIZE = 16;
  static final long FILTER_NAME = 0;
  static final long FILTER_PATTERN = 8;

  // SDL_MessageBoxFlags and SDL_MessageBoxButtonFlags
  static final int MESSAGEBOX_ERROR = 0x10;
  static final int MESSAGEBOX_WARNING = 0x20;
  static final int MESSAGEBOX_INFORMATION = 0x40;
  static final int MESSAGEBOX_BUTTONS_LEFT_TO_RIGHT = 0x80;
  static final int MESSAGEBOX_BUTTON_RETURNKEY_DEFAULT = 0x1;
  static final int MESSAGEBOX_BUTTON_ESCAPEKEY_DEFAULT = 0x2;
  // SDL_MessageBoxButtonData: SDL_MessageBoxButtonFlags flags, int buttonID, const char *text
  static final long BUTTON_DATA_SIZE = 16;
  static final long BUTTON_DATA_FLAGS = 0;
  static final long BUTTON_DATA_ID = 4;
  static final long BUTTON_DATA_TEXT = 8;
  // SDL_MessageBoxData: SDL_MessageBoxFlags flags, SDL_Window *window, const char *title,
  // const char *message, int numbuttons, const SDL_MessageBoxButtonData *buttons,
  // const SDL_MessageBoxColorScheme *colorScheme
  static final long MESSAGEBOX_DATA_SIZE = 56;
  static final long MESSAGEBOX_FLAGS = 0;
  static final long MESSAGEBOX_WINDOW = 8;
  static final long MESSAGEBOX_TITLE = 16;
  static final long MESSAGEBOX_MESSAGE = 24;
  static final long MESSAGEBOX_NUMBUTTONS = 32;
  static final long MESSAGEBOX_BUTTONS = 40;
  static final long MESSAGEBOX_COLOR_SCHEME = 48;

  // SDL_TrayEntryFlags
  static final int TRAYENTRY_BUTTON = 0x00000001;
  static final int TRAYENTRY_CHECKBOX = 0x00000002;
  static final int TRAYENTRY_SUBMENU = 0x00000004;
  static final int TRAYENTRY_DISABLED = 0x80000000;
  static final int TRAYENTRY_CHECKED = 0x40000000;

  static final String PROP_APP_METADATA_NAME_STRING = "SDL.app.metadata.name";
  static final String PROP_APP_METADATA_IDENTIFIER_STRING = "SDL.app.metadata.identifier";

  static final String HINT_NO_SIGNAL_HANDLERS = "SDL_NO_SIGNAL_HANDLERS";
  static final String HINT_IME_IMPLEMENTED_UI = "SDL_IME_IMPLEMENTED_UI";
  static final String HINT_MOUSE_DOUBLE_CLICK_RADIUS = "SDL_MOUSE_DOUBLE_CLICK_RADIUS";
  static final String HINT_MOUSE_FOCUS_CLICKTHROUGH = "SDL_MOUSE_FOCUS_CLICKTHROUGH";
  static final String HINT_WINDOW_ACTIVATE_WHEN_SHOWN = "SDL_WINDOW_ACTIVATE_WHEN_SHOWN";

  // SDL_Event is a union of 128 bytes. Every member starts with Uint32 type, Uint32 reserved and
  // Uint64 timestamp; window-specific events continue with SDL_WindowID windowID at 16.
  static final long EVENT_SIZE = 128;
  static final long EVENT_TYPE = 0;
  static final long EVENT_WINDOW_ID = 16;
  // SDL_ClipboardEvent: bool owner in place of a window ID
  static final long CLIPBOARD_OWNER = 16;
  // SDL_WindowEvent: Sint32 data1, data2
  static final long WINDOW_DATA1 = 20;
  static final long WINDOW_DATA2 = 24;
  // SDL_KeyboardEvent: SDL_KeyboardID which, SDL_Scancode scancode, SDL_Keycode key,
  // SDL_Keymod mod (Uint16), Uint16 raw, bool down, bool repeat
  static final long KEY_SCANCODE = 24;
  static final long KEY_KEY = 28;
  static final long KEY_MOD = 32;
  static final long KEY_DOWN = 36;
  static final long KEY_REPEAT = 37;
  // SDL_TextInputEvent: 4 bytes of padding, const char *text
  static final long TEXT_TEXT = 24;
  // SDL_TextEditingEvent: 4 bytes of padding, const char *text, Sint32 start, Sint32 length
  static final long EDITING_TEXT = 24;
  static final long EDITING_START = 32;
  static final long EDITING_LENGTH = 36;
  // SDL_MouseMotionEvent: SDL_MouseID which, SDL_MouseButtonFlags state, float x, y, xrel, yrel
  static final long MOTION_X = 28;
  static final long MOTION_Y = 32;
  // SDL_MouseButtonEvent: SDL_MouseID which, Uint8 button, bool down, Uint8 clicks, Uint8 padding,
  // float x, y
  static final long BUTTON_BUTTON = 24;
  static final long BUTTON_DOWN = 25;
  static final long BUTTON_CLICKS = 26;
  static final long BUTTON_X = 28;
  static final long BUTTON_Y = 32;
  // SDL_MouseWheelEvent: SDL_MouseID which, float x, y, SDL_MouseWheelDirection direction,
  // float mouse_x, mouse_y, Sint32 integer_x, integer_y
  static final long WHEEL_X = 24;
  static final long WHEEL_Y = 28;
  static final long WHEEL_DIRECTION = 32;
  static final long WHEEL_MOUSE_X = 36;
  static final long WHEEL_MOUSE_Y = 40;
  // SDL_DropEvent: float x, y, const char *source, const char *data
  static final long DROP_X = 20;
  static final long DROP_Y = 24;
  static final long DROP_DATA = 40;
  // SDL_UserEvent: Sint32 code, void *data1, void *data2
  static final long USER_CODE = 20;

  // SDL_DisplayMode: SDL_DisplayID displayID, SDL_PixelFormat format, int w, h,
  // float pixel_density, float refresh_rate, ...
  static final long DISPLAY_MODE_REFRESH_RATE = 20;

  // ---- callbacks

  /** {@code SDL_HitTestResult (*SDL_HitTest)(SDL_Window *win, const SDL_Point *area, void *data)} */
  static final FunctionDescriptor HIT_TEST =
      FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS);

  /** {@code bool (*SDL_EventFilter)(void *userdata, SDL_Event *event)} */
  static final FunctionDescriptor EVENT_FILTER =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS);

  /**
   * {@code void (*SDL_DialogFileCallback)(void *userdata, const char * const *filelist, int
   * filter)}
   */
  static final FunctionDescriptor DIALOG_FILE_CALLBACK =
      FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, JAVA_INT);

  /** {@code void (*SDL_TrayCallback)(void *userdata, SDL_TrayEntry *entry)} */
  static final FunctionDescriptor TRAY_CALLBACK = FunctionDescriptor.ofVoid(ADDRESS, ADDRESS);

  // ---- functions

  static final FunctionDescriptor SDL_INIT = FunctionDescriptor.of(JAVA_BOOLEAN, JAVA_INT);
  static final FunctionDescriptor SDL_QUIT = FunctionDescriptor.ofVoid();
  static final FunctionDescriptor SDL_GET_ERROR = FunctionDescriptor.of(ADDRESS);
  static final FunctionDescriptor SDL_SET_HINT =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_GET_HINT = FunctionDescriptor.of(ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_GET_CURRENT_VIDEO_DRIVER = FunctionDescriptor.of(ADDRESS);
  static final FunctionDescriptor SDL_CREATE_WINDOW =
      FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_LONG);
  static final FunctionDescriptor SDL_DESTROY_WINDOW = FunctionDescriptor.ofVoid(ADDRESS);
  static final FunctionDescriptor SDL_GET_WINDOW_ID = FunctionDescriptor.of(JAVA_INT, ADDRESS);
  static final FunctionDescriptor SDL_GET_WINDOW_FLAGS = FunctionDescriptor.of(JAVA_LONG, ADDRESS);
  static final FunctionDescriptor SDL_SHOW_WINDOW = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  static final FunctionDescriptor SDL_RAISE_WINDOW = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  static final FunctionDescriptor SDL_HIDE_WINDOW = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  static final FunctionDescriptor SDL_MINIMIZE_WINDOW =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  static final FunctionDescriptor SDL_MAXIMIZE_WINDOW =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  static final FunctionDescriptor SDL_RESTORE_WINDOW = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  static final FunctionDescriptor SDL_SET_WINDOW_TITLE =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_GET_WINDOW_SIZE =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_GET_WINDOW_SIZE_IN_PIXELS =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_SET_WINDOW_SIZE =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, JAVA_INT, JAVA_INT);
  static final FunctionDescriptor SDL_SET_WINDOW_MINIMUM_SIZE =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, JAVA_INT, JAVA_INT);
  static final FunctionDescriptor SDL_CAPTURE_MOUSE =
      FunctionDescriptor.of(JAVA_BOOLEAN, JAVA_BOOLEAN);
  static final FunctionDescriptor SDL_GET_GLOBAL_MOUSE_STATE =
      FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_GET_WINDOW_POSITION =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, ADDRESS);
  /** {@code bool SDL_SyncWindow(SDL_Window *window)} */
  static final FunctionDescriptor SDL_SYNC_WINDOW = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);

  static final FunctionDescriptor SDL_SET_WINDOW_POSITION =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, JAVA_INT, JAVA_INT);
  static final FunctionDescriptor SDL_GET_WINDOW_DISPLAY_SCALE =
      FunctionDescriptor.of(JAVA_FLOAT, ADDRESS);
  static final FunctionDescriptor SDL_GET_WINDOW_PIXEL_DENSITY =
      FunctionDescriptor.of(JAVA_FLOAT, ADDRESS);
  static final FunctionDescriptor SDL_GET_PRIMARY_DISPLAY = FunctionDescriptor.of(JAVA_INT);
  static final FunctionDescriptor SDL_GET_DISPLAY_CONTENT_SCALE =
      FunctionDescriptor.of(JAVA_FLOAT, JAVA_INT);
  static final FunctionDescriptor SDL_GET_DISPLAY_FOR_WINDOW =
      FunctionDescriptor.of(JAVA_INT, ADDRESS);
  static final FunctionDescriptor SDL_GET_CURRENT_DISPLAY_MODE =
      FunctionDescriptor.of(ADDRESS, JAVA_INT);
  /** {@code SDL_DisplayID SDL_GetDisplayForRect(const SDL_Rect *rect)} */
  static final FunctionDescriptor SDL_GET_DISPLAY_FOR_RECT =
      FunctionDescriptor.of(JAVA_INT, ADDRESS);
  /**
   * {@code bool SDL_GetDisplayUsableBounds(SDL_DisplayID, SDL_Rect *rect)}, and the same for
   * {@code SDL_GetDisplayBounds}
   */
  static final FunctionDescriptor SDL_GET_DISPLAY_BOUNDS =
      FunctionDescriptor.of(JAVA_BOOLEAN, JAVA_INT, ADDRESS);
  /**
   * {@code bool SDL_GetWindowBordersSize(SDL_Window *window, int *top, int *left, int *bottom,
   * int *right)}
   */
  static final FunctionDescriptor SDL_GET_WINDOW_BORDERS_SIZE =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS);
  /** {@code const char *SDL_GetDisplayName(SDL_DisplayID)} */
  static final FunctionDescriptor SDL_GET_DISPLAY_NAME = FunctionDescriptor.of(ADDRESS, JAVA_INT);
  /** {@code SDL_DisplayID *SDL_GetDisplays(int *count)}, which the caller frees with SDL_free */
  static final FunctionDescriptor SDL_GET_DISPLAYS = FunctionDescriptor.of(ADDRESS, ADDRESS);
  /** {@code SDL_Rect}: int x, y, w, h. */
  static final long RECT_SIZE = 16;

  static final FunctionDescriptor SDL_SET_WINDOW_HIT_TEST =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_SHOW_WINDOW_SYSTEM_MENU =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, JAVA_INT, JAVA_INT);
  static final FunctionDescriptor SDL_GET_WINDOW_PROPERTIES =
      FunctionDescriptor.of(JAVA_INT, ADDRESS);
  static final FunctionDescriptor SDL_GET_POINTER_PROPERTY =
      FunctionDescriptor.of(ADDRESS, JAVA_INT, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_GET_NUMBER_PROPERTY =
      FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG);
  static final FunctionDescriptor SDL_START_TEXT_INPUT =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  /** {@code bool SDL_StartTextInputWithProperties(SDL_Window *window, SDL_PropertiesID props)} */
  static final FunctionDescriptor SDL_START_TEXT_INPUT_WITH_PROPERTIES =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, JAVA_INT);

  static final FunctionDescriptor SDL_STOP_TEXT_INPUT =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  /** {@code SDL_PropertiesID SDL_CreateProperties(void)}, a Uint32, 0 on failure */
  static final FunctionDescriptor SDL_CREATE_PROPERTIES = FunctionDescriptor.of(JAVA_INT);

  static final FunctionDescriptor SDL_SET_NUMBER_PROPERTY =
      FunctionDescriptor.of(JAVA_BOOLEAN, JAVA_INT, ADDRESS, JAVA_LONG);
  static final FunctionDescriptor SDL_DESTROY_PROPERTIES = FunctionDescriptor.ofVoid(JAVA_INT);
  static final FunctionDescriptor SDL_SET_POINTER_PROPERTY =
      FunctionDescriptor.of(JAVA_BOOLEAN, JAVA_INT, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_SET_STRING_PROPERTY =
      FunctionDescriptor.of(JAVA_BOOLEAN, JAVA_INT, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_SET_BOOLEAN_PROPERTY =
      FunctionDescriptor.of(JAVA_BOOLEAN, JAVA_INT, ADDRESS, JAVA_BOOLEAN);
  /**
   * {@code void SDL_ShowFileDialogWithProperties(SDL_FileDialogType type, SDL_DialogFileCallback
   * callback, void *userdata, SDL_PropertiesID props)}
   */
  static final FunctionDescriptor SDL_SHOW_FILE_DIALOG_WITH_PROPERTIES =
      FunctionDescriptor.ofVoid(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT);
  /** {@code bool SDL_ShowMessageBox(const SDL_MessageBoxData *messageboxdata, int *buttonid)} */
  static final FunctionDescriptor SDL_SHOW_MESSAGE_BOX =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS);

  static final FunctionDescriptor SDL_TEXT_INPUT_ACTIVE =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  /** {@code bool SDL_SetTextInputArea(SDL_Window *window, const SDL_Rect *rect, int cursor)} */
  static final FunctionDescriptor SDL_SET_TEXT_INPUT_AREA =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, JAVA_INT);
  /** {@code bool SDL_GetTextInputArea(SDL_Window *window, SDL_Rect *rect, int *cursor)} */
  static final FunctionDescriptor SDL_GET_TEXT_INPUT_AREA =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, ADDRESS);
  /** {@code SDL_Keymod SDL_GetModState(void)}, a Uint16 */
  static final FunctionDescriptor SDL_GET_MOD_STATE = FunctionDescriptor.of(JAVA_SHORT);

  static final FunctionDescriptor SDL_SET_CLIPBOARD_TEXT =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  /** {@code char *SDL_GetClipboardText(void)}, which the caller frees with SDL_free */
  static final FunctionDescriptor SDL_GET_CLIPBOARD_TEXT = FunctionDescriptor.of(ADDRESS);
  /** {@code void *SDL_GetClipboardData(const char *, size_t *)}, freed with SDL_free. */
  static final FunctionDescriptor SDL_GET_CLIPBOARD_DATA =
      FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS);
  /** {@code bool SDL_OpenURL(const char *url)} */
  static final FunctionDescriptor SDL_OPEN_URL = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);

  static final FunctionDescriptor SDL_FREE = FunctionDescriptor.ofVoid(ADDRESS);
  static final FunctionDescriptor SDL_ADD_EVENT_WATCH =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_REMOVE_EVENT_WATCH =
      FunctionDescriptor.ofVoid(ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_WAIT_EVENT_TIMEOUT =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, JAVA_INT);
  static final FunctionDescriptor SDL_POLL_EVENT = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  static final FunctionDescriptor SDL_PUSH_EVENT = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  /**
   * {@code int SDL_PeepEvents(SDL_Event *events, int numevents, SDL_EventAction action, Uint32
   * minType, Uint32 maxType)}
   */
  static final FunctionDescriptor SDL_PEEP_EVENTS =
      FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT);

  static final FunctionDescriptor SDL_REGISTER_EVENTS = FunctionDescriptor.of(JAVA_INT, JAVA_INT);
  static final FunctionDescriptor SDL_CREATE_SYSTEM_CURSOR =
      FunctionDescriptor.of(ADDRESS, JAVA_INT);
  static final FunctionDescriptor SDL_SET_CURSOR = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  /** {@code SDL_Surface *SDL_CreateSurface(int width, int height, SDL_PixelFormat format)} */
  static final FunctionDescriptor SDL_CREATE_SURFACE =
      FunctionDescriptor.of(ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT);

  static final FunctionDescriptor SDL_DESTROY_SURFACE = FunctionDescriptor.ofVoid(ADDRESS);
  static final FunctionDescriptor SDL_ADD_SURFACE_ALTERNATE_IMAGE =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_SET_WINDOW_ICON =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_FLASH_WINDOW =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, JAVA_INT);
  /** {@code SDL_SystemTheme SDL_GetSystemTheme(void)} */
  static final FunctionDescriptor SDL_GET_SYSTEM_THEME = FunctionDescriptor.of(JAVA_INT);
  /** {@code bool SDL_SetAppMetadata(const char *name, const char *version, const char *id)} */
  static final FunctionDescriptor SDL_SET_APP_METADATA =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, ADDRESS);

  static final FunctionDescriptor SDL_GET_APP_METADATA_PROPERTY =
      FunctionDescriptor.of(ADDRESS, ADDRESS);

  // System tray (SDL_tray.h)
  static final FunctionDescriptor SDL_CREATE_TRAY =
      FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_SET_TRAY_ICON = FunctionDescriptor.ofVoid(ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_SET_TRAY_TOOLTIP =
      FunctionDescriptor.ofVoid(ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_CREATE_TRAY_MENU = FunctionDescriptor.of(ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_CREATE_TRAY_SUBMENU = FunctionDescriptor.of(ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_GET_TRAY_ENTRIES =
      FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_REMOVE_TRAY_ENTRY = FunctionDescriptor.ofVoid(ADDRESS);
  static final FunctionDescriptor SDL_INSERT_TRAY_ENTRY_AT =
      FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT);
  static final FunctionDescriptor SDL_SET_TRAY_ENTRY_CALLBACK =
      FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_GET_TRAY_ENTRY_CHECKED =
      FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
  static final FunctionDescriptor SDL_GET_TRAY_SUBMENU = FunctionDescriptor.of(ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_SET_TRAY_ENTRY_LABEL =
      FunctionDescriptor.ofVoid(ADDRESS, ADDRESS);
  static final FunctionDescriptor SDL_SET_TRAY_ENTRY_CHECKED =
      FunctionDescriptor.ofVoid(ADDRESS, JAVA_BOOLEAN);
  static final FunctionDescriptor SDL_SET_TRAY_ENTRY_ENABLED =
      FunctionDescriptor.ofVoid(ADDRESS, JAVA_BOOLEAN);
  static final FunctionDescriptor SDL_DESTROY_TRAY = FunctionDescriptor.ofVoid(ADDRESS);

  /**
   * The handles that opening a window and drawing its first frame need. The others wait in the
   * holders below, so that an app binds only what it calls.
   */
  private static final class H {
    static final MethodHandle INIT = bind("SDL_Init", SDL_INIT);
    static final MethodHandle GET_ERROR = bind("SDL_GetError", SDL_GET_ERROR);
    static final MethodHandle SET_HINT = bind("SDL_SetHint", SDL_SET_HINT);
    static final MethodHandle GET_HINT = bind("SDL_GetHint", SDL_GET_HINT);
    static final MethodHandle GET_CURRENT_VIDEO_DRIVER =
        bind("SDL_GetCurrentVideoDriver", SDL_GET_CURRENT_VIDEO_DRIVER);
    static final MethodHandle CREATE_WINDOW = bind("SDL_CreateWindow", SDL_CREATE_WINDOW);
    static final MethodHandle GET_WINDOW_ID = bind("SDL_GetWindowID", SDL_GET_WINDOW_ID);
    static final MethodHandle GET_WINDOW_FLAGS = bind("SDL_GetWindowFlags", SDL_GET_WINDOW_FLAGS);
    static final MethodHandle SHOW_WINDOW = bind("SDL_ShowWindow", SDL_SHOW_WINDOW);
    static final MethodHandle GET_WINDOW_SIZE_IN_PIXELS =
        bind("SDL_GetWindowSizeInPixels", SDL_GET_WINDOW_SIZE_IN_PIXELS);
    static final MethodHandle GET_WINDOW_POSITION =
        bind("SDL_GetWindowPosition", SDL_GET_WINDOW_POSITION);
    static final MethodHandle GET_WINDOW_DISPLAY_SCALE =
        bind("SDL_GetWindowDisplayScale", SDL_GET_WINDOW_DISPLAY_SCALE);
    static final MethodHandle GET_WINDOW_PIXEL_DENSITY =
        bind("SDL_GetWindowPixelDensity", SDL_GET_WINDOW_PIXEL_DENSITY);
    static final MethodHandle GET_PRIMARY_DISPLAY =
        bind("SDL_GetPrimaryDisplay", SDL_GET_PRIMARY_DISPLAY);
    static final MethodHandle GET_DISPLAY_CONTENT_SCALE =
        bind("SDL_GetDisplayContentScale", SDL_GET_DISPLAY_CONTENT_SCALE);
    static final MethodHandle GET_WINDOW_PROPERTIES =
        bind("SDL_GetWindowProperties", SDL_GET_WINDOW_PROPERTIES);
    static final MethodHandle GET_POINTER_PROPERTY =
        bind("SDL_GetPointerProperty", SDL_GET_POINTER_PROPERTY);
    static final MethodHandle GET_NUMBER_PROPERTY =
        bind("SDL_GetNumberProperty", SDL_GET_NUMBER_PROPERTY);
    static final MethodHandle FREE = bind("SDL_free", SDL_FREE);
    static final MethodHandle ADD_EVENT_WATCH = bind("SDL_AddEventWatch", SDL_ADD_EVENT_WATCH);
    static final MethodHandle WAIT_EVENT_TIMEOUT =
        bind("SDL_WaitEventTimeout", SDL_WAIT_EVENT_TIMEOUT);
    static final MethodHandle POLL_EVENT = bind("SDL_PollEvent", SDL_POLL_EVENT);
    static final MethodHandle PUSH_EVENT = bind("SDL_PushEvent", SDL_PUSH_EVENT);
    static final MethodHandle PEEP_EVENTS = bind("SDL_PeepEvents", SDL_PEEP_EVENTS);
    static final MethodHandle REGISTER_EVENTS = bind("SDL_RegisterEvents", SDL_REGISTER_EVENTS);
    static final MethodHandle GET_SYSTEM_THEME = bind("SDL_GetSystemTheme", SDL_GET_SYSTEM_THEME);
    static final MethodHandle SET_APP_METADATA = bind("SDL_SetAppMetadata", SDL_SET_APP_METADATA);
  }

  /** Changes the window after it opens, and closes it. */
  private static final class Manage {
    static final MethodHandle QUIT = bind("SDL_Quit", SDL_QUIT);
    static final MethodHandle DESTROY_WINDOW = bind("SDL_DestroyWindow", SDL_DESTROY_WINDOW);
    static final MethodHandle HIDE_WINDOW = bind("SDL_HideWindow", SDL_HIDE_WINDOW);
    static final MethodHandle RAISE_WINDOW = bind("SDL_RaiseWindow", SDL_RAISE_WINDOW);
    static final MethodHandle MINIMIZE_WINDOW = bind("SDL_MinimizeWindow", SDL_MINIMIZE_WINDOW);
    static final MethodHandle MAXIMIZE_WINDOW = bind("SDL_MaximizeWindow", SDL_MAXIMIZE_WINDOW);
    static final MethodHandle RESTORE_WINDOW = bind("SDL_RestoreWindow", SDL_RESTORE_WINDOW);
    static final MethodHandle SET_WINDOW_TITLE = bind("SDL_SetWindowTitle", SDL_SET_WINDOW_TITLE);
    static final MethodHandle GET_WINDOW_SIZE = bind("SDL_GetWindowSize", SDL_GET_WINDOW_SIZE);
    static final MethodHandle SET_WINDOW_SIZE = bind("SDL_SetWindowSize", SDL_SET_WINDOW_SIZE);
    static final MethodHandle SET_WINDOW_MINIMUM_SIZE =
        bind("SDL_SetWindowMinimumSize", SDL_SET_WINDOW_MINIMUM_SIZE);
    static final MethodHandle SET_WINDOW_POSITION =
        bind("SDL_SetWindowPosition", SDL_SET_WINDOW_POSITION);
    static final MethodHandle SYNC_WINDOW = bind("SDL_SyncWindow", SDL_SYNC_WINDOW);
    static final MethodHandle FLASH_WINDOW = bind("SDL_FlashWindow", SDL_FLASH_WINDOW);
    static final MethodHandle REMOVE_EVENT_WATCH =
        bind("SDL_RemoveEventWatch", SDL_REMOVE_EVENT_WATCH);
  }

  /** Asks about the displays and the window's frame. */
  private static final class Displays {
    static final MethodHandle GET_DISPLAY_FOR_WINDOW =
        bind("SDL_GetDisplayForWindow", SDL_GET_DISPLAY_FOR_WINDOW);
    static final MethodHandle GET_CURRENT_DISPLAY_MODE =
        bind("SDL_GetCurrentDisplayMode", SDL_GET_CURRENT_DISPLAY_MODE);
    static final MethodHandle GET_DISPLAY_FOR_RECT =
        bind("SDL_GetDisplayForRect", SDL_GET_DISPLAY_FOR_RECT);
    static final MethodHandle GET_DISPLAY_USABLE_BOUNDS =
        bind("SDL_GetDisplayUsableBounds", SDL_GET_DISPLAY_BOUNDS);
    static final MethodHandle GET_DISPLAY_BOUNDS =
        bind("SDL_GetDisplayBounds", SDL_GET_DISPLAY_BOUNDS);
    static final MethodHandle GET_WINDOW_BORDERS_SIZE =
        bind("SDL_GetWindowBordersSize", SDL_GET_WINDOW_BORDERS_SIZE);
    static final MethodHandle GET_DISPLAY_NAME = bind("SDL_GetDisplayName", SDL_GET_DISPLAY_NAME);
    static final MethodHandle GET_DISPLAYS = bind("SDL_GetDisplays", SDL_GET_DISPLAYS);
  }

  /** For a window without the system's frame. */
  private static final class Frame {
    static final MethodHandle SET_WINDOW_HIT_TEST =
        bind("SDL_SetWindowHitTest", SDL_SET_WINDOW_HIT_TEST);
    static final MethodHandle SHOW_WINDOW_SYSTEM_MENU =
        bind("SDL_ShowWindowSystemMenu", SDL_SHOW_WINDOW_SYSTEM_MENU);
  }

  /** The keyboard, the pointer and its cursor, and text input. */
  private static final class Input {
    static final MethodHandle GET_MOD_STATE = bind("SDL_GetModState", SDL_GET_MOD_STATE);
    static final MethodHandle CAPTURE_MOUSE = bind("SDL_CaptureMouse", SDL_CAPTURE_MOUSE);
    static final MethodHandle GET_GLOBAL_MOUSE_STATE =
        bind("SDL_GetGlobalMouseState", SDL_GET_GLOBAL_MOUSE_STATE);
    static final MethodHandle CREATE_SYSTEM_CURSOR =
        bind("SDL_CreateSystemCursor", SDL_CREATE_SYSTEM_CURSOR);
    static final MethodHandle SET_CURSOR = bind("SDL_SetCursor", SDL_SET_CURSOR);
    static final MethodHandle START_TEXT_INPUT = bind("SDL_StartTextInput", SDL_START_TEXT_INPUT);
    static final MethodHandle START_TEXT_INPUT_WITH_PROPERTIES =
        bind("SDL_StartTextInputWithProperties", SDL_START_TEXT_INPUT_WITH_PROPERTIES);
    static final MethodHandle STOP_TEXT_INPUT = bind("SDL_StopTextInput", SDL_STOP_TEXT_INPUT);
    static final MethodHandle TEXT_INPUT_ACTIVE =
        bind("SDL_TextInputActive", SDL_TEXT_INPUT_ACTIVE);
    static final MethodHandle SET_TEXT_INPUT_AREA =
        bind("SDL_SetTextInputArea", SDL_SET_TEXT_INPUT_AREA);
    static final MethodHandle GET_TEXT_INPUT_AREA =
        bind("SDL_GetTextInputArea", SDL_GET_TEXT_INPUT_AREA);
  }

  /** Property sets of one's own, for dialogs and password input. */
  private static final class Props {
    static final MethodHandle CREATE_PROPERTIES =
        bind("SDL_CreateProperties", SDL_CREATE_PROPERTIES);
    static final MethodHandle DESTROY_PROPERTIES =
        bind("SDL_DestroyProperties", SDL_DESTROY_PROPERTIES);
    static final MethodHandle SET_NUMBER_PROPERTY =
        bind("SDL_SetNumberProperty", SDL_SET_NUMBER_PROPERTY);
    static final MethodHandle SET_POINTER_PROPERTY =
        bind("SDL_SetPointerProperty", SDL_SET_POINTER_PROPERTY);
    static final MethodHandle SET_STRING_PROPERTY =
        bind("SDL_SetStringProperty", SDL_SET_STRING_PROPERTY);
    static final MethodHandle SET_BOOLEAN_PROPERTY =
        bind("SDL_SetBooleanProperty", SDL_SET_BOOLEAN_PROPERTY);
  }

  /** The system's dialogs, clipboard and browser, and the app's metadata as SDL holds it. */
  private static final class Desktop {
    static final MethodHandle SHOW_FILE_DIALOG_WITH_PROPERTIES =
        bind("SDL_ShowFileDialogWithProperties", SDL_SHOW_FILE_DIALOG_WITH_PROPERTIES);
    static final MethodHandle SHOW_MESSAGE_BOX = bind("SDL_ShowMessageBox", SDL_SHOW_MESSAGE_BOX);
    static final MethodHandle SET_CLIPBOARD_TEXT =
        bind("SDL_SetClipboardText", SDL_SET_CLIPBOARD_TEXT);
    static final MethodHandle GET_CLIPBOARD_TEXT =
        bind("SDL_GetClipboardText", SDL_GET_CLIPBOARD_TEXT);
    static final MethodHandle GET_CLIPBOARD_DATA =
        bind("SDL_GetClipboardData", SDL_GET_CLIPBOARD_DATA);
    static final MethodHandle OPEN_URL = bind("SDL_OpenURL", SDL_OPEN_URL);
    static final MethodHandle GET_APP_METADATA_PROPERTY =
        bind("SDL_GetAppMetadataProperty", SDL_GET_APP_METADATA_PROPERTY);
  }

  /** The window's icon. */
  private static final class Icon {
    static final MethodHandle CREATE_SURFACE = bind("SDL_CreateSurface", SDL_CREATE_SURFACE);
    static final MethodHandle DESTROY_SURFACE = bind("SDL_DestroySurface", SDL_DESTROY_SURFACE);
    static final MethodHandle ADD_SURFACE_ALTERNATE_IMAGE =
        bind("SDL_AddSurfaceAlternateImage", SDL_ADD_SURFACE_ALTERNATE_IMAGE);
    static final MethodHandle SET_WINDOW_ICON = bind("SDL_SetWindowIcon", SDL_SET_WINDOW_ICON);
  }

  /** System tray icon and context menu; bound only when an app shows a tray icon. */
  private static final class Tray {
    static final MethodHandle CREATE_TRAY = bind("SDL_CreateTray", SDL_CREATE_TRAY);
    static final MethodHandle SET_TRAY_ICON = bind("SDL_SetTrayIcon", SDL_SET_TRAY_ICON);
    static final MethodHandle SET_TRAY_TOOLTIP = bind("SDL_SetTrayTooltip", SDL_SET_TRAY_TOOLTIP);
    static final MethodHandle CREATE_TRAY_MENU = bind("SDL_CreateTrayMenu", SDL_CREATE_TRAY_MENU);
    static final MethodHandle CREATE_TRAY_SUBMENU =
        bind("SDL_CreateTraySubmenu", SDL_CREATE_TRAY_SUBMENU);
    static final MethodHandle GET_TRAY_ENTRIES = bind("SDL_GetTrayEntries", SDL_GET_TRAY_ENTRIES);
    static final MethodHandle REMOVE_TRAY_ENTRY =
        bind("SDL_RemoveTrayEntry", SDL_REMOVE_TRAY_ENTRY);
    static final MethodHandle INSERT_TRAY_ENTRY_AT =
        bind("SDL_InsertTrayEntryAt", SDL_INSERT_TRAY_ENTRY_AT);
    static final MethodHandle SET_TRAY_ENTRY_CALLBACK =
        bind("SDL_SetTrayEntryCallback", SDL_SET_TRAY_ENTRY_CALLBACK);
    static final MethodHandle GET_TRAY_ENTRY_CHECKED =
        bind("SDL_GetTrayEntryChecked", SDL_GET_TRAY_ENTRY_CHECKED);
    static final MethodHandle GET_TRAY_SUBMENU = bind("SDL_GetTraySubmenu", SDL_GET_TRAY_SUBMENU);
    static final MethodHandle SET_TRAY_ENTRY_LABEL =
        bind("SDL_SetTrayEntryLabel", SDL_SET_TRAY_ENTRY_LABEL);
    static final MethodHandle SET_TRAY_ENTRY_CHECKED =
        bind("SDL_SetTrayEntryChecked", SDL_SET_TRAY_ENTRY_CHECKED);
    static final MethodHandle SET_TRAY_ENTRY_ENABLED =
        bind("SDL_SetTrayEntryEnabled", SDL_SET_TRAY_ENTRY_ENABLED);
    static final MethodHandle DESTROY_TRAY = bind("SDL_DestroyTray", SDL_DESTROY_TRAY);
  }

  private static MethodHandle bind(String name, FunctionDescriptor descriptor) {
    MemorySegment symbol = Natives.lookup("sdl3")
        .find(name)
        .orElseThrow(() -> new UnsatisfiedLinkError(
            "SDL 3 has no function " + name + "; rethinkj UI needs SDL 3.4 or later."));
    return Linker.nativeLinker().downcallHandle(symbol, descriptor);
  }

  static boolean init(int flags) {
    try {
      return (boolean) H.INIT.invokeExact(flags);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void quit() {
    try {
      Manage.QUIT.invokeExact();
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static String getError() {
    try {
      return string((MemorySegment) H.GET_ERROR.invokeExact());
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setHint(String name, String value) {
    try (Arena arena = Arena.ofConfined()) {
      return (boolean) H.SET_HINT.invokeExact(arena.allocateFrom(name), arena.allocateFrom(value));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** The value of a hint, from SDL_SetHint or the environment, or null where it has none. */
  static String getHint(String name) {
    try (Arena arena = Arena.ofConfined()) {
      return string((MemorySegment) H.GET_HINT.invokeExact(arena.allocateFrom(name)));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** {@code windows}, {@code x11}, {@code wayland}, ... */
  static String getCurrentVideoDriver() {
    try {
      return string((MemorySegment) H.GET_CURRENT_VIDEO_DRIVER.invokeExact());
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static MemorySegment createWindow(String title, int width, int height, long flags) {
    try (Arena arena = Arena.ofConfined()) {
      return (MemorySegment)
          H.CREATE_WINDOW.invokeExact(arena.allocateFrom(title), width, height, flags);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void destroyWindow(MemorySegment window) {
    try {
      Manage.DESTROY_WINDOW.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static int getWindowID(MemorySegment window) {
    try {
      return (int) H.GET_WINDOW_ID.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static long getWindowFlags(MemorySegment window) {
    try {
      return (long) H.GET_WINDOW_FLAGS.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean showWindow(MemorySegment window) {
    try {
      return (boolean) H.SHOW_WINDOW.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean hideWindow(MemorySegment window) {
    try {
      return (boolean) Manage.HIDE_WINDOW.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean raiseWindow(MemorySegment window) {
    try {
      return (boolean) Manage.RAISE_WINDOW.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean minimizeWindow(MemorySegment window) {
    try {
      return (boolean) Manage.MINIMIZE_WINDOW.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean maximizeWindow(MemorySegment window) {
    try {
      return (boolean) Manage.MAXIMIZE_WINDOW.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean restoreWindow(MemorySegment window) {
    try {
      return (boolean) Manage.RESTORE_WINDOW.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setWindowTitle(MemorySegment window, String title) {
    try (Arena arena = Arena.ofConfined()) {
      return (boolean) Manage.SET_WINDOW_TITLE.invokeExact(window, arena.allocateFrom(title));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Writes width and height, in window coordinates, into the two ints at {@code size}. */
  static boolean getWindowSize(MemorySegment window, MemorySegment size) {
    try {
      return (boolean) Manage.GET_WINDOW_SIZE.invokeExact(window, size, size.asSlice(4));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Writes width and height in pixels into the two ints at {@code size}. */
  static boolean getWindowSizeInPixels(MemorySegment window, MemorySegment size) {
    try {
      return (boolean) H.GET_WINDOW_SIZE_IN_PIXELS.invokeExact(window, size, size.asSlice(4));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setWindowSize(MemorySegment window, int width, int height) {
    try {
      return (boolean) Manage.SET_WINDOW_SIZE.invokeExact(window, width, height);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setWindowMinimumSize(MemorySegment window, int width, int height) {
    try {
      return (boolean) Manage.SET_WINDOW_MINIMUM_SIZE.invokeExact(window, width, height);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Writes x and y into the two ints at {@code position}. */
  static boolean captureMouse(boolean enabled) {
    try {
      return (boolean) Input.CAPTURE_MOUSE.invokeExact(enabled);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Writes the pointer's position on the desktop as two floats; returns the buttons held. */
  static int getGlobalMouseState(MemorySegment position) {
    try {
      return (int) Input.GET_GLOBAL_MOUSE_STATE.invokeExact(position, position.asSlice(4));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean getWindowPosition(MemorySegment window, MemorySegment position) {
    try {
      return (boolean) H.GET_WINDOW_POSITION.invokeExact(window, position, position.asSlice(4));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setWindowPosition(MemorySegment window, int x, int y) {
    try {
      return (boolean) Manage.SET_WINDOW_POSITION.invokeExact(window, x, y);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /**
   * Waits, for a limited time, until the system has applied the moves and sizes asked for, which
   * X11 does later; false if it has not by then.
   */
  static boolean syncWindow(MemorySegment window) {
    try {
      return (boolean) Manage.SYNC_WINDOW.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static float getWindowDisplayScale(MemorySegment window) {
    try {
      return (float) H.GET_WINDOW_DISPLAY_SCALE.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static float getWindowPixelDensity(MemorySegment window) {
    try {
      return (float) H.GET_WINDOW_PIXEL_DENSITY.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static int getPrimaryDisplay() {
    try {
      return (int) H.GET_PRIMARY_DISPLAY.invokeExact();
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static float getDisplayContentScale(int display) {
    try {
      return (float) H.GET_DISPLAY_CONTENT_SCALE.invokeExact(display);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static int getDisplayForWindow(MemorySegment window) {
    try {
      return (int) Displays.GET_DISPLAY_FOR_WINDOW.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** The refresh rate of the display's current mode in hertz, or 0 if it is not known. */
  static float getCurrentRefreshRate(int display) {
    try {
      MemorySegment mode = (MemorySegment) Displays.GET_CURRENT_DISPLAY_MODE.invokeExact(display);
      if (mode.equals(MemorySegment.NULL)) {
        return 0;
      }
      return mode.reinterpret(DISPLAY_MODE_REFRESH_RATE + 4)
          .get(JAVA_FLOAT, DISPLAY_MODE_REFRESH_RATE);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** The display that holds the rectangle, or the one nearest to it; 0 if SDL says none. */
  static int displayForRect(int x, int y, int w, int h) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment rect = arena.allocate(RECT_SIZE, 4);
      rect.set(JAVA_INT, 0, x);
      rect.set(JAVA_INT, 4, y);
      rect.set(JAVA_INT, 8, w);
      rect.set(JAVA_INT, 12, h);
      return (int) Displays.GET_DISPLAY_FOR_RECT.invokeExact(rect);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /**
   * The part of a display that windows may take, without the taskbar or a dock, as x, y, width
   * and height in window coordinates, or its whole bounds; null if SDL cannot say.
   */
  static int[] displayBounds(int display, boolean usable) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment rect = arena.allocate(RECT_SIZE, 4);
      boolean ok = usable
          ? (boolean) Displays.GET_DISPLAY_USABLE_BOUNDS.invokeExact(display, rect)
          : (boolean) Displays.GET_DISPLAY_BOUNDS.invokeExact(display, rect);
      return ok ? rect.toArray(JAVA_INT) : null;
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** The window's frame around its content: top, left, bottom and right; null if unknown. */
  static int[] windowBordersSize(MemorySegment window) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment sides = arena.allocate(JAVA_INT, 4);
      boolean ok = (boolean) Displays.GET_WINDOW_BORDERS_SIZE.invokeExact(
          window, sides, sides.asSlice(4), sides.asSlice(8), sides.asSlice(12));
      return ok ? sides.toArray(JAVA_INT) : null;
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** A display's name, such as its model, or null. */
  static String displayName(int display) {
    try {
      return string((MemorySegment) Displays.GET_DISPLAY_NAME.invokeExact(display));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** The displays connected now. */
  static int[] displays() {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment count = arena.allocate(JAVA_INT);
      MemorySegment list = (MemorySegment) Displays.GET_DISPLAYS.invokeExact(count);
      if (list.equals(MemorySegment.NULL)) {
        return new int[0];
      }
      try {
        return list.reinterpret(4L * count.get(JAVA_INT, 0)).toArray(JAVA_INT);
      } finally {
        H.FREE.invokeExact(list);
      }
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setWindowHitTest(
      MemorySegment window, MemorySegment callback, MemorySegment data) {
    try {
      return (boolean) Frame.SET_WINDOW_HIT_TEST.invokeExact(window, callback, data);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Shows the system's window menu at a point in window coordinates. */
  static boolean showWindowSystemMenu(MemorySegment window, int x, int y) {
    try {
      return (boolean) Frame.SHOW_WINDOW_SYSTEM_MENU.invokeExact(window, x, y);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static int getWindowProperties(MemorySegment window) {
    try {
      return (int) H.GET_WINDOW_PROPERTIES.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static MemorySegment getPointerProperty(int properties, String name) {
    try (Arena arena = Arena.ofConfined()) {
      return (MemorySegment) H.GET_POINTER_PROPERTY.invokeExact(
          properties, arena.allocateFrom(name), MemorySegment.NULL);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static long getNumberProperty(int properties, String name) {
    try (Arena arena = Arena.ofConfined()) {
      return (long) H.GET_NUMBER_PROPERTY.invokeExact(properties, arena.allocateFrom(name), 0L);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean startTextInput(MemorySegment window) {
    try {
      return (boolean) Input.START_TEXT_INPUT.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /**
   * Starts text input for a hidden password ({@code SDL_TEXTINPUT_TYPE_TEXT_PASSWORD_HIDDEN} in
   * {@code SDL_PROP_TEXTINPUT_TYPE_NUMBER}); SDL keeps a copy of the properties. The type takes
   * effect only when text input starts, not while it is on.
   */
  static boolean startPasswordInput(MemorySegment window) {
    try (Arena arena = Arena.ofConfined()) {
      int properties = (int) Props.CREATE_PROPERTIES.invokeExact();
      if (properties == 0) {
        return false;
      }
      try {
        return (boolean) Props.SET_NUMBER_PROPERTY.invokeExact(
                properties, arena.allocateFrom(PROP_TEXTINPUT_TYPE_NUMBER), (long)
                    TEXTINPUT_TYPE_TEXT_PASSWORD_HIDDEN)
            && (boolean) Input.START_TEXT_INPUT_WITH_PROPERTIES.invokeExact(window, properties);
      } finally {
        Props.DESTROY_PROPERTIES.invokeExact(properties);
      }
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** @return the properties, or 0 if SDL has no memory for them */
  static int createProperties() {
    try {
      return (int) Props.CREATE_PROPERTIES.invokeExact();
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void destroyProperties(int properties) {
    try {
      Props.DESTROY_PROPERTIES.invokeExact(properties);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setPointerProperty(int properties, String name, MemorySegment value) {
    try (Arena arena = Arena.ofConfined()) {
      return (boolean)
          Props.SET_POINTER_PROPERTY.invokeExact(properties, arena.allocateFrom(name), value);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setNumberProperty(int properties, String name, long value) {
    try (Arena arena = Arena.ofConfined()) {
      return (boolean)
          Props.SET_NUMBER_PROPERTY.invokeExact(properties, arena.allocateFrom(name), value);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** SDL keeps a copy of the string. */
  static boolean setStringProperty(int properties, String name, String value) {
    try (Arena arena = Arena.ofConfined()) {
      return (boolean) Props.SET_STRING_PROPERTY.invokeExact(
          properties, arena.allocateFrom(name), arena.allocateFrom(value));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setBooleanProperty(int properties, String name, boolean value) {
    try (Arena arena = Arena.ofConfined()) {
      return (boolean)
          Props.SET_BOOLEAN_PROPERTY.invokeExact(properties, arena.allocateFrom(name), value);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /**
   * Returns at once; SDL calls {@code callback} later, on this thread while it pumps events or on
   * one of its own, or at once on failure.
   */
  static void showFileDialogWithProperties(
      int type, MemorySegment callback, MemorySegment userdata, int properties) {
    try {
      Desktop.SHOW_FILE_DIALOG_WITH_PROPERTIES.invokeExact(type, callback, userdata, properties);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Blocks until the box closes. */
  static boolean showMessageBox(MemorySegment data, MemorySegment buttonId) {
    try {
      return (boolean) Desktop.SHOW_MESSAGE_BOX.invokeExact(data, buttonId);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean stopTextInput(MemorySegment window) {
    try {
      return (boolean) Input.STOP_TEXT_INPUT.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean textInputActive(MemorySegment window) {
    try {
      return (boolean) Input.TEXT_INPUT_ACTIVE.invokeExact(window);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Sets the text input area to this rectangle in window coordinates. */
  static boolean setTextInputArea(
      MemorySegment window, int x, int y, int width, int height, int cursor) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment rect = arena.allocate(16, 4);
      rect.set(JAVA_INT, 0, x);
      rect.set(JAVA_INT, 4, y);
      rect.set(JAVA_INT, 8, width);
      rect.set(JAVA_INT, 12, height);
      return (boolean) Input.SET_TEXT_INPUT_AREA.invokeExact(window, rect, cursor);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** The text input area as x, y, width, height and cursor in window coordinates. */
  static int[] getTextInputArea(MemorySegment window) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment rect = arena.allocate(16, 4);
      MemorySegment cursor = arena.allocate(JAVA_INT);
      if (!(boolean) Input.GET_TEXT_INPUT_AREA.invokeExact(window, rect, cursor)) {
        throw new IllegalStateException("SDL_GetTextInputArea failed: " + getError());
      }
      return new int[] {
        rect.get(JAVA_INT, 0),
        rect.get(JAVA_INT, 4),
        rect.get(JAVA_INT, 8),
        rect.get(JAVA_INT, 12),
        cursor.get(JAVA_INT, 0)
      };
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static short getModState() {
    try {
      return (short) Input.GET_MOD_STATE.invokeExact();
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setClipboardText(String text) {
    try (Arena arena = Arena.ofConfined()) {
      return (boolean) Desktop.SET_CLIPBOARD_TEXT.invokeExact(arena.allocateFrom(text));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Opens the address in the system's handler for it; SDL wants the main thread. */
  static boolean openUrl(String url) {
    try (Arena arena = Arena.ofConfined()) {
      return (boolean) Desktop.OPEN_URL.invokeExact(arena.allocateFrom(url));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** The clipboard's text, "" when it holds none or cannot be read. */
  static String getClipboardText() {
    try {
      MemorySegment text = (MemorySegment) Desktop.GET_CLIPBOARD_TEXT.invokeExact();
      try {
        String read = string(text);
        return read == null ? "" : read;
      } finally {
        H.FREE.invokeExact(text);
      }
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** A UTF-8 file list. Unlike plain text, the payload may have no terminating zero. */
  static String getClipboardData(String mimeType) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment size = arena.allocate(JAVA_LONG);
      MemorySegment data = (MemorySegment)
          Desktop.GET_CLIPBOARD_DATA.invokeExact(arena.allocateFrom(mimeType), size);
      return data.equals(MemorySegment.NULL) ? "" : decodeAndFreeClipboardData(data, size);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  private static String decodeAndFreeClipboardData(MemorySegment data, MemorySegment size)
      throws Throwable {
    try {
      long length = size.get(JAVA_LONG, 0);
      if (length <= 0 || length > 1024 * 1024) {
        return "";
      }
      return StandardCharsets.UTF_8
          .newDecoder()
          .decode(data.reinterpret(length).asByteBuffer())
          .toString();
    } catch (CharacterCodingException _) {
      return "";
    } finally {
      H.FREE.invokeExact(data);
    }
  }

  static boolean addEventWatch(MemorySegment filter, MemorySegment userdata) {
    try {
      return (boolean) H.ADD_EVENT_WATCH.invokeExact(filter, userdata);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** {@code void SDL_SetX11EventHook(SDL_X11EventHook callback, void *userdata)} */
  static final FunctionDescriptor SDL_SET_X11_EVENT_HOOK =
      FunctionDescriptor.ofVoid(ADDRESS, ADDRESS);

  /** Bound only under X11. */
  private static final class X11Hook {
    static final MethodHandle SET = bind("SDL_SetX11EventHook", SDL_SET_X11_EVENT_HOOK);
  }

  /**
   * Has SDL call the hook, a {@code bool (*)(void *userdata, XEvent *)} like {@link
   * #EVENT_FILTER}, with every X11 event before it handles it; only under X11.
   */
  static void setX11EventHook(MemorySegment hook, MemorySegment userdata) {
    try {
      X11Hook.SET.invokeExact(hook, userdata);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void removeEventWatch(MemorySegment filter, MemorySegment userdata) {
    try {
      Manage.REMOVE_EVENT_WATCH.invokeExact(filter, userdata);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** @param timeoutMillis -1 to wait without a limit */
  static boolean waitEventTimeout(MemorySegment event, int timeoutMillis) {
    try {
      return (boolean) H.WAIT_EVENT_TIMEOUT.invokeExact(event, timeoutMillis);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean pollEvent(MemorySegment event) {
    try {
      return (boolean) H.POLL_EVENT.invokeExact(event);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Thread-safe. */
  static boolean pushEvent(MemorySegment event) {
    try {
      return (boolean) H.PUSH_EVENT.invokeExact(event);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /**
   * Puts an event into the queue and ends a wait for one, like {@link #pushEvent}, but without
   * calling the event watch, so that it takes no lock but the queue's. Thread-safe.
   */
  static boolean addEvent(MemorySegment event) {
    try {
      return (int) H.PEEP_EVENTS.invokeExact(event, 1, ADDEVENT, 0, 0) == 1;
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** @return the first of the new event types, or 0 if there are none left */
  static int registerEvents(int count) {
    try {
      return (int) H.REGISTER_EVENTS.invokeExact(count);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** @return the cursor, which SDL_Quit frees, or NULL if the system has none of this shape */
  static MemorySegment createSystemCursor(int id) {
    try {
      return (MemorySegment) Input.CREATE_SYSTEM_CURSOR.invokeExact(id);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setCursor(MemorySegment cursor) {
    try {
      return (boolean) Input.SET_CURSOR.invokeExact(cursor);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /**
   * A surface that SDL owns, holding a copy of the image. SDL keeps alternate images by
   * reference, so their pixels have to live as long as SDL holds them.
   *
   * @return the surface, or NULL if SDL could not make it
   */
  static MemorySegment createSurface(Pixels image) {
    try {
      MemorySegment surface = (MemorySegment)
          Icon.CREATE_SURFACE.invokeExact(image.width(), image.height(), PIXELFORMAT_ABGR8888);
      if (surface.equals(MemorySegment.NULL)) {
        return surface;
      }
      MemorySegment s = surface.reinterpret(SURFACE_PIXELS + 8);
      int pitch = s.get(JAVA_INT, SURFACE_PITCH);
      MemorySegment pixels =
          s.get(ADDRESS, SURFACE_PIXELS).reinterpret((long) pitch * image.height());
      int row = image.width() * 4;
      for (int y = 0; y < image.height(); y++) {
        MemorySegment.copy(image.rgba(), y * row, pixels, JAVA_BYTE, (long) y * pitch, row);
      }
      return surface;
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void destroySurface(MemorySegment surface) {
    try {
      Icon.DESTROY_SURFACE.invokeExact(surface);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean addSurfaceAlternateImage(MemorySegment surface, MemorySegment image) {
    try {
      return (boolean) Icon.ADD_SURFACE_ALTERNATE_IMAGE.invokeExact(surface, image);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean setWindowIcon(MemorySegment window, MemorySegment surface) {
    try {
      return (boolean) Icon.SET_WINDOW_ICON.invokeExact(window, surface);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean flashWindow(MemorySegment window, int operation) {
    try {
      return (boolean) Manage.FLASH_WINDOW.invokeExact(window, operation);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** An SDL_SystemTheme. */
  static int getSystemTheme() {
    try {
      return (int) H.GET_SYSTEM_THEME.invokeExact();
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Each argument may be null, which leaves that part unset. */
  static boolean setAppMetadata(String name, String version, String id) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment n = name == null ? MemorySegment.NULL : arena.allocateFrom(name);
      MemorySegment v = version == null ? MemorySegment.NULL : arena.allocateFrom(version);
      MemorySegment i = id == null ? MemorySegment.NULL : arena.allocateFrom(id);
      return (boolean) H.SET_APP_METADATA.invokeExact(n, v, i);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static String getAppMetadataProperty(String name) {
    try (Arena arena = Arena.ofConfined()) {
      return string(
          (MemorySegment) Desktop.GET_APP_METADATA_PROPERTY.invokeExact(arena.allocateFrom(name)));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /**
   * Creates a system tray icon; on Linux this loads AppIndicator and GTK 3. Passes an empty string
   * for a null tooltip because SDL's Windows implementation passes the pointer straight to UTF-8
   * conversion in {@code SDL_CreateTray}.
   */
  static MemorySegment createTray(MemorySegment surface, String tooltip) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment tip = arena.allocateFrom(tooltip == null ? "" : tooltip);
      return (MemorySegment) Tray.CREATE_TRAY.invokeExact(surface, tip);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void setTrayIcon(MemorySegment tray, MemorySegment surface) {
    try {
      Tray.SET_TRAY_ICON.invokeExact(tray, surface);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void setTrayTooltip(MemorySegment tray, String tooltip) {
    try (Arena arena = Arena.ofConfined()) {
      // a local, not a conditional in the call: invokeExact would see that as an Object
      MemorySegment tip = tooltip == null ? MemorySegment.NULL : arena.allocateFrom(tooltip);
      Tray.SET_TRAY_TOOLTIP.invokeExact(tray, tip);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static MemorySegment createTrayMenu(MemorySegment tray) {
    try {
      return (MemorySegment) Tray.CREATE_TRAY_MENU.invokeExact(tray);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static MemorySegment createTraySubmenu(MemorySegment entry) {
    try {
      return (MemorySegment) Tray.CREATE_TRAY_SUBMENU.invokeExact(entry);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Returns a copy of the menu's entry handles, safe to iterate while removing entries. */
  static MemorySegment[] getTrayEntries(MemorySegment menu) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment count = arena.allocate(JAVA_INT);
      MemorySegment list = (MemorySegment) Tray.GET_TRAY_ENTRIES.invokeExact(menu, count);
      int n = count.get(JAVA_INT, 0);
      if (list.equals(MemorySegment.NULL) || n <= 0) {
        return new MemorySegment[0];
      }
      MemorySegment array = list.reinterpret(ADDRESS.byteSize() * n);
      MemorySegment[] entries = new MemorySegment[n];
      for (int i = 0; i < n; i++) {
        entries[i] = array.getAtIndex(ADDRESS, i);
      }
      return entries;
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void removeTrayEntry(MemorySegment entry) {
    try {
      Tray.REMOVE_TRAY_ENTRY.invokeExact(entry);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  /** Inserts an entry at {@code pos} (-1 to append); null {@code label} inserts a separator. */
  static MemorySegment insertTrayEntryAt(MemorySegment menu, int pos, String label, int flags) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment text = label == null ? MemorySegment.NULL : arena.allocateFrom(label);
      return (MemorySegment) Tray.INSERT_TRAY_ENTRY_AT.invokeExact(menu, pos, text, flags);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void setTrayEntryCallback(
      MemorySegment entry, MemorySegment callback, MemorySegment userdata) {
    try {
      Tray.SET_TRAY_ENTRY_CALLBACK.invokeExact(entry, callback, userdata);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static boolean getTrayEntryChecked(MemorySegment entry) {
    try {
      return (boolean) Tray.GET_TRAY_ENTRY_CHECKED.invokeExact(entry);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static MemorySegment getTraySubmenu(MemorySegment entry) {
    try {
      return (MemorySegment) Tray.GET_TRAY_SUBMENU.invokeExact(entry);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void setTrayEntryLabel(MemorySegment entry, String label) {
    try (Arena arena = Arena.ofConfined()) {
      Tray.SET_TRAY_ENTRY_LABEL.invokeExact(entry, arena.allocateFrom(label));
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void setTrayEntryChecked(MemorySegment entry, boolean checked) {
    try {
      Tray.SET_TRAY_ENTRY_CHECKED.invokeExact(entry, checked);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void setTrayEntryEnabled(MemorySegment entry, boolean enabled) {
    try {
      Tray.SET_TRAY_ENTRY_ENABLED.invokeExact(entry, enabled);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static void destroyTray(MemorySegment tray) {
    try {
      Tray.DESTROY_TRAY.invokeExact(tray);
    } catch (Throwable t) {
      throw failed(t);
    }
  }

  static String string(MemorySegment cString) {
    return cString.equals(MemorySegment.NULL)
        ? null
        : cString.reinterpret(Long.MAX_VALUE).getString(0);
  }

  /** Errors and unchecked exceptions as they are; a downcall handle throws nothing else. */
  static RuntimeException failed(Throwable t) {
    if (t instanceof Error e) {
      throw e;
    }
    return t instanceof RuntimeException r ? r : new IllegalStateException(t);
  }
}
