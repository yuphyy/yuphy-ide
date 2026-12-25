// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.StudioColors
import yuphy.desktop.ui.theme.c

internal class Playback(autoplay: Boolean) {
    val example = StudioDemo()
    var index by mutableIntStateOf(0)
        private set

    var playing by mutableStateOf(autoplay)
        private set

    val ended
        get() = index == example.last

    fun toggle() {
        if (ended) index = 0
        playing = !playing
    }

    fun next() {
        if (!ended) index++
        if (ended) playing = false
    }
}

@Composable
internal fun DemoControls(demo: Playback, modifier: Modifier, exit: () -> Unit) {
    LaunchedEffect(demo, demo.playing, demo.index) {
        if (demo.playing) {
            delay(3700)
            demo.next()
        }
    }
    Row(
        modifier.padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Label(
            tr("Demo", "Демо") + " · ${demo.index+1}/${demo.example.last+1}",
            color = c.accent,
            weight = FontWeight.SemiBold,
        )
        Label(
            tr("No model calls", "Без запросов к модели"),
            Modifier.weight(1f),
            color = c.mute,
            size = 12.sp,
            lines = 1,
        )
        Action(
            when {
                demo.ended -> tr("Replay", "Сначала")
                demo.playing -> tr("Pause", "Пауза")
                else -> tr("Play", "Продолжить")
            },
            small = true,
        ) {
            demo.toggle()
        }
        if (!demo.ended) Action(tr("Next", "Дальше"), small = true) { demo.next() }
        Action(tr("Exit demo", "Выйти из демо"), Look.SOFT, small = true, onClick = exit)
    }
}

@Composable
internal fun Studio(
    scene: StudioScene,
    demo: Playback?,
    visible: Boolean,
    picked: String?,
    modifier: Modifier,
    pick: (String) -> Unit,
    details: @Composable () -> Unit,
) {
    val palette = c
    val colors = remember(palette) { StudioColors(palette) }
    val animate = LocalAnimations.current && visible && demo?.playing != false
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(animate) {
        while (animate) {
            delay(125)
            frame = (frame + 1) % 888
        }
    }
    Row(modifier) {
        BoxWithConstraints(Modifier.weight(1.85f).fillMaxHeight().clipToBounds()) {
            val compact = maxHeight < 125.dp
            val size = if (compact) 0.dp else minOf(160.dp, maxHeight - 77.dp)
            val width =
                (maxWidth / scene.agents.size).coerceIn(if (compact) 180.dp else 128.dp, 220.dp)
            if (!compact) Skyline(colors)
            val list = rememberLazyListState()
            LazyRow(
                Modifier.fillMaxSize(),
                state = list,
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(scene.agents, key = { it.id }) { agent ->
                    val selected = agent.id == picked
                    val base =
                        Modifier.width(width)
                            .fillMaxHeight()
                            .padding(horizontal = 3.dp, vertical = 5.dp)
                    val chosen = if (selected) c.accent.copy(alpha = 0.13f) else Color.Transparent
                    val clickable =
                        if (demo == null)
                            base.press(round(9), chosen, c.accent.copy(alpha = 0.1f)) {
                                pick(agent.id)
                            }
                        else base
                    val sprite: @Composable (Modifier) -> Unit = { canvas ->
                        Canvas(canvas) {
                            val tick =
                                if (animate || demo != null) frame + agent.avatar.code % 29 else 0
                            PixelAgent(this, colors, agent.avatar, agent.pose, tick).draw()
                        }
                    }
                    Tip(agent.name + " · " + agent.suit.title + "\n" + agent.activity) {
                        if (compact)
                            Row(clickable, verticalAlignment = Alignment.CenterVertically) {
                                sprite(Modifier.size(52.dp))
                                AgentName(agent, Modifier.weight(1f), false)
                            }
                        else
                            Column(
                                clickable,
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom,
                            ) {
                                sprite(Modifier.size(size))
                                AgentName(agent, Modifier.height(50.dp).fillMaxWidth(), true)
                            }
                    }
                }
            }
            if (
                maxHeight >= 180.dp &&
                    visible &&
                    (demo != null ||
                        scene.agents.any { it.pose == Pose.WORK || it.pose == Pose.WATCH })
            )
                Delivery(scene, list, colors, demo)
            if (list.canScrollForward || list.canScrollBackward)
                HorizontalScrollbar(
                    rememberScrollbarAdapter(list),
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(6.dp),
                )
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
        Box(Modifier.weight(1f).fillMaxHeight()) { details() }
    }
}

private val Suit.title: String
    get() =
        when (this) {
            Suit.PILOT -> tr("Lead", "Руководитель")
            Suit.BUILDER -> tr("Developer", "Исполнитель")
            Suit.SCOUT -> tr("Helper", "Помощник")
            Suit.INSPECTOR -> tr("Reviewer", "Ревьюер")
        }

@Composable
private fun AgentName(agent: StudioAgent, modifier: Modifier, centered: Boolean) {
    val color =
        when (agent.pose) {
            Pose.ASK,
            Pose.RETURN -> c.warn
            Pose.ERROR -> c.bad
            Pose.DONE -> c.ok
            Pose.REST,
            Pose.STOP -> c.mute
            else -> c.accent
        }
    Column(
        modifier.padding(horizontal = 5.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Dot(color, 6)
            Label(agent.name, weight = FontWeight.SemiBold, lines = 1)
        }
        Label(agent.activity, color = c.mute, size = 12.sp, lines = 1)
    }
}

@Composable
internal fun StudioFeed(scene: StudioScene, demo: Boolean, emptyTeam: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    val first = scene.exchanges.firstOrNull()
    LaunchedEffect(first) { scroll.scrollTo(0) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(vertical = 12.dp)) {
            Label(
                if (demo) tr("Demo conversation", "Диалог · демо")
                else tr("Activity", "Ход работы"),
                Modifier.padding(horizontal = 14.dp),
                weight = FontWeight.SemiBold,
            )
            if (scene.exchanges.isEmpty()) {
                Note(
                    scene.agents.first().let { it.name + " · " + it.activity },
                    Modifier.padding(start = 14.dp, end = 14.dp, top = 9.dp),
                )
                if (scene.agents.size == 1) emptyTeam()
                else
                    Note(
                        tr(
                            "Task handoffs will appear here. Select an agent to inspect its steps.",
                            "Здесь будут видны передачи задач. Нажмите на агента, чтобы открыть его шаги.",
                        ),
                        Modifier.padding(14.dp),
                    )
            }
            for ((index, item) in scene.exchanges.withIndex()) {
                val newest = index == 0
                Column(
                    Modifier.fillMaxWidth()
                        .padding(start = 10.dp, end = 14.dp, top = 7.dp)
                        .then(
                            if (newest) Modifier.background(c.soft, round(8)).enterPanel(item)
                            else Modifier
                        )
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                ) {
                    Label(
                        item.from + " → " + item.to,
                        color = if (newest) c.accent else c.mute,
                        weight = FontWeight.SemiBold,
                        size = 12.sp,
                        lines = 2,
                    )
                    Label(item.text, size = 13.sp)
                }
            }
        }
        Scroller(scroll)
    }
}

