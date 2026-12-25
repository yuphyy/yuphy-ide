// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.change;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.document.FileText;
import yuphy.engine.file.Diff;
import yuphy.engine.file.Folders;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * What the files were before the agent changed them, one set per answer: for comparing and for
 * taking the changes back. Kept in the chat folder.
 */
public final class FileJournal {
    private static final int KEEP_ANSWERS = 60;

    /** Stands for the content of a file that was deleted. */
    private static final String GONE = "gone";

    private static final Pattern RUN_ID = Pattern.compile("[0-9a-z]{4,20}");

    /** Contents before the first change; null for a file that did not exist. */
    private final Map<Path, byte[]> before = new LinkedHashMap<>();

    private final FileJournal whole;

    public FileJournal() {
        this(null);
    }

    /**
     * A part of the work: its changes can be told from the rest, and belong to {@code whole} too.
     */
    public FileJournal(FileJournal whole) {
        this.whole = whole;
    }

    /** A file as this part of the work has left it. */
    public record Entry(Path file, boolean created, boolean gone, Diff.Result diff) {}

    public List<Entry> changes() throws IOException {
        List<Entry> out = new ArrayList<>();
        for (Map.Entry<Path, byte[]> e : before.entrySet()) {
            Path f = e.getKey();
            byte[] old = e.getValue(), now = Files.isRegularFile(f) ? Files.readAllBytes(f) : null;
            if (old == null && now == null || old != null && now != null && Arrays.equals(old, now))
                continue;
            String name = f.getFileName().toString();
            out.add(
                    new Entry(
                            f,
                            old == null,
                            now == null,
                            Diff.of(FileText.of(old, name), FileText.of(now, name), 3000)));
        }
        return out;
    }

    /** Must be called before every change of a file by the agent. */
    public void remember(Path f) throws IOException {
        if (whole != null) whole.remember(f);
        if (!before.containsKey(f))
            before.put(f, Files.isRegularFile(f) ? Files.readAllBytes(f) : null);
    }

    /**
     * The same when the file has been changed already and its old content is known; null for a file
     * that did not exist.
     */
    public void remember(Path f, byte[] old) {
        if (whole != null) whole.remember(f, old);
        if (!before.containsKey(f)) before.put(f, old);
    }

    private static Path root(Path chatDir) {
        return chatDir.resolve(".agent").resolve("undo");
    }

    /**
     * Saves the set and describes the changed and deleted files for the chat; files that ended up
     * the same are left out.
     */
    public JsonArray save(Path chatDir, Path base) throws IOException {
        JsonArray shown = new JsonArray();
        if (before.isEmpty()) return shown;
        String run = Long.toString(System.currentTimeMillis(), 36);
        Path dir = root(chatDir).resolve(run);
        JsonArray index = new JsonArray();
        Path chat = chatDir.toAbsolutePath().normalize();
        for (Map.Entry<Path, byte[]> e : before.entrySet()) {
            Path f = e.getKey();
            byte[] old = e.getValue();
            boolean here = Files.isRegularFile(f);
            if (!here && old == null || f.startsWith(chat)) continue;
            byte[] now = here ? Files.readAllBytes(f) : null;
            if (old != null && Arrays.equals(old, now)) continue;
            Files.createDirectories(dir);
            int n = index.size();
            if (old != null) Files.write(dir.resolve(String.valueOf(n)), old);
            String name = f.getFileName().toString();
            Diff.Result d = Diff.of(FileText.of(old, name), FileText.of(now, name), 1);
            String path = f.startsWith(base) ? Texts.slashes(base.relativize(f)) : f.toString();
            JsonObject i = new JsonObject();
            i.addProperty("abs", f.toString());
            i.addProperty("path", path);
            i.addProperty("existed", old != null);
            i.addProperty("after", here ? hash(now) : GONE);
            index.add(i);
            JsonObject s = new JsonObject();
            s.addProperty("path", path);
            s.addProperty("abs", f.toString());
            s.addProperty("run", run);
            s.addProperty("n", n);
            s.addProperty("created", old == null);
            if (!here) s.addProperty("deleted", true);
            s.addProperty("added", d.added());
            s.addProperty("removed", d.removed());
            shown.add(s);
        }
        if (!index.isEmpty()) {
            Files.writeString(
                    dir.resolve("index.json"), Json.GSON.toJson(index), StandardCharsets.UTF_8);
            clean(root(chatDir));
        }
        return shown;
    }

    private static void clean(Path root) throws IOException {
        List<Path> runs;
        try (Stream<Path> s = Files.list(root)) {
            runs =
                    s.sorted(
                                    Comparator.comparing((Path p) -> p.getFileName().toString())
                                            .reversed())
                            .toList();
        }
        for (int i = KEEP_ANSWERS; i < runs.size(); i++) Folders.delete(runs.get(i));
    }

