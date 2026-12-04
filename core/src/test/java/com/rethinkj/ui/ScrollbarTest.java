package com.rethinkj.ui;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.text.Font;
import com.rethinkj.ui.text.TextLibraries;
import com.rethinkj.ui.text.TextRendering;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Scrollbars: where the bars and thumbs are, dragging a thumb to both ends of a million rows,
 * paging on the track, both bars at once, bars of areas inside others, and a press on a bar that
 * reaches nothing else.
 */
class ScrollbarTest {

  private static final int REST = 0xFF505050;
  private static final int HOVERED = 0xFF707070;
  private static final int DRAGGED = 0xFF909090;
  /** 6 thick, 2 from the edges, thumbs at least 24 long. */
  private static final Scrollbars LOOK = new Scrollbars(6, 2, 3, 24, REST, HOVERED, DRAGGED);

  /** What the handlers were told. */
  static final class Log {
    final List<String> log = new ArrayList<>();
  }

  /**
   * A million rows of 20 pixels in a list over a window of 200 by 100, each row pressable. Its
   * vertical track runs from 192,2 down 96 pixels, and its thumb is 24 long.
   */
  private static App<Log> million() {
    App<Log> app = new App<>(
        new Log(),
        l -> col()
            .key("list")
            .wFull()
            .hFull()
            .scrollbars(LOOK)
            .onPress(() -> l.log.add("list"))
            .rows(1_000_000, 20, i -> el().key("row-" + i).onPress(() -> l.log.add("row " + i))));
    app.resize(200, 100, 1);
    app.frame();
    return app;
  }

  @Test
  void draggingTheThumbReachesTheLastRowAndTheFirstExactly() {
    App<Log> app = million();
    String line = app.tree().dump().lines().findFirst().orElseThrow();
    assertEquals("el #list 0,0 200x100 rows 0-7/1000000 thumb-y 192,2 6x24", line);

    app.pointerDown(195, 12); // 10 below the thumb's top
    app.pointerMove(195, 48); // the thumb's top at 38, half way along the 72 pixels it can go
    app.frame();
    assertEquals(9_999_950, app.tree().scrollY(), "half of 20,000,000 - 100");

    app.pointerMove(195, 500); // far beyond the end of the track and the window
    app.frame();
    String dump = app.tree().dump();
    assertTrue(
        dump.startsWith(
            "el #list 0,0 200x100 rows 999992-999999/1000000 scroll 0,19999900 thumb-y 192,74 6x24"
                + " hovered\n"),
        dump);
    assertTrue(
        dump.contains("\n  el #row-999999 0,80 200x20 pos=1000000/1000000\n"),
        "the last row at the bottom");
    app.pointerUp(195, 500);
    app.frame();

    app.pointerDown(195, 80);
    app.pointerMove(195, -300);
    app.pointerUp(195, -300);
    app.frame();
    dump = app.tree().dump();
    assertTrue(dump.startsWith("el #list 0,0 200x100 rows 0-7/1000000 thumb-y 192,2 6x24\n"), dump);
    assertTrue(dump.contains("\n  el #row-0 0,0 200x20 pos=1/1000000\n"), "row 0 at the top");
    assertEquals(List.of(), app.state().log, "no press of a row or of the list");
  }

  /**
   * 40 rows of 10 in a list of 100 by 100, whose last 20 are estimated at 1, so that the first
   * move to the end reaches an end that the rows it builds then move on to 400.
   */
  private static App<Object> underestimated() {
    RowHeights heights = new RowHeights(row -> row < 20 ? 10 : 1);
    App<Object> app = new App<>(
        new Object(),
        s -> col()
            .size(100, 100)
            .scrollbars(LOOK)
            .rows(40, heights, row -> el().key("row-" + row).h(10).focusable()));
    app.resize(100, 100, 1);
    app.frame();
    return app;
  }

