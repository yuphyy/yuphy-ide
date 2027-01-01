// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.skill;

import yuphy.engine.common.Lang;
import yuphy.engine.file.Folders;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * Agent Skills (agentskills.io): folders with a SKILL.md, installed from ZIP archives. The agent
 * sees only names and descriptions until it opens a skill.
 */
public final class Skills {
    public static final String FILE = "SKILL.md";
    static final long MAX_TOTAL = 300L * 1024 * 1024;
    static final int MAX_ENTRIES = 20_000;
    private static final int MAX_LISTED_FILES = 60;

    private Skills() {}

    /** Installed skills by name. */
    public static List<Skill> list(Path root) {
        List<Skill> out = new ArrayList<>();
        if (!Files.isDirectory(root)) return out;
        try (Stream<Path> s = Files.list(root)) {
            for (Path dir : s.sorted().toList()) {
                if (dir.getFileName().toString().startsWith(".")
                        || !Files.isRegularFile(dir.resolve(FILE))) continue;
                try {
                    out.add(read(dir, dir.getFileName().toString()));
                } catch (IOException | RuntimeException ignored) {
                    // a broken folder must not hide the other skills
                }
            }
        } catch (IOException ignored) {
            // the folder cannot be read: there are no skills
        }
        out.sort(Comparator.comparing(Skill::name));
        return out;
    }

    public static List<Skill> enabled(Path root, Set<String> disabled) {
        List<Skill> out = new ArrayList<>();
        for (Skill s : list(root)) if (!disabled.contains(s.name())) out.add(s);
        return out;
    }

    private static Skill read(Path dir, String fallbackName) throws IOException {
        int files;
        try (Stream<Path> s = Files.walk(dir)) {
            files = (int) s.filter(Files::isRegularFile).count();
        }
        return describe(dir, fallbackName, text(dir.resolve(FILE)), files);
    }

    static Skill describe(Path dir, String fallbackName, String value, int files) {
        Map<String, String> meta = frontmatter(value);
        String name = slug(meta.getOrDefault("name", ""));
        if (name.isEmpty()) name = slug(fallbackName);
        if (name.isEmpty()) name = "skill";
        String description = meta.getOrDefault("description", "").replaceAll("\\s+", " ").trim();
        if (description.isEmpty()) description = firstParagraph(body(value));
        if (description.length() > 1024) description = description.substring(0, 1024);
        List<String> paths = new ArrayList<>();
        for (String g :
                meta.getOrDefault("paths", meta.getOrDefault("globs", ""))
                        .replaceAll("[\\[\\]\"']", "")
                        .split(",(?![^{]*})")) {
            if (!g.isBlank()) paths.add(g.trim());
        }
        return new Skill(name, description, dir, files, paths);
    }

    // ------------------------------------------------------------- install --

    /**
     * Unpacks every skill of an archive into its own folder inside {@code staging} (created when
     * needed). The archive may hold one skill (SKILL.md at the top or in a folder) or a whole
     * collection.
     */
    public static List<Skill> unpack(Path zip, Path staging) throws IOException {
        // names packed by Windows Explorer are in the OEM code page, not in UTF-8
        IOException first = null;
        for (Charset cs : List.of(StandardCharsets.UTF_8, oem())) {
            try (ZipFile z = new ZipFile(zip.toFile(), cs)) {
                return unpack(
                        z,
                        zip.getFileName().toString().replaceFirst("(?i)\\.(zip|skill)$", ""),
                        staging);
            } catch (ZipException | IllegalArgumentException e) {
                if (first == null)
                    first =
                            new IOException(
                                    Lang.t(
                                                    "this is not a ZIP archive, or it is damaged (",
                                                    "это не ZIP-архив или он повреждён (")
                                            + e.getMessage()
                                            + ")",
                                    e);
            }
        }
        throw first;
    }

    private static Charset oem() {
        try {
            return Charset.forName("IBM866");
        } catch (RuntimeException e) {
            return StandardCharsets.ISO_8859_1;
        }
    }

