package com.rethinkj.ui.window;

import com.rethinkj.ui.Clipboard;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * The system's clipboard through SDL, which {@link WindowLoop} gives its app. Used on the thread
 * of the windows while one is open.
 */
final class SystemClipboard implements Clipboard {

  @Override
  public List<Path> readFiles() {
    // On Windows SDL treats requests for text/uri-list as requests for plain text.
    if ("windows".equals(Sdl.getCurrentVideoDriver())) {
      return List.of();
    }
    return files(Sdl::getClipboardData);
  }

  static List<Path> files(Function<String, String> read) {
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
      URI uri = URI.create(line);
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
      Path local = Path.of(URI.create("file:" + uri.getRawPath()));
      return local.isAbsolute() ? local : null;
    } catch (IllegalArgumentException _) {
      return null; // skip a malformed entry without losing the other files
    }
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
