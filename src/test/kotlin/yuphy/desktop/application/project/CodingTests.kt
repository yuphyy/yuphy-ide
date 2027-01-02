// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.tasks.scenario
import yuphy.engine.api.Access
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.llm.MaterialRoute.Mode
import yuphy.engine.llm.ProviderProfile
import yuphy.engine.material.SourceRef

private val workerText =
    """---
schemaVersion: 1
id: worker
name: Worker
role: work
control: guided
maxSteps: 6
temperature: 0.2
tools: [Read, Grep, Edit]
skills:
  - spring-boot
permissions:
  edit: ask
  terminal: ask
  delete_file: deny
  git_push: deny
---
# Limits
Never change the public interface."""

private fun model(tools: Boolean = true): ProviderProfile {
    val id =
        ProviderProfile.Identity(
            "test",
            "uri",
            ProviderProfile.Protocol.CHAT_COMPLETIONS,
            "1",
            "same",
            "high",
            "rev",
        )
    val yes =
        ProviderProfile.Evidence(
            ProviderProfile.Support.YES,
            ProviderProfile.Support.YES,
            ProviderProfile.Source.SETTINGS,
            "1",
        )
    val capabilities = mutableMapOf(ProviderProfile.Feature.TEXT to yes)
    if (tools) capabilities[ProviderProfile.Feature.TOOLS] = yes
    return ProviderProfile(id, 128000, 4096, capabilities)
}

