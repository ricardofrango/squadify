package com.sportssoftw.squadcall.presentation.ui.matchdetails

import com.sportssoftw.squadcall.presentation.ui.components.AdOverBar
import com.sportssoftw.squadcall.presentation.ui.components.ourSideLogoUrl
import com.sportssoftw.squadcall.presentation.ui.components.weekdayDateLabel
import com.sportssoftw.squadcall.presentation.ui.components.longDateLabel
import com.sportssoftw.squadcall.presentation.ui.components.safeSidesPadding
import com.sportssoftw.squadcall.presentation.ui.components.safeBottomPadding
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.components.besideRail
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.components.ShownSpace
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import org.jetbrains.compose.resources.getString
import squadcall.app.shared.generated.resources.msg_refresh_failed
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.sportssoftw.squadcall.presentation.ui.components.useNavigationRail
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.ui.components.venueLocation
import com.sportssoftw.squadcall.presentation.ui.components.VenueSelector
import com.sportssoftw.squadcall.presentation.ui.theme.ClubChrome
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import com.sportssoftw.squadcall.presentation.navigation.collectSettledState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.*
import com.sportssoftw.squadcall.presentation.ui.components.ClubLogo
import com.sportssoftw.squadcall.presentation.ui.components.ConfirmDialog
import com.sportssoftw.squadcall.presentation.ui.components.HalvesSelector
import com.sportssoftw.squadcall.presentation.ui.components.HalfLengthField
import com.sportssoftw.squadcall.presentation.ui.components.TeamSizeSelector
import com.sportssoftw.squadcall.presentation.ui.livematch.EventFilter
import com.sportssoftw.squadcall.presentation.ui.livematch.teamSize
import com.sportssoftw.squadcall.presentation.ui.components.MatchTypeSelector
import com.sportssoftw.squadcall.presentation.ui.components.iconRes
import com.sportssoftw.squadcall.presentation.ui.components.DatePickerSheet
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.PrimaryLoadingButton
import com.sportssoftw.squadcall.presentation.ui.components.TimePickerSheet
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import androidx.compose.ui.tooling.preview.Preview
import com.sportssoftw.squadcall.presentation.ui.components.labelRes
import com.sportssoftw.squadcall.presentation.ui.components.PlayerBadge
import com.sportssoftw.squadcall.presentation.ui.components.SectionCard
import com.sportssoftw.squadcall.presentation.ui.components.UnderlineTab
import com.sportssoftw.squadcall.presentation.ui.components.UnderlineTabRow
import com.sportssoftw.squadcall.presentation.ui.components.bleedHorizontally
import com.sportssoftw.squadcall.presentation.ui.components.isWide
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import squadcall.app.shared.generated.resources.*
import kotlin.math.ceil
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.layout.layout
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.format
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock
import com.sportssoftw.squadcall.presentation.ui.matchrecord.canEditRecord
import com.sportssoftw.squadcall.presentation.ui.matchrecord.canEnterResult
import kotlin.time.Instant

internal val CardShape = RoundedCornerShape(16.dp)
internal val LossRed = Color(0xFFC0392B)


/**
 * The hub for one match (design 15A). Before kickoff it is one step at a time (spec 2026-12-04): the
 * details, the closed call-up read-only, and one button -- Call up, Set / View starting team -- by who
 * is looking and how far the game has got ([preKickoffView]). The call-up is picked on its own screen
 * ([onOpenCallUp]) and the starting team on the live match screen; this screen only hands off to them.
 * Once the match is played, the call-up gives way to its record (FinishedMatchBody).
 */