    private static List<Skill> unpack(ZipFile zip, String zipName, Path staging)
            throws IOException {
        Map<String, ZipEntry> files = new TreeMap<>();
        int count = 0;
        for (Enumeration<? extends ZipEntry> en = zip.entries(); en.hasMoreElements(); ) {
            ZipEntry e = en.nextElement();
            if (++count > MAX_ENTRIES)
                throw new IOException(
                        Lang.t("the archive has too many files", "в архиве слишком много файлов"));
            String name = e.getName().replace('\\', '/');
            if (e.isDirectory()
                    || name.endsWith("/")
                    || name.startsWith("__MACOSX/")
                    || name.contains("/__MACOSX/")
                    || name.endsWith(".DS_Store")
                    || name.contains("/.git/")
                    || name.startsWith(".git/")) continue;
            while (name.startsWith("./")) name = name.substring(2);
            files.put(name, e);
        }
        // the folder of each SKILL.md; a SKILL.md inside another skill belongs to that skill
        List<String> roots = new ArrayList<>();
        for (String n : files.keySet()) {
            String base = n.substring(n.lastIndexOf('/') + 1);
            if (base.equalsIgnoreCase(FILE)) roots.add(n.substring(0, n.length() - base.length()));
        }
        roots.sort(
                Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder()));
        List<String> top = new ArrayList<>();
        for (String r : roots) {
            if (top.stream().noneMatch(r::startsWith)) top.add(r);
        }
        if (top.isEmpty())
            throw new IOException(
                    Lang.t("the archive has no SKILL.md", "в архиве нет файла SKILL.md"));

