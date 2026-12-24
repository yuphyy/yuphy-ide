// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Descriptions of tools and their arguments for the model. */
public final class ToolSchema {
    private ToolSchema() {}

    public // --------------------------------------------------------- definitions --
    static JsonObject property(String type, String description) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        o.addProperty("description", description);
        return o;
    }

    /** One of a few values. */
    public static JsonObject choice(String description, List<String> values) {
        JsonObject o = property("string", description);
        o.add("enum", array(values));
        return o;
    }

    public static JsonObject list(String description, JsonObject item) {
        JsonObject o = property("array", description);
        o.add("items", item);
        return o;
    }

    /** An object with any names, whose values are texts. */
    public static JsonObject map(String description, String value) {
        JsonObject o = property("object", description);
        o.add("additionalProperties", property("string", value));
        return o;
    }

    public static JsonObject object(Map<String, JsonObject> properties, String... required) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "object");
        JsonObject p = new JsonObject();
        properties.forEach(p::add);
        o.add("properties", p);
        o.add("required", array(List.of(required)));
        return o;
    }

    public static JsonObject function(
            String name,
            String description,
            Map<String, JsonObject> properties,
            String... required) {
        return function(name, description, object(properties, required));
    }

    public static JsonObject function(String name, String description, JsonObject parameters) {
        JsonObject f = new JsonObject();
        f.addProperty("name", name);
        f.addProperty("description", description);
        f.add("parameters", parameters);
        JsonObject o = new JsonObject();
        o.addProperty("type", "function");
        o.add("function", f);
        return o;
    }

    /** Name, schema, name, schema… in the order the model sees them. */
    public static Map<String, JsonObject> properties(Object... namesAndSchemas) {
        Map<String, JsonObject> m = new LinkedHashMap<>();
        for (int i = 0; i < namesAndSchemas.length; i += 2)
            m.put((String) namesAndSchemas[i], (JsonObject) namesAndSchemas[i + 1]);
        return m;
    }

    private static JsonArray array(List<String> values) {
        JsonArray a = new JsonArray();
        values.forEach(a::add);
        return a;
    }
}
