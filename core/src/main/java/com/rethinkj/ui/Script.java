package com.rethinkj.ui;

import com.rethinkj.ui.ScriptTargets.Point;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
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
 * key "#" control                    # quote the key to keep it out of the comment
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
 * <p>Each {@code snap} saves a PNG and tree per open window. Extra windows use their title as a
 * file prefix. Each window with a tray icon adds a {@code .tray.txt} listing, and the original
 * window writes {@code .clipboard.txt} if the shared clipboard has text. The earliest window
 * still open also records these desktop actions when present:
 *
 * <ul>
 *   <li>{@code .opened.txt} lists the addresses passed to {@link App#openUri}.
 *   <li>{@code .notifications.txt} lists the quoted title and body of each notification, with
 *       {@code closed} after withdrawn ones.
 *   <li>{@code .windows.txt} lists open windows front to back when more than one is open or any
 *       are hidden, marking hidden ones with {@code hidden}.
 * </ul>
 *
 * <p>A script opens no browser and shows no desktop notifications or tray icons. Use {@code
 * notification click "<title>"} or {@code tray click "<label>" ["<label>"...]} to activate them.
 * Both {@code press} and {@code wheel} act at their target without moving the pointer. The hover
 * stays where {@code move} left it.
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
  /** How many seconds {@code await} waits for the app's work unless it says otherwise. */
  private static final double AWAIT = 10;

  private static final Pattern NUMBER = Pattern.compile("\\d+(\\.\\d+)?");
  private static final Pattern INDEX = Pattern.compile("\\d{1,10}");
  private static final Pattern CLICKS = Pattern.compile("[1-9]\\d{0,2}");
  private static final Pattern SIGNED = Pattern.compile("-?\\d+(\\.\\d+)?");

  private Script() {}

  /**
   * Gives an app's {@code main} the command line of a script: with {@code --script <file> --out
   * <folder>} it runs the file against {@code app}, prints each file it wrote and returns true.
   * With neither option present, it returns false so {@code main} can open its window. Supplying
   * just one option causes a {@link Failure}.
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
   * @return all files written in order, including each window's PNG and tree and any clipboard,
   *     address, notification, tray or window listings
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
    Snapshots snaps = new Snapshots(out);
    Line pending = null; // the first step since the last frame, which that frame does not show
    List<String> lines = script.lines().toList();
    for (int i = 0; i < lines.size(); i++) {
      Line line = new Line(i + 1, lines.get(i).strip());
      List<String> words = line.words();
      if (words.isEmpty()) {
        continue;
      }
      Step step = new Step(line, words.getFirst(), words.subList(1, words.size()));
      pending = step.run(desk, snaps, pending);
    }
    Answer unused = desk.answers.peek();
    if (unused != null) {
      throw unused.line.fail(
          "No dialog opened after this answer, so it answered nothing. A `dialog`"
              + " step answers the next dialog the app opens, in a frame after it: write it before the"
              + " step whose handler opens the dialog, as before `press #open` and its `frame`.");
    }
    return snaps.written;
  }

  /** One command with its arguments and the source line for diagnostics. */
  private record Step(Line line, String verb, List<String> args) {
    /** Returns the first step still missing from the last frame, or null when it is current. */
    Line run(Desk desk, Snapshots snaps, Line pending) throws IOException {
      Win win = desk.current();
      switch (verb) {
        case "size" -> resize(win);
        case "window" -> desk.select(line, unquote(argument()));
        case "close" -> {
          noArguments();
          win.request();
        }
        case "press", "down", "up" -> press(desk);
        case "move" -> move(desk);
        case "leave" -> {
          noArguments();
          (desk.pointer == null ? win : desk.pointer).app.pointerLeave();
          desk.pointer = null;
        }
        case "wheel" -> wheel(desk);
        case "scroll" -> scroll(win.app);
        case "key" -> key(win.app);
        case "type", "compose", "clipboard" -> text(win.app);
        case "focus" -> focus(win.app);
        case "advance" -> {
          double seconds = line.number(argument(), false, verb);
          for (Win each : desk.open()) {
            each.app.advance(seconds);
          }
        }
        case "await" -> await(desk);
        case "dialog" -> desk.answers.add(answer(line, args));
        case "notification" -> notification(desk);
        case "tray" -> tray(win);
        case "drop" -> drop(win);
        case "frame" -> frame(desk);
        case "snap" -> snaps.save(line, desk, argument(), pending);
        default ->
          throw line.fail("There is no step " + verb
              + ". The steps are size, window, close, press, down, up, move, leave,"
              + " wheel, scroll, key, type, compose, clipboard, dialog, notification, tray, drop,"
              + " focus, advance, await, frame and snap.");
      }
      return switch (verb) {
        case "frame" -> null;
        case "snap", "clipboard", "window", "dialog" -> pending;
        default -> pending == null ? line : pending;
      };
    }

    private void noArguments() {
      if (!args.isEmpty()) {
        throw line.usage(verb);
      }
    }

    private String argument() {
      if (args.size() != 1) {
        throw line.usage(verb);
      }
      return args.getFirst();
    }

    private static int takeModifiers(List<String> words) {
      int modifiers = 0;
      while (!words.isEmpty()) {
        int bit = modifier(words.getLast());
        if (bit == 0) {
          break;
        }
        modifiers |= bit;
        words.removeLast();
      }
      return modifiers;
    }

    private void resize(Win win) {
      List<String> size = new ArrayList<>(args);
      Point at = null;
      int where = size.indexOf("at");
      if (where >= 2) {
        at = where + 1 < size.size() ? Point.parse(size.get(where + 1)) : null;
        if (at == null) {
          throw line.usage(verb);
        }
        size.subList(where, where + 2).clear();
      }
      boolean scaled = size.size() == 4 && size.get(2).equals("scale");
      if (size.size() != 2 && !scaled) {
        throw line.usage(verb);
      }
      win.resize(
          (float) line.number(size.get(0), true, verb),
          (float) line.number(size.get(1), true, verb),
          scaled ? (float) line.number(size.get(3), true, verb) : 1);
      if (at != null) {
        win.moveTo(Math.round(at.x()), Math.round(at.y()));
      }
    }

    private void press(Desk desk) {
      // Options may follow the target in any order. A release only accepts the button.
      List<String> target = new ArrayList<>(args);
      int clicks = 1;
      int modifiers = 0;
      boolean right = false;
      while (!target.isEmpty()) {
        int modifier = verb.equals("up") ? 0 : modifier(target.getLast());
        if (target.getLast().equals("right") && !right) {
          right = true;
          target.removeLast();
        } else if (modifier != 0) {
          modifiers |= modifier;
          target.removeLast();
        } else if (!verb.equals("up")
            && target.size() > 1
            && target.get(target.size() - 2).equals("clicks")) {
          if (!CLICKS.matcher(target.getLast()).matches()) {
            throw line.usage(verb);
          }
          clicks = Integer.parseInt(target.getLast());
          target.subList(target.size() - 2, target.size()).clear();
        } else {
          break;
        }
      }
      if (target.isEmpty() || right && (clicks != 1 || modifiers != 0)) {
        throw line.usage(verb);
      }
      Aim aim = desk.aim(line, target, "there is nothing to press");
      // The window a press began in has the pointer until its release, as SDL captures it.
      Win to = verb.equals("press") || desk.held == null ? aim.win : desk.held;
      Point at = aim.in(to);
      desk.pointerTo(to);
      if (!verb.equals("up")) {
        desk.held = verb.equals("down") ? to : null;
        if (right) {
          to.app.secondaryDown(at.x(), at.y());
        } else {
          to.app.pointerDown(at.x(), at.y(), clicks, modifiers);
        }
      }
      if (!verb.equals("down")) {
        desk.held = null;
        if (right) {
          to.app.secondaryUp(at.x(), at.y());
        } else {
          to.app.pointerUp(at.x(), at.y());
        }
      }
    }

    private void move(Desk desk) {
      List<String> target = new ArrayList<>(args);
      int modifiers = takeModifiers(target);
      if (target.isEmpty()) {
        throw line.usage(verb);
      }
      Aim aim = desk.aim(line, target, "there is nothing to move over");
      Win to = desk.held == null ? aim.win : desk.held;
      Point at = aim.in(to);
      desk.pointerTo(to);
      desk.lastMove = aim.screen;
      to.app.pointerMove(at.x(), at.y(), modifiers);
    }

    private void wheel(Desk desk) {
      List<String> rest = new ArrayList<>(args); // the target, the deltas, the modifiers
      int modifiers = takeModifiers(rest);
      if (rest.size() < 3
          || !SIGNED.matcher(rest.get(rest.size() - 2)).matches()
          || !SIGNED.matcher(rest.getLast()).matches()) {
        throw line.usage(verb);
      }
      Aim aim = desk.aim(line, rest.subList(0, rest.size() - 2), "there is nothing to scroll");
      Point at = aim.point;
      aim.win.app.wheel(
          at.x(),
          at.y(),
          Float.parseFloat(rest.get(rest.size() - 2)),
          Float.parseFloat(rest.getLast()),
          modifiers);
    }

    private void scroll(App<?> app) {
      if (args.size() < 3
          || !args.get(args.size() - 2).equals("row")
          || !INDEX.matcher(args.getLast()).matches()) {
        throw line.usage(verb);
      }
      needsFrame(line, app, "there is nothing to scroll");
      List<String> target = args.subList(0, args.size() - 2);
      Point at = ScriptTargets.resolve(line, target, app.tree());
      El list = app.listAt(at.x(), at.y());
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

    private void key(App<?> app) {
      if (args.isEmpty()) {
        throw line.usage(verb);
      }
      String name = unquote(args.getFirst());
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
          throw line.usage(verb);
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

    private void text(App<?> app) {
      String word = argument();
      // Only type needs text: compose "" ends a composition, clipboard "" empties it.
      if (word.length() < (verb.equals("type") ? 3 : 2)
          || !word.startsWith("\"")
          || !word.endsWith("\"")) {
        throw line.usage(verb);
      }
      String text = unescape(strip(word));
      switch (verb) {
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

    private void focus(App<?> app) {
      if (args.isEmpty()) {
        throw line.usage(verb);
      }
      needsFrame(line, app, "there is nothing to focus");
      Point at = ScriptTargets.resolve(line, args, app.tree());
      if (app.focusAt(at.x(), at.y()) == null) {
        String rows = ScriptTargets.focusable(app.tree());
        throw line.fail("Neither the element at " + String.join(" ", args) + " nor one around it is"
            + " focusable, so the focus cannot go there. "
            + (rows.isEmpty()
                ? "No element of the last frame is; El.focusable() marks one."
                : "These elements of the last frame are:\n" + rows + "  Select one of them."));
      }
    }

    private void await(Desk desk) {
      boolean progress = !args.isEmpty() && args.getFirst().equals("progress");
      String work =
          !args.isEmpty() && quoted(args.getFirst()) ? unescape(strip(args.getFirst())) : null;
      List<String> rest = progress || work != null ? args.subList(1, args.size()) : args;
      if (rest.size() > 1) {
        throw line.usage(verb);
      }
      double seconds = rest.isEmpty() ? AWAIT : line.number(rest.getFirst(), true, verb);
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

    private void notification(Desk desk) {
      if (args.size() != 2 || !args.getFirst().equals("click") || !quoted(args.getLast())) {
        throw line.usage(verb);
      }
      desk.clickNotification(line, unescape(strip(args.getLast())));
    }

    private void tray(Win win) {
      if (args.size() < 2 || !args.getFirst().equals("click")) {
        throw line.usage(verb);
      }
      List<String> path = new ArrayList<>();
      for (String word : args.subList(1, args.size())) {
        if (!quoted(word)) {
          throw line.usage(verb);
        }
        path.add(unescape(strip(word)));
      }
      win.desk.clickTray(line, win, path);
    }

    private void drop(Win win) {
      Desk desk = win.desk;
      if (args.size() == 1 && args.getFirst().equals("leave")) {
        (desk.dropping == null ? win : desk.dropping).app.fileDragLeave();
        desk.dropping = null;
        return;
      }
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
        throw line.usage(verb);
      }
      Aim aim = desk.aim(line, target, "there is nothing to drop on");
      Point at = aim.point;
      if (desk.dropping != null && desk.dropping != aim.win && desk.dropping.open) {
        desk.dropping.app.fileDragLeave();
      }
      aim.win.app.fileDragOver(at.x(), at.y());
      desk.dropping = over ? aim.win : null;
      if (!over) {
        aim.win.app.fileDrop(at.x(), at.y(), files, text);
      }
    }

    private void frame(Desk desk) {
      noArguments();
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
  }

  /** Output paths and snap names belong to one run, even when the desktop survives it. */
  private static final class Snapshots {
    private final Path folder;
    private final List<Path> written = new ArrayList<>();
    private final Map<Path, Integer> snapped = new HashMap<>();

    Snapshots(Path out) {
      folder = out.toAbsolutePath().normalize();
    }

    void save(Line line, Desk desk, String label, Line pending) throws IOException {
      if (pending != null && desk.first.app.tree() != null) {
        throw line.fail("The last frame does not show line " + pending.number + " (" + pending.text
            + ") yet. Add `frame` before this line: only `frame` runs the handlers,"
            + " rebuilds the view and moves what is animated.");
      }
      List<Win> open = desk.open();
      for (Win win : open) {
        String name = win == desk.first ? label : slug(win.title) + "-" + label;
        frame(line, win, name);
        if (win == desk.first) {
          String clipboard = win.app.clipboard().read();
          if (!clipboard.isEmpty()) {
            text(name, ".clipboard.txt", clipboard);
          }
        }
        // Shared files follow the earliest window still open, even after the first closes.
        boolean firstOpen = win == open.getFirst();
        if (firstOpen && !desk.opened.isEmpty()) {
          text(name, ".opened.txt", String.join("\n", desk.opened) + "\n");
        }
        if (firstOpen && !desk.notifications.isEmpty()) {
          text(name, ".notifications.txt", notifications(desk));
        }
        if (win.tray != null) {
          text(name, ".tray.txt", describeTray(win.tray));
        }
        if (firstOpen && (open.size() > 1 || win.hidden)) {
          text(name, ".windows.txt", windows(desk));
        }
      }
    }

    private void frame(Line line, Win win, String name) throws IOException {
      Path png;
      try {
        png = folder.resolve(name + ".png").normalize();
      } catch (InvalidPathException e) {
        throw line.fail(name + " is not a file name: " + e.getReason() + ".");
      }
      if (!png.startsWith(folder)) {
        throw line.fail(name + " leads out of the output folder. Use a name inside it, such as"
            + " after-press or press/after.");
      }
      Integer earlier = snapped.putIfAbsent(png, line.number);
      if (earlier != null) {
        throw line.fail("The snap on line " + earlier + " wrote these files. Use another name.");
      }
      if (win.app.tree() == null) {
        throw line.fail("No frame has run yet, so there is nothing to snap. Add `frame`"
            + " before this line.");
      }
      Headless.Frame frame = win.app.render();
      Files.createDirectories(png.getParent());
      written.add(Files.write(png, Png.encode(frame.pixels())));
      text(name, ".tree.txt", frame.tree());
    }

    private void text(String name, String suffix, String content) throws IOException {
      written.add(Files.writeString(folder.resolve(name + suffix).normalize(), content));
    }

    private static String notifications(Desk desk) {
      StringBuilder out = new StringBuilder();
      for (Desk.Notice notice : desk.notifications) {
        out.append(TreeDumper.quote(notice.title))
            .append(' ')
            .append(TreeDumper.quote(notice.body))
            .append(notice.closed ? " closed" : "")
            .append('\n');
      }
      return out.toString();
    }

    private static String windows(Desk desk) {
      StringBuilder out = new StringBuilder();
      for (Win win : desk.front) {
        out.append(TreeDumper.quote(win.title))
            .append(' ')
            .append(slug(win.title))
            .append(win.hidden ? " hidden" : "")
            .append('\n');
      }
      return out.toString();
    }

    private static String describeTray(Tray tray) {
      StringBuilder out = new StringBuilder();
      if (tray.tooltip() != null && !tray.tooltip().isEmpty()) {
        out.append("tooltip ").append(TreeDumper.quote(tray.tooltip())).append('\n');
      }
      describeTrayEntries(out, tray.entries(), 0);
      return out.toString();
    }

    private static void describeTrayEntries(
        StringBuilder out, List<Tray.Entry> entries, int depth) {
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
      long index = Long.parseLong(rest.getLast());
      if (index > Integer.MAX_VALUE) {
        throw line.usage("dialog");
      }
      filter = (int) index;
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

  /** A target's point in logical pixels of the window it was found in, and on the screen. */
  private record Aim(Win win, Point point, Point screen) {
    Aim(Win win, Point point) {
      this(win, point, win.toScreen(point.x(), point.y()));
    }

    /** The point in logical pixels of {@code to}, through the screen if it is another window. */
    Point in(Win to) {
      return to == win ? point : to.fromScreen(screen);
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
        Point at = fromScreen(desk.lastMove);
        app.pointerAt(at.x(), at.y());
      }
    }

    Point fromScreen(Point screen) {
      return new Point((screen.x() - x) / scale, (screen.y() - y) / scale);
    }

    Point toScreen(float localX, float localY) {
      return new Point(x + localX * scale, y + localY * scale);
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
    Point lastMove = new Point(0, 0); // physical screen pixels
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
                    + " is disabled and cannot be clicked.");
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
        Point screen = Point.parse(target.getLast());
        if (screen == null) {
          throw line.fail("Write `screen <x>,<y>`, a point of the screen in physical pixels.");
        }
        Aim at =
            held != null ? new Aim(held, held.fromScreen(screen), screen) : under(screen, false);
        if (at == null) {
          throw line.fail(
              "No window lies at " + target.getLast() + " on the screen, so " + consequence + ".");
        }
        return at;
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
            "No frame has run yet, so " + consequence + ". Add `frame` before this line.");
      }
      return new Aim(in, ScriptTargets.resolve(line, rest, in.app.tree()));
    }

    /** The pointer moves into {@code to}: the window it was in before sees it leave. */
    void pointerTo(Win to) {
      if (pointer != null && pointer != to && pointer.open) {
        pointer.app.pointerLeave();
      }
      pointer = to;
    }

    /** The target in the topmost visible window that holds a screen point, or null. */
    Aim under(Point screen, boolean drops) {
      for (Win win : front) {
        if (!win.open || win.hidden || drops && !win.dropTarget) {
          continue;
        }
        Point at = win.fromScreen(screen);
        if (at.x() >= 0 && at.y() >= 0 && at.x() < win.width && at.y() < win.height) {
          return new Aim(win, at, screen);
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
      Point screen = from.toScreen(x, y);
      Aim at = under(screen, true);
      return at == null
          ? new Place(
              screen.x(), screen.y(), null, Float.NaN, Float.NaN, under(screen, false) == null)
          : new Place(screen.x(), screen.y(), at.win, at.point.x(), at.point.y(), false);
    }
  }

  /** A window or key name, with optional quotes and escapes. */
  private static String unquote(String word) {
    return word.length() > 1 && word.startsWith("\"") && word.endsWith("\"")
        ? unescape(strip(word))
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
  record Line(int number, String text) {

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
                  + " target is " + ScriptTargets.TARGET + ".";
            case "up" ->
              "`up <target>`, or `up <target> right` for the secondary button. A target is "
                  + ScriptTargets.TARGET + ".";
            case "wheel" ->
              "`wheel <target> <deltaX> <deltaY>`, with distances in logical pixels that are"
                  + " positive to scroll down or right, and any of shift, control, alt and meta"
                  + " that are held, for example `wheel #list 0 40` or `wheel #canvas 0 -48"
                  + " control`. A target is " + ScriptTargets.TARGET + ".";
            case "focus" ->
              "`focus <target>` for the active window. To focus an element in another window,"
                  + " switch windows first with `window <name>`. A target is "
                  + ScriptTargets.TARGET + ".";
            case "scroll" ->
              "`scroll <target> row <index>`, which scrolls the list of rows at the target so"
                  + " that the row with that index, counted from 0, is at its top, for"
                  + " example `scroll #list row 5000`. A target is " + ScriptTargets.TARGET + ".";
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
                  + " `drop leave` for one that leaves. A target is " + ScriptTargets.TARGET + ".";
            case "snap" ->
              "`snap <name>`, for example `snap after-press`, to write after-press.png and"
                  + " after-press.tree.txt into the output folder.";
            default ->
              "`" + step + " <target>`. A target is " + ScriptTargets.TARGET + ", or in another"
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
  }

  /** A character as {@link TreeDumper#quote} writes one of a private use area: <code>&#92;u{E0EB}</code>. */
  private static final Pattern CODE_POINT =
      Pattern.compile("u\\{(10\\p{XDigit}{4}|\\p{XDigit}{1,5})}");

  /** Undoes {@link TreeDumper#quote}. {@link Line#words} made sure a character follows each backslash. */
  static String unescape(String text) {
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
