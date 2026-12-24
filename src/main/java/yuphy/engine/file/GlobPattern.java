// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.file;

import yuphy.engine.common.Platform;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Patterns of names of files such as {@code src/**&#47;*.java}. */
public final class GlobPattern {
    private GlobPattern() {}

    /**
     * "**&#47;*.java" also matches files at the top; a pattern without "/" matches the file name
     * anywhere.
     */
    public static Pattern compile(String glob) {
        String g = glob.trim().replace('\\', '/');
        while (g.startsWith("./")) g = g.substring(2);
        if (g.startsWith("/")) g = g.substring(1);
        StringBuilder r = new StringBuilder(g.contains("/") ? "" : "(?:.*/)?");
        int braces = 0;
        for (int i = 0; i < g.length(); i++) {
            char c = g.charAt(i);
            switch (c) {
                case '*' -> {
                    if (i + 1 < g.length() && g.charAt(i + 1) == '*') {
                        boolean slash = i + 2 < g.length() && g.charAt(i + 2) == '/';
                        r.append(slash ? "(?:.*/)?" : ".*");
                        i += slash ? 2 : 1;
                    } else {
                        r.append("[^/]*");
                    }
                }
                case '?' -> r.append("[^/]");
                case '{' -> {
                    r.append("(?:");
                    braces++;
                }
                case '}' -> {
                    r.append(braces > 0 ? ")" : "\\}");
                    if (braces > 0) braces--;
                }
                case ',' -> r.append(braces > 0 ? "|" : ",");
                case '[' -> {
                    int close = g.indexOf(']', i + 2);
                    if (close < 0) {
                        r.append("\\[");
                    } else {
                        String set =
                                g.substring(i + 1, close)
                                        .replace("\\", "\\\\")
                                        .replace("[", "\\[")
                                        .replace("&&", "&\\&");
                        r.append('[')
                                .append(set.startsWith("!") ? "^" + set.substring(1) : set)
                                .append(']');
                        i = close;
                    }
                }
                default ->
                        r.append(
                                Character.isLetterOrDigit(c) || c == '/' || c == '_'
                                        ? String.valueOf(c)
                                        : "\\" + c);
            }
        }
        r.append(")".repeat(braces));
        try {
            return Pattern.compile(
                    r.toString(),
                    Platform.WINDOWS ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("Invalid glob pattern: " + glob);
        }
    }
}
