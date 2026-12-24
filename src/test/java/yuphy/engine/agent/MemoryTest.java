// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;

import yuphy.engine.api.ModelConnection;
import yuphy.engine.api.Role;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.testing.FakeHost;
import yuphy.engine.testing.FakeProvider;
import yuphy.engine.testing.Lab;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The memory of the project in AGENTS.md. */
public final class MemoryTest {
    private MemoryTest() {}

    public static void run() {
        test(
                "memory of the project: the section of AGENTS.md",
                () -> {
                    Path d = Files.createTempDirectory(TMP, "memory");
                    // a new file
                    Path f =
                            Memory.apply(
                                    d,
                                    List.of(
                                            new Memory.Note(
                                                    "Тесты с базой: ./gradlew itest, нужен Docker",
                                                    false),
                                            new Memory.Note(
                                                    "тесты с базой ./gradlew itest нужен docker.",
                                                    false)));
                    same(
                            Files.readString(f),
                            "# "
                                    + d.getFileName()
                                    + "\n\n"
                                    + "## Память проекта\n\n"
                                    + "- Тесты с базой: ./gradlew itest, нужен Docker\n");
                    // an existing one with its own text around the section, Windows line ends
                    Files.writeString(
                            f,
                            "# Магазин\r\n\r\n"
                                    + "Java 21.\r\n\r\n"
                                    + "## Память проекта\r\n\r\n"
                                    + "- Старая сборка: ant\r\n"
                                    + "- Деньги в копейках,\r\n"
                                    + "  не в рублях\r\n\r\n"
                                    + "## Стиль\r\n\r\n"
                                    + "- Без звёздочек в импортах\r\n");
                    same(
                            Memory.notes(d).toString(),
                            "[Старая сборка: ant, Деньги в копейках, не в рублях]");
                    List<Memory.Note> all = new ArrayList<>();
                    List<String> no =
                            Memory.propose(
                                    d,
                                    List.of(
                                            "Сборка: ./gradlew build",
                                            "- деньги в копейках, не в рублях",
                                            "без звёздочек в импортах",
                                            "api_key = \"sk-1234567890abcdef12\"",
                                            "х".repeat(400),
                                            "  "),
                                    List.of("старая сборка: ant", "Без звёздочек в импортах"),
                                    all);
                    same(
                            all.toString(),
                            "[Note[text=Сборка: ./gradlew build, outdated=false], Note[text=Старая"
                                    + " сборка: ant, outdated=true]]");
                    same(no.size(), 5);
                    hasNot(no.toString(), "sk-1234567890");
                    Memory.apply(d, all);
                    same(
                            Files.readString(f),
                            "# Магазин\r\n\r\n"
                                    + "Java 21.\r\n\r\n"
                                    + "## Память проекта\r\n\r\n"
                                    + "- Деньги в копейках,\r\n"
                                    + "  не в рублях\r\n"
                                    + "- Сборка: ./gradlew build\r\n\r\n"
                                    + "## Стиль\r\n\r\n"
                                    + "- Без звёздочек в импортах\r\n");
                    Memory.apply(
                            d,
                            List.of(
                                    new Memory.Note("Деньги в копейках, не в рублях", true),
                                    new Memory.Note("Сборка: ./gradlew build", true)));
                    Memory.apply(d, List.of(new Memory.Note("Новая", false)));
                    has(Files.readString(f), "## Память проекта\r\n\r\n- Новая\r\n\r\n## Стиль");
                    // a project with CLAUDE.md alone: a new AGENTS.md would hide it
                    Path c = Files.createTempDirectory(TMP, "memory");
                    Files.writeString(c.resolve("CLAUDE.md"), "Правила");
                    Memory.apply(c, List.of(new Memory.Note("Раз", false)));
                    same(
                            Files.readString(c.resolve("CLAUDE.md")),
                            "Правила\n\n## Память проекта\n\n- Раз\n");
                    check(!Files.exists(c.resolve("AGENTS.md")), "AGENTS.md was made");
                    same(
                            Memory.marked(
                                            "Сделал.\n"
                                                    + "- **REMEMBER:** раз **\n"
                                                    + "Запомнить: два\n"
                                                    + "не REMEMBER: три")
                                    .toString(),
                            "[раз, два]");
                });

        test(
                "memory of the project: agents propose, nothing is written by itself",
                () -> {
                    try (Lab l = new Lab();
                            FakeProvider b = new FakeProvider(0)) {
                        l.api.then(text("ok"));
                        l.ask("привет");
                        hasNot(
                                l.api.last().toString(),
                                "\"Remember\""); // this page cannot show proposals

                        l.host.remembers = true;
                        l.api.then(
                                calls(
                                        "Remember",
                                        args(
                                                "add",
                                                array("Скидка хранится в заказе, а не в позициях"),
                                                "outdated",
                                                array("чего нет"))),
                                text("Готово"));
                        l.ask("почини");
                        has(l.api.requests.get(1).toString(), "# Memory of the project");
                        has(l.api.sent(1), "The user will see the proposal");
                        has(l.api.sent(1), "there is no note");
                        check(
                                l.any(
                                        "remember",
                                        e ->
                                                e.get("file").getAsString().equals("AGENTS.md")
                                                        && e.getAsJsonArray("items").size() == 1),
                                "the proposal");
                        check(
                                !Files.exists(l.base.resolve("AGENTS.md")),
                                "written without the user");

                        // from the reports of a team, when the work is accepted
                        l.host.connections.put(
                                "b",
                                new ModelConnection(
                                        FakeHost.config(b.url(), "worker-model", "full"),
                                        () -> "k"));
                        l.host.team =
                                new TeamSetup(
                                        List.of(
                                                new Role(
                                                        "w",
                                                        "Исполнитель",
                                                        Role.WORK,
                                                        "",
                                                        "",
                                                        "b",
                                                        "",
                                                        ""),
                                                new Role(
                                                        "r",
                                                        "Ревьюер",
                                                        Role.REVIEW,
                                                        "",
                                                        "",
                                                        "",
                                                        "",
                                                        "")),
                                        0);
                        l.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Исполнитель",
                                                "title",
                                                "Раз",
                                                "task",
                                                "Сделай")),
                                text("REMEMBER: Суммы проверяй на ноль\nVERDICT: ACCEPT"),
                                text("Готово"));
                        b.then(
                                calls("Write", args("file_path", "a.txt", "content", "a")),
                                text("Сделал.\nREMEMBER: Для тестов нужен Docker"));
                        l.ask("сделай");
                        has(b.last().toString(), "REMEMBER: one sentence");
                        hasNot(b.last().get("tools").toString(), "\"Remember\"");
                        JsonObject last =
                                l.events.stream()
                                        .filter(e -> e.get("type").getAsString().equals("remember"))
                                        .reduce((x, y) -> y)
                                        .orElseThrow();
                        same(last.getAsJsonArray("items").size(), 2);
                        has(last.toString(), "Для тестов нужен Docker");
                        has(last.toString(), "Суммы проверяй на ноль");
                        has(l.api.sent(1), "do not propose it again");
                        // work that was not accepted teaches nothing
                        l.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Исполнитель",
                                                "title",
                                                "Два",
                                                "task",
                                                "Сделай")),
                                text("Плохо\nVERDICT: RETURN"),
                                text("Не вышло"));
                        b.then(
                                calls("Write", args("file_path", "b.txt", "content", "b")),
                                text("Сделал.\nREMEMBER: Неправда"));
                        l.ask("ещё");
                        check(
                                !l.any("remember", e -> true),
                                "a proposal from work that was not accepted");

                        l.access("read");
                        l.api.then(text("ok"));
                        l.ask("план");
                        hasNot(l.api.last().get("tools").toString(), "\"Remember\"");
                    }
                });
    }
}
