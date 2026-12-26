// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.testing;

/** Runs tests without a framework, so that they need nothing but the JDK. */
public final class TestRun {
    /** A piece of a test. */
    public interface Body {
        void run() throws Exception;
    }

    private static int passed;
    private static int failed;

    private TestRun() {}

    public static void test(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok    " + name);
        } catch (Throwable e) {
            failed++;
            System.out.println("FAIL  " + name);
            if ("true".equals(System.getenv("GITHUB_ACTIONS"))) {
                // Identify a failing check without copying its arguments into the job summary.
                System.out.println("::error::" + name + " (" + e.getClass().getSimpleName() + ")");
            }
            e.printStackTrace(System.out);
        }
    }

    /** Prints the outcome and ends the program. */
    public static void finish() {
        System.out.println("\n" + passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }
}
