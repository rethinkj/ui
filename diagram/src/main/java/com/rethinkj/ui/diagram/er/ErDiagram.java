package com.rethinkj.ui.diagram.er;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;
import static com.rethinkj.ui.El.text;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.Shadow;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.WindowState;
import com.rethinkj.ui.diagram.Canvas;
import com.rethinkj.ui.diagram.Canvas.Edge;
import com.rethinkj.ui.diagram.Canvas.Emphasis;
import com.rethinkj.ui.diagram.Canvas.Marker;
import com.rethinkj.ui.diagram.Canvas.Node;
import com.rethinkj.ui.diagram.Canvas.Port;
import com.rethinkj.ui.diagram.DiagramTexts;
import com.rethinkj.ui.diagram.LayeredLayout;
import com.rethinkj.ui.kit.Button;
import com.rethinkj.ui.kit.Icon;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Segmented;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.TextField;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Tooltip;
import com.rethinkj.ui.text.Font;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;

/**
 * An entity relationship diagram of a database's schemas on a {@link Canvas}, below a bar with a
 * filter, the mode of all tables and the actions that fit and arrange them. The app fills plain
 * records from its catalog and keeps a {@link State}:
 *
 * <pre>{@code
 * erDiagram(state.diagram, state.schemas, state::saveLayout, state::openTable).grow(1);
 * }</pre>
 *
 * <p>Each table is a card: a header with its name and a chevron that switches its mode, and a row for
 * each column with the key icon in the warning color for the primary key, the link icon for a
 * foreign key, {@code UQ} for a unique column, and the type, muted, with {@code ?} after it where
 * the column may be null. A row's tooltip shows its default and its foreign keys with their ON
 * DELETE. In {@link Mode#ALL}, a table's {@linkplain Index indexes} follow its columns under a
 * divider, each with its name, {@code UQ} when unique, and its columns. A table shows all columns,
 * only its keys with a row {@code +n columns} that shows the rest, or only its header ({@link
 * Mode}). Zoomed out below {@link ErStyle#skeleton}, the rows are bars, and below {@link
 * ErStyle#names} a table shows only its name. Each named schema has a frame around its tables, and
 * the filter hides the tables whose names do not contain it.
 *
 * <p>Each foreign key is an edge from the row of its first column to the row of the first column
 * it refers to, or to the header of a table that does not show that row. Its crow's foot at the
 * table that refers is {@code ||} where the key is unique, as it holds the whole primary key, a
 * unique column or all columns of a unique {@linkplain Index index}, and {@code |<} otherwise; at the table referred to, it is {@code ||} where the key is not
 * null and {@code o|} where it may be.
 *
 * <p>A press on a table selects it, a press on empty space clears the selection: the selected table
 * is outlined in the accent, its edges and the rows at their ends stand out, and the tables it is
 * not related to are dimmed by mixing their colors towards the canvas's. A double press on a table
 * opens it: it tells the app's {@code onOpen} handler the table's key. Dragging a table moves and
 * pins it. While the canvas has the focus, the arrow keys select the nearest table in their
 * direction, Shift and an arrow move the selected table by {@link ErStyle#nudge} and pin it, Enter
 * switches its mode as the chevron does, Space opens the selected table as a double press does,
 * Escape clears the selection, and {@code ]} and {@code [} step forward and back through the tables
 * it is related to; {@code +}, {@code -}, {@code 0}, the wheel and Control+wheel pan and zoom as on
 * any canvas.
 *
 * <p>Tables that are not pinned are placed by {@link LayeredLayout}, each schema on its own: at
 * first, when a table comes, goes or changes its height, as with its mode or its columns, and with
 * the action Arrange; the filter does not move them. Arrange all unpins every table first; both
 * fit the view to the tables. The app keeps the pins and the tables' modes as plain values: it
 * gives them back with {@link State#pins(Map)} and {@link State#modes(Mode, Map)}, and {@code
 * onLayout} runs on each change so the app can read {@link State#pins()}, {@link State#mode()} and
 * {@link State#modes()}.
 *
 * <p>In a tree dump the canvas is {@code role=graphics-document} labeled {@link
 * DiagramTexts#erDiagram}, each table {@code role=graphics-object} with its key, {@code
 * schema.table}, and a label such as {@code order, 6 columns, references customer, address}, each
 * column {@code role=listitem} with a label such as {@code id, bigint, primary key}, each index
 * {@code role=listitem} with a label such as {@code order_customer_idx, customer_id}, each schema's
 * frame {@code role=group} with the key {@code schema/}, and each foreign key {@code
 * role=graphics-symbol} with its name.
 *
 * <p>Limits: tables are {@link ErStyle#width} wide, and a long name or type is shortened with an
 * ellipsis. A pinned table stays where it is, also where a table beside it grows over it.
 */
public final class ErDiagram {

  private ErDiagram() {}

  /** How much of a table shows. */
  public enum Mode {
    /** Every column, and the table's indexes where it has any. */
    ALL,
    /** The columns of its primary and foreign keys, and a row that counts the others. */
    KEYS,
    /** Only its header, with the number of columns. */
    COLLAPSED
  }

  /** Where the user put a table, its top left in diagram coordinates. */
  public record Pin(double x, double y) {

    public Pin {
      if (!Double.isFinite(x) || !Double.isFinite(y)) {
        throw new IllegalArgumentException("a pin must be finite, was " + x + ", " + y);
      }
    }
  }

  /**
   * What a diagram shows apart from its schemas: the viewport, the modes, the filter, the selection
   * and where each table lies. The app keeps one per diagram and may change it, as the diagram does
   * on input. Tables are named by their keys, as {@link ErDiagram#key(String, String)} gives them:
   * {@code schema.table}, or the table's name alone in a schema without a name, with a part that
   * contains a {@code .} or starts with {@code "} in double quotes.
   */
  public static final class State {

    private final Canvas.Viewport viewport = new Canvas.Viewport();
    private Mode mode = Mode.ALL;
    private final Map<String, Mode> modes = new HashMap<>();
    private String filter = "";
    private String selected;
    // Where each table lies, pinned or placed by the layout.
    private final Map<String, Place> places = new HashMap<>();
    private boolean arrangeDue = true;
    // The height of each table and their width when they were last arranged, to arrange them
    // again when one changes.
    private Map<String, Float> arranged = Map.of();
    private float width;
    // The filter of the last build, as it matches, and the keys of the tables it showed.
    private String shownFilter = "";
    private Set<String> shown = Set.of();
    // The table that ] and [ step around, and the index of the one they stepped to.
    private String followed;
    private int follow;
    // The table whose card the last press went down on, null after a press anywhere else, as on
    // its mode controls: only a double press that began on the same card opens it.
    private String pressed;
    // Version counters and caches reused across pan, zoom, selection and drag builds.
    private long modeVersion;
    private long placeVersion;
    private boolean prunePlaces;
    private ModelCache modelCache;
    private FilterCache filterCache;
    private GeometryCache geometryCache;
    private SelectionCache selectionCache;

    /** A state that fits the whole diagram in. */
    public State() {
      viewport.fit();
    }

    /** The part of the diagram the canvas shows. */
    public Canvas.Viewport viewport() {
      return viewport;
    }