@Composable
fun MatchDetailsScreen(
    matchId: String,
    onNavigateBack: () -> Unit,
    onEnterLiveMatch: (matchId: String) -> Unit,
    // Call up, or Edit in the call-up's header: the call-up screen, with the saved call-up ticked.
    onOpenCallUp: (matchId: String) -> Unit,
    onRedirectToLiveMatch: (matchId: String) -> Unit,
    onOpenReport: (matchId: String, edit: Boolean) -> Unit,
    // The match's record after the game: Edit on a finished match, Enter result on one not followed live.
    onOpenRecord: (matchId: String) -> Unit,
    // A player in a finished match's Stats tab: their details, on the match's season.
    onOpenPlayer: (playerId: String, seasonId: String) -> Unit,
    // A player in the pre-match list of players to watch: their details.
    onOpenScoutedPlayer: (playerId: String) -> Unit = {},
    refreshOnReturn: Boolean = false,
    viewModel: MatchDetailsViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val uiState = viewModel.state.collectSettledState()

        LaunchedEffect(matchId) { viewModel.load(matchId) }
        LaunchedEffect(refreshOnReturn) { if (refreshOnReturn) viewModel.load(matchId, forceReload = true) }
        val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
        val eventFilter by viewModel.eventFilter.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }
        val refreshFailedText = Res.string.msg_refresh_failed
        LaunchedEffect(viewModel) {
            viewModel.refreshFailed.collect { snackbarHostState.showSnackbar(getString(refreshFailedText)) }
        }
        LaunchedEffect(viewModel.navEvent) {
            viewModel.navEvent.collect { event ->
                when (event) {
                    is MatchDetailsNavEvent.EnterLiveMatch -> onEnterLiveMatch(event.matchId)
                    is MatchDetailsNavEvent.RedirectToLiveMatch -> onRedirectToLiveMatch(event.matchId)
                    is MatchDetailsNavEvent.MatchDeleted -> onNavigateBack()
                }
            }
        }

        // The plan boxes in it: See plans only in the coach's own space.
        ShownSpace((uiState as? MatchDetailsUiState.Idle)?.details?.match?.clubId) {
            MatchDetailsContent(
                uiState = uiState,
                onNavigateBack = onNavigateBack,
                onRetry = { viewModel.load(matchId, forceReload = true) },
                isRefreshing = isRefreshing,
                onRefresh = viewModel::refresh,
                snackbarHostState = snackbarHostState,
                onEditMatch = viewModel::onEditMatch,
                onDeleteMatch = viewModel::onDeleteMatch,
                onMoveSubstitution = viewModel::onMoveSubstitution,
                onEditEvent = viewModel::onEditEvent,
                onClearError = viewModel::clearTransientError,
                eventFilter = eventFilter,
                onEventFilterChange = viewModel::onEventFilterChange,
                onEnterLiveMatch = viewModel::onEnterLiveMatch,
                onOpenCallUp = { onOpenCallUp(matchId) },
                onOpenReport = { edit -> onOpenReport(matchId, edit) },
                onOpenRecord = { onOpenRecord(matchId) },
                onOpenPlayer = onOpenPlayer,
                onOpenScoutedPlayer = onOpenScoutedPlayer
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MatchDetailsContent(
    uiState: MatchDetailsUiState,
    onNavigateBack: () -> Unit,
    onRetry: () -> Unit,
    // Pull-to-refresh: the content stays under the small indicator.
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onEditMatch: (UpdateMatchRequest) -> Unit,
    onDeleteMatch: () -> Unit,
    onMoveSubstitution: ((outEventId: String, inEventId: String, minute: Int, period: Int) -> Unit)? = null,
    onEditEvent: ((eventId: String, request: com.sportssoftw.squadcall.model.EditMatchEventRequest) -> Unit)? = null,
    onClearError: () -> Unit = {},
    eventFilter: EventFilter = EventFilter(),
    onEventFilterChange: (EventFilter) -> Unit = {},
    onEnterLiveMatch: () -> Unit,
    onOpenCallUp: () -> Unit = {},
    onOpenReport: (edit: Boolean) -> Unit,
    onOpenRecord: () -> Unit = {},
    onOpenPlayer: (playerId: String, seasonId: String) -> Unit = { _, _ -> },
    onOpenScoutedPlayer: (playerId: String) -> Unit = {},
    initialTab: FinishedTab = FinishedTab.GENERAL,
    now: Instant = Clock.System.now()
) {
    val details = (uiState as? MatchDetailsUiState.Idle)?.details
    // A finished match's tabs, in the bottom bar (a rail from a medium-width window up), as on Team and Age Group details.
    var finishedTab by rememberSaveable { mutableStateOf(initialTab) }
    val finished = details?.match?.status == MatchStatus.FINISHED
    val tabs = if (finished) finishedTabs(details!!.canSeeMatchRecord, !details.match.enteredAfterGame) else emptyList()
    val selectedTab = finishedTab.takeIf { it in tabs } ?: FinishedTab.GENERAL
    var showDeleteConfirm by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
    val rail = useNavigationRail()
    Row(Modifier.fillMaxSize()) {
    if (rail && tabs.isNotEmpty()) FinishedRail(tabs, selectedTab) { finishedTab = it }
    Scaffold(
        contentWindowInsets = ScreenWindowInsets,
        modifier = Modifier.weight(1f).besideRail(rail && tabs.isNotEmpty()),
        containerColor = ScreenBackground,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(Modifier.background(ClubChrome).safeSidesPadding()) {
                // The teams and the score are the band below; the bar says when and what kind of game.
                SquadcallTopBar(
                    // Played: no band, leaving the tabs more room; the result is the General tab's first card.
                    // Before kickoff the design's bar is just "Jogo"; the time is in the band.
                    title = if (details?.match?.status == MatchStatus.SCHEDULED) stringResource(Res.string.title_match)
                        else details?.let { whenLabel(it.match.dateTime) } ?: stringResource(Res.string.title_match),
                    subtitle = details?.takeIf { it.match.status != MatchStatus.SCHEDULED }?.let { matchSubtitle(it) },
                    onNavigateBack = onNavigateBack,
                    actions = {
                        // A played game's goals and cards can be corrected afterwards, by its staff.
                        if (details != null && details.canEditRecord()) {
                            IconButton(onClick = onOpenRecord) {
                                Icon(painterResource(Res.drawable.ic_edit), contentDescription = stringResource(Res.string.cd_edit_match_record), tint = Color.White)
                            }
                        }
                        // Delete is the menu's only item, and a played (FINISHED) match can't be deleted.
                        if (details != null && details.canManageMatch && details.match.status != MatchStatus.FINISHED) {
                            var menuOpen by remember { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(
                                        painter = painterResource(Res.drawable.ic_more),
                                        contentDescription = stringResource(Res.string.label_more_options),
                                        tint = Color.White
                                    )
                                }
                                DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.background(Color.White)) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(Res.string.label_delete_match), color = LossRed) },
                                        onClick = { menuOpen = false; showDeleteConfirm = true }
                                    )
                                }
                            }
                        }
                    }
                )
                if (details != null && !finished) {
                    if (details.match.status == MatchStatus.SCHEDULED) PreMatchBand(details) else StatusBand(details)
                }
            }
        },
        bottomBar = {
            val tabBar = tabs.isNotEmpty() && !rail
            // The one main button, by who is looking and how far the game has got (preKickoffView).
            val idle = uiState as? MatchDetailsUiState.Idle
            val button = idle?.details?.preKickoffView()?.button ?: PreKickoffButton.NONE
            // Past its kickoff and never started (no battery, no signal): its result can be entered
            // instead, from the saved call-up.
            val enterResult = idle != null && idle.details.canEnterResult(now)
            val action = idle != null && (button != PreKickoffButton.NONE || enterResult)
            // The ad above the tabs and the button.
            AdOverBar(
                if (tabBar || action) ({
                    Column {
                        if (tabBar) FinishedBottomBar(tabs, selectedTab) { finishedTab = it }
                        if (action) {
                            BottomActionBar(button = button, enterResult = enterResult, onOpenCallUp = onOpenCallUp, onEnterLiveMatch = onEnterLiveMatch, onEnterResult = onOpenRecord)
                        }
                    }
                }) else null
            )
        }
    ) { paddingValues ->
        val boxModifier = Modifier.fillMaxSize().padding(paddingValues).background(ScreenBackground)
        when (uiState) {
            is MatchDetailsUiState.Loading ->
                Box(boxModifier, contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PitchGreen) }

            is MatchDetailsUiState.Error ->
                ErrorScreen(title = uiState.message, body = null, onRetry = onRetry, modifier = boxModifier)

            // Played: the record of the game instead of the call-up.
            is MatchDetailsUiState.Idle -> PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = boxModifier) {
                if (finished) FinishedMatchBody(uiState, selectedTab, Modifier.fillMaxSize(), onOpenReport, onMoveSubstitution, onEditEvent, onClearError, eventFilter, onEventFilterChange) { playerId ->
                    onOpenPlayer(playerId, uiState.details.season.id)
                } else MatchBody(
                    state = uiState,
                    modifier = Modifier.fillMaxSize(),
                    onEditMatch = onEditMatch,
                    onOpenCallUp = onOpenCallUp,
                    onOpenPlayer = { playerId -> onOpenPlayer(playerId, uiState.details.season.id) },
                    onOpenScoutedPlayer = onOpenScoutedPlayer
                )
            }
        }
    }
    }
    }

    if (showDeleteConfirm) {
        ConfirmDialog(
            title = stringResource(Res.string.msg_confirm_delete_match_title),
            body = stringResource(Res.string.msg_confirm_delete_match_body),
            onConfirm = { showDeleteConfirm = false; onDeleteMatch() },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

// ---- Header ----

@OptIn(ExperimentalLayoutApi::class)
/**
 * The scoreboard line under the top bar, as football shows it: "[logo] Team 2 – 1 Opponent [logo]".
 * Each logo only when it's set, the score only once there is one (live or finished) -- before that,
 * "vs". A long name wraps to a second line, then is cut with "…"; the crests keep their size.
 */
@Composable
private fun StatusBand(details: MatchDetails) {
    val status = details.match.status
    val hasScore = status == MatchStatus.FINISHED || status == MatchStatus.LIVE || status == MatchStatus.HALF_TIME
    val nameStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
    val nameColor = Color.White.copy(alpha = if (status == MatchStatus.CANCELLED) 0.55f else 1f)
    // Home on the left, as football reads a score; our club at home or on neutral ground.
    val us = BandSide(details.team.name, ourSideLogoUrl(details.ageGroup.logoUrl, details.clubLogoUrl), details.score.ourScore)
    val them = BandSide(details.opponent.shortName ?: details.opponent.name, details.opponent.logoUrl, details.score.opponentScore)
    val (left, right) = if (details.match.venue.ourSideFirst()) us to them else them to us
    Row(
        Modifier.fillMaxWidth().background(ClubChrome).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            left.logoUrl?.let { BandCrest(it, left.name); Spacer(Modifier.width(8.dp)) }
            // The name takes what's left after the crest (which keeps its size): two lines, then "…".
            BandName(left.name, nameStyle, nameColor, TextAlign.End, Modifier.weight(1f, fill = false))
        }
        Text(
            if (hasScore) "${left.score} – ${right.score}" else "vs",
            style = if (hasScore) MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black) else MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = if (hasScore) Color.White else Color.White.copy(alpha = 0.6f),
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            BandName(right.name, nameStyle, nameColor, TextAlign.Start, Modifier.weight(1f, fill = false))
            right.logoUrl?.let { Spacer(Modifier.width(8.dp)); BandCrest(it, right.name) }
        }
    }
}

