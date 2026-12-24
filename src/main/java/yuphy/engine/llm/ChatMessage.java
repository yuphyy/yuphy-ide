// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import yuphy.engine.common.Json;
import yuphy.engine.common.Secrecy;

/** Messages of the conversation in the form the API expects. */
public final class ChatMessage {
    private ChatMessage() {}

    public static JsonObject of(String role, String content) {
        JsonObject m = new JsonObject();
        m.addProperty("role", role);
        if (content == null) m.add("content", JsonNull.INSTANCE);
        else m.addProperty("content", content);
        return m;
    }

    /** Work on a copy. The local tool must receive the original arguments. */
    public static JsonObject masked(JsonObject message, String key) {
        JsonObject copy = message.deepCopy();
        JsonElement content = copy.get("content");
        if (content != null && content.isJsonArray()) {
            for (JsonElement part : content.getAsJsonArray()) {
                if (part.isJsonObject()) maskText(part.getAsJsonObject(), "text", key);
            }
        } else maskText(copy, "content", key);
        maskText(copy, "reasoning_content", key);
        maskText(copy, "reasoning", key);
        if (copy.get("tool_calls") instanceof JsonArray calls) {
            for (JsonElement call : calls) {
                if (call instanceof JsonObject c && c.get("function") instanceof JsonObject f) {
                    String raw = Json.text(f, "arguments");
                    if (raw == null) continue;
                    JsonObject args = arguments(raw);
                    if (args == null) f.addProperty("arguments", "{}");
                    else if (maskArguments(args, key))
                        f.addProperty("arguments", Json.GSON.toJson(args));
                }
            }
        }
        return copy;
    }

    private static void maskText(JsonObject object, String field, String key) {
        String value = Json.text(object, field);
        if (value != null) object.addProperty(field, Secrecy.mask(value, key));
    }

    /** Some providers encode an argument object as a JSON string twice. */
    public static JsonObject arguments(String raw) {
        try {
            JsonElement e = JsonParser.parseString(raw);
            if (e instanceof JsonPrimitive p && p.isString())
                e = JsonParser.parseString(p.getAsString());
            return e instanceof JsonObject object ? object : null;
        } catch (RuntimeException e) {
            return null; // An incomplete call is recorded with empty arguments and refused locally.
        }
    }

    /** Arguments are JSON inside a string. Mask its values without breaking the JSON. */
    private static boolean maskArguments(JsonElement value, String key) {
        boolean changed = false;
        if (value instanceof JsonObject object) {
            for (var field : object.entrySet()) {
                JsonElement item = field.getValue();
                if (item instanceof JsonPrimitive p && p.isString()) {
                    String text = p.getAsString();
                    String safe = Secrecy.mask(text, key);
                    if (safe.equals(text)
                            && Secrecy.hasSecret(field.getKey() + "=\"" + text + "\""))
                        safe = "***";
                    if (!safe.equals(text)) {
                        field.setValue(new JsonPrimitive(safe));
                        changed = true;
                    }
                } else changed |= maskArguments(item, key);
            }
        } else if (value instanceof JsonArray items) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i) instanceof JsonPrimitive p && p.isString()) {
                    String safe = Secrecy.mask(p.getAsString(), key);
                    if (!safe.equals(p.getAsString())) {
                        items.set(i, new JsonPrimitive(safe));
                        changed = true;
                    }
                } else changed |= maskArguments(items.get(i), key);
            }
        }
        return changed;
    }
}
