package com.rethinkj.ui.diagram.er;

import java.util.List;
import java.util.Objects;

/**
 * An index of a {@link Table}, from the rows of {@code DatabaseMetaData.getIndexInfo} with one
 * {@code INDEX_NAME}.
 *
 * @param name the index's name
 * @param columns the indexed column names or expressions as text, in key order
 * @param unique whether the index requires distinct values; a foreign key that holds all its
 *     columns is drawn unique. A partial index, with a {@code WHERE}, does not make its columns
 *     unique in the whole table: give it as not unique
 */
public record Index(String name, List<String> columns, boolean unique) {

  public Index {
    Objects.requireNonNull(name, "name");
    columns = List.copyOf(columns);
    if (columns.isEmpty()) {
      throw new IllegalArgumentException("an index needs at least one column");
    }
  }
}
