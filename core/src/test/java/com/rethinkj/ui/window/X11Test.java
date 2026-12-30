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

  @Test
  void aPasteWaitsOnlyForTheExternalClipboardOwnerItStartedWith() {
    int notify = 87;
    long clipboard = 261;
    long targets = 264;
    long window = 55;
    long otherWindow = 56;
    var confirmations = new ArrayList<Long>();
    var offers = new X11.ClipboardOffers(notify, clipboard, targets, time -> {
      confirmations.add(time);
      return confirmations.size() == 1 ? otherWindow : window;
    });
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment event = arena.allocate(X11.EVENT_SIZE);
      event.set(JAVA_LONG, X11.SELECTION_ATOM, clipboard);
      event.set(JAVA_LONG, X11.SELECTION_OWNER, 42);
      offers.updated(true);
      offers.event(event, notify);
      assertNull(offers.pending(), "our own copy");

      event.set(JAVA_LONG, X11.CLEAR_WINDOW, 42);
      event.set(JAVA_LONG, X11.CLEAR_SELECTION, clipboard);
      offers.event(event, X11.SELECTION_CLEAR);
      event.set(JAVA_INT, X11.SELECTION_SUBTYPE, 0);
      event.set(JAVA_LONG, X11.SELECTION_OWNER, 77);
      offers.event(event, notify);
      var first = offers.pending();
      assertFalse(first.getAsBoolean());
      offers.updated(true); // the old owner's reply may still arrive after a local copy
      assertNull(offers.pending());
      event.set(JAVA_LONG, X11.CLEAR_SELECTION, clipboard);
      offers.event(event, X11.SELECTION_CLEAR);
      event.set(JAVA_INT, X11.SELECTION_SUBTYPE, 0);
      event.set(JAVA_LONG, X11.SELECTION_OWNER, 88);
      event.set(JAVA_LONG, X11.SELECTION_TIMESTAMP, 1000);
      offers.event(event, notify);
      event.set(JAVA_LONG, X11.SELECTION_ATOM, 1); // PRIMARY
      offers.event(event, notify);
      offers.updated(false);
      offers.updated(false);
      assertEquals(List.of(1000L), confirmations, "confirm once before any paste");
      var second = offers.pending();
      assertFalse(first.getAsBoolean());
      assertFalse(second.getAsBoolean(), "SDL may have received the first owner's reply");
      offers.closed(otherWindow);
      assertEquals(List.of(1000L, 1000L), confirmations, "continue on an open window");
      event.set(JAVA_LONG, X11.REQUESTOR, window);
      event.set(JAVA_LONG, X11.SELECTION, clipboard);
      event.set(JAVA_LONG, X11.TARGET, targets);
      event.set(JAVA_LONG, X11.PROPERTY, targets);
      event.set(JAVA_LONG, X11.REQUEST_TIME, 999);
      offers.event(event, X11.SELECTION_NOTIFY);
      assertFalse(second.getAsBoolean());
      event.set(JAVA_LONG, X11.REQUEST_TIME, 1000);
      offers.event(event, X11.SELECTION_NOTIFY);
      assertTrue(second.getAsBoolean());
      assertNull(offers.pending());
      offers.updated(true);
      assertFalse(second.getAsBoolean());

      event.set(JAVA_LONG, X11.CLEAR_WINDOW, 42);
      event.set(JAVA_LONG, X11.CLEAR_SELECTION, clipboard);
      offers.event(event, X11.SELECTION_CLEAR);
      event.set(JAVA_INT, X11.SELECTION_SUBTYPE, 0);
      event.set(JAVA_LONG, X11.SELECTION_ATOM, clipboard);
      offers.event(event, notify);
      var refused = offers.pending();
      event.set(JAVA_LONG, X11.REQUESTOR, 42);
      event.set(JAVA_LONG, X11.SELECTION, clipboard);
      event.set(JAVA_LONG, X11.TARGET, targets);
      event.set(JAVA_LONG, X11.PROPERTY, 0); // no TARGETS support, so SDL sends no update
      event.set(JAVA_LONG, X11.REQUEST_TIME, 0);
      offers.event(event, X11.SELECTION_NOTIFY);
      assertTrue(refused.getAsBoolean());
      assertNull(offers.pending());
      event.set(JAVA_INT, X11.SELECTION_SUBTYPE, 0);
      event.set(JAVA_LONG, X11.SELECTION_ATOM, clipboard);
      event.set(JAVA_LONG, X11.SELECTION_OWNER, 42);
      offers.event(event, notify);
      assertNull(offers.pending(), "SDL took ownership back without an update");
    }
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
