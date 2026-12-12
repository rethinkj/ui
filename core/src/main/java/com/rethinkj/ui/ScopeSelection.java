package com.rethinkj.ui;

import java.util.Objects;

/**
 * A selection inside one {@link El#selectionScope}, stored as {@link ScopePosition}s so it
 * survives virtual list rows that leave and return and tracks outside-row fields by identity.
 */
final class ScopeSelection {
  final Object scopeId;
  ScopePosition anchorFrom;
  ScopePosition anchorTo;
  ScopePosition end;
  Object listId;
  int rowsVersion;
  final Object anchorRowKey;
  final Object endRowKey;
  final Object anchorFieldId;
  final Object endFieldId;
  // The selected text, its occurrence in its row, the row's number of fields and the text and
  // within-row identity of the field it starts in, recorded when first told (new endpoints make a
  // new selection) so a row whose fields reshape (a paragraph becoming a table) still finds the
  // same text; "" when skipped.
  String text;
  int occurrence;
  int fields;
  String field;
  Object fieldId;
  Nest anchorNest; // where anchorFrom and anchorTo lie in a list in their row, or null
  Nest endNest;

  ScopeSelection(
      Object scopeId,
      ScopePosition anchorFrom,
      ScopePosition anchorTo,
      ScopePosition end,
      Object listId,
      int rowsVersion,
      Object anchorRowKey,
      Object endRowKey,
      Object anchorFieldId,
      Object endFieldId) {
    this.scopeId = scopeId;
    this.anchorFrom = anchorFrom;
    this.anchorTo = anchorTo;
    this.end = end;
    this.listId = listId;
    this.rowsVersion = rowsVersion;
    this.anchorRowKey = anchorRowKey;
    this.endRowKey = endRowKey;
    this.anchorFieldId = anchorFieldId;
    this.endFieldId = endFieldId;
  }

  ScopePosition start() {
    return end.compareTo(anchorFrom) < 0 ? end : anchorFrom;
  }

  ScopePosition finish() {
    return end.compareTo(anchorTo) > 0 ? end : anchorTo;
  }

  boolean forward() {
    return end.compareTo(anchorFrom) >= 0;
  }

  boolean hasSelection() {
    return start().compareTo(finish()) < 0;
  }

  boolean covers(int row, int field) {
    if (field < 0 || !hasSelection()) {
      return false;
    }
    return start().compareField(row, field) >= 0 && finish().compareField(row, field) <= 0;
  }

  /** The part of a field to highlight, in drag order. Copy reads it in text order. */
  record Range(int anchor, int caret) {
    int from() {
      return Math.min(anchor, caret);
    }

    int to() {
      return Math.max(anchor, caret);
    }
  }

  /** The selection in one field, or null outside it. */
  Range rangeFor(int row, int field, int length) {
    if (!covers(row, field)) {
      return null;
    }
    ScopePosition first = start();
    ScopePosition last = finish();
    int from = first.compareField(row, field) == 0 ? Math.clamp(first.offset(), 0, length) : 0;
    int to = last.compareField(row, field) == 0 ? Math.clamp(last.offset(), from, length) : length;
    return forward() ? new Range(from, to) : new Range(to, from);
  }

  boolean sameEndpoints(ScopeSelection other) {
    return other != null
        && scopeId.equals(other.scopeId)
        && anchorFrom.equals(other.anchorFrom)
        && anchorTo.equals(other.anchorTo)
        && end.equals(other.end)
        && Objects.equals(anchorFieldId, other.anchorFieldId)
        && Objects.equals(endFieldId, other.endFieldId);
  }

  /**
   * An endpoint in a row of a keyed list inside a row of a scope's list: that list's heights at a
   * version, the key of its row and the ordinal of the field within that row.
   */
  record Nest(RowHeights heights, int version, Object key, int field) {
    boolean moved() {
      return heights.version() != version;
    }
  }
}
