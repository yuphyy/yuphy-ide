// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.state.App
import yuphy.engine.llm.Efforts

/** Models of all the providers and agents of all the servers of bb, as one list. */
internal fun allModels(
    app: App,
    s: Settings,
    place: String,
    model: String,
    pick: (String, String) -> Unit,
): List<Choice> =
    s.connections()
        .filter { it.ready }
        .flatMap { x ->
            x.models().mapIndexed { i, o ->
                val id = if (i == 0) "" else o.id()
                Choice(
                    if (i == 0) x.title else x.title + " · " + o.label(),
                    o.id() + " · " + x.host,
                    x.id == place && id == model,
                ) {
                    pick(x.id, id)
                }
            }
        } +
        s.bb
            .filter { it.ready }
            .flatMap { b ->
                listOf(
                    Choice(b.title, head = true) {},
                    Choice(
                        tr("As set in bb", "Как настроено в bb"),
                        b.agentName,
                        b.id == place && model.isEmpty(),
                    ) {
                        pick(b.id, "")
                    },
                ) +
                    app.bbModels.options(b).map { x ->
                        Choice(x.name, "", b.id == place && x.id == model) { pick(b.id, x.id) }
                    }
            }

/** How a choice from [everybody] is called; null when it is not in the settings. */
internal fun nameOfModel(app: App, s: Settings, place: String, model: String): String? {
    s.bb
        .firstOrNull { it.id == place }
        ?.let { b ->
            return if (model.isEmpty()) b.title else app.bbModels.name(b, model) + " · " + b.title
        }
    val of = s.connections().firstOrNull { it.id == place } ?: return null
    return if (model.isEmpty()) of.title
    else
        of.models().firstOrNull { it.id() == model }?.let { of.title + " · " + it.label() }
            ?: of.title
}

/** The levels of thinking of a choice from [everybody], when it has any. */
@Composable
internal fun ThinkingLevel(
    app: App,
    s: Settings,
    place: String,
    model: String,
    effort: String,
    change: (String) -> Unit,
) {
    app.live()
    val far = s.bb.firstOrNull { it.id == place }
    val of = s.connections().firstOrNull { it.id == place }
    val efforts =
        if (far != null) app.bbModels.efforts(far, model.ifEmpty { far.pick })
        else if (of != null) Efforts.choices(model.ifEmpty { of.model.trim() }, of.effort)
        else return
    if (efforts.size > 1)
        Item(tr("Thinking", "Размышление")) {
            Dropdown(
                (efforts.firstOrNull { it.value() == effort } ?: efforts[0]).label(),
                {
                    efforts.map { e ->
                        Choice(e.label(), chosen = e.value() == effort) { change(e.value()) }
                    }
                },
                Modifier.width(280.dp),
                framed = true,
            )
        }
}
