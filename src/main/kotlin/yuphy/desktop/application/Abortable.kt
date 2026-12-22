package yuphy.desktop.application

/** What waits for an answer of somebody and can be broken off. */
interface Abortable {
    fun abort()
}
