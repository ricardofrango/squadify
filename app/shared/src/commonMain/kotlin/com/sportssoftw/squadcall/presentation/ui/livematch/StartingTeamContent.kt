package com.sportssoftw.squadcall.presentation.ui.livematch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.formationText
import com.sportssoftw.squadcall.model.ourSideFirst
import com.sportssoftw.squadcall.model.pitchSpot
import com.sportssoftw.squadcall.presentation.ui.components.PrimaryLoadingButton
import com.sportssoftw.squadcall.presentation.ui.components.SecondaryButton
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.isLandscapeLayout
import com.sportssoftw.squadcall.presentation.ui.components.labelRes
import com.sportssoftw.squadcall.presentation.ui.components.ourSideLogoUrl
import com.sportssoftw.squadcall.presentation.ui.components.safeBottomPadding
import com.sportssoftw.squadcall.presentation.ui.components.shortDateLabel
import com.sportssoftw.squadcall.presentation.ui.matchdetails.startingTeamComplete
import com.sportssoftw.squadcall.presentation.ui.matchdetails.whenLabel
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreenLight
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.*

// 45 is the standard 11-a-side half from the older age groups up.
internal val HALF_LENGTH_OPTIONS = listOf(20, 25, 30, 40, 45)

// The mode pill and the footer's status line: amber while positions are empty, green once saved or full.
private val EditingAmber = Color(0xFFFFB300)
private val EditingAmberText = Color(0xFFFFC94D)
private val SavedGreenText = Color(0xFF81C784)

private sealed class PreKickoffSheet {
    data class WhoPlaysHere(val slot: Int) : PreKickoffSheet()
    data class SlotOptions(val slot: Int, val player: Player) : PreKickoffSheet()
    // A bench player tapped with every position taken: who they replace.
    data class ReplaceOnPitch(val player: Player) : PreKickoffSheet()
    data object Formation : PreKickoffSheet()
}

/**
 * The starting team screen, before kickoff (design "StartingTeam"). It has two modes
 * ([startingTeamMode]):
 * - **Editing:** tapping a position picks a called-up player for it; holding a player drags them to
 *   another position or back to the bench. Each change is saved and shown on every device at once.
 *   "Save starting team" is on once every position is filled; it waits for the last change to reach
 *   the server and switches to the saved mode.
 * - **Saved:** the pitch read-only, the half length, Edit (back to editing) and Start game.
 *
 * It opens saved when the stored team is complete, editing otherwise: a half-done team stays on the
 * server, so leaving and coming back carries on. A player taken out of the call-up meanwhile leaves their
 * position empty (their call-up, and its position, is gone), which puts the screen back in editing.
 * Without the right to start the game it's read-only, with no buttons.
 */
