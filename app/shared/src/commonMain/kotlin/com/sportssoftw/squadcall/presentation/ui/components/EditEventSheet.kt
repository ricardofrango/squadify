package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.EventPlayerOption
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchCallUpWithPlayer
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.PlayerAvailability
import com.sportssoftw.squadcall.model.PlayerPosition
import com.sportssoftw.squadcall.model.SubstitutionMoveCheck
import com.sportssoftw.squadcall.model.checkEventEdit
import com.sportssoftw.squadcall.model.eventPlayerOptions
import com.sportssoftw.squadcall.model.matchHalves
import com.sportssoftw.squadcall.presentation.ui.livematch.mins
import com.sportssoftw.squadcall.presentation.ui.matchdetails.previewFinishedDetails
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_cancel
import squadcall.app.shared.generated.resources.btn_save
import squadcall.app.shared.generated.resources.btn_saving_changes
import squadcall.app.shared.generated.resources.edit_assist_needs_scorer
import squadcall.app.shared.generated.resources.edit_back
import squadcall.app.shared.generated.resources.edit_minute_desc
import squadcall.app.shared.generated.resources.edit_card_title
import squadcall.app.shared.generated.resources.edit_colour_red
import squadcall.app.shared.generated.resources.edit_colour_yellow
import squadcall.app.shared.generated.resources.edit_field_assist
import squadcall.app.shared.generated.resources.edit_field_colour
import squadcall.app.shared.generated.resources.edit_field_goalkeeper
import squadcall.app.shared.generated.resources.edit_field_player
import squadcall.app.shared.generated.resources.edit_field_scorer
import squadcall.app.shared.generated.resources.edit_goal_title
import squadcall.app.shared.generated.resources.edit_group_off_pitch
import squadcall.app.shared.generated.resources.edit_group_on_pitch
import squadcall.app.shared.generated.resources.edit_logged
import squadcall.app.shared.generated.resources.edit_logged_half
import squadcall.app.shared.generated.resources.edit_none_assist
import squadcall.app.shared.generated.resources.edit_none_goalkeeper
import squadcall.app.shared.generated.resources.edit_none_scorer
import squadcall.app.shared.generated.resources.edit_picker_context
import squadcall.app.shared.generated.resources.edit_picker_context_half
import squadcall.app.shared.generated.resources.edit_picker_goalkeeper
import squadcall.app.shared.generated.resources.edit_row_comes_on
import squadcall.app.shared.generated.resources.edit_row_did_not_play
import squadcall.app.shared.generated.resources.edit_row_is_scorer
import squadcall.app.shared.generated.resources.edit_row_sent_off
import squadcall.app.shared.generated.resources.edit_row_went_off
import squadcall.app.shared.generated.resources.edit_type_hint
import squadcall.app.shared.generated.resources.ic_info
import squadcall.app.shared.generated.resources.ic_warning
import squadcall.app.shared.generated.resources.label_first_half
import squadcall.app.shared.generated.resources.label_second_half
import squadcall.app.shared.generated.resources.sub_move_earlier
import squadcall.app.shared.generated.resources.sub_move_later
import squadcall.app.shared.generated.resources.sub_move_now
import squadcall.app.shared.generated.resources.sub_move_range
import squadcall.app.shared.generated.resources.sub_move_range_half

// "Edit goal" / "Edit card" (TECHNICAL_DECISIONS §101), from the live Events tab and the finished match's Events tab:
// the Change minute sheet's look (half, − / + minute, the reason under it, Cancel / Save pinned at the bottom) with the
// record's own fields (scorer and assist, our goalkeeper, a card's player and colour). A field opens a second step in
// the same sheet to pick the player. Every change runs the shared checkEventEdit: a refused one shows why and can't be
// saved. The server checks again; its refusal stays under the minute until something is changed.

private enum class Picker { SCORER, ASSIST, GOALKEEPER, PLAYER }

private val PickerSaver: Saver<Picker?, Any> = Saver(save = { it?.name ?: "" }, restore = { (it as String).takeIf { n -> n.isNotEmpty() }?.let(Picker::valueOf) })

