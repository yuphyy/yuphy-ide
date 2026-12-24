// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.api.ModelConnection;
import yuphy.engine.api.Role;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.file.Folders;
import yuphy.engine.testing.FakeHost;
import yuphy.engine.testing.FakeProvider;
import yuphy.engine.testing.Lab;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Agents that work for the agent of a chat. */
public final class TeamTest {
    private TeamTest() {}

    public static void run() {
        String cart = "src/main/java/shop/Cart.java";
        Role worker =
                new Role(
                        "w",
                        "Исполнитель",
                        Role.WORK,
                        "Пишет код по задаче",
                        "Комментарии пиши по-русски",
                        "b",
                        "",
                        "");
        Role reviewer = new Role("r", "Ревьюер", Role.REVIEW, "", "Проверяй деньги", "", "", "");
        Role scout =
                new Role(
                        "s",
                        "Разведчик",
                        Role.HELP,
                        "Ищет, где что лежит",
                        "",
                        "b",
                        "small-model",
                        "");
        String task =
                args(
                        "agent",
                        "исполнитель",
                        "title",
                        "Сумма корзины: знак",
                        "task",
                        "Сумма корзины должна расти",
                        "accept",
                        array("add() увеличивает total", "- [ ] Публичные методы прежние"),
                        "context",
                        cart + ":7, пользователь просил не трогать Order");

        test(
                "team: one model works, another returns the work and then accepts it",
                () -> {
                    try (Lab l = new Lab();
                            FakeProvider b = new FakeProvider(0)) {
                        l.host.connections.put(
                                "b",
                                new ModelConnection(
                                        FakeHost.config(b.url(), "worker-model", "full"),
                                        () -> "key-of-b"));
                        l.host.team = new TeamSetup(List.of(worker, reviewer), 2);
                        l.api.then(
                                calls("Delegate", task),
                                text(cart + ":4 – проверь начальное значение\nVERDICT: RETURN"),
                                text("**VERDICT: ACCEPT**"),
                                text("Готово, сумма растёт."));
                        b.then(
                                calls(
                                        "Edit",
                                        args(
                                                "file_path",
                                                cart,
                                                "old_string",
                                                "total -= price;",
                                                "new_string",
                                                "total += price;"),
                                        "Bash",
                                        args("command", "echo тест")),
                                text("Поменял знак."),
                                calls(
                                        "Edit",
                                        args(
                                                "file_path",
                                                cart,
                                                "old_string",
                                                "int total = 0;",
                                                "new_string",
                                                "int total;")),
                                text("Убрал лишнее."));
                        l.ask("Секретные слова пользователя: почини корзину");
                        same(l.shown(), "Готово, сумма растёт.");
                        has(l.read(cart), "total += price;");

                        // the worker: its own provider, key and model, its own instructions, the
                        // task and nothing of the chat
                        String first = b.requests.get(0).toString();
                        same(b.headers.get(0).getFirst("Authorization"), "Bearer key-of-b");
                        has(first, "worker-model");
                        has(first, "Комментарии пиши по-русски");
                        has(first, "add() увеличивает total");
                        has(first, "не трогать Order");
                        hasNot(first, "Секретные слова");
                        hasNot(first, "Проверяй деньги");
                        hasNot(first, "\"TodoWrite\"");
                        hasNot(first, "\"Delegate\"");
                        has(first, "\"name\":\"Edit\"");
                        String second = b.requests.get(2).toString();
                        has(second, "проверь начальное значение");
                        has(second, "Поменял знак."); // it goes on with what it remembers

                        // the reviewer: the changes and the facts, no tools for changing files
                        String check = l.api.requests.get(1).toString();
                        has(check, "+        total += price;");
                        has(check, "`echo тест` – выполнена");
                        has(check, "Проверяй деньги");
                        hasNot(check, "Секретные слова");
                        hasNot(check, "\"name\":\"Edit\"");
                        has(check, "\"name\":\"Bash\"");
                        String again = l.api.requests.get(2).toString();
                        has(again, "+    int total;");
                        same(
                                again.split("total \\+= price", -1).length,
                                2); // the changes of the first round are not sent twice

                        // the lead gets the outcome, not the talk
                        String lead = l.api.last().toString();
                        has(lead, "The work is accepted after 2 rounds.");
                        has(lead, "Убрал лишнее.");
                        hasNot(lead, "проверь начальное значение");
                        has(l.api.requests.get(0).toString(), "Пишет код по задаче");

                        Path dir = l.base.resolve(".digital-agent");
                        same(Files.readString(dir.resolve(".gitignore")), "*\n");
                        Path f;
                        try (var s = Files.list(dir)) {
                            f =
                                    s.filter(Files::isDirectory)
                                            .findFirst()
                                            .orElseThrow()
                                            .resolve("CONTEXT.md");
                        }
                        check(
                                f.getParent()
                                        .getFileName()
                                        .toString()
                                        .endsWith("-сумма-корзины-знак"),
                                f);
                        String c = Files.readString(f);
                        has(c, "Состояние: принято · ");
                        has(c, "- [x] add() увеличивает total\n- [x] Публичные методы прежние\n");
                        has(
                                c,
                                "## Круг 1\n\n"
                                        + "### Сдал: Исполнитель (worker-model)\n\n"
                                        + "Поменял знак.");
                        has(c, "- `" + cart + "` +1 −1\n- `echo тест` – выполнена");
                        has(c, "### Вернул: Ревьюер");
                        has(c, "## Круг 2");
                        has(c, "- команды не запускались");
                        has(c, "### Принял: Ревьюер");
                        hasNot(c, "VERDICT");
                        if (System.getProperty("show") != null)
                            System.out.println(
                                    c
                                            + "\n=====\n"
                                            + l.api.sent(1)
                                            + "\n=====\n"
                                            + Json.text(
                                                    l.api.requests
                                                            .get(1)
                                                            .getAsJsonArray("messages")
                                                            .get(1)
                                                            .getAsJsonObject(),
                                                    "content")
                                            + "\n=====\n"
                                            + Json.text(
                                                    l.api.requests
                                                            .get(0)
                                                            .getAsJsonArray("messages")
                                                            .get(0)
                                                            .getAsJsonObject(),
                                                    "content"));
                        check(Handover.unfinished(l.base).isEmpty(), "nothing is left");

                        // what the page gets
                        JsonObject done = l.step("Поручение", "ok");
                        same(done.get("note").getAsString(), "принято, кругов: 2");
                        same(done.get("target").getAsString(), "исполнитель: Сумма корзины: знак");
                        check(
                                l.any(
                                        "step",
                                        e ->
                                                e.has("by")
                                                        && e.get("by")
                                                                .getAsString()
                                                                .equals("Исполнитель")
                                                        && e.get("label")
                                                                .getAsString()
                                                                .equals("Правка")
                                                        && e.has("diff")),
                                "steps of the worker");
                        check(
                                l.any(
                                        "step",
                                        e ->
                                                e.get("label").getAsString().equals("Ревьюер")
                                                        && e.has("note")
                                                        && e.get("note")
                                                                .getAsString()
                                                                .startsWith("вернул · ")),
                                "the reviewer");
                        check(
                                l.any(
                                        "status",
                                        e ->
                                                e.get("text")
                                                        .getAsString()
                                                        .equals("Исполнитель: Правит файл…")),
                                "status");
                        check(
                                l.any(
                                        "usage",
                                        e -> e.has("team") && e.get("team").getAsInt() > 1000),
                                "tokens");
                        JsonArray undo = l.agent.work().changes().journal().save(l.chat(), l.base);
                        same(undo.size(), 1);
                        same(undo.get(0).getAsJsonObject().get("added").getAsInt(), 2);
                    }
                });

        test(
                "team: the work is not accepted, goes on in another chat, the user edits the file",
                () -> {
                    try (Lab l = new Lab();
                            FakeProvider b = new FakeProvider(0)) {
                        l.host.connections.put(
                                "b",
                                new ModelConnection(
                                        FakeHost.config(b.url(), "worker-model", "full"),
                                        () -> "k"));
                        l.host.team = new TeamSetup(List.of(worker, reviewer), 0);
                        l.api.then(
                                calls("Delegate", task),
                                text("Не то"),
                                text("всё ещё думаю"),
                                text("Не приняли"));
                        b.then(
                                calls(
                                        "Edit",
                                        args(
                                                "file_path",
                                                cart,
                                                "old_string",
                                                "total -= price;",
                                                "new_string",
                                                "total = price;")),
                                text("Сделал"));
                        l.ask("почини");
                        has(l.api.last().toString(), "NOT accepted after 1 round(s)");
                        String id = Handover.unfinished(l.base).get(0);
                        has(id, "Сумма корзины: знак (не принято");
                        id = id.substring(0, id.indexOf(':'));

                        // a new chat knows about the task, but not the talk; the user's correction
                        // is in the file
                        Folders.delete(l.chat());
                        Path f = l.base.resolve(".digital-agent").resolve(id).resolve("CONTEXT.md");
                        Files.writeString(
                                f,
                                Files.readString(f)
                                        .replace(
                                                "- [ ] add() увеличивает total",
                                                "- [ ] add() увеличивает total на цену со"
                                                        + " скидкой"));
                        l.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Исполнитель",
                                                "title",
                                                "x",
                                                "task",
                                                "Прибавлять, а не присваивать",
                                                "continue",
                                                id)),
                                text("VERDICT: ACCEPT"),
                                text("Теперь хорошо"));
                        b.then(
                                calls(
                                        "Edit",
                                        args(
                                                "file_path",
                                                cart,
                                                "old_string",
                                                "total = price;",
                                                "new_string",
                                                "total += price;")),
                                text("Прибавляет"));
                        l.ask("продолжай");
                        has(l.api.requests.get(4).toString(), id);
                        String sent = b.last().toString();
                        has(sent, "на цену со скидкой");
                        has(sent, "Where it stands (round 1)");
                        has(sent, "Прибавлять, а не присваивать");
                        String c = Files.readString(f);
                        has(c, "- [x] add() увеличивает total на цену со скидкой");
                        has(c, "## Круг 2");
                        has(c, "Состояние: принято");
                        l.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Исполнитель",
                                                "title",
                                                "x",
                                                "task",
                                                "y",
                                                "continue",
                                                "../../etc")),
                                calls(
                                        "Delegate",
                                        args("agent", "Никто", "title", "x", "task", "y")),
                                text("ok"));
                        l.ask("ещё");
                        has(l.api.sent(3), "There is no task");
                        has(
                                l.api.sent(1),
                                "There is no agent \"Никто\". The agents are: Исполнитель.");
                    }
                });

        test(
                "team: only looks, the right to run, a provider that is down, stop",
                () -> {
                    try (Lab l = new Lab();
                            FakeProvider b = new FakeProvider(0)) {
                        l.host.connections.put(
                                "b",
                                new ModelConnection(
                                        FakeHost.config(b.url(), "worker-model", "ask"),
                                        () -> "k"));
                        l.host.team = new TeamSetup(List.of(worker, scout), 1);
                        l.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Разведчик",
                                                "title",
                                                "Где сумма",
                                                "task",
                                                "Найди, где считается сумма")),
                                text("Нашли"));
                        b.then(
                                calls("Write", args("file_path", "x.txt", "content", "x")),
                                text("В " + cart + ":7"));
                        l.ask("где?");
                        same(b.last().get("model").getAsString(), "small-model");
                        check(
                                !Files.exists(l.base.resolve("x.txt"))
                                        && !Files.exists(l.base.resolve(".digital-agent")),
                                "the scout changes nothing");
                        has(l.api.sent(1), "В " + cart + ":7");

                        // in the reading mode only those who look are offered
                        l.access("read");
                        l.api.then(text("ok"));
                        l.ask("план");
                        has(l.api.last().get("tools").toString(), "[\"Разведчик\"]");

                        // the command of a worker asks the user; "always" holds for the whole chat
                        l.access("ask");
                        l.answer = "always";
                        l.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Исполнитель",
                                                "title",
                                                "Команда",
                                                "task",
                                                "Запусти")),
                                text("ok"));
                        b.then(
                                calls("Bash", args("command", "touch a.txt")),
                                calls("Bash", args("command", "touch b.txt")),
                                text("Запустил"));
                        l.ask("давай");
                        same(l.asked.size(), 1);
                        same(l.asked.get(0).get("by").getAsString(), "Исполнитель");
                        check(
                                Files.exists(l.base.resolve("a.txt"))
                                        && Files.exists(l.base.resolve("b.txt")),
                                "the commands were run");
                        has(l.api.sent(1), "Nobody has checked the work");

                        b.then(FakeProvider.error(401, "bad key"));
                        l.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Исполнитель",
                                                "title",
                                                "Нет связи",
                                                "task",
                                                "Работай")),
                                text("Не вышло"));
                        l.ask("ещё раз");
                        has(l.api.sent(1), "Исполнитель could not work");
                        has(Handover.unfinished(l.base).get(0), "прервано");
                        has(l.step("Исполнитель", "err").get("detail").getAsString(), "bad key");

                        b.then((ex, r) -> {
                            l.cancel.cancel();
                            text("поздно").send(ex, r);
                        });
                        l.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Исполнитель",
                                                "title",
                                                "Стоп",
                                                "task",
                                                "Работай")));
                        try {
                            l.ask("и ещё");
                            check(false, "was not stopped");
                        } catch (Cancel.Cancelled e) {
                            check(
                                    Handover.unfinished(l.base).stream()
                                            .anyMatch(x -> x.contains("Стоп (прервано")),
                                    Handover.unfinished(l.base));
                        }
                        l.step("Поручение", "denied");

                        // without a team nothing of it is mentioned
                        l.cancel = new Cancel();
                        l.host.team = new TeamSetup(List.of(), 0);
                        l.api.then(text("ok"));
                        l.ask("один");
                        hasNot(l.api.last().get("tools").toString(), "Delegate");
                        hasNot(l.api.last().toString(), "# Your team");
                    }
                });
    }
}
