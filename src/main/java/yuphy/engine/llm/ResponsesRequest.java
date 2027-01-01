// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Stateless POST /responses. Only the host can supply inputs, tools and continuation state. */
final class ResponsesRequest {
    private ResponsesRequest() {}

    static JsonObject body(
            Endpoint endpoint,
            List<JsonObject> messages,
            JsonArray tools,
            boolean planned,
            ResponsesTurn turn)
            throws LlmException {
        RequestBudget.verifyOptions(endpoint);
        var body = new JsonObject();
        body.addProperty("model", endpoint.model());
        body.addProperty("store", false);
        body.addProperty("stream", true);
        if (endpoint.maxTokens() > 0) body.addProperty("max_output_tokens", endpoint.maxTokens());
        String level = endpoint.effort();
        if (level != null && !level.isBlank()) {
            var reasoning = new JsonObject();
            reasoning.addProperty("effort", Efforts.ON.equals(level) ? "high" : level);
            body.add("reasoning", reasoning);
        }
        for (var item : endpoint.extraParams().entrySet()) {
            if (!Set.of("model", "temperature", "top_p").contains(item.getKey()))
                throw RequestBudget.conflict("extraParams");
            body.add(item.getKey(), item.getValue());
        }
        var functions = functions(tools, planned);
        if (!functions.isEmpty()) {
            body.add("tools", functions);
            var include = new JsonArray();
            include.add("reasoning.encrypted_content");
            body.add("include", include);
        }
        var input = new JsonArray();
        var pending = new LinkedHashSet<String>();
        for (var message : messages) {
            var safe = ChatMessage.masked(message, endpoint.key());
            String role = string(safe, "role");
            var content = safe.get("content");
            if (role.equals("tool")) {
                var id = string(safe, "tool_call_id");
                if (!pending.remove(id)) throw RequestBudget.conflict("call_id");
                var result = type("function_call_output");
                result.addProperty("call_id", id);
                result.addProperty("output", string(safe, "content"));
                input.add(result);
                continue;
            }
            if (!Set.of("system", "developer", "assistant", "user").contains(role))
                throw RequestBudget.conflict("role");
            if (content != null && !content.isJsonNull()) {
                var item = new JsonObject();
                item.addProperty("role", role);
                if (content instanceof JsonArray parts && role.equals("user"))
                    item.add("content", parts(endpoint, parts, planned && functions.isEmpty()));
                else if (role.equals("assistant"))
                    item.addProperty("content", string(safe, "content"));
                else {
                    var text = new JsonArray();
                    text.add(text(string(safe, "content")));
                    item.add("content", text);
                }
                input.add(item);
            }
            if (safe.get("tool_calls") instanceof JsonArray calls) {
                if (!role.equals("assistant") || !pending.isEmpty())
                    throw RequestBudget.conflict("tools");
                for (var element : calls) {
                    if (!(element instanceof JsonObject call)
                            || !(call.get("function") instanceof JsonObject fn))
                        throw RequestBudget.conflict("function");
                    var id = string(call, "id");
                    if (!pending.add(id)) throw RequestBudget.conflict("call_id");
                    turn.append(input, id);
                    var function = type("function_call");
                    function.addProperty("call_id", id);
                    function.addProperty("name", string(fn, "name"));
                    function.addProperty("arguments", string(fn, "arguments"));
                    input.add(function);
                }
            }
        }
        if (!pending.isEmpty() || input.isEmpty()) throw RequestBudget.conflict("input");
        body.add("input", input);
        return body;
    }

    private static JsonArray parts(Endpoint endpoint, JsonArray parts, boolean files)
            throws LlmException {
        var result = new JsonArray();
        for (JsonElement element : parts) {
            if (!(element instanceof JsonObject part)) throw RequestBudget.conflict("input");
            switch (string(part, "type")) {
                case "text" -> result.add(text(string(part, "text")));
                case "image_url" -> {
                    if (!endpoint.vision() || !(part.get("image_url") instanceof JsonObject image))
                        throw RequestBudget.conflict("vision");
                    String data = string(image, "url");
                    if (!List.of("png", "jpeg", "jpg", "webp", "gif").stream()
                            .anyMatch(ext -> data.startsWith("data:image/" + ext + ";base64,")))
                        throw RequestBudget.conflict("image_url");
                    var value = type("input_image");
                    value.addProperty("image_url", data);
                    String detail = image.has("detail") ? string(image, "detail") : "auto";
                    if (!Set.of("auto", "high", "low", "original").contains(detail))
                        throw RequestBudget.conflict("detail");
                    value.addProperty("detail", detail);
                    result.add(value);
                }
                case "pdf" -> {
                    if (!files || !endpoint.responses().pdf(endpoint.model()))
                        throw RequestBudget.conflict("input_file");
                    var value = type("input_file");
                    value.addProperty("filename", "document.pdf");
                    value.addProperty("file_data", string(part, "data"));
                    result.add(value);
                }
                default -> throw RequestBudget.conflict("input");
            }
        }
        return result;
    }

    static JsonArray functions(JsonArray tools, boolean planned) throws LlmException {
        var result = new JsonArray();
        var names = new java.util.HashSet<String>();
        if (tools == null) return result;
        for (var element : tools) {
            if (!(element instanceof JsonObject tool)
                    || !"function".equals(string(tool, "type"))
                    || !(tool.get("function") instanceof JsonObject schema)
                    || !(schema.get("parameters") instanceof JsonObject parameters))
                throw RequestBudget.conflict("tools");
            var name = string(schema, "name");
            if (planned && !"Read".equals(name) || !names.add(name))
                throw RequestBudget.conflict("tools");
            var function = type("function");
            function.addProperty("name", name);
            if (schema.has("description"))
                function.addProperty("description", string(schema, "description"));
            function.add("parameters", parameters);
            // Chat tools can have optional properties. Responses otherwise assumes strict schemas.
            function.addProperty("strict", planned);
            result.add(function);
        }
        return result;
    }

    private static String string(JsonObject item, String name) throws LlmException {
        if (item.get(name) instanceof JsonPrimitive p && p.isString()) return p.getAsString();
        throw RequestBudget.conflict(name);
    }

    private static JsonObject text(String value) {
        var part = type("input_text");
        part.addProperty("text", value);
        return part;
    }

    private static JsonObject type(String name) {
        var item = new JsonObject();
        item.addProperty("type", name);
        return item;
    }
}
