// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.missedMessages
import yuphy.desktop.testing.*
import yuphy.engine.llm.MaterialRoute.Mode
import yuphy.engine.testing.FakeProvider

private fun withAnalysis(run: (Bench) -> Unit) {
    FakeProvider(0).use { provider ->
        val bench = Bench(provider)
        try {
            run(bench)
        } finally {
            bench.close()
        }
    }
}

private fun Bench.preview(choice: AnalysisChoice = AnalysisChoice()) {
    onUi {
        ws.analysis.open(choice)
        ws.analysis.prepare()
    }
    waitFor("preview") { !ws.analysis.busy }
}

internal fun analysisTests() {
    test("Table totals work locally without a question, model request or approval to send") {
        withAnalysis { b ->
            val w = b.ws
            val path = b.dir.resolve("Смета.csv")
            Files.writeString(path, "Item,Cost RUB\nTea,0.10\nSpace,\nCoffee,0.20")
            val choice =
                AnalysisChoice(
                    tables =
                        mapOf(
                            0 to
                                TableChoice(
                                    range = "B1:B4",
                                    header = true,
                                    operation =
                                        yuphy.engine.document.office.TableRequest.Operation.SUM,
                                    unit = "RUB",
                                )
                        )
                )
            onUi {
                w.draft.attach(listOf(path))
                w.analysis.open(choice)
                w.analysis.prepare(0)
            }
            waitFor("table calculation") { !w.analysis.busy }
            onUi {
                val action = w.analysis
                val result = action.localResult?.second.orEmpty()
                yes("0.30 RUB" in result && "B1:B4" in result, result + action.problem)
                yes(action.plan == null && !action.started, "no send plan")
                action.send(true, true, true)
                same(0, b.provider.requests.size)
                action.close()
                same(null, action.localResult)
                same(1, w.draft.files.size)
            }
        }
    }
    test("A grant to physical lines cannot grant a multiline spreadsheet record") {
        withAnalysis { b ->
            val path = b.dir.resolve("lines.tsv")
            Files.writeString(path, "A\t\"one\ntwo\"\nB\tout")
            onUi {
                b.ws.draft.replace("Explain these cells")
                b.ws.draft.attach(listOf(path), 1, 1)
            }
            b.preview(AnalysisChoice(tables = mapOf(0 to TableChoice(range = "B1"))))
            onUi {
                val action = b.ws.analysis
                yes(action.plan == null && action.problem.isNotBlank(), "range restricted")
                same(0, b.provider.requests.size)
            }
        }
    }
    test("The spreadsheet preview does not include neighbouring data or send automatically") {
        withAnalysis { b ->
            val path = b.dir.resolve("cost.csv")
            Files.writeString(path, "not shared,Alpha\nnot shared,Beta")
            onUi {
                b.ws.draft.replace("Explain these entries")
                b.ws.draft.attach(listOf(path))
            }
            b.preview(AnalysisChoice(tables = mapOf(0 to TableChoice(range = "B1:B2"))))
            onUi {
                val action = b.ws.analysis
                yes(action.plan != null, action.problem)
                val source = action.evidence.single().source!!
                yes(
                    "Beta" in source.preview() && "not shared" !in source.preview(),
                    source.preview(),
                )
                action.send()
                same(0, b.provider.requests.size)
                yes(!action.started, "confirmation required")
            }
        }
    }
    test("Word preview selects paragraphs without exposing other text or sending automatically") {
        withAnalysis { b ->
            val w = b.ws
            val path = b.dir.resolve("Абзацы 2.docx")
            yuphy.engine.agent.OfficeAnalysisTest.sample(path)
            onUi {
                w.draft.replace("Find Orchid")
                w.draft.attach(listOf(path))
            }
            b.preview(AnalysisChoice(ranges = mapOf(0 to "2")))
            onUi {
                val a = w.analysis
                yes(a.plan != null, a.problem)
                val s = a.evidence.single().source!!
                yes("Orchid" in s.preview() && "unselected" !in s.preview(), s.preview())
                yes(s.pages().isEmpty() && s.partial(), "partial body")
                same(0, b.provider.requests.size)
            }
        }
    }
    test("An editor line grant cannot become an Office paragraph or image grant") {
        withAnalysis { b ->
            val w = b.ws
            val path = b.dir.resolve("range.docx")
            yuphy.engine.agent.OfficeAnalysisTest.sample(path)
            onUi {
                w.draft.replace("Find Orchid")
                w.draft.attach(listOf(path), 2, 2)
            }
            b.preview()
            onUi {
                val a = w.analysis
                yes(a.plan == null && a.problem.isNotBlank(), "unrelated coordinate systems")
                same(0, b.provider.requests.size)
            }
        }
    }
    test("PDF analysis: preview only selected pages, jump locally and refuse a stale target") {
        withAnalysis { b ->
            val w = b.ws
            val path = b.dir.resolve("Manual 1.pdf")
            yuphy.engine.agent.PdfAnalysisTest.sample(path, 90)
            onUi {
                w.draft.replace("Explain this selection")
                w.draft.attach(listOf(path))
            }
            val choice = AnalysisChoice(mode = Mode.AUTO, ranges = mapOf(0 to "37,90"))
            b.preview(choice)
            onUi {
                val a = w.analysis
                yes(a.plan != null, a.problem)
                val source = a.evidence.single().source!!
                same(listOf(37, 90), source.pages())
                a.inspect(source, 90)
            }
            waitFor("open selection") { w.analysis.session == null }
            onUi {
                same(90, (w.editor.current as yuphy.desktop.application.editor.Tab.OpenFile).page)
                same(1, w.draft.files.size)
            }
            b.preview(choice)
            Files.writeString(path, "changed")
            onUi {
                val a = w.analysis
                yes(a.plan != null, a.problem)
                a.inspect(a.evidence.single().source!!, 37)
            }
            waitFor("stale selection") { w.analysis.problem.isNotBlank() }
            onUi {
                same(90, (w.editor.current as yuphy.desktop.application.editor.Tab.OpenFile).page)
                same(0, b.provider.requests.size)
            }
        }
    }
    test("analysis: local preview, one approved range and no hidden history or automatic replay") {
        withAnalysis { b ->
            val w = b.ws
            val action = w.analysis
            val file =
                Files.writeString(
                    b.dir.resolve("Report с пробелом.txt"),
                    "hidden head\npermitted sample\nhidden tail",
                )
            onUi {
                w.draft.replace("Read the selection")
                w.draft.attach(listOf(file), 2, 2)
            }
            b.preview(AnalysisChoice(mode = Mode.AUTO, once = true))
            onUi {
                yes(action.plan != null, action.problem)
                same(Mode.HYBRID, action.evidence.single().source?.mode())
                same(0, b.provider.requests.size)
                b.provider.then(FakeProvider.text("proposed answer"))
                action.send()
                action.send()
            }
            waitFor("analysis") { !action.busy }
            onUi {
                same("proposed answer", action.result)
                same(1, b.provider.requests.size)
                val body = b.provider.last().toString()
                yes("permitted sample" in body && "hidden" !in body && "tools" !in body)
                val chat = checkNotNull(w.chat)
                val history = Gson().toJson(chat)
                yes("permitted sample" !in history && "proposed answer" !in history)
                yes(chat.messages.all { it.analysis })
                action.keep("safe summary")
            }
            waitFor("saved analysis") { !action.saving }
            onUi {
                val chat = checkNotNull(w.chat)
                yes("safe summary" in b.last.plain)
                same("", missedMessages(chat.messages, 0) { false })
                same(TaskStatus.READY, taskStatus(chat, false, false, null))
                w.answers.retry()
                same(1, b.provider.requests.size)
                same(2, chat.messages.size)
            }
        }
    }
    test("analysis: dismiss during save cannot discard or leak a manually edited summary") {
        withAnalysis { b ->
            val w = b.ws
            val file =
                Files.writeString(
                    b.dir.resolve("rules.txt"),
                    "4.1. Register.\n4.2. Reply in five days.\n4.3. Archive.",
                )
            onUi {
                w.draft.replace("When is the reply due under section 4.2?")
                w.draft.attach(listOf(file))
            }
            b.preview()
            val a = w.analysis
            onUi {
                b.provider.then(FakeProvider.text("F02"))
                a.send(confirmedPartial = true)
            }
            waitFor("answer") { !a.busy }
            onUi {
                yes(a.result.contains("five days"), a.problem)
                a.keep("reviewed test-key")
                a.dismiss()
                yes(a.session != null && a.saving)
            }
            waitFor("save") { !a.saving }
            onUi {
                yes(a.session == null)
                yes("reviewed" in b.last.plain && "test-key" !in b.last.plain)
                same(1, b.provider.requests.size)
            }
        }
    }
    test("analysis: revoking an approved skill cancels dispatch and the draft survives") {
        withAnalysis { b ->
            val w = b.ws
            val dir = Files.createDirectories(b.services.skillsDir().resolve("find-evidence"))
            val skill =
                Files.writeString(dir.resolve("SKILL.md"), "Distinguish replies and registration.")
            val file = Files.writeString(b.dir.resolve("terms.txt"), "4.2. Reply in five days.")
            onUi {
                w.draft.replace("/find-evidence Answer in section 4.2?")
                w.draft.attach(listOf(file))
            }
            b.preview()
            onUi { same("find-evidence", w.analysis.session?.method?.ref()?.name()) }
            Files.writeString(skill, "Changed text.")
            onUi { w.analysis.send(confirmedPartial = true) }
            waitFor("revoked") { !w.analysis.busy }
            onUi {
                same(0, b.provider.requests.size)
                yes(w.analysis.problem.isNotEmpty())
                same(1, w.draft.files.size)
            }
            b.preview(AnalysisChoice(skill = ""))
            onUi {
                yes(w.analysis.plan != null && w.analysis.session?.method == null)
                w.analysis.session?.methods()
            }
            waitFor("skill list") { w.analysis.session?.names != null }
            onUi {
                yes("find-evidence" in w.analysis.session?.names.orEmpty())
                val path = "/docs/terms.txt which clause?"
                w.draft.replace(path)
                w.analysis.open()
                same(path, w.analysis.session?.question)
                same("", w.analysis.session?.requestedSkill)
            }
        }
    }
    test("SM-07: user, project selection, key and file changes invalidate the approval") {
        withAnalysis { b ->
            val w = b.ws
            val file = Files.writeString(b.dir.resolve("report.txt"), "text")
            onUi {
                w.draft.replace("Check")
                w.draft.attach(listOf(file))
            }
            for (index in 0..3) {
                b.preview()
                onUi {
                    val a = w.analysis
                    yes(a.plan != null, a.problem)
                    when (index) {
                        0 ->
                            b.services.providerKeys.setKey(
                                w.selection.connection,
                                "different-test-key",
                            )
                        1 -> w.draft.replace("new question")
                        2 -> w.openChat(null)
                        else -> Files.writeString(file, "changed content")
                    }
                    a.send()
                }
                waitFor("refusal") { !w.analysis.busy }
                same(0, b.provider.requests.size)
            }
        }
    }
    test("analysis: partial data needs separate consent and excluded content stays local") {
        withAnalysis { b ->
            val w = b.ws
            val ignored = Files.writeString(b.dir.resolve("hidden.txt"), "forbidden")
            Files.writeString(b.dir.resolve(".gitignore"), "hidden.txt\n")
            val other = Files.writeString(b.dir.resolve("public.txt"), "permitted")
            onUi {
                w.draft.replace("What changed?")
                w.draft.attach(listOf(other, ignored))
            }
            b.preview()
            onUi {
                yes(w.analysis.partial)
                w.analysis.send()
                yes(!w.analysis.busy)
                b.provider.then(FakeProvider.error(429, "try later"))
                w.analysis.send(confirmedPartial = true)
            }
            waitFor("rate limit") { !w.analysis.busy }
            same(1, b.provider.requests.size)
            yes("forbidden" !in b.provider.last().toString())
            onUi {
                yes("429" in w.analysis.problem)
                yes(b.last.error != null)
                same(2, w.draft.files.size)
            }
        }
    }
    test("analysis: read-only notes never replace the last worker or change the decision stamp") {
        val chat = Chat()
        val work =
            Message().apply {
                role = Message.ASSISTANT
                done = true
                parts.add(
                    AnswerPart().apply {
                        type = "step"
                        tool = "Bash"
                        state = "error"
                        exitCode = 3
                    }
                )
            }
        chat.messages.add(work)
        val before = taskFacts(chat, false, false)
        same(TaskStatus.FAILED, before.progress.status)
        chat.messages.add(
            Message().apply {
                role = Message.USER
                analysis = true
            }
        )
        chat.messages.add(
            Message().apply {
                role = Message.ASSISTANT
                done = true
                analysis = true
            }
        )
        val after = taskFacts(chat, false, false)
        same(before.progress, after.progress)
        same(before.failed, after.failed)
        same(before.succeeded, after.succeeded)
        same(before.unfinished, after.unfinished)
    }
}
