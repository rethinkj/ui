package com.rethinkj.ui.kit;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.kit.Icon.icon;
import static com.rethinkj.ui.kit.Label.label;

import com.rethinkj.ui.App;
import com.rethinkj.ui.Cursor;
import com.rethinkj.ui.Drop;
import com.rethinkj.ui.El;
import com.rethinkj.ui.FileDialog;
import com.rethinkj.ui.Style;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** A target for files from another application that also opens the system file dialog. */
public final class FileDropZone {

  private FileDropZone() {}

  /** Keep one per zone across builds so the highlight lasts while a drag is over it. */
  public static final class State {
    private boolean over;

    private void drop(Drop drop, Consumer<List<Path>> onFiles) {
      over = drop.phase() == Drop.Phase.OVER;
      if (drop.phase() == Drop.Phase.DROP && drop.payload() instanceof List<?> paths) {
        onFiles.accept(paths.stream().map(Path.class::cast).toList());
      }
    }
  }

  /** A file drop zone that ignores dialog errors. */
  public static El fileDropZone(
      App<?> app, FileDialog dialog, State state, Consumer<List<Path>> onFiles) {
    return fileDropZone(app, dialog, state, onFiles, _ -> {});
  }

  /**
   * A button as wide as its parent. Dropping files on it and choosing files with a click, Enter
   * or Space give the app the paths in the order received. Dropped text and a canceled dialog
   * give it nothing. The app decides which paths to accept and how to process them.
   *
   * @param app the app that opens the dialog
   * @param dialog an {@link FileDialog#open open dialog}. Its filters and {@link FileDialog#many}
   *     apply only to the dialog. A drop always delivers all the paths.
   * @param state kept by the app between builds
   * @param onFiles receives an immutable list per drop or choice. Null disables the zone.
   * @param onError receives any error reported by {@link App#fileDialog}
   * @throws IllegalArgumentException if the dialog is for saving or choosing folders
   */
  public static El fileDropZone(
      App<?> app,
      FileDialog dialog,
      State state,
      Consumer<List<Path>> onFiles,
      Consumer<String> onError) {
    Objects.requireNonNull(app, "app");
    Objects.requireNonNull(state, "state");
    Objects.requireNonNull(onError, "onError");
    if (dialog.kind() != FileDialog.Kind.OPEN) {
      throw new IllegalArgumentException("A file drop zone needs an open file dialog");
    }
    Theme theme = Theme.CURRENT.get();
    Texts texts = Texts.CURRENT.get();
    boolean enabled = onFiles != null;
    if (!enabled) {
      state.over = false;
    }
    String choose = texts.chooseFiles();
    float stroke = theme.size().stroke();
    El zone = col()
        .role("button")
        .label(choose)
        .disabled(!enabled)
        .wFull()
        .center()
        .padding(theme.space().xl())
        .gap(theme.space().s())
        .radius(theme.radius().large())
        .fill(theme.surface().panel())
        .border(stroke, enabled ? theme.border().control() : theme.border().subtle())
        .motion(theme.motion().feedback(), false)
        .child(icon(
            Symbol.ARROW_UPLOAD,
            enabled ? Icon.Variant.MUTED : Icon.Variant.DISABLED,
            theme.size().control()))
        .child(line(
            texts.dropFilesHere(),
            enabled ? theme.text().primary() : theme.text().disabled()))
        .child(line(choose, enabled ? theme.accent().edge() : theme.text().disabled()));
    if (!enabled) {
      return zone;
    }
    zone.focusable()
        .focusRing(theme.accent().edge())
        .focusRingGap(theme.size().ringGap())
        .cursor(Cursor.POINTER)
        .onFileDrop(drop -> state.drop(drop, onFiles))
        .onPress(() -> app.fileDialog(
            dialog,
            choice -> {
              if (!choice.cancelled()) {
                onFiles.accept(choice.paths());
              }
            },
            onError));
    if (state.over) {
      return zone.fill(theme.surface().navigation())
          .border(theme.size().indicator(), theme.accent().edge())
          .padding(theme.space().xl() + stroke - theme.size().indicator());
    }
    return zone.whenHovered(e ->
            e.fill(theme.surface().inputHover()).border(stroke, theme.border().strong()))
        .whenPressed(
            e -> e.fill(Theme.over(theme.surface().panel(), theme.surface().pressed())));
  }

  private static El line(String text, int color) {
    return label(Label.Variant.STRONG, text)
        .color(color)
        .wFull()
        .wrapText()
        .textAlign(Style.Align.CENTER);
  }
}
