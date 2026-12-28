// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.nio.file.Path
import yuphy.desktop.domain.chat.EditedFile
import yuphy.desktop.domain.git.Change
import yuphy.engine.change.FileJournal

/** A tab in the right part of the window. Tabs with the same [key] take the place of each other. */
sealed class Tab(open val title: String) {
    abstract val key: String

    class OpenFile(file: Path, name: String) : Tab(file.fileName.toString()) {
        var file = file
            private set

        var name = name
            private set

        override val title
            get() = file.fileName.toString()

        override val key
            get() = keyOf(file)

        internal var missing = false
        internal var handledJump = 0

        internal fun move(path: Path, relative: String) {
            revision++
            file = path
            name = relative
            missing = false
        }

        internal var draft: FileDraft? = null
        internal var firstRow = 0
        internal var rowOffset = 0
        internal var editScroll = 0
        internal var caret = 0
        internal var revision = 0
        internal var view = DocumentViewMode.ORIGINAL
        internal val preview
            get() = view != DocumentViewMode.TEXT

        internal var page = 1
        internal var originalPage = 1
        internal var zoom = 100
        var line = 0
        /** A project search highlights text without selecting a whole line for the chat. */
        var selectLine = true
        /** Grows when the tab is asked to show a line again. */
        var jump = 0

        companion object {
            fun keyOf(file: Path) = "file:$file"
        }
    }

    /** What a file was and what it is now. */
    class Compare(
        val file: Path,
        val name: String,
        val before: String,
        /** Id of the chat, and a change of the agent in it that can be reverted or accepted. */
        val chat: String?,
        val edited: EditedFile?,
        /** A change that is not committed yet. */
        val change: Change?,
        internal val journal: FileJournal.SavedChange? = null,
        internal val selectedBlock: Int = 0,
    ) : Tab(file.fileName.toString()) {
        override val key = "diff:$file"
        internal var revision = 0
    }

    /** Read-only snapshots from a commit, bb or a comparison with an unsaved draft. */
    class Versions(
        val name: String,
        val commit: String,
        val before: String,
        val after: String,
        val draftFile: OpenFile? = null,
    ) : Tab(name.substringAfterLast('/')) {
        override val key = if (draftFile == null) "far:$name" else "draft:$name"
    }

    class Pulls : Tab("Pull Requests") {
        override val key = "pulls"
    }

    /** The picture of branches and the way of a change through them. */
    class GitFlow : Tab("Git Flow") {
        override val key = "flow"
    }
}
