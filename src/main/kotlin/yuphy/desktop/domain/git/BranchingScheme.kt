// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

/** What a branch is for. */
enum class BranchKind(val id: String) {
    FEATURE("feature"),
    BUGFIX("bugfix"),
    RELEASE("release"),
    HOTFIX("hotfix"),
}

/**
 * Names of the branches as git-flow keeps them.
 *
 * @param develop empty when the project has no such branch: then everything begins from [main] and
 *   returns there
 * @param tag what stands before a version in a tag
 */
data class BranchingScheme(
    val main: String,
    val develop: String,
    val prefixes: Map<BranchKind, String>,
    val tag: String,
) {
    val full
        get() = develop.isNotEmpty()

    fun base(k: BranchKind): String = if (k == BranchKind.HOTFIX || !full) main else develop

    fun kind(branch: String): BranchKind? =
        BranchKind.entries.firstOrNull { k ->
            prefixes.getValue(k).let {
                it.isNotEmpty() && branch.startsWith(it) && branch.length > it.length
            }
        }

    fun short(branch: String): String =
        kind(branch)?.let { branch.removePrefix(prefixes.getValue(it)) } ?: branch
}
