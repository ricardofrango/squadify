package com.sportssoftw.squadcall.presentation.ui.livematch

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.PlayerMinutes
import com.sportssoftw.squadcall.presentation.ui.components.PlayerBadge
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.*

// The live console's Squad tab, as drawn in the "Plantel ao vivo" design (2026-12-16): a fixed header (the
// team's numbers, us against them, and five buttons to sort the players), then On pitch, Bench and Sent off.
// Each row is two lines: badge, name, minutes; and under it a strip of five fixed columns (goals, assists,
// shots, fouls, card) that line up from row to row. A stat at zero is a dimmed icon with no number, so the
// eye goes to who did something. Tapping a row opens the player's actions (a bench player: who goes off).

private val Amber = Color(0xFFF5A623)
private val GoalGreen = Color(0xFF66BB6A)
private val YellowCard = Color(0xFFF1C40F)
private val RedCard = Color(0xFFE74C3C)
private val SentOffRed = Color(0xFFC0392B)
private val SentOffHeading = Color(0xFFE57368)
private val MutedWhite = Color.White.copy(alpha = 0.62f)

/** A phone 360dp wide (and narrower) gets tighter columns and the short "N conc." label. */
private val NarrowWidth = 375.dp

/** More than this called up and the rows tighten, as before. */
private const val COMPACT_FROM = 14

private data class RowLook(val compact: Boolean, val narrow: Boolean) {
    val badge: Dp get() = if (compact) 26.dp else 30.dp
    val badgeText get() = if (compact) 12.sp else 13.sp
    val name get() = if (compact) 14.sp else 15.sp
    val minutes get() = if (compact) 20.sp else 24.sp
    val minutesWidth: Dp get() = if (compact) 40.dp else 46.dp
    val padding: Dp get() = if (compact) 6.dp else 9.dp
    val lineGap: Dp get() = if (compact) 2.dp else 4.dp
    val cellGap: Dp get() = if (narrow) 2.dp else 4.dp
}

/**
 * The Squad tab. [goalkeeperId] is whoever stands in goal now (slot 0 of the pitch): the "GK · N conceded" tag
 * is theirs. [canManage] false (a viewer) makes no row tappable. [sideBySide] (lying down) puts On pitch on the
 * left and Bench with Sent off on the right, under one row with the team's numbers and the sort buttons.
 */
@Composable
internal fun SquadMinutesTab(
    squad: DerivedSquad,
    minutes: SquadMinutes,
    summary: TeamSummary,
    goalkeeperId: String?,
    isPaused: Boolean,
    canManage: Boolean,
    sideBySide: Boolean,
    onPlayerClick: (SquadPlayerRow, onPitch: Boolean) -> Unit
) {
    var sort by rememberSaveable { mutableStateOf(LiveSquadSort.MINUTES) }
    val sorted = remember(squad, sort, minutes) { squad.sortedBy(sort, minutes) }
    val compact = minutes.calledUp > COMPACT_FROM
    val spacing = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val look = RowLook(compact, narrow = maxWidth < NarrowWidth)
        fun LazyListScope.rows(rows: List<SquadPlayerRow>, kind: RowKind) {
            items(rows, key = { it.player.id }) { row ->
                SquadStatRow(
                    row, kind, look, minutes,
                    isGoalkeeper = row.player.id == goalkeeperId,
                    isPaused = isPaused,
                    onClick = if (canManage && kind != RowKind.SENT_OFF) { { onPlayerClick(row, kind == RowKind.ON_PITCH) } } else null
                )
            }
        }
        fun LazyListScope.onPitch() {
            item(key = "heading-on-pitch") { SectionHeading(stringResource(Res.string.label_on_pitch_count, sorted.onPitch.size)) }
            rows(sorted.onPitch, RowKind.ON_PITCH)
        }
        fun LazyListScope.benchAndSentOff() {
            if (sorted.bench.isNotEmpty()) {
                item(key = "heading-bench") { SectionHeading("${stringResource(Res.string.label_bench)} ${sorted.bench.size}") }
                rows(sorted.bench, RowKind.BENCH)
            }
            if (sorted.sentOff.isNotEmpty()) {
                item(key = "heading-sent-off") { SectionHeading("${stringResource(Res.string.label_sent_off)} ${sorted.sentOff.size}", SentOffHeading) }
                rows(sorted.sentOff, RowKind.SENT_OFF)
            }
        }
        val listPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)

        if (sideBySide) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TeamSummaryCard(summary, Modifier.width(330.dp))
                    SortButtons(sort, { sort = it }, Modifier.weight(1f))
                }
                HeaderDivider()
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = listPadding, verticalArrangement = spacing) { onPitch() }
                    LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = listPadding, verticalArrangement = spacing) { benchAndSentOff() }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                // Fixed: only the players scroll under it.
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TeamSummaryCard(summary, Modifier.fillMaxWidth())
                    SortButtons(sort, { sort = it }, Modifier.fillMaxWidth())
                }
                HeaderDivider()
                LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = listPadding, verticalArrangement = spacing) {
                    onPitch(); benchAndSentOff()
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Fixed header
// ---------------------------------------------------------------------------------------------

/** The line under the fixed header: the list scrolls beneath it. */
@Composable
private fun HeaderDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
}

