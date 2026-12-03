package com.sportssoftw.squadcall.presentation.ui.livematch

import com.sportssoftw.squadcall.presentation.ui.components.ourSideLogoUrl
import com.sportssoftw.squadcall.presentation.ui.components.safeBottomPadding
import com.sportssoftw.squadcall.presentation.ui.components.safeTopPadding
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import squadcall.app.shared.generated.resources.msg_live_reconnecting
import androidx.lifecycle.compose.LifecycleStartEffect
import com.sportssoftw.squadcall.presentation.ui.components.isLandscapeLayout
import com.sportssoftw.squadcall.model.ourSideFirst
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.datetime.LocalDate
import kotlin.time.Duration
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import com.sportssoftw.squadcall.model.CallUpStatus
import com.sportssoftw.squadcall.model.MatchCallUp
import com.sportssoftw.squadcall.model.PlayerPosition
import com.sportssoftw.squadcall.model.SeasonType
import com.sportssoftw.squadcall.model.Season
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.presentation.ui.theme.OnDarkSurface
import com.sportssoftw.squadcall.presentation.navigation.collectSettledState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchCallUpWithPlayer
import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.MatchReportStatus
import com.sportssoftw.squadcall.model.MatchReportSummary
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.elapsedMatchSeconds
import com.sportssoftw.squadcall.model.formationText
import com.sportssoftw.squadcall.model.pitchSpot
import androidx.compose.runtime.saveable.rememberSaveable
import com.sportssoftw.squadcall.presentation.ui.components.ClubLogo
import com.sportssoftw.squadcall.presentation.ui.components.ConfirmDialog
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import com.sportssoftw.squadcall.presentation.ui.components.labelRes
import squadcall.app.shared.generated.resources.*
import androidx.compose.material3.OutlinedButton
import com.sportssoftw.squadcall.presentation.ui.components.shortDateLabel
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.ui.theme.SectionBorderColor
import com.sportssoftw.squadcall.presentation.ui.theme.ClubChrome
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.SectionCard
import com.sportssoftw.squadcall.presentation.ui.matchdetails.whenLabel
import com.sportssoftw.squadcall.presentation.ui.matchdetails.matchSubtitle
import com.sportssoftw.squadcall.presentation.ui.matchdetails.SectionHeader
import com.sportssoftw.squadcall.presentation.ui.matchdetails.MatchReportCard
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock
import kotlin.time.Instant

private val CardShape = RoundedCornerShape(16.dp)
private val LiveRed = Color(0xFFC0392B)
private val CardYellow = Color(0xFFF1C40F)
// 45 is the standard 11-a-side half from the older age groups up.
private val HALF_LENGTH_OPTIONS = listOf(20, 25, 30, 40, 45)

/**
 * The touchline tool: the pitch before kickoff (placing the starters), the live pitch/squad/events
 * console, and the full-time summary, all in one dark screen (design canvas artboard "16" and the
 * "Squadcall Pitch View" canvas, see AI_GUIDELINES.md "UI Design Reference"). Which layout renders is
 * driven entirely by `details.match.status`.
 *
 * Everything can be done by tapping; on the pitch, holding a player and dragging is a faster way to
 * place, substitute or swap them (PitchView.kt). The running clock and which half is "current" are derived from the match's persisted
 * kickoffAt/secondHalfStartedAt timestamps (see elapsedMatchSeconds below), so they're correct even
 * after leaving and reopening the screen mid-match. Everything that matters for the record (score,
 * events, status, kickoff/second-half timestamps) is server-authoritative.
 */
@Composable
fun LiveMatchScreen(
    matchId: String,
    onNavigateBack: () -> Unit,
    // The full-time summary's "Fill in the match report" (design 36e).
    onOpenReport: (matchId: String, edit: Boolean) -> Unit = { _, _ -> },
    viewModel: LiveMatchViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val uiState = viewModel.state.collectSettledState()

        LaunchedEffect(matchId) { viewModel.load(matchId) }
        // The live socket only while the app is on screen; on return it reopens and catches up.
        LifecycleStartEffect(viewModel) {
            viewModel.onForeground()
            onStopOrDispose { viewModel.onBackground() }
        }

        // Insets are handled by hand below (ConsoleHeader's safeTopPadding, the bottom action bars'
        // safeBottomPadding, which also keep clear of the camera cutout lying down) since the header/bottom bar are plain content, not Scaffold's topBar/
        // bottomBar slots. Scaffold's own default contentWindowInsets would apply the same system-bar
        // insets a second time on top of those -- pushing the header down and the bottom button up.
        // Full time is in the app's light look (SummaryContent), out of the dark console.
        val summary = (uiState as? LiveMatchUiState.Idle)?.takeIf { it.details.match.status.isOver() }
        if (summary != null) {
            SummaryContent(summary, onNavigateBack, onOpenReport)
            return@SquadcallClubTheme
        }
        // The console is dark whatever the club: a club's colour is lifted to read on it (ClubPalette).
        OnDarkSurface {
            Scaffold(containerColor = DeepCarbon, contentWindowInsets = WindowInsets(0)) { paddingValues ->
                Box(Modifier.fillMaxSize().padding(paddingValues).background(DeepCarbon)) {
                    when (val state = uiState) {
                        is LiveMatchUiState.Loading -> LoadingBody()
                        is LiveMatchUiState.Error -> ErrorBody(state.message, onNavigateBack)
                        is LiveMatchUiState.Idle -> IdleBody(state, viewModel, onNavigateBack, onOpenReport)
                    }
                }
            }
        }
    }
}

/** The live socket is down and reopening: what's shown may be behind until it's back. */
@Composable
private fun ReconnectingLine(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        CircularProgressIndicator(Modifier.size(12.dp), color = Color.White.copy(alpha = 0.7f), strokeWidth = 1.5.dp)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.msg_live_reconnecting), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun LoadingBody() {
    // No bar while the game opens either: the console has none (system back leaves).
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = PitchGreen)
    }
}

@Composable
private fun ErrorBody(message: String, onNavigateBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ConsoleHeader(title = stringResource(Res.string.title_live_match), subtitle = null, onNavigateBack = onNavigateBack)
        Box(Modifier.fillMaxSize().screenContentPadding(), contentAlignment = Alignment.Center) {
            Text(message, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center)
        }
    }
}

private fun MatchStatus.isOver() = this == MatchStatus.FINISHED || this == MatchStatus.CANCELLED

@Composable
private fun IdleBody(state: LiveMatchUiState.Idle, actions: LiveMatchActions, onNavigateBack: () -> Unit, onOpenReport: (String, Boolean) -> Unit) {
    when (state.details.match.status) {
        MatchStatus.SCHEDULED -> PreKickoffContent(state, actions, onNavigateBack)
        MatchStatus.LIVE, MatchStatus.HALF_TIME -> LiveConsoleContent(state, actions, onNavigateBack)
        MatchStatus.FINISHED, MatchStatus.CANCELLED -> SummaryContent(state, onNavigateBack, onOpenReport)
    }
}

// ---------------------------------------------------------------------------------------------
// Header shared by every phase
// ---------------------------------------------------------------------------------------------

@Composable
private fun ConsoleHeader(
    title: String,
    subtitle: String?,
    onNavigateBack: () -> Unit,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        Modifier.fillMaxWidth().safeTopPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onNavigateBack) {
            Icon(
                painter = painterResource(Res.drawable.ic_back),
                contentDescription = stringResource(Res.string.label_back),
                tint = Color.White
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            subtitle?.let {
                Text(it, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
            }
        }
        trailing()
    }
}

// ---------------------------------------------------------------------------------------------
// Pre-kickoff: placing the starters on the pitch (the live pitch view)
// ---------------------------------------------------------------------------------------------

private sealed class PreKickoffSheet {
    data class WhoPlaysHere(val slot: Int) : PreKickoffSheet()
    data class SlotOptions(val slot: Int, val player: Player) : PreKickoffSheet()
    // A bench player tapped with every position taken: who they replace.
    data class ReplaceOnPitch(val player: Player) : PreKickoffSheet()
    data object Formation : PreKickoffSheet()
}

/**
 * Before kickoff the console opens straight on the pitch, every position empty. Tapping one picks a
 * called-up player for it; holding a player drags them to another position or back to the bench. Each
 * change is saved and shown on every device at once. Kick-off unlocks once every position is filled;
 * Save, beside it, leaves with the starting team kept, to kick off later (on once the pitch differs
 * from how it opened). A player taken out of the
 * call-up meanwhile leaves their position empty (their call-up, and its position, is gone).
 */
