// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;

import java.io.IOException;

/**
 * Something the model can call. Names and arguments follow the ones skills are usually written for
 * (Read, Write, Edit, Glob, Grep, Bash, WebFetch, Skill).
 */
public interface Tool {
    /** What a call may change. */
    enum Effect {
        NOTHING,
        FILES,
        COMMAND,
        SERVER,
        NETWORK,
        UNKNOWN
    }

    String name();

    /**
     * The model is told about the tool. A call of a tool that is not offered is refused with an
     * explanation.
     */
    default boolean offered() {
        return true;
    }

    JsonObject definition();

    CallView view(ToolArguments a);

    default Effect effect() {
        return Effect.UNKNOWN;
    }

    /** What the user reads while the model writes the call. */
    default String preparing() {
        return Lang.t("Working…", "Работает…");
    }

    /** What the user reads while the tool works. */
    String working();

    ToolResult run(ToolArguments a) throws IOException;
}
