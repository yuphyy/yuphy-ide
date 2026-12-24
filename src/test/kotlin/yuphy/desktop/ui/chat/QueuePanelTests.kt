// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import yuphy.desktop.testing.*
import yuphy.desktop.ui.theme.DARK
import yuphy.desktop.ui.theme.LIGHT
import yuphy.desktop.ui.theme.LocalPalette
import yuphy.engine.common.Lang

@OptIn(ExperimentalComposeUiApi::class)
internal fun queuePanelTests(bench: Bench) {
    test("queue panel: move, edit and collapse in English and Russian") {
        onUi {
            val a = bench.ws.answers
            try {
                for (ru in listOf(false, true)) {
                    Lang.set(if (ru) "ru" else "en")
                    a.submit("A", true)
                    a.submit("B", true)
                    var generation by mutableIntStateOf(0)
                    val scene =
                        ImageComposeScene(392, 210) {
                            CompositionLocalProvider(
                                LocalPalette provides if (ru) LIGHT else DARK
                            ) {
                                generation
                                QueueList(a, a.queue.toList(), false, true, emptySet()) {
                                    error("unexpected send")
                                }
                            }
                        }
                    try {
                        scene.clickChatControl(if (ru) "Переместить выше" else "Move up")
                        same(listOf("B", "A"), a.queue.map { it.text })
                        generation++
                        scene.clickChatControl(
                            if (ru) "Изменить сообщение в очереди" else "Edit queued message"
                        )
                        same("A", a.editing!!.draft.text)
                        a.cancelEdit()
                        scene.clickChatControl(if (ru) "Свернуть очередь" else "Hide queue")
                        scene.clickChatControl(if (ru) "Показать очередь" else "Show queue")
                        same(2, a.queue.size)
                    } finally {
                        scene.close()
                        a.cancelEdit()
                        a.queue.toList().forEach { a.outbox.remove(it) }
                    }
                }
            } finally {
                Lang.set("en")
            }
        }
    }
}