    /** The mode of all tables, unless one has its own. */
    public Mode mode() {
      return mode;
    }

    /** Shows all tables in this mode, also those that had their own. */
    public void mode(Mode mode) {
      Objects.requireNonNull(mode, "mode");
      if (this.mode != mode || !modes.isEmpty()) {
        this.mode = mode;
        modes.clear();
        modeVersion++;
      }
    }

    /** The mode of the table with this key. */
    public Mode mode(String table) {
      return modes.getOrDefault(table, mode);
    }

    /** Shows the table with this key in this mode. */
    public void mode(String table, Mode mode) {
      Objects.requireNonNull(mode, "mode");
      if (mode == this.mode) {
        if (modes.remove(table) != null) {
          modeVersion++;
        }
      } else {
        if (modes.put(table, mode) != mode) {
          modeVersion++;
        }
      }
    }

    /**
     * The tables that have a mode of their own, by their keys. Modes of tables that are gone are
     * dropped at the next build.
     */
    public Map<String, Mode> modes() {
      return new LinkedHashMap<>(modes);
    }

    /**
     * Sets the mode of all tables and replaces the modes of the tables that have one of their own,
     * as the app kept them.
     */
    public void modes(Mode all, Map<String, Mode> modes) {
      Objects.requireNonNull(all, "all");
      Objects.requireNonNull(modes, "modes");
      Map<String, Mode> own = new HashMap<>();
      modes.forEach((table, mode) -> {
        Objects.requireNonNull(table, "table");
        Objects.requireNonNull(mode, "mode");
        if (mode != all) {
          own.put(table, mode);
        }
      });
      this.mode = all;
      this.modes.clear();
      this.modes.putAll(own);
      modeVersion++;
    }

    /** The text that the names of the tables shown contain, ignoring case; empty for all. */
    public String filter() {
      return filter;
    }

    /**
     * Shows only the tables whose names contain this text. Where that hides a table shown before,
     * the next build pans to the first table left, if it lies outside the view.
     */
    public void filter(String filter) {
      this.filter = Objects.requireNonNull(filter, "filter");
    }

    /** The key of the selected table, null for none. */
    public String selected() {
      return selected;
    }

    /** Selects the table with this key, or none for null. */
    public void select(String table) {
      selected = table;
      followed = null;
    }

    /**
     * The tables the user put somewhere, by their keys. Pins of tables that are gone are dropped
     * at the next build.
     */
    public Map<String, Pin> pins() {
      Map<String, Pin> pins = new LinkedHashMap<>();
      places.forEach((table, place) -> {
        if (place.pinned) {
          pins.put(table, new Pin(place.x, place.y));
        }
      });
      return pins;
    }

    /**
     * Pins the tables to these places, as the app kept them, and unpins the others, which are
     * arranged again.
     */
    public void pins(Map<String, Pin> pins) {
      places.values().removeIf(place -> place.pinned);
      pins.forEach((table, pin) -> places.put(table, new Place(pin.x(), pin.y(), true)));
      arrangeDue = true;
      prunePlaces = true;
      placeVersion++;
    }

    /** Places the tables that are not pinned anew and fits the view to them, in the next build. */
    public void arrange() {
      arrangeDue = true;
      viewport.fit();
    }

    /** Unpins all tables, places them anew and fits the view to them, in the next build. */
    public void arrangeAll() {
      places.clear();
      arrangeDue = true;
      placeVersion++;
      viewport.fit();
    }
  }

  private record Place(double x, double y, boolean pinned) {}

  private record ColumnKey(String table, String column) {}

  /** Cached model of the schemas at a given mode set, style and texts. */
  private static final class ModelCache {
    final List<Schema> schemas;
    final ErStyle style;
    final DiagramTexts texts;
    final long modeVersion;
    final Map<String, Shown> tables;
    final Map<String, String> frameKeys;

    ModelCache(
        List<Schema> schemas,
        ErStyle style,
        DiagramTexts texts,
        long modeVersion,
        Map<String, Shown> tables,
        Map<String, String> frameKeys) {
      this.schemas = schemas;
      this.style = style;
      this.texts = texts;
      this.modeVersion = modeVersion;
      this.tables = tables;
      this.frameKeys = frameKeys;
    }

    boolean matches(List<Schema> schemas, ErStyle style, DiagramTexts texts, long modeVersion) {
      return this.modeVersion == modeVersion
          && this.texts == texts
          && this.style.equals(style)
          && sameSchemas(this.schemas, schemas);
    }

    private static boolean sameSchemas(List<Schema> cached, List<Schema> given) {
      if (cached == given) {
        return true;
      }
      int n = cached.size();
      if (n != given.size()) {
        return false;
      }
      for (int i = 0; i < n; i++) {
        if (cached.get(i) != given.get(i)) {
          return false;
        }
      }
      return true;
    }
  }

  /** Tables and relations visible under a normalized filter. */
  private static final class FilterCache {
    final ModelCache model;
    final String filter;
    final Map<String, Shown> shown;
    final List<Relation> visibleRelations;

    FilterCache(
        ModelCache model,
        String filter,
        Map<String, Shown> shown,
        List<Relation> visibleRelations) {
      this.model = model;
      this.filter = filter;
      this.shown = shown;
      this.visibleRelations = visibleRelations;
    }
  }

  /** Nodes and schema frames at a given placement version. */
  private static final class GeometryCache {
    final FilterCache filtered;
    final long placeVersion;
    final List<Node> nodes;
    final List<Node> frames;
    final Map<String, Integer> frameSizes;
    final Map<String, String> frameSchemas;

    GeometryCache(
        FilterCache filtered,
        long placeVersion,
        List<Node> nodes,
        List<Node> frames,
        Map<String, Integer> frameSizes,
        Map<String, String> frameSchemas) {
      this.filtered = filtered;
      this.placeVersion = placeVersion;
      this.nodes = nodes;
      this.frames = frames;
      this.frameSizes = frameSizes;
      this.frameSchemas = frameSchemas;
    }
  }

  /** Edges, related tables and highlighted columns for a given selection. */
  private static final class SelectionCache {
    final FilterCache filtered;
    final String selectedKey;
    final Shown selected;
    final Set<Shown> related;
    final Set<ColumnKey> lit;
    final List<Edge> edges;

    SelectionCache(
        FilterCache filtered,
        String selectedKey,
        Shown selected,
        Set<Shown> related,
        Set<ColumnKey> lit,
        List<Edge> edges) {
      this.filtered = filtered;
      this.selectedKey = selectedKey;
      this.selected = selected;
      this.related = related;
      this.lit = lit;
      this.edges = edges;
    }
  }

  /** A table as the diagram shows it. */
  private static final class Shown {
    final String key;
    final String schema;
    final Table table;
    final String lowerName;
    final Mode mode;
    final List<Column> rows;
    final int hidden;
    final List<Index> indexes;
    final float height;
    final Map<String, List<ForeignKey>> foreignKeysByColumn;
    final Map<String, Float> rowCenterY;
    final boolean allColumnsKeys;
    final List<Relation> out = new ArrayList<>();
    final List<Relation> in = new ArrayList<>();
    String label;

