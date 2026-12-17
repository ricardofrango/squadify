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
import com.sportssoftw.squadcall.model.canChangeTeamSize
import com.sportssoftw.squadcall.model.defaultFormation
import com.sportssoftw.squadcall.model.formationText
import com.sportssoftw.squadcall.model.moveToZone
import com.sportssoftw.squadcall.model.ourSideFirst
import com.sportssoftw.squadcall.model.pitchSpot
import com.sportssoftw.squadcall.presentation.ui.components.HALF_LENGTH_OPTIONS
import com.sportssoftw.squadcall.presentation.ui.components.PrimaryLoadingButton
import com.sportssoftw.squadcall.presentation.ui.components.SecondaryButton
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.isLandscapeLayout
import com.sportssoftw.squadcall.presentation.ui.components.labelRes
import com.sportssoftw.squadcall.presentation.ui.components.ourSideLogoUrl
import com.sportssoftw.squadcall.presentation.ui.components.safeBottomPadding
import com.sportssoftw.squadcall.presentation.ui.components.safeSidesPadding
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
    data object TeamSize : PreKickoffSheet()
    data object Duration : PreKickoffSheet()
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

    val complete = details.startingTeamComplete()
    // Opens saved when the stored team is complete; Edit asks for editing, Save (once stored) ends it.
    var editRequested by rememberSaveable { mutableStateOf(!complete) }
    // Someone who can't start the game only watches: the mode just says whether the team is complete.
    val mode = startingTeamMode(complete, editRequested && canManage)
    // The game's length (set when it was created, or here): changing it saves to the game.
    val halfLength = details.match.plannedHalfLengthMinutes ?: 30
    val singlePeriod = details.match.halves == 1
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
    // The three settings in one row, each a chip like the tactic: they open their sheet while editing.
    // The length is "2 × 30 min" (or "30 min" with one half), saved to the game.
    val tacticChip: @Composable () -> Unit = {
        PickerChip(formationText, stringResource(Res.string.lm_change_formation), onClick = if (editable) { { sheet = PreKickoffSheet.Formation } } else null)
    }
    val teamSizeChip: @Composable () -> Unit = {
        val canPick = editable && details.match.canChangeTeamSize && details.teamSizeOptions.size >= 2
        PickerChip(stringResource(Res.string.lm_team_size_side, teamSize), stringResource(Res.string.lm_change_team_size), onClick = if (canPick) { { sheet = PreKickoffSheet.TeamSize } } else null)
    }
    val durationChip: @Composable () -> Unit = {
        PickerChip(
            text = if (singlePeriod) stringResource(Res.string.lm_minutes_chip, halfLength) else stringResource(Res.string.st_duration_two_halves, halfLength),
            description = stringResource(Res.string.lm_change_duration),
            onClick = if (editable) { { sheet = PreKickoffSheet.Duration } } else null
        )
    }
    val formationRow: @Composable (Modifier) -> Unit = { modifier ->
        SetupRow(tactic = tacticChip, teamSize = teamSizeChip, duration = durationChip, modifier = modifier)
    }
    val footer: @Composable (Modifier) -> Unit = { modifier ->
        StartingTeamFooter(
            mode = mode,
            canManage = canManage,
            complete = complete,
            isSubmitting = state.isSubmitting,
            error = state.error,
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
                onArrange = if (editable) { f, next -> actions.onSetLineup(f, next) } else null,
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
                        // The column sits at the screen's end, where the navigation bar can be: keep clear of it.
                        matchup(Modifier.safeSidesPadding())
                        formationRow(Modifier.safeSidesPadding().padding(top = 6.dp))
                        Spacer(Modifier.weight(1f))
                        footer(Modifier.fillMaxWidth().safeBottomPadding().background(CarbonGray, RoundedCornerShape(12.dp)).padding(12.dp))
                    }
                } else null,
                // Wide enough for the three setting chips beside the navigation bar.
                footerWidth = 340.dp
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
                // To a zone's new position, the formation following.
                PitchPickSection(
                    stringResource(Res.string.lm_move_to_new_position),
                    (1..3).filter { it != pitchSpot(formation, s.slot).zone }.mapNotNull { zone ->
                        moveToZone(formation, slotIds, s.slot, zone, Int.MAX_VALUE)?.let { moved ->
                            PitchPickRow("${zoneLabel(zone)} · ${moved.formation}") { actions.onSetLineup(moved.formation, moved.slots); sheet = null }
                        }
                    }
                ),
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
            onApply = { f, _ ->
                actions.onSetLineup(f, slotIds)
                sheet = null
            },
            onDismiss = { sheet = null }
        )
        // Another size starts from its default formation; the positions past the new count empty.
        PreKickoffSheet.TeamSize -> TeamSizeSheet(
            current = teamSize,
            options = details.teamSizeOptions,
            onPick = { size ->
                if (size != teamSize) actions.onSetLineup(defaultFormation(size).formationText(), slotIds.filterKeys { it < size }, size)
                sheet = null
            },
            onDismiss = { sheet = null }
        )
        PreKickoffSheet.Duration -> DurationSheet(
            halves = details.match.halves,
            minutes = halfLength,
            options = HALF_LENGTH_OPTIONS,
            onApply = { halves, minutes ->
                if (halves != details.match.halves || minutes != halfLength) actions.onSetDuration(halves, minutes)
                sheet = null
            },
            onDismiss = { sheet = null }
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

/** The tactic, the team size and the game's length in one row, spread across the width. */
@Composable
private fun SetupRow(tactic: @Composable () -> Unit, teamSize: @Composable () -> Unit, duration: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        tactic()
        teamSize()
        duration()
    }
}

/**
 * Under the pitch (beside it, lying down). Editing: the save button, on once every position is filled
 * (the positions left are not counted in words). Saved: Edit and Start game; the game's length sits in the
 * formation row above, locked. Without the right to start the game, just the read-only note.
 */
@Composable
private fun StartingTeamFooter(
    mode: StartingTeamMode,
    canManage: Boolean,
    complete: Boolean,
    isSubmitting: Boolean,
    error: String?,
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
                // The spinner alone while the last change reaches the server.
                PrimaryLoadingButton(text = stringResource(Res.string.st_save), submittingText = "", isLoading = isSubmitting, enabled = complete, onClick = onSave)
            }
            else -> {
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
