package com.rethinkj.ui.examples.docs;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.examples.SchemaDiagram;
import com.rethinkj.ui.examples.Snaps;
import com.rethinkj.ui.kit.DatePicker;
import com.rethinkj.ui.kit.Texts;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.testing.Golden;
import com.rethinkj.ui.testing.NeedsText;
import com.rethinkj.ui.text.TextRendering;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Runs the examples of the documentation site (docs/), whose code the pages show: each on the
 * script {@code src/test/resources/docs/<name>.txt}, or a frame of its view where it has none,
 * comparing the trees of its snaps, and the images of those in {@link #IMAGES}, with {@code
 * src/test/resources/golden/docs/<name>}, which the pages show too. With {@code
 * -Dgolden.update=true} it stores them anew.
 */
class DocsExamplesTest {

  private static final Path SCRIPTS = Path.of("src/test/resources/docs");
  private static final Path STORED = Path.of("src/test/resources/golden/docs");

  /**
   * The snaps that the pages show, by example: these are stored as images too, in both themes, as
   * {@code <snap>-dark.png} and {@code <snap>-light.png}, since the site shows the one of its own.
   */
  static final Map<String, List<String>> IMAGES = Map.ofEntries(
      Map.entry("lights", List.of("on")),
      Map.entry("layout", List.of("view")),
      Map.entry("backgrounds", List.of("view")),
      Map.entry("image-backgrounds", List.of("view")),
      Map.entry("vector-svg", List.of("view")),
      Map.entry("german-texts", List.of("view")),
      Map.entry("lines", List.of("view")),
      Map.entry("text", List.of("view")),
      Map.entry("line-height", List.of("view")),
      Map.entry("input", List.of("pressed")),
      Map.entry("pointer-move", List.of("crosshair")),
      Map.entry("motion", List.of("opening")),
      Map.entry("overlay", List.of("open")),
      Map.entry("rows", List.of("far")),
      Map.entry("row-heights", List.of("view")),
      Map.entry("field", List.of("view")),
      Map.entry("editing", List.of("rule")),
      Map.entry("background", List.of("counting")),
      Map.entry("theme", List.of("view")),
      Map.entry("tab-groups", List.of("moved", "ideas-moved")),
      Map.entry("tab-groups-split", List.of("drop-zone", "split")),
      Map.entry("status", List.of("view")),
      Map.entry("skeleton", List.of("view")),
      Map.entry("metric", List.of("view")),
      Map.entry("grid-figures", List.of("view", "narrow")),
      Map.entry("linked-charts", List.of("view")),
      Map.entry("linked-bars", List.of("table")),
      Map.entry("grid-insights", List.of("view")),
      Map.entry("value-diff", List.of("view")),
      Map.entry("command-palette-preview", List.of("open")),
      Map.entry("heatmap", List.of("view")),
      Map.entry("meter", List.of("view")),
      Map.entry("scatter-chart", List.of("view")),
      Map.entry("bar-chart", List.of("view")),
      Map.entry("histogram", List.of("view")),
      Map.entry("line-chart", List.of("view")),
      Map.entry("pie-chart", List.of("view")),
      Map.entry("meter-usage", List.of("view")),
      Map.entry("bars", List.of("view")),
      Map.entry("title-bar-glow", List.of("view")),
      Map.entry("title-bar-leading", List.of("view")),
      Map.entry("title-bar-compact", List.of("view", "file")),
      Map.entry("title-bar-rail", List.of("view")),
      Map.entry("title-bar-wash", List.of("view")),
      Map.entry("cards-window", List.of("view")),
      Map.entry("button-options", List.of("menu")),
      Map.entry("button-confirm", List.of("armed")),
      Map.entry("slider-options", List.of("view")),
      Map.entry("knob", List.of("view")),
      Map.entry("fader", List.of("view")),
      Map.entry("level-meter", List.of("view")),
      Map.entry("waveform", List.of("view")),
      Map.entry("choices", List.of("view")),
      Map.entry("growing-text-area", List.of("view")),
      Map.entry("password-caps-lock", List.of("view")),
      Map.entry("calendar", List.of("view")),
      Map.entry("tile-grid", List.of("view")),
      Map.entry("date-picker", List.of("open", "datetime")),
      Map.entry("date-range-picker", List.of("open")),
      Map.entry("file-field", List.of("view")),
      Map.entry("file-drop-zone", List.of("view")),
      Map.entry("check-list", List.of("view")),
      Map.entry("multi-select", List.of("open")),
      Map.entry("condition-builder", List.of("view")),
      Map.entry("combo-entries", List.of("open")),
      Map.entry("combo-free", List.of("open")),
      Map.entry("field-states", List.of("view")),
      Map.entry("kbd", List.of("view")),
      Map.entry("label-variants", List.of("view")),
      Map.entry("hue-button", List.of("open")),
      Map.entry("color-picker", List.of("view")),
      Map.entry("command-palette", List.of("tables")),
      Map.entry("command-palette-scopes", List.of("tables")),
      Map.entry("filter-list", List.of("open", "typed")),
      Map.entry("filter-tree", List.of("open", "typed", "submenu")),
      Map.entry("dialog", List.of("open")),
      Map.entry("dialog-confirm", List.of("view")),
      Map.entry("dialog-danger", List.of("view")),
      Map.entry("dialog-prompt", List.of("view")),
      Map.entry("dialog-stack", List.of("stacked")),
      Map.entry("drawer", List.of("open")),
      Map.entry("drawer-inspector", List.of("open")),
      Map.entry("details", List.of("view", "children", "hidden")),
      Map.entry("breadcrumb-dots", List.of("view")),
      Map.entry("stepper", List.of("access")),
      Map.entry("properties-elements", List.of("view")),
      Map.entry("toolbar", List.of("view", "more")),
      Map.entry("rail", List.of("view")),
      Map.entry("rail-states", List.of("view")),
      Map.entry("tooltip", List.of("shown")),
      Map.entry("tooltip-content", List.of("shown")),
      Map.entry("tooltip-kind", List.of("shown")),
      Map.entry("toasts", List.of("shown", "structured")),
      Map.entry("dividers", List.of("view")),
      Map.entry("groups", List.of("view")),
      Map.entry("parts", List.of("view")),
      Map.entry("icon-own", List.of("view")),
      Map.entry("icon-svg", List.of("view")),
      Map.entry("navigation", List.of("view")),
      Map.entry("navigation-sessions", List.of("view")),
      Map.entry("navigation-slots", List.of("view")),
      Map.entry("tabs", List.of("view")),
      Map.entry("tabs-line", List.of("view")),
      Map.entry("tabs-dot", List.of("view")),
      Map.entry("tabs-features", List.of("view")),
      Map.entry("grid", List.of("selected")),
      Map.entry("pagination", List.of("view")),
      Map.entry("pagination-progress", List.of("view")),
      Map.entry("grid-views", List.of("view")),
      Map.entry("grid-totals", List.of("selected")),
      Map.entry("grid-empty", List.of("empty")),
      Map.entry("grid-tree", List.of("view")),
      Map.entry("grid-find", List.of("found")),
      Map.entry("grid-typed", List.of("typed")),
      Map.entry("tags", List.of("added")),
      Map.entry("tags-form", List.of("view")),
      Map.entry("form-divided", List.of("view")),
      Map.entry("resize", List.of("wide", "narrow")),
      Map.entry("theming", List.of("system")),
      Map.entry("material", List.of("open")),
      Map.entry("customers", List.of("loaded", "invalid", "saved")),
      Map.entry("code-editor", List.of("completions")),
      Map.entry("completion-documentation", List.of("shown")),
      Map.entry("code-editor-placeholder", List.of("view")),
      Map.entry("code-editor-excerpt", List.of("view")),
      Map.entry("code-editor-json", List.of("view")),
      Map.entry("code-editor-folding", List.of("folded")),
      Map.entry("code-editor-vision", List.of("view")),
      Map.entry("code-editor-gutter", List.of("view")),
      Map.entry("code-editor-base-diff", List.of("open")),
      Map.entry("code-editor-line-action", List.of("view")),
      Map.entry("code-editor-scrollbar-marks", List.of("view")),
      Map.entry("code-editor-fixes", List.of("open")),
      Map.entry("code-editor-inline-diagnostics", List.of("view")),
      Map.entry("code-editor-documentation", List.of("shown")),
      Map.entry("code-editor-reader-mode", List.of("rendered")),
      Map.entry("code-editor-navigation", List.of("usages")),
      Map.entry("code-editor-inlay-hints", List.of("view")),
      Map.entry("code-editor-blocks", List.of("view")),
      Map.entry("highlighter", List.of("view")),
      Map.entry("diff-view-side-by-side", List.of("view")),
      Map.entry("diff-view-review", List.of("view")),
      Map.entry("diff-view-review-unified", List.of("view")),
      Map.entry("diff-view-unified", List.of("view")),
      Map.entry("markdown-fragment", List.of("view")),
      Map.entry("markdown-tasks", List.of("view", "toggled")),
      Map.entry("markdown-alerts", List.of("view")),
      Map.entry("markdown-blocks", List.of("view")),
      Map.entry("chat", List.of("view")),
      Map.entry("chat-tool-group", List.of("view")),
      Map.entry("chat-context", List.of("view")),
      Map.entry("chat-transcript", List.of("view")),
      Map.entry("chat-composer", List.of("view")),
      Map.entry("image", List.of("view")),
      Map.entry("canvas", List.of("view")),
      Map.entry("ruler", List.of("view")),
      Map.entry("timeline", List.of("view")),
      Map.entry("clip-lane", List.of("view")),
      Map.entry("clip-overview", List.of("view")),
      Map.entry("clip-patterns", List.of("view")),
      Map.entry("piano-roll", List.of("view")),
      Map.entry("piano-roll-drums", List.of("view")),
      Map.entry("automation-lane", List.of("view")),
      Map.entry("overview-bar", List.of("view")),
      Map.entry("canvas-arrange", List.of("view")),
      Map.entry("canvas-edges", List.of("view")),
      Map.entry("canvas-areas", List.of("view")),
      Map.entry("er-diagram", List.of("view", "selected", "skeleton", "names")),
      Map.entry("git-log", List.of("view", "range", "filtered")),
      Map.entry("git-log-details", List.of("view")),
      Map.entry("git-log-range-details", List.of("view")),
      Map.entry("git-log-menus", List.of("menu")));

