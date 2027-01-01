// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonObject;

import yuphy.engine.api.Responses;

/** Where and how to ask. */
public record Endpoint(
        String baseUrl,
        String key,
        String model,
        String effort,
        int maxTokens,
        String extraHeaders,
        JsonObject extraParams,
        String connectionId,
        int contextTokens,
        boolean vision,
        Responses responses) {
    public Endpoint(
            String baseUrl,
            String key,
            String model,
            String effort,
            int maxTokens,
            String extraHeaders,
            JsonObject extraParams,
            String connectionId,
            int contextTokens,
            boolean vision) {
        this(
                baseUrl,
                key,
                model,
                effort,
                maxTokens,
                extraHeaders,
                extraParams,
                connectionId,
                contextTokens,
                vision,
                Responses.OFF);
    }

    public Endpoint(
            String baseUrl,
            String key,
            String model,
            String effort,
            int maxTokens,
            String extraHeaders,
            JsonObject extraParams) {
        this(baseUrl, key, model, effort, maxTokens, extraHeaders, extraParams, "", 0, false);
    }

    /** Tells what was learned about one model of a provider from what was learned about another. */
    String id() {
        return ProviderProfile.revision(
                responses.enabled()
                        + ":"
                        + connectionId.length()
                        + ":"
                        + connectionId
                        + baseUrl.length()
                        + ":"
                        + baseUrl
                        + model
                        + ":"
                        + ProviderProfile.revision(extraHeaders));
    }

    public Endpoint withEffort(String other) {
        return new Endpoint(
                baseUrl,
                key,
                model,
                other,
                maxTokens,
                extraHeaders,
                extraParams,
                connectionId,
                contextTokens,
                vision,
                responses);
    }

    /** The user controls reasoning with the additional fields from the settings. */
    boolean ownReasoning() {
        return Efforts.present(extraParams);
    }
}
