// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.git;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.testing.Lab;

import java.nio.file.Files;
import java.nio.file.Path;

/** What git knows about a line and about conflicts. */
public final class GitInfoTest {
    private GitInfoTest() {}

    public static void run() {
        test(
                "git: branch IDs work with a bracketed commit pattern",
                () -> {
                    GitStyle style =
                            new GitStyle(
                                    "[{task}]: {message}",
                                    "{type}/{task}",
                                    "\\[(TASK-\\d+)\\]",
                                    "",
                                    false,
                                    "");
                    same(style.taskIn("TASK-004"), "");
                    same(style.taskInBranch("feature/TASK-004-login"), "TASK-004");
                    same(style.taskInBranch("feature/PAY-004"), "");
                    same(style.taskInBranch("feature/NOTTASK-004"), "");
                    same(style.taskInBranch("feature/TASK-004abc"), "");
                    same(
                            style.subject(style.taskInBranch("feature/TASK-004"), "feat", "login"),
                            "[TASK-004]: login");
                    String branch = style.forCommand("branch", "develop", "TASK-004 login");
                    check(branch.contains("{type}/TASK-004"), branch);
                    String commit = style.forCommand("commit", "feature/TASK-004", "");
                    check(commit.contains("[TASK-004]: {message}"), commit);
                });
        test(
                "git: why the code is like this, conflicts of merge and rebase",
                () -> {
                    try (Lab l = new Lab()) {
                        l.ask("src/main/java/shop/Cart.java:7", "why");
                        check(l.shown().contains("не под git"), l.shown());
                        git(l, "init", "-q", "-b", "main");
                        l.ask("src/main/java/shop/Cart.java:7", "why");
                        check(l.shown().contains("В истории git нет"), l.shown());
                        git(l, "add", "-A");
                        git(l, "commit", "-q", "-m", "[SHOP-1] added cart");
                        Path cart = l.base.resolve("src/main/java/shop/Cart.java");
                        String text = Files.readString(cart);
                        Files.writeString(
                                cart,
                                text.replace("total -= price;", "total += Math.max(0, price);"));
                        git(l, "commit", "-q", "-am", "[SHOP-2] negative prices broke refunds");
                        Files.writeString(
                                cart,
                                Files.readString(cart).replace("int total = 0;", "int total;"));

                        CodeHistory g =
                                new CodeHistory(new GitInfo(l.host, l.base, l.cancel), l.base);
                        same(
                                g.place("`src/main/java/shop/Cart.java:7-9`, почему?").toString(),
                                "src/main/java/shop/Cart.java:7-9");
                        same(
                                g.place(
                                                "Прикреплённые файлы:"
                                                        + " `src/main/java/shop/Cart.java` (файл"
                                                        + " проекта, строки 4–7)\n\n"
                                                        + "Без уточнений.")
                                        .toString(),
                                "src/main/java/shop/Cart.java:4-7");
                        same(g.place("Почему README.md такой").toString(), "README.md");
                        check(
                                g.place("../../etc/passwd:1") == null && g.place("что тут") == null,
                                "no such place");

                        l.api.then(text("Потому что"));
                        l.ask("src/main/java/shop/Cart.java:4-7", "why");
                        String q = l.api.sent(1);
                        check(
                                q.contains("[SHOP-2] negative prices broke refunds")
                                        && q.contains("not committed yet: 1")
                                        && q.contains("+        total += Math.max(0, price);")
                                        && q.contains("[SHOP-1] added cart"),
                                q);
                        l.ask("непонятно что", "why");
                        check(l.shown().contains("/why src/App.java:10-20"), l.shown());
                        l.ask("", "conflicts");
                        check(l.shown().contains("Конфликтов слияния нет"), l.shown());
                        git(l, "checkout", "-q", "--", ".");

                        // a merge: both sides have changed the same line; one file is deleted here
                        // and changed there
                        git(l, "checkout", "-q", "-b", "feature/SHOP-3");
                        Files.writeString(
                                cart,
                                Files.readString(cart)
                                        .replace(
                                                "total += Math.max(0, price);",
                                                "total += Math.max(0, price) * count;"));
                        l.write("README.md", "# demo 2\n");
                        git(l, "commit", "-q", "-am", "[SHOP-3] count of goods");
                        git(l, "checkout", "-q", "main");
                        Files.writeString(
                                cart,
                                Files.readString(cart)
                                        .replace(
                                                "total += Math.max(0, price);",
                                                "total += Math.max(0, price - discount);"));
                        git(l, "rm", "-q", "README.md");
                        git(l, "commit", "-q", "-am", "[SHOP-4] discounts");
                        check(
                                gitCode(l, "merge", "feature/SHOP-3") != 0,
                                "a conflict was expected");
                        l.api.then(text("Готово"));
                        l.ask("", "conflicts");
                        q = l.api.sent(1);
                        check(
                                q.contains("A merge is going on")
                                        && q.contains("Files with conflicts: 2")
                                        && q.contains(
                                                "README.md — deleted by ours, changed by theirs")
                                        && q.contains("Cart.java — changed by both sides")
                                        && q.contains("ours: main ")
                                        && q.contains("[SHOP-4] discounts")
                                        && q.contains("[SHOP-3] count of goods")
                                        && q.contains(
                                                "+        total += Math.max(0, price - discount);")
                                        && q.contains(
                                                "+        total += Math.max(0, price) * count;"),
                                q);
                        git(l, "merge", "--abort");
                        git(l, "checkout", "-q", "feature/SHOP-3");
                        check(gitCode(l, "rebase", "main") != 0, "a conflict was expected");
                        q = new GitInfo(l.host, l.base, l.cancel).conflicts().text();
                        check(
                                q.contains("A rebase is going on, so the sides are swapped")
                                        && q.contains("theirs: ")
                                        && q.contains("[SHOP-3]"),
                                q);
                        same(
                                new GitInfo(l.host, l.base.resolve("src"), l.cancel)
                                        .conflicts()
                                        .text()
                                        .contains("Cart.java — changed by both sides"),
                                true);
                    }
                });
    }
}
