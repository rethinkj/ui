package com.rethinkj.ui.diagram.git;

import static com.rethinkj.ui.El.col;
import static com.rethinkj.ui.El.el;
import static com.rethinkj.ui.El.row;

import com.rethinkj.ui.Colors;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Len;
import com.rethinkj.ui.ScrollState;
import com.rethinkj.ui.Style;
import com.rethinkj.ui.diagram.DiagramTexts;
import com.rethinkj.ui.kit.Avatar;
import com.rethinkj.ui.kit.Label;
import com.rethinkj.ui.kit.Progress;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.kit.Tooltip;
import java.time.Clock;
import java.util.List;
import java.util.function.IntPredicate;

/** The column layout and virtual rows built for one frame of a {@link GitLog}. */
final class GitLogTable {
  /** Maximum number of ref pills shown per commit before collapsing into {@code +n}. */
  private static final int MAX_REF_PILLS = 3;

  /** Blend share of the selection color for rows strictly between range endpoints. */
  private static final double RANGE_MIX = 0.55;

  private final Theme theme;
  private final DiagramTexts texts;
  private final Clock clock;
  private final CommitGraph graph;
  private final float rowHeight;
  private final float graphColWidth;
  private final float authorColWidth;
  private final float dateColWidth;
  private final float commitColWidth;
  private final float fading;
  private final IntPredicate faded;
  private final String needle;
  private final int rangeStart;
  private final int rangeEnd;
  private boolean focused;

  GitLogTable(
      GitLog.State state,
      Theme theme,
      DiagramTexts texts,
      GraphStyle style,
      String needle,
      int hoveredRow) {
    this.theme = theme;
    this.texts = texts;
    this.needle = needle;
    graph = state.graph();
    clock = state.clock();
    rangeStart = state.rangeStart();
    rangeEnd = state.rangeEnd();
    int hoveredChain = hoveredRow < 0 ? -1 : graph.color(hoveredRow);
    faded = hoveredChain >= 0 ? chain -> chain != hoveredChain : null;
    fading = style.fading();
    rowHeight = style.rowHeight();
    float graphCellWidth =
        graph.width() > 0 ? 2 * style.inset() + (graph.width() - 1) * style.laneWidth() : 0;
    graphColWidth =
        Math.max(graphCellWidth, 2 * theme.size().control() + theme.space().xl());
    authorColWidth = theme.size().field() - theme.space().xxl();
    dateColWidth = theme.size().field() / 2;
    commitColWidth = 3 * theme.size().control() + theme.space().xl();
  }

  El list(GitLog.State state) {
    return col()
        .key("rows")
        .role("grid")
        .label(texts.history())
        .grow(1)
        .minSize(0, 0)
        .focusable()
        .focusRing(theme.accent().edge())
        .scrollbars(theme.scrollbars())
        .scrollState(state.scroll())
        .revealRow(state.cursor())
        .whenFocused(e -> focused = true);
  }

  El build(El list, ScrollState scroll) {
    float minMessageWidth = authorColWidth;
    float minTableWidth =
        graphColWidth + minMessageWidth + authorColWidth + dateColWidth + commitColWidth;
    El content = col().key("content").w(minTableWidth).child(columnHeader());
    content.style().minWidth = Len.percent(1);
    El table = row()
        .key("table")
        .grow(1)
        .minSize(0, 0)
        .scrollBoth()
        .scrollbars(theme.scrollbars())
        .scrollState(scroll)
        .child(content);
    if (list == null) {
      // Keep the empty message centered in the viewport when the columns scroll horizontally.
      El body = col()
          .key("rows")
          .grow(1)
          .minSize(0, 0)
          .center()
          .padding(theme.space().xl())
          .child(Label.label(Label.Variant.MUTED, texts.noCommits()));
      Style s = body.fixedX().style();
      s.position = Style.Position.ABSOLUTE;
      s.left = Len.px(0);
      s.right = Len.px(0);
      s.top = Len.px(theme.size().paletteRow());
      s.bottom = Len.px(0);
      table.child(body);
    } else {
      content.child(list);
    }
    return table;
  }