    Shown(String key, String schema, Table table, Mode mode, ErStyle style) {
      this.key = key;
      this.schema = schema;
      this.table = table;
      this.lowerName = table.name().toLowerCase(Locale.ROOT);
      this.mode = mode;
      List<ForeignKey> fks = table.foreignKeys();
      if (fks.isEmpty()) {
        foreignKeysByColumn = Map.of();
      } else {
        Map<String, List<ForeignKey>> byCol = new HashMap<>();
        for (ForeignKey fk : fks) {
          for (String col : fk.columns()) {
            byCol.computeIfAbsent(col, k -> new ArrayList<>(1)).add(fk);
          }
        }
        foreignKeysByColumn = byCol;
      }
      boolean allKeys = true;
      for (Column c : table.columns()) {
        if (!isKeyColumn(c)) {
          allKeys = false;
          break;
        }
      }
      this.allColumnsKeys = allKeys;
      rows = switch (mode) {
        case ALL -> table.columns();
        case KEYS -> {
          List<Column> keyRows = new ArrayList<>();
          for (Column c : table.columns()) {
            if (isKeyColumn(c)) {
              keyRows.add(c);
            }
          }
          yield keyRows;
        }
        case COLLAPSED -> List.of();
      };
      hidden = mode == Mode.KEYS ? table.columns().size() - rows.size() : 0;
      indexes = mode == Mode.ALL ? table.indexes() : List.of();
      height = style.header() + (rows.size() + (hidden > 0 ? 1 : 0) + indexes.size()) * style.row();
      if (rows.isEmpty()) {
        rowCenterY = Map.of();
      } else {
        Map<String, Float> ys = HashMap.newHashMap(rows.size());
        for (int i = 0; i < rows.size(); i++) {
          ys.putIfAbsent(rows.get(i).name(), style.header() + i * style.row() + style.row() / 2);
        }
        rowCenterY = ys;
      }
    }

    boolean isKeyColumn(Column column) {
      return column.primaryKey() || foreignKeysByColumn.containsKey(column.name());
    }

    List<ForeignKey> foreignKeysOf(String column) {
      return foreignKeysByColumn.getOrDefault(column, List.of());
    }

    /** The middle of the column's row, or of the header where it shows none. */
    float y(String column, ErStyle style) {
      Float y = rowCenterY.get(column);
      return y != null ? y : style.header() / 2;
    }

    /** The other tables of its relations: those it refers to, then those that refer to it. */
    List<Shown> related() {
      Set<Shown> related = new LinkedHashSet<>();
      out.forEach(relation -> related.add(relation.parent));
      in.forEach(relation -> related.add(relation.child));
      related.remove(this);
      return List.copyOf(related);
    }
  }

  /** A foreign key between two tables of the diagram, with its normal-emphasis edge prebuilt. */
  private static final class Relation {
    final String key;
    final Shown child;
    final ForeignKey foreignKey;
    final Shown parent;
    final Edge normalEdge;

    Relation(String key, Shown child, ForeignKey foreignKey, Shown parent, Edge normalEdge) {
      this.key = key;
      this.child = child;
      this.foreignKey = foreignKey;
      this.parent = parent;
      this.normalEdge = normalEdge;
    }

    Edge withEmphasis(Emphasis emphasis) {
      if (emphasis == Emphasis.NORMAL) {
        return normalEdge;
      }
      return new Edge(
          normalEdge.key(),
          normalEdge.label(),
          normalEdge.from(),
          normalEdge.to(),
          normalEdge.fromMarker(),
          normalEdge.toMarker(),
          emphasis,
          normalEdge.description());
    }
  }

  /**
   * The key that names a table in {@link State} and in a tree dump: {@code schema.table}, or the
   * table's name alone where the schema's name is empty. A part that contains a {@code .} or starts
   * with {@code "} is written in double quotes, with any {@code "} inside doubled, so {@code key("a",
   * "b.c")} is {@code a."b.c"}.
   */
  public static String key(String schema, String table) {
    return schema.isEmpty() ? quote(table) : quote(schema) + "." + quote(table);
  }

  /** Quotes a schema or table name as SQL does where a dot or leading quote would collide. */
  private static String quote(String name) {
    if (name.indexOf('.') >= 0 || name.startsWith("\"")) {
      return "\"" + name.replace("\"", "\"\"") + "\"";
    }
    return name;
  }

  private static String normalize(String filter) {
    return filter.strip().toLowerCase(Locale.ROOT);
  }

  /**
   * Whether a foreign key of a table is unique: where its columns hold the whole primary key, a
   * column unique by itself or all columns of a unique index, as each of these is unique alone.
   */
  static boolean unique(Table table, ForeignKey foreignKey) {
    List<String> columns = foreignKey.columns();
    boolean hasPk = false;
    boolean allPkInFk = true;
    for (Column column : table.columns()) {
      if (column.primaryKey()) {
        hasPk = true;
        if (!columns.contains(column.name())) {
          allPkInFk = false;
        }
      }
      if (column.unique() && columns.contains(column.name())) {
        return true;
      }
    }
    if (hasPk && allPkInFk) {
      return true;
    }
    for (Index index : table.indexes()) {
      if (index.unique() && columns.containsAll(index.columns())) {
        return true;
      }
    }
    return false;
  }

  private static boolean named(ForeignKey foreignKey) {
    return foreignKey.name() != null && !foreignKey.name().isEmpty();
  }

  /** Builds or reuses the model of all schemas, tables, labels, edges and frame keys. */
  private static ModelCache model(
      List<Schema> schemas, State state, ErStyle style, DiagramTexts texts) {
    ModelCache cached = state.modelCache;
    if (cached != null && cached.matches(schemas, style, texts, state.modeVersion)) {
      return cached;
    }
    List<Schema> snapshot = List.copyOf(schemas);
    Map<String, Shown> tables = new LinkedHashMap<>();
    for (Schema schema : snapshot) {
      for (Table table : schema.tables()) {
        String key = key(schema.name(), table.name());
        Shown shown = new Shown(key, schema.name(), table, state.mode(key), style);
        if (tables.put(key, shown) != null) {
          throw new IllegalArgumentException("two tables are named " + key);
        }
      }
    }
    Set<String> used = new HashSet<>(tables.keySet());
    // The keys of named foreign keys, which no key made up for another may take.
    Set<String> names = new HashSet<>();
    for (Shown child : tables.values()) {
      for (ForeignKey foreignKey : child.table.foreignKeys()) {
        if (named(foreignKey)) {
          names.add(child.key + "/" + foreignKey.name());
        }
      }
    }
    for (Shown child : tables.values()) {
      List<ForeignKey> foreignKeys = child.table.foreignKeys();
      for (int i = 0; i < foreignKeys.size(); i++) {
        ForeignKey foreignKey = foreignKeys.get(i);
        Shown parent = tables.get(key(
            foreignKey.schema() == null ? child.schema : foreignKey.schema(), foreignKey.table()));
        if (parent != null) {
          String key = child.key + "/" + (named(foreignKey) ? foreignKey.name() : i);
          boolean own = named(foreignKey);
          while (!own && names.contains(key) || !used.add(key)) {
            key += "/" + i;
            own = false;
          }
          Edge normalEdge = buildNormalEdge(key, child, foreignKey, parent, style, texts);
          Relation relation = new Relation(key, child, foreignKey, parent, normalEdge);
          child.out.add(relation);
          parent.in.add(relation);
        }
      }
    }
    // Precompute each table's accessibility label and each schema's unique frame key.
    Set<String> taken = new HashSet<>(used);
    Map<String, String> frameKeys = new HashMap<>();
    for (Shown table : tables.values()) {
      table.label = buildTableLabel(table, texts);
      if (!table.schema.isEmpty() && !frameKeys.containsKey(table.schema)) {
        String key = table.schema + "/";
        while (!taken.add(key)) {
          key += "/";
        }
        frameKeys.put(table.schema, key);
      }
    }
    ModelCache built = new ModelCache(snapshot, style, texts, state.modeVersion, tables, frameKeys);
    state.modelCache = built;
    return built;
  }

