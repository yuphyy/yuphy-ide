package yuphy.desktop.ui.state

/** What stands on the left side of the window. */
enum class Side {
    CHATS,
    FILES,
    COMMIT,
}

/** What stands at the bottom of the window. */
enum class Bottom {
    TERMINAL,
    AGENTS,
}

/** A page of the settings. */
enum class Page {
    GENERAL,
    MODEL,
    BB,
    TEAM,
    AGENT,
    SKILLS,
    MCP,
    COMMITS,
    ABOUT,
}