  /** An example: its app in a theme and the size of its window for the default script. */
  record Example(Function<Theme, App<?>> app, int width, int height) {}

  /** Each example by the name of its script, or of its snap where it has no script. */
  static Map<String, Example> examples() {
    Map<String, Example> all = new LinkedHashMap<>();
    all.put("lights", new Example(t -> new App<>(new Lights(), Lights::view), 360, 240));
    controls(all, "buttons", Controls::buttons, 520, 120);
    controls(all, "button-options", Controls::buttonOptions, 420, 170);
    controls(all, "button-confirm", Controls::buttonConfirm, 248, 80);
    controls(all, "toggles", Controls::toggles, 240, 110);
    controls(all, "choices", Controls::choices, 320, 260);
    controls(all, "slider-options", Controls::sliderOptions, 284, 48);
    all.put("knob", new Example(t -> new App<>(new Knobs(), Knobs::view), 480, 145));
    all.put("fader", new Example(t -> new App<>(new Faders(), Faders::view), 430, 293));
    all.put("level-meter", new Example(t -> new App<>(new Levels(), Levels::view), 400, 306));
    all.put("waveform", new Example(t -> new App<>(new Waves(), Waves::view), 576, 274));
    controls(all, "swatches", Controls::swatches, 460, 140);
    controls(all, "hue-button", Controls::huePickerButton, 460, 140);
    controls(all, "color-picker", Controls::colorPicker, 280, 300);
    controls(all, "combos", Controls::combos, 360, 240);
    controls(all, "check-list", Controls::checkList, 298, 272);
    controls(all, "multi-select", Controls::multiSelect, 268, 168);
    controls(all, "condition-builder", Controls::conditionBuilder, 640, 276);
    controls(all, "combo-entries", Controls::comboEntries, 460, 240);
    controls(all, "combo-free", Controls::comboFree, 268, 162);
    controls(all, "field-states", Controls::fieldStates, 344, 166);
    controls(all, "kbd", Controls::kbd, 288, 176);
    controls(all, "label-variants", state -> Controls.labelVariants(), 368, 262);
    controls(all, "typed", Controls::typed, 360, 420);
    controls(all, "fields", Controls::fields, 360, 400);
    controls(all, "growing-text-area", Controls::growingTextArea, 304, 82);
    controls(all, "password-caps-lock", Controls::passwordCapsLock, 224, 52);
    controls(all, "parts", Controls::parts, 400, 200);
    controls(all, "icon-own", Controls::ownIcons, 212, 52);
    controls(all, "icon-svg", Controls::svgIcons, 148, 52);
    controls(all, "values", Controls::values, 360, 240);
    controls(all, "tile-grid", Controls::tileGrids, 442, 290);
    Clock fixed = Clock.fixed(Instant.parse("2026-11-22T10:00:00Z"), ZoneOffset.UTC);
    all.put(
        "calendar",
        new Example(
            t -> new App<>(new Controls(), Controls::calendars)
                .provide(DatePicker.CLOCK, state -> fixed),
            278,
            310));
    all.put(
        "date-picker",
        new Example(
            t -> new App<>(new Controls(), Controls::datePickers)
                .provide(DatePicker.CLOCK, state -> fixed),
            340,
            340));
    all.put(
        "date-range-picker",
        new Example(
            t -> new App<>(new Controls(), Controls::dateRangePicker)
                .provide(DatePicker.CLOCK, state -> fixed),
            272,
            352));
    controls(all, "file-field", Controls::fileFields, 224, 128);
    controls(all, "file-drop-zone", Controls::fileDropZone, 324, 142);
    layouts(all, "cards", Layouts::cards, 420, 360);
    layouts(all, "groups", Layouts::groups, 460, 200);
    layouts(all, "sections", Layouts::sections, 520, 400);
    layouts(all, "form", Layouts::form, 480, 260);
    layouts(all, "form-groups", Layouts::formGroups, 480, 300);
    layouts(all, "form-cards", Layouts::formCards, 440, 260);
    layouts(all, "form-divided", Layouts::formDivided, 480, 236);
    layouts(all, "dividers", Layouts::dividers, 280, 140);
    layouts(all, "navigation", Layouts::navigation, 440, 220); // wide, for the tile's crop
    layouts(all, "navigation-typed", Layouts::typedNavigation, 260, 220);
    layouts(all, "navigation-sessions", Layouts::sessions, 304, 212);
    layouts(all, "navigation-slots", Layouts::sessionSlots, 284, 124);
    layouts(all, "split", Layouts::split, 520, 240);
    layouts(all, "cards-window", Layouts::cardsWindow, 520, 280);
    layouts(all, "tabs", Layouts::tabs, 480, 220);
    layouts(all, "tabs-line", Layouts::tabsLine, 480, 180);
    layouts(all, "tabs-dot", Layouts::tabsDot, 360, 152);
    layouts(all, "tabs-features", Layouts::tabsFeatures, 520, 140);
    layouts(all, "status", Layouts::status, 460, 420);
    layouts(all, "skeleton", state -> Layouts.skeleton(), 346, 242);
    all.put("metric", new Example(t -> new App<>(new Monitoring(), Monitoring::metrics), 520, 112));
    all.put(
        "grid-figures", new Example(t -> new App<>(new Monitoring(), Monitoring::grid), 424, 307));
    all.put(
        "linked-charts",
        new Example(t -> new App<>(new Monitoring(), Monitoring::charts), 540, 384));
    layouts(all, "heatmap", state -> Activity.view(), 560, 308);
    layouts(all, "meter", state -> Layouts.meter(), 520, 56);
    all.put("scatter-chart", new Example(t -> new App<>(new Scatter(), Scatter::view), 560, 348));
    layouts(all, "bar-chart", state -> Layouts.barChart(), 560, 308);
    layouts(all, "histogram", state -> ResponseTimes.view(), 560, 308);
    layouts(all, "line-chart", state -> Layouts.lineChart(), 560, 360);
    all.put("pie-chart", new Example(t -> new App<>(new PieCharts(), PieCharts::view), 780, 352));
    layouts(all, "meter-usage", state -> Layouts.meterUsage(), 720, 371);
    layouts(all, "bars", Layouts::bars, 720, 160);
    layouts(all, "title-bar-glow", Layouts::titleBarGlow, 640, 200);
    layouts(all, "title-bar-leading", Layouts::titleBarLeading, 640, 200);
    layouts(all, "title-bar-compact", Layouts::titleBarCompact, 880, 200);
    layouts(all, "title-bar-rail", Layouts::titleBarRail, 640, 240);
    layouts(all, "title-bar-wash", Layouts::titleBarWash, 640, 240);
    layouts(all, "details", Layouts::details, 520, 280);
    layouts(all, "breadcrumb-dots", Layouts::breadcrumbDots, 304, 52);
    all.put("stepper", new Example(t -> new App<>(new Wizard(), Wizard::view), 448, 244));
    layouts(all, "properties-elements", Layouts::propertiesElements, 360, 150);
    layouts(all, "toolbar", Layouts::toolbar, 600, 100);
    layouts(all, "rail", Layouts::rail, 560, 260);
    layouts(all, "rail-states", Layouts::railStates, 320, 290);
    all.put("canvas", new Example(t -> new App<>(new Diagrams(), Diagrams::view), 560, 280));
    all.put("ruler", new Example(t -> new App<>(new Rulers(), Rulers::view), 650, 156));
    all.put("timeline", new Example(t -> new App<>(new Timelines(), Timelines::view), 712, 264));
    all.put("clip-lane", new Example(t -> new App<>(new Clips(), Clips::view), 756, 282));
    all.put(
        "clip-overview",
        new Example(t -> new App<>(new ClipOverviews(), ClipOverviews::view), 756, 212));
    all.put(
        "clip-patterns",
        new Example(t -> new App<>(new ClipPatterns(), ClipPatterns::view), 756, 68));
    all.put(
        "piano-roll", new Example(t -> new App<>(new PianoRolls(), PianoRolls::view), 756, 412));
    all.put(
        "piano-roll-drums", new Example(t -> new App<>(new DrumKeys(), DrumKeys::view), 756, 274));
    all.put(
        "automation-lane",
        new Example(t -> new App<>(new Automation(), Automation::view), 650, 204));
    all.put(
        "overview-bar", new Example(t -> new App<>(new Overviews(), Overviews::view), 650, 120));
    all.put(
        "canvas-arrange", new Example(t -> new App<>(new Arranging(), Arranging::view), 560, 300));
    all.put(
        "canvas-edges",
        new Example(t -> new App<>(new DiagramEdges(), DiagramEdges::view), 560, 280));
    all.put(
        "canvas-areas",
        new Example(t -> new App<>(new DiagramAreas(), DiagramAreas::view), 560, 200));
    all.put(
        "er-diagram",
        new Example(t -> new App<>(new SchemaDiagram(), SchemaDiagram::window), 1040, 720));
    all.put("git-log", new Example(t -> new App<>(new GitLogs(), GitLogs::view), 920, 507));
    all.put(
        "git-log-details",
        new Example(
            t -> {
              GitLogs state = new GitLogs();
              App<GitLogs> app = new App<>(state, GitLogs::withDetails);
              state.app = app;
              return app;
            },
            920,
            880));
    all.put("git-log-menus", new Example(t -> new App<>(new GitLogs(), GitLogs::menus), 920, 507));
    all.put(
        "git-log-range-details",
        new Example(
            t -> {
              GitLogs state = new GitLogs();
              state.log.selectRange(1, 4);
              return new App<>(state, GitLogs::rangeDetails);
            },
            560,
            330));
    overlays(all, "menu", Overlays::menus, 360, 260);
    overlays(all, "context-menu", Overlays::menus, 360, 260);
    overlays(all, "menu-bar", Overlays::menuBar, 360, 200);
    overlays(all, "popover", Overlays::popover, 420, 260);
    overlays(all, "filter-list", Overlays::filterList, 400, 300);
    overlays(all, "filter-tree", Overlays::filterTree, 520, 380);
    overlays(all, "tooltip", Overlays::tooltip, 360, 160);
    overlays(all, "tooltip-content", Overlays::tooltipContent, 360, 160);
    overlays(all, "tooltip-kind", Overlays::tooltipKind, 360, 120);
    overlays(all, "dialog", Overlays::dialog, 420, 260);
    overlays(all, "dialog-confirm", Overlays::dialogConfirm, 420, 220);
    overlays(all, "dialog-danger", Overlays::dialogDanger, 420, 220);
    overlays(all, "dialog-prompt", Overlays::dialogPrompt, 420, 240);
    overlays(all, "dialog-stack", Overlays::dialogStack, 440, 320);
    overlays(all, "drawer", Overlays::drawer, 640, 360);
    overlays(all, "drawer-inspector", Overlays::drawerInspector, 640, 360);
    overlays(all, "toast", Overlays::toast, 420, 200);
    overlays(all, "toasts", Overlays::toasts, 460, 240);
    overlays(all, "command-palette", Overlays::palette, 640, 360);
    overlays(all, "command-palette-scopes", Overlays::paletteScopes, 640, 360);
    overlays(all, "command-palette-preview", Overlays::paletteWithPreview, 740, 284);
    grids(all, "linked-bars", Grids::dailyOrders, 356, 304);
    grids(all, "grid-insights", Grids::orderGrid, 446, 221);
    grids(all, "value-diff", Grids::valueDiff, 360, 178);
    grids(all, "grid", Grids::basic, 520, 300);
    grids(all, "pagination", Grids::paged, 456, 195);
    grids(all, "pagination-progress", Grids::pageProgress, 204, 54);
    grids(all, "grid-views", Grids::views, 500, 180);
    grids(all, "grid-open", Grids::opened, 360, 260);
    grids(all, "grid-sort", Grids::sorted, 520, 300);
    grids(all, "grid-fit", Grids::fitted, 520, 300);
    grids(all, "grid-edit", Grids::edited, 520, 300);
    grids(all, "grid-filter", Grids::filtered, 520, 300);
    grids(all, "grid-totals", Grids::totals, 560, 300);
    grids(all, "grid-empty", Grids::empty, 520, 300);
    grids(all, "grid-tree", Grids::treeRows, 520, 280);
    grids(all, "grid-find", Grids::found, 560, 260);
    grids(all, "grid-typed", Grids::typed, 520, 300);
    grids(all, "tree", Grids::tree, 320, 260);
    all.put(
        "grid-commit",
        new Example(
            t -> {
              Commits state = new Commits();
              return new App<>(state, Commits::view);
            },
            520,
            300));
    editors(all, "code-editor", Editors::codeEditor, 520, 260);
    editors(all, "completion-documentation", Editors::completionDocumentation, 680, 190);
    editors(all, "code-editor-placeholder", Editors::placeholderAndReadOnly, 520, 180);
    editors(all, "code-editor-excerpt", Editors::excerpt, 520, 106);
    editors(all, "code-editor-json", Editors::json, 520, 200);
    editors(all, "code-editor-folding", Editors::folding, 520, 200);
    editors(all, "code-editor-vision", Editors::vision, 520, 236);
    editors(all, "code-editor-gutter", Editors::gutter, 520, 154);
    editors(all, "code-editor-base-diff", Editors::baseDiff, 520, 176);
    editors(all, "code-editor-line-action", Editors::lineAction, 520, 122);
    editors(all, "code-editor-scrollbar-marks", Editors::scrollbarMarks, 520, 210);
    editors(all, "code-editor-fixes", Editors::fixes, 520, 200);
    editors(all, "code-editor-inline-diagnostics", Editors::inlineDiagnostics, 520, 106);
    editors(all, "code-editor-documentation", Editors::documentation, 520, 168);
    editors(all, "code-editor-reader-mode", Editors::readerMode, 580, 298);
    editors(all, "code-editor-navigation", Editors::navigation, 520, 250);
    editors(all, "code-editor-inlay-hints", Editors::inlayHints, 580, 152);
    editors(all, "code-editor-blocks", Editors::blocks, 540, 202);
    editors(all, "diff-view-side-by-side", Editors::diffSideBySide, 700, 248);
    editors(all, "diff-view-review", Editors::diffReview, 800, 340);
    editors(all, "diff-view-review-unified", Editors::diffReviewUnified, 540, 360);
    editors(all, "diff-view-unified", Editors::diffUnified, 540, 284);
    editors(all, "find", Editors::find, 440, 220);
    all.put(
        "highlighter",
        new Example(
            t -> {
              Highlighters state = new Highlighters();
              App<Highlighters> app = new App<>(state, Highlighters::view);
              state.app = app;
              return app;
            },
            440,
            200));
    editors(all, "markdown", Editors::markdown, 520, 320);
    editors(all, "markdown-fragment", Editors::markdownFragment, 520, 196);
    editors(all, "markdown-tasks", Editors::markdownTasks, 400, 132);
    editors(all, "markdown-alerts", Editors::markdownAlerts, 520, 446);
    editors(all, "markdown-blocks", Editors::markdownBlocks, 520, 238);
    editors(all, "chat", Editors::chat, 580, 436);
    editors(all, "chat-tool-group", Editors::chatToolGroup, 580, 412);
    editors(all, "chat-context", Editors::chatContext, 580, 554);
    editors(all, "chat-transcript", Editors::chatTranscript, 680, 340);
    editors(all, "chat-composer", Editors::chatComposer, 580, 136);
    editors(all, "image", Editors::image, 240, 180);
    concepts(all, "layout", Concepts::layout, 480, 200);
    all.put(
        "styles",
        new Example(
            t -> {
              Styles state = new Styles();
              return new App<>(state, Styles::view);
            },
            360,
            400));
    concepts(all, "text", Concepts::texts, 320, 200);
    concepts(all, "line-height", Concepts::lineHeight, 320, 200);
    concepts(all, "input", Concepts::input, 280, 140);
    concepts(all, "pointer-move", Concepts::pointer, 280, 140);
    concepts(all, "states", Concepts::states, 240, 80);
    concepts(all, "motion", Concepts::motion, 320, 160);
    concepts(all, "overlay", Concepts::overlay, 280, 160);
    concepts(all, "rows", Concepts::rows, 280, 200);
    all.put(
        "row-heights",
        new Example(
            t -> {
              Messages state = new Messages();
              return new App<>(state, Messages::view);
            },
            320,
            240));
    concepts(all, "field", Concepts::fields, 320, 200);
    all.put(
        "range",
        new Example(
            t -> {
              Paragraphs state = new Paragraphs();
              return new App<>(state, Paragraphs::view);
            },
            300,
            140));
    concepts(all, "background", Concepts::background, 420, 140);
    concepts(all, "progress", Concepts::progress, 280, 120);
    all.put(
        "lanes",
        new Example(
            t -> {
              Concepts state = new Concepts();
              App<Concepts> app = new App<>(state, Concepts::lanes);
              state.app = app;
              state.connection = app.lane("staging");
              state.db = Concepts.Connection.madeUp(app);
              return app;
            },
            440,
            150));
    concepts(all, "images", Concepts::images, 280, 120);
    concepts(all, "image-backgrounds", Concepts::imageBackgrounds, 352, 96);
    concepts(all, "vector-svg", Concepts::vectorSvg, 212, 100);
    all.put(
        "german-texts",
        new Example(
            t -> {
              GermanTextsDemo state = new GermanTextsDemo();
              App<GermanTextsDemo> app = new App<>(state, GermanTextsDemo::view)
                  .provide(Texts.CURRENT, s -> Languages.GERMAN);
              state.app = app;
              return app;
            },
            440,
            248));
    concepts(all, "backgrounds", state -> Concepts.backgrounds(), 352, 96);
    concepts(all, "lines", state -> Concepts.lines(), 244, 104);
    concepts(all, "theme", Concepts::theme, 200, 80);
    all.put(
        "tab-groups",
        new Example(
            t -> {
              App<Notebook> app = Notebook.app();
              app.state().theme = t;
              return app;
            },
            420,
            260));
    all.put("tab-groups-split", new Example(Notebook::splitApp, 540, 240));
    editings(all, "editing", Editings::record, 380, 260);
    editings(all, "editing-pojo", Editings::pojo, 360, 160);
    all.put("tags", new Example(t -> tags(Tags::view), 320, 140));
    all.put("tags-form", new Example(t -> tags(Tags::form), 400, 160));
    all.put(
        "resize",
        new Example(
            t -> {
              Bars state = new Bars();
              return new App<>(state, Bars::view);
            },
            420,
            100));
    all.put(
        "theming",
        new Example(
            t -> {
              Themes state = new Themes();
              state.systemDark = t == Theme.DARK; // System mode: the system's choice
              return new App<>(state, Themes::view).provide(Theme.CURRENT, Themes::theme);
            },
            420,
            200));
    all.put(
        "material",
        new Example(
            t -> {
              Theme themed = TranslucentMaterial.theme(t == Theme.DARK);
              return new App<>(new TranslucentMaterial(), TranslucentMaterial::view)
                  .provide(Theme.CURRENT, state -> themed);
            },
            380,
            240));
    all.put("customers", new Example(t -> Customers.app(), 760, 460));
    return all;
  }

