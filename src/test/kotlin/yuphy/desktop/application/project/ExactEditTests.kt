// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.tasks.scenario
import yuphy.engine.api.Access
import yuphy.engine.common.Cancel
import yuphy.engine.testing.FakeProvider

private fun invalid(body: () -> Unit) {
    yes(runCatching(body).isFailure)
}

private const val old = "return Math.min(size, 100);"
private const val replacement = "return size <= 0 ? 20 : Math.min(size, 100);"

private fun EditEnvelope.answer(value: String = replacement) = "$begin\n$value\n$end"

internal fun exactEditTests() {
    test(
        "An alias of the startup home permits undo but redirection inside the journal is refused"
    ) {
        scenario {
            val base = Files.createTempDirectory("home alias ").toRealPath()
            val alias = base.resolve("alias")
            fun link(path: java.nio.file.Path, target: java.nio.file.Path) {
                if (WINDOWS)
                    sh(
                        path.parent,
                        "cmd.exe",
                        "/d",
                        "/c",
                        "mklink",
                        "/J",
                        path.fileName.toString(),
                        target.toString(),
                    )
                else Files.createSymbolicLink(path, target)
            }
            link(alias, fixture.app.home.toRealPath())
            try {
                val app =
                    object : AppServices by fixture.app {
                        override val home = alias

                        override fun dataDir() = home.resolve("chats")
                    }
                val tree = EditTree(app, task, Cancel())
                val revision = tree.base(approve())
                val source = tree.image("Example.kt")
                val book = EditLedger(app, task, Cancel(), { true })
                val project = app.dataDir().resolve(app.projects.describe(task.origin).key())
                val undo = project.resolve("code-undo")
                val outside = Files.createDirectory(base.resolve("other"))
                link(undo, outside)
                try {
                    invalid { book.inspect() }
                    yes(Files.list(outside).use { it.findAny().isEmpty })
                } finally {
                    Files.delete(undo)
                }
                val receipt =
                    book.install(
                        revision,
                        "AC-01",
                        listOf(EditPiece(source, "changed".toByteArray(), "diff")),
                        Access.ASK,
                    )
                same(EditState.CHANGED, receipt.states.values.single())
                same(EditState.RESTORED, book.undo(receipt, Access.ASK).states.values.single())
                yes(source.bytes.contentEquals(Files.readAllBytes(task.dir.resolve("Example.kt"))))
            } finally {
                Files.delete(alias)
            }
        }
    }
    test(
        "Exact edits preserve mixed EOL, BOM, Cyrillic and final newline without an encoding fallback"
    ) {
        for (encoding in listOf(Charsets.UTF_8, charset("windows-1251"))) for (eol in
            listOf("", "\n", "\r\n")) {
            val bom = if (encoding == Charsets.UTF_8) "\uFEFF" else ""
            val text = bom + "// Кириллица\r\n  " + old + "\nkeep\r\nlast" + eol
            val src = ExactSource(text.toByteArray(encoding), 2, 2)
            same("  " + old, src.selection)
            fun edit(after: String) = src.apply(listOf(Replacement("F1", "V2", old, after)))
            yes(
                edit(replacement)
                    .contentEquals(text.replace(old, replacement).toByteArray(encoding))
            )
            if (encoding != Charsets.UTF_8) invalid { edit("return 漢;") }
        }
        val src = ExactSource("aaaa ccc\r\n123\n".toByteArray(), 1, 1)
        fun piece(a: String, b: String) = Replacement("F1", "V1", a, b)
        invalid { src.apply(listOf(piece("aaa", "xx"))) }
        invalid { src.apply(listOf(piece("123", "xx"))) }
        invalid { src.apply(listOf(piece("aaaa ", "z"), piece(" ccc", "b"))) }
        invalid { src.apply(listOf(piece("ccc", "x"), piece("ccc", "x"))) }
        same("y x\r\n123\n", String(src.apply(listOf(piece("ccc", "x"), piece("aaaa", "y")))))
    }
    test("One format per attempt, exact field types, markers and a complete response only") {
        val v2 = EditBlock("F1", "V2", 2, old)
        val token = EditEnvelope(EditFormat.MARKERS, listOf(v2))
        val next = EditEnvelope(EditFormat.MARKERS, listOf(v2.copy(version = "V3")))
        same(replacement, token.read(token.answer()).single().after)
        invalid { next.read(token.answer()) }
        invalid { token.read(token.answer(), false) }
        val json = EditEnvelope(EditFormat.JSON, listOf(v2))
        val row = Replacement("F1", "V2", old, replacement)
        val body = Gson().toJson(mapOf("step" to json.step, "changes" to listOf(row)))
        same(row, json.read(body).single())
        for (bad in
            listOf(
                "NEED_CONTEXT",
                "",
                token.answer(old),
                token.answer(" "),
                token.answer() + "\n",
                " " + token.answer(),
                token.answer() + token.answer(),
                token.answer().dropLast(1),
                body,
                token.answer("a\nBEGIN_ACE_OTHER\nb"),
            )) {
            invalid { token.read(bad) }
        }
        for (bad in
            listOf(
                token.answer(),
                body.dropLast(1),
                body + body,
                body.replace("V2", "V3"),
                body.replace("F1", "F2"),
                body.replace(json.step, token.step),
                body.replace("\"F1\"", "1"),
                body.replace("\"F1\"", "\"F1\",\"file\":\"F1\""),
                body.replace("\"before\"", "\"other\""),
                body.replaceFirst("{", "{\"step\":\"z\","),
                body.replaceFirst("{", "{\"other\":1,"),
            )) {
            invalid { json.read(bad) }
        }
        invalid { token.read(token.answer("a\n".repeat(200))) }
    }
    test("Entry point, JUnit methods, interfaces, build scripts and test oracles stay protected") {
        for (path in
            listOf(
                "../a.kt",
                "setup.py",
                "jest.config.ts",
                "src/test/A.kt",
                "checks/FooTest.java",
                "build.gradle",
                "TASK.md",
                "a.spec.js",
                "src/.hidden/Code.kt",
            )) yes(!sourcePath(path), path)
        yes(sourcePath("Код проекта/Page.java"))
        fun allowed(text: String, line: Int) {
            ProtectedLines.checkLines(text, ExactSource(text.toByteArray(), line, line), text)
        }
        invalid { allowed("public static void main\n(String[] args) {\nint x = 2;", 3) }
        invalid { allowed("@Test\nvoid limits() {\nint x = 1;", 3) }
        invalid { allowed("void testBody() {\nint x = 2;", 2) }
        invalid { allowed("interface I {\nint f(int x);", 2) }
        invalid { allowed("public int f(\n int x\n) {", 2) }
        invalid { allowed("static void main() {\nnew Object() {\nint x = 2;", 3) }
        invalid { allowed("assertEquals(20, x);", 1) }
        allowed(
            "public static void main(String[] args) {\n}\nstatic int normalize(int size) {\n" + old,
            4,
        )
    }
    test(
        "An explicit assisted request yields one diff, one decision and a verified undo in the same worktree"
    ) {
        scenario {
            sh(task.dir, "git", "config", "core.autocrlf", "false")
            val file = task.dir.resolve("Размер окна.java")
            val source =
                "\uFEFFclass Limits {\r\nstatic int normalize(int size) {\n  " + old + "\r\n}\n}"
            Files.writeString(file, source)
            sh(task.dir, "git", "add", ".")
            sh(task.dir, "git", "commit", "-qm", "source")
            val revision =
                store.approve(
                    task,
                    Outline(
                        spec,
                        listOf(Resource("other", "review-only-value", Audience.REVIEW)),
                        assignment.worker,
                        team = "alone",
                    ),
                    null,
                    true,
                )
            val input =
                CodeRequest(
                    revision,
                    spec.criteria.single().id,
                    CodeScope("", file.fileName.toString(), 3),
                    CodingChoice(),
                    Recipients(assignment.worker),
                    Access.ASK,
                    Automation(),
                    null,
                    null,
                )
            var current = true
            fun session(request: CodeRequest = input) =
                EditSession(fixture.app, request, emptyMap(), Cancel()) { current }
            fun offer(request: CodeRequest = input): EditOffer {
                val plan = CodingPlanner(fixture.app, Cancel(), request, emptyMap()).preview()
                return session(request)
                    .prepare(plan, EditFormat.MARKERS, listOf(listOf(plan.context.target!!)))
            }
            val one = offer()
            yes(provider.requests.isEmpty())
            provider.then(FakeProvider.text(one.envelope.answer("  " + replacement)))
            val proposal = one.submit(session())
            same(1, one.calls)
            yes("review-only-value" !in provider.last().toString() && !provider.last().has("tools"))
            yes(proposal.diff.contains(replacement) && !proposal.diff.contains("BEGIN_ACE_"))
            same(source, Files.readString(file))
            invalid { one.submit(session()) }
            val report = proposal.apply(session(), proposal.diff)
            same(EditState.CHANGED, report.states.values.single())
            same(source.replace(old, replacement), Files.readString(file))
            invalid { proposal.apply(session(), proposal.diff) }
            fun ledger() = EditLedger(fixture.app, task, Cancel(), { true })
            same(report.states, ledger().inspect()!!.states)
            invalid { ledger().undo(report, Access.READ) }
            same(EditState.RESTORED, ledger().undo(report, Access.ASK).states.values.single())
            same(source, Files.readString(file))
            val pending = offer()
            val declined = pending.submit(session(), pending.envelope.answer())
            declined.reject()
            invalid { declined.apply(session(), declined.diff) }
            val stale = offer()
            val earlier = stale.submit(session(), stale.envelope.answer())
            current = false
            invalid { earlier.apply(session(), earlier.diff) }
            current = true
            val limited = input.copy(choice = CodingChoice(control = Control.RESTRICTED))
            val restricted = offer(limited)
            val viewOnly = restricted.submit(session(limited), restricted.envelope.answer())
            yes(!viewOnly.writable)
            invalid { viewOnly.apply(session(limited), viewOnly.diff) }
            val incomplete = offer()
            provider.then(FakeProvider.calls("Edit", "{}"))
            invalid { incomplete.submit(session()) }
            invalid { incomplete.submit(session()) }
            same(2, provider.requests.size)
            same(source, Files.readString(file))
            yes(!Files.exists(fixture.b.dir.resolve(file.fileName)))
        }
    }

    test(
        "A last-minute replacement with identical bytes or a tampered staged file defeats approval"
    ) {
        scenario {
            val file = task.dir.resolve("Example.kt")
            val oldBytes = Files.readAllBytes(file)
            val folder = Files.createTempDirectory(task.dir.parent, "stage")
            val storage = fixture.app.editorStorage
            fun swap(change: (java.nio.file.Path) -> Unit) {
                val refused =
                    storage.replaceChecked(
                        task.dir,
                        file,
                        oldBytes,
                        replacement.toByteArray(),
                        folder,
                        change,
                    )
                yes(refused != null && Files.readAllBytes(file).contentEquals(oldBytes))
            }
            swap {
                Files.move(file, folder.resolve("prior.kt"))
                Files.write(file, oldBytes)
            }
            swap { Files.writeString(it, "different") }
        }
    }

    test("Local edits stop on a changed index, HEAD, hard links and redirected directories") {
        scenario {
            val dir = task.dir
            val file = Files.writeString(dir.resolve("Limit.java"), old)
            sh(dir, "git", "add", ".")
            sh(dir, "git", "commit", "-qm", "source")
            val tree = EditTree(fixture.app, task, Cancel())
            val base = tree.base(approve())
            val original = tree.image("Limit.java")
            val alias = Files.createLink(dir.resolve("Alias.java"), file)
            try {
                invalid { tree.image("Limit.java") }
            } finally {
                Files.delete(alias)
            }
            val other = Files.createTempDirectory(dir.parent, "peer")
            val outside = Files.writeString(other.resolve("Limit.java"), old)
            val bridge = dir.resolve("bridge")
            if (WINDOWS)
                sh(dir, "cmd.exe", "/d", "/c", "mklink", "/J", "bridge", "..\\" + other.fileName)
            else Files.createSymbolicLink(bridge, other)
            try {
                yes(Files.isSameFile(bridge.resolve("Limit.java"), outside))
                invalid { tree.image("bridge/Limit.java") }
            } finally {
                Files.delete(bridge)
            }
            fun attempt() {
                val ledger = EditLedger(fixture.app, task, Cancel(), { true })
                invalid {
                    ledger.install(
                        base,
                        "AC-01",
                        listOf(EditPiece(original, replacement.toByteArray(), "diff")),
                        Access.ASK,
                    )
                }
                same(old, Files.readString(file))
                same(old, Files.readString(outside))
            }
            Files.writeString(dir.resolve("Extra.kt"), "// note")
            sh(dir, "git", "add", ".")
            attempt()
            sh(dir, "git", "commit", "-qm", "move head")
            attempt()
        }
    }
    test(
        "Every backup precedes installation, a stopped batch is inspectable and undo never overwrites other work"
    ) {
        scenario {
            val dir = task.dir
            sh(dir, "git", "config", "core.autocrlf", "false")
            val names = listOf("Первый файл.java", "Second.kt")
            names.forEach { Files.writeString(dir.resolve(it), old) }
            sh(dir, "git", "add", ".")
            sh(dir, "git", "commit", "-qm", "sources")
            val revision = approve()
            val app = fixture.app
            val tree = EditTree(app, task, Cancel())
            val base = tree.base(revision)
            fun pieces() =
                names.map { EditPiece(tree.image(it), replacement.toByteArray(), "diff") }
            fun ledger(probe: (EditBoundary, Int) -> Unit = { _, _ -> }) =
                EditLedger(app, task, Cancel(), { true }, probe)
            fun apply(book: EditLedger, p: List<EditPiece> = pieces()) =
                book.install(base, "AC-01", p, Access.ASK)
            val original = pieces()
            invalid {
                apply(
                    ledger { event, i ->
                        if (event == EditBoundary.BACKUP && i == 1) error("fault")
                    }
                )
            }
            invalid {
                apply(
                    ledger { event, _ ->
                        if (event == EditBoundary.PREPARED) original.first().result[0] = 0
                    },
                    original,
                )
            }
            invalid {
                apply(
                    ledger { event, _ ->
                        if (event == EditBoundary.PREPARED) {
                            val data =
                                app.dataDir()
                                    .resolve(app.projects.describe(task.origin).key())
                                    .resolve("code-undo")
                                    .resolve(task.id)
                            Files.walk(data).use { stream ->
                                stream
                                    .filter { it.parent.fileName.toString() == "editor-undo" }
                                    .forEach { Files.writeString(it, "bad") }
                            }
                        }
                    }
                )
            }
            names.forEach { same(old, Files.readString(dir.resolve(it))) }
            val stopped =
                apply(
                    ledger { event, i ->
                        if (event == EditBoundary.WRITTEN && i == 0) error("interrupted")
                    }
                )
            same(listOf(EditState.CHANGED, EditState.UNTOUCHED), stopped.states.values.toList())
            val reopened = ledger().inspect()!!
            same(stopped.states, reopened.states)
            same(EditState.RESTORED, ledger().undo(reopened, Access.ASK).states[names.first()])
            fun noStaging() {
                Files.walk(dir).use { stream ->
                    yes(
                        stream.noneMatch {
                            it.fileName
                                .toString()
                                .startsWith(yuphy.engine.common.Secrecy.EDIT_TEMP_PREFIX)
                        }
                    )
                }
            }
            val done = apply(ledger { event, _ -> if (event == EditBoundary.INSTALL) noStaging() })
            same(listOf(EditState.CHANGED, EditState.CHANGED), done.states.values.toList())
            Files.writeString(dir.resolve(names.last()), "external")
            invalid { ledger().undo(done, Access.ASK) }
            val safe = ledger().inspect()!!
            same(EditState.CONFLICT, safe.states[names.last()])
            val result =
                ledger { event, _ -> if (event == EditBoundary.UNDO) noStaging() }
                    .undo(safe, Access.ASK)
            same(EditState.RESTORED, result.states[names.first()])
            same("external", Files.readString(dir.resolve(names.last())))
            yes(provider.requests.isEmpty())
        }
    }
}
