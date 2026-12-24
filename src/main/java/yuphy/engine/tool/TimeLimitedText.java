// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

/** Stops a regular expression that takes too long ("catastrophic backtracking"). */
final class TimeLimitedText implements CharSequence {
    private final CharSequence s;
    private final long until;
    private int reads;

    TimeLimitedText(CharSequence s, long until) {
        this.s = s;
        this.until = until;
    }

    @Override
    public int length() {
        return s.length();
    }

    @Override
    public char charAt(int i) {
        if ((++reads & 0xFFF) == 0 && System.currentTimeMillis() > until) {
            throw new ToolError(
                    "The search took too long. Simplify the regular expression or narrow the"
                            + " path.");
        }
        return s.charAt(i);
    }

    @Override
    public CharSequence subSequence(int from, int to) {
        return new TimeLimitedText(s.subSequence(from, to), until);
    }

    @Override
    public String toString() {
        return s.toString();
    }
}
