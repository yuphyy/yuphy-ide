// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.commit;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.common.Secrecy;
import yuphy.engine.file.Diff;
import yuphy.engine.git.GitStyle;
import yuphy.engine.testing.Lab;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Messages of commits, names of branches, the check before a commit. */
public final class CommitTest {
    private CommitTest() {}

    public static void run() {
        test(
                "commit: bb gets the selected diff without local git history",
                () -> {
                    try (Lab l = new Lab()) {
                        git(l, "init", "-q", "-b", "main");
                        git(l, "commit", "--allow-empty", "-qm", "private-history-marker");
                        String result =
                                CommitWriter.write(
                                        l.host,
                                        prompt -> {
                                            check(
                                                    prompt.contains("+new price")
                                                            && !prompt.contains(
                                                                    "private-history-marker"),
                                                    prompt);
                                            return "update price";
                                        },
                                        GitStyle.DEFAULT,
                                        l.base,
                                        "main",
                                        "",
                                        List.of(
                                                new FileChange(
                                                        "Cart.java",
                                                        null,
                                                        "old price",
                                                        "new price",
                                                        false)));
                        same(result, "update price");
                    }
                });
        test(
                "commits and branches: templates",
                () -> {
                    GitStyle g =
                            new GitStyle(
                                    "[{task}] {message}",
                                    "feature/{task}",
                                    GitStyle.TASK,
                                    "en",
                                    false,
                                    "");
                    same(
                            g.taskIn("feature/TASK-123")
                                    + g.taskIn("feature/no-number")
                                    + g.taskIn("bugfix/AB2-7-fix-login"),
                            "TASK-123AB2-7");
                    same(
                            new GitStyle("", "", "#(\\d+)", "", false, "").taskIn("fix #42 now"),
                            "42");
                    same(
                            g.subject(
                                    "TASK-123",
                                    "feat",
                                    "configured state machine and implemented search steps in"
                                            + " SEARCH entity"),
                            "[TASK-123] configured state machine and implemented search steps in"
                                    + " SEARCH entity");
                    same(g.subject("", "feat", "a $1 {task}"), "a $1 {task}");
                    for (String[] t :
                            new String[][] {
                                {"{type}({task}): {message}", "fix(T-1): m", "fix: m"},
                                {"{task}: {message}", "T-1: m", "m"},
                                {"{type}: {message} [{task}]", "fix: m [T-1]", "fix: m"},
                                {"{task} | {type} | {message}", "T-1 | fix | m", "fix | m"},
                                {"[{task}]: {message}", "[T-1]: m", "m"}
                            }) {
                        GitStyle x = new GitStyle(t[0], "", GitStyle.TASK, "", false, "");
                        check(x.problem() == null, x.problem());
                        same(
                                x.subject("T-1", "fix", "m") + "|" + x.subject("", "fix", "m"),
                                t[1] + "|" + t[2]);
                    }
                    check(g.problem() == null && GitStyle.DEFAULT.problem() == null, "good rules");
                    for (GitStyle bad :
                            List.of(
                                    new GitStyle("[{task}]", "", GitStyle.TASK, "", false, ""),
                                    new GitStyle(
                                            "{ticket} {message}", "", GitStyle.TASK, "", false, ""),
                                    new GitStyle(
                                            "", "a/{task}; rm -rf x", GitStyle.TASK, "", false, ""),
                                    new GitStyle("", "$(x)/{task}", GitStyle.TASK, "", false, ""),
                                    new GitStyle("", "", "[", "", false, ""),
                                    new GitStyle("", "", ".*", "", false, "")))
                        check(bad.problem() != null, bad);

                    // the answer of the model
                    same(
                            CommitWriter.message(
                                    g,
                                    "TASK-1",
                                    "```json\n"
                                            + "{\"type\":\"feat\",\"message\":\"[TASK-1] added"
                                            + " search.\",\"body\":\"x\"}\n"
                                            + "```"),
                            "[TASK-1] added search");
                    same(
                            CommitWriter.message(g, "TASK-1", "feat(search): added search\n\nmore"),
                            "[TASK-1] added search");
                    GitStyle c =
                            new GitStyle(
                                    "{type}({task}): {message}", "", GitStyle.TASK, "", true, "");
                    same(
                            CommitWriter.message(
                                    c,
                                    "T-1",
                                    "{\"type\":\"Fix\",\"message\":\"m\",\"body\":\"- a\\n- b\"}"),
                            "fix(T-1): m\n\n- a\n- b");
                    same(
                            CommitWriter.message(c, "T-1", "{\"type\":\"zzz\",\"message\":\"m\"}")
                                    + CommitWriter.message(c, "T-1", "")
                                    + CommitWriter.message(c, "T-1", "{broken"),
                            "chore(T-1): m");
                    check(
                            Secrecy.isSecretFile(".env")
                                    && Secrecy.isSecretFile("a/.env.local")
                                    && Secrecy.isSecretFile("certs\\a.pem")
                                    && !Secrecy.isSecretFile(".env.example")
                                    && !Secrecy.isSecretFile("src/Environment.java")
                                    && !Secrecy.isSecretFile("key.java"),
                            "secrets");
                });

        test(
                "commits and branches: branch, file of the project, request",
                () -> {
                    try (Lab l = new Lab()) {
                        Path git = Files.createDirectories(l.base.resolve(".git"));
                        same(GitStyle.currentBranch(l.base), "");
                        Files.writeString(
                                git.resolve("HEAD"), "ref: refs/heads/feature/TASK-123\n");
                        same(
                                GitStyle.currentBranch(l.base.resolve("src/main")),
                                "feature/TASK-123");
                        Path tree = Files.createDirectories(l.dir.resolve("tree")),
                                real = Files.createDirectories(git.resolve("worktrees/tree"));
                        Files.writeString(tree.resolve(".git"), "gitdir: " + real + "\n");
                        Files.writeString(real.resolve("HEAD"), "ref: refs/heads/fix/AB-9\n");
                        same(GitStyle.currentBranch(tree), "fix/AB-9");
                        Files.writeString(real.resolve("HEAD"), "0123456789\n");
                        same(GitStyle.currentBranch(tree), "");

                        l.host.git =
                                new GitStyle(
                                        "[{task}] {message}",
                                        "feature/{task}",
                                        GitStyle.TASK,
                                        "en",
                                        false,
                                        "past tense");
                        same(GitStyle.of(l.host.git, l.base), l.host.git);
                        l.write(GitStyle.FILE, "{\"commitTemplate\": \"{task}: {message}\"}");
                        same(
                                GitStyle.of(l.host.git, l.base),
                                new GitStyle(
                                        "{task}: {message}",
                                        "feature/{task}",
                                        GitStyle.TASK,
                                        "en",
                                        false,
                                        "past tense"));
                        l.write(GitStyle.FILE, l.host.git.toJson());
                        same(GitStyle.of(GitStyle.DEFAULT, l.base), l.host.git);

                        l.api.then(
                                text(
                                        "{\"type\":\"fix\",\"message\":\"fixed"
                                                + " total\",\"body\":\"\"}"));
                        String m =
                                CommitWriter.write(
                                        l.host,
                                        l.host.connection(null),
                                        l.host.git,
                                        l.base,
                                        "feature/TASK-123",
                                        "TASK-123",
                                        List.of(
                                                new FileChange(
                                                        "src/Cart.java",
                                                        null,
                                                        "a\nold\n",
                                                        "a\nnew\n",
                                                        false),
                                                new FileChange(
                                                        ".env",
                                                        null,
                                                        null,
                                                        "PASSWORD=qwerty",
                                                        false),
                                                new FileChange(
                                                        "Gone.java",
                                                        null,
                                                        "class Gone {}",
                                                        null,
                                                        false),
                                                new FileChange("logo.png", null, null, null, true)),
                                        l.cancel);
                        same(m, "[TASK-123] fixed total");
                        String q = l.api.sent(1);
                        check(
                                q.contains("-old")
                                        && q.contains("+new")
                                        && q.contains(".env (new file)")
                                        && !q.contains("qwerty")
                                        && q.contains("Gone.java (deleted)")
                                        && !q.contains("class Gone"),
                                q);
                        check(
                                l.api.sent(2).contains("past tense")
                                        && l.api.sent(2).contains("in English")
                                        && !l.api.last().has("tools"),
                                l.api.sent(2));

                        // a huge change fits into the room, and every file is mentioned
                        List<FileChange> many = new ArrayList<>();
                        for (int i = 0; i < 100; i++)
                            many.add(
                                    new FileChange(
                                            "f" + i + ".txt",
                                            null,
                                            null,
                                            "line of text\n".repeat(2000),
                                            false));
                        String big =
                                CommitWriter.request(l.host, l.host.git, l.base, "", many, 60_000);
                        check(big.length() < 110_000 && big.contains("## f99.txt"), big.length());

                        // commands of the chat
                        l.api.then(text("ок"));
                        l.ask("", "commit");
                        check(
                                l.api.sent(1).contains("[TASK-123] {message}")
                                        && l.api.sent(1).contains("without a description"),
                                l.api.sent(1));
                        l.api.then(text("ок"));
                        l.ask("TASK-77 поиск", "branch");
                        check(
                                l.api.sent(1).contains("exactly: feature/TASK-77 ")
                                        && l.api.sent(1).contains("TASK-77 поиск"),
                                l.api.sent(1));
                        l.api.then(text("ок"));
                        l.ask("поиск", "branch");
                        check(l.api.sent(1).contains("has not given the number"), l.api.sent(1));
                        Files.writeString(git.resolve("HEAD"), "ref: refs/heads/main\n");
                        l.api.then(text("ок"));
                        l.ask("", "pr");
                        check(
                                l.api.sent(1).contains("title must follow")
                                        && l.api.sent(1).contains("no number of a task"),
                                l.api.sent(1));
                        l.write(GitStyle.FILE, "{oops");
                        l.api.then(text("ок"));
                        l.ask("", "commit");
                        check(
                                l.any(
                                                "notice",
                                                e ->
                                                        e.get("text")
                                                                .getAsString()
                                                                .contains(GitStyle.FILE))
                                        && l.api.sent(1).contains("{message}"),
                                "a broken file");
                    }
                });

        test(
                "commit check: secrets, conflicts, debugging, TODO",
                () -> {
                    same(
                            Diff.added("a\nb\nc\nd\n", "a\nx\nc\nd\ny\n").toString(),
                            "[Line[number=2, text=x], Line[number=5, text=y]]");
                    same(
                            Diff.numbered(
                                    "1\n2\n3\n4\n5\n6\n7\n8\n9\n",
                                    "1\n2\n3\n4!\n5\n6\n7\n8\n9\n10\n"),
                            "    2  2\n"
                                    + "    3  3\n"
                                    + "      -4\n"
                                    + "    4 +4!\n"
                                    + "    5  5\n"
                                    + "    6  6\n"
                                    + "…\n"
                                    + "    8  8\n"
                                    + "    9  9\n"
                                    + "   10 +10");
                    String key = "ghp_" + "a1B2".repeat(10);
                    var f =
                            CommitCheck.find(
                                    List.of(
                                            new FileChange(
                                                    "src/A.java",
                                                    null,
                                                    "class A {\n    // TODO old\n}\n",
                                                    "class A {\n"
                                                        + "    // TODO old\n"
                                                        + "    String password = \"Qw3rty!2026\";\n"
                                                        + "    String t = \""
                                                            + key
                                                            + "\";\n"
                                                            + "    System.out.println(1);\n"
                                                            + "    // TODO new\n"
                                                            + "<<<<<<< HEAD\n"
                                                            + "    String token = getToken();\n"
                                                            + "    String apiKey ="
                                                            + " \"${API_KEY}\";\n"
                                                            + "    String tokenName ="
                                                            + " \"access_token\";\n"
                                                            + "}\n",
                                                    false),
                                            new FileChange(
                                                    "src/test/ATest.java",
                                                    null,
                                                    null,
                                                    "System.out.println(1);\n"
                                                        + "String password = \"Qw3rty!2026\";\n",
                                                    false),
                                            new FileChange(
                                                    "app.properties",
                                                    null,
                                                    null,
                                                    "db.password=s3cr3tValue9\n"
                                                            + "server.port=8080\n"
                                                            + "token.ttl=com.a.B1\n",
                                                    false),
                                            new FileChange(".env", null, null, "", false),
                                            new FileChange(
                                                    "a.ts", null, null, "console.log(x)\n", false),
                                            new FileChange(
                                                    "Gone.java", null, "// TODO x", null, false)));
                    same(
                            f.stream()
                                    .map(x -> x.kind() + " " + x.path() + ":" + x.line())
                                    .toList()
                                    .toString(),
                            "[SECRET src/A.java:3, SECRET src/A.java:4, SECRET app.properties:1,"
                                + " SECRET_FILE .env:0, CONFLICT src/A.java:7, DEBUG src/A.java:5,"
                                + " DEBUG a.ts:1, TODO src/A.java:6]");
                    String d = CommitCheck.describe(f, 5);
                    check(!d.contains("Qw3rty") && !d.contains(key) && d.endsWith("…и ещё 3"), d);
                    check(
                            CommitCheck.find(
                                            List.of(
                                                    new FileChange(
                                                            "README.md",
                                                            null,
                                                            null,
                                                            "url: https://user:pass@host\n"
                                                                + "password: \"your_password_1\"\n"
                                                                + "=======\n"
                                                                + "key: value\n"
                                                                + "the token is important\n",
                                                            false)))
                                    .isEmpty(),
                            "false alarms");
                    String h =
                            Secrecy.mask(
                                    "+a\n+String t = \""
                                            + key
                                            + "\";\n"
                                            + "+-----BEGIN RSA PRIVATE KEY-----\n"
                                            + "+MIIabc\n"
                                            + "+-----END RSA PRIVATE KEY-----\n"
                                            + "+b");
                    check(
                            !h.contains(key)
                                    && !h.contains("MIIabc")
                                    && h.startsWith("+a\n")
                                    && h.endsWith("\n+b"),
                            h);
                    String r =
                            CommitCheck.diff(
                                    List.of(
                                            new FileChange(
                                                    "src/A.java",
                                                    null,
                                                    "a\n",
                                                    "a\npassword = \"Qw3rty!2026\"\nb\n",
                                                    false),
                                            new FileChange("logo.png", null, null, null, true)));
                    check(
                            r.contains("## src/A.java (changed)")
                                    && r.contains("    3 +b")
                                    && !r.contains("Qw3rty")
                                    && r.contains("## logo.png"),
                            r);
                });
    }
}
