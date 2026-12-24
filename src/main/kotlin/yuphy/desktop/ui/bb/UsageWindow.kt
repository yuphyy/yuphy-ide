// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.bb

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.delay
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbUsage
import yuphy.desktop.domain.bb.ProviderAccount
import yuphy.desktop.domain.bb.UsageLimit
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Overlay
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.Sheet
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.day
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.kit.silentClick
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

/** What the providers of bb have left: the same as on its card "Provider usage". */
@Composable
fun UsageWindow(app: App, first: BbServer) {
    app.live()
    val all = app.settings.bb.filter { it.ready }
    var id by remember { mutableStateOf(first.id) }
    val b = all.firstOrNull { it.id == id } ?: first
    LaunchedEffect(b.id) { app.usage.refresh(b) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }
    Overlay({ app.showUsage(null) }) {
        Sheet(Modifier.padding(top = 60.dp, bottom = 40.dp).width(600.dp).silentClick()) {
            UsageHeader(app, b, now)
            if (all.size > 1) ServerSwitch(all, b) { id = it.id }
            val scroll = rememberScrollState()
            Box {
                Column(
                    Modifier.fillMaxWidth()
                        .heightIn(max = 560.dp)
                        .verticalScroll(scroll)
                        .padding(start = 13.dp, end = 15.dp, top = 6.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    app.usage.problem(b)?.let { Label(it, color = c.bad, size = 12.5.sp) }
                    app.usage.of(b)?.let { UsageList(it, now) }
                }
                Scroller(scroll)
            }
        }
    }
}

@Composable
private fun UsageHeader(app: App, b: BbServer, now: Long) {
    val u = app.usage.of(b)
    val busy = app.usage.busy(b)
    Row(
        Modifier.fillMaxWidth().padding(start = 13.dp, end = 5.dp, top = 7.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Label(
                tr("Usage of providers in bb", "Использование провайдеров в bb"),
                size = 15.sp,
                weight = FontWeight.SemiBold,
            )
            Note(
                if (busy) tr("Asking bb…", "Спрашиваю bb…")
                else if (u != null) tr("Read ", "Прочитано ") + timeSince(now - u.at) else b.title
            )
        }
        Action(tr("Refresh", "Обновить"), Look.SOFT, small = true, enabled = !busy) {
            app.usage.refresh(b, true)
        }
        Spacer(Modifier.width(4.dp))
        IconButton(Icons.close, tr("Close", "Закрыть"), size = 28, glyph = 11) {
            app.showUsage(null)
        }
    }
}

@Composable
private fun ServerSwitch(all: List<BbServer>, now: BbServer, choose: (BbServer) -> Unit) =
    Box(Modifier.padding(horizontal = 13.dp, vertical = 4.dp)) {
        WrapRow {
            for (x in all) Action(
                x.title,
                if (x.id == now.id) Look.SOFT else Look.OUTLINE,
                small = true,
            ) {
                choose(x)
            }
        }
    }

@Composable
private fun UsageList(u: BbUsage, now: Long) {
    for (g in u.groups) {
        if (u.groups.size > 1 || !g.connected)
            Label(
                g.name + if (g.connected) "" else tr("  ·  not connected", "  ·  не на связи"),
                color = c.mute,
                weight = FontWeight.Medium,
            )
        if (g.problem.isNotEmpty()) Note(g.problem, color = c.warn)
        val missing = g.list.filter { it.state == "not_installed" }
        for (a in g.list) if (a !in missing) ProviderCard(a, now)
        if (missing.isNotEmpty())
            Note(
                tr("Not installed there: ", "Там не установлены: ") +
                    missing.joinToString { it.name }
            )
    }
    if (u.groups.all { it.list.isEmpty() && it.problem.isEmpty() })
        Note(tr("bb knows no providers with limits.", "bb не знает провайдеров с лимитами."))
}

private fun timeSince(ms: Long): String =
    if (ms < 60_000) tr("just now", "только что")
    else tr("${ms / 60_000} min ago", "${ms / 60_000} мин назад")

@Composable
private fun ProviderCard(a: ProviderAccount, now: Long) =
    Column(
        Modifier.fillMaxWidth()
            .background(c.raise, round(10))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(a.name, size = 14.sp, weight = FontWeight.SemiBold)
            if (a.plan.isNotEmpty()) {
                Spacer(Modifier.width(9.dp))
                Box(
                    Modifier.background(c.soft, round(6))
                        .padding(horizontal = 7.dp, vertical = 1.dp)
                ) {
                    Label(a.plan, color = c.accent, size = 11.5.sp, lines = 1)
                }
            }
            Spacer(Modifier.width(12.dp))
            Label(a.who, Modifier.weight(1f), color = c.mute, size = 12.sp, lines = 1)
        }
        when (a.state) {
            "unauthenticated" ->
                Label(
                    tr("Not signed in on the server.", "На сервере нет входа.") + spaced(a.note),
                    color = c.mute,
                )
            "expired" ->
                Label(
                    tr("The sign-in has expired.", "Вход устарел.") + spaced(a.note),
                    color = c.warn,
                )
            "error" ->
                Label(
                    a.note.ifEmpty {
                        tr("The provider gave no numbers.", "Провайдер не отдал цифры.")
                    },
                    color = c.warn,
                )
            else -> if (a.note.isNotEmpty()) Note(a.note, color = c.warn)
        }
        for (l in a.limits) LimitBar(l, now)
        if (a.state == "ok" && a.limits.isEmpty())
            Note(
                tr(
                    "This plan has no limits that bb can see.",
                    "Лимитов, которые видит bb, у этого тарифа нет.",
                )
            )
    }

private fun spaced(s: String) = if (s.isEmpty()) "" else " $s"

@Composable
private fun LimitBar(l: UsageLimit, now: Long) =
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val color = if (l.used >= 90) c.bad else if (l.used >= 75) c.warn else c.accent
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(l.label, Modifier.weight(1f), lines = 1)
            val spent = l.spent
            val room = l.room
            if (spent != null && room != null)
                Label(
                    money(spent) + tr(" of ", " из ") + money(room),
                    Modifier.padding(end = 12.dp),
                    color = c.mute,
                    size = 12.sp,
                )
            Label(percent(l.used), color = color, weight = FontWeight.SemiBold)
        }
        Box(Modifier.fillMaxWidth().height(7.dp).clip(round(4)).background(c.line)) {
            Box(
                Modifier.fillMaxWidth((l.used / 100).toFloat().coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(color, round(4))
            )
        }
        l.resets?.let {
            Note(
                tr("Starts anew ", "Обновится ") +
                    timeLeft(it, now) +
                    if (it > now) ", " + day(it, true) else ""
            )
        }
    }

private fun money(cents: Long) = "$" + String.format(Locale.ROOT, "%.2f", cents / 100.0)
