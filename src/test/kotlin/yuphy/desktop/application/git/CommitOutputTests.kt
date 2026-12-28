// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).

package yuphy.desktop.application.git

import yuphy.desktop.testing.*
import yuphy.engine.commit.CommitCheck
import yuphy.engine.commit.FileChange

internal fun commitOutputTests() {
    test("local commit approval covers only reviewed files and cannot bypass a secret") {
        val b = Bench(yuphy.engine.testing.FakeProvider(0))
        try {
            val dir = b.dir
            val panel = b.ws.commits
            val file = dir.resolve("Main.java")
            sh(dir, "git", "init", "-q", "-b", "main")
            sh(dir, "git", "config", "user.email", "test@example.test")
            sh(dir, "git", "config", "user.name", "Tester")
            sh(dir, "git", "commit", "--allow-empty", "-qm", "base")
            fun change(value: String) {
                java.nio.file.Files.writeString(
                    file,
                    "class Main {\npublic static void main(String[] args) {\nSystem.out.println(\"$value\");\n}\n}",
                )
            }
            change("first")
            onUi { panel.refresh() }
            waitFor("main status") { panel.tree?.changes?.any { it.path == "Main.java" } == true }
            onUi {
                panel.tree!!
                    .changes
                    .filterNot { it.path == "Main.java" }
                    .forEach { panel.choose(it, false) }
                panel.message = "Local review"
                panel.commit()
            }
            waitFor("review") { panel.doing == null && panel.findings.isNotEmpty() }
            change("second")
            onUi { panel.commit(true) }
            waitFor("outdated") { panel.doing == null }
            same("base", sh(dir, "git", "log", "-1", "--format=%s").trim())
            yes(onUi { panel.problem != null && panel.findings.isNotEmpty() })
            change("AKIAABCDEFGHIJKLMNOP")
            onUi { panel.commit(true) }
            waitFor("detected") { panel.doing == null && panel.blocked }
            onUi { panel.commit(true) }
            waitFor("blocked") { panel.doing == null }
            same("base", sh(dir, "git", "log", "-1", "--format=%s").trim())
            change("final")
            onUi {
                panel.forgetFindings()
                panel.commit()
            }
            waitFor("new review") {
                panel.doing == null && !panel.blocked && panel.findings.isNotEmpty()
            }
            onUi { panel.commit(true) }
            waitFor("success") { panel.done != null }
            same("Main.java", sh(dir, "git", "show", "--name-only", "--format=").trim())
            yes(panel.done!!.contains(sh(dir, "git", "rev-parse", "HEAD").trim().take(8)))
        } finally {
            b.close()
        }
    }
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
