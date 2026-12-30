// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonObject;

import yuphy.engine.common.Cancel;

import java.io.IOException;

/** A tool as the model sees it. {@code id} is "server/tool". */
public record McpOffer(
        String function, String id, McpConfig.Server server, McpClient client, McpTool tool) {
    public boolean belongsTo(yuphy.engine.api.Host host, yuphy.engine.api.ProjectInfo project) {
        return function != null
                && function.startsWith("mcp__")
                && id != null
                && client != null
                && server != null
                && tool != null
                && id.equals(server.name() + "/" + tool.name())
                && client.owns(host, project, server, tool);
    }

    /** A decision for the current connection cannot authorize another server with the same name. */
    public String permission(yuphy.engine.api.Access access) {
        return client.sessionId() + "/" + access.id() + "/" + client.version() + "/" + id;
    }

    public boolean allowed() {
        return server.allowed().contains(tool.name()) || server.allowed().contains("*");
    }

    /** Calls the tool; the result is ready for the model. */
    public McpReply call(JsonObject args, Cancel cancel) throws IOException {
        return client.call(tool, args, cancel);
    }
}
