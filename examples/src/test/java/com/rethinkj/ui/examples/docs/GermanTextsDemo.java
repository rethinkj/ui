package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Key;
import com.rethinkj.ui.kit.Button;
import com.rethinkj.ui.kit.Find;
import com.rethinkj.ui.kit.Menu;
import com.rethinkj.ui.kit.Symbol;
import com.rethinkj.ui.kit.TextField;
import com.rethinkj.ui.kit.Theme;
import java.util.List;

/** A compact example rendered with {@code GermanTexts} showing German find bar and shortcuts. */
final class GermanTextsDemo {

  App<?> app;
  String notes = "Bestellungen aus dem Norden.\nBestellungen mit Rabatt prüfen.";
  final Find.State find = new Find.State();
  final Menu.State actionsMenu = new Menu.State();
  String lastAction = "";

  void notes(String value) {
    notes = value;
  }

  void runAction(String action) {
    lastAction = action;
  }

  static El view(GermanTextsDemo state) {
    Theme theme = Theme.CURRENT.get();
    El editor = Find.find(
        state.app,
        TextField.textArea(state.notes, "Notizen", state::notes)
            .key("notes")
            .lines(4)
            .wFull(),
        state.find);
    El actions = Button.menu(
        Button.Variant.SECONDARY,
        "Bearbeiten",
        state.actionsMenu,
        List.of(
            Menu.item("Kopieren", () -> state.runAction("copy"))
                .icon(Symbol.COPY)
                .shortcut(Key.CONTROL, "C"),
            Menu.item("Speichern unter…", () -> state.runAction("save"))
                .icon(Symbol.SAVE)
                .shortcut(Key.CONTROL | Key.SHIFT, "S"),
            Menu.separator(),
            Menu.item("Löschen", () -> state.runAction("delete"))
                .icon(Symbol.DELETE)
                .shortcut(0, "Delete")
                .danger()));
    return Frame.of(editor.wFull(), row().gap(theme.space().s()).child(actions));
  }
}
