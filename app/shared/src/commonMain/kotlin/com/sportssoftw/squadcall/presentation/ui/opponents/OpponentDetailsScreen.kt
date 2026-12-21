package com.sportssoftw.squadcall.presentation.ui.opponents

import com.sportssoftw.squadcall.presentation.ui.components.AdBanner
import com.sportssoftw.squadcall.presentation.ui.components.ourSideLogoUrl
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.getString
import squadcall.app.shared.generated.resources.msg_refresh_failed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.sportssoftw.squadcall.presentation.ui.components.isWide
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.MatchType
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.OpponentDetails
import com.sportssoftw.squadcall.model.Season
import com.sportssoftw.squadcall.model.SeasonType
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.presentation.navigation.collectSettledState
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.MatchRow
import com.sportssoftw.squadcall.presentation.ui.components.StatsCard
import com.sportssoftw.squadcall.presentation.ui.components.StatsHeaderRow
import com.sportssoftw.squadcall.presentation.ui.components.StatsHeading
import com.sportssoftw.squadcall.presentation.ui.components.StatsMessage
import com.sportssoftw.squadcall.presentation.ui.components.StatsSecondaryText
import com.sportssoftw.squadcall.presentation.ui.teamdetails.FormSquare
import com.sportssoftw.squadcall.presentation.ui.theme.AlertRed
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import com.sportssoftw.squadcall.presentation.ui.theme.SuccessGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import com.sportssoftw.squadcall.presentation.ui.components.UnderlineTab
import com.sportssoftw.squadcall.presentation.ui.components.UnderlineTabRow
import com.sportssoftw.squadcall.presentation.ui.components.bleedHorizontally
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.opp_tab_games
import squadcall.app.shared.generated.resources.opp_info_empty
import squadcall.app.shared.generated.resources.opp_tab_info
import squadcall.app.shared.generated.resources.tab_players
import squadcall.app.shared.generated.resources.btn_directions
import squadcall.app.shared.generated.resources.btn_retry
import squadcall.app.shared.generated.resources.cd_edit_opponent
import squadcall.app.shared.generated.resources.ic_edit
import squadcall.app.shared.generated.resources.h2h_goals
import squadcall.app.shared.generated.resources.h2h_last_5
import squadcall.app.shared.generated.resources.h2h_no_results_season
import squadcall.app.shared.generated.resources.h2h_oldest_first
import squadcall.app.shared.generated.resources.h2h_played
import squadcall.app.shared.generated.resources.label_contact_section
import squadcall.app.shared.generated.resources.label_head_to_head
import squadcall.app.shared.generated.resources.label_matches_count
import squadcall.app.shared.generated.resources.label_opponent_notes_field
import squadcall.app.shared.generated.resources.label_opponent_stadium_section
import squadcall.app.shared.generated.resources.msg_check_connection
import squadcall.app.shared.generated.resources.msg_h2h_after_first_match
import squadcall.app.shared.generated.resources.msg_no_address
import squadcall.app.shared.generated.resources.msg_no_matches_against
import squadcall.app.shared.generated.resources.msg_opponent_load_failed
import squadcall.app.shared.generated.resources.opponent_matches_all_time
import squadcall.app.shared.generated.resources.record_drawn
import squadcall.app.shared.generated.resources.record_lost
import squadcall.app.shared.generated.resources.record_won
import squadcall.app.shared.generated.resources.title_opponent
import kotlin.time.Instant

/**
 * Opponent details (design 38f/g), opened from the Opponents list: the header (logo, name, short name,
 * all-time matches), the stadium with Directions, the head-to-head for one season (Played · W · D · L,
 * goals, the last five oldest first) with a season picker, every match against them (tap to open), then
 * contact and notes when filled. Two columns on a wide screen. The pencil (Edit opponent) shows only
 * with permission.
 */
/** The opponent screen's tabs; the Matches tab is the head-to-head and the games. */
private enum class OpponentTab { GAMES, PLAYERS, INFO }

