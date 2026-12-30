// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.file.TextFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Searches the contents of files. */
final class GrepTool implements Tool {
    private static final long MAX_FILE = 5L * 1024 * 1024;
    private static final long MAX_MILLIS = 60_000;
    private static final int MAX_LINE = 400;

    private final ToolContext context;

    GrepTool(ToolContext context) {
        this.context = context;
    }

    @Override
    public Effect effect() {
        return Effect.NOTHING;
    }

    @Override
    public String name() {
        return "Grep";
    }

    @Override
    public boolean offered() {
        return !context.project().talk();
    }

    @Override
    public JsonObject definition() {
        return ToolSchema.function(
                "Grep",
                "Searches the contents of files with a regular expression (Java syntax). "
                        + "Skips binary files, build output, node_modules and .git.",
                ToolSchema.properties(
                        "pattern",
                        ToolSchema.property("string", "Regular expression, matched line by line"),
                        "path",
                        ToolSchema.property(
                                "string",
                                "File or folder to search in; the project root by default"),
                        "glob",
                        ToolSchema.property(
                                "string", "Only files that match this pattern, for example *.java"),
                        "ignore_case",
                        ToolSchema.property("boolean", "Ignore letter case"),
                        "context",
                        ToolSchema.property("integer", "Lines to show around each match"),
                        "output_mode",
                        ToolSchema.choice(
                                "content (matching lines, default), files (only paths) or count"
                                        + " (matches per file)",
                                List.of("content", "files", "count")),
                        "head_limit",
                        ToolSchema.property(
                                "integer", "Maximum number of matches or files, 100 by default")),
                "pattern");
    }

    @Override
    public CallView view(ToolArguments a) {
        return new CallView(
                Lang.t("Search", "Поиск в коде"), Texts.orEmpty(a.text("pattern")), name());
    }

    @Override
    public String working() {
        return Lang.t("Searching the project…", "Ищет в проекте…");
    }

    @Override
    public ToolResult run(ToolArguments a) throws IOException {
        Path root = context.paths().searchRoot(a);
        Search search = new Search(pattern(a), a);
        if (Files.isRegularFile(root)) search.file(root, root.getParent());
        else context.files().walk(root, f -> search.file(f, root));
        return search.result();
    }

    private static Pattern pattern(ToolArguments a) {
        try {
            return Pattern.compile(
                    a.required("pattern"),
                    a.flag("ignore_case", "-i")
                            ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
                            : 0);
        } catch (PatternSyntaxException e) {
            throw new ToolError(
                    "Invalid regular expression: "
                            + e.getDescription()
                            + ". Escape special characters with \\.");
        }
    }

    private enum Mode {
        LINES,
        FILES,
        COUNTS
    }

    /** One search: what has been found so far and when to stop. */
    private final class Search {
        private final Pattern pattern;
        private final Pattern names;
        private final Mode mode;
        private final int limit;
        private final int around;
        private final long until = System.currentTimeMillis() + MAX_MILLIS;
        private final StringBuilder out = new StringBuilder();
        private int matches;
        private int files;
        private boolean cut;

        Search(Pattern pattern, ToolArguments a) {
            this.pattern = pattern;
            String glob = a.text("glob", "include"), wanted = Texts.orEmpty(a.text("output_mode"));
            this.names = glob == null || glob.isBlank() ? null : GlobTool.compile(glob);
            this.mode =
                    wanted.startsWith("files")
                            ? Mode.FILES
                            : wanted.equals("count") ? Mode.COUNTS : Mode.LINES;
            this.limit = Math.max(1, Math.min(1000, a.number(100, "head_limit")));
            this.around = Math.max(0, Math.min(20, a.number(0, "context", "-C")));
        }

        /** False when there is enough. */
        boolean file(Path f, Path root) throws IOException {
            if (names != null && !names.matcher(Texts.slashes(root.relativize(f))).matches())
                return true;
            if (Files.size(f) > MAX_FILE || ProjectPaths.secret(f)) return true;
            if (System.currentTimeMillis() > until) {
                cut = true;
                return false;
            }
            String text = textOf(f);
            if (text != null) lines(f, Secrecy.mask(text).split("\n", -1));
            return !cut;
        }

        private String textOf(Path f) {
            try {
                TextFile t = TextFile.read(f);
                return t == null ? null : t.text();
            } catch (IOException e) {
                return null;
            }
        }

        private void lines(Path f, String[] lines) {
            int inThisFile = 0, shownTo = 0; // shownTo: number of the last shown line
            for (int i = 0; i < lines.length && !cut; i++) {
                if (!pattern.matcher(new TimeLimitedText(lines[i], until)).find()) continue;
                inThisFile++;
                matches++;
                if (mode == Mode.FILES) break;
                if (mode == Mode.COUNTS) continue;
                shownTo = show(f, lines, i, shownTo);
                cut = matches >= limit || out.length() > context.maxOutput();
            }
            if (inThisFile == 0) return;
            files++;
            if (mode == Mode.LINES) return;
            out.append(context.paths().label(f))
                    .append(mode == Mode.COUNTS ? ": " + inThisFile : "")
                    .append('\n');
            if (files >= limit) cut = true;
        }

        /**
         * A match with the lines around it that are not shown yet; returns the new number of the
         * last shown line.
         */
        private int show(Path f, String[] lines, int match, int shownTo) {
            int from = Math.max(shownTo, match - around),
                    to = Math.min(lines.length - 1, match + around);
            if (around > 0 && shownTo > 0 && from > shownTo) out.append("--\n");
            for (int k = from; k <= to; k++) {
                char mark = k == match ? ':' : '-';
                out.append(context.paths().label(f))
                        .append(mark)
                        .append(k + 1)
                        .append(mark)
                        .append(Texts.cutEnd(lines[k], MAX_LINE))
                        .append('\n');
            }
            return to + 1;
        }

        ToolResult result() {
            if (matches == 0) return ToolResult.ok("No matches.", Lang.t("nothing", "ничего"));
            if (cut)
                out.append("(there may be more matches: narrow the search or raise head_limit)\n");
            String note =
                    mode == Mode.LINES
                            ? Lang.t("matches: ", "совпадений: ") + matches
                            : Lang.t("files: ", "файлов: ") + files;
            return ToolResult.ok(out.toString(), note + (cut ? "+" : ""));
        }
    }
}
