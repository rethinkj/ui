package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.kit.Theme.over;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Clipboard;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.ScrollState;
import com.rethinkj.ui.Scrollbars;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.Text;
import com.rethinkj.ui.WindowState;
import com.rethinkj.ui.text.Font;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.IntToLongFunction;
import java.util.function.ObjLongConsumer;
import java.util.regex.Pattern;

/**
 * A table of query results: a header with the column titles over rows of cells, as dense as a
 * database tool shows them, for ten rows or a million and for a dozen columns or hundreds. The app
 * owns the data and the state, and the grid shows them and tells the app what the user does:
 *
 * <pre>{@code
 * List<Column> columns = List.of(
 *     new Column("id", state.widths[0], DataType.INTEGER, row -> String.valueOf(state.ids[row]))
 *         .typeName("bigint").icon(Symbol.KEY, Icon.Variant.WARNING),
 *     new Column("name", state.widths[1], Align.LEFT, false, row -> state.names[row]));
 * dataGrid(columns, state.count, DataGrid.options()
 *         .select(state.selection)                   // a Selection the app keeps
 *         .sort(state.sort, keys -> state.sort = keys)
 *         .onResize((column, width) -> state.widths[column] = width)
 *         .rowNumbers().frozen(1)
 *         .copy(state.app.clipboard())
 *         .contextMenu(state.menu, List.of(Menu.item("Export…", state::export))))
 *     .key("results").label("Results").grow(1);
 * }</pre>
 *
 * <p>The rows are a virtual list ({@link El#rows}) whose rows hold only the cells of the columns
 * in view sideways and some more: the cell functions are called for those alone, so a frame
 * costs the same for a million rows and for hundreds of columns. The header stays in place while
 * the rows scroll up and down, and both scroll sideways together; the row numbers and the first
 * {@link Options#frozen} columns stay at the left. Hiding a column is the app's: it leaves it out
 * of the list, and reorders the list to move one.
 *
 * <p>The {@link Selection} is the app's, and the grid changes it in its handlers, as a {@link
 * Menu.State}: a cursor, an anchor and ranges of rows or cells ({@link Mode}). A press selects;
 * Shift with a press extends from the anchor; Control with a press adds or removes; moving the
 * pointer with the button held extends to the cell under it, and beyond the grid's edges scrolls
 * it, one step per movement of the pointer. A press on a row's number selects the row. While the
 * grid has the focus, the arrows move the cursor (Left and Right in {@link Mode#CELLS}), Page Up
 * and Page Down by the rows in view, Home and End to the first and last row, or in cells to the
 * first and last column, with Control to the first and last cell; Shift extends, Control+A
 * selects all, and the rows and columns follow the cursor. Control+C and Control+Insert copy the
 * selection as tab-separated text ({@link #copyText}). Enter, F2, a double press and typing edit
 * the cursor's cell in an editor the grid lays over it ({@link Options#onCommit}, {@link
 * Editing}), or ask the app to ({@link Options#onEdit}); where nothing edits it, Enter and a
 * double press open the cell's row ({@link Options#onActivate}). Pasting, clearing, NULL, new and deleted
 * rows and what changed go through the app as well, and {@link GridChanges} keeps those changes
 * until the app writes them. The header filters columns ({@link Options#filters}) and chooses,
 * moves and hides them ({@link Options#columns}). The grid is one stop for Tab.
 *
 * <p>A header cell shows the column's icon, its title, its type in muted text and the sort mark,
 * in this order at the left or the right as the column puts its text, the mark on the outer side.
 * Where the column is narrow, the type gives way first, and goes entirely before less than its
 * first character would show (with {@link Options#adaptiveHeaders}, before it would be cut
 * at all), then the title ends in an ellipsis; icon
 * and mark keep their size, and a tooltip shows title and type whole. A cell shows its icon
 * ({@link Column#cellIcon}) before its text or alone in its place.
 *
 * <p>A press on a header cell sorts by its column ({@link Options#sort}), Shift with a press adds
 * it as a further key; dragging the right edge of a header cell resizes its column, and a double
 * press on it fits the column to its header and the cells of its rows that exist, icons
 * included. A cell shows and fits by at most its first 1,024 characters on one line, with {@link
 * #LINE_BREAK} for each line break and {@link #TAB} for each tab; where it is wider than its
 * column or longer than that bound it shows that start in a tooltip while {@link #copyText} keeps
 * the whole text, and a {@link Column#detail} beside it keeps its width. {@link
 * Options#fitColumns} makes the columns as wide as their content once per result. Scrollbars ({@link
 * Theme#scrollbars}) show where the rows and columns in view are: one along the right edge of the
 * rows, below the header, and one along the bottom of the grid. They lie over the rows, and the
 * grid scrolls far enough to bring the last row and the last column out from under them: the rows
 * past the bar along the bottom, and the columns past the rows' bar, for which the header and the
 * rows have the room of that bar after the last column; the rows and columns that follow the
 * cursor stop clear of both bars too. Like a list of rows, the grid needs a height of its own or
 * room to {@link El#grow}.
 *
 * <p>With {@link Options#tree}, the grid shows hierarchical data in its first shown column using a
 * flattened {@link Tree.Rows}: each node gets {@link Tree}'s indentation, indent guides and
 * chevron mark, while the remaining columns show metrics or attributes as in any grid. Right opens
 * a closed node or moves to its first child and Left closes an open node or moves to its parent
 * (always in {@link Mode#ROWS}, and in {@link Mode#CELLS} while the cursor is in the first
 * column). Loading and failed rows from {@link Tree.Model#children} show {@link Tree}'s spinner or
 * failure row in the first cell and leave the remaining cells empty without calling column
 * functions. As in any grid, sorting is the app's: in a tree grid, sort within siblings in the
 * {@link Tree.Model}. Pass {@link Options#rowKey} with a stable per-node key so the selection
 * stays on its node when nodes above open or close.
 *
 * <p>In a tree dump the grid is {@code role=grid}, its header cells {@code role=columnheader}
 * with the title as label, the key {@code column-<index>}, their position among the columns and
 * the sort state, and the title and the type as text inside, the edges that resize them {@code
 * role=separator} with the key {@code resize-<index>}, its rows {@code role=row} with the key
 * {@code row-<index>} (and with {@link Options#tree}, {@code level}, {@code pos} among siblings
 * and {@code expanded} for non-leaf nodes, plus {@code #mark-<row>} for each chevron), and its
 * cells {@code role=gridcell} with the key {@code cell-<row>-<column>} and their column's
 * position, all counted from 0. An icon is a text
 * element labeled with its symbol's name ({@link Icon}), and a cell whose icon stands alone has
 * its text as its label: {@code el #cell-4-3 role=gridcell label="true" ...} over {@code text
 * label="checkmark" ...}. A cell with a {@link Column#detail} says it as its value, {@code
 * value="82 B"}, unless it says a change there. Selected rows ({@link Mode#ROWS}) or cells ({@link Mode#CELLS}) are {@code
 * selected}, the cursor's row or cell {@code current}; row numbers are {@code role=rowheader}
 * with the key {@code number-<row>}. An optional footer row ({@link Options#footer}) is {@code
 * role=row} with the key {@code footer} and cells {@code role=gridcell} with the key {@code
 * total-<index>} and the column's title as label. The thumbs are on the lines of the grid ({@code
 * thumb-x}) and of its rows ({@code thumb-y}, on {@code #rows}).
 */
public final class DataGrid {

  /** Operations shared by the grid's keys, context menu and {@link Commands#run}. */
  public enum Command {
    /** Copies the selected cells as tab-separated text. */
    COPY,
    /** Copies them with the column titles on the first line. */
    COPY_WITH_HEADERS,
    /** Pastes the clipboard through {@link Options#onPaste}. */
    PASTE,
    /** Selects every data row, leaving the cursor in place. */
    SELECT_ALL
  }

  /**
   * A handle for an external menu to operate one grid. Keep it in the app's state and pass it
   * to {@link Options#commands} on each build, including when the grid has no selection or
   * editing handlers. One handle belongs to one grid at a time.
   */
  public static final class Commands {
    private Build build;

    /**
     * Whether the last build allows this command: false before a build, without a selection,
     * or while a cell editor is open. Copy needs a clipboard and selected data cells; Paste
     * needs a clipboard, an onPaste handler and a cursor on a data row; Select all needs data rows.
     * Clipboard contents, copy limits and individual cells' editability are checked
     * when the command runs, as for the keys.
     */
    public boolean canRun(Command command) {
      return DataGrid.canRun(build, command);
    }

    /**
     * Runs on the app's thread, from a handler, using the last build's columns, row count and
     * options. An unavailable command does nothing. Uses the same selection notifications,
     * copy limits, loading and editing checks as the keys. This call leaves the focus where it
     * is and never commits or changes an open cell editor. Opening a menu with the pointer
     * still runs the editor's normal outside-press handler.
     */
    public void run(Command command) {
      DataGrid.run(build, command);
    }
  }

  /** Where a column puts its text. Numbers usually go right, in a {@link Column#mono} column. */
  public enum Align {
    LEFT,
    RIGHT
  }

  /** Where the cursor goes when its row disappears from a keyed grid. */
  public enum MissingRow {
    /** Follow the nearest remembered row, preferring selected rows and then the next row on ties. */
    NEAREST,
    /** Drop the cursor and missing ranges. Never select a replacement. */
    CLEAR,
    /** Prefer the next surviving row in the previous order, then the previous one. */
    NEXT,
    /** Prefer the previous surviving row in the previous order, then the next one. */
    PREVIOUS
  }

  /** Keeps the slot with the action as the app copies a column, including through GridTable. */
  private record ReservedActions(float width, IntFunction<El> content) implements IntFunction<El> {
    @Override
    public El apply(int row) {
      return content.apply(row);
    }
  }

  /** A figure above a column title. The column's icon, sort and filter stay with the title. */
  public record Header(
      String value, Integer color, LineChart.Samples samples, LineChart.SparkOptions spark) {
    public Header {
      Objects.requireNonNull(value, "value");
      if (samples != null) {
        Objects.requireNonNull(spark, "spark");
      }
    }

    /** A value in the primary text color. */
    public Header(String value) {
      this(value, null, null, null);
    }

    /** This header with the figure in the given ARGB color. */
    public Header color(int argb) {
      return new Header(value, argb, samples, spark);
    }

    /** Adds a small line beside the figure when both fit. */
    public Header sparkline(LineChart.Samples history, LineChart.SparkOptions options) {
      return new Header(value, color, Objects.requireNonNull(history, "history"), options);
    }
  }

  /** Emphasis for an ordinary data row. It keeps its cells, key and selection behavior. */
  public enum RowStyle {
    /** A heading with the grid header's tint and an accent at the leading edge. */
    CATEGORY,
    /** A group heading with a quiet tint and a rule below it. */
    GROUP,
    /** A stronger rule below an otherwise ordinary row. */
    DIVIDER
  }

  /** A pinned heading for the group in view, with an optional formatted statistic. */
  public record Group(String label, String statistic) {
    public Group {
      Objects.requireNonNull(label, "label");
    }
  }

  /** What a press and the keys select. */
  public enum Mode {
    /** Whole rows, as a list of results is read. */
    ROWS,
    /** Cells, and whole rows by their numbers, as in a spreadsheet. */
    CELLS
  }

  /**
   * A column of the grid. The constructors make one with its title and text alone; the other
   * parts come with the methods that return a changed copy, as the view builds it:
   *
   * <pre>{@code
   * new Column("id", widths[0], DataType.INTEGER, row -> String.valueOf(ids[row]))
   *     .typeName("bigint").icon(Symbol.KEY, Icon.Variant.WARNING)
   * new Column("paid", widths[1], DataType.BOOLEAN, row -> String.valueOf(paid[row]))
   *     .typeName("boolean").cellIcon(row -> paid[row] ? CHECKED : UNCHECKED)
   * }</pre>
   *
   * @param title shown in the header, also the header cell's label
   * @param width in logical pixels, the column's line included; the app keeps it and changes it
   *     when the grid reports a resize
   * @param align where the title and the cells put their text and icons
   * @param mono whether the cells use the monospaced font, as for numbers and timestamps
   * @param sortable whether a press on its header sorts by it, when the grid sorts at all
   * @param cell the text of the cell in the row with this index, or null for SQL NULL, which shows
   *     muted as {@link Options#nullShown}, {@code NULL} unless set. Called while a frame runs,
   *     for the rows that exist and the columns in view only, so it has to be cheap. It is what a
   *     copy takes, also from a cell that shows its icon alone.
   * @param icon shown in the header before the title, such as the kind of data or a key; null for
   *     none
   * @param iconVariant the color of {@code icon}
   * @param typeName shown in the header after the title in muted text, such as {@code bigint};
   *     null for none. It gives way first where the column is narrow.
   * @param cellIcon the icon of the cell in the row with this index, or null for none: called as
   *     {@code cell} is, after it and for loaded rows only. Return constants, as the icons of a
   *     column are few, so that a cell costs no allocation for its icon; null for the function
   *     means no icons at all.
   * @param type the kind of data, which chooses the editor ({@link Editing}); {@link
   *     DataType#OTHER} for a column made without one
   * @param editing whether and how its cells are edited; {@link Editing#NONE} for not at all
   * @param cells the typed part of a column of a {@link GridTable}, whose format checks the
   *     editor's text in place of the type's; null for a column of text
   * @param detail a short text in muted type beside the value of the cell in the row with this
   *     index, or null for none, such as the size of a value shown shortened or a unit: called as
   *     {@code cell} is, after it and for loaded rows only; null for the function means no details
   *     ({@link #detail(IntFunction)})
   * @param cellTooltip the tooltip of the cell in the row with this index, or null for none: called
   *     for a loaded row once the pointer has rested on its cell for the theme's delay; null for
   *     the function means no tooltips of the column's own ({@link #cellTooltip(IntFunction)})
   * @param view an element the cell shows in place of its text, icon and detail for the row with
   *     this index, or null to show them as usual: called as {@code cell} is, for loaded rows only
   *     (not for unloaded rows or the append row); null for the function means no custom views
   *     ({@link #view(IntFunction)})
   * @param actions an element (such as a row of small icon buttons) shown at the right end of the
   *     cell while its row is under the pointer, selected or holds the keyboard focus, or null for
   *     none: called for loaded rows only (not for unloaded rows or the append row); null for the
   *     function means no row actions ({@link #actions(IntFunction)})
   */
  public record Column(
      String title,
      float width,
      Align align,
      boolean mono,
      boolean sortable,
      IntFunction<String> cell,
      Icon icon,
      Icon.Variant iconVariant,
      String typeName,
      IntFunction<CellIcon> cellIcon,
      DataType type,
      Editing editing,
      GridTable.Cells<?, ?> cells,
      IntFunction<String> detail,
      IntFunction<String> cellTooltip,
      IntFunction<El> view,
      IntFunction<El> actions) {

    public Column {
      Objects.requireNonNull(iconVariant, "iconVariant");
      Objects.requireNonNull(type, "type");
      Objects.requireNonNull(editing, "editing");
    }

    /** A column without a {@link #view} or {@link #actions}. */
    public Column(
        String title,
        float width,
        Align align,
        boolean mono,
        boolean sortable,
        IntFunction<String> cell,
        Icon icon,
        Icon.Variant iconVariant,
        String typeName,
        IntFunction<CellIcon> cellIcon,
        DataType type,
        Editing editing,
        GridTable.Cells<?, ?> cells,
        IntFunction<String> detail,
        IntFunction<String> cellTooltip) {
      this(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          detail,
          cellTooltip,
          null,
          null);
    }

    /** A column without a {@link #cellTooltip}. */
    public Column(
        String title,
        float width,
        Align align,
        boolean mono,
        boolean sortable,
        IntFunction<String> cell,
        Icon icon,
        Icon.Variant iconVariant,
        String typeName,
        IntFunction<CellIcon> cellIcon,
        DataType type,
        Editing editing,
        GridTable.Cells<?, ?> cells,
        IntFunction<String> detail) {
      this(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          detail,
          null);
    }

    /** A column without a {@link #detail}. */
    public Column(
        String title,
        float width,
        Align align,
        boolean mono,
        boolean sortable,
        IntFunction<String> cell,
        Icon icon,
        Icon.Variant iconVariant,
        String typeName,
        IntFunction<CellIcon> cellIcon,
        DataType type,
        Editing editing,
        GridTable.Cells<?, ?> cells) {
      this(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          null);
    }

    /** A column of untyped text, without {@link #cells}. */
    public Column(
        String title,
        float width,
        Align align,
        boolean mono,
        boolean sortable,
        IntFunction<String> cell,
        Icon icon,
        Icon.Variant iconVariant,
        String typeName,
        IntFunction<CellIcon> cellIcon,
        DataType type,
        Editing editing) {
      this(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          null);
    }

    /** A column with icons and type, of {@link DataType#OTHER} and not editable. */
    public Column(
        String title,
        float width,
        Align align,
        boolean mono,
        boolean sortable,
        IntFunction<String> cell,
        Icon icon,
        Icon.Variant iconVariant,
        String typeName,
        IntFunction<CellIcon> cellIcon) {
      this(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          DataType.OTHER,
          Editing.NONE);
    }

    /** A column that sorts or not, without icons or type. */
    public Column(
        String title,
        float width,
        Align align,
        boolean mono,
        boolean sortable,
        IntFunction<String> cell) {
      this(title, width, align, mono, sortable, cell, null, Icon.Variant.MUTED, null, null);
    }

    /** A column that can be sorted. */
    public Column(String title, float width, Align align, boolean mono, IntFunction<String> cell) {
      this(title, width, align, mono, true, cell);
    }

    /**
     * A column of a kind of data, which gives its alignment, its font, the icon in its header and
     * its editor ({@link DataType}).
     */
    public Column(String title, float width, DataType type, IntFunction<String> cell) {
      this(
          title,
          width,
          type.align(),
          type.mono(),
          true,
          cell,
          type.symbol(),
          Icon.Variant.MUTED,
          null,
          null,
          type,
          Editing.NONE);
    }

    /**
     * This column with its text from another function, keeping its {@link #cells}: a column of a
     * {@link GridTable} through a {@link GridChanges}, {@code column.cell(changes.cell(c))}.
     */
    public Column cell(IntFunction<String> cell) {
      return new Column(
          title,
          width,
          align,
          mono,
          sortable,
          Objects.requireNonNull(cell, "cell"),
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          detail,
          cellTooltip,
          view,
          actions);
    }

    /** This column, sortable or not. */
    public Column sortable(boolean on) {
      return new Column(
          title,
          width,
          align,
          mono,
          on,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          detail,
          cellTooltip,
          view,
          actions);
    }

    /** This column with {@code icon} in muted text before the title in the header. */
    public Column icon(Icon icon) {
      return icon(icon, Icon.Variant.MUTED);
    }

    /** This column with {@code icon} before the title in the header; null for none. */
    public Column icon(Icon icon, Icon.Variant variant) {
      return new Column(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          variant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          detail,
          cellTooltip,
          view,
          actions);
    }

    /** This column with {@code name} after the title in the header; null for none. */
    public Column typeName(String name) {
      return new Column(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          name,
          cellIcon,
          type,
          editing,
          cells,
          detail,
          cellTooltip,
          view,
          actions);
    }

    /** This column with an icon in each cell for which {@code icons} gives one. */
    public Column cellIcon(IntFunction<CellIcon> icons) {
      return new Column(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          icons,
          type,
          editing,
          cells,
          detail,
          cellTooltip,
          view,
          actions);
    }

    /**
     * This column with a detail beside the value of each cell for which {@code details} gives
     * one, in muted text of the cell's font: {@code space().s()} after the value in a column
     * aligned left, before it in one aligned right, so that the value stays at the aligned edge.
     * The detail keeps its width while the value ends in an ellipsis; in a cell too narrow for the
     * detail and the value's first character with an ellipsis, it is left out entirely, and the
     * cell's tooltip names both. A copy and the editor take the value alone; a tree dump says the
     * detail as the cell's {@code value} unless the cell says a change there.
     */
    public Column detail(IntFunction<String> details) {
      return new Column(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          details,
          cellTooltip,
          view,
          actions);
    }

    /**
     * This column with a tooltip on each cell for which {@code tooltips} gives one, shown after
     * the theme's delay: the value in a second form, such as a timestamp as the database returns
     * it beside the local time the cell shows. It follows a failed cell's error and the icon's
     * tooltip and precedes the text a cut cell hides, each on a line of its own. A copy and the
     * editor take the cell's text.
     */
    public Column cellTooltip(IntFunction<String> tooltips) {
      return new Column(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          detail,
          tooltips,
          view,
          actions);
    }

    /**
     * This column with a custom element in place of its text and icon for each loaded row for
     * which {@code views} returns one (a null return shows the cell's text as usual); not called
     * for unloaded rows or the append row. {@link #cell} still supplies the text for copying,
     * sorting, filtering, tooltips, column fitting, editing and the cell's label in a tree dump.
     * A press on a control inside the view acts on that control alone: it neither selects the
     * cell, nor opens its editor, nor starts a selection drag.
     */
    public Column view(IntFunction<El> views) {
      return new Column(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          detail,
          cellTooltip,
          views,
          actions);
    }

    /**
     * This column with an element (such as a row of small icon buttons) at the right end of each
     * loaded row for which {@code actions} returns one, shown while the row is under the pointer,
     * selected or holds the keyboard focus; not called for unloaded rows or the append row. While
     * they show, they cover the end of the cell, on the row's fill.
     * Presses on controls inside the actions act on those controls without starting an edit or a
     * selection drag, and with the pointer on the actions only their own tooltips show, not the
     * cell's.
     */
    public Column actions(IntFunction<El> actions) {
      return new Column(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          detail,
          cellTooltip,
          view,
          actions);
    }

    /**
     * As {@link #actions(IntFunction)}, reserving {@code width} logical pixels for the controls
     * even on rows with no actions. The grid adds the gap and includes it and the controls in
     * column fitting. Wider controls are clipped to their slot. The controls give way if the
     * value would have less than the theme's minimum column width after indentation.
     */
    public Column actions(float width, IntFunction<El> actions) {
      if (!(width > 0 && Float.isFinite(width))) {
        throw new IllegalArgumentException("action width must be finite and positive");
      }
      return actions(new ReservedActions(width, Objects.requireNonNull(actions, "actions")));
    }

    private float actionSpace(Theme theme) {
      return actions instanceof ReservedActions slot
          ? slot.width + theme.space().s()
          : 0;
    }

    /** This column with its cells editable in every row, when the grid edits ({@link Options#onCommit}). */
    public Column editable() {
      return editable(row -> true);
    }

    /** This column with the cells of the rows that {@code rows} accepts editable. */
    public Column editable(IntPredicate rows) {
      return with(new Editing(
          Objects.requireNonNull(rows, "rows"),
          editing.nullable(),
          editing.choices(),
          editing.editor()));
    }

    /**
     * This column allowing NULL: Control+0 and Delete set it, an empty editor of a column that is
     * not text means it, and a column of {@link DataType#BOOLEAN} goes through NULL as its third
     * state.
     */
    public Column nullable() {
      return with(new Editing(editing.rows(), true, editing.choices(), editing.editor()));
    }

    /**
     * This column choosing its values from {@code choices}, as a {@link DataType#ENUM} does; an
     * empty choice taken in the editor is the empty text, not NULL.
     */
    public Column choices(List<String> choices) {
      return with(new Editing(editing.rows(), editing.nullable(), choices, editing.editor()));
    }

    /** This column edited by an editor of the app's in place of the one of its type. */
    public Column editor(CellEditor editor) {
      return with(new Editing(
          editing.rows(),
          editing.nullable(),
          editing.choices(),
          Objects.requireNonNull(editor, "editor")));
    }

    private Column with(Editing editing) {
      return new Column(
          title,
          width,
          align,
          mono,
          sortable,
          cell,
          icon,
          iconVariant,
          typeName,
          cellIcon,
          type,
          editing,
          cells,
          detail,
          cellTooltip,
          view,
          actions);
    }
  }