  @Test
  void theThumbPageDownAndTheWheelAtTheEstimatedEndShowTheBottomOfTheLastRow() {
    App<Object> app = underestimated();
    String line = app.tree().dump().lines().findFirst().orElseThrow(); // ... thumb-y 92,2 6x<long>
    float end = 2 + 96 - Float.parseFloat(line.substring(line.lastIndexOf('x') + 1));
    app.pointerDown(95, 3);
    app.pointerMove(95, end + 0.5f); // half a pixel short, as a pointer at 150% may stop
    app.frame();
    assertEquals(300, app.tree().scrollY(), "the thumb at the end of the track");
    app.pointerMove(95, end + 1); // on down, where the thumb that the measured rows shortened is
    app.frame();
    app.pointerUp(95, end + 1);
    app.frame();
    assertEquals(300, app.tree().scrollY(), "and stays there");

    app = underestimated();
    app.focus(app.tree().children().getFirst());
    for (int i = 0; i < 2; i++) { // the second reaches the end estimated then
      app.keyDown(new Key("PageDown", 0, false));
      app.keyUp(new Key("PageDown", 0, false));
      app.frame();
    }
    assertEquals(300, app.tree().scrollY(), "Page Down");

    app = underestimated();
    app.wheel(50, 50, 0, 1000);
    app.frame();
    assertEquals(300, app.tree().scrollY(), "the wheel");
  }

  @Test
  void aPressOnTheTrackPagesByTheHeightTowardsThePointer() {
    App<Log> app = million();
    app.pointerDown(195, 60); // below the thumb
    app.pointerUp(195, 60);
    app.frame();
    assertEquals(100, app.tree().scrollY());
    app.pointerDown(195, 60, 2, 0); // the second press of a double press is one more page
    app.pointerUp(195, 60);
    app.frame();
    assertEquals(200, app.tree().scrollY());
    app.pointerDown(195, 1); // above the thumb, in the margin over the track
    app.pointerUp(195, 1);
    app.frame();
    assertEquals(100, app.tree().scrollY());
    assertEquals(List.of(), app.state().log);
  }

  /** A scroll area of 100 by 100 with one child of this height, and the look's minimum. */
  private static App<Object> area(float content, float minThumb) {
    Scrollbars look = new Scrollbars(6, 2, 3, minThumb, REST, HOVERED, DRAGGED);
    App<Object> app = new App<>(
        new Object(),
        s -> col().key("area").size(100, 100).scroll().scrollbars(look).child(el().h(content)));
    app.resize(100, 100, 1);
    app.frame();
    return app;
  }

  @ParameterizedTest(name = "content {0}, minimum {1}: thumb {2} long")
  @CsvSource({
    "200, 24, 48", // half in view: half the track of 96
    "400, 24, 24", // a quarter: 24, the minimum
    "1000, 24, 24", // a tenth would be 9.6
    "1000, 0, 9.6",
    "200, 500, 96", // a minimum beyond the track: the whole track
  })
  void theThumbIsTheShareInViewAndMovesWithTheOffset(float content, float min, float length) {
    App<Object> app = area(content, min);
    Scrollbars.Bar bar = app.tree().verticalBar();
    assertEquals(new Scrollbars.Bar(92, 2, 6, 96, 92, 2, 6, length, REST), bar);
    assertNull(app.tree().horizontalBar());

    app.wheel(50, 50, 0, 10_000); // to the end
    app.frame();
    bar = app.tree().verticalBar();
    assertEquals(2 + 96 - length, bar.thumbY(), 1e-4, "at the end of the track");
    if (length < 96) {
      app.scrollTo(app.tree(), 0, (content - 100) / 4);
      app.frame();
      assertEquals(2 + (96 - length) / 4, app.tree().verticalBar().thumbY(), 1e-4, "a quarter");
    }
  }

