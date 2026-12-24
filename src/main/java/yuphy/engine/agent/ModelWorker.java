// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.change.FileJournal;
import yuphy.engine.llm.LlmException;
import yuphy.engine.llm.Models;
import yuphy.engine.tool.ToolContext;

import java.io.IOException;

/**
 * A model of a provider. What the user has allowed in the chat is allowed to it too, and the other
 * way round.
 */
final class ModelWorker implements Worker {
    private final Agent agent;
    private final ToolContext lead;
    private final Permissions permissions;

    ModelWorker(Agent agent, ToolContext lead, Permissions permissions) {
        this.agent = agent;
        this.lead = lead;
        this.permissions = permissions;
    }

    @Override
    public String label() {
        return Models.label(agent.endpoint().model());
    }

    @Override
    public boolean remembers() {
        return agent.remembers();
    }

    @Override
    public int window() {
        return agent.window();
    }

    @Override
    public void journal(FileJournal journal) {
        agent.work().changes().journal(journal);
    }

    @Override
    public String work(String prompt) throws LlmException, IOException {
        agent.permissions().add(permissions);
        try {
            return agent.answer(prompt);
        } finally {
            permissions.add(agent.permissions());
            lead.changes().edited().addAll(agent.work().changes().edited());
            lead.ranCommands(agent.work().ranCommands());
        }
    }
}
