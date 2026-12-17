package dev.codex.miuibackgesturehook.hooks.systemui;

import org.junit.Test;
import java.util.concurrent.FutureTask;
import static org.junit.Assert.*;

public class StartupDexPoolTest {
    private static final class Bridge implements AutoCloseable {
        int closes;
        final String path;
        Bridge(String path) { this.path = path; }
        @Override public void close() {
            closes++;
            if ("bad".equals(path)) throw new IllegalStateException("close failed");
        }
    }

    private final StartupDexPool<Bridge> pool = new StartupDexPool<>();

    private Bridge query(String path) throws Exception {
        try (StartupDexPool.Lease<Bridge> lease = pool.acquire(path, Bridge::new)) {
            return lease.get();
        }
    }

    @Test public void reusesOnlyWithinInstallationAndPath() throws Exception {
        Bridge first, other;
        try (StartupDexPool<Bridge>.Session install = pool.begin()) {
            first = query("shell");
            other = query("ui");
            assertNotSame(first, other);
            assertSame(first, query("shell"));
            assertEquals(0, first.closes);
            assertEquals(1, install.hits());
            assertEquals(2, install.opened());
        }
        assertEquals(1, first.closes);
        assertEquals(1, other.closes);
        try (StartupDexPool<Bridge>.Session next = pool.begin()) {
            assertNotSame(first, query("shell"));
        }
    }

    @Test public void backfillAndOtherThreadsOwnTheirBridges() throws Exception {
        try (StartupDexPool<Bridge>.Session install = pool.begin()) {
            Bridge current = query("ui");
            FutureTask<Bridge> task = new FutureTask<>(() -> query("ui"));
            new Thread(task).start();
            Bridge separate = task.get();
            assertNotSame(current, separate);
            assertEquals(1, separate.closes);
            assertEquals(0, current.closes);
        }
        assertEquals(1, query("ui").closes);
    }

    @Test public void nestedFailureRestoresOuterSession() throws Exception {
        try (StartupDexPool<Bridge>.Session outer = pool.begin()) {
            Bridge original = query("ui");
            try (StartupDexPool<Bridge>.Session inner = pool.begin()) {
                assertNotSame(original, query("ui"));
                throw new IllegalArgumentException("query failed");
            } catch (IllegalArgumentException expected) {
                assertEquals("query failed", expected.getMessage());
            }
            assertSame(original, query("ui"));
        }
    }

    @Test public void failedOpenCanRetryAndCloseFailureDoesNotLeak() throws Exception {
        Bridge ok = new Bridge("ok");
        try (StartupDexPool<Bridge>.Session install = pool.begin()) {
            try {
                pool.acquire("ok", p -> { throw new IllegalArgumentException("open failed"); });
                fail();
            } catch (IllegalArgumentException expected) {
                assertEquals(0, install.opened());
            }
            try (StartupDexPool.Lease<Bridge> lease = pool.acquire("ok", p -> ok)) {
                assertSame(ok, lease.get());
            }
            query("bad");
            query("other");
        } catch (IllegalStateException expected) {
            assertEquals("close failed", expected.getMessage());
            assertEquals(1, ok.closes);
            assertEquals(1, query("ok").closes);
            return;
        }
        fail();
    }
}
