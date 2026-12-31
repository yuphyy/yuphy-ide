// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Product;
import yuphy.engine.material.ChatCopy;
import yuphy.engine.material.MaterialWork;
import yuphy.engine.material.SourceRef;
import yuphy.engine.testing.Lab;
import yuphy.engine.testing.TestRun;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public final class AttachmentSafetyTest {
    private AttachmentSafetyTest() {}

    private static void refuses(TestRun.Body call) throws Exception {
        try {
            call.run();
            throw new AssertionError("accepted unsafe attachment");
        } catch (IOException expected) {
            // The original and confirmed copies must remain intact.
        }
    }

    public static void run() {
        test(
                "attachments: a redirected directory cannot expose another tree (Windows junction)",
                () -> {
                    try (Lab l = new Lab()) {
                        Path folder = Files.createDirectory(l.dir.resolve("elsewhere"));
                        Path target = Files.writeString(folder.resolve("файл 1.txt"), "guarded");
                        Path chat = Files.createDirectory(l.dir.resolve("chat"));
                        Path alias = l.base.resolve("bridge");
                        if (java.io.File.separatorChar == '\\') {
                            // Only fixed arguments, relative to the disposable test project.
                            var command =
                                    new ProcessBuilder(
                                                    "cmd.exe",
                                                    "/d",
                                                    "/c",
                                                    "mklink",
                                                    "/J",
                                                    "bridge",
                                                    "..\\elsewhere")
                                            .directory(l.base.toFile())
                                            .redirectErrorStream(true)
                                            .start();
                            same(0, command.waitFor());
                        } else {
                            Files.createSymbolicLink(alias, folder);
                        }
                        try {
                            Path redirected = alias.resolve(target.getFileName());
                            check(
                                    Files.isSameFile(redirected, target),
                                    "test link did not resolve");
                            refuses(() -> Attachments.attach(l.project(), chat, redirected));
                            refuses(() -> Attachments.attach(l.project(), alias, target));
                        } finally {
                            Files.delete(alias);
                        }
                        same("guarded", Files.readString(target));
                        try (var entries = Files.list(folder)) {
                            same(1L, entries.count());
                        }
                    }
                });

        test(
                "attachments: metadata, protected paths, aliases and copies in separate chats",
                () -> {
                    try (Lab l = new Lab()) {
                        var project = l.project();
                        Path own = l.write("test.md", "content");
                        Path chats = Files.createDirectory(l.dir.resolve("chats"));
                        Path first = Files.createDirectory(chats.resolve("first"));
                        Path second = Files.createDirectory(chats.resolve("second"));
                        Path external = Files.writeString(l.dir.resolve("тест 1.md"), "initial");
                        Path secret = Files.writeString(l.dir.resolve(".env"), "private");
                        Path alias = Files.createSymbolicLink(l.base.resolve("alias"), external);
                        var offers =
                                Attachments.offer(project, List.of(own, external, secret, alias));
                        same(7L, offers.get(0).stamp().size());
                        same(7L, offers.get(1).stamp().size());
                        try (var list = Files.list(first)) {
                            same(0L, list.count());
                        }
                        refuses(() -> Attachments.attach(project, first, secret));
                        refuses(() -> Attachments.attach(project, first, alias));
                        refuses(() ->
                                Attachments.attach(
                                        project,
                                        Files.createSymbolicLink(chats.resolve("redirect"), second),
                                        external));
                        refuses(() ->
                                Attachments.attach(project, first, l.base.resolve("../.env")));
                        refuses(() ->
                                Attachments.attach(
                                        project,
                                        first,
                                        external,
                                        offers.get(1).stamp(),
                                        1,
                                        1,
                                        "model",
                                        new MaterialWork(),
                                        new Cancel(),
                                        () -> true));
                        same(own, Attachments.attach(project, first, own).path());
                        var a = Attachments.attach(project, first, external);
                        var b = Attachments.attach(project, second, external);
                        check(!Files.isSameFile(a.path(), b.path()), "copies shared");
                        check(
                                !a.link().source().owner().equals(b.link().source().owner()),
                                "grants shared");
                        Files.writeString(external, "replacement");
                        refuses(() ->
                                Attachments.attach(
                                        project,
                                        first,
                                        external,
                                        offers.get(1).stamp(),
                                        0,
                                        0,
                                        "model",
                                        new MaterialWork(),
                                        new Cancel(),
                                        () -> true));
                        same("initial", Files.readString(a.path()));
                        String longName = "q".repeat(115) + "🌲.txt";
                        check(
                                java.nio.charset.StandardCharsets.UTF_8
                                        .newEncoder()
                                        .canEncode(Attachments.safeName(longName)),
                                "broken name");
                    }
                });

        test(
                "attachments: 50 MiB and one byte, no partial file on cancellation or restart",
                () -> {
                    try (Lab l = new Lab()) {
                        Path chats = Files.createDirectory(l.dir.resolve("chats"));
                        Path chat = Files.createDirectory(chats.resolve("chat01"));
                        Path file = l.dir.resolve("external.bin");
                        long max = 50L * 1024 * 1024;
                        try (var handle = new RandomAccessFile(file.toFile(), "rw")) {
                            handle.setLength(max + 1);
                        }
                        refuses(() -> Attachments.attach(l.project(), chat, file));
                        try (var handle = new RandomAccessFile(file.toFile(), "rw")) {
                            handle.setLength(max);
                        }
                        var ref =
                                SourceRef.local(
                                        l.dir,
                                        file,
                                        SourceRef.Origin.EXTERNAL,
                                        new SourceRef.Owner("p", "chat01", "work", "model"),
                                        null,
                                        max);
                        var work = new MaterialWork();
                        for (int at : new int[] {0, 9}) {
                            Cancel cancel = new Cancel();
                            if (at == 0) cancel.cancel();
                            var calls = new AtomicInteger();
                            try {
                                ChatCopy.save(
                                        ref,
                                        chat,
                                        "result",
                                        work,
                                        cancel,
                                        () -> {
                                            if (calls.incrementAndGet() == at) cancel.cancel();
                                            return true;
                                        });
                                throw new AssertionError("copy continued");
                            } catch (Cancel.Cancelled expected) {
                                try (var list = Files.list(chat)) {
                                    same(0L, list.count());
                                }
                                try (var list = Files.list(chats)) {
                                    same(1L, list.count());
                                }
                            }
                        }
                        String prefix = "." + Product.ID + "-attachment-";
                        Path orphan =
                                Files.createDirectory(
                                        chats.resolve(prefix + "9000000-" + UUID.randomUUID()));
                        Files.writeString(orphan.resolve("payload.part"), "incomplete");
                        Path live =
                                Files.createDirectory(
                                        chats.resolve(
                                                prefix
                                                        + ProcessHandle.current().pid()
                                                        + "-"
                                                        + UUID.randomUUID()));
                        Path active = Files.writeString(live.resolve("payload.part"), "active");
                        Path kept = Files.writeString(chat.resolve("external.bin"), "kept");
                        var copy = Attachments.attach(l.project(), chat, file);
                        same(max, Files.size(copy.path()));
                        check(Files.notExists(orphan), "orphan");
                        same("active", Files.readString(active));
                        same("kept", Files.readString(kept));
                    }
                });
    }
}
