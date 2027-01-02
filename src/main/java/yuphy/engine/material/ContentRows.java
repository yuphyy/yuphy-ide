// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.material;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.document.Documents;
import yuphy.engine.document.pdf.PdfDocuments;
import yuphy.engine.document.pdf.PdfPass;
import yuphy.engine.material.ReadRequest.Block;
import yuphy.engine.material.ReadRequest.Cursor;
import yuphy.engine.material.ReadRequest.Location;
import yuphy.engine.material.ReadRequest.Purpose;
import yuphy.engine.material.ReadRequest.Report;
import yuphy.engine.material.ReadRequest.Status;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;

/** A pull never queues the next block. Only masked, complete logical lines may be sliced. */
final class ContentRows {
    private static final int BLOCK = 32 * 1024;
    private static final int MAX_LINE = 2000;
    private static final int MAX_ROW = 128 * 1024;
    private final ReadRequest request;
    private final SourceRef source;
    private final Secrecy.Masker mask = new Secrecy.Masker();
    private final int first, skip;
    private final StringBuilder text = new StringBuilder();
    private int bytes, total, last, next, continued;
    private long start = -1, end = -1;
    private boolean omitted, unknown;
    private String method;
    private int blanks;
    private boolean checkOnly;

    ContentRows(ReadRequest request, Cursor cursor) {
        this.request = request;
        source = request.source();
        first = cursor == null ? request.range().from() : cursor.line();
        skip = cursor == null ? 0 : cursor.skip();
    }

