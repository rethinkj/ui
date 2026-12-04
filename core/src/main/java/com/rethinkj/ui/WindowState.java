package com.rethinkj.ui;

/**
 * What the window that shows a view is like while the view is built: whether it is active, with
 * the system's keyboard focus, whether it is maximized, its scale, whether its text falls back to
 * the system's fonts, and whether Caps Lock is on. A title bar of the app's own
 * reads it ({@link #CURRENT}) to look quieter in an inactive window and to show Restore in place of
 * Maximize; a component that measures text while it is built shapes it at the scale ({@link
 * Text#scale(float)}) and with the same fonts ({@link Text#systemFonts(boolean)}), so that it gets
 * the width layout will; a password field reads {@link #capsLock} to warn when Caps Lock is on.
 * The app gives it to the whole view
 * from what its window last said ({@link App#windowActive}, {@link App#windowMaximized(boolean)},
 * {@link App#resize}, {@link App#capsLock(boolean)}) and builds the view again when any of them
 * changes; without a window, as in
 * a script, the window is active and not maximized, at the script's scale, its text falls back
 * to the system's fonts only if the app says so ({@link App#systemFonts(boolean)}), and Caps Lock
 * is off until toggled.
 *
 * @param active whether the window has the system's keyboard focus
 * @param maximized whether the window is maximized
 * @param scale the window's scale, in physical pixels per logical pixel
 * @param systemFonts whether characters the fonts lack come from the system's fonts ({@link
 *     App#systemFonts()})
 * @param capsLock whether Caps Lock is on, as the window last reported it
 */
public record WindowState(
    boolean active, boolean maximized, float scale, boolean systemFonts, boolean capsLock) {

  /** The state of the window that shows the view being built; at a scale of 1 outside an app. */
  public static final Context<WindowState> CURRENT =
      new Context<>(new WindowState(true, false, 1, false, false));

  /** A window state with Caps Lock off. */
  public WindowState(boolean active, boolean maximized, float scale, boolean systemFonts) {
    this(active, maximized, scale, systemFonts, false);
  }
}