/**
 * Edits [event], one of the match's goals or cards. [callUps]: the squad, in the call-up's order. [liveMinute]: the running
 * clock's minute while a half is played (no later minute can be picked); null at half time and after the game. [saving]: the
 * save is on its way, everything locks. [onSave] gets the request to send. [error]: the server's refusal of the last save,
 * in words. Dark on the live console (a game not finished), light after it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditEventSheet(
    match: Match,
    callUps: List<MatchCallUpWithPlayer>,
    events: List<MatchEvent>,
    event: MatchEvent,
    opponentName: String,
    liveMinute: Int?,
    saving: Boolean,
    onSave: (EditMatchEventRequest) -> Unit,
    onDismiss: () -> Unit,
    error: String? = null
) {
    val kind = editEventKind(event) ?: return
    val ink = SheetInk(dark = match.status != MatchStatus.FINISHED)
    val halves = matchHalves(match, liveMinute)
    val twoHalves = halves.size == 2
    val squad = remember(callUps) { callUps.map { it.callUp } }
    val names = remember(callUps) { callUps.associate { it.player.id to "${it.player.firstName} ${it.player.lastName}" } }
    fun nameOf(id: String) = names[id] ?: "-"
    val opponentCard = kind == EditEventKind.CARD && event.isOpponent

    val initial = remember(event.id) {
        val assist = events.firstOrNull { it.type == EventType.ASSIST && it.relatedEventId == event.id }
        editEventDraft(event, assist, eventHalf(event, match, halves.size))
    }
    // Saveable: a rotation keeps the draft, the open picker and the draft last sent.
    var draftOrNull by rememberSaveable(event.id, stateSaver = EditEventDraftSaver) { mutableStateOf<EditEventDraft?>(initial) }
    val draft = draftOrNull ?: initial
    var picking by rememberSaveable(event.id, stateSaver = PickerSaver) { mutableStateOf<Picker?>(null) }
    // The draft last sent: the server's [error] is about it, and only it.
    var lastSaved by rememberSaveable(event.id, stateSaver = EditEventDraftSaver) { mutableStateOf<EditEventDraft?>(null) }

    val request = draft.toRequest(kind, opponentCard)
    val clash = remember(match, squad, events, event.id, request, liveMinute) {
        (checkEventEdit(match, squad, events, event.id, request, liveMinute) as? SubstitutionMoveCheck.Refused)?.clash
    }
    val options = remember(match, squad, events, draft.minute, draft.period, liveMinute) {
        eventPlayerOptions(match, squad, events, draft.minute, draft.period, liveMinute = liveMinute)
    }
    val reason = clash?.let { editClashText(it, event, options, ::nameOf) } ?: error?.takeIf { lastSaved == draft }
    val unchanged = draft == initial
    val range = halves.getOrNull(draft.period - 1) ?: (0..0)
    val halfLabel = stringResource(if (draft.period == 1) Res.string.label_first_half else Res.string.label_second_half)

    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val windowWidth = with(density) { window.width.toDp() }
    val landscape = window.width > window.height && windowWidth >= MediumWidth
    val padX = if (windowWidth <= 360.dp) 20.dp else 24.dp
    val lock = if (saving) 0.38f else 1f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 680.dp,
        containerColor = ink.sheet,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        scrimColor = Color.Black.copy(alpha = if (ink.dark) 0.55f else 0.32f),
        dragHandle = {
            Box(Modifier.padding(top = 10.dp).size(width = 32.dp, height = 4.dp).background(if (ink.dark) Color.White.copy(alpha = 0.3f) else CarbonGray.copy(alpha = 0.25f), RoundedCornerShape(2.dp)))
        }
    ) {
        Column(Modifier.fillMaxWidth()) {
            // Fixed head: the title (a back arrow in a picker) and what's being edited.
            Column(Modifier.padding(horizontal = padX).padding(top = if (landscape) 4.dp else 12.dp)) {
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    val current = picking
                    if (current != null) {
                        SheetBackButton(stringResource(Res.string.edit_back), { picking = null }, ink, Modifier.offset(x = (-12).dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(
                                when (current) {
                                    Picker.SCORER -> Res.string.edit_field_scorer
                                    Picker.ASSIST -> Res.string.edit_field_assist
                                    Picker.PLAYER -> Res.string.edit_field_player
                                    Picker.GOALKEEPER -> Res.string.edit_picker_goalkeeper
                                    null -> if (kind == EditEventKind.CARD) Res.string.edit_card_title else Res.string.edit_goal_title
                                }
                            ),
                            color = ink.text,
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                        )
                        if (current == null) {
                            val summary = editSummary(kind, draft, opponentName, event.isOpponent, ::nameOf)
                            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                val tone = markColor(summary.tone, ink)
                                Box(Modifier.size(24.dp).background(tone.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) {
                                    Text(summary.mark, color = tone, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(summary.resource, *summary.args.toTypedArray()),
                                    color = ink.text.copy(alpha = 0.78f),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // The body scrolls; the buttons below it never do.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = padX)) {
                val current = picking
                if (current == null) {
                    val minutePane: @Composable () -> Unit = {
                        Column(Modifier.alpha(lock)) {
                            if (twoHalves) {
                                ChoiceSegments(
                                    options = listOf(1, 2),
                                    selected = draft.period,
                                    label = { stringResource(if (it == 1) Res.string.label_first_half else Res.string.label_second_half) },
                                    onSelected = { half -> halves.getOrNull(half - 1)?.let { draftOrNull = draft.inHalf(half, it) } },
                                    modifier = Modifier.padding(top = if (landscape) 4.dp else 18.dp),
                                    ink = ink.text,
                                    inkOn = ink.sheet,
                                    enabled = !saving
                                )
                            }
                            MinuteStepper(
                                minute = draft.minute,
                                range = range,
                                red = clash != null,
                                ink = ink,
                                enabled = !saving,
                                modifier = Modifier.padding(top = if (landscape) 12.dp else 20.dp),
                                onMinute = { draftOrNull = draft.copy(minute = it) }
                            )
                            val now = if (liveMinute != null && range.last == liveMinute && (!twoHalves || draft.period == 2)) " " + stringResource(Res.string.sub_move_now) else ""
                            Text(
                                (if (twoHalves) stringResource(Res.string.sub_move_range_half, halfLabel, range.first, range.last) else stringResource(Res.string.sub_move_range, range.first, range.last)) + now,
                                color = ink.muted,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                            )
                        }
                    }
                    val fieldsPane: @Composable () -> Unit = {
                        Column(Modifier.fillMaxWidth().padding(top = if (landscape) 0.dp else 16.dp)) {
                            when (kind) {
                                EditEventKind.OUR_GOAL -> {
                                    PickerFieldRow(
                                        stringResource(Res.string.edit_field_scorer),
                                        draft.scorerId?.let(::nameOf) ?: stringResource(Res.string.edit_none_scorer),
                                        none = draft.scorerId == null, onClick = { picking = Picker.SCORER }, ink = ink, enabled = !saving
                                    )
                                    PickerFieldRow(
                                        stringResource(Res.string.edit_field_assist),
                                        draft.assistId?.let(::nameOf) ?: stringResource(Res.string.edit_none_assist),
                                        none = draft.assistId == null, onClick = { picking = Picker.ASSIST }, ink = ink, enabled = !saving && draft.scorerId != null,
                                        disabledReason = if (draft.scorerId == null) stringResource(Res.string.edit_assist_needs_scorer) else null
                                    )
                                }
                                EditEventKind.OPPONENT_GOAL -> PickerFieldRow(
                                    stringResource(Res.string.edit_field_goalkeeper),
                                    draft.goalkeeperId?.let(::nameOf) ?: stringResource(Res.string.edit_none_goalkeeper),
                                    none = draft.goalkeeperId == null, onClick = { picking = Picker.GOALKEEPER }, ink = ink, enabled = !saving
                                )
                                EditEventKind.OWN_GOAL -> Unit
                                EditEventKind.CARD -> {
                                    if (!opponentCard) PickerFieldRow(
                                        stringResource(Res.string.edit_field_player), draft.playerId?.let(::nameOf) ?: "-",
                                        none = false, onClick = { picking = Picker.PLAYER }, ink = ink, enabled = !saving
                                    )
                                    Box(Modifier.fillMaxWidth().height(1.dp).background(ink.hairline))
                                    Column(Modifier.padding(top = 10.dp).alpha(lock)) {
                                        Text(stringResource(Res.string.edit_field_colour), color = ink.muted, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium))
                                        ChoiceSegments(
                                            options = listOf(EventType.YELLOW_CARD, EventType.RED_CARD),
                                            selected = draft.type,
                                            label = { stringResource(if (it == EventType.RED_CARD) Res.string.edit_colour_red else Res.string.edit_colour_yellow) },
                                            onSelected = { draftOrNull = draft.copy(type = it) },
                                            modifier = Modifier.padding(top = 6.dp),
                                            ink = ink.text,
                                            inkOn = ink.sheet,
                                            enabled = !saving,
                                            leading = { type ->
                                                Box(Modifier.size(width = 11.dp, height = 15.dp).background(if (type == EventType.RED_CARD) CardRed else CardYellow, RoundedCornerShape(2.dp)))
                                            }
                                        )
                                    }
                                }
                            }
                            if (kind == EditEventKind.OPPONENT_GOAL || kind == EditEventKind.OWN_GOAL) {
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 10.dp).alpha(lock),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(painterResource(Res.drawable.ic_info), contentDescription = null, tint = ink.muted, modifier = Modifier.size(18.dp))
                                    Text(stringResource(Res.string.edit_type_hint), color = ink.muted, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp))
                                }
                            }
                            // A fixed two-line slot, so the buttons don't jump when a reason appears.
                            Box(Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 44.dp).alpha(lock)) {
                                if (reason != null) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
                                        Icon(painterResource(Res.drawable.ic_warning), contentDescription = null, tint = ink.error, modifier = Modifier.size(20.dp))
                                        Text(reason, color = ink.error, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f, fill = false))
                                    }
                                } else {
                                    Text(
                                        if (twoHalves) stringResource(Res.string.edit_logged_half, initial.minute, stringResource(if (initial.period == 1) Res.string.label_first_half else Res.string.label_second_half))
                                        else stringResource(Res.string.edit_logged, initial.minute),
                                        color = ink.muted,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                        }
                    }
                    if (landscape) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            Box(Modifier.weight(1f)) { minutePane() }
                            Box(Modifier.weight(1f)) { fieldsPane() }
                        }
                    } else {
                        minutePane()
                        fieldsPane()
                    }
                } else {
                    PickerStep(
                        picker = current, draft = draft, match = match, callUps = callUps, options = options, squad = squad, events = events,
                        half = halfLabel, twoHalves = twoHalves, ink = ink, liveMinute = liveMinute,
                        onPick = { picked ->
                            draftOrNull = when (current) {
                                Picker.SCORER -> draft.withScorer(picked)
                                Picker.ASSIST -> draft.copy(assistId = picked)
                                Picker.GOALKEEPER -> draft.copy(goalkeeperId = picked)
                                Picker.PLAYER -> draft.copy(playerId = picked)
                            }
                            picking = null
                        }
                    )
                }
            }

            if (picking == null) {
                // Pinned buttons, under a hairline.
                Box(Modifier.fillMaxWidth().height(1.dp).background(ink.hairline))
                Row(
                    Modifier.padding(horizontal = padX).padding(top = 10.dp, bottom = if (landscape) 12.dp else 28.dp).navigationBarsPadding(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SecondaryButton(
                        text = stringResource(Res.string.btn_cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).alpha(lock),
                        enabled = !saving,
                        neutral = !ink.dark,
                        color = if (ink.dark) Color.White else null
                    )
                    PrimaryLoadingButton(
                        text = Res.string.btn_save,
                        submittingText = Res.string.btn_saving_changes,
                        isLoading = saving,
                        modifier = Modifier.weight(1f),
                        enabled = clash == null && !unchanged,
                        onClick = { lastSaved = draft; onSave(request) }
                    )
                }
            }
        }
    }
}

/** The stepper of the Change minute sheet: − and + within [range] around the big minute, which turns red while [red]. */
@Composable
private fun MinuteStepper(minute: Int, range: IntRange, red: Boolean, ink: SheetInk, enabled: Boolean, modifier: Modifier = Modifier, onMinute: (Int) -> Unit) {
    val label = mins(minute)
    val description = stringResource(Res.string.edit_minute_desc, minute)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        RoundStepButton("", onClick = { onMinute((minute - 1).coerceIn(range.first, range.last)) }, enabled = minute > range.first && enabled, dark = ink.dark, size = 64.dp, symbol = StepSymbol.Minus, description = stringResource(Res.string.sub_move_earlier))
        Text(
            label,
            color = if (red) ink.error else ink.text,
            style = MaterialTheme.typography.displayMedium.copy(fontSize = 56.sp, lineHeight = 64.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp).width(128.dp).semantics { contentDescription = description }
        )
        RoundStepButton("", onClick = { onMinute((minute + 1).coerceIn(range.first, range.last)) }, enabled = minute < range.last && enabled, dark = ink.dark, size = 64.dp, symbol = StepSymbol.Plus, description = stringResource(Res.string.sub_move_later))
    }
}

