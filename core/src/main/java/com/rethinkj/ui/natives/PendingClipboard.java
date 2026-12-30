package com.rethinkj.ui.natives;

import com.rethinkj.ui.Clipboard;
import java.util.function.BooleanSupplier;

/** A system clipboard whose new owner can still be announcing the formats it offers. */
public interface PendingClipboard extends Clipboard {
  /**
   * A test for when the same offer is ready, or null if no format announcement is pending.
   * Both calls run on the window thread. A replacement makes the test fail permanently.
   */
  BooleanSupplier pendingText();
}
