// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import yuphy.engine.common.Lang;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * One operation, including follow-ups and retries. No message, credentials or grant is persisted.
 */
public final class RequestBudget {
    private static final Set<String> PROTECTED =
            Set.of(
                    "model",
                    "base_url",
                    "baseurl",
                    "url",
                    "endpoint",
                    "protocol",
                    "provider",
                    "connection",
                    "connection_id",
                    "messages",
                    "input",
                    "tools",
                    "functions",
                    "tool_choice",
                    "function_call",
                    "stream",
                    "stream_options",
                    "max_tokens",
                    "max_completion_tokens",
                    "max_output_tokens",
                    "reasoning_effort",
                    "reasoning",
                    "temperature",
                    "scope",
                    "data",
                    "budget",
                    "files",
                    "response_format",
                    "n");

    private final ProviderProfile profile;
    private final BooleanSupplier current;
    private final RequestBudget parent;
    final boolean planned;
    private final int limit;
    private final long maxBytes;
    private volatile int httpAttempts, launches;
    private volatile long bytes;
    private long continuationBytes;
    final ResponsesTurn turn = new ResponsesTurn();

    public void forgetContinuation() {
        turn.clear();
    }

    public RequestBudget(
            ProviderProfile profile, int limit, long maxBytes, BooleanSupplier current) {
        this(profile, limit, maxBytes, current, null, false);
    }

    /** Only the plan can authorize a further transmission, even after an explicit refusal. */
    public static RequestBudget planned(
            ProviderProfile profile, int limit, long bytes, BooleanSupplier current) {
        return new RequestBudget(profile, limit, bytes, current, null, true);
    }

    private RequestBudget(
            ProviderProfile profile,
            int limit,
            long maxBytes,
            BooleanSupplier current,
            RequestBudget parent,
            boolean planned) {
        this.planned = planned;
        this.parent = parent;
        if (limit < 1 || maxBytes < 1 || current == null || profile == null)
            throw new IllegalArgumentException();
        this.profile = profile;
        this.limit = limit;
        this.maxBytes = maxBytes;
        this.current = current;
    }

    /** A one-time data grant also consumes its enclosing operation's quota. */
    public RequestBudget oneShot(BooleanSupplier stillAllowed) {
        return new RequestBudget(profile, 1, Long.MAX_VALUE, stillAllowed, this, planned);
    }

    public boolean canOfferTools() {
        return profile.supports(ProviderProfile.Feature.TOOLS)
                && remaining() >= 2
                && current.getAsBoolean();
    }

    public synchronized boolean canContinue() {
        return continuationBytes > 0
                && remaining() > 0
                && maxBytes - bytes >= continuationBytes
                && current.getAsBoolean();
    }

    /**
     * Include the call and minimum tool receipts. Actual output is checked again before sending.
     */
    public synchronized boolean canReport(long extraBytes) {
        return canContinue()
                && extraBytes >= 0
                && extraBytes <= maxBytes - bytes - continuationBytes;
    }

    public synchronized int remaining() {
        return limit - httpAttempts - launches;
    }

    public int httpAttempts() {
        return httpAttempts;
    }

    public int launches() {
        return launches;
    }

    public long bytes() {
        return bytes;
    }

    static LlmException conflict(String field) {
        return new LlmException(
                LlmException.Kind.CONFIG,
                Lang.t(
                                "Check the connection settings. Conflicting field: ",
                                "Проверьте настройки подключения. Конфликт поля: ")
                        + field);
    }

    static void verifyModel(Endpoint endpoint, JsonObject body) throws LlmException {
        if (!new JsonPrimitive(endpoint.model()).equals(body.get("model"))) throw conflict("model");
    }

    /** A new operation only accepts understood options. Ordinary chat keeps provider extensions. */
    public static void verifyOptions(Endpoint endpoint) throws LlmException {
        for (var entry : endpoint.extraParams().entrySet()) {
            String key = entry.getKey();
            var value = entry.getValue();
            if (key.equals("model") && new JsonPrimitive(endpoint.model()).equals(value)) continue;
            if (Set.of("temperature", "top_p", "frequency_penalty", "presence_penalty", "seed")
                            .contains(key)
                    && value instanceof JsonPrimitive p
                    && p.isNumber()
                    && Double.isFinite(p.getAsDouble())) continue;
            String field = key.toLowerCase(Locale.ROOT);
            throw conflict(PROTECTED.contains(field) ? field : "extraParams");
        }
    }