/**
 * The second step: who to pick for [picker], listed for the minute and half being edited. A scorer or assist-giver must be on
 * the pitch then, so the others are listed dimmed under "not on the pitch at N'" with why; a goalkeeper or a card's player can be any
 * called-up player (a card never needs its player on the pitch). "None" first when the field can be empty.
 */
@Composable
private fun PickerStep(
    picker: Picker,
    draft: EditEventDraft,
    match: Match,
    callUps: List<MatchCallUpWithPlayer>,
    squad: List<com.sportssoftw.squadcall.model.MatchCallUp>,
    events: List<MatchEvent>,
    options: List<EventPlayerOption>,
    half: String,
    twoHalves: Boolean,
    ink: SheetInk,
    liveMinute: Int?,
    onPick: (String?) -> Unit
) {
    val byId = remember(callUps) { callUps.associateBy { it.player.id } }
    val current = when (picker) {
        Picker.SCORER -> draft.scorerId
        Picker.ASSIST -> draft.assistId
        Picker.GOALKEEPER -> draft.goalkeeperId
        Picker.PLAYER -> draft.playerId
    }
    val context = if (twoHalves) stringResource(Res.string.edit_picker_context_half, draft.minute, half) else stringResource(Res.string.edit_picker_context, draft.minute)
    // Who can be picked at the minute: for an assist the scorer is marked, as they can't give their own assist.
    val choices = remember(picker, draft.minute, draft.period, draft.scorerId, options, events, match, squad, liveMinute) {
        if (picker == Picker.SCORER || picker == Picker.ASSIST) {
            if (picker == Picker.ASSIST) eventPlayerOptions(match, squad, events, draft.minute, draft.period, scorerId = draft.scorerId, liveMinute = liveMinute) else options
        } else {
            val ordered = callUps.sortedBy { if (it.player.position == PlayerPosition.GOALKEEPER && picker == Picker.GOALKEEPER) 0 else 1 }
            ordered.map { EventPlayerOption(it.player.id, PlayerAvailability.ON_PITCH) }
        }
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(context, color = ink.muted, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"), modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
        if (picker != Picker.PLAYER) {
            PlayerChoiceRow(
                name = stringResource(
                    when (picker) {
                        Picker.SCORER -> Res.string.edit_none_scorer
                        Picker.ASSIST -> Res.string.edit_none_assist
                        else -> Res.string.edit_none_goalkeeper
                    }
                ),
                badgeText = "–", photoUrl = null, selected = current == null, onClick = { onPick(null) }, ink = ink, none = true
            )
        }
        // The scorer of the goal is on the pitch: dimmed at the end of that group ("is the scorer"), never under "not on the pitch".
        val (scorer, rest) = choices.partition { it.availability == PlayerAvailability.IS_SCORER }
        val (on, off) = rest.partition { it.choosable }
        val grouped = picker == Picker.SCORER || picker == Picker.ASSIST
        if (grouped && (on.isNotEmpty() || scorer.isNotEmpty())) GroupHeading(stringResource(Res.string.edit_group_on_pitch), ink)
        (on + scorer).forEach { option -> byId[option.playerId]?.let { PlayerRow(it, option, current, ink, onPick) } }
        if (off.isNotEmpty()) {
            GroupHeading(stringResource(Res.string.edit_group_off_pitch, draft.minute), ink)
            off.forEach { option -> byId[option.playerId]?.let { PlayerRow(it, option, current, ink, onPick) } }
        }
    }
}

@Composable
private fun GroupHeading(text: String, ink: SheetInk) {
    Text(
        text,
        color = ink.muted,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
    )
}

@Composable
private fun PlayerRow(row: MatchCallUpWithPlayer, option: EventPlayerOption, current: String?, ink: SheetInk, onPick: (String?) -> Unit) {
    val player = row.player
    val at = option.minute?.let(::mins) ?: "-"
    val sub = when (option.availability) {
        PlayerAvailability.ON_PITCH -> null
        PlayerAvailability.COMES_ON -> stringResource(Res.string.edit_row_comes_on, at)
        PlayerAvailability.WENT_OFF -> stringResource(Res.string.edit_row_went_off, at)
        PlayerAvailability.SENT_OFF -> stringResource(Res.string.edit_row_sent_off, at)
        PlayerAvailability.DID_NOT_PLAY -> stringResource(Res.string.edit_row_did_not_play)
        PlayerAvailability.IS_SCORER -> stringResource(Res.string.edit_row_is_scorer)
    }
    PlayerChoiceRow(
        name = "${player.firstName} ${player.lastName}",
        badgeText = player.shirtNumber?.toString() ?: initialsOf(player.firstName, player.lastName),
        photoUrl = player.photoUrl,
        selected = player.id == current,
        onClick = { onPick(player.id) },
        ink = ink,
        sub = sub,
        enabled = option.choosable
    )
}

private val CardYellow = Color(0xFFF1C40F)
private val CardRed = Color(0xFFE53935)

private fun markColor(tone: EditMarkTone, ink: SheetInk): Color = when (tone) {
    EditMarkTone.GREEN -> if (ink.dark) Color(0xFF66BB6A) else Color(0xFF2E7D32)
    EditMarkTone.MUTED -> ink.muted
    EditMarkTone.YELLOW -> if (ink.dark) Color(0xFFF1C40F) else Color(0xFF7A5200)
    EditMarkTone.RED -> if (ink.dark) Color(0xFFEF5350) else Color(0xFFC62828)
}

// ---- Previews: the sample game of the finished match (g1 our goal with an assist, g2 theirs, y1 a yellow card) ----

@Composable
private fun EditEventSheetPreview(eventId: String, live: Boolean) {
    val details = previewFinishedDetails(canSeeRecord = true)
    val match = if (live) details.match.copy(status = MatchStatus.LIVE, fullTimeMinute = null, firstHalfEndMinute = 26) else details.match
    SquadcallTheme {
        EditEventSheet(
            match = match, callUps = details.callUps, events = details.events, event = details.events.first { it.id == eventId },
            opponentName = "Fontelas", liveMinute = if (live) 48 else null, saving = false, onSave = {}, onDismiss = {}
        )
    }
}

@Preview
@Composable
private fun EditGoalSheetLightPreview() = EditEventSheetPreview("g1", live = false)

@Preview
@Composable
private fun EditGoalSheetDarkPreview() = EditEventSheetPreview("g1", live = true)

@Preview
@Composable
private fun EditOpponentGoalSheetPreview() = EditEventSheetPreview("g2", live = false)

@Preview
@Composable
private fun EditCardSheetDarkPreview() = EditEventSheetPreview("y1", live = true)

@Preview(widthDp = 360)
@Composable
private fun EditCardSheetNarrowPreview() = EditEventSheetPreview("y1", live = false)

@Preview(widthDp = 844, heightDp = 390)
@Composable
private fun EditGoalSheetLandscapePreview() = EditEventSheetPreview("g1", live = true)
