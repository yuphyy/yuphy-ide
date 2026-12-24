// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.testing;

/** Conditions of the tests; the message shows what was there instead. */
public final class Check {
    private Check() {}

    public static void check(boolean ok, Object what) {
        if (!ok) throw new AssertionError(String.valueOf(what));
    }

    public static void has(String s, String part) {
        check(s != null && s.contains(part), "expected «" + part + "» in: " + s);
    }

    public static void hasNot(String s, String part) {
        check(s != null && !s.contains(part), "unexpected «" + part + "» in: " + s);
    }

    public static void same(Object a, Object b) {
        check(a.equals(b), "expected «" + b + "», got «" + a + "»");
    }
}
