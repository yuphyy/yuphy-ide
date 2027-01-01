// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Allow for SSE frames and usage data. Bound lines before the decoder can accumulate them. */
final class BoundedReply extends FilterInputStream {
    private int remaining;

    BoundedReply(InputStream in, int content) {
        super(in);
        remaining = 65536 + content * 32;
    }

    @Override
    public int read() throws IOException {
        int value = super.read();
        if (value != -1 && --remaining < 0) throw new IOException("Response too large");
        return value;
    }

    @Override
    public int read(byte[] bytes, int start, int size) throws IOException {
        int count = super.read(bytes, start, Math.min(size, remaining + 1));
        if (count > 0 && (remaining -= count) < 0) throw new IOException("Response too large");
        return count;
    }
}