  /**
   * How the cells of a column are edited, once the grid edits ({@link Options#onCommit}). The
   * editor follows the column's {@link DataType}: text in a field over the cell, which grows up to
   * the grid's edge for a long value and opens as a larger field of several lines for one with
   * line breaks or with Alt+Enter; {@link DataType#INTEGER} and {@link DataType#DECIMAL} take
   * only what can become such a number; {@link DataType#BOOLEAN} has no editor, as Space, Enter,
   * F2 and a double press switch it in the cell; {@link DataType#ENUM}, or any column with
   * choices, a list of the choices that typing goes through; {@link DataType#DATE}, {@link
   * DataType#TIME} and {@link DataType#DATE_TIME} text in ISO 8601's form, such as {@code
   * 2026-11-13 14:30}, checked before it is handed on; every other type text.
   *
   * @param rows the rows whose cells are editable; null for none, which is not editable at all
   * @param nullable whether NULL is a value of the column
   * @param choices what an enumeration's cells choose from; empty for free input
   * @param editor the app's own editor, which replaces the one of the type; null for none
   */
  public record Editing(
      IntPredicate rows, boolean nullable, List<String> choices, CellEditor editor) {

    /** Not editable. */
    public static final Editing NONE = new Editing(null, false, List.of(), null);

    public Editing {
      choices = List.copyOf(choices);
    }
  }

  /**
   * An editor of the app's for a column's cells ({@link Column#editor}): it builds the element
   * that the grid lays over the cell, inside the editor's frame, from the value being edited, and
   * hands each new value to {@code onChange}. The grid gives the focus to the element it returns,
   * which is therefore focusable or a text field, and keeps the keys that end the editing: Enter,
   * Tab and Escape, which the element lets through.
   */
  @FunctionalInterface
  public interface CellEditor {

    /**
     * @param value what is being edited, null for NULL
     * @param onChange told each new value, null for NULL
     */
    El editor(String value, Consumer<String> onChange);
  }

  /**
   * Told the value of an edited cell, which the grid has checked for its column's type: the
   * app stores it, or refuses it with a message, which the grid shows under the editor, which
   * stays open; null accepts it.
   */
  @FunctionalInterface
  public interface Commit {

    /**
     * @param row the row, from 0; the row after the last one when the grid appends a row ({@link
     *     Options#appendRow}), which the grid has asked the app to add first
     * @param value the new value as text, null for NULL
     * @return null to accept it, else what is wrong with it
     */
    String commit(int row, int column, String value);
  }

  /** A cell and its new value, null for NULL, as pasting, clearing and Set NULL report them. */
  public record CellValue(int row, int column, String value) {}

  /** What a row or a cell holds compared with what the database has, as the app says. */
  public enum Status {
    UNCHANGED,
    /** Edited and not yet written. */
    CHANGED,
    /** Added and not yet written. */
    NEW,
    /** Marked to be deleted. */
    DELETED,
    /** Writing it failed. */
    ERROR
  }

  /**
   * A filter on a column, which the header's filter sets ({@link Options#filters}) and the app
   * applies, in SQL or with {@link #matches} to its own rows; the grid filters nothing itself.
   * Filters of the same column that keep the same are equal.
   *
   * @param column the column, as the grid counts them
   * @param spec what it keeps
   */
  public record Filter(int column, Spec spec) {

    public Filter {
      Objects.requireNonNull(spec, "spec");
    }

    /**
     * The kinds of filter, as the header's popover offers them and {@link Texts#filterKind}
     * names them; a {@link TextMatch} takes the first four.
     */
    public enum Kind {
      /** Text with the value in it, whatever the case. */
      CONTAINS,
      /** Text that begins with the value, whatever the case. */
      STARTS_WITH,
      /** The value, whatever the case. */
      EQUALS,
      /** The value exactly, case and all. */
      EXACTLY,
      /** Text in which a regular expression finds a match ({@link RegexMatch}). */
      MATCHES,
      /** A range ({@link Between}). */
      BETWEEN,
      /** One of the values ({@link OneOf}). */
      ONE_OF,
      IS_NULL,
      NOT_NULL
    }

    /** What a filter keeps: one type for each shape of filter. */
    public sealed interface Spec permits TextMatch, RegexMatch, Between, OneOf, NullCheck {}

    /**
     * Text with {@code value} in it, beginning with it or equal to it (whatever the case, or case
     * and all for {@link Kind#EXACTLY}).
     *
     * @param kind {@link Kind#CONTAINS}, {@link Kind#STARTS_WITH}, {@link Kind#EQUALS} or {@link
     *     Kind#EXACTLY}
     * @param value the text, null for empty
     */
    public record TextMatch(Kind kind, String value) implements Spec {
      /**
       * @throws IllegalArgumentException for another kind
       */
      public TextMatch {
        if (kind != Kind.CONTAINS
            && kind != Kind.STARTS_WITH
            && kind != Kind.EQUALS
            && kind != Kind.EXACTLY) {
          throw new IllegalArgumentException("Not a kind of text: " + kind);
        }
        value = value == null ? "" : value;
      }
    }

    /**
     * Text in which a regular expression finds a match, whatever the case. The expression is
     * compiled once, when this is made, and two of them are equal where their expressions are.
     */
    public static final class RegexMatch implements Spec {
      private final Pattern pattern;

      /**
       * @param expression a regular expression of {@link Pattern}
       * @throws java.util.regex.PatternSyntaxException if it is none
       */
      public RegexMatch(String expression) {
        pattern = Pattern.compile(expression, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
      }

      public String expression() {
        return pattern.pattern();
      }

      @Override
      public boolean equals(Object o) {
        return o instanceof RegexMatch other && other.expression().equals(expression());
      }

      @Override
      public int hashCode() {
        return expression().hashCode();
      }

      @Override
      public String toString() {
        return "RegexMatch[expression=" + expression() + "]";
      }
    }

    /**
     * From {@code from} to {@code to}, both included, as numbers where both are numbers.
     *
     * @param from the lower end, empty or null for none
     * @param to the upper end, empty or null for none
     */
    public record Between(String from, String to) implements Spec {
      public Between {
        from = from == null ? "" : from;
        to = to == null ? "" : to;
      }
    }

    /** One of {@code values}. */
    public record OneOf(List<String> values) implements Spec {
      public OneOf {
        values = List.copyOf(values);
      }
    }

    /** NULL, or not NULL. */
    public record NullCheck(boolean isNull) implements Spec {}

    /** Whether a cell's value, null for NULL, passes. */
    public boolean matches(String cell) {
      if (cell == null) {
        return spec instanceof NullCheck(boolean isNull) && isNull;
      }
      return switch (spec) {
        case TextMatch(Kind kind, String value) -> {
          if (kind == Kind.EXACTLY) {
            yield cell.equals(value);
          }
          String low = cell.toLowerCase(Locale.ROOT);
          String want = value.toLowerCase(Locale.ROOT);
          yield switch (kind) {
            case CONTAINS -> low.contains(want);
            case STARTS_WITH -> low.startsWith(want);
            default -> low.equals(want); // EQUALS, the only other kind left
          };
        }
        case RegexMatch regex -> regex.pattern.matcher(cell).find();
        case Between(String from, String to) ->
          (from.isBlank() || compare(cell, from) >= 0) && (to.isBlank() || compare(cell, to) <= 0);
        case OneOf(List<String> values) -> values.contains(cell);
        case NullCheck(boolean isNull) -> !isNull;
      };
    }

    /**
     * Whether a typed value passes, null for NULL, read as {@code format} writes it: a range, and
     * equality of numbers, compare values where the filter's texts are values of the format and
     * the values are {@link Comparable} ({@code 10.0} equals {@code 10}, {@code 9} is below
     * {@code 10}); equality with a text that is no such value, blank included, passes nothing;
     * text kinds and others look at the value's text, as {@link #matches(String)} does.
     */
    public <V> boolean matches(V cell, Format<V> format) {
      if (cell == null || spec instanceof NullCheck) {
        return matches(cell == null ? null : format.text(cell));
      }
      if (cell instanceof Comparable<?> && !(cell instanceof String)) { // text: whatever the case
        switch (spec) {
          case TextMatch(Kind kind, String value)
          when kind == Kind.EQUALS -> {
            // needs a value of the format: no open end here
            Format.Parsed<V> want = value.isBlank() ? null : format.parseText(value.strip());
            return want != null && want.valid() && compareValues(cell, want.value()) == 0;
          }
          case Between(String from, String to) -> {
            Format.Parsed<V> low = from.isBlank() ? null : format.parseText(from.strip());
            Format.Parsed<V> high = to.isBlank() ? null : format.parseText(to.strip());
            if ((low == null || low.valid()) && (high == null || high.valid())) {
              return (low == null || compareValues(cell, low.value()) >= 0)
                  && (high == null || compareValues(cell, high.value()) <= 0);
            }
          }
          default -> {}
        }
      }
      return matches(format.text(cell));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int compareValues(Object a, Object b) {
      return ((Comparable) a).compareTo(b);
    }

    private static int compare(String a, String b) {
      try {
        return new java.math.BigDecimal(a.strip()).compareTo(new java.math.BigDecimal(b.strip()));
      } catch (NumberFormatException _) {
        return a.strip().compareTo(b.strip()); // dates and times of ISO 8601 sort as text
      }
    }

    /**
     * What it keeps, in words, with the column's title, in the {@link Texts} where this is
     * called: {@code status in paid, shipped}.
     */
    public String describe(String title) {
      Texts texts = Texts.CURRENT.get();
      return switch (spec) {
        case TextMatch(Kind kind, String value) ->
          switch (kind) {
            case CONTAINS -> texts.contains(title, value);
            case STARTS_WITH -> texts.startsWith(title, value);
            case EXACTLY -> texts.equalsExactly(title, value);
            default -> title + " = " + value;
          };
        case RegexMatch regex -> texts.matches(title, regex.expression());
        case Between(String from, String to) ->
          to.isBlank()
              ? title + " ≥ " + from
              : from.isBlank() ? title + " ≤ " + to : title + " " + from + " – " + to;
        case OneOf(List<String> values) ->
          values.size() == 1
              ? title + " = " + values.getFirst()
              : texts.oneOf(title, String.join(", ", values));
        case NullCheck(boolean isNull) -> isNull ? texts.isNull(title) : texts.isNotNull(title);
      };
    }
  }

  /**
   * Which of the app's columns a grid shows, and in which order, which the app keeps in its
   * state and the grid changes ({@link Options#columns}): the chooser of columns hides, shows and
   * moves them, the header's context menu hides one, and dragging a header cell along the header
   * moves its column. The app gives the grid all its columns; the grid shows those of the layout,
   * and tells the app of a column by its index among all of them in every handler but the
   * selection's, whose ranges are of the columns shown.
   */
  public static final class Layout {
    final List<String> titles;
    private final int[] order; // the app's columns in the order shown, hidden ones included
    private final BitSet hidden = new BitSet();
    final Popover.State chooser = new Popover.State();
    int from = -1; // where the chooser hangs: -1 on the app's button, else on that header cell
    final CheckList.State choices = new CheckList.State();

    /** All the app's columns, by their titles, shown in their order. */
    public Layout(List<String> titles) {
      this.titles = List.copyOf(titles);
      this.order = new int[titles.size()];
      reset();
    }

    /** The columns shown, of all the app's, in the order shown. */
    public <T> List<T> shown(List<T> all) {
      if (all.size() != order.length) {
        throw new IllegalArgumentException(
            "The layout has " + order.length + " columns, the grid " + all.size());
      }
      List<T> shown = new ArrayList<>();
      for (int c : order) {
        if (!hidden.get(c)) {
          shown.add(all.get(c));
        }
      }
      return shown;
    }

    /** The indexes among all columns of those shown, in the order shown. */
    public int[] shownColumns() {
      return java.util.Arrays.stream(order).filter(c -> !hidden.get(c)).toArray();
    }

    public boolean isHidden(int column) {
      return hidden.get(column);
    }

    /** How many columns are shown. */
    public int shownCount() {
      return order.length - hidden.cardinality();
    }

    /**
     * Where {@code column} is among those shown ({@code full}, in the order shown), or, while it
     * is hidden, the shown column after it in the order, else the one before it; -1 for none.
     */
    int shownNear(int column, int[] full) {
      int place = 0;
      while (place < order.length && order[place] != column) {
        place++;
      }
      for (int step : new int[] {1, -1}) {
        for (int p = place; p >= 0 && p < order.length; p += step) {
          for (int i = 0; i < full.length; i++) {
            if (full[i] == order[p]) {
              return i;
            }
          }
        }
      }
      return -1;
    }

    /** Hides a column, unless it is the last one shown. */
    public void hide(int column) {
      if (shownCount() > 1) {
        hidden.set(column);
      }
    }

    public void show(int column) {
      hidden.clear(column);
    }

    /** Applies the chooser's selection, keeping the column order. */
    void showOnly(Set<Integer> shown) {
      if (!shown.isEmpty()) {
        hidden.set(0, order.length);
        shown.forEach(hidden::clear);
      }
    }

    /** Shows every column, in the order they have. */
    public void showAll() {
      hidden.clear();
    }

    /** Shows every column in the app's order. */
    public void reset() {
      hidden.clear();
      for (int c = 0; c < order.length; c++) {
        order[c] = c;
      }
    }

    /** Moves a column to just before another, or to the end with -1. */
    public void moveBefore(int column, int before) {
      if (column == before) {
        return;
      }
      List<Integer> list = new ArrayList<>();
      for (int c : order) {
        if (c != column) {
          list.add(c);
        }
      }
      int at = before < 0 ? list.size() : list.indexOf(before);
      list.add(at < 0 ? list.size() : at, column);
      for (int i = 0; i < order.length; i++) {
        order[i] = list.get(i);
      }
    }

    /** Moves a column one place up or down the order, past hidden ones too. */
    void step(int column, int by) {
      int at = 0;
      while (order[at] != column) {
        at++;
      }
      int to = at + by;
      if (to >= 0 && to < order.length) {
        order[at] = order[to];
        order[to] = column;
      }
    }

    /** The order of all columns, hidden ones included. */
    public List<Integer> order() {
      return java.util.Arrays.stream(order).boxed().toList();
    }

    /** Opens or closes the chooser of columns on the button of {@link DataGrid#columnsButton}. */
    public void toggleChooser() {
      if (chooser.isOpen() && from < 0) {
        chooser.close();
      } else {
        from = -1;
        choices.clear();
        chooser.open();
      }
    }
  }

  /** Told a cell, says its {@link Status}. */
  @FunctionalInterface
  public interface CellStatus {
    Status status(int row, int column);
  }

  /** Told a cell, says what is wrong with it, or null for nothing. */
  @FunctionalInterface
  public interface CellMessage {
    String message(int row, int column);
  }

  /**
   * The icon of a cell: before its text, or alone in its place, in one of {@link Icon}'s colors,
   * with a tooltip of its own if it needs one. It stands where the column puts its text, at the
   * left or the right, and keeps its size where the text gives way. A cell whose icon stands alone
   * keeps its text as its label, which a tree dump shows ({@code label="true"}), its tooltip when
   * it has none of its own, and what a copy takes.
   *
   * <p>The colors stand out 3:1 from the rows, the stripes and the selection in the default
   * themes, except {@link Icon.Variant#DISABLED}, which looks unavailable on purpose.
   *
   * @param symbol what it shows
   * @param variant its color
   * @param alone whether it stands in place of the text
   * @param tooltip shown after the theme's delay with the pointer on the cell, before the text if
   *     that is cut short; null for none
   */
  public record CellIcon(Icon symbol, Icon.Variant variant, boolean alone, String tooltip) {

    public CellIcon {
      Objects.requireNonNull(symbol, "symbol");
      Objects.requireNonNull(variant, "variant");
    }

    /** The icon before the text, such as a colored mark before a status or a link before a key. */
    public static CellIcon before(Icon symbol, Icon.Variant variant) {
      return new CellIcon(symbol, variant, false, null);
    }

    /** The icon in place of the text, such as a check for {@code true}. */
    public static CellIcon instead(Icon symbol, Icon.Variant variant) {
      return new CellIcon(symbol, variant, true, null);
    }

    /** This icon with a tooltip. */
    public CellIcon tooltip(String text) {
      return new CellIcon(symbol, variant, alone, text);
    }
  }

  /**
   * The common kinds of data in a database, each with the icon of its column's header, the
   * alignment and whether the cells use the monospaced font. An app maps the types its driver
   * reports to these once, and makes its columns with {@link Column#Column(String, float,
   * DataType, IntFunction)}; the type's own name goes after the title ({@link Column#typeName}).
   */
  public enum DataType {
    INTEGER(Symbol.NUMBER_SYMBOL, Align.RIGHT, true),
    DECIMAL(Symbol.CALCULATOR, Align.RIGHT, true),
    TEXT(Symbol.TEXT_CASE_TITLE, Align.LEFT, false),
    BOOLEAN(Symbol.CHECKBOX_CHECKED, Align.LEFT, false),
    DATE(Symbol.CALENDAR_LTR, Align.LEFT, true),
    TIME(Symbol.CLOCK, Align.LEFT, true),
    /** A date with a time, with or without its time zone. */
    DATE_TIME(Symbol.CALENDAR_CLOCK, Align.LEFT, true),
    INTERVAL(Symbol.TIMER, Align.LEFT, true),
    UUID(Symbol.FINGERPRINT, Align.LEFT, true),
    /** JSON, and other documents of structured text such as XML. */
    JSON(Symbol.BRACES, Align.LEFT, true),
    /** Bytes, as a {@code bytea} or a {@code BLOB}. */
    BINARY(Symbol.DOCUMENT_DATA, Align.LEFT, true),
    ARRAY(Symbol.TEXT_BULLET_LIST_LTR, Align.LEFT, false),
    /** A value from a fixed set, such as a status. */
    ENUM(Symbol.TAG, Align.LEFT, false),
    /** Geometry and geography. */
    GEOMETRY(Symbol.LOCATION, Align.LEFT, true),
    /** Anything else: no icon. */
    OTHER(null, Align.LEFT, false);

    private final Symbol symbol;
    private final Align align;
    private final boolean mono;

    DataType(Symbol symbol, Align align, boolean mono) {
      this.symbol = symbol;
      this.align = align;
      this.mono = mono;
    }

    /** The icon of the column's header; null for {@link #OTHER}. */
    public Symbol symbol() {
      return symbol;
    }

    public Align align() {
      return align;
    }

    public boolean mono() {
      return mono;
    }
  }

  /** A column the rows are sorted by, and the direction; the first key sorts first. */
  public record SortKey(int column, boolean descending) {}

  /** Told the new width of a column while the user drags its edge or fits it. */
  @FunctionalInterface
  public interface Resize {
    void resize(int column, float width);
  }

  /** Told a cell: its row and its column, from 0. */
  @FunctionalInterface
  public interface CellHandler {
    void accept(int row, int column);
  }

  /** Told the cell a context menu opened on, gives the app's items for it. */
  @FunctionalInterface
  public interface CellMenu {
    List<Menu.Item> items(int row, int column);
  }

  /**
   * A rectangle of selected cells, its rows and columns from 0 and both ends included; one of
   * whole rows reaches {@link #ALL} columns, whatever the columns are.
   */
  public record Range(int top, int left, int bottom, int right) {

    /** The {@link #right} of a range of whole rows. */
    public static final int ALL = Integer.MAX_VALUE;

    public Range {
      if (top < 0 || left < 0 || bottom < top || right < left) {
        throw new IllegalArgumentException(
            "A range has 0 <= top <= bottom and 0 <= left <= right, was " + top + "," + left
                + " to " + bottom + "," + right);
      }
    }

    /** Whether this range holds whole rows. */
    public boolean wholeRows() {
      return left == 0 && right == ALL;
    }

    public boolean contains(int row, int column) {
      return row >= top && row <= bottom && column >= left && column <= right;
    }
  }

  /**
   * A copy the grid leaves to the app: more cells than {@link Options#copyLimit}, or rows that
   * are not loaded. The app may build the text with {@link #copyText}, on a thread of its own, or
   * fetch it from the database.
   *
   * @param ranges the selection
   * @param headers whether the titles come first
   * @param cells the number of cells, the columns between the selected ones included
   */
  public record Copy(List<Range> ranges, boolean headers, long cells) {}

  /** The aggregate function named in a footer cell ({@link Total}). */
  public enum Aggregate {
    COUNT,
    SUM,
    AVERAGE,
    MINIMUM,
    MAXIMUM
  }

  /**
   * The content of one cell in a grid's footer row ({@link Options#footer}): an optional aggregate
   * label and the formatted value. The grid computes nothing itself.
   *
   * @param function names the aggregate before the value in muted upper-case text; null for no
   *     label
   * @param value the text shown in the column's alignment and font; null or empty for none
   */
  public record Total(Aggregate function, String value) {}

  /**
   * Statistics over the numeric values found in a grid's selection ({@link #summary}): {@code
   * count} is the number of numeric cells parsed; the others are null when {@code count} is 0.
   */
  public record Summary(
      long count, BigDecimal sum, BigDecimal average, BigDecimal minimum, BigDecimal maximum) {}

  /**
   * What is selected in a grid, which the app keeps in its state and the grid changes in its
   * handlers: the cursor, the cell that the keys move and editing starts at; the anchor, where
   * Shift extends from; and ranges, which a million selected rows make one of. In {@link
   * Mode#ROWS} every range holds whole rows. The methods change it as the grid's input does, so
   * that an app can select from its own handlers too.
   *
   * <p>Where the grid knows its rows' keys ({@link Options#rowKey} or {@link Options#changes}), it
   * follows the rows it is on when the app sorts, filters, inserts or removes rows between two
   * builds, up to {@link #FOLLOWED_ROWS} selected rows, without scrolling back to the cursor, and
   * anchors the rows' scroll position to the first row in view; without keys it stays on its
   * places.
   *
   * <p>It also keeps where the grid is scrolled to ({@link ScrollState}), so that a grid built
   * with it comes back to the same rows and columns after it was out of the tree, as the grid of
   * a tab that is not active, or in another window, as a tab torn off. One selection belongs to
   * one grid at a time.
   */
  public static final class Selection {
    final ScrollState rowsScroll = new ScrollState(); // the rows, up and down
    final ScrollState gridScroll = new ScrollState(); // header and rows, sideways
    int scrollRow = -1; // the row that scrollToRow puts at the top at the next build, -1 for none
    // The cursor's row when scrollToRow scrolled away from it: until the cursor moves on, the
    // rows keep no row in view, so that the next row it moves to shows.
    int heldRow = -1;
    int heldColumn = -1; // and its column, where following moved rows held it; -1 for any
    boolean holding;
    int revealed = -1; // the row the last build told the rows to keep in view, -1 for none
    boolean revealing; // the last build told them another one, which layout scrolls to
    // The rows of the last grid built with it and of the one before, which tell what is in view
    // until the last is laid out.
    El rows;
    El rowsBefore;
    private final Mode mode;
    private int row = -1;
    private int column = -1;
    private int anchorRow = -1;
    private int anchorColumn = -1;
    private final List<Range> ranges = new ArrayList<>();
    // What the grid scrolls into view: a count of the moves to show, and whether the last one
    // resized the column edgeColumn, whose edge shows, rather than moved the cursor.
    int moves;
    int edgeColumn = -1;
    boolean start; // the keys put the cursor on a frozen column: the rest scrolls to its start
    static final long APPEND = Long.MIN_VALUE; // the key of the row to append
    static final long PENDING = Long.MIN_VALUE + 1; // a loading or failed tree row, never followed
    final GridEdit.State edit = new GridEdit.State();
    final GridFilter.State filter = new GridFilter.State();
    final Popover.State headerInfo = new Popover.State();
    final GridColumns.State columns = new GridColumns.State();
    // The cell a context menu opened on by a press, and its row's key; -1 for the cursor's.
    int menuRow = -1;
    int menuColumn = -1;
    long menuKey;
    int menuAfterCopy; // index after the cell-specific section on the last build
    boolean pressedCell; // the last press on the rows was on a cell or a row number: drags select
    // With rows told apart by keys (Options.rowKey, Options.changes): the rows the selection was
    // on when the last build began, their places and keys, so that it follows them when the app
    // moves its rows. 0 is the cursor's, 1 the anchor's, 2 and 3 the rows around the cursor, then
    // the rows of range i from keptFrom[i]: all of them, or with more than FOLLOWED_ROWS the ends
    // and SAMPLES rows between, which only tell that the rows moved. -1 for no row.
    private List<Object> keptAt; // the selection they were taken of, null to take them anew
    private int[] keptRows = {};
    private long[] keptKeys = {};
    private int[] keptFrom = {};
    private boolean keptAll;
    // Set when follow moved the selection and cleared when onSelect runs (or the selection is
    // replaced), so a build between two inputs of one frame still notifies on the frame's last.
    boolean followed;
    int follows;
    // Keys of rows built (plus the first row in view at keep) that are still on them, and the row
    // count they hold for, so follow anchors the scroll offset and finds the next surviving row,
    // also after a build that laid out no rows.
    private final java.util.TreeMap<Integer, Long> builtKeys = new java.util.TreeMap<>();
    private int builtRows;

