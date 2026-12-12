package com.rethinkj.ui;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

/**
 * The editing state of one {@link El#editable} element, which {@link App} keeps by the element's
 * identity across rebuilds, as it keeps scroll offsets: the caret and the anchor of the selection,
 * the horizontal scroll, the undo history and the composition of an input method in progress, and
 * for a {@link El#multiline multi-line} field where its lines start ({@link Lines}).
 *
 * <p>The string belongs to the app. An edit computes the new string and hands it to the element's
 * handler; the next tree the view builds shows what the app made of it. {@link #attach} compares
 * that with what the edit proposed: the same, and the caret is where the edit put it; the string
 * from before the edit, and the edit is undone, caret and history included; something else, and
 * the caret keeps its distance from the end of the text after it, or from the start of the text
 * before it, whichever is unchanged.
 *
 * <p>Positions are indexes into the Java string. The caret only stops at grapheme boundaries
 * ({@link BreakIterator#getCharacterInstance}), so it never splits a surrogate pair, a letter from
 * its combining mark or an emoji sequence, and Backspace removes a whole grapheme. Words come from
 * {@link BreakIterator#getWordInstance}: a segment with a letter or a digit is a word; in a field of
 * {@link El#codeWords}, a run of letters, digits and {@code _} is, and of the characters the
 * highlighter's language adds ({@link Highlighter#wordCharacters}). The JDK's
 * grapheme iterator reads its whole text when it is set, so a multi-line field asks it about the
 * line of a position alone, which a line feed bounds on both sides.
 *
 * <p>A single-line field turns line breaks into spaces, and Home and End go to the ends of the
 * text. A multi-line field keeps them as line feeds, turning a carriage return with its line feed,
 * a carriage return alone and the separators U+2028 and U+2029 into one ({@link #multiLine}), in
 * typed and pasted text and in the app's string, which the field shows and edits so: the first
 * edit hands the app the string with line feeds only.
 *
 * <p>The history holds edits, not states: where an edit replaced what by what, with the caret and
 * the anchor before and after, so that the steps of a long text do not each hold a copy of it.
 * Typing and deleting in a run grow one step; undo and redo replace back.
 *
 * <p>A {@link El#masked masked} field edits its real string as any other, but copies and cuts
 * nothing, and takes its whole string as one word, so that the keys and presses that go by words
 * do not show where its words are; one that is {@link El#revealed revealed} copies, cuts and goes
 * by words as an ordinary field, since its user reads the string anyway. The string, the steps of
 * the undo history and the composition stay in memory as they are, as the app's state does:
 * masking hides the string from the screen, the clipboard, the tree dump and the fonts, not from
 * the process.
 */
final class Editor {

  /** The most steps that undo goes back. */
  static final int HISTORY = 100;

  /** How far the caret stays from the edges when the text scrolls, in logical pixels. */
  static final float MARGIN = 4;

  /**
   * Whether Ctrl+Right and Ctrl+Delete go to the end of a word, as on Linux, rather than to the
   * start of the next one, as on Windows.
   */
  static final boolean WORD_ENDS = !System.getProperty("os.name", "").startsWith("Windows");

  /** Edits that coalesce into one step of the history while they follow each other. */
  enum Run {
    TYPING,
    DELETING
  }

  private final TextDocument doc;
  private El el; // in the current tree, for its handler and settings
  private String text;
  private long revision; // the revision of doc this view's text, caret and lines match; -1 when new
  private int caret;
  private int anchor;
  // The caret's stop among inline hints at its offset ({@link El#hints}), for as long as it stays
  // at stopAt; the default stop anywhere else.
  private Text.HintStop caretStop = Text.HintStop.DEFAULT;
  private int stopAt = -1;
  private Lines lines; // of text, in a multi-line field; null otherwise
  private Lines.Budget highlightBudget;
  private String composition = "";
  private int compositionCursor;
  // What the pointer selects by while it is down: 1 graphemes, 2 words, 3 everything or, in a
  // multi-line field, lines, and 4 everything; and the range the press selected, which a drag by
  // words or lines keeps.
  private int unit = 1;
  private int pressFrom;
  private int pressTo;
  private float scroll; // in logical pixels
  // A multi-line field's scroll when it last left the tree, and whether it comes back to it now
  // (a FieldState keeps the editor across that).
  private double leftX;
  private double leftY;
  private boolean returning;
  // A multi-line field's row at the top of the view as last placed, kept when the line height
  // changes: the shown position it starts at, -1 for none, and how far the view is below its top,
  // in logical pixels, negative above it (a block, a covered top); whether the view was at the end,
  // and whether the caret was in view.
  private int topShown = -1;
  private double topPast;
  private float topLineHeight; // in logical pixels
  private boolean wasAtEnd;
  private boolean caretWasShown;
  private boolean changed;
  // A multi-line field: whether the caret has moved since it was last shown, which scrolls it into
  // view; the x Up and Down keep, in physical pixels, NaN until they move; whether Tab moves the
  // focus after Escape, or after Control+M until the next Control+M.
  private boolean reveal;
  // A multi-line field's scroll after a reveal that left lines in view waiting for highlighting,
  // NaN for none: while the view stays there, the caret stays in view as catch-up reshapes them,
  // below what covers the top if App.select asked for that reveal, and by the end it showed of a
  // selection taller than the room, null for one that fit.
  private double heldX = Double.NaN;
  private double heldY;
  private boolean heldAsked;
  private Boolean heldByLast;
  private boolean overflowed; // whether the last scrollToCaret met a selection taller than the room
  // App.select asked: a multi-line field scrolls the selection into view also without the focus.
  private boolean asked;
  // A shown position whose line the next frame keeps in the middle while it measures rows.
  private int centered = -1;
  // A selection placed by the app, find, undo or redo should ask to unfold if an end is hidden.
  private boolean unfoldPending;
  // Whether compose() asked the app to unfold a fold since App last checked.
  private boolean unfolded;
  // The caret and anchor the element's onSelect handler was told last; -1 before the first.
  private int toldCaret = -1;
  private int toldAnchor = -1;
  private float goal = Float.NaN;
  private static final List<String> MODIFIER_KEYS = List.of("Shift", "Control", "Alt", "Meta");
  private boolean escaped;
  private boolean tabMovesFocus;
  // The app's last string and what the field made of it, and the string with the composition.
  private String raw;
  private String normalized;
  private String shownFor;
  private String shownComposition;
  private int shownStart;
  private int shownEnd;
  private String shownText;
  private Lines shownLines;

  /**
   * A new editor with a document of its own and the caret at the end of the element's string, or
   * at its start in a multi-line field, whose text may be long.
   */
  Editor(El el) {
    this(el, null);
    doc.logged = false; // no FieldState to read the log
  }

  /**
   * A new editor backed by {@code document}, or a private one when {@code document} is null.
   */
  Editor(El el, TextDocument document) {
    this.el = el;
    boolean multi = el.text().multiline();
    this.text = multi ? normalized(el.text().value()) : el.text().value();
    this.caret = multi ? 0 : text.length();
    this.anchor = caret;
    this.lines = multi ? Lines.of(text) : null;
    if (document == null) {
      this.doc = new TextDocument();
      this.doc.initialize(this.text);
      this.revision = this.doc.revision;
    } else {
      this.doc = document;
      if (document.text == null) {
        document.initialize(this.text);
        this.revision = document.revision;
      } else {
        this.revision = -1;
      }
    }
  }

  // ---- The element

  /**
   * Takes the element of a new tree: its handler and settings, and its string, which is the app's
   * answer to the edits since the last tree. Then shows the composition in its text; a field that
   * no longer takes edits ends it, as losing the focus does.
   */
  void attach(El el) {
    this.el = el;
    if (!editable() && !composition.isEmpty()) {
      composition = "";
      changed = true;
    }
    Text t = el.text();
    if (!t.multiline()) {
      lines = null;
      answer(t.value());
      t.compose(composition.isEmpty() ? null : shown());
      return;
    }
    String value = t.value();
    answer(value.equals(doc.proposed) || value.equals(text) ? value : normalized(value));
    lines().folds(el.folds());
    lines().blocks(el.blocks());
    unhideCaret();
    t.edited(text, lines());
    showComposition();
  }

  /**
   * Moves a caret that a replaced range hides, and that no reveal is pending for, to where it is
   * drawn, so that typing goes where the user sees the caret.
   */
  private void unhideCaret() {
    if (caret != anchor || doc.answerPending() || unfoldPending || !lines.hasBlocks()) {
      return;
    }
    int line = lines.line(Math.clamp(caret, 0, text.length()));
    if (lines.isHidden(line) && !lines.isFoldHidden(line)) {
      caret = visibleBackward(caret);
      anchor = caret;
      changed = true;
    }
  }

  /** The app's string with line feeds only; the same object while the app's string is. */
  private String normalized(String value) {
    if (value != raw) {
      raw = value;
      normalized = multiLine(value);
    }
    return normalized;
  }

  private boolean multiline() {
    return el.text().multiline();
  }

  /** Shares the {@link App}'s per-frame highlighting budget with this editor's lines. */
  void highlightBudget(Lines.Budget budget) {
    highlightBudget = budget;
    if (lines != null) {
      lines.budget(budget);
    }
    if (shownLines != null) {
      shownLines.budget(budget);
    }
  }

  /** The lines of the text, made when a multi-line field first needs them. */
  private Lines lines() {
    if (lines == null) {
      lines = Lines.of(text);
      lines.budget(highlightBudget);
    }
    return lines;
  }

  /**
   * The lines of a multi-line field's text while {@code value}, a string the view gives, is that
   * text with line feeds only; null otherwise.
   */
  Lines linesOf(String value) {
    return lines != null && (value == text || normalized(value).equals(text)) ? lines : null;
  }

  /** For tests: the lines of a multi-line field's text, and how many the field shaped. */
  Lines lineIndex() {
    return lines;
  }

  /** Whether an edit waits for the app's answer, the string of the next tree. */
  boolean answerPending() {
    return doc.answerPending();
  }

  /** Whether an edit waits for the app's answer, or onSelect has yet to hear the selection. */
  boolean selectionPending() {
    return doc.answerPending() || untold();
  }

  /** Whether onSelect has yet to hear the selection, which {@link #tell} tells now. */
  boolean untold() {
    return !doc.answerPending() && (caret != toldCaret || anchor != toldAnchor);
  }

  /**
   * Takes the app's answer to the edits since the last answer: the string the view now gives the
   * element, as {@link #attach} describes. {@link App} builds the view again between two edits
   * that reach a field in the same frame, so that the second builds on what the app made of the
   * first. Whichever view of a shared {@link TextDocument} attaches first resolves the document's
   * pending proposal or external change, and every other view catches up from the document's
   * change log.
   */
  private void answer(String value) {
    doc.resolve(value);
    if (revision != doc.revision) {
      catchUp();
    } else if (!text.equals(doc.text)) {
      text = doc.text;
      caret = snap(caret);
      anchor = snap(anchor);
    }
  }

