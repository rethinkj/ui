package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.testing.Elements.find;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.RowHeights;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.ScrollState;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Finding text as messages enter, leave and change in a virtual transcript. */
class ChatFindTest implements NeedsText {
  @TempDir
  Path out;

  private static final class Entry {
    final int id;
    MarkdownDocument doc;
    int revision;

    Entry(int id, String markdown) {
      this.id = id;
      doc = Markdown.parse(markdown);
    }

    void update(String markdown) {
      doc = doc.next(markdown);
      revision++;
    }
  }

  private final List<Entry> messages = new ArrayList<>();
  private final Set<Integer> builtRows = new HashSet<>();
  private App<Find.State> app;

  private void start(RowHeights heights) {
    ScrollState scroll = new ScrollState();
    app = new App<>(
            new Find.State(),
            state -> col()
                .wFull()
                .hFull()
                .fill(Theme.DARK.surface().panel())
                .child(Find.find(
                        app,
                        Chat.transcript(messages.size(), this::row, scroll, heights)
                            .grow(1),
                        state)
                    .grow(1)))
        .provide(Theme.CURRENT, state -> Theme.DARK);
    app.textRendering(TextRendering.LINUX);
  }

  private El row(int index) {
    builtRows.add(index);
    return Chat.agent(messages.get(index).doc);
  }

  private void run(String script) throws IOException {
    Script.run(script, app, out);
  }

  private void rebuild() {
    app.invalidate();
    app.frame();
  }

  @Test
  void findReusesUnchangedOutOfViewRowsAndFindsChangedOnes() throws IOException {
    for (int i = 0; i < 60; i++) {
      messages.add(new Entry(
          i, i == 5 || i == 57 ? "Message " + i + " has needle." : "Message " + i + " filler."));
    }
    start(new RowHeights(
        index -> 64, index -> messages.get(index).id, index -> messages.get(index).revision));

    // Open the find bar over the transcript; typing "needle" jumps to row 5, leaving row 45 out of
    // view.
    run("""
        size 560 220 scale 2
        frame
        press text="Message 57 has needle." at left+20
        frame
        key F control
        frame
        type "needle"
        frame""");
    String opened = app.tree().dump();
    FindBar.assertCount(app, "1 of 2");
    assertFalse(opened.contains("Message 45 filler."), "row 45 is out of view");

    // A plain view build with nothing changed builds only the rows in view, not out-of-view rows.
    builtRows.clear();
    rebuild();
    El list = find(app.tree(), "list");
    int first = list.firstRow();
    int last = first + list.children().size();
    assertTrue(last < 30 && list.children().size() < messages.size(), "most rows are unbuilt");
    for (int row : builtRows) {
      assertTrue(
          row >= first && row < last,
          "rebuilt out-of-view row " + row + " outside [" + first + ", " + last + ")");
    }

    // Changing an out-of-view message and its version rebuilds it and updates the match count.
    messages.get(45).update("Message 45 now contains needle.");
    builtRows.clear();
    rebuild();
    FindBar.assertCount(app, "1 of 3");
    assertTrue(builtRows.contains(45), "changed out-of-view row was rebuilt");
    assertFalse(builtRows.contains(44), "unchanged out-of-view row stayed cached");
    assertFalse(builtRows.contains(57), "unchanged out-of-view row stayed cached");

    // A key that leaves and returns at the same revision now names a different message.
    messages.remove(57);
    rebuild();
    messages.add(57, new Entry(57, "Replacement message."));
    rebuild();
    FindBar.assertCount(app, "1 of 2");
  }

  /** Messages 6 to 19 with a match in messages 8 and 15. */
  private void transcript(String first, String second) {
    for (int id = 6; id <= 19; id++) {
      String body = switch (id) {
        case 8 -> first;
        case 15 -> second;
        default -> "Message " + id + ".";
      };
      messages.add(new Entry(id, body));
    }
    start(new RowHeights(index -> 64, index -> messages.get(index).id));
  }

  private void search(String query) throws IOException {
    run("""
        size 560 240 scale 2
        frame
        press text="Message 19." at left+20
        frame
        key F control
        frame
        type "%s"
        frame""".formatted(query));
  }

  private void findFirstMatch(boolean pressQuery) throws IOException {
    transcript("Message 8 has needle.", "Message 15 has needle.");
    search("needle");
    if (pressQuery) {
      // Pressing the query clears the selection in the transcript.
      run("advance 1\nframe\npress #find-field at left+20\nframe");
    }
    FindBar.assertCount(app, "1 of 2");
    requireMessage("Message 8 has needle.");
  }

  private void prepend(int count, String query) {
    List<Entry> older = new ArrayList<>();
    for (int id = 1; id <= count; id++) {
      String body = id == 2 ? "Message 2 has " + query + "." : "Message " + id + " older.";
      older.add(new Entry(id, body));
    }
    messages.addAll(0, older);
  }

