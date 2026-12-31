// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;

import yuphy.engine.api.AgentEvents;
import yuphy.engine.common.Lang;
import yuphy.engine.llm.EndpointFactory;
import yuphy.engine.llm.LlmException;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.llm.ProviderProfile.*;
import yuphy.engine.llm.RequestBudget;
import yuphy.engine.testing.Lab;
import yuphy.engine.tool.Tool;

import java.nio.file.Files;
import java.util.EnumMap;
import java.util.List;
import java.util.function.BooleanSupplier;

public final class ToolBatchTest {
    private ToolBatchTest() {}

    private static final String WRITE = args("file_path", "checked.txt", "content", "ok");
    private static final String READ = args("file_path", "README.md");
    private static final String CALL = call("Write", "w", 0, WRITE);

    public static void run() {
        test(
                "tool errors stay in the protocol language while the notice follows the UI",
                () -> {
                    String original = Lang.russian() ? "ru" : "en";
                    try {
                        for (String language : List.of("ru", "en"))
                            try (Lab lab = new Lab()) {
                                Lang.set(language);
                                lab.api.then(chunks(delta(CALL), finish("length")), text("done"));
                                lab.ask("try");
                                has(lab.api.sent(1), "length limit");
                                String notice = Lang.t("length limit", "лимитом токенов");
                                check(
                                        lab.any(
                                                "notice",
                                                e -> e.get("text").getAsString().contains(notice)),
                                        "missing local notice");
                                untouched(lab);
                            }
                    } finally {
                        Lang.set(original);
                    }
                });
        test(
                "ACE-46: two reads retain their IDs, outcome, schema and adapter",
                () -> {
                    try (Lab l = new Lab()) {
                        Files.writeString(l.base.resolve("README.md"), "one");
                        Files.writeString(l.base.resolve("two.md"), "two");
                        var results =
                                run(
                                        l,
                                        5,
                                        500000,
                                        complete(
                                                call("Read", "a", 0, READ)
                                                        + ","
                                                        + call(
                                                                "Read",
                                                                "b",
                                                                1,
                                                                args("file_path", "two.md"))));
                        same(
                                results.stream().map(ToolBatch.Receipt::id).toList(),
                                List.of("a", "b"));
                        for (var result : results) {
                            same(result.effect(), Tool.Effect.NOTHING);
                            same(result.outcome(), ToolBatch.Outcome.OK);
                            same(result.schema(), results.getFirst().schema());
                            same(result.schema().length(), 64);
                            same(result.adapter(), "chat-completions/1");
                            has(
                                    l.api.last().toString(),
                                    "\"tool_call_id\":\"" + result.id() + "\"");
                        }
                        same(l.api.requests.size(), 2);
                    }
                });
        test(
                "a single authorized write reserves its report and executes once",
                () -> {
                    try (Lab l = new Lab()) {
                        var results = run(l, 2, 500000, complete(CALL));
                        same(results.size(), 1);
                        same(results.getFirst().effect(), Tool.Effect.FILES);
                        same(results.getFirst().outcome(), ToolBatch.Outcome.OK);
                        same(Files.readString(l.base.resolve("checked.txt")), "ok");
                        same(l.api.requests.size(), 2);
                        check(!l.api.last().has("tools"), "last turn");
                    }
                });
        test(
                "ACE-46: no partial effect from mixed, malformed or unfinished replies",
                () -> {
                    for (Answer answer :
                            List.of(
                                    complete(CALL + "," + call("Read", "r", 1, READ)),
                                    complete(CALL + "," + call("Write", "w", 1, WRITE)),
                                    complete(CALL + ",{}"),
                                    complete(
                                            CALL.replace(
                                                    "\"id\":\"w\"",
                                                    "\"id\":\"first\",\"id\":\"w\"")),
                                    complete(CALL.replace("\"w\"", "42")),
                                    complete(call("Write", "new\nline", 0, WRITE)),
                                    complete(call("Write", "", 0, WRITE)),
                                    complete(call("Merge", "id", 0, WRITE)),
                                    calls(
                                            "Write",
                                            args(
                                                    "file_path",
                                                    "checked.txt",
                                                    "content",
                                                    "ok",
                                                    "extra",
                                                    true)),
                                    calls("Write", args("file_path", "checked.txt", "content", 5)),
                                    calls(
                                            "Write",
                                            WRITE.replace(
                                                    "\"content\":",
                                                    "\"content\":\"first\",\"content\":")),
                                    chunks(delta(CALL)),
                                    chunks(delta(CALL), finish("length")),
                                    chunks(finish("tool_calls"), delta(CALL)),
                                    text(CALL)))
                        try (Lab l = new Lab()) {
                            same(run(l, 5, 500000, answer).size(), 0);
                            same(l.api.requests.size(), 1);
                            untouched(l);
                        }
                });
        test(
                "call IDs cannot be reused in a later reply of the same operation",
                () -> {
                    for (boolean bounded : List.of(true, false))
                        try (Lab l = new Lab()) {
                            var first = complete(call("Read", "w", 0, READ));
                            if (bounded) same(run(l, 4, 500000, first, complete(CALL)).size(), 1);
                            else {
                                l.api.then(first, complete(CALL), text("done"));
                                l.ask("try");
                            }
                            same(l.api.requests.size(), bounded ? 2 : 3);
                            untouched(l);
                        }
                });
        test(
                "revocation after approval but before execution prevents the actual write",
                () -> {
                    try (Lab lab = new Lab()) {
                        BooleanSupplier active =
                                () ->
                                        !lab.any(
                                                "step",
                                                row ->
                                                        "run"
                                                                .equals(
                                                                        row.get("state")
                                                                                .getAsString()));
                        try {
                            run(lab, 3, 500000, active, complete(CALL));
                            throw new AssertionError("ignored revocation");
                        } catch (LlmException stopped) {
                            same(stopped.kind(), LlmException.Kind.CONFIG);
                            check(!active.getAsBoolean(), "revocation trigger");
                            same(lab.api.requests.size(), 1);
                            untouched(lab);
                        }
                    }
                });
        test(
                "no effect without room for a follow-up, including serialized arguments",
                () -> {
                    for (int limit : List.of(1, 3))
                        try (Lab l = new Lab()) {
                            var large = WRITE.replace("ok", "x".repeat(32000));
                            same(run(l, limit, 30000, calls("Write", large)).size(), 0);
                            same(l.api.requests.size(), 1);
                            untouched(l);
                        }
                });
    }

