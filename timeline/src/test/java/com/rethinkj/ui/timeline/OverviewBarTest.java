package com.rethinkj.ui.timeline;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import org.junit.jupiter.api.Test;

class OverviewBarTest {
  private final TimeViewport viewport = new TimeViewport(100);

  private App<TimeViewport> open() {
    viewport.show(new TimeSpan(20, 60));
    var app = new App<>(
        viewport,
        view -> El.col()
            .wFull()
            .child(OverviewBar.overviewBar(view, TimeGrid.seconds(1), El.el().onPress(() -> {
              throw new AssertionError();
            }))));
    app.resize(500, 60, 1);
    app.frame();
    return app;
  }

  @Test
  void dragPansOrResizesByTheWholeDurationAndEscapeRestoresThePressWindow() {
    var app = open();
    app.pointerDown(180, 10);
    app.pointerMove(230, 10);
    app.frame();
    assertEquals(new TimeSpan(30, 70), viewport.visible());
    app.pointerUp(280, 10);
    app.frame();
    assertEquals(new TimeSpan(40, 80), viewport.visible());
    app.pointerDown(400, 10);
    app.pointerMove(300, 10);
    app.frame();
    assertEquals(new TimeSpan(40, 60), viewport.visible());
    app.keyDown(new Key("Escape"));
    app.pointerUp(300, 10);
    app.frame();
    assertEquals(new TimeSpan(40, 80), viewport.visible());
    app.pointerDown(200, 10);
    app.pointerMove(220, 10);
    app.pointerUp(250, 10);
    app.frame();
    assertEquals(new TimeSpan(50, 80), viewport.visible());
  }

  @Test
  void aWindowSmallerThanOnePixelCanStillBeGrabbedAndMoved() {
    var app = open();
    viewport.show(new TimeSpan(50, 50.1));
    // A follow-playhead update can change the window between the frame and the press.
    app.pointerDown(250, 10);
    app.pointerMove(270, 10);
    app.pointerUp(300, 10);
    app.frame();
    assertEquals(60, viewport.visible().start(), 1e-10);
    assertEquals(0.1, viewport.visible().length(), 1e-10);
    app.keyDown(new Key("Numpad0"));
    app.frame();
    assertEquals(new TimeSpan(0, 100), viewport.visible());
  }

  @Test
  void clickingOutsideRecentersAndTheKeyboardCanZoomAndFitWithoutAPointer() {
    var app = open();
    app.pointerDown(450, 10);
    app.pointerUp(450, 10);
    app.frame();
    assertEquals(new TimeSpan(60, 100), viewport.visible());
    app.keyDown(new Key("ArrowUp"));
    app.keyDown(new Key("Home"));
    app.keyDown(new Key("ArrowRight"));
    app.frame();
    assertEquals(new TimeSpan(1, 21), viewport.visible());
    app.keyDown(new Key("0"));
    app.frame();
    assertEquals(new TimeSpan(0, 100), viewport.visible());
  }
}
