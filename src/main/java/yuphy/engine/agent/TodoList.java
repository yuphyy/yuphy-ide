// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.tool.ToolArguments;
import yuphy.engine.tool.ToolResult;
import yuphy.engine.tool.ToolSchema;

import java.util.List;

/** The plan of the work that the model shows to the user. */
final class TodoList {
    static final String TOOL = "TodoWrite";
    private static final int MAX_ITEMS = 50;
    private static final int MAX_TEXT = 300;

    private TodoList() {}

    static JsonObject definition() {
        JsonObject item =
                ToolSchema.object(
                        ToolSchema.properties(
                                "content",
                                        ToolSchema.property(
                                                "string", "What to do, in the user's language"),
                                "status",
                                        ToolSchema.choice(
                                                "pending, in_progress or completed",
                                                List.of("pending", "in_progress", "completed"))),
                        "content",
                        "status");
        return ToolSchema.function(
                TOOL,
                "Shows the user a plan of the work and its progress. Use it for tasks with three or"
                    + " more steps: send the whole list at the start and again after every finished"
                    + " step. Keep one item in_progress.",
                ToolSchema.properties(
                        "todos",
                        ToolSchema.list("The whole list; it replaces the previous one", item)),
                "todos");
    }

    static ToolResult show(ToolArguments a, Progress progress) {
        JsonElement list = a.json("todos");
        if (list == null || !list.isJsonArray())
            return ToolResult.fail("todos must be an array of {content, status}.");
        JsonArray items = new JsonArray();
        for (JsonElement e : list.getAsJsonArray()) {
            JsonObject item = item(e);
            if (item != null && items.size() < MAX_ITEMS) items.add(item);
        }
        JsonObject o = Progress.event("todo");
        o.add("items", items);
        progress.send(o);
        return ToolResult.ok("The plan is shown to the user.", "");
    }

    /** Null for an item without words. */
    private static JsonObject item(JsonElement e) {
        ToolArguments a =
                new ToolArguments(e.isJsonObject() ? e.getAsJsonObject() : new JsonObject());
        String text = e.isJsonPrimitive() ? e.getAsString() : a.text("content", "text", "title"),
                status = a.text("status");
        if (text == null || text.isBlank()) return null;
        JsonObject o = new JsonObject();
        o.addProperty("text", text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text);
        o.addProperty(
                "status",
                "completed".equals(status) || "in_progress".equals(status) ? status : "pending");
        return o;
    }
}