    /**
     * The most selected rows that follow their rows by key when the app sorts, filters, inserts
     * or removes rows of a grid with {@link Options#rowKey} or {@link Options#changes}; a
     * larger selection collapses to the cursor on detected movement, or clears with
     * {@link MissingRow#CLEAR}, so that a million selected rows stay one range.
     */
    public static final int FOLLOWED_ROWS = 10_000;

    private static final int SAMPLES = 64;

    public Selection(Mode mode) {
      this.mode = Objects.requireNonNull(mode, "mode");
    }

    public Mode mode() {
      return mode;
    }

    /** The cursor's row, -1 for none. */
    public int row() {
      return row;
    }

    /** The cursor's column, -1 for none; in {@link Mode#ROWS} the column last pressed. */
    public int column() {
      return column;
    }

    public int anchorRow() {
      return anchorRow;
    }

    public int anchorColumn() {
      return anchorColumn;
    }

    /** The ranges, in the order they were selected, which may overlap. */
    public List<Range> ranges() {
      return List.copyOf(ranges);
    }

    public boolean isEmpty() {
      return ranges.isEmpty();
    }

    public boolean contains(int row, int column) {
      for (Range range : ranges) {
        if (range.contains(row, column)) {
          return true;
        }
      }
      return false;
    }

    /** Whether a range of whole rows holds this row. */
    public boolean isRowSelected(int row) {
      for (Range range : ranges) {
        if (range.wholeRows() && row >= range.top() && row <= range.bottom()) {
          return true;
        }
      }
      return false;
    }

    /** Whether any selected range covers this row. */
    boolean hasSelectedRow(int row) {
      for (Range range : ranges) {
        if (row >= range.top() && row <= range.bottom()) {
          return true;
        }
      }
      return false;
    }

    /** The number of rows with a selected cell, without counting a row twice. */
    public long rowCount() {
      long count = 0;
      for (int[] span : rowSpans(ranges)) {
        count += span[1] - span[0] + 1L;
      }
      return count;
    }

    public void clear() {
      keptAt = null; // the app's word wins over following the rows, also where nothing changes
      followed = false;
      row = column = anchorRow = anchorColumn = -1;
      ranges.clear();
    }

    /** Whether an editor is open over a cell ({@link Options#onCommit}). */
    public boolean isEditing() {
      return edit.row >= 0;
    }

    /** The row of the cell being edited, -1 for none. */
    public int editingRow() {
      return edit.row;
    }

    /** The column of the cell being edited, -1 for none. */
    public int editingColumn() {
      return edit.column;
    }

    /** What the open editor holds, null for NULL or when none is open. */
    public String draft() {
      return edit.draft;
    }

    /**
     * Hands the open editor's value on as a press outside it does, through {@link
     * Options#onCommit}, and closes it: what an app calls before it saves, runs or closes, so
     * that what was typed is not lost. A value that the column's type or the app refuses keeps
     * the editor open, {@code invalid}, with the message below it, as after a press outside; a
     * list of choices closes without a change, as a press outside leaves it.
     *
     * @return whether no editor is open any more: true without one or when the value was taken,
     *     false when it was refused, and the app should not go on with what it was about to do
     */
    public boolean commitEdit() {
      if (!isEditing()) {
        return true;
      }
      if (edit.handOn == null) {
        return false; // no grid built with it edits: nothing can take the value
      }
      edit.handOn.run();
      return !isEditing();
    }

    /**
     * Closes the editor without handing on what it holds, as Escape does: also what an app calls
     * when it reorders or replaces the rows of a grid that edits through {@link
     * Options#onCommit(Commit)} while an editor is open, as its row would then be another.
     */
    public void cancelEdit() {
      edit.cancel();
    }

    /**
     * Clears the selection and puts the grid back at its first row and column at the next build,
     * as for a new result.
     */
    public void reset() {
      clear();
      scrollRow = -1;
      holding = false;
      heldRow = heldColumn = -1;
      keptAt = null;
      builtKeys.clear();
      builtRows = 0;
      rowsScroll.scrollTo(0, 0);
      gridScroll.scrollTo(0, 0);
    }

    /**
     * Scrolls the rows at the next build so that this row is at their top, or as far as the end
     * of the rows allows, as buttons that page through a long result do; the selection and the
     * scrolling sideways stay as they are. It wins over the cursor's row, also where the cursor
     * moved in the same handler, whose column still shows sideways as always. Later builds do not
     * scroll back to the cursor; once it moves to another row, the grid shows that row.
     *
     * @param row the row, from 0; one beyond the last scrolls to the end
     * @throws IllegalArgumentException if {@code row} is negative
     */
    public void scrollToRow(int row) {
      if (row < 0) {
        throw new IllegalArgumentException("row must be 0 or more, was " + row);
      }
      scrollRow = row;
    }

    /**
     * The first row wholly in view in the grid built with it, as the last frame showed it, or as
     * the view's build scrolled it, for a status line built after the grid: with {@link
     * #lastRowInView} what it shows as "Rows 201–223", and where a button that goes a page back or
     * on scrolls ({@link #scrollToRow}). A row partly under the bar along the bottom is not whole.
     * Reading it builds nothing: a view shows the rows in view as of its build, and {@link
     * Options#onRowsInView} builds it again when they change.
     *
     * @return the row, from 0; -1 before the grid was laid out, without rows, or where no row
     *     fits whole
     */
    public int firstRowInView() {
      return inView()[0];
    }

    /**
     * The last row wholly in view in the grid built with it, as {@link #firstRowInView} tells; see
     * {@link #firstRowInView}. The row a grid appends ({@link Options#appendRow}) counts as
     * one beyond the app's last.
     *
     * @return the row, from 0; -1 before the grid was laid out, without rows, or where no row
     *     fits whole
     */
    public int lastRowInView() {
      return inView()[1];
    }

    /**
     * The first and the last row wholly in view, or -1 and -1 for none: at the offset the rows
     * have, or that the build of the view gave them before layout, as high and covered by a bar
     * along their bottom as the rows of the last frame.
     */
    private int[] inView() {
      int[] none = {-1, -1};
      El placed = rows != null && rows.isPlaced() ? rows : rowsBefore;
      if (rows == null || placed == null || !placed.isPlaced() || rows.rowCount() == 0) {
        return none;
      }
      double high = rows.rowHeight();
      double view = placed.height() - placed.coverY();
      double limit = Math.max(0, rows.rowCount() * high + placed.coverY() - placed.height());
      double top = rows == placed ? rows.scrollY() : Math.clamp(rowsScroll.y(), 0, limit);
      if (rows != placed && revealing && revealed < rows.rowCount()) {
        double above = revealed * high - top; // as layout will show the row, nearest first
        double below = above + high - view;
        top = Math.clamp(
            top + (above < 0 ? above : below > 0 ? Math.min(below, above) : 0), 0, limit);
      }
      long first = (long) Math.ceil(top / high);
      long last = Math.min((long) Math.floor((top + view) / high) - 1, rows.rowCount() - 1L);
      return last < first ? none : new int[] {(int) first, (int) last};
    }

    /** Selects this cell alone, or its row in {@link Mode#ROWS}, with cursor and anchor on it. */
    public void select(int row, int column) {
      keptAt = null;
      followed = false;
      select(row, column, false);
    }

    /** Moves the cursor here and replaces the last range by the one from the anchor to it. */
    public void extend(int row, int column) {
      keptAt = null;
      followed = false;
      extend(row, column, !ranges.isEmpty() && ranges.getLast().wholeRows());
    }

    /** Adds this cell, or row, with cursor and anchor on it; removes it where it is selected. */
    public void toggle(int row, int column) {
      keptAt = null;
      followed = false;
      toggle(row, column, false);
    }

    /** Selects every row, with the anchor at the first cell; the cursor stays. */
    public void selectAll(int rowCount) {
      keptAt = null;
      followed = false;
      ranges.clear();
      if (rowCount > 0) {
        ranges.add(new Range(0, 0, rowCount - 1, Range.ALL));
        anchorRow = 0;
        anchorColumn = 0;
      }
    }

    void select(int row, int column, boolean rows) {
      this.row = anchorRow = row;
      this.column = anchorColumn = column;
      ranges.clear();
      ranges.add(range(row, column, row, column, rows));
    }

    void extend(int row, int column, boolean rows) {
      if (ranges.isEmpty() || anchorRow < 0) {
        select(row, column, rows);
        return;
      }
      this.row = row;
      this.column = column;
      ranges.set(ranges.size() - 1, range(anchorRow, anchorColumn, row, column, rows));
    }

    void toggle(int row, int column, boolean rows) {
      boolean whole = rows || mode == Mode.ROWS;
      boolean on = whole ? isRowSelected(row) : contains(row, column);
      this.row = anchorRow = row;
      this.column = anchorColumn = column;
      if (!on) {
        ranges.add(range(row, column, row, column, rows));
        return;
      }
      List<Range> left = new ArrayList<>();
      for (Range r : ranges) {
        boolean hit = whole ? row >= r.top() && row <= r.bottom() : r.contains(row, column);
        if (!hit) {
          left.add(r);
          continue;
        }
        if (r.top() < row) {
          left.add(new Range(r.top(), r.left(), row - 1, r.right()));
        }
        if (!whole && r.left() < column) {
          left.add(new Range(row, r.left(), row, column - 1));
        }
        if (!whole && r.right() > column) {
          left.add(new Range(row, column + 1, row, r.right()));
        }
        if (r.bottom() > row) {
          left.add(new Range(row + 1, r.left(), r.bottom(), r.right()));
        }
      }
      ranges.clear();
      ranges.addAll(left);
    }

    private Range range(int row1, int column1, int row2, int column2, boolean rows) {
      boolean whole = rows || mode == Mode.ROWS;
      return new Range(
          Math.min(row1, row2),
          whole ? 0 : Math.min(column1, column2),
          Math.max(row1, row2),
          whole ? Range.ALL : Math.max(column1, column2));
    }

    /**
     * Carries what holds columns shown, cursor, anchor, ranges, the editor and the popovers, over
     * to the same columns of the app's where the columns shown have changed, as when a layout hid
     * or moved one ({@link Options#columns}). What was on a column that is no longer shown goes:
     * the cursor, the anchor, a range's part, an editor without handing anything on. This is the
     * one place that tells the editor, the filter's popover and the header of the change, each in
     * its {@code onColumnsChanged}.
     *
     * @param layout the app's column of each one shown now, null without a layout
     * @param all the number of the app's columns, which a build without a layout shows in order
     */
    void showing(int[] layout, int all) {
      int[] before = columns.shown;
      columns.shown = layout;
      if (before == layout) {
        return;
      }
      int[] order = java.util.stream.IntStream.range(0, all).toArray();
      int[] was = before == null ? order : before; // no layout shows all columns in their order
      int[] full = layout == null ? order : layout;
      if (java.util.Arrays.equals(was, full)) {
        return;
      }
      java.util.Map<Integer, Integer> now = new java.util.HashMap<>();
      for (int i = 0; i < full.length; i++) {
        now.put(full[i], i);
      }
      java.util.function.IntUnaryOperator to =
          c -> c < 0 || c >= was.length ? -1 : now.getOrDefault(was[c], -1);
      if (column >= 0 && to.applyAsInt(column) < 0) {
        row = column = -1;
      } else {
        column = to.applyAsInt(column);
      }
      if (anchorColumn >= 0 && to.applyAsInt(anchorColumn) < 0) {
        anchorRow = anchorColumn = -1;
      } else {
        anchorColumn = to.applyAsInt(anchorColumn);
      }
      List<Range> carried = new ArrayList<>();
      for (Range r : ranges) {
        if (r.wholeRows()) {
          carried.add(r);
          continue;
        }
        BitSet kept = new BitSet();
        for (int c = r.left(); c <= Math.min(r.right(), was.length - 1); c++) {
          if (to.applyAsInt(c) >= 0) {
            kept.set(to.applyAsInt(c));
          }
        }
        for (int c = kept.nextSetBit(0); c >= 0; c = kept.nextSetBit(c)) {
          int end = kept.nextClearBit(c);
          carried.add(new Range(r.top(), c, r.bottom(), end - 1));
          c = end;
        }
      }
      ranges.clear();
      ranges.addAll(carried);
      edgeColumn = to.applyAsInt(edgeColumn);
      menuColumn = to.applyAsInt(menuColumn);
      edit.onColumnsChanged(to);
      filter.onColumnsChanged(to);
      columns.onColumnsChanged(to);
    }

    /**
     * Before a build, where the rows have keys: anchors the rows' scroll position to the key of
     * the first row in view, and when the selection is as the last build left it but the rows it
     * was on have moved, as when the app sorted, filtered, inserted or removed rows, puts cursor,
     * anchor and ranges on the same rows without revealing the cursor; when that changes the
     * selection, the grid tells {@link Options#onSelect} after the build. A selection that changed
     * meanwhile, or that the app set, also to what it was, is taken as it is, for the rows as they
     * are now.
     *
     * @param count the app's rows
     * @param rows the rows shown, with the row to append
     * @return whether the cursor's row is gone, so that the cursor is on another row even where it
     *     kept its place
     */
    boolean follow(
        IntToLongFunction key,
        java.util.function.LongToIntFunction place,
        int count,
        int rows,
        float rowHeight,
        MissingRow missing) {
      if (key == null) {
        keptAt = null;
        builtKeys.clear();
        builtRows = 0;
        return false;
      }
      anchorScroll(key, count, rows, rowHeight);
      if (keptAt == null || !keptAt.equals(snapshot()) || !moved(key, count, rows)) {
        return false;
      }
      keptAt = null; // taken anew in keep
      int before = row;
      int n = keptRows.length;
      int[] to = places(key, place, count, rows);
      boolean whole = !ranges.isEmpty() && ranges.getLast().wholeRows();
      boolean selected = !ranges.isEmpty();
      if (rows == 0) {
        clear();
        return false;
      }
      boolean gone = row >= 0 && to[0] < 0;
      if (gone && missing == MissingRow.CLEAR) {
        column = -1;
        pressedCell = false;
      } else if (gone && missing != MissingRow.NEAREST) {
        int step = missing == MissingRow.NEXT ? 1 : -1;
        int target = neighbor(to, step, key, place, count, rows);
        if (target < 0) {
          target = neighbor(to, -step, key, place, count, rows);
        }
        to[0] = target >= 0 ? target : Math.clamp((long) row + Math.min(step, 0), 0, rows - 1);
      } else if (gone) { // to the nearest of the rows kept that is left
        int nearest = -1;
        long best = Long.MAX_VALUE;
        for (int i = 1; i < n; i++) {
          // of two as near, a selected row before a neighbor (2, 3), then the one after the cursor
          long score = Math.abs((long) keptRows[i] - row) * 4
              + (i == 2 || i == 3 ? 2 : 0)
              + (keptRows[i] > row ? 0 : 1);
          if (to[i] >= 0 && score < best) {
            best = score;
            nearest = to[i];
          }
        }
        to[0] = nearest >= 0 ? nearest : nextAfter(row, key, place, count, rows);
      }
      row = row < 0 ? -1 : to[0];
      if (anchorRow >= 0 && to[1] < 0) {
        anchorRow = row;
        anchorColumn = column;
      } else if (anchorRow >= 0) {
        anchorRow = to[1];
      }
      List<Range> carried = new ArrayList<>();
      for (int r = 0; keptAll && r < ranges.size(); r++) {
        Range range = ranges.get(r);
        int[] at = java.util.Arrays.stream(to, keptFrom[r], keptFrom[r + 1])
            .filter(p -> p >= 0)
            .sorted()
            .toArray();
        for (int i = 0; i < at.length; ) { // the runs of rows next to each other
          int j = i;
          while (j + 1 < at.length && at[j + 1] <= at[j] + 1) {
            j++;
          }
          carried.add(new Range(at[i], range.left(), at[j], range.right()));
          i = j + 1;
        }
      }
      ranges.clear();
      ranges.addAll(carried);
      if (missing == MissingRow.CLEAR && selected && carried.isEmpty()) {
        clear(); // even a deselected cursor must not become the implicit delete target
      } else if (selected && carried.isEmpty() && row >= 0) {
        select(row, column, whole); // its rows are gone, or too many to follow
      }
      if (row >= 0 && row != before) {
        holding = true; // following a moved row is not a user move and does not reveal
        heldRow = row;
        heldColumn = column;
      }
      return gone;
    }

    /**
     * Shifts the vertical scroll offset so that the row built last nearest the first row wholly in
     * view stays on its key, where rows came or went but those built kept their order, unlike
     * after a sort.
     */
    private void anchorScroll(IntToLongFunction key, int count, int rows, float rowHeight) {
      // At the top the rows stay at the top, so that rows the app adds there show.
      if (scrollRow >= 0
          || builtKeys.isEmpty()
          || rows == 0
          || rowHeight <= 0
          || rowsScroll.y() <= 0) {
        return;
      }
      int top = (int) Math.ceil(rowsScroll.y() / rowHeight); // the first row wholly in view
      int nearest = java.util.Collections.min(
          builtKeys.keySet(), java.util.Comparator.comparingInt(r -> Math.abs(r - top)));
      if (keyAt(key, count, nearest) == builtKeys.get(nearest)) {
        return; // the rows at the top did not move
      }
      java.util.Map<Long, Integer> now = new java.util.HashMap<>(); // where each is now, -1 gone
      builtKeys.values().forEach(k -> now.put(k, -1));
      now.remove(APPEND);
      now.remove(PENDING);
      for (int r = 0, left = now.size(); r < count && left > 0; r++) { // one pass over the rows
        Integer was = now.get(key.applyAsLong(r));
        if (was != null && was < 0) {
          now.put(key.applyAsLong(r), r);
          left--;
        }
      }
      int last = -1;
      int oldPlace = -1;
      int newPlace = -1;
      for (var built : builtKeys.entrySet()) {
        Integer p = now.get(built.getValue());
        if (p == null || p < 0) {
          continue;
        }
        if (p <= last) {
          return; // reordered, as by a sort: the offset stays
        }
        last = p;
        int distance = Math.abs(built.getKey() - top);
        if (oldPlace < 0 // nearest first, and of two as near the one below, in view
            || distance < Math.abs(oldPlace - top)
            || distance == Math.abs(oldPlace - top) && built.getKey() > top) {
          oldPlace = built.getKey();
          newPlace = p;
        }
      }
      if (oldPlace >= 0 && newPlace != oldPlace) {
        double nextY = Math.max(0, rowsScroll.y() + (newPlace - oldPlace) * (double) rowHeight);
        rowsScroll.scrollTo(rowsScroll.x(), nextY);
      }
    }

    /** Remembers a row's key as layout builds it, bounding the cache to rows near the viewport. */
    void recordKey(int row, long key) {
      if (key == PENDING) {
        return;
      }
      if (builtKeys.size() > 512) {
        builtKeys.keySet().removeIf(r -> Math.abs(r - row) > 256);
      }
      builtKeys.put(row, key);
    }

    /** Whether a row kept is no longer where it was. */
    private boolean moved(IntToLongFunction key, int count, int rows) {
      for (int i = 0; i < keptRows.length; i++) {
        int p = keptRows[i];
        if (p >= 0 && (p >= rows || keyAt(key, count, p) != keptKeys[i])) {
          return true;
        }
      }
      return false;
    }

    /** Where each row kept is now, -1 where it is gone. */
    private int[] places(
        IntToLongFunction key, java.util.function.LongToIntFunction place, int count, int rows) {
      int n = keptRows.length;
      int[] to = new int[n];
      java.util.Map<Long, Integer> found = new java.util.HashMap<>();
      for (int i = 0; i < n; i++) {
        to[i] = -1;
        if (keptRows[i] >= 0 && keptKeys[i] != APPEND && keptKeys[i] != PENDING) {
          found.put(keptKeys[i], -1);
        }
      }
      locate(found, key, place, count);
      for (int i = 0; i < n; i++) {
        if (keptRows[i] < 0) {
          continue;
        }
        int p =
            keptKeys[i] == APPEND ? count : keptKeys[i] == PENDING ? -1 : found.get(keptKeys[i]);
        to[i] = p >= 0 && p < rows ? p : -1;
      }
      return to;
    }

    /** The closest known survivor in one direction, including rows built around the cursor. */
    private int neighbor(
        int[] to,
        int step,
        IntToLongFunction key,
        java.util.function.LongToIntFunction place,
        int count,
        int rows) {
      int best = -1;
      int distance = Integer.MAX_VALUE;
      for (int i = 1; i < to.length; i++) {
        int delta = (keptRows[i] - row) * step;
        if (to[i] >= 0 && delta > 0 && delta < distance) {
          distance = delta;
          best = to[i];
        }
      }
      if (distance == 1) {
        return best;
      }
      var nearby = step > 0
          ? builtKeys.tailMap(row, false)
          : builtKeys.headMap(row, false).descendingMap();
      java.util.Map<Long, Integer> found = new java.util.HashMap<>();
      for (var entry : nearby.entrySet()) {
        if (Math.abs(entry.getKey() - row) >= distance) {
          break;
        }
        if (entry.getValue() != APPEND) {
          found.put(entry.getValue(), -1);
        }
      }
      locate(found, key, place, count);
      for (long k : nearby.values()) {
        int at = found.getOrDefault(k, -1);
        if (at >= 0 && at < rows) {
          return at;
        }
      }
      return best;
    }

    /**
     * When the cursor's row and every row kept with it are gone, finds the first surviving row
     * after it in the old order from the contiguous run of built rows starting at {@code row + 1}.
     * Stops at any gap because unbuilt rows are unknown; if the run reaches the old end with none
     * left, lands on the last row, otherwise keeps the old index clamped to {@code rows - 1}.
     */
    private int nextAfter(
        int row,
        IntToLongFunction key,
        java.util.function.LongToIntFunction place,
        int count,
        int rows) {
      List<Long> after = new ArrayList<>();
      int expected = row + 1;
      for (var entry : builtKeys.tailMap(row, false).entrySet()) {
        if (entry.getKey() != expected) {
          break;
        }
        after.add(entry.getValue());
        expected++;
      }
      if (!after.isEmpty()) {
        java.util.Map<Long, Integer> found = new java.util.HashMap<>();
        for (long k : after) {
          if (k != APPEND && k != PENDING) {
            found.put(k, -1);
          }
        }
        locate(found, key, place, count);
        for (long k : after) {
          int p = k == APPEND ? count : k == PENDING ? -1 : found.get(k);
          if (p >= 0 && p < rows) {
            return p;
          }
        }
      }
      return expected >= builtRows ? rows - 1 : Math.min(row, rows - 1);
    }

    /** Fills {@code found} (initialized to -1) with each key's current row, in at most one pass. */
    private static void locate(
        java.util.Map<Long, Integer> found,
        IntToLongFunction key,
        java.util.function.LongToIntFunction place,
        int count) {
      if (found.isEmpty()) {
        return;
      }
      if (found.size() <= 8) { // the app's place may take a while: a few rows by it
        found.replaceAll((k, v) -> place.applyAsInt(k));
      } else { // one pass over the rows rather than a place for each of many
        for (int r = 0, left = found.size(); r < count && left > 0; r++) {
          long k = key.applyAsLong(r);
          Integer was = found.get(k);
          if (was != null && was < 0) {
            found.put(k, r);
            left--;
          }
        }
      }
    }

    void menuAt(Build b, int row, int column) {
      menuRow = row;
      menuColumn = column;
      menuKey = b.o.rowKey == null || row < 0 ? 0 : keyAt(b.o.rowKey, b.rowCount, row);
    }

    static long keyAt(IntToLongFunction key, int count, int place) {
      return place < count ? key.applyAsLong(place) : APPEND;
    }

    /**
     * After a build's changes of the columns, where the rows have keys: remembers the key of the
     * first row in view and the keys of the rows the selection is on, unless it is as when they
     * were taken.
     */
    void keep(IntToLongFunction key, int count, int rows, float rowHeight) {
      if (key == null) {
        return;
      }
      builtKeys
          .entrySet()
          .removeIf(e -> e.getKey() >= rows || keyAt(key, count, e.getKey()) != e.getValue());
      builtRows = rows;
      if (rows > 0 && rowHeight > 0) {
        int top = scrollRow >= 0
            ? Math.min(scrollRow, rows - 1)
            : (int) Math.clamp((long) Math.floor(rowsScroll.y() / rowHeight), 0, rows - 1);
        long topKey = keyAt(key, count, top);
        if (topKey != PENDING) {
          builtKeys.put(top, topKey);
        }
      }
      List<Object> now = snapshot();
      if (now.equals(keptAt)) {
        return;
      }
      keptAt = now;
      long total = 0;
      for (Range r : ranges) {
        total += r.bottom() - (long) r.top() + 1;
      }
      keptAll = total <= FOLLOWED_ROWS;
      List<Integer> at = new ArrayList<>(List.of(
          row, anchorRow, row > 0 ? row - 1 : -1, row >= 0 && row + 1 < rows ? row + 1 : -1));
      keptFrom = new int[ranges.size() + 1];
      for (int r = 0; r < ranges.size(); r++) {
        keptFrom[r] = at.size();
        Range range = ranges.get(r);
        if (keptAll) {
          for (int p = range.top(); p <= range.bottom(); p++) {
            at.add(p);
          }
        } else {
          long span = range.bottom() - (long) range.top();
          for (int k = 0; k <= SAMPLES + 1; k++) {
            at.add((int) (range.top() + span * k / (SAMPLES + 1)));
          }
        }
      }
      keptFrom[ranges.size()] = at.size();
      keptRows = new int[at.size()];
      keptKeys = new long[at.size()];
      for (int i = 0; i < keptRows.length; i++) {
        int p = at.get(i);
        keptRows[i] = p >= 0 && p < rows ? p : -1;
        keptKeys[i] = keptRows[i] < 0 ? 0 : keyAt(key, count, p);
      }
    }

