// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.io.*;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** One bounded pass. Central directory declarations alone cannot limit deflate output. */
final class OfficeArchive extends ZipFile {
    private static final int MIB = 1024 * 1024;
    private static final int MAX_ENTRIES = 16384;
    private final BooleanSupplier current;
    private long remaining = 128L * MIB;

    OfficeArchive(Path file, BooleanSupplier current) throws IOException {
        super(file.toFile());
        this.current = current;
    }

    void validate() throws IOException {
        if (size() > MAX_ENTRIES) throw new IOException();
        var names = new HashSet<String>();
        var items = entries();
        while (items.hasMoreElements()) {
            check();
            var name = items.nextElement().getName();
            if (!names.add(name) || name.length() > 1024) throw new IOException();
        }
    }

    void check() throws IOException {
        if (!current.getAsBoolean()) throw new IOException();
    }

    private String worksheet;

    void streamSheet(String part) {
        worksheet = part;
    }

    @Override
    public InputStream getInputStream(ZipEntry entry) throws IOException {
        check();
        long size = entry.getSize();
        if (size < 0
                || size > (entry.getName().equals(worksheet) ? 96L : 32L) * MIB
                || size > remaining
                || entry.isDirectory()) throw new IOException();
        return new FilterInputStream(super.getInputStream(entry)) {
            final CRC32 checksum = new CRC32();
            long count;

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                check();
                int n = super.read(b, off, len);
                if (n < 0) {
                    if (count != size || entry.getCrc() != checksum.getValue())
                        throw new IOException();
                } else {
                    count += n;
                    remaining -= n;
                    if (count > size || remaining < 0) throw new IOException();
                    checksum.update(b, off, n);
                }
                return n;
            }

            @Override
            public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
            }
        };
    }
}
