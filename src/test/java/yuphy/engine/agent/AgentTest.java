// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import yuphy.engine.api.Access;
import yuphy.engine.change.FileJournal;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.testing.FakeHost;
import yuphy.engine.testing.FakeProvider;
import yuphy.engine.testing.Lab;

import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** The loop of the agent: calls, permissions, stops, long conversations. */
public final class AgentTest {
    private AgentTest() {}

    public static void run() {
        test(
                "find, edit, run, answer",
                () -> {
                    try (Lab l = new Lab()) {
                        JsonArray plan =
                                JsonParser.parseString(
                                                "[{\"content\":\"Исправить\",\"status\":\"in_progress\"},{\"content\":\"Проверить\",\"status\":\"pending\"}]")
                                        .getAsJsonArray();
                        l.api.then(
                                say(
                                        "Посмотрю код.",
                                        "TodoWrite",
                                        args("todos", plan),
                                        "Grep",
                                        args("pattern", "total\\s*-=")),
                                calls("Read", args("file_path", "src/main/java/shop/Cart.java")),
                                calls(
                                        "Edit",
                                        args(
                                                "file_path",
                                                "src/main/java/shop/Cart.java",
                                                "old_string",
                                                "total -= price;",
                                                "new_string",
                                                "total += price;")),
                                calls(
                                        "Bash",
                                        args(
                                                "command",
                                                "grep -c '+= price' src/main/java/shop/Cart.java &&"
                                                    + " echo \"кавычки 'и' $HOME\" | head -c 30;"
                                                    + " exit 3")),
                                text("Исправил знак в `src/main/java/shop/Cart.java:7`."));
                        l.ask("Почему сумма уменьшается?");
                        has(l.read("src/main/java/shop/Cart.java"), "total += price;");
                        has(l.shown(), "Посмотрю код.");
                        has(l.shown(), "Исправил знак");
                        JsonArray m = l.api.requests.get(1).getAsJsonArray("messages");
                        String grep =
                                m.get(m.size() - 1).getAsJsonObject().get("content").getAsString();
                        has(grep, "src/main/java/shop/Cart.java:7:        total -= price;");
                        hasNot(grep, "build/");
                        has(l.api.sent(1), "(exit code 3)");
                        has(l.api.sent(1), "кавычки 'и' ");
                        same(l.step("Правка", "ok").get("note").getAsString(), "+1 −1");
                        has(
                                l.step("Правка", "ok").get("detail").getAsString(),
                                "-        total -= price;\n+        total += price;");
                        same(l.step("Команда", "err").get("note").getAsString(), "код 3");
                        check(l.any("todo", e -> e.getAsJsonArray("items").size() == 2), "todo");
                        check(l.host.calls.contains("changed"), l.host.calls);
                        same(l.agent.work().changes().edited().size(), 1);
                    }
                });

        test(
                "commands wait for a permission",
                () -> {
                    try (Lab l = new Lab()) {
                        l.access("ask");
                        l.answer = "no";
                        l.api.then(
                                calls(
                                        "Bash",
                                        args(
                                                "command",
                                                "touch denied.txt",
                                                "description",
                                                "Создать файл")),
                                text("Хорошо"));
                        l.ask("q");
                        check(
                                !Files.exists(l.base.resolve("denied.txt")),
                                "ran without a permission");
                        has(l.api.sent(1), "did not allow");
                        same(l.asked.get(0).get("description").getAsString(), "Создать файл");
                        l.step("Команда", "denied");
                        l.answer = "always";
                        l.api.then(
                                calls("Bash", args("command", "touch a.txt")),
                                calls("Bash", args("command", "touch b.txt")),
                                text("ok"));
                        l.ask("q");
                        check(
                                Files.exists(l.base.resolve("a.txt"))
                                        && Files.exists(l.base.resolve("b.txt")),
                                "files");
                        same(l.asked.size(), 2);
                        l.answer = "no";
                        l.api.then(calls("Bash", args("command", "touch c.txt")), text("ok"));
                        l.ask("q"); // "always" is kept with the chat
                        check(Files.exists(l.base.resolve("c.txt")), "always");
                    }
                });

        test(
                "access modes offer only what is allowed",
                () -> {
                    try (Lab l = new Lab()) {
                        l.access("read");
                        l.api.then(
                                calls(
                                        "Write",
                                        args("file_path", "x.txt", "content", "1"),
                                        "Bash",
                                        args("command", "touch y.txt")),
                                text("ok"));
                        l.ask("q");
                        check(
                                !Files.exists(l.base.resolve("x.txt"))
                                        && !Files.exists(l.base.resolve("y.txt")),
                                "changed in the read mode");
                        same(l.offered(), "Read, Glob, Grep, TodoWrite");
                        l.access("edit");
                        same(l.tools().names(), "Read, Glob, Grep, Edit, Write");
                    }
                });

        test(
                "broken arguments, cut answers, unknown tools, endless repeats",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then(
                                chunks(
                                        "{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"x\",\"function\":{\"name\":\"Write\",\"arguments\":\"{\\\"file_path\\\":\\\"a\"}}]},\"finish_reason\":\"length\"}"),
                                calls("Browse", "{}"),
                                text("ok"));
                        l.ask("q");
                        JsonArray m = l.api.requests.get(1).getAsJsonArray("messages");
                        has(
                                m.get(m.size() - 1).getAsJsonObject().get("content").getAsString(),
                                "length limit");
                        same(
                                m.get(m.size() - 2)
                                        .getAsJsonObject()
                                        .getAsJsonArray("tool_calls")
                                        .get(0)
                                        .getAsJsonObject()
                                        .getAsJsonObject("function")
                                        .get("arguments")
                                        .getAsString(),
                                "{}");
                        has(l.api.sent(1), "There is no tool named Browse");
                        l.limits(128_000, 0, 6);
                        l.api.fallback = calls("Glob", args("pattern", "*.md"));
                        l.ask("q");
                        has(l.api.sent(1), "exactly this call");
                        check(
                                l.any(
                                        "notice",
                                        e -> e.get("text").getAsString().contains("6 шагов")),
                                "limit of steps");
                    }
                });

        test(
                "empty answers",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then(
                                chunks("{\"delta\":{},\"finish_reason\":\"stop\"}"),
                                text("теперь ответ"));
                        l.ask("q");
                        same(l.shown(), "теперь ответ");
                        l.api.fallback =
                                chunks("{\"delta\":{\"content\":\"\"},\"finish_reason\":\"stop\"}");
                        has(l.fails("q").getMessage(), "пустой ответ");
                    }
                });

        test(
                "stop: before the answer, during it, during a command",
                () -> {
                    for (int mode = 0; mode < 3; mode++) {
                        try (Lab l = new Lab()) {
                            int m = mode;
                            l.api.then((ex, r) -> {
                                try {
                                    if (m == 0) Thread.sleep(20_000);
                                    if (m == 1) {
                                        event(
                                                open(ex),
                                                "{\"choices\":[{\"delta\":{\"content\":\"нача\"}}]}");
                                        Thread.sleep(20_000);
                                    }
                                } catch (InterruptedException ignored) {
                                }
                                calls(
                                                "Bash",
                                                args(
                                                        "command",
                                                        "sleep 30 & sleep 30; touch late.txt"))
                                        .send(ex, r);
                            });
                            long t = System.currentTimeMillis();
                            CompletableFuture.delayedExecutor(900, TimeUnit.MILLISECONDS)
                                    .execute(l.cancel::cancel);
                            try {
                                l.ask("q");
                                throw new AssertionError("not stopped, mode " + mode);
                            } catch (Cancel.Cancelled expected) {
                            }
                            check(
                                    System.currentTimeMillis() - t < 4000,
                                    "stopping took too long, mode " + mode);
                            l.cancel = new Cancel();
                            l.api.then(text("дальше"));
                            l.ask("продолжай");
                            same(l.shown(), "дальше");
                            has(l.api.sent(2), "stopped this answer");
                            same(l.api.sent(1), "продолжай");
                            if (mode == 2) has(l.api.sent(3), "Interrupted by the user");
                        }
                    }
                });

        test(
                "long conversations are pruned and summarized",
                () -> {
                    try (Lab l = new Lab()) {
                        l.limits(12_000, 0, 50);
                        l.write(
                                "big.txt",
                                "строка текста для проверки размера контекста\n".repeat(400));
                        l.api.fallback =
                                (ex, r) -> {
                                    String all = Json.GSON.toJson(r.getAsJsonArray("messages"));
                                    if (all.length() > 45_000) {
                                        status(
                                                ex,
                                                400,
                                                "{\"error\":{\"message\":\"This model's maximum"
                                                        + " context length is 12000 tokens\"}}");
                                    } else if (!r.has("tools")) {
                                        text("ПЕРЕСКАЗ: читали big.txt").send(ex, r);
                                    } else if (l.api.requests.size() < 25) {
                                        calls(
                                                        "Read",
                                                        args(
                                                                "file_path",
                                                                "big.txt",
                                                                "offset",
                                                                l.api.requests.size()))
                                                .send(ex, r);
                                    } else {
                                        text("конец").send(ex, r);
                                    }
                                };
                        l.ask("Прочитай файл много раз");
                        same(l.shown(), "конец");
                        check(
                                l.any(
                                        "notice",
                                        e -> e.get("text").getAsString().contains("пересказом")),
                                "notice");
                        JsonArray m = l.api.last().getAsJsonArray("messages");
                        has(m.get(1).getAsJsonObject().get("content").getAsString(), "ПЕРЕСКАЗ");
                        has(
                                m.get(1).getAsJsonObject().get("content").getAsString(),
                                "Прочитай файл много раз");
                        String before = "";
                        for (JsonElement e : m) { // calls and results still match
                            JsonObject o = e.getAsJsonObject();
                            if (o.get("role").getAsString().equals("tool"))
                                check(
                                        before.contains(o.get("tool_call_id").getAsString()),
                                        "orphan result");
                            else before = o.has("tool_calls") ? o.get("tool_calls").toString() : "";
                        }
                    }
                });

        test(
                "images",
                () -> {
                    try (Lab l = new Lab()) {
                        Files.write(
                                l.base.resolve("a.png"),
                                new byte[] {(byte) 0x89, 'P', 'N', 'G', 0, 1});
                        l.api.then(calls("Read", args("file_path", "a.png")), text("не вижу"));
                        l.ask("q");
                        has(l.api.sent(1), "cannot see images");
                        l.more("", true, "", "");
                        l.api.then(
                                calls("Read", args("file_path", "a.png")),
                                text("вижу"),
                                text("ещё"));
                        l.ask("q");
                        has(l.api.sent(1), "data:image/png;base64,iVBORwAB");
                        l.ask("q");
                        hasNot(l.api.last().toString(), "base64");
                    }
                });

        test(
                "project instructions and system prompt",
                () -> {
                    try (Lab l = new Lab()) {
                        l.write("AGENTS.md", "Пиши тесты на JUnit 5.");
                        l.api.then(text("ok"));
                        l.ask("q");
                        String sys =
                                l.api.last()
                                        .getAsJsonArray("messages")
                                        .get(0)
                                        .getAsJsonObject()
                                        .get("content")
                                        .getAsString();
                        has(sys, "Пиши тесты на JUnit 5.");
                        has(sys, "src/");
                        hasNot(sys, "# Skills");
                    }
                });

        test(
                "reasoning goes back complete",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then(
                                chunks(
                                        "{\"delta\":{\"reasoning_content\":\"first \"}}",
                                        "{\"delta\":{\"reasoning_content\":\"part\"}}",
                                        "{\"delta\":{\"content\":\"A\"},\"finish_reason\":\"stop\"}"),
                                chunks(
                                        "{\"delta\":{\"reasoning\":\"second\"}}",
                                        "{\"delta\":{\"content\":\"B\"},\"finish_reason\":\"stop\"}"),
                                text("C"));
                        l.ask("1");
                        same(
                                l.events.stream()
                                        .filter(e -> e.get("type").getAsString().equals("think"))
                                        .map(e -> e.get("text").getAsString())
                                        .reduce("", String::concat),
                                "first part");
                        l.ask("2");
                        l.ask("3");
                        JsonArray m = l.api.last().getAsJsonArray("messages");
                        same(
                                m.get(2).getAsJsonObject().get("reasoning_content").getAsString(),
                                "first part");
                        same(m.get(4).getAsJsonObject().get("reasoning").getAsString(), "second");
                        l.model("minimax-m2.7-t");
                        l.api.then(
                                chunks(
                                        "{\"delta\":{\"content\":\"<think>why</think>\\n\\nD\"},\"finish_reason\":\"stop\"}"),
                                text("E"));
                        l.ask("4");
                        same(l.shown(), "D");
                        l.ask("5");
                        same(l.api.sent(2), "<think>why</think>\n\nD");
                        l.model("strict-t");
                        l.api.fallback =
                                (ex, r) -> {
                                    if (r.toString().contains("\"reasoning"))
                                        status(
                                                ex,
                                                422,
                                                "{\"detail\":\"messages.2.assistant.reasoning_content:"
                                                    + " Extra inputs are not permitted\"}");
                                    else text("F").send(ex, r);
                                };
                        l.ask("6");
                        same(l.shown(), "F");
                    }
                    try (Lab l = new Lab()) {
                        l.api.then(calls("Glob", args("pattern", "*.md")), text("A"));
                        l.ask("1");
                        l.api.fallback =
                                (ex, r) -> {
                                    for (JsonElement e : r.getAsJsonArray("messages")) {
                                        if (e.getAsJsonObject().has("tool_calls")
                                                && !e.getAsJsonObject().has("reasoning_content")) {
                                            status(
                                                    ex,
                                                    400,
                                                    "{\"error\":{\"message\":\"The"
                                                            + " `reasoning_content` in the thinking"
                                                            + " mode must be passed back to the"
                                                            + " API.\"}}");
                                            return;
                                        }
                                    }
                                    text("B").send(ex, r);
                                };
                        l.ask("2");
                        same(l.shown(), "B");
                    }
                });

        test(
                "another model takes over a conversation: no thoughts and extras of the previous"
                        + " one",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then(
                                (ex, r) ->
                                        FakeProvider.status(
                                                ex,
                                                200,
                                                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":null,\"reasoning_content\":\"тайные"
                                                    + " мысли\",\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\","
                                                    + "\"extra_content\":{\"signature\":\"zzz\"},\"function\":{\"name\":\"Read\",\"arguments\":\"{\\\"file_path\\\":\\\"README.md\\\"}\"}}]},\"finish_reason\":\"tool_calls\"}]}"),
                                text("Прочитал"));
                        l.ask("прочти");
                        has(l.api.last().toString(), "тайные мысли");
                        l.api.then(text("ok"));
                        l.ask("тот же");
                        has(l.api.last().toString(), "тайные мысли");
                        l.model("another-model");
                        l.api.then(text("ok"));
                        l.ask("продолжай");
                        String sent = l.api.last().toString();
                        hasNot(sent, "тайные мысли");
                        hasNot(sent, "signature");
                        has(sent, "\"tool_call_id\":\"c1\"");
                        has(sent, "Прочитал");
                    }
                });

        test(
                "changes can be compared and taken back",
                () -> {
                    try (Lab l = new Lab()) {
                        String cart = "src/main/java/shop/Cart.java", old = l.read(cart);
                        l.api.then(
                                calls(
                                        "Edit",
                                        args(
                                                "file_path",
                                                cart,
                                                "old_string",
                                                "total -= price;",
                                                "new_string",
                                                "total += price;"),
                                        "Edit",
                                        args(
                                                "file_path",
                                                cart,
                                                "old_string",
                                                "int total = 0;",
                                                "new_string",
                                                "int total;"),
                                        "Write",
                                        args("file_path", "New.java", "content", "class New {}\n")),
                                text("ok"));
                        l.ask("q");
                        JsonArray c = l.agent.work().changes().journal().save(l.chat(), l.base);
                        same(c.size(), 2);
                        JsonObject first = c.get(0).getAsJsonObject(),
                                second = c.get(1).getAsJsonObject();
                        same(
                                first.get("path").getAsString()
                                        + first.get("added")
                                        + first.get("removed")
                                        + first.get("created"),
                                cart + "22false");
                        check(second.get("created").getAsBoolean(), second);
                        String run = first.get("run").getAsString();
                        has(
                                FileJournal.find(l.chat(), run, 0).diff(),
                                "-        total -= price;\n+        total += price;");
                        check(
                                FileJournal.restore(l.chat(), FileJournal.find(l.chat(), run, 0))
                                        == null,
                                "restore");
                        same(l.read(cart), old);
                        l.write("New.java", "changed by the user");
                        has(
                                FileJournal.restore(l.chat(), FileJournal.find(l.chat(), run, 1)),
                                "изменился после этой правки");
                        l.write("New.java", "class New {}\n");
                        check(
                                FileJournal.restore(l.chat(), FileJournal.find(l.chat(), run, 1))
                                                == null
                                        && !Files.exists(l.base.resolve("New.java")),
                                "a created file is deleted");
                        check(
                                FileJournal.find(l.chat(), "../../x", 0) == null
                                        && FileJournal.find(l.chat(), run, 7) == null,
                                "bad ids");
                        l.api.then(text("ok"), text("ok"));
                        l.ask("дальше");
                        has(l.api.sent(1), "taken back your changes in: " + cart + ", New.java");
                        l.ask("ещё");
                        hasNot(l.api.sent(1), "taken back");
                    }
                });

        test(
                "built-in commands",
                () -> {
                    try (Lab l = new Lab()) {
                        l.api.then(text("план"));
                        l.ask("добавь скидки", "plan");
                        has(l.api.sent(1), "prepare a plan of the work");
                        has(l.api.sent(1), "добавь скидки");
                        l.ask("", "compact");
                        check(
                                l.any(
                                        "notice",
                                        e ->
                                                e.get("text")
                                                        .getAsString()
                                                        .contains("и так короткая")),
                                "short");
                        l.api.then(text("ещё"), text("КРАТКО"), text("ответ"));
                        l.ask("q2");
                        l.ask("", "compact");
                        check(
                                l.any(
                                        "notice",
                                        e ->
                                                e.get("text")
                                                        .getAsString()
                                                        .contains("заменена кратким пересказом")),
                                "compact");
                        l.ask("q3");
                        same(l.api.last().getAsJsonArray("messages").size(), 2);
                        has(l.api.sent(1), "КРАТКО");
                        has(l.api.sent(1), "q3");
                        same(
                                ""
                                        + l.host.config.allowing(Access.READ).access()
                                        + l.host.config.allowing(null).access()
                                        + FakeHost.config("", "", "edit")
                                                .allowing(Access.FULL)
                                                .access(),
                                "READFULLFULL");
                    }
                });
    }
}