    private static String hash(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // Manual saves belong to the project, never to a chat or its notes for the model.
    private static Path editBackup(Path projectData, Path file) {
        String name = hash(file.toString().getBytes(StandardCharsets.UTF_8));
        return projectData.resolve("editor-undo").resolve(name);
    }

    /** Keep one complete, verified previous version per file, even across restarts. */
    public static void rememberEdit(Path projectData, Path file, byte[] before, byte[] after)
            throws IOException {
        Path backup = editBackup(projectData, file);
        Files.createDirectories(backup.getParent());
        Path pending = Files.createTempFile(backup.getParent(), "edit-", ".tmp");
        try {
            try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(pending))) {
                out.writeUTF(hash(after));
                out.writeUTF(hash(before));
                out.write(before);
            }
            Files.move(pending, backup, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    /** A different on-disk version must never be replaced by an old undo. */
    public static byte[] previousEdit(Path projectData, Path file, byte[] current, int limit) {
        Path backup = editBackup(projectData, file);
        if (!Files.isRegularFile(backup)) return null;
        try (DataInputStream in = new DataInputStream(Files.newInputStream(backup))) {
            if (!in.readUTF().equals(hash(current))) return null;
            String expected = in.readUTF();
            byte[] before = in.readNBytes(limit + 1);
            return before.length <= limit && expected.equals(hash(before)) ? before : null;
        } catch (IOException e) {
            // An unreadable or truncated backup disables undo, not opening the current file.
            return null;
        }
    }

    // ---------------------------------------------------------------- use --

    /** One changed file of an answer. */
    public record SavedChange(Path file, String path, boolean existed, String after, Path saved) {
        public boolean matches(byte[] bytes) {
            return hash(bytes).equals(after);
        }

        // The original stays available for an explicit undo after the whole file is accepted.
        public SavedChange pending() throws IOException {
            Path accepted = saved.resolveSibling(saved.getFileName() + ".accepted");
            if (Files.notExists(accepted)) return this;
            return new SavedChange(file, path, true, after, accepted);
        }

        public void acceptBlock(byte[] baseline) throws IOException {
            checkpoint(".accepted", baseline);
        }

        public void revertedBlock(Path chatDir, byte[] remaining) throws IOException {
            checkpoint(".after", hash(remaining).getBytes(StandardCharsets.UTF_8));
            noteRevert(chatDir, path);
        }

        private void checkpoint(String suffix, byte[] bytes) throws IOException {
            Path target = saved.resolveSibling(saved.getFileName() + suffix);
            Path temporary = Files.createTempFile(saved.getParent(), "review-", ".tmp");
            try {
                Files.write(temporary, bytes);
                Files.move(
                        temporary,
                        target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }

        /** The content before the change; null for a file that did not exist. */
        public byte[] before() throws IOException {
            return existed ? Files.readAllBytes(saved) : null;
        }

        public String beforeText() throws IOException {
            return existed
                    ? FileText.of(Files.readAllBytes(saved), file.getFileName().toString())
                    : "";
        }

        public String diff() throws IOException {
            return Diff.of(
                            beforeText(),
                            Files.isRegularFile(file)
                                    ? FileText.of(
                                            Files.readAllBytes(file), file.getFileName().toString())
                                    : "",
                            3000)
                    .text();
        }
    }

    /** Null when there is no such change, for example because it is too old. */
    public static SavedChange find(Path chatDir, String run, int n) throws IOException {
        if (run == null || !RUN_ID.matcher(run).matches()) return null;
        Path dir = root(chatDir).resolve(run), index = dir.resolve("index.json");
        if (!Files.isRegularFile(index)) return null;
        JsonElement all = JsonParser.parseString(Files.readString(index));
        if (!all.isJsonArray() || n < 0 || n >= all.getAsJsonArray().size()) return null;
        JsonObject o = all.getAsJsonArray().get(n).getAsJsonObject();
        Path after = dir.resolve(n + ".after");
        return new SavedChange(
                Path.of(o.get("abs").getAsString()),
                o.get("path").getAsString(),
                o.get("existed").getAsBoolean(),
                Files.notExists(after) ? o.get("after").getAsString() : Files.readString(after),
                dir.resolve(String.valueOf(n)));
    }

    /** Puts the old contents back. Returns null or the reason why not. */
    public static String restore(Path chatDir, SavedChange c) throws IOException {
        byte[] now = Files.isRegularFile(c.file()) ? Files.readAllBytes(c.file()) : null;
        if (now == null ? c.existed() && !c.after().equals(GONE) : !hash(now).equals(c.after())) {
            return Lang.t("The file ", "Файл ")
                    + c.path()
                    + Lang.t(
                            " has changed since this edit of the agent, so it was not reverted."
                                    + " Look at the changes.",
                            " изменился после этой правки агента, поэтому откат её не тронул."
                                    + " Посмотрите «Сравнить».");
        }
        if (c.existed()) {
            Files.createDirectories(c.file().getParent());
            Files.write(c.file(), Files.readAllBytes(c.saved()));
        } else Files.deleteIfExists(c.file());
        noteRevert(chatDir, c.path());
        return null;
    }

    private static void noteRevert(Path chatDir, String path) throws IOException {
        Files.writeString(
                notes(chatDir),
                path + "\n",
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND);
    }

    private static Path notes(Path chatDir) {
        return chatDir.resolve(".agent").resolve("undone.txt");
    }

    /** Paths the user has restored since the last question; the model must learn about them. */
    public static String takeNotes(Path chatDir) throws IOException {
        Path f = notes(chatDir);
        if (!Files.isRegularFile(f)) return "";
        String s = String.join(", ", new LinkedHashSet<>(Files.readAllLines(f)));
        Files.delete(f);
        return s;
    }
}
