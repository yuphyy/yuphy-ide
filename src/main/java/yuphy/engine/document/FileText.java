// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document;

import yuphy.engine.file.TextFile;

import java.io.IOException;
import java.nio.file.Path;

/** What a user reads in a file: the text, or the words of a document. */
public final class FileText {
    private FileText() {}

    /** Null for a binary file. */
    public static String read(Path file) throws IOException {
        String name = file.getFileName().toString();
        if (Documents.canRead(name)) {
            try {
                return Documents.text(file, name);
            } catch (RuntimeException e) {
                throw new IOException(e.getMessage(), e);
            }
        }
        TextFile t = TextFile.read(file);
        return t == null ? null : t.text();
    }

    /**
     * The same for a content that is no longer in its file; an empty string when there is nothing
     * to read.
     */
    public static String of(byte[] content, String name) {
        if (content == null) return "";
        String words = Documents.text(content, name);
        if (words != null) return words;
        TextFile t = TextFile.decode(content);
        return t == null ? "" : t.text();
    }
}
