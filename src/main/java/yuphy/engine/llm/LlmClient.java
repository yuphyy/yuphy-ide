// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;
import yuphy.engine.process.ProcessLauncher;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

/**
 * Client of the OpenAI-compatible {@code POST /chat/completions} with streaming and tool calls.
 * Providers differ in details, so a request that is refused because of an optional field is
 * repeated without it, and that is remembered for the provider.
 */
public final class LlmClient {
    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_NETWORK_ATTEMPTS = 3;
    private static final int MAX_ADAPTATIONS = 6;
    private static final int MAX_ERROR_BODY = 64 * 1024;

    private final HttpClient http;
    private final ProcessLauncher launcher;

    public LlmClient(HttpClient http) {
        this(http, null);
    }

    public LlmClient(HttpClient http, ProcessLauncher launcher) {
        this.launcher = launcher;
        this.http = http;
    }

    /**
     * Settings of the client that matter for these servers; the program adds a proxy and
     * certificates.
     */
    public static HttpClient.Builder clientBuilder() {
        return HttpClient.newBuilder()
                // an HTTP/2 upgrade over plain http makes some local servers lose the request body
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NEVER);
    }

    /** A one-time data grant does not authorize retrying or adapting the same payload. */
    public ModelReply chatOnce(
            Endpoint endpoint,
            List<JsonObject> messages,
            JsonArray tools,
            AnswerListener listener,
            Cancel cancel)
            throws LlmException {
        cancel.check();
        if (Provider.CODEX.equals(endpoint.baseUrl()))
            return CodexCli.chat(launcher, endpoint, messages, tools, listener, cancel, null);
        if (endpoint.responses().enabled())
            return new ResponsesTurn()
                    .chat(this, endpoint, messages, tools, listener, cancel, null);
        try {
            return once(
                    endpoint,
                    ProviderQuirks.of(endpoint),
                    messages,
                    tools,
                    new AnswerAssembler(listener),
                    cancel,
                    null);
        } catch (Refused r) {
            throw r.error;
        }
    }

    /** Asks the model; repeats the request after temporary failures. */
    public ModelReply chat(
            Endpoint endpoint,
            List<JsonObject> messages,
            JsonArray tools,
            AnswerListener listener,
            Cancel cancel)
            throws LlmException {
        return exchange(endpoint, messages, tools, listener, cancel, null);
    }

    /** Size of the initial UTF-8 body or CLI stdin. Adaptations are counted when sent. */
    public static long preparedBytes(Endpoint endpoint, List<JsonObject> messages, JsonArray tools)
            throws LlmException {
        return preparedBytes(endpoint, messages, tools, false);
    }

    public static long preparedBytes(
            Endpoint endpoint, List<JsonObject> messages, JsonArray tools, boolean planned)
            throws LlmException {
        return preparedBytes(endpoint, messages, tools, planned, null);
    }

    public static long preparedBytes(
            Endpoint endpoint,
            List<JsonObject> messages,
            JsonArray tools,
            boolean planned,
            RequestBudget budget)
            throws LlmException {
        RequestBudget.verifyOptions(endpoint);
        var size = new PayloadSize();
        if (Provider.CODEX.equals(endpoint.baseUrl()))
            CodexProtocol.appendPrompt(messages, tools, size, planned);
        else if (endpoint.responses().enabled())
            Json.GSON.toJson(
                    ResponsesRequest.body(
                            endpoint,
                            messages,
                            tools,
                            planned,
                            budget == null ? new ResponsesTurn() : budget.turn),
                    size);
        else
            Json.GSON.toJson(
                    ChatRequest.body(endpoint, new ProviderQuirks(), messages, tools), size);
        return size.bytes();
    }

    /** Snapshot queued data before a retry can observe a different tool list or configuration. */
    public ModelReply request(
            Endpoint endpoint,
            List<JsonObject> messages,
            JsonArray tools,
            AnswerListener listener,
            Cancel cancel,
            RequestBudget budget)
            throws LlmException {
        cancel.check();
        var fixed =
                new Endpoint(
                        endpoint.baseUrl(),
                        endpoint.key(),
                        endpoint.model(),
                        endpoint.effort(),
                        endpoint.maxTokens(),
                        endpoint.extraHeaders(),
                        endpoint.extraParams().deepCopy(),
                        endpoint.connectionId(),
                        endpoint.contextTokens(),
                        endpoint.vision(),
                        endpoint.responses());
        var schemas = tools == null ? null : tools.deepCopy();
        budget.verify(fixed, schemas);
        var input = messages.stream().map(JsonObject::deepCopy).toList();
        budget.verifyInputs(fixed, input);
        return exchange(fixed, input, schemas, listener, cancel, budget);
    }

    private ModelReply exchange(
            Endpoint endpoint,
            List<JsonObject> messages,
            JsonArray tools,
            AnswerListener listener,
            Cancel cancel,
            RequestBudget budget)
            throws LlmException {
        if (Provider.CODEX.equals(endpoint.baseUrl()))
            return CodexCli.chat(launcher, endpoint, messages, tools, listener, cancel, budget);
        if (endpoint.responses().enabled())
            return (budget == null ? new ResponsesTurn() : budget.turn)
                    .chat(this, endpoint, messages, tools, listener, cancel, budget);
        ProviderQuirks quirks = budget == null ? ProviderQuirks.of(endpoint) : new ProviderQuirks();
        int failures = 0, adaptations = 0;
        while (true) {
            cancel.check();
            AnswerAssembler answer =
                    new AnswerAssembler(listener, budget != null && budget.planned);
            try {
                return once(endpoint, quirks, messages, tools, answer, cancel, budget);
            } catch (Refused r) {
                if (budget != null && budget.planned) {
                    if (r.request.has("tools")
                            && Json.uniqueObject(r.answer)
                            && Json.parse(r.answer).size() == 1
                            && Json.parse(r.answer).get("error") instanceof JsonObject error
                            && java.util.Set.of("message", "type", "code", "param")
                                    .containsAll(error.keySet())
                            && "tools".equals(Json.text(error, "param"))
                            && "unsupported_parameter".equals(Json.text(error, "code")))
                        r.error.refusedToolsField = true;
                    throw r.error;
                }
                if (answer.shown()) listener.restart();
                if (budget != null
                        && budget.remaining() <= (tools == null || tools.isEmpty() ? 0 : 1))
                    throw r.error;
                if (adaptations++ >= MAX_ADAPTATIONS
                        || !quirks.learn(r.error, r.answer, r.request, endpoint, listener))
                    throw r.error;
            } catch (LlmException e) {
                cancel.check();
                if (budget != null && budget.planned) throw e;
                if (answer.shown()) listener.restart();
                int limit =
                        e.kind() == LlmException.Kind.NETWORK ? MAX_NETWORK_ATTEMPTS : MAX_ATTEMPTS;
                if (!e.retryable()
                        || ++failures >= limit
                        || (budget != null
                                && budget.remaining()
                                        <= (tools == null || tools.isEmpty() ? 0 : 1))) throw e;
                pause(e, failures, listener, cancel);
            }
        }
    }

    private static void pause(
            LlmException e, int failures, AnswerListener listener, Cancel cancel) {
        long seconds =
                e.retryAfter() >= 0
                        ? Math.min(e.retryAfter(), 120)
                        : Math.min(60, 2L << (failures - 1));
        listener.waiting(
                switch (e.kind()) {
                    case NETWORK ->
                            Lang.t("No connection to the provider", "Нет связи с провайдером");
                    case RATE ->
                            Lang.t(
                                    "The provider's request limit is reached",
                                    "Лимит запросов провайдера");
                    default ->
                            Lang.t(
                                    "The provider is temporarily unavailable",
                                    "Провайдер временно недоступен");
                },
                seconds);
        cancel.sleep(seconds * 1000);
    }

    /** A 400/422 answer that may be caused by an optional field. */
    private static final class Refused extends Exception {
        final transient LlmException error;
        final String answer;
        final transient JsonObject request;

        Refused(LlmException error, String answer, JsonObject request) {
            super(null, null, false, false);
            this.error = error;
            this.answer = answer;
            this.request = request;
        }
    }

    private ModelReply once(
            Endpoint endpoint,
            ProviderQuirks quirks,
            List<JsonObject> messages,
            JsonArray tools,
            AnswerAssembler answer,
            Cancel cancel,
            RequestBudget budget)
            throws LlmException, Refused {
        JsonObject body = ChatRequest.body(endpoint, quirks, messages, tools);
        RequestBudget.verifyModel(endpoint, body);
        if (budget != null) budget.verifyBody(endpoint, body, tools);
        HttpRequest request =
                ChatRequest.to(endpoint, "/chat/completions")
                        .header("Content-Type", "application/json")
                        .header(
                                "Accept",
                                quirks.noStream
                                        ? "application/json"
                                        : "text/event-stream, application/json")
                        .POST(
                                HttpRequest.BodyPublishers.ofByteArray(
                                        Json.GSON.toJson(body).getBytes(StandardCharsets.UTF_8)))
                        .timeout(Duration.ofMinutes(15))
                        .build();
        cancel.check();
        if (budget != null)
            budget.reserve(
                    request.bodyPublisher().orElseThrow().contentLength(),
                    body.has("tools"),
                    false);
        HttpResponse<InputStream> response = send(request, endpoint, cancel);
        InputStream in = response.body();
        Runnable close = () -> closeQuietly(in);
        cancel.onCancel(close);
        try (in) {
            if (response.statusCode() / 100 != 2) throw refusal(response, in, endpoint, body);
            String type =
                    response.headers()
                            .firstValue("Content-Type")
                            .orElse("")
                            .toLowerCase(Locale.ROOT);
            AnswerReader reader = new AnswerReader(endpoint, answer);
            var bounded =
                    answer.strictBytes() > 0 ? new BoundedReply(in, answer.strictBytes()) : in;
            return type.contains("application/json")
                    ? reader.whole(new String(bounded.readAllBytes(), StandardCharsets.UTF_8))
                    : reader.stream(bounded);
        } catch (IOException e) {
            cancel.check();
            throw ProviderErrors.network(e, endpoint);
        } finally {
            cancel.remove(close);
        }
    }

    /**
     * Throws {@link Refused} when another form of the request may help, returns the error
     * otherwise.
     */
    private static LlmException refusal(
            HttpResponse<?> response, InputStream in, Endpoint endpoint, JsonObject request)
            throws IOException, Refused {
        String text = new String(in.readNBytes(MAX_ERROR_BODY), StandardCharsets.UTF_8);
        int status = response.statusCode();
        LlmException e = ProviderErrors.refusal(status, text, endpoint, retryAfter(response));
        if (status == 400 || status == 422) throw new Refused(e, text, request);
        return e;
    }

    /** Sends the request so that Stop works while the provider has not answered yet. */
    HttpResponse<InputStream> send(HttpRequest req, Endpoint endpoint, Cancel cancel)
            throws LlmException {
        CompletableFuture<HttpResponse<InputStream>> f =
                http.sendAsync(req, HttpResponse.BodyHandlers.ofInputStream());
        Runnable abort = () -> f.cancel(true);
        cancel.onCancel(abort);
        try {
            return f.get();
        } catch (CancellationException e) {
            throw new Cancel.Cancelled();
        } catch (InterruptedException e) {
            f.cancel(true);
            Thread.currentThread().interrupt();
            throw new Cancel.Cancelled();
        } catch (ExecutionException e) {
            cancel.check();
            Throwable c = e.getCause();
            String m = String.valueOf(c == null ? null : c.getMessage());
            // the JDK client turns a 401 without WWW-Authenticate into an exception
            if (m.contains("header missing for response code 401"))
                throw ProviderErrors.refusal(401, "", endpoint, -1);
            if (m.contains("header missing for response code 407"))
                throw ProviderErrors.refusal(407, "", endpoint, -1);
            throw ProviderErrors.network(c instanceof Exception x ? x : e, endpoint);
        } finally {
            cancel.remove(abort);
        }
    }

    // --------------------------------------------------------------- models --

    /** Model IDs from the local CLI or the provider’s GET /models. */
    public List<String> models(Endpoint endpoint, Cancel cancel) throws LlmException {
        if (Provider.CODEX.equals(endpoint.baseUrl())) {
            List<String> ids = new ArrayList<>();
            ids.add(Provider.CODEX_DEFAULT);
            for (var model : CodexCatalog.load(launcher, cancel)) ids.add(model.id());
            return ids;
        }
        HttpResponse<InputStream> resp =
                send(
                        ChatRequest.to(endpoint, "/models")
                                .header("Accept", "application/json")
                                .timeout(Duration.ofSeconds(30))
                                .GET()
                                .build(),
                        endpoint,
                        cancel);
        String text;
        try (InputStream in = resp.body()) {
            text = new String(in.readNBytes(8 << 20), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw ProviderErrors.network(e, endpoint);
        }
        if (resp.statusCode() / 100 != 2)
            throw ProviderErrors.refusal(resp.statusCode(), text, endpoint, -1);
        return names(text, endpoint);
    }

    private static List<String> names(String text, Endpoint endpoint) throws LlmException {
        JsonElement root;
        try {
            root = JsonParser.parseString(text);
        } catch (RuntimeException e) {
            throw new LlmException(
                    LlmException.Kind.SERVER,
                    Lang.t(
                                    "The provider sent a list of models that makes no sense: ",
                                    "Провайдер прислал непонятный список моделей: ")
                            + ProviderErrors.clip(text, endpoint));
        }
        JsonElement data = root.isJsonObject() ? root.getAsJsonObject().get("data") : root;
        List<String> ids = new ArrayList<>();
        if (data != null && data.isJsonArray()) {
            for (JsonElement e : data.getAsJsonArray()) {
                String id = e.isJsonObject() ? Json.text(e.getAsJsonObject(), "id") : null;
                if (Models.valid(id) && !ids.contains(id)) ids.add(id);
            }
        }
        ids.sort(String.CASE_INSENSITIVE_ORDER);
        return ids;
    }

    // --------------------------------------------------------------- errors --

    static long retryAfter(HttpResponse<?> r) {
        try {
            return Long.parseLong(r.headers().firstValue("Retry-After").orElse("").trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
            // the answer has been read or is not needed
        }
    }
}
