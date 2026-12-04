package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.StructureTest.line;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Headless;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.Style;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Dimensions, tree dump and pulse of {@link Skeleton}. */
class SkeletonTest {

  @TempDir
  Path out;

  @Test
  void shapesKeepExactDimensionsTakeNoFocusAndDumpBusyStatus() throws IOException {
    Theme theme = Theme.DARK;
    App<Object> app = new App<>(
        new Object(),
        ignored -> col()
            .w(300)
            .gap(theme.space().m())
            .children(
                row()
                    .w(260)
                    .gap(theme.space().m())
                    .align(Style.Align.CENTER)
                    .children(
                        Skeleton.circle(40).key("avatar"),
                        Skeleton.lines(2).key("header-lines").grow(1).shrink(1)),
                Skeleton.line(140).key("single"),
                Skeleton.lines(3).key("paragraph").w(260),
                row().child(Skeleton.lines(1).key("one-line")), // sized by its content
                Skeleton.rect(200, 72).key("media")));

    Script.run("size 320 280 scale 2\nframe\nkey Tab\nframe", app, out);

    assertNull(app.focused(), "skeletons take no focus");
    assertTrue(app.isMoving(), "pulse cycle runs");

    float bodyHeight = theme.type().body().size();
    float lineGap = theme.space().s();

    El avatar = findByKey(app.tree(), "avatar");
    assertEquals(40f, avatar.width(), 0.01f);
    assertEquals(40f, avatar.height(), 0.01f);

    // Growing lines beside a fixed circle fill the exact remaining row width.
    El headerLines = findByKey(app.tree(), "header-lines");
    float expectedRowRemainder = 260f - 40f - theme.space().m();
    assertEquals(expectedRowRemainder, headerLines.width(), 0.5f);
    assertEquals(2, headerLines.children().size());
    assertEquals(expectedRowRemainder, headerLines.children().get(0).width(), 0.5f);
    assertEquals(expectedRowRemainder * 0.6f, headerLines.children().get(1).width(), 0.5f);

    El single = findByKey(app.tree(), "single");
    assertEquals(140f, single.width(), 0.01f);
    assertEquals(bodyHeight, single.height(), 0.01f);

    El paragraph = findByKey(app.tree(), "paragraph");
    assertEquals(260f, paragraph.width(), 0.01f);
    assertEquals(3 * bodyHeight + 2 * lineGap, paragraph.height(), 0.01f);
    assertEquals(3, paragraph.children().size());
    assertEquals(260f, paragraph.children().get(0).width(), 0.01f);
    assertEquals(260f, paragraph.children().get(1).width(), 0.01f);
    assertEquals(260f * 0.6f, paragraph.children().get(2).width(), 0.5f);
    for (El bar : paragraph.children()) {
      assertEquals(bodyHeight, bar.height(), 0.01f);
    }

    El oneLine = findByKey(app.tree(), "one-line");
    assertEquals(1, oneLine.children().size());
    assertEquals(theme.size().field(), oneLine.children().getFirst().width(), 0.01f);

    El media = findByKey(app.tree(), "media");
    assertEquals(200f, media.width(), 0.01f);
    assertEquals(72f, media.height(), 0.01f);

    String dump = app.tree().dump();
    assertTrue(
        line(dump, "#avatar").contains("role=status label=\"Loading\"")
            && line(dump, "#avatar").contains(" busy"),
        dump);
    assertTrue(
        line(dump, "#paragraph").contains("role=status label=\"Loading\"")
            && line(dump, "#paragraph").contains(" busy"),
        dump);
  }

  @Test
  void pulseStartsAtFullOpacityAtPhaseZeroDimsMidCycleAndKeepsGeometry() throws IOException {
    Theme theme = Theme.DARK;
    App<Object> app = new App<>(
            new Object(),
            ignored -> col()
                .w(240)
                .gap(theme.space().m())
                .children(Skeleton.rect(180, 48).key("box"), Skeleton.lines(2).key("lines")))
        .provide(Texts.CURRENT, ignored -> new GermanTexts());

    Script.run("size 280 160 scale 2\nframe", app, out);

    El box = findByKey(app.tree(), "box");
    El lines = findByKey(app.tree(), "lines");
    float startX = box.x();
    float startY = box.y();
    float startW = box.width();
    float startH = box.height();
    assertEquals(1.0f, box.opacity(), 0.001f, "phase 0 is the resting skeleton");
    assertEquals(1.0f, lines.opacity(), 0.001f);
    assertTrue(
        line(app.tree().dump(), "#box").contains("label=\"" + new GermanTexts().busy() + "\""),
        "reads label from Texts.CURRENT");

    double halfPeriod = theme.motion().progress() / 2.0;
    Script.run("advance " + halfPeriod + "\nframe", app, out);
    assertEquals(0.45f, box.opacity(), 0.01f, "halfway through the period reaches minimum opacity");
    assertEquals(0.45f, lines.opacity(), 0.01f);
    assertEquals(startX, box.x(), 0.01f);
    assertEquals(startY, box.y(), 0.01f);
    assertEquals(startW, box.width(), 0.01f);
    assertEquals(startH, box.height(), 0.01f);

    Script.run("advance " + halfPeriod + "\nframe", app, out);
    assertEquals(1.0f, box.opacity(), 0.01f, "returns to full opacity after a full period");
    assertEquals(1.0f, lines.opacity(), 0.01f);

    // Headless.render without an App needs no native text libraries and renders phase 0 cleanly.
    El standalone = Card.card(Skeleton.circle(32), Skeleton.lines(2)).w(240);
    assertEquals(240 * 2, Headless.render(standalone, 240, 120, 2).pixels().width());
  }

  private static El findByKey(El root, String key) {
    if (key.equals(root.key())) {
      return root;
    }
    for (El child : root.children()) {
      El found = findByKey(child, key);
      if (found != null) {
        return found;
      }
    }
    return null;
  }
}