@Composable
private fun PreKickoffContent(state: LiveMatchUiState.Idle, actions: LiveMatchActions, onNavigateBack: () -> Unit) {
    val details = state.details
    val canManage = details.canManageLiveMatch
    val teamSize = details.teamSize
    val formation = details.formation()
    val formationText = formation.formationText()
    val playersById = remember(details.callUps) { details.callUps.associate { it.callUp.playerId to it.player } }
    val slotIds = details.storedSlots()
    val slots = slotIds.mapNotNull { (slot, id) -> playersById[id]?.let { slot to it } }.toMap()
    val bench = details.callUps.map { it.player }.filter { it.id !in slotIds.values }.sortedByPosition()
    val remaining = teamSize - slots.size

    var halfLength by rememberSaveable { mutableStateOf(30) }
    var sheet by remember { mutableStateOf<PreKickoffSheet?>(null) }
    var flipped by rememberSaveable { mutableStateOf(false) }
    val editable = canManage && !state.isSubmitting
    fun save(next: Map<Int, String>) = actions.onSetLineup(formationText, next)

    val onDrop: (PitchDropKey, PitchDropKey?) -> Unit = { from, to ->
        when {
            from is PitchDropKey.Bench && to is PitchDropKey.Slot -> save(slotIds.placed(to.slot, from.playerId))
            from is PitchDropKey.Slot && to is PitchDropKey.Slot -> save(slotIds.swapped(from.slot, to.slot))
            from is PitchDropKey.Slot && to is PitchDropKey.Bench -> save(slotIds.placed(from.slot, to.playerId))
            from is PitchDropKey.Slot && to == PitchDropKey.BenchArea -> save(slotIds - from.slot)
            else -> Unit
        }
    }

    // The two sides, home first as on the scoreboard (ours first on neutral ground), and the kickoff time.
    val ourFirst = details.match.venue.ourSideFirst()
    val ours = ScoreSide(details.team.name, ourSideLogoUrl(details.ageGroup.logoUrl, details.clubLogoUrl), 0)
    val theirs = ScoreSide(details.opponent.shortName ?: details.opponent.name, details.opponent.logoUrl, 0)
    val kickoff = details.match.dateTime.toLocalDateTime(TimeZone.currentSystemDefault())
    val kickoffLabel = "${shortDateLabel(kickoff.date)} · ${kickoff.hour.toString().padStart(2, '0')}:${kickoff.minute.toString().padStart(2, '0')}"
    val matchup: @Composable (Modifier, Boolean) -> Unit = { modifier, stacked ->
        MatchupCard(if (ourFirst) ours else theirs, if (ourFirst) theirs else ours, kickoffLabel, stacked, modifier)
    }

    // Save (keeps the starting team and leaves; every change is already sent as it's made) beside Kick
    // off, which needs every position filled. Lying down they're one over the other.
    val kickOffBar: @Composable (Modifier, Boolean) -> Unit = { modifier, stacked ->
        Column(modifier) {
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
            }
            if (canManage) {
                val save: @Composable (Modifier) -> Unit = { m ->
                    OutlinedButton(
                        onClick = { actions.onSaveLineup(onNavigateBack) },
                        // Nothing to keep until the pitch differs from how it opened.
                        enabled = state.lineupChanged && !state.isSubmitting,
                        modifier = m.height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = if (state.lineupChanged && !state.isSubmitting) 0.5f else 0.2f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.4f))
                    ) {
                        Text(stringResource(Res.string.btn_save_lineup).uppercase(), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold), maxLines = 1)
                    }
                }
                val kickOff: @Composable (Modifier) -> Unit = { m ->
                    Button(
                        onClick = { actions.onKickOff(halfLength) },
                        enabled = remaining == 0 && !state.isSubmitting,
                        modifier = m.height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PitchGreen,
                            contentColor = Color.White,
                            disabledContainerColor = CarbonGray,
                            disabledContentColor = Color.White.copy(alpha = 0.4f)
                        )
                    ) {
                        if (state.isSubmitting) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp))
                        } else {
                            Text(stringResource(Res.string.btn_kick_off).uppercase(), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold), maxLines = 1)
                        }
                    }
                }
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        kickOff(Modifier.fillMaxWidth())
                        save(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        save(Modifier.weight(1f))
                        kickOff(Modifier.weight(1f))
                    }
                }
            } else {
                Text(
                    stringResource(Res.string.msg_live_match_read_only),
                    color = Color.White.copy(alpha = 0.5f),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = isLandscapeLayout
        // No app bar: the matchup sits at the top (system back leaves the screen).
        Column(Modifier.fillMaxSize().safeTopPadding().padding(top = 8.dp)) {
            if (!landscape) matchup(Modifier.padding(horizontal = ScreenPadding.Horizontal).padding(bottom = 8.dp), false)
            if (details.callUps.isEmpty()) {
                Text(
                    stringResource(Res.string.msg_no_callups),
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    textAlign = TextAlign.Center
                )
            }
            PitchPanel(
                formation = formation,
                sport = details.match.sport,
                slots = slots,
                bench = bench,
                sentOff = emptyList(),
                tokenInfo = { PitchTokenInfo() },
                horizontal = landscape,
                // The pitch faces the scoreboard: our goal on our side of it (home first, or ours on neutral ground).
                ourGoalAtStart = ourFirst != flipped,
                dragEnabled = editable,
                onSlotTap = if (editable) {
                    { slot, player -> sheet = if (player == null) PreKickoffSheet.WhoPlaysHere(slot) else PreKickoffSheet.SlotOptions(slot, player) }
                } else null,
                // A bench player tapped goes into the first empty position; with none left, the coach
                // picks who they replace.
                onBenchTap = if (editable) {
                    { player ->
                        val free = slotIds.firstFreeSlot(teamSize)
                        if (free != null) save(slotIds.placed(free, player.id)) else sheet = PreKickoffSheet.ReplaceOnPitch(player)
                    }
                } else null,
                onDrop = onDrop,
                formationLabel = formationText,
                onFormationClick = if (editable) { { sheet = PreKickoffSheet.Formation } } else null,
                onFlip = if (landscape) { { flipped = !flipped } } else null,
                besideKeeper = { HalfLengthChip(halfLength, HALF_LENGTH_OPTIONS, enabled = canManage) { halfLength = it } },
                modifier = Modifier.weight(1f).fillMaxWidth().then(if (landscape) Modifier.padding(horizontal = 16.dp, vertical = 8.dp) else Modifier),
                // Lying down, the column beside the pitch: the matchup on top, the buttons at the bottom.
                footer = if (landscape) {
                    {
                        matchup(Modifier, true)
                        Spacer(Modifier.weight(1f))
                        kickOffBar(Modifier.fillMaxWidth().safeBottomPadding(), true)
                    }
                } else null
            )
            if (!landscape) {
                kickOffBar(Modifier.fillMaxWidth().safeBottomPadding().padding(horizontal = ScreenPadding.Horizontal, vertical = 16.dp), false)
            }
        }
    }

    when (val s = sheet) {
        is PreKickoffSheet.WhoPlaysHere -> PitchPickSheet(
            title = stringResource(Res.string.lm_who_plays_here),
            subtitle = zoneLabel(pitchSpot(formation, s.slot).zone),
            sections = listOf(PitchPickSection(null, bench.map { p -> PitchPickRow(pickLabel(p), p) { save(slotIds.placed(s.slot, p.id)); sheet = null } })),
            emptyText = stringResource(Res.string.lm_everyone_placed),
            onDismiss = { sheet = null }
        )
        is PreKickoffSheet.SlotOptions -> PitchPickSheet(
            title = "${s.player.firstName} ${s.player.lastName}",
            subtitle = listOfNotNull(s.player.shirtNumber?.let { "#$it" }, zoneLabel(pitchSpot(formation, s.slot).zone)).joinToString(" · "),
            player = s.player,
            sections = listOf(
                PitchPickSection(null, listOf(PitchPickRow(stringResource(Res.string.lm_take_off_pitch)) { save(slotIds - s.slot); sheet = null })),
                PitchPickSection(stringResource(Res.string.lm_put_in_instead), bench.map { p -> PitchPickRow(pickLabel(p), p) { save(slotIds.placed(s.slot, p.id)); sheet = null } }),
                PitchPickSection(
                    stringResource(Res.string.lm_swap_with),
                    slots.filterKeys { it != s.slot }.entries.sortedBy { it.key }.map { (slot, p) -> PitchPickRow(pickLabel(p), p) { save(slotIds.swapped(s.slot, slot)); sheet = null } }
                )
            ),
            emptyText = null,
            onDismiss = { sheet = null }
        )
        is PreKickoffSheet.ReplaceOnPitch -> PitchPickSheet(
            title = "${s.player.firstName} ${s.player.lastName}",
            subtitle = listOfNotNull(s.player.shirtNumber?.let { "#$it" }, s.player.position?.let { stringResource(it.labelRes()) }).joinToString(" · ").ifEmpty { null },
            player = s.player,
            sections = listOf(
                PitchPickSection(
                    stringResource(Res.string.lm_comes_in_for),
                    slots.entries.sortedBy { it.key }.map { (slot, p) -> PitchPickRow(pickLabel(p), p) { save(slotIds.placed(slot, s.player.id)); sheet = null } }
                )
            ),
            emptyText = null,
            onDismiss = { sheet = null }
        )
        // Before kickoff the team size can change too (not once the game is on): the positions
        // past the new count empty.
        PreKickoffSheet.Formation -> FormationSheet(
            formationText, teamSize,
            onApply = { f, size ->
                if (size == teamSize) actions.onSetLineup(f, slotIds) else actions.onSetLineup(f, slotIds.filterKeys { it < size }, size)
                sheet = null
            },
            onDismiss = { sheet = null },
            teamSizes = details.teamSizeOptions
        )
        null -> Unit
    }
}