  private El columnHeader() {
    float stroke = theme.size().stroke();
    return row()
        .key("header")
        .role("row")
        .h(theme.size().paletteRow())
        .shrink(0)
        .align(Style.Align.CENTER)
        .fill(theme.grid().header())
        .border(stroke, 0, stroke, 0, theme.border().divider())
        .child(headerCell(texts.graphColumn())
            .w(graphColWidth)
            .shrink(0)
            .padding(0, theme.space().m(), 0, theme.space().xl()))
        .child(headerCell(texts.messageColumn())
            .grow(1)
            .minSize(0, 0)
            .padding(0, theme.space().m()))
        .child(headerCell(texts.authorColumn())
            .w(authorColWidth)
            .shrink(0)
            .padding(0, theme.space().m()))
        .child(headerCell(texts.dateColumn())
            .w(dateColWidth)
            .shrink(0)
            .padding(0, theme.space().m()))
        .child(headerCell(texts.commitColumn())
            .w(commitColWidth)
            .shrink(0)
            .padding(0, theme.space().xl(), 0, theme.space().m()));
  }

  private El headerCell(String title) {
    Theme.TextStyle type = theme.badge().text();
    return row()
        .role("columnheader")
        .label(title)
        .align(Style.Align.CENTER)
        .child(El.text(title)
            .font(type.font().get())
            .fontSize(type.size())
            .color(theme.text().muted())
            .ellipsis()
            .minSize(0, 0));
  }

  El loadingRow() {
    String text = texts.loadingCommits();
    return row()
        .key("loading")
        .role("row")
        .label(text)
        .h(rowHeight)
        .center()
        .gap(theme.space().m())
        .padding(0, theme.space().xl())
        .fill(theme.surface().panel())
        .child(Progress.spinner())
        .child(Label.label(Label.Variant.MUTED, text));
  }

  El commitRow(
      int index,
      Commit commit,
      List<Ref> refs,
      RefPills.RefPress refPress,
      boolean current,
      boolean hovered) {
    return new CommitRow(index, commit, refs, current, hovered).build(refPress);
  }

  private El fixedCell(float width) {
    return row().w(width).h(rowHeight).shrink(0).align(Style.Align.CENTER);
  }

  private final class CommitRow {
    private final int index;
    private final Commit commit;
    private final List<Ref> refs;
    private final boolean current;
    private final boolean selected;
    private final boolean endpoint;
    private final boolean dimmed;
    private final int background;
    private final int matchColor;

    CommitRow(int index, Commit commit, List<Ref> refs, boolean current, boolean hovered) {
      this.index = index;
      this.commit = commit;
      this.refs = refs;
      this.current = current;
      selected = index >= rangeStart && index <= rangeEnd;
      endpoint = current || (rangeStart != rangeEnd && (index == rangeStart || index == rangeEnd));
      dimmed = !needle.isEmpty() && !GitLogFind.matches(commit, needle);
      matchColor = current ? theme.code().current() : theme.code().match();
      background = background(hovered);
    }

    private int background(boolean hovered) {
      int panel = theme.surface().panel();
      if (endpoint || selected) {
        int fill = focused ? theme.grid().selected() : theme.grid().selectedInactive();
        return endpoint ? fill : Colors.mix(panel, fill, RANGE_MIX);
      }
      return hovered ? Colors.over(panel, theme.surface().hover()) : panel;
    }

    El build(RefPills.RefPress refPress) {
      String shortHash = GitLog.shortHash(commit.id());
      String relativeDate = texts.relativeDate(commit.time(), clock);
      El result = row()
          .key("row-" + index)
          .role("row")
          .label(label(shortHash, relativeDate))
          .selected(selected)
          .current(current)
          .align(Style.Align.CENTER)
          .fill(background)
          .child(graphCell())
          .child(messageCell(refPress))
          .child(authorCell())
          .child(dateCell(relativeDate))
          .child(hashCell(shortHash));
      if (endpoint) {
        float barWidth = theme.size().indicator() + 1;
        float inset = theme.space().s();
        result.child(el().inert()
            .absolute(0, inset)
            .size(barWidth, Math.max(0, rowHeight - 2 * inset))
            .radius(0, barWidth / 2, barWidth / 2, 0)
            .fill(theme.accent().edge()));
      }
      return result;
    }

