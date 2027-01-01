// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import static yuphy.engine.llm.ResponsesReader.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.common.Secrecy;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** A delta is provisional. Match it to its indexed item in the terminal response. */
final class ResponsesEvents {
    private record Part(int item, int content, boolean arguments) {}

    private final Map<Part, StringBuilder> deltas = new LinkedHashMap<>();
    private final Map<Part, String> done = new HashMap<>();
    private final Map<Integer, JsonObject> added = new HashMap<>(), closed = new HashMap<>();
    private final Map<Integer, String> ids = new HashMap<>(), sequences = new HashMap<>();
    private final StringBuilder text = new StringBuilder();
    private final Endpoint endpoint;
    private final AnswerListener listener;
    private final Map<Integer, String> names = new HashMap<>();
    private String model;
    private int last = -1;
    private String shown = "", responseId;

    ResponsesEvents(Endpoint endpoint, AnswerListener listener) {
        this.endpoint = endpoint;
        this.listener = listener;
    }

    JsonObject stream(InputStream in, Cancel cancel) throws IOException, LlmException {
        var reader =
                new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8.newDecoder()));
        StringBuilder data = new StringBuilder();
        String event = "";
        while (true) {
            cancel.check();
            String line = reader.readLine();
            if (line == null && data.isEmpty()) throw invalid();
            if (line == null || line.isEmpty()) {
                if (data.isEmpty()) continue;
                var value = parse(data.toString());
                var type = string(value, "type");
                if (!event.isEmpty() && !event.equals(type)) throw invalid();
                event = "";
                data.setLength(0);
                if (!fresh(value)) continue;
                if ("response.completed".equals(type)) {
                    if (!(value.get("response") instanceof JsonObject response)) throw invalid();
                    validate(response);
                    return response;
                }
                accept(type, value);
            } else if (line.startsWith("event:")) event = line.substring(6).strip();
            else if (line.startsWith("data:")) {
                if (!data.isEmpty()) data.append('\n');
                data.append(line.substring(5).stripLeading());
            }
        }
    }

    private boolean fresh(JsonObject event) throws LlmException {
        if (!event.has("sequence_number")) return true;
        int position = number(event, "sequence_number");
        String digest = ProviderProfile.revision(event.toString());
        var prior = sequences.putIfAbsent(position, digest);
        if (prior != null && prior.equals(digest)) return false;
        if (position <= last || sequences.size() > 131072) throw invalid();
        last = position;
        return true;
    }

    private void accept(String type, JsonObject event) throws LlmException {
        switch (type) {
            case "response.created", "response.in_progress", "response.queued" -> {
                if (event.get("response") instanceof JsonObject response && response.has("model")) {
                    String declared = string(response, "model");
                    if (model != null && !model.equals(declared)) throw invalid();
                    model = declared;
                }
                if (event.get("response") instanceof JsonObject response && response.has("id")) {
                    String id = string(response, "id");
                    if (responseId != null && !responseId.equals(id)) throw invalid();
                    responseId = id;
                }
            }
            case "response.output_item.added", "response.output_item.done" -> {
                int position = number(event, "output_index");
                if (!(event.get("item") instanceof JsonObject item)) throw invalid();
                var map = type.endsWith(".done") ? closed : added;
                var previous = map.putIfAbsent(position, item);
                if (previous != null && !previous.equals(item)) throw invalid();
                if (item.has("id")) remember(position, string(item, "id"));
            }
            case "response.output_text.delta",
                    "response.output_text.done",
                    "response.function_call_arguments.delta",
                    "response.function_call_arguments.done" ->
                    fragment(type, event);
            case "response.refusal.delta", "response.refusal.done" -> throw refused();
            case "response.content_part.added", "response.content_part.done" -> {
                if (!(event.get("part") instanceof JsonObject part)) throw invalid();
                if ("refusal".equals(Json.text(part, "type"))) throw refused();
                int index = number(event, "output_index");
                if (event.has("item_id")) remember(index, string(event, "item_id"));
                if (type.endsWith(".done")) {
                    var key = new Part(index, number(event, "content_index"), false);
                    complete(key, string(part, "text"));
                }
            }
            case "response.output_text.annotation.added",
                    "response.reasoning_summary_part.added",
                    "response.reasoning_summary_part.done",
                    "response.reasoning_summary_text.delta",
                    "response.reasoning_summary_text.done",
                    "response.reasoning_text.delta",
                    "response.reasoning_text.done" -> {
                /* No reasoning or annotations in chat. */
            }
            default -> throw invalid();
        }
    }

    private void remember(int position, String id) throws LlmException {
        if (!ids.computeIfAbsent(position, ignored -> id).equals(id)) throw invalid();
    }

    private void complete(Part key, String value) throws LlmException {
        var pending = deltas.computeIfAbsent(key, ignored -> new StringBuilder());
        var old = done.putIfAbsent(key, value);
        if (old != null && !old.equals(value)
                || !pending.isEmpty() && !pending.toString().equals(value)) throw invalid();
    }

    private void fragment(String type, JsonObject event) throws LlmException {
        boolean args = type.contains("arguments");
        int index = number(event, "output_index");
        if (event.has("item_id")) remember(index, string(event, "item_id"));
        var key = new Part(index, args ? 0 : number(event, "content_index"), args);
        var pending = deltas.computeIfAbsent(key, ignored -> new StringBuilder());
        if (type.endsWith(".done")) {
            if (args && event.has("name")) {
                String name = string(event, "name");
                if (!names.computeIfAbsent(index, ignored -> name).equals(name)) throw invalid();
            }
            complete(key, string(event, args ? "arguments" : "text"));
        } else {
            if (done.containsKey(key) || closed.containsKey(index)) throw invalid();
            var delta = string(event, "delta");
            pending.append(delta);
            if (!args) {
                text.append(delta);
                // Hold unfinished lines so a credential split across two deltas stays private.
                if (delta.contains("\n")
                        && text.length() <= 32000
                        && text.length() - shown.length() >= 64)
                    publish(
                            Secrecy.mask(
                                    text.substring(0, text.lastIndexOf("\n") + 1), endpoint.key()));
            }
        }
    }

    private void validate(JsonObject response) throws LlmException {
        if (!(response.get("output") instanceof JsonArray output)
                || responseId != null && !responseId.equals(Json.text(response, "id"))
                || model != null && !model.equals(Json.text(response, "model"))) throw invalid();
        for (var entry : names.entrySet())
            if (!entry.getValue().equals(Json.text(item(output, entry.getKey()), "name")))
                throw invalid();
        for (var entry : ids.entrySet())
            if (!entry.getValue().equals(Json.text(item(output, entry.getKey()), "id")))
                throw invalid();
        for (var entry : added.entrySet()) {
            var actual = item(output, entry.getKey());
            for (String key : List.of("type", "call_id", "name", "role")) {
                var value = entry.getValue().get(key);
                if (value != null && !value.equals(actual.get(key))) throw invalid();
            }
        }
        for (var entry : closed.entrySet())
            if (!item(output, entry.getKey()).equals(entry.getValue())) throw invalid();
        for (var entry : deltas.entrySet()) {
            Part part = entry.getKey();
            var element = item(output, part.item);
            String value;
            if (part.arguments) value = string(element, "arguments");
            else if (element.get("content") instanceof JsonArray content)
                value = string(item(content, part.content), "text");
            else throw invalid();
            if (!value.equals(done.getOrDefault(part, entry.getValue().toString())))
                throw invalid();
        }
    }

    private static JsonObject item(JsonArray array, int position) throws LlmException {
        if (position >= array.size() || !(array.get(position) instanceof JsonObject item))
            throw invalid();
        return item;
    }

    private void publish(String value) {
        if (!value.startsWith(shown)) {
            listener.restart();
            shown = "";
        }
        if (value.length() > shown.length()) listener.text(value.substring(shown.length()));
        shown = value;
    }

    void finish(String value) {
        publish(value);
    }
}
