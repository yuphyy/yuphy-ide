// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.settings

import java.util.Random

/** The order of these choices is part of the saved appearance code. */
internal enum class SuitColor {
    GOLD,
    CORAL,
    MINT,
    BLUE,
    LILAC,
    ORANGE,
    LIME,
    ROSE,
}

internal enum class Helmet {
    BEACON,
    EARS,
    SPROUT,
    HEADSET,
    CAP,
    DISH,
    WINGS,
    LAMP,
}

internal enum class Eyes {
    ROUND,
    TALL,
    BROWS,
    GLASSES,
}

internal enum class Shell {
    STANDARD,
    WIDE,
    SLIM,
}

internal data class AgentAvatar(
    val color: SuitColor,
    val helmet: Helmet,
    val eyes: Eyes = Eyes.ROUND,
    val shell: Shell = Shell.STANDARD,
) {
    val code: Int
        get() =
            ((shell.ordinal * Eyes.entries.size + eyes.ordinal) * Helmet.entries.size +
                helmet.ordinal) * SuitColor.entries.size + color.ordinal

    /** Always change both features that can be seen even at the smallest scale. */
    fun shuffle(others: List<AgentAvatar>): AgentAvatar {
        val choices = combinations.filter { it.color != color && it.helmet != helmet }
        val taken = others.mapTo(hashSetOf()) { it.color to it.helmet }
        return choices.filterNot { (it.color to it.helmet) in taken }.randomOrNull()
            ?: choices.filterNot { it in others }.randomOrNull()
            ?: choices.random()
    }

    companion object {
        val pilot = AgentAvatar(SuitColor.GOLD, Helmet.BEACON, shell = Shell.WIDE)

        private val combinations = buildList {
            for (shell in Shell.entries) for (eyes in Eyes.entries) for (helmet in
                Helmet.entries) for (color in SuitColor.entries) add(
                AgentAvatar(color, helmet, eyes, shell)
            )
        }

        fun of(id: String, custom: Int? = null): AgentAvatar {
            custom
                ?.let { combinations.getOrNull(it) }
                ?.let {
                    return it
                }
            // java.util.Random has the same sequence on every supported platform.
            return combinations[Random(id.hashCode().toLong()).nextInt(combinations.size)]
        }
    }
}

internal val TeamMember.appearance: AgentAvatar
    get() = AgentAvatar.of(id, avatar)

/**
 * New agents can share a role. Give each a distinct silhouette and color combination when possible.
 */
internal fun TeamMember.forNewSlot(others: List<TeamMember>): TeamMember {
    val taken =
        (others.map { it.appearance } + AgentAvatar.pilot).map { it.color to it.helmet }.toSet()
    val first = copy(avatar = null)
    return generateSequence(first) { first.copy(id = Connection.newId()) }
        .take(24)
        .firstOrNull { candidate ->
            val look = candidate.appearance
            (look.color to look.helmet) !in taken && others.none { it.id == candidate.id }
        } ?: first
}
