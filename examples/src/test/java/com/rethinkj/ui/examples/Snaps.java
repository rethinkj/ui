package com.rethinkj.ui.examples;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.Font;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

/** Runs an example's {@code main} on a script and compares its snaps with the stored ones. */
public final class Snaps {

  private static final Path SCRIPTS = Path.of("src/test/resources/scripts");
  private static final Path STORED = Path.of("src/test/resources/golden");

  /** An example's {@code main}. */
  interface Main {
    void run(String[] args) throws IOException;
  }

  private Snaps() {}

  /**
   * Runs {@code main} with {@code --script src/test/resources/scripts/<name>.txt --out
   * target/<name>} and compares each file it wrote with the one of the same name in {@code
   * src/test/resources/golden}. With {@code -Dgolden.update=true} it stores the snaps anew; look
   * at them before committing. Skipped where FreeType and HarfBuzz cannot be loaded, since the
   * examples have text.
   */
  static void check(String name, Main main) throws IOException {
    assumeText();
    Path out = Path.of("target", name);
    clear(out);
    main.run(
        new String[] {"--script", SCRIPTS.resolve(name + ".txt").toString(), "--out", out.toString()
        });
    compare(out, STORED);
  }

  /** Deletes a folder of snaps from an earlier run, so a snap the script no longer takes fails. */
  public static void clear(Path out) throws IOException {
    if (Files.exists(out)) {
      try (var old = Files.walk(out)) {
        old.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
      }
    }
  }

  /** Skips the test where FreeType and HarfBuzz cannot be loaded, since the examples have text. */
  static void assumeText() {
    try {
      Font.sans();
    } catch (UnsatisfiedLinkError error) {
      assumeTrue(false, "Skipped: FreeType and HarfBuzz cannot be loaded. " + error.getMessage());
    }
  }

  /** The text of {@code src/test/resources/scripts/<name>.txt}. */
  static String script(String name) throws IOException {
    return Files.readString(SCRIPTS.resolve(name + ".txt"));
  }

  /**
   * Compares each file in {@code out} with the one of the same name in {@code stored}, or with
   * {@code -Dgolden.update=true} stores it there.
   */
  private static void compare(Path out, Path stored) throws IOException {
    try (var files = Files.list(out)) {
      for (Path written : files.sorted().toList()) {
        Golden.assertFile(written, stored.resolve(written.getFileName()));
      }
    }
  }

  /** Compares a single snap's PNG and tree in {@code out} with {@code storedName} in golden. */
  static void comparePair(Path out, String snapName, String storedName) throws IOException {
    Golden.assertFile(out.resolve(snapName + ".png"), STORED.resolve(storedName + ".png"));
    Golden.assertFile(
        out.resolve(snapName + ".tree.txt"), STORED.resolve(storedName + ".tree.txt"));
  }

  /** The first line that contains {@code part} in the tree of a snap that {@link #check} wrote. */
  static String line(String name, String snap, String part) throws IOException {
    return Files.readAllLines(Path.of("target", name, snap + ".tree.txt")).stream()
        .filter(l -> l.contains(part))
        .findFirst()
        .orElseThrow()
        .strip();
  }
}
