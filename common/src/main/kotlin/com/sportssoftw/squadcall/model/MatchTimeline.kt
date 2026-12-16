package com.sportssoftw.squadcall.model

// A finished match's Timeline tab (its staff view): the pitch at every point the team on it changed.
// The first entry is the side that kicked off; each later one is a substitution, a player sent off,
// or an arrangement the coach saved during the game (a new formation, or players swapping positions).
// Goals, assists and yellow cards don't move anyone, so they aren't entries.
//
// The arrangements are the match's MatchLineupChange rows; substitutions and red cards come from its
// events, applied the way the live pitch applies them (currentPitchSlots): the player coming on takes
// the place of the one going off, and a player sent off leaves their place empty. Everything is put in
// timeline order: (half, minute, then the order it was logged, createdAt), so a substitution whose
// minute was moved earlier replays where it now belongs. A saved arrangement that still lists a player
// who has gone off by then shows, in his slot, the player who replaced him (following the chain if that
// one went off too); the stored arrangement itself is never changed.

enum class TimelineChange { KICKOFF, SUBSTITUTION, SENT_OFF, FORMATION, POSITIONS }

/**
 * The pitch after one change: [slots] (slot -> player id) in [formation], the [bench] (called up, off
 * the pitch, in call-up order) and anyone [sentOff]. [playerIn] / [playerOut] are who a substitution
 * brought on and took off; [playerOut] alone is who a red card sent off.
 */
data class TimelineEntry(
    val change: TimelineChange,
    val minute: Int,
    val period: Int,
    val formation: List<Int>,
    val slots: Map<Int, String>,
    val bench: List<String>,
    val sentOff: List<String>,
    val playerIn: String? = null,
    val playerOut: String? = null
)

/**
 * Every [TimelineEntry] of a match, kickoff first. [positions] are the called-up players' positions,
 * only used to place the starters of a match kicked off before arrangements were kept (no
 * [changes] from kickoff): they then stand by their positions in the starting formation.
 *
 * Arrangements saved at the same minute with nothing else in between (a few quick swaps) are one entry.
 * [secondHalfStartedAt] places events stored without a half (see [eventHalf]); without it they count
 * as first-half.
 */
