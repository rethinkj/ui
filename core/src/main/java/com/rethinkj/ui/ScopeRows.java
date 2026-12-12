package com.rethinkj.ui;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;

/** Text and field counts read by selection scopes across builds of a keyed, versioned list. */
final class ScopeRows {
  private final IntFunction<?> version;
  private final Map<Object, Row> rows = new HashMap<>();

  ScopeRows(IntFunction<?> version) {
    this.version = version;
  }

  /** A removed key may later identify a different row, even with the same version. */
  void dropRemoved(Object[] keys, int[] movedTo) {
    if (!rows.isEmpty()) {
      for (int i = 0; i < keys.length; i++) {
        if (movedTo[i] < 0) {
          rows.remove(keys[i]);
        }
      }
    }
  }

  /** Capture versions in the view's context, alongside the row builder that will read them. */
  Snapshot snapshot(Object[] keys) {
    return new Snapshot(keys);
  }

  final class Snapshot {
    private final Object[] keys;
    private final Object[] versions;

    private Snapshot(Object[] keys) {
      this.keys = keys;
      versions = new Object[keys.length];
      for (int i = 0; i < keys.length; i++) {
        versions[i] = version.apply(i);
      }
    }

    Row row(int index) {
      Object key = keys[index];
      Row row = rows.get(key);
      if (row == null || !Objects.equals(row.version, versions[index])) {
        row = new Row(versions[index]);
        rows.put(key, row);
      }
      return row;
    }
  }

  /** Texts for a scope's own rows and counts for nested lists are read independently. */
  static final class Row {
    private final Object version;
    List<String> texts;
    Integer fieldCount;

    private Row(Object version) {
      this.version = version;
    }
  }
}
