package com.sportssoftw.squadcall.presentation.ui.livematch

import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.Player

// The Events tab's filter (TECHNICAL_DECISIONS.md §99): pure functions over the lines the tab shows, so the live
// console and the finished match share them. The filter only changes the view; the lines keep all they do.

/** The kinds of line the Events tab can be narrowed to. */
enum class EventFilterType { GOALS, SUBSTITUTIONS, CARDS, SHOTS, FOULS, CORNERS }

/** Whose lines: both, ours, or the opponent's. */
enum class FilterSide { BOTH, US, OPPONENT }

/**
 * What the Events tab shows. Types add up (any of them); [side] and [playerId] each restrict further. No types
 * means every kind. [playerId] is one of our players.
 */
data class EventFilter(
    val types: Set<EventFilterType> = emptySet(),
    val side: FilterSide = FilterSide.BOTH,
    val playerId: String? = null
) {
    /** How many things are narrowing the list: each type, the side when it isn't Both, the player. */
    val activeCount: Int get() = types.size + (if (side != FilterSide.BOTH) 1 else 0) + (if (playerId != null) 1 else 0)
    val isActive: Boolean get() = activeCount > 0

    fun toggle(type: EventFilterType): EventFilter = copy(types = if (type in types) types - type else types + type)

    fun withSide(side: FilterSide): EventFilter = copy(side = side)

    /** Picks [playerId] (null: all players). Only our players have lines, so the opponent's side gives way to Both. */
    fun withPlayer(playerId: String?): EventFilter =
        copy(playerId = playerId, side = if (playerId != null && side == FilterSide.OPPONENT) FilterSide.BOTH else side)

    fun cleared(): EventFilter = EventFilter()
}

/** Which type a line belongs to: a goal's assist is part of its goal; a substitution is one line. */
internal val DisplayEvent.filterType: EventFilterType
    get() = when (this) {
        is DisplayEvent.Substitution -> EventFilterType.SUBSTITUTIONS
        is DisplayEvent.Simple -> when (event.type) {
            // An assist logged on its own (before assists were linked to their goal) still reads as part of the goals.
            EventType.GOAL, EventType.OWN_GOAL, EventType.ASSIST -> EventFilterType.GOALS
            EventType.SUBSTITUTION_IN, EventType.SUBSTITUTION_OUT -> EventFilterType.SUBSTITUTIONS
            EventType.YELLOW_CARD, EventType.RED_CARD -> EventFilterType.CARDS
            EventType.SHOT, EventType.SHOT_ON_GOAL -> EventFilterType.SHOTS
            EventType.FOUL -> EventFilterType.FOULS
            EventType.CORNER -> EventFilterType.CORNERS
        }
    }

/** Whether the line is the opponent's (a substitution is always ours). */
internal val DisplayEvent.isOpponentLine: Boolean
    get() = this is DisplayEvent.Simple && event.isOpponent

/** Whether [playerId] is in the line: what they did, the assist they gave, or a substitution they went off or came on in. */
internal fun DisplayEvent.involves(playerId: String): Boolean = when (this) {
    is DisplayEvent.Simple -> event.playerId == playerId || assist?.playerId == playerId
    is DisplayEvent.Substitution -> out.playerId == playerId || into.playerId == playerId
}

private fun DisplayEvent.passesSideAndPlayer(filter: EventFilter): Boolean {
    val sideOk = when (filter.side) {
        FilterSide.BOTH -> true
        FilterSide.US -> !isOpponentLine
        FilterSide.OPPONENT -> isOpponentLine
    }
    return sideOk && (filter.playerId == null || involves(filter.playerId))
}

/** The lines [filter] lets through, in the list's own order. */
internal fun List<DisplayEvent>.filtered(filter: EventFilter): List<DisplayEvent> =
    if (!filter.isActive) this
    else filter { it.passesSideAndPlayer(filter) && (filter.types.isEmpty() || it.filterType in filter.types) }

/**
 * Each type's count as its chip shows it: the lines of that type under the current side and player, whichever
 * types are on, so it is what turning that type on would show. Every type has an entry.
 */
internal fun List<DisplayEvent>.typeCounts(filter: EventFilter): Map<EventFilterType, Int> {
    val byType = filter { it.passesSideAndPlayer(filter) }.groupingBy { it.filterType }.eachCount()
    return EventFilterType.entries.associateWith { byType[it] ?: 0 }
}

/** For each of our players, how many lines they are in (the player sheet's counts). A player in none has no entry. */
internal fun List<DisplayEvent>.playerEventCounts(): Map<String, Int> {
    val counts = mutableMapOf<String, Int>()
    forEach { line ->
        val ids = when (line) {
            is DisplayEvent.Simple -> listOfNotNull(line.event.playerId, line.assist?.playerId)
            is DisplayEvent.Substitution -> listOfNotNull(line.out.playerId, line.into.playerId)
        }
        ids.distinct().forEach { counts[it] = (counts[it] ?: 0) + 1 }
    }
    return counts
}

/** The chips' order: the types that are on first (so none is ever scrolled out of sight), then the rest, each in the usual order. */
internal fun EventFilter.orderedTypes(): List<EventFilterType> =
    EventFilterType.entries.filter { it in types } + EventFilterType.entries.filter { it !in types }

/** A row of the player sheet. */
internal data class EventsFilterPlayer(val id: String, val name: String, val shirtNumber: Int?, val eventCount: Int)

/** The sheet's players: [players] by name, each with the lines they are in ([counts], from [playerEventCounts]). */
internal fun eventsFilterPlayers(players: List<Player>, counts: Map<String, Int>): List<EventsFilterPlayer> =
    players.map { EventsFilterPlayer(it.id, "${it.firstName} ${it.lastName}", it.shirtNumber, counts[it.id] ?: 0) }
        .sortedBy { it.name.lowercase() }