  private static String buildTableLabel(Shown table, DiagramTexts texts) {
    StringBuilder label = new StringBuilder(table.table.name())
        .append(", ")
        .append(texts.columns(table.table.columns().size()));
    if (!table.out.isEmpty()) {
      Set<String> refs = new LinkedHashSet<>();
      for (Relation r : table.out) {
        refs.add(r.parent.table.name());
      }
      label.append(", ").append(texts.references(String.join(", ", refs)));
    }
    if (!table.in.isEmpty()) {
      Set<String> refs = new LinkedHashSet<>();
      for (Relation r : table.in) {
        refs.add(r.child.table.name());
      }
      label.append(", ").append(texts.referencedBy(String.join(", ", refs)));
    }
    return label.toString();
  }

  private static Edge buildNormalEdge(
      String key,
      Shown childShown,
      ForeignKey foreignKey,
      Shown parentShown,
      ErStyle style,
      DiagramTexts texts) {
    Table child = childShown.table;
    boolean unique = unique(child, foreignKey);
    boolean nullable = false;
    for (String colName : foreignKey.columns()) {
      Column column = child.column(colName);
      if (column == null || column.nullable()) {
        nullable = true;
        break;
      }
    }
    String label = named(foreignKey)
        ? foreignKey.name()
        : child.name()
            + "("
            + String.join(", ", foreignKey.columns())
            + ") → "
            + parentShown.table.name()
            + "("
            + String.join(", ", foreignKey.referencedColumns())
            + ")";
    return new Edge(
        key,
        label,
        new Port(childShown.key, childShown.y(foreignKey.columns().getFirst(), style)),
        new Port(parentShown.key, parentShown.y(foreignKey.referencedColumns().getFirst(), style)),
        unique ? Marker.ONE : Marker.ONE_OR_MANY,
        nullable ? Marker.ZERO_OR_ONE : Marker.ONE,
        Emphasis.NORMAL,
        foreignKey.onDelete() == null ? null : texts.onDelete(foreignKey.onDelete()));
  }

  /**
   * Places the tables that are not pinned, when that is due, a table came, went or changed its
   * height, as with its mode or its columns, or the style changed their width.
   */
  private static void arrange(State state, Map<String, Shown> tables, ErStyle style) {
    if (!state.arrangeDue
        && style.width() == state.width
        && state.arranged.size() == tables.size()) {
      boolean same = true;
      for (Shown table : tables.values()) {
        Float h = state.arranged.get(table.key);
        if (h == null || Float.compare(h, table.height) != 0) {
          same = false;
          break;
        }
      }
      if (same) {
        return;
      }
    }
    Map<String, Float> heights = HashMap.newHashMap(tables.size());
    for (Shown table : tables.values()) {
      heights.put(table.key, table.height);
    }
    state.arranged = heights;
    state.width = style.width();
    List<Node> nodes = new ArrayList<>(tables.size());
    List<LayeredLayout.Edge> edges = new ArrayList<>();
    for (Shown table : tables.values()) {
      Place place = state.places.get(table.key);
      boolean pinned = place != null && place.pinned;
      nodes.add(new Node(
          table.key,
          null,
          pinned ? place.x : 0,
          pinned ? place.y : 0,
          style.width(),
          table.height,
          pinned));
      for (Relation r : table.out) {
        edges.add(new LayeredLayout.Edge(r.child.key, r.parent.key));
      }
    }
    for (Node node : LayeredLayout.arrange(
        nodes, edges, LayeredLayout.options().cluster(node -> tables.get(node.key()).schema))) {
      state.places.put(node.key(), new Place(node.x(), node.y(), node.pinned()));
    }
    state.arrangeDue = false;
    state.placeVersion++;
  }

  /**
   * The diagram with its bar.
   *
   * @param state what it shows, from the app's state
   * @param schemas the schemas with their tables, each table with a key of its own
   * @param onLayout run when a drag of a table ends (not when Escape cancels it), after each
   *     Shift+arrow step, on Arrange all, and whenever the user changes a table's or all tables'
   *     mode, so the app can read {@link State#pins()}, {@link State#mode()} and {@link
   *     State#modes()}; null for none
   * @param onOpen told the key of a table (as {@link State} uses it) when the user double-presses
   *     its card or presses Space while the canvas has the focus and the table is selected; null
   *     for none
   * @param actions the app's own actions at the end of the bar, such as an export
   * @throws IllegalArgumentException if two tables have the same key
   */
  public static El erDiagram(
      State state,
      List<Schema> schemas,
      Runnable onLayout,
      Consumer<String> onOpen,
      El... actions) {
    Theme theme = Theme.CURRENT.get();
    DiagramTexts texts = DiagramTexts.CURRENT.get();
    ErStyle style = ErStyle.CURRENT.get();
    ModelCache prevModel = state.modelCache;
    ModelCache model = model(schemas, state, style, texts);
    Map<String, Shown> tables = model.tables;
    if (model != prevModel || state.prunePlaces) {
      if (state.places.keySet().retainAll(tables.keySet())) {
        state.placeVersion++;
      }
      state.prunePlaces = false;
    }
    if (model != prevModel) {
      state.modes.keySet().retainAll(tables.keySet());
    }
    if (state.selected != null && !tables.containsKey(state.selected)) {
      state.select(null);
    }
    if (model != prevModel || state.arrangeDue) {
      arrange(state, tables, style);
    }
    Runnable told = onLayout == null ? () -> {} : onLayout;
    String filter = normalize(state.filter);
    Diagram diagram = new Diagram(state, model, filter, state.selected, theme, told, onOpen);
    if (!filter.equals(state.shownFilter) || (!filter.isEmpty() && diagram.nodes.isEmpty())) {
      // A change that hides a table shows the first one left; any other, or a filter without
      // match, drops a reveal still due.
      boolean hides = state.shown.stream()
          .anyMatch(key -> tables.containsKey(key) && !diagram.shown.containsKey(key));
      state.viewport.reveal(
          hides && !diagram.nodes.isEmpty() ? diagram.nodes.getFirst().key() : null);
    }
    state.shownFilter = filter;
    state.shown = diagram.shown.keySet();

    El bar = row()
        .wrap()
        .padding(theme.space().s(), theme.space().m())
        .gap(theme.space().s())
        .align(Style.Align.CENTER)
        .child(TextField.withIcon(
            TextField.textField(state.filter, texts.filterTables(), state::filter), Symbol.SEARCH))
        .child(Segmented.segmented(
            List.of(texts.allColumns(), texts.keysOnly(), texts.collapsed()),
            state.mode.ordinal(),
            index -> {
              // As with Arrange all, Escape could still take back the pin onLayout would save.
              if (state.viewport.dragging() == null) {
                state.mode(Mode.values()[index]);
                told.run();
              }
            }))
        .child(el().grow(1))
        .child(Button.button(Button.Variant.GHOST, texts.fit(), state.viewport::fit))
        .child(Button.button(Button.Variant.GHOST, texts.arrange(), state::arrange))
        .child(Button.button(Button.Variant.GHOST, texts.arrangeAll(), () -> {
          if (state.viewport.dragging() != null) {
            // Escape would put the dragged table back without telling onLayout.
            return;
          }
          state.arrangeAll();
          told.run();
        }));
    for (El action : actions) {
      bar.child(action.shrink(0));
    }
    El canvas = Canvas.canvas(
            state.viewport,
            diagram.frames,
            diagram.nodes,
            diagram.edges,
            diagram::content,
            node -> {
              state.places.put(node.key(), new Place(node.x(), node.y(), node.pinned()));
              state.placeVersion++;
              state.prunePlaces = true; // a late drag may name a table the schema since dropped
              if (state.viewport.dragging() == null) {
                told.run();
              }
            })
        .label(texts.erDiagram())
        .onPointerDown((clicks, modifiers) -> state.pressed = null) // a card has its own
        .onPressOutside(() -> state.pressed = null)
        .onPress(() -> state.select(null))
        .onKeyFirst(key -> key(diagram, key))
        .onText(typed -> follow(diagram, typed));
    String stripped = state.filter.strip();
    if (!stripped.isEmpty() && diagram.nodes.isEmpty()) {
      canvas.child(el().absolute(0, 0)
          .wFull()
          .hFull()
          .center()
          .padding(theme.space().l())
          .inert()
          .child(Label.label(Label.Variant.MUTED, texts.noTablesMatch(stripped))
              .key("note")
              .ellipsis()
              .minSize(0, 0)));
    }
    return col()
        .minSize(0, 0)
        .child(bar.shrink(0))
        .child(el().h(theme.size().stroke()).shrink(0).fill(theme.border().divider()))
        .child(canvas.grow(1).minSize(0, 0));
  }

