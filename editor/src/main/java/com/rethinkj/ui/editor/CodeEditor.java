package com.rethinkj.ui.editor;

import com.rethinkj.ui.App;
import com.rethinkj.ui.CodeWords;
import com.rethinkj.ui.Colors;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drag;
import com.rethinkj.ui.El;
import com.rethinkj.ui.FieldState;
import com.rethinkj.ui.Formatted;
import com.rethinkj.ui.Highlighter;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.Measure;
import com.rethinkj.ui.Scrollbars;
import com.rethinkj.ui.Side;
import com.rethinkj.ui.Spans;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.TextDocument;
import com.rethinkj.ui.TextEdit;
import com.rethinkj.ui.WindowState;
import com.rethinkj.ui.Work;
import com.rethinkj.ui.kit.Button;
import com.rethinkj.ui.kit.Callout;
import com.rethinkj.ui.kit.Find;
import com.rethinkj.ui.kit.Icon;
import com.rethinkj.ui.kit.Markdown;
import com.rethinkj.ui.kit.MarkdownDocument;
import com.rethinkj.ui.kit.Menu;
import com.rethinkj.ui.kit.Popover;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.TextField;
import com.rethinkj.ui.kit.Texts;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Tooltip;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/**
 * An editor of code, such as the SQL of a query: a {@link TextField#codeArea} with line numbers and
 * markers in a gutter on a rail of its own, the caret's line highlighted, the bracket at the caret
 * and its partner marked, the other occurrences of the word at the caret marked, guides in the
 * indentation, the tokens colored by a {@link Highlighter}, such as one of a language module's,
 * and the app's diagnostics marked with a squiggle. Given the app, it also finds and replaces
 * ({@link Find}), goes to a line, goes from diagnostic to diagnostic with F8 and Shift+F8, and has
 * the commands of {@link Command}.
 *
 * <pre>{@code
 * codeEditor(app, state.sql, state.editor, highlighter, value -> state.sql = value)
 *     .key("query").lines(12).wFull()
 * }</pre>
 *
 * <p>Its keys are the field's {@link El#onKey} handler and its marks the field's {@link
 * El#decorate decorator}: a view adds its own and keeps the editor's with {@link El#onKeyFirst} and
 * {@link El#alsoDecorate}. The message that F8 shows is the field's {@link El#whenFocusWithin}
 * look, which a look of the view's own replaces.
 */
public final class CodeEditor {

  private CodeEditor() {}

  /** The markup layer of {@link Command#HIGHLIGHT_USAGES}. */
  private static final String USAGES_LAYER = "usages";

  /**
   * What an editor does besides typing, each as one step of the undo history where it edits, with
   * its keys; {@link #run} runs one, as an Edit menu does.
   */
  public enum Command {
    /**
     * Control+D: selects the word at the caret, then the next occurrence of the selection, round
     * to the start.
     */
    SELECT_NEXT,
    /** Control+Shift+D: puts a copy of the caret's line, or the selected lines, below them. */
    DUPLICATE_LINES,
    /** Alt+Up: moves the caret's line, or the selected lines, up by one. */
    MOVE_LINES_UP,
    /** Alt+Down: moves them down by one. */
    MOVE_LINES_DOWN,
    /** Control+Shift+K: deletes them. */
    DELETE_LINES,
    /**
     * Control+/ (on a German keyboard Control+Shift+7 or Control+#, and Control with the numpad's
     * /): comments the lines out with the highlighter's {@link Highlighter#lineComment}, or back
     * in when each line that is not blank is a comment.
     */
    TOGGLE_COMMENT,
    /**
     * Control+Alt+L: formats the whole text with the highlighter's {@link Highlighter#formatter},
     * the caret and the selection at the same characters that are not white space. A text it
     * cannot format stays as it is: the problem shows as an error diagnostic beside the app's
     * ({@link State#diagnostics}) until the text changes, with its message above the caret, which
     * goes to the problem's start, as F8 does. Nothing for a text that is blank or already
     * formatted. On Windows, AltGr comes as Control+Alt: the characters it makes are typed, and on
     * a layout with one on AltGr+L, such as Polish, that character is typed into the formatted
     * text.
     */
    FORMAT,
    /**
     * Control+Shift+[: folds the innermost foldable bracket range around the caret and moves the
     * caret to the end of its first line.
     */
    FOLD,
    /**
     * Control+Shift+]: unfolds the folded range at the caret's line, or the innermost folded range
     * around it.
     */
    UNFOLD,
    /**
     * Alt+Enter: opens the menu of quick fixes for the diagnostics at the caret, with the first
     * fix highlighted. Nothing where there are no fixes at the caret or the editor is not
     * editable.
     */
    QUICK_FIXES,
    /**
     * Control+Q: shows the app's documentation ({@link State#documentation}) for the symbol at the
     * caret in a popover, until Escape, a press outside, typing or moving the caret.
     */
    QUICK_DOCUMENTATION,
    /**
     * Switches the doc comment at or right before the caret between its rendered view and its raw
     * source, when the highlighter is a {@link Language}. It has no key of its own: Control+Alt+Q,
     * as in other editors, is AltGr+Q on Windows, which types {@code @} on some layouts.
     */
    TOGGLE_DOC_COMMENT,
    /**
     * Control+B: goes to the declaration ({@link State#declaration}) of the symbol at the caret,
     * unfolding and scrolling it into view, or passing a location in another document to {@link
     * State#onOpen}.
     */
    GO_TO_DECLARATION,
    /**
     * Alt+F7: opens a menu at the caret listing the usages ({@link State#usages}) of the symbol at
     * the caret; choosing one goes to its location.
     */
    FIND_USAGES,
    /**
     * Control+Shift+F7: highlights the usages ({@link State#usages}) of the symbol at the caret in
     * this document in the {@code "usages"} markup layer and along the scrollbar, until Escape in
     * the editor.
     */
    HIGHLIGHT_USAGES
  }

  /** How much a {@link Diagnostic} matters. */
  public enum Severity {
    /** Something that is wrong, such as a column the database does not know: the danger color. */
    ERROR,
    /** Something to think twice about: the warning color. */
    WARNING
  }

  /**
   * Something shown on the code of a {@link State#markup markup layer}: a {@link Diagnostic}, a
   * gutter {@link Marker}, a {@link Highlight} behind characters or across whole lines, a version
   * control {@link Change} bar, an inline {@link InlayHint} inside a line, or a {@link Block}
   * shown between lines.
   */
  public sealed interface Mark permits Diagnostic, Marker, Highlight, Change, InlayHint, Block {}

  /**
   * A quick fix for a {@link Diagnostic}: replaces characters {@code from} to {@code to} by {@code
   * text} in the string the diagnostic's {@link State#markup markup layer} was computed for, its
   * positions as the editor shows that string, as a diagnostic's are ({@link State}), with
   * {@code label} shown in the quick fixes menu (Alt+Enter or the gutter bulb on the caret's line).
   *
   * @param label text shown for this fix in the menu
   * @param from start offset in the markup layer's text, 0 or more
   * @param to end offset in the markup layer's text, at least {@code from}
   * @param text replacement text
   */
  public record Fix(String label, int from, int to, String text) {
    public Fix {
      Objects.requireNonNull(label, "label");
      Objects.requireNonNull(text, "text");
      if (from < 0 || to < from) {
        throw new IllegalArgumentException(
            "from must be 0 or more and to at least from, were " + from + " and " + to);
      }
    }
  }

  /**
   * Something the app says about characters {@code from} to {@code to} of the string, such as
   * where the database said a query went wrong: a wavy line under them in the severity's status
   * color, and a marker at the start of the line of {@code from} with the message as its tooltip.
   * May carry {@link Fix quick fixes} offered at the caret via Alt+Enter and the gutter bulb while
   * the editor's text still equals the revision the diagnostic's markup layer was computed for.
   */
  public record Diagnostic(int from, int to, Severity severity, String message, List<Fix> fixes)
      implements Mark {
    public Diagnostic {
      Objects.requireNonNull(severity, "severity");
      Objects.requireNonNull(message, "message");
      fixes = fixes == null ? List.of() : List.copyOf(fixes);
    }

    /** A diagnostic with no quick fixes. */
    public Diagnostic(int from, int to, Severity severity, String message) {
      this(from, to, severity, message, List.of());
    }
  }

  /**
   * A marker in the gutter at the line of position {@code at} of the string: {@code symbol} in
   * {@code tone}'s color, with {@code label} as its tooltip, which a press on it runs {@code
   * onPress} for, such as {@link Symbol#PLAY} "Run statement" at the first line of a statement. A
   * rendered doc comment, whose lines share one gutter cell, shows only the markers of its first
   * line.
   *
   * @param onPress what a press runs, or null for a marker that only shows
   */
  public record Marker(int at, Icon symbol, Icon.Variant tone, String label, Runnable onPress)
      implements Mark {
    public Marker {
      Objects.requireNonNull(symbol, "symbol");
      Objects.requireNonNull(tone, "tone");
      Objects.requireNonNull(label, "label");
    }
  }

  /**
   * A background over characters {@code from} to {@code to} of the string: {@link Tone#OCCURRENCE}
   * paints {@code code().occurrence()} behind those characters (such as the usages of a symbol),
   * and {@link Tone#NOTE} paints {@code code().note()} as a full-line background across every line
   * {@code from} to {@code to} touches, in place of the caret's line band, with a thin stripe at the
   * code edge of the gutter.
   *
   * @param from start offset in the markup layer's text
   * @param to end offset in the markup layer's text
   * @param tone how the highlight is painted
   */
  public record Highlight(int from, int to, Tone tone) implements Mark {
    /** How a {@link Highlight} is painted. */
    public enum Tone {
      /** Behind the highlighted characters in {@code code().occurrence()}. */
      OCCURRENCE,
      /**
       * Across every whole line the highlight touches in {@code code().note()}, with a thin stripe
       * at the code edge of the gutter.
       */
      NOTE
    }

    public Highlight {
      Objects.requireNonNull(tone, "tone");
    }

    /** A character-range highlight in {@link Tone#OCCURRENCE}. */
    public Highlight(int from, int to) {
      this(from, to, Tone.OCCURRENCE);
    }
  }

  /**
   * Lines of characters {@code from} to {@code to} of the string that changed against the version
   * control base: shown as a colored bar in the gutter's change lane and as a tick along the
   * vertical scrollbar. For {@link Kind#DELETED}, {@code from == to} marks the point where lines
   * were removed: before the line of {@code from}, or after it where {@code from} is the end of a
   * line that is not empty, such as lines removed at the end of a text without a final line feed.
   * Top and bottom deletion caps paint independently over any added or modified bar in the same
   * gutter cell.
   *
   * @param from start offset in the markup layer's text, 0 or more
   * @param to end offset in the markup layer's text, at least {@code from}
   * @param kind what changed against the base
   */
  public record Change(int from, int to, Kind kind) implements Mark {
    /** What changed against the version control base. */
    public enum Kind {
      /** Lines added since the base. */
      ADDED,
      /** Lines modified since the base. */
      MODIFIED,
      /** Lines removed at the point {@code from}. */
      DELETED
    }

    public Change {
      Objects.requireNonNull(kind, "kind");
      if (from < 0 || to < from) {
        throw new IllegalArgumentException(
            "from must be 0 or more and to at least from, were " + from + " and " + to);
      }
    }
  }

  /**
   * An inline hint shown inside a line at position {@code at} of the string ({@link El#hints}),
   * such as a parameter name before an argument ({@link El.Hint.Affinity#AFTER}) or an inferred
   * type after a variable name ({@link El.Hint.Affinity#BEFORE}). Hints are not part of the
   * string: the caret stops on both sides of them and copy ignores them. When moved across edits
   * in a {@link State#markup markup layer}, an {@link El.Hint.Affinity#AFTER} hint moves with the
   * text after it (text inserted at {@code at} lands before it), a {@link
   * El.Hint.Affinity#BEFORE} hint moves with the text before it (text inserted at {@code at} lands
   * after it), and either is dropped if text is replaced across {@code at}.
   */
  public record InlayHint(int at, El.Hint.Affinity affinity, String text) implements Mark {
    public InlayHint {
      if (at < 0) {
        throw new IllegalArgumentException("inlay hint offset must be 0 or more, was " + at);
      }
      Objects.requireNonNull(affinity, "affinity");
      Objects.requireNonNull(text, "text");
    }
  }

  /**
   * An element shown between lines in a {@link State#markup markup layer}, below the line of
   * position {@code at} of the string, such as a review thread or inline card. It moves and is
   * dropped like a {@link Marker}: it follows its line through edits elsewhere, is dropped when
   * its line is deleted, and comes back after an undo to the layer's revision.
   *
   * <p>{@code element} is called each time the block is built, so it can read live state (such as
   * a reply draft) without another {@link State#markup} call. Give the returned element a key
   * ({@link El#key}) so focusable controls inside it keep their focus and state across rebuilds.
   * The block stays at the left edge of the view with the view's width while the code scrolls
   * sideways, and focusing a control inside it does not scroll the code horizontally. At the same
   * insert line a mark block appears before any {@link Vision} row of the next line; a block on a
   * line inside a rendered doc comment appears after that comment; an enclosing fold hides it.
   *
   * @param at UTF-16 offset in the markup layer's text, 0 or more
   * @param element builds the element each time the block is shown
   */
  public record Block(int at, Supplier<El> element) implements Mark {
    public Block {
      if (at < 0) {
        throw new IllegalArgumentException("block offset must be 0 or more, was " + at);
      }
      Objects.requireNonNull(element, "element");
    }
  }

  /**
   * A code vision hint shown in a muted row above 0-based {@code line}, such as usage counts or
   * authorship ({@link State#codeVision}). Entries for the same line share one row in list order,
   * aligned with that line's indentation.
   *
   * @param line 0-based line index above which the entry appears
   * @param symbol optional leading icon, or null for text only
   * @param label text shown for this entry
   * @param onPress what a press runs, or null for an entry that only shows
   */
  public record Vision(int line, Icon symbol, String label, Runnable onPress) {
    public Vision {
      if (line < 0) {
        throw new IllegalArgumentException("vision line must be 0 or more, was " + line);
      }
      Objects.requireNonNull(label, "label");
    }
  }

  /**
   * A location in this editor's document or in another document of the app, supplied by {@link
   * State#declaration} or {@link State#usages}. Positions are UTF-16 offsets in the displayed text
   * ({@link State}).
   *
   * @param document null for this editor's own document, or the app's name for another document
   *     (passed to {@link State#onOpen})
   * @param from start offset, 0 or more
   * @param to end offset, at least {@code from}
   * @param label text shown in the find-usages menu; null lets the editor show {@code "<line>:
   *     <trimmed line>"} for this document and {@code document} for another
   */
  public record Location(String document, int from, int to, String label) {
    public Location {
      if (from < 0 || to < from) {
        throw new IllegalArgumentException(
            "from must be 0 or more and to at least from, were " + from + " and " + to);
      }
    }

    /** A location in this editor's own document, with its menu label derived from the line. */
    public Location(int from, int to) {
      this(null, from, to, null);
    }
  }

  /**
   * An inclusive range of 0-based lines in the editor, reported to {@link State#lineAction}.
   *
   * @param first first line index, 0 or more
   * @param last last line index, at least {@code first}
   */
  public record Lines(int first, int last) {
    public Lines {
      if (first < 0 || last < first) {
        throw new IllegalArgumentException(
            "first must be 0 or more and last at least first, were " + first + " and " + last);
      }
    }
  }

  /** The command of a key, or null. */
  static Command command(Key k) {
    int mods = k.modifiers();
    int controlShift = Key.CONTROL | Key.SHIFT;
    return switch (k.name()) {
      case "D" ->
        mods == Key.CONTROL
            ? Command.SELECT_NEXT
            : mods == controlShift ? Command.DUPLICATE_LINES : null;
      case "K" -> mods == controlShift ? Command.DELETE_LINES : null;
      case "ArrowUp" -> mods == Key.ALT ? Command.MOVE_LINES_UP : null;
      case "ArrowDown" -> mods == Key.ALT ? Command.MOVE_LINES_DOWN : null;
      case "/", "#", "NumpadDivide" -> mods == Key.CONTROL ? Command.TOGGLE_COMMENT : null;
      case "7" -> mods == controlShift ? Command.TOGGLE_COMMENT : null;
      case "L" -> mods == (Key.CONTROL | Key.ALT) ? Command.FORMAT : null;
      case "[" -> mods == controlShift ? Command.FOLD : null;
      case "]" -> mods == controlShift ? Command.UNFOLD : null;
      case "Enter" -> mods == Key.ALT ? Command.QUICK_FIXES : null;
      case "Q" -> mods == Key.CONTROL ? Command.QUICK_DOCUMENTATION : null;
      case "B" -> mods == Key.CONTROL ? Command.GO_TO_DECLARATION : null;
      case "F7" ->
        mods == Key.ALT
            ? Command.FIND_USAGES
            : mods == controlShift ? Command.HIGHLIGHT_USAGES : null;
      default -> null;
    };
  }

  /**
   * What the app keeps of an editor in its state, as a {@link Menu.State}: where the caret and the
   * selection are, which the editor updates as they change ({@link El#onSelect}), and a marked
   * block, markers and diagnostics, which the app sets. It also
   * holds the field's editing state ({@link FieldState}), so that an editor that leaves the tree,
   * as the content of a tab that is not active does, comes back with its caret, selection,
   * scroll and undo history: keep one per editor, such as one per tab.
   *
   * <p>Positions, those it reports and those the app sets, are indexes into the string as the
   * editor shows it, in which a carriage return with or without a line feed after it and the
   * separators U+2028 and U+2029 are each one line feed ({@link El#multiline}).
   */
  public static final class State {
    private final FieldState field;
    private final Find.State find = new Find.State();

    /** Creates an editor state with a document of its own. */
    public State() {
      this.field = new FieldState();
    }

    /**
     * Creates an editor state backed by {@code document}, which may be shared with other editors:
     * views of one document share an undo and redo history and update their carets and lines from
     * each other's edits, while keeping their own caret, selection, scroll, folds, blocks and find
     * bar.
     */
    public State(TextDocument document) {
      this.field = new FieldState(Objects.requireNonNull(document, "document"));
    }

    private final Menu.State quickFixes = new Menu.State();
    private List<Fix> fixesShown; // the fixes of the open menu's last build
    private int caret;
    private int anchor;
    private boolean caretPlaced; // whether the caret was explicitly placed, not the initial 0
    private String text = ""; // the string of the editor's last build
    private List<Marker> markers = List.of();
    private LineAction lineAction;
    // A gutter line-action drag: the line it began on and the lines it covers, null while none.
    private int dragAnchor = -1;
    private Lines dragLines;
    private El built; // the field of the last build, also without an app, for the gutter's drag
    private final Map<String, Layer> layers = new LinkedHashMap<>();
    private List<Vision> codeVision = List.of();
    private int blockFrom;
    private int blockTo;
    private boolean blockOutline;
    private boolean occurrences = true;
    private boolean inlineDiagnostics;
    private boolean findBar = true;
    private boolean readOnly;
    private int firstLine = 1;
    // Control+D: the selection it made, and whether it went by whole words from the caret.
    private int nextFrom = -1;
    private int nextTo = -1;
    private boolean nextWords;
    // The editor of the last build, and what it was built with, for the commands.
    private El editor;
    private String value;
    private String lineComment;
    private Function<String, Formatted> formatter;
    private List<Diagnostic> currentDiagnostics = List.of();
    // FORMAT's problem, shown while the app's string is the one it could not format.
    private Formatted.Problem problem;
    private String problemOf;
    // F8: where the diagnostics start whose message shows at the caret; -1 while none does.
    private int shown = -1;
    // Folding: the folded pairs, sorted by their first line, the last build's value and its
    // string as the field shows it (null before the first build), and the last build's pairs that
    // can fold.
    private List<Folded> folds = new ArrayList<>();
    private String builtValue;
    private String builtText;
    private long builtRevision = -1;
    // The strings built while the field's edit log reaches back, newest first, for marks computed a
    // few builds ago; by a 64-bit hash and length, as their text would take too much memory.
    // shortcut: another string of the same hash and length takes its revision, which is unlikely
    // short of crafted text; keep the strings themselves if that is ever seen.
    private final ArrayDeque<Built> recent = new ArrayDeque<>();
    // The folds the field asked to open since the last build ({@link #ask}).
    private final List<El.Fold> asked = new ArrayList<>();
    // The last edits computed, between these two strings and revisions, which folds and layers
    // share.
    private String editsFrom;
    private long editsFromRevision = -1;
    private String editsTo;
    private long editsToRevision = -1;
    private TextEdits edits;
    private List<El.BracketFold> ranges = List.of();
    private List<El.Fold> extraFolds = List.of();
    // Code vision: the rows of the last build's value and entries, rebuilt when either changes.
    private String visionOf;
    private List<Vision> visionFor;
    private Map<Integer, CodeVision.Row> visionRows = Map.of();
    // Quick documentation: provider supplied by the app and the currently open popover.
    private IntFunction<MarkdownDocument> documentation;
    private String documentationBackground;
    private Work docWork;
    private int docWorkOffset = -1;
    private String docWorkText;
    private boolean docWorkHover;
    private MarkdownDocument doc;
    private String docValue;
    private int docFrom = -1;
    private int docTo = -1;
    private int docCaret = -1;
    private boolean docHover;
    private int hoverPos = -1;
    private int hoverMods;
    private int hoverRestedPos = -1;
    private boolean overDoc;
    private double docLeftAt = Double.NaN; // when the pointer left the word and the popover
    // Rendered doc comments (reader mode): off by default.
    private boolean readerMode;
    private Consumer<String> onLink;
    private Language language;
    private Comments comments;
    private List<DocRange> docRanges = List.of();
    private List<DocToggle> docToggles = new ArrayList<>();
    private String docsText; // the string the doc ranges and toggles are positions in
    private long docsRevision = -1;
    private final Map<String, DocComment> parsedDocs = new LinkedHashMap<>(16, 0.75f, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, DocComment> eldest) {
        return size() > 256;
      }
    };
    // Code navigation: declaration and usages providers, open usages menu and Ctrl-hover link.
    private IntFunction<Location> declaration;
    private String declarationBackground;
    private Work declWork;
    private int declWorkOffset = -1;
    private int declWorkFrom = -1;
    private int declWorkTo = -1;
    private String declWorkText;
    private boolean declWorkHover;
    // Control+click's caret, as the press placed it: taken at the build after the press.
    private boolean clickPending;
    private int clickCaret = -1;
    private int clickAnchor = -1;
    private IntFunction<List<Location>> usages;
    private String usagesBackground;
    private Work usagesWork;
    private int usagesWorkOffset = -1;
    private String usagesWorkText;
    private boolean usagesWorkMenu;
    private boolean usagesLoading;
    private Consumer<Location> onOpen;
    private final Menu.State usagesMenu = new Menu.State();
    private List<Location> usagesFound = List.of();
    private List<String> usageLabels = List.of(); // computed once, while the text stays the same
    private String usagesValue;
    private String navValue;
    private int navFrom = -1;
    private int navTo = -1;
    private Location navTarget;
    private Layer usagesShown; // the usages layer HIGHLIGHT_USAGES set, not one of the app's
    // Live diff against a base text and the hunk popover open on a gutter change bar.
    private String baseText;
    private String baseDisplayed;
    private String[] baseLines = new String[0];
    private Diff.BaseIndex baseIndex;
    private Highlighter baseHighlighter;
    private Object[] baseHighlightStates;
    private String diffedBase;
    private String diffedText;
    private long diffedRevision = -1;
    private Diff baseDiff = new Diff(0, 0, List.of());
    private List<Change> baseChanges = List.of();
    private String[] baseNewLines = new String[0];
    private int[] baseNewStarts = {0};
    private String markerSlotsText;
    private List<Marker> markerSlotsMarkers;
    private int markerSlotsCached;
    private final Popover.State changePopover = new Popover.State();
    private int changeHunk = -1;
    private int changeLine = -1;
    // Package-private hooks used by DiffView to assemble diff blocks and unified gutter numbers.
    private ExtraBlocks extraBlocks;
    private OldNumbers oldNumbers;
    private int minMarkerSlots;
    // In a diff view: no band behind the caret's line, which its tints and fillers would mix with,
    // and no folds, which would hide lines on one side only.
    boolean diff;

