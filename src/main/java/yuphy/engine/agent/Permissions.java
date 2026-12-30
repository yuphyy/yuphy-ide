// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import java.util.LinkedHashSet;
import java.util.Set;

/** What the user has allowed in a chat once and for all. */
public final class Permissions {
    private boolean commands;

    /** Scoped by connection generation and access. Legacy IDs are readable but cannot match. */
    private final Set<String> tools = new LinkedHashSet<>();

    boolean commands() {
        return commands;
    }

    void allowCommands() {
        commands = true;
    }

    Set<String> tools() {
        return tools;
    }

    /** What is allowed to one agent of a chat is allowed to the others. */
    void add(Permissions others) {
        commands |= others.commands;
        tools.addAll(others.tools);
    }
}
