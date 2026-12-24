// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.common

import yuphy.engine.common.Lang

/** Both languages stand side by side, so a text can never be left without a translation. */
fun tr(en: String, ru: String): String = Lang.t(en, ru)

/** "3 files": English and Russian forms of a number. */
fun count(n: Int, one: String, many: String, ru1: String, ru2: String, ru5: String): String {
    if (!Lang.russian()) return "$n ${if (n == 1) one else many}"
    val word =
        when {
            n % 100 in 11..14 -> ru5
            n % 10 == 1 -> ru1
            n % 10 in 2..4 -> ru2
            else -> ru5
        }
    return "$n $word"
}

fun seconds(ms: Long): String {
    val s = ms / 1000
    return if (s < 60) tr("$s s", "$s с")
    else tr("${s / 60} min ${s % 60} s", "${s / 60} мин ${s % 60} с")
}
