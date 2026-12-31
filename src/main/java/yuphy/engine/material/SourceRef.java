// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.material;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.llm.MaterialRoute;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * A local capability. Never serialize its path, store it in chat history or derive it from model
 * text.
 */
public final class SourceRef {
    public record Link(SourceRef source, int first, int last) {
        public Link {
            if (first < 1
                    || last < first
                    || source.origin == Origin.PROFILE
                    || source.origin == Origin.EXTERNAL) throw new IllegalArgumentException();
        }

        public boolean limited() {
            return first > 1 || last < Integer.MAX_VALUE;
        }
    }

    public enum Origin {
        PROJECT,
        CHAT,
        EXTERNAL,
        PROFILE,
        SKILL
    }

    public record Owner(String project, String chat, String role, String recipient) {
        public Owner {
            if (project.isBlank() || chat.isBlank() || role.isBlank() || recipient == null)
                throw new IllegalArgumentException();
        }
    }

    /**
     * Captured without opening the file. A missing selection must not silently become a new file.
     */
    public record Stamp(
            long size, FileTime modified, FileTime created, Object key, boolean folder) {
        public static Stamp of(Path file) throws IOException {
            var a =
                    Files.readAttributes(
                            file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (a.isOther() || a.isSymbolicLink() || !(a.isRegularFile() || a.isDirectory()))
                throw denied();
            return new Stamp(
                    a.size(), a.lastModifiedTime(), a.creationTime(), a.fileKey(), a.isDirectory());
        }
    }

    private final Path root, file, real;
    private final Origin origin;
    private final Stamp stamp;
    private final Owner owner;
    private final String name;
    private final String fingerprint;

    private SourceRef(
            Path root, Path file, Origin origin, Owner owner, Stamp stamp, String fingerprint)
            throws IOException {
        this.root = root;
        this.file = file;
        this.origin = Objects.requireNonNull(origin);
        this.owner = Objects.requireNonNull(owner);
        this.stamp = stamp;
        this.fingerprint = fingerprint;
        real = resolve(root, file);
        name = Texts.slashes(root.relativize(file));
        verify();
    }

    public static SourceRef local(
            Path root, Path file, Origin origin, Owner owner, Stamp selected, long limit)
            throws IOException {
        if (!root.isAbsolute()
                || !file.startsWith(root)
                || !file.normalize().equals(file)
                || file.equals(root)) throw denied();
        Stamp stamp = selected == null ? Stamp.of(file) : selected;
        if (stamp.folder()
                || !Stamp.of(root).folder()
                || (origin == Origin.PROFILE && !root.equals(root.toRealPath()))) throw denied();
        if (stamp.size() > limit) throw tooLarge();
        return new SourceRef(root, file, origin, owner, stamp, "");
    }

    private static Path resolve(Path root, Path file) throws IOException {
        for (Path part : file) {
            if (part.toString().equalsIgnoreCase(".git")) throw denied();
        }
        Path relative = root.relativize(file);
        Path parent = root.toRealPath();
        for (Path part : relative) {
            String s = part.toString();
            if (s.equalsIgnoreCase(".git") || s.contains(":") || Secrecy.isSecretFile(s))
                throw denied();
            parent = parent.resolve(part);
            // A Windows junction can be a reparse point without being a symbolic link.
            Stamp.of(parent);
            if (!parent.equals(parent.toRealPath())) throw denied();
        }
        if (!parent.equals(file.toRealPath()) || !Files.isReadable(parent)) throw denied();
        return parent;
    }

    public void verify() throws IOException {
        if (!real.equals(resolve(root, file)) || !stamp.equals(Stamp.of(real))) throw changed();
    }

    public Path path() {
        return file;
    }

    public Path target() {
        return real;
    }

    public String name() {
        return name;
    }

    public Owner owner() {
        return owner;
    }

    public Origin origin() {
        return origin;
    }

    public long size() {
        return stamp.size();
    }

    public String fingerprint() {
        return fingerprint;
    }

    public SourceRef withDigest(String digest) throws IOException {
        if (!fingerprint.isEmpty() && !fingerprint.equals(digest)) throw changed();
        return new SourceRef(root, file, origin, owner, stamp, digest);
    }

    public SourceRef pin(Cancel cancel) throws IOException {
        String hash = digest(cancel);
        if (!fingerprint.isEmpty() && !fingerprint.equals(hash)) throw changed();
        return new SourceRef(root, file, origin, owner, stamp, hash);
    }

    public MaterialRoute.Source address() {
        if (fingerprint.isEmpty()) throw new IllegalStateException();
        return new MaterialRoute.Source(
                owner.project, owner.chat, "local/" + origin + "/" + owner.role, name, fingerprint);
    }

    public boolean changedOnDisk(Cancel cancel) {
        try {
            pin(cancel);
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    /** Only this selected file, no profile parser or model transfer. */
    public byte[] profileBytes(long limit, Cancel cancel) throws IOException {
        if (origin != Origin.PROFILE) throw denied();
        return bytes(limit, cancel);
    }

    public byte[] preview(Cancel cancel) throws IOException {
        if (size() > 65536 || !owner.role().equals("preview")) throw denied();
        try (var in = open(cancel, () -> true)) {
            return in.readNBytes((int) size() + 1);
        }
    }

    public byte[] transferBytes(long limit, Cancel cancel) throws IOException {
        if (origin != Origin.CHAT) throw denied();
        return bytes(limit, cancel);
    }

    /**
     * Header inspection only. Leave direct image fidelity and the existing provider limits intact.
     */
    public void checkImage(Cancel cancel) throws IOException {
        try (var stream = open(cancel, () -> true);
                var input = new javax.imageio.stream.MemoryCacheImageInputStream(stream)) {
            var readers = javax.imageio.ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return;
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || Math.max(width, height) > 32768) throw tooLarge();
            } finally {
                reader.dispose();
            }
        }
    }

    public byte[] imageBytes(long limit, Cancel cancel) throws IOException {
        if (origin == Origin.PROFILE) throw denied();
        return bytes(limit, cancel);
    }

    private byte[] bytes(long limit, Cancel cancel) throws IOException {
        if (fingerprint.isEmpty()) throw denied();
        if (size() > Math.min(limit, Integer.MAX_VALUE - 1)) throw tooLarge();
        try (var in = open(cancel, () -> true)) {
            byte[] bytes = in.readNBytes((int) size() + 1);
            if (bytes.length != size() || !fingerprint.equals(hex(sha().digest(bytes))))
                throw changed();
            verify();
            cancel.check();
            return bytes;
        }
    }

    String digest(Cancel cancel) throws IOException {
        MessageDigest digest = sha();
        byte[] buffer = new byte[32768];
        try (var in = open(cancel, () -> true)) {
            for (int n; (n = in.read(buffer)) != -1; ) digest.update(buffer, 0, n);
        }
        verify();
        cancel.check();
        return hex(digest.digest());
    }

    static String hex(byte[] digest) {
        return HexFormat.of().formatHex(digest);
    }

    static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    InputStream open(Cancel cancel, BooleanSupplier allowed) throws IOException {
        cancel.check();
        if (!allowed.getAsBoolean()) throw denied();
        verify();
        InputStream in =
                Files.newInputStream(real, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
        Runnable close =
                () -> {
                    try {
                        in.close();
                    } catch (IOException ignored) {
                        // The reader also closes its own stream on exit.
                    }
                };
        cancel.onCancel(close);
        return new FilterInputStream(in) {
            long remaining = size();
            final MessageDigest digest = fingerprint.isEmpty() ? null : sha();
            boolean verified;

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                cancel.check();
                if (!allowed.getAsBoolean()) throw denied();
                int n;
                try {
                    n = super.read(b, off, (int) Math.min(len, remaining + 1));
                } catch (IOException e) {
                    cancel.check();
                    throw e;
                }
                cancel.check();
                if (n < 0 && remaining != 0 || n > remaining) throw changed();
                if (n > 0) {
                    remaining -= n;
                    if (digest != null) digest.update(b, off, n);
                }
                if (remaining == 0 && !verified) {
                    verify();
                    if (digest != null && !fingerprint.equals(hex(digest.digest())))
                        throw changed();
                    if (!allowed.getAsBoolean()) throw denied();
                    cancel.check();
                    verified = true;
                }
                return n;
            }

            @Override
            public int read() throws IOException {
                byte[] b = new byte[1];
                return read(b, 0, 1) < 0 ? -1 : b[0] & 255;
            }

            @Override
            public long skip(long n) {
                return 0;
            }

            @Override
            public void close() throws IOException {
                cancel.remove(close);
                super.close();
            }
        };
    }

    public static IOException changed() {
        return new IOException(
                Lang.t(
                        "The source changed. Select it again or read from the start.",
                        "Источник изменился. Выберите его заново или читайте с начала."));
    }

    public static IOException denied() {
        return new java.nio.file.AccessDeniedException(
                Lang.t(
                        "Check the file, range and recipient.",
                        "Проверьте файл, диапазон и получателя."));
    }

    static IOException tooLarge() {
        return new IOException(
                Lang.t("File size limit exceeded.", "Превышен лимит размера файла."));
    }
}
