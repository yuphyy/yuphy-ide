// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import yuphy.desktop.application.chat.ReviewExample
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.testing.*
import yuphy.desktop.ui.kit.LocalAnimations
import yuphy.desktop.ui.state.App
import yuphy.engine.testing.FakeProvider

private fun SemanticsNode.allNodes(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.allNodes() }

@OptIn(ExperimentalComposeUiApi::class)
internal fun diffNavigationTests() {
    test("diff navigation: the button acts on the selected block at minimum width") {
        val bench = Bench(FakeProvider(0))
        try {
            val sample = ReviewExample(bench)
            val w = sample.w
            val app = App(bench.services, bench.engine)
            fun decide(block: String, button: String, next: Boolean) = onUi {
                val scene =
                    ImageComposeScene(280, 420) {
                        CompositionLocalProvider(LocalAnimations provides false) {
                            EditorPanel(app, w, Modifier)
                        }
                    }
                try {
                    fun node(text: String): SemanticsNode {
                        repeat(2) {
                            Snapshot.sendApplyNotifications()
                            scene.render().close()
                        }
                        return scene.semanticsOwners
                            .flatMap { it.rootSemanticsNode.allNodes() }
                            .single { item ->
                                val config = item.config
                                config.getOrNull(SemanticsProperties.Text)?.any {
                                    it.text == text
                                } == true ||
                                    config
                                        .getOrNull(SemanticsProperties.ContentDescription)
                                        ?.contains(text) == true
                            }
                    }
                    if (next)
                        yes(node("Next change").config[SemanticsActions.OnClick].action!!.invoke())
                    node(block)
                    val control = node(button)
                    yes(SemanticsProperties.Disabled !in control.config)
                    yes(control.boundsInRoot.width > 0 && control.boundsInRoot.right <= 280)
                    yes(control.config[SemanticsActions.OnClick].action!!.invoke())
                    yes(w.changes.changing(sample.change))
                } finally {
                    scene.close()
                }
            }
            decide("Change 2 of 3", "Accept block", true)
            waitFor("second block accepted") { w.editor.content(sample.tab)?.blocks?.size == 2 }
            same(sample.after, Files.readString(sample.file))
            decide("Change 2 of 2", "Revert block", false)
            waitFor("only first pending") { w.editor.content(sample.tab)?.blocks?.size == 1 }
            same(sample.after.removeSuffix("\r\nextra"), Files.readString(sample.file))
            decide("Change 1 of 1", "Accept block", false)
            waitFor("finished review") { w.editor.current == null }
            yes(sample.change.accepted && !sample.change.undone)
        } finally {
            bench.close()
            bench.provider.close()
        }
    }

    test("diff arrows follow the viewport between blocks and keep a visible selection") {
        val blocks =
            TabContent.compare("file", "a\nb\nc\nd\ne\nf\ng\nh\ni", "a\nB\nc\nd\nE\nf\ng\nH\ni")
                .blocks
        val cursor = DiffCursor(blocks)
        cursor.follow(0..0)
        same(-1, cursor.previous)
        same(0, cursor.next)
        cursor.follow(7..8)
        same(1, cursor.previous)
        same(2, cursor.next)
        cursor.select(cursor.next)
        cursor.follow(0..11)
        same(2, cursor.active)
        cursor.follow(11..11)
        same(2, cursor.previous)
        same(blocks.size, cursor.next)
        cursor.follow(0..4)
        same(0, cursor.active)
    }

    test("diff navigation scrolls both ways between blocks without writing the file") {
        val bench = Bench(FakeProvider(0))
        val w = bench.ws
        val app = App(bench.services, bench.engine)
        val prefix = (1..40).joinToString("\r\n") { "heading $it" }
        val middle = (1..60).joinToString("\r\n") { "row $it" }
        val before = "$prefix\r\nold\r\n$middle\r\nremoved"
        val after = "$prefix\r\nfirst\r\nsecond\r\n$middle"
        val path = Files.writeString(bench.dir.resolve("notes.txt"), after)
        Files.setLastModifiedTime(path, FileTime.fromMillis(1_600_000_000_000))
        val stamp = Files.getLastModifiedTime(path)
        val tab = Tab.Compare(path, "notes.txt", before, null, null, null)
        try {
            onUi { w.editor.show(tab) }
            waitFor("comparison") { w.editor.content(tab) != null }
            onUi {
                val scene =
                    ImageComposeScene(280, 300) {
                        CompositionLocalProvider(LocalAnimations provides false) {
                            EditorPanel(app, w, Modifier)
                        }
                    }
                try {
                    fun controls(): List<SemanticsNode> {
                        Snapshot.sendApplyNotifications()
                        scene.render().close()
                        return scene.semanticsOwners.flatMap { it.rootSemanticsNode.allNodes() }
                    }
                    fun button(name: String) =
                        controls().single {
                            it.config
                                .getOrNull(SemanticsProperties.ContentDescription)
                                ?.contains(name) == true
                        }
                    fun click(name: String) {
                        yes(button(name).config[SemanticsActions.OnClick].action!!.invoke())
                    }
                    fun checkShown(vararg expected: String) {
                        controls()
                        val texts =
                            controls().flatMap { node ->
                                node.config
                                    .getOrNull(SemanticsProperties.Text)
                                    ?.map { it.text }
                                    .orEmpty()
                            }
                        for (label in expected) yes(label in texts, "$label missing from $texts")
                    }
                    checkShown("Change 1 of 2", "Before 41", "After 41–42", "first")
                    yes(SemanticsProperties.Disabled in button("Previous change").config)
                    click("Next change")
                    checkShown("Change 2 of 2", "Before 102", "After —", "removed")
                    yes(SemanticsProperties.Disabled in button("Next change").config)
                    click("Previous change")
                    checkShown("Change 1 of 2", "first")
                } finally {
                    scene.close()
                }
            }
            same(stamp, Files.getLastModifiedTime(path))
            same(after, Files.readString(path))
            same(before, tab.before)
            yes(TabContent.read(path, null).blocks.isEmpty())
        } finally {
            bench.close()
            bench.provider.close()
        }
    }
}
