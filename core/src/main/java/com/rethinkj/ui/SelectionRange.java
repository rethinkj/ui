package com.rethinkj.ui;

/** A selection in drag order. Text operations read it from the lower to the higher offset. */
record SelectionRange(int anchor, int caret) {
  int from() {
    return Math.min(anchor, caret);
  }

  int to() {
    return Math.max(anchor, caret);
  }

  int end(boolean forward) {
    return forward ? to() : from();
  }

  /** Keep the pressed word or line selected when the pointer crosses back over it. */
  SelectionRange through(SelectionRange target) {
    return target.from() < from()
        ? new SelectionRange(to(), target.from())
        : new SelectionRange(from(), Math.max(to(), target.to()));
  }
}
