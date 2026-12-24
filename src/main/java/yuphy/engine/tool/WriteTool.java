// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.document.Documents;
import yuphy.engine.file.Diff;
import yuphy.engine.file.TextFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Creates a file or replaces a whole one. */
final class WriteTool implements Tool {
    private final ToolContext context;

    WriteTool(ToolContext context) {
        this.context = context;
    }

    @Override
    public String name() {
        return "Write";
    }

    @Override
    public boolean offered() {
        return context.canEdit();
    }

    @Override
    public JsonObject definition() {
        return ToolSchema.function(
                "Write",
                "Creates a file with the given text, or replaces a whole file. An existing file"
                        + " must be read first. Folders are created when needed.",
                ToolSchema.properties(
                        "file_path",
                        ToolSchema.property("string", "Path of the file"),
                        "content",
                        ToolSchema.property("string", "Full text of the file")),
                "file_path",
                "content");
    }

    @Override
    public CallView view(ToolArguments a) {
        return new CallView(
                Lang.t("Write", "Запись"),
                context.paths().shown(a.text("file_path", "path")),
                name());
    }

    @Override
    public Effect effect() {
        return Effect.FILES;
    }

    @Override
    public String preparing() {
        return Lang.t("Writing a file…", "Пишет файл…");
    }

    @Override
    public String working() {
        return Lang.t("Editing a file…", "Правит файл…");
    }

    @Override
    public ToolResult run(ToolArguments a) throws IOException {
        context.requireEditing();
        String shown = a.required("file_path", "path"), content = a.text("content");
        Path f = context.paths().writable(shown);
        if (content == null) throw new ToolError("Argument content is required.");
        if (Files.isDirectory(f)) throw new ToolError(shown + " is a folder.");
        content = content.replace("\r\n", "\n");
        String name = f.getFileName().toString();
        if (Documents.isForeign(name))
            throw new ToolError(
                    "Files ."
                            + Documents.extension(name)
                            + " cannot be written. Use .docx, .xlsx or .pptx instead.");
        if (Documents.canCreate(name)) return new DocumentChanges(context).write(f, content);
        return Files.exists(f) ? replace(f, content) : create(f, content);
    }

    private ToolResult create(Path f, String content) throws IOException {
        context.changes().before(f);
        Files.createDirectories(f.getParent());
        Files.writeString(f, content, StandardCharsets.UTF_8);
        context.changes().changed(f);
        Diff.Result d = Diff.of("", content, Diff.SHOWN);
        return new ToolResult(
                "Created " + context.paths().label(f) + ".",
                false,
                Lang.t("new, +", "новый, +") + d.added(),
                d.text(),
                null);
    }

    private ToolResult replace(Path f, String content) throws IOException {
        context.changes()
                .requireFresh(
                        f,
                        "The file already exists. Read it before replacing it, or use Edit to"
                                + " change a part of it.");
        TextFile t = ToolContext.editable(f);
        if (t == null)
            throw new ToolError(
                    "This is a binary or a very large file; it cannot be replaced with text.");
        context.changes().before(f);
        t.write(f, content);
        context.changes().changed(f);
        return ToolResult.changed(
                "Replaced " + context.paths().label(f) + ".",
                Diff.of(t.text(), content, Diff.SHOWN));
    }
}
