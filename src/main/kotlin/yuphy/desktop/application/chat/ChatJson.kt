// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import com.google.gson.Gson
import yuphy.desktop.domain.chat.ChatState

/** Chats of a project as they are kept on the disk. */
object ChatJson {
    private val gson = Gson()

    fun read(text: String): ChatState {
        // Gson can put explicit JSON nulls into non-null Kotlin fields. Missing fields
        // in older chats still use the defaults supplied by their constructors.
        val state = requireNotNull(gson.fromJson(text, ChatState::class.java))
        for (chat in requireNotNull(state.chats).requireNoNulls()) {
            for (message in requireNotNull(chat.messages).requireNoNulls()) {
                requireNotNull(message.parts).requireNoNulls()
                requireNotNull(message.files).requireNoNulls()
            }
        }
        return state
    }

    fun write(state: ChatState): String = gson.toJson(state)
}
