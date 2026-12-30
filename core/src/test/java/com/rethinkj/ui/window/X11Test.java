package com.rethinkj.ui.window;

import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Reading window manager and clipboard events without an X server. */
class X11Test {

  static final long PROTOCOLS = 301;
  static final long SYNC = 377;

  private static final int OWNER_CHANGED = 87;
  private static final long CLIPBOARD = 261;
  private static final long TARGETS = 264;
  private static final long SDL_WINDOW = 42;

  @Test
  void aPasteWaitsOnlyForTheExternalClipboardOwnerItStartedWith() {
    long window = 55;
    long otherWindow = 56;
    var confirmations = new ArrayList<Long>();
    var offers = new X11.ClipboardOffers(OWNER_CHANGED, CLIPBOARD, TARGETS, time -> {
      confirmations.add(time);
      return confirmations.size() == 1 ? otherWindow : window;
    });
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment event = arena.allocate(X11.EVENT_SIZE);
      offers.updated(true);
      owner(offers, event, SDL_WINDOW, 980);
      assertNull(offers.pending(), "our own copy");

      takeFromSdl(offers, event, 77, 990);
      var first = offers.pending();
      assertFalse(first.getAsBoolean());
      offers.updated(true); // the old owner's reply may still arrive after a local copy
      assertNull(offers.pending());
      takeFromSdl(offers, event, 88, 1000);
      event.set(JAVA_LONG, X11.SELECTION_ATOM, 1); // PRIMARY
      offers.event(event, OWNER_CHANGED);
      offers.updated(false);
      assertEquals(List.of(1000L), confirmations, "confirm before any paste");
      var second = offers.pending();
      assertFalse(first.getAsBoolean());
      assertFalse(second.getAsBoolean(), "SDL may have received the first owner's reply");
      offers.closed(otherWindow);
      assertEquals(List.of(1000L, 1000L), confirmations, "continue on an open window");

      offers.updated(true); // the second owner's confirmation is still outstanding
      assertNull(offers.pending());
      takeFromSdl(offers, event, 99, 1010);
      offers.updated(false);
      offers.updated(false);
      assertEquals(List.of(1000L, 1000L, 1010L), confirmations, "confirm the new owner once");
      var third = offers.pending();
      reply(offers, event, window, TARGETS, 1000);
      assertFalse(third.getAsBoolean());
      reply(offers, event, window, TARGETS, 1010);
      assertFalse(second.getAsBoolean());
      assertTrue(third.getAsBoolean());
      assertNull(offers.pending());
      offers.updated(true);
      assertFalse(third.getAsBoolean());

      takeFromSdl(offers, event, 77, 1020);
      var refused = offers.pending();
      reply(offers, event, SDL_WINDOW, 0, 0); // no TARGETS support, so SDL sends no update
      assertTrue(refused.getAsBoolean());
      assertNull(offers.pending());
      owner(offers, event, SDL_WINDOW, 1030);
      assertNull(offers.pending(), "SDL took ownership back without an update");
    }
  }

  private static void takeFromSdl(
      X11.ClipboardOffers offers, MemorySegment event, long window, long time) {
    event.set(JAVA_LONG, X11.CLEAR_WINDOW, SDL_WINDOW);
    event.set(JAVA_LONG, X11.CLEAR_SELECTION, CLIPBOARD);
    offers.event(event, X11.SELECTION_CLEAR);
    owner(offers, event, window, time);
  }

  private static void owner(
      X11.ClipboardOffers offers, MemorySegment event, long window, long time) {
    event.set(JAVA_INT, X11.SELECTION_SUBTYPE, 0);
    event.set(JAVA_LONG, X11.SELECTION_ATOM, CLIPBOARD);
    event.set(JAVA_LONG, X11.SELECTION_OWNER, window);
    event.set(JAVA_LONG, X11.SELECTION_TIMESTAMP, time);
    offers.event(event, OWNER_CHANGED);
  }

  private static void reply(
      X11.ClipboardOffers offers, MemorySegment event, long window, long property, long time) {
    event.set(JAVA_LONG, X11.REQUESTOR, window);
    event.set(JAVA_LONG, X11.SELECTION, CLIPBOARD);
    event.set(JAVA_LONG, X11.TARGET, TARGETS);
    event.set(JAVA_LONG, X11.PROPERTY, property);
    event.set(JAVA_LONG, X11.REQUEST_TIME, time);
    offers.event(event, X11.SELECTION_NOTIFY);
  }

  @Test
  void aSyncRequestGivesTheValueOfItsTwoHalves() {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment e = request(arena, SYNC, 0xFFFF_FFF0L, 2);
      assertEquals(0x2_FFFF_FFF0L, X11.syncRequest(e, PROTOCOLS, SYNC));
      // A low half that a window manager sign-extended stays 32 bits.
      e.set(JAVA_LONG, X11.CLIENT_DATA + 16, (long) (int) 0xFFFF_FFF0L);
      assertEquals(0x2_FFFF_FFF0L, X11.syncRequest(e, PROTOCOLS, SYNC));
    }
  }

  @Test
  void otherEventsAreNoRequest() {
    try (Arena arena = Arena.ofConfined()) {
      assertEquals(-1, X11.syncRequest(request(arena, 999, 240, 0), PROTOCOLS, SYNC));
      MemorySegment e = request(arena, SYNC, 240, 0);
      e.set(JAVA_INT, X11.CLIENT_FORMAT, 8);
      assertEquals(-1, X11.syncRequest(e, PROTOCOLS, SYNC));
      e = request(arena, SYNC, 240, 0);
      e.set(JAVA_INT, X11.EVENT_TYPE, X11.CONFIGURE_NOTIFY);
      assertEquals(-1, X11.syncRequest(e, PROTOCOLS, SYNC));
      assertEquals(-1, X11.syncRequest(request(arena, SYNC, 240, 0), PROTOCOLS, 0), "no atoms");
    }
  }

  /** An XClientMessageEvent of WM_PROTOCOLS with the protocol in data.l[0]. */
  private static MemorySegment request(Arena arena, long protocol, long low, long high) {
    MemorySegment e = arena.allocate(X11.EVENT_SIZE);
    e.set(JAVA_INT, X11.EVENT_TYPE, X11.CLIENT_MESSAGE);
    e.set(JAVA_LONG, X11.CLIENT_MESSAGE_TYPE, PROTOCOLS);
    e.set(JAVA_INT, X11.CLIENT_FORMAT, 32);
    e.set(JAVA_LONG, X11.CLIENT_DATA, protocol);
    e.set(JAVA_LONG, X11.CLIENT_DATA + 16, low);
    e.set(JAVA_LONG, X11.CLIENT_DATA + 24, high);
    return e;
  }
}
