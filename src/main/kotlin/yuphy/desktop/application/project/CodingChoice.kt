// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.engine.agent.AnalysisWindow
import yuphy.engine.api.Access
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.api.CapabilityPolicy.Decision
import yuphy.engine.api.CapabilityPolicy.Effect
import yuphy.engine.llm.Endpoint
import yuphy.engine.llm.MaterialRoute.Mode
import yuphy.engine.llm.ProviderProfile
import yuphy.engine.llm.ProviderProfile.Feature
import yuphy.engine.llm.RequestBudget

internal fun Mode.codeTitle() =
    when (this) {
        Mode.AUTO -> tr("Auto", "Авто")
        Mode.NATIVE -> tr("Native", "Нативная")
        Mode.HYBRID -> tr("Hybrid", "Гибридная")
        Mode.ASSISTED -> tr("Text preparation", "Подготовка текста")
    }

internal data class CodingChoice(
    val mode: Mode = Mode.AUTO,
    val control: Control = Control.AUTO,
    val tools: Boolean = false,
    val readOnly: Boolean = false,
    val diagram: Boolean = false,
) {
    fun decide(
        provider: ProviderProfile,
        agent: CodingProfile?,
        policy: CapabilityPolicy,
        access: Access,
        prepared: Boolean,
        steps: Int,
        guided: Boolean = false,
    ): CodingRoute {
        check(
            policy.decide(access, Effect.READ_PROJECT) == Decision.ALLOW &&
                provider.supports(Feature.TEXT)
        ) {
            assignmentChanged
        }
        val max = minOf(agent?.maxSteps ?: Int.MAX_VALUE, steps)
        check(max > 0) { noRoom }
        val read = readOnly || agent?.role?.let { it != "work" } == true
        val edit =
            !read && agent?.edit != false && policy.decide(access, Effect.WRITE) != Decision.DENY
        val terminal =
            !read &&
                agent?.terminal != false &&
                policy.decide(access, Effect.PROCESS) != Decision.DENY
        val permitted = agent?.tools ?: listOf("Read", "Grep", "Glob", "Edit", "Write")
        val direct =
            tools && RequestBudget.planned(provider, max, Long.MAX_VALUE) { true }.canOfferTools()
        val canRead = direct && "Read" in permitted
        val native = canRead && (read || edit && "Edit" in permitted) && !prepared
        val ceiling =
            if (guided && control == Control.AUTO && mode == Mode.AUTO)
                maxOf(Control.GUIDED, agent?.control ?: Control.AUTO)
            else agent?.control ?: Control.AUTO
        val options =
            buildList {
                    if (native) {
                        add(Mode.NATIVE to Control.AUTONOMOUS)
                        add(Mode.NATIVE to Control.ASSISTED)
                    }
                    if (canRead) {
                        if (read || edit && "Edit" in permitted)
                            add(Mode.HYBRID to Control.ASSISTED)
                        add(Mode.HYBRID to Control.GUIDED)
                    }
                    if (max > 1) add(Mode.ASSISTED to Control.GUIDED)
                    add(Mode.ASSISTED to Control.RESTRICTED)
                }
                .filter { it.second.ordinal >= ceiling.ordinal }
        val choice =
            options.firstOrNull {
                (mode == Mode.AUTO || it.first == mode) &&
                    (control == Control.AUTO || it.second == control)
            }
        check(choice != null) {
            tr(
                "Check Tools, profile limits and access. Available choices",
                "Проверьте Tools, ограничения профиля и доступ. Доступные варианты",
            ) + " · " + options.joinToString { it.first.codeTitle() + " / " + it.second.title() }
        }
        val (strategy, level) = choice
        val restricted = level == Control.RESTRICTED
        val names =
            if (strategy == Mode.ASSISTED) emptyList()
            else
                permitted.filter {
                    it in setOf("Read", "Grep", "Glob") ||
                        (level != Control.GUIDED && edit && it in setOf("Edit", "Write"))
                }
        val reason =
            when {
                restricted ->
                    tr("One selected block, no retries.", "Один выбранный блок, без повторов.")
                !canRead ->
                    tr(
                        "No confirmed tool reads. The IDE prepares text.",
                        "Чтение через Tools не подтверждено. IDE подготовит текст.",
                    )
                strategy == Mode.NATIVE ->
                    tr(
                        "Confirmed tools support this scope.",
                        "Подтверждённые инструменты подходят для этой области.",
                    )
                strategy == Mode.HYBRID ->
                    tr(
                        "Prepared input with permitted tools.",
                        "Подготовленные данные и разрешённые инструменты.",
                    )
                else ->
                    tr(
                        "Text only within the selected limits.",
                        "Только текст в выбранных пределах.",
                    )
            }
        return CodingRoute(
            strategy,
            level,
            reason,
            names,
            if (restricted) 1 else max,
            edit && !restricted,
            terminal && !restricted,
            read,
        )
    }
}

