// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import yuphy.desktop.application.project.BbBinding
import yuphy.desktop.application.project.DirectBench
import yuphy.desktop.testing.*
import yuphy.desktop.ui.chat.chatNodes
import yuphy.desktop.ui.chat.mouse
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.*
import yuphy.engine.common.Lang

@OptIn(ExperimentalComposeUiApi::class)
internal fun bbPreviewTests() {
    test(
        "bb worktrees: sending requires a fresh preview and explicit permission after a folder reset"
    ) {
        DirectBench().use { bench ->
            val plan = bench.plan()
            val other = plan.server.copy(id = "other", model = "model-B")
            yes(plan.server.workspaceLabel() != other.workspaceLabel())
            yes(plan.server.pick in plan.server.workspaceLabel())
            val binding = mutableStateOf<BbBinding?>(plan.binding)
            val app = onUi { App(bench.app, bench.b.engine) }
            try {
                for (ru in listOf(false, true)) {
                    Lang.set(if (ru) "ru" else "en")
                    val preview = if (ru) "Предпросмотр для bb" else "Preview task for bb"
                    val send = if (ru) "Отправить в bb один раз" else "Send once to bb"
                    val allow =
                        if (ru) "Разрешить этот режим bb только для этого запуска"
                        else "Allow this bb mode for this run only"
                    val scene = onUi {
                        ImageComposeScene(440, 900) {
                            CompositionLocalProvider(
                                LocalPalette provides if (ru) LIGHT else DARK
                            ) {
                                BbExecutionPanel(app, plan.job, plan.server, binding.value)
                            }
                        }
                    }
                    fun label(text: String) =
                        scene.chatNodes().firstOrNull { node ->
                            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                                it.text == text
                            }
                        }
                    fun click(text: String) {
                        val at = checkNotNull(label(text)) { text }.boundsInRoot.center
                        scene.mouse(PointerEventType.Press, at)
                        scene.mouse(PointerEventType.Release, at)
                    }
                    try {
                        repeat(2) {
                            onUi { click(preview) }
                            waitFor("bb preview", 60) { label(send) != null }
                            onUi {
                                click(send)
                                yes(label(send) != null)
                                click(allow)
                                binding.value = null
                                yes(label(send) == null)
                                binding.value = plan.binding
                                yes(label(send) == null)
                            }
                        }
                    } finally {
                        onUi { scene.close() }
                    }
                }
                same(0, bench.a.spawn)
            } finally {
                Lang.set("en")
            }
        }
    }
}
