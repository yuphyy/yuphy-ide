// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import java.util.List;
import java.util.Map;

/** What the servers give to one answer. */
public record McpOffers(
        List<McpOffer> offers,
        List<String> notices,
        Map<String, String> instructions,
        List<McpStatus> status) {
    public static final McpOffers EMPTY = new McpOffers(List.of(), List.of(), Map.of(), List.of());

    McpOffer find(String function) {
        for (McpOffer o : offers) if (o.function().equalsIgnoreCase(function)) return o;
        return null;
    }
}
