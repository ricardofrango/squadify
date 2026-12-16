package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import squadcall.app.shared.generated.resources.ic_warning
import squadcall.app.shared.generated.resources.sub_move_earlier
import squadcall.app.shared.generated.resources.sub_move_later
import squadcall.app.shared.generated.resources.sub_move_now
import squadcall.app.shared.generated.resources.sub_move_range
import squadcall.app.shared.generated.resources.sub_move_range_half
import squadcall.app.shared.generated.resources.sub_move_logged
import squadcall.app.shared.generated.resources.sub_move_logged_half
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
        // The edit-a-goal-or-card kinds (EventEdit.kt) never come from a substitution's move; the edit sheet words them.
        SubstitutionClashKind.EVENT_NOT_EDITABLE,
        SubstitutionClashKind.ASSIST_IS_SCORER,
        SubstitutionClashKind.ASSIST_WITHOUT_SCORER,
        SubstitutionClashKind.PLAYER_NOT_CALLED_UP -> SubstitutionClashCopy(Res.string.sub_clash_not_a_sub, emptyList())
    }
}

/**
 * The reason under the minute: the shared rule's refusal of the minute picked ([ruleRefusal]), else the server's
 * refusal of the last save ([serverError]) but only while the picker is still on what was sent ([lastSaved],
 * as (minute, half)); stepped elsewhere, that refusal is no longer about what's shown.
 */
internal fun substitutionMoveReason(ruleRefusal: String?, serverError: String?, lastSaved: Pair<Int, Int>?, current: Pair<Int, Int>): String? =
    ruleRefusal ?: serverError?.takeIf { lastSaved == current }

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
    val sheetColor = if (dark) CarbonGray else Color.White
    val secondary = text.copy(alpha = 0.78f)
    val muted = text.copy(alpha = 0.62f)
    val errorColor = if (dark) ErrorOnDark else ErrorOnLight

    val halves = matchHalves(match, liveMinute)
    val initialPeriod = remember(pair.out.id) {
        if (halves.size < 2) 1
        else (pair.out.period ?: if (match.secondHalfStartedAt == null || pair.out.createdAt < match.secondHalfStartedAt!!) 1 else 2).coerceIn(1, 2)
    }
    var period by remember(pair.out.id) { mutableStateOf(initialPeriod) }
    var minute by remember(pair.out.id) { mutableStateOf(pair.out.minute) }
    // The (minute, half) last sent: the server's [error] is about it, and only it.
    var lastSaved by remember(pair.out.id) { mutableStateOf<Pair<Int, Int>?>(null) }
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
        containerColor = sheetColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        scrimColor = Color.Black.copy(alpha = if (dark) 0.55f else 0.32f),
        dragHandle = {
            Box(Modifier.padding(top = 10.dp).size(width = 32.dp, height = 4.dp).background(if (dark) Color.White.copy(alpha = 0.3f) else CarbonGray.copy(alpha = 0.25f), RoundedCornerShape(2.dp)))
        }
    ) {
        // While saving, everything but the Save button's own spinner is locked and faded.
        val lock = if (saving) 0.38f else 1f
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 34.dp).navigationBarsPadding()) {
            Column(Modifier.alpha(lock)) {
                Text(stringResource(Res.string.sub_move_title), color = text, style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold))
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(24.dp).background(if (dark) Color.White.copy(alpha = 0.12f) else DeepCarbon.copy(alpha = 0.08f), CircleShape), contentAlignment = Alignment.Center) {
                        Text("⇄", color = text, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("$outName → $inName", color = secondary, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium))
                }
            }
            if (halves.size == 2) {
                ChoiceSegments(
                    options = listOf(1, 2),
                    selected = period,
                    label = { stringResource(if (it == 1) Res.string.label_first_half else Res.string.label_second_half) },
                    onSelected = { half ->
                        period = half
                        halves.getOrNull(half - 1)?.let { minute = minute.coerceIn(it.first, it.last) }
                    },
                    modifier = Modifier.padding(top = 20.dp).alpha(lock),
                    ink = text,
                    inkOn = sheetColor,
                    enabled = !saving
                )
            }
            val reason = substitutionMoveReason(refused?.let { substitutionClashText(it, nameOf) }, error, lastSaved, minute to period)
            Row(Modifier.fillMaxWidth().padding(top = 22.dp).alpha(lock), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                RoundStepButton("", onClick = { minute = (minute - 1).coerceIn(range.first, range.last) }, enabled = minute > range.first && !saving, dark = dark, size = 64.dp, symbol = StepSymbol.Minus, description = stringResource(Res.string.sub_move_earlier))
                Text(
                    minuteLabel,
                    color = if (reason != null) errorColor else text,
                    style = MaterialTheme.typography.displayMedium.copy(fontSize = 56.sp, lineHeight = 64.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp).width(128.dp).semantics { contentDescription = minuteLabel }
                )
                RoundStepButton("", onClick = { minute = (minute + 1).coerceIn(range.first, range.last) }, enabled = minute < range.last && !saving, dark = dark, size = 64.dp, symbol = StepSymbol.Plus, description = stringResource(Res.string.sub_move_later))
            }
            val halfLabel = stringResource(if (period == 1) Res.string.label_first_half else Res.string.label_second_half)
            val now = if (liveMinute != null && range.last == liveMinute && (halves.size < 2 || period == 2)) " " + stringResource(Res.string.sub_move_now) else ""
            Text(
                (if (halves.size == 2) stringResource(Res.string.sub_move_range_half, halfLabel, range.first, range.last) else stringResource(Res.string.sub_move_range, range.first, range.last)) + now,
                color = muted,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).alpha(lock)
            )
            // A fixed two-line slot, so the buttons don't jump when a reason appears.
            Box(Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 44.dp).alpha(lock), contentAlignment = Alignment.TopCenter) {
                if (reason != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
                        Icon(painterResource(Res.drawable.ic_warning), contentDescription = null, tint = errorColor, modifier = Modifier.size(20.dp))
                        Text(reason, color = errorColor, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f, fill = false))
                    }
                } else {
                    Text(
                        if (halves.size == 2) stringResource(Res.string.sub_move_logged_half, minute, halfLabel) else stringResource(Res.string.sub_move_logged, minute),
                        color = muted,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                        textAlign = TextAlign.Center
                    )
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(
                    text = stringResource(Res.string.btn_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).alpha(lock),
                    enabled = !saving,
                    neutral = !dark,
                    color = if (dark) Color.White else null
                )
                PrimaryLoadingButton(
                    text = Res.string.sub_move_save,
                    submittingText = Res.string.btn_saving_changes,
                    isLoading = saving,
                    modifier = Modifier.weight(1f),
                    enabled = refused == null && !unchanged,
                    onClick = { lastSaved = minute to period; onSave(minute, period) }
                )
            }
        }
    }
}

// The reason's colour on the dark console and on the light sheet (the design canvas).
private val ErrorOnDark = Color(0xFFFF8A80)
private val ErrorOnLight = Color(0xFFC62828)