// elapsedMatchSeconds(match, now) itself now lives in common/model/Models.kt -- shared with MatchRow's
// club Matches list badge so the two can never disagree (see that function's own doc comment).

/** The running match clock, e.g. 1502 seconds -> "25:02". */
private fun formatMatchClock(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
}

// ---------------------------------------------------------------------------------------------
// Live console (design 16A "is live")
// ---------------------------------------------------------------------------------------------

private sealed class ActionSheet {
    data class PlayerActions(val row: SquadPlayerRow, val onPitch: Boolean) : ActionSheet()
    // Step 2 of a substitution (design 36b): the candidates, with their minutes.
    data class PickComingOn(val outgoing: Player) : ActionSheet()
    data class PickGoingOff(val incoming: Player) : ActionSheet()
    // Step 2 of logging a goal: who assisted it (optional). [minute] is fixed when Goal was tapped.
    data class PickAssist(val scorerId: String, val scorerName: String, val minute: Int) : ActionSheet()
    // The pitch view: a player swapping places, or someone moving into an empty position.
    data class ChangePosition(val player: Player) : ActionSheet()
    data class MoveHere(val slot: Int) : ActionSheet()
    // A side's sheet, from its score, crest or name on the scoreboard: a goal and corners; the opponent's fouls too.
    data class TeamActions(val name: String, val logoUrl: String?, val isOpponent: Boolean) : ActionSheet()
}

/** The pitch as it stands, for the sheets that rearrange it. */
private class LivePitch(val formation: List<Int>, val slots: Map<Int, String>, val players: Map<String, Player>, val save: (Map<Int, String>) -> Unit)

/** "25+2'" / "25'": where the first half ended, against its nominal length. */
private fun firstHalfLabel(halfLength: Int, endMinute: Int): String =
    if (endMinute > halfLength) "$halfLength+${endMinute - halfLength}'" else "$endMinute'"

/** Who manages the game, for someone else who may, with Take over: beside it, or under it when [stacked]. */
@Composable
private fun TakeOverRow(managerName: String?, enabled: Boolean, stacked: Boolean, onTakeOver: () -> Unit) {
    val text: @Composable (Modifier) -> Unit = { m ->
        Text(
            if (managerName != null) stringResource(Res.string.lm_managed_by, managerName) else stringResource(Res.string.lm_managed_by_someone),
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodyMedium,
            modifier = m
        )
    }
    val button: @Composable (Modifier) -> Unit = { m ->
        OutlinedButton(
            onClick = onTakeOver,
            enabled = enabled,
            modifier = m,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) { Text(stringResource(Res.string.btn_take_over), fontWeight = FontWeight.Bold) }
    }
    if (stacked) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            text(Modifier)
            button(Modifier.fillMaxWidth().height(46.dp))
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            text(Modifier.weight(1f))
            button(Modifier.height(46.dp))
        }
    }
}

