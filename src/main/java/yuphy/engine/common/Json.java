// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.common;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.util.HashSet;
import java.util.Set;

/**
 * Reading JSON that may be damaged or incomplete: a missing value is null or 0, never an exception.
 */
public final class Json {
    private static final int MAX_DEPTH = 32;

    public static boolean uniqueObject(String input) {
        try (JsonReader reader = new JsonReader(new StringReader(input))) {
            reader.setStrictness(Strictness.STRICT);
            return reader.peek() == JsonToken.BEGIN_OBJECT
                    && distinct(reader, 0)
                    && reader.peek() == JsonToken.END_DOCUMENT;
        } catch (IOException | IllegalStateException invalid) {
            return false;
        }
    }

    private static boolean distinct(JsonReader reader, int depth) throws IOException {
        if (depth > MAX_DEPTH) return false;
        switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                reader.beginObject();
                Set<String> keys = new HashSet<>();
                while (reader.hasNext())
                    if (!keys.add(reader.nextName()) || !distinct(reader, depth + 1)) return false;
                reader.endObject();
            }
            case BEGIN_ARRAY -> {
                reader.beginArray();
                while (reader.hasNext()) if (!distinct(reader, depth + 1)) return false;
                reader.endArray();
            }
            default -> reader.skipValue();
        }
        return true;
    }

    public static final Gson GSON =
            new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private static final Gson PRETTY =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private Json() {}

    /** An object, or null when the text is something else. */
    public // -------------------------------------------------------------- helpers --
    static JsonObject parse(String s) {
        String t = s.trim();
        if (!t.startsWith("{")) return null;
        try {
            JsonElement e = JsonParser.parseString(t);
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static String text(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    public static int number(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive()) return 0;
        try {
            return (int) e.getAsDouble();
        } catch (NumberFormatException x) {
            return 0;
        }
    }

    public static String pretty(JsonObject o) {
        return PRETTY.toJson(o);
    }
}
