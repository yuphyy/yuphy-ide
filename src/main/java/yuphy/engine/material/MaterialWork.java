// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.material;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;

import java.io.IOException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** The admission queue holds callers, never decoded blocks. A pull returns before the next pull. */
public final class MaterialWork {
    private static final Semaphore HEAVY = new Semaphore(1, true);
    private static final long MIB = 1024 * 1024;
    private static long total;
    private long held;

    @FunctionalInterface
    public interface Job<T> {
        T run() throws IOException;
    }

    public static final class Batch {
        private final Thread owner = Thread.currentThread();
        private boolean open = true;
        final byte[] probe = new byte[32768];

        private Batch() {}

        void checkOwner() throws IOException {
            if (!open || owner != Thread.currentThread()) throw SourceRef.denied();
        }
    }

    public static <T> T batch(
            Cancel cancel, long deadline, java.util.function.Function<Batch, T> job)
            throws IOException {
        return run(
                cancel,
                deadline,
                () -> {
                    var token = new Batch();
                    try {
                        return job.apply(token);
                    } finally {
                        token.open = false;
                    }
                });
    }

    public static <T> T run(Cancel cancel, long deadline, Job<T> job) throws IOException {
        try {
            do {
                check(cancel, deadline);
            } while (!HEAVY.tryAcquire(50, TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Cancel.Cancelled();
        }
        try {
            check(cancel, deadline);
            var runtime = Runtime.getRuntime();
            if (runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory() < 8 * MIB)
                throw new IOException(
                        Lang.t(
                                "Low memory. Try a smaller selection.",
                                "Мало памяти. Выберите меньший фрагмент."));
            T result = job.run();
            check(cancel, deadline);
            return result;
        } finally {
            HEAVY.release();
        }
    }

    static void check(Cancel cancel, long deadline) throws IOException {
        cancel.check();
        if (deadline != 0 && System.nanoTime() - deadline >= 0)
            throw new IOException(Lang.t("The read timed out.", "Время чтения истекло."));
    }

    /** A reservation lives as long as its temporary bytes, independently of a decoder slot. */
    public Reservation reserve(long bytes) throws IOException {
        synchronized (HEAVY) {
            if (bytes < 0 || bytes > 256 * MIB - held || bytes > 512 * MIB - total)
                throw new IOException(
                        Lang.t(
                                "Temporary storage limit reached.",
                                "Недостаточно места для временных файлов."));
            held += bytes;
            total += bytes;
            return new Reservation(bytes);
        }
    }

    public final class Reservation implements AutoCloseable {
        private long bytes;

        private Reservation(long bytes) {
            this.bytes = bytes;
        }

        @Override
        public void close() {
            synchronized (HEAVY) {
                total -= bytes;
                held -= bytes;
                bytes = 0;
            }
        }
    }
}
