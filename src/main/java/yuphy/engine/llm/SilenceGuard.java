// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import yuphy.engine.common.Product;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Closes a stream that has been silent for too long, so that the one who reads it does not wait for
 * ever.
 */
final class SilenceGuard implements AutoCloseable {
    private final AtomicLong last = new AtomicLong(System.currentTimeMillis());
    private final Thread thread;

    SilenceGuard(InputStream in, long millis) {
        thread =
                new Thread(
                        () -> {
                            try {
                                while (System.currentTimeMillis() - last.get() <= millis)
                                    Thread.sleep(1000);
                                in.close();
                            } catch (InterruptedException | IOException ignored) {
                                // the answer has ended, or the stream is closed already
                            }
                        },
                        Product.ID + " stream guard");
        thread.setDaemon(true);
        thread.start();
    }

    void heard() {
        last.set(System.currentTimeMillis());
    }

    @Override
    public void close() {
        thread.interrupt();
    }
}
