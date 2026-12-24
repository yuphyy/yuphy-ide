// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonElement;

import java.io.IOException;

/** A failure with a message for the user; {@code code} is the JSON-RPC code or 0. */
class McpException extends IOException {
    final int code;
    final transient JsonElement data;

    McpException(String message) {
        this(message, 0, null);
    }

    McpException(String message, int code, JsonElement data) {
        super(message);
        this.code = code;
        this.data = data;
    }
}