  /**
   * The whole diagram as a PNG image, with no table selected, at a zoom of 100 % in the theme of
   * {@link Theme#CURRENT} where it is called, as {@link Canvas#png} saves a canvas. A handler runs
   * outside the view's theme, so it gives the theme again: {@code Theme.CURRENT.with(state.theme, ()
   * -> ErDiagram.png(state.diagram, state.schemas))}, and an app with a style of its own gives it
   * with {@link ErStyle#CURRENT} as well. It leaves the state as it is.
   *
   * @throws IllegalArgumentException if the image would be too large, as {@link Canvas#png} says
   */
  public static byte[] png(State live, List<Schema> schemas) {
    Theme theme = Theme.CURRENT.get();
    DiagramTexts texts = DiagramTexts.CURRENT.get();
    ErStyle style = ErStyle.CURRENT.get();
    // A copy, as the image may need an arrangement that the view does not, at another style.
    State state = new State();
    state.mode = live.mode;
    state.modes.putAll(live.modes);
    state.filter = live.filter;
    state.places.putAll(live.places);
    state.arrangeDue = live.arrangeDue;
    state.arranged = live.arranged;
    state.width = live.width;
    ModelCache model = model(schemas, state, style, texts);
    arrange(state, model.tables, style);
    Diagram diagram =
        new Diagram(state, model, normalize(state.filter), null, theme, () -> {}, null);
    return Canvas.png(
        diagram.frames,
        diagram.nodes,
        diagram.edges,
        viewport -> Canvas.canvas(
            viewport, diagram.frames, diagram.nodes, diagram.edges, diagram::content, null));
  }

  /** What one build shows: the tables the filter lets through, their edges and frames. */
  private static final class Diagram {
    final State state;
    final Map<String, Shown> tables;
    final ErStyle style;
    final Runnable onLayout;
    final Consumer<String> onOpen;
    final Theme theme;
    final DiagramTexts texts;
    final Map<String, Shown> shown;
    final Shown selected;
    final Set<Shown> related;
    // The rows at the ends of the selected table's edges, as key and column.
    final Set<ColumnKey> lit;
    final List<Node> nodes;
    final List<Edge> edges;
    final List<Node> frames;
    final Map<String, Integer> frameSizes;
    // The schema of each frame, by its key.
    final Map<String, String> frameSchemas;

