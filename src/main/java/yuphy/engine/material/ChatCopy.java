// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.material;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Texts;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Stage outside the chat so neither the file list nor bb can see an unfinished copy. */
public final class ChatCopy {
    public static final long MAX_SIZE = 50L * 1024 * 1024;
    private static final String PREFIX = "." + yuphy.engine.common.Product.ID + "-attachment-";

    private ChatCopy() {}

    public static Path save(
            SourceRef source,
            Path chat,
            String name,
            MaterialWork work,
            Cancel cancel,
            BooleanSupplier current)
            throws IOException {
        if (source.size() > MAX_SIZE) throw SourceRef.tooLarge();
        if (source.origin() != SourceRef.Origin.EXTERNAL
                || !source.owner().chat().equals(chat.getFileName().toString())
                || !name.equals(Path.of(name).getFileName().toString())
                || name.equals(".")
                || name.equals("..")
                || name.isBlank()
                || !current.getAsBoolean()) throw SourceRef.denied();
        return MaterialWork.run(
                cancel,
                0,
                () -> {
                    Path root = checked(chat);
                    try (var reservation = work.reserve(source.size())) {
                        clean(root.getParent(), cancel);
                        if (!current.getAsBoolean()) throw SourceRef.denied();
                        var version = source.fingerprint().isEmpty() ? source.pin(cancel) : source;
                        return stage(version, root, name, cancel, current);
                    }
                });
    }

    private static Path checked(Path dir) throws IOException {
        if (!dir.isAbsolute()
                || !dir.equals(dir.normalize())
                || !dir.equals(dir.toRealPath())
                || Files.isSymbolicLink(dir)
                || !Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) throw SourceRef.denied();
        return dir;
    }

    private static Path stage(
            SourceRef source, Path chat, String name, Cancel cancel, BooleanSupplier current)
            throws IOException {
        Path staging =
                chat.getParent()
                        .resolve(PREFIX + ProcessHandle.current().pid() + "-" + UUID.randomUUID());
        Files.createDirectory(staging);
        Path part = staging.resolve("payload.part");
        try {
            try (var in = source.open(cancel, current);
                    var out =
                            FileChannel.open(
                                    part,
                                    StandardOpenOption.WRITE,
                                    StandardOpenOption.CREATE_NEW,
                                    LinkOption.NOFOLLOW_LINKS);
                    var lock = out.lock()) {
                var buffer = new byte[32768];
                for (int n; (n = in.read(buffer)) >= 0; ) {
                    ByteBuffer bytes = ByteBuffer.wrap(buffer, 0, n);
                    while (bytes.hasRemaining()) {
                        cancel.check();
                        out.write(bytes);
                    }
                }
            }
            source.verify();
            checked(staging);
            String ext = Texts.extension(name);
            String base = name.substring(0, name.length() - ext.length());
            for (int i = 1; ; i++) {
                Path destination =
                        checked(chat).resolve(i == 1 ? name : base + " (" + i + ")" + ext);
                cancel.check();
                if (!current.getAsBoolean()) throw SourceRef.denied();
                try {
                    cancel.check();
                    return Files.move(part, destination);
                } catch (FileAlreadyExistsException occupied) {
                    // Another chat operation can create a same-name file during the copy.
                }
            }
        } finally {
            checked(staging);
            Files.deleteIfExists(part);
            Files.delete(staging);
        }
    }

    /** Recovery is lazy. Neither a name alone nor an absent lock authorizes a recursive delete. */
    static void clean(Path parent, Cancel cancel) throws IOException {
        try (var entries = Files.newDirectoryStream(checked(parent), PREFIX + "*")) {
            for (Path entry : entries) {
                cancel.check();
                String id = entry.getFileName().toString().substring(PREFIX.length());
                if (!id.matches("[1-9][0-9]{0,14}-[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"))
                    continue;
                long pid = Long.parseLong(id.substring(0, id.indexOf('-')));
                if (ProcessHandle.of(pid).isPresent()) continue;
                try {
                    Path file = checked(entry).resolve("payload.part");
                    try (var children = Files.list(entry)) {
                        if (children.anyMatch(child -> !child.equals(file))) continue;
                    }
                    if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                        try (var channel =
                                        FileChannel.open(
                                                file,
                                                StandardOpenOption.WRITE,
                                                LinkOption.NOFOLLOW_LINKS);
                                var lock = channel.tryLock()) {
                            if (lock == null) continue;
                        }
                        Files.delete(file);
                    }
                    Files.delete(entry);
                } catch (IOException | OverlappingFileLockException busy) {
                    // Leave inaccessible, active or unrecognized contents in place.
                }
            }
        }
    }
}
