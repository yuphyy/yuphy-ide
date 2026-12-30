// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.document.Documents;
import yuphy.engine.file.TextFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Shows a file: a text with numbers of lines, the words of a document, a picture. */
final class ReadTool implements Tool {
    private static final Set<String> IMAGES = Set.of(".png", ".jpg", ".jpeg", ".gif", ".webp");
    private static final int MAX_LINES = 2000;
    private static final int MAX_LINE = 2000;

    private final ToolContext context;

    ReadTool(ToolContext context) {
        this.context = context;
    }

    @Override
    public Effect effect() {
        return Effect.NOTHING;
    }

    @Override
    public String name() {
        return "Read";
    }

    @Override
    public JsonObject definition() {
        return ToolSchema.function(
                "Read",
                "Reads a file and returns its text with line numbers. Reads up to "
                        + MAX_LINES
                        + " lines at once; use offset and limit for longer files."
                        + (context.config().vision()
                                ? " Also shows images (png, jpg, gif, webp)."
                                : ""),
                ToolSchema.properties(
                        "file_path",
                        ToolSchema.property(
                                "string",
                                "Path of the file, relative to the project root or absolute"),
                        "offset",
                        ToolSchema.property("integer", "Line number to start from (1-based)"),
                        "limit",
                        ToolSchema.property("integer", "How many lines to read")),
                "file_path");
    }

    @Override
    public CallView view(ToolArguments a) {
        return new CallView(
                Lang.t("Read", "Чтение"),
                context.paths().shown(a.text("file_path", "path")),
                name());
    }

    @Override
    public String working() {
        return Lang.t("Reading…", "Читает…");
    }

    @Override
    public ToolResult run(ToolArguments a) throws IOException {
        Path f = context.paths().readable(a.required("file_path", "path"));
        if (Files.isDirectory(f)) return folder(f);
        if (ProjectPaths.secret(f))
            throw new ToolError(
                    Lang.t(
                            "The contents of this secret file are hidden.",
                            "Содержимое секретного файла скрыто."));
        if (!Files.isRegularFile(f))
            throw new ToolError("File not found: " + Texts.slashes(f) + context.paths().similar(f));
        if (IMAGES.contains(Texts.extension(f.getFileName().toString()))) return image(f);
        String text = Secrecy.mask(text(f));
        context.changes().read(f);
        return lines(
                text,
                Math.max(1, a.number(1, "offset")),
                Math.max(1, Math.min(MAX_LINES, a.number(MAX_LINES, "limit"))));
    }

    private ToolResult image(Path f) throws IOException {
        if (!context.config().vision())
            throw new ToolError(
                    "This is an image. The current model cannot see images; tell the user about it"
                            + " if the image matters.");
        if (Files.size(f) > ToolContext.MAX_IMAGE)
            throw new ToolError("The image is larger than 8 MB.");
        return new ToolResult("The image is shown in the next message.", false, "", "", f);
    }

    private static String text(Path f) throws IOException {
        String name = f.getFileName().toString();
        if (Documents.canRead(name)) {
            try {
                return Documents.text(f, name);
            } catch (IOException | RuntimeException e) {
                throw new ToolError("Could not read the document: " + e.getMessage());
            }
        }
        if (Files.size(f) > ToolContext.MAX_TEXT_FILE)
            throw new ToolError("The file is larger than 20 MB. Use Grep to find the needed part.");
        TextFile t = TextFile.read(f);
        if (t == null)
            throw new ToolError(
                    "This is a binary file ("
                            + Files.size(f)
                            + " bytes); it cannot be shown as text.");
        return t.text();
    }

    private ToolResult lines(String text, int from, int limit) {
        String[] lines = text.split("\n", -1);
        int total =
                lines.length > 0 && lines[lines.length - 1].isEmpty()
                        ? lines.length - 1
                        : lines.length;
        if (total == 0) return ToolResult.ok("(the file is empty)", Lang.t("empty", "пустой"));
        if (from > total) throw new ToolError("The file has only " + total + " lines.");
        StringBuilder sb = new StringBuilder();
        int i = from;
        for (; i <= total && i < from + limit && sb.length() < context.maxOutput(); i++) {
            String l = lines[i - 1];
            if (l.length() > MAX_LINE) l = l.substring(0, MAX_LINE) + "… (line cut)";
            sb.append(String.format(Locale.ROOT, "%6d\t%s\n", i, l));
        }
        boolean part = from > 1 || i <= total;
        if (i <= total)
            sb.append("(lines ")
                    .append(from)
                    .append('–')
                    .append(i - 1)
                    .append(" of ")
                    .append(total)
                    .append("; continue with offset=")
                    .append(i)
                    .append(")\n");
        return ToolResult.ok(
                sb.toString(), part ? from + "–" + (i - 1) + Lang.t(" of ", " из ") + total : "");
    }

    private static ToolResult folder(Path dir) throws IOException {
        List<String> names = new ArrayList<>();
        try (var s = Files.list(dir)) {
            s.sorted()
                    .limit(300)
                    .forEach(p -> names.add(p.getFileName() + (Files.isDirectory(p) ? "/" : "")));
        }
        return ToolResult.ok(
                "This is a folder. It contains:\n" + String.join("\n", names),
                Lang.t("folder", "папка"));
    }
}
