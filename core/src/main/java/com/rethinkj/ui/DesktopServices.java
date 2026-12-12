package com.rethinkj.ui;

import com.rethinkj.ui.window.Window;
import com.rethinkj.ui.window.Windows;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** Adapts the runner's desktop services to callbacks in the app's input queue. */
final class DesktopServices {
  Dialogs dialogs = Dialogs.NONE;
  Browser browser = Browser.NONE;
  Notifications notifications = Notifications.NONE;
  Trays trays = Trays.NONE;

  private final Scheduler scheduler;
  private final Supplier<Windows.Handle> window;

  DesktopServices(Scheduler scheduler, Supplier<Windows.Handle> window) {
    this.scheduler = scheduler;
    this.window = window;
  }

  void fileDialog(
      FileDialog dialog, Consumer<FileDialog.Choice> onChoice, Consumer<String> onError) {
    Objects.requireNonNull(dialog, "dialog");
    Objects.requireNonNull(onChoice, "onChoice");
    Reply reply = new Reply(onError);
    dialogs.file(dialog, choice -> reply.send(() -> onChoice.accept(choice)), reply::fail);
  }

  void messageBox(MessageBox box, IntConsumer onButton, Consumer<String> onError) {
    Objects.requireNonNull(box, "box");
    Objects.requireNonNull(onButton, "onButton");
    Reply reply = new Reply(onError);
    dialogs.message(box, button -> reply.send(() -> onButton.accept(button)), reply::fail);
  }

  void openUri(URI uri, Consumer<String> onError) {
    Objects.requireNonNull(uri, "uri");
    Reply reply = new Reply(onError);
    String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
    if (!(scheme.equals("http") || scheme.equals("https")) || uri.getRawAuthority() == null) {
      reply.fail(uri + " is not a web address: only http and https addresses open.");
      return;
    }
    browser.open(uri, reply::fail);
  }

  void tray(Tray tray, Consumer<String> onError) {
    Objects.requireNonNull(tray, "tray");
    Reply reply = new Reply(onError);
    trays.show(new Tray(tray.icon(), tray.tooltip(), posted(tray.entries())), reply::fail);
  }

  /** A tray can receive many clicks. Only the failure to show it is a one-time reply. */
  private List<Tray.Entry> posted(List<Tray.Entry> entries) {
    List<Tray.Entry> wrapped = new ArrayList<>(entries.size());
    for (Tray.Entry entry : entries) {
      wrapped.add(
          switch (entry) {
            case Tray.Button b ->
              new Tray.Button(b.label(), () -> scheduler.post(b.onClick()), b.enabled());
            case Tray.Checkbox c ->
              new Tray.Checkbox(
                  c.label(),
                  c.checked(),
                  checked -> scheduler.post(() -> c.onToggle().accept(checked)),
                  c.enabled());
            case Tray.Separator s -> s;
            case Tray.Submenu s -> new Tray.Submenu(s.label(), posted(s.entries()), s.enabled());
          });
    }
    return wrapped;
  }

  Notifications.Handle notify(
      String title, String body, Runnable onClick, Consumer<String> onError) {
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(body, "body");
    Objects.requireNonNull(onClick, "onClick");
    Reply reply = new Reply(onError);
    Runnable click = () -> {
      showWindow();
      onClick.run();
    };
    Notifications.Handle handle = Objects.requireNonNull(
        notifications.show(title, body, () -> reply.send(click), reply::fail),
        "notifications.show");
    // A caller keeping the handle only needs the withdrawal state and the runner's handle.
    AtomicReference<Status> status = reply.status;
    return () -> {
      if (status.getAndSet(Status.CLOSED) != Status.CLOSED) {
        handle.close();
      }
    };
  }

  /** Restore and show in the same posted task as the click, so withdrawal cancels all three. */
  private void showWindow() {
    Windows.Handle handle = window.get();
    if (handle != null) {
      Window nativeWindow = handle.window();
      if (nativeWindow != null && nativeWindow.isOpen() && nativeWindow.isMinimized()) {
        nativeWindow.restore();
      }
      handle.show();
    }
  }

  private enum Status {
    OPEN,
    ANSWERED,
    CLOSED
  }

  /** The first answer wins, on any thread. A notification can close before its task runs. */
  private final class Reply {
    private final AtomicReference<Status> status = new AtomicReference<>(Status.OPEN);
    private final Consumer<String> onError;

    Reply(Consumer<String> onError) {
      this.onError = Objects.requireNonNull(onError, "onError");
    }

    void fail(String error) {
      send(() -> onError.accept(error));
    }

    void send(Runnable handler) {
      if (status.compareAndSet(Status.OPEN, Status.ANSWERED)) {
        scheduler.post(() -> {
          if (status.get() != Status.CLOSED) {
            handler.run();
          }
        });
      }
    }
  }
}
