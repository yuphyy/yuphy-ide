// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.common

val OS_NAME: String = System.getProperty("os.name", "").lowercase()

val WINDOWS = OS_NAME.startsWith("windows")

val MAC = OS_NAME.startsWith("mac")