    Diagram(
        State state,
        ModelCache model,
        String filter,
        String selectedKey,
        Theme theme,
        Runnable onLayout,
        Consumer<String> onOpen) {
      this.state = state;
      this.tables = model.tables;
      this.style = model.style;
      this.texts = model.texts;
      this.theme = theme;
      this.onLayout = onLayout;
      this.onOpen = onOpen;

      FilterCache filtered = state.filterCache;
      if (filtered == null || filtered.model != model || !filtered.filter.equals(filter)) {
        Map<String, Shown> visible;
        if (filter.isEmpty()) {
          visible = model.tables;
        } else {
          visible = new LinkedHashMap<>();
          for (Shown table : model.tables.values()) {
            if (table.lowerName.contains(filter)) {
              visible.put(table.key, table);
            }
          }
        }
        List<Relation> relations = new ArrayList<>();
        for (Shown table : visible.values()) {
          for (Relation relation : table.out) {
            if (visible.containsKey(relation.parent.key)) {
              relations.add(relation);
            }
          }
        }
        filtered = new FilterCache(model, filter, visible, relations);
        state.filterCache = filtered;
      }
      this.shown = filtered.shown;

      GeometryCache geometry = state.geometryCache;
      if (geometry == null
          || geometry.filtered != filtered
          || geometry.placeVersion != state.placeVersion) {
        List<Node> builtNodes = new ArrayList<>(shown.size());
        Map<String, double[]> bounds = new LinkedHashMap<>();
        Map<String, Integer> sizes = new HashMap<>();
        float width = style.width();
        for (Shown table : shown.values()) {
          Place place = state.places.get(table.key);
          Node node =
              new Node(table.key, table.label, place.x, place.y, width, table.height, place.pinned);
          builtNodes.add(node);
          if (!table.schema.isEmpty()) {
            double[] box = bounds.get(table.schema);
            if (box == null) {
              box = new double[] {
                node.x(), node.y(), node.x() + node.width(), node.y() + node.height()
              };
              bounds.put(table.schema, box);
              sizes.put(table.schema, 1);
            } else {
              if (node.x() < box[0]) box[0] = node.x();
              if (node.y() < box[1]) box[1] = node.y();
              double right = node.x() + node.width();
              double bottom = node.y() + node.height();
              if (right > box[2]) box[2] = right;
              if (bottom > box[3]) box[3] = bottom;
              sizes.put(table.schema, sizes.get(table.schema) + 1);
            }
          }
        }
        float pad = style.frame();
        float frameLabel = style.frameLabel();
        List<Node> builtFrames = new ArrayList<>(bounds.size());
        Map<String, String> schemasByFrame = HashMap.newHashMap(bounds.size());
        for (Map.Entry<String, double[]> entry : bounds.entrySet()) {
          String schema = entry.getKey();
          double[] box = entry.getValue();
          String key = model.frameKeys.get(schema);
          schemasByFrame.put(key, schema);
          builtFrames.add(new Node(
              key,
              schema + ", " + texts.tables(sizes.get(schema)),
              box[0] - pad,
              box[1] - pad - frameLabel,
              (float) (box[2] - box[0] + 2 * pad),
              (float) (box[3] - box[1] + 2 * pad + frameLabel)));
        }
        geometry = new GeometryCache(
            filtered,
            state.placeVersion,
            List.copyOf(builtNodes),
            List.copyOf(builtFrames),
            sizes,
            schemasByFrame);
        state.geometryCache = geometry;
      }
      this.nodes = geometry.nodes;
      this.frames = geometry.frames;
      this.frameSizes = geometry.frameSizes;
      this.frameSchemas = geometry.frameSchemas;

      SelectionCache selection = state.selectionCache;
      if (selection == null
          || selection.filtered != filtered
          || !Objects.equals(selection.selectedKey, selectedKey)) {
        Shown sel = selectedKey == null ? null : shown.get(selectedKey);
        Set<Shown> rel = Set.of();
        Set<ColumnKey> litCols = Set.of();
        if (sel != null) {
          rel = new HashSet<>();
          rel.add(sel);
          rel.addAll(sel.related());
          litCols = new HashSet<>();
        }
        List<Relation> relations = filtered.visibleRelations;
        List<Edge> builtEdges = new ArrayList<>(relations.size());
        for (Relation relation : relations) {
          if (sel == null) {
            builtEdges.add(relation.normalEdge);
          } else {
            boolean highlighted = relation.child == sel || relation.parent == sel;
            if (highlighted) {
              for (String c : relation.foreignKey.columns()) {
                litCols.add(new ColumnKey(relation.child.key, c));
              }
              for (String c : relation.foreignKey.referencedColumns()) {
                litCols.add(new ColumnKey(relation.parent.key, c));
              }
              builtEdges.add(relation.withEmphasis(Emphasis.HIGHLIGHTED));
            } else {
              builtEdges.add(relation.withEmphasis(Emphasis.DIMMED));
            }
          }
        }
        selection =
            new SelectionCache(filtered, selectedKey, sel, rel, litCols, List.copyOf(builtEdges));
        state.selectionCache = selection;
      }
      this.selected = selection.selected;
      this.related = selection.related;
      this.lit = selection.lit;
      this.edges = selection.edges;
    }

    /** What a table or a frame shows at this zoom. */
    El content(Node node, float zoom) {
      Shown table = shown.get(node.key());
      return table == null ? frame(node, zoom) : card(table, zoom);
    }

    /** A size of text in the diagram, which stays readable where the tables show less. */
    private float readable(float size, float zoom) {
      return size * Math.max(zoom, style.readable());
    }

    private El frame(Node node, float zoom) {
      String schema = frameSchemas.get(node.key());
      Font font = theme.type().small().font().get();
      float size = readable(theme.type().small().size(), zoom);
      float pad = theme.space().m() * zoom;
      float gap = theme.space().xs() * zoom;
      float room = node.width() * zoom - 2 * theme.size().stroke() - 2 * pad - size - gap;
      String full = schema + " · " + texts.tables(frameSizes.get(schema));
      WindowState window = WindowState.CURRENT.get();
      float scale = window.scale();
      Font shaper = window.systemFonts() ? font.withSystemFonts() : font; // as the title shows
      String title = shaper.shape(full, size, scale).width() / scale <= room ? full : schema;
      return col()
          .wFull()
          .hFull()
          .radius(theme.radius().large() * zoom)
          .border(theme.size().stroke(), theme.border().subtle())
          .child(row()
              .h(style.frameLabel() * zoom)
              .padding(0, pad)
              .gap(gap)
              .align(Style.Align.CENTER)
              .child(Icon.icon(Symbol.DATABASE, Icon.Variant.MUTED, size))
              .child(text(title)
                  .font(font)
                  .fontSize(size)
                  .color(theme.text().muted())
                  .ellipsis()
                  .minSize(0, 0)));
    }

    /** Selects a table pressed on its mode controls, which a double press does not open. */
    private void pressControl(Shown table) {
      state.select(table.key);
      state.pressed = null;
    }

    private El card(Shown table, float zoom) {
      boolean dimmed = selected != null && !related.contains(table);
      int window = theme.surface().window();
      IntUnaryOperator tone =
          dimmed ? color -> Colors.mix(color, window, style.dimming()) : color -> color;
      El card = col()
          .wFull()
          .hFull()
          .role("list")
          .selected(table == selected)
          .fill(tone.applyAsInt(theme.surface().panel()))
          .radius(theme.radius().medium() * zoom)
          .clip()
          .onPointerDown((clicks, modifiers) -> {
            state.select(table.key);
            if (clicks == 2
                && modifiers == 0
                && onOpen != null
                && table.key.equals(state.pressed)) {
              onOpen.accept(table.key);
            }
            state.pressed = table.key;
          });
      if (table == selected) {
        int accent = theme.accent().edge();
        card.border(theme.size().stroke(), accent)
            .shadow(new Shadow(0, 0, 0, theme.size().stroke(), accent));
      } else {
        card.border(theme.size().stroke(), tone.applyAsInt(theme.border().subtle()));
      }
      if (zoom < style.names()) {
        Font font = theme.type().strong().font().get();
        float inner = table.height * zoom - 2 * theme.size().stroke();
        float line = font.ascent() + font.descent() + font.lineGap();
        float size = readable(theme.type().strong().size(), zoom);
        if (inner > 0 && line > 0) {
          size = Math.min(size, inner / line);
        }
        return card.justify(Style.Content.CENTER)
            .padding(0, readable(theme.space().s(), zoom))
            .child(text(table.table.name())
                .font(font)
                .fontSize(size)
                .color(tone.applyAsInt(theme.text().primary()))
                .ellipsis()
                .minSize(0, 0));
      }
      card.child(header(table, zoom, tone));
      boolean skeleton = zoom < style.skeleton();
      for (Column column : table.rows) {
        card.child(
            skeleton
                ? bar(
                    column.name(),
                    table.isKeyColumn(column)
                        ? theme.status().warning()
                        : theme.border().strong(),
                    zoom,
                    tone)
                : columnRow(table, column, zoom, tone));
      }
      if (table.hidden > 0) {
        El more = row().h(style.row() * zoom).shrink(0).padding(0, theme.space().s() * zoom);
        if (!skeleton) {
          more.role("button")
              .onPointerDown((clicks, modifiers) -> pressControl(table))
              .onPress(() -> switchMode(state, table.key, Mode.ALL, onLayout))
              .child(text(texts.moreColumns(table.hidden))
                  .font(theme.type().small().font().get())
                  .fontSize(theme.type().small().size() * zoom)
                  .color(tone.applyAsInt(theme.text().muted())));
        }
        card.child(more);
      }
      int divider = tone.applyAsInt(theme.border().divider());
      for (int i = 0; i < table.indexes.size(); i++) {
        Index index = table.indexes.get(i);
        El row = skeleton
            ? bar(index.name(), theme.border().strong(), zoom, tone)
            : indexRow(index, zoom, tone);
        if (i == 0 && !table.rows.isEmpty()) {
          row.border(theme.size().stroke(), 0, 0, 0, divider);
        }
        card.child(row);
      }
      return card;
    }