@Composable
private fun LiveConsoleContent(state: LiveMatchUiState.Idle, actions: LiveMatchActions, onNavigateBack: () -> Unit) {
    val details = state.details
    // During the game only the person managing it acts; anyone else with the permission watches and
    // can take it over (MatchDetails.liveManagedByOther).
    val canManage = details.canManageLiveMatch && !details.liveManagedByOther
    val canTakeOver = details.canManageLiveMatch && details.liveManagedByOther
    val status = details.match.status

    // The clock is derived from the match's persisted kickoffAt/secondHalfStartedAt timestamps (see
    // elapsedMatchSeconds), not a local counter -- so it survives leaving and returning to this screen
    // and is correct regardless of the device's timezone (Instant arithmetic is absolute). `tick`
    // exists only to force a recomposition every second; it isn't itself the clock.
    val isSecondHalf = details.match.secondHalfStartedAt != null
    var showClockSheet by remember { mutableStateOf(false) }
    var showHalfTimeConfirm by remember { mutableStateOf(false) }
    var showFullTimeConfirm by remember { mutableStateOf(false) }
    var showTakeOverConfirm by remember { mutableStateOf(false) }
    var actionSheet by remember { mutableStateOf<ActionSheet?>(null) }
    var deletingEvent by remember { mutableStateOf<DisplayEvent?>(null) }
    var tick by remember { mutableStateOf(0) }
    val isPaused = details.match.pausedAt != null

    // Keeps ticking (recomposing) throughout LIVE, paused or not -- elapsedMatchSeconds itself freezes
    // the value while match.pausedAt is set, so a wasted tick just recomputes the same frozen number
    // rather than needing its own separate on/off condition here.
    LaunchedEffect(status) {
        if (status == MatchStatus.LIVE) {
            while (true) {
                delay(1_000)
                tick++
            }
        }
    }
    // The confirmation line under the share (a substitution, a clock correction) fades after a while.
    LaunchedEffect(state.flash) {
        if (state.flash != null) {
            delay(5_000)
            actions.clearFlash()
        }
    }

    // A clock correction is server-persisted (onSetMinute) -- once applied, this recomputes straight
    // from the corrected details.match like any other change.
    // Counted on the server's clock (see LiveMatchViewModel.clockOffset), since every match timestamp is the server's.
    val clockOffset by actions.clockOffset.collectAsStateWithLifecycle()
    val displaySeconds = remember(tick, details.match, clockOffset) {
        elapsedMatchSeconds(details.match, Clock.System.now() + clockOffset)
    }
    val displayMinute = displaySeconds / 60
    val halfLength = details.match.halfLengthMinutes ?: 0
    val liveMinute = if (status == MatchStatus.LIVE) displayMinute else null

    // Minutes are recomputed every whole minute (and on any event or clock change), not every tick.
    val minutes = remember(details, state.events, liveMinute) { squadMinutes(details, state.events, liveMinute) }
    val squad = remember(details, state.events, minutes) { deriveSquad(details, state.events, minutes) }
    val displayEvents = remember(state.events) { buildDisplayEvents(state.events) }
    val playersById = remember(details) { details.callUps.associate { it.callUp.playerId to it.player } }

    // The pitch view: who stands where now, after the substitutions and red cards since it was arranged.
    val formation = details.formation()
    val formationText = formation.formationText()
    val onPitchIds = remember(squad) { squad.onPitch.map { it.player.id }.toSet() }
    val currentSlotIds = remember(details, state.events, onPitchIds) { details.currentSlots(state.events, onPitchIds) }
    val livePitch = LivePitch(formation, currentSlotIds, playersById) { actions.onSetLineup(formationText, it) }
    var flipped by rememberSaveable { mutableStateOf(false) }
    var showFormationSheet by remember { mutableStateOf(false) }

    val oneHalf = details.match.halves == 1
    val halfLabel = when {
        oneHalf -> stringResource(Res.string.lm_one_period)
        isSecondHalf -> stringResource(Res.string.label_second_half).uppercase()
        else -> stringResource(Res.string.label_first_half).uppercase()
    }
    // Stoppage time: how far the clock is past the end of the current half ("1ST HALF · +2").
    val stoppage = displayMinute - (if (isSecondHalf) halfLength * 2 else halfLength)
    val clockLabel = when {
        isPaused -> stringResource(Res.string.label_paused_badge).uppercase()
        halfLength > 0 && stoppage > 0 -> "$halfLabel · +$stoppage"
        else -> halfLabel
    }
    val firstHalfEnd = details.match.firstHalfEndMinute ?: halfLength
    val flashText = when (val f = state.flash) {
        is LiveFlash.Substitution -> stringResource(
            Res.string.lm_sub_done,
            mins(f.minute),
            playersById[f.inPlayerId]?.let { "${it.firstName} ${it.lastName}" } ?: "-",
            playersById[f.outPlayerId]?.let { "${it.firstName} ${it.lastName}" } ?: "-"
        )
        is LiveFlash.ClockSet -> stringResource(Res.string.lm_clock_set, f.minute)
        null -> null
    }

    val scoreEnabled = canManage && status == MatchStatus.LIVE && !isPaused && !state.isSubmitting
    // The scoreboard (design "Squadcall Pitch View"): home first, as football reads it, our club first
    // on neutral ground. A side's score, crest or name opens its sheet, where Goal logs one for it.
    val ourFirst = details.match.venue.ourSideFirst()
    val ourName = details.team.name
    val ourLogoUrl = ourSideLogoUrl(details.ageGroup.logoUrl, details.clubLogoUrl)
    val theirName = details.opponent.shortName ?: details.opponent.name
    val ours = ScoreSide(
        ourName, ourLogoUrl, state.score.ourScore,
        if (scoreEnabled) { { actionSheet = ActionSheet.TeamActions(ourName, ourLogoUrl, isOpponent = false) } } else null
    )
    val theirs = ScoreSide(
        theirName, details.opponent.logoUrl, state.score.opponentScore,
        if (scoreEnabled) { { actionSheet = ActionSheet.TeamActions(theirName, details.opponent.logoUrl, isOpponent = true) } } else null
    )
    val home = if (ourFirst) ours else theirs
    val away = if (ourFirst) theirs else ours
    val clock = ClockState(
        clock = formatMatchClock(displaySeconds),
        label = clockLabel,
        paused = isPaused,
        // At half time there's nothing to pause or correct (36c).
        halfTimeNote = if (status == MatchStatus.HALF_TIME) stringResource(Res.string.lm_half_time_sub, firstHalfLabel(halfLength, firstHalfEnd)) else null,
        onClockClick = if (canManage && !state.isSubmitting) { { showClockSheet = true } } else null,
        onPauseToggle = if (canManage && status == MatchStatus.LIVE) { { if (!state.isSubmitting) { if (isPaused) actions.onResumeClock() else actions.onPauseClock() } } } else null
    )
    val tabs: @Composable (Modifier) -> Unit = { modifier ->
        ConsoleTabs(
            listOf(
                stringResource(Res.string.tab_pitch) to null,
                stringResource(Res.string.tab_squad) to null,
                // No count: a goal with its assist is two events but one line.
                stringResource(Res.string.lm_tab_events) to null
            ),
            selected = state.selectedTab.ordinal,
            onSelect = { actions.onTabSelected(LiveMatchTab.entries[it]) },
            modifier = modifier
        )
    }
    val tabContent: @Composable (sideBySide: Boolean) -> Unit = { sideBySide ->
        when (state.selectedTab) {
            LiveMatchTab.PITCH -> {
                val rowsById = (squad.onPitch + squad.bench + squad.sentOff).associateBy { it.player.id }
                val editable = canManage && !state.isSubmitting
                // Dragging: a bench player onto someone on the pitch (or the other way round) is a
                // substitution, the player coming on taking that position; two on the pitch swap places;
                // someone on the pitch dropped on the bench asks who comes on.
                val onDrop: (PitchDropKey, PitchDropKey?) -> Unit = { from, to ->
                    when {
                        from is PitchDropKey.Bench && to is PitchDropKey.Slot ->
                            currentSlotIds[to.slot]?.let { out -> actions.onSubstitute(out, from.playerId, displayMinute) }
                        from is PitchDropKey.Slot && to is PitchDropKey.Slot ->
                            actions.onSetLineup(formationText, currentSlotIds.swapped(from.slot, to.slot))
                        from is PitchDropKey.Slot && to is PitchDropKey.Bench ->
                            currentSlotIds[from.slot]?.let { out -> actions.onSubstitute(out, to.playerId, displayMinute) }
                        from is PitchDropKey.Slot && to == PitchDropKey.BenchArea ->
                            currentSlotIds[from.slot]?.let { playersById[it] }?.let { actionSheet = ActionSheet.PickComingOn(it) }
                        else -> Unit
                    }
                }
                PitchPanel(
                    formation = formation,
                    sport = details.match.sport,
                    slots = currentSlotIds.mapNotNull { (slot, id) -> playersById[id]?.let { slot to it } }.toMap(),
                    bench = squad.bench.map { it.player }.sortedByPosition(),
                    sentOff = squad.sentOff.map { it.player },
                    tokenInfo = { p -> PitchTokenInfo(minutesFraction = if (minutes.showShare) minutes.barFraction(p.id) else null, booked = rowsById[p.id]?.hasYellow == true) },
                    horizontal = sideBySide,
                    ourGoalAtStart = details.match.venue.ourSideFirst() != flipped,
                    dragEnabled = editable,
                    onSlotTap = if (canManage) {
                        { slot, player ->
                            actionSheet = when {
                                player != null -> rowsById[player.id]?.let { ActionSheet.PlayerActions(it, onPitch = true) }
                                // An empty position (after a red card): someone on the pitch can move into it.
                                else -> ActionSheet.MoveHere(slot)
                            }
                        }
                    } else null,
                    // A bench player can only come on, so tapping one goes straight to "who goes off?".
                    onBenchTap = if (canManage) { { player -> actionSheet = ActionSheet.PickGoingOff(player) } } else null,
                    onDrop = onDrop,
                    formationLabel = formationText,
                    onFormationClick = if (editable) { { showFormationSheet = true } } else null,
                    onFlip = if (sideBySide) { { flipped = !flipped } } else null,
                    modifier = Modifier.fillMaxSize().padding(top = 4.dp)
                )
            }
            LiveMatchTab.SQUAD -> SquadMinutesTab(
                squad = squad,
                minutes = minutes,
                isPaused = isPaused,
                isHalfTime = status == MatchStatus.HALF_TIME,
                firstHalfLabel = firstHalfLabel(halfLength, firstHalfEnd),
                flash = flashText,
                canManage = canManage,
                sideBySide = sideBySide
            ) { row, onPitch ->
                // A bench player can only come on, so tapping one goes straight to "who goes off?".
                actionSheet = if (onPitch) ActionSheet.PlayerActions(row, true) else ActionSheet.PickGoingOff(row.player)
            }
            LiveMatchTab.EVENTS -> EventsTab(displayEvents, details, onDeleteRequest = if (canManage) { { deletingEvent = it } } else null)
        }
    }
    // Half time / Full time (or Start 2nd half): side by side upright, stacked under the scoreboard lying down.
    val actionBar: @Composable (Modifier, Boolean) -> Unit = { modifier, stacked ->
        val buttons = buildList<@Composable (Modifier) -> Unit> {
            if (status == MatchStatus.HALF_TIME) {
                // Half time: the only way on is the second half.
                add { m ->
                    Button(
                        onClick = { actions.onResumeSecondHalf() },
                        enabled = !state.isSubmitting,
                        modifier = m,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PitchGreen, contentColor = Color.White)
                    ) { Text(stringResource(Res.string.btn_start_second_half), fontWeight = FontWeight.Bold) }
                }
            } else {
                // There's no second interval: once the second half has started, only Full time.
                // One-half matches have no interval at all.
                if (!isSecondHalf && !oneHalf) {
                    add { m ->
                        OutlinedButton(
                            onClick = { showHalfTimeConfirm = true },
                            enabled = !state.isSubmitting,
                            modifier = m,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                        ) { Text(stringResource(Res.string.btn_half_time), fontWeight = FontWeight.Bold) }
                    }
                }
                add { m ->
                    OutlinedButton(
                        onClick = { showFullTimeConfirm = true },
                        enabled = !state.isSubmitting,
                        modifier = m,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, LiveRed),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveRed)
                    ) { Text(stringResource(Res.string.btn_full_time), fontWeight = FontWeight.Bold) }
                }
            }
        }
        Column(modifier) {
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
            }
            if (canTakeOver) {
                TakeOverRow(details.liveManagerName, enabled = !state.isSubmitting, stacked = stacked) { showTakeOverConfirm = true }
            }
            if (canManage) {
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        buttons.forEach { it(Modifier.fillMaxWidth().height(46.dp)) }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        buttons.forEach { it(Modifier.weight(1f).height(52.dp)) }
                    }
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = isLandscapeLayout
        if (landscape) {
            // Lying down (the developer's layout, 2026-10-23): on the left the tabs, then the tab (the
            // pitch with the bench under it); on the right the scoreboard as a column -- the clock on
            // top, home over away -- with the match buttons under it. No back button: system back.
            Row(
                Modifier.fillMaxSize().safeDrawingPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    tabs(Modifier.fillMaxWidth())
                    Box(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) { tabContent(true) }
                }
                Column(Modifier.width(260.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ScoreboardColumn(home, away, clock)
                    if (state.reconnecting) ReconnectingLine(Modifier.fillMaxWidth())
                    actionBar(Modifier.fillMaxWidth(), true)
                }
            }
        } else {
            // No app bar: the scoreboard sits at the top (system back leaves the screen).
            Column(Modifier.fillMaxSize().safeTopPadding().padding(top = 8.dp)) {
                ScoreboardCard(home, away, clock, Modifier.padding(horizontal = ScreenPadding.Horizontal))
                if (state.reconnecting) ReconnectingLine(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding.Horizontal, vertical = 4.dp))
                tabs(Modifier.padding(horizontal = ScreenPadding.Horizontal).padding(top = 2.dp))
                Box(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) { tabContent(false) }
                actionBar(Modifier.fillMaxWidth().safeBottomPadding().padding(horizontal = ScreenPadding.Horizontal, vertical = 16.dp), false)
            }
        }
    }

    if (showClockSheet) {
        ClockCorrectionSheet(
            initialMinute = displayMinute,
            isPaused = isPaused,
            onSave = {
                actions.onSetMinute(it)
                showClockSheet = false
            },
            onDismiss = { showClockSheet = false }
        )
    }
    if (showTakeOverConfirm) {
        val name = details.liveManagerName
        ConfirmDialog(
            title = stringResource(Res.string.msg_take_over_title),
            body = if (name != null) stringResource(Res.string.msg_take_over_body, name) else stringResource(Res.string.msg_take_over_body_someone),
            onConfirm = { showTakeOverConfirm = false; actions.onTakeOver() },
            onDismiss = { showTakeOverConfirm = false },
            confirmLabel = stringResource(Res.string.btn_take_over),
            destructive = false
        )
    }
    if (showHalfTimeConfirm) {
        ConfirmDialog(
            title = stringResource(Res.string.msg_confirm_half_time_title),
            body = stringResource(Res.string.msg_confirm_half_time_body),
            onConfirm = { showHalfTimeConfirm = false; actions.onHalfTime() },
            onDismiss = { showHalfTimeConfirm = false },
            destructive = false
        )
    }
    if (showFullTimeConfirm) {
        ConfirmDialog(
            title = stringResource(Res.string.msg_confirm_full_time_title),
            body = stringResource(Res.string.msg_confirm_full_time_body),
            onConfirm = { showFullTimeConfirm = false; actions.onFullTime() },
            onDismiss = { showFullTimeConfirm = false }
        )
    }
    deletingEvent?.let { de ->
        ConfirmDialog(
            title = stringResource(Res.string.msg_confirm_delete_event_title),
            body = stringResource(Res.string.msg_confirm_delete_event_body),
            onConfirm = {
                when (de) {
                    is DisplayEvent.Simple -> actions.onDeleteEvent(de.event.id)
                    is DisplayEvent.Substitution -> actions.onDeleteSubstitution(de.out.id, de.into.id)
                }
                deletingEvent = null
            },
            onDismiss = { deletingEvent = null }
        )
    }
    if (showFormationSheet) {
        // The players keep their position numbers: who stands where in the new shape is the coach's call.
        FormationSheet(formationText, details.teamSize, onApply = { f, _ -> actions.onSetLineup(f, currentSlotIds); showFormationSheet = false }, onDismiss = { showFormationSheet = false })
    }
    actionSheet?.let { sheet ->
        PlayerActionSheet(
            sheet = sheet,
            pitch = livePitch,
            squad = squad,
            minutes = minutes,
            minute = displayMinute,
            actions = actions,
            enabled = !state.isSubmitting,
            onDismiss = { actionSheet = null },
            onChangeSheet = { actionSheet = it }
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Tap-a-player action sheet
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerActionSheet(
    sheet: ActionSheet,
    pitch: LivePitch,
    squad: DerivedSquad,
    minutes: SquadMinutes,
    minute: Int,
    actions: LiveMatchActions,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onChangeSheet: (ActionSheet?) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = CarbonGray) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding.Horizontal, vertical = 8.dp).navigationBarsPadding()) {
            when (sheet) {
                is ActionSheet.PlayerActions -> {
                    val player = sheet.row.player
                    val name = "${player.firstName} ${player.lastName}"
                    // Design "Squadcall Pitch View": photo, name and "#10 · Midfield · 37' on the pitch", OK to close.
                    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        TokenPhoto(player, 44.dp, BorderStroke(2.dp, Color.White))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val detail = listOfNotNull(
                                player.shirtNumber?.let { "#$it" },
                                player.position?.let { stringResource(it.labelRes()) },
                                if (sheet.onPitch) stringResource(Res.string.lm_on_the_pitch_for, mins(minutes.minutes(player.id))) else null
                            ).joinToString(" · ")
                            if (detail.isNotEmpty()) Text(detail, color = Color.White.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = onDismiss) { Text(stringResource(Res.string.btn_ok), color = PitchGreen) }
                    }
                    if (sheet.onPitch) {
                        ActionTileRow {
                            // A goal goes on to an optional "who assisted?" step; assists are only logged
                            // that way, attached to their goal.
                            ActionTile(stringResource(Res.string.lm_action_goal), ActionTone.GOAL, enabled, Modifier.weight(1f)) {
                                onChangeSheet(ActionSheet.PickAssist(player.id, name, minute))
                            }
                            ActionTile(stringResource(Res.string.action_log_own_goal), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                actions.onLogEvent(EventType.OWN_GOAL, player.id, minute); onDismiss()
                            }
                        }
                        // Shots (MatchTallies.kt: each attempt once, with how it ended; a goal is already one).
                        ActionTileRow {
                            ActionTile(stringResource(Res.string.lm_action_shot), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                actions.onLogEvent(EventType.SHOT, player.id, minute); onDismiss()
                            }
                            ActionTile(stringResource(Res.string.lm_action_shot_on_goal), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                actions.onLogEvent(EventType.SHOT_ON_GOAL, player.id, minute); onDismiss()
                            }
                        }
                        ActionTileRow {
                            ActionTile(stringResource(Res.string.lm_action_foul), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                actions.onLogEvent(EventType.FOUL, player.id, minute); onDismiss()
                            }
                            ActionTile(stringResource(Res.string.lm_action_yellow), ActionTone.YELLOW, enabled, Modifier.weight(1f)) {
                                actions.onLogEvent(EventType.YELLOW_CARD, player.id, minute); onDismiss()
                            }
                            ActionTile(stringResource(Res.string.lm_action_red), ActionTone.RED, enabled, Modifier.weight(1f)) {
                                actions.onLogEvent(EventType.RED_CARD, player.id, minute); onDismiss()
                            }
                        }
                        if (squad.bench.isNotEmpty()) {
                            ActionTileRow {
                                ActionTile(stringResource(Res.string.lm_action_substitution), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                    onChangeSheet(ActionSheet.PickComingOn(player))
                                }
                            }
                        }
                        if (squad.onPitch.size > 1 || pitch.slots.size < pitch.formation.sum() + 1) {
                            ActionTileRow {
                                ActionTile(stringResource(Res.string.lm_change_position), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                    onChangeSheet(ActionSheet.ChangePosition(player))
                                }
                            }
                        }
                    } else if (squad.onPitch.isNotEmpty()) {
                        ActionTileRow {
                            ActionTile(stringResource(Res.string.action_substitute_on), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                onChangeSheet(ActionSheet.PickGoingOff(player))
                            }
                        }
                    }
                }

                is ActionSheet.PickComingOn -> SubstitutionPicker(sheet.outgoing, takingOff = true, candidates = squad.bench, minutes = minutes, enabled = enabled) { incoming ->
                    actions.onSubstitute(sheet.outgoing.id, incoming.id, minute); onDismiss()
                }

                is ActionSheet.PickAssist -> {
                    SheetPlayerHeader(pitch.players[sheet.scorerId], stringResource(Res.string.title_pick_assist, sheet.scorerName), null, Modifier.padding(bottom = 8.dp))
                    // The assist is optional: "No assist" first, then the scorer's teammates on the pitch.
                    SheetAction(stringResource(Res.string.action_no_assist), enabled = enabled) {
                        actions.onLogPlayerGoal(sheet.scorerId, assistPlayerId = null, minute = sheet.minute); onDismiss()
                    }
                    squad.onPitch.filter { it.player.id != sheet.scorerId }.forEach { row ->
                        SheetAction(pickLabel(row.player), enabled = enabled, player = row.player) {
                            actions.onLogPlayerGoal(sheet.scorerId, assistPlayerId = row.player.id, minute = sheet.minute); onDismiss()
                        }
                    }
                }

                is ActionSheet.PickGoingOff -> SubstitutionPicker(sheet.incoming, takingOff = false, candidates = squad.onPitch, minutes = minutes, enabled = enabled) { outgoing ->
                    actions.onSubstitute(outgoing.id, sheet.incoming.id, minute); onDismiss()
                }

                // Swap places with someone else on the pitch, or move into an empty position.
                is ActionSheet.ChangePosition -> {
                    val mine = pitch.slots.entries.firstOrNull { it.value == sheet.player.id }?.key
                    SheetPlayerHeader(
                        sheet.player,
                        "${sheet.player.firstName} ${sheet.player.lastName}",
                        listOfNotNull(sheet.player.shirtNumber?.let { "#$it" }, mine?.let { zoneLabel(pitchSpot(pitch.formation, it).zone) }).joinToString(" · ").ifEmpty { null },
                        Modifier.padding(bottom = 12.dp)
                    )
                    Text(
                        stringResource(Res.string.lm_swap_with).uppercase(),
                        color = Color.White.copy(alpha = 0.5f),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    if (mine != null) {
                        (0..pitch.formation.sum()).forEach { slot ->
                            if (slot == mine) return@forEach
                            val other = pitch.slots[slot]?.let { pitch.players[it] }
                            val label = other?.let(::pickLabel)
                                ?: stringResource(Res.string.lm_empty_in_zone, zoneLabel(pitchSpot(pitch.formation, slot).zone))
                            SheetAction(label, enabled = enabled, player = other) { pitch.save(pitch.slots.swapped(mine, slot)); onDismiss() }
                        }
                    }
                }

                is ActionSheet.TeamActions -> {
                    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        ClubLogo(sheet.logoUrl, sheet.name.take(3).uppercase(), size = 44.dp, background = if (sheet.logoUrl != null) Color.White else PitchGreen, initialsColor = Color.White)
                        Spacer(Modifier.width(12.dp))
                        Text(sheet.name, color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text(stringResource(Res.string.btn_ok), color = PitchGreen) }
                    }
                    // The side's goal, with no scorer (our scorers log theirs from their own sheet). The opponent's
                    // own goal scores for us; ours are each player's, from their sheet.
                    ActionTileRow {
                        ActionTile(stringResource(Res.string.lm_action_goal), ActionTone.GOAL, enabled, Modifier.weight(1f)) {
                            actions.onLogGoal(minute, isOpponent = sheet.isOpponent); onDismiss()
                        }
                        if (sheet.isOpponent) {
                            ActionTile(stringResource(Res.string.action_log_own_goal), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                actions.onLogTeamEvent(EventType.OWN_GOAL, isOpponent = true, minute = minute); onDismiss()
                            }
                        }
                    }
                    // The opponent's shots are the team's (no player), logged like their fouls; ours are each player's.
                    if (sheet.isOpponent) {
                        ActionTileRow {
                            ActionTile(stringResource(Res.string.lm_action_shot), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                actions.onLogTeamEvent(EventType.SHOT, isOpponent = true, minute = minute); onDismiss()
                            }
                            ActionTile(stringResource(Res.string.lm_action_shot_on_goal), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                actions.onLogTeamEvent(EventType.SHOT_ON_GOAL, isOpponent = true, minute = minute); onDismiss()
                            }
                        }
                    }
                    ActionTileRow {
                        ActionTile(stringResource(Res.string.lm_action_corner), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                            actions.onLogTeamEvent(EventType.CORNER, sheet.isOpponent, minute); onDismiss()
                        }
                        // Our fouls are each player's, from their sheet; the opponent's are the team's.
                        if (sheet.isOpponent) {
                            ActionTile(stringResource(Res.string.lm_action_foul), ActionTone.PLAIN, enabled, Modifier.weight(1f)) {
                                actions.onLogTeamEvent(EventType.FOUL, isOpponent = true, minute = minute); onDismiss()
                            }
                        }
                    }
                }

                is ActionSheet.MoveHere -> {
                    Text(
                        stringResource(Res.string.lm_who_moves_here),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(zoneLabel(pitchSpot(pitch.formation, sheet.slot).zone), color = Color.White.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                    pitch.slots.entries.sortedBy { it.key }.forEach { (slot, id) ->
                        val player = pitch.players[id] ?: return@forEach
                        SheetAction(pickLabel(player), enabled = enabled, player = player) { pitch.save(pitch.slots.swapped(slot, sheet.slot)); onDismiss() }
                    }
                }
            }
        }
    }
}

