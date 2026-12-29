package com.rethinkj.ui.timeline;

/** German labels and time formats. */
public class GermanTimelineTexts implements TimelineTexts {
  @Override
  public String playhead() {
    return "Abspielposition";
  }

  @Override
  public String loop() {
    return "Schleife";
  }

  @Override
  public String overview() {
    return "Übersicht";
  }

  @Override
  public String interval(String start, String end) {
    return start + " – " + end;
  }

  @Override
  public String beat(long bar, int beat, int division) {
    return TimelineTexts.super.beat(bar, beat, division);
  }

  @Override
  public String time(long millis) {
    return TimelineTexts.super.time(millis).replace('.', ',');
  }
}
