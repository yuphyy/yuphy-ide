// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/**
 * Arguments of a call. Models make mistakes in them, so names have variants and numbers may be
 * texts.
 */
public record ToolArguments(JsonObject json) {

    /** Strict requests use the exact published schema, without the old chat's coercions. */
    public boolean conforms(String original, JsonObject schema) {
        try {
            return yuphy.engine.common.Json.uniqueObject(original)
                    && ArgumentSchema.accepts(schema, json);
        } catch (RuntimeException invalid) {
            return false; // Malformed or unsupported schemas cannot authorize a call.
        }
    }

    /** The first of these arguments that is there, or null. */
    public String text(String... names) {
        for (String n : names) {
            JsonElement e = json.get(n);
            if (e != null && e.isJsonPrimitive()) return e.getAsString();
        }
        return null;
    }

    public String required(String... names) {
        String v = text(names);
        if (v == null || v.isBlank()) throw new ToolError("Argument " + names[0] + " is required.");
        return v;
    }

    public int number(int fallback, String... names) {
        String v = text(names);
        if (v == null || v.isBlank()) return fallback;
        try {
            return (int) Double.parseDouble(v.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean flag(String... names) {
        return "true".equalsIgnoreCase(text(names));
    }

    /**
     * A nested value. Some models send it as a text with JSON; null when it is not there or
     * damaged.
     */
    public JsonElement json(String name) {
        JsonElement e = json.get(name);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) return e;
        try {
            return JsonParser.parseString(e.getAsString());
        } catch (RuntimeException x) {
            return null;
        }
    }

    /** A list of texts, also when the model has sent it as one text. */
    public List<String> strings(String name) {
        JsonElement raw = json.get(name), e = json(name);
        if (raw != null && raw.isJsonPrimitive() && (e == null || !e.isJsonArray()))
            return raw.getAsString().lines().filter(l -> !l.isBlank()).toList();
        List<String> out = new ArrayList<>();
        if (e != null && e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray())
                if (x.isJsonPrimitive() && !x.getAsString().isBlank()) out.add(x.getAsString());
        }
        return out;
    }
}
