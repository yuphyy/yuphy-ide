// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonObject;

import yuphy.engine.api.AgentConfig;
import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;

public final class EndpointFactory {
    private EndpointFactory() {}

    /** A stale explicit choice needs attention. Only a compatible default may be inherited. */
    public static String reasoning(AgentConfig cfg, String model, String selected, String inherited)
            throws LlmException {
        if (!Provider.CODEX.equals(cfg.baseUrl()))
            return Efforts.pick(model, cfg.codexModels(), selected, inherited);
        if (selected == null || selected.isBlank())
            return inherited != null && CodexCatalog.accepts(model, cfg.codexModels(), inherited)
                    ? inherited
                    : "";
        if (!CodexCatalog.accepts(model, cfg.codexModels(), selected))
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "The selected Codex reasoning level is unavailable. Choose Auto or"
                                    + " another level.",
                            "Выбранный уровень размышления Codex недоступен. Выберите «Авто» или"
                                    + " другой уровень."));
        return selected;
    }

    /** Puts the settings together; the mistakes in them become messages for the user. */
    public static Endpoint create(AgentConfig cfg, String key, String model, String effort)
            throws LlmException {
        String url = Provider.endpoint(cfg.baseUrl());
        if (url == null)
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "The API address is not set. Open the settings and choose a provider.",
                            "Не указан адрес API. Откройте настройки и выберите провайдера."));
        if (!Models.valid(model))
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "The model is not set. Enter the model name in the settings.",
                            "Не указана модель. Введите Model URI в настройках."));
        if (Provider.CODEX.equals(url)) {
            effort = reasoning(cfg, model, effort, "");
            var entry = CodexCatalog.find(model, cfg.codexModels());
            if (entry != null) model = entry.id();
            return new Endpoint(
                    url,
                    "",
                    model,
                    effort,
                    0,
                    "",
                    new JsonObject(),
                    cfg.connectionId(),
                    cfg.contextTokens(),
                    cfg.vision());
        }
        if (cfg.responses().enabled()
                && cfg.extraParams() != null
                && !cfg.extraParams().isBlank()
                && !Json.uniqueObject(cfg.extraParams()))
            throw RequestBudget.conflict("extraParams");
        return new Endpoint(
                url,
                key == null ? "" : key.trim(),
                model,
                effort,
                cfg.maxTokens(),
                cfg.extraHeaders(),
                params(cfg.extraParams()),
                cfg.connectionId(),
                cfg.contextTokens(),
                cfg.vision(),
                cfg.responses());
    }

    private static JsonObject params(String json) throws LlmException {
        if (json == null || json.isBlank()) return new JsonObject();
        JsonObject o = Json.parse(json);
        if (o == null)
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "The additional request fields in the settings are not a JSON object."
                                    + " Example: {\"temperature\": 0.2}",
                            "Дополнительные параметры запроса в настройках — не JSON-объект."
                                    + " Пример: {\"temperature\": 0.2}"));
        return o;
    }
}
