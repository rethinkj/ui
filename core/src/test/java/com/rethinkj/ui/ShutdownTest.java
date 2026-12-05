package com.rethinkj.ui;

import static com.rethinkj.ui.El.el;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** {@link App#shutdown} and {@link App#threadFactory}. */
class ShutdownTest {

  private static final Duration LONG = Duration.ofSeconds(10);

  private static App<List<String>> start() {
    App<List<String>> app = new App<>(new ArrayList<>(), s -> el().wFull().hFull());
    app.resize(100, 100, 1);
    app.frame();
    return app;
  }

  @Test
  void shutdownCancelsInFlightAndWaitingWorkAndDropsCallbacksTimersAndPosts()
      throws InterruptedException {
    App<List<String>> app = start();
    List<String> log = app.state();
    Lane lane = app.lane("connection");

    app.background("delivered", () -> "ok", r -> log.add("result " + r), f -> log.add("fail " + f));
    app.background(
        "failed",
        () -> {
          throw new IOException("boom");
        },
        r -> log.add("result " + r),
        f -> log.add("fail " + f));
    app.await(LONG); // both deliveries wait in the queue

    CountDownLatch started = new CountDownLatch(2);
    CountDownLatch gate = new CountDownLatch(1);
    CountDownLatch bgInterrupted = new CountDownLatch(1);
    CountDownLatch laneInterrupted = new CountDownLatch(1);
    AtomicReference<Work.Progress<Integer>> progressHandle = new AtomicReference<>();

    app.background(
        "in-flight",
        (Work.Progress<Integer> progress) -> {
          progressHandle.set(progress);
          progress.report(1);
          started.countDown();
          try {
            gate.await();
          } catch (InterruptedException e) {
            bgInterrupted.countDown();
            throw e;
          }
          return "late";
        },
        (Integer p) -> log.add("progress " + p),
        r -> log.add("result " + r),
        f -> log.add("fail " + f));
    app.awaitProgress(LONG); // report 1 waits in the queue

    lane.background(
        "lane-running",
        () -> {
          started.countDown();
          try {
            gate.await();
          } catch (InterruptedException e) {
            laneInterrupted.countDown();
            throw e;
          }
          return "lane-late";
        },
        r -> log.add("lane " + r),
        f -> log.add("lane fail " + f));

    AtomicInteger waitingRan = new AtomicInteger();
    lane.background(
            "lane-waiting",
            () -> {
              waitingRan.incrementAndGet();
              return "waiting";
            },
            r -> log.add("waiting " + r),
            f -> log.add("waiting fail " + f))
        .onEnd(() -> log.add("waiting end"));

    assertTrue(started.await(LONG.toSeconds(), TimeUnit.SECONDS));

    app.after(0.1, () -> log.add("after"));
    AtomicInteger wakes = new AtomicInteger();
    app.onPost(wakes::incrementAndGet);

    app.shutdown();
    app.shutdown(); // idempotent

    assertTrue(bgInterrupted.await(LONG.toSeconds(), TimeUnit.SECONDS));
    assertTrue(laneInterrupted.await(LONG.toSeconds(), TimeUnit.SECONDS));

    progressHandle.get().report(2); // report made after shutdown
    app.post(() -> log.add("posted"));
    app.after(0.0, () -> log.add("after-later"));
    app.background("later", () -> "later", r -> log.add("later " + r), f -> log.add("later " + f));
    app.advance(1.0);

    assertFalse(app.frame(), "nothing changed after shutdown");
    assertEquals(0, waitingRan.get(), "waiting lane piece never ran");
    assertEquals(0, wakes.get(), "onPost wake not called after shutdown");
    assertEquals(List.of(), log);
  }

  @Test
  void customThreadFactoryCreatesThreadsForBackgroundAndLaneWork() throws InterruptedException {
    App<List<String>> app = start();
    List<String> log = app.state();
    Lane lane = app.lane("connection");

    AtomicInteger created = new AtomicInteger();
    ThreadFactory factory = runnable ->
        Thread.ofVirtual().name("custom-" + created.incrementAndGet()).unstarted(runnable);
    app.threadFactory(factory);

    app.background(
        "bg",
        () -> Thread.currentThread().getName(),
        r -> log.add("bg:" + r),
        f -> log.add("fail:" + f));
    lane.background(
        "lane",
        () -> Thread.currentThread().getName(),
        r -> log.add("lane:" + r),
        f -> log.add("fail:" + f));
    app.await(LONG);

    assertTrue(app.frame());
    assertEquals(2, created.get());
    assertEquals(Set.of("bg:custom-1", "lane:custom-2"), Set.copyOf(log));

    app.threadFactory(null);
    app.background(
        "default-work",
        () -> Thread.currentThread().getName(),
        r -> log.add("default:" + r),
        f -> log.add("fail:" + f));
    app.await(LONG);

    assertTrue(app.frame());
    assertEquals(2, created.get(), "default virtual threads restored");
    assertTrue(log.contains("default:default-work"));
  }
}