  /** Called by {@link TextDocument#resolve} when this editor's proposal was accepted as is. */
  void accepted(String value, long rev) {
    text = value;
    revision = rev;
    toldCaret = -1; // the handler hears the selection after every answer, also one it had
    unfoldPending = true;
    caret = snap(caret);
    anchor = snap(anchor);
  }

  /** Called by {@link TextDocument#resolve} when the app refused this editor's proposal. */
  void restored(String value, int oldCaret, int oldAnchor, long rev) {
    text = value;
    revision = rev;
    toldCaret = -1;
    unfoldPending = true;
    relined(value);
    caret = snap(oldCaret);
    anchor = snap(oldAnchor);
  }

  /** Called by {@link TextDocument#resolve} when the app changed this editor's proposal. */
  void changed(String value, int newCaret, int newAnchor, long rev) {
    text = value;
    revision = rev;
    toldCaret = -1;
    unfoldPending = true;
    relined(value);
    caret = snap(newCaret);
    anchor = snap(newAnchor);
  }

  /** Updates this view's text, caret, selection and lines to match {@code doc.revision}. */
  private void catchUp() {
    if (revision < 0) {
      text = doc.text;
      revision = doc.revision;
      caret = snap(caret);
      anchor = snap(anchor);
      return;
    }
    unfoldPending = true;
    List<TextDocument.Change> missed = doc.changesSince(revision); // behind, so empty if evicted
    if (!missed.isEmpty()) {
      boolean external = false;
      int editCount = 0;
      for (TextDocument.Change change : missed) {
        if (change.external()) {
          caret = change.externalRange().map(caret);
          anchor = change.externalRange().map(anchor);
          external = true;
        } else {
          for (TextEdit edit : change.edits()) {
            TextChange r =
                new TextChange(edit.from(), edit.to(), edit.from() + edit.text().length());
            caret = r.map(caret);
            anchor = r.map(anchor);
          }
          editCount += change.edits().size();
        }
      }
      text = doc.text;
      if (external) {
        relined(text);
      } else if (lines != null) {
        if (editCount <= 32) {
          for (TextDocument.Change change : missed) {
            for (TextEdit edit : change.edits()) {
              lines.edit(edit.from(), edit.to() - edit.from(), edit.text());
            }
          }
        } else {
          lines = Lines.of(text);
          lines.budget(highlightBudget);
        }
      }
    } else {
      TextChange change = TextChange.between(text, doc.text);
      caret = change.map(caret);
      anchor = change.map(anchor);
      text = doc.text;
      relined(text);
    }
    revision = doc.revision;
    caret = snap(caret);
    anchor = snap(anchor);
  }

  /** The lines are found again in a string that no edit led to. */
  private void relined(String value) {
    if (lines != null) {
      lines = Lines.of(value);
      lines.budget(highlightBudget);
      reveal = true;
    }
  }

  /** Whether the element takes edits: it has a handler and is not read-only. */
  boolean editable() {
    return el.onEdit() != null && !el.isReadOnly();
  }

  /** The string with the composition in place of the selection. */
  private String shown() {
    return text.substring(0, start()) + composition + text.substring(end());
  }

  /**
   * Shows the composition in a multi-line field's text, with the lines of the string it makes,
   * which are made again only when text, selection or composition change.
   */
  private void showComposition() {
    Text t = el.text();
    if (composition.isEmpty()) {
      shownFor = null;
      t.compose(null, null);
      return;
    }
    if (shownFor != text
        || shownComposition != composition
        || shownStart != start()
        || shownEnd != end()) {
      shownFor = text;
      shownComposition = composition;
      shownStart = start();
      shownEnd = end();
      shownText = shown();
      shownLines = lines().copy();
      shownLines.edit(start(), end() - start(), composition);
    }
    t.compose(shownText, shownLines);
  }

  /** The first and the last position of the selection; equal when nothing is selected. */
  int start() {
    return Math.min(caret, anchor);
  }

  int end() {
    return Math.max(caret, anchor);
  }

  int caret() {
    return caret;
  }

  int anchor() {
    return anchor;
  }

  String text() {
    return text;
  }

  TextDocument document() {
    return doc;
  }

  String composition() {
    return composition;
  }

  /** Whether a pending selection or undo/redo still needs to check for hidden folds to unfold. */
  boolean hasPendingUnfold() {
    return unfoldPending && !doc.answerPending();
  }

  /**
   * If a selection, find, undo or redo placed the caret or anchor on a hidden line, asks the
   * field's {@link El#folds unfold} handler to open those folds.
   *
   * @return whether any fold was asked to unfold
   */
  boolean unfoldPending() {
    if (!hasPendingUnfold()) {
      return false;
    }
    unfoldPending = false;
    if (!unfoldForSelection()) {
      return false;
    }
    reveal = true;
    asked = true;
    return true;
  }

  /** Whether compose() asked to unfold a fold since App last asked. */
  boolean takeUnfolded() {
    boolean was = unfolded;
    unfolded = false;
    return was;
  }

  private boolean unfoldLines(int firstLine, int lastLine) {
    if (lines == null) {
      return false;
    }
    boolean told = false;
    Consumer<El.Fold> unfold = el.onUnfold();
    if (unfold != null && lines.hasFolds()) {
      List<El.Fold> hit = lines.foldsHiding(firstLine, lastLine);
      for (El.Fold fold : hit) {
        unfold.accept(fold);
      }
      told |= !hit.isEmpty();
    }
    Consumer<El.Block> revealBlock = el.onReveal();
    if (revealBlock != null && lines.hasReplaceBlocks()) {
      List<El.Block> hit = lines.blocksReplacing(firstLine, lastLine);
      for (El.Block block : hit) {
        revealBlock.accept(block);
      }
      told |= !hit.isEmpty();
    }
    return told;
  }

  private boolean unfoldForSelection() {
    if (lines == null) {
      return false;
    }
    int caretLine = lines.line(Math.clamp(caret, 0, text.length()));
    int anchorLine = lines.line(Math.clamp(anchor, 0, text.length()));
    boolean told = false;
    Consumer<El.Fold> unfold = el.onUnfold();
    if (unfold != null && lines.hasFolds()) {
      List<El.Fold> hit = lines.foldsHidingLine(caretLine, anchorLine);
      for (El.Fold fold : hit) {
        unfold.accept(fold);
      }
      told |= !hit.isEmpty();
    }
    Consumer<El.Block> revealBlock = el.onReveal();
    if (revealBlock != null && lines.hasReplaceBlocks()) {
      List<El.Block> hit = lines.blocksReplacingLine(caretLine, anchorLine);
      for (El.Block block : hit) {
        revealBlock.accept(block);
      }
      told |= !hit.isEmpty();
    }
    return told;
  }

  /**
   * Tells the element's {@link El#onSelect} handler the caret and the anchor if they changed since
   * it was last told, or the app answered an edit since. Not while an edit waits for the app's
   * answer: the positions are those of the proposed string, which the app may refuse or change.
   *
   * @return whether it was told
   */
  boolean tell() {
    if (!untold()) {
      return false;
    }
    toldCaret = caret;
    toldAnchor = anchor;
    El.SelectHandler handler = el.onSelect();
    if (handler == null) {
      return false;
    }
    handler.select(caret, anchor);
    return true;
  }

  /**
   * An edit the app asks for ({@link App#edit}): {@code from} to {@code to} replaced by {@code
   * inserted}, with the caret at {@code newCaret} and the anchor at {@code newAnchor} of the new
   * string after it, as one step of the history, handed to the app as typed text is. With {@code
   * ask}, a multi-line field scrolls it into view also without the focus, as {@link #select}
   * does. Nothing in a field that takes no edits.
   */
  void request(int from, int to, String inserted, int newCaret, int newAnchor, boolean ask) {
    if (!editable()) {
      return;
    }
    composition = "";
    from = Math.clamp(from, 0, text.length());
    to = Math.clamp(to, from, text.length());
    String fitted = fit(fitLines(inserted), from, to);
    int length = text.length() - (to - from) + fitted.length();
    newCaret = fitted(newCaret, from, inserted, fitted, length);
    newAnchor = fitted(newAnchor, from, inserted, fitted, length);
    doc.clearRun();
    unfoldPending = true;
    if (from == to && fitted.isEmpty()) {
      doc.keepHistory();
      propose(from, 0, fitted, newCaret, newAnchor);
      doc.setRun(this, null);
    } else {
      edit(from, to - from, fitted, newCaret, newAnchor, null, false);
    }
    asked |= ask;
  }

  /**
   * Several ascending, non-overlapping edits asked for by the app ({@link App#edit(El, List,
   * int)}): applied as one step of the undo history while recording each edit individually in the
   * document's change log.
   */
  void request(List<TextEdit> edits, int newCaret, int newAnchor, boolean ask) {
    if (!editable() || edits.isEmpty()) {
      return;
    }
    if (edits.size() == 1) {
      TextEdit only = edits.getFirst();
      request(only.from(), only.to(), only.text(), newCaret, newAnchor, ask);
      return;
    }
    composition = "";
    int len = text.length();
    int n = edits.size();
    int[] froms = new int[n];
    int[] tos = new int[n];
    String[] raw = new String[n];
    int prevTo = 0;
    int max = el.maxLength();
    int keptCp = 0; // the code points the edits keep, by what lies between them
    for (int i = 0; i < n; i++) {
      TextEdit e = edits.get(i);
      int from = Math.clamp(e.from(), prevTo, len);
      int to = Math.clamp(e.to(), from, len);
      froms[i] = from;
      tos[i] = to;
      raw[i] = e.text();
      if (max >= 0) {
        keptCp += text.codePointCount(prevTo, from);
      }
      prevTo = to;
    }
    int room = max < 0 ? -1 : Math.max(0, max - keptCp - text.codePointCount(prevTo, len));
    String[] fitted = new String[n];
    boolean empty = true;
    for (int i = 0; i < n; i++) {
      String lined = fitLines(raw[i]);
      if (room >= 0) {
        lined = fitToRoom(lined, room);
        room -= lined.codePointCount(0, lined.length());
      }
      fitted[i] = lined;
      empty &= froms[i] == tos[i] && lined.isEmpty();
    }
    int firstFrom = froms[0];
    int lastTo = tos[n - 1];
    StringBuilder span = new StringBuilder();
    List<TextDocument.PendingEdit> pending = new ArrayList<>(n);
    int delta = 0;
    for (int i = 0; i < n; i++) {
      if (i > 0) {
        span.append(text, tos[i - 1], froms[i]);
      }
      span.append(fitted[i]);
      pending.add(new TextDocument.PendingEdit(froms[i] + delta, tos[i] - froms[i], fitted[i]));
      delta += fitted[i].length() - (tos[i] - froms[i]);
    }
    String spanInserted = span.toString();
    int newLength = len + delta;
    int caretAfter = fitted(newCaret, froms, tos, raw, fitted, newLength);
    int anchorAfter = fitted(newAnchor, froms, tos, raw, fitted, newLength);
    doc.clearRun();
    unfoldPending = true;
    doc.keepHistory();
    if (!empty) {
      String gone = text.substring(firstFrom, lastTo);
      TextDocument.push(
          doc.undo,
          new TextDocument.Step(
              firstFrom,
              gone,
              spanInserted,
              caret,
              anchor,
              caretAfter,
              anchorAfter,
              gone.equals(spanInserted)));
      doc.redo.clear();
    }
    propose(firstFrom, lastTo - firstFrom, spanInserted, pending, caretAfter, anchorAfter);
    doc.setRun(this, null);
    asked |= ask;
  }

