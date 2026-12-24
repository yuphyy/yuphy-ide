// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.api;

import yuphy.engine.common.Cancel;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.BiConsumer;

/**
 * An agent of another program that takes a task of the team. What it remembers goes from one round
 * of the task to the next.
 */
public interface OutsideAgent {
    /** The server, the agent and its model, for the user. */
    String label();

    /** It has worked on this task before. */
    boolean remembers();

    /** The address where the user can look at its work, or an empty string. */
    default String page() {
        return "";
    }

    /**
     * Does a piece of work and returns the last words.
     *
     * @param before gets every file that is about to change and its content, null for a new one
     * @throws IOException with words the user understands
     */
    String work(String prompt, BiConsumer<Path, byte[]> before, AgentEvents events, Cancel cancel)
            throws IOException;
}