  @Test
  void anAxisWhoseContentFitsHasNoBar() {
    for (float content : new float[] {50, 99.5f, 100}) {
      App<Object> app = area(content, 24);
      assertNull(app.tree().verticalBar(), "content " + content);
      assertFalse(app.tree().dump().contains("thumb"), app.tree().dump());
    }
    App<Object> app = new App<>(
        new Object(),
        s -> col().size(100, 100).scrollBoth().scrollbars(LOOK).child(el().size(300, 50)));
    app.resize(100, 100, 1);
    app.frame();
    assertNull(app.tree().verticalBar(), "wider, not taller");
    assertEquals(
        new Scrollbars.Bar(2, 92, 96, 6, 2, 92, 32, 6, REST),
        app.tree().horizontalBar(),
        "the whole width without a vertical bar");
  }

  @Test
  void contentAsWideAsItsChildOverflowsAsTheChildDoesBeforeRounding() {
    // 1/128 px wider than the area, from just under half a pixel: the child and its own child,
    // as wide as it, round one pixel past the area's end, and neither scrolls.
    float wide = 100 + 1 / 128f;
    App<Object> app = new App<>(
        new Object(),
        s -> row()
            .child(col()
                .key("area")
                .margin(0, 0, 0, 0.495f)
                .size(100, 50)
                .scrollBoth()
                .scrollbars(LOOK)
                .child(col().size(wide, 20).child(el().size(wide, 20)))));
    app.resize(200, 100, 1);
    app.frame();
    assertNull(app.tree().children().get(0).horizontalBar());
  }

  /**
   * A scroll area of 100 by 100 along both axes over content of 300 by 200 that takes presses,
   * at 0,0 in a window of the same size.
   */
  private static App<Log> both() {
    App<Log> app = new App<>(
        new Log(),
        l -> col()
            .key("area")
            .size(100, 100)
            .scrollBoth()
            .scrollbars(LOOK)
            .child(el().key("content").size(300, 200).onPress(() -> l.log.add("content"))));
    app.resize(100, 100, 1);
    app.frame();
    return app;
  }

  @Test
  void bothBarsStopShortOfTheCornerWherePressesReachTheContent() {
    App<Log> app = both();
    El area = app.tree();
    // 88 long each: 100 less the margins at both ends and the other bar with its margin. Each
    // axis scrolls 10 further, the strip of the other bar: 210 sideways, 110 down.
    assertEquals(
        new Scrollbars.Bar(92, 2, 6, 88, 92, 2, 6, 88 * 100 / 210f, REST), area.verticalBar());
    assertEquals(
        new Scrollbars.Bar(2, 92, 88, 6, 2, 92, 88 * 100 / 310f, 6, REST), area.horizontalBar());
    assertTrue(
        area.dump()
            .startsWith("el #area 0,0 100x100 thumb-x 2,92 28.39x6 thumb-y 92,2" + " 6x41.9"),
        area.dump());

    app.pointerDown(96, 96); // the corner
    app.pointerUp(96, 96);
    app.pointerDown(95, 70); // the vertical track below its thumb
    app.pointerUp(95, 70);
    app.pointerDown(70, 95); // the horizontal track beside its thumb
    app.pointerUp(70, 95);
    app.frame();
    assertEquals(List.of("content"), app.state().log);
    area = app.tree(); // the press on the content rebuilt the view
    assertEquals(100, area.scrollY(), "a page of the height");
    assertEquals(100, area.scrollX(), "a page of the width");
    float thumb = 88 * 100 / 210f;
    assertEquals(
        new Scrollbars.Bar(92, 2, 6, 88, 92, 2 + (88 - thumb) * 100 / 110, 6, thumb, REST),
        area.verticalBar());

    app.pointerDown(10, 95); // the track before the horizontal thumb, now at 30.39
    app.pointerUp(10, 95);
    app.pointerDown(20, 95); // the thumb where that page put it, at 2: no page, a drag
    app.pointerMove(300, 95);
    app.pointerUp(300, 95);
    app.frame();
    assertEquals(210, app.tree().scrollX(), "dragged to the end, the strip of the other bar on");
    assertEquals(100, app.tree().scrollY(), "the other axis stays");
  }

