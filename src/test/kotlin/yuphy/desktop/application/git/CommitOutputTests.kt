// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).

package yuphy.desktop.application.git

import yuphy.desktop.testing.*
import yuphy.engine.commit.CommitCheck
import yuphy.engine.commit.FileChange

internal fun commitOutputTests() {
    test("Java CLI output is a review prompt, and stack traces remain debug findings") {
        val program =
            """
            class Main {
                public static void main(String[] args) {
                    System.out.println("Tasks");
                    System.err.println("Usage");
                    System.out.printf("%d", args.length);
                    System.out.print("Next");
                    e.printStackTrace();
                }
            }
            """
                .trimIndent()
        val findings = CommitCheck.find(listOf(FileChange("Main.java", null, null, program, false)))
        same(listOf(7), findings.filter { it.kind() == CommitCheck.Kind.DEBUG }.map { it.line() })
        same(listOf(3, 4, 5, 6), findings.filter { it.kind().name == "CONSOLE" }.map { it.line() })
    }
}
