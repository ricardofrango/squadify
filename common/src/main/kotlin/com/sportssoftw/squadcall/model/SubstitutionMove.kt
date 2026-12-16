package com.sportssoftw.squadcall.model

import kotlinx.serialization.Serializable

// Moving a substitution's minute (and half): the pairing of a substitution's two records, and the
// one rule that refuses a move which would make the game impossible. Shared by the servers (which
// enforce it inside the save) and the app (which shows the reason). Pure: no java.* APIs, because
// the apps compile this file too.
//
// The rule replays the game before and after the move and refuses only the clashes the move
// creates: a clash that was already there is never the move's fault.

/** A substitution's two records: the player who went off and the one who came on. */
data class SubstitutionPair(val out: MatchEvent, val into: MatchEvent)

/**
 * Our SUBSTITUTION_OUTs (taken by minute, then createdAt), each matched to the first unpaired
 * SUBSTITUTION_IN (by createdAt) with the same minute and period. Opponent events and events
 * without a player are ignored.
 */
fun substitutionPairs(events: List<MatchEvent>): List<SubstitutionPair> {
    val ours = events.filter { !it.isOpponent && it.playerId != null }
    val outs = ours.filter { it.type == EventType.SUBSTITUTION_OUT }
        .sortedWith(compareBy<MatchEvent> { it.minute }.thenBy { it.createdAt })
    val ins = ours.filter { it.type == EventType.SUBSTITUTION_IN }.sortedBy { it.createdAt }.toMutableList()
    return outs.mapNotNull { out ->
        val index = ins.indexOfFirst { it.minute == out.minute && it.period == out.period }
        if (index < 0) null else SubstitutionPair(out, ins.removeAt(index))
    }
}

/**
 * The half [event] happened in: its stored [MatchEvent.period], or, for records from before that was
 * kept, 1 if it was logged before the second half started ([secondHalfStartedAt]) and 2 after, the
 * same way minutesFor places them.
 */
internal fun eventHalf(event: MatchEvent, secondHalfStartedAt: kotlin.time.Instant?): Int =
    event.period ?: if (secondHalfStartedAt == null || event.createdAt < secondHalfStartedAt) 1 else 2

@Serializable
enum class SubstitutionClashKind {
    NOT_A_SUBSTITUTION,
    HALF_NOT_PLAYED,
    MINUTE_OUTSIDE_HALF,
    OUT_PLAYER_NOT_ON_PITCH,
    IN_PLAYER_ALREADY_ON_PITCH,
    IN_PLAYER_SENT_OFF,
    EVENT_PLAYER_NOT_ON_PITCH,

    // Editing a goal or a card (EventEdit.kt): a record that can't be edited that way, a scorer who is also
    // the assist-giver, an assist on a goal without a scorer, a player who wasn't called up.
    EVENT_NOT_EDITABLE,
    ASSIST_IS_SCORER,
    ASSIST_WITHOUT_SCORER,
    PLAYER_NOT_CALLED_UP
}

/**
 * [eventId]/[eventType]/[minute]/[period]: the record that can't happen (OUT/IN clashes: that substitution
 * event; IN_PLAYER_SENT_OFF: the red card; EVENT_PLAYER_NOT_ON_PITCH: the goal, assist...). Null for the
 * first three kinds.
 */
@Serializable
data class SubstitutionClash(
    val kind: SubstitutionClashKind,
    val playerId: String? = null,
    val eventId: String? = null,
    val eventType: EventType? = null,
    val minute: Int? = null,
    val period: Int? = null
)

sealed interface SubstitutionMoveCheck {
    data object Allowed : SubstitutionMoveCheck
    data class Refused(val clash: SubstitutionClash) : SubstitutionMoveCheck
}

@Serializable
data class MoveSubstitutionRequest(val outEventId: String, val inEventId: String, val minute: Int, val period: Int)

/** Player events that need their player on the pitch. Cards, corners and the goalkeeper never clash. */
internal val playerEventTypes = setOf(
    EventType.GOAL, EventType.OWN_GOAL, EventType.ASSIST, EventType.SHOT, EventType.SHOT_ON_GOAL, EventType.FOUL
)

