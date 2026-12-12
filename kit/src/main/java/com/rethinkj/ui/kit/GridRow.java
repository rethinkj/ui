package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.DataGrid.SHOWN;
import static com.rethinkj.ui.kit.DataGrid.cellBox;
import static com.rethinkj.ui.kit.DataGrid.change;
import static com.rethinkj.ui.kit.DataGrid.line;
import static com.rethinkj.ui.kit.DataGrid.natural;
import static com.rethinkj.ui.kit.DataGrid.nullText;
import static com.rethinkj.ui.kit.DataGrid.shown;
import static com.rethinkj.ui.kit.DataGrid.text;
import static com.rethinkj.ui.kit.DataGrid.tip;
import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.Text;
import com.rethinkj.ui.kit.DataGrid.Align;
import com.rethinkj.ui.kit.DataGrid.Build;
import com.rethinkj.ui.kit.DataGrid.CellIcon;
import com.rethinkj.ui.kit.DataGrid.Column;
import com.rethinkj.ui.kit.DataGrid.RowStyle;
import com.rethinkj.ui.kit.DataGrid.Selection;
import com.rethinkj.ui.kit.DataGrid.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;

/** One visible row of a data grid, including its frozen cells and editing overlay. */
final class GridRow {
  private final Build grid;
  private final Theme theme;
  private final Selection selection;
  private final int index;
  private final boolean append;
  private final boolean pending;
  private final boolean loaded;
  private final boolean hasData;
  private final boolean rowSelected;
  private final boolean actionsVisible;
  private final Status rowStatus;
  private final RowStyle style;
  private final int rowFill;
  // The row's hover fill also covers these frozen cells, lines and action slots.
  private final List<El> pinned = new ArrayList<>();
  private final List<El> hiddenActions = new ArrayList<>();

  GridRow(Build grid, int index) {
    this.grid = grid;
    this.theme = grid.theme;
    this.selection = grid.sel;
    this.index = index;
    if (selection != null && grid.o.rowKey != null) {
      selection.recordKey(index, grid.o.keyAt(grid.rowCount, index));
    }
    append = index >= grid.rowCount;
    pending = grid.pending(index);
    loaded = append || pending || grid.o.loaded == null || grid.o.loaded.test(index);
    hasData = loaded && !append && !pending;
    rowSelected = selection != null && !grid.cells && selection.isRowSelected(index);
    actionsVisible =
        selection != null && (rowSelected || grid.cells && selection.hasSelectedRow(index));
    rowStatus = append || pending || grid.o.rowStatus == null
        ? Status.UNCHANGED
        : grid.o.rowStatus.apply(index);
    style = hasData && grid.o.rowStyle != null ? grid.o.rowStyle.apply(index) : null;
    rowFill = fill();
  }

  private int fill() {
    if (rowSelected) {
      return grid.selectionFill();
    }
    int color = index % 2 == 0 ? grid.g.row() : grid.g.stripe();
    if (style == RowStyle.CATEGORY) {
      color = grid.g.header();
    } else if (style == RowStyle.GROUP) {
      color = over(color, theme.surface().hover());
    }
    if (rowStatus == Status.NEW || rowStatus == Status.DELETED) {
      color = over(color, rowStatus == Status.NEW ? grid.g.added() : grid.g.deleted());
    }
    return color;
  }

  El draw(float from, float to) {
    El row = background();
    scrollingCells(row, from, to);
    // Frozen cells cover a scrolling editor. An editor in a frozen column lies above both.
    boolean editing = selection != null && selection.edit.row == index && grid.edits;
    if (editing && selection.edit.column >= grid.frozen) {
      row.child(GridEdit.editor(grid, selection.edit.column));
    }
    if (grid.numbers > 0) {
      rowNumber(row);
    }
    for (int c = 0; c < grid.frozen; c++) {
      frozenCell(row, c);
    }
    if (editing && selection.edit.column < grid.frozen) {
      row.child(GridEdit.editor(grid, selection.edit.column));
    }
    if (rowStatus != Status.UNCHANGED) {
      row.child(
          pin(el().key("mark").w(theme.size().indicator()).fill(markColor(theme, rowStatus)), 0));
    } else if (style == RowStyle.CATEGORY) {
      row.child(pin(el().w(theme.size().indicator()).fill(theme.accent().edge()).inert(), 0));
    }
    if (!rowSelected) {
      int hovered = over(rowFill, theme.surface().hover());
      row.whenHovered(e -> {
        e.fill(hovered);
        pinned.forEach(p -> p.fill(hovered));
        showActions();
      });
      if (!hiddenActions.isEmpty()) {
        row.whenFocusWithin(e -> showActions());
      }
    }
    return row;
  }

