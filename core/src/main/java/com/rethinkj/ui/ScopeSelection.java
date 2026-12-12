package com.rethinkj.ui;

import java.util.Objects;

/**
 * A selection inside one {@link El#selectionScope}, stored as {@link ScopePosition}s so it
 * survives virtual list rows that leave and return and tracks outside-row fields by identity.
 */
final class ScopeSelection {
  ScopeAnchor anchor;
  ScopePosition end;
  private final Object endRowKey;
  private final Object endFieldId;
  private RowMatch match;

  Nest anchorNest;
  Nest endNest;

  ScopeSelection(ScopeAnchor anchor, ScopePosition end, Object endRowKey, Object endFieldId) {
    this.anchor = anchor;
    this.end = end;
    this.endRowKey = endRowKey;
    this.endFieldId = endFieldId;
  }

  Object scopeId() {
    return anchor.scopeId();
  }

  Object listId() {
    return anchor.listId();
  }

  /** A retained range needs stable keys to avoid following an unrelated replacement row. */
  boolean hasUnkeyedRow() {
    return (anchor.from().inRows() && anchor.rowKey() == null)
        || (end.inRows() && endRowKey == null);
  }

  boolean followFields(El tree) {
    ScopeAnchor first = anchor.followField(tree);
    ScopePosition last = ScopeTraversal.follow(tree, scopeId(), endFieldId, end);
    if (first == null || last == null) {
      return false;
    }
    anchor = first;
    end = last;
    return true;
  }

  boolean followRows(El list, Object currentId) {
    ScopeAnchor first = anchor.followRows(list, currentId);
    if (first == null) {
      return false;
    }
    if (end.inRows() && listId() != null) {
      if (!listId().equals(currentId)) {
        return false;
      }
      ScopePosition last =
          end.followRow(list, endRowKey, first.rowsVersion() != anchor.rowsVersion());
      if (last == null) {
        return false;
      }
      end = last;
    }
    anchor = first;
    return true;
  }

  ScopePosition start() {
    return end.compareTo(anchor.from()) < 0 ? end : anchor.from();
  }

  ScopePosition finish() {
    return end.compareTo(anchor.to()) > 0 ? end : anchor.to();
  }

  boolean forward() {
    return end.compareTo(anchor.from()) >= 0;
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

  /** The scope offsets reported to {@link El#onSelect}, in drag order. */
  Range offsets(ScopeIndex index) {
    return new Range(index.offset(forward() ? anchor.from() : anchor.to()), index.offset(end));
  }

  void resetTracking() {
    match = null;
  }

  /**
   * Follows a selection in one keyed row when its fields reshape, for example when a paragraph
   * becomes a table. Returns true if the endpoints moved to the same occurrence of the text.
   */
  boolean trackInRow(ScopeTraversal scopes, El list, ScopeIndex index, Range range) {
    if (match == RowMatch.SKIPPED) {
      return false;
    }
    if (!anchor.from().inRows() || anchor.from().row() != end.row() || anchor.rowKey() == null) {
      if (match == null) {
        match = RowMatch.SKIPPED;
      }
      return false;
    }
    ScopeIndex.RowSpan row = index.rowSpan(anchor.from().row());
    if (row == null) {
      return false;
    }
    if (match == null && !row.contains(range.from(), range.to())) {
      match = RowMatch.SKIPPED;
      return false;
    }
    ScopePosition start = start();
    String field = index.fieldText(start);
    Object id = scopes.fieldIdInRow(list, start);
    if (match != null && !match.stillInField(id, field, row)) {
      return moveToMatch(scopes, list, index, row);
    }
    String selected =
        match == null ? index.text().substring(range.from(), range.to()) : match.selected();
    Object knownId = id == null && match != null ? match.fieldId() : id;
    int before = row.occurrencesBefore(selected, range.from());
    match = new RowMatch(selected, before, row.fields(), field, knownId);
    return false;
  }

  private boolean moveToMatch(
      ScopeTraversal scopes, El list, ScopeIndex index, ScopeIndex.RowSpan row) {
    int found = row.occurrence(match.selected(), match.occurrence());
    if (found < 0) {
      return false;
    }
    int finish = found + match.selected().length();
    ScopePosition first = index.position(index.fieldAt(found), found);
    ScopePosition last = index.position(index.fieldAt(finish), finish);
    match = new RowMatch(
        match.selected(),
        match.occurrence(),
        row.fields(),
        index.fieldText(first),
        scopes.fieldIdInRow(list, first));
    boolean forwards = forward();
    anchor = anchor.at(forwards ? first : last);
    end = forwards ? last : first;
    return true;
  }

  /** The same text can occur more than once, even in the same field of a row. */
  private record RowMatch(
      String selected, int occurrence, int fields, String field, Object fieldId) {
    static final RowMatch SKIPPED = new RowMatch("", 0, 0, null, null);

    boolean stillInField(Object id, String text, ScopeIndex.RowSpan row) {
      boolean sameField = fieldId == null || id == null || id.equals(fieldId);
      return sameField && (fields == row.fields() || (text != null && text.equals(field)));
    }
  }

  /** A selection in drag order. Copy reads it in text order. */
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
        && scopeId().equals(other.scopeId())
        && anchor.from().equals(other.anchor.from())
        && anchor.to().equals(other.anchor.to())
        && end.equals(other.end)
        && Objects.equals(anchor.fieldId(), other.anchor.fieldId())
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
