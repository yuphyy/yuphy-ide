// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.file.GlobPattern;
import yuphy.engine.process.Shell;
import yuphy.engine.testing.Lab;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Tools for files, commands and web pages. */
public final class ToolsTest {
    private ToolsTest() {}

    public static void run() {
        test(
                "PL-17: direct commands in ASK and unwarranted writes are rejected",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.access("ask");
                        var tools = lab.tools();
                        check(
                                tools.run("PowerShell", json("command", "echo denied")).error(),
                                "direct command");
                        check(!tools.box().context().ranCommands(), "started");
                        lab.host.policy = yuphy.engine.api.CapabilityPolicy.TASK;
                        check(
                                tools.run("Write", json("file_path", "bad", "content", "x"))
                                        .error(),
                                "changed policy");
                        check(!Files.exists(lab.base.resolve("bad")), "stale write");
                    }
                });

        test(
                "paths outside the project",
                () -> {
                    try (Lab l = new Lab()) {
                        l.access("edit");
                        Files.writeString(l.dir.resolve("secret.txt"), "секрет");
                        Files.createSymbolicLink(l.base.resolve("link"), l.dir);
                        Lab.Tools t = l.tools();
                        for (String p :
                                List.of(
                                        "../secret.txt",
                                        l.dir.resolve("secret.txt").toString(),
                                        "link/secret.txt")) {
                            ToolResult r = t.run("Read", json("file_path", p));
                            check(
                                    r.error() && r.content().contains("outside the project"),
                                    p + ": " + r.content());
                            check(
                                    t.run("Write", json("file_path", p + "2", "content", "x"))
                                            .error(),
                                    "write " + p);
                        }
                        check(
                                t.run(
                                                "Write",
                                                json(
                                                        "file_path",
                                                        ".git/hooks/pre-commit",
                                                        "content",
                                                        "x"))
                                        .error(),
                                ".git");
                        check(
                                t.run("Write", json("file_path", "new/dir/a.txt", "content", "x"))
                                        .content()
                                        .startsWith("Created new/dir/a.txt"),
                                "create");
                        hasNot(t.run("Grep", json("pattern", "секрет")).content(), "secret.txt");
                        check(
                                t.run("Glob", json("pattern", "**/*", "path", "..")).error(),
                                "glob outside");
                    }
                });

        test(
                "edit keeps encoding and line ends",
                () -> {
                    try (Lab l = new Lab()) {
                        Lab.Tools t = l.tools();
                        Path f = l.base.resolve("win.txt");
                        Charset cp = Charset.forName("windows-1251");
                        Files.write(f, "Привет\r\nмир\r\nконец\r\n".getBytes(cp));
                        check(
                                !t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "win.txt",
                                                        "old_string",
                                                        "Привет\nмир",
                                                        "new_string",
                                                        "Пока\nвсем"))
                                        .error(),
                                "edit");
                        same(new String(Files.readAllBytes(f), cp), "Пока\r\nвсем\r\nконец\r\n");
                        Files.write(f, "\uFEFFодин\nдва".getBytes(StandardCharsets.UTF_8));
                        check(
                                !t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "win.txt",
                                                        "old_string",
                                                        "один",
                                                        "new_string",
                                                        "раз"))
                                        .error(),
                                "bom");
                        same(Files.readString(f), "\uFEFFраз\nдва");
                    }
                });

        test(
                "edit: ambiguous, missing, loose, indentation",
                () -> {
                    try (Lab l = new Lab()) {
                        Lab.Tools t = l.tools();
                        l.write("a.txt", "x = 1\n    y = 2  \n    z = 3\nx = 1\n");
                        has(
                                t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "a.txt",
                                                        "old_string",
                                                        "x = 1",
                                                        "new_string",
                                                        "x = 5"))
                                        .content(),
                                "occurs 2 times");
                        check(
                                !t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "a.txt",
                                                        "old_string",
                                                        "x = 1",
                                                        "new_string",
                                                        "x = 5",
                                                        "replace_all",
                                                        true))
                                        .error(),
                                "all");
                        check(
                                !t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "a.txt",
                                                        "old_string",
                                                        "    y = 2\n    z = 3",
                                                        "new_string",
                                                        "    y = 4\n    z = 5"))
                                        .error(),
                                "loose");
                        same(l.read("a.txt"), "x = 5\n    y = 4\n    z = 5\nx = 5\n");
                        has(
                                t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "a.txt",
                                                        "old_string",
                                                        "y = 4\nz = 5",
                                                        "new_string",
                                                        "q"))
                                        .content(),
                                "Lines 2–3 differ only in indentation");
                        has(
                                t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "a.txt",
                                                        "old_string",
                                                        "     2\ty = 4",
                                                        "new_string",
                                                        "q"))
                                        .content(),
                                "line numbers");
                        has(
                                t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "Cart.java",
                                                        "old_string",
                                                        "a",
                                                        "new_string",
                                                        "b"))
                                        .content(),
                                "Did you mean src/main/java/shop/Cart.java");
                        same(l.read("a.txt"), "x = 5\n    y = 4\n    z = 5\nx = 5\n");
                    }
                });

        test(
                "write replaces only files that were read",
                () -> {
                    try (Lab l = new Lab()) {
                        Lab.Tools t = l.tools();
                        has(
                                t.run("Write", json("file_path", "README.md", "content", "new"))
                                        .content(),
                                "Read it before");
                        t.run("Read", json("file_path", "README.md"));
                        l.write("README.md", "changed by the user");
                        has(
                                t.run("Write", json("file_path", "README.md", "content", "new"))
                                        .content(),
                                "has changed since");
                        t.run("Read", json("file_path", "README.md"));
                        check(
                                !t.run("Write", json("file_path", "README.md", "content", "new\n"))
                                        .error(),
                                "write");
                        check(
                                !t.run(
                                                "Write",
                                                json(
                                                        "file_path",
                                                        "README.md",
                                                        "content",
                                                        "again\n"))
                                        .error(),
                                "its own file");
                        same(l.read("README.md"), "again\n");
                    }
                });

        test(
                "read: parts, folders, binary files",
                () -> {
                    try (Lab l = new Lab()) {
                        Lab.Tools t = l.tools();
                        l.write("n.txt", "1\n2\n3\n4\n5\n");
                        ToolResult r =
                                t.run("Read", json("file_path", "n.txt", "offset", 2, "limit", 2));
                        same(
                                r.content(),
                                "     2\t2\n     3\t3\n(lines 2–3 of 5; continue with offset=4)\n");
                        same(r.note(), "2–3 из 5");
                        has(t.run("Read", json("file_path", "src")).content(), "main/");
                        Files.write(l.base.resolve("b.bin"), new byte[] {1, 0, 2});
                        check(t.run("Read", json("file_path", "b.bin")).error(), "binary");
                        check(
                                t.run("Read", json("file_path", "`n.txt`"))
                                        .content()
                                        .startsWith("     1\t1"),
                                "backticks");
                        has(t.run("Read", json()).content(), "file_path is required");
                    }
                });

        test(
                "glob and grep",
                () -> {
                    for (String[] c :
                            new String[][] {
                                {"**/*.java", "A.java", "1"},
                                {"**/*.java", "a/b/A.java", "1"},
                                {"*.java", "a/A.java", "1"},
                                {"src/*.java", "src/a/A.java", "0"},
                                {"src/**/*.{java,kt}", "src/a/A.kt", "1"},
                                {"src/**/*.{java,kt}", "src/A.py", "0"},
                                {"a[!b].txt", "ac.txt", "1"},
                                {"a[!b].txt", "ab.txt", "0"},
                                {"src/**", "src/x/y", "1"},
                                {"./src/?.c", "src/a.c", "1"},
                                {"a+b(1).txt", "a+b(1).txt", "1"}
                            }) {
                        check(
                                GlobPattern.compile(c[0]).matcher(c[1]).matches()
                                        == c[2].equals("1"),
                                String.join(" ", c));
                    }
                    try (Lab l = new Lab()) {
                        Lab.Tools t = l.tools();
                        String g = t.run("Glob", json("pattern", "**/Cart.java")).content();
                        same(g, "src/main/java/shop/Cart.java\n");
                        has(
                                t.run("Glob", json("pattern", l.base + "/build/**/*.java"))
                                        .content(),
                                "build/generated/Cart.java");
                        has(
                                t.run("Grep", json("pattern", "class", "path", "build")).content(),
                                "build/generated/Cart.java:1:");
                        same(
                                t.run(
                                                "Grep",
                                                json(
                                                        "pattern",
                                                        "CLASS",
                                                        "ignore_case",
                                                        true,
                                                        "output_mode",
                                                        "files"))
                                        .content(),
                                "src/main/java/shop/Cart.java\n");
                        same(
                                t.run(
                                                "Grep",
                                                json(
                                                        "pattern",
                                                        "total",
                                                        "output_mode",
                                                        "count",
                                                        "glob",
                                                        "*.java"))
                                        .content(),
                                "src/main/java/shop/Cart.java: 2\n");
                        has(
                                t.run("Grep", json("pattern", "add", "context", 1)).content(),
                                "Cart.java-5-\n"
                                    + "src/main/java/shop/Cart.java:6:    void add(int price) {\n"
                                    + "src/main/java/shop/Cart.java-7-");
                        has(
                                t.run("Grep", json("pattern", "(")).content(),
                                "Invalid regular expression");
                        same(t.run("Grep", json("pattern", "нетТакого")).note(), "ничего");
                    }
                });

        test(
                "commands: time limit, long output, colors, no input",
                () -> {
                    try (Lab l = new Lab()) {
                        Lab.Tools t = l.tools();
                        long s = System.currentTimeMillis();
                        ToolResult r =
                                t.run(
                                        "Bash",
                                        json("command", "echo start; sleep 20", "timeout", 1));
                        check(System.currentTimeMillis() - s < 5000 && r.error(), "timeout");
                        check(
                                r.timedOut() && r.exitCode() == null,
                                "a timeout is not an exit code");
                        has(r.content(), "start\n(stopped: the command did not finish in 1 s)");
                        r = t.run("Bash", json("command", "seq 1 200000"));
                        same(r.exitCode(), 0);
                        check(!r.timedOut(), "completed");
                        check(
                                r.content().length() < 31_000
                                        && r.content().startsWith("1\n2\n")
                                        && r.content().contains("200000\n(exit code 0)"),
                                "long output");
                        r =
                                t.run(
                                        "Bash",
                                        json(
                                                "command",
                                                "printf"
                                                    + " '\\033[31mred\\033[0m\\n10%%\\r50%%\\r100%%\\n';"
                                                    + " cat; pwd"));
                        has(r.content(), "red\n100%\n");
                        has(r.content(), "проект demo");
                        s = System.currentTimeMillis();
                        t.run("Bash", json("command", "sleep 15 &"));
                        check(System.currentTimeMillis() - s < 6000, "background process");
                        check(
                                Files.list(l.chat().resolve(".agent"))
                                        .noneMatch(f -> f.toString().endsWith(".sh")),
                                "scripts are removed");
                        same(
                                Shell.decode("строка\nтекст".getBytes(Charset.forName("UTF-8"))),
                                "строка\nтекст");
                    }
                });

        test(
                "web pages: text, local addresses are closed",
                () -> {
                    String text =
                            HtmlText.of(
                                    "<html><head><title>x</title><style>a{}</style></head><body><h1>Заг&amp;оловок</h1><p>Один<br>два&nbsp;&#8212;"
                                        + " три</p><ul><li>a</li><li>b</li></ul><pre"
                                        + " class=\"k\">int a;\n"
                                        + "  int b;</pre><script>evil()</script></body></html>");
                    has(text, "# Заг&оловок");
                    has(text, "Один\nдва — три");
                    has(text, "- a\n- b");
                    has(text, "int a;\n  int b;");
                    hasNot(text, "evil");
                    try (Lab l = new Lab()) {
                        l.instructions(true, "");
                        Lab.Tools t = l.tools();
                        for (String u :
                                List.of(
                                        "http://127.0.0.1:"
                                                + l.api.server.getAddress().getPort()
                                                + "/v1/models",
                                        "http://localhost/",
                                        "http://192.168.1.1/",
                                        "http://169.254.169.254/",
                                        "file:///etc/passwd")) {
                            check(t.run("WebFetch", json("url", u)).error(), u);
                        }
                    }
                });
    }
}