  @Test
  void theBarOfAnAreaInsideAnotherStaysInItsVisiblePartAndOutOfTheOuterBar() {
    // As the data grid: the rows scroll up and down inside content that scrolls sideways.
    App<Object> app = new App<>(
        new Object(),
        s -> row()
            .key("outer")
            .size(100, 100)
            .scrollBoth()
            .scrollbars(LOOK)
            .child(col()
                .w(300)
                .child(col().key("inner").grow(1).scrollbars(LOOK).rows(100, 20, i -> el()))));
    app.resize(100, 100, 1);
    app.frame();
    El outer = app.tree();
    El inner = outer.children().getFirst().children().getFirst();
    assertNull(outer.verticalBar());
    assertEquals(new Scrollbars.Bar(2, 92, 96, 6, 2, 92, 32, 6, REST), outer.horizontalBar());
    // At the right edge of what shows of the inner area, 300 wide, and above the outer strip.
    assertEquals(new Scrollbars.Bar(92, 2, 6, 86, 92, 2, 6, 24, REST), inner.verticalBar());

    app.wheel(50, 50, 120, 0); // sideways: the inner bar stays at the edge
    app.frame();
    assertEquals(120, outer.scrollX());
    assertEquals(92, inner.verticalBar().thumbX());

    app.pointerDown(95, 10); // the inner thumb
    app.pointerMove(95, 200);
    app.frame();
    assertEquals(100 * 20 - 100 + 10, inner.scrollY(), "the strip of the outer bar further");
    assertEquals(120, outer.scrollX());
  }

  /**
   * As the data grid: a list inside content that scrolls sideways, whose bar along the bottom
   * lies over the list's last 10 pixels, the strip of {@link #LOOK}. The list has {@code rows}
   * rows of 20, the look if {@code listBars}, and keeps the row {@code reveal} in view.
   */
  private static App<Object> under(boolean outerBars, boolean listBars, int rows, int reveal) {
    App<Object> app = new App<>(
        new Object(),
        s -> row()
            .key("outer")
            .size(100, 100)
            .scrollBoth()
            .scrollbars(outerBars ? LOOK : null)
            .child(col()
                .w(300)
                .child(col()
                    .key("list")
                    .grow(1)
                    .scrollbars(listBars ? LOOK : null)
                    .revealRow(reveal)
                    .rows(rows, 20, i -> el().key("row-" + i)))));
    app.resize(100, 100, 1);
    app.frame();
    return app;
  }

  /** The bottom of the row in the window, which must exist. */
  private static float bottomOf(App<?> app, int row) {
    El list = find(app.tree(), "list");
    El el = list.children().get(row - list.firstRow());
    return list.y() + el.y() + el.height();
  }

  @Test
  void theLastRowScrollsClearOfTheBarAlongTheBottomOfAnAreaAround() {
    App<Object> app = under(true, true, 100, -1);
    El list = find(app.tree(), "list");
    app.wheel(50, 50, 0, 100_000);
    app.frame();
    assertEquals(1910, list.scrollY());
    assertEquals(90, bottomOf(app, 99), "on the strip of the outer bar, which begins at 90");
    assertEquals(90 - 2, list.verticalBar().trackY() + list.verticalBar().trackHeight());

    app.scrollToRow(list, 100); // beyond the last row: the same end
    app.frame();
    assertEquals(1910, list.scrollY());
  }