/** Shots, on goal, fouls and corners: "us – them", ours in white and theirs dimmer. */
@Composable
private fun TeamSummaryCard(summary: TeamSummary, modifier: Modifier = Modifier) {
    val cells = listOf(
        Res.string.fs_col_shots to summary.shots,
        Res.string.fs_col_shots_on_goal to summary.onGoal,
        Res.string.fs_col_fouls to summary.fouls,
        Res.string.md_corners to summary.corners
    )
    val description = stringResource(Res.string.lm_team_stats_desc)
    Row(
        modifier.background(CarbonGray, RoundedCornerShape(14.dp)).padding(horizontal = 4.dp, vertical = 7.dp)
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically
    ) {
        cells.forEachIndexed { i, (label, value) ->
            if (i > 0) Box(Modifier.width(1.dp).height(34.dp).background(Color.White.copy(alpha = 0.08f)))
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    stringResource(label).uppercase(), color = MutedWhite, maxLines = 1, overflow = TextOverflow.Clip,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                )
                Text(
                    buildAnnotatedString {
                        append("${value.us}")
                        withStyle(SpanStyle(color = MutedWhite, fontWeight = FontWeight.Medium)) { append(" – ${value.them}") }
                    },
                    color = Color.White, maxLines = 1,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

private fun LiveSquadSort.icon(): DrawableResource = when (this) {
    LiveSquadSort.MINUTES -> Res.drawable.ic_stat_minutes
    LiveSquadSort.GOALS -> Res.drawable.ic_stat_goal
    LiveSquadSort.ASSISTS -> Res.drawable.ic_stat_assist
    LiveSquadSort.SHOTS -> Res.drawable.ic_stat_shot
    LiveSquadSort.FOULS -> Res.drawable.ic_stat_foul
}

private fun LiveSquadSort.label(): StringResource = when (this) {
    LiveSquadSort.MINUTES -> Res.string.stats_minutes
    LiveSquadSort.GOALS -> Res.string.stats_goals
    LiveSquadSort.ASSISTS -> Res.string.stats_assists_short
    LiveSquadSort.SHOTS -> Res.string.fs_col_shots
    LiveSquadSort.FOULS -> Res.string.fs_col_fouls
}

/** Five equal buttons, one per column of the strip (so they are its legend); the chosen one is white. */
@Composable
private fun SortButtons(selected: LiveSquadSort, onSelect: (LiveSquadSort) -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(Res.string.lm_sort_players_by)
    Row(modifier.selectableGroup().semantics { contentDescription = description }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        LiveSquadSort.entries.forEach { sort ->
            val on = sort == selected
            val color = if (on) DeepCarbon else Color.White
            // The IconButton pattern: a 48dp touch target around the 44dp button, whose ripple is clipped to its shape.
            val shape = RoundedCornerShape(12.dp)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.fillMaxWidth().minimumInteractiveComponentSize().heightIn(min = 44.dp)
                        .clip(shape)
                        .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(sort) })
                        .background(if (on) Color.White else Color.Transparent, shape)
                        .border(1.dp, if (on) Color.White else Color.White.copy(alpha = 0.24f), shape),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                ) {
                    Icon(painterResource(sort.icon()), null, Modifier.size(16.dp), tint = color)
                    Text(
                        stringResource(sort.label()), color = color, maxLines = 1,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(text: String, color: Color = MutedWhite) {
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), color = color, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp))
    }
}

// ---------------------------------------------------------------------------------------------
// A player's row
// ---------------------------------------------------------------------------------------------

@Composable
private fun SquadStatRow(
    row: SquadPlayerRow,
    kind: RowKind,
    look: RowLook,
    minutes: SquadMinutes,
    isGoalkeeper: Boolean,
    isPaused: Boolean,
    onClick: (() -> Unit)?
) {
    val id = row.player.id
    val sentOff = kind == RowKind.SENT_OFF
    val bg = when (kind) {
        RowKind.ON_PITCH -> PitchGreen.copy(alpha = 0.16f)
        RowKind.BENCH -> CarbonGray
        RowKind.SENT_OFF -> SentOffRed.copy(alpha = 0.12f)
    }
    val border = when (kind) {
        RowKind.ON_PITCH -> BorderStroke(1.dp, PitchGreen.copy(alpha = 0.4f))
        RowKind.SENT_OFF -> BorderStroke(1.dp, SentOffRed.copy(alpha = 0.4f))
        RowKind.BENCH -> null
    }
    val text = if (sentOff) MutedWhite else Color.White
    val minutesColor = when {
        sentOff -> MutedWhite
        minutes.notPlayed(id) -> Amber
        isPaused && kind == RowKind.ON_PITCH -> Amber
        else -> Color.White
    }
    // Looks tappable by an arrow; without one (a viewer, a sent-off player) the strip runs to the edge.
    val tappable = onClick != null
    // One description for the whole row, naming only the stats that aren't zero; the visible texts and icons add nothing to it.
    val description = rowDescription(row, minutes.minutes(id), isGoalkeeper, sentOff)
    Surface(
        onClick = onClick ?: {}, enabled = tappable,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) { contentDescription = description },
        shape = RoundedCornerShape(14.dp), color = bg, border = border
    ) {
        Column(Modifier.clearAndSetSemantics { }.padding(horizontal = 10.dp, vertical = look.padding), verticalArrangement = Arrangement.spacedBy(look.lineGap)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The badge's own width (photo size + 8dp) is the gap to the name, and the strip's indent below.
                PlayerBadge(
                    row.player.photoUrl, row.player.shirtNumber,
                    photoSize = look.badge,
                    numberColor = if (sentOff) SentOffHeading else GoalGreen,
                    placeholderColor = Color.White.copy(alpha = 0.4f),
                    numberStyle = MaterialTheme.typography.titleSmall.copy(fontSize = look.badgeText, fontWeight = FontWeight.Black, fontFeatureSettings = "tnum")
                )
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "${row.player.firstName} ${row.player.lastName}",
                        color = text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = look.name, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isGoalkeeper) {
                        val conceded = row.stats.conceded
                        val label = if (look.narrow) stringResource(Res.string.lm_conceded_short, conceded)
                        else stringResource(if (conceded == 1) Res.string.lm_conceded_one else Res.string.lm_conceded_other, conceded)
                        Tag("${stringResource(Res.string.label_position_goalkeeper_short)} · $label")
                    }
                    if (row.stats.ownGoals > 0) {
                        val own = stringResource(Res.string.lm_own_goal_tag)
                        Tag(if (row.stats.ownGoals > 1) "$own ${row.stats.ownGoals}" else own)
                    }
                }
                Text(
                    mins(minutes.minutes(id)),
                    color = minutesColor, maxLines = 1, textAlign = TextAlign.End,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = look.minutes, lineHeight = look.minutes, fontWeight = FontWeight.Black, fontFeatureSettings = "tnum"),
                    modifier = Modifier.widthIn(min = look.minutesWidth)
                )
                if (tappable) {
                    Icon(painterResource(Res.drawable.ic_chevron_right), null, Modifier.padding(start = 4.dp).size(16.dp), tint = Color.White.copy(alpha = 0.4f))
                }
            }
            StatStrip(row.stats, look, textColor = text, modifier = Modifier.fillMaxWidth().padding(start = look.badge + 8.dp, end = if (tappable) 12.dp else 0.dp))
            if (!look.compact && minutes.elapsed > 0) {
                MinutesBar(minutes.barFraction(id), height = 3.dp)
            }
        }
    }
}

