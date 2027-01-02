// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.runtime.mutableStateOf
import java.nio.file.Files
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.*
import yuphy.engine.common.Cancel

internal fun editDeskTests() {
    test(
        "Exact edit refreshes a clean tab, preserves explicit undo and blocks stale draft versions"
    ) {
        scenario {
            val version =
                store.approve(
                    task,
                    Outline(spec, worker = assignment.worker, team = "alone"),
                    null,
                    true,
                )
            store.options(task, Automation(), Recipients(worker = assignment.worker))
            val file = task.dir.resolve("Example.kt")
            val before = Files.readAllBytes(file)
            val files = onBoard {
                view.openProject(task.dir, show = false, task = task)
                board.live(task)!!.editor
            }
            val tab = onBoard {
                files.open(file)
                files.current as Tab.OpenFile
            }
            waitFor("editable source") { onBoard { files.content(tab)?.editSource != null } }
            onBoard {
                files.edit(tab)
                yes(tab.draft != null)
                board.specs.open(task, SpecTab.RUN)
            }
            settled()
            val editor = onBoard { board.specs.editor!! }
            val request = onBoard {
                val settings = editor.runSettings
                CodeRequest(
                    version,
                    spec.criteria.first().id,
                    CodeScope("", "Example.kt", 1),
                    CodingChoice(),
                    settings.recipients(),
                    settings.access,
                    settings.options,
                    null,
                    null,
                )
            }
            val plan = CodingPlanner(fixture.app, Cancel(), request, emptyMap()).preview()
            fun open() = onBoard { EditDesk(editor, request, mutableStateOf(null)) }
            fun complete(action: () -> Unit, desk: EditDesk) {
                onBoard(action)
                waitFor("edit step", 90) { onBoard { !desk.busy } }
            }
            fun prepare(desk: EditDesk) =
                complete(
                    {
                        desk.prepare(
                            plan,
                            EditFormat.MARKERS,
                            listOf(listOf(plan.context.target!!)),
                        )
                    },
                    desk,
                )
            val stale = open()
            onBoard {
                val draft = tab.draft!!
                val text = draft.text
                draft.change("unsaved")
                draft.change(text)
            }
            prepare(stale)
            onBoard { yes(stale.offer == null && stale.note.isNotEmpty()) }
            val desk = open()
            prepare(desk)
            complete(
                {
                    val markers = desk.offer!!.envelope
                    desk.submit(markers.begin + "\nchanged\n" + markers.end)
                },
                desk,
            )
            onBoard { yes(desk.proposal != null, desk.note) }
            complete({ desk.apply() }, desk)
            onBoard { yes(desk.canRestore && tab.draft == null, desk.note) }
            yes(!Files.readAllBytes(file).contentEquals(before))
            complete({ desk.restore() }, desk)
            onBoard { yes(desk.report?.states?.values?.single() == EditState.RESTORED, desk.note) }
            yes(Files.readAllBytes(file).contentEquals(before))
            yes(provider.requests.isEmpty())
        }
    }
}
