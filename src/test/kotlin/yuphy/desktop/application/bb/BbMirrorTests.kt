package yuphy.desktop.application.bb

import java.nio.file.Files
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.text
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.sh
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.testing.FakeProvider

internal fun bbMirrorTests() {
    if (!WINDOWS)
        test("bb works with the files that are open here") {
            val far = Files.createTempDirectory("bb").toRealPath()
            // a server elsewhere: its folder, terminal and files are reached only through "bb"
            val bb =
                Files.writeString(
                    far.resolve("bb"),
                    """
            #!/bin/sh
            D="$far"; HOME="${'$'}D/home"; export HOME; mkdir -p "${'$'}HOME"
            q() { awk '{ gsub(/\\/, "\\\\"); gsub(/"/, "\\\""); printf "%s\\n", ${'$'}0 }'; }
            work() {
              cat > "${'$'}D/words"; echo "${'$'}*" >> "${'$'}D/calls"; n=${'$'}((${'$'}(cat "${'$'}D/n" 2>/dev/null || echo 0) + 10)); echo ${'$'}n > "${'$'}D/n"
              cd "${'$'}(cat "${'$'}D/env")" && tail -n 1 "${'$'}D/words" | grep '^do: ' | sed 's/^do: //' | sh
              for e in '"turn/started","data":{}' '"item/completed","data":{"item":{"type":"agentMessage","id":"m'${'$'}n'","text":"Done '${'$'}n'."}}' '"turn/completed","data":{"status":"completed"}'; do n=${'$'}((n + 1)); echo '{"seq":'${'$'}n',"type":'"${'$'}e"'}' >> "${'$'}D/log"; done
            }
            case "${'$'}1 ${'$'}2" in
              "machine list") echo '[{"id":"host_2","name":"pc","status":"connected","machineProviderId":"manual"},{"id":"host_1","name":"server","status":"connected","machineProviderId":null}]' ;;
              "project list") cat "${'$'}D/projects" 2>/dev/null || echo '[]' ;;
              "project create") echo "${'$'}*" >> "${'$'}D/calls"; echo '[{"id":"proj_9","name":"x","sources":[]}]' > "${'$'}D/projects"; echo '{"id":"proj_9"}' ;;
              "file write") mkdir -p "${'$'}(dirname "${'$'}3")"; cat > "${'$'}3"; echo big >> "${'$'}D/calls"; echo '{"outcome":"written"}' ;;
              "file read") printf '{"content":"%s"}' "${'$'}(tr -d '\n' < "${'$'}3")" ;;
              "terminal run") while [ "${'$'}1" != -- ]; do shift; done; shift; cd "${'$'}HOME"; [ -f "${'$'}D/env" ] && [ -d "${'$'}(cat "${'$'}D/env")" ] && cd "${'$'}(cat "${'$'}D/env")"; o=${'$'}("${'$'}@" | q); printf '{"hostId":"host_1","exitCode":0,"truncated":false,"output":"%s"}' "${'$'}o" ;;
              "thread spawn") a="${'$'}*"; while [ "${'$'}1" != --environment ]; do shift; done; echo "${'$'}2" > "${'$'}D/env"; work "${'$'}a"; echo '{"id":"thr_7","status":"starting"}' ;;
              "thread tell") work "${'$'}@"; echo '{"ok":true,"delivery":"sent"}' ;;
              "thread log") echo '['; awk -v a="${'$'}5" 'match(${'$'}0, /"seq":[0-9]+/) { n = substr(${'$'}0, RSTART + 6, RLENGTH - 6) + 0; if (n > a + 0) { if (c++) print ","; print } }' "${'$'}D/log"; echo ']' ;;
              "thread show") printf '{"thread":{"id":"thr_7","status":"idle","projectId":"proj_9"},"executionOptions":{"model":"m"},"environment":{"id":"env_1","path":"%s"}}' "${'$'}(cat "${'$'}D/env")" ;;
              *) echo '{"ok":false,"error":{"code":"unknown_command","message":"no such command"}}'; exit 1 ;;
            esac
        """
                        .trimIndent() + "\n",
                )
            bb.toFile().setExecutable(true)
            val p = FakeProvider(0)
            val b = Bench(p)
            b.settings.update {
                it.copy(
                    bb =
                        listOf(
                            BbServer(
                                id = "b1",
                                ssh = false,
                                address = "http://bb.test",
                                program = bb.toString(),
                            )
                        )
                )
            }
            val d = b.dir
            fun text(name: String) = Files.readString(d.resolve(name))
            Files.writeString(d.resolve("a.txt"), "1\r\n2\r\n3\r\n4\r\n5\r\n")
            Files.writeString(d.resolve("b.txt"), "ours\n")
            Files.writeString(d.resolve("gone.txt"), "x\n")
            Files.writeString(d.resolve(".env"), "KEY=1")
            for (c in
                listOf(
                    listOf("init", "-q", "-b", "main"),
                    listOf("config", "user.name", "Me"),
                    listOf("config", "user.email", "me@here"),
                    listOf("config", "core.autocrlf", "true"),
                    listOf("add", "a.txt", "b.txt", "gone.txt"),
                    listOf("commit", "-qm", "start"),
                )) sh(d, "git", *c.toTypedArray())
            val objects = sh(d, "git", "count-objects")
            val w = b.ws
            p.then(FakeProvider.text("The model has answered."))
            b.ask("First")
            onUi { w.selection.use(w.selection.models().last()) }
            yes(w.selection.bb?.id == "b1" && w.chat!!.messages.size == 2, "the chat stays")
            same(listOf("plan", "review", "fix", "test", "init"), w.commands.all().map { it.name })

            // the first time the user is asked
            onUi {
                w.answers.submit(
                    "do: sed -i.bak 's/^2/two/' a.txt; rm a.txt.bak gone.txt; echo new > 'new file.txt'; echo bad > .env"
                )
            }
            waitFor("the question") { w.answers.needsUser(w.chat) }
            val q = onUi { w.chat!!.messages.last().parts.last() }
            same("bb-copy", q.kind)
            same(".env", q.args)
            yes(!Files.exists(far.resolve("home/.yuphy")), "nothing has left yet")
            onUi { w.answers.approve(q, "yes") }
            waitFor("bb") { !w.answers.busy }
            val m = onUi { w.chat!!.messages.last() }
            same(null, m.error)
            same("1\r\ntwo\r\n3\r\n4\r\n5\r\n", text("a.txt"))
            same("new\n", text("new file.txt"))
            yes(!Files.exists(d.resolve("gone.txt")))
            same("KEY=1", text(".env"))
            same(
                listOf("a.txt", "gone.txt deleted", "new file.txt"),
                m.edited.map { it.path + if (it.deleted) " deleted" else "" }.sorted(),
            )
            yes(m.notes.any { ".env" in it }, m.notes.toString())
            same(objects, sh(d, "git", "count-objects"))
            same("refs/heads/main", sh(d, "git", "for-each-ref", "--format=%(refname)").trim())
            val words = Files.readString(far.resolve("words"))
            yes("The model has answered." in words && "You work with a copy" in words, words)
            val calls = Files.readString(far.resolve("calls"))
            yes(
                "--machine host_1" in calls &&
                    "--permission-mode accept-edits" in calls &&
                    "--project proj_9" in calls,
                calls,
            )

            // the deleted file is returned, the model hears what bb did, then bb goes on
            onUi { w.changes.revert(w.chat!!, m.edited.filter { it.deleted }) }
            waitFor("the revert") { m.edited.first { it.deleted }.undone }
            same("x\n", text("gone.txt").replace("\r", ""))
            onUi { w.selection.use(w.selection.models().first()) }
            p.then(FakeProvider.text("I see."))
            b.ask("What did it do?")
            yes(
                "Done 10." in p.last().toString() && "new file.txt" in p.last().toString(),
                p.last().toString().takeLast(800),
            )
            onUi { w.selection.use(w.selection.models().last()) }
            onUi {
                w.answers.submit(
                    "do: sleep 2; echo FIVE > f; sed -i.bak 's/^5/five/' a.txt; rm a.txt.bak; echo theirs > b.txt"
                )
            }
            waitFor("sent") {
                w.chat!!.messages.last().status != null &&
                    Files.exists(far.resolve("words")) &&
                    "FIVE" in Files.readString(far.resolve("words"))
            }
            Files.writeString(d.resolve("a.txt"), "ONE\r\ntwo\r\n3\r\n4\r\n5\r\n")
            Files.writeString(d.resolve("b.txt"), "mine\n")
            waitFor("bb") { !w.answers.busy }
            val n = onUi { w.chat!!.messages.last() }
            same(null, n.error)
            same("thr_7", n.bbTask!!.thread)
            same("Done 20.", n.plain)
            same("ONE\r\ntwo\r\n3\r\n4\r\nfive\r\n", text("a.txt")) // both changes
            same("mine\n", text("b.txt"))
            same(listOf("b.txt"), n.bbTask!!.files.map { it.path })
            val later = Files.readString(far.resolve("words"))
            yes(
                "I see." in later &&
                    "taken back your changes of: gone.txt" in later &&
                    "The model has answered." !in later,
                later,
            )
            onUi { w.bbResults.useTheirs(w.chat!!, n, n.bbTask!!.files[0]) }
            waitFor("their version") { n.bbTask!!.files.isEmpty() }
            same("theirs\n", text("b.txt"))
            yes(n.edited.any { it.path == "b.txt" })

            // a branch and commits of the agent are repeated here, with the name of the user
            onUi { w.selection.choose(access = "full") }
            Files.writeString(d.resolve("staged.txt"), "mine\n")
            sh(d, "git", "add", "staged.txt")
            b.ask(
                "do: git switch -q -c feature/T-1; echo c > c.txt; git add c.txt; git commit -qm 'Add c'; git rm -q gone.txt; git commit -qm 'No gone'; echo more >> c.txt"
            )
            same(null, b.last.error)
            same("feature/T-1", sh(d, "git", "branch", "--show-current").trim())
            same(
                "No gone|Me, Add c|Me, start|Me",
                sh(d, "git", "log", "--format=%s|%an").trim().lines().joinToString(),
            )
            same("c.txt", sh(d, "git", "show", "--name-only", "--format=", "HEAD~1").trim())
            same("c\nmore\n", text("c.txt").replace("\r", ""))
            same(
                "M a.txt, M b.txt, M c.txt, A  staged.txt",
                sh(d, "git", "status", "--short", "-uno").trim().lines().joinToString { it.trim() },
            )
            yes(b.last.notes.any { it == "New branch: feature/T-1" }, b.last.notes.toString())
            same(2, b.last.notes.count { it.startsWith("New commit: ") })
            yes("--permission-mode full" in Files.readString(far.resolve("calls")))

            // the next question begins with them, and nothing is repeated twice
            b.ask(
                "do: git log --format=%s | head -1 > seen.txt; git branch --show-current >> seen.txt"
            )
            yes(
                "No gone" in text("seen.txt") && "feature/T-1" in text("seen.txt"),
                text("seen.txt"),
            )
            same("3", sh(d, "git", "rev-list", "--count", "HEAD").trim())

            // what the user forbids or has done meanwhile stays as it is
            val hook =
                Files.writeString(
                    d.resolve(".git/hooks/pre-commit"),
                    "#!/bin/sh\necho no >&2\nexit 1\n",
                )
            hook.toFile().setExecutable(true)
            b.ask("do: echo d > d.txt; git add d.txt; git commit -qm 'Add d'")
            yes(b.last.notes.any { "“Add d” was not repeated: no" in it }, b.last.notes.toString())
            same("d\n", text("d.txt").replace("\r", ""))
            Files.delete(hook)
            b.ask("do: git switch -q -c main")
            yes(b.last.notes.any { "there is one with this name here" in it })
            same("feature/T-1", sh(d, "git", "branch", "--show-current").trim())
            b.ask("do: git checkout -q --detach; echo e > e.txt")
            same("e\n", text("e.txt").replace("\r", ""))
            same(emptyList<String>(), b.last.notes)

            // only looking
            onUi { w.selection.choose(access = "read") }
            b.ask("do: echo no > no.txt")
            yes(!Files.exists(d.resolve("no.txt")) && b.last.notes.any { "only read" in it })
            // a path that leads out is never written
            yes(!Files.exists(d.parent.resolve("evil")))
            onUi { w.dispose() }
            b.engine.close()
            p.close()
        }
}
