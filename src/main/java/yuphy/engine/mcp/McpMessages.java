// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import yuphy.engine.common.Lang;

import java.util.ArrayList;
import java.util.List;

/** Messages of the protocol: JSON-RPC 2.0. */
final class McpMessages {
    static final int METHOD_NOT_FOUND = -32601;

    /** Codes of the protocol of 2026-07-28. */
    static final int HEADER_MISMATCH = -32020,
            CAPABILITY_REQUIRED = -32021,
            VERSION_UNSUPPORTED = -32022;

    private McpMessages() {}

    static JsonObject request(long id, String method, JsonObject params) {
        JsonObject o = message(method, params);
        o.addProperty("id", id);
        return o;
    }

    static JsonObject message(String method, JsonObject params) {
        JsonObject o = new JsonObject();
        o.addProperty("jsonrpc", "2.0");
        o.addProperty("method", method);
        if (params != null) o.add("params", params);
        return o;
    }

    /**
     * The answer to a request of a server. We have declared no abilities, so only "ping" gets a
     * real one.
     */
    static JsonObject answerTo(JsonObject request) {
        JsonObject r = new JsonObject();
        r.addProperty("jsonrpc", "2.0");
        r.add("id", request.get("id"));
        if (text(request, "method").equals("ping")) {
            r.add("result", new JsonObject());
        } else {
            JsonObject e = new JsonObject();
            e.addProperty("code", METHOD_NOT_FOUND);
            e.addProperty("message", "Method not found");
            r.add("error", e);
        }
        return r;
    }

    /** The messages of a text: one, several or, when it is not JSON, none. */
    static List<JsonObject> parse(String text) {
        List<JsonObject> out = new ArrayList<>();
        try {
            JsonElement e = JsonParser.parseString(text);
            for (JsonElement x : e.isJsonArray() ? e.getAsJsonArray() : List.of(e))
                if (x.isJsonObject()) out.add(x.getAsJsonObject());
        } catch (RuntimeException ignored) {
            // a server that prints something else
        }
        return out;
    }

    static McpException failure(JsonObject answer) {
        JsonObject e = object(answer, "error");
        String m = text(e, "message");
        return new McpException(
                m.isEmpty() ? Lang.t("error ", "ошибка ") + code(e) : m, code(e), e.get("data"));
    }

    static int code(JsonObject error) {
        try {
            return error.get("code").getAsInt();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    static JsonObject object(JsonObject o, String name) {
        JsonElement e = o.get(name);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }

    static String text(JsonObject o, String name) {
        JsonElement e = o.get(name);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    static List<String> strings(JsonElement e) {
        List<String> out = new ArrayList<>();
        if (e != null && e.isJsonArray())
            for (JsonElement x : e.getAsJsonArray())
                if (x.isJsonPrimitive()) out.add(x.getAsString());
        return out;
    }

    static McpException late(String details) {
        return new McpException(
                Lang.t("the server did not answer in time", "сервер не ответил за отведённое время")
                        + details);
    }

    static String reason(Throwable e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
