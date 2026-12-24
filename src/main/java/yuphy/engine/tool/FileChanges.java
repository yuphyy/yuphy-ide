// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import yuphy.engine.change.FileJournal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Files the agent has seen and changed. Only a file that was read and is still the same may be
 * overwritten.
 */
public final class FileChanges {
    /** Files the model has seen, with their state at that time. */
    private final Map<String, String> seen = new LinkedHashMap<>();

    private final Set<Path> edited = new LinkedHashSet<>();
    private final Runnable listener;
    private FileJournal journal = new FileJournal();

    /**
     * @param listener is called after every change
     */
    FileChanges(Runnable listener) {
        this.listener = listener;
    }

    /** With their state; it is kept between answers. */
    public Map<String, String> seen() {
        return seen;
    }

    /** Files changed during this answer. */
    public Set<Path> edited() {
        return edited;
    }

    public FileJournal journal() {
        return journal;
    }

    /** From now on the old contents go to this journal. */
    public void journal(FileJournal other) {
        journal = other;
    }

    void read(Path f) {
        seen.put(f.toString(), stamp(f));
    }

    /** Must be called before a change. */
    void before(Path f) throws IOException {
        journal.remember(f);
    }

    void changed(Path f) {
        edited.add(f);
        seen.put(f.toString(), stamp(f));
        listener.run();
    }

    /**
     * @param unread what to say about a file the model has not read
     */
    void requireFresh(Path f, String unread) {
        String known = seen.get(f.toString());
        if (known == null) throw new ToolError(unread);
        if (!known.equals(stamp(f)))
            throw new ToolError("The file has changed since you read it. Read it again first.");
    }

    private static String stamp(Path f) {
        try {
            return Files.size(f) + "|" + Files.getLastModifiedTime(f).toMillis();
        } catch (IOException e) {
            return "";
        }
    }
}
