// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a model of a provider does not accept, learned from its refusals. Optional fields are left
 * out one by one until it answers.
 */
final class ProviderQuirks {
    private static final Map<String, ProviderQuirks> KNOWN = new ConcurrentHashMap<>();
    private static final String EFFORT_REFUSED =
            Lang.both(
                    "The provider did not accept the thinking level: the request was sent without"
                            + " it.",
                    "Провайдер не принял уровень размышления: запрос отправлен без него.");

    volatile boolean noStreamOptions;
    volatile boolean noEffort;

    /** Do not send chat_template_kwargs next to the switch of reasoning. */
    volatile boolean plainSwitch;

    /** Do not return the model's earlier reasoning. */
    volatile boolean noReasoningBack;

    /** Every message with tool calls must have reasoning, even a placeholder. */
    volatile boolean fillReasoning;

    volatile boolean completionTokens;
    volatile boolean noStream;

    static ProviderQuirks of(Endpoint endpoint) {
        return KNOWN.computeIfAbsent(endpoint.id(), k -> new ProviderQuirks());
    }

    /**
     * Turns off the field the provider complained about. False when there is nothing left to turn
     * off.
     */
    boolean learn(
            LlmException error,
            String answer,
            JsonObject request,
            Endpoint endpoint,
            AnswerListener listener) {
        String said = answer.toLowerCase(Locale.ROOT);
        boolean fits = error.kind() != LlmException.Kind.CONTEXT;
        if (request.has("max_tokens")
                && said.contains("max_completion_tokens")
                && !completionTokens) {
            completionTokens = true;
            return true;
        }
        if (wantsReasoning(said)) {
            if (fillReasoning) return false;
            fillReasoning = true;
            noReasoningBack = false;
            return true;
        }
        if (!noReasoningBack && !fillReasoning && hasReasoning(request) && refusesReasoning(said)) {
            noReasoningBack = true;
            return true;
        }
        boolean switched = Efforts.present(request) && !endpoint.ownReasoning();
        if (switched
                && request.has("chat_template_kwargs")
                && !plainSwitch
                && (said.contains("chat_template") || !ProviderErrors.mentionsTools(said))
                && fits) {
            plainSwitch = true;
            return true;
        }
        if (switched && !noEffort && hasAny(said, "reasoning", "effort", "thinking"))
            return dropEffort(listener);
        // some providers answer only "bad request" to an unknown field, so this one is dropped
        // first
        if (request.has("stream_options") && !noStreamOptions && fits) {
            noStreamOptions = true;
            return true;
        }
        if (request.has("stream") && said.contains("stream") && !noStream) {
            noStream = true;
            return true;
        }
        if (switched && !noEffort && fits && !ProviderErrors.mentionsTools(said))
            return dropEffort(listener);
        return false;
    }

    private boolean dropEffort(AnswerListener listener) {
        noEffort = true;
        listener.dropped(Lang.pick(EFFORT_REFUSED));
        return true;
    }

    /**
     * DeepSeek wants the reasoning of every step with tools; steps of another model may not have
     * it.
     */
    private static boolean wantsReasoning(String said) {
        return said.contains("reasoning_content") && hasAny(said, "must be passed", "missing");
    }

    /** Others do not know the field with the reasoning of the earlier steps. */
    private static boolean refusesReasoning(String said) {
        return said.contains("reasoning_content")
                || said.contains("messages")
                        && hasAny(
                                said,
                                "extra",
                                "unexpected",
                                "unknown",
                                "unrecognized",
                                "additional");
    }

    private static boolean hasAny(String said, String... words) {
        for (String word : words) if (said.contains(word)) return true;
        return false;
    }

    private static boolean hasReasoning(JsonObject request) {
        for (JsonElement m : request.getAsJsonArray("messages")) {
            if (m.getAsJsonObject().has("reasoning_content")
                    || m.getAsJsonObject().has("reasoning")) return true;
        }
        return false;
    }
}
