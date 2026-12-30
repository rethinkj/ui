package com.rethinkj.ui.timeline;

import static com.rethinkj.ui.testing.Elements.find;
import static com.rethinkj.ui.timeline.ClipLane.Phase.CANCEL;
import static com.rethinkj.ui.timeline.ClipLane.Phase.COMMIT;
import static com.rethinkj.ui.timeline.ClipLane.Phase.PREVIEW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.ScrollState;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.timeline.ClipLane.Edit;
import com.rethinkj.ui.timeline.ClipLayout.Clip;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ClipLaneTest {
  private final TimeViewport viewport = new TimeViewport(16);
  private final TimeGrid grid = TimeGrid.beats(4, 4);
  private final ClipLane.State state = new ClipLane.State();
  private final ClipLane.Options options = ClipLane.options();
  private final Timeline.Options timeline = Timeline.options().trackHeight(60).headers(80, null);
  private final List<Edit> events = new ArrayList<>();
  private ClipLayout layout = new ClipLayout(
      List.of("a", "b", "c"),
      List.of(
          new Clip("one", "a", new TimeSpan(2, 6), "Intro"),
          new Clip("two", "b", new TimeSpan(7, 9), "Intro")));

  private void apply(Edit event) {
    events.add(event);
    layout = layout.apply(event);
  }

  private App<ClipLaneTest> open() {
    return open(0, 0);
  }

  private App<ClipLaneTest> open(int leading, int trailing) {
    NeedsText.assumeLoaded();
    var app = new App<>(
        this,
        view -> Timeline.timeline(
            viewport,
            grid,
            leading + layout.tracks().size() + trailing,
            index -> {
              if (index < leading || index >= leading + layout.tracks().size()) {
                return new Timeline.Track("extra-" + index, El.el(), El.el());
              }
              String track = layout.tracks().get(index - leading);
              El lane =
                  ClipLane.clipLane(viewport, grid, layout, track, state, this::apply, options);
              return new Timeline.Track(track, El.el(), lane);
            },
            timeline));
    app.resize(720, 212, 1);
    app.frame();
    return app;
  }

  @Test
  void aLeadingTempoRowDoesNotOffsetClipDragsOrRangeSelection() {
    var app = open(1, 0);
    app.pointerDown(240, 120);
    app.pointerMove(280, 120);
    app.pointerUp(280, 120);
    app.frame();
    assertEquals(new Clip("one", "a", new TimeSpan(3, 7), "Intro"), layout.get("one"));
    app.pointerDown(110, 110);
    app.pointerMove(450, 130);
    app.pointerUp(450, 130);
    app.frame();
    assertEquals(Set.of("one"), state.selected());
  }

  @Test
  void multitrackSelectionPreviewsWithoutMutatingAndCommitsOnlyOnceOnRelease() {
    state.select(Set.of("one", "two"));
    var app = open();
    ClipLayout original = layout;
    app.pointerDown(240, 60);
    app.pointerMove(280, 120);
    app.frame();
    assertSame(original, layout);
    assertEquals(PREVIEW, events.getFirst().phase());
    assertTrue(app.tree().dump().contains("#one role=option"));
    app.pointerMove(360, 60);
    app.pointerMove(305, 120, Key.ALT);
    app.frame();
    assertEquals(
        new Clip("one", "b", new TimeSpan(3.625, 7.625), "Intro"),
        events.getLast().after().getFirst());
    app.keyUp(new Key("Alt", 0, false));
    app.pointerUp(322, 190);
    app.frame();
    assertEquals(
        List.of(PREVIEW, PREVIEW, COMMIT), events.stream().map(Edit::phase).toList());
    assertEquals(new Clip("one", "b", new TimeSpan(4, 8), "Intro"), layout.get("one"));
    assertEquals(new Clip("two", "c", new TimeSpan(9, 11), "Intro"), layout.get("two"));
    assertEquals(Set.of("one", "two"), state.selected());
  }

  @Test
  void aClickNarrowsAGroupAndAKeyEditDisarmsThePendingDrag() {
    state.select(Set.of("one", "two"));
    var app = open();
    app.pointerDown(240, 60);
    app.pointerUp(240, 60);
    app.frame();
    assertEquals(Set.of("one"), state.selected());
    app.pointerDown(240, 60);
    app.keyDown(new Key("Delete"));
    app.pointerMove(280, 120);
    app.pointerUp(280, 120);
    app.frame();
    assertEquals(List.of("two"), layout.clips().stream().map(Clip::id).toList());
    assertEquals(1, events.size());
    assertEquals(ClipLane.Action.DELETE, events.getFirst().action());
  }

  @Test
  void aMissedReleaseCannotMakeTheNextHeaderClickCollapseTheGroup() {
    state.select(Set.of("one", "two"));
    var app = open(0, 40);
    app.pointerDown(240, 33);
    app.pointerUp(240, 30);
    app.frame();
    app.wheel(250, 90, 0, 1800);
    app.frame();
    assertTrue(app.tree().dump().contains("#extra-30 "));
    app.pointerDown(40, 60);
    app.pointerUp(40, 60);
    app.frame();
    assertEquals(Set.of("one", "two"), state.selected());
  }

  @Test
  void marqueeSelectsTheCurrentClipsAfterAConcurrentEdit() {
    var app = open();
    app.pointerDown(100, 50);
    app.pointerMove(410, 120);
    app.frame();
    assertEquals(Set.of("one", "two"), state.selected());
    layout = new ClipLayout(
        layout.tracks(), List.of(new Clip("new", "a", new TimeSpan(3, 5), "New take")));
    app.invalidate();
    app.frame();
    app.pointerUp(410, 120);
    app.frame();
    assertEquals(Set.of("new"), state.selected());
  }

  @Test
  void playlistWheelKeepsTheTimeAndTrackUnderADragUntilItEnds() {
    var tracks = new ScrollState();
    List<Double> seeks = new ArrayList<>();
    List<TimeSpan> loops = new ArrayList<>();
    timeline
        .playlistWheel(tracks)
        .playhead(1, seeks::add)
        .ruler(Ruler.options().loop(null, loops::add));
    var window = new TimeSpan(0, 8);
    viewport.show(window);
    var original = layout;
    var app = open(0, 10);
    for (float y : new float[] {80, 8, 32}) { // clip, loop strip, playhead
      app.pointerDown(320, y);
      app.wheel(320, y, 0, 80);
      app.pointerMove(400, y);
      app.wheel(400, 8, 0, -160, Key.CONTROL);
      app.wheel(400, 32, 60, 0, Key.SHIFT);
      app.wheel(400, 80, 0, 60, Key.SHIFT);
      app.wheel(40, 80, 0, 60); // a track header would scroll the list
      app.keyDown(new Key("Escape"));
      app.pointerUp(400, y);
      app.frame();
      assertEquals(window, viewport.visible());
      assertEquals(0, tracks.y());
    }
    assertEquals(List.of(PREVIEW, CANCEL), events.stream().map(Edit::phase).toList());
    assertSame(original, layout);
    assertEquals(new TimeSpan(3, 4), loops.getFirst());
    assertEquals(List.of(3.0, 4.0, 1.0), seeks);
    app.wheel(400, 80, 0, 80);
    app.frame();
    assertEquals(new TimeSpan(1, 9), viewport.visible());
  }

  @Test
  void aDragSurvivesScrollingTheOriginalTrackOutOfTheVirtualList() {
    List<String> tracks =
        java.util.stream.IntStream.range(0, 100).mapToObj(i -> "track-" + i).toList();
    layout = new ClipLayout(
        tracks, List.of(new Clip("clip", tracks.getFirst(), new TimeSpan(2, 6), "Intro")));
    var app = open();
    app.pointerDown(240, 60);
    app.pointerMove(260, 60);
    app.frame();
    app.wheel(250, 90, 0, 1800);
    app.frame();
    assertTrue(app.tree().dump().contains("#track-30 "));
    app.pointerMove(280, 120);
    app.pointerUp(280, 120);
    app.frame();
    assertEquals(new Clip("clip", "track-31", new TimeSpan(3, 7), "Intro"), layout.get("clip"));
    assertEquals(COMMIT, events.getLast().phase());
  }

  @Test
  void aGroupPreviewFollowsTheWindowAndDisappearsTogetherWhenOneClipChanges() {
    state.select(Set.of("one", "two"));
    var app = open();
    app.pointerDown(240, 60);
    app.pointerMove(280, 120);
    app.frame();
    assertTrue(find(app, "b").dump().contains("#one "));
    assertTrue(find(app, "c").dump().contains("#two "));

    viewport.show(new TimeSpan(0, 3));
    app.invalidate();
    app.frame();
    assertFalse(app.tree().dump().contains("#one "));

    Clip other = layout.get("two");
    layout = new ClipLayout(
        layout.tracks(),
        List.of(layout.get("one"), new Clip(other.id(), other.track(), other.span(), "Updated")));
    app.invalidate();
    app.frame();
    assertTrue(find(app, "a").dump().contains("#one "));
    app.pointerUp(280, 120);
    app.frame();
    assertEquals(CANCEL, events.getLast().phase());
  }

  @Test
  void replacingTheModelCancelsAnOldDragAndAClippedSliverKeepsAMoveTarget() {
    viewport.show(new TimeSpan(5.875, 15.875));
    var app = open();
    app.pointerDown(83, 60);
    app.pointerMove(151, 60);
    app.frame();
    assertEquals(ClipLane.Action.MOVE, events.getFirst().action());
    layout = new ClipLayout(layout.tracks(), List.of(layout.get("two")));
    app.invalidate();
    app.frame();
    app.pointerUp(160, 60);
    app.frame();
    assertEquals(CANCEL, events.getLast().phase());
    assertEquals(1, layout.clips().size());
  }

  @Test
  void trimmingEitherEdgePreservesTheOtherAndEscapeCancelsThePreview() {
    var app = open();
    ClipLayout original = layout;
    app.pointerDown(162, 65);
    app.pointerMove(202, 65);
    app.frame();
    assertEquals(new TimeSpan(3, 6), events.getLast().after().getFirst().span());
    app.keyDown(new Key("Escape"));
    app.pointerUp(202, 65);
    app.frame();
    assertEquals(List.of(PREVIEW, CANCEL), events.stream().map(Edit::phase).toList());
    assertSame(original, layout);
    app.pointerDown(318, 65);
    app.pointerMove(338, 65);
    app.pointerUp(358, 65);
    app.frame();
    assertEquals(ClipLane.Action.TRIM_END, events.getLast().action());
    assertEquals(new TimeSpan(2, 7), layout.get("one").span());
  }

  @Test
  void draggingEmptySpaceSelectsAcrossRowsAndDeleteUsesStableIds() {
    var app = open();
    app.pointerDown(100, 50);
    app.pointerMove(410, 120);
    app.pointerUp(410, 120);
    app.frame();
    assertEquals(Set.of("one", "two"), state.selected());
    app.keyDown(new Key("ArrowRight"));
    app.frame();
    assertEquals(new TimeSpan(2.25, 6.25), layout.get("one").span());
    app.keyDown(new Key("Delete"));
    app.frame();
    assertTrue(layout.clips().isEmpty());
    assertTrue(state.selected().isEmpty());
  }

  @Test
  void customBodyKeepsTheLaneInChargeOfInputAndTheFullLabel() {
    NeedsText.assumeLoaded();
    var app = new App<>(
        state,
        selection -> ClipLane.clipLane(
            viewport,
            grid,
            layout,
            "a",
            selection,
            this::apply,
            ClipLane.options()
                .color(clip -> Theme.CURRENT.get().chart().color(layout.row(clip.track())))
                .body((clip, slice) -> El.el()
                    .wFull()
                    .hFull()
                    .key("custom")
                    .focusable()
                    .onPress(() -> {
                      throw new AssertionError("The clip body took a press");
                    }))));
    app.resize(640, 40, 1);
    app.frame();
    app.pointerDown(160, 20);
    app.pointerUp(160, 20);
    app.frame();
    String tree = app.tree().dump();
    assertTrue(tree.contains("#one role=option label=\"Intro\""));
    assertTrue(tree.contains("#custom "));
    assertFalse(tree.contains("text \"Intro\""));
    assertEquals(Set.of("one"), state.selected());
    app.keyDown(new Key("ArrowRight"));
    app.frame();
    assertEquals(new TimeSpan(2.25, 6.25), layout.get("one").span());
    app.pointerMove(248, 20);
    app.frame();
    assertEquals(Cursor.EW_RESIZE, app.cursor());
    app.pointerDown(248, 20);
    app.pointerMove(288, 20);
    app.pointerUp(288, 20);
    app.frame();
    assertEquals(new TimeSpan(2.25, 7.25), layout.get("one").span());
  }

  @Test
  void aNarrowClipMovesBetweenTracksAndCanCancelATrimAfterZoomingIn() {
    Clip narrow = new Clip("one", "a", new TimeSpan(2, 2.15), "Intro");
    layout = new ClipLayout(layout.tracks(), List.of(narrow, layout.get("two")));
    List<List<Clip>> painted = new ArrayList<>();
    options.body((clip, slice) -> El.el().key("detail")).overview((clips, window, selected) -> {
      assertEquals(viewport.visible(), window);
      assertEquals(state.selected(), selected);
      painted.add(clips);
      return El.el().key("overview").focusable().onPointerDown((clicks, modifiers) -> {
        throw new AssertionError("Overview took a press");
      });
    });
    var app = open();
    assertFalse(app.tree().dump().contains("role=option"));
    assertFalse(app.tree().dump().contains("#detail "));
    assertEquals(640, find(app, "overview").width());
    assertEquals(60, find(app, "overview").height());
    app.pointerDown(163, 60);
    app.pointerMove(203, 120);
    app.frame();
    assertSame(narrow, layout.get("one"));
    assertEquals(ClipLane.Action.MOVE, events.getFirst().action());
    Clip moved = events.getLast().after().getFirst();
    assertEquals("b", moved.track());
    assertEquals(3, moved.span().start());
    assertTrue(find(app, "a").dump().contains("0 clips · 0 selected"));
    assertTrue(find(app, "b").dump().contains("2 clips · 1 selected"));
    List<Clip> preview =
        painted.stream().filter(row -> row.contains(moved)).findFirst().orElseThrow();
    assertEquals(List.of(layout.get("two"), moved), preview);
    assertThrows(UnsupportedOperationException.class, preview::clear);
    app.pointerUp(203, 120);
    app.frame();
    assertEquals(moved, layout.get("one"));

    // One pixel inside the six-pixel clip grabs its start, even without a visible grip.
    app.pointerDown(201, 120);
    app.pointerMove(181, 120);
    app.frame();
    assertEquals(ClipLane.Action.TRIM_START, events.getLast().action());
    assertEquals(2.5, events.getLast().after().getFirst().span().start());
    options.overview(null);
    viewport.zoom(2, 3);
    app.invalidate();
    app.frame();
    assertTrue(find(app, "one").dump().contains("role=option label=\"Intro\""));
    assertTrue(find(app, "one").dump().contains("#detail "));
    app.keyDown(new Key("Escape"));
    app.pointerUp(181, 120);
    app.frame();
    assertEquals(CANCEL, events.getLast().phase());
    assertEquals(moved, layout.get("one"));
    app.keyDown(new Key("ArrowRight"));
    app.frame();
    assertEquals(3.25, layout.get("one").span().start());
  }

  @Test
  void overviewKeepsMarqueeCommandsAndDoubleClicksEvenOnEmptyTracks() {
    List<Clip> duplicated = new ArrayList<>();
    List<Clip> opened = new ArrayList<>();
    List<String> created = new ArrayList<>();
    options
        .overview((clips, window, selected) -> null)
        .onDuplicate(duplicated::addAll)
        .onOpen(opened::add)
        .onCreate((track, time) -> created.add(track + " " + time));
    var app = open();
    app.pointerDown(100, 50);
    app.pointerMove(410, 120);
    app.pointerUp(410, 120);
    app.keyDown(new Key("D", Key.CONTROL, false));
    app.frame();
    assertEquals(layout.clips(), duplicated);
    app.pointerDown(240, 60, 2, 0);
    app.pointerUp(240, 60);
    app.pointerDown(280, 180, 2, 0);
    app.pointerUp(280, 180);
    app.frame();
    assertEquals(List.of(layout.get("one")), opened);
    assertEquals(List.of("c 5.0"), created);
    assertTrue(events.isEmpty());
  }

  @Test
  void onlyTheVisibleSliceIsBuiltEvenWhenALongClipContainsShortOnes() {
    NeedsText.assumeLoaded();
    Clip longClip = new Clip("long", "a", new TimeSpan(0, 16), "Full take");
    var shortClip = layout.get("one");
    layout = new ClipLayout(List.of("a"), List.of(shortClip, longClip));
    List<TimeSpan> slices = new ArrayList<>();
    viewport.show(new TimeSpan(6, 8));
    var app = new App<>(
        state,
        selection -> ClipLane.clipLane(
            viewport,
            grid,
            layout,
            "a",
            selection,
            null,
            ClipLane.options().content((clip, slice) -> {
              assertEquals(longClip, clip);
              slices.add(slice);
              return El.el();
            })));
    app.resize(500, 60, 1);
    app.frame();
    assertEquals(Set.of(new TimeSpan(6, 8)), Set.copyOf(slices));
    assertThrows(
        IllegalArgumentException.class,
        () -> new ClipLayout(List.of("a"), List.of(shortClip, shortClip)));
  }
}
