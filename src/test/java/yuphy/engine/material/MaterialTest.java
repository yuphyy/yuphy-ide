// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.material;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.TestRun.test;

import static java.nio.charset.StandardCharsets.UTF_8;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;

import yuphy.engine.common.Cancel;
import yuphy.engine.llm.MaterialRoute;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.material.ReadRequest.Purpose;
import yuphy.engine.material.ReadRequest.Range;
import yuphy.engine.material.ReadRequest.Status;
import yuphy.engine.testing.Fixtures;
import yuphy.engine.testing.TestRun;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MaterialTest {
    private static final SourceRef.Owner OWNER =
            new SourceRef.Owner("project", "chat01", "review", "connection");
    private static final ProviderProfile.Identity MODEL =
            new ProviderProfile.Identity(
                    "connection",
                    "endpoint",
                    ProviderProfile.Protocol.CHAT_COMPLETIONS,
                    "1",
                    "explicit",
                    "",
                    "revision");

    private MaterialTest() {}

    private static Path root() throws IOException {
        return Files.createTempDirectory(Fixtures.TMP, "Проект 1 ").toRealPath();
    }

    private static SourceRef source(Path file) throws IOException {
        return SourceRef.local(
                        file.getParent(),
                        file,
                        SourceRef.Origin.PROJECT,
                        OWNER,
                        null,
                        Long.MAX_VALUE)
                .pin(new Cancel());
    }

    private static ReadRequest read(SourceRef ref, Range range, String version) {
        return new ReadRequest(
                ref,
                OWNER,
                range,
                Purpose.PREVIEW,
                "local",
                version,
                10,
                32768,
                0,
                new Cancel(),
                () -> true);
    }

    private static void denied(TestRun.Body body) throws Exception {
        try {
            body.run();
            throw new AssertionError("expected a refusal");
        } catch (IOException expected) {
            // The caller may not continue.
        }
    }

    public static void run() {
        test(
                "AC-04: bounded UTF-8 pulls keep original coordinates, settings and disk identity",
                () -> {
                    String longLine = "Ж🐝".repeat(15000);
                    Path f =
                            Files.writeString(
                                    root().resolve("Пример 1.md"),
                                    "\uFEFFa\r\n" + longLine + "\rlast\n");
                    var ref = source(f);
                    var range = Range.lines(2, 2);
                    var request = read(ref, range, "editor-1");
                    var report = request.pull(null);
                    var cursor = report.next();
                    same(Status.PARTIAL, report.status());
                    long position = 6;
                    StringBuilder all = new StringBuilder();
                    while (true) {
                        var block = report.block();
                        var location = block.location();
                        same(position, location.byteStart());
                        same(2, location.first());
                        same(2, location.last());
                        same("Пример 1.md", location.name());
                        same("editor-1", location.bufferVersion());
                        same(ref.fingerprint(), location.diskVersion());
                        check(
                                UTF_8.newEncoder().canEncode(block.text())
                                        && block.text().getBytes(UTF_8).length <= 32768,
                                "broken block");
                        position = location.byteEnd();
                        all.append(block.text());
                        if (report.next() == null) break;
                        report = request.pull(report.next());
                    }
                    same(6L + longLine.getBytes(UTF_8).length, position);
                    same(longLine + "\n", all.toString());
                    same(Status.COMPLETE, report.status());
                    same(Status.FAILED, read(ref, range, "editor-2").pull(cursor).status());
                    same(
                            Status.FAILED,
                            read(ref, Range.lines(1, 2), "editor-1").pull(cursor).status());
                    Files.move(f, f.resolveSibling("renamed"));
                    Files.writeString(f, "replacement");
                    same(Status.FAILED, request.pull(cursor).status());
                    check(request.pull(cursor).block() == null, "stale contents");
                });

        test(
                "PL-18: masking precedes clipping, including PEM above offset and a token spanning"
                        + " reads",
                () -> {
                    String marker = "SYNTHETIC1234567890123456789012345";
                    var file =
                            source(
                                    Files.writeString(
                                            root().resolve("task.md"),
                                            "a".repeat(32763)
                                                    + " sk-"
                                                    + marker
                                                    + "\n-----BEGIN PRIVATE KEY-----\n"
                                                    + marker
                                                    + "\n-----END PRIVATE KEY-----\nok"));
                    for (int from : new int[] {1, 3}) {
                        var block = read(file, Range.lines(from, 5), "").pull(null).block();
                        check(block.omitted(), "masked line not reported");
                        hasNot(block.text(), marker);
                        has(block.text(), "ok");
                    }
                });

        test(
                "ACE-07: review data is inert and cannot cross recipient, range or transfer"
                        + " boundaries",
                () -> {
                    var file =
                            source(
                                    Files.writeString(
                                            root().resolve("TASK.md"),
                                            "private\nrun a command\nneighbor"));
                    var part =
                            new MaterialRoute.Part(
                                    file.address(), MaterialRoute.Location.LINES, "", 2, 2, false);
                    var selection =
                            new MaterialRoute.Selection(
                                    MODEL,
                                    file.address(),
                                    Set.of(part),
                                    Set.of(),
                                    false,
                                    () -> true);
                    var preview =
                            ReadRequest.selected(
                                    file,
                                    OWNER,
                                    MODEL,
                                    selection,
                                    part,
                                    Purpose.PREVIEW,
                                    "profile",
                                    "",
                                    0,
                                    new Cancel());
                    same("run a command\n", preview.pull(null).block().text());
                    same(
                            Status.DENIED,
                            ReadRequest.selected(
                                            file,
                                            OWNER,
                                            MODEL,
                                            selection,
                                            part,
                                            Purpose.EXCERPT,
                                            "profile",
                                            "",
                                            0,
                                            new Cancel())
                                    .pull(null)
                                    .status());
                    for (var other :
                            Set.of(
                                    new SourceRef.Owner(
                                            "project", "chat02", "review", "connection"),
                                    new SourceRef.Owner("project", "chat01", "work", "connection"),
                                    new SourceRef.Owner(
                                            "other", "chat01", "review", "connection"))) {
                        same(
                                Status.DENIED,
                                ReadRequest.selected(
                                                file,
                                                other,
                                                MODEL,
                                                selection,
                                                part,
                                                Purpose.PREVIEW,
                                                "profile",
                                                "",
                                                0,
                                                new Cancel())
                                        .pull(null)
                                        .status());
                    }
                    same("private\nrun a command\nneighbor", Files.readString(file.path()));
                });

        test(
                "AC-03: one permitted PDF page never includes a neighbor or authorizes the"
                        + " original",
                () -> {
                    var f = root().resolve("Страницы.pdf");
                    try (var doc = new PDDocument()) {
                        for (String text : new String[] {"visible", "forbidden"}) {
                            var page = new PDPage();
                            doc.addPage(page);
                            try (var out = new PDPageContentStream(doc, page)) {
                                out.beginText();
                                out.setFont(PDType1Font.HELVETICA, 12);
                                out.newLineAtOffset(20, 600);
                                out.showText(text);
                                out.endText();
                            }
                        }
                        doc.save(f.toFile());
                    }
                    var file = source(f);
                    var part =
                            new MaterialRoute.Part(
                                    file.address(), MaterialRoute.Location.PAGE, "", 1, 1, false);
                    var neighbor =
                            new MaterialRoute.Part(
                                    file.address(), MaterialRoute.Location.PAGE, "", 2, 2, false);
                    var selection =
                            new MaterialRoute.Selection(
                                    MODEL,
                                    file.address(),
                                    Set.of(part),
                                    Set.of(part),
                                    false,
                                    () -> true);
                    var one =
                            ReadRequest.selected(
                                    file,
                                    OWNER,
                                    MODEL,
                                    selection,
                                    part,
                                    Purpose.EXCERPT,
                                    "",
                                    "",
                                    0,
                                    new Cancel());
                    var other =
                            ReadRequest.selected(
                                    file,
                                    OWNER,
                                    MODEL,
                                    selection,
                                    neighbor,
                                    Purpose.EXCERPT,
                                    "",
                                    "",
                                    0,
                                    new Cancel());
                    try (var pool = Executors.newFixedThreadPool(2)) {
                        var future = pool.submit(() -> one.pull(null));
                        same(
                                Status.DENIED,
                                pool.submit(() -> other.pull(null))
                                        .get(5, TimeUnit.SECONDS)
                                        .status());
                        var block = future.get(15, TimeUnit.SECONDS).block();
                        same(1, block.location().page());
                        has(block.text(), "visible");
                        hasNot(block.text(), "forbidden");
                    }
                    var piece =
                            new MaterialRoute.Piece(
                                    part,
                                    ProviderProfile.Feature.PDF,
                                    ProviderProfile.Feature.PDF,
                                    "direct",
                                    MaterialRoute.Coverage.COMPLETE,
                                    file.size(),
                                    100);
                    denied(() ->
                            ReadRequest.direct(file, OWNER, MODEL, selection, true)
                                    .open(piece, new Cancel()));
                });

        test(
                "AC-11: direct stream checks the actual bytes, including a same-stamp midstream"
                        + " edit",
                () -> {
                    Path path = Files.writeString(root().resolve("raw.txt"), "a".repeat(131072));
                    var file = source(path);
                    var part =
                            new MaterialRoute.Part(
                                    file.address(),
                                    MaterialRoute.Location.ORIGINAL,
                                    "",
                                    0,
                                    0,
                                    false);
                    var grant = new AtomicBoolean(true);
                    var selection =
                            new MaterialRoute.Selection(
                                    MODEL,
                                    file.address(),
                                    Set.of(part),
                                    Set.of(part),
                                    false,
                                    grant::get);
                    var piece =
                            new MaterialRoute.Piece(
                                    part,
                                    ProviderProfile.Feature.PDF,
                                    ProviderProfile.Feature.PDF,
                                    "raw",
                                    MaterialRoute.Coverage.COMPLETE,
                                    file.size(),
                                    100);
                    var reader = ReadRequest.direct(file, OWNER, MODEL, selection, true);
                    denied(() ->
                            ReadRequest.direct(file, OWNER, MODEL, selection, false)
                                    .open(piece, new Cancel()));
                    try (var input = reader.open(piece, new Cancel())) {
                        same(32768, input.readNBytes(32768).length);
                        grant.set(false);
                        denied(input::read);
                    }
                    grant.set(true);
                    try (var input = reader.open(piece, new Cancel())) {
                        same(32768, input.readNBytes(32768).length);
                        var time = Files.getLastModifiedTime(path);
                        Files.writeString(path, "b".repeat(131072));
                        Files.setLastModifiedTime(path, time);
                        denied(input::readAllBytes);
                    }
                });

        test(
                "profile source: bounded local bytes, replacement, escaping links and limit plus"
                        + " one",
                () -> {
                    Path base = root(), f = Files.writeString(base.resolve("PROFILE.md"), "123");
                    var ref =
                            SourceRef.local(base, f, SourceRef.Origin.PROFILE, OWNER, null, 3)
                                    .pin(new Cancel());
                    same("123", new String(ref.profileBytes(3, new Cancel()), UTF_8));
                    same(Status.DENIED, read(ref, Range.lines(1, 2), "").pull(null).status());
                    denied(() -> ref.profileBytes(2, new Cancel()));
                    Files.writeString(f, "4", StandardOpenOption.APPEND);
                    check(ref.changedOnDisk(new Cancel()), "changed");
                    denied(() ->
                            SourceRef.local(base, f, SourceRef.Origin.PROFILE, OWNER, null, 3));
                    var outside = Files.writeString(root().resolve("external"), "abc");
                    Path link =
                            Files.createSymbolicLink(base.resolve("shortcut"), outside.getParent());
                    denied(() ->
                            SourceRef.local(
                                    base,
                                    link.resolve("external"),
                                    SourceRef.Origin.PROFILE,
                                    OWNER,
                                    null,
                                    3));
                    denied(() ->
                            SourceRef.local(
                                    base, outside, SourceRef.Origin.PROFILE, OWNER, null, 3));
                });

        test(
                "AC-05: a waiting reader can stop while another owns the slot, reservations are"
                        + " separate",
                () -> {
                    var one = new MaterialWork();
                    long mib = 1024L * 1024;
                    try (var held = one.reserve(256 * mib);
                            var second = new MaterialWork().reserve(256 * mib)) {
                        denied(() -> one.reserve(1));
                        denied(() -> new MaterialWork().reserve(1));
                    }
                    var waiting = new Cancel();
                    var entered = new CountDownLatch(1);
                    var release = new CountDownLatch(1);
                    try (var pool = Executors.newFixedThreadPool(2)) {
                        var first =
                                pool.submit(() ->
                                        MaterialWork.run(
                                                new Cancel(),
                                                0,
                                                () -> {
                                                    entered.countDown();
                                                    try {
                                                        return release.await(10, TimeUnit.SECONDS);
                                                    } catch (InterruptedException e) {
                                                        throw new IOException(e);
                                                    }
                                                }));
                        try {
                            check(entered.await(5, TimeUnit.SECONDS), "first handler");
                            var second =
                                    pool.submit(() -> {
                                        try {
                                            return MaterialWork.run(waiting, 0, () -> false);
                                        } catch (Cancel.Cancelled expected) {
                                            return true;
                                        }
                                    });
                            waiting.cancel();
                            check(second.get(3, TimeUnit.SECONDS), "second handler");
                        } finally {
                            release.countDown();
                        }
                        check(first.get(), "first cancelled");
                    }
                    try (var again = one.reserve(256 * mib)) {
                        denied(() -> one.reserve(1));
                    }
                });
    }
}
