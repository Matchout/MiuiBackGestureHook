package dev.codex.miuibackgesturehook.hooks.systemui;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Per-runtime counters. Never retain events, controllers, contexts or task identifiers.
 * Snapshots are approximate while Shell is running. No value controls input or scheduling.
 */
final class GesturePerformanceStats {
    static final class Timing {
        private final String name;
        private final long threshold;
        private final AtomicLong count = new AtomicLong();
        private final AtomicLong total = new AtomicLong();
        private final AtomicLong peak = new AtomicLong();
        private final AtomicLong slow = new AtomicLong();

        Timing(String name, int thresholdMs) {
            this.name = name;
            threshold = thresholdMs * 1_000_000L;
        }

        void record(long nanos) {
            if (nanos < 0) return;
            total.addAndGet(nanos);
            long old = peak.get();
            while (nanos > old && !peak.compareAndSet(old, nanos)) old = peak.get();
            if (nanos >= threshold) slow.incrementAndGet();
            count.incrementAndGet();
        }

        void append(StringBuilder out) {
            long n = count.get();
            if (n > 0) out.append(' ').append(name).append('=').append(n)
                    .append('/').append(total.get() / n / 1000L)
                    .append('/').append(peak.get() / 1000L)
                    .append('/').append(slow.get());
        }
    }

    final Timing input = new Timing("input", 32);
    final Timing downTasks = new Timing("downTasks", 16);
    final Timing shellTasks = new Timing("shellTasks", 16);
    final Timing back = new Timing("back", 50);
    final Timing window = new Timing("window", 16);
    final Timing moveQueue = new Timing("moveQueue", 8);
    final Timing shellQueue = new Timing("shellQueue", 16);
    final Timing shellWork = new Timing("shellWork", 16);
    final Timing beforePilfer = new Timing("recentsCheck", 16);
    final Timing readiness = new Timing("readiness", 16);
    final Timing handoff = new Timing("handoff", 16);
    final Timing start = new Timing("start", 16);
    final Timing release = new Timing("releaseToFinish", 500);
    private final Timing[] timings = {input, downTasks, shellTasks, back, window, moveQueue,
            shellQueue, shellWork, beforePilfer, readiness, handoff, start, release};
    private final AtomicInteger waiting = new AtomicInteger();
    private final AtomicInteger highWater = new AtomicInteger();

    void moveSubmitted() {
        int n = waiting.incrementAndGet();
        int old = highWater.get();
        while (n > old && !highWater.compareAndSet(old, n)) old = highWater.get();
    }

    void moveDequeued() {
        waiting.decrementAndGet();
    }

    Timing blocking(String reason) {
        switch (reason) {
            case "recentsOpenBeforePilfer": return beforePilfer;
            case "prePilferReadiness": return readiness;
            case "recentsOpenProgressHandoff": return handoff;
            default: return start;
        }
    }

    Runnable measureShell(Runnable task, long submitted) {
        return () -> {
            long begin = System.nanoTime();
            shellQueue.record(begin - submitted);
            try {
                task.run();
            } finally {
                shellWork.record(System.nanoTime() - begin);
            }
        };
    }

    // Only called by the input Looper, after finishInputEvent. Keep normal logging quiet
    // after the first sample unless detailed logging is enabled or a new slow sample arrives.
    private long endings;
    private long lastReport;
    private long reportedSlow;

    String afterGesture(long now, boolean verbose) {
        if (++endings < 3 || (endings > 3 && now - lastReport < 60_000_000_000L)) return null;
        long slow = 0;
        for (Timing timing : timings) slow += timing.slow.get();
        if (endings > 3 && !verbose && slow == reportedSlow) return null;
        lastReport = now;
        reportedSlow = slow;
        StringBuilder out = new StringBuilder("GesturePerf cumulative n/avgUs/maxUs/slow");
        out.append(" movePending=").append(waiting.get()).append(" movePeak=").append(highWater.get());
        for (Timing timing : timings) timing.append(out);
        return out.toString();
    }
}