  /**
   * Where the app put a position after replacing from {@code from} by {@code inserted}, moved as
   * the line breaks and the limit moved it in {@code fitted}, in a string of {@code length}.
   */
  private static int fitted(int at, int from, String inserted, String fitted, int length) {
    if (at > from) {
      int offset = at - from;
      at = offset <= inserted.length()
          ? from + Math.min(fitIndex(inserted, offset), fitted.length())
          : at - inserted.length() + fitted.length();
    }
    return Math.clamp(at, 0, length);
  }

  /** {@link #fitted(int, int, String, String, int)} across several non-overlapping edits. */
  private static int fitted(
      int at, int[] froms, int[] tos, String[] raw, String[] fitted, int length) {
    int rawPos = 0;
    int fitPos = 0;
    int prevTo = 0;
    for (int i = 0; i < froms.length; i++) {
      int gap = froms[i] - prevTo;
      if (at <= rawPos + gap) {
        return Math.clamp((long) fitPos + at - rawPos, 0, length);
      }
      rawPos += gap;
      fitPos += gap;
      int rawLen = raw[i].length();
      int fitLen = fitted[i].length();
      if (at <= rawPos + rawLen) {
        return Math.clamp(
            (long) fitPos + Math.min(fitIndex(raw[i], at - rawPos), fitLen), 0, length);
      }
      rawPos += rawLen;
      fitPos += fitLen;
      prevTo = tos[i];
    }
    return Math.clamp((long) fitPos + at - rawPos, 0, length);
  }

  /** A selection the app asks for ({@link App#select}), which scrolls into view as a key's does. */
  void select(int newCaret, int newAnchor) {
    boolean composed = !composition.isEmpty();
    composition = "";
    anchor = snap(newAnchor);
    caret = snap(newCaret);
    stopAt = -1;
    doc.clearRun(this);
    goal = Float.NaN;
    changed = true;
    reveal = true;
    asked = true;
    unfoldPending = true;
    if (caret != newCaret || anchor != newAnchor) {
      // Snapped: the handler hears where it is, also when that is where it was, as the app's
      // own copy may hold what it asked for.
      toldCaret = -1;
    }
    if (composed) { // the ended composition no longer shows
      if (multiline()) {
        showComposition();
      } else {
        el.text().compose(null);
      }
    }
  }

  /**
   * The caret's rectangle as drawn, in logical pixels from the top left of the element's border
   * box, as {x, y, width, height}; null before layout.
   */
  float[] caretBox() {
    Text t = el.text();
    if (!t.laidOut()) {
      return null;
    }
    float scale = t.scale();
    float top = el.border(Side.TOP) + el.padding(Side.TOP);
    float left = el.border(Side.LEFT) + el.padding(Side.LEFT);
    int shownCaret = composition.isEmpty() ? caret : start() + compositionCursor;
    float rowTop = t.multiline() ? caretTopOffset() : t.lineTop(t.lineOf(shownCaret)) / scale;
    return new float[] {
      left + caretOffset(), top + rowTop, caretWidth(scale) / scale, t.lineHeight() / scale
    };
  }

  /**
   * The rectangle of the first visible row of characters {@code from} to {@code to} of a
   * multi-line field, in logical pixels from the top left of the element's border box, as
   * {@code {x, y, width, height}}; empty before layout or while no part of the range is in view.
   */
  float[] rangeBox(int from, int to) {
    Text t = el.text();
    if (!t.laidOut() || !t.multiline()) {
      return new float[0];
    }
    float scale = t.scale();
    float top = el.border(Side.TOP) + el.padding(Side.TOP);
    float left = el.border(Side.LEFT) + el.padding(Side.LEFT);
    int len = text.length();
    int clampedFrom = Math.clamp(from, 0, len);
    int clampedTo = Math.clamp(to, clampedFrom, len);
    int start = toShown(clampedFrom);
    int end = toShown(clampedTo);
    float contentW = t.contentWidth();
    float contentH = t.contentHeight();
    if (start == end) {
      Lines ls = t.shownIndex();
      int line = ls.line(Math.clamp(start, 0, ls.length()));
      if (ls.isHidden(line)) {
        return new float[0];
      }
      float rx = t.x(start) - t.scroll();
      float ry = t.shownTop(start);
      float rw = caretWidth(scale);
      float rh = t.lineHeight();
      if (rx + rw <= 0 || rx >= contentW || ry + rh <= 0 || ry >= contentH) {
        return new float[0];
      }
      return new float[] {left + rx / scale, top + ry / scale, rw / scale, rh / scale};
    }
    for (Text.Box box : t.selectionBoxes(start, end, 0)) {
      if (box.x() + box.width() > 0
          && box.x() < contentW
          && box.y() + box.height() > 0
          && box.y() < contentH) {
        float bx0 = Math.max(0, box.x());
        float bx1 = Math.min(contentW, box.x() + box.width());
        float by0 = Math.max(0, box.y());
        float by1 = Math.min(contentH, box.y() + box.height());
        return new float[] {
          left + bx0 / scale, top + by0 / scale, (bx1 - bx0) / scale, (by1 - by0) / scale
        };
      }
    }
    return new float[0];
  }

  /** Whether something changed since the last call; a change keeps the caret on for a while. */
  boolean takeChanged() {
    boolean was = changed;
    changed = false;
    return was;
  }

  /** The element gained the focus: a multi-line field scrolls its caret into view. */
  void focusGained() {
    reveal = true;
  }

  /** The element lost the focus: a composition ends without being committed. */
  void blur() {
    composition = "";
    doc.clearRun(this);
    unit = 1;
    escaped = false;
    changed = true;
  }

  /**
   * Its field left the tree, or fades out of it: the element draws no caret, selection or
   * composition any more.
   */
  void leave() {
    blur();
    el.text().dropComposition();
    place(false, false);
  }

  /**
   * Its field left the tree for good: leaves it as {@link #leave} does, and ends any pending
   * answer or selection, so that kept elements of the field no longer report {@link
   * El#isSelectionPending}.
   */
  void drop() {
    leave();
    doc.drop(this);
    toldCaret = caret;
    toldAnchor = anchor;
  }

  /** The field it was attached to last. */
  El element() {
    return el;
  }

  /**
   * The editor comes back into the tree with a field of a new tree, as a {@link FieldState} brings
   * it: the field scrolls to where it was when it left, or to the start the first time.
   */
  void returned() {
    if (!returning) { // not again before placeLines: another build of the frame, unscrolled
      leftX = el.scrollX(); // of the field it was attached to last, which moved or left
      leftY = el.scrollY();
    }
    returning = true;
  }

  // ---- Keys

  /**
   * Acts on a key for the focused element.
   *
   * @return whether the key was the field's: its own keys, and keys that type, whose text comes
   *     separately; Enter, Escape, Tab and shortcuts with Control, Alt or Meta that the field does
   *     not know go on to the handlers. A multi-line field that can be edited takes Enter, which
   *     breaks the line, but not Control+Enter, and Tab only when it {@link El#tabIndents indents}
   *     with it
   */
  boolean key(Key key, Clipboard clipboard) {
    String name = key.name();
    int modifiers = key.modifiers();
    boolean shift = (modifiers & Key.SHIFT) != 0;
    int other = modifiers & ~Key.SHIFT;
    boolean afterEscape = escaped;
    // A modifier's own key, which comes before the key it modifies, keeps Escape's effect, so that
    // Escape and then Shift+Tab move the focus back.
    if (!MODIFIER_KEYS.contains(name)) {
      escaped = false;
    }
    if (!composition.isEmpty()) {
      return !name.equals("Tab"); // the input method has the keys while it composes
    }
    boolean word = other == Key.CONTROL;
    boolean plain = other == 0 || word;
    if (multiline()) {
      Boolean taken = lineKey(name, modifiers, shift, other, afterEscape);
      if (taken != null) {
        return taken;
      }
    }
    switch (name) {
      case "ArrowLeft" -> {
        if (!plain) {
          return false;
        }
        if (word) {
          moveTo(visibleWordStart(), shift);
        } else if (caret != anchor && !shift) {
          moveTo(visibleBackward(start()), false);
        } else {
          stepLeft(shift);
        }
        return true;
      }
      case "ArrowRight" -> {
        if (!plain) {
          return false;
        }
        if (word) {
          moveTo(visibleWordEnd(), shift);
        } else if (caret != anchor && !shift) {
          moveTo(visibleForward(end()), false);
        } else {
          stepRight(shift);
        }
        return true;
      }
      case "Home" -> {
        if (!plain) {
          return false;
        }
        moveTo(
            word ? visibleTextStart() : 0,
            shift); // single-line; multi-line plain Home is in lineKey
        return true;
      }
      case "End" -> {
        if (!plain) {
          return false;
        }
        moveTo(word ? visibleTextEnd() : text.length(), shift);
        return true;
      }
      case "Backspace" -> {
        if (!plain) {
          return false;
        }
        delete(word ? wordStart() : previous(caret));
        return true;
      }
      case "Delete" -> {
        if (modifiers == Key.SHIFT) {
          cut(clipboard);
        } else if (other == 0 || word && !shift) {
          delete(word ? wordEnd() : next(caret));
        } else {
          return false;
        }
        return true;
      }
      case "Insert" -> {
        switch (modifiers) {
          case Key.CONTROL -> copy(clipboard);
          case Key.SHIFT -> paste(clipboard);
          default -> {
            return false;
          }
        }
        return true;
      }
      case "Enter", "NumpadEnter", "Escape", "Tab" -> {
        return false;
      }
      default -> {}
    }
    if (modifiers == Key.CONTROL) {
      switch (name) {
        case "A" -> selectAll();
        case "C" -> copy(clipboard);
        case "X" -> cut(clipboard);
        case "V" -> paste(clipboard);
        case "Z" -> undo();
        case "Y" -> redo();
        default -> {
          return false;
        }
      }
      return true;
    }
    if (modifiers == (Key.CONTROL | Key.SHIFT) && name.equals("Z")) {
      redo();
      return true;
    }
    // A key that types: its text comes with textInput, and nobody else should act on it.
    return other == 0
        && (name.equals("Space")
            || name.codePointCount(0, name.length()) == 1
            || name.startsWith("Numpad"));
  }

