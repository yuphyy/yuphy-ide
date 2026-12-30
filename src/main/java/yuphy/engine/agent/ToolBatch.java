// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;
import yuphy.engine.llm.ChatMessage;
import yuphy.engine.llm.ModelReply;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.tool.Tool;
import yuphy.engine.tool.ToolArguments;
import yuphy.engine.tool.ToolResult;
import yuphy.engine.tool.Toolbox;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One ledger per answer in one task. Never a catalogue or an authorization to run a tool. */
final class ToolBatch {
    private static final Set<String> READS = Set.of("Read", "Glob", "Grep");
    private final Map<String, String> seen = new HashMap<>();
    private final Map<String, Receipt> receipts = new LinkedHashMap<>();

    record Receipt(String id, String adapter, String schema, Tool.Effect effect, Outcome outcome) {}

    enum Outcome {
        UNKNOWN,
        OK,
        ERROR,
        TIMEOUT
    }

    List<Receipt> receipts() {
        return List.copyOf(receipts.values());
    }

    /** Agent protocol messages stay in English independently of the UI locale. */
    record Rejection(String message, String russian) {
        String notice() {
            return Lang.t(message, russian);
        }
    }

    Rejection check(
            AnswerContext context,
            Toolbox box,
            JsonArray offered,
            ModelReply reply,
            List<JsonObject> arguments,
            JsonObject assistant) {
        if (reply.incompleteCalls
                || reply.cutOff()
                || "content_filter".equals(reply.finish)
                || arguments.contains(null))
            return reply.cutOff()
                    ? new Rejection(
                            "The call reached the length limit. Split the work into smaller parts.",
                            "Вызов обрезан лимитом токенов.")
                    : new Rejection(
                            "Incomplete tool request. No actions taken.",
                            "Неполный вызов инструмента. Действий не было.");
        Map<String, String> ids = new HashMap<>();
        for (var call : reply.calls) {
            String signature = ProviderProfile.revision(call.name() + "\n" + call.arguments());
            if (signature.equals(seen.get(call.id())))
                return new Rejection(
                        "You have already made exactly this call. Reuse its result instead of"
                            + " replaying it.",
                        "Такой вызов уже был. Повторное действие отменено.");
            if (call.id().isBlank()
                    || ids.put(call.id(), signature) != null
                    || seen.containsKey(call.id()))
                return new Rejection(
                        "Duplicate or missing call ID.", "Повторяющийся или пустой ID вызова.");
        }
        // Legacy chat supports provider aliases, coercion, and ordered multi-edit replies.
        if (context.budget() == null) {
            seen.putAll(ids);
            return null;
        }
        if (reply.generatedCallIds || !"tool_calls".equals(reply.finish))
            return new Rejection(
                    "The provider did not complete the tool request.",
                    "Провайдер не завершил вызов инструмента.");
        var pending = new LinkedHashMap<String, Receipt>();
        var adapter = ProviderProfile.identityOf(context.endpoint()).adapterVersion();
        for (int i = 0; i < reply.calls.size(); i++) {
            var call = reply.calls.get(i);
            Tool tool = box.find(call.name());
            var schema = schema(offered, call.name());
            if (schema == null
                    || tool == null
                    || !tool.name().equals(call.name())
                    || !box.available(tool)
                    || !schema.equals(
                            tool.definition().getAsJsonObject("function").get("parameters")))
                return new Rejection(
                        "This tool was not offered.", "Этот инструмент недоступен для запроса.");
            if (!new ToolArguments(arguments.get(i)).conforms(call.arguments(), schema))
                return new Rejection(
                        "Tool arguments do not match the schema.",
                        "Аргументы не соответствуют схеме инструмента.");
            if (reply.calls.size() > 1
                    && (tool.effect() != Tool.Effect.NOTHING || !READS.contains(call.name())))
                return new Rejection(
                        "Only independent reads can run together.",
                        "Вместе можно выполнить только независимые чтения.");
            pending.put(
                    call.id(),
                    new Receipt(
                            call.id(),
                            adapter,
                            ProviderProfile.revision(schema.toString()),
                            tool.effect(),
                            Outcome.UNKNOWN));
        }
        if (!context.budget().canReport(minimumBytes(assistant, reply)))
            return new Rejection(
                    "No authorized follow-up request.",
                    "Нет разрешённого запроса для передачи результата.");
        // Claim all IDs before the first effect, even if execution is interrupted.
        seen.putAll(ids);
        receipts.putAll(pending);
        return null;
    }

    private static long minimumBytes(JsonObject assistant, ModelReply reply) {
        long bytes = Json.GSON.toJson(assistant).getBytes(StandardCharsets.UTF_8).length + 1L;
        for (var call : reply.calls) {
            JsonObject receipt = ChatMessage.of("tool", "");
            receipt.addProperty("tool_call_id", call.id());
            bytes += Json.GSON.toJson(receipt).getBytes(StandardCharsets.UTF_8).length + 1L;
        }
        return bytes;
    }

    void finish(String id, ToolResult result) {
        receipts.computeIfPresent(
                id,
                (key, receipt) ->
                        new Receipt(
                                id,
                                receipt.adapter(),
                                receipt.schema(),
                                receipt.effect(),
                                result.timedOut()
                                        ? Outcome.TIMEOUT
                                        : result.error() ? Outcome.ERROR : Outcome.OK));
    }

    private static JsonObject schema(JsonArray offered, String name) {
        for (var entry : offered) {
            JsonObject function = entry.getAsJsonObject().getAsJsonObject("function");
            if (name.equals(Json.text(function, "name")))
                return function.getAsJsonObject("parameters");
        }
        return null;
    }
}