internal fun codingTests() {
    test("Profile v1 is strict and never treats malformed metadata as a helper") {
        val reader = ProfileReader("worker")
        val work = reader.parse(workerText)
        same(work, reader.parse("\uFEFF" + workerText.replace("\n", "\r\n")))
        yes(work.edit && work.terminal && work.control == Control.GUIDED)
        same(listOf("spring-boot"), work.skills)
        same("Worker", work.name)
        val helper = reader.parse("# Find calls\nYou may write")
        same("help", helper.role)
        yes(!helper.terminal && !helper.edit)
        same(listOf("Read", "Grep"), helper.tools)
        same("worker", reader.parse("Some data").name)
        val invalid =
            listOf(
                "",
                "---\nno",
                workerText + "\n---\nid: duplicate\n---\nbody",
                workerText.substringBefore("# Limits"),
                workerText.replace("work\n", "review\n"),
                workerText.replace("1\nid", "2\nid"),
                workerText.replace("id: worker", "id: helper"),
                workerText.replace("name: Worker", "name: Worker\nname: Again"),
                workerText.replace("name: Worker", "name: !include /file"),
                workerText.replace("name: Worker", "name: *anchor"),
                workerText.replace("name: Worker", "name: $" + "{VAR}"),
                workerText.replace("name: Worker", "secretInput: hiddenMarker"),
                workerText.replace("maxSteps: 6", "maxSteps: \"6\""),
                workerText.replace("0.2", "-1e-999"),
                workerText.replace("0.2", "2.000000000000000001"),
                workerText.replace("0.2", "NaN"),
                workerText.replace("terminal: ask", "terminal: true"),
                workerText.replace("delete_file: deny", "delete_file: ask"),
                workerText.replace("git_push: deny", "git_push: ask"),
                workerText.replace("Grep", "grep"),
                workerText.replace("Grep", "Read"),
                workerText.replace("Grep", "mcp_network"),
                workerText.replace("[Read, Grep, Edit]", ""),
                workerText.replace("  - spring-boot", ""),
                workerText.replace("Worker", "W".repeat(8200)),
                "a".repeat(65537),
            )
        for ((index, s) in invalid.withIndex()) {
            val error = runCatching { reader.parse(s) }.exceptionOrNull()
            yes(
                error is IllegalStateException && "hiddenMarker" !in error.message.orEmpty(),
                "invalid $index",
            )
        }
        yes(reader.parse(workerText + "\n---\nBody").body.endsWith("Body"))
        same(65536, reader.parse("a".repeat(65536)).body.length)
    }
    test("Installed Markdown samples preserve roles, limits and explicit source identity") {
        val examples = java.nio.file.Path.of("docs/examples/agents")
        for ((id, role) in
            listOf(
                "api-finder" to "help",
                "java-developer" to "work",
                "java-reviewer" to "review",
            )) {
            val example = ProfileReader(id).parse(Files.readString(examples.resolve(id + ".md")))
            same(role, example.role)
            same(role == "work", example.edit)
            same(role == "work", example.terminal)
        }
    }
    test("Coding choices keep the same model and never raise control or access") {
        val choice = CodingChoice(tools = true)
        val policy = CapabilityPolicy.TASK
        val agent = ProfileReader("worker").parse(workerText)
        val pairs =
            setOf(
                Mode.NATIVE to Control.AUTONOMOUS,
                Mode.NATIVE to Control.ASSISTED,
                Mode.HYBRID to Control.ASSISTED,
                Mode.HYBRID to Control.GUIDED,
                Mode.ASSISTED to Control.GUIDED,
                Mode.ASSISTED to Control.RESTRICTED,
            )
        for (mode in Mode.entries.drop(1)) for (control in Control.entries.drop(1)) {
            val route = runCatching {
                choice
                    .copy(mode = mode, control = control)
                    .decide(model(), null, policy, Access.FULL, false, 6)
            }
            same((mode to control) in pairs, route.isSuccess)
        }
        same(
            Control.GUIDED,
            choice.decide(model(false), agent, policy, Access.FULL, false, 9).control,
        )
        same(Mode.HYBRID, choice.decide(model(), agent, policy, Access.FULL, false, 9).mode)
        same(Mode.NATIVE, choice.decide(model(), null, policy, Access.FULL, false, 9).mode)
        yes(
            runCatching {
                    choice
                        .copy(control = Control.AUTONOMOUS)
                        .decide(model(), agent, policy, Access.FULL, false, 9)
                }
                .isFailure
        )
        yes(
            runCatching {
                    choice.decide(model(), null, CapabilityPolicy.ANALYSIS, Access.FULL, false, 9)
                }
                .isFailure
        )
        for (access in Access.entries) {
            val route = choice.decide(model(), agent, policy, access, false, 9)
            same(access.mayEdit(), route.edit)
            same(access.mayRun(), route.terminal)
            same(6, route.limit)
            val once = choice.decide(model(), agent, policy, access, false, 1)
            yes(
                once.tools.isEmpty() &&
                    !once.edit &&
                    !once.terminal &&
                    once.control == Control.RESTRICTED
            )
            yes(!choice.copy(readOnly = true).decide(model(), agent, policy, access, false, 5).edit)
        }
        val route = choice.decide(model(), null, policy, Access.FULL, false, 9)
        val entries =
            List(10) {
                CodeEvidence(
                    "Example.java",
                    it + 1,
                    "sha",
                    "z".repeat(8100),
                    EvidenceKind.SELECTION,
                )
            }
        val context = CodeContext(entries.first(), emptyList(), entries, 0, false, emptyList())
        val budget = CodingBudget.calculate(model(), Automation(), "goal", route, context)
        yes(budget.bytes > 65536 && budget.excluded == 0)
        yes(
            runCatching {
                    CodingBudget.calculate(
                        model(),
                        Automation(tokens = 100),
                        "goal",
                        route,
                        context,
                    )
                }
                .isFailure
        )
    }
    test(
        "Code evidence requires exact scope, resists comments, hidden lines, stale files and cancellation"
    ) {
        val root = Files.createTempDirectory("R1").toRealPath()
        try {
            val source =
                "class PageSize {\nstatic int normalize(int size) { return size; }\nstatic String normalize(String name) { return name; }\n}"
            val paths = mutableListOf<java.nio.file.Path>()
            for (pkg in listOf("service", "client", "legacy")) {
                paths.add(
                    Files.writeString(
                        Files.createDirectory(root.resolve(pkg)).resolve("PageSize.java"),
                        source,
                    )
                )
            }
            paths.add(
                Files.writeString(
                    root.resolve("service/PageService.java"),
                    "return PageSize.normalize(size);",
                )
            )
            paths.add(
                Files.writeString(
                    root.resolve("service/PageSizeTest.java"),
                    "assertEquals(20, getPageSize(0));",
                )
            )
            paths.add(Files.writeString(root.resolve("Notes.md"), source))
            paths.add(Files.writeString(root.resolve("Comments.java"), "/*\n$source\n*/"))
            val owner = SourceRef.Owner("p", "t", "work", "a")
            fun inspect(query: CodeScope, token: Cancel = Cancel()) =
                CodeSearch(root, owner, token) { Secrecy.mask(it) == it }
                    .find(paths.asSequence(), query)
            paths.add(
                Files.writeString(
                    root.resolve("TextBlock.java"),
                    "class TextBlock {\nString data = \"\"\"\n$source\n\"\"\";\n}",
                )
            )
            val ambiguous = inspect(CodeScope("normalize"))
            same(6, ambiguous.candidates.size)
            same(null, ambiguous.target)
            val file = "service/PageSize.java"
            val exact = inspect(CodeScope("PageSize.normalize(int)", file))
            same("service/PageSize.java:2", exact.target?.address)
            yes(
                exact.related.any { it.kind == EvidenceKind.MATCH } &&
                    exact.related.any { it.kind == EvidenceKind.TEST }
            )
            same(null, inspect(CodeScope("normalize(boolean)", file, 2)).target)
            same(null, inspect(CodeScope("Other.normalize(int size)", file)).target)
            same(null, inspect(CodeScope("normalize", file)).target)
            val resolved = inspect(CodeScope("normalize", file, 2))
            same("service/PageSize.java:2", resolved.target?.address)
            yes(resolved.related.any { it.file.endsWith("PageService.java") })
            same(null, inspect(CodeScope("normalize", file, 2, 3)).target)
            same(null, inspect(CodeScope("", file, 2, 99)).target)
            yes(!CodeScope("", "../elsewhere", 1).valid)
            val cancelled = Cancel().also { it.cancel() }
            yes(runCatching { inspect(CodeScope("normalize"), cancelled) }.isFailure)
            exact.verify(Cancel())
            Files.writeString(
                paths.first(),
                " ".repeat(32760) + "password=hiddenMarker1234567890\n",
            )
            yes(runCatching { exact.verify(Cancel()) }.isFailure)
            val masked = inspect(CodeScope("", file, 1))
            yes(masked.target == null && "hiddenMarker" !in masked.toString())
        } finally {
            root.toFile().deleteRecursively()
        }
    }
    test(
        "Local plan reads only the approved worker brief, persists no contents and rechecks Git on bookmark"
    ) {
        scenario {
            val version =
                store.approve(
                    task,
                    Outline(
                        spec,
                        listOf(Resource("private", "reviewer-only", Audience.REVIEW)),
                        assignment.worker,
                        team = "alone",
                    ),
                    null,
                    true,
                )
            val input =
                CodeRequest(
                    version,
                    spec.criteria.first().id,
                    CodeScope("", "Example.kt", 1),
                    CodingChoice(),
                    Recipients(assignment.worker),
                    Access.ASK,
                    Automation(),
                    null,
                    null,
                )
            val app = fixture.app
            val before = sh(task.dir, "git", "status", "--porcelain")
            fun planner(req: CodeRequest = input, token: Cancel = Cancel()) =
                CodingPlanner(app, token, req, emptyMap())
            val result = planner().preview()
            yes(result.ready, result.gap.orEmpty())
            same("base", result.context.target?.text)
            yes(result.materials.isEmpty())
            same(null, store.bookmark(task))
            yes(!planner(input.copy(choice = CodingChoice(diagram = true))).preview().ready)
            same(before, sh(task.dir, "git", "status", "--porcelain"))
            planner().bookmark(result)
            same(result.receipt, SpecStore(app, task.origin).bookmark(task))
            yes("reviewer-only" !in result.receipt.toString())
            val cancelled = Cancel().also { it.cancel() }
            yes(runCatching { planner(token = cancelled).preview() }.isFailure)
            val profiles = AgentProfiles(app, task.origin)
            val file = profiles.saveCopy(ProfileKey(false, "worker"), "# Read", Cancel())
            yes(runCatching { profiles.saveCopy(file.key, "Replace", Cancel()) }.isFailure)
            val other = profiles.saveCopy(ProfileKey(true, "worker"), "# Other source", Cancel())
            yes(
                file != other &&
                    file.key in profiles.list(Cancel()) &&
                    other.key in profiles.list(Cancel())
            )
            val invalid = app.home.resolve("agents/invalid.md")
            Files.write(invalid, byteArrayOf(0xc3.toByte(), 0x28))
            yes(runCatching { profiles.load(ProfileKey(false, "invalid"), Cancel()) }.isFailure)
            val secret = app.home.resolve("agents/private.md")
            Files.writeString(secret, "password=hiddenMarker1234567890")
            val failure = runCatching { profiles.importCopy(secret, Cancel()) }.exceptionOrNull()
            yes(failure != null && "hiddenMarker" !in failure.message.orEmpty())
            val link = app.home.resolve("agents/link.md")
            if (runCatching { Files.createSymbolicLink(link, secret) }.isSuccess) {
                yes(runCatching { profiles.load(ProfileKey(false, "link"), Cancel()) }.isFailure)
            }
            val assigned = input.copy(agent = file)
            val restricted = planner(assigned).preview()
            yes(!restricted.route.edit && !restricted.route.terminal)
            Files.writeString(app.home.resolve("agents/worker.md"), "# Changed")
            yes(runCatching { planner(assigned).bookmark(restricted) }.isFailure)
            Files.writeString(task.dir.resolve("Example.kt"), "unsaved")
            yes(runCatching { planner().bookmark(result) }.isFailure)
            same("unsaved", Files.readString(task.dir.resolve("Example.kt")))
            same("base", Files.readString(fixture.b.dir.resolve("Example.kt")).trimEnd())
            yes(provider.requests.isEmpty() && store.runs(task).sessions.isEmpty())
        }
    }
}