  private void showActions() {
    hiddenActions.forEach(action -> action.opacity(1));
  }

  private El background() {
    El row = row()
        .key("row-" + index)
        .role("row")
        .fill(rowFill)
        .selected(rowSelected)
        .current(selection != null && !grid.cells && selection.row() == index)
        .border(
            0,
            0,
            theme.size().stroke(),
            0,
            style == null ? theme.border().row() : theme.border().strong());
    if (grid.o.tree != null && !append) {
      Tree.Rows<?> tree = grid.o.tree;
      row.level(tree.depth(index) + 1);
      if (tree.pending(index) instanceof Tree.Children.Failed<?>) {
        row.position(1, 1);
      } else if (!pending) {
        row.position(tree.positions[index], tree.sizes[index]);
        if (!tree.isLeaf(index)) {
          row.expanded(tree.isOpen(index));
        }
      }
    }
    if (rowStatus != Status.UNCHANGED) {
      row.value(statusName(rowStatus));
    }
    return row;
  }

  private void scrollingCells(El row, float from, float to) {
    int first = grid.columns.size();
    int last = -1;
    for (int c = grid.frozen; c < grid.columns.size(); c++) {
      if (grid.xs[c + 1] > from && grid.xs[c] < to) {
        first = Math.min(first, c);
        last = c;
      }
    }
    if (first < grid.columns.size()) {
      row.padding(0, 0, 0, grid.xs[first]);
    }
    for (int c = first; c <= last; c++) {
      row.children(new Cell(c).draw(), line(theme, grid.o.columnLines));
    }
  }

  private void rowNumber(El row) {
    String shown = append ? "*" : rowStatus == Status.NEW ? "+" : String.valueOf(index + 1);
    Theme.TextStyle mono = theme.type().mono();
    El label = El.text(shown)
        .font(mono.font().get())
        .fontSize(mono.size())
        .color(theme.text().muted())
        .shrink(0);
    El number = cellBox(theme, Align.RIGHT, grid.numbers)
        .key("number-" + index)
        .role("rowheader")
        .child(label);
    if (selection != null) {
      number.onPointerDown((clicks, modifiers) ->
          DataGrid.down(grid, index, Math.max(selection.column(), 0), true, clicks, modifiers));
      if (grid.o.menu != null) {
        Menu.State menu = grid.o.menu;
        number.onSecondaryPress((x, y) -> {
          selection.menuAt(grid, index, -1);
          menu.openAt(x, y);
        });
      }
    }
    frozen(row, number, 0, grid.numbers, grid.o.columnLines);
  }

  private void frozenCell(El row, int c) {
    boolean showLine = c == grid.frozen - 1 || grid.o.columnLines;
    frozen(row, new Cell(c).draw(), grid.xs[c], grid.xs[c + 1], showLine);
  }

  /** The cell and its line cover any content scrolled under them. */
  private void frozen(El row, El cell, float left, float right, boolean showLine) {
    if (cell.fill() == 0) {
      cell.fill(rowFill);
      pinned.add(cell);
    }
    El after = line(theme, showLine);
    if (!showLine) {
      after.fill(rowFill);
      pinned.add(after);
    }
    row.children(pin(cell, left), pin(after, right - theme.size().stroke()));
  }

  private El pin(El element, float x) {
    return DataGrid.pin(grid, element, x).h(grid.g.rowHeight() - theme.size().stroke());
  }

