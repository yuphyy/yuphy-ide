// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.content;

import yuphy.engine.document.content.Markdown.Run;

import java.util.ArrayList;
import java.util.List;

/** Finds bold and italic words, code and links inside a line. */
final class InlineParser {
    private static final String ESCAPED = "\\`*_{}[]()#+-.!|~<>";

    private final String s;

    /** The look of the text around, which the pieces inside keep. */
    private final Run style;

    private final List<Run> out;
    private final StringBuilder plain = new StringBuilder();
    private int at;

    private InlineParser(String text, Run style, List<Run> out) {
        this.s = text;
        this.style = style;
        this.out = out;
    }

    static List<Run> parse(String text) {
        List<Run> out = new ArrayList<>();
        new InlineParser(text, Run.PLAIN, out).run();
        return out;
    }

    private void run() {
        while (at < s.length())
            if (!(escaped() || code() || link() || address() || emphasis()))
                plain.append(s.charAt(at++));
        endPlain();
    }

    private void endPlain() {
        if (!plain.isEmpty()) out.add(style.withText(plain.toString()));
        plain.setLength(0);
    }

    /** Goes on with a text inside marks. */
    private void inside(int from, int to, Run look) {
        endPlain();
        new InlineParser(s.substring(from, to), look, out).run();
    }

    private boolean escaped() {
        if (s.charAt(at) != '\\' || at + 1 >= s.length() || ESCAPED.indexOf(s.charAt(at + 1)) < 0)
            return false;
        plain.append(s.charAt(at + 1));
        at += 2;
        return true;
    }

    private boolean code() {
        if (s.charAt(at) != '`') return false;
        int marks = 1;
        while (at + marks < s.length() && s.charAt(at + marks) == '`') marks++;
        int end = s.indexOf("`".repeat(marks), at + marks);
        if (end <= 0) return false;
        endPlain();
        String code = s.substring(at + marks, end);
        out.add(style.asCode().withText(marks > 1 ? code.strip() : code));
        at = end + marks;
        return true;
    }

    /** {@code [text](address)} */
    private boolean link() {
        if (s.charAt(at) != '[') return false;
        int close = s.indexOf("](", at), end = close > 0 ? s.indexOf(')', close) : -1;
        if (end <= 0 || s.substring(at + 1, close).indexOf('[') >= 0) return false;
        String address = s.substring(close + 2, end).strip().split("\\s")[0];
        inside(at + 1, close, style.linkedTo(address));
        at = end + 1;
        return true;
    }

    /** An address that stands in the text as it is. */
    private boolean address() {
        if (style.link() != null
                || !s.startsWith("https://", at) && !s.startsWith("http://", at)
                || at > 0 && Character.isLetterOrDigit(s.charAt(at - 1))) return false;
        int end = at;
        while (end < s.length()
                && !Character.isWhitespace(s.charAt(end))
                && "<>\"`".indexOf(s.charAt(end)) < 0) end++;
        while (end > at && ".,;:!?)*_".indexOf(s.charAt(end - 1)) >= 0) end--;
        endPlain();
        String address = s.substring(at, end);
        out.add(style.withText(address).linkedTo(address));
        at = end;
        return true;
    }

    private boolean emphasis() {
        String mark = mark();
        if (mark == null) return false;
        int from = at + mark.length(), end = opens(from) ? closing(from, mark) : -1;
        if (end <= 0) {
            plain.append(mark);
            at = from;
            return true;
        }
        inside(
                from,
                end,
                switch (mark) {
                    case "**", "__" -> style.asBold();
                    case "~~" -> style.asStrike();
                    default -> style.asItalic();
                });
        at = end + mark.length();
        return true;
    }

    private String mark() {
        for (String mark : List.of("**", "__", "~~", "*", "_"))
            if (s.startsWith(mark, at)) return mark;
        return null;
    }

    /** A mark before a space is a letter, and so is one in the middle of snake_case. */
    private boolean opens(int from) {
        boolean insideWord =
                s.charAt(at) == '_' && at > 0 && Character.isLetterOrDigit(s.charAt(at - 1));
        return !insideWord && from < s.length() && !Character.isWhitespace(s.charAt(from));
    }

    private int closing(int from, String mark) {
        for (int i = from; i < s.length(); i++) {
            if (s.charAt(i) == '`') {
                int end = s.indexOf('`', i + 1);
                if (end > 0) i = end;
                continue;
            }
            if (i == from || !s.startsWith(mark, i) || Character.isWhitespace(s.charAt(i - 1)))
                continue;
            if (mark.length() == 2 && is(i + 2, mark.charAt(0))) i++;
            int after = i + mark.length();
            if (mark.length() == 1 && is(after, mark.charAt(0))) {
                i++;
                continue;
            }
            if (mark.charAt(0) != '_'
                    || after >= s.length()
                    || !Character.isLetterOrDigit(s.charAt(after))) return i;
        }
        return -1;
    }

    private boolean is(int index, char c) {
        return index < s.length() && s.charAt(index) == c;
    }
}
