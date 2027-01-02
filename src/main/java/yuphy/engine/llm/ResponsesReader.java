// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.*;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Validate a complete envelope before releasing any tool calls to the agent. */
final class ResponsesReader {
    private final Endpoint endpoint;
    private final AnswerListener listener;
    private final ResponsesTurn turn;
    private final Set<String> offered = new HashSet<>();

    ResponsesReader(
            Endpoint endpoint, JsonObject request, AnswerListener listener, ResponsesTurn turn) {
        this.endpoint = endpoint;
        this.listener = listener;
        this.turn = turn;
        if (request.get("tools") instanceof JsonArray tools)
            for (var tool : tools) offered.add(Json.text(tool.getAsJsonObject(), "name"));
    }

    ModelReply read(InputStream stream, boolean whole, Cancel cancel)
            throws IOException, LlmException {
        int bound = listener.strictBytes();
        var in = new BoundedReply(stream, bound > 0 ? bound : 1024 * 1024);
        var events = new ResponsesEvents(endpoint, listener);
        var envelope =
                whole
                        ? parse(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                        : events.stream(in, cancel);
        cancel.check();
        if (present(envelope, "error")
                || present(envelope, "incomplete_details")
                || !"completed".equals(string(envelope, "status"))
                || !(envelope.get("output") instanceof JsonArray items)) throw invalid();
        var model = string(envelope, "model");
        String selected = endpoint.model();
        if (!model.equals(selected)
                && !(model.startsWith(selected)
                        && model.substring(selected.length())
                                .matches("-[0-9]{4}-[0-9]{2}-[0-9]{2}"))
                && !ProviderProfile.identityOf(endpoint).delegated())
            throw new LlmException(
                    LlmException.Kind.BAD_REQUEST,
                    Lang.t(
                            "Responses returned another model. Check the model ID.",
                            "Responses вернул другую модель. Проверьте ID модели."));
        var answer = new ModelReply();
        answer.observeModel(model);
        var text = new StringBuilder();
        var batch = new LinkedHashMap<String, JsonArray>();
        var opaque = new JsonArray();
        var ids = new HashSet<String>();
        for (int i = 0; i < items.size(); i++) {
            cancel.check();
            if (!(items.get(i) instanceof JsonObject item)
                    || item.has("id") && !ids.add(token(item, "id"))
                    || present(item, "status") && !"completed".equals(string(item, "status")))
                throw invalid();
            switch (string(item, "type")) {
                case "reasoning" -> {
                    if (present(item, "encrypted_content")) {
                        var replay = new JsonObject();
                        replay.addProperty("type", "reasoning");
                        replay.addProperty("id", token(item, "id"));
                        replay.addProperty("encrypted_content", string(item, "encrypted_content"));
                        replay.add("summary", new JsonArray());
                        opaque.add(replay);
                    }
                }
                case "message" -> {
                    if (!"assistant".equals(string(item, "role"))
                            || !(item.get("content") instanceof JsonArray content)) throw invalid();
                    for (var part : content) {
                        if (!(part instanceof JsonObject value)) throw invalid();
                        if ("refusal".equals(string(value, "type"))) throw refused();
                        if (!"output_text".equals(string(value, "type"))) throw invalid();
                        text.append(string(value, "text"));
                    }
                }
                case "function_call" -> {
                    var call = function(item);
                    if (batch.putIfAbsent(call.id(), opaque) != null) throw invalid();
                    opaque = new JsonArray();
                    answer.calls.add(call);
                }
                default -> throw invalid();
            }
        }
        if (answer.calls.isEmpty() && text.toString().isBlank()) throw invalid();
        if (present(envelope, "usage")) {
            if (!(envelope.get("usage") instanceof JsonObject usage)) throw invalid();
            usage(answer, usage);
        }
        answer.text = Secrecy.mask(text.toString(), endpoint.key());
        answer.finish = answer.calls.isEmpty() ? "stop" : "tool_calls";
        if (bound > 0 && answer.text.getBytes(StandardCharsets.UTF_8).length > bound)
            throw invalid();
        cancel.check();
        turn.remember(batch);
        events.finish(answer.text);
        for (var call : answer.calls) listener.toolStarted(call.name());
        cancel.check();
        return answer;
    }

    private ToolCall function(JsonObject item) throws LlmException {
        String id = token(item, "call_id"),
                name = string(item, "name"),
                args = string(item, "arguments");
        if (!offered.contains(name)
                || !Json.uniqueObject(args)
                || present(item, "namespace")
                || !id.equals(Secrecy.mask(id, endpoint.key()))) throw invalid();
        var raw = new JsonObject();
        raw.addProperty("id", id);
        raw.addProperty("type", "function");
        var function = new JsonObject();
        function.addProperty("name", name);
        function.addProperty("arguments", args);
        raw.add("function", function);
        return new ToolCall(id, name, args, raw);
    }

    private static void usage(ModelReply answer, JsonObject usage) throws LlmException {
        if (present(usage, "input_tokens")) {
            answer.promptTokens = number(usage, "input_tokens");
            answer.promptReported = true;
        }
        if (present(usage, "output_tokens")) {
            answer.completionTokens = number(usage, "output_tokens");
            answer.completionReported = true;
        }
        if (present(usage, "total_tokens")) answer.totalTokens = number(usage, "total_tokens");
    }

    static int number(JsonObject item, String key) throws LlmException {
        if (item.get(key) instanceof JsonPrimitive p
                && p.isNumber()
                && p.getAsString().matches("[0-9]{1,10}")
                && p.getAsLong() <= Integer.MAX_VALUE) return p.getAsInt();
        throw invalid();
    }

    private static String token(JsonObject item, String key) throws LlmException {
        var id = string(item, key);
        if (!id.matches("[a-zA-Z0-9_.:-]{1,128}")) throw invalid();
        return id;
    }

    static boolean present(JsonObject value, String key) {
        return value.has(key) && !value.get(key).isJsonNull();
    }

    static String string(JsonObject value, String key) throws LlmException {
        if (value.get(key) instanceof JsonPrimitive p && p.isString()) return p.getAsString();
        throw invalid();
    }

    static JsonObject parse(String data) throws LlmException {
        var value = Json.uniqueObject(data) ? Json.parse(data) : null;
        if (value != null) return value;
        throw invalid();
    }

    static LlmException refused() {
        return new LlmException(
                LlmException.Kind.BAD_REQUEST,
                Lang.t(
                        "The model declined the request. Review the question.",
                        "Модель отклонила запрос. Проверьте вопрос."));
    }

    static LlmException invalid() {
        return new LlmException(
                LlmException.Kind.BAD_REQUEST,
                Lang.t(
                        "Responses returned an incomplete or inconsistent answer. Check the"
                                + " connection and results before retrying.",
                        "Получен неполный или противоречивый ответ Responses. Перед повтором"
                                + " проверьте подключение и результаты."));
    }
}
