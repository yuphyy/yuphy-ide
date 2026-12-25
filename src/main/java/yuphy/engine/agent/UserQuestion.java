// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.tool.CallView;
import yuphy.engine.tool.ToolArguments;
import yuphy.engine.tool.ToolResult;
import yuphy.engine.tool.ToolSchema;

import java.util.LinkedHashSet;
import java.util.Set;

/** A decision inside a running answer. No decision grants a permission. */
final class UserQuestion {
    static final String TOOL = "AskUser";
    static final String GUIDANCE =
            "When progress depends on a choice only the user can make, call AskUser with a clear"
                + " question and two or three alternatives. The user can also type an answer. Never"
                + " use it for permissions or secrets.";
    private static final String REPLY = "reply:";
    private static final int MAX_QUESTION = 900;
    private static final int MAX_OPTION = 240;
    private static final int MAX_REPLY = 4000;

    private UserQuestion() {}

    static JsonObject definition() {
        JsonObject options =
                ToolSchema.list(
                        "Two or three distinct choices in the user's language. The UI adds numbers"
                                + " and a free-text field.",
                        ToolSchema.property("string", "One short choice"));
        options.addProperty("minItems", 2);
        options.addProperty("maxItems", 3);
        return ToolSchema.function(
                TOOL,
                "Pause for one meaningful decision when the user's preference is needed to proceed."
                        + " Give useful alternatives. Never ask for secrets, permissions or routine"
                        + " implementation decisions. Continue with the reply.",
                ToolSchema.properties(
                        "question",
                        ToolSchema.property(
                                "string",
                                "A clear question in the user's language with the context needed to"
                                        + " answer"),
                        "options",
                        options),
                "question",
                "options");
    }

    static ToolResult ask(
            String step,
            ToolArguments args,
            AnswerContext context,
            Progress progress,
            ToolCalls calls) {
        String key = context.endpoint().key();
        String prompt = clean(args.json().get("question"), key, MAX_QUESTION);
        JsonElement offered = args.json("options");
        if (prompt.isEmpty()
                || offered == null
                || !offered.isJsonArray()
                || offered.getAsJsonArray().size() < 2
                || offered.getAsJsonArray().size() > 3) return invalid();
        Set<String> choices = new LinkedHashSet<>();
        for (JsonElement option : offered.getAsJsonArray()) {
            String choice = clean(option, key, MAX_OPTION);
            if (choice.isEmpty() || !choices.add(choice)) return invalid();
        }
        CallView view = new CallView(Lang.t("Question", "Вопрос"), prompt, TOOL);
        ToolResult refused = calls.refuseRepeated(step, TOOL, view, args);
        if (refused != null) return refused;
        JsonObject event = Progress.step(step, view, "wait");
        event.addProperty("kind", "question");
        event.addProperty("args", card(step, prompt, choices).toString());
        context.host()
                .attention(
                        context.project(), Lang.t("The agent has a question", "Агент ждёт ответа"));
        String answer = progress.ask(step, event);
        context.cancel().check();
        String text =
                answer.startsWith(REPLY)
                        ? Secrecy.mask(answer.substring(REPLY.length()).strip(), key)
                        : "";
        if (text.isBlank() || text.length() > MAX_REPLY) {
            progress.send(Progress.step(step, view, "denied"));
            return ToolResult.fail("No answer was supplied. Do not assume an answer or ask again.");
        }
        JsonObject done = Progress.step(step, view, "ok");
        done.addProperty("detail", text);
        progress.send(done);
        return ToolResult.ok("The user answered: " + text, "");
    }

    private static JsonArray card(String step, String prompt, Set<String> choices) {
        JsonArray options = new JsonArray();
        for (String choice : choices) {
            JsonObject item = new JsonObject();
            item.addProperty("label", choice);
            item.addProperty("value", choice);
            options.add(item);
        }
        JsonObject question = new JsonObject();
        question.addProperty("id", step);
        question.addProperty("prompt", prompt);
        question.add("options", options);
        question.addProperty("allowFreeText", true);
        JsonArray items = new JsonArray();
        items.add(question);
        return items;
    }

    private static String clean(JsonElement value, String key, int limit) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            return "";
        String text = value.getAsString().strip();
        return text.length() > limit ? "" : Secrecy.mask(text, key);
    }

    private static ToolResult invalid() {
        return ToolResult.fail(
                "Ask one short question (up to "
                        + MAX_QUESTION
                        + " characters) with two or three distinct text options (up to "
                        + MAX_OPTION
                        + " characters each).");
    }
}
