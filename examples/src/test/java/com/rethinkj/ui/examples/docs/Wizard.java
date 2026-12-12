package com.rethinkj.ui.examples.docs;

import static com.rethinkj.ui.kit.Button.Variant.PRIMARY;
import static com.rethinkj.ui.kit.Button.Variant.SECONDARY;
import static com.rethinkj.ui.kit.Button.button;

import com.rethinkj.ui.App;
import com.rethinkj.ui.El;
import com.rethinkj.ui.Script;
import com.rethinkj.ui.kit.Card;
import com.rethinkj.ui.kit.Divider;
import com.rethinkj.ui.kit.Form;
import com.rethinkj.ui.kit.Radio;
import com.rethinkj.ui.kit.Stepper;
import com.rethinkj.ui.kit.TextField;
import com.rethinkj.ui.kit.Theme;
import com.rethinkj.ui.render.GpuPresenter;
import com.rethinkj.ui.window.Window;
import com.rethinkj.ui.window.WindowLoop;
import java.util.List;

/** A three-step workspace setup, with all changes kept in memory. */
public final class Wizard {

  // docs:start stepper-state
  private static final List<String> STEPS = List.of("Workspace", "Access", "Review");
  private static final List<String> ACCESS = List.of("Only me", "Everyone on my team");

  private final Stepper.State steps = new Stepper.State();
  private int current;
  private String name = "";
  private int access;

  private void visit(int index) {
    current = index;
  }

  private void back() {
    visit(current - 1);
  }

  private void next() {
    visit(current + 1);
  }

  private void name(String value) {
    name = value;
  }

  private void access(int index) {
    access = index;
  }
  // docs:end stepper-state

  // docs:start stepper
  private El wizard() {
    boolean done = current == STEPS.size();
    El progress = Stepper.stepper(STEPS, current, steps, done ? null : this::visit);
    El page =
        El.col().key("page-" + current).gap(Theme.CURRENT.get().space().l()).grow(1);
    El card = Card.card(progress, Divider.divider(), page).wFull().hFull();
    if (done) {
      page.child(Card.header(name.strip() + " is ready", ACCESS.get(access)));
      return card;
    }

    switch (current) {
      case 0 ->
        page.child(Card.header("Name your workspace", null))
            .child(
                TextField.textField(name, "Workspace name", this::name).wFull().autofocus());
      case 1 ->
        page.child(Card.header("Who can open " + name.strip() + "?", null))
            .child(
                Radio.radioGroup(ACCESS, access, this::access).label("Access").autofocus());
      default -> page.child(Card.header(name.strip(), ACCESS.get(access)));
    }
    boolean last = current == STEPS.size() - 1;
    return card.child(Form.buttons(
        button(SECONDARY, "Back", current == 0 ? null : this::back),
        button(PRIMARY, last ? "Finish" : "Next", name.isBlank() ? null : this::next)));
  }
  // docs:end stepper

  El view() {
    return Frame.of(wizard());
  }

  public static void main(String[] args) throws Exception {
    App<Wizard> app = new App<>(new Wizard(), Wizard::view);
    if (Script.handle(args, app)) {
      return;
    }
    try (Window window = Window.open("New workspace", 448, 240, Window.options());
        GpuPresenter presenter = new GpuPresenter(window)) {
      WindowLoop.run(window, app, presenter);
    }
  }
}
