// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonElement;

/** The server refused an HTTP request. */
final class HttpRefusal extends McpException {
    final int status;

    HttpRefusal(int status, String message, int code, JsonElement data) {
        super(message, code, data);
        this.status = status;
    }

    /** Only servers of the new protocol use these codes. */
    boolean modern() {
        return code == -32020 || code == -32021 || code == -32022;
    }
}
