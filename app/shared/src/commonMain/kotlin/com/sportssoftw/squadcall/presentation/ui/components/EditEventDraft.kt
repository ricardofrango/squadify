package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import com.sportssoftw.squadcall.data.remote.ApiException
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.EventPlayerOption
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchCallUp
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.PlayerAvailability
import com.sportssoftw.squadcall.model.SubstitutionClash
import com.sportssoftw.squadcall.model.SubstitutionClashKind
import com.sportssoftw.squadcall.model.eventPlayerOptions
import com.sportssoftw.squadcall.presentation.ui.livematch.mins
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.edit_clash_assist_without_scorer
import squadcall.app.shared.generated.resources.edit_clash_red_before_coming_on
import squadcall.app.shared.generated.resources.edit_clash_red_before_sub
import squadcall.app.shared.generated.resources.edit_clash_later_own_goal
import squadcall.app.shared.generated.resources.edit_save_conflict_body
import squadcall.app.shared.generated.resources.edit_save_failed_body
import squadcall.app.shared.generated.resources.msg_permission_denied
import squadcall.app.shared.generated.resources.edit_clash_comes_on
import squadcall.app.shared.generated.resources.edit_clash_did_not_play
import squadcall.app.shared.generated.resources.edit_clash_later_assist
import squadcall.app.shared.generated.resources.edit_clash_later_foul
import squadcall.app.shared.generated.resources.edit_clash_later_goal
import squadcall.app.shared.generated.resources.edit_clash_later_shot
import squadcall.app.shared.generated.resources.edit_clash_not_called_up
import squadcall.app.shared.generated.resources.edit_clash_not_editable
import squadcall.app.shared.generated.resources.edit_clash_scorer_is_assist
import squadcall.app.shared.generated.resources.edit_clash_went_off
import squadcall.app.shared.generated.resources.label_event_goal
import squadcall.app.shared.generated.resources.label_event_goal_goalkeeper
import squadcall.app.shared.generated.resources.label_event_goal_unattributed
import squadcall.app.shared.generated.resources.label_event_goal_with_assist
import squadcall.app.shared.generated.resources.label_event_own_goal
import squadcall.app.shared.generated.resources.label_event_red_card
import squadcall.app.shared.generated.resources.label_event_yellow_card
import squadcall.app.shared.generated.resources.sub_clash_event
import squadcall.app.shared.generated.resources.sub_clash_in_sent_off
import squadcall.app.shared.generated.resources.sub_clash_out_not_on

// The pure part of "Edit goal / Edit card" (TECHNICAL_DECISIONS §101): what a record lets the coach change, the
// draft the sheet edits, the request it saves, the summary under the title and the words of a refusal. The
// sheet (EditEventSheet.kt) and both view models use these; the rule itself is the shared checkEventEdit.

/** Which fields a logged record has to edit. */
internal enum class EditEventKind { OUR_GOAL, OPPONENT_GOAL, OWN_GOAL, CARD }

/** What kind of edit [event] takes; null for a record that can't be edited here (shots, fouls, corners, substitutions, assists). */
internal fun editEventKind(event: MatchEvent): EditEventKind? = when (event.type) {
    EventType.GOAL -> if (event.isOpponent) EditEventKind.OPPONENT_GOAL else EditEventKind.OUR_GOAL
    EventType.OWN_GOAL -> EditEventKind.OWN_GOAL
    EventType.YELLOW_CARD, EventType.RED_CARD -> EditEventKind.CARD
    else -> null
}

/** The half [event] was in (1 or 2): the stored one, else told from when it was logged. Always 1 in a one-half game. */
internal fun eventHalf(event: MatchEvent, match: Match, halfCount: Int): Int {
    if (halfCount < 2) return 1
    val secondHalfStartedAt = match.secondHalfStartedAt
    return (event.period ?: if (secondHalfStartedAt == null || event.createdAt < secondHalfStartedAt) 1 else 2).coerceIn(1, 2)
}

/** What the sheet is editing: the fields of every kind of record, only the ones of its [EditEventKind] used. */
internal data class EditEventDraft(
    val minute: Int,
    val period: Int,
    val scorerId: String? = null,
    val assistId: String? = null,
    val goalkeeperId: String? = null,
    val playerId: String? = null,
    val type: EventType
) {
    /** A half picked: the minute stays inside it ([range]). */
    fun inHalf(half: Int, range: IntRange) = copy(period = half, minute = minute.coerceIn(range.first, range.last))

    /** A scorer picked (null: none). Without a scorer there's no assist, so it goes too; so does an assist given by the one now scoring. */
    fun withScorer(id: String?) = copy(scorerId = id, assistId = if (id == null || id == assistId) null else assistId)
}

/** The draft of [event] as logged: [assist] is the ASSIST linked to it (an our-goal's), [half] where it happened. */
internal fun editEventDraft(event: MatchEvent, assist: MatchEvent?, half: Int) = EditEventDraft(
    minute = event.minute,
    period = half,
    scorerId = if (editEventKind(event) == EditEventKind.OUR_GOAL) event.playerId else null,
    assistId = assist?.playerId,
    goalkeeperId = event.goalkeeperPlayerId,
    playerId = if (editEventKind(event) == EditEventKind.CARD || editEventKind(event) == EditEventKind.OWN_GOAL) event.playerId else null,
    type = event.type
)