        List<Skill> out = new ArrayList<>();
        long[] left = {MAX_TOTAL};
        Files.createDirectories(staging);
        for (String root : top) {
            Path dir = Files.createTempDirectory(staging, "skill");
            for (Map.Entry<String, ZipEntry> f : files.entrySet()) {
                if (!f.getKey().startsWith(root)) continue;
                String rel = f.getKey().substring(root.length());
                if (rel.equalsIgnoreCase(FILE)) rel = FILE;
                extract(zip, f.getValue(), inside(dir, rel), left);
            }
            String folder =
                    root.isEmpty()
                            ? zipName
                            : root.substring(
                                    root.lastIndexOf('/', root.length() - 2) + 1,
                                    root.length() - 1);
            out.add(read(dir, folder));
        }
        return out;
    }

    /**
     * The target of an entry; an entry that points outside the folder ("../…", "C:/…") is an error.
     */
    private static Path inside(Path dir, String rel) throws IOException {
        try {
            Path p = dir.resolve(rel).normalize();
            if (p.startsWith(dir) && !p.equals(dir) && !Path.of(rel).isAbsolute()) return p;
        } catch (InvalidPathException ignored) {
            // it is not allowed either, see below
        }
        throw new IOException(
                Lang.t(
                                "a file name that is not allowed in the archive: ",
                                "недопустимое имя файла в архиве: ")
                        + rel);
    }

    private static void extract(ZipFile zip, ZipEntry e, Path target, long[] left)
            throws IOException {
        Files.createDirectories(target.getParent());
        byte[] head = new byte[2];
        try (InputStream in = zip.getInputStream(e);
                OutputStream out = Files.newOutputStream(target)) {
            byte[] buf = new byte[64 * 1024];
            boolean start = true;
            int n;
            while ((n = in.read(buf)) > 0) {
                left[0] -= n; // the declared size of an entry cannot be trusted
                if (left[0] < 0)
                    throw new IOException(
                            Lang.t(
                                            "the unpacked archive is larger than ",
                                            "архив в распакованном виде больше ")
                                    + MAX_TOTAL / 1024 / 1024
                                    + Lang.t(" MB", " МБ"));
                if (start && n >= 2) System.arraycopy(buf, 0, head, 0, 2);
                start = false;
                out.write(buf, 0, n);
            }
        }
        // java.util.zip loses the "executable" bit, so scripts get it back
        if ((head[0] == '#' && head[1] == '!') || target.toString().endsWith(".sh")) {
            try {
                Set<PosixFilePermission> p = Files.getPosixFilePermissions(target);
                p.add(PosixFilePermission.OWNER_EXECUTE);
                Files.setPosixFilePermissions(target, p);
            } catch (UnsupportedOperationException ignored) {
                // Windows has no such permissions
            }
        }
    }

    /**
     * Moves an unpacked skill into the folder of installed ones, replacing the skill with the same
     * name.
     */
    public static void install(Skill staged, Path root) throws IOException {
        Files.createDirectories(root);
        Path target = root.resolve(staged.name());
        Path fresh = root.resolve("." + staged.name() + ".new");
        Folders.delete(fresh);
        try {
            Files.move(staged.dir(), fresh);
        } catch (IOException e) { // another disk
            copy(staged.dir(), fresh);
            Folders.delete(staged.dir());
        }
        remove(root, staged.name());
        Folders.delete(target);
        Files.move(fresh, target, StandardCopyOption.REPLACE_EXISTING);
    }

    public static void remove(Path root, String name) throws IOException {
        // a folder put there by hand may be named differently from its skill
        for (Skill s : list(root)) if (s.name().equals(name)) Folders.delete(s.dir());
    }

    private static void copy(Path from, Path to) throws IOException {
        try (Stream<Path> s = Files.walk(from)) {
            for (Path p : s.toList()) {
                Path t = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(t);
                else Files.copy(p, t, StandardCopyOption.COPY_ATTRIBUTES);
            }
        }
    }

    // ----------------------------------------------------------------- use --

    /** What the agent gets when it opens a skill. */
    public static String instructions(Skill s, String arguments) throws IOException {
        String dir = s.dir().toString();
        String args = arguments == null ? "" : arguments.trim();
        String body = body(text(s.dir().resolve(FILE))).trim();
        boolean placed = body.contains("$ARGUMENTS");
        body = body.replace("${CLAUDE_SKILL_DIR}", dir).replace("$ARGUMENTS", args);
        StringBuilder sb = new StringBuilder();
        sb.append("<skill name=\"").append(s.name()).append("\">\n");
        sb.append("Folder of this skill: ")
                .append(dir)
                .append("\nRelative paths in the instructions are relative to this folder. ")
                .append("Use full paths when you read its files or run its scripts.\n");
        List<String> files = new ArrayList<>();
        try (Stream<Path> w = Files.walk(s.dir())) {
            w.filter(Files::isRegularFile)
                    .map(p -> s.dir().relativize(p).toString().replace('\\', '/'))
                    .filter(n -> !n.equals(FILE))
                    .sorted()
                    .forEach(files::add);
        }
        if (!files.isEmpty()) {
            sb.append("Files: ")
                    .append(
                            String.join(
                                    ", ",
                                    files.subList(0, Math.min(files.size(), MAX_LISTED_FILES))));
            if (files.size() > MAX_LISTED_FILES)
                sb.append(" and ").append(files.size() - MAX_LISTED_FILES).append(" more");
            sb.append('\n');
        }
        sb.append('\n').append(body).append("\n</skill>");
        if (!args.isEmpty() && !placed) sb.append("\n\nArguments: ").append(args);
        return sb.toString();
    }

    // ------------------------------------------------------------- SKILL.md --

    private static String text(Path f) throws IOException {
        String s = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
        if (s.startsWith("\uFEFF")) s = s.substring(1);
        return s.replace("\r\n", "\n").replace('\r', '\n');
    }

    public static String slug(String name) {
        String s =
                name.trim()
                        .toLowerCase(Locale.ROOT)
                        .replaceAll("[^\\p{L}\\p{N}]+", "-")
                        .replaceAll("^-+|-+$", "");
        return s.length() > 64 ? s.substring(0, 64).replaceAll("-+$", "") : s;
    }

    private static int headerEnd(String text) {
        if (!text.startsWith("---\n")) return -1;
        int from = 3;
        while (true) {
            int i = text.indexOf("\n---", from);
            if (i < 0) return -1;
            int end = i + 4;
            if (end == text.length()
                    || text.charAt(end) == '\n'
                    || text.substring(end).split("\n", 2)[0].isBlank()) return i;
            from = end;
        }
    }

    static String body(String text) {
        int i = headerEnd(text);
        if (i < 0) return text;
        int nl = text.indexOf('\n', i + 1);
        return nl < 0 ? "" : text.substring(nl + 1);
    }

    /**
     * Top-level "key: value" pairs of the header: plain and quoted values, folded and literal
     * blocks, values continued on indented lines, simple lists (joined with commas). Nested maps
     * are skipped.
     */
    static Map<String, String> frontmatter(String text) {
        Map<String, String> m = new LinkedHashMap<>();
        int end = headerEnd(text);
        if (end < 0) return m;
        String[] lines = text.substring(4, Math.max(4, end)).split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.isBlank() || line.startsWith("#") || Character.isWhitespace(line.charAt(0)))
                continue;
            int colon = line.indexOf(':');
            if (colon <= 0) continue;
            String key = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            List<String> more = new ArrayList<>();
            while (i + 1 < lines.length
                    && (lines[i + 1].isBlank() || Character.isWhitespace(lines[i + 1].charAt(0))))
                more.add(lines[++i]);
            if (value.matches("[|>][+-]?\\d*\\s*(#.*)?")) {
                boolean literal = value.charAt(0) == '|';
                StringBuilder sb = new StringBuilder();
                for (String l : more) {
                    if (literal) sb.append(l.strip()).append('\n');
                    else sb.append(l.isBlank() ? "\n" : l.strip() + " ");
                }
                value = sb.toString().trim();
            } else {
                StringBuilder sb = new StringBuilder(value);
                if (value.isEmpty()
                        && more.stream()
                                .filter(l -> !l.isBlank())
                                .allMatch(l -> l.strip().startsWith("- "))) {
                    for (String l : more)
                        if (!l.isBlank())
                            sb.append(sb.length() == 0 ? "" : ", ")
                                    .append(l.strip().substring(2).strip());
                }
                if (!value.isEmpty())
                    for (String l : more) if (!l.isBlank()) sb.append(' ').append(l.strip());
                value = unquote(sb.toString().trim());
            }
            m.putIfAbsent(key, value);
        }
        return m;
    }

    private static String unquote(String v) {
        if (v.length() >= 2 && v.charAt(0) == '"' && v.endsWith("\"")) {
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < v.length() - 1; i++) {
                char c = v.charAt(i);
                if (c == '\\' && i + 1 < v.length() - 1) {
                    char n = v.charAt(++i);
                    if (n == 'u'
                            && i + 4 < v.length() - 1
                            && v.substring(i + 1, i + 5).matches("[0-9a-fA-F]{4}")) {
                        sb.append((char) Integer.parseInt(v.substring(i + 1, i + 5), 16));
                        i += 4;
                    } else {
                        sb.append(n == 'n' ? '\n' : n == 't' ? '\t' : n);
                    }
                } else {
                    sb.append(c);
                }
            }
            return sb.toString();
        }
        if (v.length() >= 2 && v.charAt(0) == '\'' && v.endsWith("'"))
            return v.substring(1, v.length() - 1).replace("''", "'");
        return v.replaceFirst("\\s+#.*$", "");
    }

    private static String firstParagraph(String body) {
        for (String p : body.split("\n\\s*\n")) {
            String t = p.replaceAll("(?m)^#+.*$", "").replaceAll("\\s+", " ").trim();
            if (!t.isEmpty()) return t.length() > 300 ? t.substring(0, 300) : t;
        }
        return "";
    }
}
