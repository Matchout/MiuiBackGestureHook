package dev.codex.miuibackgesturehook.hooks.systemui;

import java.util.IdentityHashMap;
import java.util.concurrent.Executor;

/** Tracks null-navigation releases from enqueue through Shell cleanup, including Binder waits. */
final class ShellReleaseGate {
    private final IdentityHashMap<Object, Executor> pending = new IdentityHashMap<>();

    synchronized boolean busy(Executor executor) {
        return pending.containsValue(executor);
    }

    private synchronized void retire(Object ticket) {
        pending.remove(ticket);
    }

    void execute(Executor executor, Runnable release) {
        Object ticket = new Object();
        synchronized (this) {
            pending.put(ticket, executor);
        }
        try {
            executor.execute(() -> {
                try {
                    release.run();
                } finally {
                    retire(ticket);
                }
            });
        } catch (RuntimeException | Error failure) {
            // A direct executor can also propagate the task's exception. Retirement is idempotent.
            retire(ticket);
            throw failure;
        }
    }
}
