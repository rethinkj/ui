package com.rethinkj.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Numbers and reads a selection scope's fields, including those outside the visible rows or
 * columns. Search, copy and selection must agree on their order even as the view scrolls.
 */
final class ScopeTraversal {
  private final Animator animator;
  private final Map<El, ScopeIndex> scopeIndexes = new IdentityHashMap<>();
  // Cached field identity -> whole-width ordinal for rows of spans lists, cleared per build/frame.
  private final Map<El, Map<Integer, RowOrdinals>> rowOrdinalCache = new IdentityHashMap<>();
  // By list in a row of a scope's list and row: its fields; see fieldsInRow. With a version, the
  // list's RowHeights keeps them by key.
  private final Map<El, Map<Integer, Integer>> unbuiltFieldCounts = new WeakHashMap<>();
  private final Map<RowHeights, Map<Integer, Integer>> buildFieldCounts = new IdentityHashMap<>();

  ScopeTraversal(Animator animator) {
    this.animator = animator;
  }

  /** Row geometry can change in a frame without a new view. */
  void clearOrdinals() {
    rowOrdinalCache.clear();
  }

  /** The view itself can read a scope's text while it is being built, as Find does. */
  void beginBuild() {
    clearOrdinals();
    buildFieldCounts.clear();
    scopeIndexes.clear();
  }

  /** Whether {@code el} is a read-only, unmasked text field that can join a selection scope. */
  static boolean isScopeFieldCandidate(El el) {
    return el.isEditable() && el.isReadOnly() && el.text() != null && !el.text().masked();
  }

  /** The normalized text of a read-only field, matching what its {@link Editor} holds. */
  static String fieldText(El field) {
    if (field.editor() != null) {
      return field.editor().text();
    }
    Text t = field.text();
    return t.multiline() ? Editor.multiLine(t.value()) : t.value();
  }

