package yuphy.desktop.application.chat

/** A model to choose for a chat. */
class ModelChoice(
    /** Id of the connection or of the server of bb. */
    val connection: String,
    /** Empty for the main one of the connection. */
    val model: String,
    val label: String,
    val hint: String,
    val chosen: Boolean,
    /** The server of bb it stands on. */
    val group: String = "",
    /** New chats begin with it. */
    val main: Boolean = false,
)
