// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.document.Documents;
import yuphy.engine.document.office.WorkbookEditor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Changes cells of a workbook and adds rows to it. */
final class CellsTool implements Tool {
    private final ToolContext context;

    CellsTool(ToolContext context) {
        this.context = context;
    }

    @Override
    public String name() {
        return "Cells";
    }

    @Override
    public boolean offered() {
        return context.documents() && context.canEdit();
    }

    @Override
    public JsonObject definition() {
        return ToolSchema.function(
                "Cells",
                "Changes cells of an .xlsx workbook and adds rows to it. Formats, formulas and"
                    + " other sheets stay as they are. Read the file first: it shows the letters of"
                    + " columns and the numbers of rows.",
                ToolSchema.properties(
                        "file_path",
                        ToolSchema.property("string", "Path of the workbook"),
                        "sheet",
                        ToolSchema.property(
                                "string", "Name of the sheet; the first one by default"),
                        "cells",
                        ToolSchema.map(
                                "Cells to change, for example {\"B3\": \"120\", \"C4\":"
                                    + " \"=SUM(C1:C3)\", \"D5\": \"\"}. Numbers, dates and formulas"
                                    + " are recognized; an empty text clears the cell",
                                "The new value"),
                        "rows",
                        ToolSchema.list(
                                "Rows to add under the last one",
                                ToolSchema.list(
                                        "Values of the row, from column A",
                                        ToolSchema.property("string", "Value")))),
                "file_path");
    }

    @Override
    public CallView view(ToolArguments a) {
        return new CallView(
                Lang.t("Table", "Таблица"),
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
        String name = f.getFileName().toString();
        if (!Documents.extension(name).equals("xlsx"))
            throw new ToolError("Cells works only with .xlsx files.");
        if (!Files.isRegularFile(f))
            throw new ToolError(
                    "File not found: "
                            + shown
                            + context.paths().similar(f)
                            + " Use Write to make a new workbook.");
        JsonElement cells = a.json("cells"), rows = a.json("rows");
        byte[] before = Files.readAllBytes(f);
        WorkbookEditor.Changed c;
        try {
            c =
                    WorkbookEditor.change(
                            before,
                            a.text("sheet"),
                            cells != null && cells.isJsonObject() ? cells.getAsJsonObject() : null,
                            rows != null && rows.isJsonArray() ? rows.getAsJsonArray() : null);
        } catch (IOException | RuntimeException e) {
            throw new ToolError("The workbook was not changed: " + e.getMessage());
        }
        String said =
                "Changed "
                        + c.count()
                        + " cell(s) in "
                        + context.paths().label(f)
                        + ". Excel will count the formulas when it opens the file.";
        return new DocumentChanges(context)
                .save(f, c.data(), DocumentChanges.words(before, name), said);
    }
}
