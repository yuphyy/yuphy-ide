// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Headers that repeat a part of a request, so that a proxy in front of a server can tell calls from
 * each other.
 */
final class ToolHeaders {
    private ToolHeaders() {}

    /**
     * Marks of the parameters that go into headers: name of the header → path in the arguments.
     *
     * @throws IllegalArgumentException when a mark is wrong; the specification forbids to use such
     *     a tool
     */
    static Map<String, List<String>> marked(JsonObject schema) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        collect(schema, new ArrayList<>(), out, true);
        return out;
    }

    /**
     * Finds "x-mcp-header" marks: they are allowed only on simple parameters reached through
     * "properties".
     */
    private static void collect(
            JsonElement e, List<String> path, Map<String, List<String>> out, boolean reachable) {
        if (e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) collect(x, path, out, false);
            return;
        }
        if (!e.isJsonObject()) return;
        JsonObject o = e.getAsJsonObject();
        JsonElement mark = o.get("x-mcp-header");
        if (mark != null) {
            String h = mark.isJsonPrimitive() ? mark.getAsString() : "";
            String type =
                    o.has("type") && o.get("type").isJsonPrimitive()
                            ? o.get("type").getAsString()
                            : "";
            if (!reachable
                    || path.isEmpty()
                    || !h.matches("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
                    || !Set.of("string", "integer", "boolean").contains(type)
                    || out.keySet().stream().anyMatch(h::equalsIgnoreCase)) {
                throw new IllegalArgumentException("bad x-mcp-header " + mark);
            }
            out.put(h, List.copyOf(path));
        }
        for (Map.Entry<String, JsonElement> x : o.entrySet()) {
            if (x.getKey().equals("properties") && x.getValue().isJsonObject()) {
                for (Map.Entry<String, JsonElement> p : x.getValue().getAsJsonObject().entrySet()) {
                    List<String> next = new ArrayList<>(path);
                    next.add(p.getKey());
                    collect(p.getValue(), next, out, reachable);
                }
            } else if (x.getValue().isJsonObject() || x.getValue().isJsonArray()) {
                collect(x.getValue(), path, out, false);
            }
        }
    }

    /** Headers the new protocol repeats from the body; the old one has none of them. */
    static Map<String, String> of(JsonObject request, Map<String, List<String>> marked) {
        Map<String, String> h = new LinkedHashMap<>();
        JsonObject p = McpMessages.object(request, "params");
        if (!p.has("_meta")) return h;
        h.put("Mcp-Method", McpMessages.text(request, "method"));
        if (p.has("name")) h.put("Mcp-Name", encode(McpMessages.text(p, "name")));
        for (Map.Entry<String, List<String>> m : marked.entrySet()) {
            JsonElement v = p.get("arguments");
            for (String key : m.getValue())
                v = v != null && v.isJsonObject() ? v.getAsJsonObject().get(key) : null;
            if (v == null || !v.isJsonPrimitive()) continue;
            String s = v.getAsString();
            if (v.getAsJsonPrimitive().isNumber()) {
                try {
                    s = v.getAsBigDecimal().toBigIntegerExact().toString();
                } catch (ArithmeticException ignored) {
                    // a fraction stays as it is written
                }
            }
            h.put("Mcp-Param-" + m.getKey(), encode(s));
        }
        return h;
    }

    /** Values that a header cannot carry go as Base64. */
    static String encode(String s) {
        boolean plain =
                s.equals(s.strip())
                        && s.chars().allMatch(c -> c >= 0x20 && c < 0x7F || c == '\t')
                        && !(s.startsWith("=?base64?") && s.endsWith("?="));
        return plain
                ? s
                : "=?base64?"
                        + Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8))
                        + "?=";
    }
}
