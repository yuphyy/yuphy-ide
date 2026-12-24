// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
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
    test("token chart: one sector per cost, including only unassigned team usage") {
        val message =
            Message().apply {
                done = true
                usage =
                    TokenUsage().apply {
                        input = 6900
                        output = 1400
                        team = 3700
                    }
                fun person(name: String, amount: Int, owner: String = "") {
                    parts.add(
                        AnswerPart().apply {
                            id = parts.size.toString()
                            type = "step"
                            tool = "Agent"
                            role = "work"
                            label = name
                            tokens = amount
                            parent = owner
                        }
                    )
                }
                person("Dev", 1600)
                person("Dev", 1200)
                person("Reviewer", 900)
                person("Inside bb", 300, "2")
            }
        val chart = requireNotNull(TokenChart.of(TaskTokens.of(message)))
        same(12000L, chart.total)
        same(listOf(8300L, 2800L, 900L, 0L), chart.amounts)
        same(null, chart.color(3, DARK))
        yes(chart.color(0, DARK) != chart.color(1, DARK))
        message.parts[2].tokens = 0
        val partial = requireNotNull(TokenChart.of(TaskTokens.of(message)))
        same(listOf(8300L, 2800L, 0L, 900L), partial.amounts)
        same(null, partial.color(2, LIGHT))
        message.usage!!.team = 2800
        same(11100L, TokenChart.of(TaskTokens.of(message))?.total)
    }
    test("token chart: split input and output only with a known matching total") {
        val message = Message().apply { done = true }
        fun chart() = TokenChart.of(TaskTokens.of(message))
        same(null, chart())
        message.usage = TokenUsage().apply { reported = 0 }
        same(null, chart())
        message.usage =
            TokenUsage().apply {
                input = 31
                output = 11
            }
        yes(chart()!!.splitLead)
        same(listOf(31L, 11L), chart()!!.amounts)
        message.usage!!.reported = 77
        same(null, chart())
    }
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
                        yes((if (lang == "ru") "Учтено" else "Known") in labels)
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
