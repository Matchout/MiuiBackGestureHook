package dev.codex.miuibackgesturehook.hooks.systemui;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public class ShellReleaseGateTest {
    private final ShellReleaseGate gate = new ShellReleaseGate();

    // Host tests cannot instantiate the vendor Shell controller. Check the actual integration
    // as well as exercising the gate with a stalled executor below.
    @Test public void legacyBackAndFinishStayOutsideInputLifecycleLock() throws Exception {
        Path path = Path.of("src/main/java/dev/codex/miuibackgesturehook/hooks/systemui/SystemUiInputRuntime.java");
        if (!Files.exists(path)) path = Path.of("app").resolve(path);
        String source = Files.readString(path);
        int method = source.indexOf("protected void finishNullNavigationOnShellExecutor(");
        int lock = source.indexOf("synchronized (backInputLifecycleLock)", method);
        int inject = source.indexOf("injectLegacyBackKey(releaseController)", method);
        int finish = source.indexOf("\"finishBackNavigation\"", method);
        int complete = source.indexOf("completeShellSessionOnOwner(", method);
        assertTrue(method >= 0 && method < lock && lock < inject && inject < finish && finish < complete);
        int depth = 0;
        int end = source.indexOf('{', lock);
        do {
            char c = source.charAt(end++);
            if (c == '{') depth++;
            if (c == '}') depth--;
        } while (depth > 0);
        assertTrue("Binder must run after the lifecycle lock", end <= inject);
        assertFalse(source.substring(end, complete).contains("synchronized (backInputLifecycleLock)"));
        assertTrue(source.contains("nullReleases.execute(session.executor,"));
        assertTrue(source.contains("if (nullReleases.busy(executor)) return false;"));
    }

    @Test public void blockedReleaseDoesNotBlockInputOrOtherExecutors() throws Exception {
        ExecutorService shell = Executors.newSingleThreadExecutor();
        ExecutorService input = Executors.newSingleThreadExecutor();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        try {
            gate.execute(shell, () -> {
                entered.countDown();
                try {
                    resume.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            assertTrue(input.submit(() -> gate.busy(shell) && !gate.busy(input))
                    .get(2, TimeUnit.SECONDS));
            resume.countDown();
            assertFalse(shell.submit(() -> gate.busy(shell)).get(5, TimeUnit.SECONDS));
        } finally {
            resume.countDown();
            input.shutdownNow();
            shell.shutdownNow();
        }
    }

    @Test public void queuedReleaseCannotBeClearedByAnOlderCompletion() {
        ArrayDeque<Runnable> queue = new ArrayDeque<>();
        Executor shell = queue::add;
        gate.execute(shell, () -> {});
        gate.execute(shell, () -> {});
        assertTrue(gate.busy(shell));
        queue.remove().run();
        assertTrue(gate.busy(shell));
        queue.remove().run();
        assertFalse(gate.busy(shell));
    }

    @Test public void rejectedQueueAndThrowingReleaseBothRetire() {
        Executor rejected = task -> { throw new RejectedExecutionException(); };
        try {
            gate.execute(rejected, () -> fail("must not run"));
            fail("expected rejection");
        } catch (RejectedExecutionException expected) {
            assertFalse(gate.busy(rejected));
        }
        Executor direct = Runnable::run;
        try {
            gate.execute(direct, () -> { throw new IllegalStateException(); });
            fail("expected failure");
        } catch (IllegalStateException expected) {
            assertFalse(gate.busy(direct));
        }
    }
}
