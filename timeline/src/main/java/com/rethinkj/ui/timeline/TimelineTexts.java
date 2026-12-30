package com.rethinkj.ui.timeline;

import com.rethinkj.ui.Context;
import java.util.Locale;

/** The labels and time formats of the timeline, in English unless the app supplies another language. */
public interface TimelineTexts {
  TimelineTexts ENGLISH = new TimelineTexts() {};
  Context<TimelineTexts> CURRENT = new Context<>(ENGLISH);

  default String playhead() {
    return "Playhead";
  }

  default String loop() {
    return "Loop";
  }

  default String overview() {
    return "Overview";
  }

  default String timeline() {
    return "Timeline";
  }

  /** Visible clips in a track overview and how many of them are selected. */
  default String clipOverview(int visible, int selected) {
    return visible + (visible == 1 ? " clip" : " clips") + " · " + selected + " selected";
  }

  default String pianoRoll() {
    return "Piano roll";
  }

  /** Visible notes in a pitch row overview and how many of them are selected. */
  default String noteOverview(int visible, int selected) {
    return visible + (visible == 1 ? " note" : " notes") + " · " + selected + " selected";
  }

  default String velocity() {
    return "Velocity";
  }

  /** The short heading beside the velocity lane. Notes and the control keep the full name. */
  default String velocityCaption() {
    return velocity();
  }

  /** A note name with C4 at MIDI pitch 60. */
  default String pitch(int number) {
    return java.util.List.of("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
            .get(number % 12)
        + (number / 12 - 1);
  }

  default String note(String name, String interval, int velocity) {
    return name + " · " + interval + " · " + velocity() + " " + velocity;
  }

  default String automation() {
    return "Automation";
  }

  default String point(String time, boolean hold) {
    return time + " · " + (hold ? "Hold" : "Linear");
  }

  default String percentage(double value) {
    return String.format(Locale.ROOT, "%.1f%%", value * 100);
  }

  default String interval(String start, String end) {
    return start + " – " + end;
  }

  /** The one-based bar, beat and subdivision, omitting the first subdivision. */
  default String beat(long bar, int beat, int division) {
    return bar + "." + beat + (division > 1 ? "." + division : "");
  }

  /** A time in minutes and seconds, with milliseconds where needed. */
  default String time(long millis) {
    String base = String.format(Locale.ROOT, "%d:%02d", millis / 60000, millis / 1000 % 60);
    return millis % 1000 == 0 ? base : base + String.format(Locale.ROOT, ".%03d", millis % 1000);
  }
}