/** The request that saves [draft]: every field of [kind] sent (a full replacement), the others left out. [opponentCard]: an opponent's card has no player. */
internal fun EditEventDraft.toRequest(kind: EditEventKind, opponentCard: Boolean = false) = when (kind) {
    EditEventKind.OUR_GOAL -> EditMatchEventRequest(minute, period, playerId = scorerId, assistPlayerId = assistId)
    EditEventKind.OPPONENT_GOAL -> EditMatchEventRequest(minute, period, goalkeeperPlayerId = goalkeeperId)
    EditEventKind.OWN_GOAL -> EditMatchEventRequest(minute, period)
    EditEventKind.CARD -> EditMatchEventRequest(minute, period, playerId = if (opponentCard) null else playerId, type = type)
}

/** What the title's mark looks like: green for ours, muted for theirs, the card's colour. */
internal enum class EditMarkTone { GREEN, MUTED, YELLOW, RED }

/** The summary under the title: the mark ("G", "OG", "Y", "R"), its tone, and the text (which string, and what fills it). */
internal data class EditSummary(val mark: String, val tone: EditMarkTone, val resource: StringResource, val args: List<String>)

/**
 * The line under the sheet's title for the record as edited so far, in the words of the Events rows. [nameOf]: a
 * player's name by id, null when unknown; [opponent]: the other team's name; [opponentEvent]: the record is theirs.
 */
internal fun editSummary(kind: EditEventKind, draft: EditEventDraft, opponent: String, opponentEvent: Boolean, nameOf: (String) -> String?): EditSummary {
    fun name(id: String?) = id?.let(nameOf) ?: "-"
    return when (kind) {
        EditEventKind.OUR_GOAL -> when {
            draft.scorerId != null && draft.assistId != null ->
                EditSummary("G", EditMarkTone.GREEN, Res.string.label_event_goal_with_assist, listOf(name(draft.scorerId), name(draft.assistId)))
            draft.scorerId != null -> EditSummary("G", EditMarkTone.GREEN, Res.string.label_event_goal, listOf(name(draft.scorerId)))
            else -> EditSummary("G", EditMarkTone.GREEN, Res.string.label_event_goal_unattributed, emptyList())
        }
        EditEventKind.OPPONENT_GOAL ->
            if (draft.goalkeeperId != null) EditSummary("G", EditMarkTone.MUTED, Res.string.label_event_goal_goalkeeper, listOf(opponent, name(draft.goalkeeperId)))
            else EditSummary("G", EditMarkTone.MUTED, Res.string.label_event_goal, listOf(opponent))
        EditEventKind.OWN_GOAL ->
            if (opponentEvent) EditSummary("OG", EditMarkTone.GREEN, Res.string.label_event_own_goal, listOf(opponent))
            else EditSummary("OG", EditMarkTone.MUTED, Res.string.label_event_own_goal, listOf(draft.playerId?.let(nameOf) ?: opponent))
        EditEventKind.CARD ->
            if (draft.type == EventType.RED_CARD) EditSummary("R", EditMarkTone.RED, Res.string.label_event_red_card, listOf(if (opponentEvent) opponent else name(draft.playerId)))
            else EditSummary("Y", EditMarkTone.YELLOW, Res.string.label_event_yellow_card, listOf(if (opponentEvent) opponent else name(draft.playerId)))
    }
}

/**
 * Why an edit of [edited] is refused ([clash]), in words. A goal's scorer or assist-giver off the pitch is told by
 * what they were doing then ([options]: who is on the pitch at the minute picked, from eventPlayerOptions); a red
 * card refused for the player's later events says what they did. Anything else is worded like a substitution's
 * clash. [nameOf]: a player's name by id.
 */
