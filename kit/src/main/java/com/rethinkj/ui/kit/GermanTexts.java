package com.rethinkj.ui.kit;

import com.rethinkj.ui.Formatted;
import com.rethinkj.ui.kit.DataGrid.Filter;
import java.time.DayOfWeek;
import java.time.Month;

/**
 * The German texts of the kit, with the names of keys as German keyboards print them: {@code
 * Strg}, {@code Umschalt}, {@code Entf}. An app keeps one in a constant, {@code static final Texts
 * GERMAN = new GermanTexts();}, and changes a few texts by overriding their methods.
 */
public class GermanTexts implements Texts {

  @Override
  public String key(String name) {
    return switch (name) {
      case "Ctrl", "Control" -> "Strg";
      case "Shift" -> "Umschalt";
      case "Enter" -> "Eingabe";
      case "Escape" -> "Esc";
      case "Del", "Delete" -> "Entf";
      case "Ins", "Insert" -> "Einfg";
      case "PgUp", "Page Up" -> "Bild auf";
      case "PgDn", "Page Down" -> "Bild ab";
      case "Home" -> "Pos1";
      case "End" -> "Ende";
      case "Up" -> "↑";
      case "Down" -> "↓";
      case "Left" -> "←";
      case "Right" -> "→";
      case "Backspace" -> "Rücktaste";
      case "Space" -> "Leertaste";
      case "PrintScreen" -> "Druck";
      default -> name;
    };
  }

  @Override
  public String close() {
    return "Schließen";
  }

  @Override
  public String open() {
    return "Öffnen";
  }

  @Override
  public String more() {
    return "Mehr";
  }

  @Override
  public String loading() {
    return "Wird geladen…";
  }

  @Override
  public String busy() {
    return "Wird geladen";
  }

  @Override
  public String noResults() {
    return "Keine Ergebnisse";
  }

  @Override
  public String cancel() {
    return "Abbrechen";
  }

  @Override
  public String save() {
    return "Speichern";
  }

  @Override
  public String apply() {
    return "Anwenden";
  }

  @Override
  public String clear() {
    return "Entfernen";
  }

  @Override
  public String reset() {
    return "Zurücksetzen";
  }

  @Override
  public String cut() {
    return "Ausschneiden";
  }

  @Override
  public String copy() {
    return "Kopieren";
  }

  @Override
  public String copied() {
    return "Kopiert";
  }

  @Override
  public String copy(String what) {
    return what + " kopieren";
  }

  @Override
  public String copyCode() {
    return "Code kopieren";
  }

  @Override
  public String openLink() {
    return "Link öffnen";
  }

  @Override
  public String copyLink() {
    return "Link kopieren";
  }

  @Override
  public String copyLinkAddress() {
    return "Link-Adresse kopieren";
  }

  @Override
  public String wrapLines() {
    return "Zeilen umbrechen";
  }

  @Override
  public String alert(MarkdownDocument.Alert kind) {
    return switch (kind) {
      case NOTE -> "Hinweis";
      case TIP -> "Tipp";
      case IMPORTANT -> "Wichtig";
      case WARNING -> "Warnung";
      case CAUTION -> "Vorsicht";
    };
  }

  @Override
  public String paste() {
    return "Einfügen";
  }

  @Override
  public String selectAll() {
    return "Alles auswählen";
  }

  @Override
  public String selectMatches() {
    return "Alle Treffer";
  }

  @Override
  public String error() {
    return "Fehler";
  }

  @Override
  public String warning() {
    return "Warnung";
  }

  @Override
  public String resize() {
    return "Größe ändern";
  }

  @Override
  public String resize(String what) {
    return "Größe von " + what + " ändern";
  }

  @Override
  public String range(String from, String to) {
    return from + " bis " + to;
  }

  @Override
  public String moreOf(String button) {
    return "Weitere Optionen für „" + button + "“";
  }

  @Override
  public String confirm() {
    return "Bestätigen?";
  }

  @Override
  public String confirmLabel(String action) {
    return action + " bestätigen";
  }

  @Override
  public String remove(String badge) {
    return badge + " entfernen";
  }

  @Override
  public String showPassword() {
    return "Passwort anzeigen";
  }

  @Override
  public String hidePassword() {
    return "Passwort verbergen";
  }

  @Override
  public String capsLockOn() {
    return "Feststelltaste ist aktiviert";
  }

