// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.api;

import com.google.gson.JsonObject;

/**
 * What happens during an answer. An event is a JSON object with a "type": turn, text, think,
 * rewind, status, notice, step, todo, remember, usage, files, edited, start, stopped, error, done.
 */
public interface AgentEvents {
    void send(JsonObject event);

    /**
     * Shows a question to the user and waits: "yes", "always", "no", or "value:" and JSON for a bb
     * question, or "reply:" and plain text for AskUser.
     */
    String ask(String id, JsonObject event);
}
