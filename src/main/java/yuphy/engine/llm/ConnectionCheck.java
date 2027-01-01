// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import yuphy.engine.api.AgentConfig;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.process.ProcessLauncher;

import java.io.IOException;
import java.io.StringReader;
import java.net.http.HttpClient;
import java.util.List;
import java.util.Locale;

/**
 * The button "Check the connection": asks the model to call a tool, which is what the agent needs
 * from it.
 */
public final class ConnectionCheck {
    /**
     * @param text result for the user
     * @param baseUrl the address that worked when it differs from the given one, otherwise null
     */
    public record Result(boolean ok, String text, String baseUrl) {}

    private ConnectionCheck() {}

    public static Result run(HttpClient http, AgentConfig cfg, String key) {
        return run(http, cfg, key, null);
    }

    public static Result run(
            HttpClient http, AgentConfig cfg, String key, ProcessLauncher launcher) {
        return run(http, cfg, key, launcher, new Cancel());
    }

    public static Result run(
            HttpClient http, AgentConfig cfg, String key, ProcessLauncher launcher, Cancel cancel) {
        Endpoint ep;
        try {
            ep = EndpointFactory.create(cfg, key, cfg.model(), cfg.effort());
        } catch (LlmException e) {
            return new Result(false, e.getMessage(), null);
        }
        try {
            return new Result(true, ask(http, ep, launcher, cancel), null);
        } catch (LlmException e) {
            // the usual mistake is an address without the version
            if (!ep.responses().enabled()
                    && e.kind() == LlmException.Kind.NOT_FOUND
                    && !Provider.CODEX.equals(ep.baseUrl())
                    && !ep.baseUrl().matches(".*/v\\d+.*")) {
                Endpoint v1 =
                        new Endpoint(
                                ep.baseUrl() + "/v1",
                                ep.key(),
                                ep.model(),
                                ep.effort(),
                                ep.maxTokens(),
                                ep.extraHeaders(),
                                ep.extraParams(),
                                ep.connectionId(),
                                ep.contextTokens(),
                                ep.vision());
                try {
                    return new Result(
                            true,
                            ask(http, v1, launcher, cancel)
                                    + Lang.t(
                                            " The address was corrected: /v1 was added to it.",
                                            " Адрес исправлен: к нему добавлено /v1."),
                            v1.baseUrl());
                } catch (LlmException ignored) {
                    // the first answer explains more
                }
            }
            return new Result(false, e.getMessage(), null);
        }
    }

    private static boolean checked(List<ToolCall> calls) {
        if (calls.size() != 1 || !"check".equals(calls.getFirst().name())) return false;
        String args = calls.getFirst().arguments();
        if (args == null) return false;
        try (var reader = new JsonReader(new StringReader(args))) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginObject();
            if (!reader.hasNext()
                    || !"word".equals(reader.nextName())
                    || reader.peek() != JsonToken.STRING
                    || !"ok".equals(reader.nextString())
                    || reader.hasNext()) return false;
            reader.endObject();
            return reader.peek() == JsonToken.END_DOCUMENT;
        } catch (IOException | IllegalStateException e) {
            return false;
        }
    }

    private static String ask(HttpClient http, Endpoint ep, ProcessLauncher launcher, Cancel cancel)
            throws LlmException {
        boolean[] dropped = {false};
        AnswerListener sink =
                new AnswerListener() {
                    @Override
                    public void dropped(String what) {
                        dropped[0] = true;
                    }
                };
        long started = System.currentTimeMillis();
        ModelReply r =
                new LlmClient(http, launcher)
                        .chat(
                                ep,
                                List.of(
                                        ChatMessage.of(
                                                "system",
                                                "This is a check of tool calling. Always answer by"
                                                        + " calling a tool."),
                                        ChatMessage.of(
                                                "user", "Call the tool check with the word ok.")),
                                probeTool(),
                                sink,
                                cancel);
        double sec = (System.currentTimeMillis() - started) / 1000.0;
        String took =
                String.format(Locale.ROOT, "%.1f", sec).replace('.', ',') + Lang.t(" s", " с");
        String effort =
                dropped[0]
                        ? Lang.t(
                                " This model does not accept a thinking level, so it will not be"
                                        + " sent.",
                                " Уровень размышления эта модель не принимает: он не будет"
                                        + " передаваться.")
                        : "";
        if (Provider.CODEX.equals(ep.baseUrl()) && !checked(r.calls)) {
            throw new LlmException(
                    LlmException.Kind.BAD_REQUEST,
                    Lang.t(
                            "Codex replied, but did not return a single check call with word = ok."
                                    + " Tool use is unconfirmed.",
                            "Codex ответил, но не вернул один вызов check со значением word = ok."
                                    + " Работа инструментов не подтверждена."));
        }
        if (!r.calls.isEmpty())
            return Lang.t(
                            "The connection works and the model can call tools (answered in ",
                            "Подключение работает, модель умеет вызывать инструменты (ответ за ")
                    + took
                    + ")."
                    + effort;
        return Lang.t("The model answers (", "Модель отвечает (")
                + took
                + Lang.t(
                        "), but it did not call the tool. It may not work as an agent: ",
                        "), но инструмент не вызвала. Работа агентом с ней может не получиться: ")
                + Lang.t(
                        "check whether it supports function calling.",
                        "проверьте, поддерживает ли она function calling.")
                + effort;
    }

    /** The simplest tool: one text. */
    private static JsonArray probeTool() {
        JsonObject value = new JsonObject();
        value.addProperty("type", "string");
        value.addProperty("description", "Any word");
        JsonObject props = new JsonObject();
        props.add("word", value);
        JsonObject params = new JsonObject();
        params.addProperty("type", "object");
        params.add("properties", props);
        JsonArray required = new JsonArray();
        required.add("word");
        params.add("required", required);
        JsonObject f = new JsonObject();
        f.addProperty("name", "check");
        f.addProperty("description", "Confirms that tools work.");
        f.add("parameters", params);
        JsonObject t = new JsonObject();
        t.addProperty("type", "function");
        t.add("function", f);
        JsonArray tools = new JsonArray();
        tools.add(t);
        return tools;
    }

    /** Models the provider offers, for the settings page. */
    public static List<String> models(HttpClient http, AgentConfig cfg, String key)
            throws LlmException {
        // the list does not depend on a model; the folder for Yandex is still taken from the model
        // URI
        String model = Models.valid(cfg.model()) ? cfg.model() : "none";
        return new LlmClient(http)
                .models(EndpointFactory.create(cfg, key, model, ""), new Cancel());
    }
}