  @Override
  public String increase() {
    return "Erhöhen";
  }

  @Override
  public String decrease() {
    return "Verringern";
  }

  @Override
  public String browse() {
    return "Durchsuchen";
  }

  @Override
  public String dropFilesHere() {
    return "Dateien hier ablegen";
  }

  @Override
  public String chooseFiles() {
    return "Dateien auswählen";
  }

  @Override
  public String pressShortcut() {
    return "Tastenkombination drücken";
  }

  @Override
  public DayOfWeek firstDayOfWeek() {
    return DayOfWeek.MONDAY;
  }

  @Override
  public String month(Month month) {
    return switch (month) {
      case JANUARY -> "Januar";
      case FEBRUARY -> "Februar";
      case MARCH -> "März";
      case APRIL -> "April";
      case MAY -> "Mai";
      case JUNE -> "Juni";
      case JULY -> "Juli";
      case AUGUST -> "August";
      case SEPTEMBER -> "September";
      case OCTOBER -> "Oktober";
      case NOVEMBER -> "November";
      case DECEMBER -> "Dezember";
    };
  }

  @Override
  public String weekdayShort(DayOfWeek day) {
    return switch (day) {
      case MONDAY -> "Mo";
      case TUESDAY -> "Di";
      case WEDNESDAY -> "Mi";
      case THURSDAY -> "Do";
      case FRIDAY -> "Fr";
      case SATURDAY -> "Sa";
      case SUNDAY -> "So";
    };
  }

  @Override
  public String weekday(DayOfWeek day) {
    return switch (day) {
      case MONDAY -> "Montag";
      case TUESDAY -> "Dienstag";
      case WEDNESDAY -> "Mittwoch";
      case THURSDAY -> "Donnerstag";
      case FRIDAY -> "Freitag";
      case SATURDAY -> "Samstag";
      case SUNDAY -> "Sonntag";
    };
  }

  @Override
  public String today() {
    return "Heute";
  }

  @Override
  public String chooseDate() {
    return "Datum wählen";
  }

  @Override
  public String chooseDateRange() {
    return "Zeitraum wählen";
  }

  @Override
  public String chooseFirstDate() {
    return "Erstes Datum wählen";
  }

  @Override
  public String chooseSecondDate() {
    return "Zweites Datum wählen";
  }

  @Override
  public String bothDates() {
    return "Beide Daten eingeben";
  }

  @Override
  public String dateOrder() {
    return "Das Enddatum darf nicht vor dem Anfangsdatum liegen";
  }

  @Override
  public String previousMonth() {
    return "Vorheriger Monat";
  }

  @Override
  public String nextMonth() {
    return "Nächster Monat";
  }

  @Override
  public String time() {
    return "Uhrzeit";
  }

  @Override
  public String minimize() {
    return "Minimieren";
  }

  @Override
  public String maximize() {
    return "Maximieren";
  }

  @Override
  public String restore() {
    return "Wiederherstellen";
  }

  @Override
  public String closeTab(String tab) {
    return tab + " schließen";
  }

  @Override
  public String closeOthers() {
    return "Andere schließen";
  }

  @Override
  public String closeToTheRight() {
    return "Tabs rechts schließen";
  }

  @Override
  public String newTab() {
    return "Neuer Tab";
  }

  @Override
  public String allTabs() {
    return "Alle Tabs";
  }

  @Override
  public String moveToNewWindow() {
    return "In neues Fenster verschieben";
  }

  @Override
  public String moveToMainWindow() {
    return "Zurück ins Hauptfenster verschieben";
  }

  @Override
  public String splitRight() {
    return "Nach rechts teilen";
  }

  @Override
  public String splitDown() {
    return "Nach unten teilen";
  }

  @Override
  public String hiddenParts() {
    return "Ausgeblendete Teile";
  }

  @Override
  public String inside(String part) {
    return "In " + part;
  }

  @Override
  public String color() {
    return "Farbe";
  }

  @Override
  public String colorHue() {
    return "Farbton";
  }

  @Override
  public String saturationAndBrightness() {
    return "Sättigung und Helligkeit";
  }

  @Override
  public String hexColor() {
    return "Hex";
  }

  @Override
  public String expectedColor() {
    return "Erwartet wird #RRGGBB oder #AARRGGBB";
  }

