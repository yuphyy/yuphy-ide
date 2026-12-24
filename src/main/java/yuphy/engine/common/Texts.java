// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.common;

import java.nio.file.Path;
import java.util.Locale;

/** Small operations on texts, paths and names of files. */
public final class Texts {
    private Texts() {}

    public static String orEmpty(String s) {
        return s == null ? "" : s;
    }

    /** Cuts out the middle: errors are usually at the end, the reason often at the beginning. */
    public static String cutMiddle(String s, int max) {
        if (s.length() <= max) return s;
        int head = max / 3, tail = max - head;
        return s.substring(0, head)
                + "\n[… "
                + (s.length() - max)
                + " characters cut …]\n"
                + s.substring(s.length() - tail);
    }

    /** The beginning of a text that does not fit. */
    public static String cutEnd(String s, int max) {
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }

    /** A path as it is written in projects: with "/" on every system. */
    public static String slashes(Path p) {
        return p.toString().replace('\\', '/');
    }

    /** ".txt" in small letters, or an empty string. */
    public static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? "" : name.substring(dot).toLowerCase(Locale.ROOT);
    }

    /** "3 min 5 s" */
    public static String duration(long millis) {
        long seconds = Math.max(1, millis / 1000);
        return seconds < 60
                ? seconds + Lang.t(" s", " с")
                : seconds / 60 + Lang.t(" min ", " мин ") + seconds % 60 + Lang.t(" s", " с");
    }
}
