// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

/** Follows the progress of an answer. */
public interface AnswerListener {
    /** For requests whose progress nobody watches. */
    AnswerListener SILENT = new AnswerListener() {};

    /** Zero keeps the regular streaming protocol. */
    default int strictBytes() {
        return 0;
    }

    default void text(String delta) {}

    default void thinking(String delta) {}

    /** The model has started to write a call of this tool. */
    default void toolStarted(String name) {}

    /**
     * The answer is asked again: everything shown since the start of this request must be removed.
     */
    default void restart() {}

    default void waiting(String reason, long seconds) {}

    /** The provider refused an optional setting and the request goes on without it. */
    default void dropped(String what) {}
}