    /** What the grid's views compare to tell the app of a change only. */
    private List<Object> snapshot() {
      return List.of(row, column, anchorRow, anchorColumn, List.copyOf(ranges));
    }

    @Override
    public String toString() {
      return "Selection " + mode + " cursor " + row + "," + column + " anchor " + anchorRow + ","
          + anchorColumn + " " + ranges;
    }
  }

  /**
   * Whether the columns of a grid with {@link Options#fitColumns} are still to be fitted, which
   * the app keeps in its state with its columns' widths. A new one fits every column once, in the
   * first frame whose rows that exist are loaded; {@link #reset} fits them all again, as for a new
   * result. The widths stay the app's: the grid tells them to {@link Options#onResize}.
   */
  public static final class Fit {
    boolean pending = true;
    // The columns, by their index among all columns, that the user resized while the fit was
    // still to come, which it leaves alone; and those hidden at the fit with their widths then,
    // fitted when they are shown with the width the app had then.
    final java.util.Set<Integer> byHand = new java.util.HashSet<>();
    final java.util.Map<Integer, Float> hidden = new java.util.HashMap<>();
    // The rows that existed when the fit last looked, -1 before; their loading wakes it again.
    int first = -1;
    int last = -1;

    /** A fit still to come. */
    public Fit() {
      // the fields above start it as a fit that has not looked yet
    }

    /**
     * Fits every column again at the next build that has loaded rows, also those resized by hand,
     * as for a new result: call it where the app calls {@link Selection#reset}.
     */
    public void reset() {
      pending = true;
      byHand.clear();
      hidden.clear();
    }

    /** Whether the columns are still to be fitted for the result they show. */
    public boolean isPending() {
      return pending;
    }
  }

  /**
   * What the app keeps of a grid's find bar ({@link Options#find}): whether it is open, its
   * query and switches, and the current search's matches. Keep one per grid in the app's state.
   */
  public static final class Find {
    boolean open;
    String query = "";
    boolean matchCase;
    boolean regex;
    int opened; // counts the openings, so that each takes the focus
    boolean selectQuery; // the field selects its text once it is there
    int originRow;
    int originCol;
    String error;
    Pattern pattern;
    // What the current scan and jump belong to.
    GridFind.Scope scope;
    int[] matchRows = new int[0];
    int[] matchCols = new int[0];
    int matchCount;
    boolean more;
    boolean stopped;
    boolean complete;
    int scanRow;
    int scanCol;
    boolean slowCell; // a visible cell's scan timed out: stop marking visible cells for this query
    GridFind.Jump jump;
    long gen; // incremented on cancel/restart so stale scheduled slices do nothing
    boolean scheduled;
    El bar; // the bar of the last build, which holds the focus while one types in it
    int revealMoves = -1; // the selection's moves when find selected a match, whose column shows
    GridFind.Skips skips = new GridFind.Skips(); // the rows the scan left out as not loaded
    boolean recheck; // a build saw one of them loaded: a pass scans those that are
    GridFind.Skips kept; // during that pass, the rows it found still not loaded
    int recheckRun; // during that pass, the index of the run in skips it is at
    int recheckRow; // and the next cell it checks
    int recheckCol;
    int[] told =
        new int[2 * GridFind.TOLD]; // the rows onRows told, newest first, first and past last
    int tolds; // the ranges in told
    // The last build and its elements, for handlers and public methods.
    Build build;
    App<?> app;
    El findField;
    Texts texts = Texts.ENGLISH;

    /** A find bar that is closed, with no query. */
    public Find() {
      // the fields say it: closed, empty, no search
    }

    /** Whether the find bar shows. */
    public boolean isOpen() {
      return open;
    }

    /** The text to find. */
    public String query() {
      return query;
    }

    public boolean matchCase() {
      return matchCase;
    }

    public boolean regex() {
      return regex;
    }

    /** Opens the find bar on the grid it was last built for. */
    public void open() {
      GridFind.open(this);
    }

    /** Closes the find bar and cancels any search in progress; the grid keeps its selection. */
    public void close() {
      open = false;
      cancel();
    }

    /** Goes to the next matching cell after the cursor, wrapping round to the first. */
    public void next() {
      GridFind.go(this, 1);
    }

    /** Goes to the matching cell before the cursor, wrapping round to the last. */
    public void previous() {
      GridFind.go(this, -1);
    }

    /**
     * Searches again in the next build, after the app changed the rows' contents other than
     * through {@link Options#changes}, such as new rows at the same count. Unlike {@link #open}, it
     * leaves the focus where it is.
     */
    public void refresh() {
      resetSearch();
    }

    void cancel() {
      gen++;
      scheduled = false;
      jump = null;
    }

    void resetSearch() {
      cancel();
      scope = null;
      matchCount = 0;
      more = false;
      stopped = false;
      complete = false;
      scanRow = 0;
      scanCol = 0;
      slowCell = false;
    }
  }

  /**
   * What a grid does besides showing rows: its selection, sorting, resizing, frozen columns,
   * copying, context menu, loading and editing. Each is off until a call turns it on; the view
   * makes the options anew with the grid.
   */
  public static final class Options {
    Selection selection;
    Commands commands;
    Runnable onSelect;
    List<SortKey> sort = List.of();
    Consumer<List<SortKey>> onSort;
    Resize onResize;
    boolean rowNumbers;
    boolean columnLines;
    boolean adaptiveHeaders;
    boolean highlightCrosshair;
    boolean nullBadge;
    int frozen;
    Clipboard clipboard;
    String nullText = "";
    String nullShown = "NULL";
    String noValueText = "NULL";
    long copyLimit = 100_000;
    ObjLongConsumer<Copy> onLargeCopy;
    Menu.State menu;
    CellMenu afterCopy;
    CellMenu menuItems;
    boolean compactMenus;
    IntPredicate loaded;
    El.RowsHandler onRows;
    El.RowsHandler onRowsInView;
    CellHandler onEdit;
    IntConsumer onActivate;
    Commit onCommit;
    Consumer<List<CellValue>> onPaste;
    IntConsumer onInsertRow;
    Consumer<List<Range>> onDeleteRows;
    boolean appendRow;
    IntFunction<Status> rowStatus;
    IntFunction<RowStyle> rowStyle;
    java.util.function.IntUnaryOperator indent;
    IntFunction<Group> stickyGroup;
    CellStatus cellStatus;
    CellMessage cellError;
    Runnable onUndo;
    Runnable onRedo;
    List<Filter> filters = List.of();
    Consumer<List<Filter>> onFilter;
    IntPredicate filterable = c -> true;
    Layout layout;
    IntConsumer onFreeze;
    Fit fit;
    IntFunction<Total> totals;
    final java.util.Map<Integer, Header> headers = new java.util.HashMap<>();
    final java.util.Map<Integer, double[]> distributions = new java.util.HashMap<>();
    final java.util.Map<Integer, GridFill> fills = new java.util.HashMap<>();
    El empty;
    Tree.Rows<?> tree;
    RowToggle onToggle;
    App<?> findApp;
    Find find;
    GridChanges changes;
    // With rowKey or changes: the key of the row shown at a place, the place of a key, -1 for
    // none, and the number of rows there are now, which a handler may have changed since the build.
    IntToLongFunction rowKey;
    MissingRow missingRow = MissingRow.NEAREST;
    java.util.function.LongToIntFunction rowPlace;
    java.util.function.IntSupplier rowsNow;
    int[] full; // with a layout: the index among all columns of each shown one
    // Wires onCommit and onPaste to a table's columns and its number of rows.
    java.util.function.ObjIntConsumer<List<Column>> table;

    private Options() {}

    /**
     * Lets the user select: the grid takes the focus and its keys and changes {@code selection},
     * which the app keeps. Without it the grid shows the rows only.
     */
    public Options select(Selection selection) {
      this.selection = selection;
      return this;
    }

    /** Binds an external menu's command handle to this build of the grid. */
    public Options commands(Commands commands) {
      this.commands = commands;
      return this;
    }

    /**
     * Runs after the grid changed the selection, and only then: also when the selection follows
     * its rows ({@link #rowKey}, {@link #changes}), as a handler after the build, after which the
     * view is built again in the same frame.
     */
    public Options onSelect(Runnable handler) {
      this.onSelect = handler;
      return this;
    }

    /**
     * Shows the sort keys in the header, an arrow per key and their order when there are more,
     * and lets a press on a {@link Column#sortable} column's header change them: ascending,
     * descending, unsorted, in turn; alone, or with Shift added to the others.
     *
     * @param onSort told the new keys; the app sorts and keeps them
     */
    public Options sort(List<SortKey> keys, Consumer<List<SortKey>> onSort) {
      this.sort = List.copyOf(keys);
      this.onSort = onSort;
      return this;
    }

    /**
     * Lets the user resize columns by their edges in the header: told the new width, no less than
     * the theme's minimum, while an edge is dragged, the old width again if the drag is
     * cancelled, and the width that fits the rows that exist after a double press on the edge.
     */
    public Options onResize(Resize handler) {
      this.onResize = handler;
      return this;
    }

    /**
     * Makes every column as wide as its header and the cells of the rows that exist, as a double
     * press on its edge does, once per result: in a handler of the first frame whose rows that
     * exist are loaded (with {@link #loading}, once the first of them are; a grid without rows
     * waits for them), and again after {@link Fit#reset}. Each width goes to {@link #onResize},
     * within the theme's {@code minColumn} and {@code maxColumn}, all in one handler, so the view
     * is built once with them, and that frame already shows them. A column the
     * user resized while the fit was still to come is left as it is; a column a {@link Layout}
     * hides is fitted when it is first shown, unless the app gave it another width since.
     *
     * <p>It measures every column, also those out of view sideways, for the rows that exist,
     * once; the frames after cost what they did.
     *
     * @throws IllegalStateException when the view is built without {@link #onResize}, as the
     *     widths are the app's
     */
    public Options fitColumns(Fit fit) {
      this.fit = Objects.requireNonNull(fit, "fit");
      return this;
    }

    /**
     * Gives each row a stable key, for a grid that does not edit through {@link #changes}: the
     * selection follows its rows by key when the app inserts, removes, sorts or filters rows
     * between builds (up to {@link Selection#FOLLOWED_ROWS} selected rows), without scrolling back
     * to the cursor, and the rows' scroll position stays anchored to the first row in view when
     * rows are added or removed above it. Needs {@link #select}; {@code null} turns keying off.
     */
    public Options rowKey(IntToLongFunction key) {
      this.rowKey = key;
      this.rowPlace = null;
      this.rowsNow = null;
      return this;
    }

    /**
     * Where selection goes when a row disappears with {@link #rowKey} or {@link #changes}.
     * Defaults to {@link MissingRow#NEAREST}. Directions use the old order of known rows
     * (neighbors, built rows and the selection), falling back to the old position at the edge.
     * With {@link MissingRow#CLEAR}, only surviving selected ranges remain, without a cursor
     * if its row disappeared. A selection too large to follow clears on detected movement.
     */
    public Options missingRow(MissingRow policy) {
      this.missingRow = Objects.requireNonNull(policy, "policy");
      return this;
    }

    /**
     * Fits column names and cell values first. Only spare width goes to types, which show whole
     * or give way to a tooltip. With a selection, Alt+Up shows the current column's name and
     * type without adding Tab stops. Leaves app-supplied widths alone.
     */
    public Options adaptiveHeaders() {
      adaptiveHeaders = true;
      return this;
    }

    /** Tints the current cell's row and column in cell selection mode. */
    public Options highlightCrosshair() {
      highlightCrosshair = true;
      return this;
    }

    /** Adds a figure to the header of an app column, before hiding or reordering columns. */
    public Options header(int column, Header header) {
      headers.put(column, Objects.requireNonNull(header, "header"));
      return this;
    }

    /**
     * Shows a compact histogram above the title of an app column. Supply the bin counts in
     * order, already computed. Empty or all-zero bins show nothing. With a {@link #header},
     * the histogram goes beside the figure in place of its sparkline when there is room.
     *
     * @throws IllegalArgumentException for negative or nonfinite counts
     */
    public Options distribution(int column, double... bins) {
      double peak = 0;
      for (double count : bins) {
        if (!Double.isFinite(count) || count < 0) {
          throw new IllegalArgumentException("bin counts must be finite and nonnegative");
        }
        peak = Math.max(peak, count);
      }
      if (peak == 0) {
        distributions.remove(column);
      } else {
        double[] heights = new double[bins.length];
        for (int i = 0; i < bins.length; i++) {
          heights[i] = bins[i] / peak;
        }
        distributions.put(column, heights);
      }
      return this;
    }

    /**
     * Adds a numeric background to an app column, before hiding or reordering columns.
     * Only built, loaded cells with a value request a number. The column still supplies the
     * text for display, copying, search and tooltips.
     */
    public Options fill(int column, GridFill fill) {
      fills.put(column, Objects.requireNonNull(fill, "fill"));
      return this;
    }

    /** Emphasizes category and group rows. Return null for an ordinary row. */
    public Options rowStyle(IntFunction<RowStyle> style) {
      this.rowStyle = style;
      return this;
    }

    /** Indents the first shown column by depth, starting at zero. Tree rows use their own depth. */
    public Options indent(java.util.function.IntUnaryOperator depth) {
      this.indent = depth;
      return this;
    }

    /**
     * Reserves a fixed heading above the rows for the group of the first row wholly in view.
     * The app looks it up by row index without a scan. Needs {@link #select} for the scroll
     * position. Return null to leave the strip blank.
     */
    public Options stickyGroup(IntFunction<Group> group) {
      this.stickyGroup = group;
      return this;
    }

    /** Shows each row's number, from 1, at the left, where it stays while the rest scrolls. */
    public Options rowNumbers() {
      this.rowNumbers = true;
      return this;
    }

    /** Keeps the first {@code columns} columns at the left while the others scroll sideways. */
    public Options frozen(int columns) {
      if (columns < 0) {
        throw new IllegalArgumentException("frozen columns must be 0 or more, was " + columns);
      }
      this.frozen = columns;
      return this;
    }

    /**
     * Lets Control+C, Control+Insert and the context menu copy the selection onto this clipboard,
     * usually the app's ({@link com.rethinkj.ui.App#clipboard}), which a window replaces with the
     * system's when it starts: read it in the view.
     */
    public Options copy(Clipboard clipboard) {
      this.clipboard = clipboard;
      return this;
    }

    /** What a copied NULL is; "" unless set, as spreadsheets read an empty cell. */
    public Options nullText(String text) {
      this.nullText = Objects.requireNonNull(text, "text");
      return this;
    }

    /**
     * What a NULL cell shows, muted, and what column fitting and an editor's null draft use;
     * "NULL" unless set, such as "" or "∅". What Copy writes and Paste reads stays {@link
     * #nullText}.
     */
    public Options nullShown(String text) {
      this.nullShown = Objects.requireNonNull(text, "text");
      return this;
    }

    /**
     * What a new row's cell without a value shows ({@link GridChanges#hasValue}), muted as NULL
     * is: "NULL" unless set, such as "DEFAULT" where the database gives the column its default.
     * An editor over such a cell begins with that text and hands nothing on while it holds it, and
     * NULL and an empty text are both a change there. Needs {@link #changes}.
     */
    public Options noValueText(String text) {
      this.noValueText = Objects.requireNonNull(text, "text");
      return this;
    }

    /**
     * Copies at most {@code cells} cells itself, 100 000 unless set, and leaves a larger copy to
     * {@code handler}; without one, a larger copy leaves the clipboard as it is.
     */
    public Options copyLimit(long cells, Consumer<Copy> handler) {
      return copyLimit(cells)
          .onLargeCopy(handler == null ? null : (copy, limit) -> handler.accept(copy));
    }

    /** Copies at most {@code cells} cells itself, without changing the large-copy handler. */
    public Options copyLimit(long cells) {
      this.copyLimit = cells;
      return this;
    }

    /**
     * Hands a copy beyond the limit, or with rows not loaded, to {@code handler}, together with the
     * effective cell limit. This leaves the limit as it is: 100 000 unless {@link #copyLimit(long)}
     * sets another. Null clears the handler.
     */
    public Options onLargeCopy(ObjLongConsumer<Copy> handler) {
      this.onLargeCopy = handler;
      return this;
    }

    /** Opens the menu of {@link #contextMenu(Menu.State, CellMenu)} with the same items on any cell. */
    public Options contextMenu(Menu.State state, List<Menu.Item> items) {
      List<Menu.Item> copy = List.copyOf(items);
      return contextMenu(state, (row, column) -> copy);
    }

    /**
     * Opens a {@link Menu} on a secondary press on a cell (which first selects the cell unless it
     * is selected), on a row number (keeping the selection), elsewhere on the grid, or with the
     * Menu key or Shift+F10: built-in items such as Copy, editing actions and the column submenu,
     * and then what {@code items} returns while the menu is open. {@code items} is told the cell
     * the menu opened on: the pressed cell, or with the keyboard the cell that holds the focus,
     * such as a cell's button; the pressed row and column -1 for a row number; else the cursor's
     * cell; and -1, -1 without {@link #select}. The menu closes when that row moves or is gone.
     */
    public Options contextMenu(Menu.State state, CellMenu items) {
      return contextMenu(state, null, items);
    }

    /**
     * As {@link #contextMenu(Menu.State, CellMenu)}, with another section after Copy, before the
     * editing and column actions. Both callbacks get the same cell. Use null for no section
     * after Copy, or return an empty list to omit either section on a particular cell.
     */
    public Options contextMenu(Menu.State state, CellMenu afterCopy, CellMenu items) {
      this.menu = state;
      this.afterCopy = afterCopy;
      this.menuItems = Objects.requireNonNull(items, "items");
      return this;
    }

    /**
     * Groups Insert row and Delete rows under Rows when both are available. In a header with
     * sorting or filtering, groups multiple layout actions under Column layout. The cell menu's
     * column submenu stays flat. Off by default.
     */
    public Options compactMenus(boolean on) {
      this.compactMenus = on;
      return this;
    }

    /**
     * For rows that the app fetches in pages: a row that is not {@code loaded} shows a muted
     * placeholder in each cell and asks no cell function, and {@code onRows} is told the rows the
     * grid has built whenever they change ({@link El#onRowsBuilt}), so that the app fetches them.
     * The app changes its state when they arrive, and the next frame shows them.
     */
    public Options loading(IntPredicate loaded, El.RowsHandler onRows) {
      this.loaded = loaded;
      this.onRows = onRows;
      return this;
    }

    /**
     * Tells {@code handler} the first and the last row wholly in view in the grid's own box,
     * not clipped further by what is around it, whenever they change, as
     * {@link Selection#firstRowInView} and {@link Selection#lastRowInView} give them, so that the
     * view built after it shows them, as a status line "Rows 201–223" or buttons that page and
     * turn off at the first or the last row: after each scroll that changes them, by a single row
     * too, after {@link Selection#scrollToRow}, a new size or number of rows, and when the grid
     * first shows; -1 and -1 where no row is whole. Each change costs a rebuild of the view,
     * shared with the handler of {@link #loading} where that is due too, and a scroll that
     * changes neither row costs none ({@link El#onRowsInView}). It needs no {@link #select}. To
     * hear only when the user scrolls the grid, apart from layout or {@link Selection#scrollToRow},
     * attach {@link El#onUserScroll} to the element {@link #dataGrid} returns.
     */
    public Options onRowsInView(El.RowsHandler handler) {
      this.onRowsInView = handler;
      return this;
    }

    /**
     * Asks the app to edit the cursor's cell on Enter, F2 or a double press: the app lays a text
     * field over the cell and ends the editing in the field's own key handler.
     */
    public Options onEdit(CellHandler handler) {
      this.onEdit = handler;
      return this;
    }

    /**
     * Tells {@code handler} the row the user opens, as a list of results or of choices opens one:
     * Enter on the cursor's row, or a double press on one of the row's cells or on its number.
     * Where Enter or a double press edits the cell ({@link #onCommit}, {@link #onEdit}), it edits
     * instead. Rows not loaded yet ({@link #loading}) do not open. It needs {@link #select}, which
     * gives the grid its presses and keys; null for none.
     */
    public Options onActivate(IntConsumer handler) {
      this.onActivate = handler;
      return this;
    }

    /**
     * Lets the user edit the cells of {@link Column#editable} columns in an editor the grid lays
     * over the cell ({@link Editing}): Enter, F2, a double press or typing open it, typing in
     * place of the value; Enter hands the value on and goes a row down, Shift+Enter up, Tab a
     * column on and Shift+Tab back, to the next or the previous row at the ends; Escape closes
     * it without handing anything on, and a press elsewhere hands it on. Space switches a
     * boolean in the cell. Control+0 sets NULL in a {@link Column#nullable} column, in the
     * editor as on the selection. The grid hands the app the new value through {@code handler},
     * which stores it or refuses it with a message; the cells keep showing what the column's cell
     * function returns. A cell for which {@link #onEdit} asks is edited by the app as before.
     *
     * <p>The editor stays on the row with its index: the app must not reorder or replace the rows
     * while it is open, or must close it first ({@link Selection#cancelEdit}) or hand its value
     * on ({@link Selection#commitEdit}), else the value goes to the row that has the index then.
     * Through {@link #changes}, the editor follows its row by the row's key instead, and closes
     * without handing anything on when the row is gone.
     */
    public Options onCommit(Commit handler) {
      this.onCommit = handler;
      this.table = null;
      return this;
    }

    /**
     * Lets the grid edit the cells of a {@link GridTable}'s columns that write ({@link
     * GridTable#column(String, float, Format, java.util.function.Function,
     * java.util.function.BiFunction) a wither} or {@link GridTable#column(String, float, Format,
     * java.util.function.Function, java.util.function.BiConsumer) a setter}), and paste into them,
     * clear them and set them NULL ({@link #onPaste}): the grid checks the text with the column's
     * format, the column writes the value into the row, and {@code handler} is told the row,
     * which it stores or refuses with a message (a setter's value is then set back; a pasted row's
     * refusal is not shown). The value goes through the same editors as {@link
     * #onCommit(Commit)}'s.
     */
    public <T> Options onCommit(GridTable<T> table, GridTable.RowCommit<T> handler) {
      Objects.requireNonNull(table, "table");
      Objects.requireNonNull(handler, "handler");
      this.table = (columns, count) -> {
        onCommit = table.commit(columns, handler);
        onPaste = table.paste(columns, count, handler);
      };
      this.onCommit = (row, column, value) -> null; // turns editing on; replaced as the grid builds
      return this;
    }

    /**
     * Lets Control+V and Shift+Insert paste tab-separated text, as {@link #copyText} writes it and
     * spreadsheets copy it ({@link #parseText}), from the cursor's cell on, and Delete clear the
     * selected cells and Control+0 set them NULL: told the editable cells and their new values as
     * one change, at most {@link #copyLimit} cells. A single value pastes into every selected cell.
     * Clearing gives NULL in a {@link Column#nullable} column and empty text in another column of
     * text. Pasting reads {@link #copy}'s clipboard, and a field equal to a {@link #nullText} that
     * is not empty is NULL.
     */
    public Options onPaste(Consumer<List<CellValue>> handler) {
      this.onPaste = handler;
      return this;
    }

    /**
     * Lets Insert and Control+Plus ask the app for a new row after the cursor's, told its index
     * (-1 for a new first row); the grid then puts the cursor on the row after it.
     */
    public Options onInsertRow(IntConsumer handler) {
      this.onInsertRow = handler;
      return this;
    }

    /**
     * Lets Control+Minus and Control+Delete mark the rows with a selected cell, or the cursor's,
     * to be deleted: told them as ranges of whole rows. The app marks them ({@link #status}) or
     * removes them.
     */
    public Options onDeleteRows(Consumer<List<Range>> handler) {
      this.onDeleteRows = handler;
      return this;
    }

