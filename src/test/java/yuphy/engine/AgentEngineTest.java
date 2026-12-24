// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;

import yuphy.engine.api.Access;
import yuphy.engine.api.ModelConnection;
import yuphy.engine.api.ProjectInfo;
import yuphy.engine.api.Role;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.common.Json;
import yuphy.engine.testing.FakeHost;
import yuphy.engine.testing.FakeProvider;
import yuphy.engine.testing.Fixtures;
import yuphy.engine.testing.Lab;
import yuphy.engine.testing.TestRun;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/** The engine as the program sees it. */
public final class AgentEngineTest {
    private static final String CHAT = "chat01";

    private AgentEngineTest() {}

    /** One answer in the background with everything it has said. */
    private static final class Answer {
        final List<JsonObject> events = new CopyOnWriteArrayList<>();
        final CompletableFuture<Void> end;

        Answer(AgentEngine engine, ProjectInfo p, String chat, Question q) {
            end =
                    CompletableFuture.runAsync(() -> {
                        try {
                            engine.ask(p, chat, q, events::add);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
        }

        JsonObject waitFor(String type, String state) throws Exception {
            for (int i = 0; i < 200; i++) {
                for (JsonObject e : events) {
                    if (Json.text(e, "type").equals(type)
                            && (state == null || state.equals(Json.text(e, "state")))) return e;
                }
                Thread.sleep(50);
            }
            throw new AssertionError("no " + type + "/" + state + " in " + events);
        }

        String all() throws Exception {
            end.get(10, TimeUnit.SECONDS);
            return events.toString();
        }
    }

    private static Question question(String prompt, String connection, String access) {
        return new Question(prompt, "", connection, "", "", Access.of(access), true, "Чат");
    }

    /** A message of the exception, or a failure of the test when there is none. */
    private static String refused(TestRun.Body body) throws Exception {
        try {
            body.run();
        } catch (EngineException e) {
            return e.getMessage();
        }
        throw new AssertionError("was not refused");
    }

    public static void run() {
        test(
                "engine: answer, permission, files, the way back, stop",
                () -> {
                    try (Lab l = new Lab();
                            AgentEngine engine = new AgentEngine(l.host)) {
                        l.access("full"); // for other chats: this one has its own choice
                        ProjectInfo p = l.project();
                        Path dir = AgentEngine.chatDir(l.host, p.key(), CHAT);
                        l.api.then(
                                calls(
                                        "Bash",
                                        args("command", "echo done > out.txt"),
                                        "Write",
                                        args(
                                                "file_path",
                                                dir.resolve("report.md"),
                                                "content",
                                                "# R"),
                                        "Write",
                                        args(
                                                "file_path",
                                                "src/New.java",
                                                "content",
                                                "class New {}\n")),
                                text("готово"));
                        Answer a = new Answer(engine, p, CHAT, question("сделай", "", "ask"));
                        String id = Json.text(a.waitFor("step", "wait"), "id");
                        check(
                                l.host.calls.stream().anyMatch(c -> c.startsWith("attention")),
                                "no request for attention");
                        check(!Files.exists(l.base.resolve("out.txt")), "ran too early");
                        has(refused(() -> engine.answer(p, CHAT, "nope", "yes")), "уже не ждёт");
                        engine.stop(p, "chat02");
                        engine.answer(p, CHAT, id, "yes");
                        String all = a.all();
                        has(all, "{\"type\":\"done\"}");
                        has(
                                all,
                                "{\"type\":\"files\",\"files\":[{\"name\":\"report.md\",\"size\":3}]}");
                        JsonObject edited =
                                a.waitFor("edited", null)
                                        .getAsJsonArray("files")
                                        .get(0)
                                        .getAsJsonObject();
                        same(Json.text(edited, "path"), "src/New.java");
                        same(l.read("out.txt"), "done\n");
                        String run = Json.text(edited, "run");
                        engine.takeBack(p, CHAT, run, 0);
                        check(!Files.exists(l.base.resolve("src/New.java")), "taken back");
                        has(refused(() -> engine.takeBack(p, CHAT, run, 7)), "уже не хранится");

                        l.access("ask");
                        l.api.then(
                                calls("Bash", args("command", "echo free > free.txt")), text("да"));
                        hasNot(
                                new Answer(engine, p, CHAT, question("сам", "", "full")).all(),
                                "\"wait\"");
                        same(l.read("free.txt"), "free\n");

                        l.api.then((ex, r) -> {
                            event(open(ex), "{\"choices\":[{\"delta\":{\"content\":\"долго\"}}]}");
                            try {
                                Thread.sleep(20_000);
                            } catch (InterruptedException ignored) {
                                // the provider is closed
                            }
                        });
                        a = new Answer(engine, p, CHAT, question("ещё", "", "ask"));
                        a.waitFor("text", null);
                        engine.stop(p, CHAT);
                        has(a.all(), "{\"type\":\"stopped\"}");

                        l.host.config = FakeHost.config("", "", "ask");
                        String bad = new Answer(engine, p, CHAT, question("x", "", "ask")).all();
                        has(bad, "Не указан адрес API");
                        has(bad, "\"settings\":true");
                        engine.deleteChat(p, CHAT);
                        check(!Files.exists(dir), "chat folder stays");
                        check(
                                l.host.calls.stream().noneMatch(c -> c.startsWith("log")),
                                l.host.calls);
                    }
                });

        test(
                "engine: another connection, an ordinary conversation, attached files",
                () -> {
                    try (Lab l = new Lab();
                            FakeProvider two = new FakeProvider(0);
                            AgentEngine engine = new AgentEngine(l.host)) {
                        l.host.connections.put(
                                "Кими",
                                new ModelConnection(
                                        FakeHost.config(
                                                two.url(), "gpt://folder/kimi-k2/latest", "ask"),
                                        () -> "key-two"));
                        l.host.team =
                                new TeamSetup(
                                        List.of(
                                                new Role(
                                                        "r1",
                                                        "Исполнитель",
                                                        Role.WORK,
                                                        "код",
                                                        "",
                                                        "",
                                                        "",
                                                        "")),
                                        2);
                        ProjectInfo talk = l.host.project(ProjectInfo.TALK), p = l.project();
                        two.then(text("Привет"));
                        has(
                                new Answer(
                                                engine,
                                                talk,
                                                "chat02",
                                                question("привет", "Кими", "full"))
                                        .all(),
                                "\"type\":\"done\"");
                        same(two.headers.get(0).getFirst("Authorization"), "Bearer key-two");
                        String system =
                                two.last()
                                        .getAsJsonArray("messages")
                                        .get(0)
                                        .getAsJsonObject()
                                        .get("content")
                                        .getAsString();
                        has(system, "in a desktop application");
                        has(system, "«Code» at the top of the window");
                        hasNot(two.last().toString(), "Delegate");
                        hasNot(two.last().toString(), "\"Bash\"");
                        check(l.api.requests.isEmpty(), "the main model was asked");

                        Path cart = l.base.resolve("src/main/java/shop/Cart.java"),
                                notes = Files.writeString(l.dir.resolve("notes.txt"), "x");
                        same(
                                Attachments.offer(
                                                p,
                                                List.of(cart, notes, l.base.resolve("src"), l.dir))
                                        .stream()
                                        .map(o -> o.name() + o.folder())
                                        .toList()
                                        .toString(),
                                "[src/main/java/shop/Cart.javafalse, notes.txtfalse, srctrue]");
                        Attachments.Attached ours = engine.attach(p, CHAT, cart),
                                other = engine.attach(p, CHAT, notes),
                                again = engine.attach(p, CHAT, notes);
                        check(
                                ours.ofProject()
                                        && ours.name().equals("src/main/java/shop/Cart.java")
                                        && ours.path().equals(cart),
                                ours);
                        check(
                                !other.ofProject()
                                        && Files.readString(other.path()).equals("x")
                                        && again.name().equals("notes (2).txt"),
                                other + " " + again);
                        same(engine.attach(talk, "chat02", cart).name(), "Cart.java");
                        check(
                                l.host.calls.stream().noneMatch(c -> c.startsWith("log")),
                                l.host.calls);
                    }
                });

        test(
                "engine: a team that is led from outside",
                () -> {
                    try (Lab l = new Lab();
                            AgentEngine engine = new AgentEngine(l.host)) {
                        TeamOrder order =
                                new TeamOrder(
                                        "d1",
                                        Fixtures.json(
                                                "agent",
                                                "Исполнитель",
                                                "title",
                                                "Знак",
                                                "task",
                                                "Сумма должна расти"),
                                        "",
                                        "",
                                        "",
                                        Access.FULL);
                        List<JsonObject> events = new CopyOnWriteArrayList<>();
                        engine.delegate(l.project(), CHAT, order, events::add);
                        has(events.toString(), "There is no team here");
                        events.clear();
                        l.host.connections.put("b", new ModelConnection(l.host.config, () -> "k"));
                        l.host.team =
                                new TeamSetup(
                                        List.of(
                                                new Role(
                                                        "r1",
                                                        "Исполнитель",
                                                        Role.WORK,
                                                        "код",
                                                        "",
                                                        "b",
                                                        "",
                                                        "")),
                                        2);
                        l.api.then(
                                calls(
                                        "Write",
                                        args(
                                                "file_path",
                                                "src/New.java",
                                                "content",
                                                "class New {}\n")),
                                text("Сделано."));
                        engine.delegate(l.project(), CHAT, order, events::add);
                        String all = events.toString();
                        has(all, "\"id\":\"d1\"");
                        has(all, "Report of Исполнитель:\\nСделано.");
                        has(all, "\"path\":\"src/New.java\"");
                        has(all, "\"type\":\"spent\"");
                        hasNot(all, "\"type\":\"start\"");
                    }
                });
    }
}
