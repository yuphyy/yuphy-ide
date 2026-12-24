// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.skill;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonArray;

import yuphy.engine.testing.Lab;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Skills: archives, installation, opening by themselves. */
public final class SkillsTest {
    private SkillsTest() {}

    public static void run() {
        Path staging = TMP.resolve("staging");
        test(
                "zip: one skill at the top, in a folder, a collection",
                () -> {
                    List<Skill> s =
                            Skills.unpack(
                                    zip(
                                            "top.zip",
                                            StandardCharsets.UTF_8,
                                            "SKILL.md",
                                            PDF_SKILL,
                                            "scripts/run.sh",
                                            "echo hi\n"),
                                    staging);
                    same(s.size() + s.get(0).name() + s.get(0).files(), "1pdf-tools2");
                    same(
                            s.get(0).description(),
                            "Extracts text from PDF_SKILL files. Use when the user mentions PDF.");
                    check(
                            Files.isExecutable(s.get(0).dir().resolve("scripts/run.sh")),
                            "script is executable");
                    s =
                            Skills.unpack(
                                    zip(
                                            "repo.zip",
                                            StandardCharsets.UTF_8,
                                            "skills-main/README.md",
                                            "x",
                                            "skills-main/skills/a/SKILL.md",
                                            "---\n"
                                                    + "name: a\n"
                                                    + "description: >-\n"
                                                    + "  Folded\n"
                                                    + "  text\n"
                                                    + "---\n"
                                                    + "A",
                                            "skills-main/skills/a/examples/SKILL.md",
                                            "not a separate skill",
                                            "skills-main/skills/b/skill.md",
                                            "# Без шапки\n\nПервый абзац.",
                                            "__MACOSX/skills/a/._SKILL.md",
                                            "junk"),
                                    staging);
                    same(
                            s.size()
                                    + ":"
                                    + s.get(0).name()
                                    + ":"
                                    + s.get(0).description()
                                    + ":"
                                    + s.get(0).files(),
                            "2:a:Folded text:2");
                    same(s.get(1).name() + ":" + s.get(1).description(), "b:Первый абзац.");
                    check(
                            Files.isRegularFile(s.get(1).dir().resolve("SKILL.md")),
                            "SKILL.md in any letter case");
                });

        test(
                "zip: Windows names, no skill, not a zip, path traversal",
                () -> {
                    List<Skill> s =
                            Skills.unpack(
                                    zip(
                                            "win.zip",
                                            Charset.forName("IBM866"),
                                            "Мой навык/SKILL.md",
                                            "---\r\n"
                                                    + "description: \"Делает: \\\"всё\\\"\"\r\n"
                                                    + "---\r\n"
                                                    + "текст",
                                            "Мой навык/справка.txt",
                                            "x"),
                                    staging);
                    same(
                            s.get(0).name() + "|" + s.get(0).description(),
                            "мой-навык|Делает: \"всё\"");
                    check(
                            Files.exists(s.get(0).dir().resolve("справка.txt")),
                            "Cyrillic file name");
                    for (Path z :
                            List.of(
                                    zip("none.zip", StandardCharsets.UTF_8, "a.txt", "x"),
                                    Files.writeString(TMP.resolve("fake.zip"), "not a zip"),
                                    zip(
                                            "evil.zip",
                                            StandardCharsets.UTF_8,
                                            "SKILL.md",
                                            PDF_SKILL,
                                            "../../evil.txt",
                                            "x"),
                                    zip(
                                            "evil2.zip",
                                            StandardCharsets.UTF_8,
                                            "SKILL.md",
                                            PDF_SKILL,
                                            "a/../../../evil.txt",
                                            "x"))) {
                        try {
                            Skills.unpack(z, staging);
                            throw new AssertionError("accepted " + z);
                        } catch (IOException expected) {
                        }
                    }
                    try (var w = Files.walk(TMP)) {
                        check(
                                w.noneMatch(p -> p.getFileName().toString().startsWith("evil.txt")),
                                "escaped");
                    }
                });

        test(
                "frontmatter",
                () -> {
                    var m =
                            Skills.frontmatter(
                                    "---\n"
                                            + "name: 'it''s'  \n"
                                            + "description: first line\n"
                                            + "  second line # comment\n"
                                            + "allowed-tools: Bash(git:*) Read\n"
                                            + "empty:\n"
                                            + "list:\n"
                                            + "  - a\n"
                                            + "  - b\n"
                                            + "---\n"
                                            + "body");
                    same(
                            m.get("name")
                                    + "|"
                                    + m.get("description")
                                    + "|"
                                    + m.get("allowed-tools"),
                            "it's|first line second line|Bash(git:*) Read");
                    same(Skills.body("---\na: b\n---\nbody\n---\nmore"), "body\n---\nmore");
                    same(Skills.body("no header"), "no header");
                    same(Skills.frontmatter("---\nd: |\n  one\n  two\n---\n").get("d"), "one\ntwo");
                });

        test(
                "install, replace, disable, remove, use",
                () -> {
                    try (Lab l = new Lab()) {
                        Path root = l.host.skillsDir();
                        Skills.install(
                                Skills.unpack(
                                                zip(
                                                        "v1.zip",
                                                        StandardCharsets.UTF_8,
                                                        "SKILL.md",
                                                        PDF_SKILL,
                                                        "old.txt",
                                                        "1"),
                                                staging)
                                        .get(0),
                                root);
                        Skills.install(
                                Skills.unpack(
                                                zip(
                                                        "v2.zip",
                                                        StandardCharsets.UTF_8,
                                                        "p/SKILL.md",
                                                        PDF_SKILL,
                                                        "p/references/guide.md",
                                                        "Guide",
                                                        "p/scripts/run.sh",
                                                        "#!/bin/sh\necho from skill\n"),
                                                staging)
                                        .get(0),
                                root);
                        same(Skills.list(root).size(), 1);
                        check(!Files.exists(root.resolve("pdf-tools/old.txt")), "old files stay");
                        l.access("ask");
                        l.api.then(
                                calls("Skill", args("name", "PDF-Tools", "arguments", "отчёт")),
                                calls(
                                        "Read",
                                        args(
                                                "file_path",
                                                root.resolve("pdf-tools/references/guide.md"))),
                                calls(
                                        "Bash",
                                        args(
                                                "command",
                                                "'"
                                                        + root.resolve("pdf-tools/scripts/run.sh")
                                                        + "'")),
                                text("ok"));
                        l.ask("q");
                        has(
                                l.api.requests.get(0).getAsJsonArray("messages").get(0).toString(),
                                "- pdf-tools: Extracts text from PDF_SKILL files.");
                        JsonArray m = l.api.last().getAsJsonArray("messages");
                        String opened = m.get(3).getAsJsonObject().get("content").getAsString();
                        has(opened, "Run " + root.resolve("pdf-tools") + "/scripts/run.sh");
                        has(opened, "Request: отчёт");
                        has(opened, "Files: references/guide.md, scripts/run.sh");
                        has(m.get(5).getAsJsonObject().get("content").getAsString(), "Guide");
                        has(m.get(7).getAsJsonObject().get("content").getAsString(), "from skill");
                        check(
                                l.tools()
                                        .run(
                                                "Write",
                                                json(
                                                        "file_path",
                                                        root.resolve("pdf-tools/SKILL.md")
                                                                .toString(),
                                                        "content",
                                                        "x"))
                                        .error(),
                                "skills are read-only");
                        l.api.then(text("ok"));
                        l.ask("Сделай отчёт", "pdf-tools"); // the user typed /pdf-tools
                        has(l.api.sent(1), "<skill name=\"pdf-tools\">");
                        has(l.api.sent(1), "Сделай отчёт");
                        l.step("Навык", "ok");
                        same(Skills.enabled(root, Set.of("pdf-tools")).size(), 0);
                        Skills.remove(root, "pdf-tools");
                        same(Skills.list(root).size(), 0);
                        Skills.remove(root, "../data");
                        check(Files.isDirectory(l.host.data), "removed a folder outside");
                    }
                });

        test(
                "skill of a language opens by itself",
                () -> {
                    String java =
                            "---\n"
                                + "name: java-spring-senior\n"
                                + "description: Senior JVM backend expertise: Java 17-28, Kotlin"
                                + " 2.x, Spring Boot 4, Hibernate 7, PostgreSQL, Kafka. SQL and"
                                + " slow queries too.\n"
                                + "---\n"
                                + "JAVA RULES\n";
                    String sql =
                            "---\n"
                                    + "name: sql-style\n"
                                    + "description: Style of SQL queries and migrations.\n"
                                    + "---\n"
                                    + "SQL RULES\n";
                    String any =
                            "---\n"
                                + "name: code-review\n"
                                + "description: Checks changes in Java, Python and Go projects.\n"
                                + "---\n"
                                + "REVIEW RULES\n";
                    String own =
                            "---\n"
                                    + "name: web-forms\n"
                                    + "description: Forms of our site.\n"
                                    + "paths:\n"
                                    + "  - \"**/*.vue\"\n"
                                    + "  - web/**\n"
                                    + "---\n"
                                    + "FORM RULES\n";
                    try (Lab l = new Lab()) {
                        for (String x : List.of(java, sql, any, own)) {
                            installSkill(l, x);
                        }
                        AutoSkills a = new AutoSkills(Skills.list(l.host.skillsDir()));
                        for (String f :
                                List.of(
                                        "src/main/java/a/Cart.java",
                                        "C:\\p\\Cart.kt",
                                        "build.gradle.kts",
                                        "pom.xml",
                                        "src/main/resources/application-dev.yml"))
                            same(a.forFile(f).skill().name(), "java-spring-senior");
                        same(
                                a.forFile("db/V1.sql").skill().name()
                                        + a.forFile("web/a/b.js").skill().name()
                                        + a.forFile("src/x/Form.vue").skill().name(),
                                "sql-styleweb-formsweb-forms");
                        check(
                                a.forFile("main.py") == null
                                        && a.forFile("docs/readme.md") == null
                                        && a.forFile("ci.yml") == null,
                                "no skill for these");
                        same(
                                a.forText(
                                                "Прикреплённые файлы: src/LinkedListTasks.java\n\n"
                                                        + "сделай code review")
                                        .get(0)
                                        .skill()
                                        .name(),
                                "java-spring-senior");
                        same(
                                a.forText("Почему бин в Spring создаётся дважды?")
                                        .get(0)
                                        .skill()
                                        .name(),
                                "java-spring-senior");
                        same(
                                a.forText("Что тут не так?\n```kotlin\nval x = 1\n```")
                                        .get(0)
                                        .skill()
                                        .name(),
                                "java-spring-senior");
                        check(
                                a.forText("Привет! Как дела? Объясни javascript-ошибку").isEmpty(),
                                "nothing to open");

                        // by the question: once in a chat
                        l.api.then(text("ок"), text("ок"));
                        l.ask("Проверь Cart.java");
                        check(
                                l.api.sent(1).contains("JAVA RULES")
                                        && l.api.sent(1).endsWith("Проверь Cart.java"),
                                l.api.sent(1));
                        check(
                                l.any(
                                        "step",
                                        e ->
                                                e.has("note")
                                                        && e.get("note")
                                                                .getAsString()
                                                                .contains("Java, Kotlin")),
                                "shown in the chat");
                        l.ask("А теперь App.java");
                        check(
                                !l.api.sent(1).contains("JAVA RULES")
                                        && l.api.sent(3).contains("JAVA RULES"),
                                "opened twice");
                    }
                    try (Lab l = new Lab()) { // by the file the agent reads
                        installSkill(l, java);
                        l.api.then(
                                calls("Read", args("file_path", "README.md")),
                                calls("Read", args("file_path", "src/main/java/shop/Cart.java")),
                                calls("Read", args("file_path", "src/main/java/shop/Cart.java")),
                                text("ок"));
                        l.ask("Почему сумма неверна?");
                        check(
                                !l.api.sent(7).contains("JAVA RULES")
                                        && !l.api.sent(5).contains("JAVA RULES"),
                                "too early");
                        check(
                                l.api.sent(3).contains("class Cart")
                                        && l.api.sent(3).contains("JAVA RULES")
                                        && !l.api.sent(1).contains("JAVA RULES"),
                                l.api.sent(3));
                    }
                    try (Lab l = new Lab()) { // a question without an answer leaves no trace
                        installSkill(l, java);
                        l.api.then((ex, r) -> status(ex, 401, "{}"), text("ок"));
                        l.fails("Проверь Cart.java");
                        l.ask("Проверь Cart.java");
                        check(
                                l.api.sent(1).contains("JAVA RULES"),
                                "the skill is lost after an error");
                    }
                    try (Lab l = new Lab()) { // turned off
                        installSkill(l, java);
                        l.skills(Set.of(), false);
                        l.api.then(
                                calls("Read", args("file_path", "src/main/java/shop/Cart.java")),
                                calls(
                                        "Edit",
                                        args(
                                                "file_path",
                                                "src/main/java/shop/Cart.java",
                                                "old_string",
                                                "-=",
                                                "new_string",
                                                "+=")),
                                text("ок"));
                        l.ask("Проверь Cart.java");
                        check(!l.api.requests.toString().contains("JAVA RULES"), "off");
                    }
                });
    }
}
