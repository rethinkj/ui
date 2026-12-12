package com.rethinkj.ui.testing;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.rethinkj.ui.text.Font;
import org.junit.jupiter.api.BeforeEach;

/**
 * For UI tests that all lay out text. Tests that only need fonts in some cases can call
 * {@link #assumeLoaded()} in those cases alone.
 */
public interface NeedsText {
  @BeforeEach
  default void requireTextLibraries() {
    assumeLoaded();
  }

  static void assumeLoaded() {
    try {
      Font.sans();
    } catch (UnsatisfiedLinkError e) {
      assumeTrue(false, "Skipped: FreeType and HarfBuzz cannot be loaded. " + e.getMessage());
    }
  }
}
