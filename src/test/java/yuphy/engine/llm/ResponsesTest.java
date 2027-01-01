// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.api.Responses;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.testing.FakeProvider;

import java.util.List;

public final class ResponsesTest {
    private ResponsesTest() {}

    private static final String OUTPUT =
            """
            {"type":"message","id":"msg","role":"assistant","status":"completed",
             "content":[{"type":"output_text","text":"answer"}]}
            """
                    .strip()
                    .replace("\n", "");
    private static final List<JsonObject> INPUT =
            List.of(
                    ChatMessage.of("system", "rules"),
                    ChatMessage.of("user", "credentials private-12345"));
    private static final String COMPLETE =
            """
            {"type":"response.completed","response":%s}
            """;

    public static String envelope(String output) {
        return "{\"model\":\"test-model\",\"status\":\"completed\",\"output\":[" + output + "]}";
    }

    public static String answer() {
        return envelope(OUTPUT);
    }

    private static Endpoint endpoint(String url) {
        return new Endpoint(
                url,
                "private-12345",
                "test-model",
                "high",
                2048,
                "",
                new JsonObject(),
                "choice",
                128000,
                true,
                new Responses(true, "", false));
    }

    private static ModelReply read(LlmClient client, Endpoint ep) throws LlmException {
        return client.chat(ep, INPUT, null, AnswerListener.SILENT, new Cancel());
    }

    private interface Attempt {
        void run() throws Exception;
    }

    private static void blocked(Attempt attempt) throws Exception {
        try {
            attempt.run();
            throw new AssertionError("expected Responses rejection");
        } catch (LlmException failure) {
            hasNot(failure.getMessage(), "private-12345");
            hasNot(failure.getMessage(), "opaque-marker");
        }
    }