/** 1 is the singular; anything else (0 too) the plural, whatever the language's own rule for zero. */
private fun quantity(n: Int) = if (n == 1) 1 else 2

/** "Rodrigo Silva, 22 minutes, 2 goals, 1 assist, 3 of 4 shots on goal, 2 fouls, yellow card": the non-zero stats only. */
@Composable
private fun rowDescription(row: SquadPlayerRow, minutes: Int, isGoalkeeper: Boolean, sentOff: Boolean): String {
    val stats = row.stats
    val parts = buildList {
        add("${row.player.firstName} ${row.player.lastName}")
        add(pluralStringResource(Res.plurals.lm_cd_minutes, quantity(minutes), minutes))
        if (isGoalkeeper) add(pluralStringResource(Res.plurals.lm_cd_conceded, quantity(stats.conceded), stats.conceded).let { "${stringResource(Res.string.lm_cd_goalkeeper)}, $it" })
        if (stats.goals > 0) add(pluralStringResource(Res.plurals.lm_cd_goals, quantity(stats.goals), stats.goals))
        if (stats.assists > 0) add(pluralStringResource(Res.plurals.lm_cd_assists, quantity(stats.assists), stats.assists))
        if (stats.shots > 0) add(stringResource(Res.string.lm_cd_shots, stats.shotsOnGoal, stats.shots))
        if (stats.fouls > 0) add(pluralStringResource(Res.plurals.lm_cd_fouls, quantity(stats.fouls), stats.fouls))
        if (stats.ownGoals > 0) add(pluralStringResource(Res.plurals.lm_cd_own_goals, quantity(stats.ownGoals), stats.ownGoals))
        if (stats.redCards > 0) add(stringResource(Res.string.lm_cd_red_card))
        else if (stats.yellowCards > 0) add(stringResource(Res.string.lm_cd_yellow_card))
        if (sentOff) add(stringResource(Res.string.label_sent_off))
    }
    return parts.joinToString(", ")
}

