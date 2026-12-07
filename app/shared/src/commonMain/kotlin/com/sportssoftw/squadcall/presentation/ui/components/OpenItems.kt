package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.model.ClubHomeAlert
import com.sportssoftw.squadcall.model.ClubHomeAlertType
import com.sportssoftw.squadcall.model.TrainingPlanLevel
import com.sportssoftw.squadcall.presentation.ui.theme.Amber
import com.sportssoftw.squadcall.presentation.ui.theme.AmberText
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SuccessGreen
import com.sportssoftw.squadcall.presentation.ui.training.monthName
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.*
import kotlin.time.Clock

private val OpenItemsShape = RoundedCornerShape(16.dp)

// The open-items notice colours: an amber that reads as "to do", not as an error.
private val NoticeBackground = Color(0xFFFDF1D6)
private val NoticeDot = Color(0xFFC77700)

/** From this many items of one kind, they collapse into one expandable row. */
const val OPEN_ITEMS_GROUP_THRESHOLD = 3

// A pending report (or rating, or plan) older than this gets an amber dot (27e).
private const val OVERDUE_DAYS = 7

/**
 * What's still open, as one card of rows split by hairlines (design 27, and the age group Home): the
 * call-ups first (a day with several games expands into them), then missing results, reports and
 * training ratings (oldest first, each kind collapsing into one row with its count from
 * [OPEN_ITEMS_GROUP_THRESHOLD]), then missing plans and age groups with no coach. Used by the club Home
 * ("Needs you") and the age group Home ("Open items"); [emptyState] says when nothing is open, or the
 * whole section is left out when it's false.
 */
@Composable
fun OpenItemsSection(
    title: String,
    alerts: List<ClubHomeAlert>,
    onOpenMatch: (matchId: String) -> Unit,
    onRateSession: (sessionId: String) -> Unit,
    modifier: Modifier = Modifier,
    // The season's name, for the missing season plan's line.
    seasonName: String? = null,
    // "No coach" opens its age group (the club Home) or its Members tab (the age group Home).
    onOpenAgeGroup: (ageGroupId: String) -> Unit = {},
    // A missing-plan item opens that plan's editor (design 40g); only the club Home has them.
    onEditPlan: (ageGroupId: String, level: TrainingPlanLevel, periodStart: LocalDate) -> Unit = { _, _, _ -> },
    emptyState: Boolean = false,
    heading: @Composable (String) -> Unit = { OpenItemsHeading(it) }
) {
    if (alerts.isEmpty() && !emptyState) return
    val rows = openItemRows(alerts, seasonName, onOpenAgeGroup, onOpenMatch, onEditPlan, onRateSession)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        heading(title)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = OpenItemsShape,
            color = Color.White,
            border = BorderStroke(1.dp, CarbonGray.copy(alpha = 0.15f))
        ) {
            if (rows.isEmpty()) NothingOpen()
            else Column {
                rows.forEachIndexed { index, row ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(CarbonGray.copy(alpha = 0.08f)))
                    row()
                }
            }
        }
    }
}

@Composable
private fun OpenItemsHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon)
}

/** A calm line when nothing is open: a green check, "Nothing open". */
@Composable
private fun NothingOpen() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(PitchGreen.copy(alpha = 0.10f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(Res.drawable.ic_check), contentDescription = null, tint = PitchGreen, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(
                stringResource(Res.string.msg_nothing_open),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, fontSize = 15.sp),
                color = DeepCarbon
            )
            Text(
                stringResource(Res.string.msg_nothing_open_body),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = DeepCarbon.copy(alpha = 0.62f)
            )
        }
    }
}

/**
 * "3 open" on an age group's card in the age groups lists: a small amber pill, not its own tap target.
 * Nothing at zero.
 */
@Composable
fun OpenItemsCountBadge(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    Row(
        modifier.height(22.dp).background(NoticeBackground, RoundedCornerShape(11.dp)).padding(start = 7.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).background(NoticeDot, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(
            stringResource(Res.string.label_open_items_count, count),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp, fontFeatureSettings = "tnum"),
            color = AmberText,
            maxLines = 1
        )
    }
}

/**
 * How many of the club Home's items are [ageGroupId]'s, as its age group Home would list them (the clubs
 * app's age groups list): its own kinds only, not the plans; a day of call-ups counts once when any of its
 * games is this age group's.
 */
