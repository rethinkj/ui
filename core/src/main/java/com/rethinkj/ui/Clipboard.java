package com.rethinkj.ui;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Text to cut, copy and paste, and file lists to read. An {@link App} starts with a clipboard of
 * its own in memory ({@link #inMemory}), which scripts and tests use; {@link
 * com.rethinkj.ui.window.WindowLoop} gives the app the system's clipboard instead.
 */
public interface Clipboard {

  /** The text on the clipboard, or "" when it holds none. */
  String read();

  /** Puts text on the clipboard, replacing what was there. */
  void write(String text);

  /**
   * Absolute paths of local files and directories offered by the clipboard, in order. Reading
   * the paths does not open, copy or move the files. The system clipboard on Linux reads URI
   * lists and GNOME file lists up to 1 MiB. Other clipboards return an empty list by default.
   */
  default List<Path> readFiles() {
    return List.of();
  }

  /** A clipboard of its own, empty at first, that only this process sees. */
  static Clipboard inMemory() {
    return new Clipboard() {
      private String text = "";

      @Override
      public String read() {
        return text;
      }

      @Override
      public void write(String text) {
        this.text = Objects.requireNonNull(text, "text");
      }
    };
  }
}