private val replayTypes = setOf(EventType.SUBSTITUTION_OUT, EventType.SUBSTITUTION_IN, EventType.RED_CARD)

/**
 * Whether moving the substitution ([outEventId], [inEventId]) to [minute] of [period] is allowed.
 * [liveMinute] is the running clock while a half is being played (see [matchHalves]). Refuses with the
 * earliest clash the move creates, in timeline order (half, minute, createdAt).
 */
fun checkSubstitutionMove(
    match: Match,
    callUps: List<MatchCallUp>,
    events: List<MatchEvent>,
    outEventId: String,
    inEventId: String,
    minute: Int,
    period: Int,
    liveMinute: Int? = null
): SubstitutionMoveCheck {
    val out = events.firstOrNull { it.id == outEventId }
    val into = events.firstOrNull { it.id == inEventId }
    val isPair = out != null && into != null &&
        !out.isOpponent && !into.isOpponent &&
        out.type == EventType.SUBSTITUTION_OUT && into.type == EventType.SUBSTITUTION_IN &&
        substitutionPairs(events).any { it.out.id == outEventId && it.into.id == inEventId }
    if (!isPair) return refusedWith(SubstitutionClashKind.NOT_A_SUBSTITUTION)

    val halves = matchHalves(match, liveMinute)
    if (period !in 1..halves.size) return refusedWith(SubstitutionClashKind.HALF_NOT_PLAYED)
    if (minute !in halves[period - 1]) return refusedWith(SubstitutionClashKind.MINUTE_OUTSIDE_HALF)

    val moved = events.map {
        if (it.id == outEventId || it.id == inEventId) it.copy(minute = minute, period = period) else it
    }
    return firstNewClash(match, callUps, events, moved, liveMinute)
}

/** Refuses with the earliest clash [after] has that [before] didn't: a clash that was already there is never the change's fault. */
internal fun firstNewClash(
    match: Match,
    callUps: List<MatchCallUp>,
    before: List<MatchEvent>,
    after: List<MatchEvent>,
    liveMinute: Int?
): SubstitutionMoveCheck {
    val existing = findClashes(match, callUps, before, liveMinute).map { it.key }.toSet()
    val firstNew = findClashes(match, callUps, after, liveMinute).firstOrNull { it.key !in existing }
    return if (firstNew == null) SubstitutionMoveCheck.Allowed else SubstitutionMoveCheck.Refused(firstNew.clash)
}

/**
 * Whether removing the events [removedEventIds] (a substitution's two records, a goal and its assist...)
 * is allowed: refuses with the earliest clash the removal creates, in timeline order. The set is judged
 * together, so a substitution's pair is taken out as a unit. A clash that was already there is never
 * the removal's fault. Removing a goal or a card never clashes by itself.
 */
fun checkEventsRemoval(
    match: Match,
    callUps: List<MatchCallUp>,
    events: List<MatchEvent>,
    removedEventIds: Set<String>,
    liveMinute: Int? = null
): SubstitutionMoveCheck {
    return firstNewClash(match, callUps, events, events.filter { it.id !in removedEventIds }, liveMinute)
}

/** Every minute of [period]'s range (see [matchHalves]) with its verdict, for the picker. Empty when the half isn't played. */
fun substitutionMoveOptions(
    match: Match,
    callUps: List<MatchCallUp>,
    events: List<MatchEvent>,
    outEventId: String,
    inEventId: String,
    period: Int,
    liveMinute: Int? = null
): List<Pair<Int, SubstitutionMoveCheck>> {
    val halves = matchHalves(match, liveMinute)
    if (period !in 1..halves.size) return emptyList()
    return halves[period - 1].map { minute ->
        minute to checkSubstitutionMove(match, callUps, events, outEventId, inEventId, minute, period, liveMinute)
    }
}

internal fun refusedWith(kind: SubstitutionClashKind) =
    SubstitutionMoveCheck.Refused(SubstitutionClash(kind))

