// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import java.nio.file.Path
import java.util.Random
import java.util.concurrent.CompletableFuture
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.common.text
import yuphy.desktop.domain.git.BranchKind
import yuphy.desktop.domain.git.BranchQuestion
import yuphy.desktop.domain.git.BranchRole
import yuphy.desktop.domain.git.BranchingScheme
import yuphy.desktop.domain.git.Commit
import yuphy.desktop.domain.git.CommitGraph
import yuphy.desktop.domain.git.FinishPlan
import yuphy.desktop.domain.git.GraphRow
import yuphy.desktop.domain.git.GraphSegment
import yuphy.desktop.domain.git.RefLabel
import yuphy.desktop.domain.git.ReviewPage
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.named
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.sh
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.git.GitStyle

/** Every line of a picture goes on in the next row, and no two different lines share a place. */
private fun checkGraph(rows: List<GraphRow>, lanes: Int) {
    fun down(r: GraphRow) =
        r.segments.filter { it.way != GraphSegment.Way.TOP }.map { it.to }.toSet()
    fun up(r: GraphRow) =
        r.segments.filter { it.way != GraphSegment.Way.BOTTOM }.map { it.from }.toSet()
    rows.zipWithNext().forEachIndexed { i, (x, y) -> same(i to down(x), i to up(y)) }
    for (r in rows) {
        yes(r.lane in 0 until lanes)
        for (s in r.segments) when (s.way) {
            GraphSegment.Way.TOP -> same(r.lane, s.to)
            GraphSegment.Way.BOTTOM -> same(r.lane, s.from)
            GraphSegment.Way.PASS ->
                yes(
                    s.from == s.to && s.from != r.lane,
                    "a line goes through a commit it has nothing to do with: ${r.commit.hash}",
                )
        }
        // one lane, one color
        for (lane in 0 until lanes) yes(
            r.segments
                .filter { it.way != GraphSegment.Way.BOTTOM && it.from == lane }
                .map { it.role }
                .distinct()
                .size <= 1,
            "two lines in lane $lane at ${r.commit.hash}",
        )
    }
}

