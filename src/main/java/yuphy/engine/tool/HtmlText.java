// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns a web page into a text that keeps headings, lists and tables. */
final class HtmlText {
    private HtmlText() {}

    static String of(String html) {
        String s =
                html.replaceAll("(?is)<!--.*?-->", "")
                        .replaceAll(
                                "(?is)<(script|style|noscript|svg|template|head)\\b[^>]*>.*?</\\1\\s*>",
                                " ");
        StringBuilder keep = new StringBuilder(); // line breaks inside <pre> are part of the code
        Matcher pre = Pattern.compile("(?is)<pre\\b.*?</pre>").matcher(s);
        while (pre.find())
            pre.appendReplacement(
                    keep,
                    Matcher.quoteReplacement(
                            pre.group()
                                    .replace("\r", "")
                                    .replace("\n", "\u0001")
                                    .replace(" ", "\u0002")));
        s = pre.appendTail(keep).toString();
        s = s.replaceAll("\\s+", " ");
        s =
                s.replaceAll("(?i)<h([1-6])[^>]*>", "\n\n# ")
                        .replaceAll("(?i)<li[^>]*>", "\n- ")
                        .replaceAll("(?i)<(br|hr)[^>]*>", "\n")
                        .replaceAll(
                                "(?i)</(p|div|section|article|header|footer|h[1-6]|ul|ol|table|pre|blockquote)>",
                                "\n")
                        .replaceAll("(?i)<(p|table|pre)\\b[^>]*>", "\n")
                        .replaceAll("(?i)</tr>", "\n")
                        .replaceAll("(?i)</t[dh]>", " | ")
                        .replaceAll("<[^>]+>", "");
        StringBuilder sb = new StringBuilder();
        Matcher m = Pattern.compile("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);").matcher(s);
        while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement(entity(m.group(1))));
        m.appendTail(sb);
        return sb.toString()
                .replace('\u00a0', ' ')
                .replaceAll("[ \\t]+", " ")
                .replaceAll(" ?\n ?", "\n")
                .replace('\u0001', '\n')
                .replace('\u0002', ' ')
                .replaceAll("\n{3,}", "\n\n");
    }

    private static String entity(String e) {
        try {
            if (e.startsWith("#x") || e.startsWith("#X"))
                return Character.toString(Integer.parseInt(e.substring(2), 16));
            if (e.startsWith("#")) return Character.toString(Integer.parseInt(e.substring(1)));
        } catch (IllegalArgumentException x) {
            return "";
        }
        return switch (e) {
            case "amp" -> "&";
            case "lt" -> "<";
            case "gt" -> ">";
            case "quot" -> "\"";
            case "apos" -> "'";
            case "nbsp" -> " ";
            case "mdash" -> "—";
            case "ndash" -> "–";
            case "laquo" -> "«";
            case "raquo" -> "»";
            case "hellip" -> "…";
            case "copy" -> "©";
            default -> "&" + e + ";";
        };
    }
}
