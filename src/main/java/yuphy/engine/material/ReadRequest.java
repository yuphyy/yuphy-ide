// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.material;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.document.Documents;
import yuphy.engine.llm.MaterialRoute;
import yuphy.engine.llm.ProviderProfile;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Host-created request for one pull. The cursor is local evidence, never an access grant. */
public record ReadRequest(
        SourceRef source,
        SourceRef.Owner caller,
        Range range,
        Purpose purpose,
        String settings,
        String bufferVersion,
        int limit,
        int output,
        long deadline,
        Cancel cancel,
        BooleanSupplier permitted) {
    public enum Purpose {
        PREVIEW,
        EXCERPT,
        TOOL
    }

    public enum Status {
        COMPLETE,
        PARTIAL,
        UNAVAILABLE,
        DENIED,
        CANCELLED,
        FAILED
    }

    public record Range(int from, int to, int page) {
        public Range {
            if (from < 1 || to < from || page < 0) throw new IllegalArgumentException();
        }

        public static Range lines(int from, int to) {
            return new Range(from, to, 0);
        }
    }

    public record Location(
            String name,
            SourceRef.Origin origin,
            String role,
            String diskVersion,
            String bufferVersion,
            long byteStart,
            long byteEnd,
            int first,
            int last,
            int page) {}

    public record Block(Location location, String text, String method, boolean omitted) {}

    public record Cursor(
            SourceRef source,
            Range range,
            Purpose purpose,
            String settings,
            String bufferVersion,
            int limit,
            int output,
            String digest,
            int line,
            int skip) {}

    /** Delivery is separate. A local extraction is never evidence of transmission. */
    public record Report(
            Status status,
            Block block,
            int total,
            Cursor next,
            boolean unknownCoverage,
            String reason) {}

    public ReadRequest {
        Objects.requireNonNull(settings);
        Objects.requireNonNull(bufferVersion);
        Objects.requireNonNull(purpose);
        Objects.requireNonNull(range);
        if (output < 16 || limit < 1) throw new IllegalArgumentException();
    }

    /** Use YI-50's exact source and recipient. A page grant cannot become a file grant. */
    public static ReadRequest selected(
            SourceRef source,
            SourceRef.Owner caller,
            ProviderProfile.Identity recipient,
            MaterialRoute.Selection selection,
            MaterialRoute.Part part,
            Purpose purpose,
            String settings,
            String bufferVersion,
            long deadline,
            Cancel cancel)
            throws IOException {
        if (!selection.recipient().equals(recipient)
                || !caller.recipient().equals(recipient.connection())
                || !source.address().equals(part.source())
                || part.start() < 1
                || part.end() > Integer.MAX_VALUE
                || purpose == Purpose.TOOL) throw SourceRef.denied();
        Range range =
                switch (part.location()) {
                    case LINES -> Range.lines((int) part.start(), (int) part.end());
                    case PAGE -> {
                        if (part.start() != part.end()
                                || !Documents.extension(source.name()).equals("pdf"))
                            throw SourceRef.denied();
                        yield new Range(1, Integer.MAX_VALUE, (int) part.start());
                    }
                    default -> throw SourceRef.denied();
                };
        return new ReadRequest(
                source,
                caller,
                range,
                purpose,
                settings,
                bufferVersion,
                Integer.MAX_VALUE,
                32768,
                deadline,
                cancel,
                () ->
                        selection.source().equals(part.source())
                                && selection.current().getAsBoolean()
                                && selection.readable().contains(part)
                                && !part.hidden()
                                && (purpose == Purpose.PREVIEW || selection.permits(part)));
    }

    /** The original is a local stream, never a page or a redacted representation. */
    public static MaterialRoute.Reader direct(
            SourceRef source,
            SourceRef.Owner caller,
            ProviderProfile.Identity recipient,
            MaterialRoute.Selection selection,
            boolean wholeContainerAllowed) {
        return direct(source, caller, recipient, selection, wholeContainerAllowed, pages -> {});
    }

    public static MaterialRoute.Reader direct(
            SourceRef source,
            SourceRef.Owner caller,
            ProviderProfile.Identity recipient,
            MaterialRoute.Selection selection,
            boolean wholeContainerAllowed,
            java.util.function.IntConsumer pageCount) {
        return (piece, cancel) -> {
            var part = piece.part();
            BooleanSupplier current =
                    () ->
                            wholeContainerAllowed
                                    && source.owner().equals(caller)
                                    && source.origin() != SourceRef.Origin.PROFILE
                                    && recipient.equals(selection.recipient())
                                    && caller.recipient().equals(recipient.connection())
                                    && part.location() == MaterialRoute.Location.ORIGINAL
                                    && part.start() == 0
                                    && part.end() == 0
                                    && source.address().equals(part.source())
                                    && piece.bytes() == source.size()
                                    && selection.permits(part);
            if (!current.getAsBoolean()) throw SourceRef.denied();
            checkOriginal(
                    source,
                    cancel,
                    current,
                    piece.input() == ProviderProfile.Feature.TEXT,
                    pageCount);
            return source.open(cancel, current);
        };
    }

    /** No unmasked first block is released while later text might still require redaction. */
    public static void checkOriginal(
            SourceRef source, Cancel cancel, BooleanSupplier current, boolean text)
            throws IOException {
        checkOriginal(source, cancel, current, text, pages -> {});
    }

    private static void checkOriginal(
            SourceRef source,
            Cancel cancel,
            BooleanSupplier current,
            boolean text,
            java.util.function.IntConsumer pageCount)
            throws IOException {
        if (source.fingerprint().isEmpty()
                || !current.getAsBoolean()
                || source.origin() == SourceRef.Origin.PROFILE) throw SourceRef.denied();
        MaterialWork.run(
                cancel,
                0,
                () -> {
                    var request =
                            new ReadRequest(
                                    source,
                                    source.owner(),
                                    Range.lines(1, Integer.MAX_VALUE),
                                    Purpose.PREVIEW,
                                    "original",
                                    "",
                                    Integer.MAX_VALUE,
                                    32768,
                                    0,
                                    cancel,
                                    current);
                    request.check();
                    ContentRows.checkOriginal(request, text, pageCount);
                    request.check();
                    source.verify();
                    return true;
                });
    }

    void check() throws IOException {
        MaterialWork.check(cancel, deadline);
        if (source.origin() == SourceRef.Origin.PROFILE
                || !source.owner().equals(caller)
                || !permitted.getAsBoolean()) throw SourceRef.denied();
    }

    /**
     * Skip decoding small source files which cannot contain the exact ASCII identifier. A hit is
     * always read again through the normal version and privacy checks.
     */
    public Report codeMatches(MaterialWork.Batch batch, String symbol) throws IOException {
        batch.checkOwner();
        check();
        if (purpose != Purpose.PREVIEW
                || source.origin() != SourceRef.Origin.PROJECT
                || Documents.canRead(source.name())) throw SourceRef.denied();
        if (source.size() <= batch.probe.length
                && !symbol.isEmpty()
                && symbol.length() <= 120
                && symbol.chars().allMatch(c -> c < 128)) {
            try (var input = source.open(cancel, permitted)) {
                int length = input.readNBytes(batch.probe, 0, (int) source.size());
                if (length != source.size()) throw SourceRef.changed();
                source.verify();
                int i = 0;
                outer:
                for (; i <= length - symbol.length(); i++) {
                    for (int j = 0; j < symbol.length(); j++) {
                        if (batch.probe[i + j] != symbol.charAt(j)) continue outer;
                    }
                    break;
                }
                if (i > length - symbol.length()) return null;
            } finally {
                java.util.Arrays.fill(batch.probe, 0, (int) source.size(), (byte) 0);
            }
        }
        return codePreview(null, batch);
    }

    /** Share a single admission slot for a bounded batch of local code previews. */
    public Report codePreview(Cursor cursor, MaterialWork.Batch batch) throws IOException {
        batch.checkOwner();
        if (purpose != Purpose.PREVIEW
                || source.origin() != SourceRef.Origin.PROJECT
                || Documents.canRead(source.name())) throw SourceRef.denied();
        return checked(cursor, false);
    }

    public Report pull(Cursor cursor) {
        return checked(cursor, true);
    }

    private Report checked(Cursor cursor, boolean admit) {
        try {
            check();
            if (cursor != null
                    && (cursor.source != source
                            || !cursor.range.equals(range)
                            || cursor.purpose != purpose
                            || !cursor.settings.equals(settings)
                            || !cursor.bufferVersion.equals(bufferVersion)
                            || limit != cursor.limit
                            || output != cursor.output
                            || cursor.line < range.from
                            || cursor.line > range.to
                            || cursor.skip < 0)) throw SourceRef.changed();
            source.verify();
            if (admit && (Documents.canRead(source.name()) || source.size() > 1024 * 1024))
                return MaterialWork.run(cancel, deadline, () -> collect(cursor));
            return collect(cursor);
        } catch (Cancel.Cancelled e) {
            return failed(Status.CANCELLED, Lang.t("Reading stopped.", "Чтение остановлено."));
        } catch (AccessDeniedException e) {
            return failed(Status.DENIED, SourceRef.denied().getMessage());
        } catch (java.nio.file.NoSuchFileException e) {
            return failed(Status.UNAVAILABLE, SourceRef.changed().getMessage());
        } catch (IOException | RuntimeException e) {
            if (cancel.isCancelled())
                return failed(Status.CANCELLED, Lang.t("Reading stopped.", "Чтение остановлено."));
            return failed(
                    Status.FAILED,
                    e instanceof java.nio.file.FileSystemException || e instanceof RuntimeException
                            ? Lang.t("Cannot read this file.", "Не удалось прочитать файл.")
                            : e.getMessage());
        }
    }

    private static Report failed(Status status, String message) {
        return new Report(status, null, 0, null, true, message);
    }

    private Report collect(Cursor cursor) throws IOException {
        check();
        ContentRows rows = new ContentRows(this, cursor);
        String digest;
        String name = source.name();
        if (Documents.canRead(name)) {
            digest = source.digest(cancel);
            try {
                rows.document();
            } catch (AccessDeniedException | java.nio.file.NoSuchFileException e) {
                throw e;
            } catch (IOException | RuntimeException malformed) {
                // Preserve cancellation, permission and version failures. Parser errors can
                // include private paths, XML fragments or raw archive details.
                check();
                source.verify();
                String reason =
                        Lang.both(
                                "Could not read the document. Check its format and protection.",
                                "Не удалось прочитать документ. Проверьте формат и защиту файла.");
                return failed(
                        Status.FAILED,
                        purpose == Purpose.TOOL ? Lang.english(reason) : Lang.pick(reason));
            }
            if (!source.digest(cancel).equals(digest)) throw SourceRef.changed();
        } else {
            if (range.page != 0) throw SourceRef.denied();
            try {
                digest = rows.text(java.nio.charset.StandardCharsets.UTF_8);
            } catch (java.nio.charset.CharacterCodingException badUtf8) {
                rows = new ContentRows(this, cursor);
                digest = rows.text(java.nio.charset.Charset.forName("windows-1251"));
            }
        }
        source.verify();
        check();
        if (cursor != null && !cursor.digest.equals(digest)
                || !source.fingerprint().isEmpty() && !source.fingerprint().equals(digest))
            throw SourceRef.changed();
        return rows.report(digest);
    }
}
