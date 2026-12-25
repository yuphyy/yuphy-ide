// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.*
import yuphy.desktop.ui.agents.PixelAgent
import yuphy.desktop.ui.agents.Pose
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.StudioColors
import yuphy.desktop.ui.theme.c

@Composable
internal fun Portrait(member: TeamMember, modifier: Modifier) {
    val palette = c
    val colors = remember(palette) { StudioColors(palette) }
    val look = member.appearance
    Canvas(
        modifier.semantics { contentDescription = look.color.title + " · " + look.helmet.title }
    ) {
        PixelAgent(this, colors, look, Pose.REST, 0).draw()
    }
}

@Composable
internal fun AvatarEditor(member: TeamMember, team: AgentTeam, change: (TeamMember) -> Unit) {
    val palette = c
    val colors = remember(palette) { StudioColors(palette) }
    val look = member.appearance
    fun apply(avatar: AgentAvatar) = change(member.copy(avatar = avatar.code))
    Row(
        Modifier.fillMaxWidth().border(1.dp, c.line, round(12)).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Portrait(
            member,
            Modifier.size(112.dp)
                .background(Brush.verticalGradient(listOf(colors.sky, colors.horizon)), round(8))
                .padding(8.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(
                    tr("Appearance", "Облик") + " · " + member.name,
                    Modifier.weight(1f),
                    weight = FontWeight.SemiBold,
                    lines = 1,
                )
                Action(
                    tr("Reset look", "Исходный вид"),
                    Look.QUIET,
                    enabled = member.avatar != null,
                    small = true,
                ) {
                    change(member.copy(avatar = null))
                }
            }
            WrapRow {
                for (color in SuitColor.entries) Swatch(color, colors, look.color == color) {
                    apply(look.copy(color = color))
                }
            }
            WrapRow {
                Dropdown(
                    look.helmet.title,
                    {
                        Helmet.entries.map { helmet ->
                            Choice(helmet.title, "", helmet == look.helmet) {
                                apply(look.copy(helmet = helmet))
                            }
                        }
                    },
                    Modifier.width(160.dp),
                    framed = true,
                    header = tr("Helmet", "Шлем"),
                )
                Action(tr("New look", "Новый облик"), Look.SOFT) {
                    val others = team.members.filter { it.id != member.id }.map { it.appearance }
                    apply(look.shuffle(others + AgentAvatar.pilot))
                }
            }
        }
    }
}

@Composable
private fun Swatch(color: SuitColor, colors: StudioColors, active: Boolean, choose: () -> Unit) {
    Tip(color.title) {
        Box(
            Modifier.size(28.dp)
                .press(
                    round(14),
                    Color.Transparent,
                    c.raise,
                    role = Role.RadioButton,
                    onClick = choose,
                )
                .semantics {
                    contentDescription = color.title
                    selected = active
                }
                .border(2.dp, if (active) c.ink else Color.Transparent, round(14))
                .padding(4.dp)
                .background(colors.armor(color).base, round(10))
                .border(1.dp, c.ink.copy(alpha = 0.14f), round(10))
        )
    }
}

internal val Helmet.title: String
    get() =
        when (this) {
            Helmet.BEACON -> tr("Beacon", "Маяк")
            Helmet.EARS -> tr("Cat ears", "Кошачьи уши")
            Helmet.SPROUT -> tr("Sprout", "Росток")
            Helmet.HEADSET -> tr("Headset", "Наушники")
            Helmet.CAP -> tr("Graduation cap", "Конфедератка")
            Helmet.DISH -> tr("Satellite", "Спутник")
            Helmet.WINGS -> tr("Wings", "Крылья")
            Helmet.LAMP -> tr("Lamp", "Фонарик")
        }

internal val SuitColor.title: String
    get() =
        when (this) {
            SuitColor.GOLD -> tr("Gold", "Золото")
            SuitColor.CORAL -> tr("Coral", "Коралл")
            SuitColor.MINT -> tr("Mint", "Мята")
            SuitColor.BLUE -> tr("Azure", "Лазурь")
            SuitColor.LILAC -> tr("Lilac", "Сирень")
            SuitColor.ORANGE -> tr("Orange", "Апельсин")
            SuitColor.LIME -> tr("Lime", "Лайм")
            SuitColor.ROSE -> tr("Rose", "Роза")
        }
