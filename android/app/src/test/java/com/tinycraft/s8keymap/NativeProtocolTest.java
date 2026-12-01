package com.tinycraft.s8keymap;

import org.junit.Test;
import static org.junit.Assert.*;

public class NativeProtocolTest {
    @Test public void requiresNativeGrabConfirmation() {
        String state = NativeProtocol.accept("STARTING", "waiting for keyboard: Book Cover Keyboard Slim (EF-DT730)");
        assertEquals("WAITING_KEYBOARD", state);
        assertEquals(state, NativeProtocol.accept(state, "arbitrary output or key data"));
        state = NativeProtocol.accept(state, "keyboard grabbed; mapping active");
        assertEquals("ACTIVE", state);
        assertEquals("WAITING_KEYBOARD", NativeProtocol.accept(state, "keyboard released"));
        assertEquals("ERROR_IO", NativeProtocol.accept(state, "open /dev/uinput: Permission denied"));
        assertEquals("ERROR_IO", NativeProtocol.accept("ERROR_IO", "keyboard released"));
        assertEquals("LOCKED", NativeProtocol.accept(state, "another s8-keymap instance is running, or lock unavailable"));
    }
    @Test public void capsCrashRetriesAndSlowsLockContention() {
        assertEquals(5000L, NativeProtocol.retryMillis(1, false));
        assertEquals(10000L, NativeProtocol.retryMillis(2, false));
        assertEquals(60000L, NativeProtocol.retryMillis(1, true));
        assertEquals(300000L, NativeProtocol.retryMillis(20, false));
        assertEquals(300000L, NativeProtocol.retryMillis(Integer.MAX_VALUE, true));
    }
}