/**
 * The pre-match band, as the design: each team in a column (crest, then name) with the kickoff time and
 * its date between them. No score yet, so the time is what the band is for.
 */
@Composable
private fun PreMatchBand(details: MatchDetails) {
    val us = BandSide(details.team.name, ourSideLogoUrl(details.ageGroup.logoUrl, details.clubLogoUrl), details.score.ourScore)
    val them = BandSide(details.opponent.shortName ?: details.opponent.name, details.opponent.logoUrl, details.score.opponentScore)
    val (left, right) = if (details.match.venue.ourSideFirst()) us to them else them to us
    val date = details.match.dateTime.toLocalDateTime(TimeZone.currentSystemDefault()).date
    Row(
        Modifier.fillMaxWidth().background(ClubChrome).padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PreMatchTeam(left, Modifier.weight(1f))
        Column(Modifier.padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(timeLabel(details.match.dateTime), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black), color = Color.White)
            Text(weekdayDateLabel(date), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
        }
        PreMatchTeam(right, Modifier.weight(1f))
    }
}

@Composable
private fun PreMatchTeam(side: BandSide, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ClubLogo(side.logoUrl, side.name.take(2).uppercase(), size = 44.dp, background = Color.White, initialsColor = DeepCarbon)
        Text(
            side.name,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * A side's name on the band, up to two lines. Wrapped text is as wide as the room it's given, which
 * left a gap between a long name and its crest; this is only as wide as its longest line.
 */
@Composable
private fun BandName(name: String, style: TextStyle, color: Color, align: TextAlign, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    Text(
        name,
        modifier.layout { measurable, constraints ->
            val text = measurer.measure(name, style, TextOverflow.Ellipsis, maxLines = 2, constraints = Constraints(maxWidth = constraints.maxWidth))
            val widest = (0 until text.lineCount).maxOf { ceil(text.getLineRight(it) - text.getLineLeft(it)).toInt() }
                .coerceIn(constraints.minWidth, constraints.maxWidth)
            val placeable = measurable.measure(constraints.copy(minWidth = widest, maxWidth = widest))
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        },
        style = style, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = align
    )
}

private data class BandSide(val name: String, val logoUrl: String?, val score: Int)

/** A side's logo on the band, on a white disc so any crest reads on the bar's colour. */
@Composable
private fun BandCrest(logoUrl: String, name: String) =
    ClubLogo(logoUrl, name.take(2).uppercase(), size = 28.dp, background = Color.White, initialsColor = DeepCarbon)

/** "Sat 24 Oct · 10:30": the top bar's title. */
@Composable
internal fun whenLabel(instant: Instant): String =
    "${weekdayDateLabel(instant.toLocalDateTime(TimeZone.currentSystemDefault()).date)} · ${timeLabel(instant)}"

/** The type, then what's notable: "Championship · in 3 days", "Friendly · Cancelled", "… · 1 half". */
@Composable
internal fun matchSubtitle(details: MatchDetails): String {
    val match = details.match
    return listOfNotNull(
        match.type?.let { stringResource(it.labelRes()) },
        when (match.status) {
            MatchStatus.SCHEDULED -> relativeLabel(match.dateTime)
            MatchStatus.CANCELLED -> stringResource(Res.string.status_cancelled)
            MatchStatus.LIVE, MatchStatus.HALF_TIME -> stringResource(Res.string.matches_live)
            else -> null
        },
        // Two halves is the norm and goes unsaid; a single-period match says so.
        if (match.halves == 1) stringResource(Res.string.halves_one) else null
    ).joinToString(" · ").ifEmpty { "${details.ageGroup.name} · ${details.season.name}" }
}

// ---- Body ----

@Composable
private fun MatchBody(
    state: MatchDetailsUiState.Idle,
    modifier: Modifier,
    onEditMatch: (UpdateMatchRequest) -> Unit,
    onOpenCallUp: () -> Unit,
    onOpenPlayer: (playerId: String) -> Unit,
    onOpenScoutedPlayer: (playerId: String) -> Unit
) {
    val details = state.details
    val view = details.preKickoffView()
    // A finished match is a record, not something to keep editing -- call-ups, kickoff, location
    // etc. all freeze once the game is over, regardless of the viewer's role.
    val notFinished = details.match.status != MatchStatus.FINISHED
    // Cancelled is closed too: neither can be edited, the type included (the server enforces the same).
    val canEditMatch = details.canManageMatch && notFinished && details.match.status != MatchStatus.CANCELLED
    var showEdit by remember { mutableStateOf(false) }
    // First in the list unless an error comes before it.
    val first = state.transientError == null

    // A finished match isn't shown here but by FinishedMatchBody (its report card included).
    BoxWithConstraints(modifier) {
        val wide = isWide
        // The design's body: the tabs (phone) sit right under the band, the sections 8dp apart. On the phone
        // only the sections scroll; the tabs stay pinned. Wide scrolls the whole body.
        Column(
            Modifier.fillMaxSize()
                .then(if (wide) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                // The 16dp at the end scrolls with the sections on the phone, or it stood as a fixed strip over the ad.
                .padding(PaddingValues(start = ScreenPadding.Horizontal, top = if (wide) 4.dp else 0.dp, end = ScreenPadding.Horizontal, bottom = if (wide) 16.dp else 0.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.transientError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
            }
            val onSetType = if (canEditMatch) { { showEdit = true } } else null
            // The sections sit in tabs (the design's pre-match): Details, Call-up and, for the report's readers
            // before kickoff, the players to watch. Wide: Details stays on the left, the rest are tabs on the right.
            val tabs = preMatchTabs(wide, details.canSeePlayersToWatch)
            var tab by rememberSaveable { mutableStateOf(PreMatchTab.DETAILS) }
            val selected = tab.takeIf { it in tabs } ?: tabs.first()
            val callUpCount = if (view.section == PreKickoffSection.PLAYERS) calledUpForDisplay(details).size.toString() else null
            val tabItems = tabs.map {
                when (it) {
                    PreMatchTab.DETAILS -> UnderlineTab(stringResource(Res.string.label_details_section))
                    PreMatchTab.CALL_UP -> UnderlineTab(stringResource(Res.string.label_call_up), callUpCount)
                    PreMatchTab.WATCH -> UnderlineTab(stringResource(Res.string.report_tab_opponent), details.playersToWatchCount.takeIf { n -> n > 0 }?.toString())
                }
            }
            if (wide) {
                // Wide: Details and the tabs side by side, two equal columns, centred.
                Row(Modifier.widthIn(max = WideBodyMaxWidth).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DetailsSection(details, first, onSetType)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (tabs.size > 1) UnderlineTabRow(tabItems, tabs.indexOf(selected), { tab = tabs[it] })
                        PreMatchContent(selected, details, view, onSetType, onOpenCallUp, onOpenPlayer, onOpenScoutedPlayer)
                    }
                }
            } else {
                // Phone: the tab bar runs edge to edge, as the design's phone tabs do.
                if (tabs.size > 1) UnderlineTabRow(
                    tabItems,
                    tabs.indexOf(selected),
                    { tab = tabs[it] },
                    modifier = Modifier.bleedHorizontally(ScreenPadding.Horizontal).padding(bottom = 4.dp),
                    flat = true
                )
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                    PreMatchContent(selected, details, view, onSetType, onOpenCallUp, onOpenPlayer, onOpenScoutedPlayer)
                }
            }
        }
    }

    if (showEdit) {
        EditMatchSheet(
            details = details,
            submitting = state.isUpdatingMatch,
            onSave = { onEditMatch(it); showEdit = false },
            onDismiss = { showEdit = false }
        )
    }
}

/** The selected pre-kickoff tab's section. */
@Composable
private fun PreMatchContent(
    tab: PreMatchTab,
    details: MatchDetails,
    view: PreKickoffView,
    onSetType: (() -> Unit)?,
    onOpenCallUp: () -> Unit,
    onOpenPlayer: (playerId: String) -> Unit,
    onOpenScoutedPlayer: (playerId: String) -> Unit
) {
    when (tab) {
        PreMatchTab.DETAILS -> DetailsSection(details, first = true, onEdit = onSetType)
        PreMatchTab.CALL_UP -> CallUpSection(details, view, first = true, onOpenCallUp = onOpenCallUp, onOpenPlayer = onOpenPlayer)
        PreMatchTab.WATCH -> PlayersToWatchSection(details, onOpenPlayer = onOpenScoutedPlayer)
    }
}

/** "Details" and the match's card; Edit (and Set type) only for whoever can still edit the match. */
@Composable
private fun DetailsSection(details: MatchDetails, first: Boolean, onEdit: (() -> Unit)?) {
    SectionHeader(
        title = stringResource(Res.string.label_details_section),
        trailing = onEdit?.let { stringResource(Res.string.label_edit) to it },
        first = first
    )
    DetailsCard(details, onSetType = onEdit)
}

/**
 * The call-up before kickoff, by [view]'s section: nothing, a message while it isn't closed, or its
 * players read-only, with Edit in the header for whoever can call players up. A player opens their
 * details (on the match's season); what the person may see there is the server's answer.
 */
@Composable
private fun CallUpSection(details: MatchDetails, view: PreKickoffView, first: Boolean, onOpenCallUp: () -> Unit, onOpenPlayer: (playerId: String) -> Unit) {
    when (view.section) {
        PreKickoffSection.NONE -> Unit
        PreKickoffSection.NO_CALL_UP_YET, PreKickoffSection.CALL_UP_NOT_MADE -> {
            SectionHeader(title = stringResource(Res.string.label_call_up), first = first)
            CallUpMessage(
                stringResource(if (view.section == PreKickoffSection.NO_CALL_UP_YET) Res.string.md_no_call_up_yet else Res.string.md_call_up_not_made)
            )
        }
        PreKickoffSection.PLAYERS -> {
            val players = calledUpForDisplay(details)
            SectionHeader(
                title = stringResource(Res.string.md_call_up_count, players.size),
                trailing = if (view.canEditCallUp) stringResource(Res.string.label_edit) to onOpenCallUp else null,
                first = first
            )
            SectionCard(contentPadding = PaddingValues(0.dp)) {
                players.forEachIndexed { index, player ->
                    if (index > 0) HorizontalDivider(color = CarbonGray.copy(alpha = 0.1f))
                    CalledUpRow(player) { onOpenPlayer(player.id) }
                }
            }
        }
    }
}

/** Why there are no players yet: the people icon in a grey circle, then the message. */
@Composable
private fun CallUpMessage(text: String) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).background(CarbonGray.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(Res.drawable.ic_teams), contentDescription = null, tint = DeepCarbon.copy(alpha = 0.55f), modifier = Modifier.size(20.dp))
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = DeepCarbon.copy(alpha = 0.75f))
        }
    }
}

