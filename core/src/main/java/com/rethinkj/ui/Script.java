package com.rethinkj.ui;

import com.rethinkj.ui.render.Png;
import com.rethinkj.ui.window.Windows;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Drives an {@link App} without a window from a script, so that an agent can try an app without
 * writing Java: steps go in, images and trees come out. One step per line:
 *
 * <pre>
 * size 200 120 scale 2               # the window in logical pixels, and its scale
 * frame
 * press role=switch label="Lights"   # pointer down and up on the center of that element
 * frame                              # runs the handler and rebuilds the view
 * move #switch                       # the pointer over the switch, which looks hovered
 * leave                              # the pointer out of the window
 * advance 0.04
 * frame
 * snap moving                        # writes moving.png and moving.tree.txt
 * wheel #list 0 40                   # the wheel, 40 pixels down, over the center of #list
 * wheel #canvas 0 -48 control        # the wheel up with Control held
 * scroll #orders row 5000            # a list made with El.rows: row 5000 at its top
 * key Tab shift                      # Shift+Tab, down and up: the focus moves back
 * type "hello"                       # text for the focused element
 * focus #name                        # gives #name the focus, as Tab would
 * press #name clicks 2               # a double press, which selects a word in a field
 * press #name shift                  # with Shift held, which extends a field's selection
 * press #row-3 right                 # the secondary button, which opens a context menu
 * press #cell-1-1 in #right          # the #cell-1-1 inside the element keyed right
 * move #row-3 at top+2               # 2 pixels below the top edge of #row-3, centered across
 * compose "ni"                       # an input method's composition in the focused field
 * clipboard "SELECT 1"               # puts text on the app's clipboard
 * down #resize-1                     # pointer down; a move before the up drags an El.onDrag
 * move 230,40                        # element once it is beyond 4 pixels, or selects in a
 * up 230,40                          # text field from the first pixel
 * await                              # waits for the work the app started on other threads
 * await progress                     # waits for a report of that work, not for its end
 * await "save"                       # waits for the work named save alone, not for the rest
 * tray click "Theme" "Dark"          # clicks an entry of the window's tray menu
 * </pre>
 *
 * <p>{@code snap} also writes {@code <name>.clipboard.txt} with the text on the app's clipboard,
 * when there is any, {@code <name>.opened.txt} with the addresses the app opened so far ({@link
 * App#openUri}), one per line, when there are any, {@code <name>.notifications.txt} with the
 * notifications the app showed so far ({@link App#notify(String, String, Runnable, Consumer)}),
 * one per line as quoted title and body (marking withdrawn ones with {@code closed}), when there
 * are any, {@code <name>.tray.txt} with the
 * window's tray tooltip and menu ({@link App#tray}), when it has one, and {@code
 * <name>.windows.txt} with the open windows front to back (marking hidden ones with {@code
 * hidden}) when more than one window is open or any open window is hidden; a script opens no
 * browser, shows no desktop notification and no system tray icon, {@code notification click
 * "<title>"} clicks a notification and {@code tray click "<label>" ["<label>"...]} a tray entry. A
 * {@code press} and a {@code wheel} act at their target's position without moving the pointer: what
 * looks hovered stays where {@code move} left it.
 *
 * <p>Only {@code frame} runs a frame. As in a window, input and {@code advance} between frames
 * change nothing on screen until the next one, so {@code snap} refuses to write a frame that does
 * not show the steps before it. What other threads {@link App#post post} waits until an {@code
 * await} step, which waits for the work the app started ({@link App#background}) and queues what
 * it delivered for the next frame, so that a script shows the same however fast the work is;
 * {@code await progress} lets in what running work has reported ({@link App#awaitProgress}), and
 * {@code await "<name>"} waits only for the work of that name ({@link App#await(String,
 * Duration)}), while other work, such as work held at a gate, runs on.
 * The site documents the format, under {@code docs/content/docs/testing}.
 */
public final class Script {

  /** An error in a script or its arguments, with the line and what to do about it. */
  public static final class Failure extends RuntimeException {
    Failure(String message, Throwable cause) {
      // No stack trace: the message is for whoever wrote the script, not the code.
      super(message, cause, false, false);
    }
  }

  private static final String USAGE =
      "Run a script with --script <file> --out <folder>: it runs the steps in the file and writes"
          + " the snaps into the folder.";
  private static final String TARGET =
      "a position x,y in logical pixels such as 90,60, or a selector of #key, role=<role>,"
          + " label=\"<text>\", text=\"<string>\" and states as a .tree.txt writes them (selected,"
          + " checked=false, expanded, level=2, value=\"<text>\") such as role=switch"
          + " label=\"Lights\", narrowed to elements inside another with `in <selector>` such as"
          + " `#cell-1-1 in #right`, and after a selector `at` with an edge or two for a point near"
          + " them instead of the center, such as `at top+2` or `at right-4,bottom-2`";
  /** How to write a selector narrowed to the elements inside another. */
  private static final String IN =
      "Write `<selector> in <selector>` to limit a selector to elements inside another, for"
          + " example `#cell-1-1 in #right` or `#cell-1-1 in #right in role=dialog`, with a"
          + " selector on both sides of `in`.";
  /** How to write the point that {@code at} names. */
  private static final String AT =
      "Write `at` and an edge after a selector, with a distance in logical pixels: `at top+2` is 2"
          + " pixels below the top of the element's rectangle in a .tree.txt, `at bottom-2` 2"
          + " above its bottom, and `at right-4,bottom-2` near its bottom right corner. With only"
          + " top or bottom, the point is centered between left and right, and the other way"
          + " round.";
  /** A state of a selector, as {@link El#dump} writes it, but the value; =true may be added. */
  private static final Pattern STATE = Pattern.compile(
      "disabled|readonly|password|revealed|invalid|busy|selected|current|grabbed|modified|checked(=true|=false|=mixed)?|expanded(=true|=false)?"
          + "|level=[1-9]\\d{0,9}|pos=[1-9]\\d{0,9}/[1-9]\\d{0,9}|sort=(ascending|descending)");
  /** How many seconds {@code await} waits for the app's work unless it says otherwise. */
  private static final double AWAIT = 10;

  private static final Pattern NUMBER = Pattern.compile("\\d+(\\.\\d+)?");
  private static final Pattern INDEX = Pattern.compile("\\d{1,10}");
  private static final Pattern CLICKS = Pattern.compile("[1-9]\\d{0,2}");
  private static final Pattern SIGNED = Pattern.compile("-?\\d+(\\.\\d+)?");
  private static final Pattern POSITION =
      Pattern.compile("(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)");
  /** An edge after {@code at}: across or along, and the distance from it. */
  private static final Pattern EDGE =
      Pattern.compile("(?:(left|right)|top|bottom)([+-]\\d+(?:\\.\\d+)?)");

  private Script() {}

  /**
   * Gives an app's {@code main} the command line of a script: with {@code --script <file> --out
   * <folder>} it runs the file against {@code app}, prints each file it wrote and returns true.
   * Without either argument it does nothing and returns false, and {@code main} goes on to open
   * its window.
   *
   * @throws Failure if the arguments or the script are wrong; uncaught, it exits with status 1
   */
  public static boolean handle(String[] args, App<?> app) throws IOException {
    List<String> list = List.of(args);
    if (!list.contains("--script") && !list.contains("--out")) {
      return false;
    }
    String script = null;
    String out = null;
    for (int i = 0; i < args.length; i += 2) {
      String value = i + 1 < args.length ? args[i + 1] : null;
      switch (args[i]) {
        case "--script" -> script = value;
        case "--out" -> out = value;
        default -> throw new Failure("Unknown argument " + args[i] + ". " + USAGE, null);
      }
    }
    if (script == null || out == null) {
      throw new Failure(USAGE, null);
    }
    String text;
    try {
      text = Files.readString(Path.of(script));
    } catch (NoSuchFileException _) {
      throw new Failure("There is no script " + script + ". " + USAGE, null);
    }
    for (Path file : run(text, app, Path.of(out))) {
      System.out.println(file);
    }
    return true;
  }

  /**
   * Runs the steps of {@code script} against {@code app}, one per line.
   *
   * @param out the folder {@code snap} writes into; it is created if needed
   * @return the files written, a PNG image and a tree as text for each {@code snap}
   * @throws Failure at the first line that is wrong or cannot run, naming the line
   */
  public static List<Path> run(String script, App<?> app, Path out) throws IOException {
    boolean held = app.scheduler.holdPosts;
    app.scheduler.holdPosts = true; // what other threads post arrives where the script awaits it
    // A script that goes on where one before it ended finds its windows, which stay the app's.
    Desk desk = app.windows() instanceof Desk d && d.first.app == app ? d : new Desk(app);
    try {
      return steps(script, desk, out);
    } finally {
      app.scheduler.holdPosts = held;
    }
  }

  private static List<Path> steps(String script, Desk desk, Path out) throws IOException {
    Path folder = out.toAbsolutePath().normalize();
    List<Path> written = new ArrayList<>();
    Map<Path, Integer> snapped = new HashMap<>();
    Line pending = null; // the first step since the last frame, which that frame does not show
    List<String> lines = script.lines().toList();
    for (int i = 0; i < lines.size(); i++) {
      Line line = new Line(i + 1, lines.get(i).strip());
      List<String> words = line.words();
      if (words.isEmpty()) {
        continue;
      }
      String step = words.getFirst();
      List<String> args = words.subList(1, words.size());
      Win win = desk.current();
      App<?> app = win.app;
      switch (step) {
        case "size" -> {
          List<String> size = new ArrayList<>(args);
          int[] at = null;
          int where = size.indexOf("at");
          if (where >= 2) {
            Matcher position =
                where + 1 < size.size() ? POSITION.matcher(size.get(where + 1)) : null;
            if (position == null || !position.matches()) {
              throw line.usage(step);
            }
            at = new int[] {
              Math.round(Float.parseFloat(position.group(1))),
              Math.round(Float.parseFloat(position.group(2)))
            };
            size.subList(where, where + 2).clear();
          }
          boolean scaled = size.size() == 4 && size.get(2).equals("scale");
          if (size.size() != 2 && !scaled) {
            throw line.usage(step);
          }
          win.resize(
              (float) line.number(size.get(0), true, step),
              (float) line.number(size.get(1), true, step),
              scaled ? (float) line.number(size.get(3), true, step) : 1);
          if (at != null) {
            win.moveTo(at[0], at[1]);
          }
        }
        case "window" -> {
          if (args.size() != 1) {
            throw line.usage(step);
          }
          desk.select(line, unquote(args.getFirst()));
        }
        case "close" -> {
          if (!args.isEmpty()) {
            throw line.usage(step);
          }
          win.request();
        }
        case "press", "down", "up" -> {
          // press and down: the target, then clicks <n>, the modifiers held and right, in any
          // order; up: the target and right
          List<String> target = new ArrayList<>(args);
          int clicks = 1;
          int modifiers = 0;
          boolean right = false;
          while (!target.isEmpty()) {
            int modifier = step.equals("up") ? 0 : modifier(target.getLast());
            if (target.getLast().equals("right") && !right) {
              right = true;
              target.removeLast();
            } else if (modifier != 0) {
              modifiers |= modifier;
              target.removeLast();
            } else if (!step.equals("up")
                && target.size() > 1
                && target.get(target.size() - 2).equals("clicks")) {
              if (!CLICKS.matcher(target.getLast()).matches()) {
                throw line.usage(step);
              }
              clicks = Integer.parseInt(target.getLast());
              target.subList(target.size() - 2, target.size()).clear();
            } else {
              break;
            }
          }
          if (target.isEmpty() || right && (clicks != 1 || modifiers != 0)) {
            throw line.usage(step);
          }
          Aim aim = desk.aim(line, target, "there is nothing to press");
          // The window a press began in has the pointer until its release, as SDL captures it.
          Win to = step.equals("press") || desk.held == null ? aim.win : desk.held;
          float[] at = aim.in(to);
          desk.pointerTo(to);
          if (!step.equals("up")) {
            desk.held = step.equals("down") ? to : null;
            if (right) {
              to.app.secondaryDown(at[0], at[1]);
            } else {
              to.app.pointerDown(at[0], at[1], clicks, modifiers);
            }
          }
          if (!step.equals("down")) {
            desk.held = null;
            if (right) {
              to.app.secondaryUp(at[0], at[1]);
            } else {
              to.app.pointerUp(at[0], at[1]);
            }
          }
        }
        case "move" -> {
          List<String> target = new ArrayList<>(args);
          int modifiers = 0;
          while (!target.isEmpty() && modifier(target.getLast()) != 0) {
            modifiers |= modifier(target.removeLast());
          }
          if (target.isEmpty()) {
            throw line.usage(step);
          }
          Aim aim = desk.aim(line, target, "there is nothing to move over");
          Win to = desk.held == null ? aim.win : desk.held;
          float[] at = aim.in(to);
          desk.pointerTo(to);
          desk.pointerX = aim.sx();
          desk.pointerY = aim.sy();
          to.app.pointerMove(at[0], at[1], modifiers);
        }
        case "leave" -> {
          if (!args.isEmpty()) {
            throw line.usage(step);
          }
          (desk.pointer == null ? win : desk.pointer).app.pointerLeave();
          desk.pointer = null;
        }
        case "wheel" -> {
          List<String> rest = new ArrayList<>(args); // the target, the deltas, the modifiers
          int modifiers = 0;
          while (!rest.isEmpty() && modifier(rest.getLast()) != 0) {
            modifiers |= modifier(rest.removeLast());
          }
          if (rest.size() < 3
              || !SIGNED.matcher(rest.get(rest.size() - 2)).matches()
              || !SIGNED.matcher(rest.getLast()).matches()) {
            throw line.usage(step);
          }
          Aim aim = desk.aim(line, rest.subList(0, rest.size() - 2), "there is nothing to scroll");
          float[] at = aim.in(aim.win);
          aim.win.app.wheel(
              at[0],
              at[1],
              Float.parseFloat(rest.get(rest.size() - 2)),
              Float.parseFloat(rest.getLast()),
              modifiers);
        }
        case "scroll" -> {
          if (args.size() < 3
              || !args.get(args.size() - 2).equals("row")
              || !INDEX.matcher(args.getLast()).matches()) {
            throw line.usage(step);
          }
          needsFrame(line, app, "there is nothing to scroll");
          List<String> target = args.subList(0, args.size() - 2);
          float[] at = line.point(target, app.tree());
          El list = app.listAt(at[0], at[1]);
          if (list == null) {
            throw line.fail(
                "There is no list of rows at " + String.join(" ", target) + ". `scroll` scrolls"
                    + " an element made with El.rows(...), or the one around the target; a"
                    + " .tree.txt shows one with `rows` in its line. Scroll other areas with"
                    + " `wheel`.");
          }
          long row = Long.parseLong(args.getLast());
          if (row >= list.rowCount()) {
            throw line.fail("The list has " + list.rowCount() + " rows, "
                + (list.rowCount() == 0
                    ? "so none to scroll to."
                    : "from 0 to " + (list.rowCount() - 1) + ". Write a row in that range."));
          }
          app.scrollToRow(list, (int) row);
        }
        case "key" -> {
          if (args.isEmpty()) {
            throw line.usage(step);
          }
          String name = args.getFirst();
          if (!Key.isName(name)) {
            throw line.fail(unknownKey(name));
          }
          int modifiers = 0;
          String half = null; // down or up: one half of the key's press, to hold it between frames
          for (String word : args.subList(1, args.size())) {
            if ((word.equals("down") || word.equals("up")) && half == null) {
              half = word;
              continue;
            }
            int modifier = modifier(word);
            if (modifier == 0) {
              throw line.usage(step);
            }
            modifiers |= modifier;
          }
          needsFrame(line, app, "nothing can take the key");
          Key key = new Key(name, modifiers, false);
          if (!"up".equals(half)) {
            if (name.equals("CapsLock")) {
              app.toggleCapsLock();
            }
            app.keyDown(key);
          }
          if (!"down".equals(half)) {
            app.keyUp(key);
          }
        }
        case "type", "compose", "clipboard" -> {
          String word = args.size() == 1 ? args.getFirst() : "";
          // Only type needs text: compose "" ends a composition, clipboard "" empties it.
          if (word.length() < (step.equals("type") ? 3 : 2)
              || !word.startsWith("\"")
              || !word.endsWith("\"")) {
            throw line.usage(step);
          }
          String text = unescape(word.substring(1, word.length() - 1));
          switch (step) {
            case "type" -> {
              needsFrame(line, app, "nothing can take the text");
              // One input per character, as a keyboard sends them, each an edit of its own.
              for (String character : text.split("\\b{g}")) {
                app.textInput(character);
              }
            }
            case "compose" -> {
              needsFrame(line, app, "nothing can take the composition");
              app.textComposition(text, -1);
            }
            default -> app.clipboard().write(text);
          }
        }
        case "focus" -> {
          if (args.isEmpty()) {
            throw line.usage(step);
          }
          needsFrame(line, app, "there is nothing to focus");
          float[] at = line.point(args, app.tree());
          if (app.focusAt(at[0], at[1]) == null) {
            List<Found> all = new ArrayList<>();
            walk(app.tree(), false, all, new ArrayList<>());
            StringBuilder rows = new StringBuilder();
            for (Found found : all) {
              if (found.el.isFocusable()) {
                TreeDumper.describe(rows.append("    "), found.el, found.left, found.top);
              }
            }
            throw line.fail(
                "Neither the element at " + String.join(" ", args) + " nor one around it is"
                    + " focusable, so the focus cannot go there. "
                    + (rows.isEmpty()
                        ? "No element of the last frame is; El.focusable() marks one."
                        : "These elements of the last frame are:\n" + rows + "  Select one of"
                            + " them."));
          }
        }
        case "advance" -> {
          if (args.size() != 1) {
            throw line.usage(step);
          }
          double seconds = line.number(args.getFirst(), false, step);
          for (Win each : desk.open()) {
            each.app.advance(seconds);
          }
        }
        case "await" -> {
          boolean progress = !args.isEmpty() && args.getFirst().equals("progress");
          String work =
              !args.isEmpty() && quoted(args.getFirst()) ? unescape(strip(args.getFirst())) : null;
          List<String> rest = progress || work != null ? args.subList(1, args.size()) : args;
          if (rest.size() > 1) {
            throw line.usage(step);
          }
          double seconds = rest.isEmpty() ? AWAIT : line.number(rest.getFirst(), true, step);
          Duration timeout = Duration.ofNanos((long) Math.min(seconds * 1e9, Long.MAX_VALUE));
          try {
            if (progress) {
              Scheduler.awaitProgress(
                  desk.open().stream().map(each -> each.app.scheduler).toList(), timeout);
            } else {
              for (Win each : desk.open()) {
                if (work == null) {
                  each.app.await(timeout);
                } else {
                  each.app.await(work, timeout);
                }
              }
            }
          } catch (IllegalStateException e) {
            String example =
                "`await " + (progress || work != null ? args.getFirst() + " " : "") + "30`";
            throw line.fail(e.getMessage()
                + (e.getMessage().startsWith("After") // a timeout, not a mistake of the script
                    ? " If it needs longer, write a timeout in seconds, as in " + example
                        + "; the default is " + (int) AWAIT + "."
                    : ""));
          } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            throw line.fail("The script was interrupted while it waited for the app's work.");
          }
        }
        case "dialog" -> desk.answers.add(answer(line, args));
        case "notification" -> {
          if (args.size() != 2 || !args.getFirst().equals("click") || !quoted(args.getLast())) {
            throw line.usage(step);
          }
          desk.clickNotification(line, unescape(strip(args.getLast())));
        }
        case "tray" -> {
          if (args.size() < 2 || !args.getFirst().equals("click")) {
            throw line.usage(step);
          }
          List<String> path = new ArrayList<>();
          for (String word : args.subList(1, args.size())) {
            if (!quoted(word)) {
              throw line.usage(step);
            }
            path.add(unescape(strip(word)));
          }
          desk.clickTray(line, win, path);
        }
        case "drop" -> {
          if (args.size() == 1 && args.getFirst().equals("leave")) {
            (desk.dropping == null ? win : desk.dropping).app.fileDragLeave();
            desk.dropping = null;
          } else {
            boolean over = !args.isEmpty() && args.getFirst().equals("over");
            List<String> target = new ArrayList<>(over ? args.subList(1, args.size()) : args);
            String text = null;
            List<Path> files = new ArrayList<>();
            if (!over
                && target.size() >= 3
                && target.get(target.size() - 2).equals("text")
                && quoted(target.getLast())) {
              text = unescape(strip(target.removeLast()));
              target.removeLast();
            } else {
              while (!over && !target.isEmpty() && quoted(target.getLast())) {
                files.addFirst(path(line, strip(target.removeLast())));
              }
            }
            if (target.isEmpty() || !over && text == null && files.isEmpty()) {
              throw line.usage(step);
            }
            Aim aim = desk.aim(line, target, "there is nothing to drop on");
            float[] at = aim.in(aim.win);
            if (desk.dropping != null && desk.dropping != aim.win && desk.dropping.open) {
              desk.dropping.app.fileDragLeave();
            }
            aim.win.app.fileDragOver(at[0], at[1]);
            desk.dropping = over ? aim.win : null;
            if (!over) {
              aim.win.app.fileDrop(at[0], at[1], files, text);
            }
          }
        }
        case "frame" -> {
          if (!args.isEmpty()) {
            throw line.usage(step);
          }
          if (!desk.first.sized) {
            throw line.fail(
                "The window has no size yet. Add `size <width> <height>` before this line, for"
                    + " example `size 200 120`.");
          }
          try {
            desk.frame();
          } catch (RuntimeException e) {
            throw line.fail("The app threw " + e + " in this frame; its stack trace follows.", e);
          }
          desk.answered(line);
        }
        case "snap" -> {
          if (args.size() != 1) {
            throw line.usage(step);
          }
          if (pending != null && desk.first.app.tree() != null) {
            throw line.fail(
                "The last frame does not show line " + pending.number + " (" + pending.text
                    + ") yet. Add `frame` before this line: only `frame` runs the handlers,"
                    + " rebuilds the view and moves what is animated.");
          }
          // Each open window, the first under the name and the others under theirs before it.
          List<Win> open = desk.open();
          for (Win each : open) {
            String name = (each == desk.first ? "" : slug(each.title) + "-") + args.getFirst();
            Path png;
            Path tree;
            try {
              png = folder.resolve(name + ".png").normalize();
              tree = folder.resolve(name + ".tree.txt").normalize();
            } catch (InvalidPathException e) {
              throw line.fail(name + " is not a file name: " + e.getReason() + ".");
            }
            if (!png.startsWith(folder)) {
              throw line.fail(
                  name + " leads out of the output folder. Use a name inside it, such as"
                      + " after-press or press/after.");
            }
            Integer earlier = snapped.putIfAbsent(png, line.number);
            if (earlier != null) {
              throw line.fail(
                  "The snap on line " + earlier + " wrote these files. Use another name.");
            }
            if (each.app.tree() == null) {
              throw line.fail("No frame has run yet, so there is nothing to snap. Add `frame`"
                  + " before this line.");
            }
            Headless.Frame frame = each.app.render();
            Files.createDirectories(png.getParent());
            Files.write(png, Png.encode(frame.pixels()));
            Files.writeString(tree, frame.tree());
            written.add(png);
            written.add(tree);
            String clipboard = each.app.clipboard().read();
            if (each == desk.first && !clipboard.isEmpty()) {
              Path copied = folder.resolve(name + ".clipboard.txt").normalize();
              Files.writeString(copied, clipboard);
              written.add(copied);
            }
            // In the first open window's name, so that it is written while another stays open.
            if (each == open.getFirst() && !desk.opened.isEmpty()) {
              Path browsed = folder.resolve(name + ".opened.txt").normalize();
              Files.writeString(browsed, String.join("\n", desk.opened) + "\n");
              written.add(browsed);
            }
            if (each == open.getFirst() && !desk.notifications.isEmpty()) {
              Path notified = folder.resolve(name + ".notifications.txt").normalize();
              Files.writeString(
                  notified,
                  String.join(
                      "",
                      desk.notifications.stream()
                          .map(n -> TreeDumper.quote(n.title)
                              + " "
                              + TreeDumper.quote(n.body)
                              + (n.closed ? " closed" : "")
                              + "\n")
                          .toList()));
              written.add(notified);
            }
            if (each.tray != null) {
              Path trayFile = folder.resolve(name + ".tray.txt").normalize();
              Files.writeString(trayFile, describeTray(each.tray));
              written.add(trayFile);
            }
            // The open windows front first: the title as `window` takes it, and the files' prefix.
            if (each == open.getFirst()
                && (open.size() > 1 || open.stream().anyMatch(w -> w.hidden))) {
              Path windows = folder.resolve(name + ".windows.txt").normalize();
              Files.writeString(
                  windows,
                  String.join(
                      "",
                      desk.front.stream()
                          .map(w -> TreeDumper.quote(w.title)
                              + " "
                              + slug(w.title)
                              + (w.hidden ? " hidden" : "")
                              + "\n")
                          .toList()));
              written.add(windows);
            }
          }
        }
        default ->
          throw line.fail("There is no step " + step
              + ". The steps are size, window, close, press, down, up, move, leave,"
              + " wheel, scroll, key, type, compose, clipboard, dialog, notification, tray, drop,"
              + " focus, advance, await, frame and snap.");
      }
      if (step.equals("frame")) {
        pending = null;
      } else if (!step.equals("snap")
          && !step.equals("clipboard")
          && !step.equals("window")
          && !step.equals("dialog")
          && pending == null) {
        pending = line;
      }
    }
    Answer unused = desk.answers.peek();
    if (unused != null) {
      throw unused.line.fail(
          "No dialog opened after this answer, so it answered nothing. A `dialog`"
              + " step answers the next dialog the app opens, in a frame after it: write it before the"
              + " step whose handler opens the dialog, as before `press #open` and its `frame`.");
    }
    return written;
  }

  /**
   * A {@code dialog} step's answer to the next dialog: files, a cancel, an error, or a message
   * box's button.
   */
  private record Answer(Line line, List<Path> paths, int filter, String error, String button) {
    boolean cancels() {
      return paths.isEmpty() && error == null && button == null;
    }
  }

  private static Answer answer(Line line, List<String> args) {
    if (args.size() == 1 && args.getFirst().equals("cancel")) {
      return new Answer(line, List.of(), -1, null, null);
    }
    if (args.size() == 2
        && (args.getFirst().equals("error") || args.getFirst().equals("button"))
        && quoted(args.getLast())) {
      String text = unescape(strip(args.getLast()));
      return args.getFirst().equals("error")
          ? new Answer(line, List.of(), -1, text, null)
          : new Answer(line, List.of(), -1, null, text);
    }
    List<String> rest = new ArrayList<>(args);
    int filter = -1;
    if (rest.size() >= 3 && rest.get(rest.size() - 2).equals("filter")) {
      if (!INDEX.matcher(rest.getLast()).matches()) {
        throw line.usage("dialog");
      }
      filter = Integer.parseInt(rest.getLast());
      rest.subList(rest.size() - 2, rest.size()).clear();
    }
    List<Path> paths = new ArrayList<>();
    for (String word : rest) {
      if (!quoted(word)) {
        throw line.usage("dialog");
      }
      paths.add(path(line, strip(word)));
    }
    if (paths.isEmpty()) {
      throw line.usage("dialog");
    }
    return new Answer(line, paths, filter, null, null);
  }

  private static boolean quoted(String word) {
    return word.length() >= 3 && word.startsWith("\"") && word.endsWith("\"");
  }

  private static String strip(String quoted) {
    return quoted.substring(1, quoted.length() - 1);
  }

  private static Path path(Line line, String text) {
    try {
      return Path.of(unescape(text));
    } catch (InvalidPathException e) {
      throw line.fail(text + " is not a path: " + e.getReason() + ".");
    }
  }

  private static void needsFrame(Line line, App<?> app, String consequence) {
    if (app.tree() == null) {
      throw line.fail(
          "No frame has run yet, so " + consequence + ". Add `frame` before this line.");
    }
  }

  /** The bit of a modifier named in a script, or 0 if the word names none. */
  private static int modifier(String word) {
    return switch (word) {
      case "shift" -> Key.SHIFT;
      case "control" -> Key.CONTROL;
      case "alt" -> Key.ALT;
      case "meta" -> Key.META;
      default -> 0;
    };
  }

  /** What to say about a key name that {@link Key#isName} refuses. */
  private static String unknownKey(String name) {
    String upper = name.toUpperCase(Locale.ROOT);
    for (String named : Key.NAMED) {
      if (named.equalsIgnoreCase(name)) {
        return "There is no key " + name + ". Write " + named + ".";
      }
    }
    if (Key.isName(upper)) {
      return "There is no key " + name + ". Keys that type a character are named by it in upper"
          + " case, with or without shift: write " + upper + ".";
    }
    return "There is no key " + name + ". Keys have the names of the web's key values, such as"
        + " Enter, Tab, Space, Escape, Backspace, ArrowDown, PageUp, Home, F5 and Numpad1, and"
        + " keys that type a character are named by it in upper case, such as A, 1 and -. The"
        + " Javadoc of com.rethinkj.ui.Key lists them all.";
  }

  /**
   * An element of the last frame with the window position of its border box, and the center of
   * the part of it that its clips leave.
   */
  private record Found(El el, float left, float top, float x, float y) {}

  /** A target's point in logical pixels of the window it was found in, and on the screen. */
  private record Aim(Win win, float x, float y, float sx, float sy) {
    Aim(Win win, float x, float y) {
      this(win, x, y, win.x + x * win.scale, win.y + y * win.scale);
    }

    /** The point in logical pixels of {@code to}, through the screen if it is another window. */
    float[] in(Win to) {
      if (to == win) {
        return new float[] {x, y};
      }
      return new float[] {(sx - to.x) / to.scale, (sy - to.y) / to.scale};
    }
  }

  /**
   * The {@link Windows.Handle#onClosed} of a closed window, with its app's state: requested in an
   * open window, and again in another when that one closes first; it runs in the first frame that
   * comes to it while that window is open.
   */
  private static final class Told { // by identity: each close runs once
    final Desk desk;
    final Runnable handler;
    final Object state;

    Told(Desk desk, Runnable handler, Object state) {
      this.desk = desk;
      this.handler = handler;
      this.state = state;
    }

    /** Runs the handler as a task of {@code in}, unless {@code in} closed or it ran already. */
    void run(Win in) {
      if (in.open && desk.told.remove(this)) {
        handler.run();
      }
    }
  }

  /** A window of a script: its app and its place on the script's screen, in physical pixels. */
  private static final class Win implements Windows.Handle {
    final Desk desk;
    final App<?> app;
    final String title;
    int x;
    int y;
    float width;
    float height;
    float scale = 1;
    boolean sized;
    boolean open = true;
    boolean hidden;
    boolean fresh; // opened since the last frame step
    boolean shown; // a frame step has drawn it
    boolean dropTarget = true;
    Runnable onClose;
    Runnable onClosed;
    Runnable onShown;
    Tray tray;

    Win(Desk desk, App<?> app, String title) {
      this.desk = desk;
      this.app = app;
      this.title = title;
    }

    void resize(float width, float height, float scale) {
      float from = this.scale;
      this.width = width;
      this.height = height;
      this.scale = scale;
      sized = true;
      app.resize(width, height, scale);
      if (scale != from && desk.pointer == this) { // the pointer stays on its pixel of the screen
        app.pointerAt((desk.pointerX - x) / scale, (desk.pointerY - y) / scale);
      }
    }

    /** A request to close, as from the close button. */
    void request() {
      if (onClose != null) {
        app.request(onClose);
      } else {
        close();
      }
    }

    @Override
    public App<?> app() {
      return app;
    }

    @Override
    public String title() {
      return title;
    }

    @Override
    public boolean isOpen() {
      return open;
    }

    @Override
    public void close() {
      if (!open) {
        return;
      }
      open = false;
      tray = null;
      desk.front.remove(this);
      if (onClosed != null) {
        desk.told.add(new Told(desk, onClosed, app.state()));
      }
      // Again for those queued in this window's app, which runs them no more.
      for (Told t : desk.told) {
        Win heir = desk.heir(t.state);
        if (heir != null) {
          heir.app.request(() -> t.run(heir));
        }
      }
    }

    @Override
    public void raise() {
      if (open) {
        desk.front.remove(this);
        desk.front.addFirst(this);
      }
    }

    @Override
    public void hide() {
      hidden = open;
    }

    @Override
    public void show() {
      hidden = false;
      raise();
    }

    @Override
    public boolean isHidden() {
      return open && hidden;
    }

    @Override
    public void moveTo(int x, int y) {
      this.x = x;
      this.y = y;
    }

    @Override
    public int x() {
      return x;
    }

    @Override
    public int y() {
      return y;
    }

    @Override
    public float width() {
      return width;
    }

    @Override
    public float height() {
      return height;
    }

    @Override
    public float screenScale() {
      return scale;
    }

    @Override
    public void onShown(Runnable handler) {
      onShown = handler;
    }

    @Override
    public void onCloseRequest(Runnable handler) {
      onClose = handler;
    }

    @Override
    public void onClosed(Runnable handler) {
      onClosed = handler;
    }

    @Override
    public Runnable onClosed() {
      return onClosed;
    }

    @Override
    public void dropTarget(boolean on) {
      dropTarget = on;
    }

    @Override
    public com.rethinkj.ui.window.Window window() {
      return null;
    }
  }

  /**
   * The windows of a script, which its apps get as {@link App#windows()}: the app the script runs,
   * named {@code main}, and those its handlers open, named by their titles. The steps go to the
   * window that {@code window} chose, the first one at first and again when the chosen one
   * closes; the pointer's steps between {@code down} and {@code up} go to the window the press
   * began in, as the system's capture of the pointer has it.
   */
  private static final class Desk implements Windows {
    final List<Win> wins = new ArrayList<>(); // in the order they opened
    final List<Win> front = new ArrayList<>(); // front first
    final List<Told> told = new ArrayList<>(); // onClosed handlers no window has run yet
    final Win first;
    Win chosen;
    Win held; // the window a press began in, until its release
    Win pointer; // the window the pointer was last moved in
    float pointerX; // where on the screen it was moved to, in physical pixels
    float pointerY;
    Win dropping; // the window another application's drag is over, from `drop over`
    final ArrayDeque<Answer> answers = new ArrayDeque<>(); // of the steps `dialog`, in order
    final List<String> unanswered = new ArrayList<>(); // dialogs that found no answer
    String wrong; // what was wrong with an answer, for the frame step to say
    final List<String> opened = new ArrayList<>(); // the addresses the app opened, in order
    final Browser browser = (uri, failed) -> opened.add(uri.toString());
    final List<Notice> notifications = new ArrayList<>(); // notifications the app showed, in order

    /** A notification an app showed, kept for {@code snap} and {@code notification click}. */
    private static final class Notice {
      final String title;
      final String body;
      final Runnable clicked;
      boolean clickedOnce;
      boolean closed;

      Notice(String title, String body, Runnable clicked) {
        this.title = title;
        this.body = body;
        this.clicked = clicked;
      }
    }

    final Notifications notifier = (title, body, clicked, failed) -> {
      Notice notice = new Notice(title, body, clicked);
      notifications.add(notice);
      return () -> {
        if (!notice.clickedOnce) {
          notice.closed = true; // a clicked notification is gone already
        }
      };
    };

    void clickNotification(Line line, String title) {
      for (Notice notice : notifications) {
        if (!notice.clickedOnce && !notice.closed && notice.title.equals(title)) {
          notice.clickedOnce = true;
          notice.clicked.run(); // posts the app's handler, as a click of the system's does
          return;
        }
      }
      if (notifications.isEmpty()) {
        throw line.fail("No notification has been shown yet, so there is nothing to click.");
      }
      if (notifications.stream().anyMatch(n -> n.closed && n.title.equals(title))) {
        throw line.fail("The notification " + TreeDumper.quote(title) + " was withdrawn.");
      }
      if (notifications.stream().anyMatch(n -> n.clickedOnce && n.title.equals(title))) {
        throw line.fail("The notification " + TreeDumper.quote(title) + " was already clicked.");
      }
      List<String> titles = notifications.stream()
          .filter(n -> !n.clickedOnce && !n.closed)
          .map(n -> TreeDumper.quote(n.title))
          .distinct()
          .toList();
      throw line.fail("No notification is titled " + TreeDumper.quote(title) + ". "
          + (titles.isEmpty()
              ? "All shown notifications were already clicked or withdrawn."
              : "The shown notifications are " + String.join(", ", titles) + "."));
    }

    /** The dialogs of the script's windows: each takes the next answer of a `dialog` step. */
    final Dialogs dialogs = new Dialogs() {
      @Override
      public void file(
          FileDialog dialog, Consumer<FileDialog.Choice> chosen, Consumer<String> failed) {
        Answer answer = answers.poll();
        if (answer == null) {
          unanswered.add(dialog.toString());
        } else if (answer.error != null) {
          failed.accept(answer.error);
        } else if (answer.button != null) {
          wrong = answer.line.number + " answers with a message box's button, but the app opened "
              + dialog + ". Write `dialog \"<path>\"` or `dialog cancel` for it.";
        } else if (answer.paths.size() > 1 && !dialog.multiple()) {
          wrong = answer.line.number + " chooses " + answer.paths.size() + " files, but the app"
              + " opened " + dialog + ", which chooses one. Write one path.";
        } else if (answer.filter >= dialog.filters().size()) {
          wrong = answer.line.number + " chooses filter " + answer.filter + ", but the app opened "
              + dialog + ", which has " + dialog.filters().size() + ". Count them from 0.";
        } else {
          chosen.accept(new FileDialog.Choice(answer.paths, answer.filter));
        }
      }

      @Override
      public void message(MessageBox box, IntConsumer pressed, Consumer<String> failed) {
        Answer answer = answers.poll();
        if (answer == null) {
          unanswered.add(box.toString());
        } else if (answer.error != null) {
          failed.accept(answer.error);
        } else if (answer.cancels()) {
          pressed.accept(box.cancelButton());
        } else if (answer.button == null || !box.buttons().contains(answer.button)) {
          wrong = answer.line.number + " does not answer " + box + ". Write `dialog button"
              + " \"<text>\"` with one of them, or `dialog cancel`.";
        } else {
          pressed.accept(box.buttons().indexOf(answer.button));
        }
      }
    };

    /** Fails at the frame step if a dialog of its frame found no answer, or a wrong one. */
    void answered(Line line) {
      if (wrong != null) {
        String message = "The answer on line " + wrong;
        wrong = null;
        unanswered.clear();
        throw line.fail(message);
      }
      if (!unanswered.isEmpty()) {
        String opened = String.join("; then ", unanswered);
        unanswered.clear();
        throw line.fail("The app opened " + opened + " in this frame, and no `dialog` step"
            + " answered it. A script opens no dialog of the system: write `dialog \"<path>\"`,"
            + " `dialog cancel`, `dialog error \"<text>\"` or, for a message box, `dialog button"
            + " \"<text>\"` before the step that opens it. The answer arrives as a posted task:"
            + " `await` and `frame` after this frame show it.");
      }
    }

    Desk(App<?> app) {
      first = new Win(this, app, "main");
      wins.add(first);
      front.add(first);
      chosen = first;
      app.windows(this);
      app.dialogs(dialogs);
      app.browser(browser);
      app.notifications(notifier);
      app.trays(traysOf(first));
    }

    private static Trays traysOf(Win win) {
      return new Trays() {
        @Override
        public void show(Tray tray, Consumer<String> failed) {
          if (!win.open) {
            failed.accept("The window of this tray icon has closed.");
            return;
          }
          win.tray = tray;
        }

        @Override
        public void remove() {
          win.tray = null;
        }
      };
    }

    void clickTray(Line line, Win win, List<String> path) {
      if (win.tray == null) {
        throw line.fail("This window has no tray icon, so there is nothing to click. Set one with"
            + " App.tray before this step.");
      }
      List<Tray.Entry> entries = win.tray.entries();
      String where = "The tray menu";
      for (int depth = 0; depth < path.size(); depth++) {
        String label = path.get(depth);
        Tray.Entry match = findTrayEntry(entries, label);
        if (match == null) {
          List<String> labels = trayLabels(entries);
          throw line.fail(where + " has no entry " + TreeDumper.quote(label) + ". "
              + (labels.isEmpty()
                  ? "It has no entries."
                  : "Its entries are " + String.join(", ", labels) + "."));
        }
        if (depth < path.size() - 1) {
          if (!(match instanceof Tray.Submenu sub)) {
            throw line.fail(TreeDumper.quote(label) + " is not a submenu, so it has no entry "
                + TreeDumper.quote(path.get(depth + 1)) + ".");
          }
          if (!sub.enabled()) {
            throw line.fail(
                "Submenu " + TreeDumper.quote(label) + " is disabled and cannot be opened.");
          }
          entries = sub.entries();
          where = "Submenu " + TreeDumper.quote(sub.label());
        } else {
          switch (match) {
            case Tray.Button b -> {
              if (!b.enabled()) {
                throw line.fail(
                    "Entry " + TreeDumper.quote(b.label()) + " is disabled and cannot be clicked.");
              }
              b.onClick().run();
            }
            case Tray.Checkbox c -> {
              if (!c.enabled()) {
                throw line.fail(
                    "Entry " + TreeDumper.quote(c.label()) + " is disabled and cannot be clicked.");
              }
              boolean next = !c.checked();
              win.tray = new Tray(
                  win.tray.icon(),
                  win.tray.tooltip(),
                  toggleTrayCheckbox(win.tray.entries(), path, 0, next));
              c.onToggle().accept(next);
            }
            case Tray.Submenu s -> {
              if (!s.enabled()) {
                throw line.fail("Submenu " + TreeDumper.quote(s.label())
                    + " is disabled and cannot be" + " clicked.");
              }
              List<String> labels = trayLabels(s.entries());
              String prefix =
                  String.join(" ", path.stream().map(TreeDumper::quote).toList());
              throw line.fail(TreeDumper.quote(s.label()) + " is a submenu. Name an entry inside it"
                  + (labels.isEmpty()
                      ? " (it is empty)."
                      : ", such as `tray click " + prefix + " " + labels.getFirst()
                          + "`. Its entries are " + String.join(", ", labels) + "."));
            }
            case Tray.Separator _ -> throw new AssertionError();
          }
        }
      }
    }

    private static Tray.Entry findTrayEntry(List<Tray.Entry> entries, String label) {
      for (Tray.Entry entry : entries) {
        String entryLabel = switch (entry) {
          case Tray.Button b -> b.label();
          case Tray.Checkbox c -> c.label();
          case Tray.Submenu s -> s.label();
          case Tray.Separator _ -> null;
        };
        if (label.equals(entryLabel)) {
          return entry;
        }
      }
      return null;
    }

    private static List<String> trayLabels(List<Tray.Entry> entries) {
      List<String> labels = new ArrayList<>();
      for (Tray.Entry entry : entries) {
        switch (entry) {
          case Tray.Button b -> labels.add(TreeDumper.quote(b.label()));
          case Tray.Checkbox c -> labels.add(TreeDumper.quote(c.label()));
          case Tray.Submenu s -> labels.add(TreeDumper.quote(s.label()));
          case Tray.Separator _ -> {}
        }
      }
      return labels;
    }

    private static List<Tray.Entry> toggleTrayCheckbox(
        List<Tray.Entry> entries, List<String> path, int depth, boolean checked) {
      String target = path.get(depth);
      List<Tray.Entry> updated = new ArrayList<>(entries.size());
      boolean changed = false;
      for (Tray.Entry entry : entries) {
        if (!changed
            && depth == path.size() - 1
            && entry instanceof Tray.Checkbox c
            && c.label().equals(target)) {
          updated.add(new Tray.Checkbox(c.label(), checked, c.onToggle(), c.enabled()));
          changed = true;
        } else if (!changed
            && depth < path.size() - 1
            && entry instanceof Tray.Submenu s
            && s.label().equals(target)) {
          updated.add(new Tray.Submenu(
              s.label(), toggleTrayCheckbox(s.entries(), path, depth + 1, checked), s.enabled()));
          changed = true;
        } else {
          updated.add(entry);
        }
      }
      return updated;
    }

    Win current() {
      if (!chosen.open) {
        chosen = open().isEmpty() ? first : open().getFirst();
      }
      return chosen;
    }

    List<Win> open() {
      return wins.stream().filter(w -> w.open).toList();
    }

    /** The open window to run an {@link Handle#onClosed} of {@code state}, or null. */
    Win heir(Object state) {
      List<Win> open = open();
      return open.stream()
          .filter(w -> w.app.state() == state)
          .findFirst()
          .orElse(open.isEmpty() ? null : open.getFirst());
    }

    void select(Line line, String name) {
      for (Win w : open()) {
        if (w.title.equals(name)) {
          chosen = w;
          return;
        }
      }
      List<String> names = open().stream().map(w -> "\"" + w.title + "\"").toList();
      throw line.fail("There is no open window " + name + ". The open windows are "
          + String.join(", ", names) + "; `main` is the first.");
    }

    /**
     * Where a target of a pointer's step is: in the chosen window, in the window that {@code in
     * <window>} names, or at a point of the screen ({@code screen <x>,<y>}).
     */
    Aim aim(Line line, List<String> target, String consequence) {
      if (target.size() == 2 && target.getFirst().equals("screen")) {
        Matcher position = POSITION.matcher(target.getLast());
        if (!position.matches()) {
          throw line.fail("Write `screen <x>,<y>`, a point of the screen in physical pixels.");
        }
        float sx = Float.parseFloat(position.group(1));
        float sy = Float.parseFloat(position.group(2));
        Win at = held != null ? held : under(sx, sy, false);
        if (at == null) {
          throw line.fail(
              "No window lies at " + target.getLast() + " on the screen, so " + consequence + ".");
        }
        return new Aim(at, (sx - at.x) / at.scale, (sy - at.y) / at.scale, sx, sy);
      }
      Win in = current();
      List<String> rest = target;
      if (target.size() > 2 && target.getFirst().equals("in")) {
        Win before = chosen;
        select(line, unquote(target.get(1)));
        in = chosen;
        chosen = before;
        rest = target.subList(2, target.size());
      }
      if (in.hidden) {
        throw line.fail("The window " + TreeDumper.quote(in.title) + " is hidden, so " + consequence
            + ". Show it first, as from its tray with `tray click`.");
      }
      if (in.app.tree() == null) {
        throw line.fail(
            "No frame has run yet, so " + consequence + ". Add `frame` before this" + " line.");
      }
      float[] at = line.point(rest, in.app.tree());
      return new Aim(in, at[0], at[1]);
    }

    /** The pointer moves into {@code to}: the window it was in before sees it leave. */
    void pointerTo(Win to) {
      if (pointer != null && pointer != to && pointer.open) {
        pointer.app.pointerLeave();
      }
      pointer = to;
    }

    /** The topmost visible open window whose content holds a point of the screen, or null. */
    Win under(float sx, float sy, boolean drops) {
      for (Win w : front) {
        float x = (sx - w.x) / w.scale;
        float y = (sy - w.y) / w.scale;
        if (w.open
            && !w.hidden
            && (!drops || w.dropTarget)
            && x >= 0
            && y >= 0
            && x < w.width
            && y < w.height) {
          return w;
        }
      }
      return null;
    }

    /**
     * Runs a frame in every open window, those that open meanwhile included, and again in those
     * that the handlers of another window of the same state invalidated after their frame, for up
     * to three rounds; see
     * {@link com.rethinkj.ui.window.WindowLoop#run}.
     */
    void frame() {
      Set<Win> due = new HashSet<>(open());
      for (int round = 0; round < 3 && !due.isEmpty(); round++) {
        Set<Win> again = new HashSet<>();
        for (int i = 0; i < wins.size(); i++) {
          Win w = wins.get(i);
          if (!w.open || !due.contains(w) && !w.fresh) {
            continue;
          }
          w.fresh = false;
          w.app.frame();
          if (w.app.ranHandlers()) {
            for (int j = 0; j < wins.size(); j++) {
              Win other = wins.get(j);
              if (other != w && other.open && !other.fresh && other.app.state() == w.app.state()) {
                other.app.invalidate();
                (j < i ? again : due).add(other);
              }
            }
          }
        }
        due = again;
      }
      // Every visible open window has drawn now; it shows, so its handler runs in the next frame
      // step.
      for (Win w : open()) {
        if (!w.shown && !w.hidden) {
          w.shown = true;
          if (w.onShown != null) {
            w.app.request(w.onShown);
          }
        }
      }
    }

    private Win frontmostVisible() {
      for (Win w : front) {
        if (w.open && !w.hidden) {
          return w;
        }
      }
      return null;
    }

    @Override
    public Handle open(
        String title,
        float width,
        float height,
        com.rethinkj.ui.window.Window.Options options,
        App<?> app) {
      Objects.requireNonNull(title, "title");
      if (of(app) != null) {
        throw new IllegalArgumentException("The app runs in a window already");
      }
      Win w = new Win(this, app, title);
      // A script's images do not depend on the platform: its windows draw text as the first.
      app.textRendering(first.app.textRendering());
      app.clipboard(first.app.clipboard());
      app.scheduler.holdPosts = true;
      app.windows(this);
      app.dialogs(dialogs);
      app.browser(browser);
      app.notifications(notifier);
      app.trays(traysOf(w));
      w.resize(width, height, first.scale);
      if (options.isPositioned()) {
        w.moveTo(options.x(), options.y());
      } else {
        Win on = frontmostVisible();
        if (on != null) {
          w.moveTo(
              on.x + Math.round((on.width * on.scale - width * w.scale) / 2f),
              on.y + Math.round((on.height * on.scale - height * w.scale) / 2f));
        }
      }
      w.fresh = true;
      wins.add(w);
      front.addFirst(w);
      return w;
    }

    @Override
    public List<Handle> all() {
      return List.copyOf(open());
    }

    @Override
    public Handle of(App<?> app) {
      for (Win w : wins) {
        if (w.app == app && w.open) {
          return w;
        }
      }
      return null;
    }

    @Override
    public Place place(App<?> app, float x, float y) {
      Win from = (Win) of(app);
      if (from == null) {
        return null;
      }
      float sx = from.x + x * from.scale;
      float sy = from.y + y * from.scale;
      Win at = under(sx, sy, true);
      return at == null
          ? new Place(sx, sy, null, Float.NaN, Float.NaN, under(sx, sy, false) == null)
          : new Place(sx, sy, at, (sx - at.x) / at.scale, (sy - at.y) / at.scale, false);
    }
  }

  /** A window's name without the quotes around it, if it has them. */
  private static String unquote(String word) {
    return word.length() > 1 && word.startsWith("\"") && word.endsWith("\"")
        ? unescape(word.substring(1, word.length() - 1))
        : word;
  }

  /** A title as a part of a file name: lower case, words joined by hyphens. */
  static String slug(String title) {
    String slug = title
        .toLowerCase(Locale.ROOT)
        .replaceAll("[^a-z0-9]+", "-")
        .replaceFirst("^-", "")
        .replaceFirst("-$", "");
    return slug.isEmpty() ? "window" : slug;
  }

  /** One line of a script, without the space around it. */
  private record Line(int number, String text) {

    Failure fail(String message) {
      return fail(message, null);
    }

    Failure fail(String message, Throwable cause) {
      return new Failure("line " + number + ": " + text + "\n  " + message, cause);
    }

    Failure usage(String step) {
      return fail("Write "
          + switch (step) {
            case "size" ->
              "`size <width> <height>` or `size <width> <height> scale <factor>`, with"
                  + " numbers above 0, for example `size 200 120 scale 2`, and `at <x>,<y>`"
                  + " after it for the window's place on the screen, in physical pixels.";
            case "window" ->
              "`window <name>`: `main` for the first window, else a window's title, quoted"
                  + " if it has spaces, as in `window \"Note 2\"`.";
            case "close" -> "`close` with nothing after it.";
            case "await" ->
              "`await`, or `await <seconds>` with a number above 0 to wait longer than "
                  + (int) AWAIT + " seconds, for example `await 30`; `await progress` or `await"
                  + " progress <seconds>` to wait for a report of work that still runs; `await"
                  + " \"<name>\"` or `await \"<name>\" <seconds>` to wait only for the work"
                  + " that App.background started with that name, as in `await \"save\"`.";
            case "advance" ->
              "`advance <seconds>`, with a number of 0 or more, for example `advance 0.04`.";
            case "frame", "leave" -> "`" + step + "` with nothing after it.";
            case "key" ->
              "`key <name>`, followed by any of shift, control, alt and meta that are held,"
                  + " for example `key Enter` or `key Tab shift` for Shift+Tab, and `down` or"
                  + " `up` for one half of the press, as `key Space down` to hold it.";
            case "type" ->
              "`type \"<text>\"`, with \\\" for a quote and \\\\ for a backslash in the"
                  + " text, for example `type \"hello\"`.";
            case "compose" ->
              "`compose \"<text>\"`, the composition of an input method, quoted as for"
                  + " `type`, for example `compose \"ni\"`; `compose \"\"` ends it.";
            case "clipboard" ->
              "`clipboard \"<text>\"`, the text to put on the clipboard, quoted as for"
                  + " `type`, for example `clipboard \"SELECT 1\"`.";
            case "press", "down" ->
              "`" + step + " <target>`, then `clicks <n>` for the second or third press in a"
                  + " row and any of shift, control, alt and meta that are held, for example"
                  + " `" + step + " #name clicks 2` or `" + step + " #name shift`, or `"
                  + step + " <target> right` for the secondary button, without them. A"
                  + " target is " + TARGET + ".";
            case "up" ->
              "`up <target>`, or `up <target> right` for the secondary button. A target is "
                  + TARGET + ".";
            case "wheel" ->
              "`wheel <target> <deltaX> <deltaY>`, with distances in logical pixels that are"
                  + " positive to scroll down or right, and any of shift, control, alt and meta"
                  + " that are held, for example `wheel #list 0 40` or `wheel #canvas 0 -48"
                  + " control`. A target is " + TARGET + ".";
            case "scroll" ->
              "`scroll <target> row <index>`, which scrolls the list of rows at the target so"
                  + " that the row with that index, counted from 0, is at its top, for"
                  + " example `scroll #list row 5000`. A target is " + TARGET + ".";
            case "dialog" ->
              "`dialog \"<path>\"` with one or more quoted paths, and `filter <n>` after"
                  + " them for the filter chosen, counted from 0, to answer the next file"
                  + " dialog the app opens; `dialog cancel` to cancel it or close a message"
                  + " box; `dialog button \"<text>\"` to press a message box's button;"
                  + " `dialog error \"<text>\"` for a dialog that fails. Write it before the"
                  + " step that opens the dialog.";
            case "notification" ->
              "`notification click \"<title>\"`, to click a desktop notification the app showed. The"
                  + " click arrives as a posted task: `await` and `frame` after it show it.";
            case "tray" ->
              "`tray click \"<label>\"`, or with submenu labels before it as in `tray click"
                  + " \"Theme\" \"Dark\"`, to click an entry of the window's tray menu. The"
                  + " click arrives as a posted task: `await` and `frame` after it show it.";
            case "drop" ->
              "`drop <target> \"<path>\"` with one or more quoted paths, the files another"
                  + " application drops there; `drop <target> text \"<text>\"` for text;"
                  + " `drop over <target>` for such a drag over the target, not yet released;"
                  + " `drop leave` for one that leaves. A target is " + TARGET + ".";
            case "snap" ->
              "`snap <name>`, for example `snap after-press`, to write after-press.png and"
                  + " after-press.tree.txt into the output folder.";
            default ->
              "`" + step + " <target>`. A target is " + TARGET + ", or in another"
                  + " window `in <window> <target>`, or a point of the screen `screen <x>,<y>`.";
          });
    }

    /**
     * The words of the line. Quotes group a label with spaces. A {@code #} starts a comment at the
     * start of the line or before a space; elsewhere it starts a key, as in {@code #switch}.
     */
    List<String> words() {
      List<String> words = new ArrayList<>();
      int i = 0;
      while (true) {
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
          i++;
        }
        if (i == text.length()
            || text.charAt(i) == '#'
                && (words.isEmpty()
                    || i + 1 == text.length()
                    || Character.isWhitespace(text.charAt(i + 1)))) {
          return words;
        }
        int start = i;
        boolean quoted = false;
        for (; i < text.length() && (quoted || !Character.isWhitespace(text.charAt(i))); i++) {
          if (text.charAt(i) == '"') {
            quoted = !quoted;
          } else if (text.charAt(i) == '\\' && quoted) {
            i++;
          }
        }
        if (quoted) {
          throw fail(
              "A quote is not closed. Write a label as label=\"<text>\", with \\\" for a quote and"
                  + " \\\\ for a backslash in the text.");
        }
        words.add(text.substring(start, i));
      }
    }

    double number(String word, boolean aboveZero, String step) {
      if (!NUMBER.matcher(word).matches() || aboveZero && Double.parseDouble(word) == 0) {
        throw usage(step);
      }
      return Double.parseDouble(word);
    }

    /**
     * The point a target stands for, in logical pixels: a position, an element's center, or a
     * point near its edges that {@code at} names.
     */
    float[] point(List<String> target, El root) {
      int at = target.indexOf("at");
      String edges = at < 0 ? null : at == target.size() - 2 ? target.getLast() : "";
      target = at < 0 ? target : target.subList(0, at);
      String text = String.join(" ", target);
      Matcher position = POSITION.matcher(text);
      if (edges != null && (edges.isEmpty() || target.isEmpty() || position.matches())) {
        throw fail(AT);
      }
      if (position.matches()) {
        float x = Float.parseFloat(position.group(1));
        return new float[] {x, Float.parseFloat(position.group(2))};
      }
      int in = target.indexOf("in");
      List<Predicate<El>> tests = new ArrayList<>();
      List<Predicate<El>> stateTests = new ArrayList<>();
      List<String> others = new ArrayList<>(); // the words that are not states
      List<Found> all = new ArrayList<>();
      List<Found> clipped = new ArrayList<>();
      walk(root, false, all, clipped);
      if (in == 0) {
        throw fail(IN);
      }
      if (in > 0) {
        Set<El> inside = inside(target.subList(in + 1, target.size()), root, all);
        tests.add(inside::contains);
        parse(target.subList(0, in), tests, stateTests, others);
        others.addAll(target.subList(in, target.size())); // the scope is no state either
      } else {
        parse(target, tests, stateTests, others);
      }
      List<Predicate<El>> rest = List.copyOf(tests);
      tests.addAll(stateTests);
      Predicate<Found> matching = found -> tests.stream().allMatch(t -> t.test(found.el));
      List<Found> matches = all.stream().filter(matching).toList();
      if (matches.size() == 1) {
        Found found = matches.getFirst();
        return edges == null ? new float[] {found.x, found.y} : near(found, edges, text, root);
      }
      if (matches.isEmpty() && clipped.stream().anyMatch(matching)) {
        throw fail(
            "What matches " + text + " is clipped away in the last frame, for example scrolled"
                + " out of its scroll area, so it cannot be pressed or scrolled. Bring it into view"
                + " first, for example with `wheel <target> <deltaX> <deltaY>` over its scroll"
                + " area." + lists(all));
      }
      if (matches.isEmpty()) {
        Map<El, String> unseen = new HashMap<>();
        unseen(root, null, unseen);
        for (El overlay : root.shownOverlays()) {
          unseen(overlay, null, unseen);
        }
        List<String> why = unseen.entrySet().stream()
            .filter(e -> tests.stream().allMatch(t -> t.test(e.getKey())))
            .map(Map.Entry::getValue)
            .distinct()
            .sorted()
            .toList();
        if (!why.isEmpty()) {
          throw fail("What matches " + text + " is " + String.join(", or ", why)
              + " in the last frame, so it takes no input."
              + (why.stream().anyMatch(w -> w.startsWith("fading"))
                  ? " An element with motion that appears fades in from opacity 0, and one that"
                      + " leaves fades out; the clock moves only with `advance`, so run"
                      + " `advance 1` and `frame` first."
                  : why.stream().anyMatch(w -> w.startsWith("at opacity"))
                      ? " The view gives it that opacity."
                      : "")
              + (why.contains("inert")
                  ? " The view makes it inert (El.inert), as a tooltip is."
                  : ""));
        }
      }
      if (matches.isEmpty()) {
        List<Found> covered = new ArrayList<>();
        walk(root, true, covered, new ArrayList<>());
        if (covered.stream().anyMatch(matching)) {
          throw fail("What matches " + text + " lies below a modal overlay in the last frame, such"
              + " as a dialog, which takes the presses there while it is open. Select an element"
              + " of the overlay, or close it first; the .tree.txt of a snap marks it `modal`.");
        }
      }
      if (matches.isEmpty() && !stateTests.isEmpty() && !others.isEmpty()) {
        // Without its states the selector matches: those elements show which states they have.
        List<Found> near = all.stream()
            .filter(found -> rest.stream().allMatch(t -> t.test(found.el)))
            .toList();
        if (!near.isEmpty()) {
          StringBuilder lines = new StringBuilder();
          for (Found found : near.subList(0, Math.min(near.size(), 20))) {
            TreeDumper.describe(lines.append("    "), found.el, found.left, found.top);
          }
          throw fail(near.size() + " elements of the last frame match " + String.join(" ", others)
              + ", but none has the states of " + text + ":\n" + lines
              + (near.size() > 20 ? "    and " + (near.size() - 20) + " more\n" : "")
              + "  Their lines show the states they have after the rectangle." + lists(all));
        }
      }
      if (matches.isEmpty()) {
        Set<String> keys = new TreeSet<>();
        Set<String> roles = new TreeSet<>();
        Set<String> labels = new TreeSet<>();
        Set<String> texts = new TreeSet<>();
        Set<String> states = new TreeSet<>();
        for (Found found : all) {
          if (found.el.key() != null) {
            keys.add("#" + found.el.key());
          }
          if (found.el.role() != null) {
            roles.add("role=" + found.el.role());
          }
          if (found.el.label() != null) {
            labels.add("label=" + TreeDumper.quote(found.el.label()));
          }
          if (found.el.text() != null) {
            texts.add("text=" + TreeDumper.quoteText(found.el.text().string()));
          }
          for (String state : states(found.el).strip().split(" ")) {
            if (!state.isEmpty() && !state.startsWith("pos=")) { // a position per row says little
              states.add(state);
            }
          }
        }
        throw fail("No element of the last frame matches " + text + ". It has\n"
            + "    keys:   " + listing(keys) + "\n"
            + "    roles:  " + listing(roles) + "\n"
            + "    labels: " + listing(labels) + "\n"
            + (texts.isEmpty() ? "" : "    texts:  " + listing(texts) + "\n")
            + (states.isEmpty() ? "" : "    states: " + listing(states) + "\n")
            + "  Select with these, or press a position x,y. The .tree.txt of a snap shows"
            + " every element with its rectangle." + lists(all));
      }
      StringBuilder rows = new StringBuilder();
      for (Found found : matches) {
        TreeDumper.describe(rows.append("    "), found.el, found.left, found.top);
      }
      throw fail(matches.size() + " elements match " + text + ":\n" + rows
          + "  Add #key, role=, label=, a state or `in <selector>` to the selector until it matches"
          + " one, or press a position x,y inside one of these rectangles.");
    }

    /**
     * The elements strictly inside those of the tree and its overlays that {@code scope} matches,
     * which may be narrowed by an {@code in} of its own. Whether those take input is left to the
     * target, so that its errors say why not.
     */
    Set<El> inside(List<String> scope, El root, List<Found> all) {
      int in = scope.indexOf("in");
      List<Predicate<El>> tests = new ArrayList<>();
      if (in >= 0) {
        tests.add(inside(scope.subList(in + 1, scope.size()), root, all)::contains);
      }
      List<String> words = in < 0 ? scope : scope.subList(0, in);
      if (words.isEmpty()) {
        throw fail(IN);
      }
      parse(words, tests, tests, new ArrayList<>());
      Set<El> every = Collections.newSetFromMap(new IdentityHashMap<>());
      descendants(root, every);
      root.shownOverlays().forEach(overlay -> descendants(overlay, every));
      Set<El> inside = Collections.newSetFromMap(new IdentityHashMap<>());
      every.stream()
          .filter(el -> tests.stream().allMatch(t -> t.test(el)))
          .forEach(el -> el.children().forEach(child -> descendants(child, inside)));
      if (inside.isEmpty()) {
        throw fail("No element of the last frame matches " + String.join(" ", scope)
            + ", or none has elements inside, so nothing lies in it. The .tree.txt of a snap"
            + " shows every element with what lies inside it." + lists(all));
      }
      return inside;
    }

    /** Adds the tests of a selector's words: states to {@code stateTests}, the rest to {@code tests}. */
    void parse(
        List<String> words,
        List<Predicate<El>> tests,
        List<Predicate<El>> stateTests,
        List<String> others) {
      for (String word : words) {
        if (STATE.matcher(word).matches()) {
          String state = " " + word.replace("=true", "") + " ";
          stateTests.add(el -> states(el).contains(state));
          continue;
        }
        if (word.length() > 7 && word.startsWith("value=\"") && word.endsWith("\"")) {
          String value = unescape(word.substring(7, word.length() - 1));
          stateTests.add(el -> value.equals(el.value()));
          continue;
        }
        others.add(word);
        if (word.length() > 1 && word.startsWith("#")) {
          String key = word.substring(1);
          tests.add(el -> key.equals(el.key()));
        } else if (word.length() > 5 && word.startsWith("role=")) {
          String role = word.substring(5);
          tests.add(el -> role.equals(el.role()));
        } else if (word.length() > 7 && word.startsWith("label=\"") && word.endsWith("\"")) {
          String label = unescape(word.substring(7, word.length() - 1));
          tests.add(el -> label.equals(el.label()));
        } else if (word.length() > 6 && word.startsWith("text=\"") && word.endsWith("\"")) {
          String string = unescape(word.substring(6, word.length() - 1));
          tests.add(el -> el.text() != null && string.equals(el.text().string()));
        } else {
          throw fail(word + " is not a target. A target is " + TARGET + ".");
        }
      }
    }

    /** The point that {@code at <edges>} names, from the edges of the element's rectangle. */
    float[] near(Found found, String edges, String text, El root) {
      float[] point = {found.x, found.y};
      boolean[] named = new boolean[2];
      for (String part : edges.split(",", -1)) {
        Matcher edge = EDGE.matcher(part);
        int axis = !edge.matches() ? -1 : edge.group(1) != null ? 0 : 1;
        if (axis < 0 || named[axis]) {
          throw fail(AT);
        }
        named[axis] = true;
        boolean far = part.startsWith("right") || part.startsWith("bottom");
        float size = axis == 0 ? found.el.width() : found.el.height();
        point[axis] = (axis == 0 ? found.left : found.top)
            + (far ? size : 0)
            + Float.parseFloat(edge.group(2));
      }
      float x = point[0];
      float y = point[1];
      // With its edges, as the app's hit test counts them.
      boolean inside = x >= found.left
          && x <= found.left + found.el.width()
          && y >= found.top
          && y <= found.top + found.el.height();
      if (inside && !App.hit(root, x, y).contains(found.el)) {
        throw fail("That point of " + text + " does not show in the last frame: a clip hides it,"
            + " for example of a scroll area it is scrolled out of, or something lies over it,"
            + " such as a scrollbar. A press there would reach what shows instead. Name a point"
            + " of the part that shows, or bring it into view first.");
      }
      return point;
    }
  }

  /** Adds {@code el} and everything inside it to {@code into}. */
  private static void descendants(El el, Set<El> into) {
    into.add(el);
    for (El child : el.children()) {
      descendants(child, into);
    }
  }

  /**
   * As the next method, for a tree and then each overlay shown above it, free of other clips. With
   * a modal overlay open, only for the topmost one and those above it, since a press reaches
   * nothing below it; with {@code covered}, only for what lies below it instead.
   */
  private static void walk(El root, boolean covered, List<Found> all, List<Found> clipped) {
    List<El> layers = new ArrayList<>(List.of(root));
    layers.addAll(root.shownOverlays());
    int modal = layers.size() - 1;
    while (modal > 0
        && !(layers.get(modal).isModal()
            && !layers.get(modal).isExiting()
            && !layers.get(modal).isInert())) {
      modal--;
    }
    float far = Float.POSITIVE_INFINITY;
    for (El layer : covered ? layers.subList(0, modal) : layers.subList(modal, layers.size())) {
      walk(layer, 0, 0, -far, -far, far, far, all, clipped);
    }
  }

  /**
   * For an error about a selector: the elements that {@link #walk} leaves out because they or an
   * ancestor are not shown, each with why, which {@code why} gives for those below such an
   * ancestor.
   */
  private static void unseen(El el, String why, Map<El, String> into) {
    if (!el.isPlaced()) {
      return;
    }
    if (why == null && el.isExiting()) {
      why = "fading out";
    } else if (why == null && el.isInert()) {
      why = "inert";
    } else if (why == null && el.opacity() == 0) {
      why = el.targetOpacity() > 0 ? "fading in, at opacity 0" : "at opacity 0";
    }
    if (why != null) {
      into.put(el, why);
    }
    for (El child : el.children()) {
      unseen(child, why, into);
    }
  }

  /**
   * Collects the elements that take input into {@code all}, and those that their ancestors clip
   * away entirely into {@code clipped}; one that is not placed, invisible or leaving hides its
   * children too. The clip is a rectangle in window coordinates.
   */
  private static void walk(
      El el,
      float parentX,
      float parentY,
      float clipLeft,
      float clipTop,
      float clipRight,
      float clipBottom,
      List<Found> all,
      List<Found> clipped) {
    if (!el.isPlaced() || el.opacity() == 0 || el.isExiting() || el.isInert()) {
      return;
    }
    float left = parentX + el.x();
    float top = parentY + el.y();
    float right = left + el.width();
    float bottom = top + el.height();
    // shortcut: the visible part is taken as a rectangle, without the rounded corners of the clips,
    // so an element that only shows in such a corner may be missed; follow the curves if it shows.
    float visibleLeft = Math.max(left, clipLeft);
    float visibleTop = Math.max(top, clipTop);
    float visibleRight = Math.min(right, clipRight);
    float visibleBottom = Math.min(bottom, clipBottom);
    Found found = new Found(
        el, left, top, (visibleLeft + visibleRight) / 2, (visibleTop + visibleBottom) / 2);
    List<Text.Box> rows = el.rangeBoxes();
    if (rows != null && !rows.isEmpty()) { // a range: the middle of its first row
      Text.Box row = rows.getFirst();
      found = new Found(
          el, left, top, left + row.x() + row.width() / 2, top + row.y() + row.height() / 2);
    }
    boolean visible = left < clipRight && right > clipLeft && top < clipBottom && bottom > clipTop;
    (visible ? all : clipped).add(found);
    Style s = el.style();
    if (s.overflowX != Style.Overflow.VISIBLE || s.overflowY != Style.Overflow.VISIBLE) {
      boolean empty = !(visibleRight > visibleLeft && visibleBottom > visibleTop);
      float far = Float.POSITIVE_INFINITY;
      clipLeft = empty ? far : visibleLeft; // an empty clip leaves nothing below visible
      clipTop = empty ? far : visibleTop;
      clipRight = empty ? -far : visibleRight;
      clipBottom = empty ? -far : visibleBottom;
    }
    for (El child : el.children()) {
      walk(child, left, top, clipLeft, clipTop, clipRight, clipBottom, all, clipped);
    }
  }

  /**
   * For an error about a selector: the virtual lists of the last frame and how to bring one of
   * their rows into existence, or nothing if there are none.
   */
  private static String lists(List<Found> all) {
    StringBuilder rows = new StringBuilder();
    String example = null;
    for (Found found : all) {
      if (found.el.isVirtualList()) {
        TreeDumper.describe(rows.append("    "), found.el, found.left, found.top);
        if (example == null) {
          example = found.el.key() != null
              ? "#" + found.el.key()
              : Math.round(found.x) + "," + Math.round(found.y);
        }
      }
    }
    if (example == null) {
      return "";
    }
    return "\n  A list of rows has only the rows near its visible part as elements, and a selector"
        + " finds only those. The last frame has these lists, with the rows that exist and how many"
        + " there are:\n" + rows + "  To reach another row, scroll its list first: `scroll "
        + example + " row <index>` puts that row at the top of the list at the next `frame`.";
  }

  /** The states of {@link El#dump} but the value, with a space before each and after the last. */
  private static String states(El el) {
    StringBuilder out = new StringBuilder();
    TreeDumper.states(out, el);
    return out.append(' ').toString();
  }

  private static String listing(Set<String> words) {
    return words.isEmpty() ? "none" : String.join(" ", words);
  }

  private static String describeTray(Tray tray) {
    StringBuilder out = new StringBuilder();
    if (tray.tooltip() != null && !tray.tooltip().isEmpty()) {
      out.append("tooltip ").append(TreeDumper.quote(tray.tooltip())).append('\n');
    }
    describeTrayEntries(out, tray.entries(), 0);
    return out.toString();
  }

  private static void describeTrayEntries(StringBuilder out, List<Tray.Entry> entries, int depth) {
    String indent = "  ".repeat(depth);
    for (Tray.Entry entry : entries) {
      out.append(indent);
      switch (entry) {
        case Tray.Button b -> {
          out.append("button ").append(TreeDumper.quote(b.label()));
          if (!b.enabled()) {
            out.append(" disabled");
          }
          out.append('\n');
        }
        case Tray.Checkbox c -> {
          out.append("checkbox ")
              .append(TreeDumper.quote(c.label()))
              .append(c.checked() ? " checked" : " checked=false");
          if (!c.enabled()) {
            out.append(" disabled");
          }
          out.append('\n');
        }
        case Tray.Separator _ -> out.append("separator\n");
        case Tray.Submenu s -> {
          out.append("submenu ").append(TreeDumper.quote(s.label()));
          if (!s.enabled()) {
            out.append(" disabled");
          }
          out.append('\n');
          describeTrayEntries(out, s.entries(), depth + 1);
        }
      }
    }
  }

  /** A character as {@link TreeDumper#quote} writes one of a private use area: <code>&#92;u{E0EB}</code>. */
  private static final Pattern CODE_POINT =
      Pattern.compile("u\\{(10\\p{XDigit}{4}|\\p{XDigit}{1,5})}");

  /** Undoes {@link TreeDumper#quote}. {@link Line#words} made sure a character follows each backslash. */
  private static String unescape(String text) {
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '\\') {
        Matcher codePoint = CODE_POINT.matcher(text).region(++i, text.length());
        if (codePoint.lookingAt()) {
          out.appendCodePoint(Integer.parseInt(codePoint.group(1), 16));
          i = codePoint.end() - 1;
        } else {
          c = text.charAt(i);
          out.append(c == 'n' ? '\n' : c == 'r' ? '\r' : c == 't' ? '\t' : c);
        }
      } else {
        out.append(c);
      }
    }
    return out.toString();
  }
}