    public static void run() {
        test(
                "Responses uses its endpoint and typed inputs with an exact byte charge",
                () -> {
                    try (var api = new FakeProvider(0, "/v1/responses")) {
                        var ep = endpoint(api.url());
                        var client = new LlmClient(LlmClient.clientBuilder().build());
                        api.then((ex, request) ->
                                status(
                                        ex,
                                        200,
                                        answer().replace("test-model", "test-model-2026-10-01")));
                        var result = read(client, ep);
                        same(result.text, "answer");
                        same(result.totalTokens, -1);
                        check(!result.completionReported && !result.promptReported, "empty usage");
                        var body = api.last();
                        same(body.get("store").getAsBoolean(), false);
                        same(body.get("stream").getAsBoolean(), true);
                        same(Json.number(body, "max_output_tokens"), 2048);
                        same(Json.text(body.getAsJsonObject("reasoning"), "effort"), "high");
                        same(
                                api.headers.getFirst().getFirst("Authorization"),
                                "Bearer private-12345");
                        has(body.toString(), "input_text");
                        hasNot(body.toString(), "private-12345");
                        for (var field :
                                List.of(
                                        "messages",
                                        "stream_options",
                                        "max_tokens",
                                        "previous_response_id",
                                        "tools")) check(!body.has(field), field);
                        same(
                                LlmClient.preparedBytes(ep, INPUT, null),
                                (long)
                                        Json.GSON
                                                .toJson(body)
                                                .getBytes(java.nio.charset.StandardCharsets.UTF_8)
                                                .length);
                        var old =
                                new Endpoint(
                                        ep.baseUrl(),
                                        ep.key(),
                                        ep.model(),
                                        ep.effort(),
                                        2048,
                                        "",
                                        new JsonObject(),
                                        "choice",
                                        128000,
                                        true);
                        same(
                                ProviderProfile.identityOf(old).protocol(),
                                ProviderProfile.Protocol.CHAT_COMPLETIONS);
                        check(!old.id().equals(ep.id()), "connection revision");
                    }
                });
        test(
                "Responses stream needs a terminal event and consistent items",
                () -> {
                    try (var api = new FakeProvider(0, "/v1/responses")) {
                        var ep = endpoint(api.url());
                        var client = new LlmClient(LlmClient.clientBuilder().build());
                        String delta =
                                """
                                {"type":"response.output_text.delta","sequence_number":1,"output_index":0,"item_id":"msg","content_index":0,"delta":"answer"}
                                """
                                        .strip();
                        String end = COMPLETE.formatted(answer()).strip();
                        api.then((ex, r) -> {
                            try (var out = open(ex)) {
                                event(out, delta);
                                event(out, delta);
                                event(out, end);
                            }
                        });
                        same(read(client, ep).text, "answer");
                        for (var last :
                                List.of(
                                        "[DONE]",
                                        "{\"type\":\"response.incomplete\"}",
                                        "{\"type\":\"error\"}",
                                        end.replace("answer", "different"),
                                        delta.replace("answer", "changed"),
                                        "{\"type\":\"response.failed\"}",
                                        "{\"type\":\"response.refusal.done\"}",
                                        "{}")) {
                            api.then((ex, r) -> {
                                try (var out = open(ex)) {
                                    event(out, delta);
                                    event(out, last);
                                }
                            });
                            blocked(() -> read(client, ep));
                        }
                        for (String bad :
                                List.of(
                                        "{\"type\":\"response.created\",\"response\":{\"model\":\"other\"}}",
                                        "{\"type\":\"response.in_progress\",\"response\":{\"model\":\"other\"}}",
                                        "{\"type\":\"response.content_part.done\",\"output_index\":0,\"content_index\":0,\"item_id\":\"other\",\"part\":{\"type\":\"output_text\",\"text\":\"answer\"}}",
                                        "{\"type\":\"response.content_part.done\",\"output_index\":0,\"content_index\":0,\"item_id\":\"msg\",\"part\":{\"type\":\"output_text\",\"text\":\"changed\"}}")) {
                            api.then((ex, r) -> {
                                try (var out = open(ex)) {
                                    event(out, bad);
                                    event(out, end);
                                }
                            });
                            blocked(() -> read(client, ep));
                        }
                        for (var invalid :
                                List.of(
                                        answer().replace("test-model", "different"),
                                        answer().replace("completed", "incomplete"),
                                        answer().replace("output_text", "refusal"),
                                        answer().replace(
                                                        "\"status\":",
                                                        "\"status\":\"failed\",\"status\":"),
                                        envelope(
                                                "{\"type\":\"function_call\",\"call_id\":\"x\",\"name\":\"unknown\",\"arguments\":\"{}\"}"))) {
                            api.then((ex, r) -> status(ex, 200, invalid));
                            blocked(() -> read(client, ep));
                        }
                    }
                });
        test(
                "Responses validates options and input before dispatch and never switches on"
                        + " refusal",
                () -> {
                    try (var api = new FakeProvider(0, "/v1/responses")) {
                        var client = new LlmClient(LlmClient.clientBuilder().build());
                        for (String key :
                                List.of(
                                        "model",
                                        "tools",
                                        "input",
                                        "stream",
                                        "previous_response_id",
                                        "store",
                                        "conversation",
                                        "reasoning",
                                        "max_output_tokens")) {
                            var ep = endpoint(api.url());
                            ep.extraParams().addProperty(key, "bogus");
                            blocked(() -> read(client, ep));
                        }
                        var ep = endpoint(api.url());
                        var url =
                                Json.parse(
                                        """
                                        {"role":"user","content":[{"type":"image_url","image_url":{"url":"https://invalid.example/image"}}]}
                                        """);
                        blocked(() ->
                                client.chatOnce(
                                        ep,
                                        List.of(url),
                                        null,
                                        AnswerListener.SILENT,
                                        new Cancel()));
                        same(api.requests.size(), 0);
                        api.then(
                                error(400, "private-12345 opaque-marker"),
                                (ex, r) -> status(ex, 200, answer()));
                        blocked(() -> read(client, ep));
                        same(api.requests.size(), 1);
                        var cancel = new Cancel();
                        cancel.cancel();
                        try {
                            client.chat(ep, INPUT, new JsonArray(), AnswerListener.SILENT, cancel);
                            throw new AssertionError("cancel");
                        } catch (Cancel.Cancelled expected) {
                            same(api.requests.size(), 1);
                        }
                        same(read(client, ep).text, "answer");
                    }
                });
        test(
                "Responses turn cannot be replayed with a different connection or credential",
                () -> {
                    var turn = new ResponsesTurn();
                    var ep = endpoint("http://localhost/v1");
                    turn.bind(ep);
                    blocked(() -> turn.bind(endpoint("http://localhost/other")));
                    blocked(() ->
                            turn.bind(
                                    new Endpoint(
                                            ep.baseUrl(),
                                            "other",
                                            ep.model(),
                                            ep.effort(),
                                            2048,
                                            "",
                                            new JsonObject(),
                                            "choice",
                                            128000,
                                            true,
                                            ep.responses())));
                });
    }
}
