package dev.codex.miuibackgesturehook.hooks.systemui;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Share one bridge per exact container only on the thread installing SystemUI hooks. */
public final class StartupDexPool<T extends AutoCloseable> {
    private final ThreadLocal<Session> current = new ThreadLocal<>();

    public Session begin() {
        Session session = new Session(current.get());
        current.set(session);
        return session;
    }

    public Lease<T> acquire(String path, Function<String, T> open) {
        Session session = current.get();
        // Hot-reload backfill and other calls outside cold install retain per-query ownership.
        if (session == null) return new Lease<>(Objects.requireNonNull(open.apply(path)), true);
        T bridge = session.bridges.get(path);
        if (bridge == null) {
            bridge = Objects.requireNonNull(open.apply(path));
            session.bridges.put(path, bridge);
        } else {
            session.hits++;
        }
        return new Lease<>(bridge, false);
    }

    public final class Session implements AutoCloseable {
        private final Session previous;
        private final Map<String, T> bridges = new HashMap<>();
        private int hits;

        private Session(Session previous) { this.previous = previous; }

        public int hits() { return hits; }
        public int opened() { return bridges.size(); }

        @Override public void close() throws Exception {
            if (current.get() != this) throw new IllegalStateException("Unbalanced SystemUI DEX session");
            if (previous == null) current.remove();
            else current.set(previous);
            Exception failure = null;
            for (T bridge : bridges.values()) {
                try {
                    bridge.close();
                } catch (Exception e) {
                    if (failure == null) failure = e;
                    else if (failure != e) failure.addSuppressed(e);
                }
            }
            bridges.clear();
            if (failure != null) throw failure;
        }
    }

    public static final class Lease<T extends AutoCloseable> implements AutoCloseable {
        private final T value;
        private final boolean owned;
        private Lease(T value, boolean owned) {
            this.value = value;
            this.owned = owned;
        }
        public T get() { return value; }
        @Override public void close() throws Exception {
            if (owned) value.close();
        }
    }
}