/** A small label next to the name: "GK · 2 conceded", "OG". */
@Composable
private fun Tag(text: String) {
    Text(
        text, color = Color.White.copy(alpha = 0.85f), maxLines = 1, softWrap = false,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
        modifier = Modifier.heightIn(min = 18.dp).background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp)
    )
}

/** Goals, assists, shots ("on target/total"), fouls, card: five equal columns, so they line up from row to row. */
@Composable
private fun StatStrip(stats: PlayerLiveStats, look: RowLook, textColor: Color, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(look.cellGap)) {
        StatCell(Res.drawable.ic_stat_goal, if (stats.goals > 0) "${stats.goals}" else "", GoalGreen, textColor)
        StatCell(Res.drawable.ic_stat_assist, if (stats.assists > 0) "${stats.assists}" else "", Color.White, textColor)
        StatCell(Res.drawable.ic_stat_shot, if (stats.shots > 0) "${stats.shotsOnGoal}/${stats.shots}" else "", Color.White, textColor)
        StatCell(Res.drawable.ic_stat_foul, if (stats.fouls > 0) "${stats.fouls}" else "", Color.White, textColor)
        CardCell(stats)
    }
}

@Composable
private fun RowScope.StatCell(icon: DrawableResource, value: String, iconColor: Color, textColor: Color) {
    // Nothing to show: the icon alone, dimmed.
    Row(
        Modifier.weight(1f).heightIn(min = 20.dp).alpha(if (value.isEmpty()) 0.22f else 1f),
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), null, Modifier.size(14.dp), tint = iconColor)
        if (value.isNotEmpty()) {
            Text(value, color = textColor, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
        }
    }
}

