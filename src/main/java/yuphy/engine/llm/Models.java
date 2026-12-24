// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Models offered in the chat: the one from the settings and the additional ones. */
public final class Models {
    public record Option(String id, String label) {}

    private Models() {}

    /**
     * Any text without spaces and control characters: gpt://folder/model/latest, vendor/model:tag,
     * model-name.
     */
    public static boolean valid(String id) {
        if (id == null || id.isEmpty() || id.length() > 300) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c <= ' ' || c == 0x7f || c == '"' || c == '\\' || Character.isWhitespace(c))
                return false;
        }
        return true;
    }

    /** The main model followed by the ones from the settings ("uri" or "uri | label" per line). */
    public static List<Option> all(String main, String extra) {
        List<Option> list = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String m = main == null ? "" : main.trim();
        if (valid(m) && seen.add(m)) list.add(new Option(m, label(m)));
        if (extra == null) return list;
        for (String line : extra.split("\\R")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            String id = t, label = null;
            int bar = t.indexOf('|');
            if (bar >= 0) {
                id = t.substring(0, bar).trim();
                label = t.substring(bar + 1).trim();
            }
            if (!valid(id)) continue;
            String shown = label == null || label.isEmpty() ? label(id) : label;
            if (seen.add(id)) {
                list.add(new Option(id, shown));
            } else if (id.equals(m) && label != null && !label.isEmpty()) {
                list.set(0, new Option(id, label)); // a label for the main model
            }
        }
        return list;
    }

    /** "gpt://b1g0abc/yandexgpt/latest" → "yandexgpt", "openai/gpt-5.2" → "gpt-5.2". */
    public static String label(String id) {
        if (id == null) return "";
        String s = id.replaceFirst("^[a-z]+://[^/]+/", "").replaceFirst("/latest$", "");
        int slash = s.lastIndexOf('/');
        // "vendor/model" loses the vendor; "yandexgpt/rc" keeps its branch
        if (slash > 0 && !id.contains("://")) s = s.substring(slash + 1);
        return s.isEmpty() ? id : s;
    }
}
