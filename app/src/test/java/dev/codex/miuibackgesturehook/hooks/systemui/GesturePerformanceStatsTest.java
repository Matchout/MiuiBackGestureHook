package dev.codex.miuibackgesturehook.hooks.systemui;

import org.junit.Test;
import static org.junit.Assert.*;

public class GesturePerformanceStatsTest {
    @Test public void summariesAreCumulativeAndRateLimited() {
        GesturePerformanceStats stats = new GesturePerformanceStats();
        stats.moveSubmitted();
        stats.moveSubmitted();
        stats.moveDequeued();
        stats.moveQueue.record(2_000_000L);
        stats.moveQueue.record(8_000_000L);
        assertNull(stats.afterGesture(0, false));
        assertNull(stats.afterGesture(1, false));
        String first = stats.afterGesture(2, false);
        assertTrue(first.contains("movePending=1 movePeak=2"));
        assertTrue(first.contains("moveQueue=2/5000/8000/1"));
        stats.moveDequeued();
        assertNull(stats.afterGesture(60_000_000_002L, false));
        stats.input.record(32_000_000L);
        assertTrue(stats.afterGesture(60_000_000_003L, false).contains("movePending=0"));
        assertNull(stats.afterGesture(60_000_000_004L, true));
        assertNotNull(stats.afterGesture(120_000_000_003L, true));
    }

    @Test public void measurementPreservesShellExecutionAndFailure() {
        GesturePerformanceStats stats = new GesturePerformanceStats();
        int[] calls = {0};
        RuntimeException original = new RuntimeException();
        Runnable wrapped = stats.measureShell(() -> {
            calls[0]++;
            throw original;
        }, System.nanoTime());
        assertEquals(0, calls[0]);
        try {
            wrapped.run();
            fail();
        } catch (RuntimeException e) {
            assertSame(original, e);
        }
        assertEquals(1, calls[0]);
        stats.afterGesture(1, true);
        stats.afterGesture(2, true);
        String report = stats.afterGesture(3, true);
        assertTrue(report.contains("shellQueue=1/"));
        assertTrue(report.contains("shellWork=1/"));
        assertSame(stats.start, stats.blocking("gestureStart"));
        assertSame(stats.beforePilfer, stats.blocking("recentsOpenBeforePilfer"));
        assertSame(stats.handoff, stats.blocking("recentsOpenProgressHandoff"));
        assertSame(stats.readiness, stats.blocking("prePilferReadiness"));
    }

    @Test public void countersAcceptConcurrentWriters() throws Exception {
        GesturePerformanceStats stats = new GesturePerformanceStats();
        Runnable write = () -> {
            for (int i = 0; i < 1000; ++i) stats.input.record(1_000_000L);
        };
        Thread shell = new Thread(write);
        shell.start();
        write.run();
        shell.join();
        stats.afterGesture(1, false);
        stats.afterGesture(2, false);
        assertTrue(stats.afterGesture(3, false).contains("input=2000/1000/1000/0"));
    }
}
