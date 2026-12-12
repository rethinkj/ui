package com.rethinkj.ui.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.Clipboard;
import com.rethinkj.ui.kit.DataGrid.Align;
import com.rethinkj.ui.kit.DataGrid.CellValue;
import com.rethinkj.ui.kit.DataGrid.Column;
import com.rethinkj.ui.kit.DataGrid.Range;
import com.rethinkj.ui.kit.DataGrid.Selection;
import com.rethinkj.ui.testing.NeedsText;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The public tab-separated format and paste commands, independent of the change log. */
class GridClipboardTest {
  @Test
  void pastedTextIsReadAsSpreadsheetsWriteIt() {
    assertEquals(List.of(), DataGrid.parseText(""));
    assertEquals(List.of(List.of("")), DataGrid.parseText("\n"));
    assertEquals(List.of(List.of("a", "b"), List.of("c")), DataGrid.parseText("a\tb\r\nc"));
    assertEquals(List.of(List.of("x")), DataGrid.parseText("x\r\n"), "the line break at the end");
    assertEquals(List.of(List.of("a", "")), DataGrid.parseText("a\t"));
    assertEquals(List.of(List.of("a\"bc", "d")), DataGrid.parseText("\"a\"\"b\"c\td"));
    assertEquals(List.of(List.of("one\ttwo\nthree")), DataGrid.parseText("\"one\ttwo\nthree\""));
    assertEquals(
        List.of(List.of("\"ab"), List.of("c")),
        DataGrid.parseText("\"ab\nc"),
        "a quote never closed is text");
    assertEquals(List.of(List.of("a\"b")), DataGrid.parseText("a\"b"));
  }

  @Test
  void whatTheGridCopiesIsReadBackAsItWas() {
    Random random = new Random(7);
    String alphabet = "ab \t\n\r\"x";
    for (int run = 0; run < 200; run++) {
      int rows = 1 + random.nextInt(4);
      int columns = 1 + random.nextInt(4);
      String nullText = random.nextBoolean() ? "" : "NULL";
      String[][] cells = new String[rows][columns];
      List<Column> list = new ArrayList<>();
      for (int c = 0; c < columns; c++) {
        int column = c;
        list.add(new Column("c" + c, 50, Align.LEFT, false, row -> cells[row][column]));
      }
      for (String[] row : cells) {
        for (int c = 0; c < columns; c++) {
          StringBuilder text = new StringBuilder();
          for (int k = random.nextInt(5); k > 0; k--) {
            text.append(alphabet.charAt(random.nextInt(alphabet.length())));
          }
          if (random.nextInt(6) == 0) {
            text.append("\r\n");
          }
          row[c] = random.nextInt(5) == 0 ? null : text.toString();
        }
      }
      String text =
          DataGrid.copyText(list, List.of(new Range(0, 0, rows - 1, columns - 1)), false, nullText);
      List<List<String>> read = DataGrid.parseText(text);
      List<List<String>> expected = new ArrayList<>();
      for (String[] row : cells) {
        List<String> fields = new ArrayList<>();
        for (String cell : row) {
          fields.add(cell == null ? nullText : cell);
        }
        expected.add(fields);
      }
      assertEquals(expected, read, text);
    }
  }

  @Test
  void anEmptyCellAloneOnTheLastLineIsCopiedAsAnEmptyQuotedField() {
    List<Column> names =
        List.of(new Column("name", 100, Align.LEFT, false, row -> row == 0 ? "Ada" : ""));
    String two = DataGrid.copyText(names, List.of(new Range(0, 0, 1, 0)), false, "NULL");
    assertEquals("Ada\n\"\"", two);
    assertEquals(List.of(List.of("Ada"), List.of("")), DataGrid.parseText(two));
    String one = DataGrid.copyText(names, List.of(new Range(1, 0, 1, 0)), false, "NULL");
    assertEquals(List.of(List.of("")), DataGrid.parseText(one), "a single empty cell");
    assertEquals(
        "Ada\tAda\n\t",
        DataGrid.copyText(
            List.of(names.getFirst(), names.getFirst()),
            List.of(new Range(0, 0, 1, 1)),
            false,
            "NULL"),
        "two empty fields are a line already");
  }

  @Test
  void aPasteNearTheLastRowSelectsOnlyThePartThatFits() {
    NeedsText.assumeLoaded(); // the header loads its font when the grid is built
    Clipboard clipboard = Clipboard.inMemory();
    DataGrid.Commands commands = new DataGrid.Commands();
    Selection selection = new Selection(DataGrid.Mode.CELLS);
    List<CellValue> edits = new ArrayList<>();
    int last = Integer.MAX_VALUE - 1;
    selection.select(last - 1, 0);
    DataGrid.dataGrid(
        List.of(new Column("name", 100, DataGrid.DataType.TEXT, row -> "").editable()),
        Integer.MAX_VALUE,
        DataGrid.options()
            .commands(commands)
            .select(selection)
            .copy(clipboard)
            .copyLimit(4)
            .onPaste(edits::addAll));

    clipboard.write("one\ntwo\nthree\nfour\nfive");
    commands.run(DataGrid.Command.PASTE);
    assertTrue(edits.isEmpty());
    assertEquals(last - 1, selection.row());

    clipboard.write("\"one\nline\"\ntwo\nthree\nfour");
    commands.run(DataGrid.Command.PASTE);
    assertEquals(
        List.of(new CellValue(last - 1, 0, "one\nline"), new CellValue(last, 0, "two")), edits);
    assertEquals(List.of(new Range(last - 1, 0, last, 0)), selection.ranges());
  }
}
