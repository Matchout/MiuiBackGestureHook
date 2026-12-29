package dev.codex.miuibackgesturehook.hooks.systemui.platform;

import org.junit.Test;
import static org.junit.Assert.*;

public class SingleArgumentCallTest {
    static class First {
        private int select(int n) { return n; }
        private String select(String s) { return s; }
    }

    static class Second {
        private int select(int n) { return -n; }
    }

    @Test public void respectsReceiverAndArgumentChanges() throws Exception {
        SystemUiPlatformImpl.SingleArgumentCall call = new SystemUiPlatformImpl.SingleArgumentCall("select");
        First first = new First();
        assertEquals(Integer.valueOf(1), call.invoke(first, 1));
        assertEquals(Integer.valueOf(2), call.invoke(first, 2));
        assertEquals("next", call.invoke(first, "next"));
        assertEquals(Integer.valueOf(-3), call.invoke(new Second(), 3));
        try {
            call.invoke(first, new Object());
            fail();
        } catch (NoSuchMethodException expected) {
            assertEquals(Integer.valueOf(4), call.invoke(first, 4));
        }
    }
}