    void verify(Endpoint endpoint, JsonArray tools) throws LlmException {
        verifyOptions(endpoint);
        if (!profile.matches(endpoint)) throw conflict("connection");
        if (tools != null && !tools.isEmpty() && !profile.supports(ProviderProfile.Feature.TOOLS))
            throw conflict("tools");
        if (!profile.supports(ProviderProfile.Feature.TEXT)) throw conflict("input");
    }

    void verifyBody(Endpoint endpoint, JsonObject body, JsonArray tools) throws LlmException {
        verify(endpoint, tools);
        if (endpoint.responses().enabled()) tools = ResponsesRequest.functions(tools, planned);
        if (tools != null && !tools.isEmpty()
                ? !tools.equals(body.get("tools"))
                : body.has("tools")) throw conflict("tools");
        int output = endpoint.maxTokens();
        if (output > 0
                && !(endpoint.responses().enabled()
                        && new JsonPrimitive(output).equals(body.get("max_output_tokens")))
                && !new JsonPrimitive(output).equals(body.get("max_tokens"))
                && !new JsonPrimitive(output).equals(body.get("max_completion_tokens")))
            throw conflict("max_tokens");
        if (profile.outputTokens() > 0 && (output <= 0 || output > profile.outputTokens()))
            throw conflict("max_tokens");
        if (endpoint.effort() != null && !endpoint.effort().isBlank() && !Efforts.present(body))
            throw conflict("reasoning_effort");
        if (profile.supports(ProviderProfile.Feature.STREAMING) && !body.has("stream"))
            throw conflict("stream");
    }

    void verifyInputs(Endpoint endpoint, List<JsonObject> messages) throws LlmException {
        for (var element : messages) {
            if (!Set.of(
                            "role",
                            "content",
                            "name",
                            "tool_calls",
                            "tool_call_id",
                            "reasoning",
                            "reasoning_content")
                    .containsAll(element.keySet())) throw conflict("input");
            var content = element.get("content");
            if (content instanceof JsonArray parts) {
                for (var part : parts) {
                    if (!(part instanceof JsonObject item)) throw conflict("input");
                    if (new JsonPrimitive("text").equals(item.get("type"))
                            && item.keySet().equals(Set.of("type", "text"))
                            && item.get("text") instanceof JsonPrimitive p
                            && p.isString()) continue;
                    if (planned
                            && endpoint.responses().enabled()
                            && limit == 1
                            && profile.supports(ProviderProfile.Feature.PDF)
                            && new JsonPrimitive("pdf").equals(item.get("type"))
                            && item.keySet().equals(Set.of("type", "data"))
                            && item.get("data") instanceof JsonPrimitive data
                            && data.isString()
                            && data.getAsString().startsWith("data:application/pdf;base64,"))
                        continue;
                    if (!new JsonPrimitive("image_url").equals(item.get("type"))
                            || !profile.supports(ProviderProfile.Feature.VISION)
                            || Provider.CODEX.equals(endpoint.baseUrl())
                            || !item.keySet().equals(Set.of("type", "image_url"))
                            || !(item.get("image_url") instanceof JsonObject image)
                            || !Set.of("url", "detail").containsAll(image.keySet())
                            || !(image.get("url") instanceof JsonPrimitive url)
                            || !url.isString()
                            || !url.getAsString().startsWith("data:image/"))
                        throw conflict("vision");
                }
            } else if (content != null
                    && !content.isJsonNull()
                    && (!(content instanceof JsonPrimitive p) || !p.isString()))
                throw conflict("input");
        }
    }

    synchronized void checkSize(long size, boolean withTools) throws LlmException {
        if (!current.getAsBoolean())
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "Access changed. Review the request again.",
                            "Доступ изменился. Проверьте запрос заново."));
        if (remaining() < (withTools ? 2 : 1) || size < 0 || size > maxBytes - bytes)
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "Request limit reached. Tools need a further request for their"
                                    + " results.",
                            "Недостаточно лимита. Для результатов инструментов нужен ещё один"
                                    + " запрос."));
    }

    /** Charge before crossing the boundary, including a failed or cancelled attempt. */
    synchronized void reserve(long size, boolean withTools, boolean cli) throws LlmException {
        checkSize(size, withTools);
        if (parent != null) parent.reserve(size, withTools, cli);
        continuationBytes = withTools ? size : 0;
        bytes += size;
        if (cli) launches++;
        else httpAttempts++;
    }
}
