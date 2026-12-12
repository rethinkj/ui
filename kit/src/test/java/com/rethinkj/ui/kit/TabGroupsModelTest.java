package com.rethinkj.ui.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.rethinkj.ui.Side;
import com.rethinkj.ui.kit.TabGroups.Frame;
import com.rethinkj.ui.kit.TabGroups.Group;
import com.rethinkj.ui.window.Window;
import com.rethinkj.ui.window.Windows;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class TabGroupsModelTest {

  @Test
  void moveKeepsTheActiveTab() {
    List<String> list = new ArrayList<>(List.of("a", "b", "c", "d"));
    assertEquals(2, Tabs.move(list, 0, 0, 2));
    assertEquals(List.of("b", "c", "a", "d"), list);
    assertEquals(0, Tabs.move(list, 1, 0, 3), "c moves down when b goes behind it");
    assertEquals(List.of("c", "a", "d", "b"), list);
    assertEquals(2, Tabs.move(list, 1, 3, 0), "a moves up when b comes before it");
    assertEquals(1, Tabs.move(list, 1, 3, 2), "unchanged");
  }

  @Test
  void duplicateTabsAndAFailedOpenLeaveTheSourceIntact() {
    String a = "a";
    String b = "b";
    assertThrows(
        IllegalArgumentException.class, () -> new TabGroups<>(List.of(a, a), (f, o) -> null));

    TabGroups<String> nullOpener = new TabGroups<>(List.of(a, b), (f, o) -> null);
    Group<String> main = nullOpener.main().active();
    assertThrows(IllegalArgumentException.class, () -> nullOpener.add(main, 0, a));
    assertThrows(NullPointerException.class, () -> nullOpener.toNewWindow(main, 1));
    assertEquals(List.of(a, b), main.tabs(), "failed opener leaves source group untouched");
    assertEquals(1, nullOpener.frames().size());
  }

  @Test
  void movingATabActivatesItsGroupAndClosingTheLastTabRetiresIt() {
    TabGroups<String> groups = new TabGroups<>(List.of("a", "b", "c"));
    Group<String> main = groups.main().active();
    Group<String> right = groups.split(main, 1, main, Side.RIGHT);
    assertSame(right, groups.main().active());
    groups.move(main, 0, 1);
    assertSame(main, groups.main().active(), "move activates its group");
    groups.close(right, 0);
    assertThrows(IllegalArgumentException.class, () -> groups.select(right, 0));
    assertThrows(IllegalArgumentException.class, () -> groups.close(right, 0));
    assertThrows(IllegalArgumentException.class, () -> groups.move(right, 0, 0));
    assertThrows(IllegalArgumentException.class, () -> groups.toNewWindow(right, 0));
  }

  @Test
  void failedOpenRescuesATabWhoseOriginalGroupHasClosed() {
    class Opener {
      final TabGroups<String> groups = new TabGroups<>(List.of("a", "b", "c"), this::open);

      Windows.Handle open(Frame<String> frame, Window.Options options) {
        groups.close(groups.groupOf("b"), 0);
        throw new IllegalStateException("Window closed while opening");
      }
    }
    TabGroups<String> groups = new Opener().groups;
    Group<String> left = groups.main().active();
    Group<String> right = groups.split(left, 1, left, Side.RIGHT);
    groups.dock(left, 1, right, 1);
    assertThrows(IllegalStateException.class, () -> groups.toNewWindow(right, 1));
    assertEquals(List.of(left), groups.groups());
    assertEquals(List.of("a", "c"), left.tabs());
  }
}
