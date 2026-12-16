package com.sportssoftw.squadcall.presentation.ui.livematch

import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.MatchEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class EventsFilterTest {
    private var clock = 0L

    private fun ev(
        id: String, type: EventType, minute: Int, player: String? = null, opponent: Boolean = false, related: String? = null
    ) = MatchEvent(
        id = id, matchId = "m", type = type, minute = minute, playerId = player, isOpponent = opponent,
        createdAt = Instant.fromEpochSeconds(1_700_000_000 + clock++), relatedEventId = related
    )

    // Ana (a) scores from Beto's (b) assist, Beto is replaced by Caio (c), Ana is booked, then the opponent shoots,
    // wins a corner, fouls and scores; an own goal by the opponent; Caio takes a shot on goal.
    private val events = listOf(
        ev("g1", EventType.GOAL, 5, "a"),
        ev("as1", EventType.ASSIST, 5, "b", related = "g1"),
        ev("so", EventType.SUBSTITUTION_OUT, 10, "b"),
        ev("si", EventType.SUBSTITUTION_IN, 10, "c"),
        ev("y1", EventType.YELLOW_CARD, 12, "a"),
        ev("sh2", EventType.SHOT, 15, opponent = true),
        ev("co2", EventType.CORNER, 16, opponent = true),
        ev("fo2", EventType.FOUL, 17, opponent = true),
        ev("g2", EventType.GOAL, 20, opponent = true),
        ev("og", EventType.OWN_GOAL, 25, opponent = true),
        ev("sg1", EventType.SHOT_ON_GOAL, 30, "c"),
        ev("r1", EventType.RED_CARD, 35, "c"),
        ev("fo1", EventType.FOUL, 36, "a"),
        ev("co1", EventType.CORNER, 40)
    ).let(::buildDisplayEvents).sortedBy { it.minute }

    private fun keys(filter: EventFilter, list: List<DisplayEvent> = events) = list.filtered(filter).map { it.key }

    @Test
    fun noFilterShowsEverythingAndIsNotActive() {
        val none = EventFilter()
        assertFalse(none.isActive)
        assertEquals(events.map { it.key }, keys(none))
        // The assist is part of its goal and the substitution's two records are one line: 12 lines from 14 records.
        assertEquals(12, events.size)
    }

    @Test
    fun typesAddUp() {
        assertEquals(listOf("g1", "g2", "og"), keys(EventFilter(types = setOf(EventFilterType.GOALS))))
        assertEquals(listOf("so-si"), keys(EventFilter(types = setOf(EventFilterType.SUBSTITUTIONS))))
        assertEquals(listOf("y1", "r1"), keys(EventFilter(types = setOf(EventFilterType.CARDS))))
        assertEquals(listOf("sh2", "sg1"), keys(EventFilter(types = setOf(EventFilterType.SHOTS))))
        // Two types are an OR, not an AND.
        assertEquals(listOf("so-si", "sh2", "fo2", "sg1", "fo1"), keys(EventFilter(types = setOf(EventFilterType.SUBSTITUTIONS, EventFilterType.SHOTS, EventFilterType.FOULS))))
    }

    @Test
    fun aGoalAndItsAssistAreOneLineUnderGoals() {
        val goals = events.filtered(EventFilter(types = setOf(EventFilterType.GOALS)))
        assertEquals(1, goals.count { it is DisplayEvent.Simple && it.event.id == "g1" })
        assertEquals("as1", (goals.first() as DisplayEvent.Simple).assist?.id)
    }

    @Test
    fun anUnlinkedAssistStillReadsAsAGoalLine() {
        val lone = buildDisplayEvents(listOf(ev("x", EventType.ASSIST, 3, "b")))
        assertEquals(listOf("x"), lone.filtered(EventFilter(types = setOf(EventFilterType.GOALS))).map { it.key })
    }

    @Test
    fun sideRestrictsTheTypes() {
        assertEquals(listOf("sh2", "co2", "fo2", "g2", "og"), keys(EventFilter(side = FilterSide.OPPONENT)))
        assertEquals(listOf("sh2"), keys(EventFilter(types = setOf(EventFilterType.SHOTS), side = FilterSide.OPPONENT)))
        assertEquals(listOf("sg1"), keys(EventFilter(types = setOf(EventFilterType.SHOTS), side = FilterSide.US)))
        assertTrue("sh2" !in keys(EventFilter(side = FilterSide.US)))
        assertEquals(events.size, keys(EventFilter(side = FilterSide.BOTH)).size)
    }

    @Test
    fun aPlayerMatchesWhatTheyDidTheirAssistAndBothSidesOfASubstitution() {
        // What they did.
        assertEquals(setOf("g1", "y1", "fo1"), keys(EventFilter(playerId = "a")).toSet())
        // Assisted: the line shown is the goal's, with the assist.
        val beto = events.filtered(EventFilter(playerId = "b"))
        assertEquals(setOf("g1", "so-si"), beto.map { it.key }.toSet())
        assertEquals("as1", (beto.first { it.key == "g1" } as DisplayEvent.Simple).assist?.id)
        // Went off and came on both find the same substitution line.
        assertTrue("so-si" in keys(EventFilter(playerId = "b")))
        assertEquals(setOf("so-si", "sg1", "r1"), keys(EventFilter(playerId = "c")).toSet())
    }

    @Test
    fun aPlayerAndATypeNarrowEachOther() {
        assertEquals(listOf("so-si"), keys(EventFilter(types = setOf(EventFilterType.SUBSTITUTIONS), playerId = "c")))
        assertEquals(listOf("y1"), keys(EventFilter(types = setOf(EventFilterType.CARDS), playerId = "a")))
        assertEquals(emptyList(), keys(EventFilter(types = setOf(EventFilterType.CORNERS), playerId = "a")))
    }

    @Test
    fun pickingAPlayerWhileOnTheOpponentSideSwitchesToBoth() {
        val onThem = EventFilter(side = FilterSide.OPPONENT)
        assertEquals(FilterSide.BOTH, onThem.withPlayer("a").side)
        assertEquals("a", onThem.withPlayer("a").playerId)
        // Us stays Us; picking "all players" leaves the side alone.
        assertEquals(FilterSide.US, EventFilter(side = FilterSide.US).withPlayer("a").side)
        assertEquals(FilterSide.OPPONENT, onThem.withPlayer(null).side)
    }

    @Test
    fun countsAreWhatTurningTheTypeOnWouldShow() {
        val all = events.typeCounts(EventFilter())
        assertEquals(3, all.getValue(EventFilterType.GOALS))
        assertEquals(1, all.getValue(EventFilterType.SUBSTITUTIONS))
        assertEquals(2, all.getValue(EventFilterType.CARDS))
        assertEquals(2, all.getValue(EventFilterType.SHOTS))
        assertEquals(2, all.getValue(EventFilterType.FOULS))
        assertEquals(2, all.getValue(EventFilterType.CORNERS))
        // With the opponent only: their goals, shots, corner, foul; nothing for substitutions or cards.
        val them = events.typeCounts(EventFilter(side = FilterSide.OPPONENT))
        assertEquals(2, them.getValue(EventFilterType.GOALS))
        assertEquals(0, them.getValue(EventFilterType.SUBSTITUTIONS))
        assertEquals(0, them.getValue(EventFilterType.CARDS))
        assertEquals(1, them.getValue(EventFilterType.SHOTS))
        // With a player: only theirs.
        val ana = events.typeCounts(EventFilter(playerId = "a"))
        assertEquals(1, ana.getValue(EventFilterType.GOALS))
        assertEquals(1, ana.getValue(EventFilterType.CARDS))
        assertEquals(0, ana.getValue(EventFilterType.CORNERS))
        // The count of a type is what turning it on shows, whatever types are already on.
        val withCards = events.typeCounts(EventFilter(types = setOf(EventFilterType.CARDS)))
        assertEquals(3, withCards.getValue(EventFilterType.GOALS))
        val turnedOn = EventFilter(side = FilterSide.OPPONENT).toggle(EventFilterType.GOALS)
        assertEquals(them.getValue(EventFilterType.GOALS), keys(turnedOn).size)
    }

    @Test
    fun playerCountsAreEveryLineTheyAreIn() {
        val counts = events.playerEventCounts()
        assertEquals(3, counts["a"]) // goal, card, foul
        assertEquals(2, counts["b"]) // the assisted goal, the substitution
        assertEquals(3, counts["c"]) // the substitution, the shot, the card
        assertEquals(null, counts["z"])
    }

    @Test
    fun anEmptyResultIsEmptyAndClearBringsEverythingBack() {
        val narrow = EventFilter(types = setOf(EventFilterType.SUBSTITUTIONS), side = FilterSide.OPPONENT)
        assertEquals(emptyList(), keys(narrow))
        assertTrue(narrow.isActive)
        val cleared = narrow.cleared()
        assertFalse(cleared.isActive)
        assertEquals(events.size, keys(cleared).size)
    }

    @Test
    fun theActiveCountIsTypesPlusSidePlusPlayer() {
        assertEquals(0, EventFilter().activeCount)
        assertEquals(1, EventFilter(side = FilterSide.US).activeCount)
        assertEquals(4, EventFilter(setOf(EventFilterType.GOALS, EventFilterType.CARDS), FilterSide.US, "a").activeCount)
    }

    @Test
    fun togglingATypeTurnsItOnThenOff() {
        val on = EventFilter().toggle(EventFilterType.CARDS)
        assertEquals(setOf(EventFilterType.CARDS), on.types)
        assertEquals(emptySet(), on.toggle(EventFilterType.CARDS).types)
    }

    @Test
    fun aNewEventAppearsIfItPassesOtherwiseOnlyTheTotalGrows() {
        val filter = EventFilter(types = setOf(EventFilterType.SHOTS), side = FilterSide.OPPONENT)
        val before = events
        assertEquals(1, before.filtered(filter).size)
        // A shot by the opponent shows at once.
        val withShot = buildDisplayEvents(
            listOf(ev("n1", EventType.SHOT, 45, opponent = true)) + before.flatMap { de ->
                when (de) {
                    is DisplayEvent.Simple -> listOfNotNull(de.event, de.assist)
                    is DisplayEvent.Substitution -> listOf(de.out, de.into)
                }
            }
        )
        assertEquals(2, withShot.filtered(filter).size)
        assertEquals(before.size + 1, withShot.size)
        // A card for us doesn't: the shown count stays, the total grows.
        val withCard = buildDisplayEvents(
            listOf(ev("n2", EventType.YELLOW_CARD, 46, "a")) + before.flatMap { de ->
                when (de) {
                    is DisplayEvent.Simple -> listOfNotNull(de.event, de.assist)
                    is DisplayEvent.Substitution -> listOf(de.out, de.into)
                }
            }
        )
        assertEquals(1, withCard.filtered(filter).size)
        assertEquals(before.size + 1, withCard.size)
    }

    @Test
    fun theFilterKeepsTheListsOrder() {
        val desc = events.sortedByDescending { it.minute }
        assertEquals(desc.filtered(EventFilter(side = FilterSide.OPPONENT)).map { it.minute }, desc.filter { it.key in setOf("sh2", "co2", "fo2", "g2", "og") }.map { it.minute })
    }

    @Test
    fun turnedOnTypesMoveToTheFrontKeepingTheUsualOrder() {
        assertEquals(EventFilterType.entries, EventFilter().orderedTypes())
        val on = EventFilter(types = setOf(EventFilterType.SHOTS, EventFilterType.SUBSTITUTIONS))
        assertEquals(
            listOf(EventFilterType.SUBSTITUTIONS, EventFilterType.SHOTS, EventFilterType.GOALS, EventFilterType.CARDS, EventFilterType.FOULS, EventFilterType.CORNERS),
            on.orderedTypes()
        )
    }

    @Test
    fun theSheetListsPlayersByNameWithTheirCounts() {
        fun player(id: String, first: String, number: Int?) = com.sportssoftw.squadcall.model.Player(
            id = id, clubId = "c", firstName = first, lastName = "X", birthDate = kotlinx.datetime.LocalDate(2015, 1, 1), shirtNumber = number, active = true
        )
        val rows = eventsFilterPlayers(listOf(player("c", "Caio", 9), player("a", "ana", null), player("b", "Beto", 4)), events.playerEventCounts())
        assertEquals(listOf("a", "b", "c"), rows.map { it.id })
        assertEquals(listOf(3, 2, 3), rows.map { it.eventCount })
        assertEquals(listOf(null, 4, 9), rows.map { it.shirtNumber })
    }
}
