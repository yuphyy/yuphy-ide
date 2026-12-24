// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.file;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.testing.Lab;

import java.nio.file.Files;
import java.nio.file.Path;

/** Search of files and comparison of texts. */
public final class FileTest {
    private FileTest() {}

    public static void run() {
        test(
                "file search for @",
                () -> {
                    try (Lab l = new Lab()) {
                        l.write("src/main/java/LinkedListTasks.java", "x");
                        l.write("docs/tasks/readme.md", "x");
                        FileIndex f = new FileIndex();
                        same(
                                f.find(l.base, "llt", 5).toString(),
                                "[src/main/java/LinkedListTasks.java]");
                        same(
                                f.find(l.base, "tasks", 5).toString(),
                                "[src/main/java/LinkedListTasks.java, docs/tasks/readme.md]");
                        same(
                                f.find(l.base, "cart", 5).toString(),
                                "[src/main/java/shop/Cart.java]"); // build/ is skipped
                        same(f.find(l.base, "", 1).toString(), "[README.md]");
                    }
                });

        test(
                "diff",
                () -> {
                    Diff.Result d =
                            Diff.of("a\nb\nc\nd\ne\nf\ng\nh\n", "a\nB\nc\nd\ne\nf\ng\nH\nI\n", 100);
                    same(d.added() + " " + d.removed(), "3 2");
                    same(d.text(), " a\n-b\n+B\n c\n d\n…\n f\n g\n-h\n+H\n+I");
                    same(Diff.of("x", "x", 10).text(), "");
                    same(Diff.of("", "a\nb\n", 10).added(), 2);
                });

        test(
                "diff keeps sparse blocks apart beyond the matrix limit",
                () -> {
                    String middle = "same\n".repeat(3000);
                    String before = "old\n" + middle + "last\n";
                    String after = "first\nextra\n" + middle + "new\n";
                    var rows = Diff.rows(before, after);
                    same(rows.size(), 3005);
                    same(rows.get(3), new Diff.Row(' ', 2, 3, "same"));
                    same(rows.get(3002), new Diff.Row(' ', 3001, 3002, "same"));
                    same(rows.get(3003), new Diff.Row('-', 3002, 0, "last"));
                    same(rows.getLast(), new Diff.Row('+', 0, 3003, "new"));
                    same(Diff.of(after, before, 20).added(), 2);
                    same(Diff.of("a\n".repeat(2500), "b\n".repeat(2500), 10).removed(), 2500);
                });

        test(
                "a folder is deleted with its read-only files",
                () -> {
                    try (Lab l = new Lab()) {
                        Path file = l.write("old/.git/objects/72a5", "x");
                        same(file.toFile().setReadOnly(), true);
                        Folders.delete(l.base.resolve("old"));
                        same(Files.exists(l.base.resolve("old")), false);
                    }
                });
    }
}