  @Test
  void bothBarsLetTheLastRowAndColumnScrollClearAndFocusShowsAnElementClearOfThem() {
    // 3 by 3 cells of 50 in an area of 100 by 100, each focusable.
    App<Object> app = new App<>(new Object(), s -> {
      El grid = col().key("area").size(100, 100).scrollBoth().scrollbars(LOOK);
      for (int r = 0; r < 3; r++) {
        El line = row().size(150, 50).shrink(0);
        for (int c = 0; c < 3; c++) {
          line.child(el().key("cell-" + r + c).size(50, 50).shrink(0).focusable());
        }
        grid.child(line);
      }
      return grid;
    });
    app.resize(100, 100, 1);
    app.frame();
    app.keyDown(new Key("Tab", Key.SHIFT, false)); // around to the last cell, with a ring
    app.frame();
    El area = app.tree();
    assertEquals("cell-22", app.focused().key());
    assertEquals(60, area.scrollX(), "its right edge at 90, left of the vertical strip");
    assertEquals(60, area.scrollY(), "its bottom at 90, above the horizontal strip");

    app.wheel(50, 50, 1000, 1000);
    app.frame();
    assertEquals(60, area.scrollX(), "as far as that, and no further");
    assertEquals(60, area.scrollY());
  }

  @Test
  void aThumbChangesColorUnderThePointerAndWhileDraggedWithoutARebuild() {
    int[] views = {0};
    App<Object> app = new App<>(new Object(), s -> {
      views[0]++;
      return col()
          .key("list")
          .wFull()
          .hFull()
          .scrollbars(LOOK)
          .cursor(Cursor.POINTER)
          .rows(1000, 20, i -> el());
    });
    app.resize(200, 100, 1);
    app.frame();
    assertEquals(REST, app.tree().verticalBar().color());

    app.pointerMove(195, 60); // the track below the thumb: the bar's, but not the thumb
    assertTrue(!app.frame() || app.tree().verticalBar().color() == REST);
    assertEquals(REST, app.tree().verticalBar().color());
    assertEquals(Cursor.DEFAULT, app.cursor(), "the arrow over a bar, not the area's cursor");
    assertTrue(
        app.tree()
            .dump()
            .startsWith("el #list 0,0 200x100 rows 0-7/1000 thumb-y 192,2 6x24" + " hovered\n"),
        "a press would go to the area's bar");

    app.pointerMove(195, 10);
    assertTrue(app.frame(), "a new color to draw");
    assertEquals(HOVERED, app.tree().verticalBar().color());
    assertFalse(app.frame(), "idle");

    app.pointerDown(195, 10);
    assertTrue(app.frame());
    assertEquals(DRAGGED, app.tree().verticalBar().color());
    app.pointerMove(60, 10); // off the bar, but the thumb is still held
    app.frame();
    assertEquals(DRAGGED, app.tree().verticalBar().color());
    assertSame(app.tree(), app.hovered(), "the area, wherever the pointer is");
    assertEquals(Cursor.DEFAULT, app.cursor());

    app.pointerUp(60, 10);
    assertTrue(app.frame());
    assertEquals(REST, app.tree().verticalBar().color());
    assertEquals(Cursor.POINTER, app.cursor());
    assertEquals(1, views[0], "colors and offsets rebuild nothing");
  }

  @Test
  void aPressOnABarReachesNoRowAncestorOrDragAndKeepsTheFocus() {
    Log state = new Log();
    App<Log> app = new App<>(
        state,
        l -> col()
            .wFull()
            .hFull()
            .onPress(() -> l.log.add("root"))
            .onDrag(d -> l.log.add("drag " + d.phase()))
            .children(
                el().key("button").h(10).focusable().onPress(() -> l.log.add("button")),
                col()
                    .key("list")
                    .grow(1)
                    .scrollbars(LOOK)
                    .rows(
                        1000,
                        20,
                        i -> el().key("row-" + i)
                            .focusable()
                            .whenHovered(e -> e.fill(0xFF0000FF))
                            .onPress(() -> l.log.add("row " + i)))));
    app.resize(200, 110, 1);
    app.frame();
    El button = app.tree().children().getFirst();
    app.focus(button);
    app.frame();

    app.pointerMove(195, 20);
    app.pointerDown(195, 20); // on the thumb, over row 0
    app.pointerMove(150, 30); // onto the rows, beyond any drag threshold
    app.frame();
    assertNull(app.pressed());
    assertTrue(
        app.tree().children().get(1).children().stream().allMatch(r -> r.fill() == 0),
        "no row is hovered meanwhile");
    app.pointerUp(150, 30);
    app.frame();
    app.pointerDown(195, 100); // the track
    app.pointerUp(195, 100);
    app.frame();
    assertEquals(List.of(), state.log);
    assertSame(find(app.tree(), "button"), app.focused(), "the focus stays");
    assertTrue(app.tree().children().get(1).scrollY() > 0);

    app.pointerDown(150, 30); // beside the bar: the row's, as before
    app.pointerUp(150, 30);
    app.frame();
    assertEquals(1, state.log.size());
    assertTrue(state.log.getFirst().startsWith("row "), state.log.toString());
  }

