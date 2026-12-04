package com.rethinkj.ui.kit;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.FileDialog;
import com.rethinkj.ui.Len;
import java.io.IOError;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A path in a {@link TextField text field} with a browse button inside the frame at the right that
 * opens a system {@link FileDialog} through {@link App#fileDialog}, and an optional clear button
 * ({@link Options#clearable}) while the field is not empty. Users can type or paste a path directly
 * or choose one from the dialog (open file, save file or folder, with any filters the dialog sets).
 *
 * <pre>{@code
 * FileField.fileField(
 *     app,
 *     FileDialog.save("Export CSV").filter("CSV", "csv").fileName("orders.csv"),
 *     state.exportPath,
 *     state::exportPath,
 *     FileField.options().placeholder("Path to CSV file").clearable())
 * }</pre>
 *
 * <p>When the dialog has no starting folder of its own ({@link FileDialog#folder}) and the current
 * path's parent folder exists (a relative path from the working directory), browsing starts
 * there; an unparsable path leaves the dialog as it is. A dialog with {@link FileDialog#multiple} is refused, because a file field holds one path.
 *
 * <p>The buttons leave the focus where it is when pressed ({@link El#keepFocus}); Tab reaches them
 * after the field while enabled, with the frame keeping its focused look ({@link
 * El#whenFocusWithin}), or the danger border of an invalid field in a {@link Form}. The result is a
 * box with the field and its trailing buttons, {@link Theme.Sizes#field} wide unless the view sizes
 * it with {@code .w(...)}, {@code .wFull()} or {@code .grow(...)}. The field's label is {@link
 * Options#placeholder}, or the title of the {@link Form} field or {@link Group} row it is in;
 * {@code .label(...)} on the result would label the box, not the field.
 */
public final class FileField {

  private FileField() {}

  /**
   * What a file field sets beyond its dialog, path and handler; {@link #options()} has no
   * placeholder, no clear button and ignores dialog errors.
   */
  public static final class Options {
    private String placeholder;
    private boolean clearable;
    private Consumer<String> onError;

    private Options() {}

    /**
     * Shown while the path is empty, and the field's label unless a {@link Form} or {@link Group}
     * sets another; null for none.
     */
    public Options placeholder(String placeholder) {
      this.placeholder = placeholder;
      return this;
    }

    /** Shows a clear button ({@link Texts#clear}) before the browse button while the path is not empty. */
    public Options clearable() {
      this.clearable = true;
      return this;
    }

    /** Receives any error {@link App#fileDialog} reports; null or unset ignores errors. */
    public Options onError(Consumer<String> onError) {
      this.onError = onError;
      return this;
    }
  }

  /** Default options: no placeholder, no clear button and no error handler. */
  public static Options options() {
    return new Options();
  }

  /**
   * A file field with default {@link #options()}.
   *
   * @param app the app the field is in, which opens the system file dialog ({@link App#fileDialog})
   * @param dialog the file dialog to open when browsing; must not allow {@link FileDialog#multiple}
   * @param path the path to show, from the app's state; null shows as empty
   * @param onChange receives the new path after each edit, choice or clear; null disables the field
   *     and its browse button
   * @throws IllegalArgumentException if {@code dialog.multiple()} is true
   */
  public static El fileField(
      App<?> app, FileDialog dialog, String path, Consumer<String> onChange) {
    return fileField(app, dialog, path, onChange, options());
  }

  /**
   * @param app the app the field is in, which opens the system file dialog ({@link App#fileDialog})
   * @param dialog the file dialog to open when browsing; must not allow {@link FileDialog#multiple}
   * @param path the path to show, from the app's state; null shows as empty
   * @param onChange receives the new path after each edit, choice or clear; null disables the field
   *     and its browse button
   * @param options placeholder, clear button and error handler
   * @throws IllegalArgumentException if {@code dialog.multiple()} is true
   */
  public static El fileField(
      App<?> app, FileDialog dialog, String path, Consumer<String> onChange, Options options) {
    Objects.requireNonNull(app, "app");
    Objects.requireNonNull(dialog, "dialog");
    Objects.requireNonNull(options, "options");
    if (dialog.multiple()) {
      throw new IllegalArgumentException(
          "A file field holds one path, so its dialog cannot allow several: " + dialog);
    }
    Theme theme = Theme.CURRENT.get();
    String text = path == null ? "" : path;
    boolean enabled = onChange != null;
    El field = TextField.textField(text, options.placeholder, onChange).wFull();
    Consumer<String> onError = options.onError != null ? options.onError : _ -> {};
    El browse = FieldActions.button(
            theme,
            Symbol.FOLDER_OPEN,
            Texts.CURRENT.get().browse(),
            enabled ? () -> browse(app, dialog, text, onChange, onError) : null)
        .key("browse");
    if (enabled) {
      browse.focusable().focusRing(theme.accent().edge());
    }
    boolean showClear = enabled && options.clearable && !text.isEmpty();
    El box;
    if (showClear) {
      float paddingRight =
          theme.size().control() + FieldActions.size(theme) + theme.space().xs();
      El[] clear = new El[1];
      clear[0] = FieldActions.clearButton(theme, () -> {
            // Clear goes with the text: its own focus goes back to the field, not on to Browse.
            boolean hadFocus = app.focused() == clear[0];
            onChange.accept("");
            if (hadFocus) {
              app.focus(field);
            }
          })
          .key("clear")
          .focusable()
          .focusRing(theme.accent().edge());
      box = FieldActions.embed(theme, field, clear[0], paddingRight)
          .w(theme.size().field());
      clear[0].style().right = Len.px(theme.size().control());
      box.child(FieldActions.place(theme, field, browse, paddingRight));
    } else {
      box = FieldActions.embed(theme, field, browse, theme.size().control())
          .w(theme.size().field());
    }
    if (enabled) {
      box.whenFocusWithin(e -> {
        // An invalid field (TextField#invalid, also set after this by a form) keeps its danger
        // border.
        if (field.borderColor() != theme.status().danger()) {
          TextField.edge(theme, field, theme.accent().color(), theme.accent().color());
        }
      });
    }
    return box;
  }

  /**
   * A file field of a {@link Prop}: its path, written back on each edit or choice, with the error
   * of its field when the prop comes from an {@link Editing}. A prop that cannot be written
   * disables it.
   */
  public static El fileField(App<?> app, FileDialog dialog, Prop<String> path) {
    return fileField(app, dialog, path, options());
  }

  /** A file field of a {@link Prop} with {@link Options}, as {@link #fileField(App, FileDialog, Prop)}. */
  public static El fileField(App<?> app, FileDialog dialog, Prop<String> path, Options options) {
    Objects.requireNonNull(path, "path");
    Theme theme = Theme.CURRENT.get();
    String text = path.get();
    return Prop.shown(
        theme, fileField(app, dialog, text == null ? "" : text, path.onChange(), options), path);
  }

  private static void browse(
      App<?> app,
      FileDialog dialog,
      String path,
      Consumer<String> onChange,
      Consumer<String> onError) {
    app.fileDialog(
        startIn(dialog, path),
        choice -> {
          if (!choice.cancelled()) {
            onChange.accept(choice.path().toString());
          }
        },
        onError);
  }

  /** Starts the dialog in {@code path}'s parent folder when it exists and the dialog has none. */
  private static FileDialog startIn(FileDialog dialog, String path) {
    if (dialog.folder() != null || path.isEmpty()) {
      return dialog;
    }
    try {
      Path parent = Path.of(path).toAbsolutePath().getParent();
      if (parent != null && Files.isDirectory(parent)) {
        return dialog.in(parent);
      }
    } catch (InvalidPathException | IOError _) {
      // An unparsable path, or a drive that is not there, leaves the dialog as it is.
    }
    return dialog;
  }
}
