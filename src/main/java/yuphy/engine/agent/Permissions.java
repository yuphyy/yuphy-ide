// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

/** Command permissions shared by the agents of one chat. MCP consent lives with the connection. */
public final class Permissions {
    private boolean commands;

    boolean commands() {
        return commands;
    }

    void allowCommands() {
        commands = true;
    }

    /** What is allowed to one agent of a chat is allowed to the others. */
    void add(Permissions others) {
        commands |= others.commands;
    }
}