internal fun gitFlowTests(b: Bench) {
    val ws = b.ws
    val p = b.provider

    test("git flow: addresses of servers") {
        same("https://github.com/me/shop", ReviewPage.repository("git@github.com:me/shop.git"))
        same(
            "https://gitlab.example.com/a/b/shop",
            ReviewPage.repository("ssh://git@gitlab.example.com:2222/a/b/shop.git"),
        )
        same(
            "https://gitlab.example.com:8443/a/shop",
            ReviewPage.repository("https://me:secret@gitlab.example.com:8443/a/shop.git/"),
        )
        for (x in
            listOf(
                "/srv/shop.git",
                "C:\\work\\shop.git",
                "C:/work/shop.git",
                "../shop",
                "file:///srv/shop.git",
                "",
            )) same(null, ReviewPage.repository(x))
        same(
            "https://github.com/me/shop/compare/develop...feature/PAY-7-%D0%BE?expand=1",
            ReviewPage.request("https://github.com/me/shop", "feature/PAY-7-о", "develop", ""),
        )
        same(
            "https://git.co.ru/a/shop/-/merge_requests/new?merge_request%5Bsource_branch%5D=feature%2Fx&merge_request%5Btarget_branch%5D=develop",
            ReviewPage.request(
                "https://git.co.ru/a/shop",
                "feature/x",
                "develop",
                "remote: To create a merge request:\nremote:   https://git.co.ru/a/shop/-/merge_requests/new?x=1",
            ),
        )
        same(
            "https://code.co.ru/a/shop/pulls/new/x",
            ReviewPage.request(
                "https://code.co.ru/a/shop",
                "x",
                "main",
                "remote: https://evil.example/x\nremote:   https://code.co.ru/a/shop/pulls/new/x  ",
            ),
        )
        same(
            null,
            ReviewPage.request(
                "https://code.co.ru/a/shop",
                "x",
                "main",
                "remote: https://evil.example/x",
            ),
        )
        same(null, ReviewPage.request(null, "x", "main", ""))
    }

    test("git flow: from a feature to a release and a hotfix, conflicts, servers, the picture") {
        val root = Files.createTempDirectory("agent-flow").toRealPath()
        sh(root, "git", "init", "-q", "--bare", "-b", "main", "server.git")
        fun setup(d: Path) {
            sh(d, "git", "config", "user.email", "a@b.c")
            sh(d, "git", "config", "user.name", "T")
            sh(d, "git", "config", "commit.gpgsign", "false")
        }
        sh(root, "git", "clone", "-q", root.resolve("server.git").toString(), "mine")
        val d = root.resolve("mine")
        setup(d)
        var clock = 1_700_000_000L
        fun commit(at: Path, name: String, text: String, what: String) {
            Files.writeString(at.resolve(name), text)
            sh(at, "git", "add", "-A")
            clock += 60
            val pb =
                ProcessBuilder("git", "commit", "-q", "-m", what)
                    .directory(at.toFile())
                    .redirectErrorStream(true)
            pb.environment()["GIT_COMMITTER_DATE"] = "$clock +0000"
            val pr = pb.start()
            val t = String(pr.inputStream.readBytes())
            if (pr.waitFor() != 0) throw AssertionError(t)
        }
        val w = b.workspace(d)
        b.settings.update { it.copy(gitProjects = it.gitProjects + w.project.key()) }
        val f = w.gitFlow
        val br = w.branches
        onUi { w.load() }
        waitFor("state") { w.commits.tree != null }
        onUi { w.showGitFlow() }
        waitFor("an empty repository") { f.state != null }
        same(0, f.state!!.rows.size)
        onUi { f.enable("develop") }
        waitFor("told") { br.doing == null }
        yes("commit" in br.problem!!, br.problem!!)

        commit(d, "a.txt", "1\n2\n3\n", "start")
        sh(d, "git", "push", "-q", "-u", "origin", "HEAD:main")
        fun fresh() {
            onUi { br.refresh() }
            val old = f.state
            onUi { f.refresh() }
            waitFor("fresh") { br.doing == null && f.state !== old }
            Thread.sleep(350)
        }
        fun act(what: String, go: () -> Unit): Branches {
            onUi { go() }
            waitFor(what, 40) { br.doing == null }
            fresh()
            return br
        }
        fun now() = sh(d, "git", "branch", "--show-current").trim()
        fresh()
        same(
            "main  1.0.0 v",
            f.state!!.let { "${it.scheme.main} ${it.scheme.develop} ${it.next} ${it.scheme.tag}" },
        )
        same(
            "feature/PAY-1-oplata",
            f.name(BranchKind.FEATURE, "feature/PAY-1-oplata", GitStyle.DEFAULT),
        )

        // without a branch for development features go from the main one and back
        act("begin") { f.begin(BranchKind.FEATURE, "feature/simple") }
        same("feature/simple", now())
        act("finish") { f.finish.prepare() }
        same(listOf("main"), (br.question as BranchQuestion.Finish).plan.into)
        act("on") {
            br.forget()
            f.enable("develop")
        }
        same(null, br.problem)
        same("develop", f.state!!.scheme.develop)
        same("feature/", sh(d, "git", "config", "gitflow.prefix.feature").trim())

        // a feature
        val style = GitStyle("", "{type}/{task}-{slug}", GitStyle.TASK, "", false, "")
        same(
            "feature/PAY-7-oplata-kartoy",
            f.name(BranchKind.FEATURE, "PAY-7 Оплата картой", style),
        )
        same("hotfix/1.0.1", f.name(BranchKind.HOTFIX, "v1.0.1", style))
        same("hotfix/PAY-9-padaet", f.name(BranchKind.HOTFIX, "PAY-9 падает", style))
        same("release/1.0.0", f.name(BranchKind.RELEASE, "1.0.0", style))
        val tickets =
            GitStyle("[{task}]: {message}", "{type}/{task}", """\[([A-Z]+-\d+)\]""", "", false, "")
        for (input in
            listOf(
                "TASK-004",
                "[TASK-004]",
                "task-004",
                "feature/TASK-004",
                "TASK-004 details",
            )) same("feature/TASK-004", f.name(BranchKind.FEATURE, input, tickets))
        same("bugfix/TASK-004", f.name(BranchKind.BUGFIX, "TASK-004", tickets))
        for (input in listOf("TASK-", "TASK-004abc", "feature/", "feature", "details")) same(
            "",
            f.name(BranchKind.FEATURE, input, tickets),
        )
        val fixed = GitStyle("", "feature/{task}", "^PAY-[0-9]+$", "", false, "")
        same("bugfix/PAY-7", f.name(BranchKind.BUGFIX, "PAY-7", fixed))
        same("", f.name(BranchKind.BUGFIX, "TASK-004", fixed))
        same("feature/new-cart", f.name(BranchKind.FEATURE, "new cart", style))
        Files.writeString(d.resolve("draft.txt"), "mine\n") // uncommitted work goes along
        act("begin") { f.begin(BranchKind.FEATURE, "feature/PAY-7-card") }
        same("feature/PAY-7-card" to null, now() to br.problem)
        commit(d, "card.txt", "card\n", "PAY-7 card")
        commit(d, "a.txt", "1\n2\nthree\n", "PAY-7 three")
        fresh()
        same("FEATURE 2 0", f.state!!.let { "${it.kind} ${it.own} ${it.late}" })
        act("develop goes to the server") { f.finish.prepare() }
        val ask = br.question as BranchQuestion.Finish
        same(
            "feature feature/PAY-7-card [develop]  2 true",
            ask.plan.let {
                "${it.kind} ${it.branch} ${it.into} ${it.tag} ${ask.commits} ${ask.request}"
            },
        )
        Files.writeString(d.resolve("a.txt"), "dirty\n")
        act("finish") { f.finish.carryOut(ask.plan) }
        yes("a.txt" in br.problem!! && now() == "feature/PAY-7-card", br.problem!!)
        sh(d, "git", "checkout", "-q", "a.txt")

        // somebody has changed the same line in develop meanwhile
        sh(d, "git", "push", "-q", "origin", "develop")
        sh(
            root,
            "git",
            "clone",
            "-q",
            "-b",
            "develop",
            root.resolve("server.git").toString(),
            "other",
        )
        val o = root.resolve("other")
        setup(o)
        commit(o, "a.txt", "1\n2\ndrei\n", "drei")
        sh(o, "git", "push", "-q")
        act("finish") { f.finish.carryOut(ask.plan) }
        yes("fit together" in br.problem!!, br.problem!!)
        same("develop" to "feature/PAY-7-card", now() to f.state!!.plan!!.branch)
        act("too early") { f.finish.goOn() }
        yes("resolve" in br.problem!!, br.problem!!)
        Files.writeString(d.resolve("a.txt"), "1\n2\nthree drei\n")
        act("the merge") { br.proceed("merge") }
        same(null, br.problem)
        act("the rest") { f.finish.goOn() }
        same(null, br.problem)
        val send = br.question as BranchQuestion.Send
        same("origin [develop]  ", "${send.server} ${send.branches} ${send.tag} ${send.gone}")
        same("develop" to null, now() to f.state!!.plan)
        same(
            "develop main",
            sh(d, "git", "for-each-ref", "--format=%(refname:short)", "refs/heads")
                .lines()
                .filter { it.isNotEmpty() && it != "feature/simple" }
                .joinToString(" "),
        )
        same("feature/PAY-7-card", br.deleted!!.first)
        act("send") { f.finish.send(send, false) }
        same(null, br.problem)
        same(
            sh(d, "git", "rev-parse", "develop"),
            sh(d, "git", "ls-remote", "origin", "refs/heads/develop").substringBefore('\t') + "\n",
        )

        // a release with a tag; the draft that git does not know is no obstacle
        act("begin") { f.begin(BranchKind.RELEASE, "release/1.0.0") }
        commit(d, "version.txt", "1.0.0\n", "Version 1.0.0")
        act("a hotfix while a release is open") { br.go(named(br, "main")) }
        act("begin") { f.begin(BranchKind.HOTFIX, "hotfix/0.9.1") }
        same("release/1.0.0", f.state!!.release)
        commit(d, "fix.txt", "fix\n", "Fix")
        sh(d, "git", "push", "-q", "-u", "origin", "hotfix/0.9.1")
        act("finish") { f.finish.prepare() }
        same(
            "[main, release/1.0.0] v0.9.1",
            (br.question as BranchQuestion.Finish).plan.let { "${it.into} ${it.tag}" },
        )
        act("finish") { f.finish.carryOut((br.question as BranchQuestion.Finish).plan) }
        same(null, br.problem)
        same("release/1.0.0", now())
        same("hotfix/0.9.1", (br.question as BranchQuestion.Send).gone)
        act("send") { f.finish.send(br.question as BranchQuestion.Send, true) }
        same(null, br.problem)
        same("", sh(d, "git", "ls-remote", "origin", "refs/heads/hotfix/*"))
        yes(sh(d, "git", "ls-remote", "--tags", "origin").contains("refs/tags/v0.9.1"))
        yes(Files.exists(d.resolve("fix.txt")))
        act("finish") { f.finish.prepare() }
        same(
            "[main, develop] v1.0.0",
            (br.question as BranchQuestion.Finish).plan.let { "${it.into} ${it.tag}" },
        )
        act("finish") { f.finish.carryOut((br.question as BranchQuestion.Finish).plan) }
        same(null, br.problem)
        same("develop", now())
        same("v1.0.0", sh(d, "git", "describe", "--tags", "--abbrev=0", "develop").trim())
        same("tag", sh(d, "git", "cat-file", "-t", "v1.0.0").trim())
        same("1.1.0 1.0.1", f.state!!.let { "${it.next} ${it.patch}" })
        same("mine\n", Files.readString(d.resolve("draft.txt")))
        act("later") { br.forget() }
        // the version is taken
        act("begin") { f.begin(BranchKind.RELEASE, "release/0.9.1") }
        commit(d, "x.txt", "x\n", "x")
        act("finish") { f.finish.prepare() }
        act("finish") { f.finish.carryOut((br.question as BranchQuestion.Finish).plan) }
        yes("v0.9.1" in br.problem!! && now() == "release/0.9.1", br.problem!!)
        act("news of develop") {
            br.forget()
            f.catchUp()
        }
        same(null, br.problem)

        // a protected branch: the work goes to the server, and its page opens there
        act("request") { f.finish.request(FinishPlan("release", "release/0.9.1", listOf("main"))) }
        same(null, br.problem)
        yes(sh(d, "git", "ls-remote", "origin", "refs/heads/release/0.9.1").isNotBlank())

        // the server is away
        sh(root, "mv", "server.git", "gone.git")
        act("begin") { f.begin(BranchKind.FEATURE, "feature/offline") }
        same(null, br.problem)
        yes(now() == "feature/offline" && "did not answer" in br.done!!, br.done ?: "")

        // the picture
        val g = f.state!!
        same(0, g.rows.first { r -> r.marks.any { it.name == "main" } }.lane)
        same(1, g.rows.first { r -> r.marks.any { it.name == "develop" } }.lane)
        same(
            RefLabel.Type.HERE,
            g.rows.flatMap { it.marks }.first { it.name == "feature/offline" }.type,
        )
        val merged = g.rows.first { it.commit.subject == "PAY-7 card" }
        same(BranchRole.FEATURE, merged.role) // the branch is deleted, its line is known
        yes(merged.lane >= 2, "${merged.lane}")
        checkGraph(g.rows, g.lanes)
        val look = CompletableFuture<GitFlow.CommitDetails>()
        onUi {
            f.details(
                g.rows
                    .first { it.commit.subject.startsWith("Merge branch 'hotfix/0.9.1' into main") }
                    .commit
            ) {
                look.complete(it)
            }
        }
        same(listOf("fix.txt"), look.get().files.map { it.path })
        yes(look.get().files[0].isNew)
        onUi { w.compare(look.get(), look.get().files[0]) }
        waitFor("a file of a commit") {
            w.editor.current is Tab.Versions && w.editor.content(w.editor.current!!) != null
        }
        same(
            "fix",
            onUi { w.editor.content(w.editor.current!!)!!.rows.first { it.kind() == '+' }.text() },
        )
        onUi { w.dispose() }
    }

    test("git flow: random histories are drawn without gaps") {
        val r = Random(7)
        for (n in 1..300) {
            val commits = ArrayList<Commit>()
            val size = 1 + r.nextInt(60)
            for (i in 0 until size) {
                val parents = LinkedHashSet<Int>()
                if (i < size - 1)
                    repeat(if (r.nextInt(12) == 0) 0 else if (r.nextInt(3) == 0) 2 else 1) {
                        parents.add(minOf(size + 2, i + 1 + r.nextInt(6)))
                    }
                val refs =
                    when (r.nextInt(9)) {
                        0 -> listOf("refs/heads/feature/f$i")
                        1 -> listOf("refs/remotes/origin/x$i", "tag: refs/tags/v$i")
                        else -> emptyList()
                    } +
                        (if (i == 3) listOf("HEAD -> refs/heads/main") else emptyList()) +
                        if (i == 1) listOf("refs/heads/develop") else emptyList()
                commits.add(
                    Commit(
                        "c$i",
                        parents.map { "c$it" },
                        0,
                        "",
                        refs,
                        if (parents.size > 1) "Merge branch 'release/$i' into develop" else "s",
                    )
                )
            }
            val (rows, lanes) =
                CommitGraph.build(
                    commits,
                    BranchingScheme(
                        "main",
                        "develop",
                        BranchKind.entries.associateWith { it.id + "/" },
                        "v",
                    ),
                    "main",
                )
            try {
                checkGraph(rows, lanes)
            } catch (e: Throwable) {
                println(
                    rows.joinToString("\n") { r ->
                        "${r.commit.hash} <- ${r.commit.parents} lane ${r.lane} ${r.role} ${r.marks.map { it.name }} ${r.segments}"
                    }
                )
                throw e
            }
        }
    }
}
