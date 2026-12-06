package com.sportssoftw.squadcall.presentation.ui.clubdetails

import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.components.isWide
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.*
import com.sportssoftw.squadcall.presentation.ui.components.daysAgoLabel
import com.sportssoftw.squadcall.presentation.ui.components.shortDateLabel
import com.sportssoftw.squadcall.presentation.ui.components.MatchRow
import com.sportssoftw.squadcall.presentation.ui.components.OpenItemsSection
import com.sportssoftw.squadcall.presentation.ui.theme.Amber
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SuccessGreen
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import squadcall.app.shared.generated.resources.*
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant
import com.sportssoftw.squadcall.presentation.ui.training.monthName
import com.sportssoftw.squadcall.model.TrainingPlanLevel

private val CardShape = RoundedCornerShape(16.dp)

/**
 * The club Home tab (design screen 2A): a 2x2 stat grid, a "Next up" list with one row per team that
 * has an upcoming match, and role-scoped "Needs you" alerts. All the data comes pre-computed in
 * [ClubHome] from `GetClubHomeUseCase`.
 */
@Composable
fun HomeTab(
    home: ClubHome?,
    onRetry: () -> Unit,
    onNavigateToAgeGroup: (ageGroupId: String) -> Unit,
    onNavigateToMatch: (matchId: String) -> Unit,
    // Our side's crest on the Next up rows, as on the Matches tab.
    clubLogoUrl: String? = null,
    // A missing-plan alert opens that plan's editor (design 40g).
    onEditPlan: (ageGroupId: String, level: TrainingPlanLevel, periodStart: LocalDate) -> Unit = { _, _, _ -> },
    // A training ratings to-do opens Rate players (design 39i).
    onRateSession: (sessionId: String) -> Unit = {}
) {
    if (home == null) {
        ErrorScreen(title = stringResource(Res.string.msg_failed_to_load_home), body = null, onRetry = onRetry)
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBackground)
            .verticalScroll(rememberScrollState())
            .screenContentPadding(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        home.seasonName?.let { season ->
            Text(
                "${stringResource(roleLabel(home.role))} · $season",
                style = MaterialTheme.typography.bodySmall,
                color = DeepCarbon.copy(alpha = 0.5f)
            )
        }

        StatGrid(home)

        // Landscape: Next up and Needs you side by side (27d); portrait: stacked.
        BoxWithConstraints {
            val wide = isWide
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    NextUpSection(home, clubLogoUrl, onNavigateToMatch, Modifier.weight(1f))
                    NeedsYouSection(home, onNavigateToAgeGroup, onNavigateToMatch, onEditPlan, onRateSession, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    NextUpSection(home, clubLogoUrl, onNavigateToMatch)
                    NeedsYouSection(home, onNavigateToAgeGroup, onNavigateToMatch, onEditPlan, onRateSession)
                }
            }
        }
    }
}

@Composable
private fun NextUpSection(home: ClubHome, clubLogoUrl: String?, onNavigateToMatch: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(stringResource(Res.string.label_home_next_up))
        if (home.nextUp.isEmpty()) {
            Text(
                stringResource(Res.string.msg_home_no_next_up),
                style = MaterialTheme.typography.bodyMedium,
                color = DeepCarbon.copy(alpha = 0.5f)
            )
        } else {
            // The same row as the Matches tab, so a fixture looks alike wherever it's listed.
            home.nextUp.forEach { row ->
                MatchRow(
                    match = row.asMatch(),
                    teamName = row.teamName,
                    opponentName = row.opponentName,
                    opponentLogoUrl = row.opponentLogoUrl,
                    clubLogoUrl = clubLogoUrl,
                    onClick = { onNavigateToMatch(row.matchId) }
                )
            }
        }
    }
}

/** Next up only lists scheduled games, so the fields [MatchRow] reads are all there. */
private fun ClubHomeNextUp.asMatch() = Match(
    id = matchId, clubId = "", teamId = teamId, opponentId = "",
    location = location, dateTime = dateTime, venue = venue
)

/** "Needs you" (design 27): the shared open-items card, plans included; left out when nothing is open. */
@Composable
private fun NeedsYouSection(
    home: ClubHome,
    onNavigateToAgeGroup: (String) -> Unit,
    onNavigateToMatch: (String) -> Unit,
    onEditPlan: (String, TrainingPlanLevel, LocalDate) -> Unit,
    onRateSession: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OpenItemsSection(
        title = stringResource(Res.string.label_home_needs_you),
        alerts = home.alerts,
        onOpenMatch = onNavigateToMatch,
        onRateSession = onRateSession,
        modifier = modifier,
        seasonName = home.seasonName,
        onOpenAgeGroup = onNavigateToAgeGroup,
        onEditPlan = onEditPlan,
        heading = { SectionTitle(it) }
    )
}