  private El requireMessage(String text) {
    El field = find(
        app.tree(), child -> child.text() != null && text.equals(child.text().string()));
    assertNotNull(field, () -> "Expected " + text + " in\n" + app.tree().dump());
    return field;
  }

  private record Match(String count, String text, int from, int to) {}

  private void assertCurrent(Match match) {
    FindBar.assertCount(app, match.count());
    El field = requireMessage(match.text());
    assertTrue(field.dump().contains("underline " + match.from() + "-" + match.to()), field::dump);
  }

  private void advancePastInsertedRows() throws IOException {
    rebuild();
    FindBar.assertCount(app, "2 of 3");
    run("key Enter\nframe");
    assertCurrent(new Match("3 of 3", "Message 15 has needle.", 15, 21));
  }

  @Test
  void findAdvancesPastCurrentMatchAfterRowsInsertedAtTop() throws IOException {
    findFirstMatch(false);
    prepend(5, "needle");
    messages.set(messages.size() - 1, new Entry(19, "Message 19 grew longer."));
    advancePastInsertedRows();

    // Step back through message 8 to the newly inserted message 2.
    run("key Enter shift\nframe\nkey Enter shift\nframe");
    assertCurrent(new Match("1 of 3", "Message 2 has needle.", 14, 20));

    messages.add(new Entry(20, "Message 20 has needle."));
    rebuild();
    FindBar.assertCount(app, "1 of 4");
  }

  @Test
  void findAdvancesPastCurrentMatchAfterQueryPressAndInserts() throws IOException {
    findFirstMatch(true);
    // The inserted messages start with the transcript's original text but have different keys.
    messages.addAll(
        0,
        List.of(
            new Entry(1, "Message 6."),
            new Entry(2, "Message 7."),
            new Entry(3, "Message 8 has needle too.")));
    advancePastInsertedRows();
  }

  @Test
  void findAdvancesPastCurrentMatchAfterQueryPressAndChangesAboveAndBelow() throws IOException {
    findFirstMatch(true);
    // An edit of the same length above the match keeps its offsets in place.
    messages.set(0, new Entry(6, "Message 6!"));
    messages.set(messages.size() - 1, new Entry(19, "Message 19 streams."));
    rebuild();
    FindBar.assertCount(app, "1 of 2");

    prepend(3, "needle");
    messages.set(messages.size() - 1, new Entry(19, "Message 19 grew longer."));
    advancePastInsertedRows();
  }

  private enum Update {
    REBUILD,
    PRESS_QUERY,
    POST_WITH_ENTER
  }

  private static Stream<Arguments> fieldIdentityReshapeCases() {
    List<Arguments> cases = new ArrayList<>();
    for (Update update : Update.values()) {
      // A pipe inside a code span becomes a cell separator. The second x stays current.
      cases.add(Arguments.of(
          update,
          "| ````x x|y```` |",
          1,
          "2 of 3",
          "| ````x x|y```` |\n| --- | --- |\n| A | value |",
          "3 of 4",
          new Match("4 of 4", "Message 15 has x.", 15, 16)));
      // A table completes above a standalone x. Its second header cell has the paragraph's
      // previous ordinal and identical text. Only the field identity distinguishes them.
      cases.add(Arguments.of(
          update,
          "| x | x |\n\nx",
          2,
          "3 of 4",
          "| x | x |\n| --- | --- |\n\nx",
          "4 of 5",
          new Match("5 of 5", "Message 15 has x.", 15, 16)));
      // The row still has one field but the old offsets now point to the second x.
      cases.add(Arguments.of(
          update,
          "| x x |",
          0,
          "1 of 3",
          "| x x |\n| --- |",
          "2 of 4",
          new Match("3 of 4", "x x", 2, 3)));
    }
    return cases.stream();
  }

  @ParameterizedTest(name = "{1} ({0})")
  @MethodSource("fieldIdentityReshapeCases")
  void findKeepsMatchByFieldIdentityWhenRowReshapes(
      Update update,
      String before,
      int enters,
      String initialCount,
      String after,
      String afterCount,
      Match next)
      throws IOException {
    transcript(before, "Message 15 has x.");
    search("x");
    run("key Enter\nframe\n".repeat(enters) + "advance 1\nframe");
    if (update == Update.PRESS_QUERY) {
      run("press #find-field at left+20\nframe");
    }
    FindBar.assertCount(app, initialCount);

    Runnable reshape = () -> {
      prepend(3, "x");
      messages.set(5, new Entry(8, after));
    };
    if (update == Update.POST_WITH_ENTER) {
      // The message changes in the same frame as the key press.
      app.post(reshape);
      app.keyDown(new Key("Enter"));
      app.keyUp(new Key("Enter"));
      app.frame();
    } else {
      reshape.run();
      rebuild();
      FindBar.assertCount(app, afterCount);
      run("key Enter\nframe");
    }
    assertCurrent(next);
  }
}
