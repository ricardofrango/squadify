package com.sportssoftw.squadcall.model

import kotlinx.serialization.Serializable

// Editing a logged goal or card in place (TECHNICAL_DECISIONS §100): the request, the one rule that refuses an
// edit which would make the game impossible, and the list of players a goal's scorer / assist can be picked
// from. Shared by the servers (which enforce the rule inside the save) and the app (which shows the reason).
// Pure: no java.* APIs, because the apps compile this file too.
//
// Like a substitution's move, the rule replays the game before and after the edit and refuses only the
// clashes the edit creates (see firstNewClash): a clash that was already there is never the edit's fault.

/**
 * A full replacement of what can be edited on one record (a PATCH that always sends every applicable field):
 *  - our GOAL: [minute], [period], [playerId] (the scorer, null = none), [assistPlayerId] (null = none).
 *  - the opponent's GOAL: [minute], [period], [goalkeeperPlayerId] (our goalkeeper who conceded, null = none).
 *  - OWN_GOAL (either side): [minute], [period] only.
 *  - YELLOW_CARD / RED_CARD: [minute], [period], and for our own card [playerId] (required); [type] may turn
 *    a yellow into a red or back. An opponent's card takes [minute], [period] and [type].
 * A field that doesn't apply to the record is ignored. [type] is null to keep the record's type; it can
 * never turn a goal into an own goal or a card into a goal (delete and log it again).
 */
@Serializable
data class EditMatchEventRequest(
    val minute: Int,
    val period: Int,
    val playerId: String? = null,
    val assistPlayerId: String? = null,
    val goalkeeperPlayerId: String? = null,
    val type: EventType? = null
)

private val cardTypes = setOf(EventType.YELLOW_CARD, EventType.RED_CARD)

/** The id the assist created by an edit has while the rule judges it (the real id is made when it is saved). */
const val NEW_ASSIST_PLACEHOLDER_ID = "new-assist"

private fun MatchEvent.isEditableAsGoalOrCard() =
    type == EventType.GOAL || type == EventType.OWN_GOAL || type in cardTypes

private fun MatchEvent.isOurGoal() = type == EventType.GOAL && !isOpponent

/**
 * All of the match's [events] as they would be after the edit of [eventId]: the record rewritten, its linked
 * assist (an ASSIST whose relatedEventId is the goal) moved with it and changed, created (with [newAssistId],
 * the goal's createdAt) or removed when the assist choice changes. Nothing else is touched, and the order is
 * kept (a created assist goes last). The edit must be one [checkEventEdit] allows.
 */
fun eventsAfterEdit(
    events: List<MatchEvent>,
    eventId: String,
    request: EditMatchEventRequest,
    newAssistId: String = NEW_ASSIST_PLACEHOLDER_ID
): List<MatchEvent> {
    val event = events.first { it.id == eventId }
    val edited = when {
        event.isOurGoal() -> event.copy(minute = request.minute, period = request.period, playerId = request.playerId)
        event.type == EventType.GOAL -> event.copy(minute = request.minute, period = request.period, goalkeeperPlayerId = request.goalkeeperPlayerId)
        event.type == EventType.OWN_GOAL -> event.copy(minute = request.minute, period = request.period)
        else -> event.copy(
            minute = request.minute, period = request.period, type = request.type ?: event.type,
            playerId = if (event.isOpponent) event.playerId else request.playerId
        )
    }
    val result = events.map { if (it.id == eventId) edited else it }.toMutableList()
    if (!event.isOurGoal()) return result

    val assist = events.firstOrNull { it.type == EventType.ASSIST && it.relatedEventId == eventId }
    val wanted = request.assistPlayerId
    return when {
        assist == null && wanted == null -> result
        assist == null -> result.apply {
            add(
                MatchEvent(
                    id = newAssistId, matchId = event.matchId, type = EventType.ASSIST, minute = request.minute,
                    playerId = wanted, createdAt = event.createdAt, period = request.period, relatedEventId = eventId
                )
            )
        }
        wanted == null -> result.filter { it.id != assist.id }
        else -> result.map { if (it.id == assist.id) it.copy(minute = request.minute, period = request.period, playerId = wanted) else it }
    }
}

/**
 * Whether editing [eventId] as [request] is allowed. [liveMinute] is the running clock while a half is being
 * played (see [matchHalves]). Refuses with the earliest clash the edit creates, in timeline order (half, minute,
 * createdAt); the structural refusals (record not editable, half not played, minute outside the half, scorer is
 * the assist-giver, player not called up) come first and carry no timeline position. A scorer or assist-giver
 * must be on the pitch at the new minute; a card never needs its player on the pitch, but a red card (new,
 * moved, another player's, or turned from a yellow) takes its player off, so it is refused if that player has
 * later events.
 */
