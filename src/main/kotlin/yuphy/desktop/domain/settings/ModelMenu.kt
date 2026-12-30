// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.settings

import yuphy.desktop.common.tr
import yuphy.engine.common.Secrecy
import yuphy.engine.llm.Models

/** Keep the actual destination visible, even if a connection was renamed or repurposed. */
internal fun Settings.providerNames(): Map<String, String> {
    val providers = connections().filter { it.ready }.groupBy { it.host.substringAfterLast('@') }
    return buildMap {
        for ((host, group) in providers) {
            val names = group.groupingBy { it.name.trim() }.eachCount()
            for ((index, connection) in group.withIndex()) {
                val name = connection.name.trim()
                val suffix =
                    when {
                        group.size == 1 -> ""
                        name.isBlank() || names[name] != 1 -> " #${index + 1}"
                        else -> " · $name"
                    }
                put(connection.id, Secrecy.mask(host + suffix))
            }
        }
    }
}

/**
 * Only collapse spelling variants of an unambiguous CLI catalog ID. An existing assignment retains
 * its exact ID. Provider IDs and saved settings stay untouched.
 */
internal fun Connection.menuIds(ids: List<String>, selected: String): Set<String> {
    if (!codex || codexModels.isEmpty()) return ids.toSet()
    val catalog = codexModels.groupBy { it.id().lowercase() }
    return buildSet {
        for ((key, variants) in ids.groupBy { it.lowercase() }) {
            val known = catalog[key]?.singleOrNull()?.id()
            if (known == null || known !in variants) addAll(variants)
            else add(if (selected in variants) selected else known)
        }
    }
}

internal fun Connection.menuModels(selected: String): List<Models.Option> {
    val options = models().toMutableList()
    if (codex && selected.isNotEmpty() && retains(selected) && options.none { it.id() == selected })
        options.add(Models.Option(selected, selected))
    val shown = menuIds(options.map { it.id() }, selected)
    return options.filter { it.id() in shown }
}

/** An arbitrarily long connection name must not push the model off a narrow button. */
internal fun Connection.modelCaption(destination: String, model: String) =
    when {
        destination == model -> model
        destination == host.substringAfterLast('@') -> "$destination · $model"
        else -> "$model · $destination"
    }

internal data class MenuModel(val connection: Connection, val actual: String, val label: String) {
    val id
        get() = if (actual == connection.model.trim()) "" else actual

    val hint
        get() = actual + " · " + connection.host.substringAfterLast('@')
}

/** Chat, team and settings must resolve the empty main-model alias identically. */
internal fun Settings.modelMenu(place: String, selected: String): List<MenuModel> {
    val all = connections().filter { it.ready }
    val names = providerNames()
    val menu =
        all.flatMap { c ->
            val main = c.model.trim()
            val pinned = if (c.id == place && selected.isNotBlank()) selected else main
            val options = c.menuModels(pinned)
            val missing =
                c.codex &&
                    options.any { it.id() == pinned } &&
                    c.models().none { it.id() == pinned }
            val alias = c.name.trim().takeUnless { c.codex }.orEmpty()
            options.map { option ->
                val label =
                    when {
                        c.codex && option.label() == c.host -> names.getValue(c.id)
                        missing && option.id() == pinned ->
                            option.label() + tr(" · not listed", " · вне каталога")
                        c.codex && all.size > 1 ->
                            c.modelCaption(names.getValue(c.id), option.label())
                        alias.isEmpty() || all.size == 1 -> option.label()
                        option.id() == main -> alias
                        else -> listOf(alias, option.label()).distinct().joinToString(" · ")
                    }
                MenuModel(c, option.id(), label)
            }
        }
    val counts = menu.groupingBy { it.label }.eachCount()
    return menu.map {
        if (counts[it.label] == 1) it
        else
            it.copy(label = it.connection.modelCaption(names.getValue(it.connection.id), it.actual))
    }
}