  /**
   * The keys of a multi-line field that a single-line one does not have, or has otherwise; null
   * for the others.
   */
  private Boolean lineKey(
      String name, int modifiers, boolean shift, int other, boolean afterEscape) {
    Text t = el.text();
    switch (name) {
      case "Enter", "NumpadEnter" -> {
        if (other != 0) {
          return false; // Control+Enter runs what the app runs with it
        }
        if (!editable()) {
          return false; // a read-only field breaks no line: Enter is the app's
        }
        replace("\n" + (el.tabIndents() ? indentBefore(start()) : ""), null);
        return true;
      }
      case "ArrowUp", "ArrowDown", "PageUp", "PageDown" -> {
        if (other != 0) {
          return false;
        }
        boolean page = name.startsWith("Page");
        if (!page && !shift && !editable()) {
          return false; // no caret to move: the app scrolls by a line, as a browser
        }
        if (page && !shift && !editable() && t.showsAllRows()) {
          return false; // a read-only fitLines field never scrolls: the area around it pages
        }
        int direction = name.endsWith("Up") ? -1 : 1;
        int rows = page ? t.visibleRows() : 1;
        float x = Float.isNaN(goal) ? t.x(caret, stop()) : goal;
        int to = text.isEmpty()
            ? 0
            : page && lines != null && lines.hasBlocks()
                ? t.movePage(caret, direction, x)
                : t.moveRows(caret, direction * rows, x);
        if (page) { // the view moves by as much, so that the caret stays where it is in it
          el.scrollTo(el.scrollX(), el.scrollY() + direction * rows * t.lineHeight() / t.scale());
        }
        moveTo(to, shift);
        goal = x;
        return true;
      }
      case "ArrowLeft", "ArrowRight" -> {
        return modifiers == 0 && !editable() ? Boolean.FALSE : null; // as Up and Down
      }
      case "Home" -> {
        if (!shift && !editable()) {
          return false; // no caret to move: the app scrolls the field or its area, as a browser
        }
        if (other != 0) {
          return null; // Control+Home: to the start of the text
        }
        int row = text.isEmpty() ? 0 : t.rowStart(caret);
        int to = row;
        if (caret == row && t.startsLine(caret)) {
          int indent = row; // a second Home goes to the first character that is not blank
          while (indent < text.length()
              && (text.charAt(indent) == ' ' || text.charAt(indent) == '\t')) {
            indent++;
          }
          to = indent;
        }
        moveTo(to, shift);
        return true;
      }
      case "End" -> {
        if (!shift && !editable()) {
          return false;
        }
        if (other != 0) {
          return null;
        }
        moveTo(text.isEmpty() ? 0 : t.rowEnd(caret), shift);
        return true;
      }
      case "Escape" -> {
        escaped = true; // a Tab right after it moves the focus
        return false;
      }
      case "Tab" -> {
        if (!el.tabIndents()
            || tabMovesFocus
            || afterEscape
            || !editable()
            || (modifiers & ~Key.SHIFT) != 0) {
          return false;
        }
        int first = lines().line(start());
        if (shift || lines.line(end()) > first) {
          indent(shift);
        } else {
          insertTab();
        }
        return true;
      }
      case "M" -> {
        if (modifiers != Key.CONTROL || !el.tabIndents()) {
          return null;
        }
        tabMovesFocus = !tabMovesFocus;
        return true;
      }
      default -> {
        return null;
      }
    }
  }

  /**
   * The spaces and tabs that start the line of {@code at}, up to {@code at}: what Enter carries to
   * the new line in a field that indents.
   */
  private String indentBefore(int at) {
    int from = lines().start(lines.line(at));
    int to = from;
    while (to < at && (text.charAt(to) == ' ' || text.charAt(to) == '\t')) {
      to++;
    }
    return text.substring(from, to);
  }

  /** A tab, or spaces up to the next tab stop, in place of the selection. */
  private void insertTab() {
    if (!el.tabSpaces()) {
      replace("\t", Run.TYPING);
      return;
    }
    int size = el.text().tabSize();
    int column = 0;
    for (int i = lines().start(lines.line(start())); i < start(); ) {
      int c = text.codePointAt(i);
      column = c == '\t' ? (column / size + 1) * size : column + 1;
      i += Character.charCount(c);
    }
    replace(" ".repeat(size - column % size), Run.TYPING);
  }

  /**
   * Indents the lines of the selection, or of the caret, by a tab or {@link El#tabSize} spaces, or
   * outdents them by as much as one of those, in one step of the history. A selection that ends at
   * the start of a line leaves that line out; indenting leaves empty lines empty, and does nothing
   * where it would make the text longer than {@link El#maxLength}.
   */
  private void indent(boolean out) {
    Lines ls = lines();
    int first = ls.line(start());
    int last = ls.line(end());
    if (last > first && end() == ls.start(last)) {
      last--;
    }
    int size = el.text().tabSize();
    String unit = el.tabSpaces() ? " ".repeat(size) : "\t";
    int from = ls.start(first);
    int to = ls.end(last);
    StringBuilder block = new StringBuilder();
    int delta = 0;
    int newCaret = caret > to ? caret : -1;
    int newAnchor = anchor > to ? anchor : -1;
    for (int l = first; l <= last; l++) {
      int start = ls.start(l);
      int end = ls.end(l);
      int change;
      if (!out) {
        change = end > start ? unit.length() : 0;
        block.append(change > 0 ? unit : "");
        block.append(text, start, end);
      } else {
        int k = 0;
        if (start < end && text.charAt(start) == '\t') {
          k = 1;
        } else {
          while (k < size && start + k < end && text.charAt(start + k) == ' ') {
            k++;
          }
        }
        change = -k;
        block.append(text, start + k, end);
      }
      if (l < last) {
        block.append('\n');
      }
      if (newCaret < 0 && caret <= end) {
        newCaret = moved(caret, start, change, delta);
      }
      if (newAnchor < 0 && anchor <= end) {
        newAnchor = moved(anchor, start, change, delta);
      }
      delta += change;
    }
    if (caret > to) {
      newCaret = caret + delta;
    }
    if (anchor > to) {
      newAnchor = anchor + delta;
    }
    if (delta == 0 && block.length() == to - from) {
      return; // nothing to outdent
    }
    int max = el.maxLength();
    if (delta > 0 && max >= 0 && text.codePointCount(0, text.length()) + delta > max) {
      return; // an indent is whole or nothing, and cuts no text; an outdent only shortens
    }
    doc.clearRun();
    edit(from, to - from, block.toString(), newCaret, newAnchor, null, false);
  }

  /** Where a position of a line goes when {@code change} characters go in or out at its start. */
  private static int moved(int at, int lineStart, int change, int delta) {
    int column = at - lineStart;
    int moved = change >= 0 ? (column > 0 ? column + change : 0) : Math.max(column + change, 0);
    return lineStart + delta + moved;
  }

  // ---- Edits

  /** Text typed, or committed by an input method: it replaces the selection. */
  boolean type(String typed) {
    boolean composed = !composition.isEmpty();
    composition = "";
    changed |= composed;
    reveal |= composed;
    if (!editable()) {
      return composed;
    }
    return replace(fitLines(typed), Run.TYPING) || composed;
  }

  /** Line breaks as the field keeps them: spaces in a single-line field, line feeds otherwise. */
  private String fitLines(String text) {
    return multiline() ? multiLine(text) : singleLine(text);
  }

  /**
   * Where {@code index} of {@code text} goes in what {@link #fitLines} makes of it, which turns a
   * carriage return with its line feed into one character; between the two is after it.
   */
  private static int fitIndex(String text, int index) {
    int pairs = 0;
    for (int i = text.indexOf("\r\n"); i >= 0 && i + 1 < index; i = text.indexOf("\r\n", i + 2)) {
      pairs++;
    }
    return index - pairs;
  }

  /**
   * Shows the composition of an input method in place of the selection, without changing the
   * string; empty text ends it.
   *
   * @param cursor where the input method's cursor is in {@code text}, in UTF-16 units; -1 for its
   *     end
   */
  boolean compose(String composing, int cursor) {
    if (!editable() || composing.isEmpty() && composition.isEmpty()) {
      return false;
    }
    if (!composing.isEmpty() && lines != null && lines.hasHidden()) {
      unfolded |= unfoldLines(lines.line(start()), lines.line(end()));
    }
    composition = fitLines(composing);
    compositionCursor = cursor < 0
        ? composition.length()
        : Math.min(fitIndex(composing, cursor), composition.length());
    doc.clearRun(this);
    changed = true;
    reveal = true;
    return true;
  }

  void selectAll() {
    anchor = 0;
    caret = text.length();
    stopAt = -1;
    doc.clearRun(this);
    goal = Float.NaN;
    changed = true;
  }

  /** Copies the selection; a masked field copies nothing, and the clipboard keeps what it had. */
  void copy(Clipboard clipboard) {
    if (caret != anchor && !masked()) {
      clipboard.write(text.substring(start(), end()));
    }
  }

  /** Whether a non-empty range is selected. */
  boolean hasSelection() {
    return caret != anchor;
  }

  /** The selected text, or empty when nothing is selected or the field is masked. */
  String selectedText() {
    return caret == anchor || masked() ? "" : text.substring(start(), end());
  }

  /** Cuts the selection; a masked field does nothing, as it copies nothing. */
  void cut(Clipboard clipboard) {
    if (caret != anchor && editable() && !masked()) {
      copy(clipboard);
      replace("", null);
    }
  }

  /** Pastes the clipboard's text in place of the selection; an empty clipboard changes nothing. */
  void paste(Clipboard clipboard) {
    String text = editable() ? clipboard.read() : "";
    if (!text.isEmpty()) {
      replace(fitLines(text), null);
    }
  }

