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
  private final boolean showActions;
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
    showActions =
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
      row.children(cell(c), line(theme, grid.o.columnLines));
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
    frozen(row, cell(c), grid.xs[c], grid.xs[c + 1], showLine);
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

  /** The tint behind a match of the find bar: the current one's, or the others'. */
  private static int findTint(Theme theme, boolean current) {
    return current ? theme.code().current() : theme.code().match();
  }

  private El cell(int c) {
    Column column = grid.columns.get(c);
    El box = cellBox(theme, column.align(), column.width())
        .key("cell-" + index + "-" + c)
        .role("gridcell")
        .position(c + 1, grid.columns.size());
    boolean treeCell = c == 0 && grid.o.tree != null && !append;
    Status status = append || pending || grid.o.cellStatus == null || rowStatus == Status.DELETED
        ? Status.UNCHANGED
        : grid.o.cellStatus.status(index, c);
    if (rowStatus == Status.NEW && status != Status.ERROR) {
      status = Status.UNCHANGED; // the new row's tint covers its cells; a failed one shows
    }
    String value = hasData ? column.cell().apply(index) : null;
    boolean cursorCell = selection != null && selection.row() == index && selection.column() == c;
    Search.Matches findMatches = GridFind.cellMatches(grid, loaded, append, value, cursorCell);
    boolean currentMatch = findMatches != null && cursorCell;
    boolean selected = grid.cells && selection.contains(index, c);
    boolean ring =
        grid.cells && selection.row() == index && selection.column() == c && grid.focused;
    float border = 0;
    if (grid.cells) {
      boolean cursor = selection.row() == index && selection.column() == c;
      box.selected(selected).current(cursor);
      if (selected) {
        box.fill(grid.selectionFill());
      }
    }
    if (grid.cells
        && grid.o.highlightCrosshair
        && !selected
        && selection.row() >= 0
        && selection.row() < grid.rows
        && selection.column() >= 0
        && selection.column() < grid.columns.size()
        && (selection.row() == index || selection.column() == c)
        && rowStatus == Status.UNCHANGED
        && status == Status.UNCHANGED) {
      box.fill(over(rowFill, theme.surface().hover()));
    }
    if (ring || currentMatch) {
      border = grid.g.cursorWidth();
      box.border(border, ring ? grid.g.cursor() : theme.accent().edge())
          .radius(theme.radius().small())
          .padding(0, Math.max(theme.space().s() - border, 0));
    }
    if (status == Status.CHANGED || status == Status.ERROR) {
      box.value(statusName(status));
      if (!selected && !rowSelected) { // the selection wins
        box.fill(over(rowFill, status == Status.CHANGED ? grid.g.changed() : grid.g.error()));
      }
      if (status == Status.ERROR) {
        box.invalid(true);
        // A line of the danger color inside the cell, where the cursor's or the match's would be.
        if (!ring && !currentMatch) {
          border = theme.size().stroke();
          box.border(border, theme.status().danger())
              .radius(theme.radius().small())
              .padding(0, Math.max(theme.space().s() - border, 0));
        }
      }
    }
    if (selection != null
        && selection.edit.refused != null
        && selection.edit.refusedRow == index
        && selection.edit.refusedColumn == c) {
      // A switch that was refused: the edge and the message of a refused editor.
      border = grid.g.cursorWidth();
      box.invalid(true)
          .border(border, theme.status().danger())
          .radius(theme.radius().small())
          .padding(0, Math.max(theme.space().s() - border, 0))
          .overlay(GridEdit.alert(theme, selection.edit.refused)
              .side(Side.BOTTOM, Style.Align.START, theme.space().xs()));
    }
    if (value != null
        && !grid.o.fills.isEmpty()
        && status == Status.UNCHANGED
        && rowStatus == Status.UNCHANGED) {
      GridFill fill = grid.o.fills.get(DataGrid.full(grid, c));
      if (fill != null) {
        fill.draw(
            theme, box, index, box.fill() != 0 ? box.fill() : rowFill, selected || rowSelected);
      }
    }
    float pad = theme.space().s();
    float treeBefore = 0;
    if (!treeCell && c == 0 && grid.o.indent != null && hasData) {
      int depth =
          Math.clamp(grid.o.indent.applyAsInt(index), 0, Tree.deepest(theme, column.width()));
      treeBefore = depth * theme.space().l();
      float edge = Math.max(pad - border, 0);
      box.padding(0, edge, 0, edge + treeBefore).justify(Style.Content.START);
    }
    if (treeCell) {
      Tree.Rows<?> tree = grid.o.tree;
      float rowHeight = grid.g.rowHeight() - theme.size().stroke();
      float cellWidth = Math.max(column.width() - theme.size().stroke(), 0);
      float indent = theme.space().l();
      float mark = theme.space().xl();
      int shown = Math.min(tree.depth(index), Tree.deepest(theme, cellWidth));
      float edge = Math.max(pad - border, 0);
      box.padding(0, edge, 0, edge + shown * indent).gap(pad).justify(Style.Content.START);
      if (shown > 0) {
        box.child(Tree.guides(theme, shown, edge, mark, indent, rowHeight));
      }
      if (pending) {
        box.child(el().w(mark).shrink(0));
        Tree.Children<?> children = tree.pending(index);
        if (children instanceof Tree.Children.Failed<?> failure) {
          Tree.failed(theme, box, failure, rowHeight, 0);
          if (failure.action() != null && failure.onAction() != null) {
            // The action takes its own pointer down: selecting the cell could scroll it away.
            box.children().getLast().onPointerDown((clicks, modifiers) -> {});
          }
        } else {
          Tree.loading(theme, box, (Tree.Children.Loading<?>) children, rowHeight);
        }
      } else {
        boolean leaf = tree.isLeaf(index);
        boolean open = tree.isOpen(index);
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
        box.child(handle);
        treeBefore = shown * indent + mark + pad;
      }
    }
    El view = hasData && column.view() != null ? column.view().apply(index) : null;
    CellIcon icon = view == null && hasData && column.cellIcon() != null
        ? column.cellIcon().apply(index)
        : null;
    String detail =
        view == null && hasData && column.detail() != null ? column.detail().apply(index) : null;
    if (detail != null && status != Status.CHANGED && status != Status.ERROR) {
      box.value(tip(detail)); // a change says itself there, and the detail's text alone says it
    }
    boolean alone = icon != null && icon.alone();
    boolean right = !treeCell && column.align() == Align.RIGHT;
    float actionSpace = column.actionSpace(theme);
    boolean hideActions =
        actionSpace > 0 && column.width() - treeBefore < grid.g.minColumn() + actionSpace;
    if (hideActions) {
      actionSpace = 0;
    } else if (actionSpace > 0) {
      box.style().paddingRight = Len.px(Math.max(pad - border, 0) + actionSpace);
    }
    // The room of the value and the detail after padding, actions, tree chrome and an icon.
    float room = column.width()
        - theme.size().stroke()
        - 2 * pad
        - actionSpace
        - treeBefore
        - (icon == null ? 0 : theme.size().icon() + pad);
    El valueText = null;
    boolean[] onActions = {false}; // whether the pointer is on the row's actions
    float detailWidth = 0; // the detail's with its gap, 0 where it gives way
    if (!loaded) {
      box.child(text(theme, false, Text.ELLIPSIS, theme.text().muted()));
    } else if (!append && !pending) {
      if (view != null) {
        // What the view stands for, in a dump.
        box.label(value == null ? nullText(grid, index, c) : tip(value));
        if (findMatches != null) {
          box.fill(over(box.fill() != 0 ? box.fill() : rowFill, findTint(theme, currentMatch)));
        }
        shieldControls(view, selection);
        box.child(view);
      } else {
        String shown = shown(value == null ? nullText(grid, index, c) : value);
        El more = null;
        if (detail != null) {
          more = text(theme, column.mono(), shown(detail), theme.text().muted()).shrink(0);
          float least =
              alone ? 0 : natural(text(theme, column.mono(), TextSizing.least(shown), 0)) + pad;
          // Whole beside the icon, or the value's first character and an ellipsis, or not at all.
          detailWidth = natural(more) + pad;
          if (room < detailWidth - pad + least) {
            more = null;
            detailWidth = 0;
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
        if (!alone) {
          El text;
          if (grid.o.nullBadge && value == null) {
            text = El.text(shown)
                .font(theme.badge().text().font().get())
                .fontSize(theme.badge().text().size())
                .color(theme.text().muted())
                .ellipsis()
                .minSize(0, 0);
            float pillH =
                Math.min(theme.badge().row(), grid.g.rowHeight() - theme.space().s());
            El pill = row()
                .h(pillH)
                .padding(0, theme.space().s())
                .align(Style.Align.CENTER)
                .radius(theme.radius().small())
                .fill(theme.badge().neutral().soft())
                .minSize(0, 0)
                .clip()
                .child(text);
            valueText = text;
            box.child(pill);
          } else {
            text = text(
                theme,
                column.mono(),
                shown,
                value == null || rowStatus == Status.DELETED
                    ? theme.text().muted()
                    : theme.text().primary());
            if (c == 0 && (style == RowStyle.CATEGORY || style == RowStyle.GROUP)) {
              text.font(theme.type().strong().font().get())
                  .fontSize(theme.type().strong().size());
            }
            if (findMatches != null) {
              GridFind.mark(text, findMatches, findTint(theme, currentMatch), currentMatch);
            }
            valueText = text;
            box.child(text);
          }
          if (rowStatus == Status.DELETED) { // struck through, a line as the text is wide
            float before = treeBefore + (icon == null ? 0 : theme.size().icon() + pad);
            float width = Math.min(natural(text), room - detailWidth);
            float x = right
                ? column.width() - theme.size().stroke() - pad - actionSpace - width
                : pad + before;
            box.child(
                el().absolute(x, Math.round((grid.g.rowHeight() - theme.size().stroke()) / 2))
                    .size(Math.max(width, 0), theme.size().stroke())
                    .fill(theme.text().muted()));
          }
        } else {
          // What the icon stands for, in a dump.
          box.label(value == null ? nullText(grid, index, c) : tip(value));
          if (findMatches != null) {
            box.fill(over(box.fill() != 0 ? box.fill() : rowFill, findTint(theme, currentMatch)));
          }
        }
        if (more != null && !right) {
          box.child(more);
        }
      }
      El actions =
          hideActions || column.actions() == null ? null : column.actions().apply(index);
      if (actions != null) {
        shieldControls(actions, selection);
        int actionFill = box.fill() != 0 ? box.fill() : rowFill;
        El slot = row()
            .key("actions")
            .align(Style.Align.CENTER)
            .padding(0, theme.space().xs(), 0, theme.space().s())
            .fill(actionFill)
            .opacity(showActions ? 1 : HIDDEN_ACTIONS)
            .child(actions);
        if (actionSpace > 0) {
          slot.padding(0, pad, 0, 0).w(actionSpace).clip();
        }
        // Hover looks run before the cell's tooltip look: on the actions, theirs stand alone.
        slot.whenHovered(e -> onActions[0] = true);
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
        if (!showActions) {
          hiddenActions.add(slot);
        }
        box.child(slot);
      }
    }
    if (selection != null) {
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
    String error = status == Status.ERROR && grid.o.cellError != null
        ? grid.o.cellError.message(index, c)
        : null;
    String told = icon == null ? null : icon.tooltip();
    // What is wrong first, then what the icon says, then what the column says once it is due.
    String own = lines(error, told);
    IntFunction<String> tooltips = hasData ? column.cellTooltip() : null;
    if (valueText != null || alone || own != null || tooltips != null) {
      // The icon's own tooltip, else the text an icon alone stands for, and the bounded text where
      // the column or SHOWN cuts it short, with the detail where that or the detail is cut.
      String whole = value == null ? nullText(grid, index, c) : value;
      boolean hidden = detail != null && detailWidth == 0;
      boolean clipped =
          valueText != null && whole.length() > SHOWN || detail != null && detail.length() > SHOWN;
      El shownText = valueText;
      Tooltip.whenHovered(theme, box, () -> {
        if (onActions[0]) {
          return null;
        }
        boolean shortened = shownText != null && shownText.text().shortened();
        String bounded = tip(whole);
        String named = detail == null ? bounded : bounded + " " + tip(detail);
        String cut = shortened || clipped || hidden ? named : null;
        String said = lines(own, tooltips == null ? null : tooltips.apply(index));
        return said == null ? (alone && cut == null ? bounded : cut) : lines(said, cut);
      });
    }
    return box;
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
