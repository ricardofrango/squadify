package com.sportssoftw.squadcall.model

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MatchTimelineTest {

    // A 5-a-side team (1-2-1): five starters a..e and two on the bench, f and g.
    private val callUps = listOf("a", "b", "c", "d", "e", "f", "g").mapIndexed { i, id ->
        MatchCallUp(id = "cu-$id", matchId = "m", playerId = id, status = CallUpStatus.CALLED_UP, isStarting = i < 5)
    }
    private val kickoffSlots = mapOf(0 to "a", 1 to "b", 2 to "c", 3 to "d", 4 to "e")

    private fun at(seconds: Int) = Instant.fromEpochSeconds(1_000_000L + seconds)

    private fun change(seconds: Int, minute: Int, formation: String, slots: Map<Int, String>, period: Int = 1) =
        MatchLineupChange(minute, period, formation, slots, at(seconds))

    private fun event(seconds: Int, type: EventType, minute: Int, playerId: String?, isOpponent: Boolean = false, period: Int = 1) =
        MatchEvent("e$seconds-$type", "m", type, minute, playerId = playerId, isOpponent = isOpponent, createdAt = at(seconds), period = period)

    private fun timeline(events: List<MatchEvent> = emptyList(), changes: List<MatchLineupChange>, positions: Map<String, PlayerPosition?> = emptyMap()) =
        matchTimeline(5, "1-2-1", callUps, positions, events, changes)

    private fun substitution(seconds: Int, minute: Int, out: String, into: String, period: Int = 1) = listOf(
        event(seconds, EventType.SUBSTITUTION_OUT, minute, out, period = period),
        event(seconds + 1, EventType.SUBSTITUTION_IN, minute, into, period = period)
    )

    @Test
    fun theFirstEntryIsTheSideThatKickedOff() {
        val entries = timeline(changes = listOf(change(0, 0, "1-2-1", kickoffSlots)))
        assertEquals(1, entries.size)
        val start = entries.single()
        assertEquals(TimelineChange.KICKOFF, start.change)
        assertEquals(listOf(1, 2, 1), start.formation)
        assertEquals(kickoffSlots, start.slots)
        assertEquals(listOf("f", "g"), start.bench)
    }

    @Test
    fun aSubstitutionPutsThePlayerComingOnInThePlaceOfTheOneGoingOff() {
        val entries = timeline(
            events = substitution(100, 12, out = "c", into = "f"),
            changes = listOf(change(0, 0, "1-2-1", kickoffSlots))
        )
        val sub = entries.last()
        assertEquals(TimelineChange.SUBSTITUTION, sub.change)
        assertEquals(12, sub.minute)
        assertEquals("f", sub.slots[2])
        assertEquals("f", sub.playerIn)
        assertEquals("c", sub.playerOut)
        assertEquals(listOf("c", "g"), sub.bench)
    }

    @Test
    fun goalsAssistsAndYellowCardsMoveNobody() {
        val entries = timeline(
            events = listOf(
                event(50, EventType.GOAL, 5, "e"),
                event(51, EventType.ASSIST, 5, "d"),
                event(60, EventType.YELLOW_CARD, 7, "b"),
                event(70, EventType.GOAL, 9, null, isOpponent = true)
            ),
            changes = listOf(change(0, 0, "1-2-1", kickoffSlots))
        )
        assertEquals(listOf(TimelineChange.KICKOFF), entries.map { it.change })
    }

    @Test
    fun aRedCardLeavesThePlayersPlaceEmpty() {
        val entries = timeline(
            events = listOf(event(100, EventType.RED_CARD, 20, "d")),
            changes = listOf(change(0, 0, "1-2-1", kickoffSlots))
        )
        val red = entries.last()
        assertEquals(TimelineChange.SENT_OFF, red.change)
        assertNull(red.slots[3])
        assertEquals(listOf("d"), red.sentOff)
        assertEquals("d", red.playerOut)
        assertEquals(listOf("f", "g"), red.bench, "someone sent off isn't on the bench either")
    }

    @Test
    fun aNewFormationAndASwapOfPositionsAreTheirOwnEntries() {
        val entries = timeline(
            changes = listOf(
                change(0, 0, "1-2-1", kickoffSlots),
                change(100, 10, "2-1-1", kickoffSlots),
                change(200, 18, "2-1-1", kickoffSlots + mapOf(1 to "c", 2 to "b"))
            )
        )
        assertEquals(listOf(TimelineChange.KICKOFF, TimelineChange.FORMATION, TimelineChange.POSITIONS), entries.map { it.change })
        assertEquals(listOf(2, 1, 1), entries[1].formation)
        assertEquals("c", entries[2].slots[1])
    }

    @Test
    fun quickSavesAtTheSameMinuteAreOneEntry() {
        val entries = timeline(
            changes = listOf(
                change(0, 0, "1-2-1", kickoffSlots),
                change(100, 10, "1-2-1", kickoffSlots + mapOf(1 to "c", 2 to "b")),
                change(105, 10, "1-2-1", kickoffSlots + mapOf(1 to "c", 2 to "b", 3 to "e", 4 to "d"))
            )
        )
        assertEquals(2, entries.size)
        assertEquals("d", entries[1].slots[4])
        assertEquals(TimelineChange.POSITIONS, entries[1].change)
    }

    @Test
    fun swapsThatUndoEachOtherLeaveNoEntry() {
        val entries = timeline(
            changes = listOf(
                change(0, 0, "1-2-1", kickoffSlots),
                change(100, 10, "1-2-1", kickoffSlots + mapOf(1 to "c", 2 to "b")),
                change(105, 10, "1-2-1", kickoffSlots)
            )
        )
        assertEquals(listOf(TimelineChange.KICKOFF), entries.map { it.change })
    }

    @Test
    fun everythingIsReplayedInTheOrderItWasLogged() {
        // The coach swaps b and c, then brings f on for c (now in b's old place), then changes formation.
        val entries = timeline(
            events = substitution(200, 15, out = "c", into = "f"),
            changes = listOf(
                change(0, 0, "1-2-1", kickoffSlots),
                change(100, 10, "1-2-1", kickoffSlots + mapOf(1 to "c", 2 to "b")),
                change(300, 20, "2-1-1", kickoffSlots + mapOf(1 to "f", 2 to "b"))
            )
        )
        assertEquals(
            listOf(TimelineChange.KICKOFF, TimelineChange.POSITIONS, TimelineChange.SUBSTITUTION, TimelineChange.FORMATION),
            entries.map { it.change }
        )
        assertEquals("f", entries[2].slots[1])
        assertEquals(listOf(2, 1, 1), entries[3].formation)
    }

    @Test
    fun aMatchKickedOffBeforeArrangementsWereKeptPlacesTheStartersByPosition() {
        val entries = timeline(
            events = substitution(100, 12, out = "a", into = "g"),
            changes = emptyList(),
            positions = mapOf("a" to PlayerPosition.STRIKER, "e" to PlayerPosition.GOALKEEPER)
        )
        assertEquals("e", entries.first().slots[0])
        assertEquals("a", entries.first().slots[4])
        assertEquals("g", entries.last().slots[4])
    }

    // A 7-a-side team (2-3-1) for the replacement tests: a in slot 3 and x in slot 5 start; b, c, z1, b1,
    // y, z9 and c9 are on the bench.
    private val sevenSlots = mapOf(0 to "k", 1 to "p1", 2 to "p2", 3 to "a", 4 to "p4", 5 to "x", 6 to "p6")
    private val sevenCallUps = (sevenSlots.values + listOf("b", "c", "z1", "b1", "y", "z9", "c9")).mapIndexed { i, id ->
        MatchCallUp(id = "cu-$id", matchId = "m", playerId = id, status = CallUpStatus.CALLED_UP, isStarting = i < 7)
    }

    private fun sevenTimeline(events: List<MatchEvent>, changes: List<MatchLineupChange>) =
        matchTimeline(7, "2-3-1", sevenCallUps, emptyMap(), events, listOf(change(0, 0, "2-3-1", sevenSlots)) + changes)

    // The 12' arrangement: slot 3 and slot 5 as the kickoff had them, p1 and p2 swapped (so it is an entry).
    private fun arrangementAt12(seconds: Int) =
        change(seconds, 12, "2-3-1", sevenSlots + mapOf(1 to "p2", 2 to "p1"))

    @Test
    fun aSubstitutionMovedEarlierReplaysInMinuteOrder() {
        // B→C at 15' is logged first; A→B at 10' is logged after it (moved earlier).
        val entries = sevenTimeline(
            events = substitution(100, 15, out = "b", into = "c") + substitution(200, 10, out = "a", into = "b"),
            changes = emptyList()
        )
        val subs = entries.filter { it.change == TimelineChange.SUBSTITUTION }
        assertEquals(listOf(10 to "b", 15 to "c"), subs.map { it.minute to it.playerIn })
        val last = entries.last().slots.values
        assertTrue("c" in last)
        assertFalse("a" in last)
        assertFalse("b" in last)
    }

    @Test
    fun aSavedArrangementShowsTheReplacementInTheGonePlayersSlot() {
        // Pins the replay order (the late-logged 8' exit replays before the 12' arrangement); the slot rule
        // itself is pinned by the chain tests below. The 12' arrangement still lists a in slot 3.
        val entries = sevenTimeline(
            events = substitution(300, 8, out = "a", into = "b"),
            changes = listOf(arrangementAt12(200))
        )
        assertEquals("b", entries.single { it.minute == 12 }.slots[3])
    }

    @Test
    fun theReplacementChainIsFollowed() {
        // a→b→z9 for slot 3 and x→y→c9 for slot 5. The last players sort the other way round from their
        // slots, so stopping after one hop (or no chain) leaves both to the free fill: c9 in 3, z9 in 5.
        val entries = sevenTimeline(
            events = substitution(100, 3, out = "a", into = "b") + substitution(110, 5, out = "b", into = "z9") +
                substitution(120, 4, out = "x", into = "y") + substitution(130, 6, out = "y", into = "c9"),
            changes = listOf(arrangementAt12(200))
        )
        val at12 = entries.single { it.minute == 12 }
        assertEquals("z9", at12.slots[3])
        assertEquals("c9", at12.slots[5])
    }

    @Test
    fun aReplacementWhoIsOffThePitchIsNotPlaced() {
        // a→b, then b is sent off: nobody on the pitch replaced a, so slot 3 stays empty. y, who replaced x,
        // takes x's slot 5 (the free fill alone would put him in the first free slot, 3).
        val entries = sevenTimeline(
            events = substitution(100, 3, out = "a", into = "b") + substitution(120, 4, out = "x", into = "y") +
                event(140, EventType.RED_CARD, 5, "b"),
            changes = listOf(arrangementAt12(200))
        )
        val at12 = entries.single { it.minute == 12 }
        assertNull(at12.slots[3])
        assertEquals("y", at12.slots[5])
        assertFalse("b" in at12.slots.values)
    }

    @Test
    fun aReplacementAlreadyPlacedByTheArrangementKeepsHisSlot() {
        // a→b at 3'; the 12' arrangement lists a in slot 3 and b in slot 4 (p4 left out). b stays in 4 and
        // the free fill puts p4 in 3.
        val entries = sevenTimeline(
            events = substitution(100, 3, out = "a", into = "b"),
            changes = listOf(change(200, 12, "2-3-1", sevenSlots + mapOf(1 to "p2", 2 to "p1", 4 to "b")))
        )
        val at12 = entries.single { it.minute == 12 }
        assertEquals("b", at12.slots[4])
        assertEquals("p4", at12.slots[3])
        assertEquals(1, at12.slots.values.count { it == "b" })
    }

    @Test
    fun eachGonePlayerIsReplacedInHisOwnSlot() {
        // Sorted by id, b1 would come before z1 and take slot 3: the chain must win over the free-slot fill.
        val entries = sevenTimeline(
            events = substitution(100, 5, out = "a", into = "z1") + substitution(150, 7, out = "x", into = "b1"),
            changes = listOf(arrangementAt12(200))
        )
        val at12 = entries.single { it.minute == 12 }
        assertEquals("z1", at12.slots[3])
        assertEquals("b1", at12.slots[5])
    }
}