internal data class CodingRoute(
    val mode: Mode,
    val control: Control,
    val reason: String,
    val tools: List<String>,
    val limit: Int,
    val edit: Boolean,
    val terminal: Boolean,
    val reading: Boolean,
)

/** This is an estimate for a local draft. The transport must still measure the final envelope. */
internal data class CodingBudget(
    val available: Int,
    val estimated: Int,
    val bytes: Long,
    val reply: Int,
    val included: List<CodeEvidence>,
    val excluded: Int,
) {
    companion object {
        fun calculate(
            provider: ProviderProfile,
            options: Automation,
            brief: String,
            route: CodingRoute,
            context: CodeContext,
        ): CodingBudget {
            val gson = Gson()
            fun size(value: Any) = gson.toJson(value).toByteArray().size
            val ceiling =
                minOf(
                    provider.contextTokens(),
                    options.tokens.takeIf { it > 0 }?.toInt() ?: Int.MAX_VALUE,
                )
            val reply = provider.outputTokens().takeIf { it > 0 } ?: minOf(4096, ceiling / 4)
            val rules = 640
            val schemas = route.tools.size * 256
            val window = AnalysisWindow(ceiling, rules, 0, reply, maxOf(384, ceiling / 16), schemas)
            var bytes = size(brief).toLong()
            var tokens = (bytes.toInt() + 2) / 3
            check(options.valid && window.available() > tokens && reply > 0) { noRoom }
            val target = context.target
            val selected = context.related.filter { it.kind == EvidenceKind.SELECTION }
            val required = selected.ifEmpty { listOfNotNull(target) }
            val extra =
                context.related.filter {
                    it.kind != EvidenceKind.SELECTION && it.address != target?.address
                }
            val kept = mutableListOf<CodeEvidence>()
            for ((i, item) in (required + extra).withIndex()) {
                val n = size(item) + 1
                val cost = (n + 2) / 3
                val fits =
                    window.fits(
                        listOf(AnalysisWindow.Fragment(item.version, cost, n.toLong(), true)),
                        Int.MAX_VALUE - bytes,
                        tokens,
                        0,
                    ) && !options.exhausted((rules + schemas + reply + tokens + cost).toLong())
                if (i < required.size) check(fits) { noRoom }
                if (!fits || i >= required.size && route.control == Control.RESTRICTED) continue
                kept.add(item)
                bytes += n
                tokens += cost
            }
            check(!options.exhausted((rules + schemas + reply + tokens).toLong())) { noRoom }
            return CodingBudget(
                window.available(),
                tokens,
                bytes,
                reply,
                kept,
                required.size + extra.size - kept.size,
            )
        }
    }
}

internal val noRoom
    get() =
        tr(
            "The required input and reply do not fit. Narrow the selection or increase the budget.",
            "Обязательные данные и ответ не помещаются. Сузьте выборку или увеличьте бюджет.",
        )

internal fun declaredProfile(
    config: yuphy.engine.api.AgentConfig,
    endpoint: Endpoint,
    tools: Boolean,
    cli: Boolean,
): ProviderProfile {
    val profile = ProviderProfile.describe(config, endpoint)
    if (!tools || cli) return profile
    val declared =
        ProviderProfile.Evidence(
            ProviderProfile.Support.YES,
            ProviderProfile.Support.YES,
            ProviderProfile.Source.SETTINGS,
            profile.identity().adapterVersion(),
        )
    return ProviderProfile(
        profile.identity(),
        profile.contextTokens(),
        profile.outputTokens(),
        profile.features() + (ProviderProfile.Feature.TOOLS to declared),
    )
}