  @Override
  public String statusBar() {
    return "Statusleiste";
  }

  @Override
  public String breadcrumb() {
    return "Navigationspfad";
  }

  @Override
  public String pagination() {
    return "Seitennavigation";
  }

  @Override
  public String previousPage() {
    return "Vorherige Seite";
  }

  @Override
  public String nextPage() {
    return "Nächste Seite";
  }

  @Override
  public String pageOf(int page, int count) {
    return "Seite " + page + " von " + count;
  }

  @Override
  public String goToPage() {
    return "Gehe zu Seite";
  }

  @Override
  public String stepper() {
    return "Schritte";
  }

  @Override
  public String stepCompleted() {
    return "Erledigt";
  }

  @Override
  public String stepPending() {
    return "Ausstehend";
  }

  @Override
  public String mainMenu() {
    return "Hauptmenü";
  }

  @Override
  public String tileGrid() {
    return "Kacheln";
  }

  @Override
  public String hue(Theme.Hue hue) {
    return switch (hue) {
      case BLUE -> "Blau";
      case VIOLET -> "Violett";
      case PURPLE -> "Lila";
      case PINK -> "Rosa";
      case RED -> "Rot";
      case ORANGE -> "Orange";
      case AMBER -> "Bernstein";
      case GREEN -> "Grün";
      case TEAL -> "Petrol";
      case GRAY -> "Grau";
    };
  }

  @Override
  public String commandPalette() {
    return "Befehlspalette";
  }

  @Override
  public String command() {
    return "Befehl";
  }

  @Override
  public String commands() {
    return "Befehle";
  }

  @Override
  public String scope() {
    return "Bereich";
  }

  @Override
  public String typeACommand() {
    return "Befehl eingeben";
  }

  @Override
  public String recentlyUsed() {
    return "Zuletzt verwendet";
  }

  @Override
  public String otherCommands() {
    return "Weitere Befehle";
  }

  @Override
  public String completions() {
    return "Vervollständigungen";
  }

  @Override
  public String find() {
    return "Suchen";
  }

  @Override
  public String replace() {
    return "Ersetzen";
  }

  @Override
  public String replaceAll() {
    return "Alle ersetzen";
  }

  @Override
  public String toggleReplace() {
    return "Ersetzen ein- oder ausblenden";
  }

  @Override
  public String findInSelection() {
    return "In Auswahl suchen";
  }

  @Override
  public String previousMatch() {
    return "Vorheriger Treffer";
  }

  @Override
  public String nextMatch() {
    return "Nächster Treffer";
  }

  @Override
  public String matchCase() {
    return "Groß-/Kleinschreibung beachten";
  }

  @Override
  public String wholeWord() {
    return "Nur ganzes Wort";
  }

  @Override
  public String regularExpression() {
    return "Regulärer Ausdruck";
  }

  @Override
  public String goToLine() {
    return "Gehe zu Zeile";
  }

  @Override
  public String lineOrColumn() {
    return "Zeile oder Zeile:Spalte";
  }

  @Override
  public String searching() {
    return "Suche läuft…";
  }

  @Override
  public String tooSlow() {
    return "Zu langsam";
  }

  @Override
  public String replacingTookTooLong() {
    return "Das Ersetzen hat zu lange gedauert";
  }

  @Override
  public String unclosedGroup() {
    return "Ein ${ ohne schließende }";
  }

  @Override
  public String noGroup(int number) {
    return "Keine Gruppe " + number;
  }

  @Override
  public String patternError(String description, int position) {
    return description + " bei Zeichen " + position;
  }

  @Override
  public String match(int number, String total) {
    return number + " von " + total;
  }

  @Override
  public String results(String total, boolean one) {
    return total + " Treffer";
  }

  @Override
  public String fold() {
    return "Einklappen";
  }

  @Override
  public String unfold() {
    return "Ausklappen";
  }

  @Override
  public String quickFixes() {
    return "Schnellkorrekturen anzeigen";
  }

  @Override
  public String editDocComment() {
    return "Dokumentationskommentar bearbeiten";
  }

  @Override
  public String renderDocComment() {
    return "Dokumentationskommentar rendern";
  }

  @Override
  public String parameters() {
    return "Parameter:";
  }

  @Override
  public String returns() {
    return "Rückgabe:";
  }

  @Override
  public String thrown() {
    return "Wirft:";
  }

