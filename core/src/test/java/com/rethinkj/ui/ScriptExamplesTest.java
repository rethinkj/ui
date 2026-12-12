package com.rethinkj.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.text.TextLibraries;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the example scripts through the command line and compares each complete image and tree. */
class ScriptExamplesTest {
  @TempDir
  Path out;

  private void assertExample(String script, String... snaps) throws IOException {
    TextLibraries.assumeLoaded();
    String view = switch (script) {
      case "switch", "focus", "hover" -> "";
      case "scrollbars" -> "bars";
      default -> script;
    };
    String file = Path.of("src/test/resources/scripts", script + ".txt").toString();
    Examples.main(
        view.isEmpty()
            ? new String[] {"--script", file, "--out", out.toString()}
            : new String[] {view, "--script", file, "--out", out.toString()});
    try (var files = Files.list(out)) {
      Golden.assertSnaps("", files.toList(), snaps);
    }
  }

  @Test
  void theCommandLineRunsTheExample() throws IOException {
    assertExample("switch", "switch-off", "switch-moving-040ms", "switch-on");
  }

  @Test
  void bordersPerSideRadiiPerCornerAndARingWithAGapDrawAsStored() throws IOException {
    assertExample("shapes", "shapes-2x");
  }

  @Test
  void theListScrollsAsTheStoredFramesShow() throws IOException {
    assertExample("list", "list-top", "list-scrolled", "list-end");
  }

  @Test
  void theMillionRowsScrollAsTheStoredFramesShow() throws IOException {
    assertExample("rows", "rows-top", "rows-scrolled", "rows-far");
  }

  @Test
  void theScrollbarDragsToTheLastRowAndBack() throws IOException {
    assertExample("scrollbars", "bars-top", "bars-end", "bars-paged", "bars-back");
  }

  @Test
  void theFocusExampleTabsToTheSwitchAndPressesItWithSpace() throws IOException {
    assertExample("focus", "switch-focused", "switch-focused-on");
  }

  @Test
  void theHoverExampleShowsTheLooksOfTheSwitch() throws IOException {
    assertExample("hover", "switch-hovered", "switch-pressed", "switch-hovered-on", "switch-on");
  }

  @Test
  void theFieldExampleTypesSelectsAndScrolls() throws IOException {
    assertExample(
        "field",
        "field-empty",
        "field-typed",
        "field-word",
        "field-home",
        "field-dragged",
        "field-composing");
  }

  @Test
  void theStepsOfListsAndFieldsDriveTheFieldsInTheRowsOfAList() throws IOException {
    assertExample(
        "field-rows",
        "field-rows-pasted",
        "field-rows-wheeled",
        "field-rows-away",
        "field-rows-back");
    assertEquals("ledger", Files.readString(out.resolve("field-rows-pasted.clipboard.txt")));
  }

  @Test
  void theFoldedFieldSkipsHiddenLinesCopiesOverThemAndUnfoldsOnClick() throws IOException {
    assertExample("folds", "folds-folded", "folds-unfolded");
    assertEquals(
        "\n  SELECT id, total\n  FROM orders\n  WHERE total > 0\n",
        Files.readString(out.resolve("folds-folded.clipboard.txt")));
  }

  @Test
  void theBlocksFieldShowsBothPlacementsSelectsOverThemCopiesAndRevealsOnFind() throws IOException {
    assertExample("blocks", "blocks-shown", "blocks-selected", "blocks-revealed");
    assertEquals(
        "\n  /**\n   * Sums active totals.\n   */\n",
        Files.readString(out.resolve("blocks-selected.clipboard.txt")));
  }

  @Test
  void theSecondaryButtonOpensAMenuAboveTheTreeWithASubmenuAndADialog() throws IOException {
    assertExample("overlay", "overlay-menu", "overlay-submenu", "overlay-dialog", "overlay-closed");
  }
}
