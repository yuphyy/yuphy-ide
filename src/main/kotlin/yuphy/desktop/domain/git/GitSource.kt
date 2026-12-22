package yuphy.desktop.domain.git

/** Where git can take a commit from: [config] goes before its command. */
class GitSource(val config: List<String>, val from: String, val ref: String)
