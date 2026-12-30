// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import yuphy.engine.api.Access;

import java.util.HashMap;
import java.util.Map;

/** A chat and its workers share one live grant set. Returning to an old mode never revives it. */
public final class McpGrants {
    final Access access;
    private volatile boolean current = true;
    private final Map<String, String> grants = new HashMap<>();

    McpGrants(Access access) {
        this.access = access;
    }

    public boolean current() {
        return current;
    }

    synchronized void revoke() {
        current = false;
        grants.clear();
    }

    public synchronized boolean permits(McpOffer offer, Access effective) {
        return current
                && offer.permission(effective)
                        .equals(grants.get(effective.id() + "/" + offer.id()));
    }

    public synchronized void remember(McpOffer offer, Access effective) {
        if (current) grants.put(effective.id() + "/" + offer.id(), offer.permission(effective));
    }
}