  void undo() {
    if (editable() && !doc.undo.isEmpty()) {
      doc.keepHistory();
      TextDocument.Step step = doc.undo.pop();
      // Redo comes back to the caret and selection of now, as undo to those before the edit.
      TextDocument.push(
          doc.redo,
          new TextDocument.Step(
              step.at(),
              step.removed(),
              step.inserted(),
              step.caretBefore(),
              step.anchorBefore(),
              caret,
              anchor,
              step.sameBatch()));
      unfoldPending = true;
      propose(
          step.at(),
          step.inserted().length(),
          step.removed(),
          step.sameBatch()
              ? List.of()
              : List.of(new TextDocument.PendingEdit(
                  step.at(), step.inserted().length(), step.removed())),
          step.caretBefore(),
          step.anchorBefore());
      doc.clearRun();
    }
  }

  void redo() {
    if (editable() && !doc.redo.isEmpty()) {
      doc.keepHistory();
      TextDocument.Step step = doc.redo.pop();
      TextDocument.push(
          doc.undo,
          new TextDocument.Step(
              step.at(),
              step.removed(),
              step.inserted(),
              caret,
              anchor,
              step.caretAfter(),
              step.anchorAfter(),
              step.sameBatch()));
      unfoldPending = true;
      propose(
          step.at(),
          step.removed().length(),
          step.inserted(),
          step.caretAfter(),
          step.anchorAfter());
      doc.clearRun();
    }
  }

  /** Deletes the selection, or from the caret to {@code to}. */
  private void delete(int to) {
    if (!editable()) {
      return;
    }
    if (caret != anchor) {
      replace("", Run.DELETING);
      return;
    }
    if (to == caret) {
      return;
    }
    int from = Math.min(to, caret);
    edit(
        from,
        Math.max(to, caret) - from,
        "",
        from,
        from,
        Run.DELETING,
        doc.canCoalesce(this, Run.DELETING));
  }

  /**
   * Replaces the selection with text, cut to the maximum length.
   *
   * @param kind what kind of run it continues, or null for a step of its own
   * @return whether it changed something
   */
  private boolean replace(String inserted, Run kind) {
    int from = start();
    int to = end();
    inserted = fit(inserted, from, to);
    if (inserted.isEmpty() && from == to) {
      return false;
    }
    int at = from + inserted.length();
    edit(from, to - from, inserted, at, at, kind, doc.canCoalesce(this, kind) && from == to);
    return true;
  }

  /**
   * Replaces {@code removed} characters at {@code at} by {@code inserted}, as a step of the history
   * of its own or, with {@code coalesce}, as part of the run the last step holds where it adjoins
   * it.
   */
  private void edit(
      int at,
      int removed,
      String inserted,
      int newCaret,
      int newAnchor,
      Run kind,
      boolean coalesce) {
    doc.keepHistory();
    String gone = text.substring(at, at + removed);
    TextDocument.Step top = coalesce ? doc.undo.peek() : null;
    TextDocument.Step merged = null;
    if (top != null && removed == 0 && at == top.at() + top.inserted().length()) { // typing on
      merged = new TextDocument.Step(
          top.at(),
          top.removed(),
          top.inserted() + inserted,
          top.caretBefore(),
          top.anchorBefore(),
          newCaret,
          newAnchor);
    } else if (top != null && inserted.isEmpty() && top.inserted().isEmpty()) {
      if (at + removed == top.at()) { // Backspace on
        merged = new TextDocument.Step(
            at,
            gone + top.removed(),
            "",
            top.caretBefore(),
            top.anchorBefore(),
            newCaret,
            newAnchor);
      } else if (at == top.at()) { // Delete on
        merged = new TextDocument.Step(
            at,
            top.removed() + gone,
            "",
            top.caretBefore(),
            top.anchorBefore(),
            newCaret,
            newAnchor);
      }
    }
    if (merged != null) {
      doc.undo.pop();
      doc.undo.push(merged);
    } else {
      TextDocument.push(
          doc.undo, new TextDocument.Step(at, gone, inserted, caret, anchor, newCaret, newAnchor));
    }
    doc.redo.clear();
    propose(at, removed, inserted, newCaret, newAnchor);
    doc.setRun(this, kind);
  }

  /** Hands a new string to the app, which answers with the next tree. */
  private void propose(int at, int removed, String inserted, int newCaret, int newAnchor) {
    propose(
        at,
        removed,
        inserted,
        List.of(new TextDocument.PendingEdit(at, removed, inserted)),
        newCaret,
        newAnchor);
  }

  /**
   * Hands a new string produced by {@code edits} (spanning {@code at} to {@code at + removed},
   * replaced by {@code inserted}) to the app, which answers with the next tree.
   */
  private void propose(
      int at,
      int removed,
      String inserted,
      List<TextDocument.PendingEdit> edits,
      int newCaret,
      int newAnchor) {
    if (lines != null && lines.hasHidden()) {
      unfoldLines(lines.line(at), lines.line(at + removed));
    }
    doc.beginProposal(this, text, caret, anchor, edits);
    String next = text.substring(0, at) + inserted + text.substring(at + removed);
    if (lines != null) {
      lines.edit(at, removed, inserted);
    }
    doc.proposed = next;
    text = next;
    // An edit can join what it puts in with a mark after it: the caret stays between graphemes.
    caret = snap(newCaret);
    anchor = snap(newAnchor);
    stopAt = -1; // an edit leaves the caret on the default stop, where typed text goes
    changed = true;
    reveal = true;
    goal = Float.NaN;
    el.onEdit().accept(next);
  }

  /** The longest start of {@code inserted}, in whole graphemes, that the maximum length leaves. */
  private String fit(String inserted, int from, int to) {
    int max = el.maxLength();
    if (max < 0) {
      return inserted;
    }
    int room = max - text.codePointCount(0, text.length()) + text.codePointCount(from, to);
    return fitToRoom(inserted, room);
  }

  /** The longest start of {@code inserted}, in whole graphemes, within {@code room} code points. */
  private static String fitToRoom(String inserted, int room) {
    if (inserted.codePointCount(0, inserted.length()) <= room) {
      return inserted;
    }
    if (room <= 0) {
      return "";
    }
    BreakIterator chars = characters(inserted);
    int end = 0;
    for (int b = chars.next(); b != BreakIterator.DONE; b = chars.next()) {
      if (inserted.codePointCount(0, b) > room) {
        break;
      }
      end = b;
    }
    return inserted.substring(0, end);
  }

  /** A single-line field takes each line break as a space. */
  static String singleLine(String text) {
    return text.replace("\r\n", " ")
        .replace('\r', ' ')
        .replace('\n', ' ')
        .replace('\u2028', ' ')
        .replace('\u2029', ' ');
  }

  /**
   * A multi-line field takes each line break as a line feed: a carriage return with the line feed
   * after it, a carriage return alone, and the separators U+2028 and U+2029. The same string when
   * it has none.
   */
  static String multiLine(String text) {
    if (text.indexOf('\r') < 0 && text.indexOf('\u2028') < 0 && text.indexOf('\u2029') < 0) {
      return text;
    }
    return text.replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace('\u2028', '\n')
        .replace('\u2029', '\n');
  }

  // ---- Moves

  private void moveTo(int to, boolean extend) {
    caret = to;
    if (!extend) {
      anchor = to;
    }
    stopAt = -1;
    doc.clearRun(this);
    goal = Float.NaN;
    changed = true;
    reveal = true;
  }

  /** The caret's stop among inline hints at its offset: the default stop unless one was set. */
  private Text.HintStop stop() {
    return composition.isEmpty() && caret == stopAt ? caretStop : Text.HintStop.DEFAULT;
  }

  /** Puts the caret on {@code stop} at its offset. */
  private void stopOn(Text.HintStop stop) {
    caretStop = stop;
    stopAt = stop == Text.HintStop.DEFAULT ? -1 : caret;
  }

  /** Moves to {@code stop} at the caret's offset, as a step of the caret. */
  private void stepTo(Text.HintStop stop) {
    stopOn(stop);
    doc.clearRun(this);
    goal = Float.NaN;
    changed = true;
    reveal = true;
  }

  /** Steps one grapheme left, or to the previous stop at an offset with inline hints. */
  private void stepLeft(boolean extend) {
    Text t = el.text();
    if (!t.multiline() || !t.hasHints()) {
      moveTo(visiblePrevious(caret), extend);
      return;
    }
    Text.HintStop stop = stop();
    float before = t.beforeGap(caret);
    if (stop == Text.HintStop.RIGHT && t.afterGap(caret) > 0) {
      stepTo(Text.HintStop.DEFAULT);
    } else if (stop != Text.HintStop.LEFT && before > 0) {
      stepTo(Text.HintStop.LEFT);
    } else {
      int to = visiblePrevious(caret);
      boolean moved = to != caret;
      moveTo(to, extend);
      // Arriving from the right, the caret stops right of the hints first.
      stopOn(!moved ? stop : t.afterGap(to) > 0 ? Text.HintStop.RIGHT : Text.HintStop.DEFAULT);
    }
  }

  /** Steps one grapheme right, or to the next stop at an offset with inline hints. */
  private void stepRight(boolean extend) {
    Text t = el.text();
    if (!t.multiline() || !t.hasHints()) {
      moveTo(visibleNext(caret), extend);
      return;
    }
    Text.HintStop stop = stop();
    float after = t.afterGap(caret);
    if (stop == Text.HintStop.LEFT && t.beforeGap(caret) > 0) {
      stepTo(Text.HintStop.DEFAULT);
    } else if (stop != Text.HintStop.RIGHT && after > 0) {
      stepTo(Text.HintStop.RIGHT);
    } else {
      int to = visibleNext(caret);
      boolean moved = to != caret;
      moveTo(to, extend);
      // Arriving from the left, the caret stops left of the hints first.
      stopOn(!moved ? stop : t.beforeGap(to) > 0 ? Text.HintStop.LEFT : Text.HintStop.DEFAULT);
    }
  }

  // ---- The pointer

  /**
   * A press: places the caret at {@code boundary}, or selects the word under {@code hit} for a
   * double click and everything for a triple one, or in a multi-line field the line under it with
   * its line feed, and everything for a fourth; with Shift it moves the caret and keeps the
   * anchor.
   */
  void press(int boundary, int hit, int clicks, boolean extend) {
    press(boundary, Text.HintStop.DEFAULT, hit, clicks, extend);
  }

  /**
   * Like {@link #press(int, int, int, boolean)} with a stop at the boundary. Returns the unit
   * the drag uses, including when it continues into another field of a selection scope.
   */
  int press(int boundary, Text.HintStop stop, int hit, int clicks, boolean extend) {
    composition = "";
    doc.clearRun(this);
    goal = Float.NaN;
    changed = true;
    reveal = true;
    if (extend) {
      unit = 1;
      caret = boundary;
      stopOn(stop);
      return unit;
    }
    boolean multi = multiline();
    unit = Math.clamp(clicks, 1, multi ? 4 : 3);
    int[] range = switch (unit) {
      case 1 -> new int[] {boundary, boundary};
      case 2 -> wordAt(hit);
      case 3 -> multi ? lineAt(hit) : new int[] {0, text.length()};
      default -> new int[] {0, text.length()};
    };
    pressFrom = range[0];
    pressTo = range[1];
    anchor = pressFrom;
    caret = pressTo;
    stopOn(unit == 1 ? stop : Text.HintStop.DEFAULT);
    return unit;
  }

