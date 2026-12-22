package yuphy.desktop.common

val OS_NAME: String = System.getProperty("os.name", "").lowercase()

val WINDOWS = OS_NAME.startsWith("windows")

val MAC = OS_NAME.startsWith("mac")
