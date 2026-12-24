// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonObject;

/** Where and how to ask. */
public record Endpoint(
        String baseUrl,
        String key,
        String model,
        String effort,
        int maxTokens,
        String extraHeaders,
        JsonObject extraParams) {
    /** Tells what was learned about one model of a provider from what was learned about another. */
    String id() {
        return baseUrl + "|" + model;
    }

    public Endpoint withEffort(String other) {
        return new Endpoint(baseUrl, key, model, other, maxTokens, extraHeaders, extraParams);
    }

    /** The user controls reasoning with the additional fields from the settings. */
    boolean ownReasoning() {
        return Efforts.present(extraParams);
    }
}