  /** The pointer moved while it is down after a {@link #press}: the selection follows it. */
  boolean drag(int boundary, int hit) {
    int oldCaret = caret;
    int oldAnchor = anchor;
    boolean multi = multiline();
    switch (unit) {
      case 1 -> caret = boundary;
      case 2, 3 -> {
        if (unit == 3 && !multi) {
          break;
        }
        int[] range = unit == 2 ? wordAt(hit) : lineAt(hit);
        if (range[0] < pressFrom) {
          anchor = pressTo;
          caret = range[0];
        } else {
          anchor = pressFrom;
          caret = Math.max(range[1], pressTo);
        }
      }
      default -> {}
    }
    boolean moved = caret != oldCaret || anchor != oldAnchor;
    changed |= moved;
    reveal |= moved;
    return moved;
  }

  /**
   * Sets the selection range for a cross-field {@link El#selectionScope} selection, scrolling only
   * when {@code revealCaret} is true.
   */
  boolean setRange(int newAnchor, int newCaret, boolean revealCaret) {
    newAnchor = snap(newAnchor);
    newCaret = snap(newCaret);
    boolean moved = newCaret != caret || newAnchor != anchor || !composition.isEmpty();
    if (!moved) {
      return false;
    }
    composition = "";
    anchor = newAnchor;
    caret = newCaret;
    stopAt = -1;
    doc.clearRun(this);
    goal = Float.NaN;
    changed = true;
    reveal |= revealCaret;
    return true;
  }

  /** Collapses the selection to the caret without scrolling. */
  boolean collapse() {
    return setRange(caret, caret, false);
  }

  /** Like {@link #drag(int, int)}, from an explicit anchor range and selection unit. */
  boolean dragFrom(int from, int to, int dragUnit, int boundary, int hit) {
    boolean multi = multiline();
    return switch (dragUnit) {
      case 1 -> setRange(from, boundary, true);
      case 2, 3 -> {
        if (dragUnit == 3 && !multi) {
          yield setRange(0, text.length(), true);
        }
        int[] range = dragUnit == 2 ? wordAt(hit) : lineAt(hit);
        if (range[0] < from) {
          yield setRange(to, range[0], true);
        }
        yield setRange(from, Math.max(range[1], to), true);
      }
      default -> setRange(0, text.length(), true);
    };
  }

  /** The caret endpoint in this field when a cross-field drag reaches {@code (boundary, hit)}. */
  int dragEnd(int boundary, int hit, int dragUnit, boolean forward) {
    boolean multi = multiline();
    return switch (dragUnit) {
      case 1 -> boundary;
      case 2 -> wordAt(hit)[forward ? 1 : 0];
      case 3 -> multi ? lineAt(hit)[forward ? 1 : 0] : (forward ? text.length() : 0);
      default -> forward ? text.length() : 0;
    };
  }

  /** The line of a multi-line field at {@code index}, with its line feed and any folded lines. */
  private int[] lineAt(int index) {
    Lines ls = lines();
    int line = ls.line(Math.clamp(index, 0, text.length()));
    int next = ls.nextUnfolded(line);
    return new int[] {ls.start(line), next < ls.count() ? ls.start(next) : text.length()};
  }

  /** A position of the shown string as a position of the string. */
  int fromShown(int index) {
    if (composition.isEmpty()) {
      return Math.min(index, text.length());
    }
    int at = start();
    if (index <= at) {
      return index;
    }
    if (index < at + composition.length()) {
      return at;
    }
    return Math.min(index - composition.length() + end() - at, text.length());
  }

  /**
   * Keeps the line of shown position {@code at} in the middle of the view at the next frame, while
   * the rows and blocks around it are measured, as after a press on a scrollbar mark.
   */
  void center(int at) {
    centered = at;
    el.toEnd(false); // the later request wins
  }

  /** A position of the string as a position of the shown string. */
  int toShown(int index) {
    int clamped = Math.clamp(index, 0, text.length());
    if (composition.isEmpty() || clamped <= start()) {
      return clamped;
    }
    if (clamped < end()) {
      return start();
    }
    return clamped - (end() - start()) + composition.length();
  }

  // ---- Drawing

  /** A read-only field shows a caret only with a selection, so that it does not look editable. */
  boolean showsCaret(boolean focused) {
    return focused && !(el.isReadOnly() && caret == anchor);
  }

  /**
   * Computes what the element's text draws besides its glyphs, once layout has placed it: the
   * scroll that keeps the caret in view, with {@link #MARGIN} to spare where the text is wider
   * than the field, and the selection, caret and composition in the coordinates of the glyphs.
   * Without the focus the text shows its start, and neither caret nor selection.
   */
  void place(boolean focused, boolean caretOn) {
    place(focused, focused, caretOn);
  }

  /**
   * Like {@link #place(boolean, boolean)}, with {@code showSelection} letting a field that does
   * not have the focus still show its part of a {@link El#selectionScope} selection without a
   * caret.
   */
  void place(boolean focused, boolean showSelection, boolean caretOn) {
    if (multiline()) {
      placeLines(focused, showSelection, caretOn);
      return;
    }
    Text t = el.text();
    if (t.lineCount() == 0) {
      t.decorate(0, List.of(), null, null); // not placed: display: none
      return;
    }
    float scale = t.scale();
    int shownCaret = composition.isEmpty() ? caret : start() + compositionCursor;
    int line = t.lineOf(shownCaret);
    float caretX = t.x(shownCaret);
    float caretWidth = caretWidth(scale);
    float width = t.contentWidth();
    float lineWidth = t.lineWidth(line);
    float s = 0;
    // An unfocused field keeps its part of a scope selection in view, without a caret.
    if (showSelection && lineWidth + caretWidth > width) {
      float margin = Math.min(MARGIN * scale, Math.max(0, (width - caretWidth) / 2));
      s = scroll * scale;
      if (caretX - s < margin) {
        s = caretX - margin;
      }
      if (caretX + caretWidth - s > width - margin) {
        s = caretX + caretWidth - width + margin;
      }
      s = Math.clamp(s, 0, lineWidth + caretWidth + margin - width);
      double grid = t.font().wholePixels() ? 1 : 4; // the grid of glyph positions
      s = (float) (Math.round(s * grid) / grid);
    }
    scroll = s / scale;
    float top = t.lineTop(line);
    float height = t.lineHeight();
    List<Text.Box> selection = new ArrayList<>();
    if (showSelection && composition.isEmpty() && caret != anchor) {
      for (int l = t.lineOf(start()); l <= t.lineOf(end()); l++) {
        float from = t.x(Math.max(start(), t.lineStart(l)));
        float to = t.x(Math.min(end(), t.lineEnd(l)));
        selection.add(new Text.Box(from - s, t.lineTop(l), to - from, height));
      }
    }
    Text.Box underline = null;
    if (!composition.isEmpty()) {
      float from = t.x(start());
      float to = t.x(start() + composition.length());
      float y = t.baseline(line) + Math.round(t.font().descent() * t.size() * scale / 2);
      underline = new Text.Box(from - s, y, to - from, caretWidth);
    }
    Text.Box box = showsCaret(focused) ? new Text.Box(caretX - s, top, caretWidth, height) : null;
    t.decorate(s, List.copyOf(selection), box, underline);
    t.showCaret(caretOn);
  }

  /**
   * {@link #place} for a multi-line field, which scrolls as a scroll area: the wheel and the bars
   * move it, and an edit or a move of the caret since the last call scrolls just far enough to
   * show the caret's row whole, a selection the app made below what covers the field's top ({@link
   * El#coveredTop}), and the caret with {@link #MARGIN} to spare sideways. Then the rows
   * in view are laid out, and the selection is drawn on those.
   */
  private void placeLines(boolean focused, boolean showSelection, boolean caretOn) {
    Text t = el.text();
    if (!t.laidOut()) {
      t.decorate(0, List.of(), null, null); // not placed: display: none
      return;
    }
    layOutLines(focused);
    float scale = t.scale();
    int shownCaret = composition.isEmpty() ? caret : start() + compositionCursor;
    float caretWidth = caretWidth(scale);
    float viewX = t.viewX();
    boolean selecting = showSelection && composition.isEmpty() && caret != anchor;
    List<Text.Box> selection =
        selecting ? t.selectionBoxes(start(), end(), viewX + t.contentWidth()) : List.of();
    List<Text.Box> blockSelection = selecting ? t.blockSelectionBoxes(start(), end()) : List.of();
    float lineHeight = t.lineHeight();
    Text.Box underline = null;
    if (!composition.isEmpty()) {
      float from = t.x(start());
      float to = t.rowStart(start()) == t.rowStart(start() + composition.length())
          ? t.x(start() + composition.length())
          : t.x(t.rowEnd(start()));
      float y = t.shownBaseline(start()) + Math.round(t.font().descent() * t.size() * scale / 2);
      underline = new Text.Box(from - viewX, y, to - from, caretWidth);
    }
    Text.Box box = showsCaret(focused) && t.shownIndex().shownCount() > 0
        ? new Text.Box(
            t.x(shownCaret, stop()) - viewX, t.shownTop(shownCaret), caretWidth, lineHeight)
        : null;
    t.decorate(viewX, selection, box, underline, blockSelection);
    t.showCaret(caretOn);
    float top = t.scrollY();
    topShown = t.rowStartAt(top);
    topPast = (top - t.caretTop(topShown)) / scale;
    topLineHeight = lineHeight / scale;
    ScrollState state = el.scrollState();
    wasAtEnd = !el.canScroll(false, 1) && (el.scrollY() > 0 || state != null && state.followEnd);
    caretWasShown = box != null
        && box.y() >= 0
        && box.y() + lineHeight <= t.contentHeight()
        && box.x() >= 0
        && box.x() + caretWidth <= t.contentWidth();
    el.placeRanges();
    el.placeGutter(lines().line(Math.min(caret, text.length())));
    el.placeLineEnds();
    el.placeBlocks();
    el.placeHints();
  }