fun List<ClubHomeAlert>.openItemsFor(ageGroupId: String): Int = count { alert ->
    alert.type in AGE_GROUP_ITEM_TYPES &&
        (alert.ageGroupId == ageGroupId || alert.matches.any { it.ageGroupId == ageGroupId })
}

private val AGE_GROUP_ITEM_TYPES = setOf(
    ClubHomeAlertType.AGE_GROUP_NEEDS_COACH,
    ClubHomeAlertType.CALLUPS_UNSENT,
    ClubHomeAlertType.MATCH_REPORT_PENDING,
    ClubHomeAlertType.MATCH_NOT_PLAYED,
    ClubHomeAlertType.TRAINING_RATINGS_PENDING
)

@Composable
private fun openItemRows(
    alerts: List<ClubHomeAlert>,
    seasonName: String?,
    onOpenAgeGroup: (String) -> Unit,
    onOpenMatch: (String) -> Unit,
    onEditPlan: (String, TrainingPlanLevel, LocalDate) -> Unit,
    onRateSession: (String) -> Unit
): List<@Composable () -> Unit> {
    val callUps = alerts.filter { it.type == ClubHomeAlertType.CALLUPS_UNSENT }
    val reports = alerts.filter { it.type == ClubHomeAlertType.MATCH_REPORT_PENDING }
    val notPlayed = alerts.filter { it.type == ClubHomeAlertType.MATCH_NOT_PLAYED }
    val gaps = alerts.filter { it.type == ClubHomeAlertType.AGE_GROUP_NEEDS_COACH }
    val missingPlans = alerts.filter { it.type.planLevel() != null }
    val trainingRatings = alerts.filter { it.type == ClubHomeAlertType.TRAINING_RATINGS_PENDING }
    var notPlayedExpanded by rememberSaveable { mutableStateOf(false) }
    var reportsExpanded by rememberSaveable { mutableStateOf(false) }
    var trainingExpanded by rememberSaveable { mutableStateOf(false) }
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    // Which call-up days (by date) are expanded into their matches.
    val expandedCallUps = remember { mutableStateListOf<String>() }

    return buildList {
        // A call-up item opens its match; a day with several matches expands into one row per match.
        callUps.forEach { alert ->
            val key = alert.date?.toString() ?: ""
            val single = alert.matches.singleOrNull()
            val open = key in expandedCallUps
            add {
                OpenItemRow(
                    title = alertText(alert),
                    subtitle = null,
                    dotColor = PitchGreen,
                    trailingIcon = when {
                        single != null -> Res.drawable.ic_chevron_right
                        alert.matches.size > 1 -> if (open) Res.drawable.ic_expand_less else Res.drawable.ic_expand_more
                        else -> null
                    },
                    onClick = when {
                        single != null -> { { onOpenMatch(single.matchId) } }
                        alert.matches.size > 1 -> { { if (!expandedCallUps.remove(key)) expandedCallUps.add(key) } }
                        else -> null
                    }
                )
            }
            if (alert.matches.size > 1 && open) alert.matches.forEach { m ->
                add {
                    GroupChild {
                        OpenItemRow("${m.teamName} vs ${m.opponentName}", null, PitchGreen, Res.drawable.ic_chevron_right, { onOpenMatch(m.matchId) })
                    }
                }
            }
        }
        // A game never started, well past kickoff: its result is missing (amber, overdue by definition).
        // Opens the match, where Enter result is.
        group(
            items = notPlayed,
            expanded = notPlayedExpanded,
            onToggle = { notPlayedExpanded = !notPlayedExpanded },
            groupTitle = { stringResource(Res.string.msg_home_matches_not_played, it.size) },
            groupSubtitle = { items ->
                items.mapNotNull { it.date }.minOrNull()?.let { stringResource(Res.string.home_not_played_oldest, shortDateLabel(it), daysAgoLabel(it, today)) }
            },
            groupDot = { Amber }
        ) { alert ->
            OpenItemRow(
                alertText(alert),
                alert.date?.let { stringResource(Res.string.home_not_played_due, shortDateLabel(it), daysAgoLabel(it, today)) },
                Amber, Res.drawable.ic_chevron_right, alert.matchId?.let { id -> { onOpenMatch(id) } }
            )
        }
        group(
            items = reports,
            expanded = reportsExpanded,
            onToggle = { reportsExpanded = !reportsExpanded },
            groupTitle = { stringResource(Res.string.msg_home_match_reports_pending, it.size) },
            groupSubtitle = { items ->
                items.mapNotNull { it.date }.minOrNull()?.let { stringResource(Res.string.home_reports_oldest, shortDateLabel(it), daysAgoLabel(it, today)) }
            },
            groupDot = { items -> if (items.any { overdueColor(it.date, today) == Amber }) Amber else PitchGreen }
        ) { alert ->
            OpenItemRow(
                alertText(alert), reportPlayedLine(alert, today), overdueColor(alert.date, today),
                Res.drawable.ic_chevron_right, alert.matchId?.let { id -> { onOpenMatch(id) } }
            )
        }
        // Training to-dos follow the reports' rules (design 39i): one row per session.
        group(
            items = trainingRatings,
            expanded = trainingExpanded,
            onToggle = { trainingExpanded = !trainingExpanded },
            groupTitle = { stringResource(Res.string.home_trainings_need_ratings, it.size) },
            groupSubtitle = { null },
            groupDot = { items -> if (items.any { overdueColor(it.date, today) == Amber }) Amber else SuccessGreen }
        ) { alert ->
            OpenItemRow(
                alertText(alert),
                alert.total?.let { stringResource(Res.string.label_rated_count, alert.count, it) },
                overdueColor(alert.date, today),
                Res.drawable.ic_chevron_right,
                alert.sessionId?.let { id -> { onRateSession(id) } }
            )
        }
        // Missing plans open their editor; amber once a week has passed since the period started.
        missingPlans.forEach { alert ->
            add {
                val level = alert.type.planLevel()
                val start = alert.date
                OpenItemRow(
                    alertText(alert, seasonName),
                    start?.let { stringResource(Res.string.home_plan_since, shortDateLabel(it)) },
                    if (start != null && start.daysUntil(today) >= OVERDUE_DAYS) Amber else SuccessGreen,
                    Res.drawable.ic_chevron_right,
                    if (level != null && start != null && alert.ageGroupId != null) { { onEditPlan(alert.ageGroupId!!, level, start) } } else null
                )
            }
        }
        gaps.forEach { alert ->
            add {
                OpenItemRow(
                    alertText(alert), null, DeepCarbon.copy(alpha = 0.25f),
                    Res.drawable.ic_chevron_right, alert.ageGroupId?.let { id -> { onOpenAgeGroup(id) } }
                )
            }
        }
    }
}

