package com.rethinkj.ui.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.rethinkj.ui.render.Pixels;
import com.rethinkj.ui.render.Png;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Compares snapshots against this module's stored images and trees. Run with
 * {@code -Dgolden.update=true} to update them, then inspect the changes before committing.
 */
public final class Golden {
  private static final Path STORED = Path.of("src/test/resources/golden");
  private static final Path FAILED = Path.of("target/golden");

  private Golden() {}

  /** Checks the named snaps or, when no names are given, every snap written by the script. */
  public static void assertSnaps(String prefix, List<Path> files, String... stored)
      throws IOException {
    Map<String, Path> images = new LinkedHashMap<>();
    for (Path file : files) {
      String name = file.getFileName().toString();
      if (name.endsWith(".png")) {
        images.putIfAbsent(name.substring(0, name.length() - ".png".length()), file);
      }
    }
    assertFalse(images.isEmpty(), "The script wrote no snapshots");
    for (String snap : stored.length == 0 ? images.keySet() : List.of(stored)) {
      Path image = images.get(snap);
      assertNotNull(image, () -> "No snap " + snap + " among " + images.keySet());
      assertFile(
          image.resolveSibling(snap + ".tree.txt"), STORED.resolve(prefix + snap + ".tree.txt"));
      assertFile(image, STORED.resolve(prefix + snap + ".png"));
    }
  }

  /** Checks an image on its own, without a tree. */
  public static void assertImage(String name, Pixels pixels) {
    assertMatches(name, pixels, null);
  }

  /** Checks an image and, if supplied, its element tree. */
  public static void assertMatches(String name, Pixels pixels, String tree) {
    Path image = STORED.resolve(name + ".png");
    Path text = STORED.resolve(name + ".tree.txt");
    try {
      if (Boolean.getBoolean("golden.update")) {
        Files.createDirectories(image.getParent());
        Files.write(image, Png.encode(pixels));
        if (tree != null) {
          Files.writeString(text, tree);
        }
        return;
      }
      if (tree != null) {
        requireStored(text);
        assertEquals(Files.readString(text), tree, "tree of '" + name + "'");
      }
      compare(image, pixels);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Checks a script output as pixels or text. Updates copy the original file unchanged. */
  public static void assertFile(Path written, Path kept) throws IOException {
    if (Boolean.getBoolean("golden.update")) {
      Files.createDirectories(kept.getParent());
      Files.copy(written, kept, StandardCopyOption.REPLACE_EXISTING);
    } else if (written.toString().endsWith(".png")) {
      compare(kept, Png.decode(Files.readAllBytes(written)));
    } else {
      requireStored(kept);
      assertEquals(
          Files.readString(kept),
          Files.readString(written),
          () -> written + " differs from " + kept);
    }
  }

  private static void requireStored(Path file) {
    assertTrue(
        Files.exists(file),
        () -> "No stored " + file + ". Run with -Dgolden.update=true to create it.");
  }

  private static void compare(Path image, Pixels actual) throws IOException {
    requireStored(image);
    Pixels expected = Png.decode(Files.readAllBytes(image));
    boolean sameSize = expected.width() == actual.width() && expected.height() == actual.height();
    if (sameSize && Arrays.equals(expected.rgba(), actual.rgba())) {
      return;
    }
    String relative = STORED.relativize(image).toString();
    String name = relative.substring(0, relative.length() - ".png".length());
    Files.createDirectories(FAILED.resolve(name).getParent());
    Files.write(FAILED.resolve(name + ".expected.png"), Png.encode(expected));
    Files.write(FAILED.resolve(name + ".actual.png"), Png.encode(actual));
    String difference = sameSize
        ? writeDifference(name, expected, actual)
        : expected.width() + "x" + expected.height() + " stored, " + actual.width() + "x"
            + actual.height() + " rendered";
    fail("Image " + image + " changed: " + difference + ". See " + FAILED.toAbsolutePath());
  }

  private static String writeDifference(String name, Pixels expected, Pixels actual)
      throws IOException {
    byte[] diff = new byte[actual.rgba().length];
    int count = 0;
    for (int i = 0; i < diff.length; i += 4) {
      if (!Arrays.equals(expected.rgba(), i, i + 4, actual.rgba(), i, i + 4)) {
        diff[i] = (byte) 0xFF;
        diff[i + 3] = (byte) 0xFF;
        count++;
      }
    }
    Files.write(
        FAILED.resolve(name + ".diff.png"),
        Png.encode(new Pixels(actual.width(), actual.height(), diff)));
    return count == 1 ? "1 pixel differs" : count + " pixels differ";
  }
}
