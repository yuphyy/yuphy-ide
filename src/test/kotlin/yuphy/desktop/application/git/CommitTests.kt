// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import yuphy.desktop.common.text
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.sh
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.git.GitStyle
import yuphy.engine.testing.FakeProvider

internal fun commitTests(b: Bench) {
    val ws = b.ws
    val p = b.provider

    test("git status") {
        val z =
            " M a.txt\u0000R  new name.txt\u0000old.txt\u0000?? дир/б.txt\u0000 D gone\u0000UU both\u0000"
        val c = WorkingTreeReader.parse(z).associateBy { it.path }
        same(5, c.size)
        same("old.txt", c["new name.txt"]!!.old)
        yes(c["дир/б.txt"]!!.isNew && c["gone"]!!.isDeleted && c["both"]!!.isConflict)
        same("!", c["both"]!!.mark)
    }

    test("commit: the rules go into the project and win over the settings of the user") {
        val rules = GitStyle("{type}({task}): {message}", "", GitStyle.TASK, "", false, "")
        same(null, onUi { ws.commits.share(rules) })
        val file = b.dir.resolve(GitStyle.FILE)
        same("{type}({task}): {message}", GitStyle.of(GitStyle.DEFAULT, b.dir).commit())
        Files.delete(file)
    }

    test("commit: the list, the message by the template, the check, the commit of chosen files") {
        b.settings.update { it.copy(gitProjects = it.gitProjects + ws.project.key()) }
        val d = b.dir
        sh(d, "git", "init", "-q", "-b", "feature/SHOP-7")
        sh(d, "git", "config", "user.email", "a@b.c")
        sh(d, "git", "config", "user.name", "Test")
        sh(d, "git", "add", "Cart.java")
        sh(d, "git", "commit", "-q", "-m", "start")
        Files.writeString(
            d.resolve("Cart.java"),
            "class Cart {\n    int total;\n    void add(int p) { total += p; }\n}\n",
        )
        Files.writeString(d.resolve("Ключ.java"), "String k = \"AKIAABCDEFGHIJKLMNOP\";\n")
        Files.writeString(d.resolve("other.txt"), "x\n")
        onUi { ws.commits.refresh() }
        waitFor("changes") { ws.commits.tree?.changes?.size == 3 }
        same("feature/SHOP-7", onUi { ws.commits.tree!!.branch })
        onUi { ws.compare(ws.commits.tree!!.changes.first { it.path == "Cart.java" }) }
        waitFor("comparison") {
            ws.editor.current?.let { ws.editor.content(it) }?.rows?.count { it.kind() != ' ' } == 2
        }
        onUi {
            ws.commits.choose(ws.commits.tree!!.changes.first { it.path == "other.txt" }, false)
        }
        b.settings.update { it.copy(commitTemplate = "[{task}] {message}") }
        p.then(
            FakeProvider.text(
                """{"type":"fix","message":"add prices to the cart total","body":""}"""
            )
        )
        onUi { ws.commits.writeMessage() }
        waitFor("the message") { ws.commits.message.isNotEmpty() || ws.commits.problem != null }
        same("[SHOP-7] add prices to the cart total", onUi { ws.commits.message })
        yes(!p.last().toString().contains("AKIAABCDEFGHIJKLMNOP"), "a secret was sent to the model")
        onUi { ws.commits.commit() }
        waitFor("the check") { ws.commits.findings.isNotEmpty() }
        same("Ключ.java", onUi { ws.commits.findings[0].path() })
        same("start", sh(d, "git", "log", "-1", "--format=%s").trim())
        onUi {
            ws.commits.choose(ws.commits.tree!!.changes.first { it.path == "Ключ.java" }, false)
            ws.commits.commit()
        }
        waitFor("the commit") { ws.commits.done != null || ws.commits.problem != null }
        same(null, onUi { ws.commits.problem })
        same(
            "[SHOP-7] add prices to the cart total",
            sh(d, "git", "log", "-1", "--format=%s").trim(),
        )
        same("Cart.java", sh(d, "git", "show", "--name-only", "--format=").trim())
        waitFor("the new list") { ws.commits.tree!!.changes.size == 2 }
        same("", onUi { ws.commits.message })
    }

    test("commit: the number of the task is asked once, git explains its refusal") {
        val d = b.dir
        sh(d, "git", "switch", "-q", "-c", "plain")
        onUi { ws.commits.refresh() }
        waitFor("branch") { ws.commits.tree?.branch == "plain" }
        onUi { ws.commits.writeMessage() }
        yes(onUi { ws.commits.asksTaskNumber })
        p.then(FakeProvider.text("""{"type":"fix","message":"other","body":""}"""))
        onUi {
            ws.commits.taskNumber = "SHOP-9"
            ws.commits.choose(ws.commits.tree!!.changes.first { it.path == "other.txt" }, true)
            ws.commits.writeMessage()
        }
        waitFor("the message") { ws.commits.message.isNotEmpty() || ws.commits.problem != null }
        same("[SHOP-9] other", onUi { ws.commits.message })
        Files.writeString(
            d.resolve(".git/hooks/pre-commit"),
            "#!/bin/sh\necho 'tests are red'\nexit 1\n",
        )
        d.resolve(".git/hooks/pre-commit").toFile().setExecutable(true)
        waitFor("free") { ws.commits.doing == null }
        onUi { ws.commits.commit() }
        waitFor("refusal") { ws.commits.problem != null }
        yes(onUi { ws.commits.problem!! }.contains("tests are red"))
        same("[SHOP-9] other", onUi { ws.commits.message })
        Files.delete(d.resolve(".git/hooks/pre-commit"))
    }
}
