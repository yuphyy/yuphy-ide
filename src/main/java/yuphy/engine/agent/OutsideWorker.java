// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.api.AgentEvents;
import yuphy.engine.api.OutsideAgent;
import yuphy.engine.change.FileJournal;
import yuphy.engine.common.Cancel;
import yuphy.engine.llm.LlmException;
import yuphy.engine.tool.ToolContext;

import java.io.IOException;

/** An agent of another program. It changes files by itself, so the old contents come from it. */
final class OutsideWorker implements Worker {
    private static final int WINDOW = 60_000;

    private final OutsideAgent agent;
    private final ToolContext lead;
    private final AgentEvents events;
    private final Cancel cancel;
    private FileJournal journal = new FileJournal();

    OutsideWorker(OutsideAgent agent, ToolContext lead, AgentEvents events, Cancel cancel) {
        this.agent = agent;
        this.lead = lead;
        this.events = events;
        this.cancel = cancel;
    }

    @Override
    public String label() {
        return agent.label();
    }

    @Override
    public String page() {
        return agent.page();
    }

    @Override
    public boolean remembers() {
        return agent.remembers();
    }

    @Override
    public int window() {
        return WINDOW;
    }

    @Override
    public void journal(FileJournal journal) {
        this.journal = journal;
    }

    @Override
    public String work(String prompt) throws LlmException {
        try {
            return agent.work(
                            prompt,
                            (file, old) -> {
                                journal.remember(file, old);
                                lead.changes().edited().add(file);
                            },
                            events,
                            cancel)
                    .strip();
        } catch (IOException e) {
            cancel.check();
            throw new LlmException(
                    LlmException.Kind.SERVER,
                    e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }
}
