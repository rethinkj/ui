package com.rethinkj.ui.kit;

import com.rethinkj.ui.El;
import java.util.ArrayList;
import java.util.List;

/**
 * One stop for Tab among several elements, as WAI-ARIA's toolbar and grid have it: Tab reaches the
 * element the arrows last went to, Home and End go to the first and the last. In 1D mode Arrow
 * Left and Right (or Up and Down in vertical mode) go to the previous and the next, around the
 * ends; in 2D mode ({@link #grid()}) Arrow Left and Right step along the order and Arrow Up and
 * Down step by the laid-out column count of the stops' first row, stopping at the edges. The others
 * pass Tab by ({@link El#skipTab}); the one a key went to takes the focus with {@link
 * El#autofocus(Object)}, keyed by the count of moves, in the build after the key alone, so that
 * later builds leave the focus alone, also where a change of the elements gives the stop another
 * identity. Kept in a component's state between builds.
 */
final class Roving<T> {

  /** One build's keyboard targets. An element and its identity always enter together. */
  static final class Stops<T> {
    private final List<El> elements;
    private final List<T> ids;

    Stops() {
      elements = new ArrayList<>();
      ids = new ArrayList<>();
    }

    Stops(int size) {
      elements = new ArrayList<>(size);
      ids = new ArrayList<>(size);
    }

    void add(El element, T id) {
      elements.add(element);
      ids.add(id);
    }

    int size() {
      return elements.size();
    }

    boolean isEmpty() {
      return elements.isEmpty();
    }

    El get(int index) {
      return elements.get(index);
    }

    T id(int index) {
      return ids.get(index);
    }

    boolean contains(T id) {
      return ids.contains(id);
    }

    boolean focused() {
      return elements.stream().anyMatch(El::isFocused);
    }
  }

  private enum Direction {
    HORIZONTAL,
    VERTICAL,
    GRID
  }

  private final Direction direction;
  private int active;
  private int moves;
  private boolean moved; // a key moved to the active stop, which has yet to take the focus
  private final List<T> visited = new ArrayList<>(); // the stops' ids, the latest first

  private Roving(Direction direction) {
    this.direction = direction;
  }

  static <T> Roving<T> horizontal() {
    return new Roving<>(Direction.HORIZONTAL);
  }

  static <T> Roving<T> vertical() {
    return new Roving<>(Direction.VERTICAL);
  }

  /**
   * 2D roving across sibling stops laid out in wrapping rows: Arrow Left and Right move by one,
   * Arrow Up and Down by the number of stops on the first laid-out row, stopping at the edges, Home
   * and End to the ends.
   */
  static <T> Roving<T> grid() {
    return new Roving<>(Direction.GRID);
  }

  /** Keep the active element by identity, falling back to the last surviving stop or the first. */
  void apply(El around, Stops<T> stops) {
    apply(around, stops.elements, stops.ids);
  }

  /** Keep the same position in the order as elements come and go. */
  void applyByIndex(El around, Stops<T> stops) {
    apply(around, stops.elements, null);
  }

  private void apply(El around, List<El> stops, List<T> ids) {
    if (stops.isEmpty()) {
      return;
    }
    int count = stops.size();
    active = ids == null ? Math.clamp(active, 0, count - 1) : latest(ids);
    for (int i = 0; i < count; i++) {
      if (i != active) {
        stops.get(i).skipTab();
      }
    }
    stops.get(active).autofocus(moved ? moves : null);
    moved = false;
    around.onKey(k -> {
      if (k.modifiers() != 0) {
        return false;
      }
      int to = switch (k.name()) {
        case "Home" -> 0;
        case "End" -> count - 1;
        default ->
          switch (direction) {
            case HORIZONTAL -> along(k.name(), count, "ArrowLeft", "ArrowRight");
            case VERTICAL -> along(k.name(), count, "ArrowUp", "ArrowDown");
            case GRID -> inGrid(k.name(), stops);
          };
      };
      if (to < 0) {
        return false;
      }
      active = to;
      if (ids != null) {
        visit(ids.get(to));
      }
      moves++;
      moved = true;
      return true;
    });
  }

  private int along(String key, int count, String previous, String next) {
    if (key.equals(next)) {
      return (active + 1) % count;
    }
    return key.equals(previous) ? (active + count - 1) % count : -1;
  }

  private int inGrid(String key, List<El> stops) {
    int last = stops.size() - 1;
    return switch (key) {
      case "ArrowRight" -> Math.min(active + 1, last);
      case "ArrowLeft" -> Math.max(active - 1, 0);
      case "ArrowDown" -> {
        int columns = firstRow(stops);
        yield active / columns < last / columns ? Math.min(active + columns, last) : active;
      }
      case "ArrowUp" -> {
        int columns = firstRow(stops);
        yield active >= columns ? active - columns : active;
      }
      default -> -1;
    };
  }

  /** Number of sibling stops on the first laid-out row, at least one. */
  private static int firstRow(List<El> stops) {
    if (stops.isEmpty() || !stops.getFirst().isPlaced()) {
      return 1;
    }
    float top = stops.getFirst().y();
    int cols = 1;
    for (int i = 1; i < stops.size(); i++) {
      if (stops.get(i).y() != top) {
        break;
      }
      cols++;
    }
    return cols;
  }

  /** The id of the stop Tab reaches, as the last build had it; null before a build with ids. */
  T active() {
    return visited.isEmpty() ? null : visited.getFirst();
  }

  /** Makes the stop of {@code id} the one Tab reaches where a build has it, without the focus. */
  void at(T id) {
    visit(id);
  }

  /**
   * Like {@link #at(Object)}, and also moves the current index now so keys pressed before the next
   * build start from {@code index}.
   */
  void at(int index, T id) {
    active = index;
    visit(id);
  }

  /** The place of the latest stop of {@code ids} it was at, else 0, which is now the latest. */
  private int latest(List<T> ids) {
    int at =
        visited.stream().mapToInt(ids::indexOf).filter(i -> i >= 0).findFirst().orElse(0);
    visit(ids.get(at));
    return at;
  }

  private void visit(T id) {
    visited.remove(id);
    visited.addFirst(id);
  }
}