@Composable
private fun Skyline(colors: StudioColors) {
    Canvas(Modifier.fillMaxSize().padding(bottom = 55.dp)) {
        val u = 3.dp.toPx()
        val floor = size.height - 3 * u
        drawRect(Brush.verticalGradient(listOf(colors.sky, colors.horizon)))
        for (i in 0..(size.width / (13 * u)).toInt()) {
            val x = (i * 13 + 5) * u
            val y = (4 + (i * 17) % 11) * u
            drawRect(colors.star, Offset(x, y), Size(u, u))
            if (i % 4 == 0) {
                drawRect(colors.star, Offset(x - u, y), Size(3 * u, u))
                drawRect(colors.star, Offset(x, y - u), Size(u, 3 * u))
            }
        }
        for (layer in 0..1) {
            val width = if (layer == 0) 11 else 8
            for (i in 0..(size.width / (width * u)).toInt()) {
                val x = i * width * u
                val height =
                    minOf(
                        floor * 0.62f,
                        (if (layer == 0) 9 + (i * 19) % 17 else 4 + (i * 13) % 9) * u,
                    )
                val shade = if (layer == 0) colors.distant else colors.roof
                drawRect(shade, Offset(x, floor - height), Size(width * u, height))
                if (i % 3 == 0)
                    drawRect(shade, Offset(x + 2 * u, floor - height - 2 * u), Size(4 * u, 2 * u))
                for (row in 1..(height / (3 * u)).toInt()) for (k in 0..1) if (
                    (row + i + k) % 3 == 0
                )
                    drawRect(
                        colors.window,
                        Offset(x + (2 + k * 3) * u, floor - height + (row * 3 - 2) * u),
                        Size(u * 2, u),
                    )
            }
        }
        drawRect(colors.desk, Offset(0f, floor), Size(size.width, 3 * u))
        drawRect(colors.edge, Offset(0f, floor), Size(size.width, u))
    }
}
