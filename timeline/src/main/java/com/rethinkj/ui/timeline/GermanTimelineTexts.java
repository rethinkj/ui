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
  public String timeline() {
    return "Zeitleiste";
  }

  @Override
  public String clipOverview(int visible, int selected) {
    return visible + (visible == 1 ? " Clip" : " Clips") + " · " + selected + " ausgewählt";
  }

  @Override
  public String pianoRoll() {
    return "Pianorolle";
  }

  @Override
  public String noteOverview(int visible, int selected) {
    return visible + (visible == 1 ? " Note" : " Noten") + " · " + selected + " ausgewählt";
  }

  @Override
  public String velocity() {
    return "Anschlagstärke";
  }

  @Override
  public String velocityCaption() {
    return "Anschlag";
  }

  @Override
  public String pitch(int number) {
    return TimelineTexts.super.pitch(number).replace('B', 'H');
  }

  @Override
  public String note(String name, String interval, int velocity) {
    return TimelineTexts.super.note(name, interval, velocity);
  }

  @Override
  public String automation() {
    return "Automation";
  }

  @Override
  public String point(String time, boolean hold) {
    return time + " · " + (hold ? "Halten" : "Linear");
  }

  @Override
  public String percentage(double value) {
    return TimelineTexts.super.percentage(value).replace('.', ',');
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
