// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application

import com.google.gson.JsonArray
import java.nio.file.Files
import java.nio.file.Path
import yuphy.engine.AgentEngine
import yuphy.engine.api.ProjectInfo
import yuphy.engine.change.FileJournal

/** Keeps what files were before somebody changes them. */
interface ChangeRecorder {
    fun remember(file: Path) =
        remember(file, if (Files.isRegularFile(file)) Files.readAllBytes(file) else null)

    /** @param old null for a file that did not exist */
    fun remember(file: Path, old: ByteArray?)

    /** Describes everything that has changed since the first call, for the chat. */
    fun save(): JsonArray
}

/** Changes of one answer: they can be compared and taken back. */
class AnswerChangeRecorder(
    private val app: AppServices,
    private val project: ProjectInfo,
    private val chat: String,
) : ChangeRecorder {
    private val journal = FileJournal()

    override fun remember(file: Path) = journal.remember(file)

    override fun remember(file: Path, old: ByteArray?) = journal.remember(file, old)

    override fun save(): JsonArray =
        journal.save(AgentEngine.chatDir(app, project.key(), chat), project.base())
}