@Composable
fun OpponentDetailsScreen(
    opponentId: String,
    onNavigateBack: () -> Unit,
    onOpenMatch: (matchId: String) -> Unit,
    onEdit: () -> Unit,
    // A referenced player in the Players tab: its details.
    onOpenPlayer: (playerId: String) -> Unit = {},
    // True right after returning from Edit opponent: reload.
    refresh: Boolean = false,
    viewModel: OpponentDetailsViewModel = koinViewModel(),
    playersViewModel: OpponentPlayersViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val state = viewModel.state.collectSettledState()
        val playersState by playersViewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(opponentId) { viewModel.load(opponentId); playersViewModel.load(opponentId) }
        LaunchedEffect(refresh) { if (refresh) viewModel.load(opponentId, force = true) }
        val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }
        val refreshFailedText = Res.string.msg_refresh_failed
        LaunchedEffect(viewModel) {
            viewModel.refreshFailed.collect { snackbarHostState.showSnackbar(getString(refreshFailedText)) }
        }

        OpponentDetailsContent(
            state = state,
            isRefreshing = isRefreshing,
            onRefresh = { viewModel.refresh(opponentId); playersViewModel.load(opponentId, force = true) },
            snackbarHostState = snackbarHostState,
            onNavigateBack = onNavigateBack,
            onEdit = onEdit,
            onRetry = { viewModel.load(opponentId, force = true) },
            onSeasonSelected = viewModel::onSeasonSelected,
            onOpenMatch = onOpenMatch,
            playersState = playersState,
            onOpenPlayer = onOpenPlayer,
            onRetryPlayers = playersViewModel::retry
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpponentDetailsContent(
    state: OpponentDetailsUiState,
    onNavigateBack: () -> Unit,
    onRetry: () -> Unit,
    onSeasonSelected: (String) -> Unit,
    onOpenMatch: (String) -> Unit,
    onEdit: () -> Unit = {},
    // Pull-to-refresh: the content stays under the small indicator.
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    playersState: OpponentPlayersUiState = OpponentPlayersUiState.Loading,
    onOpenPlayer: (playerId: String) -> Unit = {},
    onRetryPlayers: () -> Unit = {}
) {
    val details = (state as? OpponentDetailsUiState.Idle)?.details
    var tab by rememberSaveable { mutableStateOf(OpponentTab.GAMES) }
    Scaffold(
        contentWindowInsets = ScreenWindowInsets,
        containerColor = ScreenBackground,
        // The ad, fixed under the content.
        bottomBar = { AdBanner(alone = true) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SquadcallTopBar(
                title = details?.opponent?.name ?: stringResource(Res.string.title_opponent),
                subtitle = details?.clubName,
                onNavigateBack = onNavigateBack,
                actions = {
                    // Only with EDIT_OPPONENT; no disabled version (design 38i).
                    if (details?.canEdit == true) {
                        IconButton(onClick = onEdit) {
                            Icon(painterResource(Res.drawable.ic_edit), stringResource(Res.string.cd_edit_opponent), tint = Color.White)
                        }
                    }
                }
            )
        }
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding).background(ScreenBackground)
        when (state) {
            OpponentDetailsUiState.Loading -> Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PitchGreen) }
            OpponentDetailsUiState.Error -> ErrorScreen(title = stringResource(Res.string.msg_opponent_load_failed), onRetry = onRetry, modifier = modifier)
            is OpponentDetailsUiState.Idle -> PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = modifier) { BoxWithConstraints(Modifier.fillMaxSize()) {
                val d = state.details
                if (isWide) {
                    Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            HeaderCard(d)
                            StadiumCard(d.opponent)
                            ContactCard(d.opponent)
                            NotesCard(d.opponent)
                        }
                        Column(Modifier.weight(1.2f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            HeadToHeadCard(d, state.seasonId, onSeasonSelected, onOpenMatch)
                            MatchesSection(d, onOpenMatch)
                            ReferencedPlayersCard(playersState, onOpenPlayer, onRetryPlayers)
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).screenContentPadding(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HeaderCard(d)
                        // The design's tabs: Matches | Players | Info, under the header, edge to edge.
                        UnderlineTabRow(
                            tabs = listOf(
                                UnderlineTab(stringResource(Res.string.opp_tab_games)),
                                UnderlineTab(
                                    stringResource(Res.string.tab_players),
                                    (playersState as? OpponentPlayersUiState.Idle)?.players?.size?.takeIf { it > 0 }?.toString()
                                ),
                                UnderlineTab(stringResource(Res.string.opp_tab_info))
                            ),
                            selected = tab.ordinal,
                            onSelect = { tab = OpponentTab.entries[it] },
                            modifier = Modifier.bleedHorizontally(ScreenPadding.Horizontal),
                            flat = true
                        )
                        when (tab) {
                            OpponentTab.GAMES -> {
                                HeadToHeadCard(d, state.seasonId, onSeasonSelected, onOpenMatch)
                                MatchesSection(d, onOpenMatch)
                            }
                            OpponentTab.PLAYERS -> ReferencedPlayersCard(playersState, onOpenPlayer, onRetryPlayers)
                            OpponentTab.INFO -> {
                                val o = d.opponent
                                val hasInfo = o.stadiumName != null || o.stadiumAddress != null ||
                                    o.contactEmail != null || o.contactPhone != null || o.notes != null
                                if (hasInfo) {
                                    StadiumCard(o)
                                    ContactCard(o)
                                    NotesCard(o)
                                } else {
                                    StatsCard {
                                        Text(
                                            stringResource(Res.string.opp_info_empty),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = StatsSecondaryText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } }
        }
    }
}

@Composable
private fun HeaderCard(details: OpponentDetails) {
    val opponent = details.opponent
    StatsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OpponentLogo(opponent.name, opponent.shortName, opponent.logoUrl, size = 64.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    opponent.name,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = DeepCarbon, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    opponent.shortName?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = DeepCarbon.copy(alpha = 0.7f),
                            modifier = Modifier.background(CarbonGray.copy(alpha = 0.08f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    val count = allTimeMatchCount(details)
                    Text(pluralStringResource(Res.plurals.opponent_matches_all_time, count, count), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText)
                }
            }
        }
    }
}

@Composable
private fun StadiumCard(opponent: Opponent) {
    if (opponent.stadiumName == null && opponent.stadiumAddress == null) return
    val uriHandler = LocalUriHandler.current
    StatsCard {
        StatsHeading(stringResource(Res.string.label_opponent_stadium_section), Modifier.padding(bottom = 8.dp))
        opponent.stadiumName?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = DeepCarbon)
        }
        Text(
            opponent.stadiumAddress ?: stringResource(Res.string.msg_no_address),
            style = MaterialTheme.typography.bodyMedium,
            color = StatsSecondaryText
        )
        opponent.stadiumAddress?.let { address ->
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { uriHandler.openUri(mapsUrl(address)) }, shape = RoundedCornerShape(12.dp)) {
                Text(stringResource(Res.string.btn_directions), color = PitchGreen, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HeadToHeadCard(details: OpponentDetails, seasonId: String?, onSeasonSelected: (String) -> Unit, onOpenMatch: (String) -> Unit) {
    val title = stringResource(Res.string.label_head_to_head)
    StatsCard {
        if (!hasFinishedMatches(details)) {
            StatsHeading(title, Modifier.padding(bottom = 10.dp))
            StatsMessage(
                stringResource(Res.string.msg_no_matches_against, details.opponent.name),
                stringResource(Res.string.msg_h2h_after_first_match)
            )
            return@StatsCard
        }
        val seasons = headToHeadSeasons(details, seasonId)
        val season = seasons.firstOrNull { it.id == seasonId }
        var pickerOpen by remember { mutableStateOf(false) }
        Box {
            StatsHeaderRow(title, season?.name, onPillClick = if (seasons.size > 1) ({ pickerOpen = true }) else null)
            DropdownMenu(expanded = pickerOpen, onDismissRequest = { pickerOpen = false }, modifier = Modifier.background(Color.White)) {
                seasons.forEach { s ->
                    DropdownMenuItem(text = { Text(s.name, color = DeepCarbon) }, onClick = { pickerOpen = false; onSeasonSelected(s.id) })
                }
            }
        }
        val t = headToHead(details, seasonId)
        if (t.played == 0) {
            Text(stringResource(Res.string.h2h_no_results_season, season?.name.orEmpty()), style = MaterialTheme.typography.bodyMedium, color = StatsSecondaryText)
            return@StatsCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(t.played, stringResource(Res.string.h2h_played), DeepCarbon, Modifier.weight(1f))
            Tile(t.won, stringResource(Res.string.record_won), SuccessGreen, Modifier.weight(1f))
            Tile(t.drawn, stringResource(Res.string.record_drawn), DeepCarbon, Modifier.weight(1f))
            Tile(t.lost, stringResource(Res.string.record_lost), AlertRed, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                buildAnnotatedString {
                    append("${stringResource(Res.string.h2h_goals)} ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Black)) { append("${t.goalsFor} – ${t.goalsAgainst}") }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = DeepCarbon
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.h2h_last_5), style = MaterialTheme.typography.labelLarge, color = StatsSecondaryText)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                // Oldest on the left (design 38i).
                t.form.reversed().forEach { FormSquare(it) { onOpenMatch(it.matchId) } }
            }
            Text(stringResource(Res.string.h2h_oldest_first), style = MaterialTheme.typography.labelMedium, color = StatsSecondaryText)
        }
    }
}

@Composable
private fun Tile(value: Int, label: String, color: Color, modifier: Modifier) {
    Column(
        modifier.background(Color(0xFFFAFAFA), RoundedCornerShape(12.dp)).padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value.toString(), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black, fontSize = 24.sp), color = color)
        Text(label, style = MaterialTheme.typography.labelMedium, color = StatsSecondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MatchesSection(details: OpponentDetails, onOpenMatch: (String) -> Unit) {
    if (details.matches.isEmpty()) return
    val teams = details.teams.associateBy { it.id }
    val scores = details.scores.associateBy { it.matchId }
    val opponentName = details.opponent.shortName ?: details.opponent.name
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StatsHeading(stringResource(Res.string.label_matches_count, details.matches.size), Modifier.padding(start = 4.dp, top = 4.dp))
        details.matches.forEach { match ->
            MatchRow(
                match = match,
                opponentName = opponentName,
                teamName = teams[match.teamId]?.name,
                score = scores[match.id],
                opponentLogoUrl = details.opponent.logoUrl,
                clubLogoUrl = ourSideLogoUrl(teams[match.teamId]?.ageGroupId?.let(details.ageGroupLogoUrls::get), details.clubLogoUrl),
                onClick = { onOpenMatch(match.id) }
            )
        }
    }
}

@Composable
private fun ContactCard(opponent: Opponent) {
    if (opponent.contactEmail == null && opponent.contactPhone == null) return
    val uriHandler = LocalUriHandler.current
    StatsCard {
        StatsHeading(stringResource(Res.string.label_contact_section), Modifier.padding(bottom = 6.dp))
        opponent.contactEmail?.let { email -> ContactRow(email) { uriHandler.openUri("mailto:$email") } }
        opponent.contactPhone?.let { phone -> ContactRow(phone) { uriHandler.openUri("tel:${phone.filter { it.isDigit() || it == '+' }}") } }
    }
}

@Composable
private fun ContactRow(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
        color = PitchGreen,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)
    )
}

@Composable
private fun NotesCard(opponent: Opponent) {
    val notes = opponent.notes ?: return
    StatsCard {
        StatsHeading(stringResource(Res.string.label_opponent_notes_field), Modifier.padding(bottom = 6.dp))
        Text(notes, style = MaterialTheme.typography.bodyMedium, color = DeepCarbon)
    }
}

// ---- Previews ----

private val previewDetails = OpponentDetails(
    opponent = Opponent(
        "o1", "c1", "AD Fontelas", "ADF",
        stadiumName = "Campo das Fontelas", stadiumAddress = "Rua do Campo 3, 2640-401 Mafra",
        contactEmail = "geral@adfontelas.pt", contactPhone = "+351 261 812 440",
        notes = "Artificial pitch, parking behind the stand."
    ),
    clubName = "CD Ribamar",
    matches = listOf(
        Match("m3", "c1", "t2", "o1", dateTime = Instant.parse("2026-10-18T09:30:00Z"), status = MatchStatus.SCHEDULED, type = MatchType.CHAMPIONSHIP),
        Match("m2", "c1", "t1", "o1", dateTime = Instant.parse("2026-09-27T09:30:00Z"), status = MatchStatus.FINISHED, type = MatchType.CHAMPIONSHIP),
        Match("m1", "c1", "t1", "o1", dateTime = Instant.parse("2026-09-14T09:30:00Z"), status = MatchStatus.FINISHED, type = MatchType.FRIENDLY)
    ),
    scores = listOf(MatchScore("m2", 3, 1), MatchScore("m1", 0, 2)),
    teams = listOf(Team("t1", "c1", "ag1", "s1", "Sub-15 A", active = true), Team("t2", "c1", "ag2", "s1", "Sub-13 A", active = true)),
    seasons = listOf(Season("s1", "c1", "2026/27", SeasonType.EUROPEAN_YEAR, LocalDate(2026, 9, 1), LocalDate(2027, 6, 30), true)),
    canEdit = true
)

@Preview
@Composable
private fun OpponentDetailsPreview() {
    SquadcallTheme { OpponentDetailsContent(OpponentDetailsUiState.Idle(previewDetails, "s1"), {}, {}, {}, {}) }
}

@Preview
@Composable
private fun OpponentDetailsNoMatchesPreview() {
    SquadcallTheme {
        OpponentDetailsContent(
            OpponentDetailsUiState.Idle(
                previewDetails.copy(
                    opponent = Opponent("o2", "c1", "UD Santo Isidoro", "UDSI", stadiumName = "Campo de Santo Isidoro"),
                    matches = emptyList(), scores = emptyList(), teams = emptyList()
                ),
                "s1"
            ),
            {}, {}, {}, {}
        )
    }
}

@Preview(widthDp = 900, heightDp = 480)
@Composable
private fun OpponentDetailsLandscapePreview() {
    SquadcallTheme { OpponentDetailsContent(OpponentDetailsUiState.Idle(previewDetails, "s1"), {}, {}, {}, {}) }
}

@Preview
@Composable
private fun OpponentDetailsErrorPreview() {
    SquadcallTheme { OpponentDetailsContent(OpponentDetailsUiState.Error, {}, {}, {}, {}) }
}
