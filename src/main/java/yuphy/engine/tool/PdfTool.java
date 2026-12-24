// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.document.Documents;
import yuphy.engine.document.pdf.PdfDocuments;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Makes a PDF from pages of others and fills in forms. */
final class PdfTool implements Tool {
    private final ToolContext context;

    PdfTool(ToolContext context) {
        this.context = context;
    }

    @Override
    public String name() {
        return "Pdf";
    }

    @Override
    public boolean offered() {
        return context.documents() && context.canEdit();
    }

    @Override
    public JsonObject definition() {
        return ToolSchema.function(
                "Pdf",
                "Makes a PDF from pages of other PDFs: joins, splits, reorders, turns them. Or"
                        + " fills in the form of a PDF. Give parts, or form with fields.",
                ToolSchema.properties(
                        "file_path",
                        ToolSchema.property("string", "Path of the PDF to make"),
                        "parts",
                        ToolSchema.list(
                                "What the new PDF consists of, in order",
                                ToolSchema.object(
                                        ToolSchema.properties(
                                                "file",
                                                        ToolSchema.property(
                                                                "string", "Path of a PDF"),
                                                "pages",
                                                        ToolSchema.property(
                                                                "string",
                                                                "Pages like 1-3,5; all by default"),
                                                "rotate",
                                                        ToolSchema.property(
                                                                "integer",
                                                                "Turn clockwise by 90, 180 or 270"
                                                                        + " degrees")),
                                        "file")),
                        "form",
                        ToolSchema.property(
                                "string", "Path of a PDF with a form; Read shows its fields"),
                        "fields",
                        ToolSchema.map(
                                "Names of fields and what to write into them",
                                "Text; true or false for a check box")),
                "file_path");
    }

    @Override
    public CallView view(ToolArguments a) {
        return new CallView("PDF", context.paths().shown(a.text("file_path", "path")), name());
    }

    @Override
    public Effect effect() {
        return Effect.FILES;
    }

    @Override
    public String working() {
        return Lang.t("Editing a file…", "Правит файл…");
    }

    @Override
    public ToolResult run(ToolArguments a) throws IOException {
        context.requireEditing();
        Path f = context.paths().writable(a.required("file_path", "path"));
        String name = f.getFileName().toString(), form = a.text("form");
        if (!Documents.extension(name).equals("pdf"))
            throw new ToolError("file_path must end with .pdf.");
        byte[] made;
        try {
            made =
                    form == null || form.isBlank()
                            ? assemble(a.json("parts"))
                            : fill(context.paths().existing(form), a.json("fields"));
        } catch (IOException e) {
            throw new ToolError("The PDF was not made: " + e.getMessage());
        }
        String old =
                Files.isRegularFile(f) ? DocumentChanges.words(Files.readAllBytes(f), name) : "";
        return new DocumentChanges(context)
                .save(f, made, old, "Saved " + context.paths().label(f) + ".");
    }

    private static byte[] fill(Path form, JsonElement fields) throws IOException {
        if (fields == null || !fields.isJsonObject())
            throw new ToolError("Give fields to fill in.");
        Map<String, String> values = new LinkedHashMap<>();
        fields.getAsJsonObject()
                .entrySet()
                .forEach(e ->
                        values.put(
                                e.getKey(),
                                e.getValue().isJsonPrimitive() ? e.getValue().getAsString() : ""));
        return PdfDocuments.fill(form, values);
    }

    private byte[] assemble(JsonElement parts) throws IOException {
        if (parts == null || !parts.isJsonArray() || parts.getAsJsonArray().isEmpty())
            throw new ToolError(
                    "Give parts: a list like [{\"file\": \"a.pdf\", \"pages\": \"1-3\"}].");
        List<PdfDocuments.Part> all = new ArrayList<>();
        for (JsonElement e : parts.getAsJsonArray()) {
            ToolArguments p =
                    new ToolArguments(e.isJsonObject() ? e.getAsJsonObject() : new JsonObject());
            all.add(
                    new PdfDocuments.Part(
                            context.paths().existing(p.required("file", "path", "file_path")),
                            pages(p.text("pages")),
                            p.number(0, "rotate")));
        }
        return PdfDocuments.assemble(all);
    }

    /** "1-3,5" */
    private static List<Integer> pages(String s) {
        if (s == null || s.isBlank() || s.strip().equalsIgnoreCase("all")) return null;
        List<Integer> out = new ArrayList<>();
        for (String part : s.split("[,;\\s]+")) {
            Matcher m = Pattern.compile("(\\d{1,5})(?:[-–](\\d{1,5}))?").matcher(part);
            if (part.isEmpty()) continue;
            if (!m.matches()) throw new ToolError("Pages are written like 1-3,5.");
            int from = Integer.parseInt(m.group(1)),
                    to = m.group(2) == null ? from : Integer.parseInt(m.group(2));
            for (int i = from; from <= to ? i <= to : i >= to; i += from <= to ? 1 : -1) out.add(i);
        }
        return out;
    }
}