    /**
     * Shows an empty row after the last one, marked {@code *} in the row numbers, whose cells
     * are edited as any: the grid asks for the row ({@link #onInsertRow}, with the last row's
     * index) before it hands on the first value.
     */
    public Options appendRow() {
      this.appendRow = true;
      return this;
    }

    @FunctionalInterface
    interface RowToggle {
      void toggle(int row, boolean open);
    }

    /**
     * Shows a tree in the first shown column from {@code rows} ({@link Tree#rows}): each row's
     * first cell gets {@link Tree}'s indentation (capped at half that column's width), indent
     * guides and chevron mark ({@code #mark-<row>}, empty slot for leaves) before its icon, text
     * and detail, while all other columns behave as in any grid. Pass {@code rows.count()} as the
     * grid's {@code rowCount} ({@link #dataGrid} throws {@link IllegalArgumentException} on a
     * mismatch) and read {@code rows.node(row)} in column functions.
     *
     * <p>Pressing a mark moves the cursor to its row and toggles it through {@code onToggle}.
     * While the grid has focus (always in {@link Mode#ROWS}, and in {@link Mode#CELLS} while the
     * cursor is in the first column), Right opens a closed node or moves to its first child, and
     * Left closes an open node or moves to its parent row. Rows standing for lazily loading or
     * failed children ({@link Tree.Children.Loading}, {@link Tree.Children.Failed}) show {@link
     * Tree}'s spinner or failure content in the first cell and empty cells elsewhere without
     * calling column functions, and copy writes empty fields for them.
     *
     * <p>The grid sorts nothing itself: in a tree grid, sort within siblings in the {@link
     * Tree.Model} so roots and each node's children follow {@link #sort}. Because {@link
     * Selection} is row-index based, pass {@link #rowKey} with a stable per-node key so the
     * selection stays on its node when nodes above open or close.
     *
     * @param rows the flattened tree rows for this build
     * @param onToggle told when the user opens or closes a node; null leaves that to the app
     */
    public <N> Options tree(Tree.Rows<N> rows, Tree.Toggle<? super N> onToggle) {
      Objects.requireNonNull(rows, "rows");
      this.tree = rows;
      this.onToggle = onToggle == null
          ? null
          : (row, open) -> {
            N node = rows.node(row);
            if (node != null) {
              onToggle.toggle(node, open);
            }
          };
      return this;
    }

    /**
     * Shows {@code view} centered under the header when the grid shows no rows at all, usually an
     * {@link EmptyState} with an action such as clearing the filters. The header, its column menu,
     * sorting and filter popovers stay usable. With {@link #appendRow}, the grid still shows the
     * append row and not this view. Null leaves the area below the header blank.
     */
    public Options empty(El view) {
      this.empty = view;
      return this;
    }

    /**
     * Lets Control+F open a floating find bar at the grid's top right to search and step through
     * matching cells without filtering rows: case-insensitive by default, with Match case
     * (Alt+C), Regular expression (Alt+R), match counts up to {@link
     * com.rethinkj.ui.kit.Find#LIMIT}, Enter/F3 for next, Shift+Enter/Shift+F3 for previous, and
     * Escape to close and return focus to the grid while keeping the current match selected.
     *
     * <p>Searches the display text each shown column's {@link Column#cell} function supplies, in
     * time-budgeted slices on the app's thread ({@link App#after}) so large grids stay responsive;
     * a grid of at most 4096 cells is counted at once, unless matching a long cell runs past the
     * budget.
     * Rows that are not loaded ({@link #loading}) are skipped and never asked for; the count then
     * ends in {@code +} until they arrive, when find scans them without starting over. The count and the order of the matches are those of the last search:
     * changes through {@link #changes} search again, and after the app changes cells otherwise,
     * {@link Find#refresh} does. Needs {@link #select}.
     */
    public Options find(App<?> app, Find find) {
      this.findApp = Objects.requireNonNull(app, "app");
      this.find = Objects.requireNonNull(find, "find");
      return this;
    }

    /**
     * Shows what the rows and cells hold against the database: a mark at the start of each row
     * that is not {@link Status#UNCHANGED}, a tint over it or over its cells, a {@code +} for the
     * number of a new row, and the text of a deleted row muted and struck through. In a tree dump a row and
     * a cell say it as {@code value="changed"}, {@code "new"}, {@code "deleted"} or {@code
     * "error"}, and a failed cell is {@code invalid}.
     */
    public Options status(IntFunction<Status> rows, CellStatus cells) {
      this.rowStatus = Objects.requireNonNull(rows, "rows");
      this.cellStatus = Objects.requireNonNull(cells, "cells");
      return this;
    }

    /**
     * Shows what is wrong with a failed cell ({@link Status#ERROR}) in its tooltip, before
     * anything else the tooltip says ({@link Column#cellTooltip}): the message of a refused write,
     * say.
     */
    public Options errors(CellMessage messages) {
      this.cellError = Objects.requireNonNull(messages, "messages");
      return this;
    }

    /**
     * Shows a filter in each header cell, a funnel under the pointer and, in the accent's edge,
     * where {@code filters} has one for the column, which opens a popover to set it, as Alt+Arrow
     * Down does for the cursor's column: text with how it matches, a range for numbers, dates and
     * times, the values of a boolean or an enumeration to keep, or NULL or not. The grid filters
     * nothing: {@code onFilter} is told the new filters, which the app applies and gives back.
     * Needs {@link #select}. {@link DataGrid#filterBar} shows them as badges to remove.
     */
    public Options filters(List<Filter> filters, Consumer<List<Filter>> onFilter) {
      this.filters = List.copyOf(filters);
      this.onFilter = onFilter;
      return this;
    }

    /**
     * Shows the columns of {@code layout}, of all the app's columns the grid gets, and lets the
     * header change it: its context menu hides a column and opens the chooser of columns
     * (Columns…), and dragging a header cell along the header moves its column, with a line where
     * it would go. Every handler is then told columns by their index among all of them, and the
     * sort keys and filters are of those indexes too; only the selection's ranges are of the
     * columns shown. A column's sort key goes away while it is hidden.
     */
    public Options columns(Layout layout) {
      this.layout = layout;
      return this;
    }

    /**
     * Lets the header's context menu freeze the columns up to the one it opened on, and unfreeze
     * them: told how many of the columns shown to keep at the left, which the app passes to
     * {@link #frozen}.
     */
    public Options onFreeze(IntConsumer handler) {
      this.onFreeze = handler;
      return this;
    }

    /**
     * Shows a footer row pinned to the bottom of the grid, styled like the header, scrolling
     * sideways with the columns and keeping frozen columns fixed. {@code totals} is told each
     * column's index among all columns given to {@link #dataGrid} and returns its {@link Total} or
     * null for an empty cell; the grid computes nothing itself. Null turns the footer off.
     */
    public Options footer(IntFunction<Total> totals) {
      this.totals = totals;
      return this;
    }

    /** With a layout, these options in the indexes of the columns shown, their handlers mapped. */
    void showOnly(int[] full, int all) {
      this.full = full;
      int[] shown = new int[all];
      java.util.Arrays.fill(shown, -1);
      for (int i = 0; i < full.length; i++) {
        shown[full[i]] = i;
      }
      List<SortKey> keys = new ArrayList<>();
      for (SortKey k : sort) {
        if (k.column() < all && shown[k.column()] >= 0) {
          keys.add(new SortKey(shown[k.column()], k.descending()));
        }
      }
      sort = List.copyOf(keys);
      if (onSort != null) {
        Consumer<List<SortKey>> to = onSort;
        onSort = next -> to.accept(next.stream()
            .map(k -> new SortKey(full[k.column()], k.descending()))
            .toList());
      }
      if (onResize != null) {
        Resize to = onResize;
        onResize = (c, w) -> to.resize(full[c], w);
      }
      if (onEdit != null) {
        CellHandler to = onEdit;
        onEdit = (r, c) -> to.accept(r, full[c]);
      }
      if (onCommit != null) {
        Commit to = onCommit;
        onCommit = (r, c, v) -> to.commit(r, full[c], v);
      }
      if (onPaste != null) {
        Consumer<List<CellValue>> to = onPaste;
        onPaste = cells -> to.accept(cells.stream()
            .map(v -> new CellValue(v.row(), full[v.column()], v.value()))
            .toList());
      }
      if (cellStatus != null) {
        CellStatus to = cellStatus;
        cellStatus = (r, c) -> to.status(r, full[c]);
      }
      if (cellError != null) {
        CellMessage to = cellError;
        cellError = (r, c) -> to.message(r, full[c]);
      }
      if (totals != null) {
        IntFunction<Total> to = totals;
        totals = c -> to.apply(full[c]);
      }
      IntPredicate canFilter = filterable;
      filterable = c -> canFilter.test(full[c]);
      List<Filter> hiddenFilters = new ArrayList<>();
      List<Filter> shownFilters = new ArrayList<>();
      for (Filter f : filters) {
        if (f.column() < all && shown[f.column()] >= 0) {
          shownFilters.add(new Filter(shown[f.column()], f.spec()));
        } else {
          hiddenFilters.add(f);
        }
      }
      filters = List.copyOf(shownFilters);
      if (onFilter != null) {
        Consumer<List<Filter>> to = onFilter;
        onFilter = next -> {
          List<Filter> mapped = new ArrayList<>(hiddenFilters);
          for (Filter f : next) {
            mapped.add(new Filter(full[f.column()], f.spec()));
          }
          to.accept(List.copyOf(mapped));
        };
      }
    }

    /** Shows a subtle vertical hairline between columns in the header, rows and footer; false by default. */
    public Options columnLines(boolean on) {
      this.columnLines = on;
      return this;
    }

    /**
     * Draws {@code NULL} cells in a quiet rounded badge instead of plain muted text, with the same
     * text ({@link #nullShown}) inside, which tree dumps show; false by default.
     */
    public Options nullBadge(boolean on) {
      this.nullBadge = on;
      return this;
    }

    /** Offers filters only on the columns {@code columns} accepts; all unless set. */
    public Options filterable(IntPredicate columns) {
      this.filterable = Objects.requireNonNull(columns, "columns");
      return this;
    }

    /** Lets Control+Z undo and Control+Y and Control+Shift+Z redo while no editor is open. */
    public Options history(Runnable undo, Runnable redo) {
      this.onUndo = undo;
      this.onRedo = redo;
      return this;
    }

    /**
     * Edits through {@code changes}, which keeps the changes until the app writes them: what
     * {@link #onCommit}, {@link #onPaste}, {@link #onInsertRow}, {@link #onDeleteRows}, {@link
     * #status}, {@link #errors} and {@link #history} do, each of which a later call replaces. The columns take
     * their cells from {@link GridChanges#cell(int)} and the grid its rows from {@link
     * GridChanges#rowCount()}. An open editor follows its row by the row's key ({@link
     * GridChanges.Rows#key}) when the app sorts, filters or replaces the rows, and closes without
     * handing anything on when its row is no longer shown.
     */
    public Options changes(GridChanges changes) {
      onCommit((row, column, value) -> {
        changes.set(row, column, value);
        return null;
      });
      onPaste(changes::set);
      onInsertRow(changes::insert);
      onDeleteRows(changes::delete);
      rowKey = changes::key;
      rowPlace = changes::rowOf;
      rowsNow = changes::rowCount;
      this.changes = changes;
      status(changes::rowStatus, changes::cellStatus);
      errors(changes::errorText);
      return history(changes::undo, changes::redo);
    }
  }

  /**
   * The rows of a grid as objects of the app's, records or POJOs, whose columns are typed values
   * of them ({@link GridTable}).
   *
   * @param rows the row with an index, or null while it is not loaded; asked while a frame runs
   */
  public static <T> GridTable<T> table(IntFunction<T> rows) {
    return GridTable.of(rows);
  }

  /** Options with nothing turned on. */
  public static Options options() {
    return new Options();
  }

  /** What a cell shows for a line break in its text, which shows on one line: {@code ⏎}. */
  public static final String LINE_BREAK = "⏎";

  /** What a cell shows for a tab in its text: {@code ⇥}. */
  public static final String TAB = "⇥";

  private DataGrid() {}

  /** What the parts of one build of the grid share. */
  static final class Build {
    final Theme theme;
    final Texts texts;
    final Theme.Grid g;
    final List<Column> columns;
    final int rowCount;
    final int rows; // the rows shown: the app's, and the row to append to them
    final boolean edits; // the grid edits cells itself
    final Options o;
    final Selection sel;
    final boolean cells;
    final int frozen;
    final float numbers; // the width of the row numbers, 0 without
    final float[] xs; // the left of each column in the content, and the right of the last
    // After the last column, the strip of the rows' bar, which lies over the right end of the rows
    // in view: scrolled to the end, the last column is clear of it.
    final float room;
    final float headerHeight; // excluding its border
    final boolean[] focused = {false}; // the grid has the focus, as its focus look found
    El grid;
    El body;
    El probe; // a header's title, whose text tells how the window shapes text after layout
    List<Column> all; // all the columns, also those a layout hides

    Build(Theme theme, List<Column> columns, int rowCount, Options o) {
      this.theme = theme;
      this.texts = Texts.CURRENT.get();
      this.g = theme.grid();
      this.columns = List.copyOf(columns);
      this.rowCount = rowCount;
      this.rows = rowCount + (o.appendRow ? 1 : 0);
      this.o = o;
      this.edits = o.onCommit != null && o.selection != null;
      this.sel = o.selection;
      this.cells = sel != null && sel.mode() == Mode.CELLS;
      this.frozen = Math.min(o.frozen, columns.size());
      this.numbers = o.rowNumbers ? numbersWidth(theme, rowCount) : 0;
      this.xs = new float[columns.size() + 1];
      boolean figures = false;
      float x = numbers;
      for (int c = 0; c < columns.size(); c++) {
        figures |=
            o.headers.containsKey(full(this, c)) || o.distributions.containsKey(full(this, c));
        xs[c] = x;
        x += columns.get(c).width();
      }
      headerHeight = figures ? 2 * g.rowHeight() : g.rowHeight();
      xs[columns.size()] = x;
      Scrollbars bars = theme.scrollbars();
      this.room = bars.strip();
    }

    float groupHeight() {
      return o.stickyGroup != null && sel != null && rowCount > 0 ? g.rowHeight() : 0;
    }

    float fixedWidth() {
      return xs[frozen];
    }

    /** Whether the header sets filters. */
    boolean filtering() {
      return o.onFilter != null && sel != null;
    }

    /** Whether the header sets a filter on this column. */
    boolean filtering(int column) {
      return filtering() && o.filterable.test(column);
    }

    int selectionFill() {
      return focused[0] ? g.selected() : g.selectedInactive();
    }

    /** Whether {@code row} stands for children loading or failed in a tree grid. */
    boolean pending(int row) {
      return o.tree != null && row >= 0 && row < rowCount && o.tree.pending(row) != null;
    }
  }

  /**
   * @param rowCount the number of rows, 0 or more
   * @param options what the grid does; {@link #options()} for a grid that only shows
   */
  public static El dataGrid(List<Column> columns, int rowCount, Options options) {
    Theme theme = Theme.CURRENT.get();
    if (options.tree != null && options.tree.count() != rowCount) {
      throw new IllegalArgumentException(
          "rowCount (" + rowCount + ") must match tree rows (" + options.tree.count() + ")");
    }
    if (options.table != null) { // with all the columns, before a layout counts them its way
      options.table.accept(columns, rowCount);
      options.table = null;
    }
    int all = columns.size();
    List<Column> allColumns = columns;
    if (options.fit != null && options.onResize == null) {
      throw new IllegalStateException(
          "fitColumns needs onResize: the widths are the app's, which keeps the widths the grid"
              + " reports and builds its columns with them");
    }
    if (options.layout != null) {
      columns = options.layout.shown(columns);
      options.showOnly(options.layout.shownColumns(), all);
    }
    if (options.tree != null && options.rowKey != null) {
      Tree.Rows<?> tree = options.tree;
      IntToLongFunction raw = options.rowKey;
      options.rowKey = r -> tree.pending(r) != null ? Selection.PENDING : raw.applyAsLong(r);
    }
    if (options.rowKey != null && options.rowPlace == null) {
      IntToLongFunction key = options.rowKey;
      options.rowPlace = target -> {
        for (int r = 0; r < rowCount; r++) {
          if (key.applyAsLong(r) == target) {
            return r;
          }
        }
        return -1;
      };
    }
    if (options.rowKey != null && options.rowsNow == null) {
      options.rowsNow = () -> rowCount;
    }
    if (options.selection != null) { // without a layout the columns shown are the app's
      int rows = rowCount + (options.appendRow ? 1 : 0);
      float rowHeight = theme.grid().rowHeight();
      List<Object> before = options.selection.snapshot();
      boolean gone = options.selection.follow(
          options.rowKey, options.rowPlace, rowCount, rows, rowHeight, options.missingRow);
      if (gone || !before.equals(options.selection.snapshot())) {
        options.selection.followed = options.onSelect != null;
        options.selection.follows++;
      } else if (options.onSelect == null) {
        options.selection.followed = false;
      }
      options.selection.showing(options.full, all);
      options.selection.keep(options.rowKey, rowCount, rows, rowHeight);
    }
    Build b = new Build(theme, columns, rowCount, options);
    b.all = allColumns;
    GridFind.prepare(b);
    Theme.Grid g = b.g;
    El header = header(b);
    Selection sel = b.sel;
    if (sel != null && sel.isEditing() && b.edits) {
      GridEdit.follow(b);
    }
    if (sel != null
        && sel.isEditing()
        && (!b.edits
            || sel.edit.row >= b.rows
            || sel.edit.column >= columns.size()
            || b.pending(sel.edit.row))) {
      sel.cancelEdit(); // the rows or columns it was on are gone, or its row is loading
    }
    if (sel != null) {
      GridEdit.followRefused(b);
    }
    if (b.edits) {
      sel.edit.handOn = () -> GridEdit.commit(b, GridEdit.Move.NONE);
    }
    if (sel != null && !sel.columns.menu.isOpen()) {
      sel.columns.menuColumn = -1;
    }
    if (sel != null
        && options.menu != null
        && (sel.menuRow >= b.rows
            || sel.menuRow >= 0
                && options.rowKey != null
                && Selection.keyAt(options.rowKey, rowCount, sel.menuRow) != sel.menuKey)) {
      options.menu.close(); // the row it opened on moved or is gone
    }
    if (sel != null && (options.menu == null || !options.menu.isOpen())) {
      sel.menuRow = -1;
      sel.menuColumn = -1;
    }
    if (sel != null
        && (!sel.filter.popover.isOpen()
            || sel.filter.column >= columns.size()
            || !b.filtering())) {
      sel.filter.popover.close(); // dismissed, or its column is gone
      sel.filter.column = -1;
    }
    El body = col()
        .key("rows")
        .grow(1)
        .rows(b.rows, g.rowHeight(), (i, from, to) -> dataRow(b, i, from, to))
        .scrollbars(theme.scrollbars());
    b.body = body;
    if (sel != null) {
      if (sel.scrollRow >= 0) {
        sel.rowsScroll.scrollTo(sel.rowsScroll.x(), sel.scrollRow * (double) g.rowHeight());
        sel.scrollRow = -1;
        sel.holding = true; // a cursor moved before it in the same handler does not scroll back
        sel.heldRow = sel.row();
        sel.heldColumn = -1;
      }
      body.scrollState(sel.rowsScroll);
      sel.rowsBefore = sel.rows;
      sel.rows = body;
    }
    if (sel != null) {
      sel.holding &=
          sel.row() == sel.heldRow && (sel.heldColumn < 0 || sel.column() == sel.heldColumn);
      int reveal = sel.holding ? -1 : sel.row();
      sel.revealing = reveal >= 0 && reveal != sel.revealed;
      sel.revealed = reveal;
      body.revealRow(reveal);
    }
    if (options.onRows != null) {
      body.onRowsBuilt(GridFind.onRows(b));
    }
    if (options.onRowsInView != null) {
      body.onRowsInView(options.onRowsInView);
    } else if (b.groupHeight() > 0) {
      body.onRowsInView((first, last) -> {}); // rebuild the pinned heading when scrolling
    }
    if (sel != null) {
      body.onPointerDown((clicks, modifiers) -> sel.pressedCell = false); // beside the cells
      body.onDrag(d -> drag(b, d));
    }

    El content = col().key("content").w(b.xs[columns.size()] + b.room);
    if (b.edits) {
      GridEdit.anchor(b, content); // first, so that what lies over it takes the presses
    }
    content.child(header);
    float findStrip = GridFind.strip(b);
    if (findStrip > 0) { // the find bar's room below the header: it covers no row
      content.child(el().key("find-room").h(findStrip).shrink(0));
    }
    if (b.groupHeight() > 0) {
      content.child(el().h(b.groupHeight()).shrink(0));
    }
    content.child(body);
    if (options.totals != null) {
      content.child(footer(b));
    }
    if (options.fit != null) {
      fitting(b, content);
    }
    if (sel != null && sel.followed && options.onSelect != null) {
      // Tell onSelect as a handler after layout (like fitting), so the view builds again in the
      // same frame with whatever state the handler updates, including elements built before the
      // grid.
      content.child(el().key("followed-" + sel.follows)
          .absolute(0, 0)
          .size(0, 0)
          .onResize((width, height) -> {
            if (sel.followed) { // not where a handler before it set the selection itself
              sel.followed = false;
              options.onSelect.run();
            }
          }));
    }
    content.style().minWidth = Len.percent(1); // the rows reach across a grid wider than them
    // Header and rows scroll sideways together in the grid; the rows scroll up and down alone.
    El grid = row()
        .role("grid")
        .scrollBoth()
        .scrollbars(theme.scrollbars())
        .fill(g.row())
        .child(content);
    if (b.groupHeight() > 0) {
      int first = Math.clamp(sel.firstRowInView(), 0, b.rowCount - 1);
      Group group = options.stickyGroup.apply(first);
      float y = b.headerHeight + theme.size().stroke() + findStrip;
      El strip = row()
          .key("group")
          .absolute(0, y)
          .fixedX()
          .h(b.groupHeight())
          .align(Style.Align.CENTER)
          .gap(theme.space().m())
          .padding(0, theme.space().s())
          .fill(g.header())
          .border(0, 0, theme.size().stroke(), 0, theme.border().divider())
          .clip();
      strip.style().right = Len.ZERO;
      if (group != null) {
        strip
            .role("heading")
            .label(group.label())
            .child(title(theme, group.label()).ellipsis().minSize(0, 0).grow(1));
        if (group.statistic() != null) {
          strip
              .value(group.statistic())
              .child(Metric.figure(
                  theme, Label.Variant.SMALL, group.statistic(), theme.text().muted()));
        }
      }
      grid.child(strip);
    }
    if (b.rows == 0 && options.empty != null) {
      // Over the empty body and pinned sideways to the visible grid, so wider columns do not
      // push the view off-center while the header still scrolls above it. It scrolls where it is
      // taller than the room, as in a short grid under rows of filters.
      El middle = col().center().child(options.empty);
      middle.style().minHeight = Len.percent(1);
      El empty =
          col().key("empty").scroll().scrollbars(theme.scrollbars()).fixedX().child(middle);
      Style s = empty.style();
      s.position = Style.Position.ABSOLUTE;
      s.left = Len.px(0);
      s.right = Len.px(0);
      s.top = Len.px(b.headerHeight + theme.size().stroke());
      s.bottom = Len.px(options.totals == null ? 0 : footerHeight(b));
      grid.child(empty);
    }
    b.grid = grid;
    if (options.commands != null) {
      options.commands.build = b;
    }
    if (sel != null) {
      grid.scrollState(sel.gridScroll);
    }
    reveal(b);
    if (options.menu != null) {
      if (sel != null) {
        Menu.State menu = options.menu;
        grid.onSecondaryPress((x, y) -> { // the keyboard, or a press outside the cells
          boolean shown = sel.row() < b.rows; // an unkeyed grid may have shrunk past it
          sel.menuAt(b, shown ? sel.row() : -1, shown ? sel.column() : -1);
          menu.openAt(x, y);
        });
      }
      Menu.contextMenu(grid, options.menu, options.menu.isOpen() ? menuItems(b) : List.of());
    }
    if (sel == null) {
      return grid;
    }
    if (b.edits) {
      grid.onResize((width, height) -> sel.edit.gridWidth = width)
          .onText(text -> GridEdit.typed(b, text));
    }
    if (options.find != null && options.find.isOpen()) {
      grid.overlay(GridFind.bar(b));
    }
    return grid.focusable()
        .focusRing(theme.accent().edge())
        .whenFocused(e -> b.focused[0] = true)
        .onKey(k -> key(b, k));
  }