@Composable
internal fun DetailsCard(details: MatchDetails, onSetType: (() -> Unit)?) {
    val m = details.match
    val uriHandler = LocalUriHandler.current
    Surface(modifier = Modifier.fillMaxWidth(), shape = CardShape, color = Color.White, border = BorderStroke(1.dp, CarbonGray.copy(alpha = 0.15f))) {
        Column(Modifier.padding(vertical = 4.dp)) {
            DetailRow(stringResource(Res.string.label_opponent_field), details.opponent.name)
            TypeRow(m.type, onSetType)
            // The format is how many a side this match is played: 5x5, 7x7, 9x9, 11x11.
            DetailRow(stringResource(Res.string.label_match_format), stringResource(Res.string.match_format_value, details.match.teamSize))
            DetailRow(stringResource(Res.string.label_match_date), longDateLabel(m.dateTime.toLocalDateTime(TimeZone.currentSystemDefault()).date))
            m.plannedHalfLengthMinutes?.let { minutes ->
                DetailRow(stringResource(Res.string.st_half_length), stringResource(Res.string.label_half_length_minutes, minutes))
            }
            DetailRow(stringResource(Res.string.label_match_kickoff), timeLabel(m.dateTime))
            DetailRow(
                stringResource(Res.string.label_match_location),
                m.location?.takeIf { it.isNotBlank() } ?: "—",
                trailing = m.location?.takeIf { it.isNotBlank() }?.let { loc ->
                    stringResource(Res.string.label_match_directions) to {
                        uriHandler.openUri("https://www.google.com/maps/search/?api=1&query=$loc")
                    }
                }
            )
            DetailRow(stringResource(Res.string.label_match_notes), m.notes?.takeIf { it.isNotBlank() } ?: "—")
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, trailing: Pair<String, () -> Unit>? = null) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = DeepCarbon.copy(alpha = 0.5f), modifier = Modifier.width(84.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon, modifier = Modifier.weight(1f))
        if (trailing != null) LinkText(trailing.first, trailing.second)
    }
}

