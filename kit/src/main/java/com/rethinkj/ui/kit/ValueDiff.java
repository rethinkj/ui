package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Style;

/**
 * A compact, read-only change to a value, for a table cell, a form or a setting. An arrow
 * separates the old and new values. A plus or minus marks a value on its own. Null and empty
 * strings are values in their own right. The label describes the change in words and appears
 * in a tooltip when a value is cut short.
 */
public final class ValueDiff {

  private ValueDiff() {}

  /** An old and a new value, such as {@code changed("shipped", "delivered")}. */
  public static El changed(String before, String after) {
    Texts texts = Texts.CURRENT.get();
    String from = display(texts, before);
    String to = display(texts, after);
    return change(texts.changedValue(from, to))
        .children(
            value(from, Badge.Kind.DANGER, null).shrink(2),
            Icon.icon(Symbol.ARROW_RIGHT, Icon.Variant.MUTED),
            value(to, Badge.Kind.SUCCESS, null));
  }

  /** A newly present value, even if the new value is null. */
  public static El inserted(String after) {
    Texts texts = Texts.CURRENT.get();
    String to = display(texts, after);
    return change(texts.insertedValue(to)).child(value(to, Badge.Kind.SUCCESS, Symbol.ADD));
  }

  /** A value that is no longer present, even if the old value was null. */
  public static El removed(String before) {
    Texts texts = Texts.CURRENT.get();
    String from = display(texts, before);
    return change(texts.removedValue(from)).child(value(from, Badge.Kind.DANGER, Symbol.SUBTRACT));
  }

  private static String display(Texts texts, String value) {
    return value == null ? texts.nullValue() : value.isEmpty() ? texts.empty() : value;
  }

  private static El change(String description) {
    Theme theme = Theme.CURRENT.get();
    El change = row()
        .role("group")
        .label(description)
        .align(Style.Align.CENTER)
        .minSize(0, 0)
        .gap(theme.space().s())
        .clip();
    change.style().maxWidth = Len.percent(1);
    return Tooltip.whenShortened(change, description);
  }

  private static El value(String text, Badge.Kind kind, Icon icon) {
    return Badge.badge(
        DataGrid.oneLine(text), Badge.options().kind(kind).icon(icon).fit());
  }
}