  // Header and footer

  private static El header(Build b) {
    int n = b.columns.size();
    El[] lines = new El[n];
    List<El> pinned = new ArrayList<>();
    El header = band(b, "header", false, "numbers", c -> headerCell(b, c), lines, pinned);
    List<El> edges = new ArrayList<>();
    for (int c = 0; b.o.onResize != null && c < n; c++) {
      El edge = edge(b, c, lines[c]);
      if (c < b.frozen) {
        pinned.add(edge.fixedX());
      } else {
        edges.add(edge);
      }
    }
    // Later children are drawn over earlier ones and hit first: the frozen part over the rest.
    edges.forEach(header::child);
    pinned.forEach(header::child);
    GridColumns.header(b, header);
    return header;
  }

  private static El footer(Build b) {
    List<El> pinned = new ArrayList<>();
    // Below its values the strip of the grid's bar along the bottom, which would lie over them.
    El footer = band(b, "footer", true, "footer-numbers", c -> footerCell(b, c), null, pinned)
        .role("row")
        .h(footerHeight(b))
        .padding(0, 0, b.room, b.fixedWidth());
    pinned.forEach(footer::child);
    return footer;
  }

  private static float footerHeight(Build b) {
    return b.g.rowHeight() + b.theme.size().stroke() + b.room;
  }

  /**
   * The band shared by the header and the footer: a row of {@code rowHeight + stroke} filled with
   * {@code g.header()}, its hairline on the top or bottom, the row-number box when shown, and the
   * cells and separator lines with frozen ones collected into {@code pinned}.
   */
  private static El band(
      Build b,
      String key,
      boolean borderTop,
      String numbersKey,
      IntFunction<El> cells,
      El[] lines,
      List<El> pinned) {
    Theme theme = b.theme;
    Theme.Grid g = b.g;
    float stroke = theme.size().stroke();
    float height = borderTop ? g.rowHeight() : b.headerHeight;
    El band = row()
        .key(key)
        .h(height + stroke)
        .shrink(0)
        .fill(g.header())
        .border(
            borderTop ? stroke : 0, 0, borderTop ? 0 : stroke, 0, theme.border().control())
        .padding(0, 0, 0, b.fixedWidth());
    if (b.numbers > 0) {
      pinned.add(
          pin(b, cellBox(theme, Align.RIGHT, b.numbers).key(numbersKey).fill(g.header()), 0));
      // The lines in the frozen part are filled, so that nothing scrolled under it shows.
      El numLine = line(theme, b.o.columnLines);
      if (!b.o.columnLines) {
        numLine.fill(g.header());
      }
      pinned.add(pin(b, numLine, b.numbers - stroke));
    }
    for (int c = 0; c < b.columns.size(); c++) {
      boolean showLine = c == b.frozen - 1 || b.o.columnLines;
      El after = line(theme, showLine);
      if (lines != null) {
        lines[c] = after;
      }
      if (c < b.frozen - 1 && !showLine) {
        after.fill(g.header());
      }
      El cell = cells.apply(c);
      if (c < b.frozen) {
        pinned.add(pin(b, cell.fill(g.header()), b.xs[c]));
        pinned.add(pin(b, after, b.xs[c + 1] - stroke));
      } else {
        band.children(cell, after);
      }
    }
    for (El fixed : pinned) {
      fixed.h(height);
    }
    return band;
  }

  private static El footerCell(Build b, int index) {
    Theme theme = b.theme;
    Column column = b.columns.get(index);
    El cell = cellBox(theme, column.align(), column.width())
        .key("total-" + index)
        .role("gridcell")
        .label(column.title())
        .gap(theme.space().s())
        .position(index + 1, b.columns.size());
    Total total = b.o.totals.apply(index);
    if (total == null) {
      return cell;
    }
    String fn = total.function() == null
        ? null
        : aggregateText(b.texts, total.function()).toUpperCase(Locale.ROOT);
    String raw = total.value();
    String value = raw == null || raw.isEmpty() ? null : shown(raw);
    if (fn != null) {
      cell.child(Label.label(Label.Variant.SMALL, fn).shrink(0));
    }
    if (value != null) {
      cell.child(text(theme, column.mono(), value, theme.text().primary()));
      String tip = fn == null ? tip(raw) : fn + " " + tip(raw);
      if (raw.length() > SHOWN) {
        Tooltip.tooltip(cell, tip);
      } else {
        Tooltip.whenShortened(cell, tip);
      }
    }
    return cell;
  }

  private static String aggregateText(Texts texts, Aggregate function) {
    return switch (function) {
      case COUNT -> texts.count();
      case SUM -> texts.sum();
      case AVERAGE -> texts.average();
      case MINIMUM -> texts.minimum();
      case MAXIMUM -> texts.maximum();
    };
  }

  /** Keep the peak of adjacent bins where each bin would take less than a hairline and a gap. */
  private static El distribution(Theme theme, double[] bins, float space, float height) {
    float stroke = theme.size().stroke();
    int count = Math.clamp((int) (space / (2 * stroke)), 1, bins.length);
    El chart = row().key("distribution").align(Style.Align.END).gap(stroke).inert();
    int from = 0;
    for (int i = 1; i <= count; i++) {
      int end = (int) ((long) i * bins.length / count);
      double peak = 0;
      while (from < end) {
        peak = Math.max(peak, bins[from++]);
      }
      float high = peak == 0 ? 0 : Math.max(stroke, (float) (height * peak));
      chart.child(el().basis(0).grow(1).h(high).fill(theme.chart().color(0)));
    }
    return chart;
  }

  /**
   * A header cell: the icon, the title, the type and the sort mark, in this order at the left or
   * the right, the mark on the outer side. Where the column is narrow, the type gives way first
   * (entirely before less than its first character would show),
   * then the title ends in an ellipsis; icon and mark keep their size.
   */
  private static El headerCell(Build b, int index) {
    Theme theme = b.theme;
    Column column = b.columns.get(index);
    El title = title(theme, column.title()).ellipsis().minSize(0, 0);
    if (b.probe == null) {
      b.probe = title;
    }
    El name = title;
    boolean typeGaveWay = column.typeName() != null && !typeFits(b, index);
    if (column.typeName() != null && !typeGaveWay) {
      // The title keeps its width as long as the type has any, and never more than the room.
      title.shrink(0).style().maxWidth = Len.percent(1);
      name = row()
          .align(Style.Align.CENTER)
          .gap(theme.space().s())
          .minSize(0, 0)
          .clip()
          .children(
              title,
              Label.label(Label.Variant.MUTED, column.typeName()).ellipsis().minSize(0, 0));
    }
    El cell = cellBox(theme, column.align(), column.width())
        .key("column-" + index)
        .role("columnheader")
        .label(column.title())
        .gap(theme.space().xs())
        .position(index + 1, b.columns.size());
    Header figure = b.o.headers.get(full(b, index));
    if (b.headerHeight > b.g.rowHeight()) {
      float pad = theme.space().s();
      cell.padding(b.g.rowHeight(), pad, 0, pad);
      double[] bins = b.o.distributions.get(full(b, index));
      if (figure != null || bins != null) {
        float room = Math.max(0, column.width() - theme.size().stroke() - 2 * pad);
        El value = figure == null
            ? null
            : Metric.figure(theme, Label.Variant.STRONG, figure.value(), figure.color());
        El top = row()
            .key("figure")
            .absolute(pad, 0)
            .size(room, b.g.rowHeight())
            .align(Style.Align.CENTER)
            .gap(pad)
            .clip()
            .justify(column.align() == Align.RIGHT ? Style.Content.END : Style.Content.START);
        if (bins != null || figure.samples() != null) {
          float space = value == null ? room : room - natural(value) - pad;
          if (space >= theme.size().control()) {
            float height = b.g.rowHeight() - 2 * theme.space().xs();
            El chart = bins == null
                ? LineChart.sparkline(figure.samples(), figure.spark())
                : distribution(theme, bins, space, height);
            top.child(chart.basis(0).grow(1).h(height));
          }
        }
        if (value != null) {
          cell.value(figure.value());
          top.child(value);
        }
        cell.child(top);
      }
    }
    // Apart from the title by the gap of an icon in a cell, as the cell's gap is the mark's.
    El icon = column.icon() == null
        ? null
        : Icon.icon(column.icon(), column.iconVariant())
            .margin(0, theme.space().s() - theme.space().xs(), 0, 0);
    int at = sortIndex(b, index);
    El mark = null;
    if (at >= 0) {
      boolean descending = b.o.sort.get(at).descending();
      // The arrow, and its number among the keys when there are more, as one mark.
      mark = row()
          .align(Style.Align.CENTER)
          .shrink(0)
          .child(Icon.icon(
              descending ? Symbol.ARROW_DOWN : Symbol.ARROW_UP, Icon.Variant.MUTED, b.g.mark()));
      if (b.o.sort.size() > 1) {
        mark.child(Label.label(Label.Variant.MUTED, String.valueOf(at + 1)));
        if (column.align() == Align.RIGHT) { // the number apart from the title after it
          mark.margin(0, theme.space().xs(), 0, 0);
        }
      }
      if (descending) {
        cell.sortDescending();
      } else {
        cell.sortAscending();
      }
    }
    // The filter's funnel at the outer end, apart from the rest by what is left of the cell;
    // while the column has none, it lies over that end under the pointer and takes no room.
    El funnel = b.filtering(index) ? GridFilter.funnel(b, index) : null;
    boolean inFlow = funnel != null && GridFilter.set(b, index);
    if (inFlow && column.align() == Align.RIGHT) {
      cell.children(funnel, el().grow(1).minSize(0, 0));
    }
    if (mark != null && column.align() == Align.RIGHT) {
      cell.child(mark);
    }
    if (icon != null) {
      cell.child(icon);
    }
    cell.child(name);
    if (mark != null && column.align() != Align.RIGHT) {
      cell.child(mark);
    }
    if (inFlow && column.align() != Align.RIGHT) {
      cell.children(el().grow(1).minSize(0, 0), funnel);
    } else if (funnel != null && !inFlow) {
      float inset = theme.space().xs();
      cell.child(funnel
          .absolute(
              column.align() == Align.RIGHT
                  ? inset
                  : column.width()
                      - theme.size().stroke()
                      - inset
                      - theme.size().icon(),
              b.headerHeight - (b.g.rowHeight() + theme.size().icon()) / 2)
          .fill(b.g.header()));
    }
    String whole =
        column.typeName() == null ? column.title() : column.title() + " " + column.typeName();
    if (b.o.adaptiveHeaders) {
      cell.label(whole);
      if (b.sel != null
          && b.sel.headerInfo.isOpen()
          && index == Math.clamp(b.sel.column(), 0, b.columns.size() - 1)) {
        El info = Label.label(cell.label()).wrapText();
        info.style().maxWidth = Len.px(theme.size().tooltip());
        Popover.popover(cell, b.sel.headerInfo, cell.label(), info);
      }
    }
    // The whole title and type where the type gave way, else where layout cuts a text short.
    if (figure != null) {
      whole += " " + figure.value();
    }
    if (typeGaveWay) {
      String tooltip = whole;
      Tooltip.whenHovered(theme, cell, () -> tooltip);
    } else {
      Tooltip.whenShortened(cell, whole);
    }
    GridColumns.cell(b, index, cell);
    if (b.o.onSort == null || !column.sortable()) {
      return funnel == null ? cell : cell.whenHovered(e -> funnel.opacity(1));
    }
    int fill = b.g.header();
    List<SortKey> keys = b.o.sort;
    Consumer<List<SortKey>> onSort = b.o.onSort;
    return cell.cursor(Cursor.POINTER)
        .onPress((clicks, modifiers) ->
            onSort.accept(nextSort(keys, index, (modifiers & Key.SHIFT) != 0)))
        .whenHovered(e -> {
          e.fill(over(fill, theme.surface().hover()));
          if (funnel != null) {
            funnel.opacity(1);
          }
        })
        .whenPressed(e -> e.fill(over(fill, theme.surface().pressed())));
  }

  /**
   * The sort keys after a press on a column's header: its key goes from ascending to descending
   * to none; without {@code add} it is the only key, with it the others stay and a new key comes
   * last.
   */
  static List<SortKey> nextSort(List<SortKey> keys, int column, boolean add) {
    List<SortKey> next = new ArrayList<>();
    SortKey found = null;
    for (SortKey key : keys) {
      if (key.column() == column) {
        found = key;
      } else if (add) {
        next.add(key);
      }
    }
    if (found == null) {
      next.add(new SortKey(column, false));
    } else if (!found.descending()) {
      int at = add ? keys.indexOf(found) : 0;
      next.add(Math.min(at, next.size()), new SortKey(column, true));
    }
    return List.copyOf(next);
  }

  /** The strip at a column's right edge that resizes it, and fits it on a double press. */
  private static El edge(Build b, int c, El line) {
    Theme theme = b.theme;
    Theme.Grid g = b.g;
    Column column = b.columns.get(c);
    Resize onResize = b.o.onResize;
    Selection sel = b.sel;
    // The edge goes to the handler of the view the drag began in, with the width of then.
    return el().key("resize-" + c)
        .role("separator")
        .label(b.texts.resize(column.title()))
        .absolute(b.xs[c + 1] - g.handle() / 2, 0)
        .size(g.handle(), b.headerHeight)
        .cursor(Cursor.EW_RESIZE)
        .whenHovered(e -> line.fill(theme.border().strong()))
        .whenPressed(e -> line.fill(theme.accent().color()))
        .onDrag(d -> {
          if (b.o.fit != null) {
            b.o.fit.byHand.add(full(b, c)); // a fit still to come leaves it
          }
          onResize.resize(
              c,
              d.phase() == Drag.Phase.CANCEL
                  ? column.width()
                  : Math.max(column.width() + d.dx(), g.minColumn()));
          if (sel != null && c >= b.frozen && d.phase() != Drag.Phase.CANCEL) {
            sel.moves++; // the edge stays in view while it is dragged beyond the grid's side
            sel.edgeColumn = c;
          }
        })
        .onPress(clicks -> {
          if (clicks == 2) {
            if (b.o.fit != null) {
              b.o.fit.byHand.add(full(b, c));
            }
            onResize.resize(c, fit(b, c));
          }
        });
  }

  /** A column's index among all columns, which a {@link Layout} may hide some of. */
  private static int full(Build b, int c) {
    return b.o.full == null ? c : b.o.full[c];
  }

  /** Whether a cell is a new row's without a value ({@link GridChanges#hasValue}). */
  static boolean noValue(Build b, int row, int c) {
    return b.o.changes != null && !b.o.changes.hasValue(row, full(b, c));
  }

  /**
   * What a cell whose text is null shows: {@link Options#nullShown}, or {@link
   * Options#noValueText}.
   */
  static String nullText(Build b, int row, int c) {
    return noValue(b, row, c) ? b.o.noValueText : b.o.nullShown;
  }

  /**
   * Adds what fits the columns while a fit is due: an empty element whose size handler runs in
   * the frame that builds it, after layout, when the rows that exist are known. It is keyed by
   * the rows the fit last looked at, or the grid built since, and how many of them are loaded, so
   * that a grid waiting for its rows is told again when they arrive, and not on the frames between.
   */
  private static void fitting(Build b, El content) {
    Fit fit = b.o.fit;
    boolean due = fit.pending;
    for (int c = 0; !due && c < b.columns.size(); c++) {
      Float width = fit.hidden.get(full(b, c));
      due = width != null && width == b.columns.get(c).width();
    }
    if (!due || b.rowCount == 0) {
      return; // headers alone are no reason to fit
    }
    El.RowsHandler onRows = GridFind.onRows(b);
    if (onRows != null) {
      b.body.onRowsBuilt((first, last) -> {
        fit.first = first; // the fit waits for these rows now, not for those it saw
        fit.last = last;
        onRows.accept(first, last);
      });
    }
    int loaded = 0;
    for (int i = Math.max(fit.first, 0); i <= Math.min(fit.last, b.rowCount - 1); i++) {
      loaded += b.o.loaded == null || b.o.loaded.test(i) ? 1 : 0;
    }
    content.child(el().key("fit-" + fit.first + "-" + loaded)
        .absolute(0, 0)
        .size(0, 0)
        .onResize((width, height) -> fitNow(b)));
  }

  /** Fits the columns that are due for the loaded rows that exist, if any is. */
  private static void fitNow(Build b) {
    Fit fit = b.o.fit;
    int[] rows = existing(b);
    fit.first = rows[0];
    fit.last = rows[1];
    boolean any = false;
    for (int i = rows[0]; !any && i <= Math.min(rows[1], b.rowCount - 1); i++) {
      any = !b.pending(i) && (b.o.loaded == null || b.o.loaded.test(i));
    }
    if (!any) {
      return; // the first page is on its way
    }
    fitColumns(b, rows, c -> {
      int full = full(b, c);
      Float then = fit.hidden.remove(full);
      return fit.pending
          ? !fit.byHand.contains(full)
          : then != null && then == b.columns.get(c).width();
    });
    if (fit.pending && b.o.layout != null) {
      for (int c = 0; c < b.all.size(); c++) {
        if (b.o.layout.isHidden(c)) {
          fit.hidden.put(c, b.all.get(c).width());
        }
      }
    }
    fit.pending = false;
  }

  /**
   * The width that shows the column's header and the cells of its rows that exist whole: their
   * icons, title, type, sort mark, funnel, text and details, shaped as the window shapes them.
   */
  static float fit(Build b, int c) {
    int[] rows = existing(b);
    Shaping shaping = shaping(b);
    float width = fit(b, c, rows[0], rows[1], shaping);
    float room =
        b.grid.width() - b.room - b.xs[b.columns.size()] + b.columns.get(c).width();
    return withType(b, c, shaping, width, room - width);
  }

  /** Gives every shown column the width {@link #fit} gives it, in one handler. */
  static void fitAll(Build b) {
    fitColumns(b, existing(b), c -> true);
  }

  /** Measure the cells once. With adaptive headers, spend only the space left on whole types. */
  private static void fitColumns(Build b, int[] rows, IntPredicate due) {
    Shaping shaping = shaping(b);
    float[] widths = new float[b.columns.size()];
    float spare = b.grid.width() - b.numbers - b.room;
    for (int c = 0; c < widths.length; c++) {
      widths[c] = due.test(c) ? fit(b, c, rows[0], rows[1], shaping) : Float.NaN;
      spare -= Float.isNaN(widths[c]) ? b.columns.get(c).width() : widths[c];
    }
    for (int c = 0; c < widths.length; c++) {
      if (!Float.isNaN(widths[c])) {
        float fitted = withType(b, c, shaping, widths[c], spare);
        spare -= fitted - widths[c];
        if (fitted != b.columns.get(c).width()) {
          b.o.onResize.resize(c, fitted);
        }
      }
    }
  }

  private static float withType(Build b, int c, Shaping shaping, float width, float spare) {
    if (!b.o.adaptiveHeaders || spare <= 0 || b.columns.get(c).typeName() == null) {
      return width;
    }
    float whole = (float) Math.ceil(headerWidth(b, c, shaping, true))
        + 2 * b.theme.space().s()
        + b.theme.size().stroke();
    return whole <= width + spare && whole <= b.g.maxColumn() ? Math.max(width, whole) : width;
  }

  /** {@link #fit} for the loaded rows from {@code first} to {@code last}, shaped so. */
  private static float fit(Build b, int c, int first, int last, Shaping shaping) {
    Theme theme = b.theme;
    Column column = b.columns.get(c);
    float widest = headerWidth(b, c, shaping, !b.o.adaptiveHeaders);
    Header figure = b.o.headers.get(full(b, c));
    if (figure != null) {
      float line = figure.samples() == null || b.o.distributions.containsKey(full(b, c))
          ? 0
          : theme.space().s() + theme.size().control();
      widest = Math.max(
          widest,
          natural(Metric.figure(theme, Label.Variant.STRONG, figure.value(), figure.color()))
              + line);
    }
    Theme.TextStyle style = column.mono() ? theme.type().mono() : theme.type().body();
    java.util.Set<String> seen = new java.util.HashSet<>(); // cells repeat: shape each once
    // Once the rounded width reaches maxColumn, no row can widen the column.
    float most = b.g.maxColumn() - 2 * theme.space().s() - theme.size().stroke();
    float actionSpace = column.actionSpace(theme);
    boolean treeColumn = c == 0 && b.o.tree != null;
    int maxDepth = treeColumn ? Tree.deepest(theme, b.g.maxColumn()) : 0;
    for (int i = first; i <= last && Math.ceil(widest) < most; i++) {
      if (i >= b.rowCount || b.pending(i) || b.o.loaded != null && !b.o.loaded.test(i)) {
        continue;
      }
      String value = column.cell().apply(i);
      CellIcon icon = column.cellIcon() == null ? null : column.cellIcon().apply(i);
      String detail = column.detail() == null ? null : column.detail().apply(i);
      float width = actionSpace;
      int parts = 0;
      if (treeColumn) {
        int shown = Math.min(b.o.tree.depth(i), maxDepth);
        width += shown * theme.space().l() + theme.space().xl();
        parts++;
      }
      if (icon != null) {
        width += theme.size().icon();
        parts++;
      }
      if (icon == null || !icon.alone()) {
        String shown = shown(value == null ? nullText(b, i, c) : value);
        boolean badge = b.o.nullBadge && value == null;
        // A badge's text is told apart from the same plain text by a character no cell shows.
        if (!treeColumn
            && icon == null
            && detail == null
            && !seen.add(badge ? "\n" + shown : shown)) {
          continue; // a text alone that was measured
        }
        width += badge
            ? width(theme.badge().text(), shown, shaping) + 2 * theme.space().s()
            : width(style, shown, shaping);
        parts++;
      }
      if (detail != null) {
        width += width(style, shown(detail), shaping);
        parts++;
      }
      widest = Math.max(widest, width + Math.max(parts - 1, 0) * theme.space().s());
    }
    float width =
        (float) Math.ceil(widest) + 2 * theme.space().s() + theme.size().stroke();
    float maximum = Math.max(b.g.minColumn(), b.g.maxColumn());
    float minimum = Math.min(b.g.minColumn() + actionSpace, maximum);
    return Math.clamp(width, minimum, maximum);
  }

  /** The first and the last row that exist: those built, or before they are, those in view. */
  private static int[] existing(Build b) {
    El body = b.body;
    int built = body.children().size();
    if (built > 0) {
      return new int[] {body.firstRow(), body.firstRow() + built - 1};
    }
    float high = b.g.rowHeight();
    int top = (int) Math.floor(body.scrollY() / high);
    int bottom = top + (int) Math.ceil(body.height() / high);
    return new int[] {Math.max(0, top - 3), Math.min(b.rows - 1, bottom + 3)};
  }

  /** How text is shaped: at a scale, falling back to the system's fonts or not. */
  private record Shaping(float scale, boolean systemFonts) {
    static Shaping of(WindowState window) {
      return new Shaping(window.scale(), window.systemFonts());
    }
  }

  /**
   * How the window shaped the header's text, which a handler cannot learn from {@link
   * WindowState#CURRENT}; at a scale of 1 without the system's fonts before layout.
   */
  private static Shaping shaping(Build b) {
    Text probe = b.probe == null ? null : b.probe.text();
    return probe == null ? new Shaping(1, false) : new Shaping(probe.scale(), probe.systemFonts());
  }

  /** The width of a text on one line in a style, in logical pixels, shaped so. */
  private static float width(Theme.TextStyle style, String text, Shaping shaping) {
    Font font = style.font().get();
    float scale = shaping.scale();
    return (shaping.systemFonts() ? font.withSystemFonts() : font)
            .shape(text, style.size(), scale)
            .width()
        / scale;
  }

  private static int sortIndex(Build b, int column) {
    for (int i = 0; i < b.o.sort.size(); i++) {
      if (b.o.sort.get(i).column() == column) {
        return i;
      }
    }
    return -1;
  }

  /** The width of a header cell's content when nothing is cut short, shaped so. */
  private static float headerWidth(Build b, int c, Shaping shaping, boolean withType) {
    Theme theme = b.theme;
    Column column = b.columns.get(c);
    float width = width(theme.type().strong(), column.title(), shaping);
    if (column.icon() != null) {
      width += theme.size().icon() + theme.space().s();
    }
    if (withType && column.typeName() != null) {
      width += theme.space().s() + width(theme.type().body(), column.typeName(), shaping);
    }
    int at = sortIndex(b, c);
    if (at >= 0) {
      width += b.g.mark() + theme.space().xs();
      if (b.o.sort.size() > 1) {
        String rank = b.o.adaptiveHeaders ? String.valueOf(at + 1) : "9";
        width += theme.space().xs() + width(theme.type().body(), rank, shaping);
      }
    }
    if (b.filtering(c) && GridFilter.set(b, c)) {
      // The spacer beside an active filter has a gap on each side.
      width += theme.size().icon() + theme.space().xs() * (b.o.adaptiveHeaders ? 2 : 1);
    }
    return width;
  }