    private String label(String shortHash, String relativeDate) {
      StringBuilder out = new StringBuilder(texts.commitLabel(shortHash))
          .append(", ")
          .append(commit.subject())
          .append(", ")
          .append(commit.author())
          .append(", ")
          .append(relativeDate);
      for (String refLabel : RefPills.labels(refs, texts)) {
        out.append(", ").append(refLabel);
      }
      return out.toString();
    }

    private El graphCell() {
      boolean head = false;
      for (Ref ref : refs) {
        if (ref.kind() == Ref.Kind.HEAD) {
          head = true;
          break;
        }
      }
      return fixedCell(graphColWidth)
          .child(GraphCell.cell(graph, index, head, current, background, faded)
              .label(graph.text(index)));
    }

    private El messageCell(RefPills.RefPress refPress) {
      El message = row()
          .grow(1)
          .minSize(0, 0)
          .h(rowHeight)
          .align(Style.Align.CENTER)
          .gap(theme.space().s())
          .padding(0, theme.space().m())
          .clip();
      if (!refs.isEmpty()) {
        message.child(RefPills.pills(
                refs,
                GitLog.laneColor(theme, graph.color(index)),
                background,
                theme.size().minTabGroup() + theme.space().xxl(),
                MAX_REF_PILLS,
                dimmed ? fading : 0,
                refPress)
            .shrink(1)
            .minSize(0, 0)
            .clip());
      }
      int color =
          commit.parents().size() >= 2 ? theme.text().muted() : theme.text().primary();
      El subject = bodyText(commit.subject(), color).shrink(GitLog.SUBJECT_SHRINK);
      // The subject gives way down to the date column's width, then the pills, then the rest.
      subject.style().minWidth = Len.px(dateColWidth);
      subject.style().minYields = true;
      return message.child(subject);
    }

    private El bodyText(String text, int color) {
      El body = text(text, theme.type().body(), color).grow(1).ellipsis();
      if (!needle.isEmpty() && !dimmed) {
        GitLogFind.highlightSubstrings(body, text, needle, matchColor);
      }
      return body;
    }

    private El authorCell() {
      El avatar = Avatar.avatar(commit.author(), null, theme.size().controlSmall());
      if (dimmed) {
        GitLogFind.dimAvatar(avatar, background, fading);
      }
      return fixedCell(authorColWidth)
          .gap(theme.space().m())
          .padding(0, theme.space().m())
          .clip()
          .child(avatar)
          .child(bodyText(commit.author(), theme.text().primary()).minSize(0, 0));
    }

    private El dateCell(String relativeDate) {
      El date = text(relativeDate, theme.type().small(), theme.text().muted())
          .ellipsis()
          .minSize(0, 0);
      return Tooltip.tooltip(
          fixedCell(dateColWidth).padding(0, theme.space().m()).clip().child(date),
          texts.fullDate(commit.time().atZone(clock.getZone())));
    }

    private El hashCell(String shortHash) {
      El hash = text(shortHash, theme.type().mono(), theme.text().muted());
      if (!needle.isEmpty() && !dimmed) {
        GitLogFind.highlightPrefix(hash, shortHash, commit.id(), needle, matchColor);
      }
      return fixedCell(commitColWidth)
          .padding(0, theme.space().xl(), 0, theme.space().m())
          .clip()
          .child(hash);
    }

    private El text(String value, Theme.TextStyle type, int color) {
      return El.text(value)
          .font(type.font().get())
          .fontSize(type.size())
          .color(dimmed ? theme.text().disabled() : color);
    }
  }
}
