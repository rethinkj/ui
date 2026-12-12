package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;
import java.util.Objects;

/** The searchable list shared by combo boxes and multi-selects. The field keeps the focus. */
final class ChoicePopup {
  static final int ROWS = 8;

  enum Mode {
    SINGLE,
    FREE,
    MULTIPLE
  }

  private final FilterList.State list = new FilterList.State();
  private Side side = Side.BOTTOM;
  private Mode mode = Mode.SINGLE;
  private boolean open;
  private int opened;

  void opens(Side side) {
    if (Objects.requireNonNull(side, "side") == Side.LEFT || side == Side.RIGHT) {
      throw new IllegalArgumentException("a list opens above or below: " + side);
    }
    this.side = side;
  }

  /** Updates the field's policy for this build and reports whether it needs the list. */
  boolean prepare(Mode mode, boolean enabled, int current) {
    if (!enabled && open) {
      close();
    }
    if (this.mode != mode && open) {
      // The app can open the list before its first build tells us which kind of field it is.
      list.typed(text(), mode != Mode.FREE);
    }
    this.mode = mode;
    list.current = current;
    return open;
  }

  boolean isOpen() {
    return open;
  }

  String text() {
    return list.text();
  }

  void open(String text) {
    opened++;
    list.reset(-1);
    type(text);
  }

  void type(String text) {
    open = true;
    list.typed(text, mode != Mode.FREE);
  }

  void close() {
    open = false;
    list.close();
  }

  void toggle() {
    if (open) {
      close();
    } else {
      open("");
    }
  }

  /** A press on a multi-select's frame returns focus to the field without losing its query. */
  void focus() {
    if (open) {
      opened++;
    } else {
      open("");
    }
  }

  Integer autofocus() {
    return opened == 0 ? null : opened;
  }

  boolean key(Key key) {
    String name = key.name();
    if (key.modifiers() == Key.ALT && (name.equals("ArrowDown") || name.equals("ArrowUp"))) {
      toggle();
      return true;
    }
    if (!open) {
      if (key.modifiers() == 0 && name.equals("ArrowDown")) {
        open("");
        list.want = FilterList.State.BEST; // an explicit Down highlights even a free suggestion
        return true;
      }
      return false;
    }
    if (name.equals("Tab") && (key.modifiers() & ~Key.SHIFT) == 0) {
      close();
      return false; // let focus move on in either direction
    }
    if (key.modifiers() != 0) {
      return false;
    }
    if (name.equals("Escape")) {
      close();
      return true;
    }
    if (FilterList.key(key, list, ROWS, this::choose)) {
      return true;
    }
    if (name.equals("Enter") || name.equals("NumpadEnter")) {
      if (mode == Mode.FREE) {
        close(); // no highlighted suggestion, so keep the text as typed
      }
      return true;
    }
    return false;
  }

  private void choose(FilterList.Entry entry) {
    if (mode != Mode.MULTIPLE) {
      close(); // cancel any search before calling the app
    }
    entry.onChoose().run();
  }

  El attach(Theme theme, El box, Object owner, String value, FilterList.Entries entries) {
    FilterList.Shown shown = FilterList.shown(list, entries);
    if (mode == Mode.FREE && shown.count() == 0) {
      return box.expanded(false);
    }
    El options =
        FilterList.list(theme, list, shown, ROWS, theme.size().control(), value, this::choose);
    El panel = Popup.side(
            theme,
            Popup.frame(theme, col())
                .key("choices")
                .padding(theme.space().s())
                .keepFocus()
                .dismissGroup(owner),
            side,
            Style.Align.STRETCH,
            // Leave room for the focus ring. The overlay's position rounds to whole pixels.
            (float) Math.ceil(Dialog.ring(theme)))
        .onDismiss(this::close)
        .child(options);
    return box.dismissGroup(owner).overlay(panel);
  }
}
