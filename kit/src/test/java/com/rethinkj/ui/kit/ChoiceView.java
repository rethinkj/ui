package com.rethinkj.ui.kit;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Script;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Scripted interactions and tree queries shared by the searchable choice controls. */
final class ChoiceView {
  private ChoiceView() {}

  static String run(String steps, App<?> app, Path out) throws IOException {
    Script.run(steps + "\nframe\nadvance 0.25\nframe", app, out);
    return app.tree().dump();
  }

  /** The labels of the options, in order. */
  static List<String> options(String tree) {
    return tree.lines()
        .filter(l -> l.contains("role=option label=\""))
        .map(l -> l.substring(l.indexOf("label=\"") + 7, l.indexOf('"', l.indexOf("label=\"") + 7)))
        .toList();
  }

  /** The line of the element with this key. */
  static String line(String tree, String key) {
    return tree.lines().filter(l -> l.contains(key + " ")).findFirst().orElse("");
  }
}