/**
 * The match type as the record of it: icon + name. Older matches have none -- a manager of an editable match sees "Not set"
 * with a "Set type" link that opens the edit sheet; otherwise (read-only, finished, cancelled) just "—".
 */
@Composable
private fun TypeRow(type: MatchType?, onSetType: (() -> Unit)?) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.label_type_row), style = MaterialTheme.typography.bodySmall, color = DeepCarbon.copy(alpha = 0.5f), modifier = Modifier.width(84.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            when {
                type != null -> {
                    Icon(painterResource(type.iconRes()), contentDescription = null, tint = PitchGreen, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(type.labelRes()), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon)
                }
                onSetType != null -> Text(stringResource(Res.string.label_not_set), style = MaterialTheme.typography.bodyMedium, color = DeepCarbon.copy(alpha = 0.62f))
                else -> Text("—", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon)
            }
        }
        if (type == null && onSetType != null) LinkText(stringResource(Res.string.label_set_type), onSetType)
    }
}

/** A called-up player: the badge, the name and the position; tapped, their details. */
@Composable
private fun CalledUpRow(player: Player, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        PlayerBadge(player.photoUrl, player.shirtNumber)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("${player.firstName} ${player.lastName}", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = DeepCarbon, maxLines = 1, overflow = TextOverflow.Ellipsis)
            player.position?.let {
                Text(stringResource(it.labelRes()), style = MaterialTheme.typography.bodySmall, color = DeepCarbon.copy(alpha = 0.55f))
            }
        }
        Icon(painterResource(Res.drawable.ic_chevron_right), contentDescription = null, tint = DeepCarbon.copy(alpha = 0.3f), modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun SectionHeader(title: String, pill: String? = null, trailing: Pair<String, () -> Unit>? = null, first: Boolean = false) {
    // The gap above separates a section from the one before; the list's first header doesn't need it.
    Row(modifier = Modifier.fillMaxWidth().padding(top = if (first) 0.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon)
        if (pill != null) {
            Spacer(Modifier.width(8.dp))
            Surface(shape = RoundedCornerShape(8.dp), color = CarbonGray.copy(alpha = 0.12f)) {
                Text(pill, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon.copy(alpha = 0.55f))
            }
        }
        Spacer(Modifier.weight(1f))
        if (trailing != null) LinkText(trailing.first, trailing.second)
    }
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
        color = PitchGreen,
        modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    )
}

/**
 * The one main button, and Enter result under it when the game is past its kickoff and was never
 * started. Wide, the buttons sit on the right at [WideButtonWidth].
 */