internal fun editClashCopy(clash: SubstitutionClash, edited: MatchEvent?, options: List<EventPlayerOption>, nameOf: (String) -> String): SubstitutionClashCopy {
    val who = clash.playerId?.let(nameOf) ?: "-"
    val at = clash.minute?.let(::mins) ?: "-"
    return when (clash.kind) {
        SubstitutionClashKind.EVENT_NOT_EDITABLE -> SubstitutionClashCopy(Res.string.edit_clash_not_editable, emptyList())
        SubstitutionClashKind.ASSIST_IS_SCORER -> SubstitutionClashCopy(Res.string.edit_clash_scorer_is_assist, emptyList())
        SubstitutionClashKind.ASSIST_WITHOUT_SCORER -> SubstitutionClashCopy(Res.string.edit_clash_assist_without_scorer, emptyList())
        SubstitutionClashKind.PLAYER_NOT_CALLED_UP -> SubstitutionClashCopy(Res.string.edit_clash_not_called_up, listOf(who))
        SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH ->
            if (edited.isCard()) {
                val resource = when (clash.eventType) {
                    EventType.GOAL -> Res.string.edit_clash_later_goal
                    EventType.OWN_GOAL -> Res.string.edit_clash_later_own_goal
                    EventType.ASSIST -> Res.string.edit_clash_later_assist
                    EventType.SHOT, EventType.SHOT_ON_GOAL -> Res.string.edit_clash_later_shot
                    EventType.FOUL -> Res.string.edit_clash_later_foul
                    else -> Res.string.sub_clash_event
                }
                SubstitutionClashCopy(resource, listOf(who, at))
            } else {
                val option = options.firstOrNull { it.playerId == clash.playerId }
                val minute = option?.minute?.let(::mins) ?: at
                when (option?.availability) {
                    PlayerAvailability.COMES_ON -> SubstitutionClashCopy(Res.string.edit_clash_comes_on, listOf(who, minute))
                    PlayerAvailability.WENT_OFF -> SubstitutionClashCopy(Res.string.edit_clash_went_off, listOf(who, minute))
                    PlayerAvailability.SENT_OFF -> SubstitutionClashCopy(Res.string.sub_clash_in_sent_off, listOf(who, minute))
                    PlayerAvailability.DID_NOT_PLAY -> SubstitutionClashCopy(Res.string.edit_clash_did_not_play, listOf(who))
                    PlayerAvailability.IS_SCORER -> SubstitutionClashCopy(Res.string.edit_clash_scorer_is_assist, emptyList())
                    PlayerAvailability.ON_PITCH, null -> SubstitutionClashCopy(Res.string.sub_clash_out_not_on, listOf(who, at))
                }
            }
        // A red card (new, moved, given to another or turned from a yellow) is why a substitution or a substitution-in no longer fits.
        SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH ->
            if (edited.isCard()) SubstitutionClashCopy(Res.string.edit_clash_red_before_sub, listOf(who, at)) else substitutionClashCopy(clash, nameOf)
        SubstitutionClashKind.IN_PLAYER_SENT_OFF ->
            if (edited.isCard()) SubstitutionClashCopy(Res.string.edit_clash_red_before_coming_on, listOf(who, at)) else substitutionClashCopy(clash, nameOf)
        else -> substitutionClashCopy(clash, nameOf)
    }
}

private fun MatchEvent?.isCard() = this?.type == EventType.YELLOW_CARD || this?.type == EventType.RED_CARD

/** [editClashCopy] as text outside composition: a view model's refusal line. */
internal suspend fun editClashMessage(clash: SubstitutionClash, edited: MatchEvent?, options: List<EventPlayerOption>, nameOf: (String) -> String): String {
    val copy = editClashCopy(clash, edited, options, nameOf)
    return getString(copy.resource, *copy.args.toTypedArray())
}

/** [editClashCopy] as text in a composable: the reason under the minute. */
@Composable
internal fun editClashText(clash: SubstitutionClash, edited: MatchEvent?, options: List<EventPlayerOption>, nameOf: (String) -> String): String {
    val copy = editClashCopy(clash, edited, options, nameOf)
    return stringResource(copy.resource, *copy.args.toTypedArray())
}

/**
 * The words for the server's refusal ([clash]) of [request], an edit of [eventId] in [events]: who is on the pitch at the
 * minute and half it asked for is worked out from the same events, as the sheet does. For a view model's refusal line.
 */
internal suspend fun editRefusalMessage(
    match: Match,
    callUps: List<MatchCallUp>,
    events: List<MatchEvent>,
    eventId: String,
    request: EditMatchEventRequest,
    clash: SubstitutionClash,
    nameOf: (String) -> String
): String = editClashMessage(clash, events.firstOrNull { it.id == eventId }, eventPlayerOptions(match, callUps, events, request.minute, request.period), nameOf)

/** Keeps a draft (or none) across a rotation: its fields as a list, an empty list for none. */
internal val EditEventDraftSaver: Saver<EditEventDraft?, Any> = Saver(
    save = { draft ->
        if (draft == null) emptyList<Any?>()
        else listOf(draft.minute, draft.period, draft.scorerId, draft.assistId, draft.goalkeeperId, draft.playerId, draft.type.name)
    },
    restore = { saved ->
        val list = saved as List<*>
        if (list.isEmpty()) null
        else EditEventDraft(
            minute = list[0] as Int, period = list[1] as Int, scorerId = list[2] as String?, assistId = list[3] as String?,
            goalkeeperId = list[4] as String?, playerId = list[5] as String?, type = EventType.valueOf(list[6] as String)
        )
    }
)

/**
 * Which text says why a save failed for a reason other than the rule: the game changed under the edit (404, 409, or a
 * 400 without a clash), the phone isn't allowed any more (403, the app's permission text), anything else (the connection).
 */
internal fun editFailureBody(e: Throwable): StringResource = when {
    e is ApiException && e.statusCode == 403 -> Res.string.msg_permission_denied
    e is ApiException && e.statusCode in setOf(400, 404, 409) -> Res.string.edit_save_conflict_body
    else -> Res.string.edit_save_failed_body
}