/**
 * One kind of item: a row each, or from [OPEN_ITEMS_GROUP_THRESHOLD] one row with their count that
 * expands into them.
 */
private fun MutableList<@Composable () -> Unit>.group(
    items: List<ClubHomeAlert>,
    expanded: Boolean,
    onToggle: () -> Unit,
    groupTitle: @Composable (List<ClubHomeAlert>) -> String,
    groupSubtitle: @Composable (List<ClubHomeAlert>) -> String?,
    groupDot: @Composable (List<ClubHomeAlert>) -> Color,
    row: @Composable (ClubHomeAlert) -> Unit
) {
    if (items.size < OPEN_ITEMS_GROUP_THRESHOLD) {
        items.forEach { alert -> add { row(alert) } }
        return
    }
    add {
        OpenItemRow(
            title = groupTitle(items),
            subtitle = groupSubtitle(items),
            dotColor = groupDot(items),
            trailingIcon = if (expanded) Res.drawable.ic_expand_less else Res.drawable.ic_expand_more,
            onClick = onToggle,
            count = items.size
        )
    }
    if (expanded) items.forEach { alert -> add { GroupChild { row(alert) } } }
}

/** A group's items, indented on a faint tint so they read as belonging to it. */
@Composable
private fun GroupChild(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().background(DeepCarbon.copy(alpha = 0.03f)).padding(start = 32.dp)) { content() }
}

@Composable
private fun OpenItemRow(
    title: String,
    subtitle: String?,
    dotColor: Color,
    trailingIcon: DrawableResource?,
    onClick: (() -> Unit)?,
    // A group row's count, in an amber counter before its chevron.
    count: Int? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .align(if (subtitle != null) Alignment.Top else Alignment.CenterVertically)
                .padding(top = if (subtitle != null) 6.dp else 0.dp)
                .size(8.dp)
                .background(dotColor, CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // The title clamps at two lines; the date line never truncates (27c).
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
                color = DeepCarbon, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = DeepCarbon.copy(alpha = 0.62f)
                )
            }
        }
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.defaultMinSize(minWidth = 24.dp, minHeight = 24.dp).background(NoticeBackground, CircleShape).padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp, fontFeatureSettings = "tnum"),
                    color = AmberText
                )
            }
        }
        if (trailingIcon != null) {
            Spacer(Modifier.width(8.dp))
            Icon(painterResource(trailingIcon), contentDescription = null, tint = DeepCarbon.copy(alpha = 0.45f), modifier = Modifier.size(20.dp))
        }
    }
}

