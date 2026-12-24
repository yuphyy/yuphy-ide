// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.api.AgentEvents;
import yuphy.engine.tool.ToolArguments;
import yuphy.engine.tool.ToolResult;
import yuphy.engine.tool.ToolSchema;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** What an answer proposes to keep in the memory of the project. The user decides. */
public final class MemoryProposals {
    private static final int MAX_AT_ONCE = 3;

    private final Path base;
    private final Progress progress;
    private final List<Memory.Note> proposed = new ArrayList<>();

    public MemoryProposals(Path base, AgentEvents events) {
        this.base = base;
        this.progress = new Progress(events);
    }

    static JsonObject definition() {
        return ToolSchema.function(
                Memory.TOOL,
                "Proposes to the user what to keep in the memory of the project, a section of"
                        + " AGENTS.md that every agent reads before its work. The user decides.",
                ToolSchema.properties(
                        "add",
                                ToolSchema.list(
                                        "New notes, one sentence each, at most three",
                                        ToolSchema.property("string", "A note")),
                        "outdated",
                                ToolSchema.list(
                                        "Notes of the section that are no longer true or are"
                                            + " replaced by a new one, exactly as they stand there",
                                        ToolSchema.property("string", "A note"))));
    }

    ToolResult run(ToolArguments a) {
        List<String> add = a.strings("add"), outdated = a.strings("outdated");
        if (add.isEmpty() && outdated.isEmpty()) return ToolResult.fail("Give add or outdated.");
        return ToolResult.ok(propose(add.stream().limit(MAX_AT_ONCE).toList(), outdated), "");
    }

    /** Shows proposals to the user. Returns what the model should know about them. */
    String propose(List<String> add, List<String> outdated) {
        int before = proposed.size();
        List<String> refused = Memory.propose(base, add, outdated, proposed);
        boolean any = proposed.size() > before;
        if (any) progress.send(event());
        return (any
                        ? "The user will see the proposal under your answer and decide. Do not"
                                + " repeat it in the answer."
                        : "Nothing was proposed.")
                + (refused.isEmpty() ? "" : " Left out: " + String.join("; ", refused) + ".");
    }

    private JsonObject event() {
        JsonObject o = Progress.event("remember");
        o.addProperty("file", Memory.file(base).getFileName().toString());
        JsonArray items = new JsonArray();
        for (Memory.Note n : proposed) {
            JsonObject i = new JsonObject();
            i.addProperty("text", n.text());
            i.addProperty("outdated", n.outdated());
            items.add(i);
        }
        o.add("items", items);
        return o;
    }
}
