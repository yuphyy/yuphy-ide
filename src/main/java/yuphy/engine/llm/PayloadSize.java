// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

/** Measure the wire encoding through the same serializer without retaining a second body. */
final class PayloadSize extends OutputStreamWriter {
    private static final class Counter extends OutputStream {
        long bytes;

        @Override
        public void write(int value) {
            bytes++;
        }

        @Override
        public void write(byte[] data, int offset, int length) {
            bytes += length;
        }
    }

    private final Counter count;
    private final char[] chunk = new char[8192];

    PayloadSize() {
        this(new Counter());
    }

    private PayloadSize(Counter count) {
        super(count, StandardCharsets.UTF_8);
        this.count = count;
    }

    @Override
    public void write(String value, int offset, int length) throws IOException {
        while (length > 0) {
            int size = Math.min(8192, length);
            value.getChars(offset, offset + size, chunk, 0);
            super.write(chunk, 0, size);
            length -= size;
            offset += size;
        }
    }

    long bytes() {
        try {
            close();
        } catch (IOException impossible) {
            throw new AssertionError(impossible);
        }
        return count.bytes;
    }
}