  private Status cellStatus(int c) {
    if (append || pending || grid.o.cellStatus == null || rowStatus == Status.DELETED) {
      return Status.UNCHANGED;
    }
    Status status = grid.o.cellStatus.status(index, c);
    // The new row's tint covers its cells. A failed one still shows.
    return rowStatus == Status.NEW && status != Status.ERROR ? Status.UNCHANGED : status;
  }

  /** A cell's decorations, content and actions share the same column, value and search result. */
  private final class Cell {
    private final int c;
    private final Column column;
    private final El box;
    private final boolean treeCell;
    private final Status status;
    private final String value;
    private final boolean cursor;
    private final Search.Matches matches;
    private boolean onActions;
    private boolean detailHidden;

    Cell(int c) {
      this.c = c;
      column = grid.columns.get(c);
      box = cellBox(theme, column.align(), column.width())
          .key("cell-" + index + "-" + c)
          .role("gridcell")
          .position(c + 1, grid.columns.size());
      treeCell = c == 0 && grid.o.tree != null && !append;
      status = cellStatus(c);
      value = hasData ? column.cell().apply(index) : null;
      cursor = selection != null && selection.row() == index && selection.column() == c;
      matches = GridFind.cellMatches(grid, loaded, append, value, cursor);
    }

    El draw() {
      float border = decorate();
      float edge = Math.max(theme.space().s() - border, 0);
      float before = indent(edge);
      El view = hasData && column.view() != null ? column.view().apply(index) : null;
      CellIcon icon = view == null && hasData && column.cellIcon() != null
          ? column.cellIcon().apply(index)
          : null;
      String detail =
          view == null && hasData && column.detail() != null ? column.detail().apply(index) : null;
      if (detail != null && status != Status.CHANGED && status != Status.ERROR) {
        box.value(tip(detail));
      }
      float reserved = column.actionSpace(theme);
      boolean hideActions = reserved > 0 && column.width() - before < grid.g.minColumn() + reserved;
      if (hideActions) {
        reserved = 0;
      } else if (reserved > 0) {
        box.style().paddingRight = Len.px(edge + reserved);
      }
      El valueText = null;
      if (!loaded) {
        box.child(text(theme, false, Text.ELLIPSIS, theme.text().muted()));
      } else if (hasData) {
        if (view == null) {
          valueText = content(icon, detail, before, reserved);
        } else {
          label();
          shieldControls(view, selection);
          box.child(view);
        }
        if (!hideActions && column.actions() != null) {
          actions(column.actions().apply(index), reserved);
        }
      }
      if (selection != null) {
        pointerHandlers();
      }
      tooltip(icon, detail, valueText);
      return box;
    }

    /** The selection wins over cell tints. The border occupies part of the padding. */
    private float decorate() {
      boolean selected = grid.cells && selection.contains(index, c);
      if (grid.cells) {
        box.selected(selected).current(cursor);
        if (selected) {
          box.fill(grid.selectionFill());
        } else if (crosshair()) {
          box.fill(over(rowFill, theme.surface().hover()));
        }
      }
      if (status == Status.CHANGED || status == Status.ERROR) {
        box.value(statusName(status));
        if (!selected && !rowSelected) {
          box.fill(over(rowFill, status == Status.CHANGED ? grid.g.changed() : grid.g.error()));
        }
        if (status == Status.ERROR) {
          box.invalid(true);
        }
      }
      float border = border();
      if (value != null
          && !grid.o.fills.isEmpty()
          && status == Status.UNCHANGED
          && rowStatus == Status.UNCHANGED) {
        GridFill fill = grid.o.fills.get(DataGrid.full(grid, c));
        if (fill != null) {
          fill.draw(theme, box, index, backgroundColor(), selected || rowSelected);
        }
      }
      return border;
    }

    private boolean crosshair() {
      return grid.o.highlightCrosshair
          && selection.row() >= 0
          && selection.row() < grid.rows
          && selection.column() >= 0
          && selection.column() < grid.columns.size()
          && (selection.row() == index || selection.column() == c)
          && rowStatus == Status.UNCHANGED
          && status == Status.UNCHANGED;
    }