fun matchTimeline(
    teamSize: Int,
    startingFormation: String?,
    callUps: List<MatchCallUp>,
    positions: Map<String, PlayerPosition?>,
    events: List<MatchEvent>,
    changes: List<MatchLineupChange>,
    secondHalfStartedAt: kotlin.time.Instant? = null
): List<TimelineEntry> {
    val calledUp = callUps.map { it.playerId }
    val starters = callUps.filter { it.isStarting }.map { it.playerId }
    val sortedChanges = changes.sortedBy { it.createdAt }
    // The arrangement saved at kickoff, when there is one (StartMatchUseCase keeps it).
    val kickoff = sortedChanges.firstOrNull()?.takeIf { it.minute == 0 && it.period == 1 && it.slots.values.toSet() == starters.toSet() }

    var formation = kickoff?.let { parseFormation(it.formation, teamSize) } ?: matchFormation(startingFormation, teamSize)
    var slots: Map<Int, String> = kickoff?.slots?.filterKeys { it in 0 until teamSize }
        ?: autoArrangeSlots(formation, starters.map { it to positions[it] })
    val sentOff = mutableListOf<String>()
    // Who came on for whom (the latest substitution of each player going off).
    val replacedBy = mutableMapOf<String, String>()

    fun entry(change: TimelineChange, minute: Int, period: Int, playerIn: String? = null, playerOut: String? = null) = TimelineEntry(
        change, minute, period, formation, slots,
        bench = calledUp.filter { it !in slots.values && it !in sentOff },
        sentOff = sentOff.toList(),
        playerIn = playerIn, playerOut = playerOut
    )

    val entries = mutableListOf(entry(TimelineChange.KICKOFF, 0, 1))

    fun substitute(out: MatchEvent, into: MatchEvent, half: Int) {
        val outId = out.playerId!!
        val inId = into.playerId!!
        val slot = slots.entries.firstOrNull { it.value == outId }?.key ?: return
        if (inId in slots.values || inId in sentOff) return
        slots = slots + (slot to inId)
        replacedBy[outId] = inId
        entries += entry(TimelineChange.SUBSTITUTION, out.minute, half, playerIn = inId, playerOut = outId)
    }

    fun sendOff(red: MatchEvent, half: Int) {
        val id = red.playerId!!
        if (id in sentOff) return
        val wasOn = id in slots.values
        sentOff += id
        slots = slots.filterValues { it != id }
        if (wasOn) entries += entry(TimelineChange.SENT_OFF, red.minute, half, playerOut = id)
    }

    fun rearrange(change: MatchLineupChange) {
        val newFormation = parseFormation(change.formation, teamSize) ?: formation
        // Only who's on the pitch now can stand on it. A slot whose player has gone off goes to the first
        // player in his replacement chain who is on the pitch and not placed yet; anyone still without a
        // place takes a free one.
        val onPitch = slots.values.toSet()
        val inRange = change.slots.filterKeys { it in 0 until teamSize }
        val placed = inRange.filterValues { it in onPitch }.toMutableMap()
        inRange.filterValues { it !in onPitch }.entries.sortedBy { it.key }.forEach { (slot, gone) ->
            val seen = mutableSetOf(gone)
            var next = replacedBy[gone]
            while (next != null && seen.add(next)) {
                if (next in onPitch && next !in placed.values) {
                    placed[slot] = next
                    break
                }
                next = replacedBy[next]
            }
        }
        val free = (0 until teamSize).filter { it !in placed }.iterator()
        onPitch.filter { it !in placed.values }.sorted().forEach { if (free.hasNext()) placed[free.next()] = it }
        if (newFormation == formation && placed == slots) return

        // Quick saves at the same minute, nothing in between, are one entry: it replaces the last.
        val last = entries.last()
        val merging = (last.change == TimelineChange.FORMATION || last.change == TimelineChange.POSITIONS) &&
            last.minute == change.minute && last.period == change.period
        val before = if (merging) entries[entries.size - 2] else last
        if (merging) entries.removeAt(entries.size - 1)
        formation = newFormation
        slots = placed
        if (merging && formation == before.formation && slots == before.slots) return
        entries += entry(if (formation != before.formation) TimelineChange.FORMATION else TimelineChange.POSITIONS, change.minute, change.period)
    }

    // What happened after kickoff, in timeline order: (half, minute, createdAt).
    val steps = mutableListOf<Step>()
    substitutionPairs(events).forEach { steps += Step.Substitution(it.out, it.into, eventHalf(it.out, secondHalfStartedAt)) }
    events.filter { !it.isOpponent && it.playerId != null && it.type == EventType.RED_CARD }
        .forEach { steps += Step.SentOff(it, eventHalf(it, secondHalfStartedAt)) }
    sortedChanges.filter { it !== kickoff }.forEach { steps += Step.Rearranged(it) }
    steps.sortedWith(compareBy<Step>({ it.half }, { it.minute }, { it.at })).forEach { step ->
        when (step) {
            is Step.Substitution -> substitute(step.out, step.into, step.half)
            is Step.SentOff -> sendOff(step.red, step.half)
            is Step.Rearranged -> rearrange(step.change)
        }
    }
    return entries
}

private sealed class Step(val half: Int, val minute: Int, val at: kotlin.time.Instant) {
    class Substitution(val out: MatchEvent, val into: MatchEvent, half: Int) : Step(half, out.minute, out.createdAt)
    class SentOff(val red: MatchEvent, half: Int) : Step(half, red.minute, red.createdAt)
    class Rearranged(val change: MatchLineupChange) : Step(change.period, change.minute, change.createdAt)
}
