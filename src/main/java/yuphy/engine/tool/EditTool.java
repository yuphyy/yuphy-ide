// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.document.Documents;
import yuphy.engine.file.Diff;
import yuphy.engine.file.TextFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Replaces a piece of a text or of a document. */
final class EditTool implements Tool {
    private final ToolContext context;

    EditTool(ToolContext context) {
        this.context = context;
    }

    @Override
    public String name() {
        return "Edit";
    }

    @Override
    public boolean offered() {
        return context.canEdit();
    }

    @Override
    public JsonObject definition() {
        return ToolSchema.function(
                "Edit",
                "Replaces a piece of text in a file. old_string must match the file exactly,"
                    + " including indentation, and must occur only once unless replace_all is true:"
                    + " include enough surrounding lines. Do not include the line numbers that Read"
                    + " shows. Preferred for changing existing files.",
                ToolSchema.properties(
                        "file_path",
                        ToolSchema.property("string", "Path of the file"),
                        "old_string",
                        ToolSchema.property("string", "Text to replace"),
                        "new_string",
                        ToolSchema.property("string", "Text to put in its place"),
                        "replace_all",
                        ToolSchema.property("boolean", "Replace every occurrence")),
                "file_path",
                "old_string",
                "new_string");
    }

    @Override
    public CallView view(ToolArguments a) {
        return new CallView(
                Lang.t("Edit", "Правка"),
                context.paths().shown(a.text("file_path", "path")),
                name());
    }

    @Override
    public Effect effect() {
        return Effect.FILES;
    }

    @Override
    public String preparing() {
        return Lang.t("Preparing an edit…", "Готовит правку…");
    }

    @Override
    public String working() {
        return Lang.t("Editing a file…", "Правит файл…");
    }

    @Override
    public ToolResult run(ToolArguments a) throws IOException {
        context.requireEditing();
        String shown = a.required("file_path", "path");
        Path f = context.paths().writable(shown);
        String wanted = a.text("old_string"), replacement = a.text("new_string");
        if (wanted == null || replacement == null)
            throw new ToolError("Arguments old_string and new_string are required.");
        wanted = wanted.replace("\r\n", "\n");
        replacement = replacement.replace("\r\n", "\n");
        if (!Files.isRegularFile(f))
            throw new ToolError(
                    "File not found: "
                            + shown
                            + context.paths().similar(f)
                            + " Use Write to create a new file.");
        if (wanted.isEmpty())
            throw new ToolError("old_string is empty. To replace a whole file use Write.");
        if (wanted.equals(replacement))
            throw new ToolError("old_string and new_string are the same: nothing to change.");
        return switch (Documents.extension(f.getFileName().toString())) {
            case "docx", "pptx" ->
                    new DocumentChanges(context)
                            .edit(f, wanted, replacement, a.flag("replace_all"));
            case "xlsx" -> throw new ToolError("Use Cells to change an .xlsx workbook.");
            case "pdf" ->
                    throw new ToolError(
                            "The text inside a PDF cannot be changed. Make a new PDF with Write, or"
                                    + " change the document the PDF was made from.");
            default -> text(f, wanted, replacement, a.flag("replace_all"));
        };
    }

    private ToolResult text(Path f, String wanted, String replacement, boolean all)
            throws IOException {
        TextFile t = ToolContext.editable(f);
        if (t == null)
            throw new ToolError(
                    "This is a binary or a very large file; it cannot be edited as text.");
        TextReplacement r = TextReplacement.of(t.text(), wanted, replacement, all);
        context.changes().before(f);
        t.write(f, r.text());
        context.changes().changed(f);
        String said =
                "Edited "
                        + context.paths().label(f)
                        + (r.count() > 1 ? " (" + r.count() + " replacements)" : "")
                        + ". The changed part now looks like this:\n"
                        + r.around();
        return ToolResult.changed(said, Diff.of(t.text(), r.text(), Diff.SHOWN));
    }
}
