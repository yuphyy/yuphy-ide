// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.file.GlobPattern;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds files by a pattern of names. */
final class GlobTool implements Tool {
    private static final int MAX_FOUND = 5000;
    private static final int MAX_SHOWN = 200;

    private final ToolContext context;

    GlobTool(ToolContext context) {
        this.context = context;
    }

    @Override
    public Effect effect() {
        return Effect.NOTHING;
    }

    @Override
    public String name() {
        return "Glob";
    }

    @Override
    public boolean offered() {
        return !context.project().talk();
    }

    @Override
    public JsonObject definition() {
        return ToolSchema.function(
                "Glob",
                "Finds files by a name pattern, for example **/*.java or src/**/Test*.kt. Newest"
                        + " files first. Skips build output, node_modules and .git.",
                ToolSchema.properties(
                        "pattern",
                        ToolSchema.property("string", "Glob pattern"),
                        "path",
                        ToolSchema.property(
                                "string", "Folder to search in; the project root by default")),
                "pattern");
    }

    @Override
    public CallView view(ToolArguments a) {
        return new CallView(
                Lang.t("Find files", "Поиск файлов"), Texts.orEmpty(a.text("pattern")), name());
    }

    @Override
    public String working() {
        return Lang.t("Searching the project…", "Ищет в проекте…");
    }

    @Override
    public ToolResult run(ToolArguments a) throws IOException {
        String pattern = a.required("pattern");
        Path root = context.paths().searchRoot(a);
        if (Files.isRegularFile(root)) root = root.getParent();
        // an absolute pattern is searched from the folder before its first wildcard
        if (pattern.startsWith("/") || pattern.matches("[A-Za-z]:[\\\\/].*")) {
            Matcher m = Pattern.compile("^([^*?\\[{]*)/(.*)$").matcher(pattern.replace('\\', '/'));
            if (m.matches()
                    && !m.group(1).isEmpty()
                    && Files.isDirectory(context.paths().resolve(m.group(1)))) {
                root = context.paths().readable(m.group(1));
                pattern = m.group(2);
            }
        }
        List<Path> found = find(root, compile(pattern));
        if (found.isEmpty())
            return ToolResult.ok("No files match " + pattern + ".", Lang.t("nothing", "ничего"));
        StringBuilder sb = new StringBuilder();
        for (Path f : newestFirst(found).stream().limit(MAX_SHOWN).toList())
            sb.append(context.paths().label(f)).append('\n');
        if (found.size() > MAX_SHOWN)
            sb.append("(showing ")
                    .append(MAX_SHOWN)
                    .append(" of ")
                    .append(found.size())
                    .append(": narrow the pattern)\n");
        return ToolResult.ok(sb.toString(), Lang.t("found: ", "найдено: ") + found.size());
    }

    static Pattern compile(String glob) {
        try {
            return GlobPattern.compile(glob);
        } catch (IllegalArgumentException e) {
            throw new ToolError(e.getMessage());
        }
    }

    private List<Path> find(Path root, Pattern pattern) throws IOException {
        List<Path> found = new ArrayList<>();
        context.files()
                .walk(
                        root,
                        f -> {
                            if (pattern.matcher(Texts.slashes(root.relativize(f))).matches())
                                found.add(f);
                            return found.size() < MAX_FOUND;
                        });
        return found;
    }

    private static List<Path> newestFirst(List<Path> files) {
        Map<Path, Long> time = new HashMap<>();
        for (Path f : files) time.put(f, modified(f));
        return files.stream()
                .sorted(
                        Comparator.comparing((Path f) -> time.get(f))
                                .reversed()
                                .thenComparing(Comparator.naturalOrder()))
                .toList();
    }

    private static long modified(Path f) {
        try {
            return Files.getLastModifiedTime(f).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }
}
