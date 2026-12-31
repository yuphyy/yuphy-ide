// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.document.Documents;
import yuphy.engine.material.ReadRequest;
import yuphy.engine.material.SourceRef;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Shows a file: a text with numbers of lines, the words of a document, a picture. */
final class ReadTool implements Tool {
    private static final Set<String> IMAGES = Set.of(".png", ".jpg", ".jpeg", ".gif", ".webp");
    private static final int MAX_LINES = 2000;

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
        context.cancel().check();
        Path f = context.paths().readFile(a.required("file_path", "path"));
        if (Files.isDirectory(f)) {
            if (context.reads.link(f) != null) throw SourceRef.changed();
            return folder(f);
        }
        if (ProjectPaths.secret(f))
            throw new ToolError(
                    Lang.t(
                            "The contents of this secret file are hidden.",
                            "Содержимое секретного файла скрыто."));
        if (!Files.isRegularFile(f))
            throw new ToolError("File not found: " + Texts.slashes(f) + context.paths().similar(f));
        var link = context.reads.link(f);
        int from = Math.max(1, a.number(link == null ? 1 : link.first(), "offset"));
        int to = link == null ? Integer.MAX_VALUE : link.last();
        if (link != null && (from < link.first() || from > to)) throw SourceRef.denied();
        String name = f.getFileName().toString();
        if (IMAGES.contains(Texts.extension(name))) {
            if (link != null && link.limited()) throw SourceRef.denied();
            return image(f);
        }
        boolean document = Documents.canRead(name);
        if (!document && Files.size(f) > ToolContext.MAX_TEXT_FILE)
            throw new ToolError("The file is larger than 20 MB. Use Grep to find the needed part.");
        SourceRef source =
                context.reads.file(f, from, document ? Long.MAX_VALUE : ToolContext.MAX_TEXT_FILE);
        var request =
                new ReadRequest(
                        source,
                        source.owner(),
                        ReadRequest.Range.lines(from, to),
                        ReadRequest.Purpose.TOOL,
                        "Read",
                        "",
                        Math.max(1, Math.min(MAX_LINES, a.number(MAX_LINES, "limit"))),
                        context.maxOutput(),
                        0,
                        context.cancel(),
                        () ->
                                context.allows(
                                        yuphy.engine.api.CapabilityPolicy.Effect.READ_PROJECT));
        var report = request.pull(null);
        context.cancel().check();
        if (report.status() == ReadRequest.Status.UNAVAILABLE
                && from > report.total()
                && report.total() > 0)
            throw new ToolError("The file has only " + report.total() + " lines.");
        if (report.block() == null) throw new ToolError(report.reason());
        context.reads.remember(source, report.block().location().diskVersion());
        context.changes().read(f);
        if (report.total() == 0)
            return ToolResult.ok("(the file is empty)", Lang.t("empty", "пустой"));
        int last = report.block().location().last();
        String total =
                report.unknownCoverage() ? "?" : Integer.toString(Math.min(to, report.total()));
        String text = report.block().text();
        if (report.next() != null)
            text +=
                    "(lines "
                            + from
                            + "–"
                            + last
                            + " of "
                            + total
                            + "; continue with offset="
                            + report.next().line()
                            + ")\n";
        String note =
                from > 1 || report.next() != null
                        ? from + "–" + last + Lang.t(" of ", " из ") + total
                        : "";
        return ToolResult.ok(text, note);
    }

    private ToolResult image(Path f) throws IOException {
        if (!context.config().vision())
            throw new ToolError(
                    "This is an image. The current model cannot see images; tell the user about it"
                            + " if the image matters.");
        if (Files.size(f) > ToolContext.MAX_IMAGE)
            throw new ToolError("The image is larger than 8 MB.");
        context.reads.image(context.reads.file(f, 1, ToolContext.MAX_IMAGE));
        return new ToolResult("The image is shown in the next message.", false, "", "", f);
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
