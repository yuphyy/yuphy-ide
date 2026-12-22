package yuphy.desktop.domain.git

/**
 * A branch is being finished. The steps that are done already are recognized by git itself, so the
 * plan can be begun again after a conflict.
 */
data class FinishPlan(
    val kind: String = "",
    val branch: String = "",
    val into: List<String> = emptyList(),
    val tag: String = "",
    val note: String = "",
    val delete: Boolean = true,
)
