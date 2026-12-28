// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.commit;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.file.Diff;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A quick look at the added lines before a commit, without a model: secrets, marks of a conflict,
 * debugging leftovers, TODO.
 */
public final class CommitCheck {
    /** What was found. The first ones are the most serious. */
    public enum Kind {
        SECRET(Lang.both("looks like a secret", "похоже на секрет")),
        SECRET_FILE(
                Lang.both("a file that usually holds secrets", "файл, где обычно лежат секреты")),
        CONFLICT(Lang.both("an unresolved conflict", "неразрешённый конфликт")),
        DEBUG(Lang.both("possible debugging output", "возможный отладочный вывод")),
        CONSOLE(Lang.both("Check console output", "Проверьте вывод в консоль")),
        TODO(Lang.both("a new TODO", "новый TODO"));

        private final String text;

        Kind(String text) {
            this.text = text;
        }

        public String text() {
            return Lang.pick(text);
        }
    }

    /**
     * @param line 1-based, 0 for a whole file; {@code text} is empty for secrets, so that they are
     *     not shown or sent anywhere
     */
    public record Finding(Kind kind, String path, int line, String text) {}

    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(");
    private static final Pattern CONFLICT = Pattern.compile("^(<{7}|>{7}|\\|{7})( .*)?$");
    private static final Pattern TODO =
            Pattern.compile("(//|#|/\\*|\\*|<!--|--|;)\\s*.*\\b(TODO|FIXME|XXX|HACK)\\b");
    private static final Map<String, Pattern> DEBUG = new LinkedHashMap<>();

    static {
        DEBUG.put(
                "java",
                Pattern.compile(
                        "^\\s*(System\\.(out|err)\\.print|\\w+\\.printStackTrace\\(\\s*\\))"));
        DEBUG.put(
                "kt",
                Pattern.compile(
                        "^\\s*(println\\(|System\\.(out|err)\\.print|\\w+\\.printStackTrace\\(\\s*\\))"));
        Pattern js = Pattern.compile("^\\s*(console\\.(log|debug|trace)\\(|debugger\\b)");
        for (String e : List.of("js", "jsx", "ts", "tsx", "mjs", "vue", "svelte")) DEBUG.put(e, js);
        DEBUG.put(
                "py",
                Pattern.compile(
                        "^\\s*(breakpoint\\(\\)|import pdb|import ipdb|i?pdb\\.set_trace)"));
        DEBUG.put("php", Pattern.compile("^\\s*(var_dump\\(|dd\\(|print_r\\()"));
        DEBUG.put("go", Pattern.compile("^\\s*(spew\\.Dump\\()"));
        DEBUG.put("rb", Pattern.compile("^\\s*(binding\\.pry|byebug)\\b"));
        DEBUG.put("cs", Pattern.compile("^\\s*Debugger\\.(Break|Launch)\\("));
    }

    private CommitCheck() {}

    public static List<Finding> find(List<FileChange> changes) {
        List<Finding> out = new ArrayList<>();
        for (FileChange c : changes) {
            if (c.after() == null && !c.binary()) continue; // deleted
            if (Secrecy.isSecretFile(c.path())) {
                if (c.before() == null) out.add(new Finding(Kind.SECRET_FILE, c.path(), 0, ""));
                continue;
            }
            if (c.binary()) continue;
            String path = c.path().replace('\\', '/').toLowerCase(Locale.ROOT);
            boolean test =
                    path.matches(
                            "(.*/)?(test|tests|__tests__|testdata|fixtures?|examples?|spec)/.*|.*[._-](test|spec)\\.\\w+|.*tests?\\.(java|kt|cs)");
            Pattern debug = DEBUG.get(path.substring(path.lastIndexOf('.') + 1));
            boolean console = path.endsWith(".java") && MAIN.matcher(c.after()).find();
            for (Diff.Line l : Diff.added(nz(c.before()), nz(c.after()))) {
                String s = l.text().length() > 2000 ? l.text().substring(0, 2000) : l.text();
                Kind k =
                        Secrecy.isSecretLine(s, test)
                                ? Kind.SECRET
                                : CONFLICT.matcher(s).matches()
                                        ? Kind.CONFLICT
                                        : !test && debug != null && debug.matcher(s).find()
                                                ? (console && s.stripLeading().startsWith("System.")
                                                        ? Kind.CONSOLE
                                                        : Kind.DEBUG)
                                                : TODO.matcher(s).find() ? Kind.TODO : null;
                if (k != null)
                    out.add(
                            new Finding(
                                    k, c.path(), l.number(), k == Kind.SECRET ? "" : s.strip()));
            }
        }
        out.sort(Comparator.comparing(Finding::kind));
        return out;
    }

    /** For the dialog: at most {@code max} lines, grouped by kind. */
    public static String describe(List<Finding> found, int max) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Kind k : Kind.values()) {
            List<Finding> of = found.stream().filter(f -> f.kind() == k).toList();
            for (Finding f : of) {
                if (n++ >= max) continue;
                sb.append("• ")
                        .append(f.path())
                        .append(f.line() > 0 ? ":" + f.line() : "")
                        .append(" — ")
                        .append(k.text());
                if (!f.text().isEmpty())
                    sb.append(": ")
                            .append(
                                    f.text().length() > 80
                                            ? f.text().substring(0, 80) + "…"
                                            : f.text());
                sb.append('\n');
            }
        }
        if (n > max) sb.append(Lang.t("…and more: ", "…и ещё ")).append(n - max).append('\n');
        return sb.toString().stripTrailing();
    }

    /** The chosen changes as a text with line numbers, for a review by the agent. */
    public static String diff(List<FileChange> changes) {
        StringBuilder sb =
                new StringBuilder(
                        "Changes chosen for the commit. Numbers are lines of the new version of a"
                                + " file.\n\n");
        for (FileChange c : changes) {
            sb.append("## ").append(c.path()).append(" (").append(c.what()).append(")\n");
            if (c.binary() || Secrecy.isSecretFile(c.path()))
                sb.append("(content is not shown)\n\n");
            else if (c.after() == null) sb.append('\n');
            else sb.append(Secrecy.mask(Diff.numbered(nz(c.before()), c.after()))).append("\n\n");
            if (sb.length() > 600_000) {
                sb.append("(the rest is cut: read the files)\n");
                break;
            }
        }
        return sb.toString();
    }

    private static String nz(String s) {
        return s == null ? "" : s.replace("\r\n", "\n");
    }
}
