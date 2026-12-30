package com.rethinkj.ui;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The work of an {@link App}: the queue of its input in the order it came, the tasks other threads
 * {@link App#post post} until the app's thread takes them, the {@link App#background} and
 * {@link App#backgroundRefresh} work, progress reports and timers. Each entry of the
 * input queue returns whether it may have changed something that the next rebuild shows.
 *
 * <p>Everything here belongs to the app's thread, except what other threads touch to post: {@link
 * #post}, a {@link Work.Progress#report report}, a work's end, and what {@link #onPost} set.
 */
final class Scheduler {

  // Tells the app that a handler of its own runs, before a task, an action, a delivery or a
  // report runs: one that throws may have changed something.
  private final Runnable handling;
  // Input in the order it came, dispatched by App#frame.
  private final ArrayDeque<BooleanSupplier> queued = new ArrayDeque<>();
  // What a handler queues while an input runs, such as a focus or a scroll: it runs next.
  private final List<BooleanSupplier> follow = new ArrayList<>();
  // What the El#onResize handlers asked for: it runs first in the next frame, in the order asked.
  private final List<BooleanSupplier> asked = new ArrayList<>();
  private boolean dispatching; // a handler runs
  // Posts from any thread, until the app moves them to queued or refreshes. Guards itself.
  private final ArrayDeque<BooleanSupplier> posted = new ArrayDeque<>();
  // Input joined the queue since the last report was posted; guarded by posted.
  private boolean sealed;
  private final AtomicBoolean woken = new AtomicBoolean(); // wake ran for what posted holds
  private volatile Runnable wake;
  // App#shutdown ran: what is posted from now on is dropped, and what waits runs no handler.
  volatile boolean shut;
  private ThreadFactory threadFactory; // of App#threadFactory, or null for virtual threads
  boolean holdPosts; // for Script: posted tasks join the queue only at await()
  private final Set<Work> running = new LinkedHashSet<>(); // of background(); guarded by itself
  private final AtomicLong reports = new AtomicLong(); // made by the app's work so far
  private long reportsTaken; // reports when the app last took what was posted
  // Notified at each report and each end of work, of every app: awaitProgress waits for several.
  private static final Object REPORTED = new Object();
  // Both kinds of timer wake the app on the same clock, the earliest first.
  private final PriorityQueue<Timer> timers = new PriorityQueue<>();
  private long timersAsked;
  // Keep model deliveries out of the input queue, even between two moves in one drag.
  private interface Refresh extends BooleanSupplier {}

  private final ArrayDeque<Refresh> refreshes = new ArrayDeque<>();
  private int dueRefreshes; // how many were ready at the start of this frame

  Scheduler(Runnable handling) {
    this.handling = handling;
  }

  /** Whether a handler runs, between {@link #beginHandler} and its end. */
  boolean dispatching() {
    return dispatching;
  }

  /** Work waiting for a frame, including posts and refreshes left when a handler threw. */
  boolean ready() {
    if (!queued.isEmpty() || !refreshes.isEmpty()) {
      return true;
    }
    synchronized (posted) {
      return !holdPosts && !posted.isEmpty();
    }
  }

  /** Queues input for the next frame, or what a handler asks for right after that handler. */
  void enqueue(BooleanSupplier input) {
    synchronized (posted) {
      sealed = true; // a report that waits keeps its value: the next comes after this
    }
    if (dispatching) {
      follow.add(input);
      return;
    }
    if (!holdPosts) {
      takePosted(); // what other threads posted before this input comes before it
    }
    queued.add(input);
  }

  /** Queues a handler the frame runs on its own, such as an El#onRowsBuilt, after the input. */
  void add(BooleanSupplier handler) {
    queued.add(handler);
  }

  /** Queues a handler before all input, to run next. */
  void addFirst(BooleanSupplier handler) {
    queued.addFirst(handler);
  }

  /** The next input in the queue, without taking it, or null when empty. */
  BooleanSupplier peek() {
    return queued.peek();
  }

  /** The next queued event only if this handler has not asked for anything before it. */
  BooleanSupplier adjacent() {
    return !shut && follow.isEmpty() ? queued.peek() : null;
  }

  /** Takes the next input out of the queue. */
  BooleanSupplier poll() {
    return queued.poll();
  }

  /** A handler of the app begins: what it asks for follows it. */
  void beginHandler() {
    dispatching = true;
  }

  /** The handler has ended, or thrown: what it asked for runs next, in the order asked. */
  void endHandler() {
    dispatching = false;
    for (int i = follow.size() - 1; i >= 0; i--) {
      queued.addFirst(follow.get(i));
    }
    follow.clear();
  }

  /**
   * The handler, of {@link El#onResize}, has ended, or thrown: what it asked for waits until
   * {@link #takeAsked}.
   */
  void endResizeHandler() {
    dispatching = false;
    asked.addAll(follow);
    follow.clear();
  }

  /** Queues what the El#onResize handlers asked for first, as after their handler. */
  void takeAsked() {
    for (int i = asked.size() - 1; i >= 0; i--) {
      queued.addFirst(asked.get(i)); // first in the next frame, as after their handler
    }
    asked.clear();
  }

  /**
   * At the start of a frame, queues posts and due actions as tasks and sets aside the due
   * refreshes until after input. A script holds posts until it awaits them.
   */
  void takeArrived(double time) {
    if (!holdPosts) {
      takePosted();
    }
    while (!timers.isEmpty() && timers.peek().at() <= time) {
      Timer timer = timers.remove();
      if (timer.refresh()) {
        refreshes.add(refresh(timer.action()));
      } else {
        queued.add(handler(timer.action()));
      }
    }
    dueRefreshes = refreshes.size();
  }

  /** Runs the updates as one handler. Canceled deliveries alone need no build. */
  boolean runRefreshes() {
    if (dueRefreshes == 0) {
      return false;
    }
    boolean changed = false;
    beginHandler();
    try {
      while (dueRefreshes > 0) {
        dueRefreshes--;
        changed |= refreshes.remove().getAsBoolean();
      }
      return changed;
    } finally {
      endHandler();
    }
  }

  private static Refresh refresh(Runnable change) {
    return () -> {
      change.run();
      return true;
    };
  }

  /** When the next timer is due, or positive infinity if none is. */
  double nextDue() {
    return timers.isEmpty() ? Double.POSITIVE_INFINITY : timers.peek().at();
  }

  /** Schedules an input task or a model refresh on the app's clock. */
  void schedule(double at, Runnable action, boolean refresh) {
    Objects.requireNonNull(action, refresh ? "change" : "action");
    if (shut) {
      return;
    }
    timers.add(new Timer(at, timersAsked++, action, refresh));
  }

  private record Timer(double at, long order, Runnable action, boolean refresh)
      implements Comparable<Timer> {
    @Override
    public int compareTo(Timer other) {
      int byTime = Double.compare(at, other.at);
      return byTime != 0 ? byTime : Long.compare(order, other.order);
    }
  }

  // ---- Work off the app's thread

  /** Hands the app a task to run on its thread; on any thread. See {@link App#post}. */
  void post(Runnable task) {
    offer(handler(Objects.requireNonNull(task, "task")));
    wake();
  }

  /** An end handler follows its delivery in the same phase, even when cancellation skips it. */
  void queueEnd(Work work, Runnable task) {
    offer(work.refresh ? refresh(task) : handler(task));
  }

  /** A posted task or a timer can still be canceled by shutdown after it joins the queue. */
  private BooleanSupplier handler(Runnable task) {
    return () -> {
      if (shut) {
        return false;
      }
      handling.run(); // before it runs: a task that throws may have changed something
      task.run();
      return true;
    };
  }

  /** Posts a task, without waking the app. */
  private void offer(BooleanSupplier task) {
    synchronized (posted) {
      if (shut) {
        return;
      }
      posted.add(task);
    }
  }

  /** Runs what {@link #onPost} set, once for what was posted until {@link #takePosted}. */
  void wake() {
    Runnable w = wake;
    if (w != null && woken.compareAndSet(false, true)) {
      w.run();
    }
  }

  /** Moves what other threads posted into the queue; on the app's thread. */
  private void takePosted() {
    woken.set(false); // before the tasks are taken: one posted after them wakes again
    synchronized (posted) {
      reportsTaken = reports.get();
      for (BooleanSupplier task; (task = posted.poll()) != null; ) {
        if (task instanceof Refresh update) {
          refreshes.add(update);
        } else {
          queued.add(task);
        }
      }
    }
  }

  /** Sets what {@link #post} calls when a task arrives; see {@link App#onPost}. */
  void onPost(Runnable wake) {
    this.wake = shut ? null : wake;
  }

  /** Sets the factory for background and lane threads; see {@link App#threadFactory}. */
  void threadFactory(ThreadFactory factory) {
    this.threadFactory = factory;
  }

  /**
   * Cancels all running and waiting work, drops pending timers and posted or queued tasks, and
   * detaches {@link #onPost}. Calling this again does nothing.
   */
  void shutdown() {
    if (shut) {
      return;
    }
    shut = true;
    wake = null;
    List<Work> active;
    synchronized (running) {
      active = new ArrayList<>(running);
    }
    // Outside the lock, which cancel takes; a lane piece that waits leaves its lane unrun.
    active.forEach(Work::cancel);
    synchronized (posted) {
      reportsTaken = reports.get(); // its reports count as taken: awaitProgress waits for others
      posted.clear();
    }
    timers.clear();
    refreshes.clear();
    dueRefreshes = 0;
  }

  <T, P> Work start(
      Lane lane,
      String name,
      Work.Reporting<? extends T, P> compute,
      Consumer<? super P> onProgress,
      Consumer<? super T> onResult,
      Consumer<? super Exception> onFailure) {
    Objects.requireNonNull(compute, "compute");
    Objects.requireNonNull(onProgress, "onProgress");
    return start(
        lane,
        name,
        work -> {
          Reporter<P> progress = new Reporter<>(work, onProgress);
          return () -> compute.call(progress);
        },
        onResult,
        onFailure,
        false);
  }

  <T> Work start(
      Lane lane,
      String name,
      Function<Work, Callable<? extends T>> computation,
      Consumer<? super T> onResult,
      Consumer<? super Exception> onFailure,
      boolean refresh) {
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(onResult, "onResult");
    Objects.requireNonNull(onFailure, "onFailure");
    Work work = new Work(name, this, lane, onFailure, refresh);
    if (shut) {
      work.cancelled = true;
      work.end();
      return work;
    }
    Callable<? extends T> compute = computation.apply(work);
    Runnable body = () -> {
      T result = null;
      Throwable failure = null;
      try {
        result = compute.call();
      } catch (Throwable t) {
        failure = t;
      }
      try {
        deliver(work, result, failure, onResult);
        wake();
      } finally {
        try {
          work.end(); // after the offer: onEnd, and await(), find its delivery posted
        } finally {
          if (lane != null) {
            lane.next(); // after the end: the app hears of it before the next piece's answers
          }
        }
      }
    };
    work.thread = threadFactory == null
        ? Thread.ofVirtual().name(name).unstarted(body)
        : Objects.requireNonNull(
            threadFactory.newThread(body), "threadFactory.newThread returned null");
    synchronized (running) {
      running.add(work);
    }
    try {
      if (lane == null) {
        work.thread.start();
      } else {
        lane.submit(work);
      }
    } catch (RuntimeException | Error failure) {
      work.end(); // the caller gets the failure directly, and await has nothing to wait for
      throw failure;
    }
    return work;
  }

  /** A queued piece failed to start. The lane wakes the app after releasing its lock. */
  void rejected(Work work, Throwable failure) {
    deliver(work, null, failure, null);
    work.end(false);
  }

  private <T> void deliver(Work work, T result, Throwable failure, Consumer<? super T> onResult) {
    Consumer<? super Exception> onFailure = work.onFailure;
    work.ended = true; // before the delivery is posted: no report comes after it
    BooleanSupplier delivery = () -> {
      if (work.cancelled || shut) {
        return false; // costs no rebuild
      }
      work.delivered = true; // before the handlers: a report that waits does not run
      if (!work.refresh) {
        handling.run();
      }
      if (failure == null) {
        onResult.accept(result);
      } else if (failure instanceof Exception e) {
        onFailure.accept(e);
      } else if (failure instanceof Error e) {
        throw e;
      } else {
        throw new IllegalStateException(work.name() + " threw", failure);
      }
      return true;
    };
    offer(work.refresh ? (Refresh) delivery::getAsBoolean : delivery);
  }

  /** The {@link Work.Progress} of one work, which posts its reports. */
  private final class Reporter<P> implements Work.Progress<P> {

    private final Work work;
    private final Consumer<? super P> onProgress;
    private Report last; // the report posted last; guarded by posted

    Reporter(Work work, Consumer<? super P> onProgress) {
      this.work = work;
      this.onProgress = onProgress;
    }

    @Override
    public void report(P value) {
      if (work.cancelled || work.ended || shut) {
        return; // dropped where it is made
      }
      boolean added = false;
      synchronized (posted) {
        if (shut) {
          return;
        }
        if (last != null && posted.peekLast() == last && !sealed) {
          last.value = value; // nothing joined the queue after it, and the app has not taken it
        } else {
          last = new Report(value);
          posted.add(last);
          sealed = false;
          added = true;
        }
        reports.incrementAndGet();
      }
      try {
        if (added) {
          wake();
        }
      } finally {
        synchronized (REPORTED) {
          REPORTED.notifyAll();
        }
      }
    }

    @Override
    public boolean isCancelled() {
      return work.cancelled;
    }

    /** A report in the queue, whose value newer reports may take while it stays newest. */
    private final class Report implements BooleanSupplier {
      P value; // guarded by posted

      Report(P value) {
        this.value = value;
      }

      @Override
      public boolean getAsBoolean() {
        P current;
        synchronized (posted) {
          current = value;
        }
        if (work.cancelled || work.delivered || shut) {
          return false; // the reports ended with the work, and cost no rebuild
        }
        handling.run();
        onProgress.accept(current);
        return true;
      }
    }
  }

  /** A cancelled work got an {@link Work#onEnd} handler: {@link #await} waits for its end. */
  void waitFor(Work work) {
    synchronized (running) {
      running.add(work);
    }
  }

  /**
   * The work has posted its delivery, ended or was cancelled: {@link #await} waits no longer for
   * it.
   */
  void finished(Work work) {
    synchronized (running) {
      if (running.remove(work)) {
        running.notifyAll();
      }
    }
    synchronized (REPORTED) {
      REPORTED.notifyAll(); // awaitProgress need not wait for a report of work that ended
    }
  }

  /** Waits for the {@code waited} work, then takes what was posted; see {@link App#await}. */
  void await(Predicate<Work> waited, Duration timeout) throws InterruptedException {
    if (dispatching) {
      throw new IllegalStateException("await blocks the app's thread: call it between frames");
    }
    long nanos = timeout.toNanos();
    long start = System.nanoTime();
    synchronized (running) {
      while (running.stream().anyMatch(waited)) {
        long left = nanos - (System.nanoTime() - start);
        if (left <= 0) {
          List<String> names = running.stream().filter(waited).map(Work::name).toList();
          throw new IllegalStateException("After " + timeout.toMillis() + " ms, the app's work"
              + " still runs: " + String.join(", ", names) + ". Work that App.background started"
              + " ends when it has delivered or is cancelled, and cancelled work with an onEnd"
              + " handler when its computation has returned.");
        }
        TimeUnit.NANOSECONDS.timedWait(running, left);
      }
    }
    takePosted();
  }

  /**
   * {@link App#awaitProgress(Duration)} for the apps of a {@link Script}, by their schedulers: a
   * report of any will do.
   */
  static void awaitProgress(List<Scheduler> apps, Duration timeout) throws InterruptedException {
    for (Scheduler app : apps) {
      if (app.dispatching) {
        throw new IllegalStateException(
            "awaitProgress blocks the app's thread: call it between frames");
      }
    }
    long nanos = timeout.toNanos();
    long start = System.nanoTime();
    synchronized (REPORTED) {
      while (!reportWaits(apps)) {
        List<String> names = new ArrayList<>();
        for (Scheduler app : apps) {
          synchronized (app.running) {
            app.running.forEach(work -> names.add(work.name()));
          }
        }
        if (names.isEmpty()) {
          throw new IllegalStateException("No work of the app runs, and nothing it reported waits"
              + " to be let in. Waiting for progress needs work that App.background started with"
              + " a Work.Progress and that still runs; its end is what await waits for.");
        }
        long left = nanos - (System.nanoTime() - start);
        if (left <= 0) {
          throw new IllegalStateException("After " + timeout.toMillis() + " ms, the app's work"
              + " has reported nothing new: " + String.join(", ", names) + " still runs. Work"
              + " reports on the Work.Progress that App.background hands it.");
        }
        TimeUnit.NANOSECONDS.timedWait(REPORTED, left);
      }
    }
    for (Scheduler app : apps) {
      app.takePosted();
    }
  }

  private static boolean reportWaits(List<Scheduler> apps) {
    for (Scheduler app : apps) {
      if (app.reports.get() > app.reportsTaken) {
        return true;
      }
    }
    return false;
  }
}