  /**
   * Whether the type of a column with one fits its header cell well enough to show: whole, or cut
   * short after at least its first character. With less room it would be an ellipsis alone, or a
   * part of one, so it gives way entirely and the tooltip names it.
   */
  private static boolean typeFits(Build b, int c) {
    Theme theme = b.theme;
    String type = b.columns.get(c).typeName();
    float room =
        b.columns.get(c).width() - theme.size().stroke() - 2 * theme.space().s();
    Shaping shaping = Shaping.of(WindowState.CURRENT.get());
    if (b.o.adaptiveHeaders) {
      return headerWidth(b, c, shaping, true) <= room;
    }
    float whole = natural(Label.label(Label.Variant.MUTED, type));
    float left = room - headerWidth(b, c, shaping, false) - theme.space().s();
    if (left >= whole) {
      return true;
    }
    String least = TextSizing.least(type);
    return !least.equals(type) && left >= natural(Label.label(Label.Variant.MUTED, least));
  }

  /** The width a text element takes on one line, in logical pixels. */
  static float natural(El text) {
    return TextSizing.natural(text);
  }

  // Rows

  private static El dataRow(Build b, int i, float from, float to) {
    Theme theme = b.theme;
    Theme.Grid g = b.g;
    Selection sel = b.sel;
    if (sel != null && b.o.rowKey != null) {
      sel.recordKey(i, Selection.keyAt(b.o.rowKey, b.rowCount, i));
    }
    boolean append = i >= b.rowCount; // the empty row after the last, to add one
    boolean pending = b.pending(i);
    boolean loaded = append || pending || b.o.loaded == null || b.o.loaded.test(i);
    boolean rowSelected = sel != null && !b.cells && sel.isRowSelected(i);
    boolean showActions = sel != null && (rowSelected || b.cells && sel.hasSelectedRow(i));
    Status status =
        append || pending || b.o.rowStatus == null ? Status.UNCHANGED : b.o.rowStatus.apply(i);
    RowStyle style =
        !loaded || append || pending || b.o.rowStyle == null ? null : b.o.rowStyle.apply(i);
    int fill = rowSelected ? b.selectionFill() : i % 2 == 0 ? g.row() : g.stripe();
    if (!rowSelected && style == RowStyle.CATEGORY) {
      fill = g.header();
    } else if (!rowSelected && style == RowStyle.GROUP) {
      fill = over(fill, theme.surface().hover());
    }
    if (!rowSelected && (status == Status.NEW || status == Status.DELETED)) {
      fill = over(fill, status == Status.NEW ? g.added() : g.deleted()); // the selection wins
    }
    float stroke = theme.size().stroke();
    // A hairline along the bottom, its border, which the cells end above.
    El r = row()
        .key("row-" + i)
        .role("row")
        .fill(fill)
        .selected(rowSelected)
        .current(sel != null && !b.cells && sel.row() == i)
        .border(
            0,
            0,
            stroke,
            0,
            style == null ? theme.border().row() : theme.border().strong());
    if (b.o.tree != null && !append) {
      Tree.Rows<?> tree = b.o.tree;
      r.level(tree.depth(i) + 1);
      if (tree.pending(i) instanceof Tree.Children.Failed<?>) {
        r.position(1, 1);
      } else if (!pending) {
        r.position(tree.positions[i], tree.sizes[i]);
        if (!tree.isLeaf(i)) {
          r.expanded(tree.isOpen(i));
        }
      }
    }
    if (status != Status.UNCHANGED) {
      r.value(statusName(status));
    }
    int n = b.columns.size();
    int first = n;
    int last = -1;
    for (int c = b.frozen; c < n; c++) {
      if (b.xs[c + 1] > from && b.xs[c] < to) {
        first = Math.min(first, c);
        last = c;
      }
    }
    if (first < n) {
      r.padding(0, 0, 0, b.xs[first]);
    }
    List<El> pinned = new ArrayList<>(); // with the row's fill, which hovering changes
    List<El> hiddenActions =
        new ArrayList<>(); // actions of an unselected row, shown on hover/focus
    for (int c = first; c <= last; c++) {
      r.children(
          cell(b, i, c, loaded, fill, status, style, showActions, pinned, hiddenActions),
          line(theme, b.o.columnLines));
    }
    // The editor lies over the cells, and the frozen ones over it unless it is one of them; it is
    // there wherever its cell is, also scrolled out of the part the row was built for.
    boolean editing = sel != null && sel.edit.row == i && b.edits;
    if (editing && sel.edit.column >= b.frozen) {
      r.child(GridEdit.editor(b, sel.edit.column));
    }
    if (b.numbers > 0) {
      // The numbers lie on the row's fill, which they need over the cells scrolled under them.
      String shown = append ? "*" : status == Status.NEW ? "+" : String.valueOf(i + 1);
      El number = cellBox(theme, Align.RIGHT, b.numbers)
          .key("number-" + i)
          .role("rowheader")
          .fill(fill)
          .child(number(theme, shown));
      pinned.add(number);
      if (sel != null) {
        number.onPointerDown(
            (clicks, modifiers) -> down(b, i, Math.max(sel.column(), 0), true, clicks, modifiers));
        if (b.o.menu != null) {
          Menu.State menu = b.o.menu;
          number.onSecondaryPress((x, y) -> {
            sel.menuAt(b, i, -1);
            menu.openAt(x, y);
          });
        }
      }
      // The lines in the frozen part are filled, so that nothing scrolled under it shows.
      El after = line(theme, b.o.columnLines);
      if (!b.o.columnLines) {
        after.fill(fill);
        pinned.add(after);
      }
      r.children(pinRow(b, number, 0), pinRow(b, after, b.numbers - stroke));
    }
    for (int c = 0; c < b.frozen; c++) {
      El cell = cell(b, i, c, loaded, fill, status, style, showActions, pinned, hiddenActions);
      if (cell.fill() == 0) {
        cell.fill(fill);
        pinned.add(cell);
      }
      boolean showLine = c == b.frozen - 1 || b.o.columnLines;
      El after = line(theme, showLine);
      if (c < b.frozen - 1 && !showLine) {
        after.fill(fill);
        pinned.add(after);
      }
      r.children(pinRow(b, cell, b.xs[c]), pinRow(b, after, b.xs[c + 1] - stroke));
    }
    if (editing && sel.edit.column < b.frozen) {
      r.child(GridEdit.editor(b, sel.edit.column));
    }
    if (status != Status.UNCHANGED) { // the mark at the start, over the numbers or first cell
      r.child(pinRow(
          b, el().key("mark").w(theme.size().indicator()).fill(markColor(theme, status)), 0));
    }
    if (style == RowStyle.CATEGORY && status == Status.UNCHANGED) {
      r.child(
          pinRow(b, el().w(theme.size().indicator()).fill(theme.accent().edge()).inert(), 0));
    }
    if (rowSelected) {
      return r;
    }
    int hovered = over(fill, theme.surface().hover());
    r.whenHovered(e -> {
      e.fill(hovered);
      pinned.forEach(p -> p.fill(hovered));
      hiddenActions.forEach(a -> a.opacity(1));
    });
    if (!hiddenActions.isEmpty()) {
      r.whenFocusWithin(e -> hiddenActions.forEach(a -> a.opacity(1)));
    }
    return r;
  }

  /** The tint behind a match of the find bar: the current one's, or the others'. */
  private static int findTint(Theme theme, boolean current) {
    return current ? theme.code().current() : theme.code().match();
  }