@Composable
private fun BottomActionBar(
    button: PreKickoffButton,
    enterResult: Boolean,
    onOpenCallUp: () -> Unit,
    onEnterLiveMatch: () -> Unit,
    onEnterResult: () -> Unit
) {
    Surface(color = ScreenBackground, shadowElevation = 8.dp) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .safeBottomPadding()
                .padding(horizontal = ScreenPadding.Horizontal, vertical = 12.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Column(
                if (isWide) Modifier.width(WideButtonWidth) else Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (button) {
                    PreKickoffButton.CALL_UP -> PrimaryLoadingButton(text = Res.string.btn_call_up, submittingText = Res.string.btn_call_up, isLoading = false, onClick = onOpenCallUp)
                    // The live match screen owns the starting team, kickoff, substitutions and events --
                    // these only open it.
                    PreKickoffButton.SET_TEAM, PreKickoffButton.VIEW_TEAM, PreKickoffButton.ENTER_LIVE_MATCH -> {
                        val label = when (button) {
                            PreKickoffButton.SET_TEAM -> Res.string.btn_set_starting_team
                            PreKickoffButton.VIEW_TEAM -> Res.string.btn_view_starting_team
                            else -> Res.string.btn_enter_live_match
                        }
                        PrimaryLoadingButton(text = label, submittingText = label, isLoading = false, onClick = onEnterLiveMatch)
                    }
                    PreKickoffButton.NONE -> Unit
                }
                if (enterResult) {
                    OutlinedButton(
                        onClick = onEnterResult,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, PitchGreen)
                    ) { Text(stringResource(Res.string.btn_enter_result), color = PitchGreen, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditMatchSheet(details: MatchDetails, submitting: Boolean, onSave: (UpdateMatchRequest) -> Unit, onDismiss: () -> Unit) {
    val tz = TimeZone.currentSystemDefault()
    val initial = details.match.dateTime.toLocalDateTime(tz)
    var date by remember { mutableStateOf(initial.date) }
    var time by remember { mutableStateOf(LocalTime(initial.hour, initial.minute)) }
    var location by remember { mutableStateOf(details.match.location.orEmpty()) }
    var notes by remember { mutableStateOf(details.match.notes.orEmpty()) }
    var type by remember { mutableStateOf(details.match.type) }
    var halves by remember { mutableStateOf(details.match.halves) }
    // The half length the match was planned with, or the sport's and age group's default for it (older matches).
    val plannedHalfLength = details.match.plannedHalfLengthMinutes ?: defaultHalfLengthMinutes(details.sport, details.ageGroup.endYear, initial.year)
    var halfLength by remember { mutableStateOf(plannedHalfLength) }
    // Changeable only before kickoff, like the halves: the game's clock is set from it once it starts.
    val canChangeHalfLength = details.match.status == MatchStatus.SCHEDULED
    var venue by remember { mutableStateOf(details.match.venue) }
    // The number of halves drives the live console, so it's only changeable before kickoff.
    val canChangeHalves = details.match.status == MatchStatus.SCHEDULED
    // How many a side, for this match only; also only before kickoff (the pitch then resets to it).
    var teamSize by remember { mutableStateOf(details.teamSize) }
    val canChangeTeamSize = details.match.canChangeTeamSize && details.teamSizeOptions.size >= 2
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // The sheet moves as one piece when dragged down. By default it pads its content with the status
    // bar and gives that padding up as it moves, so the edge and Save slid away while the fields stayed
    // put. Here it takes no insets: the content stops short of the status bar by its own height limit,
    // and Save keeps clear of the navigation bar and the keyboard itself.
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val maxSheetContent = windowHeight - topInset - EditSheetTopRoom

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.White,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxSheetContent)) {
            // The fields scroll; Save stays pinned to the bottom of the sheet, so it's always reachable
            // on a short screen or with the keyboard up.
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(Res.string.title_edit_match), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon)
                // The type comes first, in the same vertical rows as Schedule match (design 29c). An older
                // match with no type has nothing preselected, and Save stays enabled for other edits.
                Row {
                    Text(stringResource(Res.string.label_match_type).uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = DeepCarbon.copy(alpha = 0.55f))
                    Spacer(Modifier.width(6.dp))
                    Text("*", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.error)
                }
                MatchTypeSelector(selected = type, onSelected = { type = it })
                if (canChangeHalves) {
                    Text(stringResource(Res.string.label_halves).uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = DeepCarbon.copy(alpha = 0.55f))
                    HalvesSelector(halves = halves, onSelected = { halves = it })
                }
                // Shown locked once the game has started, so it still reads how long a half is.
                Text(
                    stringResource(if (halves == 1) Res.string.label_game_length_min else Res.string.label_half_length_min).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = DeepCarbon.copy(alpha = 0.55f)
                )
                HalfLengthField(
                    value = halfLength,
                    onPick = { halfLength = it },
                    locked = !canChangeHalfLength
                )
                if (canChangeTeamSize) {
                    Text(stringResource(Res.string.label_match_format).uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = DeepCarbon.copy(alpha = 0.55f))
                    TeamSizeSelector(options = details.teamSizeOptions, selected = teamSize, onSelected = { teamSize = it }, edgePadding = 24.dp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(Res.string.label_venue).uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = DeepCarbon.copy(alpha = 0.55f))
                    // Changing where it's played moves the location with it; it can still be edited after.
                    VenueSelector(selected = venue, onSelected = { venue = it; location = venueLocation(it, details.clubLocation, details.opponent) })
                }
                ValueField(stringResource(Res.string.label_match_date), longDateLabel(date)) { showDate = true }
                ValueField(stringResource(Res.string.label_match_kickoff), timeOf(time)) { showTime = true }
                OutlinedTextField(
                    value = location, onValueChange = { location = it },
                    label = { Text(stringResource(Res.string.label_match_location)) },
                    placeholder = { Text(stringResource(Res.string.label_match_location_placeholder)) },
                    // Next moves to Notes (multi-line, so its Enter key adds a line).
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    singleLine = true, modifier = Modifier.fillMaxWidth(), shape = CardShape, colors = editFieldColors()
                )
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it },
                    label = { Text(stringResource(Res.string.label_match_notes)) },
                    placeholder = { Text(stringResource(Res.string.label_match_notes_placeholder)) },
                    minLines = 2, modifier = Modifier.fillMaxWidth(), shape = CardShape, colors = editFieldColors()
                )
            }
            Column(Modifier.fillMaxWidth().background(Color.White)) {
                HorizontalDivider(color = CarbonGray.copy(alpha = 0.1f))
                Button(
                    onClick = {
                        onSave(
                            UpdateMatchRequest(
                                dateTime = date.atTime(time).toInstant(tz),
                                // Sent even when emptied: blank clears it (neutral ground), null would keep it.
                                location = location.trim(),
                                notes = notes.trim().ifBlank { null },
                                type = type,
                                venue = venue,
                                halves = halves.takeIf { canChangeHalves },
                                // Sent only when it changed: the match keeps the length it was planned with otherwise.
                                halfLengthMinutes = halfLength.takeIf { canChangeHalfLength && it != plannedHalfLength },
                                teamSize = teamSize.takeIf { canChangeTeamSize && it != details.teamSize }
                            )
                        )
                    },
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 24.dp, vertical = 12.dp).height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PitchGreen, contentColor = Color.White)
                ) { Text(stringResource(Res.string.btn_save_changes), fontWeight = FontWeight.Bold) }
            }
        }
    }

    if (showDate) {
        DatePickerSheet(
            title = Res.string.label_select_match_date,
            initialDate = date,
            onConfirm = { showDate = false; date = it },
            onDismiss = { showDate = false }
        )
    }
    if (showTime) {
        TimePickerSheet(
            title = Res.string.label_select_kickoff_time,
            initialTime = time,
            onConfirm = { showTime = false; time = it },
            onDismiss = { showTime = false }
        )
    }
}

@Composable
private fun ValueField(label: String, value: String, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = CardShape, color = Color.White, border = BorderStroke(1.dp, CarbonGray.copy(alpha = 0.3f))) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(label, style = MaterialTheme.typography.labelSmall, color = DeepCarbon.copy(alpha = 0.5f))
                Text(value, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = DeepCarbon)
            }
            Text("▾", color = DeepCarbon.copy(alpha = 0.4f), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun editFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, disabledContainerColor = Color.White,
    focusedTextColor = DeepCarbon,
    unfocusedTextColor = DeepCarbon,
    focusedBorderColor = PitchGreen,
    unfocusedBorderColor = CarbonGray.copy(alpha = 0.3f),
    focusedLabelColor = PitchGreen,
    unfocusedLabelColor = CarbonGray
)

// ---- Helpers ----

/** Above the edit sheet's content: the drag handle (48dp) and a little of the screen behind it. */
private val EditSheetTopRoom = 72.dp

/** Wide, the body's two columns together are no wider than this (design GameScreen, wide). */
private val WideBodyMaxWidth = 808.dp

/** Wide, the bottom button's width, on the right. */
private val WideButtonWidth = 380.dp

/** The call-up as the game screen lists it: the called-up players only, goalkeeper to striker, then by name. */
internal fun calledUpForDisplay(details: MatchDetails): List<Player> =
    details.callUps.map { it.player }.sortedWith(playerComparator(CallUpSort.POSITION))

/** [PlayerPosition]'s declared order is already Goalkeeper → Defender → Midfield → Winger →
 * Striker, so its ordinal doubles as the sort rank; a player with no position sorts last. Either
 * sort falls back to last/first name as a tiebreaker (and as the sole key for [CallUpSort.NAME]). */
// Sorted first name, then last name -- matching the order the row actually displays ("Tomás
// Bragança"), so the sort reads as working rather than seemingly-random. Sorting by last name
// first would be the more familiar convention on a roster, but not when the row itself leads with
// the first name.
internal fun playerComparator(sort: CallUpSort): Comparator<Player> = when (sort) {
    CallUpSort.NAME -> compareBy({ it.firstName.lowercase() }, { it.lastName.lowercase() })
    CallUpSort.POSITION -> compareBy(
        { it.position?.ordinal ?: Int.MAX_VALUE },
        { it.firstName.lowercase() },
        { it.lastName.lowercase() }
    )
}

