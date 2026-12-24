// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.kit

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import yuphy.desktop.common.tr
import yuphy.engine.common.Lang

/** @param exact names the hour as well */
fun day(at: Long, exact: Boolean = false): String {
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochMilli(at).atZone(zone)
    val days = ChronoUnit.DAYS.between(time.toLocalDate(), LocalDate.now(zone))
    val locale = if (Lang.russian()) Locale.of("ru") else Locale.ENGLISH
    if (exact)
        return time.format(
            DateTimeFormatter.ofPattern(if (days == 0L) "HH:mm" else "d MMMM, HH:mm", locale)
        )
    return when {
        days <= 0 -> time.format(DateTimeFormatter.ofPattern("HH:mm"))
        days == 1L -> tr("yesterday", "вчера")
        days < 7 -> time.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale)
        else ->
            time.format(
                DateTimeFormatter.ofPattern(
                    if (time.year == LocalDate.now(zone).year) "d MMM" else "d MMM yyyy",
                    locale,
                )
            )
    }
}
