package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchCallUp
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.SubstitutionClash
import com.sportssoftw.squadcall.model.SubstitutionClashKind
import com.sportssoftw.squadcall.model.SubstitutionMoveCheck
import com.sportssoftw.squadcall.model.SubstitutionPair
import com.sportssoftw.squadcall.model.matchHalves
import com.sportssoftw.squadcall.model.substitutionMoveOptions
import com.sportssoftw.squadcall.presentation.ui.livematch.mins
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_cancel
import squadcall.app.shared.generated.resources.btn_saving_changes
import squadcall.app.shared.generated.resources.label_first_half
import squadcall.app.shared.generated.resources.label_second_half
import squadcall.app.shared.generated.resources.sub_clash_assist
import squadcall.app.shared.generated.resources.sub_clash_event
import squadcall.app.shared.generated.resources.sub_clash_goal
import squadcall.app.shared.generated.resources.sub_clash_half_not_played
import squadcall.app.shared.generated.resources.sub_clash_in_already_on
import squadcall.app.shared.generated.resources.sub_clash_in_sent_off
import squadcall.app.shared.generated.resources.sub_clash_not_a_sub
import squadcall.app.shared.generated.resources.sub_clash_out_not_on
import squadcall.app.shared.generated.resources.sub_clash_outside_half
import squadcall.app.shared.generated.resources.sub_move_save
import squadcall.app.shared.generated.resources.sub_move_title

// Changing a substitution's minute (TECHNICAL_DECISIONS §97): from the live Events tab and the finished
// match's Events tab. The shared rule (substitutionMoveOptions) judges every minute of the half; a refused
// one shows its reason under the stepper and can't be saved. The server checks again when it saves.

/** A clash's copy: which string, and what fills it in (the player's name and the minute, "9'"). */
internal data class SubstitutionClashCopy(val resource: StringResource, val args: List<String>)

/** Which copy explains [clash]. [nameOf] gives a player's name from their id. */
internal fun substitutionClashCopy(clash: SubstitutionClash, nameOf: (String) -> String): SubstitutionClashCopy {
    val who = clash.playerId?.let(nameOf) ?: "-"
    val at = clash.minute?.let(::mins) ?: "-"
    fun about(resource: StringResource) = SubstitutionClashCopy(resource, listOf(who, at))
    return when (clash.kind) {
        SubstitutionClashKind.NOT_A_SUBSTITUTION -> SubstitutionClashCopy(Res.string.sub_clash_not_a_sub, emptyList())
        SubstitutionClashKind.HALF_NOT_PLAYED -> SubstitutionClashCopy(Res.string.sub_clash_half_not_played, emptyList())
        SubstitutionClashKind.MINUTE_OUTSIDE_HALF -> SubstitutionClashCopy(Res.string.sub_clash_outside_half, emptyList())
        SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH -> about(Res.string.sub_clash_out_not_on)
        SubstitutionClashKind.IN_PLAYER_ALREADY_ON_PITCH -> about(Res.string.sub_clash_in_already_on)
        SubstitutionClashKind.IN_PLAYER_SENT_OFF -> about(Res.string.sub_clash_in_sent_off)
        SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH -> about(
            when (clash.eventType) {
                EventType.GOAL, EventType.OWN_GOAL -> Res.string.sub_clash_goal
                EventType.ASSIST -> Res.string.sub_clash_assist
                else -> Res.string.sub_clash_event
            }
        )
    }
}

/** Why a move is refused, as the sheet shows it under the minute. */
@Composable
internal fun substitutionClashText(clash: SubstitutionClash, nameOf: (String) -> String): String {
    val copy = substitutionClashCopy(clash, nameOf)
    return stringResource(copy.resource, *copy.args.toTypedArray())
}

/** The same reason outside composition: a view model's error line when the server refuses the move. */
internal suspend fun substitutionClashMessage(clash: SubstitutionClash, nameOf: (String) -> String): String {
    val copy = substitutionClashCopy(clash, nameOf)
    return getString(copy.resource, *copy.args.toTypedArray())
}

