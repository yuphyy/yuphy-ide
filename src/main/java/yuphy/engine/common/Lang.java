// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.common;

/**
 * The language of messages for the user. Both texts stand side by side in the code, so none can be
 * forgotten.
 */
public final class Lang {
    private static final char BOTH = '\u0001';
    private static volatile boolean russian = true;

    private Lang() {}

    /** "ru" or "en". */
    public static void set(String code) {
        russian = "ru".equals(code);
    }

    public static boolean russian() {
        return russian;
    }

    public static String t(String en, String ru) {
        return russian ? ru : en;
    }

    /** Both texts in one constant; {@link #pick} chooses when it is shown. */
    public static String both(String en, String ru) {
        return en + BOTH + ru;
    }

    /** A saved reply can be in either language, independent of the current interface. */
    public static boolean matches(String pair, String word) {
        int i = pair.indexOf(BOTH);
        return i < 0
                ? pair.equalsIgnoreCase(word)
                : pair.substring(0, i).equalsIgnoreCase(word)
                        || pair.substring(i + 1).equalsIgnoreCase(word);
    }

    /** A diagnostic from the OS or a CLI may use either language regardless of the UI. */
    public static boolean contains(String pair, String text) {
        int i = pair.indexOf(BOTH);
        return i < 0
                ? text.contains(pair)
                : text.contains(pair.substring(0, i)) || text.contains(pair.substring(i + 1));
    }

    /** The tool protocol stays in English independently of the UI language. */
    public static String english(String pair) {
        int i = pair.indexOf(BOTH);
        return i < 0 ? pair : pair.substring(0, i);
    }

    public static String pick(String s) {
        int i = s.indexOf(BOTH);
        return i < 0 ? s : russian ? s.substring(i + 1) : s.substring(0, i);
    }
}
