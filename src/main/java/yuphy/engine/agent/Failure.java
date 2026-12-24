// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Finds in the output of a program the part that tells why it has failed. */
public final class Failure {
    private static final int MAX = 14_000;
    private static final Pattern ANSI = Pattern.compile("\u001B\\[[0-9;?]*[A-Za-z]");
    private static final Pattern HEAD =
            Pattern.compile(
                    "^\\s*(Exception in thread .*|Caused by:"
                        + " .*|(\\[?[\\w-]+]?[\\s:]+)*([\\w$]+\\.)+[\\w$]*(Exception|Error|Throwable|Failure)\\b.*|\\w*(Error|Exception):"
                        + " .*)$");
    private static final Pattern FRAME =
            Pattern.compile(
                    "^\\s*(at .+|\\.\\.\\. \\d+ (more|common frames omitted)|Suppressed: .*)$");
    private static final Pattern LIBRARY =
            Pattern.compile(
                    "^\\s*at"
                        + " (app//|java\\.base/)?(java|javax|jdk|sun|com\\.sun|kotlin|kotlinx|scala|groovy|org\\.(springframework|junit|gradle|apache|hibernate|codehaus|testng|mockito|assertj|eclipse|jboss)|io\\.(netty|undertow|projectreactor)|reactor|com\\.(intellij|zaxxer|fasterxml)|worker\\.org)[./].*");
    private static final Pattern WORDS =
            Pattern.compile(
                    "(?i)(^|[^\\w.])(error|errors|failed|failure|fatal|panic|traceback|cannot|unresolved"
                        + " reference|command not found)\\b");

    private Failure() {}

    /**
     * @param selection what the user has selected; it wins when it is not empty
     * @param failed the program has ended with an error, so its last lines matter in any case
     * @return the part to look at, or null when nothing looks like a failure
     */
    public static String find(String output, String selection, boolean failed) {
        if (selection != null && !selection.isBlank()) return finish(lines(selection));
        List<String> all = lines(output == null ? "" : output);
        while (!all.isEmpty() && all.get(all.size() - 1).isBlank()) all.remove(all.size() - 1);
        int end = -1;
        for (int i = all.size() - 1; i >= 0 && end < 0; i--)
            if (FRAME.matcher(all.get(i)).matches() || HEAD.matcher(all.get(i)).matches()) end = i;
        if (end >= 0) {
            int start = end;
            while (start > 0 && part(all, start - 1)) start--;
            // Python writes the frames before the name of the error
            for (int i = start; i >= Math.max(0, start - 60); i--)
                if (all.get(i).startsWith("Traceback (most recent")) start = i;
            return finish(all.subList(Math.max(0, start - 12), Math.min(all.size(), end + 6)));
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            if (WORDS.matcher(all.get(i)).find())
                return finish(all.subList(Math.max(0, i - 40), Math.min(all.size(), i + 15)));
        }
        return failed && !all.isEmpty()
                ? finish(all.subList(Math.max(0, all.size() - 60), all.size()))
                : null;
    }

    /** A line of the same trace: a frame, a cause or a message of several lines above a frame. */
    private static boolean part(List<String> all, int i) {
        if (FRAME.matcher(all.get(i)).matches() || HEAD.matcher(all.get(i)).matches()) return true;
        for (int k = i - 1; k >= Math.max(0, i - 8); k--) {
            if (HEAD.matcher(all.get(k)).matches()) return true;
            if (FRAME.matcher(all.get(k)).matches()) return false;
        }
        return false;
    }

    private static List<String> lines(String s) {
        String clean =
                ANSI.matcher(s.length() > 4_000_000 ? s.substring(s.length() - 4_000_000) : s)
                        .replaceAll("")
                        .replace("\r\n", "\n")
                        .replace('\r', '\n');
        return new ArrayList<>(List.of(clean.split("\n", -1)));
    }

    /** Folds frames of libraries: the ones of the project tell more. */
    private static String finish(List<String> part) {
        List<String> out = new ArrayList<>();
        int run = 0, hidden = 0;
        for (String l : part) {
            boolean library = LIBRARY.matcher(l).matches();
            run = library ? run + 1 : 0;
            if (library && run > 4) {
                hidden++;
                continue;
            }
            if (hidden > 0) out.add("\t… " + hidden + " frames of libraries");
            hidden = 0;
            out.add(l.length() > 1500 ? l.substring(0, 1500) + "…" : l);
        }
        if (hidden > 0) out.add("\t… " + hidden + " frames of libraries");
        return Texts.cutMiddle(Secrecy.mask(String.join("\n", out)).strip(), MAX);
    }

    /** The message for the chat. */
    public static String question(String name, boolean test, String part) {
        String fence = part.contains("```") ? "~~~~" : "```";
        return (test
                        ? Lang.t(
                                "Find out why the test “" + name + "” failed. ",
                                "Разберись, почему упал тест «" + name + "». ")
                        : Lang.t("Find out why this run failed", "Разберись, почему упал запуск")
                                + (name == null || name.isBlank()
                                        ? ""
                                        : Lang.t(" “" + name + "”", " «" + name + "»"))
                                + ". ")
                + Lang.t(
                        "Find the cause in the code and explain it in plain words. If the mistake"
                                + " is in our code, fix it",
                        "Найди причину в коде и объясни её простыми словами. Если ошибка в нашем"
                                + " коде, исправь её")
                + (test
                        ? Lang.t(
                                "; if it is unclear whether the test or the code is right, ask"
                                        + " first",
                                "; если непонятно, что верно, тест или код, сначала спроси")
                        : "")
                + ".\n\n"
                + fence
                + "text\n"
                + part
                + "\n"
                + fence;
    }
}
