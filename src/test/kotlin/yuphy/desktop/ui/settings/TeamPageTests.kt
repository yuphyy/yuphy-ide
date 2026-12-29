// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import javax.swing.SwingUtilities
import yuphy.desktop.domain.settings.AgentTeam
import yuphy.desktop.domain.settings.appearance
import yuphy.desktop.testing.*
import yuphy.desktop.ui.frame.globalKey
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.state.TeamView
import yuphy.engine.testing.FakeProvider

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
internal fun teamPageTests() {
    test("Escape closes the top menu before settings or tasks and protects edited settings") {
        val b = Bench(FakeProvider(0))
        try {
            SwingUtilities.invokeAndWait {
                val app = App(b.services, b.engine)
                app.settingsPage = Page.TEAM
                app.teamView = TeamView.GRAPH
                val draft = SettingsDraft(app)
                val escape = KeyEvent(Key.Escape, KeyEventType.KeyDown)
                app.cancelSettings = draft::cancel
                draft.settings = draft.settings.copy(team = !app.settings.team)
                var count = 0
                val close: () -> Unit = { count++ }
                app.menus.register(close)
                yes(globalKey(app, escape))
                same(1, count)
                yes(!draft.discarding)
                same(Page.TEAM, app.settingsPage)
                app.menus.unregister(close)
                yes(globalKey(app, escape))
                yes(draft.discarding)
                yes(globalKey(app, escape))
                yes(!draft.discarding && draft.settings.team != app.settings.team)
                val original = app.settings.language
                app.update { it.copy(language = if (it.language == "ru") "en" else "ru") }
                same(TeamView.GRAPH, app.teamView)
                app.update { it.copy(language = original) }
                app.settingsPage = null
                app.cancelSettings = null
                app.menus.register(close)
                yes(globalKey(app, escape))
                same(2, count)
                app.menus.unregister(close)
            }
        } finally {
            b.close()
        }
    }

    test("teams: create, copy and remove only after confirmation in settings") {
        val b = Bench(FakeProvider(0))
        try {
            // Render and dispose on the same event queue as Compose layout callbacks.
            SwingUtilities.invokeAndWait {
                val app = App(b.services, b.engine)
                val main = b.settings.value.copy(team = true, members = AgentTeam.starter())
                val settings = mutableStateOf(main)
                val scene =
                    ImageComposeScene(568, 1280) {
                        Column { TeamPage(app, settings.value) { settings.value = it } }
                    }
                try {
                    fun SemanticsNode.all(): List<SemanticsNode> =
                        listOf(this) + children.flatMap { it.all() }
                    fun click(label: String) {
                        repeat(2) {
                            Snapshot.sendApplyNotifications()
                            scene.render().close()
                        }
                        val item =
                            scene.semanticsOwners
                                .flatMap { it.rootSemanticsNode.all() }
                                .single { node ->
                                    node.config.getOrNull(SemanticsProperties.Text)?.any {
                                        it.text == label
                                    } == true
                                }
                        yes(item.boundsInRoot.width > 0 && item.boundsInRoot.right <= 568)
                        yes(item.config[SemanticsActions.OnClick].action!!.invoke())
                    }
                    val initial = main.members.first()
                    click("New look")
                    val changed = settings.value.members.first()
                    yes(changed.appearance.color != initial.appearance.color)
                    yes(changed.appearance.helmet != initial.appearance.helmet)
                    same(initial, changed.copy(avatar = null))
                    same(main.members.last(), settings.value.members.last())
                    click("Reset look")
                    same(main.members, settings.value.members)
                    click("New team")
                    val newTeam = settings.value.extraTeams.single()
                    same(2, newTeam.members.size)
                    click("Copy team")
                    val copy = settings.value.extraTeams.last()
                    yes(copy.id != newTeam.id && copy.name != newTeam.name)
                    click("Remove team")
                    same(2, settings.value.extraTeams.size)
                    click("Cancel")
                    same(2, settings.value.extraTeams.size)
                    click("Remove team")
                    click("Remove team")
                    Snapshot.sendApplyNotifications()
                    scene.render().close()
                    same(listOf(newTeam), settings.value.extraTeams)
                    same(main.members, settings.value.members)
                } finally {
                    scene.close()
                }
            }
        } finally {
            b.close()
            b.provider.close()
        }
    }
}