  private static El cell(
      Build b,
      int i,
      int c,
      boolean loaded,
      int rowFill,
      Status row,
      RowStyle style,
      boolean showActions,
      List<El> pinned,
      List<El> hiddenActions) {
    Theme theme = b.theme;
    Selection sel = b.sel;
    Column column = b.columns.get(c);
    El box = cellBox(theme, column.align(), column.width())
        .key("cell-" + i + "-" + c)
        .role("gridcell")
        .position(c + 1, b.columns.size());
    boolean append = i >= b.rowCount;
    boolean pending = b.pending(i);
    boolean treeCell = c == 0 && b.o.tree != null && !append;
    Status status = append || pending || b.o.cellStatus == null || row == Status.DELETED
        ? Status.UNCHANGED
        : b.o.cellStatus.status(i, c);
    if (row == Status.NEW && status != Status.ERROR) {
      status = Status.UNCHANGED; // the new row's tint covers its cells; a failed one shows
    }
    String value = loaded && !append && !pending ? column.cell().apply(i) : null;
    boolean cursorCell = sel != null && sel.row() == i && sel.column() == c;
    Search.Matches findMatches = GridFind.cellMatches(b, loaded, append, value, cursorCell);
    boolean currentMatch = findMatches != null && cursorCell;
    boolean selected = b.cells && sel.contains(i, c);
    boolean ring = b.cells && sel.row() == i && sel.column() == c && b.focused[0];
    float border = 0;
    if (b.cells) {
      boolean cursor = sel.row() == i && sel.column() == c;
      box.selected(selected).current(cursor);
      if (selected) {
        box.fill(b.selectionFill());
      }
    }
    if (b.cells
        && b.o.highlightCrosshair
        && !selected
        && sel.row() >= 0
        && sel.row() < b.rows
        && sel.column() >= 0
        && sel.column() < b.columns.size()
        && (sel.row() == i || sel.column() == c)
        && row == Status.UNCHANGED
        && status == Status.UNCHANGED) {
      box.fill(over(rowFill, theme.surface().hover()));
    }
    if (ring || currentMatch) {
      border = b.g.cursorWidth();
      box.border(border, ring ? b.g.cursor() : theme.accent().edge())
          .radius(theme.radius().small())
          .padding(0, Math.max(theme.space().s() - border, 0));
    }
    if (status == Status.CHANGED || status == Status.ERROR) {
      box.value(statusName(status));
      if (!selected && (b.cells || sel == null || !sel.isRowSelected(i))) { // the selection wins
        box.fill(over(rowFill, status == Status.CHANGED ? b.g.changed() : b.g.error()));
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
    if (sel != null
        && sel.edit.refused != null
        && sel.edit.refusedRow == i
        && sel.edit.refusedColumn == c) {
      // A switch that was refused: the edge and the message of a refused editor.
      border = b.g.cursorWidth();
      box.invalid(true)
          .border(border, theme.status().danger())
          .radius(theme.radius().small())
          .padding(0, Math.max(theme.space().s() - border, 0))
          .overlay(GridEdit.alert(theme, sel.edit.refused)
              .side(Side.BOTTOM, Style.Align.START, theme.space().xs()));
    }
    if (value != null
        && !b.o.fills.isEmpty()
        && status == Status.UNCHANGED
        && row == Status.UNCHANGED) {
      GridFill fill = b.o.fills.get(full(b, c));
      if (fill != null) {
        fill.draw(
            theme,
            box,
            i,
            box.fill() != 0 ? box.fill() : rowFill,
            selected || !b.cells && sel != null && sel.isRowSelected(i));
      }
    }
    float pad = theme.space().s();
    float treeBefore = 0;
    if (!treeCell && c == 0 && b.o.indent != null && loaded && !append && !pending) {
      int depth = Math.clamp(b.o.indent.applyAsInt(i), 0, Tree.deepest(theme, column.width()));
      treeBefore = depth * theme.space().l();
      float edge = Math.max(pad - border, 0);
      box.padding(0, edge, 0, edge + treeBefore).justify(Style.Content.START);
    }
    if (treeCell) {
      Tree.Rows<?> tree = b.o.tree;
      float rowHeight = b.g.rowHeight() - theme.size().stroke();
      float cellWidth = Math.max(column.width() - theme.size().stroke(), 0);
      float indent = theme.space().l();
      float mark = theme.space().xl();
      int shown = Math.min(tree.depth(i), Tree.deepest(theme, cellWidth));
      float edge = Math.max(pad - border, 0);
      box.padding(0, edge, 0, edge + shown * indent).gap(pad).justify(Style.Content.START);
      if (shown > 0) {
        box.child(Tree.guides(theme, shown, edge, mark, indent, rowHeight));
      }
      if (pending) {
        box.child(el().w(mark).shrink(0));
        Tree.Children<?> children = tree.pending(i);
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
        boolean leaf = tree.isLeaf(i);
        boolean open = tree.isOpen(i);
        Runnable toggle = leaf || b.o.onToggle == null
            ? null
            : () -> {
              if (sel != null && sel.isEditing()) {
                return;
              }
              if (sel != null) {
                change(b, () -> sel.select(i, 0, false));
              }
              b.o.onToggle.toggle(i, !open);
            };
        El handle = Tree.handle(theme, leaf, open, Integer.toString(i), rowHeight, toggle);
        if (toggle != null) {
          handle.onPointerDown((clicks, modifiers) -> {
            if (sel != null) {
              sel.edit.clearRefused();
              sel.pressedCell = false;
            }
          });
        }
        box.child(handle);
        treeBefore = shown * indent + mark + pad;
      }
    }
    El view =
        loaded && !append && !pending && column.view() != null ? column.view().apply(i) : null;
    CellIcon icon = view == null && loaded && !append && !pending && column.cellIcon() != null
        ? column.cellIcon().apply(i)
        : null;
    String detail = view == null && loaded && !append && !pending && column.detail() != null
        ? column.detail().apply(i)
        : null;
    if (detail != null && status != Status.CHANGED && status != Status.ERROR) {
      box.value(tip(detail)); // a change says itself there, and the detail's text alone says it
    }
    boolean alone = icon != null && icon.alone();
    boolean right = !treeCell && column.align() == Align.RIGHT;
    float actionSpace = column.actionSpace(theme);
    boolean hideActions =
        actionSpace > 0 && column.width() - treeBefore < b.g.minColumn() + actionSpace;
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
        box.label(value == null ? nullText(b, i, c) : tip(value));
        if (findMatches != null) {
          box.fill(over(box.fill() != 0 ? box.fill() : rowFill, findTint(theme, currentMatch)));
        }
        shieldControls(view, sel);
        box.child(view);
      } else {
        String shown = shown(value == null ? nullText(b, i, c) : value);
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
          if (b.o.nullBadge && value == null) {
            text = El.text(shown)
                .font(theme.badge().text().font().get())
                .fontSize(theme.badge().text().size())
                .color(theme.text().muted())
                .ellipsis()
                .minSize(0, 0);
            float pillH =
                Math.min(theme.badge().row(), b.g.rowHeight() - theme.space().s());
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
                value == null || row == Status.DELETED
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
          if (row == Status.DELETED) { // struck through, a line as the text is wide
            float before = treeBefore + (icon == null ? 0 : theme.size().icon() + pad);
            float width = Math.min(natural(text), room - detailWidth);
            float x = right
                ? column.width() - theme.size().stroke() - pad - actionSpace - width
                : pad + before;
            box.child(
                el().absolute(x, Math.round((b.g.rowHeight() - theme.size().stroke()) / 2))
                    .size(Math.max(width, 0), theme.size().stroke())
                    .fill(theme.text().muted()));
          }
        } else {
          // What the icon stands for, in a dump.
          box.label(value == null ? nullText(b, i, c) : tip(value));
          if (findMatches != null) {
            box.fill(over(box.fill() != 0 ? box.fill() : rowFill, findTint(theme, currentMatch)));
          }
        }
        if (more != null && !right) {
          box.child(more);
        }
      }
      El actions =
          hideActions || column.actions() == null ? null : column.actions().apply(i);
      if (actions != null) {
        shieldControls(actions, sel);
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
        if (sel != null) { // a press between the actions or on a disabled one acts on nothing
          slot.onPointerDown((clicks, modifiers) -> sel.pressedCell = false);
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
    if (sel != null) {
      box.onPointerDown((clicks, modifiers) -> down(b, i, c, false, clicks, modifiers));
      if (b.o.menu != null) {
        Menu.State menu = b.o.menu;
        box.onSecondaryPress((x, y) -> {
          sel.menuAt(b, i, c); // before onSelect, which may change the rows
          if (!sel.contains(i, c)) {
            change(b, () -> sel.select(i, c, false));
          }
          menu.openAt(x, y);
        });
      }
    }
    String error =
        status == Status.ERROR && b.o.cellError != null ? b.o.cellError.message(i, c) : null;
    String told = icon == null ? null : icon.tooltip();
    // What is wrong first, then what the icon says, then what the column says once it is due.
    String own = lines(error, told);
    IntFunction<String> tooltips = loaded && !append && !pending ? column.cellTooltip() : null;
    if (valueText != null || alone || own != null || tooltips != null) {
      // The icon's own tooltip, else the text an icon alone stands for, and the bounded text where
      // the column or SHOWN cuts it short, with the detail where that or the detail is cut.
      String whole = value == null ? nullText(b, i, c) : value;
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
        String said = lines(own, tooltips == null ? null : tooltips.apply(i));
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
  private static void shieldControls(El el, Selection sel) {
    El.PressAtHandler own = el.onPointerDown();
    if (own != null || el.onPress() != null || el.onDrag() != null) {
      el.onPointerDown((clicks, modifiers, x, y) -> {
        if (sel != null) {
          sel.pressedCell = false;
        }
        if (own != null) {
          own.press(clicks, modifiers, x, y);
        }
      });
    }
    for (El child : el.children()) {
      shieldControls(child, sel);
    }
  }

  /** Both texts on lines of their own, or the one that is not null. */
  private static String lines(String first, String second) {
    return first == null ? second : second == null ? first : first + "\n" + second;
  }

  /** A status as a tree dump says it: {@code changed}, {@code new}, {@code deleted}, {@code error}. */
  static String statusName(Status status) {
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

  /** Places an element of a frozen column: at {@code x}, as tall as the row, kept from scrolling. */
  private static El pin(Build b, El el, float x) {
    return el.absolute(x, 0).h(b.g.rowHeight()).fixedX();
  }

  /** {@link #pin} in a row, above the row's hairline. */
  private static El pinRow(Build b, El el, float x) {
    return pin(b, el, x).h(b.g.rowHeight() - b.theme.size().stroke());
  }

  // Selection by pointer

  private static void down(Build b, int row, int column, boolean rows, int clicks, int modifiers) {
    Selection sel = b.sel;
    sel.edit.clearRefused();
    sel.pressedCell = true;
    if (sel.isEditing()) {
      return; // the press handed the value on, and the app refused it: the editor stays
    }
    change(b, () -> {
      if ((modifiers & Key.CONTROL) != 0) {
        sel.toggle(row, column, rows);
      } else if ((modifiers & Key.SHIFT) != 0) {
        sel.extend(row, column, rows);
      } else {
        sel.select(row, column, rows);
      }
    });
    if (clicks == 2 && modifiers == 0) {
      if (!rows && b.edits && GridEdit.editable(b, row, column)) {
        GridEdit.start(b, row, column, null, false);
      } else if (!rows && b.o.onEdit != null && row < b.rowCount && !b.pending(row)) {
        b.o.onEdit.accept(row, column);
      } else if (opens(b, row)) {
        b.o.onActivate.accept(row);
      }
    }
  }

  /** Whether Enter or a double press on {@code row} opens it through {@link Options#onActivate}. */
  private static boolean opens(Build b, int row) {
    return b.o.onActivate != null
        && row >= 0
        && row < b.rowCount
        && !b.pending(row)
        && (b.o.loaded == null || b.o.loaded.test(row));
  }

  /** Extends the selection to the cell under the pointer, whose movement may scroll the grid. */
  private static void drag(Build b, Drag d) {
    Selection sel = b.sel;
    if (!sel.pressedCell
        || d.phase() == Drag.Phase.CANCEL
        || b.rows == 0
        || b.columns.isEmpty()
        || sel.isEditing()) {
      return;
    }
    int row = (int) Math.clamp(Math.floor(d.y() / b.g.rowHeight()), 0, (double) b.rows - 1);
    // In the content: over a frozen column while the rest is scrolled, that is the column under
    // it, so the grid scrolls back first.
    int column = b.columns.size() - 1;
    for (int c = 0; c < b.columns.size(); c++) {
      if (d.x() < b.xs[c + 1]) {
        column = c;
        break;
      }
    }
    int to = column;
    change(
        b,
        () -> sel.extend(row, to, !sel.ranges.isEmpty() && sel.ranges.getLast().wholeRows()));
  }

  /**
   * Changes the selection, scrolls what it moves the cursor to into view, and tells the app if it
   * changed.
   */
  static void change(Build b, Runnable change) {
    Selection sel = b.sel;
    List<Object> before = sel.snapshot();
    List<Object> kept = sel.keptAt;
    boolean followed = sel.followed;
    change.run();
    sel.keptAt =
        kept; // the grid's own moves follow the rows where they left the selection as it was
    sel.followed = followed; // and one that changes nothing still tells what follow moved
    if (!before.equals(sel.snapshot())) {
      sel.moves++;
      sel.edgeColumn = -1;
      sel.start = false;
      sel.followed = false; // told now, with what follow moved
      if (b.o.onSelect != null) {
        if (b.o.missingRow != MissingRow.NEAREST && b.o.rowKey != null && sel.row >= 0) {
          // The handler may filter the row out before the next build can remember its key.
          int count = b.o.rowsNow.getAsInt();
          sel.keep(b.o.rowKey, count, count + (b.o.appendRow ? 1 : 0), b.g.rowHeight());
        }
        b.o.onSelect.run();
      }
    }
  }

  /** Keeps the cursor's column, or a resized column's edge, in view while they move. */
  private static void reveal(Build b) {
    Selection sel = b.sel;
    if (sel == null) {
      return;
    }
    int n = b.columns.size();
    float fixed = b.fixedWidth();
    if (sel.edgeColumn >= b.frozen && sel.edgeColumn < n) {
      float edge = b.xs[sel.edgeColumn + 1];
      b.grid.reveal(
          sel.moves, edge - fixed - b.g.handle(), 0, fixed + 2 * b.g.handle() + b.room, 0);
    } else if (sel.start) {
      b.grid.reveal(sel.moves, 0, 0, fixed, 0);
    } else if ((b.cells || b.o.find != null && b.o.find.revealMoves == sel.moves)
        && sel.column() >= b.frozen
        && sel.column() < n) {
      float left = b.xs[sel.column()] - fixed; // clear of the frozen part and the rows' bar
      b.grid.reveal(sel.moves, left, 0, b.xs[sel.column() + 1] + b.room - left, 0);
    }
  }

  // Keys

  private static boolean key(Build b, Key k) {
    if (GridFind.focused(b)) { // the find bar's key: the app's, not the grid's
      return false;
    }
    Selection sel = b.sel;
    int n = b.columns.size();
    int mods = k.modifiers();
    sel.edit.clearRefused();
    if (sel.isEditing()) {
      // What the editor left goes on and moves nothing here; before the editor has the focus,
      // in the frame that opened it, or while its row is scrolled away, its keys come here.
      return GridEdit.editKey(b, k);
    }
    if (GridEdit.gridKey(b, k)) {
      return true;
    }
    if (GridFind.gridKey(b, k)) {
      return true;
    }
    if (b.o.adaptiveHeaders && mods == Key.ALT && k.name().equals("ArrowUp") && n > 0) {
      sel.headerInfo.open();
      return true;
    }
    if (mods == Key.ALT
        && k.name().equals("ArrowDown")
        && n > 0
        && b.filtering(Math.clamp(sel.column(), 0, n - 1))) {
      GridFilter.open(b, Math.clamp(sel.column(), 0, n - 1));
      return true;
    }
    if ((mods & (Key.ALT | Key.META)) != 0 || b.rows == 0 || n == 0) {
      return false;
    }
    boolean shift = (mods & Key.SHIFT) != 0;
    boolean control = (mods & Key.CONTROL) != 0;
    String name = k.name();
    if (control && !shift && (name.equals("C") || name.equals("Insert")) && b.o.clipboard != null) {
      run(b, Command.COPY);
      return true;
    }
    if (control && !shift && name.equals("A") && canRun(b, Command.SELECT_ALL)) {
      run(b, Command.SELECT_ALL);
      return true;
    }
    if (mods == 0
        && (name.equals("Enter") || name.equals("F2"))
        && b.o.onEdit != null
        && sel.row() >= 0
        && sel.row() < b.rowCount
        && !b.pending(sel.row())) {
      b.o.onEdit.accept(sel.row(), Math.clamp(sel.column(), 0, n - 1));
      return true;
    }
    if (mods == 0 && name.equals("Enter") && opens(b, sel.row())) {
      b.o.onActivate.accept(sel.row());
      return true;
    }
    if (control && !shift && name.equals("V") || shift && !control && name.equals("Insert")) {
      return false; // pasting is the editing's, when it pastes
    }
    boolean ends = name.equals("Home") || name.equals("End");
    if (control && !ends) {
      return false;
    }
    float rowHeight = b.g.rowHeight();
    int page = Math.max(1, (int) ((b.body.height() - b.body.coverY()) / rowHeight));
    boolean has = sel.row() >= 0 && sel.row() < b.rows;
    int inView = Math.clamp((long) Math.ceil(b.body.scrollY() / rowHeight), 0, b.rows - 1);
    int row = has ? sel.row() : inView;
    int column = Math.clamp(sel.column(), 0, n - 1);
    int step = has ? 1 : 0;
    switch (name) {
      case "ArrowUp" -> row -= step;
      case "ArrowDown" -> row += step;
      case "PageUp" -> row -= has ? page : 0;
      case "PageDown" -> row += has ? page : 0;
      case "ArrowLeft", "ArrowRight" -> {
        if (mods == 0 && b.o.tree != null && has && row < b.rowCount && (!b.cells || column == 0)) {
          Tree.Rows<?> tree = b.o.tree;
          boolean pending = tree.pending(row) != null;
          boolean leaf = !pending && tree.isLeaf(row);
          boolean open = !pending && tree.isOpen(row);
          if (name.equals("ArrowRight")) {
            if (!pending && !leaf && !open && b.o.onToggle != null) {
              b.o.onToggle.toggle(row, true);
              return true;
            }
            if (!pending
                && open
                && row + 1 < b.rowCount
                && tree.depth(row + 1) > tree.depth(row)
                && tree.node(row + 1) != null) {
              row++;
              break;
            }
          } else {
            if (!pending && open && b.o.onToggle != null) {
              b.o.onToggle.toggle(row, false);
              return true;
            }
            int parent = tree.parentRow(row);
            if (parent != row) {
              row = parent;
              break;
            }
          }
        }
        if (!b.cells) {
          return false;
        }
        column += name.equals("ArrowLeft") ? -step : step;
      }
      case "Home", "End" -> {
        boolean home = name.equals("Home");
        if (!b.cells || control) {
          row = home ? 0 : b.rows - 1;
        }
        if (b.cells) {
          column = home ? 0 : n - 1;
        }
      }
      default -> {
        return false;
      }
    }
    int r = Math.clamp(row, 0, b.rows - 1);
    int c = Math.clamp(column, 0, n - 1);
    change(b, () -> {
      if (shift) {
        sel.extend(r, c);
      } else {
        sel.select(r, c);
      }
    });
    // A frozen cell leaves the rest where it is; Home and End in rows go back to the start. The
    // view goes to the cursor also where the key left it in place, after the wheel moved away.
    sel.start = b.cells ? c < b.frozen : ends;
    sel.edgeColumn = -1;
    sel.moves++;
    // Shows the cursor also where it stays, on a row that following keys held out of view;
    // scrollToRow's hold (no column) lasts until the cursor moves.
    sel.holding &= sel.heldColumn < 0;
    return true;
  }

  // Commands and copying

  static boolean canRun(Build b, Command command) {
    if (b == null || b.sel == null || b.sel.isEditing() || b.columns.isEmpty()) {
      return false;
    }
    return switch (command) {
      case COPY, COPY_WITH_HEADERS ->
        b.o.clipboard != null
            && b.sel.ranges().stream()
                .anyMatch(r -> r.top() < b.rowCount && r.left() < b.columns.size());
      case PASTE ->
        b.o.clipboard != null
            && b.o.onPaste != null
            && b.sel.row() >= 0
            && b.sel.row() < b.rowCount;
      case SELECT_ALL -> b.rowCount > 0;
    };
  }

  static void run(Build b, Command command) {
    if (!canRun(b, command)) {
      return;
    }
    switch (command) {
      case COPY -> copy(b, false);
      case COPY_WITH_HEADERS -> copy(b, true);
      case PASTE -> GridEdit.paste(b);
      case SELECT_ALL -> change(b, () -> b.sel.selectAll(b.rowCount));
    }
  }

  private static List<Menu.Item> menuItems(Build b) {
    List<Menu.Item> items = new ArrayList<>();
    if (b.o.clipboard != null && b.sel != null) {
      items.add(Menu.item(
              b.texts.copy(), canRun(b, Command.COPY) ? () -> run(b, Command.COPY) : null)
          .shortcut(b.texts.keys("Ctrl", "C")));
      items.add(Menu.item(
          b.texts.copyWithHeaders(),
          canRun(b, Command.COPY_WITH_HEADERS) ? () -> run(b, Command.COPY_WITH_HEADERS) : null));
    }
    // A row number keeps the cursor's column for the column submenu, but tells the app -1.
    int row = -1;
    int column = -1;
    if (b.sel != null) {
      boolean pressed = b.sel.menuRow >= 0;
      row = pressed ? b.sel.menuRow : b.sel.row();
      column = pressed ? b.sel.menuColumn : b.sel.column();
    }
    int original = column < 0 || column >= b.columns.size() ? -1 : full(b, column);
    if (b.o.afterCopy != null) {
      addAfterCopy(b, items, row, original);
    }
    GridEdit.menuItems(b, items);
    addColumnMenu(b, items, column);
    addMenuItems(items, b.o.menuItems, row, original);
    return items;
  }

  private static void addColumnMenu(Build b, List<Menu.Item> items, int column) {
    int c = column < 0 && b.sel != null ? b.sel.column() : column;
    List<Menu.Item> actions =
        c < 0 || c >= b.columns.size() ? List.of() : GridColumns.items(b, c, false);
    if (!actions.isEmpty()) {
      if (!items.isEmpty()) {
        items.add(Menu.separator());
      }
      items.add(Menu.submenu(b.texts.column(b.columns.get(c).title()), actions)
          .icon(Symbol.COLUMN_SINGLE));
    }
  }

  private static void addAfterCopy(Build b, List<Menu.Item> items, int row, int column) {
    int start = items.size();
    addMenuItems(items, b.o.afterCopy, row, column);
    // A late section must not turn a highlighted command (or submenu) into a different one.
    if (b.sel != null && b.sel.menuAfterCopy != items.size()) {
      b.sel.menuAfterCopy = items.size();
      if (b.o.menu.active() >= start) {
        b.o.menu.highlight(0, -1);
      }
      if (b.o.menu.submenu() >= start) {
        b.o.menu.openSubmenu(0, -1);
      }
    }
  }

  private static void addMenuItems(List<Menu.Item> items, CellMenu section, int row, int column) {
    List<Menu.Item> extra = section.items(row, column);
    if (!extra.isEmpty()) {
      if (!items.isEmpty()) {
        items.add(Menu.separator());
      }
      items.addAll(extra);
    }
  }

  static void copy(Build b, boolean headers) {
    List<Range> ranges = new ArrayList<>();
    for (Range range : b.sel.ranges()) { // without the row to append, which has no cells
      if (range.top() < b.rowCount) {
        ranges.add(new Range(
            range.top(), range.left(), Math.min(range.bottom(), b.rowCount - 1), range.right()));
      }
    }
    if (ranges.isEmpty()) {
      return;
    }
    long cells = cellCount(ranges, b.columns.size());
    boolean missing = cells > b.o.copyLimit;
    if (!missing && b.o.loaded != null) {
      for (int[] span : rowSpans(ranges)) {
        for (int r = span[0]; r <= span[1] && !missing; r++) {
          missing = !b.pending(r) && !b.o.loaded.test(r);
        }
      }
    }
    if (missing) {
      if (b.o.onLargeCopy != null) {
        b.o.onLargeCopy.accept(new Copy(ranges, headers, cells), b.o.copyLimit);
      }
      return;
    }
    b.o.clipboard.write(
        copyText(b.columns, ranges, headers, b.o.nullText, b.o.tree == null ? null : b::pending));
  }

  /**
   * The selected cells as spreadsheets paste them: a line per row with a selected cell, a field
   * per column with one, separated by tabs, the lines by line feeds without one at the end, and
   * the titles first with {@code headers}. Where several ranges make more than one rectangle, a
   * cell in such a row and column that is not selected is an empty field. A field holding a tab, a line feed, a carriage return or a double
   * quote is put in double quotes, with each double quote doubled, and so is an empty field that
   * is alone on the last line, so that {@link #parseText} reads that line; NULL is {@code
   * nullText}.
   */
  public static String copyText(
      List<Column> columns, List<Range> ranges, boolean headers, String nullText) {
    return copyText(columns, ranges, headers, nullText, null);
  }

  private static String copyText(
      List<Column> columns,
      List<Range> ranges,
      boolean headers,
      String nullText,
      IntPredicate skip) {
    BitSet shown = shownColumns(ranges, columns.size());
    StringBuilder out = new StringBuilder();
    if (headers) {
      for (int c = shown.nextSetBit(0); c >= 0; c = shown.nextSetBit(c + 1)) {
        field(out, c == shown.nextSetBit(0), columns.get(c).title());
      }
    }
    boolean first = !headers; // an empty first line still ends in a line feed
    int lastLine = out.length();
    for (int[] span : rowSpans(ranges)) {
      for (int r = span[0]; r <= span[1]; r++) {
        if (!first) {
          out.append('\n');
        }
        first = false;
        lastLine = out.length();
        for (int c = shown.nextSetBit(0); c >= 0; c = shown.nextSetBit(c + 1)) {
          String value = null;
          boolean selected = false;
          for (Range range : ranges) {
            selected |= range.contains(r, c);
          }
          if (selected && (skip == null || !skip.test(r))) {
            value = columns.get(c).cell().apply(r);
            value = value == null ? nullText : value;
          }
          field(out, c == shown.nextSetBit(0), value == null ? "" : value);
        }
      }
    }
    if (!ranges.isEmpty() && shown.cardinality() == 1 && out.length() == lastLine) {
      out.append("\"\""); // a last line of one empty field, which would read as no line
    }
    return out.toString();
  }

  /**
   * A quiet button, Columns with the icon of a column, that opens the chooser of {@code layout}'s columns below
   * it: a box per column to show or hide it, in the order shown, which Alt+Arrow Up and Down change
   * for the focused one, a field that narrows the list where there are many, Show all and Reset.
   * The header's context menu opens the same chooser at the column it opened on.
   */
  public static El columnsButton(Layout layout) {
    Theme theme = Theme.CURRENT.get();
    return GridColumns.button(theme, layout);
  }

  /**
   * The filters as a row of badges to remove, each saying what it keeps ({@link
   * Filter#describe}), and a button that removes them all; null without filters. The app puts it
   * above the grid, as a bar of a card. It wraps onto two lines at most and scrolls beyond them,
   * so that many filters leave the grid its rows.
   *
   * @param columns the grid's columns, whose titles the badges name
   * @param onFilter told the filters left
   */
  public static El filterBar(
      List<Column> columns, List<Filter> filters, Consumer<List<Filter>> onFilter) {
    Theme theme = Theme.CURRENT.get();
    return GridFilter.bar(theme, columns, filters, onFilter);
  }

  /**
   * Tab-separated text, as {@link #copyText} writes it and spreadsheets copy it, as its rows of
   * fields: a line ends in a line feed, a carriage return or both, the fields of a line are
   * separated by tabs, and a field that begins with a double quote runs to the next double quote
   * that is not doubled, tabs and line breaks included, each doubled quote standing for one; text
   * after that quote up to the next tab or line end belongs to the field, and a quote that is
   * never closed is text. A line break at the end ends the last line, and empty text has no
   * rows. Rows may have different numbers of fields.
   */
  public static List<List<String>> parseText(String text) {
    List<List<String>> rows = new ArrayList<>();
    int n = text.length();
    if (n == 0) {
      return rows;
    }
    List<String> fields = new ArrayList<>();
    int i = 0;
    while (true) {
      StringBuilder field = new StringBuilder();
      int end = -1; // after a closed quoted field
      if (i < n && text.charAt(i) == '"') {
        for (int j = i + 1; j < n; j++) {
          char ch = text.charAt(j);
          if (ch != '"') {
            field.append(ch);
          } else if (j + 1 < n && text.charAt(j + 1) == '"') {
            field.append('"');
            j++;
          } else {
            end = j + 1;
            break;
          }
        }
      }
      if (end < 0) {
        field.setLength(0);
        end = i;
      }
      while (end < n
          && text.charAt(end) != '\t'
          && text.charAt(end) != '\n'
          && text.charAt(end) != '\r') {
        field.append(text.charAt(end++));
      }
      fields.add(field.toString());
      i = end;
      if (i >= n) {
        rows.add(fields);
        return rows;
      }
      char separator = text.charAt(i++);
      if (separator == '\t') {
        continue;
      }
      if (separator == '\r' && i < n && text.charAt(i) == '\n') {
        i++;
      }
      rows.add(fields);
      fields = new ArrayList<>();
      if (i >= n) {
        return rows;
      }
    }
  }

  /**
   * The number of cells {@link #copyText} writes for these ranges: the rows with a selected cell
   * times the columns with one, the header not counted.
   */
  public static long cellCount(List<Range> ranges, int columns) {
    long rows = 0;
    for (int[] span : rowSpans(ranges)) {
      rows += span[1] - span[0] + 1L;
    }
    return rows * shownColumns(ranges, columns).cardinality();
  }

  /**
   * Computes count, sum, average, minimum and maximum over the selected cells of numeric columns
   * ({@link DataType#INTEGER} or {@link DataType#DECIMAL}), reading each cell through {@link
   * Column#cell} and parsing it with {@link Format#DECIMAL}. Overlapping ranges count each cell
   * once; ranges past {@code rowCount} (such as the append row) and {@link Range#ALL} are clamped;
   * null and unparseable values are skipped.
   *
   * @param columns the columns as shown, which the selection's ranges index
   * @param ranges the selected ranges
   * @param rowCount the number of data rows
   * @param limit the maximum number of selected cells ({@link #cellCount}) to inspect
   * @return the summary, or null when the clamped selection holds more than {@code limit} cells
   */
  public static Summary summary(
      List<Column> columns, List<Range> ranges, int rowCount, long limit) {
    return summary(columns, ranges, rowCount, limit, null);
  }

  /**
   * {@link #summary(List, List, int, long)} for a grid whose rows load late: rows for which {@code
   * loaded} is false, such as those of {@link Options#loading}, are skipped and their cells never
   * asked for, so the count is the number of values read. The limit still counts their cells.
   *
   * @param loaded whether a row is loaded, as passed to {@link Options#loading}; null for all rows
   */
  public static Summary summary(
      List<Column> columns, List<Range> ranges, int rowCount, long limit, IntPredicate loaded) {
    int columnCount = columns.size();
    List<Range> clamped = new ArrayList<>();
    if (rowCount > 0 && columnCount > 0) {
      for (Range range : ranges) {
        if (range.top() < rowCount && range.left() < columnCount) {
          clamped.add(new Range(
              range.top(),
              range.left(),
              Math.min(range.bottom(), rowCount - 1),
              Math.min(range.right(), columnCount - 1)));
        }
      }
    }
    if (cellCount(clamped, columnCount) > limit) {
      return null;
    }
    if (clamped.isEmpty()) {
      return new Summary(0, null, null, null, null);
    }
    BitSet numeric = shownColumns(clamped, columnCount);
    for (int c = numeric.nextSetBit(0); c >= 0; c = numeric.nextSetBit(c + 1)) {
      DataType type = columns.get(c).type();
      if (type != DataType.INTEGER && type != DataType.DECIMAL) {
        numeric.clear(c);
      }
    }
    if (numeric.isEmpty()) {
      return new Summary(0, null, null, null, null);
    }
    long count = 0;
    BigDecimal sum = null;
    BigDecimal minimum = null;
    BigDecimal maximum = null;
    for (int[] span : rowSpans(clamped)) {
      for (int r = span[0]; r <= span[1]; r++) {
        if (loaded != null && !loaded.test(r)) {
          continue;
        }
        for (int c = numeric.nextSetBit(0); c >= 0; c = numeric.nextSetBit(c + 1)) {
          boolean selected = false;
          for (Range range : clamped) {
            if (range.contains(r, c)) {
              selected = true;
              break;
            }
          }
          if (!selected) {
            continue;
          }
          String raw = columns.get(c).cell().apply(r);
          if (raw == null) {
            continue;
          }
          Format.Parsed<BigDecimal> parsed = Format.DECIMAL.parse(raw.strip());
          if (!parsed.valid()) {
            continue;
          }
          BigDecimal value = parsed.value();
          count++;
          sum = sum == null ? value : sum.add(value);
          if (minimum == null || value.compareTo(minimum) < 0) {
            minimum = value;
          }
          if (maximum == null || value.compareTo(maximum) > 0) {
            maximum = value;
          }
        }
      }
    }
    if (count == 0) {
      return new Summary(0, null, null, null, null);
    }
    // Exact where it ends, else to 16 digits past the sum's own, which a long's sum keeps whole.
    BigDecimal average =
        sum.divide(BigDecimal.valueOf(count), new MathContext(sum.precision() + 16));
    return new Summary(count, sum, average, minimum, maximum);
  }

  /**
   * Status bar groups for a selection {@link Summary}: Count, Sum, Avg, Min and Max in the current
   * {@link Texts} and plain decimal notation ({@link BigDecimal#toPlainString}), built with {@link
   * StatusBar#group} and {@link StatusBar#text}. The average is shown rounded half up to two digits
   * past the sum's scale, the largest of the values'. A value longer than 20 characters, a long's
   * with its sign, is shown to 6 significant digits, in scientific notation where it needs one,
   * such as {@code 1E+41}. A value shown rounded has the whole one in a tooltip. Returns an empty
   * list for null or a summary whose count is 0.
   */
  public static List<El> summaryGroups(Summary summary) {
    if (summary == null || summary.count() <= 0) {
      return List.of();
    }
    Texts texts = Texts.CURRENT.get();
    List<El> groups = new ArrayList<>(5);
    BigDecimal count = BigDecimal.valueOf(summary.count());
    groups.add(summaryGroup(texts.count(), count, count));
    if (summary.sum() != null) {
      groups.add(summaryGroup(texts.sum(), summary.sum(), summary.sum()));
    }
    if (summary.average() != null) {
      BigDecimal average = summary.average();
      // The sum of values of differing scales has the largest; a negative one is a whole number.
      int scale = (summary.sum() == null ? 0 : Math.max(summary.sum().scale(), 0)) + 2;
      BigDecimal shown =
          average.scale() > scale ? average.setScale(scale, RoundingMode.HALF_UP) : average;
      groups.add(summaryGroup(texts.average(), average, shown));
    }
    if (summary.minimum() != null) {
      groups.add(summaryGroup(texts.minimum(), summary.minimum(), summary.minimum()));
    }
    if (summary.maximum() != null) {
      groups.add(summaryGroup(texts.maximum(), summary.maximum(), summary.maximum()));
    }
    return List.copyOf(groups);
  }

  /** The longest value a summary group writes in plain notation, and the digits of a longer. */
  private static final int SUMMARY_LENGTH = 20;

  private static final int SUMMARY_DIGITS = 6;

  private static El summaryGroup(String name, BigDecimal whole, BigDecimal shown) {
    String plain = shown.toPlainString();
    String text = plain.length() <= SUMMARY_LENGTH
        ? plain
        : shown.round(new MathContext(SUMMARY_DIGITS)).stripTrailingZeros().toString();
    El part = StatusBar.text(name + " " + text);
    String all = whole.toPlainString();
    if (!all.equals(text)) {
      Tooltip.tooltip(part, name + " " + all);
    }
    return StatusBar.group(name, part);
  }

  private static void field(StringBuilder out, boolean first, String value) {
    if (!first) {
      out.append('\t');
    }
    if (value.indexOf('\t') < 0
        && value.indexOf('\n') < 0
        && value.indexOf('\r') < 0
        && value.indexOf('"') < 0) {
      out.append(value);
    } else {
      out.append('"').append(value.replace("\"", "\"\"")).append('"');
    }
  }

  /** The columns, of {@code count}, with a selected cell. */
  static BitSet shownColumns(List<Range> ranges, int count) {
    BitSet shown = new BitSet(count);
    for (Range range : ranges) {
      if (range.left() < count) {
        shown.set(range.left(), (int) Math.min(range.right() + 1L, count));
      }
    }
    return shown;
  }

  /** The rows of the ranges as spans that neither overlap nor touch, first to last. */
  static List<int[]> rowSpans(List<Range> ranges) {
    List<int[]> spans = new ArrayList<>();
    ranges.stream().sorted(Comparator.comparingInt(Range::top)).forEach(range -> {
      int[] last = spans.isEmpty() ? null : spans.getLast();
      if (last != null && range.top() <= last[1] + 1L) {
        last[1] = Math.max(last[1], range.bottom());
      } else {
        spans.add(new int[] {range.top(), range.bottom()});
      }
    });
    return spans;
  }

  // Parts

  /**
   * Longest prefix of a cell's text that the grid shapes, measures or shows in a tooltip:
   * a one-line cell never fits more, so megabyte values are not copied or shaped each frame.
   */
  static final int SHOWN = 1024;

  /** {@code value} cut to at most {@link #SHOWN} chars without splitting a surrogate pair. */
  private static String cut(String value) {
    if (value.length() <= SHOWN) {
      return value;
    }
    int end = SHOWN;
    if (Character.isHighSurrogate(value.charAt(end - 1))) {
      end--;
    }
    return value.substring(0, end);
  }

  /**
   * The bounded start of a cell's text on one line: cut to at most {@link #SHOWN} chars before
   * {@link #oneLine} runs, so long values are neither copied nor scanned whole.
   */
  static String shown(String value) {
    return oneLine(cut(value));
  }

  /** {@code value} for a tooltip: keeps its line breaks, cut to {@link #SHOWN} with an ellipsis. */
  private static String tip(String value) {
    return value.length() <= SHOWN ? value : cut(value) + Text.ELLIPSIS;
  }

  /**
   * A cell's text on one line: each line break, also CR LF, as {@link #LINE_BREAK} and each tab
   * as {@link #TAB}, which the default fonts have. The tooltip and a copy keep it as it is.
   */
  static String oneLine(String value) {
    if (value.indexOf('\n') < 0 && value.indexOf('\r') < 0 && value.indexOf('\t') < 0) {
      return value;
    }
    return value
        .replace("\r\n", LINE_BREAK)
        .replace('\r', '\n')
        .replace("\n", LINE_BREAK)
        .replace("\t", TAB);
  }

  static El text(Theme theme, boolean mono, String text, int color) {
    Theme.TextStyle style = mono ? theme.type().mono() : theme.type().body();
    return El.text(text)
        .font(style.font().get())
        .fontSize(style.size())
        .color(color)
        .ellipsis()
        .minSize(0, 0);
  }

  /** A cell's box: its column's width less the line, which clips what is wider. */
  private static El cellBox(Theme theme, Align align, float width) {
    return row()
        .w(Math.max(width - theme.size().stroke(), 0))
        .padding(0, theme.space().s())
        .align(Style.Align.CENTER)
        .justify(align == Align.RIGHT ? Style.Content.END : Style.Content.START)
        .clip();
  }

  /**
   * The line after a column, as tall as the row: a hairline after the frozen columns, elsewhere
   * room that shows a line only while a header's edge is under the pointer or dragged.
   */
  private static El line(Theme theme, boolean visible) {
    return el().w(theme.size().stroke()).fill(visible ? theme.border().subtle() : 0);
  }

  /** A column's title, in the medium weight of {@link Theme.Type#strong}. */
  private static El title(Theme theme, String text) {
    Theme.TextStyle style = theme.type().strong();
    return El.text(text)
        .font(style.font().get())
        .fontSize(style.size())
        .color(theme.text().primary());
  }

  /** A row's number, which keeps its width and never ends in an ellipsis. */
  private static El number(Theme theme, String shown) {
    Theme.TextStyle mono = theme.type().mono();
    return El.text(shown)
        .font(mono.font().get())
        .fontSize(mono.size())
        .color(theme.text().muted())
        .shrink(0);
  }

  /**
   * The width of the row numbers: the widest number in the mono type, with the padding, shaped as
   * the window shapes it.
   */
  private static float numbersWidth(Theme theme, int rowCount) {
    Theme.TextStyle mono = theme.type().mono();
    String widest = "0".repeat(String.valueOf(Math.max(rowCount, 1)).length());
    float text = width(mono, widest, Shaping.of(WindowState.CURRENT.get()));
    return (float) Math.ceil(text) + 2 * theme.space().s() + theme.size().stroke();
  }
}
