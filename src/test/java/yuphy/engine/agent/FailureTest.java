// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

/** The reason in the output of a program that has failed. */
public final class FailureTest {
    private FailureTest() {}

    public static void run() {
        test(
                "why a program has failed",
                () -> {
                    String trace =
                            "org.example.OrderException: Order 7\n"
                                    + "not found\n"
                                    + "\tat com.shop.Orders.find(Orders.java:42)\n"
                                    + "\tat org.springframework.aop.X.a(X.java:1)\n".repeat(20)
                                    + "\tat com.shop.Api.get(Api.java:9)\n"
                                    + "Caused by: java.lang.NullPointerException: null\n"
                                    + "\tat com.shop.Db.load(Db.java:5)\n"
                                    + "\t... 12 more\n";
                    String x =
                            Failure.find(
                                    "start\n"
                                            + "\u001B[31mold java.lang.RuntimeException:"
                                            + " first\u001B[0m\n"
                                            + "\tat a.B.c(B.java:1)\n"
                                            + "INFO ok\n".repeat(50)
                                            + "GET /orders/7\n"
                                            + trace
                                            + "INFO next\n"
                                            + "INFO ok\n".repeat(30),
                                    "",
                                    false);
                    check(
                            x.contains("OrderException: Order 7\nnot found")
                                    && x.contains("Api.java:9")
                                    && x.contains("Caused by: java.lang.NullPointerException")
                                    && x.contains("16 frames of libraries")
                                    && x.contains("GET /orders/7")
                                    && !x.contains("first"),
                            x);
                    String py =
                            Failure.find(
                                    "x\n"
                                            + "Traceback (most recent call last):\n"
                                            + "  File \"a.py\", line 3, in <module>\n"
                                            + "    main()\n"
                                            + "  File \"a.py\", line 1, in main\n"
                                            + "    1/0\n"
                                            + "ZeroDivisionError: division by zero\n",
                                    null,
                                    true);
                    check(py.contains("Traceback") && py.contains("division by zero"), py);
                    check(
                            Failure.find(
                                            "e: Main.kt:3:5 Unresolved reference 'foo'\n"
                                                    + "BUILD FAILED in 1s\n",
                                            "",
                                            true)
                                    .contains("Main.kt:3:5"),
                            "a build");
                    check(
                            Failure.find("Started App in 2 s\nlistening on 8080\n", "", false)
                                            == null
                                    && Failure.find("", "", true) == null,
                            "nothing has failed");
                    same(
                            Failure.find("one\ntwo\n", "", true)
                                    + Failure.find("java.lang.Error: x", "выделено", true),
                            "one\ntwoвыделено");
                    check(
                            Failure.question("OrdersTest.find", true, "a ``` b")
                                    .contains("~~~~text\na ``` b\n~~~~"),
                            "fence");
                    check(
                            !Failure.find(
                                            "java.lang.Error: x\n"
                                                    + "url=jdbc:postgresql://app:Sup3rPass@db/x\n"
                                                    + "\tat a.B.c(B.java:1)",
                                            "",
                                            true)
                                    .contains("Sup3rPass"),
                            "a password in the output");
                });
    }
}