fun checkEventEdit(
    match: Match,
    callUps: List<MatchCallUp>,
    events: List<MatchEvent>,
    eventId: String,
    request: EditMatchEventRequest,
    liveMinute: Int? = null
): SubstitutionMoveCheck {
    val event = events.firstOrNull { it.id == eventId }
    if (event == null || !event.isEditableAsGoalOrCard()) return refusedWith(SubstitutionClashKind.EVENT_NOT_EDITABLE, event)
    val newType = request.type ?: event.type
    if (newType != event.type && !(event.type in cardTypes && newType in cardTypes)) {
        return refusedWith(SubstitutionClashKind.EVENT_NOT_EDITABLE, event)
    }

    val halves = matchHalves(match, liveMinute)
    if (request.period !in 1..halves.size) return refusedWith(SubstitutionClashKind.HALF_NOT_PLAYED)
    if (request.minute !in halves[request.period - 1]) return refusedWith(SubstitutionClashKind.MINUTE_OUTSIDE_HALF)

    val calledUp = callUps.map { it.playerId }.toSet()
    fun notCalledUp(player: String?, current: String?) = player != null && player != current && player !in calledUp
    when {
        event.isOurGoal() -> {
            val scorer = request.playerId
            val assistGiver = request.assistPlayerId
            if (assistGiver != null && scorer == null) return refusedWith(SubstitutionClashKind.ASSIST_WITHOUT_SCORER, event)
            if (assistGiver != null && assistGiver == scorer) return refusedWith(SubstitutionClashKind.ASSIST_IS_SCORER, event, assistGiver)
            val currentAssist = events.firstOrNull { it.type == EventType.ASSIST && it.relatedEventId == eventId }?.playerId
            if (notCalledUp(scorer, event.playerId)) return refusedWith(SubstitutionClashKind.PLAYER_NOT_CALLED_UP, event, scorer)
            if (notCalledUp(assistGiver, currentAssist)) return refusedWith(SubstitutionClashKind.PLAYER_NOT_CALLED_UP, event, assistGiver)
        }
        event.type == EventType.GOAL ->
            if (notCalledUp(request.goalkeeperPlayerId, event.goalkeeperPlayerId)) {
                return refusedWith(SubstitutionClashKind.PLAYER_NOT_CALLED_UP, event, request.goalkeeperPlayerId)
            }
        event.type in cardTypes && !event.isOpponent -> {
            val player = request.playerId ?: return refusedWith(SubstitutionClashKind.PLAYER_NOT_CALLED_UP, event)
            if (notCalledUp(player, event.playerId)) return refusedWith(SubstitutionClashKind.PLAYER_NOT_CALLED_UP, event, player)
        }
    }

    return firstNewClash(match, callUps, events, eventsAfterEdit(events, eventId, request), liveMinute)
}

private fun refusedWith(kind: SubstitutionClashKind, event: MatchEvent?, player: String? = null) =
    SubstitutionMoveCheck.Refused(
        SubstitutionClash(kind, player, event?.id, event?.type, event?.minute, event?.period)
    )

/** Why a player can or can't be picked as a goal's scorer or assist-giver at a minute. */
@Serializable
enum class PlayerAvailability { ON_PITCH, COMES_ON, WENT_OFF, SENT_OFF, DID_NOT_PLAY, IS_SCORER }

/**
 * One called-up player in the scorer / assist picker. [minute] is the minute the reason names: when the
 * player comes on (COMES_ON), went off (WENT_OFF) or was sent off (SENT_OFF); null otherwise.
 */
@Serializable
data class EventPlayerOption(val playerId: String, val availability: PlayerAvailability, val minute: Int? = null) {
    /** Only a player on the pitch can score or assist. */
    val choosable: Boolean get() = availability == PlayerAvailability.ON_PITCH
}

/**
 * Every called-up player (in [callUps]' order) with whether they can score or assist at [minute] of [period]:
 * the same replay the rule uses, so the picker never offers what the server would refuse. [scorerId], when
 * picking the assist-giver, marks the scorer IS_SCORER (not choosable). [liveMinute]: see [matchHalves].
 */
fun eventPlayerOptions(
    match: Match,
    callUps: List<MatchCallUp>,
    events: List<MatchEvent>,
    minute: Int,
    period: Int,
    scorerId: String? = null,
    liveMinute: Int? = null
): List<EventPlayerOption> {
    val replay = replay(match, callUps, events, liveMinute)
    val half = if (matchHalves(match, liveMinute).size == 1) 1 else period
    val at = position(half, minute)
    fun minuteOf(position: Int) = position % 1_000_000
    return callUps.map { callUp ->
        val player = callUp.playerId
        val spells = replay.spells[player].orEmpty()
        val sentOffAt = replay.sentOffAt[player]
        val nextSpell = spells.filter { it.start > at }.minByOrNull { it.start }
        val lastEnded = spells.filter { it.end != null && it.end!! < at }.maxByOrNull { it.end!! }
        when {
            player == scorerId -> EventPlayerOption(player, PlayerAvailability.IS_SCORER)
            spells.any { it.start <= at && (it.end == null || it.end!! >= at) } -> EventPlayerOption(player, PlayerAvailability.ON_PITCH)
            sentOffAt != null && sentOffAt <= at -> EventPlayerOption(player, PlayerAvailability.SENT_OFF, minuteOf(sentOffAt))
            nextSpell != null -> EventPlayerOption(player, PlayerAvailability.COMES_ON, minuteOf(nextSpell.start))
            lastEnded != null -> EventPlayerOption(player, PlayerAvailability.WENT_OFF, minuteOf(lastEnded.end!!))
            else -> EventPlayerOption(player, PlayerAvailability.DID_NOT_PLAY)
        }
    }
}
