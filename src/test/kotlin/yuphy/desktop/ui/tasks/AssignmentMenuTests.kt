// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import java.nio.file.Files
import yuphy.desktop.application.chat.*
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.settings.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*
import yuphy.desktop.ui.chat.choices
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Menu
import yuphy.desktop.ui.settings.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.*
import yuphy.engine.AgentEngine
import yuphy.engine.api.CodexModel
import yuphy.engine.common.Lang
import yuphy.engine.llm.Provider

@OptIn(ExperimentalComposeUiApi::class)
internal fun assignmentMenuTests() {
    test("filtered menus retain group names and clear a hidden search on catalog refresh") {
        val entries = buildList {
            for (server in listOf("North", "South")) {
                add(Choice(server, head = true) {})
                for (i in 1..10) add(Choice("Codex-$i") {})
            }
        }
        val options = mutableStateOf(entries)
        val popup = ImageComposeScene(620, 640) { Menu(true, {}, options.value) }
        try {
            fun SemanticsNode.all(): List<SemanticsNode> =
                listOf(this) + children.flatMap { it.all() }
            fun render(): List<SemanticsNode> {
                repeat(2) {
                    Snapshot.sendApplyNotifications()
                    popup.render().close()
                }
                return popup.semanticsOwners.flatMap { it.rootSemanticsNode.all() }
            }
            fun texts() =
                render().flatMap {
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text }
                }
            fun search(term: String) {
                val field = render().first { SemanticsActions.SetText in it.config }
                field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(term))
            }
            search("North")
            yes("Codex-6" in texts() && "South" !in texts())
            search("Codex-7")
            val filtered = texts()
            yes(
                "North" in filtered &&
                    "South" in filtered &&
                    filtered.count { it == "Codex-7" } == 2
            )
            options.value = listOf(entries[0], entries[6])
            yes("Codex-6" in texts())
        } finally {
            popup.close()
        }
    }

    val id = "gpt-6.3-astra"
    val custom = "GPT-6.3-Astra"
    val cli =
        Connection(
            "main",
            "deepseek",
            Provider.CODEX,
            "default",
            extraModels = custom,
            codexModels = listOf(CodexModel(id, custom, listOf("high"), "high")),
        )
    val settings = Settings().withConnections(listOf(cli))
    test(
        "a CLI catalog alias has one unambiguous destination, without changing an existing assignment"
    ) {
        val items = settings.reviewersForTrial()
        val workers = items.workers("")
        same(setOf("main/default", "main/$id"), workers.keys)
        same("Codex CLI · $id", workers.getValue("main/$id"))
        same(2, items.forMenu().size)
        same(2, cli.menuModels("").size)
        yes("main/$custom" in items.workers("main/$custom"))
        yes(items.forMenu("//main/$custom").any { it.model == custom })
        same(custom, settings.extraModels)
        val api = cli.copy(baseUrl = "https://example.org/v1", model = id)
        same(listOf(id, custom), api.menuModels("").map { it.id() })
    }
    test("identical hosts and shortened model names remain distinguishable") {
        val paired =
            settings.withConnections(
                listOf(cli.copy(name = "First"), cli.copy(id = "second", name = "Second"))
            )
        val names = paired.reviewersForTrial().forMenu().filter { it.model == id }.map { it.label }
        same(2, names.distinct().size)
        yes("First" in names.first() && "Second" in names.last())
        val api =
            Connection(
                "a",
                baseUrl = "https://a.invalid/v1",
                model = "one/core",
                extraModels = "two/core",
            )
        val options =
            settings
                .withConnections(listOf(api, api.copy(id = "b", baseUrl = "https://b.invalid/v1")))
                .modelMenu("a", "")
        same(4, options.map { it.label }.distinct().size)
    }
    test("a long connection or team name cannot push the assigned model off the button") {
        val alias = "Long connection ".repeat(6).trim()
        val paired =
            settings.withConnections(
                listOf(cli.copy(name = alias), cli.copy(id = "secondary", name = "Second"))
            )
        val review =
            paired
                .reviewersForTrial()
                .first { it.model == id }
                .copy(teamName = "Long team ".repeat(8))
        for (title in
            listOf(
                review.workerLabel,
                review.label,
                paired.modelMenu("main", id).first { it.actual == id }.label,
            )) {
            yes("Codex CLI" in title && alias in title && id in title.take(48).lowercase(), title)
        }
    }
    test("team and chat menus recognize an explicit ID that became the primary model") {
        val host = DesktopServices(Files.createTempDirectory("primary model"))
        val saved =
            Settings(
                model = "astra",
                baseUrl = Provider.CODEX,
                mainId = "main",
                mainModel = "astra",
            )
        host.settings.update { saved }
        val app = App(host, AgentEngine(host))
        val w = onUi { app.workspaceOf(host.projects.talk()) }
        try {
            onUi {
                same("astra", nameOfModel(app, saved, "main", "astra"))
                same(
                    "astra",
                    allModels(app, saved, "main", "astra") { _, _ -> }.single { it.chosen }.title,
                )
                yes(w.selection.models().single { it.chosen }.main)
                app.update { settings }
                val menu = w.selection.models()
                same(2, menu.size)
                same(custom, w.selection.assignedModel("main/$custom")?.model)
                same(id, w.selection.assignedModel("main/$id")?.model)
                same(null, w.selection.assignedModel("missing/$id"))
            }
        } finally {
            onUi { app.stop() }
            Lang.set("en")
        }
    }
    test("filtering bb models keeps the server visible with identical labels") {
        val servers = listOf("North", "South")
        val items =
            choices(
                servers.flatMap { server ->
                    (1..12).map { ModelChoice(server, "key-$it", "Codex-$it", "", false, server) }
                }
            ) {}
        same(servers, items.filter { it.title == "Codex-7" }.map { it.hint })
    }

    test(
        "specification assignments show the real provider and identify missing choices in both themes"
    ) {
        val home = Files.createTempDirectory("assignment menu")
        val host = DesktopServices(home)
        host.settings.update { settings }
        val app = App(host, AgentEngine(host))
        val doc = Specification("UI", "Check")
        val inherited = Outline(doc)
        val assigned = Outline(doc, worker = "main/$id", reviewer = "//main/$id", team = "alone")
        val removed =
            Outline(
                doc,
                worker = "removed/worker",
                reviewer = "//removed/inspector",
                team = "team-missing",
            )
        try {
            onUi {
                for (ru in listOf(false, true)) for (dark in listOf(false, true)) for (data in
                    listOf(assigned, removed, inherited)) {
                    Lang.set(if (ru) "ru" else "en")
                    val editor =
                        SpecEditor(
                            app.tasks.specs,
                            null,
                            home,
                            Notebook(),
                            SpecDraft(data),
                            Presets(),
                            emptyList(),
                            null,
                        )
                    val scene =
                        ImageComposeScene(if (dark) 380 else 800, 600) {
                            CompositionLocalProvider(
                                LocalPalette provides if (dark) DARK else LIGHT
                            ) {
                                Column { Assignments(editor) }
                            }
                        }
                    try {
                        scene.render().close()
                        fun SemanticsNode.words(): List<String> =
                            config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                                children.flatMap { it.words() }
                        val words = scene.semanticsOwners.flatMap { it.rootSemanticsNode.words() }
                        yes(
                            words.none {
                                "deepseek" in it || "removed/" in it || "team-missing" in it
                            }
                        )
                        if (data == inherited) {
                            yes((if (ru) "Наследовать из чата" else "Inherit from chat") in words)
                            yes(words.any { "default" in it && "bb" in it })
                            yes(words.any { (if (ru) "не даёт прав" else "no access") in it })
                        } else if (data == assigned)
                            yes(
                                words.count { "Codex CLI" in it && id in it } == 2,
                                words.toString(),
                            )
                        else
                            yes(
                                words.all {
                                    it.contains(if (ru) "недоступ" else "unavailable", true)
                                } && words.isNotEmpty(),
                                words.toString(),
                            )
                    } finally {
                        scene.close()
                    }
                }
            }
        } finally {
            Lang.set("en")
            onUi { app.stop() }
        }
    }
}