private fun overdueColor(date: LocalDate?, today: LocalDate): Color =
    if (date != null && date.daysUntil(today) > OVERDUE_DAYS) Amber else SuccessGreen

/** "Played 27 Sep · 3 days ago" -- relative age matters more than the date, so both are shown. */
@Composable
private fun reportPlayedLine(alert: ClubHomeAlert, today: LocalDate): String? {
    val date = alert.date ?: return null
    return stringResource(Res.string.home_report_played, shortDateLabel(date), daysAgoLabel(date, today))
}

/** The plan level a missing-plan item is about, or null for the other items. */
private fun ClubHomeAlertType.planLevel(): TrainingPlanLevel? = when (this) {
    ClubHomeAlertType.SEASON_PLAN_MISSING -> TrainingPlanLevel.SEASON
    ClubHomeAlertType.MONTH_PLAN_MISSING -> TrainingPlanLevel.MONTH
    ClubHomeAlertType.WEEK_PLAN_MISSING -> TrainingPlanLevel.WEEK
    else -> null
}

@Composable
private fun alertText(alert: ClubHomeAlert, seasonName: String? = null): String = when (alert.type) {
    ClubHomeAlertType.AGE_GROUP_NEEDS_COACH ->
        stringResource(Res.string.msg_home_needs_coach, alert.ageGroupName ?: "")
    ClubHomeAlertType.CALLUPS_UNSENT ->
        stringResource(
            Res.string.msg_home_callups_unsent,
            alert.count,
            alert.date?.let { stringResource(weekdayLabel(it.dayOfWeek)) } ?: ""
        )
    ClubHomeAlertType.MATCH_REPORT_PENDING ->
        stringResource(Res.string.msg_home_match_report_pending, alert.teamName ?: "", alert.opponentName ?: "")
    ClubHomeAlertType.MATCH_NOT_PLAYED ->
        stringResource(Res.string.msg_home_match_not_played, alert.teamName ?: "", alert.opponentName ?: "")
    ClubHomeAlertType.SEASON_PLAN_MISSING ->
        stringResource(Res.string.home_season_no_plan, seasonName ?: "", alert.ageGroupName ?: "")
    ClubHomeAlertType.MONTH_PLAN_MISSING ->
        stringResource(Res.string.home_month_no_plan, alert.date?.let { monthName(it) } ?: "", alert.ageGroupName ?: "")
    ClubHomeAlertType.WEEK_PLAN_MISSING ->
        stringResource(Res.string.home_week_no_plan, alert.date?.let { shortDateLabel(it) } ?: "", alert.ageGroupName ?: "")
    ClubHomeAlertType.TRAINING_RATINGS_PENDING ->
        stringResource(
            Res.string.home_training_needs_ratings,
            alert.date?.let { "${stringResource(weekdayShortRes(it.dayOfWeek))} ${shortDateLabel(it)}" } ?: "",
            alert.ageGroupName ?: ""
        )
}

private fun weekdayShortRes(day: DayOfWeek): StringResource = when (day) {
    DayOfWeek.MONDAY -> Res.string.wd_short_1
    DayOfWeek.TUESDAY -> Res.string.wd_short_2
    DayOfWeek.WEDNESDAY -> Res.string.wd_short_3
    DayOfWeek.THURSDAY -> Res.string.wd_short_4
    DayOfWeek.FRIDAY -> Res.string.wd_short_5
    DayOfWeek.SATURDAY -> Res.string.wd_short_6
    DayOfWeek.SUNDAY -> Res.string.wd_short_7
    else -> Res.string.wd_short_1
}

private fun weekdayLabel(day: DayOfWeek): StringResource = when (day) {
    DayOfWeek.MONDAY -> Res.string.weekday_monday
    DayOfWeek.TUESDAY -> Res.string.weekday_tuesday
    DayOfWeek.WEDNESDAY -> Res.string.weekday_wednesday
    DayOfWeek.THURSDAY -> Res.string.weekday_thursday
    DayOfWeek.FRIDAY -> Res.string.weekday_friday
    DayOfWeek.SATURDAY -> Res.string.weekday_saturday
    DayOfWeek.SUNDAY -> Res.string.weekday_sunday
    else -> Res.string.weekday_monday
}