    private static void untouched(Lab l) {
        check(!Files.exists(l.base.resolve("checked.txt")), "unexpected write");
        check(l.asked.isEmpty(), "unexpected prompt");
    }

    private static String call(String name, String id, int index, String arguments) {
        JsonObject call = new JsonObject(), function = new JsonObject();
        call.addProperty("index", index);
        call.addProperty("id", id);
        call.addProperty("type", "function");
        function.addProperty("name", name);
        function.addProperty("arguments", arguments);
        call.add("function", function);
        return call.toString();
    }

    private static String delta(String payload) {
        return "{\"index\":0,\"delta\":{\"tool_calls\":[" + payload + "]}}";
    }

    private static String finish(String reason) {
        return "{\"index\":0,\"delta\":{},\"finish_reason\":\"" + reason + "\"}";
    }

    private static Answer complete(String payload) {
        return chunks(delta(payload), finish("tool_calls"));
    }

    private static List<ToolBatch.Receipt> run(Lab l, int limit, long bytes, Answer... replies)
            throws Exception {
        return run(l, limit, bytes, () -> true, replies);
    }

    private static List<ToolBatch.Receipt> run(
            Lab l, int limit, long bytes, BooleanSupplier active, Answer... replies)
            throws Exception {
        Files.createDirectories(l.chat());
        l.api.then(replies);
        l.api.fallback = text("done");
        var config = l.host.config;
        var endpoint =
                EndpointFactory.create(config, l.host.apiKey, config.model(), config.effort());
        var base = ProviderProfile.describe(config, endpoint);
        var facts = new EnumMap<Feature, Evidence>(base.features());
        facts.put(
                Feature.TOOLS, new Evidence(Support.YES, Support.YES, Source.EXCHANGE, "fixture"));
        var profile =
                new ProviderProfile(
                        base.identity(), base.contextTokens(), base.outputTokens(), facts);
        var budget = new RequestBudget(profile, limit, bytes, active);
        var events =
                new AgentEvents() {
                    public void send(JsonObject e) {
                        l.events.add(e);
                    }

                    public String ask(String id, JsonObject e) {
                        l.asked.add(e);
                        return "yes";
                    }
                };
        var context =
                new AnswerContext(
                        l.host, l.project(), config, l.chat(), endpoint, l.mcp, events, l.cancel);
        var agent = new Agent(context.bounded(budget));
        agent.run("try", null);
        same(l.api.requests.size(), budget.httpAttempts());
        return agent.receipts();
    }
}