  private static void controls(
      Map<String, Example> all, String name, Function<Controls, El> view, int width, int height) {
    all.put(
        name,
        new Example(
            t -> {
              Controls state = new Controls();
              App<Controls> app = new App<>(state, view);
              state.app = app;
              return app;
            },
            width,
            height));
  }

  private static void layouts(
      Map<String, Example> all, String name, Function<Layouts, El> view, int width, int height) {
    all.put(
        name,
        new Example(
            t -> {
              Layouts state = new Layouts();
              return new App<>(state, view);
            },
            width,
            height));
  }

  private static void overlays(
      Map<String, Example> all, String name, Function<Overlays, El> view, int width, int height) {
    all.put(
        name,
        new Example(
            t -> {
              Overlays state = new Overlays();
              return new App<>(state, view);
            },
            width,
            height));
  }

  private static void grids(
      Map<String, Example> all, String name, Function<Grids, El> view, int width, int height) {
    all.put(
        name,
        new Example(
            t -> {
              Grids state = new Grids();
              App<Grids> app = new App<>(state, view);
              state.app = app;
              return app;
            },
            width,
            height));
  }

  private static void editors(
      Map<String, Example> all, String name, Function<Editors, El> view, int width, int height) {
    all.put(
        name,
        new Example(
            t -> {
              Editors state = new Editors();
              App<Editors> app = new App<>(state, view);
              state.app = app;
              return app;
            },
            width,
            height));
  }