  @Override
  public String seeAlso() {
    return "Siehe auch:";
  }

  @Override
  public String documentation() {
    return "Dokumentation";
  }

  @Override
  public String deprecated() {
    return "Veraltet:";
  }

  @Override
  public String usages() {
    return "Verwendungen";
  }

  @Override
  public String unchangedLines(int count) {
    return count == 1 ? "1 unveränderte Zeile" : count + " unveränderte Zeilen";
  }

  @Override
  public String original() {
    return "Original";
  }

  @Override
  public String modified() {
    return "Geändert";
  }

  @Override
  public String change() {
    return "Änderung";
  }

  @Override
  public String previousChange() {
    return "Vorherige Änderung";
  }

  @Override
  public String nextChange() {
    return "Nächste Änderung";
  }

  @Override
  public String revertChange() {
    return "Änderung zurücksetzen";
  }

  @Override
  public String copyOriginal() {
    return "Original kopieren";
  }

  @Override
  public String formatProblem(Formatted.Kind kind) {
    return switch (kind) {
      case UNEXPECTED -> "Hier nicht erwartet";
      case UNEXPECTED_END -> "Der Text endet zu früh";
      case UNCLOSED_STRING -> "Eine Zeichenkette ohne schließendes Anführungszeichen";
      case INVALID_ESCAPE -> "Keine gültige Escape-Sequenz";
      case INVALID_NUMBER -> "Keine gültige Zahl";
      case TOO_LARGE -> "Zu groß zum Formatieren";
    };
  }

  @Override
  public String sortAscending() {
    return "Aufsteigend sortieren";
  }

  @Override
  public String sortDescending() {
    return "Absteigend sortieren";
  }

  @Override
  public String clearSort() {
    return "Sortierung aufheben";
  }

  @Override
  public String filterMenu() {
    return "Filtern…";
  }

  @Override
  public String columnLayout() {
    return "Spaltenlayout";
  }

  @Override
  public String hideColumn() {
    return "Spalte ausblenden";
  }

  @Override
  public String unfreezeColumns() {
    return "Fixierung aufheben";
  }

  @Override
  public String freezeUpToHere() {
    return "Bis hier fixieren";
  }

  @Override
  public String fitWidth() {
    return "Breite anpassen";
  }

  @Override
  public String fitAllColumns() {
    return "Alle Spalten anpassen";
  }

  @Override
  public String chooseColumns() {
    return "Spalten…";
  }

  @Override
  public String columns() {
    return "Spalten";
  }

  @Override
  public String searchColumns() {
    return "Spalten suchen";
  }

  @Override
  public String searchValues() {
    return "Werte suchen";
  }

  @Override
  public String moveOne(String up, String down) {
    return up + " und " + down + " verschieben um eins";
  }

  @Override
  public String showAll() {
    return "Alle anzeigen";
  }

  @Override
  public String column(String title) {
    return "Spalte " + title;
  }

  @Override
  public String column(int number) {
    return "Spalte " + number;
  }

  @Override
  public String copyWithHeaders() {
    return "Mit Überschriften kopieren";
  }

  @Override
  public String setNull() {
    return "Auf NULL setzen";
  }

  @Override
  public String rows() {
    return "Zeilen";
  }

  @Override
  public String insertRow() {
    return "Zeile einfügen";
  }

  @Override
  public String deleteRows() {
    return "Zeilen löschen";
  }

  @Override
  public String edit(String column) {
    return column + " bearbeiten";
  }

  @Override
  public String nullValue() {
    return "NULL";
  }

  @Override
  public String changedValue(String before, String after) {
    return "Geändert von " + before + " zu " + after;
  }

  @Override
  public String insertedValue(String value) {
    return "Eingefügt: " + value;
  }

  @Override
  public String removedValue(String value) {
    return "Entfernt: " + value;
  }

  @Override
  public String empty() {
    return "leer";
  }

  @Override
  public String editInLines() {
    return "Mehrzeilig bearbeiten";
  }

  @Override
  public String choicesOf(String column) {
    return "Auswahl für " + column;
  }

  @Override
  public String toSave(String keys) {
    return keys + " zum Speichern";
  }

  @Override
  public String filter(String column) {
    return "Filter für " + column;
  }

  @Override
  public String filters() {
    return "Filter";
  }

