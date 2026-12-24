// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.api;

/**
 * An agent of the team.
 *
 * @param kind {@link #WORK} changes files, {@link #REVIEW} checks what was changed, {@link #HELP}
 *     only looks and answers
 * @param purpose when to call it, for the agent of the chat
 * @param instructions its own AGENTS.md
 * @param connection id for {@link Host#connection}, empty for the model of the chat
 * @param model one of the models of the connection, empty for its main one
 */
public record Role(
        String id,
        String name,
        String kind,
        String purpose,
        String instructions,
        String connection,
        String model,
        String effort) {
    public static final String WORK = "work", REVIEW = "review", HELP = "help";

    public boolean works() {
        return kind.equals(WORK);
    }

    public boolean reviews() {
        return kind.equals(REVIEW);
    }

    public boolean helps() {
        return kind.equals(HELP);
    }
}
