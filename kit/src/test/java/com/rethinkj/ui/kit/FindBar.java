package com.rethinkj.ui.kit;

import static com.rethinkj.ui.testing.Elements.bounds;
import static com.rethinkj.ui.testing.Elements.findInOverlays;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;

/** Check the displayed find bar over a document, transcript or selection scope. */
final class FindBar {
  private FindBar() {}

  static void assertCount(App<?> app, String expected) {
    El count = findInOverlays(app, "count");
    assertNotNull(count, () -> app.tree().dump());
    assertEquals(expected, count.text().string(), () -> app.tree().dump());
  }

  static void assertBelowBar(App<?> app, float matchY) {
    float bottom = bounds(app, findInOverlays(app, "find")).bottom();
    assertTrue(
        matchY >= bottom,
        () -> "Match at " + matchY + " behind bar ending at " + bottom + "\n"
            + app.tree().dump());
  }
}
