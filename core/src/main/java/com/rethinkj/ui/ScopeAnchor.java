package com.rethinkj.ui;

import java.util.Objects;

/**
 * The fixed end of a scope selection or a drag. A word or line press anchors the whole range
 * from one position to the other in the same field. The drag keeps its original anchor when the
 * reported selection moves to a match in a reshaped row.
 */
record ScopeAnchor(
    Object scopeId,
    Object listId,
    int rowsVersion,
    ScopePosition from,
    ScopePosition to,
    Object rowKey,
    Object fieldId) {

  static ScopeAnchor in(
      Object scopeId,
      Object listId,
      El list,
      ScopePosition from,
      ScopePosition to,
      Object fieldId) {
    return new ScopeAnchor(
        scopeId,
        listId,
        list == null ? 0 : list.rowsVersion(),
        from,
        to,
        from.rowKey(list),
        fieldId);
  }

  SelectionRange offsets() {
    return new SelectionRange(from.offset(), to.offset());
  }

  /** Anchor the selection at a single position, as a Shift press does. */
  ScopeAnchor at(ScopePosition position) {
    return new ScopeAnchor(scopeId, listId, rowsVersion, position, position, rowKey, fieldId);
  }

  /** When the field moves, both ends of a word or line move with it. */
  ScopeAnchor movedTo(ScopePosition position) {
    if (from.equals(position)) {
      return this;
    }
    ScopePosition last = new ScopePosition(position.row(), position.field(), to.offset());
    return new ScopeAnchor(scopeId, listId, rowsVersion, position, last, rowKey, fieldId);
  }

  ScopeAnchor followField(El tree) {
    ScopePosition position = ScopeTraversal.follow(tree, scopeId, fieldId, from);
    return position == null ? null : movedTo(position);
  }

  /** An anchor outside the rows can extend into a replacement list. Inside, it needs its row. */
  ScopeAnchor followRows(El list, Object currentId) {
    if (!Objects.equals(listId, currentId)) {
      if (listId != null && from.inRows()) {
        return null;
      }
      return new ScopeAnchor(
          scopeId, currentId, list == null ? 0 : list.rowsVersion(), from, to, rowKey, fieldId);
    }
    if (listId == null) {
      return this;
    }
    int version = list.rowsVersion();
    ScopePosition position = from.followRow(list, rowKey, version != rowsVersion);
    if (position == null) {
      return null;
    }
    return version == rowsVersion
        ? this
        : new ScopeAnchor(
            scopeId, listId, version, position, to.inRow(position.row()), rowKey, fieldId);
  }
}