    record ExtraBlocks(
        List<El.Block> blocks,
        Function<El.Block, El> builder,
        Consumer<El.Block> reveal,
        Function<El.Block, El> gutter,
        BlockPair pair) {}

    @FunctionalInterface
    interface BlockPair {
      Object key(int insertLine, int ordinal);
    }

    record OldNumbers(int maxLine, int newMaxLine, IntFunction<String> label) {}

    private record LineAction(Icon symbol, String label, Consumer<Lines> onPress) {}

    void extraBlocks(ExtraBlocks extraBlocks) {
      this.extraBlocks = extraBlocks;
    }

    void oldNumbers(OldNumbers oldNumbers) {
      this.oldNumbers = oldNumbers;
    }

    void minMarkerSlots(int slots) {
      this.minMarkerSlots = Math.max(0, slots);
    }

    El editor() {
      return editor;
    }

    /**
     * Whether the editor has its find bar and the keys that open it (Control+F, Control+H, F3,
     * Control+G); on unless set, given the app.
     */
    public State findBar(boolean on) {
      findBar = on;
      return this;
    }

    /** The state of the editor's find bar. */
    public Find.State find() {
      return find;
    }

    /**
     * Whether the other occurrences of the word at the caret are marked while nothing or a whole
     * word is selected; on unless set.
     */
    public State occurrences(boolean on) {
      occurrences = on;
      return this;
    }

    /**
     * Whether the message of the most severe diagnostic on each line shows muted after the line's
     * end, in the severity's status color and cut off at the field's edge; off unless set. A folded
     * range's first line shows only diagnostics that start on that line, and lines replaced by a
     * rendered doc comment show nothing.
     */
    public State inlineDiagnostics(boolean on) {
      inlineDiagnostics = on;
      return this;
    }

    /**
     * Whether the editor only shows its string, as a field made {@link El#readOnly}: it takes the
     * focus, and its text can be selected, copied and found, but not changed, so that it needs no
     * handler. Off unless set.
     */
    public State readOnly(boolean on) {
      readOnly = on;
      return this;
    }

    /**
     * Numbers the gutter's lines from {@code line}, for an excerpt of a larger file; 1 unless set.
     * Go to line takes and shows the same numbers; {@link #line} still counts from 1 in the
     * editor's string.
     *
     * @throws IllegalArgumentException if {@code line} is less than 1
     */
    public State firstLine(int line) {
      find.firstLine(line);
      firstLine = line;
      return this;
    }

    /**
     * Whether standalone doc comments are rendered in place of their raw lines when the
     * highlighter is a {@link Language}; off unless set. Changing the mode clears per-comment
     * toggles. Comments are found a bounded part per build: with its app ({@link
     * #codeEditor(App, String, State, Highlighter, Consumer)}), the editor builds again on the
     * next frames until it has found all; without it, only builds for other reasons go on.
     */
    public State readerMode(boolean on) {
      if (readerMode != on) {
        readerMode = on;
        docToggles.clear();
      }
      return this;
    }

    /** Whether reader mode is on. */
    public boolean readerMode() {
      return readerMode;
    }

    /**
     * Receives the destination of a link pressed inside a rendered doc comment, as {@link
     * Markdown.Options#onLink} gives it; null for none.
     */
    public State onLink(Consumer<String> handler) {
      this.onLink = handler;
      return this;
    }

    /** The caret, as an index into the string. */
    public int caret() {
      return caret;
    }

    /**
     * The caret's line in the editor's string, from 1: the number of line breaks before it, plus
     * one (regardless of {@link #firstLine}). Like {@link #column}, it is about the string of the
     * editor's last build, so a view reads it after building the editor, as for a status bar below
     * it.
     */
    public int line() {
      return position()[0];
    }

    /**
     * The caret's column, from 1: the characters before it on its line, plus one. A character is
     * one {@code char} of the string, as in every position the editor reports, so a tab counts as
     * one however wide it shows, and an emoji outside the Basic Multilingual Plane as two.
     */
    public int column() {
      return position()[1];
    }