private fun timeLabel(instant: Instant): String {
    val dt = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    return "${dt.hour.toString().padStart(2, '0')}:${dt.minute.toString().padStart(2, '0')}"
}

private fun timeOf(t: LocalTime): String = "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"

@Composable
private fun relativeLabel(instant: Instant): String {
    val tz = TimeZone.currentSystemDefault()
    val today = Clock.System.todayIn(tz)
    val target = instant.toLocalDateTime(tz).date
    val days = (target.toEpochDays() - today.toEpochDays()).toInt()
    return when {
        days <= 0 -> stringResource(Res.string.label_relative_today)
        days == 1 -> stringResource(Res.string.label_relative_tomorrow)
        days < 7 -> stringResource(Res.string.label_relative_in_days, days)
        else -> stringResource(Res.string.label_relative_in_weeks, days / 7)
    }
}

// ---- Previews ----

private fun sampleDetails(status: MatchStatus, canManage: Boolean, score: MatchScore = MatchScore("m1", 0, 0)) = MatchDetails(
    match = Match(
        id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1",
        location = "Municipal Stadium", dateTime = Instant.fromEpochMilliseconds(0), status = status
    ),
    opponent = Opponent(id = "o1", clubId = "c1", name = "Sporting Youth", shortName = "Sporting"),
    team = Team(id = "t1", clubId = "c1", ageGroupId = "ag1", seasonId = "s1", name = "Sub-15 A", active = true),
    ageGroup = AgeGroup(id = "ag1", clubId = "c1", name = "Sub-15", seasonId = "s1", startYear = 2011, endYear = 2011),
    season = Season(
        id = "s1", clubId = "c1", name = "26/27", type = SeasonType.EUROPEAN_YEAR,
        startDate = LocalDate(2026, 7, 1), endDate = LocalDate(2027, 6, 30), active = true
    ),
    callUps = listOf(
        MatchCallUpWithPlayer(
            callUp = MatchCallUp(id = "cu1", matchId = "m1", playerId = "p1", status = CallUpStatus.CALLED_UP),
            player = Player(id = "p1", clubId = "c1", firstName = "Tomás", lastName = "Bragança", birthDate = LocalDate(2011, 3, 12), shirtNumber = 10, active = true, position = PlayerPosition.MIDFIELD)
        ),
        MatchCallUpWithPlayer(
            callUp = MatchCallUp(id = "cu2", matchId = "m1", playerId = "p3", status = CallUpStatus.CALLED_UP),
            player = Player(id = "p3", clubId = "c1", firstName = "Ana", lastName = "Costa", birthDate = LocalDate(2011, 5, 2), shirtNumber = 1, active = true, position = PlayerPosition.GOALKEEPER)
        ),
        MatchCallUpWithPlayer(
            callUp = MatchCallUp(id = "cu3", matchId = "m1", playerId = "p4", status = CallUpStatus.CALLED_UP),
            player = Player(id = "p4", clubId = "c1", firstName = "Beatriz", lastName = "Almeida", birthDate = LocalDate(2011, 9, 18), shirtNumber = 9, active = true, position = PlayerPosition.STRIKER)
        )
    ),
    poolPlayers = listOf(
        Player(id = "p2", clubId = "c1", firstName = "Xavier", lastName = "Boaventura", birthDate = LocalDate(2011, 8, 4), shirtNumber = 7, active = true)
    ),
    canManageMatch = canManage,
    canManageCallUps = canManage,
    canManageLiveMatch = canManage,
    score = score
)

@Composable
private fun FinishedPreview(canSeeRecord: Boolean, tab: FinishedTab = FinishedTab.GENERAL) {
    SquadcallTheme {
        MatchDetailsContent(
            uiState = MatchDetailsUiState.Idle(previewFinishedDetails(canSeeRecord)),
            onNavigateBack = {}, onRetry = {}, onEditMatch = {}, onDeleteMatch = {}, onEnterLiveMatch = {}, onOpenReport = {},
            initialTab = tab
        )
    }
}

/** Played, for the staff: the report card and the details. */
@Preview
@Composable
private fun MatchDetailsFinishedGeneralPreview() = FinishedPreview(canSeeRecord = true)

/** Played, for the staff: each player's line. */
@Preview
@Composable
private fun MatchDetailsFinishedStatsPreview() = FinishedPreview(canSeeRecord = true, tab = FinishedTab.STATS)

/** Played, for the staff: the events, by half. */
@Preview
@Composable
private fun MatchDetailsFinishedEventsPreview() = FinishedPreview(canSeeRecord = true, tab = FinishedTab.EVENTS)

/** Played, for the staff: the pitch at kickoff, with the slider through the game. */
@Preview
@Composable
private fun MatchDetailsFinishedTimelinePreview() = FinishedPreview(canSeeRecord = true, tab = FinishedTab.TIMELINE)

/** Played, lying down: the timeline's pitch across, the caption and slider beside it. */
@Preview(widthDp = 800, heightDp = 400)
@Composable
private fun MatchDetailsFinishedTimelineLandscapePreview() = FinishedPreview(canSeeRecord = true, tab = FinishedTab.TIMELINE)

/** Played, for a parent or a member: General has the details only. */
@Preview
@Composable
private fun MatchDetailsFinishedMemberPreview() = FinishedPreview(canSeeRecord = false)

/** Played, for a parent or a member: Events has the goals only, without filters. */
@Preview
@Composable
private fun MatchDetailsFinishedMemberEventsPreview() = FinishedPreview(canSeeRecord = false, tab = FinishedTab.EVENTS)

@Preview
@Composable
private fun MatchDetailsScheduledCanManagePreview() {
    SquadcallTheme {
        MatchDetailsContent(
            uiState = MatchDetailsUiState.Idle(sampleDetails(MatchStatus.SCHEDULED, canManage = true)),
            onNavigateBack = {}, onRetry = {}, onEditMatch = {}, onDeleteMatch = {}, onEnterLiveMatch = {}, onOpenReport = {}
        )
    }
}

