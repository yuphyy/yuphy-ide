// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;

import java.net.URI;
import java.net.http.HttpRequest;
import java.util.List;
import java.util.Map;

/** The request to {@code POST /chat/completions}. */
final class ChatRequest {
    private ChatRequest() {}

    static JsonObject body(
            Endpoint ep, ProviderQuirks q, List<JsonObject> messages, JsonArray tools) {
        JsonObject r = new JsonObject();
        r.addProperty("model", ep.model());
        r.add("messages", messages(q, messages, ep.key()));
        if (tools != null && !tools.isEmpty()) r.add("tools", tools);
        if (!q.noStream) {
            r.addProperty("stream", true);
            if (!q.noStreamOptions) {
                JsonObject so = new JsonObject();
                so.addProperty("include_usage", true);
                r.add("stream_options", so);
            }
        }
        if (ep.maxTokens() > 0)
            r.addProperty(
                    q.completionTokens ? "max_completion_tokens" : "max_tokens", ep.maxTokens());
        if (!q.noEffort && !ep.ownReasoning())
            Efforts.apply(r, ep.baseUrl(), ep.model(), ep.effort(), q.plainSwitch);
        for (Map.Entry<String, JsonElement> e : ep.extraParams().entrySet()) {
            if (e.getKey().equals("messages") || e.getKey().equals("tools")) continue;
            r.add(e.getKey(), e.getValue());
        }
        return r;
    }

    private static JsonArray messages(ProviderQuirks q, List<JsonObject> messages, String key) {
        JsonArray arr = new JsonArray();
        for (JsonObject message : messages) {
            JsonObject m = ChatMessage.masked(message, key);
            if (q.noReasoningBack && (m.has("reasoning_content") || m.has("reasoning"))) {
                m.remove("reasoning_content");
                m.remove("reasoning");
            }
            if (q.fillReasoning && m.has("tool_calls") && !m.has("reasoning_content")) {
                m.addProperty(
                        "reasoning_content",
                        m.has("reasoning") ? m.get("reasoning").getAsString() : "(not kept)");
            }
            arr.add(m);
        }
        return arr;
    }

    static HttpRequest.Builder to(Endpoint ep, String path) throws LlmException {
        String base = ep.baseUrl();
        String query = "";
        int q = base.indexOf('?'); // "…?api-version=…" of Azure stays at the end
        if (q >= 0) {
            query = base.substring(q);
            base = base.substring(0, q);
        }
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path + query));
            Provider.headers(ep.baseUrl(), ep.key(), ep.model(), ep.extraHeaders())
                    .forEach(b::setHeader);
            return b;
        } catch (IllegalArgumentException e) {
            // do not repeat the text of the exception: it may contain the key
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                                    "The request cannot be built: check the API address, the key ",
                                    "Не получается составить запрос: проверьте адрес API, ключ ")
                            + Lang.t(
                                    "(it must have no spaces or non-Latin letters) and the"
                                            + " additional headers in the settings.",
                                    "(в нём не должно быть пробелов и русских букв) и"
                                            + " дополнительные заголовки в настройках."));
        }
    }
}