    private int backgroundColor() {
      return box.fill() != 0 ? box.fill() : rowFill;
    }

    private float border() {
      if (selection != null
          && selection.edit.refused != null
          && selection.edit.refusedRow == index
          && selection.edit.refusedColumn == c) {
        box.invalid(true)
            .overlay(GridEdit.alert(theme, selection.edit.refused)
                .side(Side.BOTTOM, Style.Align.START, theme.space().xs()));
        return outline(grid.g.cursorWidth(), theme.status().danger());
      }
      if (cursor && grid.cells && grid.focused) {
        return outline(grid.g.cursorWidth(), grid.g.cursor());
      }
      if (cursor && matches != null) {
        return outline(grid.g.cursorWidth(), theme.accent().edge());
      }
      return status == Status.ERROR
          ? outline(theme.size().stroke(), theme.status().danger())
          : 0;
    }

    private float outline(float width, int color) {
      box.border(width, color)
          .radius(theme.radius().small())
          .padding(0, Math.max(theme.space().s() - width, 0));
      return width;
    }

    /** The width occupied by the indentation, guides and handle in the first column. */
    private float indent(float edge) {
      if (treeCell) {
        return tree(box, column.width(), edge);
      }
      if (c != 0 || grid.o.indent == null || !hasData) {
        return 0;
      }
      int depth =
          Math.clamp(grid.o.indent.applyAsInt(index), 0, Tree.deepest(theme, column.width()));
      float before = depth * theme.space().l();
      box.padding(0, edge, 0, edge + before).justify(Style.Content.START);
      return before;
    }

    /** A view or an icon in place of text still describes the value and shows matches. */
    private void label() {
      box.label(value == null ? nullText(grid, index, c) : tip(value));
      if (matches != null) {
        box.fill(over(backgroundColor(), matchTint()));
      }
    }

    private int matchTint() {
      return cursor ? theme.code().current() : theme.code().match();
    }

    private El content(CellIcon icon, String detail, float before, float reserved) {
      boolean alone = icon != null && icon.alone();
      boolean right = !treeCell && column.align() == Align.RIGHT;
      float pad = theme.space().s();
      float iconWidth = icon == null ? 0 : theme.size().icon() + pad;
      float room = column.width() - theme.size().stroke() - 2 * pad - reserved - before - iconWidth;
      String display = shown(value == null ? nullText(grid, index, c) : value);
      El more = null;
      float detailWidth = 0;
      if (detail != null) {
        more = text(theme, column.mono(), shown(detail), theme.text().muted()).shrink(0);
        float least =
            alone ? 0 : natural(text(theme, column.mono(), TextSizing.least(display), 0)) + pad;
        // The entire detail fits beside the icon or the start of the value, or it gives way.
        detailWidth = natural(more) + pad;
        if (room < detailWidth - pad + least) {
          more = null;
          detailWidth = 0;
          detailHidden = true;
        }
      }
      if (more != null) {
        box.gap(pad);
        if (right) {
          box.child(more);
        }
      }
      if (icon != null) {
        box.gap(pad).child(Icon.icon(icon.symbol(), icon.variant()));
      }
      El valueText = null;
      if (alone) {
        label();
      } else {
        valueText = valueText(display);
        if (rowStatus == Status.DELETED) {
          float width = Math.min(natural(valueText), room - detailWidth);
          float x = right
              ? column.width() - theme.size().stroke() - pad - reserved - width
              : pad + (before + iconWidth);
          strike(x, width);
        }
      }
      if (more != null && !right) {
        box.child(more);
      }
      return valueText;
    }

