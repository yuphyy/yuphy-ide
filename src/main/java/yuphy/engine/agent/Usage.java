package yuphy.engine.agent;

import com.google.gson.JsonObject;

import yuphy.engine.llm.ModelReply;

/** Tokens one answer has taken. */
final class Usage {
    private final int window;
    private int input;
    private int output;
    private int context;

    Usage(int window) {
        this.window = window;
    }

    Usage add(ModelReply r) {
        input += r.promptTokens;
        output += r.completionTokens;
        context = r.promptTokens;
        return this;
    }

    /** Not every provider tells the numbers. */
    void show(Progress progress, int team) {
        if (input + output == 0) return;
        JsonObject o = Progress.event("usage");
        o.addProperty("input", input);
        o.addProperty("output", output);
        o.addProperty("context", context);
        o.addProperty("window", window);
        if (team > 0) o.addProperty("team", team);
        progress.send(o);
    }
}
