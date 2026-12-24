// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.common;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Stops a running answer: remembers the request and wakes up whatever is blocked right now. */
public final class Cancel {
    /** Thrown inside the agent when the user pressed Stop. */
    public static final class Cancelled extends RuntimeException {
        public Cancelled() {
            super("cancelled", null, false, false);
        }
    }

    private boolean cancelled;
    private final Set<Runnable> hooks = new LinkedHashSet<>();

    public void cancel() {
        List<Runnable> run;
        synchronized (this) {
            if (cancelled) return;
            cancelled = true;
            run = new ArrayList<>(hooks);
            hooks.clear();
        }
        for (Runnable r : run) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
                // the others must still be called
            }
        }
    }

    public synchronized boolean isCancelled() {
        return cancelled;
    }

    public void check() {
        if (isCancelled()) throw new Cancelled();
    }

    /** Runs {@code hook} when the answer is stopped; at once if that has already happened. */
    public void onCancel(Runnable hook) {
        synchronized (this) {
            if (!cancelled) {
                hooks.add(hook);
                return;
            }
        }
        hook.run();
    }

    public synchronized void remove(Runnable hook) {
        hooks.remove(hook);
    }

    public void sleep(long millis) {
        long until = System.currentTimeMillis() + millis;
        while (true) {
            check();
            long left = until - System.currentTimeMillis();
            if (left <= 0) return;
            try {
                Thread.sleep(Math.min(left, 200));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Cancelled();
            }
        }
    }
}
