package yuphy.desktop.application.bb

import java.nio.file.Files
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.text
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.infrastructure.DesktopServices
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
    if (!WINDOWS)
        for (old in listOf(false, true)) test(
            "bb: a task, its result in a branch, going on" + if (old) " (an old bb)" else ""
        ) {
            // "bb" is a small script here; it has a repository of its own and answers in the words
            // of the real one
            val far = Files.createTempDirectory("bb").toRealPath()
            sh(far, "git", "init", "-q", "--bare", "-b", "main", "shop.git")
            sh(far, "git", "clone", "-q", "shop.git", "shop")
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
            fun turn(from: Int, word: String) =
                listOf(
                        bbRecord(from, "turn/started", "{}"),
                        bbRecord(
                            from + 1,
                            "item/completed",
                            """{"item":{"type":"fileChange","id":"f$from","status":"completed","approvalStatus":null,"changes":[{"path":"$far/wt/Cart.java","kind":"update"}]}}""",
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
            val bb =
                Files.writeString(
                    far.resolve("bb"),
                    """
            #!/bin/sh
            D="$far"
            printf '%s\n' "${'$'}*" >> "${'$'}D/calls"
            words() {
              case " ${'$'}* " in
                *"-file "*) [ -f "${'$'}D/old" ] && { echo '{"ok":false,"error":{"code":"unknown_option","message":"unknown option"}}'; exit 1; }; cat > "${'$'}D/words" ;;
                *) for w in "${'$'}@"; do [ "${'$'}w" = --json ] || last="${'$'}w"; done; printf '%s\n' "${'$'}last" > "${'$'}D/words" ;;
              esac
            }
            case "${'$'}1 ${'$'}2" in
              "project list") echo '[{"id":"proj_1","kind":"standard","name":"shop","gitRemoteUrl":"$far/shop.git","sources":[{"path":"$far/shop","isDefault":true}]}]' ;;
              "thread spawn") words "${'$'}@"; git -C "${'$'}D/shop" worktree add -q -b bb/cart "${'$'}D/wt" origin/main; echo '// one' >> "${'$'}D/wt/Cart.java"; echo new > "${'$'}D/wt/New.java"; cp "${'$'}D/turn1" "${'$'}D/log"; echo '{"id":"thr_1","status":"starting"}' ;;
              "thread tell") words "${'$'}@"; echo '// two' >> "${'$'}D/wt/Cart.java"; cat "${'$'}D/turn2" >> "${'$'}D/log"; echo '{"ok":true,"delivery":"sent","messageSequence":5}' ;;
              "thread log") echo '['; awk -v a="${'$'}5" 'match(${'$'}0, /"seq":[0-9]+/) { n = substr(${'$'}0, RSTART + 6, RLENGTH - 6) + 0; if (n > a + 0) { if (c++) print ","; print } }' "${'$'}D/log"; echo ']' ;;
              "thread show") echo '{"thread":{"id":"thr_1","status":"idle","projectId":"proj_1"},"executionOptions":{"model":"m"},"environment":{"path":"$far/wt","branchName":"bb/cart","mergeBaseBranch":"origin/main"}}' ;;
              *) echo '{"ok":false,"error":{"code":"unknown_command","message":"no such command"}}'; exit 1 ;;
            esac
        """
                        .trimIndent() + "\n",
                )
            bb.toFile().setExecutable(true)
            val home = Files.createTempDirectory("agent-home")
            val dir = Files.createTempDirectory("agent-far").toRealPath()
            sh(dir, "git", "clone", "-q", far.resolve("shop.git").toString(), "shop")
            val here = dir.resolve("shop")
            for ((k, v) in listOf("user.name" to "Me", "user.email" to "me@here")) sh(
                here,
                "git",
                "config",
                k,
                v,
            )
            val app = DesktopServices(home)
            val store = app.settings
            store.update {
                it.copy(
                    bb =
                        listOf(
                            BbServer(
                                id = "b1",
                                ssh = false,
                                program = bb.toString(),
                                mirror = false,
                            )
                        )
                )
            }
            val engine = AgentEngine(app)
            val w = Workspace(app, engine, app.projects.open(here), { runOnUi(it) }, {})
            onUi { w.load() }
            yes(
                w.selection.configured &&
                    w.selection.bb?.id == "b1" &&
                    !w.selection.hasLocalModel &&
                    w.commands.all().map { it.name } == listOf("plan", "test", "init") &&
                    w.selection.efforts().isEmpty()
            )
            same(listOf("bb"), w.selection.models().map { it.label })
            val words = "Change the cart: it's \"new\" & 100% \$HOME `x`\n--second line"
            onUi { w.answers.submit(words) }
            waitFor("bb") { !w.answers.busy }
            val m = onUi { w.chat!!.messages.last() }
            same(null, m.error)
            same("Done.", m.plain)
            same(words, Files.readString(far.resolve("words")).trim())
            val calls = Files.readString(far.resolve("calls"))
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
            same(
                "Me <me@here>",
                sh(here, "git", "log", "-1", "--format=%an <%ae>", "bb/cart").trim(),
            )
            waitFor("the list") { w.branches.list?.any { it.name == "bb/cart" } == true }

            // the same task goes on, and the branch here only moves forward
            onUi {
                w.selection.chooseBbMode("accept-edits")
                w.answers.submit("Once more")
            }
            waitFor("bb") { !w.answers.busy }
            val next = onUi { w.chat!!.messages.last() }
            same("Once more.", next.plain)
            yes(
                "thread tell thr_1 --permission-mode accept-edits" in
                    Files.readString(far.resolve("calls"))
            )
            same(1, next.parts.count { it.type == "step" })
            same("bb/cart", next.bbTask!!.local)
            onUi { w.goToBranch("bb/cart") }
            waitFor("the branch") {
                w.commits.tree?.branch == "bb/cart" && w.branches.doing == null
            }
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
            val blind =
                Files.writeString(
                    far.resolve("blind"),
                    Files.readString(bb)
                        .replace("\"path\":\"$far/wt\"", "\"path\":\"/nowhere/wt\"")
                        .replace(
                            "worktree add -q -b bb/cart",
                            "worktree add -q --force -b bb/blind",
                        )
                        .replace("${'$'}D/wt", "${'$'}D/wt2")
                        .replace("\"bb/cart\"", "\"bb/blind\""),
                )
            blind.toFile().setExecutable(true)
            store.update {
                it.copy(
                    bb =
                        listOf(
                            BbServer(
                                id = "b2",
                                ssh = false,
                                program = blind.toString(),
                                mirror = false,
                            )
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
            same(listOf("$far/wt/Cart.java"), third.bbTask!!.files.map { it.path })
            yes(third.bbTask!!.same && third.bbTask!!.commit.isEmpty())
            yes("has no branch bb/blind yet" in take(third))
            sh(far.resolve("wt2"), "git", "commit", "-qam", "work")
            sh(far.resolve("wt2"), "git", "push", "-q", "origin", "bb/blind")
            same("", take(third))
            yes("// one" in sh(here, "git", "show", "bb/blind:Cart.java"))
            onUi { w.dispose() }
        }
}
