package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * A stack of short notifications at the bottom center of the window: several show at once with the
 * newest nearest the bottom edge, up to three visible while more wait in a queue and appear as
 * visible ones close. The app keeps one in its state, adds messages from any handler on the app's
 * thread (such as the done and failure handlers of {@link com.rethinkj.ui.App#background}), and
 * attaches {@link #view()} as an overlay on its root every build:
 *
 * <pre>{@code
 * root.overlay(state.toasts.view());
 * }</pre>
 *
 * <p>A {@link Callout.Kind} sets the toast's icon and color, and {@code null} shows a neutral
 * message without an icon. Each toast has a close button, closes on Escape while focused inside
 * it, leaves the keyboard focus where it is ({@link El#keepFocus}), closes itself after {@link
 * Theme.Motion#toast} seconds of the app's clock ({@link El#onShownFor}), and pauses that timer
 * while the pointer is over it ({@link El#pauseShownOnHover}). A compact message wraps onto two
 * lines at most and then ends in an ellipsis, with the whole in a tooltip that shows on hover and,
 * in place of the close button's, while the focus is in the toast.
 *
 * <p>For richer notifications with a strong wrapping title, a muted wrapping body, a custom icon or
 * mark, and several actions, pass {@link #options()} to {@link #show(Callout.Kind, String,
 * Options)} or {@link Handle#finish(Callout.Kind, String, Options)}.
 *
 * <p>{@link #progress(String)} opens a toast with a {@link Progress} bar that does not time out
 * while running; its {@link Handle} updates the progress or message and turns it into a result
 * toast with {@link Handle#finish}, which then times out normally, or removes it with {@link
 * Handle#close}.
 *
 * <p>In a tree dump the stack is an overlay {@code edge bottom center}, and each toast is {@code
 * role=status} with its message or title as the label. For a single neutral message owned by a
 * field in the app's state, see {@link Toast}.
 */
public final class Toasts {

  private static final int MAX_VISIBLE = 3;

  private final List<Entry> visible = new ArrayList<>();
  private final Deque<Entry> queue = new ArrayDeque<>();
  private long nextId = 1;

  private record Action(String text, Runnable onAction) {}

  /**
   * What a structured toast sets beyond its kind and title: a wrapping muted body, a custom
   * leading icon or mark, and action buttons; {@link #options()} starts empty with the kind's icon
   * and no body or actions.
   */
  public static final class Options {
    private String text;
    private Icon icon;
    private Supplier<El> mark;
    private final List<Action> actions;

    private Options() {
      this.actions = new ArrayList<>();
    }

    private Options(String text, Icon icon, Supplier<El> mark, List<Action> actions) {
      this.text = text;
      this.icon = icon;
      this.mark = mark;
      this.actions = actions;
    }

    /** Wrapping muted body text below the title; null or empty for none. */
    public Options text(String text) {
      this.text = text;
      return this;
    }

    /**
     * Leading icon in place of the kind's symbol, colored with the kind's mark color or muted when
     * the kind is null; null keeps the kind's symbol.
     */
    public Options icon(Icon icon) {
      this.icon = icon;
      return this;
    }

    /**
     * Builds the element shown in place of the leading icon, such as a square {@link Avatar}, anew
     * on each build of the view, bounded to a slot of {@link Theme.Sizes#controlLarge}; it takes
     * precedence over {@link #icon(Icon)}. When {@code kind} is not null, the toast's border takes
     * the kind's color instead. Null for none.
     */
    public Options mark(Supplier<El> mark) {
      this.mark = mark;
      return this;
    }

    /**
     * Appends a ghost action button below the text; pressing it runs {@code onAction} and then
     * closes the toast.
     *
     * @param text the button's label
     * @param onAction runs when the action is pressed, before closing
     */
    public Options action(String text, Runnable onAction) {
      Objects.requireNonNull(text, "text");
      Objects.requireNonNull(onAction, "onAction");
      actions.add(new Action(text, onAction));
      return this;
    }

    private Options copy() {
      return new Options(text, icon, mark, List.copyOf(actions));
    }
  }

  /** Default options for a structured toast: the kind's icon and no body, mark or actions. */
  public static Options options() {
    return new Options();
  }

  /**
   * A handle to a running progress toast, returned by {@link #progress(String)} and {@link
   * #progress(String, double)}. Call its methods on the app's thread; once the toast has finished
   * or closed, further calls do nothing.
   */
  public final class Handle {
    private final Entry entry;

    private Handle(Entry entry) {
      this.entry = entry;
    }

    /** Updates the message shown above the progress bar. */
    public void message(String message) {
      Objects.requireNonNull(message, "message");
      if (!entry.closed && entry.progress) {
        entry.message = message;
      }
    }

    /**
     * Sets how far the work has come, from 0 to 1, or {@link Double#NaN} for an indeterminate
     * running bar.
     */
    public void progress(double fraction) {
      if (!entry.closed && entry.progress) {
        entry.fraction = fraction;
      }
    }

    /**
     * Turns the progress toast into a result toast with this kind (null for neutral) and message,
     * which then closes after {@link Theme.Motion#toast} seconds.
     */
    public void finish(Callout.Kind kind, String message) {
      finish(kind, message, null, null);
    }

    /**
     * Turns the progress toast into a result toast with an optional action button, which then
     * closes after {@link Theme.Motion#toast} seconds.
     *
     * @param kind sets the icon and color; null for neutral
     * @param message what happened
     * @param action the text of the action button; null for none
     * @param onAction runs when the action is pressed, before closing; required when {@code action}
     *     is not null
     */
    public void finish(Callout.Kind kind, String message, String action, Runnable onAction) {
      Objects.requireNonNull(message, "message");
      if (action != null) {
        Objects.requireNonNull(onAction, "onAction");
      }
      if (!entry.closed && entry.progress) {
        entry.progress = false;
        entry.kind = kind;
        entry.message = message;
        entry.action = action;
        entry.onAction = onAction;
        entry.options = null;
      }
    }

    /**
     * Turns the progress toast into a structured result toast configured through {@code options},
     * which then closes after {@link Theme.Motion#toast} seconds. When {@code options} is null,
     * shows a plain compact toast as {@link #finish(Callout.Kind, String)}.
     *
     * @param kind sets the icon and color; null for neutral
     * @param title what happened
     * @param options structured body, custom icon or mark, and actions; null for plain
     */
    public void finish(Callout.Kind kind, String title, Options options) {
      if (options == null) {
        finish(kind, title, null, null);
        return;
      }
      Objects.requireNonNull(title, "title");
      if (!entry.closed && entry.progress) {
        entry.progress = false;
        entry.kind = kind;
        entry.message = title;
        entry.action = null;
        entry.onAction = null;
        entry.options = options.copy();
      }
    }

    /** Closes the toast immediately, removing it whether visible or waiting in the queue. */
    public void close() {
      Toasts.this.close(entry);
    }
  }

  private static final class Entry {
    final long id;
    Callout.Kind kind;
    String message;
    String action;
    Runnable onAction;
    Options options;
    boolean progress;
    double fraction;
    boolean closed;
    El shown; // the message as the last build made it, laid out since

    Entry(
        long id,
        Callout.Kind kind,
        String message,
        String action,
        Runnable onAction,
        Options options,
        boolean progress,
        double fraction) {
      this.id = id;
      this.kind = kind;
      this.message = message;
      this.action = action;
      this.onAction = onAction;
      this.options = options;
      this.progress = progress;
      this.fraction = fraction;
    }
  }

  /** Shows a neutral toast without an icon or action. */
  public void show(String message) {
    show(null, message, null, null);
  }

  /**
   * Shows a toast of the given kind without an action.
   *
   * @param kind sets the icon and color; null for neutral
   * @param message what happened
   */
  public void show(Callout.Kind kind, String message) {
    show(kind, message, null, null);
  }

  /**
   * Shows a toast of the given kind with an optional action button.
   *
   * @param kind sets the icon and color; null for neutral
   * @param message what happened
   * @param action the text of the ghost action button; null for none
   * @param onAction runs when the action is pressed, before closing; required when {@code action}
   *     is not null
   */
  public void show(Callout.Kind kind, String message, String action, Runnable onAction) {
    Objects.requireNonNull(message, "message");
    if (action != null) {
      Objects.requireNonNull(onAction, "onAction");
    }
    add(new Entry(nextId++, kind, message, action, onAction, null, false, Double.NaN));
  }

  /**
   * Shows a structured toast of the given kind with a strong wrapping title and what {@code
   * options} adds (body text, custom icon or mark, and action buttons). When {@code options} is
   * null, shows a plain compact toast as {@link #show(Callout.Kind, String)}.
   *
   * @param kind sets the icon and color; null for neutral
   * @param title what happened
   * @param options structured body, custom icon or mark, and actions; null for plain
   */
  public void show(Callout.Kind kind, String title, Options options) {
    if (options == null) {
      show(kind, title);
      return;
    }
    Objects.requireNonNull(title, "title");
    add(new Entry(nextId++, kind, title, null, null, options.copy(), false, Double.NaN));
  }

  /**
   * Shows a progress toast with an indeterminate bar that stays until {@link Handle#finish} or
   * {@link Handle#close}.
   */
  public Handle progress(String message) {
    return progress(message, Double.NaN);
  }

  /**
   * Shows a progress toast that stays until {@link Handle#finish} or {@link Handle#close}.
   *
   * @param message what is running
   * @param fraction initial progress from 0 to 1, or {@link Double#NaN} for indeterminate
   */
  public Handle progress(String message, double fraction) {
    Objects.requireNonNull(message, "message");
    Entry entry = new Entry(nextId++, null, message, null, null, null, true, fraction);
    add(entry);
    return new Handle(entry);
  }

  /** Whether no toast is currently visible or waiting in the queue. */
  public boolean isEmpty() {
    return visible.isEmpty() && queue.isEmpty();
  }

  /**
   * The overlay holding the visible toasts at the bottom center of the window, or {@code null}
   * when nothing shows. Attach to the root with {@link El#overlay}.
   */
  public El view() {
    return view(0);
  }

  /**
   * The overlay holding the visible toasts, staying clear of what lies along the bottom of the
   * window, such as a {@link StatusBar} ({@link StatusBar#height}) or a card's footer ({@link
   * Card#footerHeight}): {@code above} plus the theme's gap above the window's bottom edge, or
   * {@code null} when nothing shows.
   *
   * @param above how high, in logical pixels, what it must not cover reaches up from the bottom
   */
  public El view(float above) {
    if (visible.isEmpty()) {
      return null;
    }
    Theme theme = Theme.CURRENT.get();
    El stack = Toast.atBottom(theme, col(), above)
        .key("toasts")
        .motion(theme.motion().fade())
        .slide(0, theme.space().m())
        .gap(theme.space().m())
        .align(Style.Align.STRETCH)
        .margin(0, theme.space().xl(), 0, theme.space().xl());
    for (Entry entry : visible) {
      stack.child(item(theme, entry));
    }
    return stack;
  }

  private void add(Entry entry) {
    if (visible.size() < MAX_VISIBLE) {
      visible.add(entry);
    } else {
      queue.addLast(entry);
    }
  }

  private void close(Entry entry) {
    if (entry.closed) {
      return;
    }
    entry.closed = true;
    if (visible.remove(entry)) {
      if (!queue.isEmpty() && visible.size() < MAX_VISIBLE) {
        visible.add(queue.removeFirst());
      }
    } else {
      queue.remove(entry);
    }
  }

  private El item(Theme theme, Entry entry) {
    Runnable onClose = () -> close(entry);
    El close = Button.close(onClose).key("close-" + entry.id);
    // Close lies in a keyed row in all layouts, so that it keeps the focus as a progress toast
    // finishes into a result.
    El buttons =
        row().key("buttons").align(Style.Align.CENTER).gap(theme.space().xs()).shrink(0);
    if (!entry.progress && entry.options != null) {
      return structured(theme, entry, onClose, close, buttons);
    }
    // Whether the message ends in an ellipsis is known only after layout, so this build reads the
    // last one's; a message with a new size or place builds again in the same frame (onResize).
    // shortcut: a progress message that comes to be cut at the same size shows Close's tooltip
    // until the next build, such as the next update; a key per text would end that, but would
    // also restart the hover delay of the message's own tooltip on each update.
    boolean cut = entry.shown != null && entry.shown.text().shortened();
    El message = message(entry).onResize((width, height) -> {});
    entry.shown = message;
    // While the focus is in the toast, the whole of a cut message shows at once, in place of the
    // tooltip of Close, which would only name the button and cover the message's.
    El frame = Toast.frame(theme, row(), entry.message, onClose)
        .key("toast-" + entry.id)
        .whenFocusWithin(
            cut ? e -> Tooltip.showWholeInstead(theme, message, entry.message, close) : null);
    if (entry.progress) {
      El header = row() // a control high, beside Close
          .minSize(0, theme.size().control())
          .align(Style.Align.CENTER)
          .gap(theme.space().m())
          .child(message);
      if (!Double.isNaN(entry.fraction)) {
        Theme.TextStyle body = theme.type().body();
        header.child(El.text(Progress.percent(entry.fraction))
            .font(body.font().get())
            .fontSize(body.size())
            .fontFeatures("+tnum")
            .color(theme.text().muted())
            .shrink(0));
      }
      El bar = (Double.isNaN(entry.fraction)
              ? Progress.indeterminate()
              : Progress.bar(entry.fraction))
          .key("progress")
          .wFull();
      bar.style().minWidth = Len.px(theme.size().field());
      return frame
          .padding(
              theme.space().xs(),
              theme.space().xs(),
              theme.space().m(),
              theme.space().l())
          .gap(theme.space().m())
          .child(col().grow(1).minSize(0, 0).gap(theme.space().s()).children(header, bar))
          .child(buttons.alignSelf(Style.Align.START).child(close));
    }
    El content = row().align(Style.Align.CENTER).gap(theme.space().m()).grow(1).minSize(0, 0);
    if (entry.kind != null) {
      content.child(Icon.icon(Callout.symbol(entry.kind))
          .color(theme.callout().of(entry.kind).mark())
          .shrink(0));
    }
    content.child(message);
    if (entry.action != null) {
      buttons.child(Toast.action(entry.action, entry.onAction, onClose));
    }
    buttons.child(close);
    return frame
        .onShownFor(theme.motion().toast(), onClose)
        .pauseShownOnHover()
        .padding(
            theme.space().xs(),
            theme.space().xs(),
            theme.space().xs(),
            theme.space().l())
        .gap(theme.space().m())
        .align(Style.Align.CENTER)
        .child(content)
        .child(buttons);
  }

  private El structured(Theme theme, Entry entry, Runnable onClose, El close, El buttons) {
    entry.shown = null;
    Options options = entry.options;
    El body = col()
        .grow(1)
        .minSize(0, 0)
        .padding(theme.space().s(), 0, 0, 0)
        .gap(theme.space().xs())
        .child(label(Label.Variant.STRONG, entry.message).wrapText().minSize(0, 0));
    if (options.text != null && !options.text.isEmpty()) {
      body.child(label(Label.Variant.MUTED, options.text).wrapText().minSize(0, 0));
    }
    if (!options.actions.isEmpty()) {
      El actions = row()
          .wrap()
          .minSize(0, 0)
          .align(Style.Align.CENTER)
          .gap(theme.space().xs())
          .margin(theme.space().s(), 0, 0, 0);
      for (int i = 0; i < options.actions.size(); i++) {
        Action action = options.actions.get(i);
        El button = Toast.action(action.text(), action.onAction(), onClose)
            .key("action-" + i)
            .shrink(1);
        button.style().minWidth = Len.ZERO;
        button.style().maxWidth = Len.percent(1);
        actions.child(button);
      }
      body.child(actions);
    }
    El frame = Toast.frame(theme, row(), entry.message, onClose)
        .key("toast-" + entry.id)
        .onShownFor(theme.motion().toast(), onClose)
        .pauseShownOnHover()
        .padding(
            theme.space().m(),
            theme.space().m(),
            options.actions.isEmpty() ? theme.space().l() : theme.space().m(),
            theme.space().l())
        .gap(theme.space().m())
        .align(Style.Align.START)
        .minSize(0, 0)
        .shrink(0); // as high as its text, also where the stack is higher than the window
    frame.style().maxWidth = Len.px(theme.size().drawer());
    if (options.mark != null) {
      if (entry.kind != null) {
        frame.border(theme.size().stroke(), theme.callout().of(entry.kind).mark());
      }
      frame.child(markSlot(theme, options.mark.get()));
    } else if (options.icon != null || entry.kind != null) {
      Icon symbol = options.icon != null ? options.icon : Callout.symbol(entry.kind);
      int color = entry.kind != null
          ? theme.callout().of(entry.kind).mark()
          : theme.text().muted();
      frame.child(row()
          .h(theme.size().control())
          .align(Style.Align.CENTER)
          .shrink(0)
          .child(Icon.Picture.color(Icon.icon(symbol), color)));
    }
    return frame.child(body).child(buttons.alignSelf(Style.Align.START).child(close));
  }

  /**
   * Bounds a custom mark to a slot of {@link Theme.Sizes#controlLarge}, so that title and Close
   * stay in view: an image keeps its proportions, and anything else larger is clipped.
   */
  private static El markSlot(Theme theme, El mark) {
    float slot = theme.size().controlLarge();
    Style style = mark.style();
    style.maxWidth = tighter(style.maxWidth, slot);
    style.maxHeight = tighter(style.maxHeight, slot);
    // An image's shorter side follows the longer one through its ratio only across the main axis.
    return (style.aspectRatio < 1 ? col() : row())
        .maxSize(slot, slot)
        .minSize(0, 0)
        .center()
        .shrink(0)
        .clip()
        .child(mark);
  }

  /** The caller's limit if it is already in pixels and below {@code limit}, else the limit. */
  private static Len tighter(Len len, float limit) {
    return len.kind() == Len.Kind.PX && len.value() < limit ? len : Len.px(limit);
  }

  /**
   * The message, wrapping onto at most two lines and then ending in an ellipsis with the whole in a
   * tooltip, so that three toasts fit also in a small window.
   */
  private static El message(Entry entry) {
    return Tooltip.whenShortened(
        label(entry.message).wrapText().maxLines(2).ellipsis().grow(1).minSize(0, 0),
        entry.message);
  }
}
