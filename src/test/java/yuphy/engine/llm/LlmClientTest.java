// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.testing.FakeHost;
import yuphy.engine.testing.Lab;

import java.io.OutputStream;
import java.net.Authenticator;
import java.net.PasswordAuthentication;

/** Requests to a provider and its answers. */
public final class LlmClientTest {
    private LlmClientTest() {}

    public static void run() {
        test(
                "addresses",
                () -> {
                    same(
                            Provider.normalize("api.host.ru/v1/chat/completions/"),
                            "https://api.host.ru/v1");
                    same(
                            Provider.normalize(" http://10.0.0.5:8000/v1/ "),
                            "http://10.0.0.5:8000/v1");
                    same(Provider.normalize("localhost:11434/v1"), "http://localhost:11434/v1");
                    check(
                            Provider.normalize("ftp://x") == null
                                    && Provider.normalize("два слова") == null
                                    && Provider.normalize("") == null,
                            "bad addresses");
                    same(Provider.byUrl("https://ai.api.cloud.yandex.net/v1/").id(), "yandex");
                    same(Provider.byUrl("https://corp.local/v1").id(), "custom");
                    check(
                            Provider.exposesKey("http://corp.local/v1")
                                    && !Provider.exposesKey("http://127.0.0.1:1/v1")
                                    && !Provider.exposesKey("https://x/v1"),
                            "http warning");
                });

        test(
                "headers of providers",
                () -> {
                    var y =
                            Provider.headers(
                                    "https://ai.api.cloud.yandex.net/v1",
                                    "AQVN123",
                                    "gpt://b1gabc/yandexgpt/latest",
                                    "");
                    same(y.get("Authorization"), "Api-Key AQVN123");
                    same(y.get("OpenAI-Project"), "b1gabc");
                    same(
                            Provider.headers(
                                            "https://ai.api.cloud.yandex.net/v1",
                                            "t1.token",
                                            "gpt://f/m",
                                            "")
                                    .get("Authorization"),
                            "Bearer t1.token");
                    same(
                            Provider.headers("https://corp/v1", "k", "gpt://f/m", "").toString(),
                            "{Authorization=Bearer k}");
                    var x =
                            Provider.headers(
                                    "https://corp/v1",
                                    "k",
                                    "m",
                                    "authorization: Token {key}\nX-Project: 7\n# note: no\n");
                    same(x.toString(), "{authorization=Token k, X-Project=7}");
                });

        test(
                "model names",
                () -> {
                    same(Models.label("gpt://b1g/yandexgpt/latest"), "yandexgpt");
                    same(Models.label("gpt://b1g/yandexgpt/rc"), "yandexgpt/rc");
                    same(Models.label("gpt://b1g/qwen3-235b-a22b-fp8"), "qwen3-235b-a22b-fp8");
                    same(Models.label("openai/gpt-oss-120b"), "gpt-oss-120b");
                    same(Models.label("llama3.1:8b"), "llama3.1:8b");
                    check(
                            !Models.valid("a b")
                                    && !Models.valid("")
                                    && Models.valid("gpt://b1g/m@tamr1"),
                            "valid");
                    same(
                            Models.all("m1", "m2 | Second\nm1 | Main\n# x\nbad id\nm2").toString(),
                            "[Option[id=m1, label=Main], Option[id=m2, label=Second]]");
                });

        test(
                "plain answer, request fields",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then(text("Привет, мир!"));
                        l.ask("Здравствуй");
                        same(l.shown(), "Привет, мир!");
                        JsonObject r = l.api.last();
                        check(
                                r.get("stream").getAsBoolean()
                                        && r.has("tools")
                                        && !r.has("max_tokens")
                                        && !r.has("reasoning_effort"),
                                r.keySet());
                        same(l.api.headers.get(0).getFirst("Authorization"), "Bearer secret-key");
                        check(l.any("usage", e -> e.get("input").getAsInt() == 1200), "usage");
                        l.api.then(text("Второй"));
                        l.ask("Ещё");
                        JsonArray m = l.api.last().getAsJsonArray("messages");
                        same(m.size(), 4);
                        same(l.api.sent(2), "Привет, мир!");
                    }
                });

        test(
                "optional fields refused by the provider are dropped and remembered",
                () -> {
                    try (Lab l = new Lab()) {
                        l.limits(128_000, 500, 50);
                        l.more("high", false, "", "{\"temperature\": 0.2}");
                        l.api.fallback =
                                (ex, r) -> {
                                    if (r.has("stream_options"))
                                        status(
                                                ex,
                                                400,
                                                "{\"error\":{\"message\":\"bad request\"}}");
                                    else if (r.has("max_tokens"))
                                        status(
                                                ex,
                                                400,
                                                "{\"error\":{\"message\":\"Unsupported parameter:"
                                                    + " use 'max_completion_tokens' instead.\"}}");
                                    else if (r.has("reasoning_effort"))
                                        status(
                                                ex,
                                                400,
                                                "{\"message\":\"unknown field reasoning_effort\"}");
                                    else text("ok").send(ex, r);
                                };
                        l.ask("q");
                        same(l.shown(), "ok");
                        check(
                                l.any(
                                        "notice",
                                        e -> e.get("text").getAsString().contains("размышлен")),
                                "notice about effort");
                        JsonObject r = l.api.last();
                        same(r.get("max_completion_tokens").getAsInt(), 500);
                        same(r.get("temperature").getAsDouble(), 0.2);
                        int n = l.api.requests.size();
                        l.ask("q2");
                        same(l.api.requests.size(), n + 1);
                    }
                });

        test(
                "provider without streaming",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then(
                                (ex, r) ->
                                        status(
                                                ex,
                                                200,
                                                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\","
                                                    + "\"function\":{\"name\":\"Read\",\"arguments\":\"{\\\"file_path\\\":\\\"README.md\\\"}\"}}]},\"finish_reason\":\"tool_calls\"}],\"usage\":{\"prompt_tokens\":5}}"),
                                (ex, r) ->
                                        status(
                                                ex,
                                                200,
                                                "{\"choices\":[{\"message\":{\"content\":\"готово\"},\"finish_reason\":\"stop\"}]}"));
                        l.ask("q");
                        same(l.shown(), "готово");
                        has(l.api.sent(1), "# demo");
                        check(
                                l.any(
                                        "usage",
                                        e ->
                                                e.get("reported").getAsLong() == 5
                                                        && e.get("partial").getAsBoolean()),
                                "only prompt tokens reported");
                    }
                });

        test(
                "usage: a combined count without a breakdown is still available",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then((ex, r) ->
                                status(
                                        ex,
                                        200,
                                        "{\"choices\":[{\"message\":{\"content\":\"ok\"},\"finish_reason\":\"stop\"}],"
                                            + "\"usage\":{\"total_tokens\":87,\"prompt_tokens\":null}}"));
                        l.ask("q");
                        check(
                                l.any(
                                        "usage",
                                        e ->
                                                e.get("reported").getAsLong() == 87
                                                        && e.get("partial").getAsBoolean()),
                                "reported total");
                    }
                });

        test(
                "tool calls without index, with the same index, with object arguments",
                () -> {
                    try (Lab l = new Lab()) {
                        String two =
                                "{\"id\":\"a\",\"function\":{\"name\":\"Read\",\"arguments\":\"{\\\"file_path\\\":\\\"README.md\\\"}\"}},"
                                    + "{\"id\":\"b\",\"function\":{\"name\":\"Glob\",\"arguments\":{\"pattern\":\"*.md\"}}}";
                        l.api.then(
                                chunks(
                                        "{\"delta\":{\"tool_calls\":["
                                                + two
                                                + "]},\"finish_reason\":\"tool_calls\"}"),
                                chunks(
                                        "{\"delta\":{\"tool_calls\":["
                                                + two.replace("{\"id\"", "{\"index\":0,\"id\"")
                                                        .replace("\"a\"", "\"c\"")
                                                        .replace("\"b\"", "\"d\"")
                                                + "]},\"finish_reason\":\"stop\"}"),
                                chunks(
                                        "{\"delta\":{\"tool_calls\":[{\"function\":{\"name\":\"functions.read\",\"arguments\":\"{\\\"file_path\\\":\"}}]}}",
                                        "{\"delta\":{\"tool_calls\":[{\"function\":{\"arguments\":\"\\\"README.md\\\"}\"}}]},\"finish_reason\":\"tool_calls\"}"),
                                text("done"));
                        l.ask("q");
                        same(l.shown(), "done");
                        has(l.api.sent(1), "# demo"); // the third one, in pieces
                        JsonArray m = l.api.requests.get(1).getAsJsonArray("messages");
                        same(m.size(), 5); // system, user, assistant, two results
                        same(l.api.requests.get(2).getAsJsonArray("messages").size(), 8);
                        check(
                                !m.get(3)
                                        .getAsJsonObject()
                                        .get("tool_call_id")
                                        .equals(m.get(4).getAsJsonObject().get("tool_call_id")),
                                "ids");
                    }
                });

        test(
                "reasoning: separate field, <think>, lost opening tag",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then(
                                chunks(
                                        "{\"delta\":{\"reasoning_content\":\"hm\"}}",
                                        "{\"delta\":{\"content\":\"A\"},\"finish_reason\":\"stop\"}"));
                        l.ask("1");
                        same(l.shown(), "A");
                        l.api.then(
                                chunks(
                                        "{\"delta\":{\"content\":\"<thi\"}}",
                                        "{\"delta\":{\"content\":\"nk>secret</th\"}}",
                                        "{\"delta\":{\"content\":\"ink>\\n\\nB\"}}",
                                        "{\"delta\":{\"content\":\"!\"},\"finish_reason\":\"stop\"}"));
                        l.ask("2");
                        same(l.shown(), "B!");
                        l.api.then(
                                chunks(
                                        "{\"delta\":{\"content\":\"secret \"}}",
                                        "{\"delta\":{\"content\":\"more</think>C\"},\"finish_reason\":\"stop\"}"));
                        l.ask("3");
                        same(l.shown(), "C");
                        l.api.then(
                                chunks(
                                        "{\"delta\":{\"content\":\"<\"},\"finish_reason\":\"stop\"}"));
                        l.ask("4");
                        same(l.shown(), "<");
                        l.api.then(
                                chunks(
                                        "{\"delta\":{\"reasoning_content\":\"plan\",\"tool_calls\":[{\"index\":0,\"id\":\"z\",\"function\":{\"name\":\"Glob\",\"arguments\":\"{\\\"pattern\\\":\\\"*\\\"}\"}}]},\"finish_reason\":\"tool_calls\"}"),
                                text("D"));
                        l.ask("5");
                        JsonArray m = l.api.last().getAsJsonArray("messages");
                        same(
                                m.get(m.size() - 2)
                                        .getAsJsonObject()
                                        .get("reasoning_content")
                                        .getAsString(),
                                "plan");
                    }
                });

        test(
                "wrong key: 401 without WWW-Authenticate, the key is not shown",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.fallback = error(401, "Incorrect API key provided: secret-key");
                        LlmException e = l.fails("q");
                        has(e.getMessage(), "не принял ключ (401)");
                        hasNot(e.getMessage(), "secret-key");
                        l.host.http =
                                LlmClient.clientBuilder()
                                        .authenticator(
                                                new Authenticator() { // as in the IDE
                                                    @Override
                                                    protected PasswordAuthentication
                                                            getPasswordAuthentication() {
                                                        return null;
                                                    }
                                                })
                                        .build();
                        has(l.fails("q").getMessage(), "не принял ключ (401)");
                        l.api.fallback = text("ok");
                        l.ask("q");
                        same(
                                l.api.last().getAsJsonArray("messages").size(),
                                2); // the failed questions are not repeated
                    }
                });

        test(
                "rate limit and dropped connection are repeated",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then(
                                (ex, r) -> {
                                    ex.getResponseHeaders().set("Retry-After", "1");
                                    status(ex, 429, "{\"error\":{\"message\":\"slow down\"}}");
                                },
                                (ex, r) -> {
                                    OutputStream out = open(ex);
                                    event(
                                            out,
                                            "{\"choices\":[{\"delta\":{\"content\":\"Начало"
                                                    + " отв\"}}]}");
                                },
                                text("Полный ответ"));
                        l.ask("q");
                        same(l.shown(), "Полный ответ");
                        check(
                                l.any(
                                        "status",
                                        e ->
                                                e.get("text")
                                                        .getAsString()
                                                        .contains("Лимит запросов")),
                                "status");
                        check(l.any("rewind", e -> true), "rewind");
                    }
                });

        test(
                "error inside a stream, no server, bad model, no tools",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.fallback =
                                (ex, r) ->
                                        event(
                                                open(ex),
                                                "{\"error\":{\"code\":400,\"message\":\"tools are"
                                                        + " not supported\"}}");
                        has(l.fails("q").getMessage(), "не поддерживает вызов функций");
                        l.api.fallback = error(404, "model not found");
                        has(l.fails("q").getMessage(), "Model URI (" + l.host.config.model() + ")");
                        l.api.fallback =
                                error(429, "You exceeded your current quota, insufficient_quota");
                        has(l.fails("q").getMessage(), "закончилась квота");
                        l.api.fallback = (ex, r) -> status(ex, 200, "<html>login page</html>");
                        l.host.apiKey = "ключ с пробелом";
                        has(l.fails("q").getMessage(), "Не получается составить запрос");
                    }
                });

        test(
                "connection check",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then(calls("check", "{\"word\":\"ok\"}"));
                        ConnectionCheck.Result r =
                                ConnectionCheck.run(l.host.http, l.host.config, "k");
                        check(r.ok() && r.baseUrl() == null, r);
                        has(r.text(), "умеет вызывать инструменты");
                        l.api.then(text("I am a chat"));
                        has(
                                ConnectionCheck.run(l.host.http, l.host.config, "k").text(),
                                "инструмент не вызвала");
                        l.api.then(calls("check", "{\"word\":\"ok\"}"));
                        r =
                                ConnectionCheck.run(
                                        l.host.http,
                                        FakeHost.config(
                                                l.api.url().replace("/v1", ""), "m", "full"),
                                        "k");
                        check(r.ok() && r.baseUrl().equals(l.api.url()), r);
                        same(
                                ConnectionCheck.models(l.host.http, l.host.config, "k").toString(),
                                "[b-model, gpt://folder/a-model/latest]");
                        check(
                                !ConnectionCheck.run(
                                                l.host.http, FakeHost.config("", "m", "full"), "k")
                                        .ok(),
                                "no address");
                    }
                });
    }
}