    private El header(Shown table, float zoom, IntUnaryOperator tone) {
      boolean skeleton = zoom < style.skeleton();
      float icon = theme.size().icon() * zoom;
      int divider = tone.applyAsInt(theme.border().divider());
      El header = row()
          .h(style.header() * zoom)
          .shrink(0)
          .padding(0, theme.space().s() * zoom)
          .gap(theme.space().s() * zoom)
          .align(Style.Align.CENTER);
      if (table.mode != Mode.COLLAPSED) {
        header.border(theme.size().stroke(), 0).borderColors(0, 0, divider, 0);
      }
      if (!skeleton) {
        header.child(Icon.icon(Symbol.TABLE, Icon.Variant.MUTED, icon)
            .color(tone.applyAsInt(theme.text().muted())));
      }
      header.child(text(table.table.name())
          .font(theme.type().strong().font().get())
          .fontSize(readable(theme.type().strong().size(), zoom))
          .color(tone.applyAsInt(theme.text().primary()))
          .ellipsis()
          .minSize(0, 0)
          .grow(1));
      if (skeleton) {
        return header;
      }
      boolean collapsed = table.mode == Mode.COLLAPSED;
      if (collapsed) {
        header.child(text(texts.columns(table.table.columns().size()))
            .font(theme.type().small().font().get())
            .fontSize(theme.type().small().size() * zoom)
            .color(tone.applyAsInt(theme.text().muted()))
            .shrink(0));
      }
      String next = switch (next(table)) {
        case ALL -> texts.expand();
        case KEYS -> texts.keysOnly();
        case COLLAPSED -> texts.collapse();
      };
      return header.child(Icon.icon(
              collapsed ? Symbol.CHEVRON_RIGHT : Symbol.CHEVRON_DOWN, Icon.Variant.MUTED, icon)
          .color(tone.applyAsInt(theme.text().muted()))
          .role("button")
          .label(next)
          .onPointerDown((clicks, modifiers) -> pressControl(table))
          .onPress(() -> switchMode(state, table.key, next(table), onLayout)));
    }

    private El columnRow(Shown table, Column column, float zoom, IntUnaryOperator tone) {
      List<ForeignKey> foreignKeys = table.foreignKeysOf(column.name());
      float icon = theme.size().icon() * zoom;
      int fill = !lit.isEmpty() && lit.contains(new ColumnKey(table.key, column.name()))
          ? tone.applyAsInt(theme.grid().selected())
          : 0;
      El mark = el().size(icon, icon).shrink(0);
      if (column.primaryKey()) {
        mark = Icon.icon(Symbol.KEY, Icon.Variant.WARNING, icon)
            .color(tone.applyAsInt(theme.status().warning()));
      } else if (!foreignKeys.isEmpty()) {
        mark = Icon.icon(Symbol.LINK, Icon.Variant.MUTED, icon)
            .color(tone.applyAsInt(theme.text().muted()));
      }
      Font smallFont = theme.type().small().font().get();
      float small = theme.type().small().size() * zoom;
      int muted = tone.applyAsInt(theme.text().muted());
      El row = row()
          .h(style.row() * zoom)
          .shrink(0)
          .padding(0, theme.space().s() * zoom)
          .gap(theme.space().s() * zoom)
          .align(Style.Align.CENTER)
          .role("listitem")
          .label(rowLabel(column, foreignKeys))
          .fill(fill)
          .whenHovered(hovered -> hovered.fill(Colors.over(
              fill == 0 ? tone.applyAsInt(theme.surface().panel()) : fill,
              theme.surface().hover())))
          .child(mark)
          .child(text(column.name())
              .font(theme.type().body().font().get())
              .fontSize(theme.type().body().size() * zoom)
              .color(tone.applyAsInt(theme.text().primary()))
              .ellipsis()
              .minSize(0, 0)
              .grow(1));
      if (column.unique() && !column.primaryKey()) {
        row.child(text(texts.uniqueMark())
            .font(smallFont)
            .fontSize(small)
            .color(muted)
            .shrink(0));
      }
      row.child(text(column.type() + (column.nullable() ? "?" : ""))
          .font(smallFont)
          .fontSize(small)
          .color(muted)
          .ellipsis()
          .minSize(0, 0)
          .shrink(0.5f));
      String details = details(column, foreignKeys);
      if (details == null) {
        return row;
      }
      return Tooltip.tooltip(
          row, column.name() + " " + column.type(), Tooltip.options().description(details));
    }

    private String rowLabel(Column column, List<ForeignKey> foreignKeys) {
      List<String> parts = new ArrayList<>(List.of(column.name(), column.type()));
      if (column.primaryKey()) {
        parts.add(texts.primaryKey());
      }
      if (!foreignKeys.isEmpty()) {
        parts.add(texts.foreignKey());
      }
      if (column.unique() && !column.primaryKey()) {
        parts.add(texts.unique());
      }
      if (column.nullable()) {
        parts.add(texts.nullable());
      }
      return String.join(", ", parts);
    }

    /** The default and the foreign keys of a column, a line each, or null for neither. */
    private String details(Column column, List<ForeignKey> foreignKeys) {
      List<String> lines = new ArrayList<>();
      if (column.defaultValue() != null) {
        lines.add(texts.defaultValue(column.defaultValue()));
      }
      for (ForeignKey foreignKey : foreignKeys) {
        StringBuilder line = new StringBuilder();
        if (named(foreignKey)) {
          line.append(foreignKey.name()).append(' ');
        }
        line.append("→ ")
            .append(foreignKey.schema() == null ? "" : foreignKey.schema() + ".")
            .append(foreignKey.table())
            .append('(')
            .append(String.join(", ", foreignKey.referencedColumns()))
            .append(')');
        if (foreignKey.onDelete() != null) {
          line.append(", ").append(texts.onDelete(foreignKey.onDelete()));
        }
        lines.add(line.toString());
      }
      return lines.isEmpty() ? null : String.join("\n", lines);
    }