/** One choice in a sheet; with [player], their photo before the label. */
@Composable
private fun SheetAction(label: String, enabled: Boolean = true, player: Player? = null, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(), color = Color.Transparent) {
        Row(Modifier.padding(vertical = if (player != null) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
            player?.let {
                TokenPhoto(it, 36.dp, null)
                Spacer(Modifier.width(12.dp))
            }
            Text(
                label,
                color = Color.White.copy(alpha = if (enabled) 1f else 0.4f),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Events tab + shared event row (also used by the full-time summary)
// ---------------------------------------------------------------------------------------------

internal sealed class DisplayEvent {
    abstract val minute: Int
    abstract val key: String
    abstract val createdAt: Instant

    // [assist]: for one of our goals, the ASSIST linked to it (MatchEvent.relatedEventId), shown on the same line.
    data class Simple(val event: MatchEvent, val assist: MatchEvent? = null) : DisplayEvent() {
        override val minute get() = event.minute
        override val key get() = event.id
        override val createdAt get() = event.createdAt
    }

    data class Substitution(val out: MatchEvent, val into: MatchEvent) : DisplayEvent() {
        override val minute get() = out.minute
        override val key get() = "${out.id}-${into.id}"
        override val createdAt get() = out.createdAt
    }
}

/** Pairs SUBSTITUTION_OUT/IN rows logged together (see LiveMatchViewModel.onSubstitute) into one
 * display row, newest first -- matching the full-time summary's timeline order. */
internal fun buildDisplayEvents(events: List<MatchEvent>): List<DisplayEvent> {
    val outs = events.filter { it.type == EventType.SUBSTITUTION_OUT }
    val remainingIns = events.filter { it.type == EventType.SUBSTITUTION_IN }.toMutableList()
    val paired = mutableListOf<DisplayEvent.Substitution>()
    for (out in outs) {
        val match = remainingIns.firstOrNull { it.minute == out.minute }
        if (match != null) {
            remainingIns.remove(match)
            paired += DisplayEvent.Substitution(out, match)
        }
    }
    val pairedIds = paired.flatMap { listOf(it.out.id, it.into.id) }.toSet()
    // A linked assist is shown on its goal's line, not as a row of its own.
    val eventIds = events.map { it.id }.toSet()
    val assistByGoal = events
        .filter { it.type == EventType.ASSIST && it.relatedEventId != null && it.relatedEventId in eventIds }
        .associateBy { it.relatedEventId!! }
    val linkedAssistIds = assistByGoal.values.map { it.id }.toSet()
    val simples = events
        .filter { it.id !in pairedIds && it.id !in linkedAssistIds }
        .map { DisplayEvent.Simple(it, assistByGoal[it.id]) }
    return (paired + simples).sortedWith(compareByDescending<DisplayEvent> { it.minute }.thenByDescending { it.createdAt })
}

@Composable
private fun EventsTab(displayEvents: List<DisplayEvent>, details: MatchDetails, onDeleteRequest: ((DisplayEvent) -> Unit)?) {
    if (displayEvents.isEmpty()) {
        Box(Modifier.fillMaxSize().screenContentPadding(), contentAlignment = Alignment.Center) {
            Text(stringResource(Res.string.msg_no_events_yet), color = Color.White.copy(alpha = 0.5f), textAlign = TextAlign.Center)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = ScreenPadding.Horizontal, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(displayEvents, key = { it.key }) { de ->
            EventRow(de, details, onDelete = onDeleteRequest?.let { { it(de) } })
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun EventRow(de: DisplayEvent, details: MatchDetails, onDelete: (() -> Unit)?) {
    val playersById = remember(details) { details.callUps.associate { it.callUp.playerId to it.player } }
    fun nameFor(event: MatchEvent) = event.playerId?.let { playersById[it] }?.let { "${it.firstName} ${it.lastName}" } ?: "-"

    val (glyph, glyphColor, text) = when (de) {
        is DisplayEvent.Simple -> eventLineFor(
            de.event, details, ::nameFor, assistName = de.assist?.let(::nameFor),
            goalkeeperName = de.event.goalkeeperPlayerId?.let { playersById[it] }?.let { "${it.firstName} ${it.lastName}" }
        )
        is DisplayEvent.Substitution -> Triple(
            "⇄",
            Color.White,
            stringResource(Res.string.label_event_substitution, nameFor(de.out), nameFor(de.into))
        )
    }

    Surface(modifier = Modifier.fillMaxWidth(), shape = CardShape, color = CarbonGray) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${de.minute}'",
                color = Color.White.copy(alpha = 0.5f),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.width(36.dp)
            )
            Box(
                Modifier.size(26.dp).background(glyphColor.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(glyph, color = glyphColor, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
            }
            Spacer(Modifier.width(10.dp))
            Text(text, color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (onDelete != null) {
                Text(
                    "✕",
                    color = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDelete
                    ).padding(8.dp)
                )
            }
        }
    }
}

@Composable
private fun eventLineFor(event: MatchEvent, details: MatchDetails, nameFor: (MatchEvent) -> String, assistName: String? = null, goalkeeperName: String? = null): Triple<String, Color, String> {
    val ourName = event.playerId?.let { nameFor(event) }
    val opponentName = details.opponent.shortName ?: details.opponent.name
    return when (event.type) {
        EventType.GOAL -> when {
            event.isOpponent -> Triple(
                "•", Color.White.copy(alpha = 0.6f),
                if (goalkeeperName != null) stringResource(Res.string.label_event_goal_goalkeeper, opponentName, goalkeeperName) else stringResource(Res.string.label_event_goal, opponentName)
            )
            ourName != null && assistName != null -> Triple("G", PitchGreen, stringResource(Res.string.label_event_goal_with_assist, ourName, assistName))
            ourName != null -> Triple("G", PitchGreen, stringResource(Res.string.label_event_goal, ourName))
            else -> Triple("G", PitchGreen, stringResource(Res.string.label_event_goal_unattributed))
        }
        // The opponent's own goal is ours: green, under their name.
        EventType.OWN_GOAL -> if (event.isOpponent) Triple("OG", PitchGreen, stringResource(Res.string.label_event_own_goal, opponentName))
            else Triple("OG", Color.White.copy(alpha = 0.6f), stringResource(Res.string.label_event_own_goal, ourName ?: "-"))
        EventType.ASSIST -> Triple("A", PitchGreen, stringResource(Res.string.label_event_assist, ourName ?: "-"))
        EventType.YELLOW_CARD -> Triple("Y", CardYellow, stringResource(Res.string.label_event_yellow_card, ourName ?: "-"))
        EventType.RED_CARD -> Triple("R", LiveRed, stringResource(Res.string.label_event_red_card, ourName ?: "-"))
        EventType.SUBSTITUTION_IN, EventType.SUBSTITUTION_OUT -> Triple("⇄", Color.White, ourName ?: "-")
        EventType.SHOT -> Triple("↗", Color.White.copy(alpha = if (event.isOpponent) 0.6f else 1f), stringResource(Res.string.label_event_shot, if (event.isOpponent) opponentName else ourName ?: "-"))
        EventType.SHOT_ON_GOAL -> Triple("◎", if (event.isOpponent) Color.White.copy(alpha = 0.6f) else PitchGreen, stringResource(Res.string.label_event_shot_on_goal, if (event.isOpponent) opponentName else ourName ?: "-"))
        EventType.FOUL -> Triple("!", Color.White.copy(alpha = 0.6f), stringResource(Res.string.label_event_foul, if (event.isOpponent) opponentName else ourName ?: "-"))
        EventType.CORNER -> Triple("⚑", Color.White.copy(alpha = if (event.isOpponent) 0.6f else 1f), stringResource(Res.string.label_event_corner, if (event.isOpponent) opponentName else details.team.name))
    }
}

// ---------------------------------------------------------------------------------------------
// Full-time / cancelled summary
// ---------------------------------------------------------------------------------------------

/** One side of the full-time header: its crest and name. */
private data class SummarySide(val name: String, val logoUrl: String?)

/**
 * One line of the full-time goals or cards: "12'" and who ("Goal" when nobody is recorded); for a
 * card, its colour, drawn as a small card beside the line.
 */
private data class SummaryLine(val minute: String, val who: String, val card: Color? = null)

/**
 * Full time, in the app's own look rather than the dark console (the developer, 2026-10-25): the top
 * bar ("Final result", when and what kind of game, as on the match details), the result as a band in
 * the club's colour (or the default) -- each side's crest and name, home on the left -- then the goals
 * in a white card, a column per side split by a grey line, the report card as on the match's General
 * tab, and Leave at the bottom.
 */
@Composable
private fun SummaryContent(state: LiveMatchUiState.Idle, onNavigateBack: () -> Unit, onOpenReport: (String, Boolean) -> Unit) {
    val details = state.details
    val cancelled = details.match.status == MatchStatus.CANCELLED
    val (ourGoals, theirGoals) = summaryGoals(details, state.events)
    val ourFirst = details.match.venue.ourSideFirst()
    val us = SummarySide(details.team.name, ourSideLogoUrl(details.ageGroup.logoUrl, details.clubLogoUrl))
    val them = SummarySide(details.opponent.shortName ?: details.opponent.name, details.opponent.logoUrl)
    val (home, away) = if (ourFirst) us to them else them to us
    val (homeGoals, awayGoals) = if (ourFirst) ourGoals to theirGoals else theirGoals to ourGoals
    val (ourCards, theirCards) = summaryCards(details, state.events)
    val (homeCards, awayCards) = if (ourFirst) ourCards to theirCards else theirCards to ourCards
    val (homeScore, awayScore) = if (ourFirst) state.score.ourScore to state.score.opponentScore else state.score.opponentScore to state.score.ourScore

    Scaffold(
        contentWindowInsets = ScreenWindowInsets,
        containerColor = ScreenBackground,
        topBar = {
            SquadcallTopBar(
                title = stringResource(Res.string.lm_final_result),
                subtitle = listOf(whenLabel(details.match.dateTime), matchSubtitle(details)).joinToString(" · "),
                onNavigateBack = onNavigateBack
            )
        }
    ) { padding ->
        val band: @Composable () -> Unit = {
            Row(
                Modifier.fillMaxWidth().background(ClubChrome).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SummarySideColumn(home, Modifier.weight(1f))
                Box(Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    if (cancelled) {
                        Text(stringResource(Res.string.label_vs), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                    } else {
                        Text("$homeScore – $awayScore", color = Color.White, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black), maxLines = 1)
                    }
                }
                SummarySideColumn(away, Modifier.weight(1f))
            }
        }
        val record: @Composable ColumnScope.() -> Unit = {
            if (!cancelled) {
                SectionHeader(stringResource(Res.string.md_goals), first = true)
                SummaryLinesCard(homeGoals, awayGoals, stringResource(Res.string.md_no_goals))
                SectionHeader(stringResource(Res.string.md_filter_cards))
                SummaryLinesCard(homeCards, awayCards, stringResource(Res.string.md_no_cards))
            }
        }
        val actions: @Composable ColumnScope.() -> Unit = {
            details.report?.let { report -> MatchReportCard(report) { edit -> onOpenReport(details.match.id, edit) } }
            OutlinedButton(
                onClick = onNavigateBack,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, CarbonGray.copy(alpha = 0.2f)),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = DeepCarbon)
            ) {
                Text(stringResource(Res.string.btn_leave), fontWeight = FontWeight.Bold)
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            if (maxWidth > maxHeight) {
                // Lying down: the band and the record scroll on the left, the report and Leave stay on the right.
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        band()
                        Column(Modifier.fillMaxWidth().screenContentPadding(), verticalArrangement = Arrangement.spacedBy(10.dp), content = record)
                    }
                    Column(
                        Modifier.width(320.dp).fillMaxHeight().padding(ScreenPadding.Horizontal),
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
                        content = actions
                    )
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    band()
                    // The goals and cards scroll; the report card and Leave stay put under them.
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).screenContentPadding(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = record
                    )
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = ScreenPadding.Horizontal).padding(top = 4.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = actions
                    )
                }
            }
        }
    }
}

/** A side's crest over its name, centred in its half of the band. */
@Composable
private fun SummarySideColumn(side: SummarySide, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        ClubLogo(side.logoUrl, side.name.take(2).uppercase(), size = 56.dp, background = Color.White, initialsColor = DeepCarbon)
        Spacer(Modifier.height(8.dp))
        Text(
            side.name,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/** Goals or cards, home on the left and away on the right, split by a grey line; [empty] with none. */
@Composable
private fun SummaryLinesCard(home: List<SummaryLine>, away: List<SummaryLine>, empty: String) {
    SectionCard(contentPadding = PaddingValues(vertical = 12.dp)) {
        if (home.isEmpty() && away.isEmpty()) {
            Text(empty, style = MaterialTheme.typography.bodyMedium, color = DeepCarbon.copy(alpha = 0.6f), modifier = Modifier.padding(horizontal = 16.dp))
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                SummaryLineColumn(home, away = false, Modifier.weight(1f))
                Box(Modifier.width(1.dp).fillMaxHeight().background(SectionBorderColor))
                SummaryLineColumn(away, away = true, Modifier.weight(1f))
            }
        }
    }
}

/** Home reads "12' Tomás Silva" from the left; away mirrors it, "Tomás Silva 12'" against the right. */
@Composable
private fun SummaryLineColumn(lines: List<SummaryLine>, away: Boolean, modifier: Modifier) {
    Column(modifier.padding(horizontal = 16.dp), horizontalAlignment = if (away) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lines.forEach { line ->
            val minute: @Composable () -> Unit = { Text(line.minute, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Black), color = DeepCarbon) }
            val card: @Composable () -> Unit = { line.card?.let { Box(Modifier.size(width = 9.dp, height = 13.dp).background(it, RoundedCornerShape(2.dp))) } }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!away) { card(); minute() }
                Text(
                    line.who,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DeepCarbon,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (away) TextAlign.End else TextAlign.Start,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (away) { minute(); card() }
            }
        }
    }
}

/** Each side's yellow and red cards, in order: ours with the player, theirs with the card's name. */
@Composable
private fun summaryCards(details: MatchDetails, events: List<MatchEvent>): Pair<List<SummaryLine>, List<SummaryLine>> {
    val playersById = details.callUps.associate { it.callUp.playerId to it.player }
    val yellow = stringResource(Res.string.label_event_type_yellow_card)
    val red = stringResource(Res.string.label_event_type_red_card)
    val cards = events.filter { it.type == EventType.YELLOW_CARD || it.type == EventType.RED_CARD }
        .sortedWith(compareBy({ it.period ?: 1 }, { it.minute }, { it.createdAt }))
    fun line(e: MatchEvent): SummaryLine {
        val isRed = e.type == EventType.RED_CARD
        val who = e.playerId?.let { playersById[it] }?.let { "${it.firstName} ${it.lastName}" } ?: if (isRed) red else yellow
        return SummaryLine(mins(e.minute), who, if (isRed) LiveRed else CardYellow)
    }
    return cards.filter { !it.isOpponent }.map(::line) to cards.filter { it.isOpponent }.map(::line)
}

/**
 * Each side's goals, in the order they were scored: ours with our scorer (or "Fontelas (OG)" for theirs
 * into their own net), theirs as "Goal" (their scorer isn't recorded), or "Tomás Silva (OG)" for one of
 * ours into our own net.
 */
@Composable
private fun summaryGoals(details: MatchDetails, events: List<MatchEvent>): Pair<List<SummaryLine>, List<SummaryLine>> {
    val playersById = details.callUps.associate { it.callUp.playerId to it.player }
    fun name(id: String?) = id?.let { playersById[it] }?.let { "${it.firstName} ${it.lastName}" }
    val goal = stringResource(Res.string.label_event_goal_unattributed)
    val ownGoal = stringResource(Res.string.lm_own_goal_mark)
    val goals = events.filter { it.type == EventType.GOAL || it.type == EventType.OWN_GOAL }
        .sortedWith(compareBy({ it.period ?: 1 }, { it.minute }, { it.createdAt }))
    val opponent = details.opponent.shortName ?: details.opponent.name
    // A goal is ours when it's our GOAL or their OWN_GOAL.
    val (ours, theirs) = goals.partition { (it.type == EventType.GOAL) != it.isOpponent }
    return ours.map { g -> SummaryLine(mins(g.minute), if (g.type == EventType.OWN_GOAL) "$opponent $ownGoal" else name(g.playerId) ?: goal) } to
        theirs.map { g -> SummaryLine(mins(g.minute), if (g.type == EventType.OWN_GOAL) name(g.playerId)?.let { "$it $ownGoal" } ?: goal else goal) }
}

/** Does nothing: the previews' stand-in for [LiveMatchViewModel]. */
private object PreviewLiveMatchActions : LiveMatchActions {
    override val clockOffset: StateFlow<Duration> = MutableStateFlow(Duration.ZERO)
    override fun clearFlash() {}
    override fun onDeleteEvent(eventId: String) {}
    override fun onDeleteSubstitution(outEventId: String, inEventId: String) {}
    override fun onFullTime() {}
    override fun onHalfTime() {}
    override fun onKickOff(halfLengthMinutes: Int) {}
    override fun onSetLineup(formation: String, slots: Map<Int, String>, teamSize: Int?) {}
    override fun onSaveLineup(onSaved: () -> Unit) {}
    override fun onLogEvent(type: EventType, playerId: String, minute: Int) {}
    override fun onLogGoal(minute: Int, isOpponent: Boolean) {}
    override fun onLogTeamEvent(type: EventType, isOpponent: Boolean, minute: Int) {}
    override fun onLogPlayerGoal(scorerId: String, assistPlayerId: String?, minute: Int) {}
    override fun onPauseClock() {}
    override fun onResumeClock() {}
    override fun onResumeSecondHalf() {}
    override fun onSetMinute(minute: Int) {}
    override fun onSubstitute(outPlayerId: String, inPlayerId: String, minute: Int) {}
    override fun onTakeOver() {}
    override fun onTabSelected(tab: LiveMatchTab) {}
}

internal fun previewLiveDetails(match: Match, placed: Int = 7): MatchDetails {
    fun player(id: String, first: String, last: String, number: Int?, position: PlayerPosition) =
        Player(id, "c1", first, last, LocalDate(2013, 3, 12), shirtNumber = number, active = true, position = position)
    val squad = listOf(
        player("p1", "Ana", "Costa", 1, PlayerPosition.GOALKEEPER),
        player("p2", "Rui", "Perestrelo", 4, PlayerPosition.DEFENDER),
        player("p3", "Tiago", "Mendes", 3, PlayerPosition.DEFENDER),
        player("p4", "Tomás", "Bragança", 10, PlayerPosition.MIDFIELD),
        player("p5", "Miguel", "Sousa", 8, PlayerPosition.MIDFIELD),
        player("p6", "Nuno", "Dias", null, PlayerPosition.WINGER),
        player("p7", "Beatriz", "Almeida", 9, PlayerPosition.STRIKER),
        player("p8", "Rafael", "Lopes", 12, PlayerPosition.MIDFIELD),
        player("p9", "Gonçalo", "Pires", 14, PlayerPosition.STRIKER)
    )
    return MatchDetails(
        // A 7-a-side match, as its team.
        match = match.copy(teamSize = 7),
        opponent = Opponent(id = "o1", clubId = "c1", name = "AD Fontelas", shortName = "Fontelas"),
        team = Team(id = "t1", clubId = "c1", ageGroupId = "ag1", seasonId = "s1", name = "Sub-13 A", active = true, teamSize = 7),
        ageGroup = AgeGroup(id = "ag1", clubId = "c1", name = "Sub-13", seasonId = "s1", startYear = 2013, endYear = 2013),
        season = Season("s1", "c1", "26/27", SeasonType.EUROPEAN_YEAR, LocalDate(2026, 7, 1), LocalDate(2027, 6, 30), true),
        callUps = squad.mapIndexed { i, p ->
            MatchCallUpWithPlayer(
                MatchCallUp(id = "cu$i", matchId = match.id, playerId = p.id, status = CallUpStatus.CALLED_UP, isStarting = i < 7, pitchSlot = i.takeIf { it < placed }),
                p
            )
        },
        poolPlayers = emptyList(),
        canManageMatch = true,
        canManageCallUps = true,
        canManageLiveMatch = true,
        score = MatchScore(match.id, 1, 0)
    )
}

@Preview
@Composable
private fun LiveMatchPreKickoffPreview() {
    val match = Match(id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1", dateTime = Instant.fromEpochMilliseconds(0), status = MatchStatus.SCHEDULED)
    SquadcallTheme {
        IdleBody(LiveMatchUiState.Idle(details = previewLiveDetails(match, placed = 4), score = MatchScore("m1", 0, 0)), PreviewLiveMatchActions, {}, { _, _ -> })
    }
}

/** Every position filled: Kick-off is ready. */
@Preview
@Composable
private fun LiveMatchPreKickoffReadyPreview() {
    val match = Match(id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1", dateTime = Instant.fromEpochMilliseconds(0), status = MatchStatus.SCHEDULED)
    SquadcallTheme {
        IdleBody(LiveMatchUiState.Idle(details = previewLiveDetails(match), score = MatchScore("m1", 0, 0)), PreviewLiveMatchActions, {}, { _, _ -> })
    }
}

/** The Pitch tab during the game: a booking and a red card that left a position empty. */
@Preview
@Composable
private fun LiveMatchConsolePreview() {
    val match = Match(
        id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1", dateTime = Instant.fromEpochMilliseconds(0),
        status = MatchStatus.LIVE, halfLengthMinutes = 30, kickoffAt = Instant.fromEpochMilliseconds(0)
    )
    SquadcallTheme {
        val events = listOf(
            MatchEvent("e1", "m1", EventType.YELLOW_CARD, 12, playerId = "p3", createdAt = Instant.fromEpochMilliseconds(1), period = 1),
            MatchEvent("e2", "m1", EventType.RED_CARD, 20, playerId = "p6", createdAt = Instant.fromEpochMilliseconds(2), period = 1)
        )
        IdleBody(LiveMatchUiState.Idle(details = previewLiveDetails(match), events = events, score = MatchScore("m1", 1, 0)), PreviewLiveMatchActions, {}, { _, _ -> })
    }
}

/** The live socket dropped: "Reconnecting…" under the scoreboard until it's back. */
@Preview
@Composable
private fun LiveMatchReconnectingPreview() {
    val match = Match(
        id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1", dateTime = Instant.fromEpochMilliseconds(0),
        status = MatchStatus.LIVE, halfLengthMinutes = 30, kickoffAt = Instant.fromEpochMilliseconds(0)
    )
    SquadcallTheme {
        IdleBody(LiveMatchUiState.Idle(details = previewLiveDetails(match), score = MatchScore("m1", 1, 0), reconnecting = true), PreviewLiveMatchActions, {}, { _, _ -> })
    }
}

@Preview(widthDp = 900, heightDp = 480)
@Composable
private fun LiveMatchReconnectingLandscapePreview() {
    val match = Match(
        id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1", dateTime = Instant.fromEpochMilliseconds(0),
        status = MatchStatus.LIVE, halfLengthMinutes = 30, kickoffAt = Instant.fromEpochMilliseconds(0)
    )
    SquadcallTheme {
        IdleBody(LiveMatchUiState.Idle(details = previewLiveDetails(match), score = MatchScore("m1", 1, 0), reconnecting = true), PreviewLiveMatchActions, {}, { _, _ -> })
    }
}


private fun previewFullTime(): LiveMatchUiState.Idle {
    val match = Match(
        id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1", dateTime = Instant.fromEpochMilliseconds(0),
        status = MatchStatus.FINISHED, halfLengthMinutes = 30, kickoffAt = Instant.fromEpochMilliseconds(0)
    )
    val events = listOf(
        MatchEvent("e1", "m1", EventType.GOAL, 12, playerId = "p3", createdAt = Instant.fromEpochMilliseconds(1), period = 1),
        MatchEvent("e2", "m1", EventType.GOAL, 21, isOpponent = true, createdAt = Instant.fromEpochMilliseconds(2), period = 1),
        MatchEvent("e3", "m1", EventType.GOAL, 44, playerId = "p6", createdAt = Instant.fromEpochMilliseconds(3), period = 2),
        MatchEvent("e4", "m1", EventType.OWN_GOAL, 52, playerId = "p2", createdAt = Instant.fromEpochMilliseconds(4), period = 2),
        MatchEvent("e5", "m1", EventType.YELLOW_CARD, 30, playerId = "p4", createdAt = Instant.fromEpochMilliseconds(5), period = 1),
        MatchEvent("e6", "m1", EventType.RED_CARD, 58, isOpponent = true, createdAt = Instant.fromEpochMilliseconds(6), period = 2)
    )
    val details = previewLiveDetails(match).copy(report = MatchReportSummary(MatchReportStatus.NOT_STARTED, ratedPlayers = 0, ratablePlayers = 9, canEdit = true))
    return LiveMatchUiState.Idle(details = details, events = events, score = MatchScore("m1", 2, 2))
}

/** Full time: the result header in the club's colour, the scorers under each side, Leave and the report. */
@Preview
@Composable
private fun LiveMatchFullTimePreview() {
    SquadcallTheme { SummaryContent(previewFullTime(), {}, { _, _ -> }) }
}

@Preview(widthDp = 900, heightDp = 480)
@Composable
private fun LiveMatchFullTimeLandscapePreview() {
    SquadcallTheme { SummaryContent(previewFullTime(), {}, { _, _ -> }) }
}