@Composable
internal fun StartingTeamContent(state: LiveMatchUiState.Idle, actions: LiveMatchActions, onNavigateBack: () -> Unit) {
    val details = state.details
    val canManage = details.canManageLiveMatch
    val teamSize = details.teamSize
    val formation = details.formation()
    val formationText = formation.formationText()
    val playersById = remember(details.callUps) { details.callUps.associate { it.callUp.playerId to it.player } }
    val slotIds = details.storedSlots()
    val slots = slotIds.mapNotNull { (slot, id) -> playersById[id]?.let { slot to it } }.toMap()
    val bench = details.callUps.map { it.player }.filter { it.id !in slotIds.values }.sortedByPosition()
    val positionsLeft = (0 until teamSize).count { it !in slots }

    val complete = details.startingTeamComplete()
    // Opens saved when the stored team is complete; Edit asks for editing, Save (once stored) ends it.
    var editRequested by rememberSaveable { mutableStateOf(!complete) }
    // Someone who can't start the game only watches: the mode just says whether the team is complete.
    val mode = startingTeamMode(complete, editRequested && canManage)
    // The game's length (set when it was created, or here): changing it saves to the game.
    val halfLength = details.match.plannedHalfLengthMinutes ?: 30
    var sheet by remember { mutableStateOf<PreKickoffSheet?>(null) }
    var flipped by rememberSaveable { mutableStateOf(false) }
    val editable = canManage && mode == StartingTeamMode.EDITING && !state.isSubmitting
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
    val opponentName = details.opponent.shortName ?: details.opponent.name
    val theirs = ScoreSide(opponentName, details.opponent.logoUrl, 0)
    val kickoff = details.match.dateTime.toLocalDateTime(TimeZone.currentSystemDefault())
    val kickoffLabel = "${shortDateLabel(kickoff.date)} · ${kickoff.hour.toString().padStart(2, '0')}:${kickoff.minute.toString().padStart(2, '0')}"
    val matchup: @Composable (Modifier) -> Unit = { modifier ->
        MatchupCard(if (ourFirst) ours else theirs, if (ourFirst) theirs else ours, kickoffLabel, stacked = false, modifier = modifier)
    }
    val formationRow: @Composable (Modifier) -> Unit = { modifier ->
        FormationRow(formationText, teamSize, onClick = if (editable) { { sheet = PreKickoffSheet.Formation } } else null, modifier = modifier)
    }
    val footer: @Composable (Modifier) -> Unit = { modifier ->
        StartingTeamFooter(
            mode = mode,
            canManage = canManage,
            positionsLeft = positionsLeft,
            complete = complete,
            isSubmitting = state.isSubmitting,
            error = state.error,
            halfLength = halfLength,
            singlePeriod = details.match.halves == 1,
            onHalfLength = { actions.onSetHalfLength(it) },
            onSave = { actions.onSaveLineup { editRequested = false } },
            onEdit = { editRequested = true },
            onKickOff = { actions.onKickOff(halfLength) },
            modifier = modifier
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = isLandscapeLayout
        Column(Modifier.fillMaxSize()) {
            SquadcallTopBar(
                title = stringResource(Res.string.st_title),
                // Lying down there's no room: the matchup beside the pitch has the date.
                subtitle = if (landscape) null else "${whenLabel(details.match.dateTime)} · ${stringResource(Res.string.label_vs)} $opponentName",
                onNavigateBack = onNavigateBack,
                actions = { ModePill(mode); Spacer(Modifier.width(12.dp)) },
                height = if (landscape) 48.dp else TopBarHeight
            )
            if (!landscape) {
                matchup(Modifier.padding(horizontal = ScreenPadding.Horizontal).padding(top = 12.dp))
                formationRow(Modifier.padding(horizontal = ScreenPadding.Horizontal).padding(top = 4.dp))
            }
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
                // The formation is in its own row (beside the pitch, lying down), not on the pitch.
                formationLabel = null,
                onFormationClick = null,
                onFlip = if (landscape) { { flipped = !flipped } } else null,
                benchTitle = stringResource(Res.string.st_bench, bench.size),
                modifier = Modifier.weight(1f).fillMaxWidth().then(
                    if (landscape) Modifier.padding(horizontal = 16.dp, vertical = 10.dp) else Modifier.padding(top = 8.dp)
                ),
                // Lying down, the column beside the pitch: the matchup and formation on top, the footer at the bottom.
                footer = if (landscape) {
                    {
                        matchup(Modifier)
                        formationRow(Modifier.padding(top = 6.dp))
                        Spacer(Modifier.weight(1f))
                        footer(Modifier.fillMaxWidth().safeBottomPadding().background(CarbonGray, RoundedCornerShape(12.dp)).padding(12.dp))
                    }
                } else null,
                footerWidth = 292.dp
            )
            if (!landscape) {
                footer(Modifier.fillMaxWidth().background(CarbonGray).safeBottomPadding().padding(horizontal = ScreenPadding.Horizontal).padding(top = 12.dp, bottom = 16.dp))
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

@OptIn(ExperimentalMaterial3Api::class)
private val TopBarHeight = TopAppBarDefaults.TopAppBarExpandedHeight

/** "Editing" in amber or "Saved" in green, at the end of the top bar. */
@Composable
private fun ModePill(mode: StartingTeamMode) {
    val saved = mode == StartingTeamMode.SAVED
    Text(
        stringResource(if (saved) Res.string.st_saved else Res.string.st_editing),
        color = if (saved) SavedGreenText else EditingAmberText,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        modifier = Modifier
            .background(if (saved) PitchGreenLight.copy(alpha = 0.18f) else EditingAmber.copy(alpha = 0.16f), RoundedCornerShape(13.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

/** "FORMATION" and its chip (tapped to change it, while editing), then "7-a-side". */
@Composable
private fun FormationRow(formation: String, teamSize: Int, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        PitchSectionLabel(stringResource(Res.string.st_formation))
        Spacer(Modifier.width(8.dp))
        FormationChip(formation, onClick)
        Spacer(Modifier.weight(1f))
        Text(stringResource(Res.string.st_format, teamSize), color = Color.White.copy(alpha = 0.62f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/**
 * Under the pitch (beside it, lying down). Editing: how many positions are left and "Save starting
 * team", on once every position is filled. Saved: the half length ("game length" for a single-period
 * match), Edit and Start game. Without the right to start the game, just the read-only note.
 */
@Composable
private fun StartingTeamFooter(
    mode: StartingTeamMode,
    canManage: Boolean,
    positionsLeft: Int,
    complete: Boolean,
    isSubmitting: Boolean,
    error: String?,
    halfLength: Int,
    singlePeriod: Boolean,
    onHalfLength: (Int) -> Unit,
    onSave: () -> Unit,
    onEdit: () -> Unit,
    onKickOff: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        when {
            !canManage -> Text(
                stringResource(Res.string.msg_live_match_read_only),
                color = Color.White.copy(alpha = 0.5f),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            mode == StartingTeamMode.EDITING -> {
                val left = positionsLeft > 0
                val color = if (left) EditingAmberText else SavedGreenText
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(if (left) Res.drawable.ic_warning else Res.drawable.ic_check), contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            !left -> stringResource(Res.string.st_all_filled)
                            positionsLeft == 1 -> stringResource(Res.string.st_positions_left_one)
                            else -> stringResource(Res.string.st_positions_left, positionsLeft)
                        },
                        color = color,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                    )
                }
                // The spinner alone while the last change reaches the server.
                PrimaryLoadingButton(text = stringResource(Res.string.st_save), submittingText = "", isLoading = isSubmitting, enabled = complete, onClick = onSave)
            }
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(if (singlePeriod) Res.string.st_game_length else Res.string.st_half_length),
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.weight(1f)
                    )
                    HalfLengthChip(halfLength, HALF_LENGTH_OPTIONS, enabled = !isSubmitting, onPick = onHalfLength)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(
                        text = stringResource(Res.string.st_edit).uppercase(),
                        onClick = onEdit,
                        enabled = !isSubmitting,
                        color = PitchGreen,
                        modifier = Modifier.weight(1f)
                    )
                    PrimaryLoadingButton(
                        text = stringResource(Res.string.btn_kick_off),
                        submittingText = "",
                        isLoading = isSubmitting,
                        onClick = onKickOff,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
