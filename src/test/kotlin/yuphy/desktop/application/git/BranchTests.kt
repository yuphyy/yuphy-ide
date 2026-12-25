// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.common.text
import yuphy.desktop.domain.git.BranchNames
import yuphy.desktop.domain.git.BranchQuestion
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.named
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.sh
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.git.GitStyle
import yuphy.engine.testing.FakeProvider

internal fun branchTests(b: Bench) {
    val ws = b.ws
    val p = b.provider

    test("branches: names by the template") {
        val plain = GitStyle.DEFAULT
        val team = GitStyle("", "{type}/{task}-{slug}", GitStyle.TASK, "", false, "")
        same("feature/SHOP-7-oplata-kartoy", BranchNames.nameFor("SHOP-7 Оплата картой", team))
        same(
            "bugfix/SHOP-8-pustaya-korzina",
            BranchNames.nameFor("fix shop-8: пустая корзина!", team),
        )
        same("feature/new-cart", BranchNames.nameFor("New cart", team))
        yes(
            BranchNames.lacksTask("New cart", team) &&
                !BranchNames.lacksTask("SHOP-7 cart", team) &&
                !BranchNames.lacksTask("x", plain)
        )
        same("feature/SHOP-9", BranchNames.nameFor("SHOP-9", team))
        same("release/1.2", BranchNames.nameFor("release/1.2", team))
        same("novaya-korzina", BranchNames.nameFor(" новая  корзина ", plain))
        same("a-b/c", BranchNames.nameFor("-a..~^: b//.c.lock", plain).replace("a.-b", "a-b"))
        same("", BranchNames.nameFor("  ", team))
        val d = Files.createTempDirectory("names")
        sh(d, "git", "init", "-q")
        for (t in
            listOf(
                "a?b*c[",
                "x@{y",
                "...",
                "a/.b/",
                "щука ёж",
                "tail.lock",
                "--force",
                "a\\b",
                "a. b",
                "x/",
                "-",
            )) {
            val name = BranchNames.nameFor(t, plain)
            if (name.isNotEmpty()) sh(d, "git", "check-ref-format", "--branch", name)
        }
    }

    test("branches: what Digital Agent has put aside is found too") {
        for (name in listOf("yuphy", "digital-agent")) {
            yes(BranchReader.isPutAside("$name: main", "main"))
            yes(!BranchReader.isPutAside("$name: main-2", "main"))
        }
        yes(!BranchReader.isPutAside("WIP on main: 1234567 text", "main"))
    }

    test("branches: the list, going, creating, uncommitted changes, servers, merging, deleting") {
        val root = Files.createTempDirectory("agent-branches").toRealPath()
        val server = root.resolve("server.git")
        sh(root, "git", "init", "-q", "--bare", "-b", "main", "server.git")
        fun setup(d: Path) {
            sh(d, "git", "config", "user.email", "a@b.c")
            sh(d, "git", "config", "user.name", "Аня")
        }
        sh(root, "git", "clone", "-q", server.toString(), "mine")
        val d = root.resolve("mine")
        setup(d)
        fun write(at: Path, name: String, text: String) = Files.writeString(at.resolve(name), text)
        fun commit(at: Path, text: String) {
            sh(at, "git", "add", "-A")
            sh(at, "git", "commit", "-q", "-m", text)
        }
        write(d, "Cart.java", "one\n")
        commit(d, "start")
        sh(d, "git", "push", "-q", "-u", "origin", "HEAD:main")
        sh(d, "git", "push", "-q", "origin", "main:release/1.0")
        sh(root, "git", "clone", "-q", server.toString(), "other")
        val o = root.resolve("other")
        setup(o)

        val w = b.workspace(d)
        b.settings.update { it.copy(gitProjects = it.gitProjects + w.project.key()) }
        val br = w.branches
        onUi { w.load() }
        fun ready(what: String = "work") {
            waitFor(what) { br.doing == null }
            Thread.sleep(330) // the state of the repository is read a moment later
            waitFor("$what: state") { w.commits.tree != null && br.list != null }
        }
        fun now() = sh(d, "git", "branch", "--show-current").trim()
        onUi { br.refresh() }
        ready()
        same(
            listOf("main", "origin/main", "origin/release/1.0"),
            onUi { br.list!!.map { it.name }.sorted() },
        )
        val main = onUi { br.current!! }
        same(
            listOf("main", "origin/main", "start", "Аня"),
            listOf(main.name, main.upstream, main.subject, main.author),
        )
        waitFor("upstream: " + "origin/main") { w.commits.tree!!.upstream == "origin/main" }
        fun find(name: String) = onUi { named(br, name) }

        // a branch of the server gets a local one, and git knows where it came from
        onUi { br.go(named(br, "origin/release/1.0")) }
        ready("going")
        same("release/1.0", now())
        same("origin/release/1.0", onUi { br.current!!.upstream })
        onUi { br.go(named(br, "main")) }
        ready()
        same("main", now())

        // a new branch takes uncommitted changes along
        write(d, "Cart.java", "one\nmine\n")
        onUi { br.create("feature/a", null) }
        ready()
        same("feature/a", now())
        same("one\nmine\n", Files.readString(d.resolve("Cart.java")))
        waitFor("changes: " + 1) { w.commits.tree!!.changes.size == 1 }
        onUi { br.create("feature/a", null) }
        ready()
        yes(onUi { br.problem!! }.contains("already"), onUi { br.problem }.toString())
        onUi { br.create("bad name", null) }
        ready()
        yes(onUi { br.problem!! }.contains("cannot have such a name"))
        same("feature/a", now())
        commit(d, "mine")

        // changes in the way: put aside, taken along, put aside and lost to nobody
        write(d, "Cart.java", "one\nmine\nmore\n")
        write(d, "fresh.txt", "new\n")
        onUi { br.go(named(br, "main")) }
        ready()
        val stuck =
            onUi { br.question } as? BranchQuestion.Stuck
                ?: throw AssertionError("no question: " + onUi { br.problem })
        same("feature/a", now())
        onUi { br.stuck(stuck, false) }
        ready()
        same("main", now())
        same("one\n", Files.readString(d.resolve("Cart.java")))
        yes(!Files.exists(d.resolve("fresh.txt")))
        same(null, onUi { br.shelved })
        onUi { br.delete(named(br, "feature/a")) }
        ready()
        yes(onUi { br.problem!! }.contains("put aside"))
        onUi { br.go(named(br, "feature/a")) }
        ready()
        yes(onUi { br.shelved } != null, "the shelf is not shown")
        onUi { br.unshelve() }
        ready()
        same("one\nmine\nmore\n", Files.readString(d.resolve("Cart.java")))
        yes(Files.exists(d.resolve("fresh.txt")) && onUi { br.shelved } == null)
        onUi { br.go(named(br, "main")) }
        ready()
        onUi { br.stuck(br.question as BranchQuestion.Stuck, true) }
        ready()
        same("main", now())
        yes(
            onUi { br.problem!! }.contains("did not fit") ||
                onUi { br.problem!! }.contains("do not fit"),
            onUi { br.problem }.toString(),
        )
        waitFor("the state of git") { w.commits.tree!!.changes.any { it.isConflict } }
        yes(sh(d, "git", "stash", "list").isNotBlank(), "git must keep what it could not put back")
        sh(d, "git", "reset", "-q", "--hard")
        sh(d, "git", "clean", "-qfd")
        sh(d, "git", "stash", "clear")

        // the server: a push shows the commits first and goes under the name of the branch
        onUi { br.go(named(br, "feature/a")) }
        ready()
        onUi { br.sync.push() }
        ready()
        val push = onUi { br.question } as BranchQuestion.Push
        same(
            listOf("origin", "feature/a", "[mine]", "1", "true"),
            listOf(
                push.server,
                push.branch,
                push.commits.toString(),
                push.total.toString(),
                push.fresh.toString(),
            ),
        )
        onUi { br.sync.push(push) }
        ready()
        same(null, onUi { br.problem })
        same("mine", sh(server, "git", "log", "-1", "--format=%s", "feature/a").trim())
        same("origin/feature/a", onUi { br.current!!.upstream })
        onUi { br.sync.push() }
        ready()
        yes(onUi { br.done!! }.contains("everything already"))
        sh(d, "git", "switch", "-q", "-c", "feature/b", "origin/main") // follows main of the server
        write(d, "b.txt", "b\n")
        commit(d, "b")
        onUi { br.refresh() }
        ready()
        onUi { br.sync.push() }
        ready()
        onUi { br.sync.push(br.question as BranchQuestion.Push) }
        ready()
        same("start", sh(server, "git", "log", "-1", "--format=%s", "main").trim())
        same("b", sh(server, "git", "log", "-1", "--format=%s", "feature/b").trim())
        same("origin/feature/b", onUi { br.current!!.upstream })

        // somebody else has pushed: update, refusal, two sides
        sh(o, "git", "fetch", "-q")
        sh(o, "git", "switch", "-q", "feature/b")
        write(o, "theirs.txt", "1\n")
        commit(o, "theirs 1")
        sh(o, "git", "push", "-q")
        write(d, "b.txt", "changed\n")
        onUi { br.sync.update() }
        ready()
        same(null, onUi { br.problem })
        yes(Files.exists(d.resolve("theirs.txt")))
        same("changed\n", Files.readString(d.resolve("b.txt")))
        commit(d, "mine 2")
        write(o, "theirs.txt", "2\n")
        commit(o, "theirs 2")
        sh(o, "git", "push", "-q")
        onUi {
            br.refresh()
            w.commits.refresh()
        }
        ready()
        same(1, onUi { br.current!!.ahead })
        waitFor("ahead: " + 1) { w.commits.tree!!.ahead == 1 }
        onUi { br.sync.push() }
        ready()
        onUi { br.sync.push(br.question as BranchQuestion.Push) }
        ready()
        yes(onUi { br.outdated }, onUi { br.problem }.toString())
        same(1, onUi { br.current!!.behind })
        waitFor("behind: " + 1) { w.commits.tree!!.behind == 1 }
        write(d, "dirty.txt", "untracked\n")
        write(d, "b.txt", "dirty\n")
        onUi { br.sync.update() }
        ready()
        val two =
            onUi { br.question } as? BranchQuestion.Diverged
                ?: throw AssertionError("no question: ${onUi { br.problem }} ${onUi { br.done }}")
        same(listOf(1, 1), listOf(two.ahead, two.behind))
        onUi { br.sync.diverged(two, true) }
        ready()
        same(null, onUi { br.problem })
        same("mine 2\ntheirs 2", sh(d, "git", "log", "-2", "--format=%s").trim())
        same("dirty\n", Files.readString(d.resolve("b.txt")))
        same("2\n", Files.readString(d.resolve("theirs.txt")))
        sh(d, "git", "checkout", "-q", "--", "b.txt")
        Files.delete(d.resolve("dirty.txt"))
        onUi { br.sync.push() }
        ready()
        onUi { br.sync.push(br.question as BranchQuestion.Push) }
        ready()
        same("mine 2", sh(server, "git", "log", "-1", "--format=%s", "feature/b").trim())

        // a merge with a conflict: cancelled, then finished
        write(d, "Cart.java", "one\nfrom b\n")
        commit(d, "b cart")
        onUi { br.refresh() }
        ready()
        onUi { br.merge(named(br, "feature/a")) }
        ready()
        waitFor("going: " + "merge") { w.commits.tree!!.going == "merge" }
        yes(onUi { br.problem!! }.contains("1 file"), onUi { br.problem }.toString())
        onUi { br.go(named(br, "main")) }
        ready()
        yes(
            onUi { br.question } == null && onUi { br.problem } != null,
            "a conflict must not be put aside",
        )
        onUi { br.proceed("merge") }
        ready()
        yes(onUi { br.problem!! }.contains("Cart.java"), "marks of the conflict were not noticed")
        onUi { br.askToAbort("merge") }
        onUi { br.abort(br.question as BranchQuestion.Abort) }
        ready()
        waitFor("going: " + null) { w.commits.tree!!.going == null }
        same("one\nfrom b\n", Files.readString(d.resolve("Cart.java")))
        onUi { br.merge(named(br, "feature/a")) }
        ready()
        write(d, "Cart.java", "one\nmine\nfrom b\n")
        onUi { br.proceed("merge") }
        ready()
        same(null, onUi { br.problem })
        waitFor("going: " + null) { w.commits.tree!!.going == null }
        yes(sh(d, "git", "log", "-1", "--format=%s").startsWith("Merge branch 'feature/a'"))
        same("", sh(d, "git", "status", "--porcelain"))

        // a rebase that stops at a conflict goes on after it
        sh(d, "git", "switch", "-q", "-c", "side", "main")
        write(d, "Cart.java", "one\nside\n")
        commit(d, "side")
        sh(d, "git", "branch", "-q", "--set-upstream-to=feature/a")
        sh(d, "git", "config", "pull.rebase", "true")
        onUi { br.refresh() }
        ready()
        onUi { br.sync.update() }
        ready()
        waitFor("going: " + "rebase") { w.commits.tree!!.going == "rebase" }
        write(d, "Cart.java", "one\nmine\nside\n")
        onUi { br.proceed("rebase") }
        ready()
        same(null, onUi { br.problem })
        same("side", now())
        same("side\nmine", sh(d, "git", "log", "-2", "--format=%s").trim())

        // renaming, deleting with a warning, bringing back
        onUi { br.rename(br.current!!, "side/new") }
        ready()
        same("side/new", now())
        onUi { br.go(named(br, "main")) }
        ready()
        onUi { br.delete(named(br, "side/new")) }
        ready()
        same(1, onUi { (br.question as BranchQuestion.Delete).lost })
        onUi { br.delete(br.question as BranchQuestion.Delete) }
        ready()
        yes(onUi { br.list!!.none { it.name == "side/new" } })
        onUi { br.restore() }
        ready()
        same("side", sh(d, "git", "log", "-1", "--format=%s", "side/new").trim())
        same(null, onUi { br.deleted })
        onUi { br.delete(named(br, "feature/a")) }
        ready()
        same(0, onUi { (br.question as BranchQuestion.Delete).lost })

        // the server is not there; a branch is open in another folder; the head is not on a branch
        sh(d, "git", "remote", "set-url", "origin", root.resolve("nowhere.git").toString())
        onUi { br.sync.fetch() }
        ready()
        yes(
            onUi { br.problem!! }.contains("does not appear to be a git repository") ||
                onUi { br.problem!! }.contains("does not exist"),
            onUi { br.problem }.toString(),
        )
        sh(d, "git", "worktree", "add", "-q", root.resolve("tree").toString(), "feature/b")
        onUi { br.refresh() }
        ready()
        yes(find("feature/b").elsewhere && !find("main").elsewhere)
        onUi { br.go(named(br, "feature/b")) }
        ready()
        yes(onUi { br.problem } != null && now() == "main")
        sh(d, "git", "switch", "-q", "--detach")
        onUi {
            br.refresh()
            w.commits.refresh()
        }
        ready()
        same(null, onUi { br.current })
        waitFor("branch: " + "") { w.commits.tree!!.branch == "" }
        onUi { br.create("from-nowhere", null) }
        ready()
        same("from-nowhere", now())
        onUi { w.dispose() }
    }

    test("branches: a chat remembers its branch, an agent at work keeps the files") {
        val root = Files.createTempDirectory("agent-chat-branch").toRealPath()
        sh(root, "git", "init", "-q", "-b", "main")
        sh(root, "git", "config", "user.email", "a@b.c")
        sh(root, "git", "config", "user.name", "T")
        Files.writeString(root.resolve("a.txt"), "a\n")
        sh(root, "git", "add", "-A")
        sh(root, "git", "commit", "-q", "-m", "a")
        sh(root, "git", "branch", "two")
        val w = b.workspace(root)
        b.settings.update { it.copy(gitProjects = it.gitProjects + w.project.key()) }
        onUi {
            w.load()
            w.branches.refresh()
        }
        waitFor("state") { w.commits.tree != null && w.branches.list != null }
        p.then(FakeProvider.text("first"))
        onUi { w.answers.submit("one") }
        waitFor("answer") { !w.answers.busy }
        same("main", onUi { w.chat!!.branch })
        val asked = p.requests.size
        p.then(
            FakeProvider.Answer { ex, r ->
                Thread.sleep(700)
                FakeProvider.text("slow").send(ex, r)
            }
        )
        onUi { w.answers.submit("slow one") }
        onUi { w.branches.go(named(w.branches, "two")) }
        yes(onUi { w.branches.problem!! }.contains("agent is working"))
        waitFor("answer") { !w.answers.busy }
        yes(p.requests.size > asked)
        onUi { w.branches.go(named(w.branches, "two")) }
        waitFor("going") { w.commits.tree?.branch == "two" }
        p.then(FakeProvider.text("second"))
        onUi { w.answers.submit("where are we?") }
        waitFor("answer") { !w.answers.busy }
        val last = p.last().getAsJsonArray("messages").last().asJsonObject.get("content").asString
        yes(
            last.startsWith("(The project is on the branch two now, it was on main before.") &&
                last.endsWith("where are we?"),
            last,
        )
        same("where are we?", onUi { w.chat!!.messages[w.chat!!.messages.size - 2].text })
        same("two", onUi { w.chat!!.branch })
        onUi { w.dispose() }
    }
}