    private El valueText(String display) {
      if (grid.o.nullBadge && value == null) {
        return nullBadge(display);
      }
      El label = text(
          theme,
          column.mono(),
          display,
          value == null || rowStatus == Status.DELETED
              ? theme.text().muted()
              : theme.text().primary());
      if (c == 0 && (style == RowStyle.CATEGORY || style == RowStyle.GROUP)) {
        label
            .font(theme.type().strong().font().get())
            .fontSize(theme.type().strong().size());
      }
      if (matches != null) {
        GridFind.mark(label, matches, matchTint(), cursor);
      }
      box.child(label);
      return label;
    }

    private El nullBadge(String display) {
      El label = El.text(display)
          .font(theme.badge().text().font().get())
          .fontSize(theme.badge().text().size())
          .color(theme.text().muted())
          .ellipsis()
          .minSize(0, 0);
      box.child(row()
          .h(Math.min(theme.badge().row(), grid.g.rowHeight() - theme.space().s()))
          .padding(0, theme.space().s())
          .align(Style.Align.CENTER)
          .radius(theme.radius().small())
          .fill(theme.badge().neutral().soft())
          .minSize(0, 0)
          .clip()
          .child(label));
      return label;
    }

    private void strike(float x, float width) {
      float stroke = theme.size().stroke();
      box.child(el().absolute(x, Math.round((grid.g.rowHeight() - stroke) / 2))
          .size(Math.max(width, 0), stroke)
          .fill(theme.text().muted()));
    }

    private void actions(El actions, float reserved) {
      if (actions == null) {
        return;
      }
      shieldControls(actions, selection);
      El slot = row()
          .key("actions")
          .align(Style.Align.CENTER)
          .padding(0, theme.space().xs(), 0, theme.space().s())
          .fill(backgroundColor())
          .opacity(actionsVisible ? 1 : HIDDEN_ACTIONS)
          .child(actions);
      if (reserved > 0) {
        slot.padding(0, theme.space().s(), 0, 0).w(reserved).clip();
      }
      // Hover looks run before the cell's tooltip look: on the actions, theirs stand alone.
      slot.whenHovered(e -> onActions = true);
      if (selection != null) { // a press between the actions or on a disabled one acts on nothing
        slot.onPointerDown((clicks, modifiers) -> selection.pressedCell = false);
      }
      slot.style().position = Style.Position.ABSOLUTE;
      slot.style().right = Len.ZERO;
      slot.style().top = Len.ZERO;
      slot.style().bottom = Len.ZERO;
      if (box.fill() == 0) {
        pinned.add(slot);
      }
      if (!actionsVisible) {
        hiddenActions.add(slot);
      }
      box.child(slot);
    }

    private void pointerHandlers() {
      box.onPointerDown(
          (clicks, modifiers) -> DataGrid.down(grid, index, c, false, clicks, modifiers));
      if (grid.o.menu != null) {
        Menu.State menu = grid.o.menu;
        box.onSecondaryPress((x, y) -> {
          selection.menuAt(grid, index, c); // before onSelect, which may change the rows
          if (!selection.contains(index, c)) {
            change(grid, () -> selection.select(index, c, false));
          }
          menu.openAt(x, y);
        });
      }
    }

    private void tooltip(CellIcon icon, String detail, El valueText) {
      String error = status == Status.ERROR && grid.o.cellError != null
          ? grid.o.cellError.message(index, c)
          : null;
      String own = lines(error, icon == null ? null : icon.tooltip());
      IntFunction<String> tooltips = hasData ? column.cellTooltip() : null;
      boolean alone = icon != null && icon.alone();
      if (valueText == null && !alone && own == null && tooltips == null) {
        return;
      }
      String whole = value == null ? nullText(grid, index, c) : value;
      boolean clipped =
          valueText != null && whole.length() > SHOWN || detail != null && detail.length() > SHOWN;
      Tooltip.whenHovered(theme, box, () -> {
        if (onActions) {
          return null;
        }
        boolean shortened = valueText != null && valueText.text().shortened();
        // An error and the icon's tooltip come before the column's, read only when due.
        String said = lines(own, tooltips == null ? null : tooltips.apply(index));
        if (detailHidden || clipped || shortened) {
          String cut = detail == null ? tip(whole) : tip(whole) + " " + tip(detail);
          return lines(said, cut);
        }
        return said == null && alone ? tip(whole) : said;
      });
    }
  }