  @Override
  public String clearAll() {
    return "Alle entfernen";
  }

  @Override
  public String value() {
    return "Wert";
  }

  @Override
  public String from() {
    return "Von";
  }

  @Override
  public String to() {
    return "Bis";
  }

  @Override
  public String filterKind(Filter.Kind kind) {
    return switch (kind) {
      case CONTAINS -> "Enthält";
      case STARTS_WITH -> "Beginnt mit";
      case EQUALS -> "Ist gleich";
      case EXACTLY -> "Ist genau gleich";
      case MATCHES -> "Passt zum regulären Ausdruck";
      case BETWEEN -> "Zwischen";
      case ONE_OF -> "Einer von";
      case IS_NULL -> "Ist NULL";
      case NOT_NULL -> "Ist nicht NULL";
    };
  }

  @Override
  public String contains(String column, String value) {
    return column + " enthält " + value;
  }

  @Override
  public String startsWith(String column, String value) {
    return column + " beginnt mit " + value;
  }

  @Override
  public String equalsExactly(String column, String value) {
    return column + " ist genau " + value;
  }

  @Override
  public String matches(String column, String value) {
    return column + " passt zu " + value;
  }

  @Override
  public String oneOf(String column, String values) {
    return column + " ist einer von " + values;
  }

  @Override
  public String isNull(String column) {
    return column + " ist NULL";
  }

  @Override
  public String isNotNull(String column) {
    return column + " ist nicht NULL";
  }

  @Override
  public String notARegularExpression() {
    return "Kein gültiger regulärer Ausdruck";
  }

  @Override
  public String fromAboveTo() {
    return "Von ist größer als Bis";
  }

  @Override
  public String notAColumn() {
    return "Keine Spalte dieser Tabelle";
  }

  @Override
  public String insideNull() {
    return "Der Wert liegt in einem Teil, der in dieser Zeile NULL ist";
  }

  @Override
  public String rowNotLoaded() {
    return "Die Zeile ist nicht geladen";
  }

  @Override
  public String count() {
    return "Anzahl";
  }

  @Override
  public String sum() {
    return "Summe";
  }

  @Override
  public String average() {
    return "Mittel";
  }

  @Override
  public String minimum() {
    return "Min";
  }

  @Override
  public String maximum() {
    return "Max";
  }

  @Override
  public String required() {
    return "Ein Wert ist erforderlich";
  }

  @Override
  public String notAChoice() {
    return "Keine der Möglichkeiten";
  }

  @Override
  public String notANumber() {
    return "Keine Zahl";
  }

  @Override
  public String notAWholeNumber() {
    return "Keine ganze Zahl";
  }

  @Override
  public String wholeNumber(String min, String max) {
    return "Erwartet wird eine ganze Zahl von " + min + " bis " + max;
  }

  @Override
  public String numberTooLong(int characters) {
    return "Erwartet wird eine Zahl mit höchstens " + characters + " Zeichen";
  }

  @Override
  public String tooManyZeros(int zeros) {
    return "Erwartet wird eine Zahl, deren Exponent höchstens " + zeros + " Nullen anfügt";
  }

  @Override
  public String expectedDate() {
    return "Erwartet wird ein Datum wie 2026-11-13";
  }

  @Override
  public String expectedTime() {
    return "Erwartet wird eine Uhrzeit wie 14:30 oder 14:30:15";
  }

  @Override
  public String expectedDateTime() {
    return "Erwartet werden Datum und Uhrzeit wie 2026-11-13 14:30";
  }

  @Override
  public String expectedOffsetDateTime() {
    return "Erwartet werden Datum, Uhrzeit und Zeitversatz wie 2026-11-13 14:30+01:00";
  }

  @Override
  public String expectedSize() {
    return "Erwartet wird eine Größe wie 817 B, 1.2 MB oder 4 GiB";
  }

  @Override
  public String sizeTooLarge(String max) {
    return "Erwartet wird eine Größe von höchstens " + max + " B";
  }

  @Override
  public String expectedDuration() {
    return "Erwartet wird eine Dauer wie 12 ms, 1.4 s oder 2 min 3 s";
  }

  @Override
  public String expectedBoolean() {
    return "Erwartet wird true oder false";
  }

  @Override
  public String conditions() {
    return "Bedingungen";
  }

  @Override
  public String conditionGroup() {
    return "Bedingungsgruppe";
  }

