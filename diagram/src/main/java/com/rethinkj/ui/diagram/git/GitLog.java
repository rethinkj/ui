package com.rethinkj.ui.diagram.git;

import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.El;
import com.rethinkj.ui.FieldState;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.ScrollState;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.diagram.DiagramTexts;
import com.rethinkj.ui.kit.Avatar;
import com.rethinkj.ui.kit.Badge;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.CommandPalette;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Menu;
import com.rethinkj.ui.kit.Split;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Toolbar;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A commit history with a branch graph, framed in a {@link Card#flush flush card}: a header with
 * its title, commit count and the app's actions, a column header, a virtual list of commits ({@link
 * El#rows}), and a footer with the app's status text and ref counts. The app keeps a {@link State}
 * and passes plain {@link Commit} and {@link Ref} records:
 *
 * <pre>{@code
 * GitLog.gitLog(
 *     state.log,
 *     state.commits,
 *     state.refs,
 *     GitLog.options().onOpen(state::open).status("1 ahead of origin/main"),
 *     Button.button(Button.Variant.SECONDARY, "Fetch", state::fetch)).grow(1);
 * }</pre>
 *
 * <p>Each row shows its {@link GraphCell}, {@link RefPills}, subject (muted for merge commits with
 * two or more parents), an initials {@link Avatar} and author name, a relative date with the full
 * date in its tooltip, and the seven-character short hash in the theme's monospaced font. Hovering
 * a row emphasizes its lane and fades all others.
 *
 * <p>A press selects a row; Shift with a press or with the navigation keys selects a range between
 * {@link State#anchor()} and {@link State#cursor()} so the app can compare the two ends. While the
 * list has the focus, Up, Down, Page Up, Page Down, Home and End move the cursor and keep it
 * scrolled into view, Enter runs {@link Options#onOpen}, and Shift+F10 or the Menu key open the
 * context menu. Context menus for a commit, a selected range and a ref pill are filled by the app
 * via {@link Options#commitMenu}, {@link Options#rangeMenu} and {@link Options#refMenu}; header
 * tool islands for the branch scope ({@link Scope}) and first-parent view appear when {@link
 * Options#scope} or {@link Options#firstParent} are configured.
 *
 * <p>The header holds a filter field that matches commit subjects and
 * authors by case-insensitive substring and commit hashes by prefix. Non-matching commits are
 * dimmed while the graph stays whole, and matched text is highlighted. Enter in the field and F3
 * jump to the next match (wrapping at the end), and Shift+Enter in the field and Shift+F3 jump to
 * the previous; the first jump for a filter of at least four hex digits goes to the commit whose
 * hash starts with it. Control+F focuses the field and Control+G opens a fuzzy "Go to ref" popup ({@link CommandPalette}) listing refs
 * whose commit is loaded; choosing one selects its row and scrolls it into view. These keys work
 * while the focus is within the log.
 *
 * <p>In a tree dump the filter field is labeled by its placeholder ({@link
 * DiagramTexts#filterCommits}). The list has key {@code rows} and, while showing commits or
 * loading, {@code role=grid}. The
 * column header is {@code role=row} with key {@code header} and {@code role=columnheader} cells,
 * and each commit row is {@code role=row} with key {@code row-<index>}, a label such as {@code
 * commit a41f9c2, Show query duration, Mara Lindqvist, 38 min ago, HEAD → main}, {@code selected}
 * and {@code current} states, and its graph cell labeled with {@link CommitGraph#text(int)}. While
 * {@link Options#onMore} is set, a non-selectable row with key {@code loading} follows the last
 * loaded commit. With no commits yet, the list shows just the loading row.
 */
public final class GitLog {

  /** Length of the short commit hash shown in each row and its label. */
  private static final int SHORT_HASH = 7;

  /** So dominant a share of the shrinking that the ref pills keep their width, as in a footer. */
  static final float SUBJECT_SHRINK = 1e9f;

  /** So dominant a share of the header's room that the tools take it all from the card's spacer. */
  private static final float TOOLS_GROW = 1e9f;

  private GitLog() {}

  /**
   * What a git log keeps across frames: its laid-out {@link CommitGraph}, selection cursor and
   * range anchor, hovered row, scroll position and clock for relative dates. The app keeps one per
   * log and may read or change its selection.
   */
  public static final class State {

    private final ScrollState scroll = new ScrollState();
    private final ScrollState tableScroll = new ScrollState();
    private CommitGraph graph = new CommitGraph();
    private List<Commit> laidOut = new ArrayList<>();
    private int cursor = -1;
    private int anchor = -1;
    private int hoveredRow = -1;
    private String filter = "";
    final CommandPalette.State palette = new CommandPalette.State();
    final FieldState filterField = new FieldState();
    int filterFocus;
    float headerWidth;
    boolean filterBelow;
    float filterFitWidth;
    String jumped = ""; // the filter the last jump was for
    private El list; // the commit list of the last build, null while it is empty
    private float rowHeight;
    private int askedAt = -1;
    private Runnable onMore; // of the last build, which a queued onRowsBuilt may outlive
    private int loaded;
    private final Clock clock;
    private Split.Position detailsSplit = Split.Position.share(0.5f);
    private final Toolbar.State tools = new Toolbar.State();
    private final Menu.State scopeMenu = new Menu.State();
    private final Menu.State contextMenu = new Menu.State();
    private MenuKind menuKind;
    private String menuCommitId;
    private String menuOlderId;
    private Ref menuRef;

    /** A state using the system default time-zone clock. */
    public State() {
      this(Clock.systemDefaultZone());
    }

    /** A state using {@code clock} to format relative dates and tooltips. */
    public State(Clock clock) {
      this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** The laid-out commit graph from the last build. */
    public CommitGraph graph() {
      return graph;
    }

    /** The cursor row index, or {@code -1} when nothing is selected. */
    public int cursor() {
      return cursor;
    }

    /** The range anchor row index, or {@code -1} when nothing is selected. */
    public int anchor() {
      return anchor;
    }

    /** The lower (newer) row index of the selection, or {@code -1} when nothing is selected. */
    public int rangeStart() {
      if (cursor < 0) {
        return -1;
      }
      return anchor < 0 ? cursor : Math.min(anchor, cursor);
    }

    /** The upper (older) row index of the selection, or {@code -1} when nothing is selected. */
    public int rangeEnd() {
      if (cursor < 0) {
        return -1;
      }
      return anchor < 0 ? cursor : Math.max(anchor, cursor);
    }

    /** Whether more than one row is selected as a range. */
    public boolean hasRange() {
      return cursor >= 0 && anchor >= 0 && cursor != anchor;
    }

    /** Selects a single row, or clears the selection when {@code row < 0}. */
    public void select(int row) {
      if (row < 0) {
        clearSelection();
      } else {
        cursor = row;
        anchor = row;
      }
    }

    /**
     * Selects a range between {@code anchor} and {@code cursor}, or clears the selection when
     * either is negative.
     */
    public void selectRange(int anchor, int cursor) {
      if (anchor < 0 || cursor < 0) {
        clearSelection();
      } else {
        this.anchor = anchor;
        this.cursor = cursor;
      }
    }

    /** Clears the selection. */
    public void clearSelection() {
      cursor = -1;
      anchor = -1;
    }

    /** The filter text matching commit subjects, authors and hash prefixes; empty for none. */
    public String filter() {
      return filter;
    }

    /** Sets the filter text; empty clears the filter. */
    public void filter(String filter) {
      if (!Objects.requireNonNull(filter, "filter").equals(this.filter)) {
        this.filter = filter;
        jumped = "";
      }
    }

    ScrollState scroll() {
      return scroll;
    }

    /** The row of the commit {@code id} in the last laid-out history, or {@code -1}. */
    int row(String id) {
      for (int i = 0; i < laidOut.size(); i++) {
        if (laidOut.get(i).id().equals(id)) {
          return i;
        }
      }
      return -1;
    }

    void extend(int row) {
      if (row < 0) {
        return;
      }
      if (anchor < 0) {
        anchor = cursor >= 0 ? cursor : row;
      }
      cursor = row;
    }

    void clamp(int count) {
      if (count <= 0) {
        clearSelection();
        hoveredRow = -1;
        return;
      }
      if (cursor >= count) {
        cursor = count - 1;
      }
      if (cursor < 0) {
        anchor = -1;
      } else if (anchor < 0) {
        anchor = cursor;
      } else if (anchor >= count) {
        anchor = count - 1;
      }
      if (hoveredRow >= count) {
        hoveredRow = -1;
      }
    }

    /** Moves to a match, a ref or a keyboard target, even if the cursor is already there. */
    void jumpTo(int row, boolean extendRange) {
      if (row < 0) {
        return;
      }
      int previous = cursor;
      if (extendRange) {
        extend(row);
      } else {
        select(row);
      }
      // revealRow only follows changes. A user may have scrolled the current row out of view.
      if (row == previous && list != null) {
        double top = row * (double) rowHeight;
        double y = Math.clamp(list.scrollY(), Math.min(top, top + rowHeight - list.height()), top);
        scroll.scrollTo(list.scrollX(), y);
      }
    }

    private boolean selected(int row) {
      return cursor >= 0 && row >= rangeStart() && row <= rangeEnd();
    }

    private void hoverList(boolean inside) {
      if (!inside) {
        hoveredRow = -1;
      }
    }

    private void hoverRow(int index, boolean inside) {
      if (inside) {
        hoveredRow = index;
      } else if (hoveredRow == index) {
        hoveredRow = -1;
      }
    }

    private void rowsBuilt(int first, int last) {
      // A row scrolled away, as by dragging the scrollbar, gets no leave of its own.
      if (hoveredRow < first || hoveredRow > last) {
        hoveredRow = -1;
      }
      // El.rows overscans by El.OVERSCAN rows, so reaching loaded - 1 already gives lookahead.
      if (onMore != null && last >= loaded - 1 && loaded > askedAt) {
        askedAt = loaded;
        onMore.run();
      }
    }

    /**
     * Updates the cached {@link CommitGraph}: appends only new tail commits when {@code commits}
     * extends the previously laid-out prefix, and rebuilds from scratch otherwise.
     */
    CommitGraph syncGraph(List<Commit> commits) {
      int n = commits.size();
      int built = graph.size();
      if (n >= built && matchesPrefix(commits, built)) {
        if (n > built) {
          List<Commit> tail = commits.subList(built, n);
          graph.append(tail);
          laidOut.addAll(tail);
        }
        return graph;
      }
      graph = new CommitGraph();
      laidOut = new ArrayList<>(commits);
      graph.append(commits);
      askedAt = -1;
      return graph;
    }

    private boolean matchesPrefix(List<Commit> commits, int count) {
      Iterator<Commit> given = commits.iterator(); // not get(i): linear for any list
      for (int i = 0; i < count; i++) {
        if (!sameNode(laidOut.get(i), given.next())) {
          return false;
        }
      }
      return true;
    }

    private static boolean sameNode(Commit a, Commit b) {
      return a == b || (a.id().equals(b.id()) && a.parents().equals(b.parents()));
    }

    Clock clock() {
      return clock;
    }

    Split.Position detailsSplit() {
      return detailsSplit;
    }

    void detailsSplit(Split.Position position) {
      this.detailsSplit = position;
    }

    private void openCommitMenu(String commitId, float x, float y) {
      menuKind = MenuKind.COMMIT;
      menuCommitId = commitId;
      menuOlderId = null;
      menuRef = null;
      contextMenu.openAt(x, y);
    }

    private void openRangeMenu(String newerId, String olderId, float x, float y) {
      menuKind = MenuKind.RANGE;
      menuCommitId = newerId;
      menuOlderId = olderId;
      menuRef = null;
      contextMenu.openAt(x, y);
    }

    private void openRefMenu(String commitId, Ref ref, float x, float y) {
      menuKind = MenuKind.REF;
      menuCommitId = commitId;
      menuOlderId = null;
      menuRef = ref;
      contextMenu.openAt(x, y);
    }

    private void closeMenu() {
      contextMenu.close();
      menuKind = null;
      menuCommitId = null;
      menuOlderId = null;
      menuRef = null;
    }
  }

  private enum MenuKind {
    COMMIT,
    RANGE,
    REF
  }

  /**
   * Which branches' history the log is currently showing, controlled by the app through {@link
   * Options#scope(Scope, Consumer)}.
   *
   * @param kind whether all branches, the current branch, or a single named branch is shown
   * @param branch the branch name when {@code kind} is {@link Kind#BRANCH}, null otherwise
   */
  public record Scope(Kind kind, String branch) {

    /** The kind of a branch {@link Scope}. */
    public enum Kind {
      /** Commits reachable from all branches. */
      ALL,
      /** Commits reachable from the checked-out branch. */
      CURRENT,
      /** Commits reachable from one chosen local branch. */
      BRANCH
    }

    /** History across all branches. */
    public static final Scope ALL = new Scope(Kind.ALL, null);

    /** History of the checked-out branch. */
    public static final Scope CURRENT = new Scope(Kind.CURRENT, null);

    public Scope {
      Objects.requireNonNull(kind, "kind");
      if (kind == Kind.BRANCH) {
        Objects.requireNonNull(branch, "branch");
        if (branch.isEmpty()) {
          throw new IllegalArgumentException("branch must not be empty");
        }
      } else {
        branch = null;
      }
    }

    /** History of the named local branch. */
    public static Scope branch(String name) {
      return new Scope(Kind.BRANCH, name);
    }
  }

  /** Optional configuration of a {@link GitLog}; {@link #options()} starts empty. */
  public static final class Options {

    private Consumer<Commit> onOpen;
    private String status;
    private El details;
    private Function<Commit, List<Menu.Item>> commitMenu;
    private BiFunction<Commit, Commit, List<Menu.Item>> rangeMenu;
    private Function<Ref, List<Menu.Item>> refMenu;
    private Scope scope = Scope.ALL;
    private Consumer<Scope> onScope;
    private boolean firstParent;
    private Consumer<Boolean> onFirstParent;
    private Runnable onMore;
    private int total = -1;

    private Options() {}

    /** Told the cursor's commit when the user presses Enter; null for none. */
    public Options onOpen(Consumer<Commit> onOpen) {
      this.onOpen = onOpen;
      return this;
    }

    /**
     * Status text shown at the start of the footer, such as {@code "1 ahead of origin/main"}; null
     * or empty for none.
     */
    public Options status(String status) {
      this.status = status;
      return this;
    }

    /**
     * A details panel shown below the log card in a vertical {@link Split#cards} split, such as
     * {@link CommitDetails#details}; null for the log card alone.
     */
    public Options details(El details) {
      this.details = details;
      return this;
    }

    /**
     * Requests older commits when the list builds the last loaded row or the initial loading row.
     * A short page can trigger the request without scrolling. The list asks once per page while
     * the history grows. Pass {@code null} (the default) when the history is complete.
     */
    public Options onMore(Runnable onMore) {
      this.onMore = onMore;
      return this;
    }

    /**
     * The number of commits in the whole history when the app knows it, or negative when unknown.
     * While fewer commits than {@code total} are loaded, the header count reads {@link
     * DiagramTexts#commitsOf}; otherwise it shows {@link DiagramTexts#commits}.
     */
    public Options total(int total) {
      this.total = total;
      return this;
    }

    /**
     * Context menu items for a single commit, opened on a secondary press on a commit row or with
     * Shift+F10 / the Menu key. Pass {@code null} for none. Submenus from {@link #refMenu} follow
     * these items.
     */
    public Options commitMenu(Function<Commit, List<Menu.Item>> items) {
      this.commitMenu = items;
      return this;
    }

    /**
     * Context menu items for a selected commit range, given its newer and older endpoint commits,
     * opened when a secondary press or Shift+F10 / the Menu key targets a selected range; null for
     * none.
     */
    public Options rangeMenu(BiFunction<Commit, Commit, List<Menu.Item>> items) {
      this.rangeMenu = items;
      return this;
    }

    /**
     * Menu items for a ref, opened on a secondary press on its pill. Each nonempty menu also
     * appears as a submenu in the commit menu. When {@code HEAD} names a local branch on the same
     * commit, both use the branch's menu. Pass {@code null} for none.
     */
    public Options refMenu(Function<Ref, List<Menu.Item>> items) {
      this.refMenu = items;
      return this;
    }

    /**
     * Shows the branch scope dropdown in the header with {@code scope} selected and calls {@code
     * onScope} when the user picks another choice; null {@code onScope} hides the control.
     */
    public Options scope(Scope scope, Consumer<Scope> onScope) {
      this.scope = scope == null ? Scope.ALL : scope;
      this.onScope = onScope;
      return this;
    }

    /**
     * Shows the first-parent toggle in the header with state {@code on} and calls {@code
     * onFirstParent} when toggled; null {@code onFirstParent} hides the control.
     */
    public Options firstParent(boolean on, Consumer<Boolean> onFirstParent) {
      this.firstParent = on;
      this.onFirstParent = onFirstParent;
      return this;
    }

    private boolean hasMenu() {
      return commitMenu != null || rangeMenu != null || refMenu != null;
    }
  }

  /** Default options for {@link #gitLog(State, List, List, Options, El...)}. */
  public static Options options() {
    return new Options();
  }

  /**
   * Builds a git log card with default options.
   *
   * @param state the log's state, kept by the app
   * @param commits commits newest first in topological order
   * @param refs all refs pointing at commits in the history
   * @param actions optional app actions placed at the right of the header
   */
  public static El gitLog(State state, List<Commit> commits, List<Ref> refs, El... actions) {
    return gitLog(state, commits, refs, options(), actions);
  }

  /**
   * Builds a git log card.
   *
   * @param state the log's state, kept by the app
   * @param commits commits newest first in topological order
   * @param refs all refs pointing at commits in the history
   * @param options callbacks and footer status text
   * @param actions optional app actions placed at the right of the header
   */
  public static El gitLog(
      State state, List<Commit> commits, List<Ref> refs, Options options, El... actions) {
    Objects.requireNonNull(state, "state");
    Objects.requireNonNull(commits, "commits");
    Objects.requireNonNull(refs, "refs");
    Objects.requireNonNull(options, "options");

    Theme theme = Theme.CURRENT.get();
    DiagramTexts texts = DiagramTexts.CURRENT.get();
    GraphStyle style = GraphStyle.CURRENT.get();

    state.syncGraph(commits);
    int count = commits.size();
    state.clamp(count);

    Map<String, List<Ref>> refsByCommit = new HashMap<>();
    Set<String> localBranches = new LinkedHashSet<>();
    int tagCount = 0;
    for (Ref ref : refs) {
      Objects.requireNonNull(ref, "ref");
      refsByCommit.computeIfAbsent(ref.commit(), ignored -> new ArrayList<>(2)).add(ref);
      switch (ref.kind()) {
        case BRANCH, HEAD -> localBranches.add(ref.name());
        case TAG -> tagCount++;
        case REMOTE -> {}
      }
    }
    localBranches.remove(RefPills.DETACHED); // a detached HEAD names no branch

    String needle = GitLogFind.normalize(state.filter());
    int matchCount = needle.isEmpty() ? count : GitLogFind.countMatches(commits, needle);
    state.rowHeight = style.rowHeight();

    state.onMore = options.onMore;
    state.loaded = count;
    if (options.onMore == null) {
      state.askedAt = -1;
    }

    El countBadge = Badge.badge(
            countText(texts, count, options.total), Badge.options().toolbar())
        .radius(theme.badge().toolbar() / 2);
    El filterControl = GitLogFind.filterControl(state, commits, needle, matchCount, theme, texts);
    El filterBox = filterControl.children().getFirst();
    float minFilterWidth = theme.size().minTabGroup();
    El tools = viewTools(state, localBranches, options, texts);
    List<El> barList = new ArrayList<>(actions.length + 4);
    barList.add(countBadge);
    barList.add(Card.spacer());
    // Below, an empty slot that takes no gap keeps the places, and so the focus, of what follows.
    El slot = el();
    slot.style().display = Style.Display.NONE;
    barList.add(state.filterBelow ? slot : filterControl);
    if (tools != null) {
      barList.add(tools);
    }
    barList.addAll(Arrays.asList(actions));
    El header = Card.toolbar(texts.history(), null, barList.toArray(El[]::new)).onResize((w, h) -> {
      state.headerWidth = w;
      if (state.filterBelow && w >= state.filterFitWidth) {
        moveFilter(state, false);
      }
    });
    El filters = null;
    if (state.filterBelow) {
      filterControl.grow(1).minSize(0, 0);
      filterBox.grow(1);
      filters = Card.filters(filterControl);
    } else {
      // After the toolbar's shrink(0): the filter gives way before the title and app's actions,
      // and moves into a second header row once it would shrink below a usable width.
      filterControl.shrink(SUBJECT_SHRINK).minSize(0, 0);
      filterBox.onResize((w, h) -> {
        if (w < minFilterWidth) {
          state.filterFitWidth =
              state.headerWidth + (minFilterWidth - w) + theme.size().stroke();
          moveFilter(state, true);
        }
      });
    }

    GitLogTable layout = new GitLogTable(state, theme, texts, style, needle, state.hoveredRow);
    state.list = rows(state, commits, refsByCommit, options, layout);
    El table = layout.build(state.list, state.tableScroll);

    El statusEl = options.status != null && !options.status.isEmpty()
        ? Label.label(Label.Variant.SMALL, options.status).color(theme.text().primary())
        : null;
    String countsText = texts.branches(localBranches.size()) + " · " + texts.tags(tagCount);
    El countsEl =
        Label.label(Label.Variant.SMALL, countsText).color(theme.text().muted());
    El footer = Card.footer(statusEl, countsEl);

    El card = Card.flush(header, filters, table, footer)
        .onKey(key -> GitLogFind.handleCardKey(key, state, commits, refs, needle, texts))
        .overlay(CommandPalette.palette(state.palette, List.of(), List.of()));
    if (options.details == null) {
      return card;
    }
    float minHeight = theme.size().minTabGroup();
    return Split.cards(
        Split.Direction.COLUMN,
        state.detailsSplit(),
        Split.Position.share(0.5f),
        state::detailsSplit,
        card.label(texts.history()),
        minHeight,
        options.details,
        minHeight);
  }

  /**
   * Moves the filter to the other header row. A focused field keeps the focus by its FieldState;
   * the last Control+F is not asked again, or the moved field would take the focus from elsewhere.
   */
  private static void moveFilter(State state, boolean below) {
    state.filterBelow = below;
    state.filterFocus = 0;
  }

  private static El rows(
      State state,
      List<Commit> commits,
      Map<String, List<Ref>> refsByCommit,
      Options options,
      GitLogTable layout) {
    int count = commits.size();
    boolean hasMore = options.onMore != null;
    if (count == 0 && !hasMore) {
      state.closeMenu();
      return null;
    }
    El list = layout.list(state).onHover(state::hoverList).onRowsBuilt(state::rowsBuilt);
    list.onKey(key -> handleKey(key, state, commits, options.onOpen, list));
    attachMenus(list, state, commits, refsByCommit, options);
    return list.rows(count + (hasMore ? 1 : 0), state.rowHeight, index -> {
      if (index == count) {
        return layout.loadingRow();
      }
      Commit commit = commits.get(index);
      List<Ref> refs = refsByCommit.getOrDefault(commit.id(), List.of());
      RefPills.RefPress refPress = options.refMenu != null && !refs.isEmpty()
          ? (ref, x, y) -> state.openRefMenu(commit.id(), branchOf(ref, refs), x, y)
          : null;
      El row = layout.commitRow(
          index, commit, refs, refPress, index == state.cursor, index == state.hoveredRow);
      return bindRow(row, index, state, commits, options);
    });
  }

  private static El bindRow(El row, int index, State state, List<Commit> commits, Options options) {
    row.onPointerDown((clicks, modifiers) -> {
          if ((modifiers & Key.SHIFT) != 0) {
            state.extend(index);
          } else {
            state.select(index);
          }
        })
        .onHover(inside -> state.hoverRow(index, inside));

    if (options.hasMenu()) {
      row.onSecondaryPress((x, y) -> {
        if (!state.selected(index)) {
          state.select(index);
        }
        openRowMenu(state, commits, options, index, x, y);
      });
    }
    return row;
  }

  private static boolean handleKey(
      Key key, State state, List<Commit> commits, Consumer<Commit> onOpen, El list) {
    int count = commits.size();
    if (count == 0 || (key.modifiers() & ~Key.SHIFT) != 0) {
      return false;
    }
    boolean shift = (key.modifiers() & Key.SHIFT) != 0;
    if ("Enter".equals(key.name()) && !shift) {
      if (state.cursor >= 0 && state.cursor < count && onOpen != null) {
        onOpen.accept(commits.get(state.cursor));
        return true;
      }
      return false;
    }
    int page = Math.max(1, (int) (list.height() / state.rowHeight));
    int from = state.cursor;
    int next = switch (key.name()) {
      case "ArrowUp" -> from < 0 ? count - 1 : Math.max(0, from - 1);
      case "ArrowDown" -> from < 0 ? 0 : Math.min(count - 1, from + 1);
      case "PageUp" -> from < 0 ? 0 : Math.max(0, from - page);
      case "PageDown" -> from < 0 ? Math.min(count - 1, page) : Math.min(count - 1, from + page);
      case "Home" -> 0;
      case "End" -> count - 1;
      default -> -1;
    };
    if (next < 0) {
      return false;
    }
    state.jumpTo(next, shift);
    return true;
  }

  static String shortHash(String id) {
    return id.length() > SHORT_HASH ? id.substring(0, SHORT_HASH) : id;
  }

  static int laneColor(Theme theme, int chain) {
    List<Integer> palette = theme.lanes().colors();
    return palette.get(Math.floorMod(chain, palette.size()));
  }

  private static String countText(DiagramTexts texts, int count, int total) {
    return total >= 0 && count < total ? texts.commitsOf(count, total) : texts.commits(count);
  }

  private static El viewTools(
      State state, Set<String> localBranches, Options options, DiagramTexts texts) {
    if (options.onScope == null && options.onFirstParent == null) {
      state.scopeMenu.close();
      return null;
    }
    List<Toolbar.Item> items = new ArrayList<>(3);
    items.add(Toolbar.spacer()); // the islands sit at the end, next to the app's actions
    if (options.onScope != null) {
      Scope scope = options.scope;
      String label = switch (scope.kind()) {
        case ALL -> texts.allBranches();
        case CURRENT -> texts.currentBranch();
        case BRANCH -> scope.branch();
      };
      Consumer<Scope> choose = next -> {
        if (!next.equals(scope)) { // the checked choice again reloads nothing
          options.onScope.accept(next);
        }
      };
      List<Menu.Item> choices = new ArrayList<>(localBranches.size() + 3);
      choices.add(Menu.item(texts.allBranches(), () -> choose.accept(Scope.ALL))
          .checked(scope.kind() == Scope.Kind.ALL));
      choices.add(Menu.item(texts.currentBranch(), () -> choose.accept(Scope.CURRENT))
          .checked(scope.kind() == Scope.Kind.CURRENT));
      if (!localBranches.isEmpty()) {
        choices.add(Menu.separator());
        for (String branch : localBranches) {
          choices.add(Menu.item(branch, () -> choose.accept(Scope.branch(branch)))
              .checked(scope.kind() == Scope.Kind.BRANCH && branch.equals(scope.branch())));
        }
      }
      items.add(Toolbar.group(Toolbar.menu(Symbol.BRANCH, label, state.scopeMenu, choices)));
    } else {
      state.scopeMenu.close();
    }
    if (options.onFirstParent != null) {
      items.add(Toolbar.group(Toolbar.toggle(
          Symbol.NUMBER_CIRCLE_1,
          texts.firstParent(),
          options.firstParent,
          options.onFirstParent)));
    }
    // Its width comes from the header, not from its items, so what does not fit goes into More.
    return Toolbar.toolbar(state.tools, texts.branchScope(), items)
        .grow(TOOLS_GROW)
        .basis(0)
        .minSize(Theme.CURRENT.get().size().control(), 0); // room for the More button
  }

  private static void attachMenus(
      El list,
      State state,
      List<Commit> commits,
      Map<String, List<Ref>> refsByCommit,
      Options options) {
    if (!options.hasMenu()) {
      state.closeMenu();
      return;
    }
    list.onSecondaryPress((x, y) -> {
      if (state.cursor >= 0 && state.cursor < commits.size()) {
        openRowMenu(state, commits, options, state.cursor, x, y);
      }
    });
    List<Menu.Item> items = List.of();
    if (state.contextMenu.isOpen()) {
      items = buildMenuItems(state, commits, refsByCommit, options);
      if (items.isEmpty()) {
        state.closeMenu();
      }
    } else {
      state.closeMenu();
    }
    Menu.contextMenu(list, state.contextMenu, items);
  }

  private static void openRowMenu(
      State state, List<Commit> commits, Options options, int row, float x, float y) {
    if (state.hasRange() && state.selected(row) && options.rangeMenu != null) {
      state.openRangeMenu(
          commits.get(state.rangeStart()).id(), commits.get(state.rangeEnd()).id(), x, y);
    } else {
      state.openCommitMenu(commits.get(row).id(), x, y);
    }
  }

  private static List<Menu.Item> buildMenuItems(
      State state, List<Commit> commits, Map<String, List<Ref>> refsByCommit, Options options) {
    if (state.menuKind == null || state.menuCommitId == null) {
      return List.of();
    }
    Commit target = findCommit(commits, state.menuCommitId);
    if (target == null) {
      return List.of();
    }
    return switch (state.menuKind) {
      case COMMIT ->
        commitMenuItems(target, refsByCommit.getOrDefault(target.id(), List.of()), options);
      case RANGE -> {
        if (options.rangeMenu == null || state.menuOlderId == null) {
          yield List.of();
        }
        Commit older = findCommit(commits, state.menuOlderId);
        if (older == null) {
          yield List.of();
        }
        List<Menu.Item> items = options.rangeMenu.apply(target, older);
        yield items == null ? List.of() : items;
      }
      case REF -> {
        if (options.refMenu == null || state.menuRef == null) {
          yield List.of();
        }
        List<Ref> commitRefs = refsByCommit.getOrDefault(target.id(), List.of());
        if (!commitRefs.contains(state.menuRef)) {
          yield List.of();
        }
        List<Menu.Item> items = options.refMenu.apply(state.menuRef);
        yield items == null ? List.of() : items;
      }
    };
  }

  private static List<Menu.Item> commitMenuItems(
      Commit commit, List<Ref> rowRefs, Options options) {
    List<Menu.Item> items = new ArrayList<>();
    if (options.commitMenu != null) {
      List<Menu.Item> base = options.commitMenu.apply(commit);
      if (base != null) {
        items.addAll(base);
      }
    }
    if (options.refMenu != null && !rowRefs.isEmpty()) {
      List<Menu.Item> refSubmenus = new ArrayList<>();
      for (Ref ref : rowRefs) {
        if (branchOf(ref, rowRefs) != ref) {
          continue; // HEAD of a branch in the list: its branch has the entry
        }
        List<Menu.Item> refItems = options.refMenu.apply(ref);
        if (refItems != null && !refItems.isEmpty()) {
          refSubmenus.add(Menu.submenu(refTitle(ref, DiagramTexts.CURRENT.get()), refItems));
        }
      }
      if (!refSubmenus.isEmpty()) {
        if (!items.isEmpty()) {
          items.add(Menu.separator());
        }
        items.addAll(refSubmenus);
      }
    }
    return items;
  }

  /** A ref's submenu title with its kind, apart from a branch and a tag of the same name. */
  private static String refTitle(Ref ref, DiagramTexts texts) {
    return switch (ref.kind()) {
      case HEAD ->
        RefPills.DETACHED.equals(ref.name()) ? texts.detachedHead() : texts.headBranch(ref.name());
      case BRANCH -> texts.branch(ref.name());
      case REMOTE -> texts.remoteBranch(ref.name());
      case TAG -> texts.tag(ref.name());
    };
  }

  /** The local branch that a HEAD ref names, when it is among the refs; else the ref itself. */
  private static Ref branchOf(Ref ref, List<Ref> rowRefs) {
    if (ref.kind() == Ref.Kind.HEAD) {
      for (Ref other : rowRefs) {
        if (other.kind() == Ref.Kind.BRANCH && other.name().equals(ref.name())) {
          return other;
        }
      }
    }
    return ref;
  }

  private static Commit findCommit(List<Commit> commits, String id) {
    for (Commit commit : commits) {
      if (commit.id().equals(id)) {
        return commit;
      }
    }
    return null;
  }
}
