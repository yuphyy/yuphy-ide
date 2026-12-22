package yuphy.desktop.application.bb

import java.nio.file.Files
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.text
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.settings.ModelRef
import yuphy.desktop.domain.settings.TeamMember
import yuphy.desktop.main
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.sh
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.testing.FakeProvider

internal fun bbTeamTests() {
    if (!WINDOWS)
        test("bb: its models, its agents in the team, its agent as the lead") {
            val far = Files.createTempDirectory("bbteam").toRealPath()
            val play = Files.createDirectories(far.resolve("play"))
            // every turn of any agent runs the next script of the play in the folder of its task:
            // what it prints is the answer
            val bb =
                Files.writeString(
                    far.resolve("bb"),
                    """
            #!/bin/sh
            D="$far"; HOME="${'$'}D/home"; export HOME; mkdir -p "${'$'}HOME" "${'$'}D/t"
            q() { awk '{ gsub(/\\/, "\\\\"); gsub(/"/, "\\\""); printf "%s\\n", ${'$'}0 }'; }
            work() {
              T="${'$'}D/t/${'$'}1"; shift; cat > "${'$'}T/words"; echo "${'$'}*" >> "${'$'}D/calls"
              k=${'$'}((${'$'}(cat "${'$'}D/k" 2>/dev/null || echo 0) + 1)); echo ${'$'}k > "${'$'}D/k"; cp "${'$'}T/words" "${'$'}D/words.${'$'}k"; n=${'$'}(cat "${'$'}T/n" 2>/dev/null || echo 0)
              s=${'$'}(cd "${'$'}(cat "${'$'}T/env")" && sh "${'$'}D/play/${'$'}k" 2>&1 | q)
              for e in '"turn/started","data":{}' '"item/started","data":{"item":{"type":"fileRead","id":"r'${'$'}k'","path":"a.txt","status":"pending"}}' '"item/completed","data":{"item":{"type":"fileRead","id":"r'${'$'}k'","path":"a.txt","status":"completed"}}' '"item/completed","data":{"item":{"type":"agentMessage","id":"m'${'$'}k'","text":"'"${'$'}s"'"}}' '"thread/tokenUsage/updated","data":{"tokenUsage":{"total":{"inputTokens":100,"outputTokens":20,"totalTokens":120},"last":{"inputTokens":100,"outputTokens":20,"totalTokens":120}}}' '"turn/completed","data":{"status":"completed"}'; do n=${'$'}((n + 1)); printf '%s\n' '{"seq":'${'$'}n',"createdAt":'${'$'}(date +%s)000',"type":'"${'$'}e"'}' >> "${'$'}T/log"; done
              echo ${'$'}n > "${'$'}T/n"
            }
            case "${'$'}1 ${'$'}2" in
              "machine list") echo '[{"id":"host_1","name":"server","status":"connected","machineProviderId":null}]' ;;
              "provider list") echo '[{"id":"codex","displayName":"Codex","available":true},{"id":"claude-code","displayName":"Claude Code","available":true},{"id":"pi","displayName":"Pi","available":true}]' ;;
              "provider models") case "${'$'}3" in
                codex) echo '[{"id":"gpt-5.5","model":"gpt-5.5","displayName":"GPT-5.5","supportedReasoningEfforts":[{"reasoningEffort":"low"},{"reasoningEffort":"high"}],"defaultReasoningEffort":"high","isDefault":true},{"id":"mini","model":"mini","displayName":"Mini","supportedReasoningEfforts":[]}]' ;;
                claude-code) echo '[{"id":"opus","model":"opus","displayName":"Opus","supportedReasoningEfforts":[]}]' ;;
                *) echo "Could not load models" >&2; echo '[]' ;; esac ;;
              "project list") cat "${'$'}D/projects" 2>/dev/null || echo '[]' ;;
              "project create") echo '[{"id":"proj_9","name":"x","sources":[]}]' > "${'$'}D/projects"; echo '{"id":"proj_9"}' ;;
              "file write") mkdir -p "${'$'}(dirname "${'$'}3")"; cat > "${'$'}3"; echo '{"outcome":"written"}' ;;
              "terminal run") at=; while [ "${'$'}1" != -- ]; do [ "${'$'}1" = --environment ] && at=${'$'}2; shift; done; shift; cd "${'$'}HOME"; [ -n "${'$'}at" ] && cd "${'$'}(cat "${'$'}D/t/${'$'}{at#env_}/env")"; o=${'$'}("${'$'}@" | q); printf '{"hostId":"host_1","exitCode":0,"truncated":false,"output":"%s"}' "${'$'}o" ;;
              "thread spawn") a="${'$'}*"; case "${'$'}a" in *"--new-environment personal"*) mkdir -p "${'$'}HOME/personal"; set -- --environment "${'$'}HOME/personal" ;; esac; while [ "${'$'}1" != --environment ]; do shift; done; i=thr_${'$'}((${'$'}(ls "${'$'}D/t" | wc -l) + 1)); mkdir -p "${'$'}D/t/${'$'}i"; echo "${'$'}2" > "${'$'}D/t/${'$'}i/env"; work ${'$'}i "${'$'}a"; echo '{"id":"'${'$'}i'","status":"starting"}' ;;
              "thread tell") work "${'$'}3" "${'$'}@"; echo '{"ok":true}' ;;
              "thread archive") echo "${'$'}*" >> "${'$'}D/calls"; echo '{"ok":true}' ;;
              "thread log") echo '['; awk -v a="${'$'}5" 'match(${'$'}0, /"seq":[0-9]+/) { n = substr(${'$'}0, RSTART + 6, RLENGTH - 6) + 0; if (n > a + 0) { if (c++) print ","; print } }' "${'$'}D/t/${'$'}3/log"; echo ']' ;;
              "thread show") printf '{"thread":{"id":"%s","status":"idle","projectId":"proj_9"},"executionOptions":{"model":"m"},"environment":{"id":"env_%s","path":"%s"}}' "${'$'}3" "${'$'}3" "${'$'}(cat "${'$'}D/t/${'$'}3/env")" ;;
              *) echo '{"ok":false,"error":{"code":"unknown_command","message":"no such command"}}'; exit 1 ;;
            esac
        """
                        .trimIndent() + "\n",
                )
            bb.toFile().setExecutable(true)
            var turn = 0
            fun act(script: String) = Files.writeString(play.resolve("${++turn}"), script + "\n")
            fun words(n: Int) = Files.readString(far.resolve("words.$n"))
            fun calls() = Files.readAllLines(far.resolve("calls"))
            val p = FakeProvider(0)
            val b = Bench(p)
            val d = b.dir
            val place =
                BbServer(
                    id = "b1",
                    name = "vps",
                    ssh = false,
                    address = "http://bb.test",
                    program = bb.toString(),
                )
            val dev =
                TeamMember(
                    "m1",
                    "Developer",
                    "work",
                    "writes code",
                    "Keep it short.",
                    "b1",
                    "codex/gpt-5.5",
                    "high",
                )
            val rev =
                TeamMember(
                    "m2",
                    "Reviewer",
                    "review",
                    connection = "b1",
                    model = "claude-code/opus",
                )
            b.settings.update {
                it.copy(
                    bb = listOf(place),
                    team = true,
                    members = listOf(dev, rev),
                    returns = 2,
                    access = "full",
                )
            }
            Files.writeString(d.resolve("a.txt"), "one\n")
            Files.writeString(d.resolve("old.txt"), "old\n")
            for (c in
                listOf(
                    listOf("init", "-q", "-b", "main"),
                    listOf("config", "user.name", "Me"),
                    listOf("config", "user.email", "me@here"),
                    listOf("add", "."),
                    listOf("commit", "-qm", "start"),
                )) sh(d, "git", *c.toTypedArray())
            val models = b.bbModels()
            b.services.bbModels = models
            val w = b.ws

            // the list of models comes from the server and stays for the next start
            same(listOf("glm-5.4", "vps"), onUi { w.selection.models().map { it.label } })
            onUi { models.refresh(place) }
            waitFor("models") { !models.busy(place) }
            same(null, onUi { models.problem(place) })
            same(
                listOf("glm-5.4", "vps", "Codex · GPT-5.5", "Codex · Mini", "Claude Code · Opus"),
                onUi { w.selection.models().map { it.label } },
            )
            waitFor("kept") { Files.exists(b.home.resolve("bb-models.json")) }
            same(
                listOf("codex/gpt-5.5", "codex/mini", "claude-code/opus"),
                BbModelCatalog(b.services, {}, {}, {}).options(place).map { it.id },
            )
            same(
                listOf("", "low", "high"),
                models.efforts(place, "codex/gpt-5.5").map { it.value() },
            )
            yes(
                "(high)" in models.efforts(place, "codex/gpt-5.5")[0].label().lowercase(),
                models.efforts(place, "codex/gpt-5.5")[0].label(),
            )
            same("Codex · old", models.name(place, "codex/old"))
            val roles = b.settings.value.team().roles()
            same(
                listOf("b1 codex/gpt-5.5 high", "b1 claude-code/opus "),
                roles.map { "${it.connection()} ${it.model()} ${it.effort()}" },
            )

            // a model leads, agents of bb do the work and check it
            fun taskBlock(agent: String, task: String) =
                "printf '%s\\n' 'I give it to the team.' '```delegate' '{\"agent\": \"$agent\", \"title\": \"Numbers\", \"task\": \"$task\"}' '```'"
            p.then(
                FakeProvider.calls(
                    "Delegate",
                    FakeProvider.args(
                        "agent",
                        "Developer",
                        "title",
                        "Two",
                        "task",
                        "Add two to a.txt",
                    ),
                ),
                FakeProvider.text("All done."),
            )
            act("echo two >> a.txt; rm old.txt; echo 'Added two.'")
            act("cat a.txt > seen; printf '%s\\n' '- a.txt:2 needs three' 'VERDICT: RETURN'")
            act("echo three >> a.txt; echo 'Added three.'")
            act("printf 'VERDICT: ACCEPT\\n'")
            onUi { w.answers.submit("Add two") }
            waitFor("the question about the copy") { w.answers.needsUser(w.chat) }
            val q = onUi { w.chat!!.messages.last().parts.last { it.state == "wait" } }
            same(
                listOf("bb-copy", "Developer", "t1", "t1.copy"),
                listOf(q.kind, q.by, q.parent, q.id),
            )
            same("wait", onUi { w.teamActivity().members.first { it.name == "Developer" }.state })
            onUi { w.answers.approve(q, "yes") }
            waitFor("the team", 60) { !w.answers.busy }
            var m = b.last
            same(null, m.error)
            same("All done.", m.plain)
            same("one\ntwo\nthree\n", Files.readString(d.resolve("a.txt")))
            yes(
                !Files.exists(d.resolve("old.txt")) && !Files.exists(d.resolve("seen")),
                "what the reviewer writes stays there",
            )
            same(
                listOf("a.txt", "old.txt deleted"),
                m.edited.map { it.path + if (it.deleted) " deleted" else "" }.sorted(),
            )
            same(
                listOf("Developer ok 2 Codex · GPT-5.5", "Reviewer ok 2 Claude Code · Opus"),
                onUi {
                    w.teamActivity().members.map {
                        "${it.name} ${it.state} ${it.runs.size} ${it.model}"
                    }
                },
            )
            same("accept", onUi { w.teamActivity().members[1].outcome })
            yes(m.usage!!.team >= 480, "${m.usage!!.team}")
            yes(
                m.parts.first { it.tool == "Agent" }.page ==
                    "http://bb.test/projects/proj_9/threads/thr_1",
                m.parts.first { it.tool == "Agent" }.page,
            )
            yes(
                "Keep it short." in words(1) &&
                    "You work with a copy" in words(1) &&
                    "Add two to a.txt" in words(1),
                words(1),
            )
            yes("+two" in words(2) && "VERDICT" in words(2), words(2))
            yes("needs three" in words(3) && "Keep it short." !in words(3), words(3))
            yes(
                calls().let {
                    "--provider codex --model gpt-5.5 --reasoning-level high" in it[0] &&
                        "--provider claude-code --model opus" in it[1] &&
                        it[2].startsWith("thread tell thr_1") &&
                        it[3].startsWith("thread tell thr_2")
                },
                calls().joinToString("\n"),
            )
            // and it is taken back like everything else
            onUi { w.changes.revert(w.chat!!, m.edited.toList()) }
            waitFor("the revert") { m.edited.all { it.undone } }
            same(
                "one\n" to "old\n",
                Files.readString(d.resolve("a.txt")) to Files.readString(d.resolve("old.txt")),
            )

            // an agent of bb leads: a model of the user writes, another agent of bb checks
            b.settings.update {
                it.copy(
                    members =
                        listOf(
                            dev.copy(connection = "", model = "", effort = ""),
                            rev,
                            TeamMember("m3", "Scout", "help", connection = it.connection(null).id),
                        )
                )
            }
            onUi {
                w.openChat(null)
                w.selection.use(w.selection.models().first { it.model == "claude-code/opus" })
            }
            same("vps" to "Claude Code", onUi { w.selection.bb!!.title to w.selection.bbAgent })
            same(listOf("Developer", "Reviewer", "Scout"), onUi { w.selection.team })
            same("Claude Code · Opus", onUi { w.teamActivity().lead.name })
            b.settings.update {
                it.copy(
                    members =
                        it.members.map { x ->
                            if (x.id == "m1") x.copy(connection = it.connection(null).id) else x
                        }
                )
            }
            act("echo begun > plan.txt; " + taskBlock("Developer", "Write numbers.txt"))
            act("test -f numbers.txt && printf 'VERDICT: ACCEPT\\n'")
            act("cat numbers.txt plan.txt; echo 'Ready.' ")
            p.then(
                FakeProvider.calls(
                    "Write",
                    FakeProvider.args("file_path", "numbers.txt", "content", "1 2 3\n"),
                ),
                FakeProvider.text("Wrote it."),
            )
            b.ask("Make numbers")
            m = b.last
            same(null, m.error)
            same("I give it to the team.\n\n1 2 3\nbegun\nReady.", m.plain)
            same(listOf("numbers.txt", "plan.txt"), m.edited.map { it.path }.sorted())
            same("Claude Code · Opus", m.by)
            same(
                listOf(
                    "Claude Code · Opus ok",
                    "Developer ok glm-5.4",
                    "Reviewer ok Claude Code · Opus",
                    "Scout idle glm-5.4",
                ),
                onUi {
                    w.teamActivity().all.map {
                        "${it.name} ${it.state} ${it.model}".removeSuffix(" m")
                    }
                },
            )
            yes(
                "# Your team" in words(5) &&
                    "```delegate" in words(5) &&
                    "Scout (only looks and answers)" in words(5),
                words(5),
            )
            yes(
                "The work is accepted" in words(7) &&
                    "Wrote it." in words(7) &&
                    "# Your team" !in words(7),
                words(7),
            )
            yes(m.usage!!.team > 0)
            onUi { w.changes.revert(w.chat!!, m.edited.toList()) }
            waitFor("the revert") { m.edited.all { it.undone } }
            yes(!Files.exists(d.resolve("numbers.txt")) && !Files.exists(d.resolve("plan.txt")))

            // the same chat, another agent of the same server: it has a conversation of its own and
            // hears this one
            onUi {
                w.selection.use(w.selection.models().first { it.model == "codex/mini" })
                w.selection.workAlone(true)
            }
            act("echo 'I am another one.'")
            b.ask("ModelRef are you?")
            same("I am another one." to "Codex · Mini", b.last.plain to b.last.by)
            yes(
                "Assistant (Claude Code · Opus): I give it" in words(8) &&
                    "# Your team" !in words(8),
                words(8),
            )
            yes(
                "thread spawn" in calls()[7] && "--provider codex --model mini" in calls()[7],
                calls()[7],
            )
            // the same agent with another model goes on where it was
            onUi {
                w.selection.use(w.selection.models().first { it.model == "codex/gpt-5.5" })
                w.selection.choose(effort = "low")
            }
            act("echo 'Still here.'")
            b.ask("And now?")
            yes(
                "thread tell" in calls()[8] &&
                    "--model gpt-5.5 --reasoning-level low" in calls()[8],
                calls()[8],
            )
            yes("I am another one." !in words(9), words(9))
            // back to the first one, without the team this time
            onUi { w.selection.use(w.selection.models().first { it.model == "claude-code/opus" }) }
            act("echo 'Alone.'")
            b.ask("Go on")
            yes(
                "thread tell" in calls()[9] &&
                    "You work alone now" in words(10) &&
                    "I am another one." in words(10) &&
                    "taken back your changes" in words(10),
                words(10),
            )
            same("Alone.", b.last.plain)

            // a block that cannot be read is asked for again; a task that cannot be done is told to
            // the lead
            onUi {
                w.openChat(null)
                w.selection.use(w.selection.models().first { it.model == "claude-code/opus" })
            }
            act("printf '%s\\n' '```delegate' 'please do it' '```'")
            act(taskBlock("Nobody", "x"))
            act("echo 'Then I do it myself.'")
            b.ask("Hard one")
            same(null, b.last.error)
            same("I give it to the team.\n\nThen I do it myself.", b.last.plain)
            yes(
                "could not read your delegate block" in words(12) &&
                    "There is no agent \\\"Nobody\\\"".replace("\\", "") in words(13),
                words(12) + words(13),
            )

            // stopped while the team works
            act(taskBlock("Developer", "Sleep"))
            p.then(
                FakeProvider.calls(
                    "Bash",
                    FakeProvider.args("command", "sleep 30", "description", "sleeps"),
                )
            )
            onUi { w.answers.submit("Slow one") }
            waitFor("the developer") {
                w.chat!!.messages.last().parts.any { it.tool == "Bash" && it.state == "run" }
            }
            val began = System.currentTimeMillis()
            onUi { w.answers.stop() }
            waitFor("the end", 30) { !w.answers.busy }
            yes(
                b.last.stopped &&
                    b.last.error == null &&
                    System.currentTimeMillis() - began < 15_000,
                "${b.last.error}",
            )

            // the main one is an agent of bb: new chats begin with it, and it writes a message for
            // a commit
            fun main(x: ModelRef) {
                b.settings.update { it.withMain(x) }
                onUi { w.selection.settingsChanged() }
            }
            onUi { w.openChat(null) }
            same(ModelRef("main", "", ""), onUi { w.selection.now })
            yes(onUi { w.selection.isMain && w.selection.models().first().main })
            main(ModelRef("b1", "codex/gpt-5.5", "low"))
            same(
                ModelRef("b1", "codex/gpt-5.5", "low"),
                onUi { w.selection.now },
            ) // the chat has not begun, so it follows
            yes(
                onUi {
                    w.selection.isMain &&
                        w.selection.models().single { it.main }.model == "codex/gpt-5.5" &&
                        w.selection.models().single { it.chosen }.main
                }
            )
            onUi { w.selection.use(w.selection.models().first { it.model == "claude-code/opus" }) }
            yes(onUi { !w.selection.isMain })
            main(ModelRef("main", "", ""))
            same(
                "claude-code/opus",
                onUi { w.selection.model },
            ) // the user has chosen it for this chat
            main(ModelRef("b1", "codex/gpt-5.5", "low"))
            onUi { w.openChat(null) }
            act("echo 'Hello from the main one.'")
            onUi { w.selection.workAlone(true) }
            b.ask("Hello")
            same("Hello from the main one." to "Codex · GPT-5.5", b.last.plain to b.last.by)
            yes(
                calls().last().let {
                    "--provider codex --model gpt-5.5 --reasoning-level low" in it
                },
                calls().last(),
            )
            Files.writeString(d.resolve("a.txt"), "one\nPASSWORD = \"hunter2hunter2\"\ntwo\n")
            onUi { w.commits.refresh() }
            waitFor("the change") { w.commits.tree?.changes?.map { it.path } == listOf("a.txt") }
            act("echo '{\"type\": \"feat\", \"message\": \"adds two\", \"body\": \"\"}'")
            yes(onUi { w.selection.canWriteCommits })
            val put = calls().count { it.startsWith("thread archive") }
            onUi { w.commits.writeMessage() }
            waitFor("the message", 40) { w.commits.doing == null }
            same(null to "adds two", onUi { w.commits.problem to w.commits.message })
            yes(
                "+two" in words(turn) &&
                    "You write messages for git commits" in words(turn) &&
                    "hunter2" !in words(turn),
                words(turn),
            )
            yes(
                calls()
                    .last { "thread spawn" in it }
                    .let {
                        "--new-environment personal" in it &&
                            "--project proj_personal" in it &&
                            "--reasoning-level low" in it
                    },
                calls().last { "thread spawn" in it },
            )
            waitFor("put away") { calls().count { it.startsWith("thread archive") } == put + 1 }
            // somebody else writes messages
            b.settings.update { it.copy(commitId = "main") }
            p.then(
                FakeProvider.text(
                    "{\"type\": \"fix\", \"message\": \"by the model\", \"body\": \"\"}"
                )
            )
            onUi { w.commits.writeMessage() }
            waitFor("the message") { w.commits.doing == null }
            same(null to "by the model", onUi { w.commits.problem to w.commits.message })
            // the conflicts are for a model of this computer, whoever is the main one
            onUi { w.openChat(null) }
            yes(onUi { w.selection.bb != null && w.selection.hasLocalModel })
            // the server is removed: the chat and the new ones go to what is left
            val kept = b.settings.value.bb
            b.settings.update { it.copy(bb = emptyList(), team = false) }
            onUi { w.selection.settingsChanged() }
            same(ModelRef("main", "", ""), onUi { w.selection.now })
            val hello = onUi { w.conversations.all.first { it.messages[0].text == "Hello" } }
            onUi { w.openChat(hello) }
            same(ModelRef("main", "", ""), onUi { w.selection.now })
            p.then(FakeProvider.text("The model goes on."))
            b.ask("And you?")
            same("The model goes on." to null, b.last.plain to b.last.bbTask)
            yes("Hello from the main one." in p.last().toString())
            // only bb is left
            b.settings.update { it.copy(baseUrl = "", bb = kept) }
            same(ModelRef("b1", "codex/gpt-5.5", "low"), b.settings.value.main())
            same(ModelRef("b1", "", ""), b.settings.value.copy(mainId = "").main())
            same(ModelRef("b1", "codex/gpt-5.5", "low"), b.settings.value.writer())
            yes(onUi { !w.selection.hasLocalModel })
            b.settings.update { it.copy(baseUrl = p.url()) }

            // the chat takes its tasks and folders on the server with it
            val first = onUi { w.conversations.all.last() }
            yes(
                Files.list(far.resolve("home/.yuphy"))
                    .use { s ->
                        s.filter { it.fileName.toString() !in setOf("tmp", "files") }.toList()
                    }
                    .single()
                    .resolve("chats")
                    .let { c -> Files.list(c).use { it.count() } } >= 4
            )
            val before = calls().count { it.startsWith("thread archive") }
            onUi { w.deleteChat(first) }
            waitFor("put away") { calls().count { it.startsWith("thread archive") } == before + 2 }
            Thread.sleep(500)
            yes(
                Files.walk(far.resolve("home/.yuphy"), 3).use { s ->
                    s.noneMatch { first.id in it.toString() }
                },
                "folders are left",
            )
            onUi { w.dispose() }
            b.engine.close()
            p.close()
        }
}