  /** The first virtual list in {@code scope} (or {@code scope} itself), or null if none. */
  static El scopeList(El el) {
    if (el == null || !numbered(el) || el.opacity() == 0) {
      return null;
    }
    if (el.isVirtualList()) {
      return el;
    }
    for (El child : el.children()) {
      El found = scopeList(child);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  /** Shared by a tree walk so a child advances the position for its following siblings. */
  static final class FieldCursor {
    int row;
    int field;

    FieldCursor(int row, int field) {
      this.row = row;
      this.field = field;
    }

    void afterList() {
      row = ScopePosition.AFTER;
      field = 0;
    }
  }

  /** Field positions in a row built at its whole width, including any offscreen columns. */
  static final class RowOrdinals {
    private final Map<Object, Integer> fields = new HashMap<>();
    private int next;
    private boolean nested;

    private RowOrdinals(int first) {
      next = first;
    }

    int ordinal(Object id) {
      return fields.getOrDefault(id, -1);
    }

    int next() {
      return next;
    }
  }

  /** A nested list may build more rows in this frame, so only flat rows are cached. */
  RowOrdinals rowOrdinals(El list, Object listId, int row) {
    Map<Integer, RowOrdinals> byRow =
        rowOrdinalCache.computeIfAbsent(list, ignored -> new HashMap<>());
    RowOrdinals cached = byRow.get(row);
    if (cached != null) {
      return cached;
    }
    El whole = list.rowElement(row);
    El built = list.hasRow(row) ? list.children().get(row - list.firstRow()) : null;
    RowOrdinals ordinals = ordinalsIn(whole, Animator.row(listId, row), built, 0);
    if (!ordinals.nested) {
      byRow.put(row, ordinals);
    }
    return ordinals;
  }

  RowOrdinals ordinalsIn(El whole, Object rowId, El built, int first) {
    RowOrdinals ordinals = new RowOrdinals(first);
    if (whole != null) {
      collectRowOrdinals(whole, rowId, ordinals, built, rowId);
    }
    return ordinals;
  }

  /** Prefer the attached list and the rows it has already built over its whole-width copy. */
  private static El liveList(El el, Object id, El builtRoot, Object rootId) {
    El live = builtRoot == null ? null : Animator.find(builtRoot, rootId, id);
    return live != null && numbered(live) && live.isVirtualList() ? live : el;
  }

  private void collectRowOrdinals(
      El el, Object id, RowOrdinals ordinals, El builtRoot, Object rootId) {
    if (!numbered(el)) {
      return;
    }
    if (isScopeFieldCandidate(el)) {
      ordinals.fields.putIfAbsent(id, ordinals.next++);
    }
    if (el.isVirtualList()) {
      ordinals.nested = true;
      El source = liveList(el, id, builtRoot, rootId);
      for (int row = 0; row < source.rowCount(); row++) {
        if (source.hasRow(row)) {
          El rowEl = source.rowElement(row);
          if (rowEl != null) {
            collectRowOrdinals(rowEl, Animator.row(id, row), ordinals, builtRoot, rootId);
          }
        } else {
          ordinals.next += fieldsInRow(source, row);
        }
      }
      return;
    }
    List<El> children = el.children();
    Object[] childIds = Animator.childIds(el, id);
    for (int i = 0; i < children.size(); i++) {
      collectRowOrdinals(children.get(i), childIds[i], ordinals, builtRoot, rootId);
    }
  }

  /**
   * The ordinal of built field {@code field} (with identity {@code fieldId}) in row {@code row} of
   * {@code list} (with identity {@code listId}), or -1 if unmatched.
   */
  int rowFieldOrdinal(El list, Object listId, int row, El container, El field, Object fieldId) {
    if (list != null && list.spansRows()) {
      if (listId == null || fieldId == null) {
        return -1;
      }
      return rowOrdinals(list, listId, row).ordinal(fieldId);
    }
    return container == null ? -1 : fieldOrdinalIn(container, field);
  }

  /**
   * Whether the fields inside {@code el} count for a scope's positions. Only what a row as built
   * and the same row as its function builds it anew agree on counts: not placement or opacity,
   * which looks such as hovering change.
   */
  static boolean numbered(El el) {
    return !el.isExiting() && el.style().display != Style.Display.NONE && !el.isInert();
  }

  /** Visits the non-empty shown read-only unmasked fields of a selection scope in tree order. */
  @FunctionalInterface
  private interface ScopeFieldVisitor {
    void visit(int row, int ordinal, El field, String text);
  }

  /**
   * Walks a scope in field order. With {@code unbuilt}, visits
   * every row of its virtual list, building those that are not, else only the built rows, whose
   * ordinals in a list that builds the columns in view are those of the columns built.
   */
  private void walkScopeFields(El scope, boolean unbuilt, ScopeFieldVisitor visitor) {
    if (numbered(scope) && scope.opacity() != 0) {
      walkScope(
          scope,
          scopeList(scope),
          new FieldCursor(ScopePosition.BEFORE, 0),
          true,
          unbuilt,
          visitor);
    }
  }

  private void walkScope(
      El el, El list, FieldCursor pos, boolean shown, boolean unbuilt, ScopeFieldVisitor visitor) {
    if (!numbered(el)) {
      return;
    }
    shown &= el.opacity() != 0; // a hidden field keeps its ordinal
    if (el == list) {
      if (shown) {
        walkScopeRows(el, unbuilt, visitor);
      }
      pos.afterList();
      return;
    }
    if (isScopeFieldCandidate(el)) {
      int ord = pos.field++;
      String text = shown ? fieldText(el) : "";
      if (!text.isEmpty()) {
        visitor.visit(pos.row, ord, el, text);
      }
    }
    for (El child : el.children()) {
      walkScope(child, list, pos, shown, unbuilt, visitor);
    }
  }

  /** Reuse unchanged offscreen text. Built rows always supply their current fields. */
  private void walkScopeRows(El list, boolean unbuilt, ScopeFieldVisitor visitor) {
    int first = unbuilt ? 0 : list.firstRow();
    int last = unbuilt ? list.rowCount() : first + list.children().size();
    List<El> fields = new ArrayList<>();
    for (int row = first; row < last; row++) {
      ScopeRows.Row cached = unbuilt ? list.scopeRow(row) : null;
      if (cached != null && cached.texts != null && !list.hasRow(row)) {
        for (int ordinal = 0; ordinal < cached.texts.size(); ordinal++) {
          String text = cached.texts.get(ordinal);
          if (!text.isEmpty()) {
            visitor.visit(row, ordinal, null, text);
          }
        }
        continue;
      }
      El element = unbuilt ? list.rowElement(row) : list.children().get(row - first);
      if (element == null) {
        continue;
      }
      fields.clear();
      collectRowFields(element, true, fields, unbuilt);
      List<String> read = cached == null ? null : new ArrayList<>(fields.size());
      for (int ordinal = 0; ordinal < fields.size(); ordinal++) {
        El field = fields.get(ordinal);
        String text = field == null ? "" : fieldText(field);
        if (read != null) {
          read.add(text);
        }
        if (!text.isEmpty()) {
          visitor.visit(row, ordinal, field, text);
        }
      }
      if (cached != null) {
        cached.texts = read;
      }
    }
  }

  /**
   * The index of a scope, kept until the view builds again: until then its virtual list builds
   * its rows with the same function, so the next match need not read every row again.
   */
  ScopeIndex index(El scope) {
    return scopeIndexes.computeIfAbsent(scope, this::indexScope);
  }

  private ScopeIndex indexScope(El scope) {
    ScopeIndex.Builder builder = new ScopeIndex.Builder();
    walkScopeFields(scope, true, builder::add);
    return builder.build();
  }

  /** Reads the whole row, including fields in nested lists outside the viewport. */
  void readRow(El row, List<El> fields) {
    fields.clear();
    collectRowFields(row, true, fields, true);
  }

  El fieldInRow(El row, int ordinal) {
    if (row == null || ordinal < 0) {
      return null;
    }
    List<El> fields = new ArrayList<>();
    readRow(row, fields);
    return ordinal < fields.size() ? fields.get(ordinal) : null;
  }

  /**
   * The identity of the field at {@code at} below its row of {@code list}, or null: of the built
   * row, or else of the row as the row function builds it, as the scope's index read it.
   */
  Object fieldIdInRow(El list, ScopePosition at) {
    El field = builtField(list, at.row(), at.field());
    El rowEl;
    if (field != null) {
      rowEl = list.children().get(at.row() - list.firstRow());
    } else {
      rowEl = list.rowElement(at.row()); // a row layout deferred, such as after a rebuild
      field = fieldInRow(rowEl, at.field());
      if (field == null) {
        return null;
      }
    }
    List<El> path = new ArrayList<>();
    return Animator.pathTo(rowEl, field, path) ? Animator.identities(path).getLast() : null;
  }

  /** Returns the built read-only field at {@code (row, ordinal)} inside {@code list}, or null. */
  El builtField(El list, int row, int ordinal) {
    if (list == null || !list.hasRow(row)) {
      return null;
    }
    El rowEl = list.children().get(row - list.firstRow());
    List<El> rowFields = new ArrayList<>();
    collectRowFields(rowEl, true, rowFields, false);
    if (list.spansRows()) { // the ordinal counts the columns of the whole width
      Object listId = animator.identity(list);
      for (El field : rowFields) {
        if (field != null
            && rowFieldOrdinal(list, listId, row, null, field, animator.identity(field))
                == ordinal) {
          return field;
        }
      }
      return null;
    }
    El field = ordinal >= 0 && ordinal < rowFields.size() ? rowFields.get(ordinal) : null;
    return field != null && field.editor() != null ? field : null; // not one of a row not built
  }

  record NestedRow(El list, int row, int field) {}

  NestedRow innerRowOf(El el, int field) {
    return innerRowOf(el, new FieldCursor(ScopePosition.BEFORE, field));
  }

  /**
   * The first virtual list inside row element {@code el} that holds the field at {@code
   * cursor}, the row of it that does and the field's ordinal in that row, or null.
   */
  private NestedRow innerRowOf(El el, FieldCursor cursor) {
    if (!numbered(el) || (isScopeFieldCandidate(el) && cursor.field-- == 0)) {
      return null;
    }
    if (el.isVirtualList()) {
      for (int row = 0; row < el.rowCount(); row++) {
        int count = fieldCount(el, row);
        if (cursor.field < count) {
          return new NestedRow(el, row, cursor.field);
        }
        cursor.field -= count;
      }
      return null;
    }
    for (El child : el.children()) {
      NestedRow found = innerRowOf(child, cursor);
      if (found != null || cursor.field < 0) {
        return found;
      }
    }
    return null;
  }

  int startOfRow(El el, RowHeights heights, int row) {
    FieldCursor cursor = new FieldCursor(ScopePosition.BEFORE, 0);
    return startOfRow(el, heights, row, cursor) ? cursor.field : -1;
  }

  /**
   * Counts into {@code cursor} the fields inside row element {@code el} before row {@code row} of
   * the list with {@code heights}; returns whether that list is inside.
   */
  private boolean startOfRow(El el, RowHeights heights, int row, FieldCursor cursor) {
    if (!numbered(el)) {
      return false;
    }
    if (isScopeFieldCandidate(el)) {
      cursor.field++;
    }
    if (el.isVirtualList()) {
      boolean found = el.rowHeights() == heights;
      for (int r = 0; r < (found ? row : el.rowCount()); r++) {
        cursor.field += fieldCount(el, r);
      }
      return found;
    }
    for (El child : el.children()) {
      if (startOfRow(child, heights, row, cursor)) {
        return true;
      }
    }
    return false;
  }

  private int fieldCount(El list, int row) {
    return list.hasRow(row) ? builtFields(list.rowElement(row)) : fieldsInRow(list, row);
  }

  /**
   * The virtual list inside built row {@code row} of a scope's {@code list} and its row not built
   * that hold the field with ordinal {@code ordinal}, or null when that field is not in such a row.
   */
  NestedRow unbuiltRowOf(El list, int row, int ordinal) {
    El builtRow = list.children().get(row - list.firstRow());
    if (!list.spansRows()) {
      return unbuiltRowOf(builtRow, new FieldCursor(row, ordinal), null, null, null);
    }
    El whole = list.rowElement(row);
    if (whole == null) {
      return null;
    }
    Object rowId = Animator.row(null, row);
    return unbuiltRowOf(whole, new FieldCursor(row, ordinal), rowId, builtRow, rowId);
  }

  private NestedRow unbuiltRowOf(
      El el, FieldCursor cursor, Object id, El builtRoot, Object rootId) {
    if (!numbered(el)) {
      return null;
    }
    if (isScopeFieldCandidate(el) && cursor.field-- == 0) {
      return null; // a field built with the row
    }
    if (!el.isVirtualList()) {
      List<El> children = el.children();
      Object[] childIds = id == null ? null : Animator.childIds(el, id);
      for (int i = 0; i < children.size(); i++) {
        NestedRow found = cursor.field < 0
            ? null
            : unbuiltRowOf(
                children.get(i), cursor, childIds == null ? null : childIds[i], builtRoot, rootId);
        if (found != null || cursor.field < 0) {
          return found;
        }
      }
      return null;
    }
    El source = liveList(el, id, builtRoot, rootId);
    for (int row = 0; row < source.rowCount() && cursor.field >= 0; row++) {
      if (source.hasRow(row)) {
        El rowEl = source.rowElement(row);
        NestedRow found = rowEl == null
            ? null
            : unbuiltRowOf(
                rowEl, cursor, id == null ? null : Animator.row(id, row), builtRoot, rootId);
        if (found != null || cursor.field < 0) {
          return found;
        }
        continue;
      }
      int count = fieldsInRow(source, row);
      if (cursor.field < count) {
        return source == el && builtRoot != null ? null : new NestedRow(source, row, cursor.field);
      }
      cursor.field -= count;
    }
    return null;
  }

  /** Translates a scope decorator's line and character offsets to one built field of the scope. */
  private record ScopeFieldDecorator(Decorator decorator, int lineOffset, int charOffset)
      implements Decorator {
    @Override
    public void line(int line, int start, String text, Spans out) {
      decorator.line(lineOffset + line, charOffset + start, text, out);
    }
  }

  /** Hands each built field of every decorated selection scope its part of the decorator. */
  void syncDecorators(El el) {
    if (el.isExiting()) {
      return;
    }
    if (el.isSelectionScope() && el.decorator() != null) {
      Decorator decorator = el.decorator();
      ScopeIndex index = index(el);
      El list = scopeList(el);
      Object listId = list == null ? null : animator.identity(list);
      walkScopeFields(el, false, (row, ordinal, field, text) -> {
        int whole = ScopePosition.inRows(row) && list.spansRows()
            ? rowFieldOrdinal(list, listId, row, null, field, animator.identity(field))
            : ordinal;
        int i = whole < 0 ? -1 : index.indexOf(row, whole);
        if (field.text() != null) {
          field
              .text()
              .scopeDecorator(
                  i < 0 ? null : new ScopeFieldDecorator(decorator, index.line(i), index.start(i)));
        }
      });
    } else {
      for (El child : el.children()) {
        syncDecorators(child);
      }
    }
    for (El overlay : el.overlays()) {
      syncDecorators(overlay);
    }
  }

  /**
   * Collects the read-only, unmasked fields inside {@code el} in order, null for one under {@code
   * opacity(0)}, which keeps its ordinal but copies nothing. A list in a row adds the fields of all
   * its rows: those not built as its row function builds them with {@code build}, else as nulls, as
   * many as they have. A built row of a spans list keeps its whole-width numbering while putting
   * attached instances in place of their fresh copies.
   */
  private void collectRowFields(El el, boolean shown, List<El> out, boolean build) {
    if (!numbered(el)) {
      return;
    }
    shown &= el.opacity() != 0;
    if (isScopeFieldCandidate(el)) {
      out.add(shown ? el : null);
    }
    if (el.isVirtualList()) {
      for (int row = 0; row < el.rowCount(); row++) {
        if (el.spansRows() && el.hasRow(row)) {
          El whole = el.rowElement(row);
          if (whole != null) {
            Object rowId = Animator.row(null, row);
            Map<Object, El> built = new HashMap<>();
            indexBuiltRow(el.children().get(row - el.firstRow()), rowId, shown, built);
            collectSpansRowFields(whole, rowId, shown, built, out, build);
          }
        } else if (build || el.hasRow(row)) {
          El rowEl = el.rowElement(row);
          int before = out.size();
          if (rowEl != null) {
            collectRowFields(rowEl, shown, out, build);
          }
          if (!el.hasRow(row)) {
            keepCount(el, row, out.size() - before); // for fieldsInRow, which then builds none
          }
        } else {
          out.addAll(Collections.nCopies(fieldsInRow(el, row), null));
        }
      }
      return;
    }
    for (El child : el.children()) {
      collectRowFields(child, shown, out, build);
    }
  }

  /** Maps the attached fields and nested lists of a built spans row by identity relative to it. */
  private static void indexBuiltRow(El el, Object id, boolean shown, Map<Object, El> out) {
    if (!numbered(el)) {
      return;
    }
    shown &= el.opacity() != 0;
    if (isScopeFieldCandidate(el)) {
      out.put(id, shown ? el : null);
    }
    if (el.isVirtualList()) {
      out.put(id, el);
      return;
    }
    List<El> children = el.children();
    Object[] childIds = Animator.childIds(el, id);
    for (int i = 0; i < children.size(); i++) {
      indexBuiltRow(children.get(i), childIds[i], shown, out);
    }
  }

  /**
   * Walks a fresh whole-width row of a spans list, substituting attached instances from {@code
   * built} where a column is built and leaving unbuilt columns as fresh copies when {@code build}
   * is true, else null.
   */
  private void collectSpansRowFields(
      El el, Object id, boolean shown, Map<Object, El> built, List<El> out, boolean build) {
    if (!numbered(el)) {
      return;
    }
    shown &= el.opacity() != 0;
    if (isScopeFieldCandidate(el)) {
      if (built.containsKey(id)) {
        El live = built.get(id);
        out.add(shown ? live : null);
      } else {
        out.add(build && shown ? el : null);
      }
    }
    if (el.isVirtualList()) {
      El live = built.get(id);
      collectRowFields(live != null && live.isVirtualList() ? live : el, shown, out, build);
      return;
    }
    List<El> children = el.children();
    Object[] childIds = Animator.childIds(el, id);
    for (int i = 0; i < children.size(); i++) {
      collectSpansRowFields(children.get(i), childIds[i], shown, built, out, build);
    }
  }

  /** The identity of {@code target} below {@code el} (whose identity is {@code id}), or null. */
  private static Object relativeId(El el, Object id, El target) {
    if (!numbered(el)) {
      return null;
    }
    if (el == target) {
      return id;
    }
    List<El> children = el.children();
    Object[] childIds = Animator.childIds(el, id);
    for (int i = 0; i < children.size(); i++) {
      Object found = relativeId(children.get(i), childIds[i], target);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  /** The ordinal of {@code target} among read-only unmasked fields in {@code rowEl}, or -1. */
  int fieldOrdinalIn(El rowEl, El target) {
    FieldCursor pos = new FieldCursor(ScopePosition.BEFORE, 0);
    return findInRow(rowEl, target, pos) ? pos.field : -1;
  }

  /**
   * As {@link #findOutsidePosition} inside a row of a scope's list, where a virtual list counts
   * the fields of all its rows, those not built as its row function builds them.
   */
  private boolean findInRow(El el, El target, FieldCursor pos) {
    if (!numbered(el)) {
      return false;
    }
    if (el == target) {
      return true;
    }
    if (isScopeFieldCandidate(el)) {
      pos.field++;
    }
    if (!el.isVirtualList()) {
      for (El child : el.children()) {
        if (findInRow(child, target, pos)) {
          return true;
        }
      }
      return false;
    }
    for (int row = 0; row < el.rowCount(); row++) {
      if (!el.hasRow(row)) {
        pos.field += fieldsInRow(el, row);
      } else if (el.spansRows()) {
        Object rowId = Animator.row(null, row);
        Object targetId = relativeId(el.children().get(row - el.firstRow()), rowId, target);
        if (targetId == null) {
          pos.field += fieldsInRow(el, row);
        } else {
          El whole = el.rowElement(row);
          if (whole != null && ordinalIn(whole, rowId, targetId, pos) >= 0) {
            return true;
          }
        }
      } else if (findInRow(el.rowElement(row), target, pos)) {
        return true;
      }
    }
    return false;
  }

  /**
   * The number of read-only fields in row {@code row} of a virtual list inside a row of a scope's
   * list, as its row function builds it: counted once per tree.
   */
  int fieldsInRow(El list, int row) {
    ScopeRows.Row cached = list.scopeRow(row);
    if (cached != null) {
      if (cached.fieldCount == null) {
        cached.fieldCount = countFields(list, row);
      }
      return cached.fieldCount;
    }
    Map<Integer, Integer> counts = unversionedCounts(list);
    Integer kept = counts.get(row);
    if (kept == null) {
      kept = countFields(list, row);
      counts.put(row, kept);
    }
    return kept;
  }

  /** A row read for its text has already supplied the field count needed for selection. */
  private void keepCount(El list, int row, int count) {
    ScopeRows.Row cached = list.scopeRow(row);
    if (cached != null) {
      cached.fieldCount = count;
    } else {
      unversionedCounts(list).put(row, count);
    }
  }

  /**
   * Lists rebuilt for reading share their heights with the one in the tree until the next view
   * build. Without heights the count lasts for the life of the element.
   */
  private Map<Integer, Integer> unversionedCounts(El list) {
    RowHeights heights = list.rowHeights();
    return heights == null
        ? unbuiltFieldCounts.computeIfAbsent(list, ignored -> new HashMap<>())
        : buildFieldCounts.computeIfAbsent(heights, ignored -> new HashMap<>());
  }

  private int countFields(El list, int row) {
    List<El> fields = new ArrayList<>();
    El rowEl = list.rowElement(row);
    if (rowEl != null) {
      collectRowFields(rowEl, true, fields, true);
    }
    return fields.size();
  }

  /**
   * The ordinal of the field with identity {@code target} among the read-only fields inside row
   * element {@code el} with identity {@code id}, counting the rows not built of the lists in it,
   * or -1 if it is not inside: also for a field in such a row.
   */
  int ordinalIn(El el, Object id, Object target) {
    return ordinalIn(el, id, target, new FieldCursor(ScopePosition.BEFORE, 0));
  }

  private int ordinalIn(El el, Object id, Object target, FieldCursor cursor) {
    if (!numbered(el)) {
      return -1;
    }
    if (id.equals(target)) {
      return cursor.field;
    }
    if (isScopeFieldCandidate(el)) {
      cursor.field++;
    }
    if (el.isVirtualList()) {
      int in = Animator.rowIn(target, id);
      for (int row = 0; row < el.rowCount(); row++) {
        if (row == in) {
          El rowEl = el.rowElement(row);
          return rowEl == null ? -1 : ordinalIn(rowEl, Animator.row(id, row), target, cursor);
        }
        cursor.field += el.hasRow(row) && !el.spansRows()
            ? builtFields(el.rowElement(row))
            : fieldsInRow(el, row);
      }
      return -1;
    }
    List<El> children = el.children();
    Object[] childIds = Animator.childIds(el, id);
    for (int i = 0; i < children.size(); i++) {
      int found = ordinalIn(children.get(i), childIds[i], target, cursor);
      if (found >= 0) {
        return found;
      }
    }
    return -1;
  }

  private int builtFields(El rowEl) {
    List<El> fields = new ArrayList<>();
    collectRowFields(rowEl, true, fields, false);
    return fields.size();
  }

  /**
   * {@code at} moved to where the field {@code fieldId} is now in scope {@code scopeId} of {@code
   * tree}: unchanged for no field id, a field part or a scope that is gone, null if the field is
   * gone.
   */
  static ScopePosition follow(El tree, Object scopeId, Object fieldId, ScopePosition at) {
    // A field part is built only after layout, so a fresh tree cannot place one.
    El scope =
        fieldId == null || (!(fieldId instanceof FieldState) && Animator.inFieldPart(fieldId))
            ? null
            : Animator.find(tree, scopeId);
    if (scope == null) {
      return at;
    }
    El el = fieldId instanceof FieldState state
        ? withState(scope, state)
        : Animator.find(scope, scopeId, fieldId);
    return el != null && isScopeFieldCandidate(el)
        ? outsidePositionIn(scope, el, at.offset())
        : null;
  }

  /** The element below {@code el} whose field has {@code state}, or null. */
  private static El withState(El el, FieldState state) {
    if (el.fieldState() == state) {
      return el;
    }
    for (El child : el.children()) {
      El found = withState(child, state);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  /**
   * The position at {@code offset} in a field before or after a scope's virtual list, or null
   * if the field is absent or inside the list.
   */
  static ScopePosition outsidePositionIn(El scope, El target, int offset) {
    FieldCursor pos = new FieldCursor(ScopePosition.BEFORE, 0);
    return findOutsidePosition(scope, target, scopeList(scope), pos)
        ? new ScopePosition(pos.row, pos.field, offset)
        : null;
  }

  private static boolean findOutsidePosition(El el, El target, El skipList, FieldCursor pos) {
    if (el == skipList) {
      pos.afterList();
      return false;
    }
    if (!numbered(el)) {
      return false;
    }
    if (el == target) {
      return true;
    }
    if (isScopeFieldCandidate(el)) {
      pos.field++;
    }
    for (El child : el.children()) {
      if (findOutsidePosition(child, target, skipList, pos)) {
        return true;
      }
    }
    return false;
  }
}
