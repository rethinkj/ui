package com.rethinkj.ui.window;

import com.rethinkj.ui.natives.PendingClipboard;
import java.lang.foreign.MemorySegment;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;

/**
 * The system's clipboard through SDL, which {@link WindowLoop} gives its app. Used on the thread
 * of the windows while one is open.
 */
record SystemClipboard(Window window) implements PendingClipboard {
  // All windows share SDL's clipboard and run on one thread.
  static X11.ClipboardOffers x11;

  static void startX11(MemorySegment display) {
    if (Window.all().size() == 1) {
      x11 = X11.clipboardOffers(display);
    }
  }

  @Override
  public BooleanSupplier pendingText() {
    return x11 != null && window.handle() instanceof WindowHandle.Xlib handle
        ? x11.pending(handle)
        : null;
  }

  @Override
  public List<Path> readFiles() {
    // On Windows SDL treats requests for text/uri-list as requests for plain text.
    if ("windows".equals(Sdl.getCurrentVideoDriver())) {
      return List.of();
    }
    return files(Sdl::getClipboardData);
  }

  static List<Path> files(UnaryOperator<String> read) {
    List<Path> files = paths(read.apply("text/uri-list"), false);
    return files.isEmpty() ? paths(read.apply("x-special/gnome-copied-files"), true) : files;
  }

  private static List<Path> paths(String list, boolean gnome) {
    if (list != null && list.endsWith("\0")) {
      list = list.substring(0, list.length() - 1);
    }
    if (list == null || list.isEmpty()) {
      return List.of();
    }
    var lines = list.lines().iterator();
    if (gnome) {
      String action = lines.next();
      if (!action.equals("copy") && !action.equals("cut")) {
        return List.of();
      }
    }
    List<Path> paths = new ArrayList<>();
    while (lines.hasNext()) {
      String line = lines.next();
      if (!line.isEmpty() && !line.startsWith("#")) {
        Path path = localPath(line);
        if (path != null) {
          paths.add(path);
        }
      }
    }
    return List.copyOf(paths);
  }

  private static Path localPath(String line) {
    try {
      // Qt 5 leaves square brackets in filenames unescaped in text/uri-list.
      URI uri = URI.create(line.replace("[", "%5B").replace("]", "%5D"));
      if (!"file".equalsIgnoreCase(uri.getScheme())
          || uri.getRawQuery() != null
          || uri.getRawFragment() != null
          || uri.getRawAuthority() != null
              && !"localhost".equalsIgnoreCase(uri.getRawAuthority())) {
        return null;
      }
      // Check the decoded prefix too: a second slash or backslash can name a network share.
      String path = uri.getPath();
      if (path == null
          || !path.startsWith("/")
          || path.startsWith("//")
          || path.startsWith("/\\")) {
        return null;
      }
      Path local = Path.of(fileUri(uri.getRawPath()));
      return local.isAbsolute() ? local : null;
    } catch (IllegalArgumentException _) {
      return null; // skip a malformed entry without losing the other files
    }
  }

  // On Linux Path.of preserves escaped filename bytes for file:/// URIs with an ASCII path.
  // Escape only literal non-ASCII bytes: URI.toASCIIString would normalize combining marks.
  private static URI fileUri(String rawPath) {
    StringBuilder local = new StringBuilder("file://");
    for (byte value : rawPath.getBytes(StandardCharsets.UTF_8)) {
      if (value < 0) {
        local.append('%').append(HexFormat.of().toHexDigits(value));
      } else {
        local.append((char) value);
      }
    }
    return URI.create(local.toString());
  }

  @Override
  public String read() {
    return Sdl.getClipboardText();
  }

  @Override
  public void write(String text) {
    Objects.requireNonNull(text, "text");
    if (!Sdl.setClipboardText(text)) {
      throw new IllegalStateException("SDL_SetClipboardText failed: " + Sdl.getError());
    }
  }
}
