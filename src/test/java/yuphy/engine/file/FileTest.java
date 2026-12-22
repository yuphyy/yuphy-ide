package yuphy.engine.file;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.testing.Lab;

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
    }
}