/**
 * "Change minute" for a logged substitution ([pair]): its half (only in a two-half game whose second half has
 * started) and its minute, − / + within the half's range. Opens on where it is now. A minute the shared rule
 * refuses shows why, and Save stays off then and while nothing has changed. [liveMinute]: the running clock's
 * minute while a half is played (no later minute can be picked); null at half time and after the game.
 * [saving]: the save is on its way. [nameOf]: a player's name by id, for the reason. [error]: the server's own
 * refusal of the last save, if any.
 * On the live console (a game not finished yet) the sheet is dark, as the console is; after the game it's light.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubstitutionMinuteSheet(
    match: Match,
    callUps: List<MatchCallUp>,
    events: List<MatchEvent>,
    pair: SubstitutionPair,
    outName: String,
    inName: String,
    liveMinute: Int?,
    saving: Boolean,
    onSave: (minute: Int, period: Int) -> Unit,
    onDismiss: () -> Unit,
    // Any player a refusal may name (a scorer, someone sent off), by id; the pair's two by default.
    nameOf: (String) -> String = { id -> if (id == pair.out.playerId) outName else if (id == pair.into.playerId) inName else "-" },
    error: String? = null
) {
    val dark = match.status != MatchStatus.FINISHED
    val text = if (dark) Color.White else DeepCarbon
    val muted = text.copy(alpha = 0.6f)

    val halves = matchHalves(match, liveMinute)
    val initialPeriod = remember(pair.out.id) {
        if (halves.size < 2) 1
        else (pair.out.period ?: if (match.secondHalfStartedAt == null || pair.out.createdAt < match.secondHalfStartedAt!!) 1 else 2).coerceIn(1, 2)
    }
    var period by remember(pair.out.id) { mutableStateOf(initialPeriod) }
    var minute by remember(pair.out.id) { mutableStateOf(pair.out.minute) }
    val range = halves.getOrNull(period - 1) ?: (0..0)
    val options = remember(match, callUps, events, pair, period, liveMinute) {
        substitutionMoveOptions(match, callUps, events, pair.out.id, pair.into.id, period, liveMinute).toMap()
    }
    val refused = (options[minute] as? SubstitutionMoveCheck.Refused)?.clash
    val unchanged = minute == pair.out.minute && period == initialPeriod
    val minuteLabel = mins(minute)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (dark) CarbonGray else Color.White
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column {
                Text(stringResource(Res.string.sub_move_title), color = text, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(4.dp))
                Text("$outName → $inName", color = muted, style = MaterialTheme.typography.bodyMedium)
            }
            if (halves.size == 2) {
                ChoiceSegments(
                    options = listOf(1, 2),
                    selected = period,
                    label = { stringResource(if (it == 1) Res.string.label_first_half else Res.string.label_second_half) },
                    onSelected = { half ->
                        period = half
                        halves.getOrNull(half - 1)?.let { minute = minute.coerceIn(it.first, it.last) }
                    }
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                MinuteStepButton("−", enabled = minute > range.first, dark = dark) { minute = (minute - 1).coerceIn(range.first, range.last) }
                Text(
                    minuteLabel,
                    color = text,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 112.dp).semantics { contentDescription = minuteLabel }
                )
                MinuteStepButton("+", enabled = minute < range.last, dark = dark) { minute = (minute + 1).coerceIn(range.first, range.last) }
            }
            val reason = refused?.let { substitutionClashText(it, nameOf) } ?: error
            if (reason != null) {
                Text(
                    reason,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryLoadingButton(
                    text = Res.string.sub_move_save,
                    submittingText = Res.string.btn_saving_changes,
                    isLoading = saving,
                    enabled = refused == null && !unchanged,
                    onClick = { onSave(minute, period) }
                )
                SecondaryButton(
                    text = stringResource(Res.string.btn_cancel),
                    onClick = onDismiss,
                    neutral = !dark,
                    color = if (dark) Color.White else null
                )
            }
        }
    }
}

/** − or +, as the clock correction's steppers: a round outlined button. */
@Composable
private fun MinuteStepButton(label: String, enabled: Boolean, dark: Boolean, onClick: () -> Unit) {
    val ink = if (dark) Color.White else DeepCarbon
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = ink.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, ink.copy(alpha = if (enabled) 0.25f else 0.1f)),
        modifier = Modifier.size(56.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = if (enabled) ink else ink.copy(alpha = 0.3f), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        }
    }
}