  /**
   * Scrolls a laid-out multi-line field to its pending caret or selection and lays out the rows in
   * view, so that {@link #caretBox} reads where the caret will be drawn.
   */
  void layOutLines(boolean focused) {
    Text t = el.text();
    if (!t.laidOut()) {
      return;
    }
    float scale = t.scale();
    int shownCaret = composition.isEmpty() ? caret : start() + compositionCursor;
    float caretWidth = caretWidth(scale);
    boolean held = !reveal && el.scrollX() == heldX && el.scrollY() == heldY; // not scrolled since
    if (held) {
      reveal = focused || heldAsked;
      asked |= heldAsked;
    }
    heldX = Double.NaN;
    el.measureScroll();
    if (returning) { // not where the field this identity had before scrolled to
      returning = false;
      el.setScroll(leftX, leftY);
    }
    if (topShown >= 0 && t.lineHeight() / scale != topLineHeight) {
      // Rows of another height: the row at the top stays, or the end, and a caret in view stays.
      if (wasAtEnd) {
        el.toEnd(true); // held there below as the rows measure, also from an end at 0
      } else {
        double past = topPast >= 0 ? topPast * t.lineHeight() / scale / topLineHeight : topPast;
        keepTop(t, past);
        do { // until the rows in view and above them are measured where the row is
          t.layOut();
        } while (keepTop(t, past));
        reveal |= focused && caretWasShown;
      }
    }
    topShown = -1;
    boolean revealed = (focused || asked) && reveal;
    boolean byApp = revealed && asked;
    // The app's selection, such as a find bar's match, comes into view below what covers the top.
    double covered = asked ? el.coveredContent() * scale : 0;
    asked = false;
    boolean byLast = false; // whether the jump placed the view by the last row to show
    // A chunk of a long line measured later would move what follows it: measure them first.
    t.measureChunks(start(), end(), shownCaret, start() + composition.length());
    if (revealed) {
      reveal = false;
      centered = -1; // the caret wins
      byLast = scrollToCaret(t, shownCaret, covered, caretWidth, held ? heldByLast : null);
    }
    boolean atRight = el.scrollX() > 0 && !el.canScroll(true, 1);
    // Sent to its end, or at it past 0 (a field opens at 0, which may be its estimated end) unless
    // a scrollbar mark's line is to be centered.
    boolean atBottom = el.toEnd() || centered < 0 && el.scrollY() > 0 && !el.canScroll(false, 1);
    el.toEnd(false); // done here: these rows are laid out now
    float shift = t.layOut();
    if (revealed) { // the rows laid out measured other heights: jump again, until nothing moves
      while (true) {
        double x = el.scrollX();
        double y = el.scrollY();
        if (shift != 0) { // what is in view stays first, then the caret comes into view
          el.measureScroll();
          el.setScroll(x, y + shift / scale);
        }
        scrollToCaret(t, shownCaret, covered, caretWidth, byLast);
        if (el.scrollX() == x && el.scrollY() == y) {
          break;
        }
        shift = t.layOut(); // ends: each line and block is measured once
      }
    } else {
      while (shift != 0) { // rows or blocks above the view were measured: what is in view stays
        double y = el.scrollY();
        el.measureScroll();
        el.setScroll(el.scrollX(), y + shift / scale);
        if (el.scrollY() == y) {
          break;
        }
        shift = t.layOut(); // ends: each line and block is measured once
      }
      // A scrollbar mark's line, which blocks measured on the way may have moved, stays centered.
      if (centered >= 0) {
        el.measureScroll();
        while (el.scrollTo(el.scrollX(), el.centerOffset(centered))) {
          t.layOut();
          el.measureScroll();
        }
        centered = -1;
      }
      // A view at the end of a long line stays there while its chunks are measured.
      while (atRight && t.chunksMoved()) {
        el.measureScroll();
        el.setScroll(Double.POSITIVE_INFINITY, el.scrollY());
        t.layOut();
      }
      // A view at the end stays there while the rows it shows measure taller than estimated.
      while (atBottom) {
        el.measureScroll();
        if (!el.setScroll(el.scrollX(), Double.POSITIVE_INFINITY)) {
          break;
        }
        t.layOut(); // ends: each line and block is measured once
      }
    }
    float moved = 0; // by rows or blocks the last layout measured: what is in view stays
    while (true) {
      el.measureScroll();
      double y = el.scrollY();
      el.setScroll(el.scrollX(), y + moved / scale); // within what the rows in view measured
      if (el.scrollY() == y) {
        break; // laid out where it is
      }
      moved = t.layOut();
    }
    if (revealed && t.highlightPending()) {
      heldX = el.scrollX();
      heldY = el.scrollY();
      heldAsked = byApp;
      heldByLast = overflowed ? byLast : null;
    }
  }

  /** Scrolls to {@code past} logical pixels below the top of the row {@link #topShown} starts. */
  private boolean keepTop(Text t, double past) {
    double y = t.caretTop(topShown) / t.scale() + past; // measures the row's line first
    el.measureScroll();
    return el.setScroll(el.scrollX(), y);
  }

  /**
   * Scrolls a multi-line field just far enough to show the caret's row whole, or with {@code
   * covered} the selection below what covers the field's top, and sideways the caret with {@link
   * #MARGIN} to spare. A selection taller than the room for it is placed by the row {@code byLast}
   * names unless null, so that jumping again does not swap its ends.
   *
   * @return whether the view is placed by the last row to show rather than the first
   */
  private boolean scrollToCaret(
      Text t, int shownCaret, double covered, float caretWidth, Boolean byLast) {
    float scale = t.scale();
    float x = t.x(shownCaret, stop());
    // The first row and the last to show: the selection, to its last character, before a wrap
    // that it ends at.
    int first = covered > 0 ? start() : shownCaret;
    int last = covered > 0 ? Math.max(start(), end() - 1) : shownCaret;
    double upper = t.caretTop(first); // first: measuring a line can move the rows after it
    double top = t.caretTop(last);
    double sx = el.scrollX() * scale;
    double sy = el.scrollY() * scale;
    float width = t.contentWidth();
    if (!t.wraps()) {
      float margin = Math.min(MARGIN * scale, Math.max(0, (width - caretWidth) / 2));
      if (x - sx < margin) {
        sx = x - margin;
      }
      if (x + caretWidth - sx > width - margin) {
        sx = x + caretWidth - width + margin;
      }
    }
    float lineHeight = t.lineHeight();
    covered = Math.clamp(t.contentHeight() - lineHeight, 0, covered); // a row stays in view
    boolean placed = false;
    overflowed = top + lineHeight - upper > t.contentHeight() - covered;
    if (byLast != null && overflowed) {
      placed = byLast;
      sy = placed ? top + lineHeight - t.contentHeight() : upper - covered;
    } else if (upper - covered < sy) {
      sy = upper - covered;
    } else if (top + lineHeight > sy + t.contentHeight()) {
      sy = top + lineHeight - t.contentHeight();
      placed = true;
    }
    el.measureScroll(); // with the caret's line, which may be the widest so far
    el.scrollTo(sx / scale, sy / scale);
    return placed;
  }

  /** The caret's offset from the left of the content box, in logical pixels, as drawn. */
  float caretOffset() {
    Text t = el.text();
    int shownCaret = composition.isEmpty() ? caret : start() + compositionCursor;
    return (t.x(shownCaret, stop()) - t.scroll()) / t.scale();
  }

  /**
   * The top of the caret's row from the top of the content box, in logical pixels, as drawn: in a
   * multi-line field after its scroll, 0 in a single-line one, whose line is the box.
   */
  float caretTopOffset() {
    Text t = el.text();
    if (!t.multiline()) {
      return 0;
    }
    int shownCaret = composition.isEmpty() ? caret : start() + compositionCursor;
    return t.shownTop(shownCaret) / t.scale();
  }

  /** The caret's line and column, from 1, the column in UTF-16 units; for the tree dump. */
  int[] lineAndColumn() {
    Lines ls = lines();
    int line = ls.line(caret);
    return new int[] {line + 1, caret - ls.start(line) + 1};
  }

  /** Whole physical pixels, at least one. */
  static float caretWidth(float scale) {
    return Math.max(1, Math.round(scale));
  }

  // ---- Boundaries

  // A revealed field copies and goes by words: its user reads the string anyway.
  private boolean masked() {
    return el.text().hidden();
  }

  /** Where Ctrl+Left goes from the caret; to the start in a masked field, one word. */
  private int wordStart() {
    return wordStart(caret);
  }

  private int wordStart(int at) {
    return masked()
        ? 0
        : snap(
            el.isCodeWords()
                ? codeWordLeft(text, at, el.text().wordCharacters())
                : wordLeft(text, at));
  }

  /** Where Ctrl+Right goes from the caret; to the end in a masked field. */
  private int wordEnd() {
    return wordEnd(caret);
  }

  private int wordEnd(int at) {
    if (masked()) {
      return text.length();
    }
    return snapUp(
        el.isCodeWords()
            ? codeWordRight(text, at, WORD_ENDS, el.text().wordCharacters())
            : wordRight(text, at, WORD_ENDS));
  }

  private int visiblePrevious(int index) {
    if (lines != null && lines.isHidden(lines.line(index))) {
      return visibleBackward(index);
    }
    int to = previous(index);
    if (lines != null && lines.isHidden(lines.line(to))) {
      int before = lines.visibleAtOrBefore(lines.line(to));
      return before >= 0 ? lines.end(before) : index;
    }
    return to;
  }

  private int visibleNext(int index) {
    if (lines != null && lines.isHidden(lines.line(index))) {
      return visibleForward(index);
    }
    int to = next(index);
    if (lines != null && lines.isHidden(lines.line(to))) {
      int after = lines.nextVisible(lines.line(to));
      return after >= 0 ? lines.start(after) : index;
    }
    return to;
  }

  private int visibleBackward(int index) {
    if (lines != null && lines.isHidden(lines.line(index))) {
      int before = lines.visibleAtOrBefore(lines.line(index));
      if (before >= 0) {
        return lines.end(before);
      }
      int after = lines.nextVisible(lines.line(index));
      return after >= 0 ? lines.start(after) : index;
    }
    return index;
  }

  private int visibleForward(int index) {
    if (lines != null && lines.isHidden(lines.line(index))) {
      int after = lines.nextVisible(lines.line(index));
      if (after >= 0) {
        return lines.start(after);
      }
      int before = lines.visibleAtOrBefore(lines.line(index));
      return before >= 0 ? lines.end(before) : index;
    }
    return index;
  }

  private int visibleWordStart() {
    int at = visibleBackward(caret);
    int to = wordStart(at);
    if (lines != null && lines.isHidden(lines.line(to))) {
      int before = lines.visibleAtOrBefore(lines.line(to));
      if (before < 0) {
        return visibleTextStart();
      }
      int headerEnd = lines.end(before);
      if (headerEnd < at) {
        return headerEnd;
      }
      int next = wordStart(headerEnd);
      if (lines.isHidden(lines.line(next))) {
        int earlier = lines.visibleAtOrBefore(lines.line(next));
        return earlier >= 0 ? lines.end(earlier) : visibleTextStart();
      }
      return next;
    }
    return to;
  }

