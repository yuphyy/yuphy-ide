// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import yuphy.engine.api.Host;
import yuphy.engine.api.ProjectInfo;

import java.util.List;
import java.util.Map;

/** What the servers give to one answer. */
public record McpOffers(
        List<McpOffer> offers,
        List<String> notices,
        Map<String, String> instructions,
        List<McpStatus> status) {
    public static final McpOffers EMPTY = new McpOffers(List.of(), List.of(), Map.of(), List.of());

    public static McpOffers blocked(String reason) {
        return new McpOffers(List.of(), List.of(reason), Map.of(), List.of());
    }

    public static String changed() {
        return yuphy.engine.common.Lang.t(
                "The tool or its permissions changed. Send a new request.",
                "Инструмент или права изменились. Отправьте запрос заново.");
    }

    /** One configuration read for the whole batch, never one per tool. */
    public boolean current(Host host, ProjectInfo project) {
        if (offers.isEmpty()) return instructions.isEmpty();
        try {
            var configured = McpConfig.parse(host.mcpServers(), host.environment());
            return offers.stream()
                    .allMatch(o -> o.belongsTo(host, project) && configured.contains(o.server()));
        } catch (IllegalArgumentException invalid) {
            return false; // Stale server instructions must not survive malformed replacement
            // settings.
        }
    }

    McpOffer find(String function) {
        for (McpOffer o : offers) if (o.function().equalsIgnoreCase(function)) return o;
        return null;
    }
}
