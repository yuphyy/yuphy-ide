// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Owned by one run, never by a client or a saved message. No server-side conversation ID. */
public final class ResponsesTurn {
    private final Map<String, JsonArray> beforeCall = new HashMap<>();
    private ProviderProfile.Identity recipient;
    private String credential;

    void clear() {
        beforeCall.clear();
    }

    public ModelReply chat(
            LlmClient client,
            Endpoint endpoint,
            List<JsonObject> messages,
            JsonArray tools,
            AnswerListener listener,
            Cancel cancel)
            throws LlmException {
        return chat(client, endpoint, messages, tools, listener, cancel, null);
    }

    ModelReply chat(
            LlmClient client,
            Endpoint endpoint,
            List<JsonObject> messages,
            JsonArray tools,
            AnswerListener listener,
            Cancel cancel,
            RequestBudget budget)
            throws LlmException {
        cancel.check();
        if (!endpoint.responses().enabled() || Provider.CODEX.equals(endpoint.baseUrl()))
            throw RequestBudget.conflict("protocol");
        bind(endpoint);
        var body =
                ResponsesRequest.body(
                        endpoint, messages, tools, budget != null && budget.planned, this);
        RequestBudget.verifyModel(endpoint, body);
        if (budget != null) budget.verifyBody(endpoint, body, tools);
        var builder =
                ChatRequest.to(endpoint, "/responses")
                        .header("Content-Type", "application/json")
                        .header("Accept", "text/event-stream, application/json")
                        .timeout(Duration.ofMinutes(15));
        if (budget != null) {
            var count = new PayloadSize();
            Json.GSON.toJson(body, count);
            budget.checkSize(count.bytes(), body.has("tools"));
        }
        var bytes = Json.GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        var request = builder.POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build();
        cancel.check();
        if (budget != null) budget.reserve(bytes.length, body.has("tools"), false);
        var response = client.send(request, endpoint, cancel);
        var in = response.body();
        Runnable close = () -> LlmClient.closeQuietly(in);
        cancel.onCancel(close);
        try (in) {
            cancel.check();
            int status = response.statusCode();
            if (status / 100 != 2) {
                // A gateway may echo the entire request, including encrypted reasoning.
                if (status == 400 || status == 404 || status == 422)
                    throw new LlmException(
                            LlmException.Kind.BAD_REQUEST,
                            status,
                            Lang.t(
                                            "Responses rejected the request. Check the API address,"
                                                    + " model and supported inputs.",
                                            "Запрос Responses отклонён. Проверьте адрес API, модель"
                                                    + " и допустимые форматы.")
                                    + " HTTP "
                                    + status,
                            -1);
                throw ProviderErrors.refusal(status, "", endpoint, LlmClient.retryAfter(response));
            }
            var type =
                    response.headers()
                            .firstValue("Content-Type")
                            .orElse("")
                            .toLowerCase(Locale.ROOT);
            return new ResponsesReader(endpoint, body, listener, this)
                    .read(in, type.contains("application/json"), cancel);
        } catch (IOException failure) {
            cancel.check();
            throw ProviderErrors.network(failure, endpoint);
        } finally {
            cancel.remove(close);
        }
    }

    void bind(Endpoint endpoint) throws LlmException {
        var identity = ProviderProfile.identityOf(endpoint);
        var key = ProviderProfile.revision(endpoint.key());
        if (recipient != null && (!identity.equals(recipient) || !key.equals(credential)))
            throw RequestBudget.conflict("connection");
        recipient = identity;
        credential = key;
    }

    void remember(Map<String, JsonArray> batch) throws LlmException {
        for (var id : batch.keySet())
            if (beforeCall.containsKey(id)) throw RequestBudget.conflict("call_id");
        beforeCall.putAll(batch);
    }

    void append(JsonArray input, String call) {
        var items = beforeCall.get(call);
        if (items != null) input.addAll(items);
    }
}
