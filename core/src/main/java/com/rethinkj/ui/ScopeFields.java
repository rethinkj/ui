package com.rethinkj.ui;

import static com.rethinkj.ui.ScopeTraversal.isScopeFieldCandidate;
import static com.rethinkj.ui.ScopeTraversal.numbered;
import static com.rethinkj.ui.ScopeTraversal.scopeList;

import com.rethinkj.ui.ScopeTraversal.FieldCursor;
import com.rethinkj.ui.ScopeTraversal.RowOrdinals;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/** The built fields of one selection scope in tree order, with window geometry for dragging. */
final class ScopeFields {
  record Field(El el, int row, int ordinal, Object id, ScopeViewport parent) {
    ScopePosition position(int offset) {
      return new ScopePosition(row, ordinal, offset);
    }

    boolean apply(SelectionRange range, boolean reveal) {
      Editor editor = el.editor();
      if (range == null) {
        return editor.collapse();
      }
      boolean changed = editor.setRange(range.anchor(), range.caret(), reveal);
      el.text().unfocused(false);
      return changed;
    }
  }

  private final ScopeTraversal scopes;
  private final El list;
  private final Object listId;
  private final IntPredicate resolveRow;
  private final List<Field> entries = new ArrayList<>();

  /** Geometry is needed only for a drag that can pass between fields. */
  static ScopeFields forDrag(List<El> layer, ScopeTraversal scopes, Animator animator) {
    El scope = layer.isEmpty() ? null : layer.getLast();
    return new ScopeFields(scope, scopes, animator, row -> false, ScopeViewport.parentOf(layer));
  }

  /** Resolve whole-width ordinals only in the requested rows of a list with virtual columns. */
  static List<Field> built(
      El scope, ScopeTraversal scopes, Animator animator, IntPredicate resolveRow) {
    return new ScopeFields(scope, scopes, animator, resolveRow, null).entries;
  }

  private ScopeFields(
      El scope,
      ScopeTraversal scopes,
      Animator animator,
      IntPredicate resolveRow,
      ScopeViewport parent) {
    this.scopes = scopes;
    this.resolveRow = resolveRow;
    list = scopeList(scope);
    listId = list != null && list.spansRows() ? animator.identity(list) : null;
    if (scope != null) {
      collect(scope, new FieldCursor(ScopePosition.BEFORE, 0), null, null, true, parent);
    }
  }

  El list() {
    return list;
  }

  List<Field> entries() {
    return entries;
  }

  /** A press needs a whole-width ordinal only for the field under the pointer. */
  static Field locate(El scope, El el, ScopeTraversal scopes, Animator animator) {
    ScopeFields fields = new ScopeFields(scope, scopes, animator, row -> false, null);
    Field found = fields.find(el);
    if (found == null) {
      return null;
    }
    int ordinal = fields.ordinal(found);
    if (ordinal < 0) {
      return null;
    }
    return ordinal == found.ordinal ? found : new Field(el, found.row, ordinal, found.id, null);
  }

  private Field find(El el) {
    for (Field field : entries) {
      if (field.el == el) {
        return field;
      }
    }
    return null;
  }

  int ordinal(Field field) {
    if (list == null || !list.spansRows() || !ScopePosition.inRows(field.row)) {
      return field.ordinal;
    }
    return listId == null || field.id == null
        ? -1
        : scopes.rowOrdinals(list, listId, field.row).ordinal(field.id);
  }

  Field target(El hit, float x, float y) {
    Field direct = hit == null ? null : find(hit);
    if (direct != null) {
      return direct;
    }
    Field visible = nearest(x, y, true);
    return visible != null ? visible : nearest(x, y, false);
  }

  /** Prefer the same line, even when the pointer is past the end of a short line. */
  private Field nearest(float x, float y, boolean clipped) {
    Field best = null;
    float bestDy = Float.POSITIVE_INFINITY;
    float bestDx = Float.POSITIVE_INFINITY;
    for (Field field : entries) {
      ScopeViewport.Bounds box = field.parent.bounds(field.el, clipped);
      if (clipped && !box.visible()) {
        continue;
      }
      float dx = box.dx(x);
      float dy = box.dy(y);
      if (dy < bestDy || dy == bestDy && dx < bestDx) {
        bestDy = dy;
        bestDx = dx;
        best = field;
      }
    }
    return best;
  }

  private void collect(
      El el,
      FieldCursor pos,
      Object id,
      RowOrdinals ordinals,
      boolean shown,
      ScopeViewport parent) {
    if (!numbered(el)) {
      return;
    }
    shown &= el.isPlaced() && el.opacity() != 0;
    if (el == list) {
      rows(shown, inside(el, parent));
      pos.afterList();
      return;
    }
    if (isScopeFieldCandidate(el)) {
      // A hidden field keeps its ordinal.
      int ordinal = ordinals != null ? ordinals.ordinal(id) : pos.field++;
      if (shown && el.editor() != null) {
        entries.add(new Field(el, pos.row, ordinal, id, parent));
      }
    }
    boolean nested = el.isVirtualList() && ScopePosition.inRows(pos.row);
    if (nested) {
      countRows(el, pos, 0, el.firstRow());
    }
    List<El> children = el.children();
    if (!children.isEmpty()) {
      ScopeViewport inside = inside(el, parent);
      if (nested && el.spansRows() && id == null) {
        nestedRows(el, pos, shown, inside);
      } else {
        children(el, pos, id, ordinals, shown, inside);
      }
    }
    if (nested) {
      countRows(el, pos, el.firstRow() + children.size(), el.rowCount());
    }
  }

  private static ScopeViewport inside(El el, ScopeViewport parent) {
    return parent == null ? null : parent.inside(el);
  }

  private void children(
      El el,
      FieldCursor pos,
      Object id,
      RowOrdinals ordinals,
      boolean shown,
      ScopeViewport parent) {
    List<El> children = el.children();
    Object[] childIds = id == null ? null : Animator.childIds(el, id);
    for (int i = 0; i < children.size(); i++) {
      Object childId = childIds == null ? null : childIds[i];
      collect(children.get(i), pos, childId, ordinals, shown, parent);
    }
  }

  private void rows(boolean shown, ScopeViewport parent) {
    for (int i = 0; i < list.children().size(); i++) {
      int row = list.firstRow() + i;
      Object id = listId == null ? null : Animator.row(listId, row);
      RowOrdinals ordinals =
          listId != null && resolveRow.test(row) ? scopes.rowOrdinals(list, listId, row) : null;
      collect(list.children().get(i), new FieldCursor(row, 0), id, ordinals, shown, parent);
    }
  }

  /** Nested rows share the surrounding row's field numbers, including columns out of view. */
  private void nestedRows(El el, FieldCursor pos, boolean shown, ScopeViewport parent) {
    for (int i = 0; i < el.children().size(); i++) {
      int row = el.firstRow() + i;
      Object id = Animator.row(null, row);
      El built = el.children().get(i);
      RowOrdinals ordinals = scopes.ordinalsIn(el.rowElement(row), id, built, pos.field);
      collect(built, pos, id, ordinals, shown, parent);
      pos.field = ordinals.next();
    }
  }

  private void countRows(El el, FieldCursor pos, int from, int to) {
    for (int row = from; row < to; row++) {
      pos.field += scopes.fieldsInRow(el, row);
    }
  }
}
