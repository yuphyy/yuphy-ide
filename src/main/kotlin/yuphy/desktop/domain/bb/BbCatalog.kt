// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.bb

class BbProject(
    val id: String,
    val name: String,
    val git: String,
    val path: String,
    val machine: String = "",
)

class BbModel(
    val id: String = "",
    val name: String = "",
    val efforts: List<String> = emptyList(),
    val effort: String = "",
    val main: Boolean = false,
)

/** A program on a server of bb that writes code: Codex, Claude Code and others. */
class BbAgent(val id: String = "", val name: String = "", val models: List<BbModel> = emptyList())

class BbMachine(
    val id: String,
    val name: String,
    val connected: Boolean,
    val server: Boolean,
    /** It is the one this program runs on. */
    val here: Boolean,
)

/** Agents and models of one server, and when they were read. */
class BbCatalog(val at: Long = 0, val agents: List<BbAgent> = emptyList())

/** Something of a server that can answer: an agent with one of its models. */
class BbModelOption(val id: String, val name: String, val efforts: List<String>, val effort: String)
