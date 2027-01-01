// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Reads the answer of a provider, streamed or whole. */
final class AnswerReader {
    /** Silence in the middle of an answer after which the connection counts as lost. */
    private static final long IDLE_TIMEOUT_MS = 5 * 60_000;

    private static final int MAX_ERROR_BODY = 64 * 1024;

    private final Endpoint endpoint;
    private final AnswerAssembler answer;

    AnswerReader(Endpoint endpoint, AnswerAssembler answer) {
        this.endpoint = endpoint;
        this.answer = answer;
    }

    /** An answer that came as a whole (the provider does not stream, or ignored the request to). */
    ModelReply whole(String text) throws LlmException {
        JsonObject o = Json.parse(text);
        if (o == null)
            throw new LlmException(
                    LlmException.Kind.SERVER,
                    Lang.t(
                                    "The provider sent an answer that makes no sense: ",
                                    "Провайдер прислал непонятный ответ: ")
                            + ProviderErrors.clip(text, endpoint));
        failOnError(o);
        answer.usage(o);
        JsonObject choice = firstChoice(o);
        if (choice == null)
            throw new LlmException(
                    LlmException.Kind.SERVER,
                    Lang.t(
                                    "The provider's answer has no choices: ",
                                    "В ответе провайдера нет choices: ")
                            + ProviderErrors.clip(text, endpoint));
        validateCalls(choice, text);
        take(choice, "message");
        return answer.done();
    }

    /** Server-sent events, one piece of the answer in each. */
    ModelReply stream(InputStream in) throws IOException, LlmException {
        try (SilenceGuard guard = new SilenceGuard(in, IDLE_TIMEOUT_MS)) {
            BufferedReader lines =
                    new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            StringBuilder event = new StringBuilder(), other = new StringBuilder();
            boolean anyEvent = false, ended = false;
            for (String line; !ended && (line = lines.readLine()) != null; ) {
                guard.heard();
                if (line.startsWith("data:")) {
                    String data = line.substring(5).trim();
                    ended = data.equals("[DONE]");
                    if (!ended && piece(event, data)) anyEvent = true;
                } else if (line.isEmpty()) {
                    if (!event.isEmpty()) answer.reply.incompleteCalls = true;
                    event.setLength(0);
                } else if (!isField(line) && other.length() < MAX_ERROR_BODY) {
                    other.append(line).append('\n');
                }
            }
            if (!anyEvent) return notAStream(other.toString());
            if (!event.isEmpty()) answer.reply.incompleteCalls = true;
            if (!ended && answer.reply.finish.isEmpty()) {
                throw new LlmException(
                        LlmException.Kind.NETWORK,
                        Lang.t(
                                "The connection to the provider broke in the middle of the answer.",
                                "Связь с провайдером оборвалась посреди ответа."));
            }
        }
        return answer.done();
    }

    private static boolean isField(String line) {
        return line.startsWith(":")
                || line.startsWith("event:")
                || line.startsWith("id:")
                || line.startsWith("retry:");
    }

    /** False when the event is not complete yet: some providers split it into several lines. */
    private boolean piece(StringBuilder event, String data) throws LlmException {
        if (event.length() > 0) event.append('\n');
        JsonObject o = Json.parse(event.append(data).toString());
        if (o == null) return false;
        failOnError(o);
        answer.usage(o);
        JsonObject choice = firstChoice(o);
        if (choice != null) {
            validateCalls(choice, event);
            take(choice, choice.has("delta") ? "delta" : "message");
        }
        event.setLength(0);
        return true;
    }

    // Gson keeps the last duplicate key. Check the original bytes before an action can rely on
    // them.
    private void validateCalls(JsonObject choice, CharSequence raw) {
        if (answer.strict() && !Json.uniqueObject(raw.toString()))
            answer.reply.incompleteCalls = true;
        if (choice.get(choice.has("delta") ? "delta" : "message") instanceof JsonObject message
                && message.has("tool_calls")
                && !Json.uniqueObject(raw.toString())) answer.reply.incompleteCalls = true;
    }

    /** Plain JSON with another content type, or an error page. */
    private ModelReply notAStream(String text) throws LlmException {
        JsonObject o = Json.parse(text);
        if (o != null && (o.has("choices") || o.has("error"))) return whole(text);
        throw new LlmException(
                LlmException.Kind.SERVER,
                Lang.t(
                                "The provider sent an empty or broken answer",
                                "Провайдер прислал пустой или непонятный ответ")
                        + (text.isEmpty() ? "." : ": " + ProviderErrors.clip(text, endpoint)));
    }

    private void failOnError(JsonObject o) throws LlmException {
        if (o.has("error") && !o.get("error").isJsonNull())
            throw ProviderErrors.inAnswer(o, endpoint);
    }

    private void take(JsonObject choice, String field) {
        JsonElement message = choice.get(field);
        if (message != null && message.isJsonObject()) answer.delta(message.getAsJsonObject());
        answer.finish(choice);
    }

    private static JsonObject firstChoice(JsonObject o) {
        JsonElement c = o.get("choices");
        if (c == null || !c.isJsonArray() || c.getAsJsonArray().isEmpty()) return null;
        JsonElement first = c.getAsJsonArray().get(0);
        return first.isJsonObject() ? first.getAsJsonObject() : null;
    }
}
