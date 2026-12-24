// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonObject;

import yuphy.engine.common.Cancel;

import java.io.IOException;

/** A tool as the model sees it. {@code id} is "server/tool". */
public record McpOffer(
        String function, String id, McpConfig.Server server, McpClient client, McpTool tool) {
    public boolean allowed() {
        return server.allowed().contains(tool.name()) || server.allowed().contains("*");
    }

    /** Calls the tool; the result is ready for the model. */
    public McpReply call(JsonObject args, Cancel cancel) throws IOException {
        return client.call(tool, args, cancel);
    }
}
