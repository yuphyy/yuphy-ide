// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.api.Access;
import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.llm.ModelReply;
import yuphy.engine.mcp.McpOffer;
import yuphy.engine.mcp.McpOffers;
import yuphy.engine.tool.CallView;
import yuphy.engine.tool.ServerTool;
import yuphy.engine.tool.Tool;
import yuphy.engine.tool.ToolArguments;
import yuphy.engine.tool.ToolResult;
import yuphy.engine.tool.Toolbox;

import java.util.List;

/**
 * Carries out the calls of the model: asks the user when it must, shows every step, notices when
 * the model goes round in circles.
 */
final class ToolCalls {
    private static final int MAX_SAME_CALLS = 3;
    private static final int MAX_DETAIL = 12_000;
    private static final int MAX_DESCRIPTION = 300;

    private final AnswerContext context;
    private final Toolbox tools;
    private final Permissions permissions;
    private final Progress progress;
    private String lastCall = "";
    private int sameCalls;
    private int steps;

    ToolCalls(AnswerContext context, Toolbox tools, Permissions permissions, Progress progress) {
        this.context = context;
        this.tools = tools;
        this.permissions = permissions;
        this.progress = progress;
    }

    private final ToolBatch batch = new ToolBatch();

    List<ToolBatch.Receipt> receipts() {
        return batch.receipts();
    }

    boolean accepted(
            JsonArray offered, ModelReply reply, List<JsonObject> arguments, History history) {
        var reason =
                batch.check(context, tools, offered, reply, arguments, history.messages.getLast());
        if (reason == null) return true;
        progress.notice(Lang.pick(reason));
        for (var call : reply.calls) history.toolResult(call.id(), Lang.english(reason));
        return false;
    }

    void completed(String id, ToolResult result) {
        batch.finish(id, result);
    }

    /** Providers may repeat the ids of their calls, so steps have their own. */
    String nextStep() {
        return "s" + ++steps;
    }

    /** "functions.read" → "read" */
    static String plainName(String name) {
        String clean = name.trim();
        return clean.regionMatches(true, 0, "functions.", 0, "functions.".length())
                ? clean.substring("functions.".length()).trim()
                : clean;
    }

    /** Null for an unknown one. */
    Tool find(String name) {
        Tool t = tools.find(name.trim());
        return t != null ? t : tools.find(plainName(name));
    }

    /**
     * The same call again and again gives the same result: the model must be told. Null when all is
     * well.
     */
    ToolResult refuseRepeated(String step, String name, CallView view, ToolArguments a) {
        String call = name + Json.GSON.toJson(a.json());
        sameCalls = call.equals(lastCall) ? sameCalls + 1 : 1;
        lastCall = call;
        if (sameCalls <= MAX_SAME_CALLS) return null;
        progress.step(step, view, "err", Lang.t("repeated", "повтор"));
        return ToolResult.fail(
                "You have already made exactly this call "
                        + (sameCalls - 1)
                        + " times in a row. The result will be the same. "
                        + "Try another way or explain to the user what is in the way.");
    }

    /**
     * @param available the tools the model was told about
     */
    ToolResult refuseUnknown(String step, String name, ToolArguments a, List<String> available) {
        CallView view = new CallView(name, "", name);
        ToolResult refused = refuseRepeated(step, name, view, a);
        if (refused != null) return refused;
        ToolResult r =
                ToolResult.fail(
                        "There is no tool named "
                                + name
                                + ". Available: "
                                + String.join(", ", available)
                                + ".");
        progress.send(finished(step, view, Tool.Effect.NOTHING, r));
        return r;
    }

    ToolResult run(String step, Tool tool, ToolArguments a) {
        if ((tool instanceof ServerTool && tools.revoked()) || !tools.available(tool))
            return refuseUnknown(step, tool.name(), a, tools.names());
        String original = Json.GSON.toJson(a.json());
        CallView view = tool.view(a);
        ToolResult refused = refuseRepeated(step, tool.name(), view, a);
        if (refused == null) refused = askUser(step, tool, view, a);
        if (refused != null) return refused;
        progress.send(Progress.step(step, view, "run"));
        progress.status(tool.working());
        ToolResult r = execute(step, tool, view, a, original);
        context.cancel().check();
        progress.send(finished(step, view, tool.effect(), r));
        if (tool.effect() == Tool.Effect.COMMAND || tool.effect() == Tool.Effect.SERVER)
            context.host().projectChanged(context.project());
        return r;
    }