  private static void concepts(
      Map<String, Example> all, String name, Function<Concepts, El> view, int width, int height) {
    all.put(
        name,
        new Example(
            t -> {
              Concepts state = new Concepts();
              App<Concepts> app = new App<>(state, view);
              state.app = app;
              return app;
            },
            width,
            height));
  }

  private static App<Tags> tags(Function<Tags, El> view) {
    Tags state = new Tags();
    return new App<>(state, view);
  }

  private static void editings(
      Map<String, Example> all, String name, Function<Editings, El> view, int width, int height) {
    all.put(
        name,
        new Example(
            t -> {
              Editings state = new Editings();
              return new App<>(state, view);
            },
            width,
            height));
  }

  @TestFactory
  Stream<DynamicTest> eachExampleRunsAndShowsTheStoredTrees() throws IOException {
    try (var files = Files.list(SCRIPTS)) {
      for (Path script : files.toList()) {
        assertTrue(
            examples().containsKey(script.getFileName().toString().replace(".txt", "")),
            script + " has no example");
      }
    }
    assertTrue(examples().keySet().containsAll(IMAGES.keySet()), "an image of no example");
    return examples().entrySet().stream()
        .map(e -> DynamicTest.dynamicTest(e.getKey(), () -> {
          NeedsText.assumeLoaded();
          Example example = e.getValue();
          Path out = Path.of("target/docs", e.getKey());
          Path file = SCRIPTS.resolve(e.getKey() + ".txt");
          String script = Files.exists(file)
              ? Files.readString(file)
              : "size " + example.width() + " " + example.height() + "\nframe\nsnap view\n";
          App<?> app = example.app().apply(Theme.DARK).provide(Theme.CURRENT, state -> Theme.DARK);
          app.textRendering(TextRendering.LINUX); // the same trees on every platform
          Snaps.clear(out.resolve("trees"));
          Script.run(script, app, out.resolve("trees"));
          compare(out.resolve("trees"), STORED.resolve(e.getKey()));

          // The images at scale 2, as the site shows them, in each theme.
          String scaled = script.replaceAll("(?m)^(size \\d+ \\d+)(?=\\s*(#|$))", "$1 scale 2");
          for (String theme :
              IMAGES.containsKey(e.getKey()) ? List.of("dark", "light") : List.<String>of()) {
            Theme look = theme.equals("dark") ? Theme.DARK : Theme.LIGHT;
            App<?> themed = example.app().apply(look).provide(Theme.CURRENT, state -> look);
            themed.textRendering(TextRendering.LINUX); // the same pixels on every platform
            Snaps.clear(out.resolve(theme));
            Script.run(scaled, themed, out.resolve(theme));
            for (String snap : IMAGES.get(e.getKey())) {
              Path written = out.resolve(theme).resolve(snap + ".png");
              assertTrue(Files.exists(written), e.getKey() + " has no snap " + snap);
              Golden.assertFile(
                  written, STORED.resolve(e.getKey()).resolve(snap + "-" + theme + ".png"));
            }
          }
        }));
  }

  private static void compare(Path out, Path stored) throws IOException {
    try (var files = Files.list(out)) {
      for (Path written :
          files.filter(p -> p.toString().endsWith(".tree.txt")).sorted().toList()) {
        Golden.assertFile(written, stored.resolve(written.getFileName()));
      }
    }
  }
}
