// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine;

import com.google.gson.JsonObject;

import yuphy.engine.api.Access;

/**
 * A task for the team from an agent of another program that leads it.
 *
 * @param step id of the step that shows the task in the chat
 * @param arguments what the tool of an ordinary lead gets
 * @param connection the lead itself: agents "with the model of the chat" work with it
 */
public record TeamOrder(
        String step,
        JsonObject arguments,
        String connection,
        String model,
        String effort,
        Access access) {}