internal class FoundClash(val clash: SubstitutionClash, val half: Int, val minute: Int, val createdAt: kotlin.time.Instant) {
    val key = Triple(clash.kind, clash.playerId, clash.eventId)
}

internal class Spell(val start: Int, var end: Int?)

// One comparable number per (half, minute). Starters' first spell starts before (1, 0).
internal fun position(half: Int, minute: Int) = half * 1_000_000 + minute

/** What the replay of a game learns: its clashes (earliest first), each player's spells on the pitch, and where each was sent off. */
internal class Replay(val clashes: List<FoundClash>, val spells: Map<String, List<Spell>>, val sentOff: Map<String, MatchEvent>, val sentOffAt: Map<String, Int>)

/** The clashes in [events], earliest first (half, minute, createdAt). */
internal fun findClashes(
    match: Match,
    callUps: List<MatchCallUp>,
    events: List<MatchEvent>,
    liveMinute: Int?
): List<FoundClash> = replay(match, callUps, events, liveMinute).clashes

internal fun replay(
    match: Match,
    callUps: List<MatchCallUp>,
    events: List<MatchEvent>,
    liveMinute: Int?
): Replay {
    val singleHalf = matchHalves(match, liveMinute).size == 1
    fun halfOf(event: MatchEvent): Int = if (singleHalf) 1 else eventHalf(event, match.secondHalfStartedAt)

    val ours = events.filter { !it.isOpponent && it.playerId != null }
    val spells = HashMap<String, MutableList<Spell>>()
    callUps.filter { it.isStarting }.forEach { spells[it.playerId] = mutableListOf(Spell(position(1, 0) - 1, null)) }
    val sentOff = HashMap<String, MatchEvent>()
    val sentOffAt = HashMap<String, Int>()
    val found = mutableListOf<FoundClash>()

    fun onPitch(player: String) = spells[player]?.lastOrNull()?.end == null && spells[player]?.isNotEmpty() == true

    ours.filter { it.type in replayTypes }
        .sortedWith(compareBy<MatchEvent>({ halfOf(it) }, { it.minute }, { it.createdAt }))
        .forEach { event ->
            val player = event.playerId!!
            val half = halfOf(event)
            val now = position(half, event.minute)
            fun clash(kind: SubstitutionClashKind, record: MatchEvent) = found.add(
                FoundClash(
                    SubstitutionClash(kind, player, record.id, record.type, record.minute, record.period),
                    half, event.minute, event.createdAt
                )
            )
            when (event.type) {
                EventType.SUBSTITUTION_OUT ->
                    if (!onPitch(player)) clash(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, event)
                    else spells.getValue(player).last().end = now
                EventType.SUBSTITUTION_IN -> {
                    val red = sentOff[player]
                    when {
                        red != null -> clash(SubstitutionClashKind.IN_PLAYER_SENT_OFF, red)
                        onPitch(player) -> clash(SubstitutionClashKind.IN_PLAYER_ALREADY_ON_PITCH, event)
                        else -> spells.getOrPut(player) { mutableListOf() }.add(Spell(now, null))
                    }
                }
                else -> { // RED_CARD
                    if (onPitch(player)) spells.getValue(player).last().end = now
                    sentOff[player] = event
                    if (player !in sentOffAt) sentOffAt[player] = now
                }
            }
        }

    ours.filter { it.type in playerEventTypes }.forEach { event ->
        val player = event.playerId!!
        val half = halfOf(event)
        val at = position(half, event.minute)
        val covered = spells[player].orEmpty().any { it.start <= at && (it.end == null || it.end!! >= at) }
        if (!covered) {
            found.add(
                FoundClash(
                    SubstitutionClash(
                        SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, player, event.id, event.type, event.minute, event.period
                    ),
                    half, event.minute, event.createdAt
                )
            )
        }
    }

    return Replay(found.sortedWith(compareBy<FoundClash>({ it.half }, { it.minute }, { it.createdAt })), spells, sentOff, sentOffAt)
}
