// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;

import yuphy.engine.api.CapabilityPolicy;
import yuphy.engine.testing.Lab;

import java.util.List;

public final class RequestContractTest {
    private RequestContractTest() {}

    public static void run() {
        test(
                "CLI: a planned text-only request has the exact UTF-8 size and no tool"
                        + " instructions",
                () -> {
                    var ep =
                            new Endpoint(
                                    Provider.CODEX, "", "default", "", 0, "", new JsonObject());
                    var body = List.of(ChatMessage.of("user", "a".repeat(8190) + "🪁 материал"));
                    String planned = CodexProtocol.prompt(body, null, true);
                    hasNot(planned, "available IDE tool");
                    hasNot(planned, "\"tools\"");
                    same(
                            LlmClient.preparedBytes(ep, body, null, true),
                            (long)
                                    planned.getBytes(java.nio.charset.StandardCharsets.UTF_8)
                                            .length);
                    has(CodexProtocol.prompt(body, null), "available IDE tool");
                });

        test(
                "analysis: a refused field cannot silently change the approved stream",
                () -> {
                    try (Lab lab = new Lab()) {
                        var endpoint = endpoint(lab);
                        var budget =
                                RequestBudget.planned(
                                        ProviderProfile.describe(lab.host.config, endpoint),
                                        3,
                                        100000,
                                        () -> true);
                        lab.api.then(error(400, "unsupported stream_options"), text("unexpected"));
                        stopped(lab, endpoint, budget);
                        same(lab.api.requests.size(), 1);
                    }
                });
        test(
                "analysis: reject model replacement before sending any material",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.host.policy = CapabilityPolicy.ANALYSIS;
                        lab.more("", false, "", "{\"model\":\"private-choice\"}");
                        lab.api.then(text("unexpected"));
                        LlmException failure = null;
                        try {
                            lab.ask("Selected material");
                        } catch (LlmException e) {
                            failure = e;
                        }
                        same(lab.api.requests.size(), 0);
                        check(failure != null && failure.settingsMayHelp(), "configuration");
                        has(failure.getMessage(), "model");
                        hasNot(failure.getMessage() + lab.events, "private-choice");
                    }
                });
        test(
                "an incomplete tool batch cannot execute its first write",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.api.then(
                                calls(
                                        "Write",
                                        "{\"file_path\":\"first\",\"content\":\"bad\"}",
                                        "Read",
                                        "{"),
                                text("finished"));
                        lab.ask("batch");
                        check(
                                !java.nio.file.Files.exists(lab.base.resolve("first")),
                                "partial batch");
                    }
                });
        test(
                "SM-03: both analysis and ordinary chat keep the selected model and safe"
                        + " extensions",
                () -> {
                    for (boolean analysis : List.of(true, false))
                        try (Lab lab = new Lab()) {
                            if (analysis) lab.host.policy = CapabilityPolicy.ANALYSIS;
                            lab.more("high", false, "", "{\"temperature\":0.2}");
                            lab.api.then(text("ok"));
                            lab.ask("normal");
                            same(lab.api.requests.size(), 1);
                            same(
                                    lab.api.last().get("model").getAsString(),
                                    lab.host.config.model());
                            same(lab.api.last().get("temperature").getAsDouble(), 0.2);
                            same(lab.api.last().get("reasoning_effort").getAsString(), "high");
                            lab.more("", false, "", "{\"model\":\"private-name\"}");
                            has(lab.fails("conflict").getMessage(), "model");
                            same(lab.api.requests.size(), 1);
                        }
                });
        test(
                "ACE-04: conflicting options have no effect or diagnostic values, even on a queued"
                        + " request",
                () -> {
                    try (Lab lab = new Lab()) {
                        for (String field :
                                List.of(
                                        "model",
                                        "provider",
                                        "protocol",
                                        "base_url",
                                        "endpoint",
                                        "messages",
                                        "tools",
                                        "scope",
                                        "max_tokens",
                                        "stream",
                                        "connection",
                                        "response_format",
                                        "private-field")) {
                            lab.more("", false, "", "{\"" + field + "\":\"private-value\"}");
                            var endpoint = endpoint(lab);
                            var budget = budget(lab, endpoint, 2);
                            var error = stopped(lab, endpoint, budget);
                            has(
                                    error.getMessage(),
                                    field.equals("private-field") ? "extraParams" : field);
                            hasNot(error.getMessage(), "private");
                            same(budget.httpAttempts(), 0);
                        }
                        lab.more("", false, "", "");
                        var original = endpoint(lab);
                        var pinned = budget(lab, original, 2);
                        original.extraParams().addProperty("temperature", 0.7);
                        has(stopped(lab, original, pinned).getMessage(), "connection");
                        same(lab.api.requests.size(), 0);
                    }
                });
        test(
                "SM-04: every 429 or format adaptation spends one send, including a one-time grant",
                () -> {
                    for (var limit : List.of(1, 2))
                        for (boolean retry : List.of(true, false))
                            try (Lab lab = new Lab()) {
                                var endpoint = endpoint(lab);
                                var budget = budget(lab, endpoint, limit);
                                lab.api.then(
                                        (ex, r) -> {
                                            ex.getResponseHeaders().set("Retry-After", "0");
                                            error(
                                                            retry ? 429 : 400,
                                                            retry
                                                                    ? "limit"
                                                                    : "unsupported stream_options")
                                                    .send(ex, r);
                                        },
                                        text("ok"));
                                if (limit == 1) stopped(lab, endpoint, budget);
                                else same(ask(lab, endpoint, budget).text, "ok");
                                same(lab.api.requests.size(), limit);
                                same(budget.httpAttempts(), limit);
                                same(budget.remaining(), 0);
                                check(
                                        budget.bytes()
                                                >= LlmClient.preparedBytes(endpoint, INPUT, null),
                                        "sent bytes");
                                stopped(lab, endpoint, budget);
                                same(lab.api.requests.size(), limit);
                            }
                });
        test(
                "scoped requests stop on revocation, a byte limit or a stale recipient",
                () -> {
                    try (Lab lab = new Lab()) {
                        var endpoint = endpoint(lab);
                        var profile = ProviderProfile.describe(lab.host.config, endpoint);
                        var pinned = budget(lab, endpoint, 2);
                        for (var changed :
                                List.of(
                                        new Endpoint(
                                                endpoint.baseUrl() + "/v2",
                                                "",
                                                endpoint.model(),
                                                "",
                                                0,
                                                "",
                                                new JsonObject()),
                                        new Endpoint(
                                                Provider.CODEX,
                                                "",
                                                endpoint.model(),
                                                "",
                                                0,
                                                "",
                                                new JsonObject()),
                                        new Endpoint(
                                                endpoint.baseUrl(),
                                                "",
                                                endpoint.model(),
                                                "",
                                                endpoint.maxTokens(),
                                                "X-Org: private",
                                                new JsonObject()),
                                        endpoint.withEffort("different"))) {
                            check(!profile.matches(changed), "separate profile");
                            has(stopped(lab, changed, pinned).getMessage(), "connection");
                        }
                        hasNot(profile.toString(), lab.host.apiKey);
                        stopped(lab, endpoint, new RequestBudget(profile, 1, 1, () -> true));
                        stopped(lab, endpoint, new RequestBudget(profile, 1, 10000, () -> false));
                        var active = new java.util.concurrent.atomic.AtomicBoolean(true);
                        var current = new RequestBudget(profile, 2, 10000, active::get);
                        lab.api.then((ex, r) -> {
                            active.set(false);
                            error(400, "unsupported stream_options").send(ex, r);
                        });
                        stopped(lab, endpoint, current);
                        same(current.httpAttempts(), 1);
                        same(lab.api.requests.size(), 1);
                    }
                });
        test(
                "a single analysis grant cannot reset or bypass the parent budget",
                () -> {
                    try (Lab lab = new Lab()) {
                        var endpoint = endpoint(lab);
                        var outer = budget(lab, endpoint, 2);
                        lab.api.then(error(400, "unsupported stream_options"), text("ok"));
                        stopped(lab, endpoint, outer.oneShot(() -> true));
                        same(outer.remaining(), 1);
                        stopped(lab, endpoint, outer.oneShot(() -> false));
                        same(ask(lab, endpoint, outer.oneShot(() -> true)).text, "ok");
                        stopped(lab, endpoint, outer.oneShot(() -> true));
                        same(outer.remaining(), 0);
                        same(lab.api.requests.size(), 2);
                    }
                });
        test(
                "Codex refuses duplicate or unknown fields before exposing tool calls",
                () -> {
                    var tools = new com.google.gson.JsonArray();
                    tools.add(yuphy.engine.common.Json.parse("{\"function\":{\"name\":\"Read\"}}"));
                    String call = "{\"name\":\"Read\",\"arguments\":\"{}\"}";
                    String reply = "{\"text\":\"ok\",\"calls\":[" + call + "]}";
                    for (String body :
                            List.of(
                                    reply,
                                    reply.replace("\"text\":", "\"text\":\"old\",\"text\":"),
                                    reply.replace("\"text\":", "\"extra\":0,\"text\":"),
                                    reply.replace("\"name\":", "\"name\":\"Read\",\"name\":"),
                                    reply.replace("\"name\":", "\"extra\":0,\"name\":"))) {
                        var item = new JsonObject();
                        item.addProperty("type", "agent_message");
                        item.addProperty("text", body);
                        String output =
                                "{\"type\":\"item.completed\",\"item\":"
                                        + item
                                        + "}\n{\"type\":\"turn.completed\"}";
                        try {
                            var result =
                                    CodexProtocol.reply(
                                            0, output, "", tools, AnswerListener.SILENT);
                            same(body, reply);
                            same(result.calls.size(), 1);
                        } catch (LlmException error) {
                            check(!body.equals(reply), "rejected valid reply");
                        }
                    }
                });
        test(
                "an explicit reasoning level cannot disappear on adaptation",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.more("high", false, "", "");
                        var endpoint = endpoint(lab);
                        var budget = budget(lab, endpoint, 3);
                        lab.api.then(
                                error(400, "unsupported reasoning_effort"), text("unexpected"));
                        stopped(lab, endpoint, budget);
                        same(lab.api.requests.size(), 1);
                        same(budget.httpAttempts(), 1);
                    }
                });
    }

    private static final List<JsonObject> INPUT = List.of(ChatMessage.of("user", "test"));

    private static Endpoint endpoint(Lab lab) throws Exception {
        var config = lab.host.config;
        return EndpointFactory.create(config, lab.host.apiKey, config.model(), config.effort());
    }

    private static RequestBudget budget(Lab lab, Endpoint endpoint, int limit) {
        return new RequestBudget(
                ProviderProfile.describe(lab.host.config, endpoint), limit, 100000, () -> true);
    }

    private static ModelReply ask(Lab lab, Endpoint endpoint, RequestBudget budget)
            throws LlmException {
        return new LlmClient(lab.host.http)
                .request(endpoint, INPUT, null, AnswerListener.SILENT, lab.cancel, budget);
    }

    private static LlmException stopped(Lab lab, Endpoint endpoint, RequestBudget budget) {
        try {
            ask(lab, endpoint, budget);
            throw new AssertionError("not blocked");
        } catch (LlmException expected) {
            return expected;
        }
    }
}