    // The caret's line and column in the editor's string, whose line breaks are as it shows them.
    private int[] position() {
      int line = 1;
      int start = 0;
      int at = 0;
      for (int i = 0; i < text.length() && at < caret; i++, at++) {
        char c = text.charAt(i);
        if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
          i++;
        }
        if (c == '\n' || c == '\r' || c == '\u2028' || c == '\u2029') {
          line++;
          start = at + 1;
        }
      }
      return new int[] {line, at - start + 1};
    }

    /** The other end of the selection; the caret's position when nothing is selected. */
    public int anchor() {
      return anchor;
    }

    /**
     * Selects from {@code anchor} to {@code caret}, or puts the caret there when they are equal,
     * and scrolls it into view, at the editor's next build: also while the editor is not in the
     * tree, as in a tab that is not shown ({@link FieldState#select}).
     */
    public State select(int caret, int anchor) {
      field.select(caret, anchor);
      this.caret = caret;
      this.anchor = anchor;
      caretPlaced = true;
      return this;
    }

    /**
     * Replaces the selection by {@code text}, or puts it in at the caret, with the caret after it,
     * as one step of the undo history, such as a snippet from a button beside the editor: right
     * after the handler that calls it, in the editor of the tree built from what the handler
     * changed ({@link FieldState#replaceSelection}); before the editor's first build, edits are
     * kept in order and run when it first attaches. Once it has been in a tree, nothing happens
     * while it is not in it.
     */
    public State replaceSelection(String text) {
      field.replaceSelection(text);
      return this;
    }

    /**
     * Replaces the selection by {@code text} as {@link #replaceSelection(String)} does, with the
     * caret at {@code caret} in {@code text}, such as between the parentheses of {@code "()"}
     * ({@link FieldState#replaceSelection(String, int)}).
     *
     * @throws IllegalArgumentException if {@code caret} is negative or beyond {@code text}
     */
    public State replaceSelection(String text, int caret) {
      field.replaceSelection(text, caret);
      return this;
    }

    /**
     * Replaces characters {@code from} to {@code to} of the string by {@code text}, with the caret
     * at {@code caret} in {@code text}, as {@link #replaceSelection(String, int)} does with the
     * selection: for text at a place the app computed, such as a line below the one with the
     * caret. The positions are taken as they are, and Control+Z brings back the selection from
     * before ({@link FieldState#replace}).
     *
     * @throws IllegalArgumentException if {@code from} is negative, {@code to} is before it, or
     *     {@code caret} is negative or beyond {@code text}
     */
    public State replace(int from, int to, String text, int caret) {
      field.replace(from, to, text, caret);
      return this;
    }

    /**
     * Marks the lines of characters {@code from} to {@code to} of the string on the gutter's rail,
     * tinted with {@code code().block()} beside a line in the accent's edge, such as the statement
     * that Control+Enter would run. With {@link #blockOutline} on, also draws a thin outline around
     * the block's text in the code area. {@code from == to} marks none.
     */
    public State block(int from, int to) {
      blockFrom = from;
      blockTo = to;
      return this;
    }

    /** Marks no block of lines. */
    public State noBlock() {
      return block(0, 0);
    }

    /**
     * Whether the {@link #block marked block} also draws a thin outline around its text in the code
     * area, in the accent's edge color, from the smallest start column of its lines to after its
     * widest line; off unless set. Where the block's first line starts after other text, or its
     * last line ends before other text, the outline steps around that text, so it encloses only
     * the block.
     */
    public State blockOutline(boolean on) {
      blockOutline = on;
      return this;
    }

    /**
     * Shows {@code markers} in the gutter, each at its position's line in the current string, in
     * place of those before: each gets its own slot in the icon lane after the diagnostic slot and
     * any {@link #markup} markers on that line. A rendered doc comment, whose lines share one
     * gutter cell, shows only the markers of its first line. These positions
     * are not moved with edits; for markers that move with edits, pass them to {@link #markup}.
     */
    public State markers(List<Marker> markers) {
      this.markers = List.copyOf(markers);
      return this;
    }

    /**
     * Offers an action on any line from the gutter and the editor's context menu, such as starting
     * a review comment. While set, hovering a line's gutter cell shows {@code symbol} as a quiet
     * icon button in the icon lane to the left of the line number, with {@code label} as its
     * tooltip and accessible name, and reserves that slot on every line so line numbers do not
     * shift. Pressing the button passes its line to {@code onPress}, or the selected lines when it
     * lies inside a selection spanning several lines; pressing and dragging over the gutter picks a
     * range in either direction, previewed in {@code code().note()}, and reports it on
     * release (Escape cancels). Passing a null {@code symbol} or {@code onPress} removes it.
     */
    public State lineAction(Icon symbol, String label, Consumer<Lines> onPress) {
      if (symbol == null || onPress == null) {
        lineAction = null;
        dragLines = null;
        return this;
      }
      Objects.requireNonNull(label, "label");
      lineAction = new LineAction(symbol, label, onPress);
      return this;
    }

    /**
     * Sets the marks of layer {@code layer} (one layer per provider, such as {@code "analysis"},
     * {@code "vcs"}, {@code "references"}, {@code "hints"} or {@code "app"}), in place of that layer's
     * marks before, computed for {@code text}. All layers show together: {@link Diagnostic}s draw squiggles,
     * show in the gutter's first icon slot, mark the scrollbar and take part in F8/Shift+F8,
     * {@link Marker}s show side by side in the gutter's icon lane (layers in order, then {@link
     * #markers}), {@link Highlight}s draw a character background in {@code code().occurrence()}
     * ({@link Highlight.Tone#OCCURRENCE}) or a whole-line tint in {@code code().note()} with a
     * gutter stripe ({@link Highlight.Tone#NOTE}), {@link Change}s draw a bar in the gutter's
     * change lane and ticks along the vertical scrollbar, {@link InlayHint}s show inline inside
     * their lines, and {@link Block}s show elements below their lines.
     *
     * <p>{@code text} is the revision the marks were computed for and may be older than the
     * editor's current value. The marks move with each change of the value, each edit of a bulk
     * change such as Replace All or a format on its own, and the originals show again when the
     * value is {@code text} again, as after an undo: a range {@code [from, to)} does not grow at
     * its ends (text inserted at {@code from} lands before it, at {@code to} after it), a point
     * ({@code from == to}, a {@link Marker}'s or {@link Block}'s {@code at}, and an {@link
     * El.Hint.Affinity#AFTER} {@link InlayHint}) moves with the text after it (text inserted at it
     * lands before it), a {@link El.Hint.Affinity#BEFORE} {@link InlayHint} moves with the text
     * before it (text inserted at it lands after it), and a range whose characters are deleted or
     * replaced or that gets text inserted strictly inside, a point inside replaced text, or a
     * {@link Marker} or {@link Block} at the start of deleted whole lines, is dropped.
     */
    public State markup(String layer, String text, List<? extends Mark> marks) {
      Objects.requireNonNull(layer, "layer");
      List<Mark> copy = List.copyOf(marks);
      if (copy.isEmpty()) {
        layers.remove(layer);
        return this;
      }
      Objects.requireNonNull(text, "text");
      String shown = displayed(text);
      boolean known = shown.equals(builtText);
      long rev = known ? builtRevision : revisionOf(shown);
      if (known) { // or the field's newer revision, if its edits since lead to the same string
        long now = field.revision(shown);
        rev = now > rev && !field.editsSince(rev, shown).isEmpty() ? now : rev;
      }
      layers.put(layer, new Layer(shown, rev, known, copy));
      return this;
    }

    /** The newest revision built with {@code shown}, or -1. */
    private long revisionOf(String shown) {
      long hash = hash(shown);
      for (Built built : recent) {
        if (built.hash() == hash && built.length() == shown.length()) {
          return built.revision();
        }
      }
      return -1;
    }

    /** Clears the marks of layer {@code layer}. */
    public State noMarkup(String layer) {
      Objects.requireNonNull(layer, "layer");
      layers.remove(layer);
      return this;
    }

    /**
     * Tracks live line changes against {@code baseText}, such as the version control base: the
     * editor diffs its current text against {@code baseText} as it changes, shows the resulting
     * {@link Change} bars in the gutter and ticks along the vertical scrollbar, widens a hovered
     * bar without shifting the gutter, and opens a hunk popover on press to step between hunks,
     * inspect or copy removed base lines, and revert a hunk as one undo step. Passing {@code null}
     * clears base tracking and closes any open hunk popover.
     */
    public State baseText(String baseText) {
      if (!Objects.equals(this.baseText, baseText)) {
        this.baseText = baseText;
        if (baseText == null) {
          clearBaseDiff();
        }
      }
      return this;
    }

    /** The base text tracked for live change markers, or {@code null} when none is set. */
    public String baseText() {
      return baseText;
    }

    private void clearBaseDiff() {
      baseDisplayed = null;
      baseLines = new String[0];
      baseIndex = null;
      baseHighlighter = null;
      baseHighlightStates = null;
      diffedBase = null;
      diffedText = null;
      diffedRevision = -1;
      baseDiff = new Diff(0, 0, List.of());
      baseChanges = List.of();
      baseNewLines = new String[0];
      baseNewStarts = new int[] {0};
      closeChangePopover();
    }

    private void closeChangePopover() {
      changePopover.close();
      changeHunk = -1;
      changeLine = -1;
    }

    private void openChange(int hunkIndex, int lineIndex) {
      if (hunkIndex < 0 || hunkIndex >= baseDiff.hunks().size()) {
        closeChangePopover();
        return;
      }
      changeHunk = hunkIndex;
      changeLine = lineIndex;
      changePopover.open();
    }

    private void updateBaseDiff() {
      if (baseText == null) {
        return;
      }
      String text = builtText == null ? "" : builtText;
      boolean baseChanged = !baseText.equals(diffedBase);
      boolean textChanged = !text.equals(diffedText);
      if (baseChanged || textChanged) {
        if (baseChanged) {
          baseDisplayed = displayed(baseText);
          baseLines = Diff.splitLines(baseDisplayed);
          baseIndex = new Diff.BaseIndex(baseLines);
          baseHighlighter = null;
          baseHighlightStates = null;
        }
        String[] newLines;
        int[] newStarts;
        if (!textChanged) {
          newLines = baseNewLines;
          newStarts = baseNewStarts;
        } else if (diffedText != null && baseNewLines.length > 0) {
          Diff.Split split =
              updateSplit(diffedText, diffedRevision, baseNewLines, baseNewStarts, text);
          newLines = split.lines();
          newStarts = split.starts();
        } else {
          newLines = Diff.splitLines(text);
          newStarts = Diff.lineStarts(newLines);
        }
        Diff nextDiff = Diff.diffLines(baseIndex, newLines);
        List<Change> nextChanges = nextDiff.changes(text, newStarts);
        if (changePopover.isOpen() && (baseChanged || !nextDiff.equals(baseDiff))) {
          closeChangePopover();
        }
        diffedBase = baseText;
        diffedText = text;
        diffedRevision = builtRevision;
        baseDiff = nextDiff;
        baseChanges = nextChanges;
        baseNewLines = newLines;
        baseNewStarts = newStarts;
      }
      if (!changePopover.isOpen()) {
        changeHunk = -1;
        changeLine = -1;
      } else if (changeHunk < 0 || changeHunk >= baseDiff.hunks().size()) {
        closeChangePopover();
      }
    }

    private Diff.Split updateSplit(
        String oldText, long oldRev, String[] oldLines, int[] oldStarts, String newText) {
      if (oldRev >= 0 && oldRev < builtRevision) {
        List<TextEdit> logged = field.editsSince(oldRev, newText);
        if (logged.size() == 1) {
          TextEdit e = logged.getFirst();
          if (e.from() >= 0
              && e.to() >= e.from()
              && e.to() <= oldText.length()
              && oldText.length() - (e.to() - e.from()) + e.text().length() == newText.length()) {
            return Diff.updateLines(oldText, oldLines, oldStarts, newText, e.from(), e.to());
          }
        }
      }
      int oldLen = oldText.length();
      int newLen = newText.length();
      int minLen = Math.min(oldLen, newLen);
      int prefix = 0;
      while (prefix < minLen && oldText.charAt(prefix) == newText.charAt(prefix)) {
        prefix++;
      }
      int oldEnd = oldLen;
      int newEnd = newLen;
      while (oldEnd > prefix
          && newEnd > prefix
          && oldText.charAt(oldEnd - 1) == newText.charAt(newEnd - 1)) {
        oldEnd--;
        newEnd--;
      }
      return Diff.updateLines(oldText, oldLines, oldStarts, newText, prefix, oldEnd);
    }

    private int markerSlotsFor(String text, List<Marker> markers) {
      if (markers.isEmpty()) {
        return 0;
      }
      if (text == markerSlotsText && markers == markerSlotsMarkers) {
        return markerSlotsCached;
      }
      int slots = maxMarkersPerLine(text, markers);
      markerSlotsText = text;
      markerSlotsMarkers = markers;
      markerSlotsCached = slots;
      return slots;
    }

    private Object[] baseStartStates(Highlighter highlighter) {
      if (highlighter == null || baseLines.length == 0) {
        return new Object[0];
      }
      if (Objects.equals(baseHighlighter, highlighter) && baseHighlightStates != null) {
        return baseHighlightStates;
      }
      Object[] states = new Object[baseLines.length];
      Object cur = null;
      for (int i = 0; i < baseLines.length; i++) {
        states[i] = cur;
        cur = highlighter.line(baseLines[i], cur, new Spans(baseLines[i].length()));
      }
      baseHighlighter = highlighter;
      baseHighlightStates = states;
      return states;
    }

    /**
     * Shows code vision {@code entries} above their lines, in place of those before. Entries for
     * the same line share one inserted block row above it, in list order, aligned with that line's
     * indentation; pass an empty list to clear them.
     */
    public State codeVision(List<Vision> entries) {
      this.codeVision = List.copyOf(Objects.requireNonNull(entries, "entries"));
      return this;
    }

    /**
     * Shorthand for {@link #markup markup("diagnostics", text, diagnostics)}: shows {@code
     * diagnostics} about {@code text}, in place of those before. They move with edits elsewhere in
     * the text, are dropped when their own characters are edited, and come back with an undo back
     * to {@code text}. Each has a squiggle under it in its severity's status color, and each line
     * where one starts has a marker, of the worst severity among them, whose tooltip is their
     * messages. A tree dump shows the squiggles under them on the editor as {@code squiggle
     * <from>-<to>} while their lines are in view, and the marker in the line's cell, with the
     * messages of its errors as {@code error=} and of its warnings as {@code warning=}.
     *
     * <p>Given the app, F8 puts the caret at the start of the next diagnostic after it, Shift+F8 at
     * the start of the one before, round at the ends, and the message of those that start there
     * shows above the caret, as their marker's tooltip, while the editor has the focus, until the
     * caret leaves them or Escape hides it; a tree dump shows it as an overlay of the editor, {@code
     * role=tooltip} with the message as the label. Without diagnostics the keys do nothing.
     */
    public State diagnostics(String text, List<Diagnostic> diagnostics) {
      return markup("diagnostics", text, diagnostics);
    }

    /** Shorthand for {@link #noMarkup noMarkup("diagnostics")}. */
    public State noDiagnostics() {
      return noMarkup("diagnostics");
    }

    /** The folded line ranges of the editor, sorted by their first line. */
    public List<El.Fold> folds() {
      return folds.stream().map(Folded::lines).toList();
    }

    /**
     * Sets the folded line ranges of the editor, in place of those before, such as ranges saved
     * with a document. A range folds the pair of brackets that can fold on its first line; one
     * whose first line has none is dropped once that part of the text has been read.
     */
    public State folds(List<El.Fold> folds) {
      this.folds = sorted(Objects.requireNonNull(folds, "folds").stream()
          .map(f -> new Folded(f, -1, -1))
          .toList());
      return this;
    }

    /**
     * Supplies additional foldable line ranges beyond bracket pairs, such as multi-line SQL
     * statements or indentation blocks. A range whose first line already has a bracket fold is
     * skipped; pass an empty list for none.
     */
    public State foldRanges(List<El.Fold> foldRanges) {
      this.extraFolds = List.copyOf(Objects.requireNonNull(foldRanges, "foldRanges"));
      return this;
    }

    /**
     * Supplies quick documentation for a character offset in the editor's string: a {@link
     * MarkdownDocument} to show in a popover, or null for none. Shown below a word after the
     * pointer rests on it for {@link Theme.Motion#tooltipDelay}, and at the caret on Control+Q
     * ({@link Command#QUICK_DOCUMENTATION}). Replaces any {@link #documentationInBackground}
     * provider. Null, the default, disables quick documentation.
     */
    public State documentation(IntFunction<MarkdownDocument> provider) {
      if (documentationBackground != null) {
        cancelDocWork();
      }
      documentation = provider;
      documentationBackground = null;
      if (provider == null) {
        closeDocumentation();
      }
      return this;
    }

    /**
     * As {@link #documentation(IntFunction)}, but {@code provider} runs on another thread through
     * {@link App#background} under {@code name}, which {@link App#await} names. Replaces any plain
     * {@link #documentation(IntFunction)} provider. Only the latest request delivers:  a request
     * for another offset or another text cancels the one before, and a result that arrives for a
     * text other than the editor's current one is dropped. On Control+Q and hover, the popover
     * opens when the documentation arrives if the caret or pointer is still on the same word;
     * nothing shows for null. {@code provider} runs off the app's thread and must not touch state
     * that the app's thread mutates. Passing null for {@code provider} disables quick
     * documentation.
     *
     * @param name what the work is called, which {@link App#await} names
     */
    public State documentationInBackground(String name, IntFunction<MarkdownDocument> provider) {
      if (provider == null) {
        return documentation(null);
      }
      Objects.requireNonNull(name, "name");
      if (!name.equals(documentationBackground)) {
        cancelDocWork();
      }
      documentation = provider;
      documentationBackground = name;
      return this;
    }

    private void clearDocWorkFields() {
      docWork = null;
      docWorkOffset = -1;
      docWorkText = null;
      docWorkHover = false;
    }

    private void cancelDocWork() {
      if (docWork != null) {
        docWork.cancel();
      }
      clearDocWorkFields();
    }

    /** Whether a popover shows, or Control+Q's is on its way. */
    private boolean documentationShown() {
      return doc != null || docWork != null && !docWorkHover;
    }

    /** Escape: closes the popover, and stops Control+Q's that is on its way. */
    private void dismissDocumentation() {
      closeDocumentation();
      if (docWork != null && !docWorkHover) {
        cancelDocWork();
      }
    }

    private void closeDocumentation() {
      doc = null;
      docValue = null;
      docFrom = -1;
      docTo = -1;
      docCaret = -1;
      docHover = false;
      overDoc = false;
      docLeftAt = Double.NaN;
    }

    /**
     * Supplies the declaration of the symbol at a character offset in the editor's string, or null
     * for none. Reached with Control+B ({@link Command#GO_TO_DECLARATION}) or Control+click, which
     * underlines the hovered word and shows a pointer cursor while Control is held. Replaces any
     * {@link #declarationInBackground} provider. Null, the default, disables go to declaration.
     */
    public State declaration(IntFunction<Location> provider) {
      if (declarationBackground != null) {
        cancelDeclWork();
        clearNavigation(); // the background provider's underline
      }
      declaration = provider;
      declarationBackground = null;
      if (provider == null) {
        clearNavigation();
      }
      return this;
    }

    /**
     * As {@link #declaration(IntFunction)}, but {@code provider} runs on another thread through
     * {@link App#background} under {@code name}, which {@link App#await} names. Replaces any plain
     * {@link #declaration(IntFunction)} provider. Only the latest request delivers:  a request for
     * another offset or another text cancels the one before, and a result that arrives for a text
     * other than the editor's current one is dropped. Control+B and Control+click go to the
     * declaration when it arrives if the caret and the text are unchanged. Control+hover starts the
     * request after {@link Theme.Motion#tooltipDelay} and underlines the word once a declaration
     * arrives for it. {@code provider} runs off the app's thread and must not touch state that the
     * app's thread mutates. Passing null for {@code provider} disables go to declaration.
     *
     * @param name what the work is called, which {@link App#await} names
     */
    public State declarationInBackground(String name, IntFunction<Location> provider) {
      if (provider == null) {
        return declaration(null);
      }
      Objects.requireNonNull(name, "name");
      if (!name.equals(declarationBackground)) {
        cancelDeclWork();
        clearNavigation(); // the other provider's underline
      }
      declaration = provider;
      declarationBackground = name;
      return this;
    }

    private void clearDeclWorkFields() {
      declWork = null;
      declWorkOffset = -1;
      declWorkFrom = -1;
      declWorkTo = -1;
      declWorkText = null;
      declWorkHover = false;
    }

    private void cancelDeclWork() {
      if (declWork != null) {
        declWork.cancel();
      }
      clearDeclWorkFields();
    }

    /**
     * Supplies the usages of the symbol at a character offset in the editor's string, or null or an
     * empty list for none. Listed in a menu at the caret with Alt+F7 ({@link Command#FIND_USAGES})
     * and highlighted in this document in the {@code "usages"} markup layer with Control+Shift+F7
     * ({@link Command#HIGHLIGHT_USAGES}). Replaces any {@link #usagesInBackground} provider. Null,
     * the default, disables finding and highlighting usages.
     */
    public State usages(IntFunction<List<Location>> provider) {
      if (usagesBackground != null) {
        cancelUsagesWork();
      }
      usages = provider;
      usagesBackground = null;
      if (provider == null) {
        closeUsagesMenu();
        clearUsages();
      }
      return this;
    }

    /**
     * As {@link #usages(IntFunction)}, but {@code provider} runs on another thread through {@link
     * App#background} under {@code name}, which {@link App#await} names. Replaces any plain {@link
     * #usages(IntFunction)} provider. Only the latest request delivers:  a request for another
     * offset or another text cancels the one before, and a result that arrives for a text other
     * than the editor's current one is dropped. Alt+F7 opens the usages menu at once with a
     * "Loading…" row until the usages arrive (closing if none); Control+Shift+F7 highlights when
     * the usages arrive. {@code provider} runs off the app's thread and must not touch state that
     * the app's thread mutates. Passing null for {@code provider} disables finding and
     * highlighting usages.
     *
     * @param name what the work is called, which {@link App#await} names
     */
    public State usagesInBackground(String name, IntFunction<List<Location>> provider) {
      if (provider == null) {
        return usages(null);
      }
      Objects.requireNonNull(name, "name");
      if (!name.equals(usagesBackground)) {
        cancelUsagesWork();
      }
      usages = provider;
      usagesBackground = name;
      return this;
    }

    private void clearUsagesWorkFields() {
      usagesWork = null;
      usagesWorkOffset = -1;
      usagesWorkText = null;
      usagesWorkMenu = false;
      usagesLoading = false;
    }

    private void cancelUsagesWork() {
      if (usagesWork != null) {
        usagesWork.cancel();
      }
      clearUsagesWorkFields();
    }

    /**
     * Called when navigating to a {@link Location} whose {@link Location#document document} is not
     * null: the app opens that document and selects the location on its {@link State}. Without a
     * handler, locations in other documents do nothing.
     */
    public State onOpen(Consumer<Location> handler) {
      onOpen = handler;
      return this;
    }

    private void closeUsagesMenu() {
      usagesMenu.close();
      if (usagesWork != null && usagesWorkMenu) {
        cancelUsagesWork();
      } else {
        usagesLoading = false;
      }
      usagesFound = List.of();
      usageLabels = List.of();
      usagesValue = null;
    }

    /**
     * Removes the usages layer if it is still the one HIGHLIGHT_USAGES set, and stops highlighting
     * that is on its way; whether it did either.
     */
    private boolean clearUsages() {
      boolean pending = false;
      if (usagesWork != null && !usagesWorkMenu) {
        pending = usagesWorkText.equals(builtText); // one for an older text would not show
        cancelUsagesWork();
      }
      boolean own = usagesShown != null && layers.get(USAGES_LAYER) == usagesShown;
      if (own) {
        layers.remove(USAGES_LAYER);
      }
      usagesShown = null;
      return own || pending;
    }

    private void clearNavigation() {
      navValue = null;
      navFrom = -1;
      navTo = -1;
      navTarget = null;
    }

    private void fold(El.BracketFold pair) {
      List<Folded> next = new ArrayList<>(folds);
      next.add(new Folded(pair.lines(), pair.open(), pair.close()));
      folds = sorted(next);
    }

    private void unfold(El.Fold fold) {
      folds.removeIf(f -> f.lines().first() == fold.first());
    }

    /**
     * The field asks to open a fold: for a press on its mark, a caret on a line it hides, and an
     * edit across it, such as Replace All or a format. That waits for the next build, which opens
     * it only when the string stayed the same: an edit keeps the folds whose brackets it keeps,
     * and the field asks again where it left the caret on a hidden line.
     */
    private void ask(El.Fold fold) {
      asked.add(fold);
    }

    private TextEdits edits(String from, long fromRevision, String to, long toRevision) {
      if (fromRevision != editsFromRevision
          || toRevision != editsToRevision
          || !from.equals(editsFrom)
          || !to.equals(editsTo)) { // the same strings and revisions at once
        TextEdits computed = null;
        if (fromRevision >= 0 && fromRevision < toRevision) {
          List<TextEdit> logged = field.editsSince(fromRevision, to);
          if (!logged.isEmpty()) {
            computed = TextEdits.fromEdits(from, logged, to);
          }
        }
        edits = computed != null ? computed : TextEdits.between(from, to);
        editsFrom = from;
        editsFromRevision = fromRevision;
        editsTo = to;
        editsToRevision = toRevision;
      }
      return edits;
    }

    private El.Fold foldAt(int line) {
      for (Folded f : folds) {
        if (f.lines().first() == line) {
          return f.lines();
        }
      }
      return null;
    }

    private static boolean changed(String from, long fromRevision, String to, long toRevision) {
      return !to.equals(from) || (fromRevision >= 0 && toRevision > fromRevision);
    }

    private void updateFolds(String value, El editor, El.BracketFolds found) {
      // The field's string is read again only for a new value: it converts line breaks anew.
      String text = value.equals(builtValue) ? builtText : editor.text().string();
      long revision = field.revision(text);
      boolean edited = builtText != null && changed(builtText, builtRevision, text, revision);
      if (value.equals(builtValue) && !edited) {
        asked.forEach(this::unfold);
      }
      asked.clear();
      if (!folds.isEmpty()) {
        if (edited) {
          folds =
              shiftFolds(edits(builtText, builtRevision, text, revision), folds, builtText, text);
        }
        folds = reconcileFolds(folds, found, text);
      }
      if (revision != builtRevision || !text.equals(builtText)) {
        recent.addFirst(new Built(hash(text), text.length(), revision));
        if (recent.size() > RECENT) {
          recent.removeLast();
        }
      }
      builtValue = value;
      builtText = text;
      builtRevision = revision;
      ranges = found.folds();
    }

    /**
     * Finds the doc comments of the last build's string, a bounded part per build, and moves the
     * toggles across its edits. Comments past the part scanned so far keep their moved ranges
     * until the scan reaches them, so an edit does not show them raw for the frames it takes.
     */
    private void updateDocs(Highlighter highlighter, App<?> app) {
      Language lang = highlighter instanceof Language l ? l : null;
      if (!Objects.equals(language, lang)) { // such as the same language in another palette
        language = lang;
        // Scanned again, as its comments may differ; the toggles move on and are checked then.
        comments = null;
        docRanges = List.of();
        parsedDocs.clear();
      }
      if (language == null || (!readerMode && docToggles.isEmpty())) {
        comments = null;
        docRanges = List.of();
        docsText = null;
        docsRevision = -1;
        return;
      }
      String text = builtText;
      long revision = builtRevision;
      TextEdits moved = docsText == null || !changed(docsText, docsRevision, text, revision)
          ? null
          : edits(docsText, docsRevision, text, revision);
      if (moved != null) {
        docRanges = moveDocs(docRanges, moved);
        docToggles = shiftDocToggles(moved, docToggles, readerMode);
      }
      Comments scanned = Comments.scan(text, language, comments);
      if (scanned != comments || moved != null) {
        comments = scanned;
        int boundary = scanned.boundary();
        docRanges = eligibleDocs(text, candidates(scanned, docRanges, boundary));
        docToggles = reconcileDocToggles(docToggles, docRanges, boundary);
      }
      docsText = text;
      docsRevision = revision;
      // A caret placed in a comment, such as by Go to Line before the scan reached it or after
      // typing one, shows it raw; the untouched initial caret at 0 keeps a header comment rendered.
      // The build that answers an edit still has the caret from before it, so the next one checks.
      DocRange atCaret = moved != null || docRanges.isEmpty()
          ? null
          : caretPlaced ? docContainingLine(lineOf(text, caret)) : docContaining(caret);
      if (atCaret != null && isDocRendered(atCaret)) {
        revealDoc(atCaret);
      }
      if (!scanned.complete() && app != null) {
        app.after(0, () -> {}); // the next frame builds again and scans on
      }
    }

    /**
     * Scans {@code text} far enough past {@code throughLine} for {@link Command#TOGGLE_DOC_COMMENT}
     * to find any doc comment on or right next to the caret's line, resuming an earlier scan when
     * the text has not changed so later builds can go on from there.
     */
    private void ensureDocRanges(String text, int throughLine) {
      if (language == null) {
        return;
      }
      long revision = field.revision(text);
      boolean edited = docsText != null && changed(docsText, docsRevision, text, revision);
      boolean same = text.equals(docsText);
      Comments scanned = same ? comments : null;
      int through = lineEnd(text, throughLine);
      while (scanned == null
          || (!scanned.complete()
              && (scanned.boundary() <= through || reachesBoundary(scanned, through)))) {
        scanned = Comments.scan(text, language, scanned);
      }
      int boundary = scanned.boundary();
      if (same && scanned == comments && !edited) {
        return;
      }
      if (edited) {
        TextEdits moved = edits(docsText, docsRevision, text, revision);
        docRanges = moveDocs(docRanges, moved);
        docToggles = shiftDocToggles(moved, docToggles, readerMode);
      }
      comments = scanned;
      docRanges = eligibleDocs(text, candidates(scanned, docRanges, boundary));
      docToggles = reconcileDocToggles(docToggles, docRanges, boundary);
      docsText = text;
      docsRevision = revision;
    }

    /** The doc comment that holds {@code at} after its first character, or null. */
    private DocRange docContaining(int at) {
      int lo = 0;
      int hi = docRanges.size() - 1;
      while (lo <= hi) {
        int mid = (lo + hi) >>> 1;
        DocRange r = docRanges.get(mid);
        if (at <= r.start()) {
          hi = mid - 1;
        } else if (at > r.end()) {
          lo = mid + 1;
        } else {
          return r;
        }
      }
      return null;
    }

    private boolean isToggled(DocRange doc) {
      int lo = 0;
      int hi = docToggles.size() - 1;
      while (lo <= hi) {
        int mid = (lo + hi) >>> 1;
        DocToggle t = docToggles.get(mid);
        if (t.start() == doc.start()) {
          return t.end() == doc.end();
        }
        if (t.start() < doc.start()) {
          lo = mid + 1;
        } else {
          hi = mid - 1;
        }
      }
      return false;
    }

    private boolean isDocRendered(DocRange doc) {
      return readerMode != isToggled(doc);
    }

    private List<DocRange> renderedDocs() {
      if (docRanges.isEmpty()) {
        return List.of();
      }
      List<DocRange> out = new ArrayList<>();
      for (DocRange doc : docRanges) {
        if (isDocRendered(doc)) {
          out.add(doc);
        }
      }
      return out;
    }

    private void addDocToggle(DocRange doc) {
      if (isToggled(doc)) {
        return;
      }
      List<DocToggle> next = new ArrayList<>(docToggles);
      next.add(new DocToggle(doc.start(), doc.end(), false));
      docToggles = sortedDocToggles(next);
    }

    private void removeDocToggle(DocRange doc) {
      docToggles.removeIf(t -> t.start() == doc.start() && t.end() == doc.end());
    }

    private void revealDoc(DocRange doc) {
      if (readerMode) {
        addDocToggle(doc);
      } else {
        removeDocToggle(doc);
      }
    }

    private boolean flipDoc(DocRange doc) {
      if (isToggled(doc)) {
        removeDocToggle(doc);
      } else {
        addDocToggle(doc);
      }
      return isDocRendered(doc);
    }

    private DocRange docAtLine(int line) {
      int lo = 0;
      int hi = docRanges.size() - 1;
      while (lo <= hi) {
        int mid = (lo + hi) >>> 1;
        DocRange r = docRanges.get(mid);
        if (r.firstLine() == line) {
          return r;
        }
        if (r.firstLine() < line) {
          lo = mid + 1;
        } else {
          hi = mid - 1;
        }
      }
      return null;
    }

    private DocRange docContainingLine(int line) {
      int lo = 0;
      int hi = docRanges.size() - 1;
      while (lo <= hi) {
        int mid = (lo + hi) >>> 1;
        DocRange r = docRanges.get(mid);
        if (line < r.firstLine()) {
          hi = mid - 1;
        } else if (line > r.lastLine()) {
          lo = mid + 1;
        } else {
          return r;
        }
      }
      return null;
    }

    private DocComment docComment(Language lang, String raw) {
      if (parsedDocs.containsKey(raw)) {
        return parsedDocs.get(raw);
      }
      DocComment parsed = lang.docComment(raw);
      parsedDocs.put(raw, parsed);
      return parsed;
    }

    private record Marks(
        List<Diagnostic> diagnostics,
        List<Diagnostic> currentDiagnostics,
        List<Marker> markers,
        List<Highlight> highlights,
        List<Highlight> usageHighlights,
        List<Change> changes,
        List<InlayHint> hints,
        List<Block> blocks) {}

    /** A string built at {@code revision}, by its hash and length. */
    private record Built(long hash, int length, long revision) {}

    /** 64-bit hash over all characters: unlike {@link String#hashCode}, "Aa" and "BB" differ. */
    private static long hash(String text) {
      int len = text.length();
      long h0 = 0x9e3779b97f4a7c15L ^ len;
      long h1 = 0xbf58476d1ce4e5b9L;
      long h2 = 0x94d049bb133111ebL;
      long h3 = 0xcbf29ce484222325L;
      int i = 0;
      int limit = len - 15;
      for (; i < limit; i += 16) {
        long w0 = ((long) text.charAt(i) << 48)
            | ((long) text.charAt(i + 1) << 32)
            | ((long) text.charAt(i + 2) << 16)
            | text.charAt(i + 3);
        long w1 = ((long) text.charAt(i + 4) << 48)
            | ((long) text.charAt(i + 5) << 32)
            | ((long) text.charAt(i + 6) << 16)
            | text.charAt(i + 7);
        long w2 = ((long) text.charAt(i + 8) << 48)
            | ((long) text.charAt(i + 9) << 32)
            | ((long) text.charAt(i + 10) << 16)
            | text.charAt(i + 11);
        long w3 = ((long) text.charAt(i + 12) << 48)
            | ((long) text.charAt(i + 13) << 32)
            | ((long) text.charAt(i + 14) << 16)
            | text.charAt(i + 15);
        h0 = (h0 ^ w0) * 0x100000001b3L;
        h1 = (h1 ^ w1) * 0x100000001b3L;
        h2 = (h2 ^ w2) * 0x100000001b3L;
        h3 = (h3 ^ w3) * 0x100000001b3L;
      }
      long h = h0 ^ Long.rotateLeft(h1, 17) ^ Long.rotateLeft(h2, 31) ^ Long.rotateLeft(h3, 47);
      for (; i < len; i++) {
        h = (h ^ text.charAt(i)) * 0x100000001b3L;
      }
      h ^= h >>> 33;
      h *= 0xff51afd7ed558ccdL;
      h ^= h >>> 33;
      h *= 0xc4ceb9fe1a85ec53L;
      return h ^ (h >>> 33);
    }

    // The string before the oldest step the field's log keeps, and one per step: 200 steps.
    private static final int RECENT = 201;

    private static final class Layer {
      final String text;
      final List<Mark> original;
      String checked; // the value the marks were last moved to
      long checkedRevision; // the field revision of checked, or -1 if unknown
      // Whether the revision of checked is certain: until marks are moved to a value, marks for an
      // earlier string shown again are taken as computed for its current revision, such as marks
      // published again after an undo.
      boolean seen;
      List<Mark> mapped;

      Layer(String text, long revision, boolean seen, List<Mark> original) {
        this.text = text;
        this.original = original;
        checked = text;
        checkedRevision = revision;
        this.seen = seen;
        mapped = original;
      }

      List<Mark> marksFor(String value, long revision, State state) {
        boolean textChanged = !value.equals(checked);
        if (textChanged || (seen && checkedRevision >= 0 && revision > checkedRevision)) {
          // Back at text, as after an undo or unknown history, unless the field logged edits since.
          if (value.equals(text)
              && (textChanged || state.field.editsSince(checkedRevision, value).isEmpty())) {
            mapped = original;
          } else if (!mapped.isEmpty()) {
            mapped = moved(mapped, state.edits(checked, checkedRevision, value, revision));
          }
          checked = value;
        }
        checkedRevision = revision;
        seen = true;
        return mapped;
      }

      private static List<Mark> moved(List<Mark> marks, TextEdits edits) {
        if (edits == TextEdits.EMPTY) {
          return marks;
        }
        List<Mark> out = new ArrayList<>(marks.size());
        for (Mark mark : marks) {
          Mark shifted = shift(mark, edits);
          if (shifted != null) {
            out.add(shifted);
          }
        }
        return List.copyOf(out);
      }
    }

    private static Mark shift(Mark mark, TextEdits edits) {
      return switch (mark) {
        case Diagnostic d -> {
          int from = edits.mapRange(d.from(), d.to());
          yield from < 0
              ? null
              : new Diagnostic(
                  from,
                  from + Math.max(0, d.to() - d.from()),
                  d.severity(),
                  d.message(),
                  d.fixes());
        }
        case Marker m -> {
          int at = edits.mapLineStart(m.at());
          yield at < 0 ? null : new Marker(at, m.symbol(), m.tone(), m.label(), m.onPress());
        }
        case Highlight h -> {
          int from = edits.mapRange(h.from(), h.to());
          yield from < 0
              ? null
              : new Highlight(from, from + Math.max(0, h.to() - h.from()), h.tone());
        }
        case Change c -> {
          int from = edits.mapRange(c.from(), c.to());
          yield from < 0 ? null : new Change(from, from + Math.max(0, c.to() - c.from()), c.kind());
        }
        case InlayHint h -> {
          int at = h.affinity() == El.Hint.Affinity.BEFORE
              ? edits.mapPointBefore(h.at())
              : edits.mapPoint(h.at());
          yield at < 0 ? null : new InlayHint(at, h.affinity(), h.text());
        }
        case Block b -> {
          int at = edits.mapLineStart(b.at());
          yield at < 0 ? null : new Block(at, b.element());
        }
      };
    }

    /**
     * All marks that show with {@code value}, after {@link #updateFolds} read its string as the
     * field shows it: every markup layer moved to it, the unmoved {@link #markers}, and the problem
     * that kept {@code value} from formatting.
     */
    private Marks marksOf(String value) {
      if (problem != null && !value.equals(problemOf)) { // at once for the same string object
        shown = shown == problem.from() ? -1 : shown; // its message goes, not on to another
        problem = null;
        problemOf = null;
      }
      if (layers.isEmpty() && problem == null) {
        return new Marks(
            List.of(), List.of(), markers, List.of(), List.of(), List.of(), List.of(), List.of());
      }
      List<Diagnostic> diagnostics = new ArrayList<>();
      List<Diagnostic> current = new ArrayList<>();
      List<Marker> allMarkers = new ArrayList<>();
      List<Highlight> highlights = new ArrayList<>();
      List<Highlight> usageHighlights = new ArrayList<>();
      List<Change> changes = new ArrayList<>();
      List<InlayHint> hints = new ArrayList<>();
      List<Block> blocks = new ArrayList<>();
      for (Map.Entry<String, Layer> entry : layers.entrySet()) {
        boolean isUsages = USAGES_LAYER.equals(entry.getKey());
        Layer layer = entry.getValue();
        // in the string as the field shows it
        List<Mark> marks = layer.marksFor(builtText, builtRevision, this);
        boolean fresh = marks == layer.original; // unmoved, so their fixes still apply
        for (Mark mark : marks) {
          switch (mark) {
            case Diagnostic d -> {
              diagnostics.add(d);
              if (fresh && !d.fixes().isEmpty()) {
                current.add(d);
              }
            }
            case Marker m -> allMarkers.add(m);
            case Highlight h -> {
              highlights.add(h);
              if (isUsages) {
                usageHighlights.add(h);
              }
            }
            case Change c -> changes.add(c);
            case InlayHint h -> hints.add(h);
            case Block b -> blocks.add(b);
          }
        }
      }
      allMarkers.addAll(markers);
      if (problem != null) {
        String message = problem.message() != null
            ? problem.message()
            : Texts.CURRENT.get().formatProblem(problem.kind());
        diagnostics.add(new Diagnostic(problem.from(), problem.to(), Severity.ERROR, message));
      }
      return new Marks(
          diagnostics, current, allMarkers, highlights, usageHighlights, changes, hints, blocks);
    }

    /** All marks of layers other than {@code skipLayer}, moved to {@code displayedText}. */
    List<Mark> layerMarks(String displayedText, String skipLayer) {
      if (layers.isEmpty()) {
        return List.of();
      }
      long revision = field.revision(displayedText);
      List<Mark> out = new ArrayList<>();
      for (Map.Entry<String, Layer> entry : layers.entrySet()) {
        if (skipLayer != null && skipLayer.equals(entry.getKey())) {
          continue;
        }
        out.addAll(entry.getValue().marksFor(displayedText, revision, this));
      }
      return out;
    }
  }

  /**
   * The editor: the code area of the theme, whose gutter lies on a rail of the band's color with a
   * hairline at its right ({@link Theme.Borders#divider}) and shows the number of each line,
   * muted but on the caret's line, after a column of markers ({@link State#markers}, {@link
   * State#diagnostics}); a {@link State#block marked block} tints the rail, and with {@link
   * State#blockOutline} on also outlines its text in the code area. The caret's line has
   * {@code code().line()} behind it, the bracket before or after the caret and the one that matches
   * it ({@link El#matchingBracket}, among those the highlighter marks) {@code code().bracket()},
   * and the white space that starts a line {@code code().guide()} at each multiple of the field's
   * {@link El#tabSize tab size}.
   *
   * @param value the code, from the app's state
   * @param state the app's state of this editor
   * @param highlighter colors the tokens, or null for none; it is also the key the field keeps
   *     its colors by ({@link El#highlight}), so pass the same object again, or one equal to it,
   *     such as a language module's highlighter made again in the same theme
   * @param onChange receives the new string after each edit; null disables the editor, unless the
   *     state makes it {@link State#readOnly read-only}
   */
  public static El codeEditor(
      String value, State state, Highlighter highlighter, Consumer<String> onChange) {
    return codeEditor(null, value, state, highlighter, onChange);
  }

  /**
   * The editor with its find bar ({@link Find}: Control+F, Control+H, F3, Control+G), also in the
   * field's menu as Find and Replace, F8 and Shift+F8 to go to the next diagnostic and the one
   * before ({@link State#diagnostics}), and its {@link Command commands}, which edit through the
   * app ({@link App#edit}).
   *
   * @param app the app the editor is in; null for an editor without find and commands
   */
  public static El codeEditor(
      App<?> app, String value, State state, Highlighter highlighter, Consumer<String> onChange) {
    return codeEditor(app, value, null, state, highlighter, onChange);
  }

  /**
   * The editor with a placeholder, as that of {@link TextField#codeArea}.
   *
   * @param placeholder shown while the code is empty, and the label unless {@code .label(...)}
   *     sets another; null for none
   */
  public static El codeEditor(
      App<?> app,
      String value,
      String placeholder,
      State state,
      Highlighter highlighter,
      Consumer<String> onChange) {
    Theme theme = Theme.CURRENT.get();
    Theme.Code code = theme.code();
    String extra = highlighter == null ? "" : highlighter.wordCharacters();
    String word = state.occurrences && !state.find.isOpen()
        ? word(value, state.caret, state.anchor, extra)
        : null;
    // Where the word at the caret starts, which is not marked: only its other occurrences are.
    int own = word == null
        ? -1
        : state.caret == state.anchor
            ? CodeWords.start(value, Math.min(state.caret, value.length()), extra)
            : Math.min(state.caret, state.anchor);
    El rail = El.el()
        .fill(theme.surface().band())
        .border(0, theme.size().stroke(), 0, 0, theme.border().divider())
        .margin(0, theme.space().m(), 0, 0);
    state.text = value;
    El editor = TextField.codeArea(value, placeholder, state.readOnly ? text -> {} : onChange)
        .whenHovered(null)
        .fieldState(state.field)
        .onSelect((caret, anchor) -> {
          if (caret != state.caret || anchor != state.anchor) {
            state.caretPlaced = true;
          }
          state.caret = caret;
          state.anchor = anchor;
        });
    if (state.readOnly) { // before the find bar, which then offers no replacing
      editor.readOnly();
    }
    if (highlighter != null) {
      editor.highlight(highlighter, highlighter);
    }
    El.BracketFolds found = state.diff
        ? new El.BracketFolds(List.of(), 0, true)
        : mergeFoldRanges(editor.bracketFolds(), state.extraFolds);
    state.updateFolds(value, editor, found);
    state.updateBaseDiff();
    editor.folds(state.folds(), state::ask, fold -> foldMark(theme));
    State.Marks marks = state.marksOf(value);
    List<Diagnostic> diagnostics = marks.diagnostics();
    List<Diagnostic> currentDiagnostics = marks.currentDiagnostics();
    List<Marker> markers = marks.markers();
    List<Highlight> highlights = marks.highlights();
    List<Highlight> noteHighlights = highlights.isEmpty()
        ? List.of()
        : highlights.stream().filter(h -> h.tone == Highlight.Tone.NOTE).toList();
    List<Highlight> usageHighlights = marks.usageHighlights();
    List<Change> markupChanges = marks.changes();
    List<Change> allChanges;
    if (state.baseChanges.isEmpty()) {
      allChanges = markupChanges;
    } else if (markupChanges.isEmpty()) {
      allChanges = state.baseChanges;
    } else {
      allChanges = new ArrayList<>(state.baseChanges.size() + markupChanges.size());
      allChanges.addAll(state.baseChanges);
      allChanges.addAll(markupChanges);
    }
    String builtText = state.builtText;
    int markerSlots = Math.max(state.minMarkerSlots, state.markerSlotsFor(builtText, markers));
    List<InlayHint> inlayHints = marks.hints();
    if (!inlayHints.isEmpty()) {
      List<El.Hint> fieldHints = new ArrayList<>(inlayHints.size());
      for (InlayHint hint : inlayHints) {
        fieldHints.add(new El.Hint(hint.at(), hint.affinity(), hint.text()));
      }
      editor.hints(fieldHints, hint -> inlayHint(theme, hint));
    }
    boolean editable = app != null && editor.onEdit() != null && !editor.isReadOnly();
    List<Fix> fixes = editable ? fixesAt(currentDiagnostics, state.caret) : List.of();
    boolean fixError = !fixes.isEmpty() && fixError(currentDiagnostics, state.caret);
    // The menu closes when its fixes change, so that Enter never chooses one the user did not see.
    if (fixes.isEmpty() || (state.fixesShown != null && !fixes.equals(state.fixesShown))) {
      state.quickFixes.close();
    }
    state.fixesShown = state.quickFixes.isOpen() ? fixes : null;
    state.updateDocs(highlighter, app);
    if (state.navFrom >= 0 && (state.declaration == null || !value.equals(state.navValue))) {
      state.clearNavigation();
    }
    if (state.usagesMenu.isOpen()
        ? !state.usagesLoading && state.usagesFound.isEmpty() || !value.equals(state.usagesValue)
        : state.usagesLoading) {
      state.closeUsagesMenu();
    }
    wireBlocks(theme, state, value, editor, marks.blocks());
    if (state.blockOutline && state.blockFrom < state.blockTo) {
      editor.outline(state.blockFrom, state.blockTo, theme.accent().edge());
    }
    if (state.inlineDiagnostics && !diagnostics.isEmpty()) {
      Map<Integer, Diagnostic> inline = inlineDiagnosticsByLine(state.builtText, diagnostics);
      if (!inline.isEmpty()) {
        editor.lineEnds(line -> inlineDiagnostic(theme, inline.get(line)));
      }
    }
    int[] pair = editor.matchingBracket(state.caret);
    editor
        .decorate((line, start, text, out) -> {
          int end = start + text.length();
          boolean noted = false;
          for (Highlight h : noteHighlights) {
            noted |= touchesLine(h.from, h.to, start, end);
          }
          // A noted line takes the note's tint for the caret band, so that marked code keeps its
          // contrast.
          if (noted) {
            out.lineBackground(code.note());
          } else if (!state.diff && state.caret >= start && state.caret <= end) {
            out.lineBackground(code.line());
          }
          if (state.dragLines != null
              && line >= state.dragLines.first()
              && line <= state.dragLines.last()) {
            out.lineBackground(code.note());
          }
          guides(text, editor.text().tabSize(), code.guide(), out);
          for (int at : pair) {
            out.background(at - start, at - start + 1, code.bracket());
          }
          if (word != null) {
            int n = word.length();
            for (int at = text.indexOf(word); at >= 0; at = text.indexOf(word, at + n)) {
              if (start + at != own && whole(text, at, at + n, extra)) {
                out.background(at, at + n, code.occurrence());
              }
            }
          }
          for (Highlight h : highlights) {
            if (h.tone == Highlight.Tone.OCCURRENCE && h.to > start && h.from < end) {
              out.background(h.from - start, h.to - start, code.occurrence());
            }
          }
          if (state.navTarget != null && state.navTo > start && state.navFrom < end) {
            out.underline(
                state.navFrom - start, state.navTo - start, theme.prose().link());
          }
          for (Diagnostic d : diagnostics) {
            if (d.to > start && d.from <= end) {
              out.squiggle(d.from - start, d.to - start, color(theme, d.severity));
            }
          }
        })
        .gutter(
            line -> cell(
                app,
                theme,
                state,
                editor,
                highlighter,
                builtText,
                diagnostics,
                markers,
                markerSlots,
                markupChanges,
                noteHighlights,
                !fixes.isEmpty() && editor.onEdit() != null && !editor.isReadOnly(),
                fixError,
                line),
            rail);
    if (state.navTarget != null) {
      editor.cursor(Cursor.POINTER);
    }
    if (!usageHighlights.isEmpty() || !diagnostics.isEmpty() || !allChanges.isEmpty()) {
      List<Scrollbars.Mark> ticks =
          new ArrayList<>(usageHighlights.size() + diagnostics.size() + allChanges.size());
      for (Change c : allChanges) {
        ticks.add(new Scrollbars.Mark(c.from(), c.to(), color(theme, c.kind())));
      }
      for (Highlight h : usageHighlights) {
        int from = Math.max(0, h.from());
        ticks.add(
            new Scrollbars.Mark(from, Math.max(from, h.to()), theme.accent().edge()));
      }
      for (Diagnostic d : diagnostics) {
        int from = Math.max(0, d.from());
        ticks.add(new Scrollbars.Mark(from, Math.max(from, d.to()), color(theme, d.severity)));
      }
      editor.scrollMarks(ticks);
    }
    El message = message(state, diagnostics);
    if (message != null) { // as a tooltip of the keyboard's, only while the editor has the focus
      editor.whenFocusWithin(e -> e.overlay(message));
    }
    if (!fixes.isEmpty() && state.quickFixes.isOpen()) {
      String revision = state.builtText;
      List<Menu.Item> items = new ArrayList<>(fixes.size());
      for (Fix fix : fixes) {
        items.add(Menu.item(fix.label(), () -> applyFix(app, state, revision, fix)));
      }
      editor.overlay(Menu.menu(state.quickFixes, items)
          .atCaret()
          .side(Side.BOTTOM, Style.Align.START, theme.space().xs()));
    }
    if (state.usagesMenu.isOpen() && (state.usagesLoading || !state.usagesFound.isEmpty())) {
      List<Menu.Item> items;
      if (state.usagesLoading) {
        items = List.of(Menu.item(Texts.CURRENT.get().loading(), null));
      } else {
        items = new ArrayList<>(state.usagesFound.size());
        for (int i = 0; i < state.usagesFound.size(); i++) {
          Location loc = state.usagesFound.get(i);
          items.add(Menu.item(state.usageLabels.get(i), () -> goTo(app, state, editor, loc)));
        }
      }
      editor.overlay(Menu.menu(state.usagesMenu, items)
          .key("usages")
          .label(Texts.CURRENT.get().usages())
          .atCaret()
          .side(Side.BOTTOM, Style.Align.START, theme.space().xs()));
    }
    attachDocumentation(app, theme, state, editor, value);
    attachPointerNavigation(app, theme, state, editor, value, extra);
    // The rail starts at the frame: the field's padding lies after the gutter.
    editor.style().paddingLeft = Len.ZERO;
    state.built = editor;
    boolean hasFind = app != null && state.findBar;
    State.LineAction lineAction = state.lineAction;
    if (hasFind || lineAction != null) {
      editor.fieldMenu((field, open) -> {
        Texts texts = Texts.CURRENT.get();
        List<Menu.Item> more = new ArrayList<>();
        if (hasFind) {
          boolean edits =
              field.onEdit() != null && !field.isReadOnly(); // also if made so after this
          more.add(Menu.separator());
          more.add(Menu.item(texts.find(), () -> Find.open(state.find)).shortcut(Key.CONTROL, "F"));
          more.add(Menu.item(texts.replace(), edits ? () -> Find.openReplace(state.find) : null)
              .shortcut(Key.CONTROL, "H"));
        }
        if (lineAction != null) {
          more.add(Menu.separator());
          more.add(Menu.item(
              lineAction.label(),
              () -> lineAction
                  .onPress()
                  .accept(selectedLines(field.text().string(), state.caret, state.anchor))));
        }
        return TextField.menu(field, open, more);
      });
    }
    if (app == null) {
      if (state.documentationShown()) {
        editor.onKey(k -> {
          if (k.name().equals("Escape") && k.modifiers() == 0 && state.documentationShown()) {
            state.dismissDocumentation();
            return true;
          }
          return false;
        });
      }
      return editor;
    }
    state.editor = editor;
    state.value = value;
    if (state.clickPending) { // onSelect told the press's selection before this build
      state.clickPending = false;
      state.clickCaret = state.caret;
      state.clickAnchor = state.anchor;
    }
    state.lineComment = highlighter == null ? null : highlighter.lineComment();
    state.formatter = highlighter == null ? null : highlighter.formatter();
    state.currentDiagnostics = currentDiagnostics;
    editor.onKey(k -> {
      if (k.name().equals("Escape") && k.modifiers() == 0 && state.documentationShown()) {
        state.dismissDocumentation();
        return true;
      }
      if (diagnosticKey(app, state, editor, diagnostics, message, k)) {
        return true;
      }
      if (k.name().equals("Escape") && k.modifiers() == 0 && state.clearUsages()) {
        return true;
      }
      Command command = command(k);
      boolean editableNow = editor.onEdit() != null && !editor.isReadOnly();
      // Not from the find bar or a field in a block between lines: their keys are their own.
      if (command == null
          || app.focused() != editor
          || (command == Command.FORMAT && (state.formatter == null || !editableNow))
          || (command == Command.QUICK_FIXES
              && (!editableNow || fixesAt(state.currentDiagnostics, state.caret).isEmpty()))
          || (command == Command.QUICK_DOCUMENTATION && state.documentation == null)
          || (command == Command.GO_TO_DECLARATION && state.declaration == null)
          || ((command == Command.FIND_USAGES || command == Command.HIGHLIGHT_USAGES)
              && state.usages == null)
          || ((command == Command.FOLD || command == Command.UNFOLD) && state.diff)) {
        return false; // keys stay the app's where not applicable
      }
      run(app, state, command);
      return true;
    });
    if (!state.findBar) {
      return editor;
    }
    // Commands the editor takes only where applicable stay the app's.
    return Find.find(app, editor, state.find, k -> {
      Command command = command(k);
      return command != null
          && command != Command.FORMAT
          && command != Command.QUICK_FIXES
          && (command != Command.QUICK_DOCUMENTATION || state.documentation != null)
          && (command != Command.GO_TO_DECLARATION || state.declaration != null)
          && (!state.diff || (command != Command.FOLD && command != Command.UNFOLD))
          && ((command != Command.FIND_USAGES && command != Command.HIGHLIGHT_USAGES)
              || state.usages != null);
    });
  }

  /**
   * Gives an editor of this class the look of the body of a framed card or panel, such as a {@link
   * com.rethinkj.ui.kit.Card#flush} card under its {@link com.rethinkj.ui.kit.Card#toolbar}: as
   * wide as the card, without corners or a frame of its own, and with a hairline along its top
   * ({@link Theme.Borders#divider}) in place of a {@link com.rethinkj.ui.kit.Divider}, which takes
   * the accent's edge color while the editor has the focus. The ring of the keyboard's focus lies
   * just inside it, where the card clips it.
   *
   * <pre>{@code
   * Card.flush(Card.toolbar("orders.sql", null, run),
   *     embedded(editor).grow(1))
   * }</pre>
   *
   * @param editor an editor of {@link #codeEditor}
   * @return the editor
   */
  public static El embedded(El editor) {
    Theme theme = Theme.CURRENT.get();
    float stroke = theme.size().stroke();
    editor.radius(0).border(stroke, 0, 0, 0, theme.border().divider()).shadow().wFull();
    editor.style().paddingRight = Len.px(theme.space().l());
    if (editor.onEdit() != null) {
      editor.whenFocused(e -> e.border(stroke, 0, 0, 0, theme.accent().edge()));
    }
    return editor;
  }

  /** The editor's blocks between lines, all kinds in one list, and the element of each. */
  private static void wireBlocks(
      Theme theme, State state, String value, El editor, List<Block> markBlocks) {
    if (!value.equals(state.visionOf) || state.codeVision != state.visionFor) {
      state.visionRows = CodeVision.rows(editor.text().string(), state.codeVision);
      state.visionOf = value;
      state.visionFor = state.codeVision;
    }
    Map<Integer, CodeVision.Row> vision = state.visionRows;
    List<DocRange> rendered = state.renderedDocs();
    State.ExtraBlocks extra = state.extraBlocks;
    List<El.Block> extraList = extra == null ? List.of() : extra.blocks();
    if (markBlocks.isEmpty() && vision.isEmpty() && rendered.isEmpty() && extraList.isEmpty()) {
      return;
    }
    List<DocRange> activeDocs = rendered.isEmpty() ? List.of() : new ArrayList<>(rendered.size());
    for (DocRange doc : rendered) {
      if (!overlapsReplace(extraList, doc.firstLine(), doc.lastLine())) {
        activeDocs.add(doc);
      }
    }
    List<El.Block> blocks =
        new ArrayList<>(markBlocks.size() + vision.size() + activeDocs.size() + extraList.size());
    // Mark blocks come before CodeVision rows so that at the same insert line a block below line L
    // appears before the CodeVision row of line L + 1. Equal descriptors are distinguished by
    // instance using identity maps.
    Map<El.Block, Block> markMap =
        markBlocks.isEmpty() ? Map.of() : new IdentityHashMap<>(markBlocks.size());
    State.BlockPair blockPair = extra == null ? null : extra.pair();
    Map<Integer, Integer> markOrdinals = blockPair == null ? null : new HashMap<>();
    if (!markBlocks.isEmpty()) {
      String text = state.builtText;
      int len = text.length();
      int lines = lineOf(text, len) + 1; // a restored fold may reach past the end
      List<El.Fold> folds = state.folds();
      for (Block markBlock : markBlocks) {
        if (markBlock.at() > len) {
          continue;
        }
        int line = lineOf(text, markBlock.at());
        if (isFoldHidden(folds, line)) {
          continue;
        }
        DocRange doc = renderedDocAt(activeDocs, line);
        int insertLine = doc != null ? doc.lastLine() + 1 : line + 1;
        while (insertLine < lines && isFoldHidden(folds, insertLine)) { // below a pill, not in it
          insertLine++;
        }
        El.Block block = El.Block.insert(insertLine).pinned(true);
        if (blockPair != null) {
          int ordinal = markOrdinals.merge(insertLine, 1, Integer::sum) - 1;
          Object pairKey = blockPair.key(insertLine, ordinal);
          if (pairKey != null) {
            block = block.paired(pairKey);
          }
        }
        blocks.add(block);
        markMap.put(block, markBlock);
      }
    }
    Map<El.Block, CodeVision.Row> visionMap =
        vision.isEmpty() ? Map.of() : new IdentityHashMap<>(vision.size());
    for (Map.Entry<Integer, CodeVision.Row> entry : vision.entrySet()) {
      El.Block block = El.Block.insert(entry.getKey());
      blocks.add(block);
      visionMap.put(block, entry.getValue());
    }
    Set<El.Block> extraSet = extraList.isEmpty()
        ? Set.of()
        : Collections.newSetFromMap(new IdentityHashMap<>(extraList.size()));
    if (!extraList.isEmpty()) {
      extraSet.addAll(extraList);
      blocks.addAll(extraList);
    }
    Map<El.Block, DocRange> docs =
        activeDocs.isEmpty() ? Map.of() : new IdentityHashMap<>(activeDocs.size());
    for (DocRange doc : activeDocs) {
      El.Block block = El.Block.replace(doc.firstLine(), doc.lastLine());
      blocks.add(block);
      docs.put(block, doc);
    }
    if (blocks.isEmpty()) {
      return;
    }
    float space = docs.isEmpty() ? 0 : spaceWidth(theme);
    editor.blocks(
        blocks,
        block -> {
          if (extraSet.contains(block)) {
            return extra.builder().apply(block);
          }
          Block markBlock = markMap.get(block);
          if (markBlock != null) {
            return markBlock.element().get();
          }
          CodeVision.Row row = visionMap.get(block);
          if (row != null) {
            return CodeVision.row(theme, editor, block.first(), row);
          }
          return renderedDoc(theme, state, editor, docs.get(block), space);
        },
        block -> {
          if (extraSet.contains(block)) {
            if (extra.reveal() != null) {
              extra.reveal().accept(block);
            }
            return;
          }
          DocRange doc = docs.get(block);
          if (doc != null) {
            state.revealDoc(doc);
          }
        });
    if (extra != null && extra.gutter() != null) {
      editor.blockGutter(block -> extraSet.contains(block) ? extra.gutter().apply(block) : null);
    }
  }

  private static boolean isFoldHidden(List<El.Fold> folds, int line) {
    for (El.Fold fold : folds) {
      if (line > fold.first() && line <= fold.last()) {
        return true;
      }
    }
    return false;
  }

  private static DocRange renderedDocAt(List<DocRange> docs, int line) {
    for (DocRange doc : docs) {
      if (line >= doc.firstLine() && line <= doc.lastLine()) {
        return doc;
      }
      if (doc.firstLine() > line) {
        return null;
      }
    }
    return null;
  }

  private static boolean overlapsReplace(List<El.Block> blocks, int first, int last) {
    for (El.Block block : blocks) {
      if (block.placement() == El.Block.Placement.REPLACE
          && block.first() <= last
          && block.last() >= first) {
        return true;
      }
    }
    return false;
  }

  /** Guides at each multiple of {@code tabSize} in the white space that starts {@code text}. */
  private static void guides(String text, int tabSize, int color, Spans out) {
    int column = 0;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c != ' ' && c != '\t') {
        return;
      }
      if (column % tabSize == 0) {
        out.guide(i, color);
      }
      column = c == '\t' ? (column / tabSize + 1) * tabSize : column + 1;
    }
  }

  private static int color(Theme theme, Severity severity) {
    return severity == Severity.ERROR ? theme.status().danger() : theme.status().warning();
  }

  /**
   * The most severe diagnostic with a non-empty message on each line of {@code text}: ERROR over
   * WARNING, then the first by {@code from}.
   */
  private static Map<Integer, Diagnostic> inlineDiagnosticsByLine(
      String text, List<Diagnostic> diagnostics) {
    int len = text.length();
    List<Diagnostic> eligible = new ArrayList<>(diagnostics.size());
    for (Diagnostic d : diagnostics) {
      if (d.from >= 0 && d.from <= len && !d.message.isEmpty()) {
        eligible.add(d);
      }
    }
    if (eligible.isEmpty()) {
      return Map.of();
    }
    eligible.sort(Comparator.comparingInt(Diagnostic::from));
    Map<Integer, Diagnostic> byLine = HashMap.newHashMap(eligible.size());
    int cursor = 0;
    int line = 0;
    for (Diagnostic d : eligible) {
      while (cursor < d.from) {
        if (text.charAt(cursor++) == '\n') {
          line++;
        }
      }
      Diagnostic current = byLine.get(line);
      if (current == null || (current.severity != Severity.ERROR && d.severity == Severity.ERROR)) {
        byLine.put(line, d);
      }
    }
    return byLine;
  }

  private static List<El> inlineDiagnostic(Theme theme, Diagnostic diagnostic) {
    if (diagnostic == null) {
      return List.of();
    }
    Theme.TextStyle small = theme.type().small();
    int muted = Colors.mix(color(theme, diagnostic.severity), theme.text().muted(), 0.35);
    // One row: a message's line breaks would draw over the lines around it.
    return List.of(El.text(diagnostic.message.replaceAll("\\R", " "))
        .font(small.font().get())
        .fontSize(small.size())
        .color(muted)
        .margin(0, 0, 0, theme.space().l())
        .inert());
  }

  private static int color(Theme theme, Change.Kind kind) {
    return switch (kind) {
      case ADDED -> theme.status().success();
      case MODIFIED -> theme.accent().edge();
      case DELETED -> theme.status().danger();
    };
  }

  /** The most app markers on any single line of {@code text}, or 0 when there are none. */
  static int maxMarkersPerLine(String text, List<Marker> markers) {
    if (markers.isEmpty()) {
      return 0;
    }
    int len = text.length();
    int[] positions = new int[markers.size()];
    int n = 0;
    for (Marker m : markers) {
      if (m.at >= 0 && m.at <= len) {
        positions[n++] = m.at;
      }
    }
    if (n <= 1) {
      return n;
    }
    Arrays.sort(positions, 0, n);
    int max = 1;
    int count = 1;
    for (int i = 1; i < n; i++) {
      int prev = positions[i - 1];
      int pos = positions[i];
      int nl = prev < pos ? text.indexOf('\n', prev) : -1;
      if (nl < 0 || nl >= pos) {
        count++;
        if (count > max) {
          max = count;
        }
      } else {
        count = 1;
      }
    }
    return max;
  }

  /** Whether range {@code from..to} touches a line spanning {@code start..end} (before its LF). */
  private static boolean touchesLine(int from, int to, int start, int end) {
    return from == to ? from >= start && from <= end : from < to && to > start && from <= end;
  }

  /**
   * The gutter's cell of a line: a bar in the accent's edge and a tint where the line is in the
   * marked block, then the lanes in fixed order — icons (diagnostic/bulb slot plus app marker
   * slots), the line's number, the VCS change bar, and the fold/doc toggle — plus an optional
   * edge stripe on lines touched by a {@link Highlight.Tone#NOTE} highlight.
   */
  private static El cell(
      App<?> app,
      Theme theme,
      State state,
      El editor,
      Highlighter highlighter,
      String text,
      List<Diagnostic> diagnostics,
      List<Marker> markers,
      int markerSlots,
      List<Change> changes,
      List<Highlight> notes,
      boolean hasFixes,
      boolean fixError,
      El.Gutter.Line line) {
    Theme.TextStyle mono = theme.type().mono();
    float bar = theme.size().indicator();
    float s = theme.space().s();
    boolean block = state.blockFrom < state.blockTo
        && state.blockTo > line.start()
        && state.blockFrom <= line.end();
    El cell = El.row().align(Style.Align.CENTER).gap(s).padding(0, s, 0, block ? s : s + bar);
    if (block) {
      cell.fill(theme.code().block()).border(0, 0, 0, bar, theme.accent().edge());
    }
    cell.child(marker(theme, diagnostics, hasFixes, fixError, state.quickFixes::open, line)
        .w(mono.size())
        .shrink(0));
    // A row of a multi-line placeholder past the empty text's one line gets no button.
    boolean placeholderRow = line.index() > 0 && editor.text().placeholderShown();
    El action =
        state.lineAction == null || placeholderRow ? null : lineActionControl(theme, state, line);
    int slots = markerSlots + (state.lineAction == null ? 0 : 1);
    if (slots > 0) {
      // A rendered doc comment's one cell shows the markers of its first line only, found in the
      // committed text that the comment and the markers count in.
      int from = line.start();
      int to = line.end();
      DocRange doc = state.docAtLine(line.index());
      if (doc != null && state.isDocRendered(doc)) {
        from = text.lastIndexOf('\n', doc.start() - 1) + 1;
        int nl = text.indexOf('\n', doc.start());
        to = nl < 0 ? text.length() : nl;
      }
      int placed = 0;
      for (Marker m : markers) {
        if (m.at >= from && m.at <= to) {
          placed++;
          cell.child(appMarker(theme, m, placed).w(mono.size()).shrink(0));
          if (placed == markerSlots) {
            break;
          }
        }
      }
      if (action != null) { // the next free slot, kept free on every line so numbers stay put
        cell.child(action);
        placed++;
      }
      for (int i = placed; i < slots; i++) {
        cell.child(El.el().w(mono.size()).shrink(0));
      }
    }
    if (state.oldNumbers != null) {
      float oldW = numberWidth(theme, Math.max(1, state.oldNumbers.maxLine()));
      float newW = numberWidth(theme, Math.max(1, state.oldNumbers.newMaxLine()));
      String oldLabel = state.oldNumbers.label().apply(line.index());
      cell.child(El.text(oldLabel == null ? "" : oldLabel)
          .font(mono.font().get())
          .fontSize(mono.size())
          .color(theme.text().muted())
          .textAlign(Style.Align.END)
          .w(oldW)
          .shrink(0));
      cell.child(El.text(String.valueOf(line.index() + 1))
          .font(mono.font().get())
          .fontSize(mono.size())
          .color(line.caret() ? theme.text().primary() : theme.text().muted())
          .textAlign(Style.Align.END)
          .w(newW)
          .shrink(0));
    } else {
      cell.child(El.text(String.valueOf((long) line.index() + state.firstLine))
          .font(mono.font().get())
          .fontSize(mono.size())
          .color(line.caret() ? theme.text().primary() : theme.text().muted())
          .textAlign(Style.Align.END)
          .grow(1));
    }
    cell.child(changeBar(app, theme, state, editor, highlighter, changes, line));
    El control = gutterControl(app, theme, state, editor, line);
    cell.child(control);
    boolean hiddenControl = control.opacity() == 0; // a fold chevron shown on hover
    if (action != null || hiddenControl) {
      cell.whenHovered(e -> {
        if (action != null) {
          action.opacity(1);
        }
        if (hiddenControl) {
          control.opacity(1);
        }
      });
    }
    for (Highlight h : notes) {
      if (touchesLine(h.from, h.to, line.start(), line.end())) {
        El stripe = El.el()
            .key("note")
            .w(bar)
            .fill(Colors.alpha(theme.code().note(), 1))
            .inert();
        Style at = stripe.style();
        at.position = Style.Position.ABSOLUTE;
        at.right = Len.ZERO;
        at.top = Len.ZERO;
        at.bottom = Len.ZERO;
        cell.child(stripe);
        break;
      }
    }
    return cell;
  }

  /**
   * The VCS change bar of a line: full cell height for added, modified or multi-character deleted
   * lines, a short bar at the top or bottom of the cell for point deletions ({@code from == to}),
   * or an empty fixed-width placeholder. When a cell has more than one mark, the top and bottom
   * deletion caps paint independently over any bar in the same lane. Marks backed by {@link
   * State#baseText} widen subtly on hover without shifting the gutter and open a hunk popover on
   * press.
   */
  private static El changeBar(
      App<?> app,
      Theme theme,
      State state,
      El editor,
      Highlighter highlighter,
      List<Change> markupChanges,
      El.Gutter.Line line) {
    float bar = theme.size().indicator();
    Change.Kind barKind = null;
    int barHunk = -1;
    boolean top = false;
    int topHunk = -1;
    boolean bottom = false;
    int bottomHunk = -1;
    List<Change> baseChanges = state.baseChanges;
    for (int i = 0; i < baseChanges.size(); i++) {
      Change c = baseChanges.get(i);
      boolean isPoint = c.from == c.to;
      boolean hits = isPoint
          ? c.from >= line.start() && c.from <= line.end()
          : c.to > line.start() && c.from <= line.end();
      if (!hits) {
        continue;
      }
      if (c.kind == Change.Kind.DELETED && isPoint) {
        if (c.from == line.end() && line.end() > line.start()) {
          if (!bottom) {
            bottom = true;
            bottomHunk = i;
          }
        } else if (!top) {
          top = true;
          topHunk = i;
        }
      } else if (barKind == null) {
        barKind = c.kind;
        barHunk = i;
      }
      if (barKind != null && top && bottom) {
        break;
      }
    }
    if (barKind == null || !top || !bottom) {
      for (Change c : markupChanges) {
        boolean isPoint = c.from == c.to;
        boolean hits = isPoint
            ? c.from >= line.start() && c.from <= line.end()
            : c.to > line.start() && c.from <= line.end();
        if (!hits) {
          continue;
        }
        if (c.kind == Change.Kind.DELETED && isPoint) {
          if (c.from == line.end() && line.end() > line.start()) {
            bottom = true;
          } else {
            top = true;
          }
        } else if (barKind == null) {
          barKind = c.kind;
        }
        if (barKind != null && top && bottom) {
          break;
        }
      }
    }
    if (barKind == null && !top && !bottom) {
      return El.el().w(bar).shrink(0);
    }
    float dot = theme.size().dot();
    if (barKind != null && !top && !bottom) {
      El mark = El.el()
          .key("change")
          .w(bar)
          .shrink(0)
          .fill(color(theme, barKind))
          .alignSelf(Style.Align.STRETCH);
      return wireChange(app, theme, state, editor, highlighter, mark, barHunk, line.index(), true);
    }
    int deleted = color(theme, Change.Kind.DELETED);
    if (barKind == null && top != bottom) {
      El cap = El.el()
          .key("change")
          .w(bar)
          .h(dot)
          .shrink(0)
          .fill(deleted)
          .alignSelf(bottom ? Style.Align.END : Style.Align.START);
      int hunk = top ? topHunk : bottomHunk;
      return wireChange(app, theme, state, editor, highlighter, cap, hunk, line.index(), true);
    }
    El lane = El.col().key("change").w(bar).shrink(0).alignSelf(Style.Align.STRETCH);
    if (barKind != null) {
      lane.fill(color(theme, barKind));
      if (barHunk >= 0 || topHunk >= 0 || bottomHunk >= 0) {
        widenOnHover(theme, lane);
      }
      wireChange(app, theme, state, editor, highlighter, lane, barHunk, line.index(), false);
    }
    if (top && bottom) {
      lane.justify(Style.Content.SPACE_BETWEEN);
    } else if (bottom) {
      lane.justify(Style.Content.END);
    }
    if (top) {
      El topCap = El.el().key("change-top").h(dot).shrink(0).fill(deleted);
      if (barKind != null) {
        topCap.wFull();
      } else {
        topCap.w(bar);
      }
      lane.child(wireChange(
          app, theme, state, editor, highlighter, topCap, topHunk, line.index(), barKind == null));
    }
    if (bottom) {
      El bottomCap = El.el().key("change-bottom").h(dot).shrink(0).fill(deleted);
      if (barKind != null) {
        bottomCap.wFull();
      } else {
        bottomCap.w(bar);
      }
      lane.child(wireChange(
          app,
          theme,
          state,
          editor,
          highlighter,
          bottomCap,
          bottomHunk,
          line.index(),
          barKind == null));
    }
    return lane;
  }

  private static void widenOnHover(Theme theme, El target) {
    float bar = theme.size().indicator();
    float expand = theme.size().stroke();
    target.whenHovered(e -> e.w(bar + 2 * expand).margin(0, -expand, 0, -expand));
  }

  private static El wireChange(
      App<?> app,
      Theme theme,
      State state,
      El editor,
      Highlighter highlighter,
      El target,
      int hunkIndex,
      int lineIndex,
      boolean widenSelf) {
    if (hunkIndex < 0) {
      return target;
    }
    target.cursor(Cursor.POINTER).keepFocus().onPress(() -> state.openChange(hunkIndex, lineIndex));
    if (widenSelf) {
      widenOnHover(theme, target);
    }
    if (state.changePopover.isOpen()
        && state.changeHunk == hunkIndex
        && state.changeLine == lineIndex) {
      Texts texts = Texts.CURRENT.get();
      return Popover.flush(
          target,
          state.changePopover,
          Side.RIGHT,
          Style.Align.START,
          texts.change(),
          changePopoverContent(app, theme, state, editor, highlighter, hunkIndex));
    }
    return target;
  }

  private static El changePopoverContent(
      App<?> app, Theme theme, State state, El editor, Highlighter highlighter, int hunkIndex) {
    Texts texts = Texts.CURRENT.get();
    List<Diff.Hunk> hunks = state.baseDiff.hunks();
    Diff.Hunk hunk = hunks.get(hunkIndex);
    boolean hasOld = hunk.oldEnd() > hunk.oldStart();
    boolean editable = editor.onEdit() != null && !editor.isReadOnly();
    Button.Options small = Button.options().size(Button.Size.SMALL);
    El toolbar = El.row()
        .align(Style.Align.CENTER)
        .gap(theme.space().xs())
        .padding(theme.space().xs(), theme.space().s())
        .fill(theme.surface().band())
        .child(Button.icon(
                Button.Variant.GHOST,
                Symbol.ARROW_UP,
                texts.previousChange(),
                hunkIndex > 0 ? () -> stepChange(app, state, editor, hunkIndex - 1) : null,
                small)
            .key("change-prev"))
        .child(Button.icon(
                Button.Variant.GHOST,
                Symbol.ARROW_DOWN,
                texts.nextChange(),
                hunkIndex + 1 < hunks.size()
                    ? () -> stepChange(app, state, editor, hunkIndex + 1)
                    : null,
                small)
            .key("change-next"));
    if (hasOld && app != null) {
      String original = joinLines(state.baseLines, hunk.oldStart(), hunk.oldEnd());
      toolbar.child(Button.icon(
              Button.Variant.GHOST,
              Symbol.COPY,
              texts.copyOriginal(),
              () -> app.clipboard().write(original),
              small)
          .key("change-copy"));
    }
    if (editable) {
      toolbar.child(Button.icon(
              Button.Variant.GHOST,
              Symbol.ARROW_UNDO,
              texts.revertChange(),
              () -> revertChange(app, state, editor, hunk),
              small)
          .key("change-revert"));
    }
    if (!hasOld) {
      return toolbar;
    }
    toolbar.border(0, 0, theme.size().stroke(), 0, theme.border().divider());
    return El.col()
        .child(toolbar)
        .child(changePreview(theme, state, highlighter, hunk, editor.text().tabSize()));
  }

  private static El changePreview(
      Theme theme, State state, Highlighter highlighter, Diff.Hunk hunk, int tabSize) {
    Theme.TextStyle mono = theme.type().mono();
    El preview = El.col()
        .key("change-preview")
        .align(Style.Align.START) // rows keep their width, so a long line scrolls sideways
        .fill(theme.diff().removed())
        .padding(theme.space().s(), theme.space().m())
        .scrollBoth()
        .scrollbars(theme.scrollbars());
    preview.style().maxWidth = Len.px(theme.size().palette());
    preview.style().maxHeight = Len.px(theme.size().field());
    Object[] startStates = state.baseStartStates(highlighter);
    for (int i = hunk.oldStart(); i < hunk.oldEnd() && i < state.baseLines.length; i++) {
      String raw = state.baseLines[i];
      String shown = raw.isEmpty() ? " " : expandTabs(raw, tabSize);
      El lineEl = El.text(shown)
          .font(mono.font().get())
          .fontSize(mono.size())
          .color(theme.text().primary())
          .wrapText(false);
      if (highlighter != null && !raw.isEmpty()) {
        Object startState = i < startStates.length ? startStates[i] : null;
        lineEl.highlight(new BaseHighlightKey(highlighter, startState), (lineText, st, out) -> {
          highlighter.line(lineText, startState, out);
          return null;
        });
      }
      preview.child(lineEl);
    }
    return preview;
  }

  private record BaseHighlightKey(Highlighter highlighter, Object startState) {}

  /** Moves the caret to hunk {@code targetIndex}, which reveals it, and opens the popover there. */
  private static void stepChange(App<?> app, State state, El editor, int targetIndex) {
    List<Diff.Hunk> hunks = state.baseDiff.hunks();
    if (targetIndex < 0 || targetIndex >= hunks.size()) {
      return;
    }
    int anchorLine = hunkAnchorLine(hunks.get(targetIndex), state.baseNewLines.length);
    state.changeHunk = targetIndex;
    state.changeLine = anchorLine;
    goTo(app, state, editor, state.baseNewStarts[anchorLine]);
  }

  private static int hunkAnchorLine(Diff.Hunk hunk, int newLineCount) {
    if (hunk.kind() != Diff.Kind.DELETED) {
      return hunk.newStart();
    }
    if (newLineCount <= 0) {
      return 0;
    }
    return hunk.newStart() < newLineCount ? hunk.newStart() : newLineCount - 1;
  }

  private static void revertChange(App<?> app, State state, El editor, Diff.Hunk hunk) {
    if (editor == null || editor.onEdit() == null || editor.isReadOnly()) {
      return;
    }
    String revision = state.builtText == null ? "" : state.builtText;
    LineEdits.Edit edit =
        revertEdit(state.baseLines, state.baseNewLines, state.baseNewStarts, revision, hunk);
    state.closeChangePopover();
    if (app != null) {
      app.edit(editor, edit.from(), edit.to(), edit.text(), edit.caret(), edit.anchor(), revision);
    } else {
      state.replace(edit.from(), edit.to(), edit.text(), 0);
    }
  }

  /**
   * Computes the single edit in {@code newDisplayed} that reverts {@code hunk} back to {@code
   * oldLines}.
   */
  static LineEdits.Edit revertEdit(
      String[] oldLines, String[] newLines, int[] newStarts, String newDisplayed, Diff.Hunk hunk) {
    int oldCount = hunk.oldEnd() - hunk.oldStart();
    int newCount = hunk.newEnd() - hunk.newStart();
    int n = newLines.length;
    if (oldCount > 0 && newCount > 0) {
      int from = newStarts[hunk.newStart()];
      int last = hunk.newEnd() - 1;
      int to = newStarts[last] + newLines[last].length();
      String replacement = joinLines(oldLines, hunk.oldStart(), hunk.oldEnd());
      return new LineEdits.Edit(from, to, replacement, from, from);
    }
    if (oldCount == 0) {
      int from;
      int to;
      if (hunk.newStart() == 0 && hunk.newEnd() == n) {
        from = 0;
        to = newDisplayed.length();
      } else if (hunk.newEnd() < n) {
        from = newStarts[hunk.newStart()];
        to = newStarts[hunk.newEnd()];
      } else {
        from = newStarts[hunk.newStart()] - 1;
        to = newDisplayed.length();
      }
      return new LineEdits.Edit(from, to, "", from, from);
    }
    String original = joinLines(oldLines, hunk.oldStart(), hunk.oldEnd());
    if (n == 0) {
      return new LineEdits.Edit(0, 0, original, 0, 0);
    }
    if (hunk.newStart() < n) {
      int from = newStarts[hunk.newStart()];
      return new LineEdits.Edit(from, from, original + "\n", from, from);
    }
    int from = newDisplayed.length();
    return new LineEdits.Edit(from, from, "\n" + original, from, from);
  }

  private static String joinLines(String[] lines, int from, int to) {
    if (to <= from) {
      return "";
    }
    if (to - from == 1) {
      return lines[from];
    }
    StringBuilder sb = new StringBuilder();
    for (int i = from; i < to; i++) {
      if (i > from) {
        sb.append('\n');
      }
      sb.append(lines[i]);
    }
    return sb.toString();
  }

  private static String expandTabs(String raw, int tabSize) {
    if (raw.indexOf('\t') < 0) {
      return raw;
    }
    StringBuilder sb = new StringBuilder(raw.length() + 8);
    int col = 0;
    for (int i = 0; i < raw.length(); i++) {
      char c = raw.charAt(i);
      if (c == '\t') {
        int spaces = tabSize - (col % tabSize);
        for (int s = 0; s < spaces; s++) {
          sb.append(' ');
        }
        col += spaces;
      } else {
        sb.append(c);
        col++;
      }
    }
    return sb.toString();
  }

  /**
   * The right-hand control of a gutter cell: the doc-comment toggle on a doc comment's first line
   * (pencil when rendered, eye when raw in reader mode), otherwise the fold chevron.
   */
  private static El gutterControl(
      App<?> app, Theme theme, State state, El editor, El.Gutter.Line line) {
    DocRange doc = state.docAtLine(line.index());
    if (doc != null) {
      boolean rendered = state.isDocRendered(doc);
      if (rendered || state.readerMode) {
        float size = theme.type().mono().size();
        Texts texts = Texts.CURRENT.get();
        String label = rendered ? texts.editDocComment() : texts.renderDocComment();
        Icon icon = rendered ? Symbol.EDIT : Symbol.EYE;
        El button = El.row()
            .key("doc-line-" + line.index())
            .role("button")
            .label(label)
            .size(size, size)
            .align(Style.Align.CENTER)
            .justify(Style.Content.CENTER)
            .shrink(0)
            .radius(theme.radius().small())
            .cursor(Cursor.POINTER)
            .onPress(() -> toggleDoc(app, state, editor, doc, false))
            .keepFocus()
            .whenHovered(e -> e.fill(theme.surface().hover()))
            .child(Icon.icon(icon, Icon.Variant.MUTED, size));
        return Tooltip.tooltip(button, label);
      }
    }
    return foldControl(app, theme, state, editor, line);
  }

  /**
   * The fold chevron of a line: always shown when folded, shown on hover of the cell when the line
   * starts a foldable range, or an empty placeholder of the same width so line numbers stay fixed.
   */
  private static El foldControl(
      App<?> app, Theme theme, State state, El editor, El.Gutter.Line line) {
    float size = theme.type().mono().size();
    Texts texts = Texts.CURRENT.get();
    El.Fold folded = state.foldAt(line.index());
    if (folded != null) {
      return El.row()
          .key("fold-line-" + line.index())
          .role("button")
          .label(texts.unfold())
          .size(size, size)
          .align(Style.Align.CENTER)
          .justify(Style.Content.CENTER)
          .shrink(0)
          .radius(theme.radius().small())
          .cursor(Cursor.POINTER)
          .onPress(() -> state.unfold(folded))
          .keepFocus()
          .whenHovered(e -> e.fill(theme.surface().hover()))
          .child(Icon.icon(Symbol.CHEVRON_RIGHT, Icon.Variant.MUTED, size));
    }
    El.BracketFold range = rangeAt(state.ranges, line.index());
    if (range != null) {
      return El.row()
          .key("fold-line-" + line.index())
          .role("button")
          .label(texts.fold())
          .size(size, size)
          .align(Style.Align.CENTER)
          .justify(Style.Content.CENTER)
          .shrink(0)
          .radius(theme.radius().small())
          .cursor(Cursor.POINTER)
          .opacity(0)
          .onPress(() -> foldRange(app, state, editor, range, false))
          .keepFocus()
          .whenHovered(e -> e.fill(theme.surface().hover()))
          .child(Icon.icon(Symbol.CHEVRON_DOWN, Icon.Variant.MUTED, size));
    }
    return El.el().w(size).shrink(0);
  }

  /** The placeholder pill shown after the end of a folded line; a press unfolds it (wired by core). */
  private static El foldMark(Theme theme) {
    float size = theme.type().mono().size();
    Texts texts = Texts.CURRENT.get();
    int hover = Theme.over(theme.code().bracket(), theme.surface().hover());
    return El.row()
        .role("button")
        .label(texts.unfold())
        .align(Style.Align.CENTER)
        .justify(Style.Content.CENTER)
        .padding(0, theme.space().s())
        .radius(theme.radius().small())
        .fill(theme.code().bracket())
        .border(theme.size().stroke(), theme.border().subtle())
        .whenHovered(e -> e.fill(hover))
        .child(Icon.icon(Symbol.MORE_HORIZONTAL, Icon.Variant.MUTED, size));
  }

  /** The subtle rounded pill of an inline hint, in the code font a bit smaller and muted. */
  private static El inlayHint(Theme theme, El.Hint hint) {
    Theme.TextStyle mono = theme.type().mono();
    float size = Math.max(theme.size().stroke(), mono.size() - theme.size().stroke());
    float xs = theme.space().xs();
    return El.row()
        .align(Style.Align.CENTER)
        .padding(0, theme.space().s())
        .margin(0, xs, 0, xs)
        .radius(theme.radius().small())
        .fill(theme.code().bracket())
        .child(El.text(hint.text())
            .font(mono.font().get())
            .fontSize(size)
            .color(theme.text().muted()));
  }

  /**
   * The first icon slot of a line: the intention bulb on the caret's line where there are quick
   * fixes at the caret, else of the diagnostics that start on it; an empty place for one where
   * there is none, so that the lane stays a fixed width while typing.
   */
  private static El marker(
      Theme theme,
      List<Diagnostic> diagnostics,
      boolean hasFixes,
      boolean fixError,
      Runnable openFixes,
      El.Gutter.Line line) {
    Texts texts = Texts.CURRENT.get(); // the gutter builds in the view's values
    float size = theme.type().mono().size();
    El place = El.row().key("marker").justify(Style.Content.CENTER);
    StringBuilder messages = new StringBuilder();
    StringBuilder errors = new StringBuilder();
    StringBuilder warnings = new StringBuilder();
    boolean any = false;
    boolean error = false;
    for (Diagnostic d : diagnostics) {
      if (d.from >= line.start() && d.from <= line.end()) {
        any = true;
        error |= d.severity == Severity.ERROR;
        StringBuilder kind = d.severity == Severity.ERROR ? errors : warnings;
        kind.append(kind.isEmpty() ? "" : "\n").append(d.message);
        messages.append(messages.isEmpty() ? "" : "\n").append(d.message);
      }
    }
    if (line.caret() && hasFixes) { // the bulb's tooltip keeps the line's messages
      String label = texts.quickFixes();
      place
          .role("button")
          .label(label)
          .cursor(Cursor.POINTER)
          .onPress(openFixes)
          .keepFocus()
          .child(Icon.icon(
              Symbol.LIGHTBULB, fixError ? Icon.Variant.DANGER : Icon.Variant.WARNING, size));
      place.errorMessage(error ? errors.toString() : null);
      place.warningMessage(warnings.isEmpty() ? null : warnings.toString());
      return Tooltip.tooltip(
          place,
          messages.isEmpty() ? label : messages + "\n" + label,
          Tooltip.options().kind(error ? Callout.Kind.DANGER : Callout.Kind.WARNING));
    }
    if (any) {
      place
          .role("img")
          .label(error ? texts.error() : texts.warning())
          .child(Icon.icon(
              error ? Symbol.DISMISS : Symbol.WARNING,
              error ? Icon.Variant.DANGER : Icon.Variant.WARNING,
              size));
      place.errorMessage(error ? errors.toString() : null);
      place.warningMessage(warnings.isEmpty() ? null : warnings.toString());
      // A diagnostic without a message still shows, with its severity as the tooltip.
      return Tooltip.tooltip(
          place,
          messages.isEmpty() ? (error ? texts.error() : texts.warning()) : messages.toString(),
          Tooltip.options().kind(error ? Callout.Kind.DANGER : Callout.Kind.WARNING));
    }
    return El.el();
  }

  /** One app marker slot in the gutter's icon lane. */
  static El appMarker(Theme theme, Marker marker, int slot) {
    float size = theme.type().mono().size();
    El place = El.row()
        .key("marker-" + slot)
        .justify(Style.Content.CENTER)
        .role(marker.onPress == null ? "img" : "button")
        .label(marker.label)
        .child(Icon.icon(marker.symbol, marker.tone, size));
    if (marker.onPress != null) {
      place.onPress(marker.onPress).keepFocus();
    }
    return Tooltip.tooltip(place, marker.label);
  }

  /**
   * The gutter line-action button of a line: hidden until its cell is hovered (or while its drag
   * runs), left of the line number, reporting its line, a multi-line selection containing it, or a
   * dragged range of lines.
   */
  private static El lineActionControl(Theme theme, State state, El.Gutter.Line line) {
    State.LineAction action = state.lineAction;
    float size = theme.type().mono().size();
    int lineIndex = line.index();
    El button = El.row()
        .key("action-line-" + lineIndex)
        .role("button")
        .label(action.label())
        .size(size, size)
        .align(Style.Align.CENTER)
        .justify(Style.Content.CENTER)
        .shrink(0)
        .radius(theme.radius().small())
        .cursor(Cursor.POINTER)
        .opacity(state.dragLines != null && state.dragAnchor == lineIndex ? 1 : 0)
        .keepFocus()
        .whenHovered(e -> e.fill(theme.surface().hover()))
        .child(Icon.icon(action.symbol(), Icon.Variant.MUTED, size));
    button.onPress(() -> {
      State.LineAction current = state.lineAction;
      if (current == null) {
        return;
      }
      Lines selected = selectedLines(state.built.text().string(), state.caret, state.anchor);
      Lines target = selected.first() < selected.last()
              && lineIndex >= selected.first()
              && lineIndex <= selected.last()
          ? selected
          : new Lines(lineIndex, lineIndex);
      current.onPress().accept(target);
    });
    button.onDrag(drag -> {
      State.LineAction current = state.lineAction;
      if (current == null || drag.phase() == Drag.Phase.CANCEL) {
        state.dragLines = null;
        return;
      }
      Lines lines = dragLines(state, lineIndex, drag);
      if (drag.phase() == Drag.Phase.END) {
        Lines done = lines != null ? lines : state.dragLines;
        state.dragLines = null;
        current.onPress().accept(done != null ? done : new Lines(lineIndex, lineIndex));
        return;
      }
      state.dragAnchor = lineIndex;
      if (lines != null) {
        state.dragLines = lines;
      }
    });
    return Tooltip.tooltip(button, action.label());
  }

  /**
   * The 0-based inclusive lines of the caret or selection in {@code text}; a selection ending at
   * the start of a line leaves that line out, as {@link LineEdits#block} does.
   */
  private static Lines selectedLines(String text, int caret, int anchor) {
    int len = text.length();
    int s = Math.clamp(Math.min(caret, anchor), 0, len);
    int e = Math.clamp(Math.max(caret, anchor), 0, len);
    int last = e > s && e == LineEdits.lineStart(text, e) ? e - 1 : e;
    return new Lines(lineOf(text, s), lineOf(text, last));
  }

  /**
   * The lines from the cell of line {@code anchor} to the gutter cell under a drag step that began
   * on its action button, found among the laid-out cells, or null when they are not there. A
   * folded range or a rendered doc comment counts whole.
   */
  private static Lines dragLines(State state, int anchor, Drag drag) {
    if (state.built.text().placeholderShown()) {
      return new Lines(0, 0);
    }
    El gutter = null;
    for (El child : state.built.children()) {
      if ("gutter".equals(child.key())) {
        gutter = child;
      }
    }
    if (gutter == null || Double.isNaN(drag.y())) {
      return null;
    }
    List<El> cells = new ArrayList<>(); // without the cells of blocks between lines
    for (El child : gutter.children()) {
      if (child.key() != null && child.key().startsWith("line-")) {
        cells.add(child);
      }
    }
    double y = Double.NaN;
    for (El cell : cells) {
      if (("line-" + anchor).equals(cell.key())) {
        for (El child : cell.children()) { // the live button: the cell may have grown since
          if (("action-line-" + anchor).equals(child.key())) {
            y = cell.y() + child.y() + drag.y();
          }
        }
      }
    }
    if (Double.isNaN(y)) {
      return null;
    }
    int first = anchor;
    int last = anchor;
    for (int i = 0; i < cells.size(); i++) {
      El cell = cells.get(i);
      int index = cellLine(cell);
      El.Fold fold = state.foldAt(index);
      DocRange doc = state.docAtLine(index);
      int end = fold != null
          ? fold.last()
          : doc != null && state.isDocRendered(doc) ? doc.lastLine() : index;
      boolean under = (i == 0 || y >= cell.y())
          && (i + 1 == cells.size() || y < cells.get(i + 1).y());
      if (under || index == anchor) {
        first = Math.min(first, index);
        last = Math.max(last, end);
      }
    }
    return new Lines(first, last);
  }

  private static int cellLine(El cell) {
    return Integer.parseInt(cell.key().substring("line-".length()));
  }

  /**
   * The message of the diagnostics that start where F8 put the caret, above the caret, where a
   * list of completions does not cover it, on the look of their marker's tooltip while the caret
   * is at their start or inside them; else null, and F8's place is forgotten.
   */
  private static El message(State state, List<Diagnostic> diagnostics) {
    if (state.shown < 0) {
      return null;
    }
    int to = -1;
    boolean error = false;
    StringBuilder messages = new StringBuilder();
    for (Diagnostic d : diagnostics) {
      if (d.from == state.shown) {
        to = Math.max(to, Math.max(d.from, d.to));
        error |= d.severity == Severity.ERROR;
        messages.append(messages.isEmpty() ? "" : "\n").append(d.message);
      }
    }
    boolean in = state.caret == state.shown || (state.caret > state.shown && state.caret < to);
    if (to < 0 || !in) {
      state.shown = -1;
      return null;
    }
    Texts texts = Texts.CURRENT.get();
    return Tooltip.panel(
            messages.isEmpty() ? (error ? texts.error() : texts.warning()) : messages.toString(),
            Tooltip.options()
                .kind(error ? Callout.Kind.DANGER : Callout.Kind.WARNING)
                .side(Side.TOP, Style.Align.START))
        .key("message") // beside a tooltip of the view's on the editor
        .atCaret();
  }

  /**
   * F8 and Shift+F8, which put the caret at the start of the next diagnostic or the one before and
   * show its message, and Escape, which hides the message where it shows; whether the key was one
   * of them.
   */
  private static boolean diagnosticKey(
      App<?> app, State state, El editor, List<Diagnostic> diagnostics, El message, Key k) {
    if (k.name().equals("Escape")
        && k.modifiers() == 0
        && message != null
        && app.tree().shownOverlays().contains(message)) { // not while scrolled away
      state.shown = -1;
      return true;
    }
    if (!k.name().equals("F8")
        || (k.modifiers() & ~Key.SHIFT) != 0
        || diagnostics.isEmpty()
        || app.focused() != editor) {
      return false;
    }
    int at = next(diagnostics, state.caret, k.modifiers() == Key.SHIFT);
    goTo(app, state, editor, at);
    state.shown = at;
    return true;
  }

  /**
   * The start of the first diagnostic after {@code caret}, or {@code back} of the last before it;
   * round at the ends.
   */
  private static int next(List<Diagnostic> diagnostics, int caret, boolean back) {
    int[] starts = diagnostics.stream().mapToInt(Diagnostic::from).sorted().toArray();
    if (back) {
      for (int i = starts.length - 1; i >= 0; i--) {
        if (starts[i] < caret) {
          return starts[i];
        }
      }
      return starts[starts.length - 1];
    }
    for (int start : starts) {
      if (start > caret) {
        return start;
      }
    }
    return starts[0];
  }

  /** The word at the caret, if nothing or exactly a word is selected; else null. */
  static String word(String text, int caret, int anchor, String extra) {
    int s = Math.clamp(Math.min(caret, anchor), 0, text.length());
    int e = Math.clamp(Math.max(caret, anchor), 0, text.length());
    if (s == e) {
      s = CodeWords.start(text, s, extra);
      e = CodeWords.end(text, e, extra);
    }
    if (s == e || !whole(text, s, e, extra)) {
      return null;
    }
    for (int i = s; i < e; i = text.offsetByCodePoints(i, 1)) {
      if (!CodeWords.isWordChar(text.codePointAt(i), extra)) {
        return null;
      }
    }
    return text.substring(s, e);
  }

  /** Whether no code-word character lies right before {@code from} or after {@code to}. */
  static boolean whole(String text, int from, int to, String extra) {
    return (from == 0 || !CodeWords.isWordChar(text.codePointBefore(from), extra))
        && (to == text.length() || !CodeWords.isWordChar(text.codePointAt(to), extra));
  }

  /**
   * Runs a command on the editor that the last build of the view made with this state and an
   * app; nothing before that.
   */
  public static void run(App<?> app, State state, Command command) {
    El editor = state.editor;
    if (editor == null) {
      return;
    }
    String text = editor.text().string();
    int caret = Math.min(state.caret, text.length());
    int anchor = Math.min(state.anchor, text.length());
    if (command == Command.SELECT_NEXT) {
      selectNext(app, state, editor, text, caret, anchor);
      return;
    }
    if (command == Command.FOLD) {
      foldAtCaret(app, state, editor, text, caret);
      return;
    }
    if (command == Command.UNFOLD) {
      unfoldAtCaret(state, text, caret);
      return;
    }
    if (command == Command.QUICK_DOCUMENTATION) {
      showDocumentationAtCaret(app, state, editor, text, caret);
      return;
    }
    if (command == Command.TOGGLE_DOC_COMMENT) {
      toggleDocCommentAtCaret(app, state, editor, text, caret);
      return;
    }
    if (command == Command.GO_TO_DECLARATION) {
      goToDeclaration(app, state, editor, text, caret);
      return;
    }
    if (command == Command.FIND_USAGES) {
      findUsages(app, state, editor, text, caret);
      return;
    }
    if (command == Command.HIGHLIGHT_USAGES) {
      highlightUsages(app, state, editor, text, caret);
      return;
    }
    if (editor.onEdit() == null || editor.isReadOnly()) {
      return;
    }
    if (command == Command.QUICK_FIXES) {
      if (text.equals(state.builtText)
          && !fixesAt(state.currentDiagnostics, caret).isEmpty()) {
        state.quickFixes.openByKey();
      }
      return;
    }
    LineEdits.Edit edit = switch (command) {
      case DUPLICATE_LINES -> LineEdits.duplicate(text, caret, anchor);
      case MOVE_LINES_UP -> LineEdits.move(text, caret, anchor, -1);
      case MOVE_LINES_DOWN -> LineEdits.move(text, caret, anchor, 1);
      case DELETE_LINES -> LineEdits.delete(text, caret, anchor);
      case TOGGLE_COMMENT ->
        state.lineComment == null
            ? null
            : LineEdits.comment(text, caret, anchor, state.lineComment);
      case FORMAT -> format(app, state, editor, text, caret, anchor);
      default -> null;
    };
    if (edit == null) {
      return;
    }
    app.edit(editor, edit.from(), edit.to(), edit.text(), edit.caret(), edit.anchor());
  }

  /** The quick fixes of current-revision diagnostics whose range contains {@code caret}. */
  private static List<Fix> fixesAt(List<Diagnostic> current, int caret) {
    List<Fix> fixes = List.of();
    for (Diagnostic d : current) {
      int to = Math.max(d.from, d.to);
      if (caret >= d.from && caret <= to && !d.fixes.isEmpty()) {
        if (fixes.isEmpty()) {
          fixes = new ArrayList<>();
        }
        fixes.addAll(d.fixes);
      }
    }
    return fixes;
  }

  /** Whether any current-revision diagnostic with quick fixes at {@code caret} is an error. */
  private static boolean fixError(List<Diagnostic> current, int caret) {
    for (Diagnostic d : current) {
      int to = Math.max(d.from, d.to);
      if (caret >= d.from && caret <= to && !d.fixes.isEmpty() && d.severity == Severity.ERROR) {
        return true;
      }
    }
    return false;
  }

  /** Applies {@code fix} as one undoable edit if the field is still editable and on {@code revision}. */
  private static void applyFix(App<?> app, State state, String revision, Fix fix) {
    El editor = state.editor;
    if (editor == null || editor.onEdit() == null || editor.isReadOnly()) {
      return;
    }
    int from = Math.min(fix.from(), revision.length());
    int to = Math.min(fix.to(), revision.length());
    int caret = from + fix.text().length();
    app.edit(editor, from, to, fix.text(), caret, caret, revision);
  }

  /**
   * The edit that formats the whole text, or null where there is nothing to do; a problem that
   * kept the text from formatting shows, with the caret at its start.
   */
  private static LineEdits.Edit format(
      App<?> app, State state, El editor, String text, int caret, int anchor) {
    if (state.formatter == null || text.isBlank()) {
      return null;
    }
    Formatted formatted = state.formatter.apply(text);
    if (formatted.valid() && formatted.text().equals(text)) {
      return null;
    }
    int max = editor.maxLength();
    if (formatted.valid()
        && max >= 0
        && formatted.text().codePointCount(0, formatted.text().length()) > max) {
      // The field would cut the formatted text at its limit.
      formatted = new Formatted(null, new Formatted.Problem(0, 0, Formatted.Kind.TOO_LARGE));
    }
    if (formatted.valid()) {
      String to = formatted.text();
      return new LineEdits.Edit(
          0,
          text.length(),
          to,
          same(text, to, caret, caret <= anchor),
          same(text, to, anchor, anchor <= caret));
    }
    int at = Math.min(formatted.problem().from(), text.length());
    state.problem = formatted.problem();
    state.problemOf = state.value;
    goTo(app, state, editor, at);
    state.shown = at;
    return null;
  }

  /**
   * Where position {@code at} of {@code text} is in {@code formatted}, the same characters with
   * other white space between some of them: at its place in white space that stayed as it was,
   * such as in a string; else right after the character before it that is not white space where
   * white space follows {@code at} only, or where none does and not {@code after}; else right
   * before the next one. So a selection keeps its order.
   */
  private static int same(String text, String formatted, int at, boolean after) {
    int count = 0;
    int from = 0; // the white space around at, from to to
    for (int i = 0; i < at; i++) {
      if (!Character.isWhitespace(text.charAt(i))) {
        count++;
        from = i + 1;
      }
    }
    int to = at;
    while (to < text.length() && Character.isWhitespace(text.charAt(to))) {
      to++;
    }
    int start = 0; // the white space at the same place in formatted, start to end
    for (; start < formatted.length() && count > 0; start++) {
      count -= Character.isWhitespace(formatted.charAt(start)) ? 0 : 1;
    }
    int end = start;
    while (end < formatted.length() && Character.isWhitespace(formatted.charAt(end))) {
      end++;
    }
    if (to - from == end - start && text.regionMatches(from, formatted, start, to - from)) {
      return start + at - from;
    }
    return at == from && (at < to || !after) ? start : end;
  }

  private static void selectNext(
      App<?> app, State state, El editor, String text, int caret, int anchor) {
    int s = Math.min(caret, anchor);
    int e = Math.max(caret, anchor);
    int[] next;
    if (s == e) {
      String extra = editor.text().wordCharacters();
      next = new int[] {CodeWords.start(text, s, extra), CodeWords.end(text, s, extra)};
      if (next[0] == next[1]) {
        return;
      }
      state.nextWords = true;
    } else {
      boolean ours = s == state.nextFrom && e == state.nextTo;
      state.nextWords = ours && state.nextWords;
      next =
          Find.next(text, text.substring(s, e), state.nextWords, editor.text().wordCharacters(), e);
      if (next.length == 0) {
        return;
      }
    }
    state.nextFrom = next[0];
    state.nextTo = next[1];
    app.select(editor, next[1], next[0]);
    state.caret = next[1];
    state.anchor = next[0];
    state.caretPlaced = true;
  }

  private static void foldAtCaret(App<?> app, State state, El editor, String text, int caret) {
    int line = lineOf(text, caret);
    El.BracketFold best = null;
    for (El.BracketFold range : state.ranges) {
      if (range.lines().first() > line) {
        break;
      }
      // Up to its closing bracket's line, which stays shown; a range of foldRanges has none.
      if (line <= range.lines().last() + (range.open() == NO_BRACKETS ? 0 : 1)
          && state.foldAt(range.lines().first()) == null) {
        best = range;
      }
    }
    if (best != null) {
      foldRange(app, state, editor, best, true);
    }
  }

  private static void unfoldAtCaret(State state, String text, int caret) {
    int line = lineOf(text, caret);
    El.Fold best = null;
    for (Folded f : state.folds) {
      if (f.lines().first() > line) {
        break;
      }
      if (line <= f.lines().last() + (f.open() == NO_BRACKETS ? 0 : 1)) {
        best = f.lines();
      }
    }
    if (best != null) {
      state.unfold(best);
    }
  }

  private static void foldRange(
      App<?> app, State state, El editor, El.BracketFold pair, boolean alwaysMoveCaret) {
    state.fold(pair);
    El.Fold range = pair.lines();
    String text = editor.text().string();
    int caretLine = lineOf(text, Math.min(state.caret, text.length()));
    int anchorLine = lineOf(text, Math.min(state.anchor, text.length()));
    boolean hidden = (caretLine > range.first() && caretLine <= range.last())
        || (anchorLine > range.first() && anchorLine <= range.last());
    if (alwaysMoveCaret || hidden) {
      int at = lineEnd(text, range.first());
      if (app != null) {
        app.select(editor, at, at);
        state.caret = at;
        state.anchor = at;
        state.caretPlaced = true;
      } else {
        state.select(at, at);
      }
    }
  }

  private static El.BracketFold rangeAt(List<El.BracketFold> ranges, int line) {
    int lo = 0;
    int hi = ranges.size() - 1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      int first = ranges.get(mid).lines().first();
      if (first == line) {
        return ranges.get(mid);
      }
      if (first < line) {
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return null;
  }

  /**
   * A folded pair of brackets: the lines it hides, and where its brackets are in the string as the
   * editor shows it; both -1 for one set by its lines ({@link State#folds(List)}) and not found yet.
   */
  record Folded(El.Fold lines, int open, int close) {}

  /** The bracket positions of a range of {@link State#foldRanges}, which has no brackets. */
  static final int NO_BRACKETS = -2;

  /** {@code text} as a field shows it, with each line break one line feed ({@link El#multiline}). */
  static String displayed(String text) {
    return text.replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace('\u2028', '\n')
        .replace('\u2029', '\n');
  }

  /** The folds sorted by their first line, the widest where several start on one line. */
  private static List<Folded> sorted(List<Folded> folds) {
    Map<Integer, Folded> byFirst = new HashMap<>();
    for (Folded f : folds) {
      byFirst.merge(
          f.lines().first(), f, (a, b) -> a.lines().last() >= b.lines().last() ? a : b);
    }
    List<Folded> out = new ArrayList<>(byFirst.values());
    out.sort(Comparator.comparingInt(f -> f.lines().first()));
    return out;
  }

  /**
   * Moves the brackets of {@code folds} across {@code edits}: each
   * bracket moves with the text around it, and a fold whose bracket was deleted or replaced goes.
   * A fold of {@link State#foldRanges} moves with the start of its first line from {@code before}
   * to {@code after}, and goes with that line. Folds not found yet stay as they are.
   */
  static List<Folded> shiftFolds(TextEdits edits, List<Folded> folds, String before, String after) {
    List<Folded> out = new ArrayList<>(folds.size());
    for (Folded f : folds) {
      if (f.open() == NO_BRACKETS) { // its lines move with the start of its first line
        int start = edits.mapLineStart(lineStart(before, f.lines().first()));
        if (start >= 0) {
          int shift = lineOf(after, start) - f.lines().first();
          out.add(new Folded(
              new El.Fold(f.lines().first() + shift, f.lines().last() + shift),
              NO_BRACKETS,
              NO_BRACKETS));
        }
        continue;
      }
      if (f.open() < 0) {
        out.add(f);
        continue;
      }
      int open = edits.mapRange(f.open(), f.open() + 1);
      int close = edits.mapRange(f.close(), f.close() + 1);
      if (open >= 0 && close >= 0) {
        out.add(new Folded(f.lines(), open, close)); // its lines are found again
      }
    }
    return out;
  }

  /** Adds the {@code extra} ranges of more than one line whose first line no bracket pair starts on. */
  static El.BracketFolds mergeFoldRanges(El.BracketFolds bracketFolds, List<El.Fold> extra) {
    if (extra.isEmpty()) {
      return bracketFolds;
    }
    Map<Integer, El.BracketFold> byFirst = new HashMap<>();
    for (El.BracketFold pair : bracketFolds.folds()) {
      byFirst.put(pair.lines().first(), pair);
    }
    for (El.Fold fold : extra) {
      if (fold.last() > fold.first()) {
        byFirst.putIfAbsent(fold.first(), new El.BracketFold(fold, NO_BRACKETS, NO_BRACKETS));
      }
    }
    List<El.BracketFold> merged = new ArrayList<>(byFirst.values());
    merged.sort(Comparator.comparingInt(f -> f.lines().first()));
    return new El.BracketFolds(merged, bracketFolds.scannedLines(), bracketFolds.complete());
  }

  /**
   * Keeps each fold whose pair of brackets is still a pair that can fold in {@code found}, with its
   * lines now; one set by its lines takes the pair on its first line. While {@code found} is not
   * complete, a fold whose closing bracket has not been read yet stays.
   *
   * @param value the editor's string, which the pairs' positions are in
   */
  static List<Folded> reconcileFolds(List<Folded> folds, El.BracketFolds found, String value) {
    Map<Integer, El.BracketFold> byOpen = new HashMap<>();
    for (El.BracketFold pair : found.folds()) {
      byOpen.put(pair.open(), pair);
    }
    int scanned = found.scannedLines();
    List<Folded> out = new ArrayList<>(folds.size());
    for (Folded f : folds) {
      if (f.open() < 0) {
        El.BracketFold pair = rangeAt(found.folds(), f.lines().first());
        if (!found.complete() && f.lines().last() + 1 >= scanned) {
          out.add(f);
        } else if (pair != null) {
          out.add(new Folded(pair.lines(), pair.open(), pair.close()));
        }
        continue;
      }
      El.BracketFold pair = byOpen.get(f.open());
      if (pair != null && pair.close() == f.close()) {
        out.add(new Folded(pair.lines(), pair.open(), pair.close()));
      } else if (!found.complete()) {
        int first = lineOf(value, f.open());
        int closing = lineOf(value, f.close());
        if (closing >= scanned && closing > first + 1) {
          out.add(new Folded(new El.Fold(first, closing - 1), f.open(), f.close()));
        }
      }
    }
    return sorted(out);
  }

  /** Width of a line-number column holding {@code maxLine} digits at the current window scale. */
  static float numberWidth(Theme theme, int maxLine) {
    return monoWidth(theme, "8".repeat(String.valueOf(Math.max(1, maxLine)).length()));
  }

  /** Width of {@code text} in the code font at the current window scale, rounded up. */
  static float monoWidth(Theme theme, String text) {
    Theme.TextStyle mono = theme.type().mono();
    El sample = El.text(text).font(mono.font().get()).fontSize(mono.size());
    sample.text().scale(WindowState.CURRENT.get().scale());
    return (float) Math.ceil(sample
        .text()
        .measure(Float.NaN, Float.NaN, Measure.MAX_CONTENT, Measure.MAX_CONTENT)
        .width());
  }

  /** Width of one monospace space at the current window scale, for indenting rendered comments. */
  private static float spaceWidth(Theme theme) {
    Theme.TextStyle mono = theme.type().mono();
    El sample = El.text(" ").font(mono.font().get()).fontSize(mono.size());
    sample.text().scale(WindowState.CURRENT.get().scale());
    return sample
        .text()
        .measure(Float.NaN, Float.NaN, Measure.MAX_CONTENT, Measure.MAX_CONTENT)
        .width();
  }

  /** Builds the rendered view of one doc comment, indented to its column in the comment color. */
  private static El renderedDoc(
      Theme theme, State state, El editor, DocRange doc, float spaceWidth) {
    String raw = state.builtText.substring(doc.start(), doc.end());
    DocComment parsed = state.docComment(state.language, raw);
    int firstStart = state.builtText.lastIndexOf('\n', doc.start() - 1) + 1;
    float indent =
        indentColumns(state.builtText, firstStart, doc.start(), editor.text().tabSize())
            * spaceWidth;
    El container = El.col()
        .key("doc-" + doc.firstLine())
        .gap(theme.space().m())
        .padding(theme.space().xs(), theme.space().m(), theme.space().s(), indent)
        .wFull();
    if (parsed == null) {
      return container.child(rawCommentFallback(theme, raw));
    }
    Texts texts = Texts.CURRENT.get();
    Markdown.Options options =
        Markdown.options().textColor(theme.code().comment()).onLink(state.onLink);
    if (parsed.body() != null && !parsed.body().blocks().isEmpty()) {
      container.child(Markdown.fragment(parsed.body(), options));
    }
    List<Markdown.Section> sections = new ArrayList<>();
    if (parsed.deprecated() != null) {
      sections.add(new Markdown.Section(
          texts.deprecated(), List.of(new Markdown.Definition(null, parsed.deprecated()))));
    }
    if (!parsed.parameters().isEmpty()) {
      sections.add(new Markdown.Section(
          texts.parameters(),
          parsed.parameters().stream().map(CodeEditor::definition).toList()));
    }
    if (parsed.returns() != null && !parsed.returns().blocks().isEmpty()) {
      sections.add(new Markdown.Section(
          texts.returns(), List.of(new Markdown.Definition(null, parsed.returns()))));
    }
    if (!parsed.exceptions().isEmpty()) {
      sections.add(new Markdown.Section(
          texts.thrown(),
          parsed.exceptions().stream().map(CodeEditor::definition).toList()));
    }
    if (!parsed.see().isEmpty()) {
      sections.add(new Markdown.Section(
          texts.seeAlso(),
          parsed.see().stream().map(s -> new Markdown.Definition(null, s)).toList()));
    }
    if (!sections.isEmpty()) {
      container.child(Markdown.definitions(sections, options));
    }
    if (container.children().isEmpty()) {
      container.child(rawCommentFallback(theme, raw));
    }
    return container;
  }

  private static El rawCommentFallback(Theme theme, String raw) {
    Theme.TextStyle mono = theme.type().mono();
    return El.text(raw)
        .font(mono.font().get())
        .fontSize(mono.size())
        .color(theme.code().comment());
  }

  private static Markdown.Definition definition(DocComment.Entry entry) {
    String name = entry.name();
    String type = entry.type();
    String term = name.isEmpty()
        ? (type == null || type.isEmpty() ? null : type)
        : (type == null || type.isEmpty() ? name : name + ": " + type);
    return new Markdown.Definition(term, entry.description());
  }

  private static void toggleDocCommentAtCaret(
      App<?> app, State state, El editor, String text, int caret) {
    if (state.language == null) {
      return;
    }
    int line = lineOf(text, caret);
    state.ensureDocRanges(text, line + 1);
    DocRange target = state.docContainingLine(line);
    if (target == null) {
      // Caret cannot enter a rendered block: check the rendered block immediately above this line,
      // or immediately below if this is the last visible line before a trailing rendered block.
      for (DocRange r : state.docRanges) {
        if (state.isDocRendered(r) && r.lastLine() + 1 == line) {
          target = r;
          break;
        }
      }
      if (target == null) {
        for (DocRange r : state.docRanges) {
          if (state.isDocRendered(r) && r.firstLine() == line + 1) {
            target = r;
            break;
          }
        }
      }
    }
    if (target != null) {
      toggleDoc(app, state, editor, target, true);
    }
  }

  private static void toggleDoc(
      App<?> app, State state, El editor, DocRange doc, boolean moveCaretOnReveal) {
    boolean nowRendered = state.flipDoc(doc);
    String text = editor.text().string();
    if (nowRendered) {
      int caretLine = lineOf(text, Math.min(state.caret, text.length()));
      int anchorLine = lineOf(text, Math.min(state.anchor, text.length()));
      boolean inside = (caretLine >= doc.firstLine() && caretLine <= doc.lastLine())
          || (anchorLine >= doc.firstLine() && anchorLine <= doc.lastLine());
      if (inside) {
        int at = safePositionOutside(text, state, doc);
        if (at >= 0) {
          selectCaret(app, state, editor, at);
        }
      }
    } else if (moveCaretOnReveal) {
      selectCaret(app, state, editor, doc.start());
    }
  }

  private static void selectCaret(App<?> app, State state, El editor, int at) {
    if (app != null) {
      app.select(editor, at, at);
      state.caret = at;
      state.anchor = at;
      state.caretPlaced = true;
    } else {
      state.select(at, at);
    }
  }

  /**
   * First caret position outside {@code doc} (and any other rendered doc comment): the start of the
   * first visible line after {@code doc}, else the end of the last visible line before it, or -1 if
   * no line is visible.
   */
  private static int safePositionOutside(String text, State state, DocRange doc) {
    int total = lineCount(text);
    for (int line = doc.lastLine() + 1; line < total; line++) {
      DocRange covering = state.docContainingLine(line);
      if (covering == null || !state.isDocRendered(covering)) {
        return lineStart(text, line);
      }
    }
    for (int line = doc.firstLine() - 1; line >= 0; line--) {
      DocRange covering = state.docContainingLine(line);
      if (covering == null || !state.isDocRendered(covering)) {
        return lineEnd(text, line);
      }
    }
    return -1;
  }

  /** One standalone doc comment eligible to render, in the normalized text of the last build. */
  record DocRange(int start, int end, int firstLine, int lastLine) {}

  /** One per-comment override of {@link State#readerMode}, tracked by character offsets. */
  record DocToggle(int start, int end, boolean edited) {}

  /**
   * The doc comments to check: those {@code scanned} found that end before {@code boundary}, where
   * the last line scanned starts and a comment may go on, and then those of {@code before}, moved
   * to the current string, that end after it.
   */
  static List<Comments.Comment> candidates(Comments scanned, List<DocRange> before, int boundary) {
    List<Comments.Comment> out = new ArrayList<>();
    int last = 0;
    for (Comments.Comment c : scanned.comments()) {
      if (c.end() < boundary) {
        if (c.doc()) {
          out.add(c);
        }
        last = c.end();
      }
    }
    for (DocRange d : before) {
      if (d.end() >= boundary && d.start() >= last) {
        out.add(new Comments.Comment(d.start(), d.end(), true));
      }
    }
    return out;
  }

  /** The doc ranges moved across {@code edits}; a range the edits touch goes. */
  static List<DocRange> moveDocs(List<DocRange> docs, TextEdits edits) {
    List<DocRange> out = new ArrayList<>(docs.size());
    for (DocRange d : docs) {
      int at = edits.mapRange(d.start(), d.end());
      if (at >= 0) { // its lines are counted again
        out.add(new DocRange(at, at + d.end() - d.start(), -1, -1));
      }
    }
    return out;
  }

  /**
   * The doc comments of {@code all} that render: those that share neither their first nor their
   * last line with code or another comment and have more than delimiters.
   */
  static List<DocRange> eligibleDocs(String text, List<Comments.Comment> all) {
    if (all.isEmpty()) {
      return List.of();
    }
    List<DocRange> out = new ArrayList<>();
    int cursor = 0;
    int line = 0;
    for (Comments.Comment c : all) {
      while (cursor < c.start()) {
        if (text.charAt(cursor++) == '\n') {
          line++;
        }
      }
      int firstLine = line;
      while (cursor < c.end()) {
        if (text.charAt(cursor++) == '\n') {
          line++;
        }
      }
      int lastLine = line;
      int firstStart = text.lastIndexOf('\n', c.start() - 1) + 1;
      if (!isHorizontalSpace(text, firstStart, c.start())) {
        continue;
      }
      int nextFeed = text.indexOf('\n', c.end());
      int lastEnd = nextFeed < 0 ? text.length() : nextFeed;
      if (!isHorizontalSpace(text, c.end(), lastEnd)) {
        continue;
      }
      if (!hasDocContent(text, c.start(), c.end())) {
        continue;
      }
      out.add(new DocRange(c.start(), c.end(), firstLine, lastLine));
    }
    return out;
  }

  /** Columns of the spaces and tabs in {@code text[from, to)}, with stops every {@code tabSize}. */
  private static int indentColumns(String text, int from, int to, int tabSize) {
    int columns = 0;
    for (int i = from; i < to; i++) {
      columns = text.charAt(i) == '\t' ? (columns / tabSize + 1) * tabSize : columns + 1;
    }
    return columns;
  }

  private static boolean isHorizontalSpace(String text, int from, int to) {
    for (int i = from; i < to; i++) {
      char c = text.charAt(i);
      if (c != ' ' && c != '\t') {
        return false;
      }
    }
    return true;
  }

  /** Whether the doc comment contains any character besides its delimiters, stars and whitespace. */
  private static boolean hasDocContent(String text, int start, int end) {
    if (text.startsWith("///", start)) {
      int pos = start;
      while (pos < end) {
        int feed = text.indexOf('\n', pos);
        int lineEnd = feed < 0 || feed > end ? end : feed;
        int i = pos;
        while (i < lineEnd && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) {
          i++;
        }
        if (i + 3 <= lineEnd && text.startsWith("///", i)) {
          i += 3;
        }
        while (i < lineEnd) {
          if (!Character.isWhitespace(text.charAt(i))) {
            return true;
          }
          i++;
        }
        pos = feed < 0 ? end : feed + 1;
      }
      return false;
    }
    if (text.startsWith("/**", start)) {
      int from = start + 3;
      int to = end >= from + 2 && text.charAt(end - 2) == '*' && text.charAt(end - 1) == '/'
          ? end - 2
          : end;
      int pos = from;
      while (pos < to) {
        int feed = text.indexOf('\n', pos);
        int lineEnd = feed < 0 || feed > to ? to : feed;
        int i = pos;
        while (i < lineEnd && Character.isWhitespace(text.charAt(i))) {
          i++;
        }
        while (i < lineEnd && text.charAt(i) == '*') {
          i++;
        }
        while (i < lineEnd) {
          if (!Character.isWhitespace(text.charAt(i))) {
            return true;
          }
          i++;
        }
        pos = feed < 0 ? to : feed + 1;
      }
      return false;
    }
    return end > start;
  }

  private static List<DocToggle> sortedDocToggles(List<DocToggle> toggles) {
    Map<Integer, DocToggle> byStart = new HashMap<>();
    for (DocToggle t : toggles) {
      byStart.merge(t.start(), t, (a, b) -> a.end() >= b.end() ? a : b);
    }
    List<DocToggle> out = new ArrayList<>(byStart.values());
    out.sort(Comparator.comparingInt(DocToggle::start));
    return out;
  }

  /**
   * Moves the toggles across {@code edits}. With {@code keepEdited}, a toggle whose comment the
   * edits touch keeps the span between its moved ends, marked edited, so the comment edited there
   * stays raw; otherwise it goes.
   */
  static List<DocToggle> shiftDocToggles(
      TextEdits edits, List<DocToggle> toggles, boolean keepEdited) {
    List<DocToggle> out = new ArrayList<>(toggles.size());
    for (DocToggle t : toggles) {
      int at = edits.mapRange(t.start(), t.end());
      if (at >= 0) {
        out.add(new DocToggle(at, at + t.end() - t.start(), t.edited()));
      } else if (keepEdited) {
        int start = edits.mapPoint(t.start());
        int end = edits.mapPoint(t.end());
        if (start >= 0 && end > start) {
          out.add(new DocToggle(start, end, true));
        }
      }
    }
    return out;
  }

  /** Whether a doc comment starting by {@code through} reaches the scan's boundary and may go on. */
  private static boolean reachesBoundary(Comments scanned, int through) {
    List<Comments.Comment> list = scanned.comments();
    for (int i = list.size() - 1; i >= 0; i--) {
      Comments.Comment c = list.get(i);
      if (c.end() < scanned.boundary()) {
        return false;
      }
      if (c.doc() && c.start() <= through) {
        return true;
      }
    }
    return false;
  }

  /**
   * Keeps the toggles of comments in {@code found}; an edited one takes each comment it overlaps
   * and keeps its unscanned tail past {@code boundary} so comments found later stay raw too.
   * Toggles that reach {@code boundary}, where the scan has not been yet, stay as they are.
   */
  static List<DocToggle> reconcileDocToggles(
      List<DocToggle> toggles, List<DocRange> found, int boundary) {
    if (toggles.isEmpty()) {
      return toggles;
    }
    Map<Integer, DocRange> byStart = HashMap.newHashMap(found.size());
    for (DocRange r : found) {
      byStart.put(r.start(), r);
    }
    List<DocToggle> out = new ArrayList<>(toggles.size());
    for (DocToggle t : toggles) {
      DocRange exact = byStart.get(t.start());
      boolean bound = false;
      if (exact != null && exact.end() == t.end()) {
        out.add(new DocToggle(exact.start(), exact.end(), false));
        bound = true;
      } else if (t.edited()) {
        int rest = Math.max(t.start(), boundary);
        for (DocRange r : found) {
          if (r.start() < t.end() && t.start() < r.end()) {
            out.add(new DocToggle(r.start(), r.end(), false));
            bound = true;
            if (r.start() <= rest) {
              rest = Math.max(rest, r.end());
            }
          }
        }
        if (bound && rest < t.end()) {
          out.add(new DocToggle(rest, t.end(), true));
        }
      }
      if (!bound && t.end() >= boundary) {
        out.add(t);
      }
    }
    return sortedDocToggles(out);
  }

  static int lineCount(String text) {
    int lines = 1;
    for (int i = 0; i < text.length(); i++) {
      if (text.charAt(i) == '\n') {
        lines++;
      }
    }
    return lines;
  }

  static int lineStart(String text, int targetLine) {
    if (targetLine <= 0) {
      return 0;
    }
    int line = 0;
    for (int i = 0; i < text.length(); i++) {
      if (text.charAt(i) == '\n') {
        line++;
        if (line == targetLine) {
          return i + 1;
        }
      }
    }
    return text.length();
  }

  static int lineOf(String text, int index) {
    int line = 0;
    int limit = Math.min(index, text.length());
    for (int i = 0; i < limit; i++) {
      if (text.charAt(i) == '\n') {
        line++;
      }
    }
    return line;
  }

  static int lineEnd(String text, int targetLine) {
    int line = 0;
    for (int i = 0; i < text.length(); i++) {
      if (text.charAt(i) == '\n') {
        if (line == targetLine) {
          return i;
        }
        line++;
      }
    }
    return text.length();
  }

  /** Attaches the open quick-documentation popover overlay and manages its leave grace timer. */
  private static void attachDocumentation(
      App<?> app, Theme theme, State state, El editor, String value) {
    if (state.doc != null && !value.equals(state.docValue)) {
      state.closeDocumentation();
    }
    if (state.doc != null && state.caret != state.docCaret) {
      state.closeDocumentation();
    }
    if (state.doc != null && state.docHover) {
      boolean outside =
          !state.overDoc && (state.hoverPos < state.docFrom || state.hoverPos >= state.docTo);
      if (!outside) {
        state.docLeftAt = Double.NaN;
      } else if (app == null) {
        state.closeDocumentation();
      } else if (Double.isNaN(state.docLeftAt)) {
        // A grace period, so a pointer crossing the popover's rounded corner reaches it. Reuses
        // submenuDelay, the same hover intent as a submenu that stays while the pointer heads in.
        double grace = theme.motion().submenuDelay();
        double leftAt = app.time();
        state.docLeftAt = leftAt;
        Runnable close = () -> {
          if (state.docLeftAt == leftAt) { // still away since this leave
            state.closeDocumentation();
          }
        };
        // A frame later: a move of the frame the grace ends in reaches its hover handlers only at
        // that frame's end.
        app.after(grace, () -> app.after(0, close));
      }
    }
    if (state.doc == null) {
      return;
    }
    editor.overlay(documentationPanel(state));
  }

  private static void hoverDocumentation(
      App<?> app, State state, El editor, String value, String extra, int pos) {
    if (state.doc != null && !state.docHover) {
      return; // Control+Q's popover stays until the caret moves
    }
    String text = editor.text().string();
    if (pos < 0 || pos >= text.length() || !CodeWords.isWordChar(text.codePointAt(pos), extra)) {
      return;
    }
    int from = CodeWords.start(text, pos, extra);
    int to = CodeWords.end(text, pos, extra);
    if (state.doc != null && state.docHover && state.docFrom == from && state.docTo == to) {
      state.hoverPos = pos;
      return;
    }
    if (state.documentationBackground != null) {
      if (app == null) {
        return;
      }
      if (state.docWork != null
          && (!state.docWorkHover // Control+Q goes first
              || state.docWorkOffset == pos && text.equals(state.docWorkText))) {
        return;
      }
      state.cancelDocWork();
      String snapshotValue = value;
      String snapshotText = text;
      IntFunction<MarkdownDocument> provider = state.documentation;
      state.docWorkOffset = pos;
      state.docWorkText = snapshotText;
      state.docWorkHover = true;
      state.docWork = app.background(
          state.documentationBackground,
          () -> provider.apply(pos),
          doc -> {
            state.clearDocWorkFields();
            if (doc == null
                || (state.doc != null && !state.docHover)
                || !Objects.equals(snapshotValue, state.value)
                || !Objects.equals(snapshotText, state.builtText)
                || state.hoverPos < from
                || state.hoverPos >= to) {
              return;
            }
            state.doc = doc;
            state.docValue = snapshotValue;
            state.docFrom = from;
            state.docTo = to;
            state.docCaret = state.caret;
            state.docHover = true;
            state.overDoc = false;
            state.docLeftAt = Double.NaN;
          },
          error -> state.clearDocWorkFields());
      return;
    }
    MarkdownDocument doc = state.documentation.apply(pos);
    if (doc == null) {
      return;
    }
    state.doc = doc;
    state.docValue = value;
    state.docFrom = from;
    state.docTo = to;
    state.docCaret = state.caret;
    state.docHover = true;
    state.hoverPos = pos;
    state.overDoc = false;
    state.docLeftAt = Double.NaN;
  }

  /**
   * Wires the single {@link El#onTextHoverFor} and {@link El#onTextPointerMove} handlers shared by
   * hover documentation and Control+hover navigation, plus Control+click navigation via {@link
   * El#onPointerDown}.
   */
  private static void attachPointerNavigation(
      App<?> app, Theme theme, State state, El editor, String value, String extra) {
    if (state.documentation != null
        || (state.declaration != null && state.declarationBackground != null)) {
      editor.onTextHoverFor(theme.motion().tooltipDelay(), (pos, mods) -> {
        state.hoverPos = pos;
        state.hoverMods = mods;
        state.hoverRestedPos = pos;
        if (state.documentation != null) {
          hoverDocumentation(app, state, editor, value, extra, pos);
        }
        if (state.declaration != null
            && state.declarationBackground != null
            && mods == Key.CONTROL) {
          requestNavigationHover(app, state, editor, value, extra, pos);
        }
      });
    }
    if ((state.doc != null && state.docHover)
        || (state.docWork != null && state.docWorkHover)
        || state.declaration != null) {
      editor.onTextPointerMove((pos, mods) -> {
        if (pos != state.hoverPos) {
          state.hoverRestedPos = -1;
        }
        state.hoverPos = pos;
        state.hoverMods = mods;
        if (state.doc != null && state.docHover && pos >= state.docFrom && pos < state.docTo) {
          state.docLeftAt = Double.NaN;
        }
        if (state.declaration != null) {
          if (state.declarationBackground == null) {
            updateNavigationHover(state, editor, value, extra, pos, mods);
          } else {
            updateBackgroundNavigationMove(app, state, editor, value, extra, pos, mods);
          }
        }
      });
    }
    if (state.docWork != null) {
      // Any press, also on the scrollbar or another control, moves on from the word asked about.
      editor.onAnyPointerDown(() -> {
        if (!state.overDoc) { // a press in the open popover stays with it
          state.cancelDocWork();
        }
      });
    }
    if (state.declaration != null) {
      editor.onPointerDown((clicks, mods, x, y) -> {
        if (clicks != 1 || mods != Key.CONTROL || state.declaration == null) {
          return;
        }
        // The word under the press, not the last hover's: the press can come before its move.
        int pos =
            editor.textPositionAt((float) (x - editor.scrollX()), (float) (y - editor.scrollY()));
        state.clearNavigation(); // asks the app's resolver now, not the hover's cached answer
        if (state.declarationBackground != null) {
          if (app == null || pos < 0) {
            return;
          }
          String text = editor.text().string();
          if (pos >= text.length() || !CodeWords.isWordChar(text.codePointAt(pos), extra)) {
            return;
          }
          // The press places the caret as any press does; a drag or a later move drops the jump.
          state.clickPending = true;
          requestGoToDeclaration(
              app,
              state,
              value,
              text,
              pos,
              () -> !state.clickPending
                  && state.caret == state.clickCaret
                  && state.anchor == state.clickAnchor);
          return;
        }
        updateNavigationHover(state, editor, value, extra, pos, mods);
        if (state.navTarget != null) {
          goTo(app, state, editor, state.navTarget);
        }
      });
    }
  }

  private static void updateNavigationHover(
      State state, El editor, String value, String extra, int pos, int mods) {
    if (mods != Key.CONTROL || pos < 0) {
      state.clearNavigation();
      return;
    }
    String text = editor.text().string();
    if (pos >= text.length() || !CodeWords.isWordChar(text.codePointAt(pos), extra)) {
      state.clearNavigation();
      return;
    }
    int from = CodeWords.start(text, pos, extra);
    int to = CodeWords.end(text, pos, extra);
    if (value.equals(state.navValue) && from == state.navFrom && to == state.navTo) {
      return;
    }
    state.navValue = value;
    state.navFrom = from;
    state.navTo = to;
    state.navTarget = state.declaration.apply(pos);
  }

  private static void updateBackgroundNavigationMove(
      App<?> app, State state, El editor, String value, String extra, int pos, int mods) {
    if (mods != Key.CONTROL || pos < 0) {
      state.clearNavigation();
      if (state.declWork != null && state.declWorkHover) {
        state.cancelDeclWork();
      }
      return;
    }
    String text = editor.text().string();
    if (pos >= text.length() || !CodeWords.isWordChar(text.codePointAt(pos), extra)) {
      state.clearNavigation();
      if (state.declWork != null && state.declWorkHover) {
        state.cancelDeclWork();
      }
      return;
    }
    int from = CodeWords.start(text, pos, extra);
    int to = CodeWords.end(text, pos, extra);
    if (value.equals(state.navValue) && from == state.navFrom && to == state.navTo) {
      return;
    }
    state.clearNavigation();
    if (state.declWork != null
        && state.declWorkHover
        && (state.declWorkFrom != from
            || state.declWorkTo != to
            || !text.equals(state.declWorkText))) {
      state.cancelDeclWork();
    }
    if (pos == state.hoverRestedPos) {
      requestNavigationHover(app, state, editor, value, extra, pos);
    }
  }

  private static void requestNavigationHover(
      App<?> app, State state, El editor, String value, String extra, int pos) {
    if (app == null || pos < 0) {
      return;
    }
    String text = editor.text().string();
    if (pos >= text.length() || !CodeWords.isWordChar(text.codePointAt(pos), extra)) {
      return;
    }
    int from = CodeWords.start(text, pos, extra);
    int to = CodeWords.end(text, pos, extra);
    if (value.equals(state.navValue) && from == state.navFrom && to == state.navTo) {
      return;
    }
    if (state.declWork != null
        && (!state.declWorkHover // Control+B or Control+click goes first
            || state.declWorkOffset == pos && text.equals(state.declWorkText))) {
      return;
    }
    state.cancelDeclWork();
    String snapshotValue = value;
    String snapshotText = text;
    IntFunction<Location> provider = state.declaration;
    state.declWorkOffset = pos;
    state.declWorkFrom = from;
    state.declWorkTo = to;
    state.declWorkText = snapshotText;
    state.declWorkHover = true;
    state.declWork = app.background(
        state.declarationBackground,
        () -> provider.apply(pos),
        target -> {
          state.clearDeclWorkFields();
          if (!Objects.equals(snapshotValue, state.value)
              || !Objects.equals(snapshotText, state.builtText)
              || state.hoverMods != Key.CONTROL
              || state.hoverPos < from
              || state.hoverPos >= to) {
            return;
          }
          state.navValue = snapshotValue;
          state.navFrom = from;
          state.navTo = to;
          state.navTarget = target;
        },
        error -> state.clearDeclWorkFields());
  }

  private static El documentationPanel(State state) {
    El panel = Markdown.documentation(state.doc)
        .keepFocus()
        .onPressOutside(state::closeDocumentation)
        .onKey(k -> {
          if (k.name().equals("Escape") && k.modifiers() == 0) {
            state.closeDocumentation();
            return true;
          }
          return false;
        })
        .side(Side.BOTTOM, Style.Align.START, 0); // no gap the pointer would cross off the word
    if (state.docHover) {
      panel.onHover(over -> {
        state.overDoc = over;
        if (state.overDoc) {
          state.docLeftAt = Double.NaN;
        }
      });
    }
    return state.docFrom < state.docTo
        ? panel.atRange(state.docFrom, state.docTo)
        : panel.atCaret();
  }

  private static void showDocumentationAtCaret(
      App<?> app, State state, El editor, String text, int caret) {
    if (state.documentation == null) {
      return;
    }
    String extra = editor.text().wordCharacters();
    int from = CodeWords.start(text, caret, extra);
    int to = CodeWords.end(text, caret, extra);
    int query = symbolOffset(text, caret, extra);
    if (state.documentationBackground != null) {
      if (app == null) {
        return;
      }
      if (state.docWork != null
          && !state.docWorkHover
          && state.docWorkOffset == query
          && text.equals(state.docWorkText)) {
        return;
      }
      state.cancelDocWork();
      String snapshotValue = state.value;
      String snapshotText = text;
      int snapshotCaret = state.caret;
      IntFunction<MarkdownDocument> provider = state.documentation;
      state.docWorkOffset = query;
      state.docWorkText = snapshotText;
      state.docWorkHover = false;
      state.docWork = app.background(
          state.documentationBackground,
          () -> provider.apply(query),
          doc -> {
            state.clearDocWorkFields();
            if (!Objects.equals(snapshotValue, state.value)
                || !Objects.equals(snapshotText, state.builtText)
                || !sameWord(snapshotText, state.caret, from, to, snapshotCaret, extra)) {
              return;
            }
            if (doc == null) {
              state.closeDocumentation();
              return;
            }
            state.doc = doc;
            state.docValue = snapshotValue;
            state.docFrom = from;
            state.docTo = to;
            state.docCaret = state.caret;
            state.docHover = false;
            state.overDoc = false;
            state.docLeftAt = Double.NaN;
          },
          error -> state.clearDocWorkFields());
      return;
    }
    MarkdownDocument doc = state.documentation.apply(query);
    if (doc == null) {
      state.closeDocumentation();
      return;
    }
    state.doc = doc;
    state.docValue = state.value;
    state.docFrom = from;
    state.docTo = to;
    state.docCaret = state.caret;
    state.docHover = false;
    state.overDoc = false;
    state.docLeftAt = Double.NaN;
  }

  private static boolean sameWord(
      String text, int caretNow, int from, int to, int caretBefore, String extra) {
    if (from < to) {
      int clamped = Math.clamp(caretNow, 0, text.length());
      return CodeWords.start(text, clamped, extra) == from
          && CodeWords.end(text, clamped, extra) == to;
    }
    return caretNow == caretBefore;
  }

  /** Whether {@code tree}, such as the last frame's, holds {@code element}, not leaving it. */
  private static boolean shown(El tree, El element) {
    if (tree == null || element == null || tree.isExiting()) {
      return false;
    }
    if (tree == element) {
      return true;
    }
    for (El child : tree.children()) {
      if (shown(child, element)) {
        return true;
      }
    }
    for (El overlay : tree.overlays()) {
      if (shown(overlay, element)) {
        return true;
      }
    }
    return false;
  }

  /** Offset inside the word at {@code caret} (for end-of-word carets), or {@code caret}. */
  private static int symbolOffset(String text, int caret, String extra) {
    int from = CodeWords.start(text, caret, extra);
    int to = CodeWords.end(text, caret, extra);
    return from < to ? (caret < to ? caret : from) : caret;
  }

  /**
   * Moves the caret to {@code location}, revealing it through folds, or hands a location in
   * another document to {@link State#onOpen}.
   */
  private static void goTo(App<?> app, State state, El editor, Location location) {
    if (location == null) {
      return;
    }
    if (location.document() != null) {
      if (state.onOpen != null) {
        state.onOpen.accept(location);
      }
      return;
    }
    goTo(app, state, editor, location.from());
  }

  /** Moves the caret to {@code at} in this editor and reveals it through folds and scrolling. */
  static void goTo(App<?> app, State state, El editor, int at) {
    int clamped = Math.clamp(at, 0, editor.text().string().length());
    if (app != null) {
      app.select(editor, clamped, clamped);
      state.caret = clamped;
      state.anchor = clamped;
      state.caretPlaced = true;
    } else {
      state.select(clamped, clamped);
    }
  }

  private static void goToDeclaration(App<?> app, State state, El editor, String text, int caret) {
    if (state.declaration == null) {
      return;
    }
    int query = symbolOffset(text, caret, editor.text().wordCharacters());
    if (state.declarationBackground != null) {
      int caretBefore = state.caret;
      int anchorBefore = state.anchor;
      requestGoToDeclaration(
          app,
          state,
          state.value,
          text,
          query,
          () -> state.caret == caretBefore && state.anchor == anchorBefore);
      return;
    }
    goTo(app, state, editor, state.declaration.apply(query));
  }

  private static void requestGoToDeclaration(
      App<?> app, State state, String value, String text, int query, BooleanSupplier stays) {
    if (app == null) {
      return;
    }
    state.cancelDeclWork();
    String snapshotValue = value;
    String snapshotText = text;
    IntFunction<Location> provider = state.declaration;
    state.declWorkOffset = query;
    state.declWorkText = snapshotText;
    state.declWorkHover = false;
    state.declWork = app.background(
        state.declarationBackground,
        () -> provider.apply(query),
        target -> {
          state.clearDeclWorkFields();
          if (target == null
              || !shown(app.tree(), state.editor) // closed while the work ran
              || !Objects.equals(snapshotValue, state.value)
              || !Objects.equals(snapshotText, state.builtText)
              || !stays.getAsBoolean()) {
            return;
          }
          goTo(app, state, state.editor, target);
        },
        error -> state.clearDeclWorkFields());
  }

  private static void findUsages(App<?> app, State state, El editor, String text, int caret) {
    if (state.usages == null) {
      return;
    }
    int query = symbolOffset(text, caret, editor.text().wordCharacters());
    if (state.usagesBackground != null) {
      if (app == null) {
        return;
      }
      if (state.usagesWork != null
          && state.usagesWorkMenu
          && state.usagesWorkOffset == query
          && text.equals(state.usagesWorkText)) {
        if (!state.usagesMenu.isOpen()) {
          state.usagesLoading = true;
          state.usagesMenu.openByKey();
        }
        return;
      }
      state.cancelUsagesWork();
      String snapshotValue = state.value;
      String snapshotText = text;
      IntFunction<List<Location>> provider = state.usages;
      state.usagesFound = List.of();
      state.usageLabels = List.of();
      state.usagesValue = snapshotValue;
      state.usagesWorkOffset = query;
      state.usagesWorkText = snapshotText;
      state.usagesWorkMenu = true;
      state.usagesLoading = true;
      state.usagesMenu.openByKey();
      state.usagesWork = app.background(
          state.usagesBackground,
          () -> provider.apply(query),
          found -> {
            state.clearUsagesWorkFields();
            if (!state.usagesMenu.isOpen()
                || !Objects.equals(snapshotValue, state.value)
                || !Objects.equals(snapshotText, state.builtText)
                || found == null
                || found.isEmpty()) {
              state.closeUsagesMenu();
              return;
            }
            state.usagesFound = List.copyOf(found);
            state.usageLabels =
                state.usagesFound.stream().map(l -> usageLabel(snapshotText, l)).toList();
            state.usagesValue = snapshotValue;
            state.usagesMenu.openByKey();
          },
          error -> {
            state.clearUsagesWorkFields();
            state.closeUsagesMenu();
          });
      return;
    }
    List<Location> found = state.usages.apply(query);
    if (found == null || found.isEmpty()) {
      state.closeUsagesMenu();
      return;
    }
    state.usagesFound = List.copyOf(found);
    state.usageLabels = state.usagesFound.stream().map(l -> usageLabel(text, l)).toList();
    state.usagesValue = state.value;
    state.usagesMenu.openByKey();
  }

  private static void highlightUsages(App<?> app, State state, El editor, String text, int caret) {
    if (state.usages == null) {
      return;
    }
    int query = symbolOffset(text, caret, editor.text().wordCharacters());
    if (state.usagesBackground != null) {
      if (app == null) {
        return;
      }
      if (state.usagesWork != null
          && !state.usagesWorkMenu
          && state.usagesWorkOffset == query
          && text.equals(state.usagesWorkText)) {
        return;
      }
      if (state.usagesLoading) {
        state.closeUsagesMenu();
      }
      state.cancelUsagesWork();
      String snapshotValue = state.value;
      String snapshotText = text;
      IntFunction<List<Location>> provider = state.usages;
      state.usagesWorkOffset = query;
      state.usagesWorkText = snapshotText;
      state.usagesWorkMenu = false;
      state.usagesWork = app.background(
          state.usagesBackground,
          () -> provider.apply(query),
          found -> {
            state.clearUsagesWorkFields();
            if (!Objects.equals(snapshotValue, state.value)
                || !Objects.equals(snapshotText, state.builtText)) {
              return;
            }
            applyUsageHighlights(state, snapshotText, found);
          },
          error -> state.clearUsagesWorkFields());
      return;
    }
    applyUsageHighlights(state, text, state.usages.apply(query));
  }

  private static void applyUsageHighlights(State state, String text, List<Location> found) {
    List<Highlight> highlights = new ArrayList<>();
    for (Location loc : found == null ? List.<Location>of() : found) {
      if (loc.document() == null) {
        highlights.add(new Highlight(loc.from(), loc.to()));
      }
    }
    state.clearUsages();
    if (!highlights.isEmpty()) {
      state.markup(USAGES_LAYER, text, highlights);
      state.usagesShown = state.layers.get(USAGES_LAYER);
    }
  }

  private static String usageLabel(String text, Location location) {
    if (location.label() != null) {
      return location.label();
    }
    if (location.document() != null) {
      return location.document();
    }
    int at = Math.min(location.from(), text.length());
    int line = lineOf(text, at) + 1;
    int start = at == 0 ? 0 : text.lastIndexOf('\n', at - 1) + 1;
    int end = text.indexOf('\n', at);
    if (end < 0) {
      end = text.length();
    }
    String snippet = text.substring(start, end).strip();
    return snippet.isEmpty() ? String.valueOf(line) : line + ": " + snippet;
  }
}
