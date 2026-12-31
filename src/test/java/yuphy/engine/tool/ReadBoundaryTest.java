// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.testing.Lab;

import java.nio.file.Files;
import java.nio.file.Path;

public final class ReadBoundaryTest {
    private ReadBoundaryTest() {}

    public static void run() {
        test(
                "Read: a damaged document reports a safe error and never enables editing",
                () -> {
                    try (Lab l = new Lab()) {
                        var tools = l.tools();
                        for (String name : java.util.List.of("broken.docx", "broken.pdf")) {
                            l.write(name, "private-document-marker");
                            var result = tools.run("Read", json("file_path", name));
                            check(result.error(), "damaged document was accepted");
                            has(result.content(), "Could not read the document");
                            hasNot(result.content(), "zip END");
                            hasNot(result.content(), "private-document-marker");
                            hasNot(result.content(), l.dir.toString());
                            check(tools.box().context().changes().seen().isEmpty(), "failed read");
                        }
                    }
                });
        test(
                "Read: a failed offset does not grant editing, a renamed source invalidates every"
                        + " continuation",
                () -> {
                    try (Lab l = new Lab()) {
                        var tools = l.tools();
                        Path f = l.write("source.txt", "first\nsecond");
                        check(
                                tools.run("Read", json("file_path", "source.txt", "offset", 4))
                                        .error(),
                                "invalid offset");
                        check(tools.box().context().changes().seen().isEmpty(), "read failed");
                        tools.run("Read", json("file_path", "source.txt", "limit", 1));
                        Files.move(f, f.resolveSibling("old.txt"));
                        l.write("source.txt", "first\nother");
                        for (var path : java.util.List.of("source.txt", "./source.txt")) {
                            check(
                                    tools.run("Read", json("file_path", path, "offset", 2)).error(),
                                    "stale offset");
                        }
                    }
                });
        test(
                "X1: enormous declared image dimensions fail before decode or serialization",
                () -> {
                    try (Lab l = new Lab()) {
                        l.more("", true, "", "");
                        Path file = l.base.resolve("huge.png");
                        javax.imageio.ImageIO.write(
                                new java.awt.image.BufferedImage(1, 1, 2), "png", file.toFile());
                        byte[] data = Files.readAllBytes(file);
                        var header = java.nio.ByteBuffer.wrap(data);
                        header.putInt(16, 100000);
                        header.putInt(20, 100000);
                        var checksum = new java.util.zip.CRC32();
                        checksum.update(data, 12, 17);
                        header.putInt(29, (int) checksum.getValue());
                        Files.write(file, data);
                        var result = l.tools().run("Read", json("file_path", "huge.png"));
                        check(result.error() && result.image() == null, "excessive dimensions");
                    }
                });
        test(
                "Read: cancellation precedes access",
                () -> {
                    try (Lab l = new Lab()) {
                        l.write("n.txt", "contents");
                        var tools = l.tools();
                        l.cancel.cancel();
                        try {
                            check(
                                    tools.run("Read", json("file_path", "n.txt")).error(),
                                    "ignored cancellation");
                        } catch (yuphy.engine.common.Cancel.Cancelled expected) {
                            // The enclosing answer handles Stop.
                        }
                    }
                });
        test(
                "Read: clipping preserves a supplementary character boundary",
                () -> {
                    try (Lab l = new Lab()) {
                        l.write("n.txt", "y".repeat(1999) + "🐝\n");
                        String value = l.tools().run("Read", json("file_path", "n.txt")).content();
                        check(
                                java.nio.charset.StandardCharsets.UTF_8
                                        .newEncoder()
                                        .canEncode(value),
                                "split surrogate");
                    }
                });
        test(
                "Read: a continuation never silently follows a replacement",
                () -> {
                    try (Lab l = new Lab()) {
                        String name = "Проект 1.txt";
                        Path f = l.write(name, "one\ntwo\n");
                        var tools = l.tools();
                        has(
                                tools.run("Read", json("file_path", name, "limit", 1)).content(),
                                "one");
                        var time = Files.getLastModifiedTime(f);
                        Files.writeString(f, "one\nnew\n");
                        Files.setLastModifiedTime(f, time);
                        var next = tools.run("Read", json("file_path", name, "offset", 2));
                        check(next.error(), "continued a different version");
                        hasNot(next.content(), "new");
                        has(tools.run("Read", json("file_path", name)).content(), "new");
                    }
                });
    }
}
