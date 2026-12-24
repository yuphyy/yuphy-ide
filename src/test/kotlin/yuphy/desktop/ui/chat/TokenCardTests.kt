package yuphy.desktop.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.TokenUsage
import yuphy.desktop.domain.team.TaskTokens
import yuphy.desktop.testing.*
import yuphy.desktop.ui.theme.DARK
import yuphy.desktop.ui.theme.LIGHT
import yuphy.desktop.ui.theme.LocalPalette
import yuphy.engine.common.Lang

@OptIn(ExperimentalComposeUiApi::class)
internal fun tokenCardTests() {
    test("task tokens: partial data, participant, source, expand and collapse in both languages") {
        val message =
            Message().apply {
                done = true
                model = "Lead model"
                usage =
                    TokenUsage().apply {
                        input = 800
                        output = 100
                        team = 70
                    }
                parts.add(
                    AnswerPart().apply {
                        type = "step"
                        tool = "Agent"
                        label = "Scout"
                        role = "help"
                        tokens = 70
                        outside = false
                    }
                )
                parts.add(
                    AnswerPart().apply {
                        type = "step"
                        tool = "Agent"
                        role = "helper"
                        label = "Remote"
                    }
                )
            }
        val report = TaskTokens.of(message)
        onUi {
            try {
                for ((lang, palette) in listOf("ru" to LIGHT, "en" to DARK)) {
                    Lang.set(lang)
                    val scene =
                        ImageComposeScene(340, 620) {
                            CompositionLocalProvider(LocalPalette provides palette) {
                                TokenCard(report)
                            }
                        }
                    try {
                        fun nodes(): List<SemanticsNode> {
                            Snapshot.sendApplyNotifications()
                            scene.render().close()
                            return scene.semanticsOwners.flatMap {
                                it.rootSemanticsNode.tokenNodes()
                            }
                        }
                        fun labels() =
                            nodes()
                                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                                .map { it.text }
                        fun toggle() {
                            val header = nodes().single { SemanticsActions.OnClick in it.config }
                            yes(header.config[SemanticsActions.OnClick].action!!.invoke())
                        }
                        val labels = labels()
                        yes(
                            "970" in labels &&
                                "900" in labels &&
                                "Scout" in labels &&
                                "Remote" in labels,
                            labels.toString(),
                        )
                        yes((if (lang == "ru") "Неполные данные" else "Partial data") in labels)
                        yes(
                            (if (lang == "ru") "bb не сообщил расход"
                            else "bb did not report usage") in labels
                        )
                        yes(labels.none { '$' in it || '₽' in it })
                        toggle()
                        yes("Scout" !in labels() && "970" in labels())
                        toggle()
                        yes("Scout" in labels())
                    } finally {
                        scene.close()
                    }
                }
            } finally {
                Lang.set("en")
            }
        }
    }
    test("task tokens: missing bb usage is visible without opening the card") {
        val report =
            TaskTokens.of(
                Message().apply {
                    done = true
                    bbTask = BbTask()
                }
            )
        onUi {
            val scene = ImageComposeScene(300, 100) { TokenCard(report) }
            try {
                scene.render().close()
                val labels =
                    scene.semanticsOwners
                        .flatMap { it.rootSemanticsNode.tokenNodes() }
                        .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                        .map { it.text }
                yes("bb did not report usage" in labels && "0" !in labels)
            } finally {
                scene.close()
            }
        }
    }
}

private fun SemanticsNode.tokenNodes(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.tokenNodes() }
