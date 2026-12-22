package yuphy.engine.api;

import java.util.Set;

/**
 * Settings of the agent for one answer.
 *
 * @param baseUrl address of the OpenAI-compatible API, for example https://host/v1
 * @param model model URI (the "model" field of requests)
 * @param effort default level of reasoning, empty to leave it to the model
 * @param web the agent may open web pages
 * @param vision the model accepts images
 * @param contextTokens size of the model's context window
 * @param maxTokens limit of one answer, 0 to leave it to the provider
 * @param maxSteps how many model calls one request may take
 * @param extraHeaders additional HTTP headers, one "Name: value" per line
 * @param extraParams additional request fields as a JSON object
 * @param extraPrompt additional instructions
 * @param disabledSkills names of installed skills that are turned off
 * @param autoSkills open the skill that belongs to the files at hand without waiting for the model
 */
public record AgentConfig(
        String baseUrl,
        String model,
        String effort,
        Access access,
        boolean web,
        boolean vision,
        int contextTokens,
        int maxTokens,
        int maxSteps,
        String extraHeaders,
        String extraParams,
        String extraPrompt,
        Set<String> disabledSkills,
        boolean autoSkills) {

    /** The same settings with a weaker access; a stronger one than in the settings is ignored. */
    public AgentConfig limited(Access limit) {
        Access now = access.atMost(limit);
        if (now == access) return this;
        return new AgentConfig(
                baseUrl,
                model,
                effort,
                now,
                web,
                vision,
                contextTokens,
                maxTokens,
                maxSteps,
                extraHeaders,
                extraParams,
                extraPrompt,
                disabledSkills,
                autoSkills);
    }
}
