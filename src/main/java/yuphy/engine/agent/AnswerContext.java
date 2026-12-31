// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.api.AgentConfig;
import yuphy.engine.api.AgentEvents;
import yuphy.engine.api.Host;
import yuphy.engine.api.ProjectInfo;
import yuphy.engine.common.Cancel;
import yuphy.engine.llm.Endpoint;
import yuphy.engine.llm.RequestBudget;
import yuphy.engine.mcp.McpGrants;
import yuphy.engine.mcp.McpServers;

import java.nio.file.Path;

/**
 * Everything one answer needs.
 *
 * @param chatDir folder of the chat
 * @param endpoint the model; null when a program outside leads the team
 */
public record AnswerContext(
        Host host,
        ProjectInfo project,
        AgentConfig config,
        Path chatDir,
        Endpoint endpoint,
        McpServers servers,
        AgentEvents events,
        Cancel cancel,
        McpGrants grants,
        RequestBudget budget) {
    public AnswerContext(
            Host host,
            ProjectInfo project,
            AgentConfig config,
            Path chatDir,
            Endpoint endpoint,
            McpServers servers,
            AgentEvents events,
            Cancel cancel,
            McpGrants grants) {
        this(host, project, config, chatDir, endpoint, servers, events, cancel, grants, null);
    }

    public AnswerContext bounded(RequestBudget limits) {
        return new AnswerContext(
                host,
                project,
                config,
                chatDir,
                endpoint,
                servers,
                events,
                cancel,
                grants,
                java.util.Objects.requireNonNull(limits));
    }

    public AnswerContext(
            Host host,
            ProjectInfo project,
            AgentConfig config,
            Path chatDir,
            Endpoint endpoint,
            McpServers servers,
            AgentEvents events,
            Cancel cancel) {
        this(
                host,
                project,
                config,
                chatDir,
                endpoint,
                servers,
                events,
                cancel,
                servers == null ? null : servers.grants(project, chatDir, config.access()));
    }

    /** The same answer for another agent. */
    AnswerContext with(AgentConfig otherConfig, Endpoint otherEndpoint, AgentEvents otherEvents) {
        return new AnswerContext(
                host,
                project,
                otherConfig,
                chatDir,
                otherEndpoint,
                servers,
                otherEvents,
                cancel,
                grants,
                budget);
    }
}
