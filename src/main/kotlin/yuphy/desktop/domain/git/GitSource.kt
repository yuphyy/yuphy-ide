// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

/** Where git can take a commit from: [config] goes before its command. */
class GitSource(val config: List<String>, val from: String, val ref: String)