  private int visibleWordEnd() {
    int at = visibleForward(caret);
    int to = wordEnd(at);
    return visibleForward(to);
  }

  private int visibleTextStart() {
    if (lines == null) {
      return 0;
    }
    int first = lines.firstVisible();
    return first >= 0 ? lines.start(first) : 0;
  }

  private int visibleTextEnd() {
    if (lines == null) {
      return text.length();
    }
    int last = lines.visibleAtOrBefore(lines.count() - 1);
    return last >= 0 ? lines.end(last) : 0;
  }

  /** The word a double press at {@code hit} selects; all of a masked field. */
  private int[] wordAt(int hit) {
    if (masked()) {
      return new int[] {0, text.length()};
    }
    int[] word =
        el.isCodeWords() ? codeWord(text, hit, el.text().wordCharacters()) : word(text, hit);
    return new int[] {snap(word[0]), snapUp(word[1])};
  }

  // Enough context on each side of a position for BreakIterator to find grapheme boundaries
  // without scanning an entire megabyte-long line.
  private static final int GRAPHEME_WINDOW = 64;

  /**
   * The part of the text that grapheme boundaries near {@code index} depend on: all of a
   * single-line field, or the line of a multi-line one, narrowed to a window around {@code index}
   * bounded by sure grapheme boundaries when the line is long.
   */
  private int[] around(int index) {
    int from = 0;
    int to = text.length();
    if (lines != null) {
      int line = lines.line(index);
      from = lines.start(line);
      to = lines.end(line);
    }
    if (to - from > GRAPHEME_WINDOW * 4) {
      if (index - from > GRAPHEME_WINDOW) {
        for (int i = index - GRAPHEME_WINDOW; i > from; i--) {
          if (Text.graphemeBreak(text, i)) {
            from = i;
            break;
          }
        }
      }
      if (to - index > GRAPHEME_WINDOW) {
        for (int i = index + GRAPHEME_WINDOW; i < to; i++) {
          if (Text.graphemeBreak(text, i)) {
            to = i;
            break;
          }
        }
      }
    }
    return new int[] {from, to};
  }

  /** The grapheme boundary at or before {@code index}. */
  private int snap(int index) {
    index = Math.clamp(index, 0, text.length());
    int[] part = around(index);
    if (part[0] == 0 && part[1] == text.length()) {
      return snap(text, index);
    }
    return part[0] + snap(text.substring(part[0], part[1]), index - part[0]);
  }

  /** The grapheme boundary at or after {@code index}. */
  private int snapUp(int index) {
    int at = snap(index);
    return at == index ? at : next(at);
  }

  /** The grapheme boundary before {@code index}, or 0; a line feed is one. */
  private int previous(int index) {
    if (lines == null || index <= 0) {
      return previous(text, index);
    }
    int[] part = around(index);
    if (index == part[0]) {
      return index - 1; // over the line feed before the line
    }
    return part[0] + previous(text.substring(part[0], part[1]), index - part[0]);
  }

  /** The grapheme boundary after {@code index}, or the end; a line feed is one. */
  private int next(int index) {
    if (lines == null || index >= text.length()) {
      return next(text, index);
    }
    int[] part = around(index);
    if (index == part[1]) {
      return index + 1; // over the line feed after the line
    }
    return part[0] + next(text.substring(part[0], part[1]), index - part[0]);
  }

  private static BreakIterator characters(String text) {
    BreakIterator chars = BreakIterator.getCharacterInstance(Locale.ROOT);
    chars.setText(text);
    return chars;
  }

  /** The grapheme boundary at or before {@code index}. */
  static int snap(String text, int index) {
    index = Math.clamp(index, 0, text.length());
    BreakIterator chars = characters(text);
    return chars.isBoundary(index) ? index : chars.preceding(index);
  }

  /** The grapheme boundary before {@code index}, or 0. */
  static int previous(String text, int index) {
    return index <= 0 ? 0 : characters(text).preceding(index);
  }

  /** The grapheme boundary after {@code index}, or the end. */
  static int next(String text, int index) {
    return index >= text.length() ? text.length() : characters(text).following(index);
  }

  private static BreakIterator words(String text) {
    BreakIterator words = BreakIterator.getWordInstance(Locale.ROOT);
    words.setText(text);
    return words;
  }

  /** Whether a segment between two word boundaries is a word: it has a letter or a digit. */
  private static boolean isWord(String text, int from, int to) {
    return text.substring(from, to).codePoints().anyMatch(Character::isLetterOrDigit);
  }

  /** Where Ctrl+Left goes: the start of the word the caret is in or after. */
  static int wordLeft(String text, int index) {
    BreakIterator words = words(text);
    int at = index;
    while (at > 0) {
      int start = words.preceding(at);
      if (isWord(text, start, words.following(start))) {
        return start;
      }
      at = start;
    }
    return 0;
  }

  /**
   * Where Ctrl+Right goes: the end of the word the caret is in or before ({@code ends}), or the
   * start of the next word.
   */
  static int wordRight(String text, int index, boolean ends) {
    BreakIterator words = words(text);
    int at = index;
    if (!ends && at < text.length()) {
      int end = words.following(at);
      if (isWord(text, words.isBoundary(at) ? at : words.preceding(at), end)) {
        at = end; // out of the word the caret is in
      }
    }
    while (at < text.length()) {
      int start = words.isBoundary(at) ? at : words.preceding(at);
      int end = words.following(at);
      if (isWord(text, start, end)) {
        return ends ? end : at;
      }
      at = end;
    }
    return text.length();
  }

  /** The segment between word boundaries that the grapheme at {@code index} is in. */
  static int[] word(String text, int index) {
    if (text.isEmpty()) {
      return new int[] {0, 0};
    }
    index = Math.clamp(index, 0, text.length() - 1);
    BreakIterator words = words(text);
    int start = words.isBoundary(index) ? index : words.preceding(index);
    return new int[] {start, words.following(index)};
  }

  // ---- The words of code (El#codeWords): runs of letters, digits and '_'

  // CodeWords supplies the classifier, but its code-point ranges cannot replace these scans:
  // marks stay with their grapheme's base, and word keys skip punctuation by platform rules.

  /**
   * Whether the code point at {@code index} extends the grapheme before it, as far as the words of
   * code need to know: a mark, a joiner, a variation selector or an emoji modifier or tag, not
   * after a line break or another control character, or an emoji after an emoji and a zero width
   * joiner. A scan by code points thus never splits a letter from its mark or an emoji sequence,
   * never joins what {@link BreakIterator#getCharacterInstance} does not, and needs none.
   */
  private static boolean extending(String text, int index) {
    if (index == 0) {
      return false;
    }
    int c = text.codePointAt(index);
    int before = text.codePointBefore(index);
    if (before == 0x200D && Character.isExtendedPictographic(c)) {
      // An emoji sequence: an emoji, what extends it and the joiner, then the next emoji.
      int at = index - 1;
      while (at > 0) {
        int p = text.codePointBefore(at);
        if (!extend(p)) {
          return Character.isExtendedPictographic(p);
        }
        at -= Character.charCount(p);
      }
      return false;
    }
    int type = Character.getType(before);
    if (type == Character.CONTROL
        || type == Character.LINE_SEPARATOR
        || type == Character.PARAGRAPH_SEPARATOR) {
      return false;
    }
    return extend(c);
  }

  /** Whether a code point extends a grapheme wherever it stands. */
  private static boolean extend(int c) {
    int type = Character.getType(c);
    return type == Character.NON_SPACING_MARK
        || type == Character.COMBINING_SPACING_MARK
        || type == Character.ENCLOSING_MARK
        || c == 0x200D
        || c == 0x200C
        || c >= 0x1F3FB && c <= 0x1F3FF
        || c >= 0xE0020 && c <= 0xE007F;
  }

  /** The start of the cluster that the code point at {@code index} belongs to. */
  private static int clusterStart(String text, int index) {
    if (index > 0
        && index < text.length()
        && Character.isLowSurrogate(text.charAt(index))
        && Character.isHighSurrogate(text.charAt(index - 1))) {
      index--;
    }
    while (index > 0 && index < text.length() && extending(text, index)) {
      index -= Character.charCount(text.codePointBefore(index));
    }
    return index;
  }

  /** The end of the cluster that starts at {@code index}. */
  private static int clusterEnd(String text, int index) {
    index += Character.charCount(text.codePointAt(index));
    while (index < text.length() && extending(text, index)) {
      index += Character.charCount(text.codePointAt(index));
    }
    return index;
  }

  /** Whether a cluster that starts with {@code c} is a space or a tab. */
  private static boolean blank(int c) {
    return c == ' ' || c == '\t';
  }

  /** The position before the run of clusters from {@code index} back that start with {@code kind}. */
  private static int backOver(String text, int index, IntPredicate kind) {
    while (index > 0) {
      int start = clusterStart(text, index - 1);
      if (!kind.test(text.codePointAt(start))) {
        break;
      }
      index = start;
    }
    return index;
  }

  /** The position after the run of clusters from {@code index} on that start with {@code kind}. */
  private static int forwardOver(String text, int index, IntPredicate kind) {
    while (index < text.length()) {
      if (!kind.test(text.codePointAt(index))) {
        break;
      }
      index = clusterEnd(text, index);
    }
    return index;
  }

  /** {@link #wordLeft} with the words of code. */
  static int codeWordLeft(String text, int index, String extra) {
    IntPredicate word = c -> CodeWords.isWordChar(c, extra);
    return backOver(text, backOver(text, Math.clamp(index, 0, text.length()), word.negate()), word);
  }

  /** {@link #wordRight} with the words of code. */
  static int codeWordRight(String text, int index, boolean ends, String extra) {
    int at = Math.clamp(index, 0, text.length());
    IntPredicate word = c -> CodeWords.isWordChar(c, extra);
    return ends
        ? forwardOver(text, forwardOver(text, at, word.negate()), word)
        : forwardOver(text, forwardOver(text, at, word), word.negate());
  }

  /**
   * {@link #word} with the words of code: the run of word characters at {@code index}, a run of
   * spaces and tabs, or else the one character there, such as a point or a line feed.
   */
  static int[] codeWord(String text, int index, String extra) {
    if (text.isEmpty()) {
      return new int[] {0, 0};
    }
    index = clusterStart(text, Math.clamp(index, 0, text.length() - 1));
    int c = text.codePointAt(index);
    IntPredicate word = w -> CodeWords.isWordChar(w, extra);
    IntPredicate kind = word.test(c) ? word : blank(c) ? Editor::blank : null;
    if (kind != null) {
      return new int[] {backOver(text, index, kind), forwardOver(text, index, kind)};
    }
    return new int[] {index, clusterEnd(text, index)};
  }
}
