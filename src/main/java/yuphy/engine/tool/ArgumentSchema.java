// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import yuphy.engine.common.Json;

import java.util.Set;

/** The closed subset emitted by ToolSchema. A new keyword needs an implementation first. */
final class ArgumentSchema {
    private static final Set<String> KEYS =
            Set.of(
                    "type",
                    "properties",
                    "required",
                    "additionalProperties",
                    "description",
                    "items",
                    "enum",
                    "minimum",
                    "maximum",
                    "minLength",
                    "maxLength",
                    "minItems",
                    "maxItems");

    private ArgumentSchema() {}

    static boolean accepts(JsonObject schema, JsonElement value) {
        if (!KEYS.containsAll(schema.keySet())) return false;
        if (schema.has("enum") && !schema.getAsJsonArray("enum").contains(value)) return false;
        String type = Json.text(schema, "type");
        if (type == null) return false;
        return switch (type) {
            case "object" -> value instanceof JsonObject fields && object(schema, fields);
            case "array" -> value instanceof JsonArray items && array(schema, items);
            case "string" ->
                    value instanceof JsonPrimitive p
                            && p.isString()
                            && bounds(
                                    schema,
                                    "Length",
                                    p.getAsString().codePointCount(0, p.getAsString().length()));
            case "boolean" -> value instanceof JsonPrimitive p && p.isBoolean();
            case "integer", "number" ->
                    value instanceof JsonPrimitive p
                            && p.isNumber()
                            && number(schema, p, type.equals("integer"));
            default -> false;
        };
    }

    private static boolean bounds(JsonObject schema, String unit, int size) {
        return (!schema.has("min" + unit) || size >= schema.get("min" + unit).getAsInt())
                && (!schema.has("max" + unit) || size <= schema.get("max" + unit).getAsInt());
    }

    private static boolean number(JsonObject schema, JsonPrimitive p, boolean integer) {
        var value = p.getAsBigDecimal();
        return (!integer
                        || value.stripTrailingZeros().scale() <= 0
                                && value.compareTo(java.math.BigDecimal.valueOf(Integer.MAX_VALUE))
                                        <= 0
                                && value.compareTo(java.math.BigDecimal.valueOf(Integer.MIN_VALUE))
                                        >= 0)
                && (!schema.has("minimum")
                        || value.compareTo(schema.get("minimum").getAsBigDecimal()) >= 0)
                && (!schema.has("maximum")
                        || value.compareTo(schema.get("maximum").getAsBigDecimal()) <= 0);
    }

    private static boolean object(JsonObject schema, JsonObject value) {
        if (schema.get("required") instanceof JsonArray required)
            for (var field : required) if (!value.has(field.getAsString())) return false;
        var properties = schema.getAsJsonObject("properties");
        for (var field : value.entrySet()) {
            var rule =
                    properties != null && properties.has(field.getKey())
                            ? properties.get(field.getKey())
                            : schema.get("additionalProperties");
            if (!(rule instanceof JsonObject child) || !accepts(child, field.getValue()))
                return false;
        }
        return true;
    }

    private static boolean array(JsonObject schema, JsonArray value) {
        if (!bounds(schema, "Items", value.size())
                || !(schema.get("items") instanceof JsonObject item)) return false;
        for (var element : value) if (!accepts(item, element)) return false;
        return true;
    }
}