    private El indexRow(Index index, float zoom, IntUnaryOperator tone) {
      float icon = theme.size().icon() * zoom;
      Font smallFont = theme.type().small().font().get();
      float small = theme.type().small().size() * zoom;
      int muted = tone.applyAsInt(theme.text().muted());
      Font font = theme.type().body().font().get();
      float size = theme.type().body().size() * zoom;
      WindowState window = WindowState.CURRENT.get();
      Font shaper = window.systemFonts() ? font.withSystemFonts() : font; // as the name shows
      // The name keeps its width up to half the card, so that a long list leaves it room.
      float width = shaper.shape(index.name(), size, window.scale()).width() / window.scale();
      El name = text(index.name())
          .font(font)
          .fontSize(size)
          .color(tone.applyAsInt(theme.text().primary()))
          .ellipsis()
          .minSize(Math.min(width, style.width() * zoom / 2), 0)
          .grow(1);
      name.style().minYields = true; // on a narrow card, UQ stays
      El row = row()
          .h(style.row() * zoom)
          .shrink(0)
          .padding(0, theme.space().s() * zoom)
          .gap(theme.space().s() * zoom)
          .align(Style.Align.CENTER)
          .role("listitem")
          .label(indexLabel(index))
          .whenHovered(hovered -> hovered.fill(Colors.over(
              tone.applyAsInt(theme.surface().panel()), theme.surface().hover())))
          .child(Icon.icon(Symbol.FLASH, Icon.Variant.MUTED, icon).color(muted))
          .child(name);
      if (index.unique()) {
        row.child(text(texts.uniqueMark())
            .font(smallFont)
            .fontSize(small)
            .color(muted)
            .shrink(0));
      }
      String columns = String.join(", ", index.columns());
      row.child(
          text(columns).font(smallFont).fontSize(small).color(muted).ellipsis().minSize(0, 0));
      return Tooltip.tooltip(row, index.name(), Tooltip.options().description(columns));
    }

    private String indexLabel(Index index) {
      List<String> parts = new ArrayList<>();
      parts.add(index.name());
      parts.addAll(index.columns());
      if (index.unique()) {
        parts.add(texts.unique());
      }
      return String.join(", ", parts);
    }

    /** A row as a bar where the zoom leaves text unreadable. */
    private El bar(String name, int color, float zoom, IntUnaryOperator tone) {
      float inner = (style.width() - 2 * theme.space().s()) * zoom;
      float width =
          Math.min(inner * style.barShare(), name.length() * style.barPerCharacter() * zoom);
      float height = style.barHeight() * zoom;
      return row()
          .h(style.row() * zoom)
          .shrink(0)
          .padding(0, theme.space().s() * zoom)
          .align(Style.Align.CENTER)
          .child(el().size(width, Math.max(2, height))
              .radius(height / 2)
              .fill(tone.applyAsInt(color)));
    }
  }

  /** Switches a table's mode for the user, and shows it where its new size puts it. */
  private static void switchMode(State state, String table, Mode mode, Runnable onLayout) {
    state.mode(table, mode);
    state.viewport.reveal(table);
    onLayout.run();
  }

  /** The mode after a table's: all columns, its keys where it has others, collapsed, and over. */
  private static Mode next(Shown table) {
    return switch (table.mode) {
      case ALL -> table.allColumnsKeys ? Mode.COLLAPSED : Mode.KEYS;
      case KEYS -> Mode.COLLAPSED;
      case COLLAPSED -> Mode.ALL;
    };
  }

  private static boolean key(Diagram diagram, Key key) {
    State state = diagram.state;
    Consumer<String> onOpen = diagram.onOpen;
    int dx = switch (key.name()) {
      case "ArrowLeft" -> -1;
      case "ArrowRight" -> 1;
      default -> 0;
    };
    int dy = switch (key.name()) {
      case "ArrowUp" -> -1;
      case "ArrowDown" -> 1;
      default -> 0;
    };
    Shown selected = diagram.selected;
    if (key.modifiers() == Key.SHIFT && (dx != 0 || dy != 0)) {
      if (selected == null) {
        return false;
      }
      if (state.viewport.dragging() != null) {
        // The pointer places the table until the drag ends or Escape puts it back.
        return true;
      }
      Place place = state.places.get(selected.key);
      state.places.put(
          selected.key,
          new Place(
              place.x + dx * diagram.style.nudge(), place.y + dy * diagram.style.nudge(), true));
      state.placeVersion++;
      diagram.onLayout.run();
      reveal(diagram, selected);
      return true;
    }
    if (key.modifiers() != 0) {
      return false;
    }
    if (dx != 0 || dy != 0) {
      Shown next = nearest(diagram, selected, dx, dy);
      if (next != null) {
        state.select(next.key);
        reveal(diagram, next);
      }
      return true;
    }
    switch (key.name()) {
      case "Enter" -> {
        if (selected == null) {
          return false;
        }
        if (state.viewport.dragging() == null) {
          // During a drag, onLayout would save a pin that Escape may still take back.
          switchMode(state, selected.key, next(selected), diagram.onLayout);
        }
      }
      case "Space" -> {
        if (selected == null || onOpen == null) {
          return false;
        }
        if (!key.repeat()) {
          onOpen.accept(selected.key);
        }
      }
      case "Escape" -> {
        if (selected == null) {
          return false;
        }
        state.select(null);
      }
      default -> {
        return false;
      }
    }
    return true;
  }

  /**
   * The table nearest to this one in a direction, weighing distance across it twice; the one at
   * the top left where none is selected.
   */
  private static Shown nearest(Diagram diagram, Shown from, int dx, int dy) {
    Shown best = null;
    double bestScore = Double.POSITIVE_INFINITY;
    Node origin = from == null ? null : node(diagram, from);
    for (Node node : diagram.nodes) {
      double score;
      if (origin == null) {
        score = node.x() + node.y();
      } else {
        double x = node.x() + node.width() / 2 - origin.x() - origin.width() / 2;
        double y = node.y() + node.height() / 2 - origin.y() - origin.height() / 2;
        double along = x * dx + y * dy;
        if (along <= 0) {
          continue;
        }
        score = along + 2 * Math.abs(dx != 0 ? y : x);
      }
      if (score < bestScore) {
        bestScore = score;
        best = diagram.shown.get(node.key());
      }
    }
    return best;
  }

  private static Node node(Diagram diagram, Shown table) {
    Place place = diagram.state.places.get(table.key);
    return new Node(
        table.key, null, place.x, place.y, diagram.style.width(), table.height, place.pinned);
  }

  private static void reveal(Diagram diagram, Shown table) {
    diagram.state.viewport.reveal(table.key);
  }

  /** Steps with ] and [ through the tables related to the one where the steps began. */
  private static void follow(Diagram diagram, String typed) {
    int step = switch (typed) {
      case "]" -> 1;
      case "[" -> -1;
      default -> 0;
    };
    State state = diagram.state;
    if (step == 0) {
      return;
    }
    Shown origin = state.followed == null ? null : diagram.shown.get(state.followed);
    if (origin == null) {
      // A round begins at the selected table, also where the filter hid the last one's start.
      state.followed = null;
      origin = diagram.selected;
    }
    if (origin == null) {
      return;
    }
    List<Shown> related = origin.related().stream()
        .filter(table -> diagram.shown.containsKey(table.key))
        .toList();
    if (related.isEmpty()) {
      return;
    }
    int index = state.followed == null
        ? (step > 0 ? 0 : related.size() - 1)
        : Math.floorMod(state.follow + step, related.size());
    Shown next = related.get(index);
    state.selected = next.key;
    state.followed = origin.key;
    state.follow = index;
    reveal(diagram, next);
  }
}