  @Test
  void ticksOfMarksSitWhereTheirLinesAreAndAPressShowsTheLine() {
    TextLibraries.assumeLoaded();
    StringBuilder text = new StringBuilder("line 0");
    for (int line = 1; line < 40; line++) {
      text.append("\nline ").append(line);
    }
    int line8 = text.indexOf("line 8");
    int line38 = text.indexOf("line 38");
    Scrollbars.Mark folded = new Scrollbars.Mark(line8, line8 + 6, 0xFFE53935);
    Scrollbars.Mark below = new Scrollbars.Mark(line38, line38 + 7, 0xFF3B82F6);
    App<Object> app = new App<>(
        new Object(),
        s -> col()
            .wFull()
            .hFull()
            .children(
                el().key("other").h(16).focusable(),
                El.text(text.toString())
                    .key("editor")
                    .editable(v -> {})
                    .multiline()
                    .font(Font.mono())
                    .fontSize(14)
                    .wFull()
                    .lines(10)
                    .scrollbars(LOOK)
                    .folds(List.of(new El.Fold(3, 12)), f -> {}) // lines 4 to 12 into line 3
                    .blocks(List.of(El.Block.insert(37)), b -> el().h(200), b -> {}) // measured
                    .scrollMarks(List.of(folded))
                    .scrollMarks(List.of(below))));
    app.textRendering(TextRendering.LINUX);
    app.resize(220, 220, 1);
    app.frame();
    app.focus(find(app.tree(), "other"));
    app.frame();

    El editor = find(app.tree(), "editor");
    Scrollbars.Bar bar = editor.verticalBar();
    double row = editor.text().lineHeight() / editor.text().scale();
    double extent = editor.text().extentHeight();
    // A folded line marks its fold's line 3.
    List<Scrollbars.Tick> ticks = editor.verticalTicks();
    assertEquals(2, ticks.size());
    assertEquals(
        bar.trackY() + bar.trackHeight() * 3 * row / extent, ticks.get(0).y(), 1e-3);
    assertEquals(below.color(), ticks.get(1).color());

    float x = bar.trackX() + bar.trackWidth() / 2;
    float y = ticks.get(1).y() + ticks.get(1).height() / 2;
    app.pointerDown(x, y);
    app.pointerUp(x, y);
    app.frame();

    // In the middle, as far as the end lets it, once the block before it is measured.
    editor = find(app.tree(), "editor");
    assertTrue(editor.text().extentHeight() > extent + 100, "the block is measured");
    double end = editor.text().extentHeight()
        - editor.text().contentHeight() / editor.text().scale();
    assertEquals(
        Math.min(editor.centerOffset(line38), end), editor.scrollY(), 1e-3, "line 38 in view");
    assertSame(find(app.tree(), "other"), app.focused());
    assertEquals(0, editor.editor().caret());
  }

  private static El find(El el, String key) {
    if (key.equals(el.key())) {
      return el;
    }
    for (El child : el.children()) {
      El found = find(child, key);
      if (found != null) {
        return found;
      }
    }
    return null;
  }
}