@Composable
private fun StatGrid(home: ClubHome) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(home.teamCount.toString(), stringResource(Res.string.tab_teams), Modifier.weight(1f))
            StatCard(home.playerCount.toString(), stringResource(Res.string.tab_players), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(home.coachCount.toString(), stringResource(Res.string.label_home_coaches), Modifier.weight(1f))
            StatCard(
                home.matchesThisWeek.toString(),
                stringResource(Res.string.label_home_matches_this_week),
                Modifier.weight(1f),
                highlight = true
            )
        }
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier, highlight: Boolean = false) {
    Surface(
        modifier = modifier.height(96.dp),
        shape = CardShape,
        color = if (highlight) PitchGreen else Color.White,
        border = if (highlight) null else BorderStroke(1.dp, CarbonGray.copy(alpha = 0.15f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.Center) {
            Text(
                value,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = if (highlight) Color.White else DeepCarbon
            )
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = if (highlight) Color.White.copy(alpha = 0.9f) else DeepCarbon.copy(alpha = 0.55f),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = DeepCarbon
    )
}

private fun roleLabel(role: ClubRole): StringResource = when (role) {
    ClubRole.CLUB_ADMIN -> Res.string.label_role_club_admin
    ClubRole.COORDINATOR -> Res.string.label_role_coordinator
    ClubRole.MEMBER -> Res.string.label_role_member
}

// ---- Preview ----

@Preview
@Composable
private fun HomeTabPreview() {
    val club = Club("c1", "CD Ribamar", status = ClubStatus.ACTIVE, sport = SportType.FOOTBALL, createdAt = Instant.fromEpochMilliseconds(0))
    val base = Instant.fromEpochMilliseconds(1_760_000_000_000)
    SquadcallTheme {
        HomeTab(
            home = ClubHome(
                club = club,
                seasonName = "26/27",
                role = ClubRole.CLUB_ADMIN,
                teamCount = 7, playerCount = 118, coachCount = 9, matchesThisWeek = 5,
                nextUp = listOf(
                    ClubHomeNextUp("m1", "t1", "Sub-15 A", "AD Fontelas", "Campo do Ribamar", base, 18),
                    ClubHomeNextUp("m2", "t2", "Sub-17 A", "GD Marinhas", "Away", base, 0)
                ),
                alerts = listOf(
                    ClubHomeAlert(
                        ClubHomeAlertType.CALLUPS_UNSENT, count = 2, date = kotlinx.datetime.LocalDate(2026, 9, 12),
                        matches = listOf(ClubHomeAlertMatch("m1", "Sub-15 A", "AD Fontelas"), ClubHomeAlertMatch("m2", "Sub-13 A", "GD Marinhas"))
                    ),
                    ClubHomeAlert(ClubHomeAlertType.AGE_GROUP_NEEDS_COACH, count = 1, ageGroupId = "ag-x", ageGroupName = "Sub-11"),
                    ClubHomeAlert(
                        ClubHomeAlertType.MATCH_NOT_PLAYED, count = 1, date = kotlinx.datetime.LocalDate(2026, 9, 20),
                        matchId = "m-np", teamName = "Sub-13 B", opponentName = "CF Esperança"
                    ),
                    ClubHomeAlert(
                        ClubHomeAlertType.MATCH_REPORT_PENDING, count = 1, date = kotlinx.datetime.LocalDate(2026, 9, 14),
                        matchId = "m-a", teamName = "Sub-15 C", opponentName = "SC Praia Norte"
                    ),
                    ClubHomeAlert(
                        ClubHomeAlertType.MATCH_REPORT_PENDING, count = 1, date = kotlinx.datetime.LocalDate(2026, 9, 27),
                        matchId = "m-x", teamName = "Sub-15 A", opponentName = "AD Fontelas"
                    )
                )
            ),
            onRetry = {},
            onNavigateToAgeGroup = {},
            onNavigateToMatch = {}
        )
    }
}

@Preview
@Composable
private fun HomeTabManyPendingReportsPreview() {
    val club = Club("c1", "CD Ribamar", status = ClubStatus.ACTIVE, sport = SportType.FOOTBALL, createdAt = Instant.fromEpochMilliseconds(0))
    fun report(id: String, day: Int, team: String, opp: String) = ClubHomeAlert(
        ClubHomeAlertType.MATCH_REPORT_PENDING, count = 1, date = kotlinx.datetime.LocalDate(2026, 9, day),
        matchId = id, teamName = team, opponentName = opp
    )
    SquadcallTheme {
        HomeTab(
            home = ClubHome(
                club = club, seasonName = "26/27", role = ClubRole.MEMBER,
                teamCount = 3, playerCount = 40, coachCount = 3, matchesThisWeek = 2,
                nextUp = emptyList(),
                alerts = listOf(
                    report("m1", 14, "Sub-15 C", "SC Praia Norte"),
                    report("m2", 20, "Sub-15 A", "GD Marinhas"),
                    report("m3", 21, "Sub-15 B", "CD Aveleda"),
                    report("m4", 27, "Sub-15 A", "AD Fontelas")
                )
            ),
            onRetry = {},
            onNavigateToAgeGroup = {},
            onNavigateToMatch = {}
        )
    }
}