  private float tree(El box, float width, float edge) {
    Tree.Rows<?> tree = grid.o.tree;
    float pad = theme.space().s();
    float rowHeight = grid.g.rowHeight() - theme.size().stroke();
    float cellWidth = Math.max(width - theme.size().stroke(), 0);
    float indent = theme.space().l();
    float mark = theme.space().xl();
    int shown = Math.min(tree.depth(index), Tree.deepest(theme, cellWidth));
    box.padding(0, edge, 0, edge + shown * indent).gap(pad).justify(Style.Content.START);
    if (shown > 0) {
      box.child(Tree.guides(theme, shown, edge, mark, indent, rowHeight));
    }
    if (pending) {
      box.child(el().w(mark).shrink(0));
      pendingChildren(box, tree.pending(index), rowHeight);
      return 0;
    }
    box.child(handle(tree.isLeaf(index), tree.isOpen(index), rowHeight));
    return shown * indent + mark + pad;
  }

  private void pendingChildren(El box, Tree.Children<?> children, float rowHeight) {
    if (children instanceof Tree.Children.Failed<?> failure) {
      Tree.failed(theme, box, failure, rowHeight, 0);
      if (failure.action() != null && failure.onAction() != null) {
        // A press on the action must not select the cell and scroll the action away.
        box.children().getLast().onPointerDown((clicks, modifiers) -> {});
      }
    } else {
      Tree.loading(theme, box, (Tree.Children.Loading<?>) children, rowHeight);
    }
  }

  private El handle(boolean leaf, boolean open, float rowHeight) {
    Runnable toggle = leaf || grid.o.onToggle == null
        ? null
        : () -> {
          if (selection != null && selection.isEditing()) {
            return;
          }
          if (selection != null) {
            change(grid, () -> selection.select(index, 0, false));
          }
          grid.o.onToggle.toggle(index, !open);
        };
    El handle = Tree.handle(theme, leaf, open, Integer.toString(index), rowHeight, toggle);
    if (toggle != null) {
      handle.onPointerDown((clicks, modifiers) -> {
        if (selection != null) {
          selection.edit.clearRefused();
          selection.pressedCell = false;
        }
      });
    }
    return handle;
  }

  /**
   * Keeps presses on the controls inside a cell's view or actions from the cell's pointer-down
   * handler, as a press beside the cells is: pressing or double-clicking a checkbox or button acts
   * on it alone, without selecting, editing or dragging a selection.
   */
  private static void shieldControls(El el, Selection selection) {
    El.PressAtHandler own = el.onPointerDown();
    if (own != null || el.onPress() != null || el.onDrag() != null) {
      el.onPointerDown((clicks, modifiers, x, y) -> {
        if (selection != null) {
          selection.pressedCell = false;
        }
        if (own != null) {
          own.press(clicks, modifiers, x, y);
        }
      });
    }
    for (El child : el.children()) {
      shieldControls(child, selection);
    }
  }

  /** Both texts on lines of their own, or the one that is not null. */
  private static String lines(String first, String second) {
    return first == null ? second : second == null ? first : first + "\n" + second;
  }

  /** A status as a tree dump says it: {@code changed}, {@code new}, {@code deleted}, {@code error}. */
  private static String statusName(Status status) {
    return status.name().toLowerCase(Locale.ROOT);
  }

  /** The color of the mark at the start of a row in this status. */
  private static int markColor(Theme theme, Status status) {
    return switch (status) {
      case CHANGED -> theme.accent().edge();
      case NEW -> theme.status().success();
      default -> theme.status().danger();
    };
  }

  /**
   * The opacity of the actions of a row that does not show them. Not 0, which the pointer and the
   * focus pass by: as CSS's {@code opacity: 0}, they stay under the pointer and in the focus order,
   * so that the row's looks show them and their own looks and tooltips work from the first frame.
   */
  static final float HIDDEN_ACTIONS = 0.001f;
}
