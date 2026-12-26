// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.Gson
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.port.BbModels
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.desktop.domain.bb.BbAgent
import yuphy.desktop.domain.bb.BbCatalog
import yuphy.desktop.domain.bb.BbModel
import yuphy.desktop.domain.bb.BbModelOption
import yuphy.desktop.domain.bb.BbServer
import yuphy.engine.llm.Efforts

/**
 * What servers of bb can offer: it is asked seldom and kept between starts of the program, so the
 * list of models opens at once. The state belongs to the thread of the interface.
 */
class BbModelCatalog(
    private val app: AppServices,
    private val background: (() -> Unit) -> Unit,
    private val ui: (() -> Unit) -> Unit,
    private val changed: () -> Unit,
) : BbModels {
    private class Saved(val shelves: Map<String, BbCatalog> = emptyMap())

    private val file: Path = app.home.resolve("bb-models.json")
    /** The engine reads names from here too. */
    private val shelves =
        ConcurrentHashMap(
            runCatching { Gson().fromJson(Files.readString(file), Saved::class.java)?.shelves }
                .getOrNull() ?: emptyMap()
        )
    private val asked = HashMap<String, Long>()
    private val busy = HashSet<String>()
    private val wrong = HashMap<String, String>()

    fun busy(b: BbServer) = b.id in busy

    fun problem(b: BbServer): String? = wrong[b.id]

    fun known(b: BbServer): Boolean = shelves[b.id]?.agents?.isNotEmpty() == true

    override fun agents(b: BbServer): List<BbAgent> =
        shelves[b.id]?.agents?.filter { it.models.isNotEmpty() } ?: emptyList()

    override fun options(b: BbServer): List<BbModelOption> =
        agents(b).flatMap { a ->
            a.models.map { m -> BbModelOption(a.id + "/" + m.id, title(a, m), m.efforts, m.effort) }
        }

    private fun title(a: BbAgent, m: BbModel): String =
        if (a.models.size == 1 && (m.name.isEmpty() || m.main && m.efforts.isEmpty())) a.name
        else a.name + " · " + m.name.ifEmpty { m.id }

    override fun name(b: BbServer, pick: String): String {
        options(b)
            .firstOrNull { it.id == pick }
            ?.let {
                return it.name
            }
        val agent = pick.substringBefore('/')
        val model = pick.substringAfter('/', "")
        return listOf(
                agents(b).firstOrNull { it.id == agent }?.name ?: agent,
                model.substringAfterLast('/'),
            )
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
    }

    override fun efforts(b: BbServer, pick: String): List<Efforts.Choice> {
        val agent = pick.substringBefore('/')
        val of =
            options(b).firstOrNull { it.id == pick }
                ?: agents(b)
                    .firstOrNull { it.id == agent }
                    ?.models
                    ?.let { all -> all.firstOrNull { it.main } ?: all.firstOrNull() }
                    ?.takeIf { '/' !in pick }
                    ?.let { BbModelOption(pick, "", it.efforts, it.effort) }
        val auto =
            tr("Auto", "Авто") +
                (of?.effort
                    ?.takeIf { it.isNotEmpty() && of.efforts.isNotEmpty() }
                    ?.let { " (" + Efforts.label(it).lowercase() + ")" } ?: "")
        return listOf(Efforts.Choice("", auto)) +
            (of?.efforts?.map { Efforts.Choice(it, Efforts.label(it)) } ?: emptyList())
    }

    override fun quick(b: BbServer, pick: String): String =
        efforts(b, pick.ifEmpty { b.pick })
            .drop(1)
            .map { it.value() }
            .let { all -> all.firstOrNull { it == "low" } ?: all.firstOrNull() ?: "" }

    /** Asks the server when its list is old. */
    fun refresh(b: BbServer, force: Boolean = false) {
        if (!b.ready || b.id in busy) return
        val now = System.currentTimeMillis()
        if (!force && (now - (asked[b.id] ?: 0) < AGAIN || now - (shelves[b.id]?.at ?: 0) < OLD))
            return
        asked[b.id] = now
        busy.add(b.id)
        changed()
        background {
            var got: List<BbAgent>? = null
            var problem: String? = null
            try {
                got = app.bb.connect(b).use { it.catalog() }
            } catch (e: IOException) {
                problem = bbProblem(e.message ?: e.toString())
            } catch (e: RuntimeException) {
                app.log("Models of bb were not read", e)
                problem =
                    tr(
                        "bb gave an answer the program does not understand.",
                        "bb прислал непонятный ответ.",
                    )
            }
            ui {
                busy.remove(b.id)
                if (problem == null) wrong.remove(b.id) else wrong[b.id] = problem
                if (got != null) {
                    shelves[b.id] = BbCatalog(System.currentTimeMillis(), got)
                    val text = Gson().toJson(Saved(HashMap(shelves)))
                    background { runCatching { writeAtomically(file, text) } }
                }
                changed()
            }
        }
    }

    companion object {
        /** A list is good for so long. */
        private const val OLD = 60 * 60_000L
        /** After a failure the server is left alone for so long. */
        private const val AGAIN = 3 * 60_000L
    }
}

/** "Codex · GPT-5.5", or the name of the server when it decides itself. */
fun AppServices.bbModelName(server: BbServer, pick: String): String =
    if (pick.isEmpty())
        listOf(server.title, server.agentName).filter { it.isNotEmpty() }.joinToString(" · ")
    else bbModels?.name(server, pick) ?: pick.replace("/", " · ")