    private ToolResult execute(
            String step, Tool tool, CallView view, ToolArguments arguments, String original) {
        context.host().beforeStep(context.cancel());
        if (context.budget() != null && !context.budget().canContinue())
            return ToolResult.fail(
                    Lang.t("Access changed before execution.", "Доступ изменился до выполнения."));
        if (!original.equals(Json.GSON.toJson(arguments.json())))
            return ToolResult.fail(McpOffers.changed());
        if (!(tool instanceof ServerTool server)) return tools.runConfirmed(tool, arguments);
        for (int attempt = 0; ; attempt++) {
            context.host().beforeStep(context.cancel());
            if (!validConsent()
                    || !tools.available(server)
                    || !original.equals(Json.GSON.toJson(arguments.json())))
                return ToolResult.fail(McpOffers.changed());
            try {
                return server.runApproved(arguments, context.grants());
            } catch (McpOffer.Expired refused) {
                // Only a definitive refusal can reach here. Never replay a timeout or partial
                // reply.
                context.cancel().check();
                if (attempt != 0
                        || !validConsent()
                        || !tools.context().manualServers()
                        || !server.offer().configured(context.host()))
                    return ToolResult.fail(McpOffers.changed());
                tools.connect(
                        context.servers()
                                .open(
                                        context.project(),
                                        context.config().access() == Access.READ,
                                        context.cancel(),
                                        progress::status));
                if (!(tools.find(server.name()) instanceof ServerTool fresh)
                        || !fresh.offer().matches(server.offer())
                        || !tools.available(fresh)) return ToolResult.fail(McpOffers.changed());
                server = fresh;
                ToolResult refusal = askAboutServer(step, server, view, arguments);
                if (refusal != null) return refusal;
                progress.send(Progress.step(step, view, "run"));
            }
        }
    }

    private boolean validConsent() {
        return context.servers() != null && context.grants() != null && context.grants().current();
    }

    private JsonObject finished(String step, CallView view, Tool.Effect effect, ToolResult r) {
        JsonObject o = Progress.step(step, view, r.error() ? "err" : "ok");
        if (r.exitCode() != null) o.addProperty("exitCode", r.exitCode());
        if (r.timedOut()) o.addProperty("timedOut", true);
        if (!r.note().isEmpty()) o.addProperty("note", r.note());
        String detail = !r.detail().isEmpty() ? r.detail() : r.error() ? r.content() : "";
        if (!detail.isEmpty())
            o.addProperty(
                    "detail",
                    Texts.cutMiddle(Secrecy.mask(detail, context.endpoint().key()), MAX_DETAIL));
        if (effect == Tool.Effect.FILES) o.addProperty("diff", !r.error());
        return o;
    }

    // --------------------------------------------------------- permissions --

    /** Null when the call is allowed. */
    private ToolResult askUser(String step, Tool tool, CallView view, ToolArguments a) {
        if (tool instanceof ServerTool server) return askAboutServer(step, server, view, a);
        if (tool.effect() != Tool.Effect.COMMAND
                || !tools.context().confirmCommand()
                || (tools.context().rememberCommands() && permissions.commands())) return null;
        JsonObject question = Progress.step(step, view, "wait");
        String description = a.text("description");
        if (description != null)
            question.addProperty("description", Texts.cutEnd(description, MAX_DESCRIPTION));
        String attention =
                Lang.t("The agent asks to allow a command: ", "Агент просит разрешить команду: ")
                        + Texts.cutEnd(view.target(), 120);
        return allowed(
                        step,
                        view,
                        question,
                        attention,
                        () -> {
                            if (tools.context().rememberCommands()) permissions.allowCommands();
                        })
                ? null
                : ToolResult.fail(
                        "The user did not allow this command. Do not try to reach the same goal"
                            + " with another command. Continue without it, or tell the user why it"
                            + " is needed.");
    }

    private ToolResult askAboutServer(
            String step, ServerTool tool, CallView view, ToolArguments a) {
        if (!validConsent()) return ToolResult.fail(McpOffers.changed());
        Access access = context.config().access();
        if (context.config().access() == Access.FULL
                || tool.offer().allowed()
                || context.grants().permits(tool.offer(), access)) return null;
        JsonObject question = Progress.step(step, view, "wait");
        question.addProperty("kind", "mcp");
        question.addProperty(
                "description", Texts.cutEnd(tool.offer().tool().description(), MAX_DESCRIPTION));
        if (!a.json().isEmpty())
            question.addProperty("args", Texts.cutMiddle(Json.pretty(a.json()), 6000));
        String attention =
                Lang.t(
                                "The agent asks to allow an MCP call: ",
                                "Агент просит разрешить вызов MCP: ")
                        + view.target();
        return allowed(
                        step,
                        view,
                        question,
                        attention,
                        () -> {
                            if (tools.available(tool))
                                context.grants().remember(tool.offer(), access);
                        })
                ? null
                : ToolResult.fail(
                        "The user did not allow this call. Do not try to reach the same goal with"
                                + " another tool. Continue without it, or tell the user why it is"
                                + " needed.");
    }

    /**
     * @param always what to do when the user allows all such calls
     */
    private boolean allowed(
            String step, CallView view, JsonObject question, String attention, Runnable always) {
        context.host().attention(context.project(), attention);
        String answer = progress.ask(step, question);
        context.cancel().check();
        if (answer.equals("always")) always.run();
        if (answer.equals("always") || answer.equals("yes")) return true;
        progress.send(Progress.step(step, view, "denied"));
        return false;
    }
}
