// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonPrimitive
import java.nio.file.Files
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.FakeBb
import yuphy.desktop.testing.bbRecord
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.runOnUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.sh
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.AgentEngine

internal fun bbTaskTests() {
    for (old in listOf(false, true)) test(
        "bb: a task, its result in a branch, going on" + if (old) " (an old bb)" else ""
    ) {
        val bb = FakeBb()
        val far = bb.root
        sh(far, "git", "init", "-q", "--bare", "-b", "main", "shop.git")
        val remote = far.resolve("shop.git").toUri().toASCIIString()
        sh(far, "git", "clone", "-q", remote, "shop")
        for ((k, v) in listOf("user.name" to "S", "user.email" to "s@s")) sh(
            far.resolve("shop"),
            "git",
            "config",
            k,
            v,
        )
        Files.writeString(far.resolve("shop/Cart.java"), "class Cart {\n}\n")
        sh(far.resolve("shop"), "git", "add", "-A")
        sh(far.resolve("shop"), "git", "commit", "-qm", "start")
        sh(far.resolve("shop"), "git", "push", "-q", "origin", "HEAD:main")
        val cart = far.resolve("wt/Cart.java").toString()
        fun turn(from: Int, word: String) =
            listOf(
                    bbRecord(from, "turn/started", "{}"),
                    bbRecord(
                        from + 1,
                        "item/completed",
                        """{"item":{"type":"fileChange","id":"f$from","status":"completed","approvalStatus":null,"changes":[{"path":${JsonPrimitive(cart)},"kind":"update"}]}}""",
                    ),
                    bbRecord(
                        from + 2,
                        "item/completed",
                        """{"item":{"type":"agentMessage","id":"m$from","text":"$word"}}""",
                    ),
                    bbRecord(from + 3, "turn/completed", """{"status":"completed"}"""),
                )
                .joinToString("") { "$it\n" }
        Files.writeString(far.resolve("turn1"), turn(1, "Done."))
        Files.writeString(far.resolve("turn2"), turn(6, "Once more."))
        if (old) Files.writeString(far.resolve("old"), "")
        val home = Files.createTempDirectory("agent-home")
        val dir = Files.createTempDirectory("рабочая копия ").toRealPath()
        sh(dir, "git", "clone", "-q", remote, "shop")
        val here = dir.resolve("shop")
        for ((k, v) in listOf("user.name" to "Me", "user.email" to "me@here")) sh(
            here,
            "git",
            "config",
            k,
            v,
        )
        val app = DesktopServices(home, bb)
        val store = app.settings
        store.update {
            it.copy(
                bb =
                    listOf(
                        BbServer(id = "b1", ssh = false, program = "fake-bb task", mirror = false)
                    )
            )
        }
        val engine = AgentEngine(app)
        val w = Workspace(app, engine, app.projects.open(here), { runOnUi(it) }, {})
        store.update { it.copy(gitProjects = setOf(w.project.key())) }
        onUi { w.load() }
        yes(
            w.selection.configured &&
                w.selection.bb?.id == "b1" &&
                !w.selection.hasLocalModel &&
                w.commands.all().map { it.name } == listOf("plan", "test", "init") &&
                w.selection.efforts().isEmpty()
        )
        same(listOf("bb"), w.selection.models().map { it.label })
        val words = "Change the cart (корзина + 商品): it's \"new\" & 100% \$HOME `x`\n--second line"
        onUi { w.answers.submit(words) }
        waitFor("bb") { !w.answers.busy }
        val m = onUi { w.chat!!.messages.last() }
        same(null, m.error)
        same("Done.", m.plain)
        same(words, Files.readString(far.resolve("words")).trim())
        val calls = Files.readString(far.resolve("calls"))
        yes("--prompt-file - --json" in calls, calls)
        same(old, "--prompt $words --json" in calls)
        yes(
            "thread spawn --project proj_1 --new-environment worktree --base-branch origin/main" in
                calls,
            calls,
        )
        same("thr_1", w.chat!!.bbTasks["b1"]!!.thread)
        same(
            listOf("Cart.java 1 false", "New.java 1 true"),
            m.bbTask!!.files.map { "${it.path} ${it.added} ${it.created}" },
        )
        yes(m.bbTask!!.same && !m.bbTask!!.open)
        same(
            "M Cart.java\n?? New.java",
            sh(far.resolve("wt"), "git", "status", "--short").trim(),
        ) // bb's own folder stays as it was
        onUi { w.bbResults.compare(m.bbTask!!, m.bbTask!!.files[0]) }
        waitFor("the comparison") {
            w.editor.current is Tab.Versions && w.editor.content(w.editor.current!!) != null
        }
        same(
            listOf("// one"),
            onUi {
                w.editor
                    .content(w.editor.current!!)!!
                    .rows
                    .filter { it.kind() == '+' }
                    .map { it.text() }
            },
        )

        fun take(x: Message): String {
            onUi { w.bbResults.take(x.bbTask!!) }
            waitFor("the branch") {
                w.branches.doing == null && (w.branches.done ?: w.branches.problem) != null
            }
            return onUi { w.branches.problem ?: "" }
        }
        same("", take(m))
        same("bb/cart", m.bbTask!!.local)
        yes("// one" in sh(here, "git", "show", "bb/cart:Cart.java"))
        same("Me <me@here>", sh(here, "git", "log", "-1", "--format=%an <%ae>", "bb/cart").trim())
        waitFor("the list") { w.branches.list?.any { it.name == "bb/cart" } == true }

        // the same task goes on, and the branch here only moves forward
        onUi {
            w.selection.chooseBbMode("accept-edits")
            w.answers.submit("Once more")
        }
        waitFor("bb") { !w.answers.busy }
        val next = onUi { w.chat!!.messages.last() }
        same("Once more.", next.plain)
        same("Once more", Files.readString(far.resolve("words")))
        val follow = Files.readString(far.resolve("calls"))
        yes("--message-file - --json" in follow, follow)
        same(old, "-- Once more --json" in follow)
        yes("thread tell thr_1 --permission-mode accept-edits" in follow, follow)
        same(1, next.parts.count { it.type == "step" })
        same("bb/cart", next.bbTask!!.local)
        onUi { w.goToBranch("bb/cart") }
        waitFor("the branch") { w.commits.tree?.branch == "bb/cart" && w.branches.doing == null }
        same("", take(next))
        yes("// two" in Files.readString(here.resolve("Cart.java")))
        same("3", sh(here, "git", "rev-list", "--count", "HEAD").trim())

        // bb stands among the models, and the chat stays the same
        store.update { it.copy(baseUrl = "http://127.0.0.1:1/v1", model = "glm-5.4") }
        same(listOf("glm-5.4", "bb"), w.selection.models().map { it.label })
        same("bb", w.selection.models().first { it.chosen }.label)
        onUi {
            w.draft.replace("text")
            w.selection.use(w.selection.models()[0])
        }
        yes(
            w.chat != null &&
                w.selection.bb == null &&
                w.draft.text == "text" &&
                w.selection.hasLocalModel
        )

        // the files of the task are out of reach: their names come from the log and the branch
        // comes through the git server
        store.update {
            it.copy(
                bb =
                    listOf(
                        BbServer(id = "b2", ssh = false, program = "fake-bb blind", mirror = false)
                    )
            )
        }
        onUi {
            w.openChat(null)
            w.selection.use(w.selection.models().last())
            w.answers.submit("Again")
        }
        waitFor("bb") { !w.answers.busy }
        val third = onUi { w.chat!!.messages.last() }
        same(null, third.error)
        same(listOf(cart), third.bbTask!!.files.map { it.path })
        yes(third.bbTask!!.same && third.bbTask!!.commit.isEmpty())
        yes("has no branch bb/blind yet" in take(third))
        sh(far.resolve("wt2"), "git", "commit", "-qam", "work")
        sh(far.resolve("wt2"), "git", "push", "-q", "origin", "bb/blind")
        same("", take(third))
        yes("// one" in sh(here, "git", "show", "bb/blind:Cart.java"))
        onUi { w.dispose() }
        engine.close()
    }
}