  @Override
  public String noConditions() {
    return "Keine Bedingungen";
  }

  @Override
  public String condition() {
    return "Bedingung";
  }

  @Override
  public String group() {
    return "Gruppe";
  }

  @Override
  public String addCondition() {
    return "Bedingung hinzufügen";
  }

  @Override
  public String addGroup() {
    return "Gruppe hinzufügen";
  }

  @Override
  public String removeCondition() {
    return "Bedingung entfernen";
  }

  @Override
  public String removeGroup() {
    return "Gruppe entfernen";
  }

  @Override
  public String enableCondition() {
    return "Bedingung aktivieren";
  }

  @Override
  public String enableGroup() {
    return "Gruppe aktivieren";
  }

  @Override
  public String field() {
    return "Feld";
  }

  @Override
  public String operator() {
    return "Operator";
  }

  @Override
  public String conditionJoin() {
    return "Verknüpfung";
  }

  @Override
  public String conditionJoin(ConditionBuilder.Join join) {
    return switch (join) {
      case AND -> "UND";
      case OR -> "ODER";
    };
  }

  @Override
  public String rangeSeparator() {
    return "–";
  }

  @Override
  public String userMessage() {
    return "Benutzernachricht";
  }

  @Override
  public String agentMessage() {
    return "Agentennachricht";
  }

  @Override
  public String copyMessage() {
    return "Nachricht kopieren";
  }

  @Override
  public String working() {
    return "Arbeitet…";
  }

  @Override
  public String toolState(Chat.ToolState state) {
    return switch (state) {
      case RUNNING -> "Läuft";
      case DONE -> "Fertig";
      case FAILED -> "Fehlgeschlagen";
    };
  }

  @Override
  public String steps(int count) {
    return count == 1 ? "1 Schritt" : count + " Schritte";
  }

  @Override
  public String failedSteps(int count) {
    return count + " fehlgeschlagen";
  }

  @Override
  public String showEarlierSteps(int count) {
    return count == 1 ? "1 früheren Schritt anzeigen" : count + " frühere Schritte anzeigen";
  }

  @Override
  public String transcript() {
    return "Verlauf";
  }

  @Override
  public String jumpToNewest() {
    return "Zum Neuesten";
  }

  @Override
  public String composerPlaceholder() {
    return "Nachricht schreiben";
  }

  @Override
  public String send() {
    return "Senden";
  }

  @Override
  public String stop() {
    return "Stoppen";
  }

  @Override
  public String marker() {
    return "Markierung";
  }

  @Override
  public String decibels(double level) {
    return Texts.super.decibels(level).replace('.', ',');
  }

  @Override
  public String clearClipping() {
    return "Übersteuerungsanzeigen zurücksetzen";
  }

  @Override
  public String heatmapCell(String row, String column) {
    return row + ", " + column;
  }

  @Override
  public String noData() {
    return "Keine Daten";
  }

  @Override
  public String histogramBin(String lower, String upper, boolean last) {
    return "[" + lower + "; " + upper + (last ? "]" : ")");
  }

  @Override
  public String chartPoint(String x, String y, String size) {
    String pair = "(" + x + " | " + y + ")";
    return size == null ? pair : pair + " · Größe " + size;
  }

  @Override
  public String chartBar(String category, String series) {
    return series.isEmpty() ? category : category + ", " + series;
  }

  @Override
  public String chartSlice(String value, double share) {
    return value + " (" + Ticks.plain(Math.round(share * 1000) / 10.0).replace('.', ',')
        + "\u00a0%)";
  }

  // Window themes

  @Override
  public String colorPreset() {
    return "Farbschema";
  }

  @Override
  public String windowDecoration() {
    return "Fensterdekor";
  }

  @Override
  public String themePreset(ThemePreset value) {
    return switch (value) {
      case GRAPHITE -> "Graphit";
      case COBALT -> "Kobalt";
      case MIDNIGHT_GOLD -> "Nachtgold";
      case IRIS -> "Iris";
      case COPPER -> "Kupfer";
      case CHERRY -> "Kirschrot";
    };
  }

  @Override
  public String decoration(AppShell.Decoration value) {
    return switch (value) {
      case PLAIN -> "Pur";
      case WAVE -> "Welle";
      case ORBIT -> "Orbit";
    };
  }
}
