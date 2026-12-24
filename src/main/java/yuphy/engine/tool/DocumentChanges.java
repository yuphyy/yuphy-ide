// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.document.Documents;
import yuphy.engine.document.content.Picture;
import yuphy.engine.document.office.OfficeEditor;
import yuphy.engine.file.Diff;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Writes .docx, .xlsx, .pptx and .pdf files; the chat shows how their words have changed. */
final class DocumentChanges {
    private static final long MAX_PICTURE = 40_000_000;

    private final ToolContext context;

    DocumentChanges(ToolContext context) {
        this.context = context;
    }

    /** Makes a document from Markdown. */
    ToolResult write(Path f, String content) throws IOException {
        String name = f.getFileName().toString(), old = "";
        if (Files.exists(f)) {
            context.changes()
                    .requireFresh(
                            f,
                            "The file already exists. To change a part of it use "
                                    + (Documents.extension(name).equals("xlsx") ? "Cells" : "Edit")
                                    + ". To replace it as a whole read it first.");
            old = words(Files.readAllBytes(f), name);
        }
        List<String> notes = new ArrayList<>();
        byte[] made;
        try {
            made = Documents.create(name, content, this::picture, notes);
        } catch (IOException | RuntimeException e) {
            throw new ToolError("The document was not made: " + e.getMessage());
        }
        return save(
                f,
                made,
                old,
                (old.isEmpty() ? "Created " : "Replaced ")
                        + context.paths().label(f)
                        + "."
                        + (notes.isEmpty() ? "" : " " + String.join(" ", notes)));
    }

    /** Null when there is no such picture: the document says so in its place. */
    private Picture picture(String path) {
        try {
            Path f = context.paths().readable(path);
            return Files.isRegularFile(f) && Files.size(f) < MAX_PICTURE ? Picture.read(f) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    ToolResult edit(Path f, String wanted, String replacement, boolean all) throws IOException {
        String name = f.getFileName().toString();
        byte[] before = Files.readAllBytes(f);
        OfficeEditor.Replaced r;
        try {
            r =
                    OfficeEditor.replace(
                            before,
                            Documents.extension(name).equals("docx"),
                            wanted,
                            replacement,
                            all);
        } catch (IOException | RuntimeException e) {
            throw new ToolError("The document was not changed: " + e.getMessage());
        }
        if (r.data() == null && r.count() > 0)
            throw new ToolError(
                    "old_string occurs "
                            + r.count()
                            + " times. Take more of the paragraph, or set replace_all to true.");
        if (r.data() == null)
            throw new ToolError(
                    "old_string was not found. Copy a piece of one paragraph exactly as Read shows"
                        + " it, without the number of the line; cells of a table are changed one by"
                        + " one, without the \" | \" between them.");
        return save(
                f,
                r.data(),
                words(before, name),
                "Edited "
                        + context.paths().label(f)
                        + (r.count() > 1 ? " (" + r.count() + " replacements)" : "")
                        + ".");
    }

    /**
     * @param old the words the document had, for the chat
     */
    ToolResult save(Path f, byte[] made, String old, String said) throws IOException {
        context.changes().before(f);
        boolean fresh = !Files.exists(f);
        Files.createDirectories(f.getParent());
        try {
            Files.write(f, made);
        } catch (FileSystemException e) {
            throw new ToolError(
                    "The file cannot be written, most likely it is open in another program. Ask the"
                            + " user to close it there, then try again. ("
                            + e.getReason()
                            + ")");
        }
        context.changes().changed(f);
        Diff.Result d = Diff.of(old, words(made, f.getFileName().toString()), Diff.SHOWN);
        return fresh
                ? new ToolResult(said, false, Lang.t("new", "новый"), d.text(), null)
                : ToolResult.changed(said, d);
    }

    static String words(byte[] document, String name) {
        return Texts.orEmpty(Documents.text(document, name));
    }
}
