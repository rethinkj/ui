package com.rethinkj.ui.window;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.rethinkj.ui.Clipboard;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** File lists supplied by a file manager, without consulting the desktop clipboard. */
class SystemClipboardTest {
  private static final String URIS = "text/uri-list";
  private static final String GNOME = "x-special/gnome-copied-files";

  @Test
  void aUriListKeepsLocalPathsInOrderAndSkipsInvalidAndRemoteEntries() {
    Path first = Path.of("Töne + 20%.wav").toAbsolutePath();
    Path second = Path.of("My folder").toAbsolutePath();
    String local = "file://localhost" + second.toUri().getRawPath();
    String items = "# copied files\r\n" + first.toUri().toASCIIString() + "\r\n"
        + "https://example.com/song\r\nfile://host.example.com/share/track\r\n"
        + "file:////host.example.com/share\r\nfile:///%5Chost.example.com/share\r\n"
        + "file:relative\r\nfile:///bad%xx\r\nfile:///bad%00name\r\n\r\n"
        + local + "\r\n";
    String other = "copy\n" + second.toUri().toASCIIString();
    assertEquals(
        List.of(first, second), SystemClipboard.files(Map.of(URIS, items, GNOME, other)::get));
  }

  @Test
  void fileNamesKeepEscapedBytesAndLiteralUnicode() {
    String prefix = Path.of("Take-").toAbsolutePath().toUri().toASCIIString();
    URI escaped = URI.create(prefix + "%FF.wav");
    Path literal = Path.of("Take-e\u0301 [120].wav").toAbsolutePath();
    String items = escaped + "\n" + prefix + "e\u0301%20[120].wav";
    assertEquals(
        List.of(Path.of(escaped), literal), SystemClipboard.files(Map.of(URIS, items)::get));
  }

  @Test
  void gnomeCopyAndCutOfferPathsIndependentlyOfPlainText() {
    Path path = Path.of("Example.clap").toAbsolutePath();
    String uri = path.toUri().toASCIIString();
    for (String action : List.of("copy", "cut")) {
      assertEquals(List.of(path), SystemClipboard.files(Map.of(GNOME, action + "\n" + uri)::get));
    }
    assertEquals(
        List.of(path),
        SystemClipboard.files(Map.of(URIS, "# no files", GNOME, "copy\n" + uri + "\0")::get));
    assertEquals(List.of(), SystemClipboard.files(Map.of(URIS, uri + "\0hidden")::get));
    assertEquals(List.of(), SystemClipboard.files(Map.of(GNOME, "unknown\n" + uri)::get));
    Clipboard text = Clipboard.inMemory();
    text.write(uri);
    assertEquals(List.of(), text.readFiles());
    assertEquals(uri, text.read());
  }
}
