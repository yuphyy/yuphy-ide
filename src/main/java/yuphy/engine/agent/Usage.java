// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonObject;

import yuphy.engine.llm.ModelReply;

/** Tokens one answer has taken. */
final class Usage {
    private final int window;
    private int input;
    private int output;
    private int context;
    private long total;
    private boolean reported;
    private boolean partial;

    Usage(int window) {
        this.window = window;
    }

    Usage add(ModelReply r) {
        input += r.promptTokens;
        output += r.completionTokens;
        context = r.promptTokens;
        reported |= r.promptReported || r.completionReported || r.totalTokens >= 0;
        partial |= !r.promptReported || !r.completionReported;
        total += Math.max(r.totalTokens, (long) r.promptTokens + r.completionTokens);
        return this;
    }

    Long reported() {
        return reported ? total : null;
    }

    boolean partial() {
        return partial;
    }

    int input() {
        return input;
    }

    int output() {
        return output;
    }

    /** Not every provider tells the numbers. */
    void show(Progress progress, int team) {
        if (!reported) return;
        JsonObject o = Progress.event("usage");
        o.addProperty("reported", total);
        o.addProperty("partial", partial);
        o.addProperty("input", input);
        o.addProperty("output", output);
        o.addProperty("context", context);
        o.addProperty("window", window);
        if (team > 0) o.addProperty("team", team);
        progress.send(o);
    }
}
