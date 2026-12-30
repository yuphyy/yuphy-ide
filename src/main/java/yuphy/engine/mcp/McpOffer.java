// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonObject;

import yuphy.engine.common.Cancel;

import java.io.IOException;

/** A tool as the model sees it. {@code id} is "server/tool". */
public record McpOffer(
        String function,
        String id,
        McpConfig.Server server,
        McpClient client,
        McpTool tool,
        String generation) {

    public McpOffer(
            String function, String id, McpConfig.Server server, McpClient client, McpTool tool) {
        this(function, id, server, client, tool, client == null ? "" : client.sessionId());
    }

    /** Only an explicit rejection before dispatch permits a new attempt. */
    public static final class Expired extends McpException {
        Expired() {
            super(McpOffers.changed());
        }
    }

    public boolean configured(yuphy.engine.api.Host host) {
        try {
            return McpConfig.parse(host.mcpServers(), host.environment()).contains(server);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public boolean matches(McpOffer prior) {
        return function.equals(prior.function)
                && id.equals(prior.id)
                && server.equals(prior.server)
                && tool.equals(prior.tool)
                && client.sameServer(prior.client);
    }

    public boolean belongsTo(yuphy.engine.api.Host host, yuphy.engine.api.ProjectInfo project) {
        return function != null
                && function.startsWith("mcp__")
                && id != null
                && client != null
                && client.sessionId().equals(generation)
                && server != null
                && tool != null
                && id.equals(server.name() + "/" + tool.name())
                && client.owns(host, project, server, tool);
    }

    /** A decision for the current connection cannot authorize another server with the same name. */
    public String permission(yuphy.engine.api.Access access) {
        return generation + "/" + access.id() + "/" + client.version() + "/" + id;
    }

    public boolean allowed() {
        return server.allowed().contains(tool.name()) || server.allowed().contains("*");
    }

    /** Calls the tool; the result is ready for the model. */
    public McpReply call(JsonObject args, Cancel cancel, McpGrants grants) throws IOException {
        return client.call(tool, args, cancel, grants);
    }
}
