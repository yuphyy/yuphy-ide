// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.change.FileJournal;
import yuphy.engine.llm.LlmException;

import java.io.IOException;

/**
 * Who does the work of a member of the team: a model of a provider or an agent of another program.
 */
interface Worker {
    /** The model, for the user. */
    String label();

    /** The address where the user can look at the work, or an empty string. */
    default String page() {
        return "";
    }

    /** It has worked on this task before. */
    boolean remembers();

    /** How many tokens it can read at once. */
    int window();

    /** Where the old contents of the files go that it changes from now on. */
    void journal(FileJournal journal);

    /** Returns the last words. */
    String work(String prompt) throws LlmException, IOException;
}