    static void checkOriginal(
            ReadRequest request, boolean text, java.util.function.IntConsumer pageCount)
            throws IOException {
        if (Documents.extension(request.source().name()).equals("pdf")) {
            if (text) throw SourceRef.denied();
            pageCount.accept(PdfRead.checkOriginal(request));
            return;
        }
        if (!text) {
            // This is a text-secret check only. Binary containers require their own whole-file
            // decision.
            try (var input = request.source().open(request.cancel(), request.permitted())) {
                byte[] prefix = input.readNBytes(8192);
                if (yuphy.engine.file.TextFile.binary(prefix)) {
                    request.source().pin(request.cancel());
                    return;
                }
            }
        }
        ContentRows rows = new ContentRows(request, null);
        rows.checkOnly = true;
        try {
            rows.text(java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.nio.charset.CharacterCodingException other) {
            rows = new ContentRows(request, null);
            rows.checkOnly = true;
            rows.text(Charset.forName("windows-1251"));
        }
    }

    String text(Charset charset) throws IOException {
        var decoder = charset.newDecoder();
        method = charset.name();
        var digest = SourceRef.sha();
        // Thousands of small candidates need only their actual length. Keep one byte for EOF.
        long size = Math.max(1, source.size());
        byte[] buffer = new byte[(int) Math.min(BLOCK, size)];
        byte[] row = new byte[(int) Math.min(MAX_ROW, size)];
        long position = 0;
        int length = 0;
        boolean cr = false;
        try (var in = source.open(request.cancel(), request.permitted())) {
            for (int n; (n = in.read(buffer)) != -1; ) {
                request.check();
                digest.update(buffer, 0, n);
                for (int i = 0; i < n; i++, position++) {
                    byte b = buffer[i];
                    if (b == 0) throw new IOException("This is a binary file.");
                    if (b == '\n' && cr) {
                        cr = false;
                        continue;
                    }
                    cr = b == '\r';
                    if (cr || b == '\n') {
                        accept(row, length, position, decoder);
                        length = 0;
                    } else {
                        if (length < row.length) row[length] = b;
                        length++;
                    }
                }
            }
            if (length != 0) accept(row, length, position, decoder);
        }
        return SourceRef.hex(digest.digest());
    }

    private void accept(byte[] row, int length, long position, CharsetDecoder decoder)
            throws IOException {
        if (next != 0 || total >= request.range().to()) {
            total++;
            return;
        }
        int bom =
                position == length && length >= 3 && row[0] == -17 && row[1] == -69 && row[2] == -65
                        ? 3
                        : 0;
        if (bom != 0 && length == bom && position == source.size()) return;
        if (length > row.length) {
            // An unseen suffix could open a private key. Fail closed even when reading a later
            // line.
            mask.hideRemainder();
            omitted = true;
            emit("", position - length + bom, position, decoder.charset());
            return;
        }
        // Only PEM boundaries affect later lines. Do not allocate strings for skipped rows.
        if (total + 1 < first && !mayChangeMask(row, length)) {
            total++;
            return;
        }
        String value = decoder.decode(ByteBuffer.wrap(row, bom, length - bom)).toString();
        emit(value, position - length + bom, position, decoder.charset());
    }

    private static boolean mayChangeMask(byte[] line, int size) {
        int dashes = 0;
        for (int i = 0; i < size; i++) {
            dashes = line[i] == '-' ? dashes + 1 : 0;
            if (dashes == 5) return true;
        }
        return false;
    }

    void document() throws IOException {
        method = Documents.extension(source.name());
        if (method.equals("pdf")) {
            try (var reservation = new MaterialWork().reserve(PdfPass.SCRATCH)) {
                unknown =
                        !PdfDocuments.read(
                                source.target(),
                                request.range().page(),
                                request.cancel(),
                                this::section);
            }
        } else {
            if (request.range().page() != 0) throw SourceRef.denied();
            String value = Documents.text(source.target(), source.name());
            unknown = value.endsWith("[... text cut: the file is too long ...]");
            section(value);
        }
    }

    private boolean section(String value) throws IOException {
        request.check();
        int begin = 0;
        while (begin < value.length()) {
            int stop = value.indexOf('\n', begin);
            if (stop == -1) stop = value.length();
            if (stop == begin) blanks++;
            else {
                while (blanks > 0) {
                    emit("", -1, -1, null);
                    blanks--;
                }
                String row = value.substring(begin, stop);
                // Only the first line from the PDF page sink can be a page boundary.
                if (begin != 0
                        && method.equals("pdf")
                        && request.purpose() == Purpose.EXCERPT
                        && (row.matches("=== Page [0-9]+ ===")
                                || row.equals("=== Form fields ==="))) row = "> " + row;
                emit(row, -1, -1, null);
            }
            begin = stop + 1;
            if (next != 0 || total >= request.range().to()) return false;
        }
        return true;
    }

    private void emit(String value, long from, long to, Charset charset) throws IOException {
        total++;
        if (next != 0 || total > request.range().to()) return;
        String safe = mask.mask(value);
        if (checkOnly) {
            if (!safe.equals(value) || omitted)
                throw new IOException(
                        Lang.t(
                                "Part of this file must be hidden. Share a redacted excerpt.",
                                "Часть файла нужно скрыть. Приложите обезличенный фрагмент."));
            return;
        }
        if (total < first) return;
        if (total - first >= request.limit() || text.length() >= request.output()) {
            next = total;
            return;
        }
        boolean masked = !safe.equals(value);
        omitted |= masked;
        int offset = total == first ? skip : 0;
        if (offset > safe.length()) throw SourceRef.changed();
        boolean tool = request.purpose() == Purpose.TOOL;
        if (tool && safe.length() > MAX_LINE) {
            safe = safe.substring(0, boundary(safe, MAX_LINE)) + "… (line cut)";
            omitted = true;
        }
        int capacity = BLOCK - bytes;
        String number = Integer.toString(total);
        String prefix = tool ? " ".repeat(Math.max(0, 6 - number.length())) + number + "\t" : "";
        int count = utf8(safe, offset, safe.length()) + prefix.length() + 1;
        if (count > capacity && !text.isEmpty()) {
            next = total;
            return;
        }
        int until = safe.length();
        if (count > capacity) {
            until = offset;
            int free = capacity - 1;
            while (until < safe.length()) {
                int point = safe.codePointAt(until);
                free -= pointBytes(point);
                if (free < 0) break;
                until += Character.charCount(point);
            }
            next = total;
            continued = until;
        }
        if (last == 0) {
            start = from;
            if (offset != 0 && from >= 0 && !masked)
                start += safe.substring(0, offset).getBytes(charset).length;
        }
        last = total;
        end = to;
        if (until != safe.length() && from >= 0 && !masked)
            end = from + safe.substring(0, until).getBytes(charset).length;
        text.append(prefix).append(safe, offset, until);
        if (continued == 0) text.append('\n');
        bytes += count;
    }

    static int blockEnd(String text, int start) {
        int end = start, left = BLOCK;
        while (end < text.length()) {
            int point = text.codePointAt(end);
            left -= pointBytes(point);
            if (left < 0) break;
            end += Character.charCount(point);
        }
        return end;
    }

    private static int boundary(String text, int end) {
        return Character.isHighSurrogate(text.charAt(end - 1)) ? end - 1 : end;
    }

    private static int utf8(String value, int start, int end) {
        int bytes = 0;
        for (int i = start; i < end; ) {
            int point = value.codePointAt(i);
            bytes += pointBytes(point);
            i += Character.charCount(point);
        }
        return bytes;
    }

    private static int pointBytes(int point) {
        return point < 128 ? 1 : point < 2048 ? 2 : point < 65536 ? 3 : 4;
    }

    Report report(String digest) {
        var location =
                new Location(
                        source.name(),
                        source.origin(),
                        source.owner().role(),
                        digest,
                        request.bufferVersion(),
                        start,
                        end,
                        last == 0 ? 0 : first,
                        last,
                        request.range().page());
        var block = new Block(location, text.toString(), method, omitted);
        Cursor cursor =
                next == 0
                        ? null
                        : new Cursor(
                                source,
                                request.range(),
                                request.purpose(),
                                request.settings(),
                                request.bufferVersion(),
                                request.limit(),
                                request.output(),
                                digest,
                                next,
                                continued);
        if (last == 0 && (first > 1 || total > 0))
            return new Report(
                    Status.UNAVAILABLE,
                    null,
                    total,
                    null,
                    unknown,
                    Lang.t("Line outside the file.", "Строка за пределами файла."));
        boolean partial = cursor != null || omitted || unknown;
        return new Report(
                partial ? Status.PARTIAL : Status.COMPLETE,
                block,
                total,
                cursor,
                unknown,
                omitted
                        ? Lang.t(
                                "Some content is hidden or clipped.",
                                "Часть данных скрыта или обрезана.")
                        : "");
    }
}