/** A filled yellow rectangle (red once sent off), or an outline, dimmed, when there is no card. */
@Composable
private fun RowScope.CardCell(stats: PlayerLiveStats) {
    val color = if (stats.redCards > 0) RedCard else if (stats.yellowCards > 0) YellowCard else null
    Box(Modifier.weight(1f).heightIn(min = 20.dp), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(1.5.dp)
        Box(
            Modifier.size(width = 6.dp, height = 10.dp)
                .then(if (color != null) Modifier.background(color, shape) else Modifier.alpha(0.22f).border(1.dp, Color.White, shape))
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

private fun previewPlayer(id: String, name: String, shirt: Int) = Player(id, "c1", name, "Silva", LocalDate(2012, 1, 1), shirtNumber = shirt, active = true)

private fun previewMinutes(id: String, minutes: Int, onPitch: Boolean, sentOff: Boolean = false) =
    PlayerMinutes(id, minutes, onPitch, sentOff, stintMinutes = if (onPitch) minutes else 0, lastOffMinute = null, hasPlayed = minutes > 0)

@Composable
private fun PreviewSquadTab(sideBySide: Boolean) {
    val squad = DerivedSquad(
        onPitch = listOf(
            SquadPlayerRow(previewPlayer("gk", "Tomás", 1), PlayerLiveStats(conceded = 1)),
            SquadPlayerRow(previewPlayer("st", "Rodrigo", 9), PlayerLiveStats(goals = 2, assists = 1, shots = 4, shotsOnGoal = 3, fouls = 2, yellowCards = 1)),
            SquadPlayerRow(previewPlayer("df", "Diogo", 4), PlayerLiveStats(ownGoals = 1))
        ),
        bench = listOf(SquadPlayerRow(previewPlayer("b1", "Lucas", 14)), SquadPlayerRow(previewPlayer("b2", "Vasco", 5), PlayerLiveStats(goals = 1, shots = 1, shotsOnGoal = 1))),
        sentOff = listOf(SquadPlayerRow(previewPlayer("rd", "João", 18), PlayerLiveStats(fouls = 2, redCards = 1)))
    )
    val minutes = SquadMinutes(
        byPlayer = listOf(previewMinutes("gk", 22, true), previewMinutes("st", 22, true), previewMinutes("df", 22, true), previewMinutes("b1", 0, false), previewMinutes("b2", 14, false), previewMinutes("rd", 9, false, sentOff = true))
            .associateBy { it.playerId },
        elapsed = 22, share = 12.0, calledUp = 6, playersOnPitch = 3
    )
    val summary = TeamSummary(UsThem(8, 5), UsThem(5, 2), UsThem(4, 6), UsThem(2, 1))
    SquadcallTheme {
        Box(Modifier.background(DeepCarbon)) { SquadMinutesTab(squad, minutes, summary, goalkeeperId = "gk", isPaused = false, canManage = true, sideBySide = sideBySide) { _, _ -> } }
    }
}

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun SquadTabPreview() = PreviewSquadTab(sideBySide = false)

@Preview(widthDp = 360, heightDp = 780)
@Composable
private fun SquadTabNarrowPreview() = PreviewSquadTab(sideBySide = false)

@Preview(widthDp = 844, heightDp = 340)
@Composable
private fun SquadTabLandscapePreview() = PreviewSquadTab(sideBySide = true)