/** The players-to-watch tab with [count] players (the list shows at most five). */
@Composable
private fun PlayersToWatchPreview(count: Int) {
    SquadcallTheme {
        val opponent = sampleDetails(MatchStatus.SCHEDULED, canManage = true).opponent
        val seen = listOf(
            OpponentPlayerSummary(
                player = OpponentPlayer(id = "op1", opponentId = opponent.id, shirtNumber = 10, name = "Rodrigo Almeida", birthYear = 2013, position = OpponentPlayerPosition.WINGER, notes = "Left-footed, very fast."),
                opponentName = opponent.name, gamesSeen = 3,
                lastSeen = OpponentPlayerAppearance("m0", Instant.parse("2026-12-14T10:00:00Z"), "Sub 13", null, 3, 2)
            ),
            OpponentPlayerSummary(
                player = OpponentPlayer(id = "op2", opponentId = opponent.id, shirtNumber = null, name = null, birthYear = null, position = null, notes = null),
                opponentName = opponent.name, gamesSeen = 1,
                lastSeen = OpponentPlayerAppearance("m0", Instant.parse("2026-12-12T10:00:00Z"), "Sub 13", null, 1, 1)
            )
        )
        val details = sampleDetails(MatchStatus.SCHEDULED, canManage = true).copy(
            canSeePlayersToWatch = true,
            playersToWatch = seen.take(count.coerceAtMost(seen.size)),
            playersToWatchCount = count
        )
        Column(Modifier.background(ScreenBackground).padding(16.dp)) { PlayersToWatchSection(details) {} }
    }
}

@Preview
@Composable
private fun MatchDetailsPlayersToWatchPreview() = PlayersToWatchPreview(count = 2)

@Preview
@Composable
private fun MatchDetailsPlayersToWatchEmptyPreview() = PlayersToWatchPreview(count = 0)

/** A long opponent name with a crest: two lines, then "…", the crest at full size. */
@Composable
private fun LongOpponentPreview() {
    SquadcallTheme {
        val details = sampleDetails(MatchStatus.SCHEDULED, canManage = true).let {
            it.copy(
                opponent = it.opponent.copy(name = "Associação Desportiva e Recreativa da Quinta do Conde", shortName = null, logoUrl = "https://example.com/crest.png"),
                clubLogoUrl = "https://example.com/club.png"
            )
        }
        MatchDetailsContent(
            uiState = MatchDetailsUiState.Idle(details),
            onNavigateBack = {}, onRetry = {}, onEditMatch = {}, onDeleteMatch = {}, onEnterLiveMatch = {}, onOpenReport = {}
        )
    }
}

@Preview
@Composable
private fun MatchDetailsLongOpponentPreview() = LongOpponentPreview()

@Preview(widthDp = 900, heightDp = 480)
@Composable
private fun MatchDetailsLongOpponentLandscapePreview() = LongOpponentPreview()

@Preview
@Composable
private fun MatchDetailsLoadingPreview() {
    SquadcallTheme {
        MatchDetailsContent(
            uiState = MatchDetailsUiState.Loading,
            onNavigateBack = {}, onRetry = {}, onEditMatch = {}, onDeleteMatch = {}, onEnterLiveMatch = {}, onOpenReport = {}
        )
    }
}

// ---- Before kickoff, by who is looking (preKickoffView): a 5-a-side team, six players in the pool ----

private val callUpSamplePlayers = listOf(
    Player("c1", "c1", "Ana", "Costa", LocalDate(2011, 5, 2), shirtNumber = 1, active = true, position = PlayerPosition.GOALKEEPER),
    Player("c2", "c1", "Rui", "Perestrelo", LocalDate(2011, 1, 9), shirtNumber = 4, active = true, position = PlayerPosition.DEFENDER),
    Player("c3", "c1", "Tomás", "Bragança", LocalDate(2011, 3, 12), shirtNumber = 10, active = true, position = PlayerPosition.MIDFIELD),
    Player("c4", "c1", "Duarte", "Nabais", LocalDate(2011, 7, 30), shirtNumber = 7, active = true, position = PlayerPosition.WINGER),
    Player("c5", "c1", "Beatriz", "Almeida", LocalDate(2011, 9, 18), shirtNumber = 9, active = true, position = PlayerPosition.STRIKER),
    Player("c6", "c1", "Xavier", "Boaventura", LocalDate(2011, 8, 4), active = true)
)

/**
 * [saved] players already called up (5 closes the call-up); [teamSet] fills the starting team with
 * them; [canManageCallUps] / [canManageLiveMatch] the viewer's rights.
 */
private fun callUpSample(saved: Int, canManageCallUps: Boolean, canManageLiveMatch: Boolean, teamSet: Boolean = false): MatchDetails {
    val base = sampleDetails(MatchStatus.SCHEDULED, canManage = canManageCallUps)
    return base.copy(
        team = base.team.copy(teamSize = 5),
        match = base.match.copy(teamSize = 5),
        callUps = callUpSamplePlayers.take(saved).mapIndexed { slot, it ->
            val pitchSlot = slot.takeIf { teamSet }
            MatchCallUpWithPlayer(MatchCallUp(id = "cu-${it.id}", matchId = "m1", playerId = it.id, status = CallUpStatus.CALLED_UP, pitchSlot = pitchSlot), it)
        },
        poolPlayers = callUpSamplePlayers.drop(saved),
        canManageCallUps = canManageCallUps,
        canManageLiveMatch = canManageLiveMatch
    )
}

@Composable
private fun CallUpCasePreview(state: MatchDetailsUiState.Idle) {
    SquadcallTheme {
        MatchDetailsContent(
            uiState = state,
            onNavigateBack = {}, onRetry = {}, onEditMatch = {}, onDeleteMatch = {}, onEnterLiveMatch = {}, onOpenReport = {}
        )
    }
}

/** Can call up, no call-up yet: the message and Call up. */
@Preview
@Composable
private fun CallUpNotMadePreview() =
    CallUpCasePreview(MatchDetailsUiState.Idle(callUpSample(saved = 0, canManageCallUps = true, canManageLiveMatch = true)))

/** The call-up closed, no starting team yet: its players, Edit and Set starting team. */
@Preview
@Composable
private fun CallUpClosedPreview() =
    CallUpCasePreview(MatchDetailsUiState.Idle(callUpSample(saved = 5, canManageCallUps = true, canManageLiveMatch = true)))

/** The starting team saved: View starting team. */
@Preview
@Composable
private fun CallUpTeamSetPreview() =
    CallUpCasePreview(MatchDetailsUiState.Idle(callUpSample(saved = 5, canManageCallUps = true, canManageLiveMatch = true, teamSet = true)))

/** Wide: Details and the call-up side by side, the button on the right. */
@Preview(widthDp = 900, heightDp = 700)
@Composable
private fun CallUpClosedWidePreview() =
    CallUpCasePreview(MatchDetailsUiState.Idle(callUpSample(saved = 5, canManageCallUps = true, canManageLiveMatch = true)))

/** Can start the game but not call up, and the call-up isn't made: the message, no button. */
@Preview
@Composable
private fun CallUpNotMadeForStarterPreview() =
    CallUpCasePreview(MatchDetailsUiState.Idle(callUpSample(saved = 2, canManageCallUps = false, canManageLiveMatch = true)))

/** View only, the call-up closed: its players, read-only, and no button. */
@Preview
@Composable
private fun CallUpViewerPreview() =
    CallUpCasePreview(MatchDetailsUiState.Idle(callUpSample(saved = 5, canManageCallUps = false, canManageLiveMatch = false)))
