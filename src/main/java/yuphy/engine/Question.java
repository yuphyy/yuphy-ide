package yuphy.engine;

import yuphy.engine.api.Access;
import yuphy.engine.api.Host;

/**
 * A message of the user.
 *
 * @param skill name of the skill or the command chosen with "/name", may be empty
 * @param connection id for {@link Host#connection}
 * @param model one of its models, empty for the main one
 * @param effort level of thinking, empty for the one from the settings
 * @param access what the agent may do this time; more than the settings allow is ignored
 * @param team the agent may give tasks to others
 * @param title name of the chat, for the notification at the end
 */
public record Question(
        String prompt,
        String skill,
        String connection,
        String model,
        String effort,
        Access access,
        boolean team,
        String title) {}
