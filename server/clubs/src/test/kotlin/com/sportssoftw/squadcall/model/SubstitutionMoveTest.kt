package com.sportssoftw.squadcall.model

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * The shared rule behind moving a substitution's minute: the pairing of OUT and IN records, and the
 * replay that refuses a move which would make the game impossible (a clash that already existed
 * before the move is never refused).
 */
class SubstitutionMoveTest {

    private val t0 = Instant.fromEpochMilliseconds(0)

    // 25' halves; the first half ended at 27' (stoppage), the second starts at 25' on the clock, full time 52'.
    private val firstHalfLive = Match(
        id = "m", clubId = "c", teamId = "t", opponentId = "o", dateTime = t0,
        status = MatchStatus.LIVE, halfLengthMinutes = 25, kickoffAt = t0
    )
    private val halfTime = firstHalfLive.copy(status = MatchStatus.HALF_TIME, firstHalfEndMinute = 27)
    private val secondHalfLive = halfTime.copy(status = MatchStatus.LIVE, secondHalfStartedAt = t0 + 40.minutes)
    private val finished = secondHalfLive.copy(status = MatchStatus.FINISHED, fullTimeMinute = 52)

    private fun callUp(id: String, starting: Boolean) =
        MatchCallUp("cu-$id", "m", id, CallUpStatus.CALLED_UP, isStarting = starting)

    // a and k start; b and c are on the bench.
    private val callUps = listOf(callUp("a", true), callUp("k", true), callUp("b", false), callUp("c", false))

    private var seq = 0

    // Log order = the order the test creates events in.
    private fun ev(type: EventType, player: String?, minute: Int, half: Int? = 1, opponent: Boolean = false) =
        MatchEvent("e${seq}", "m", type, minute, player, isOpponent = opponent, createdAt = t0 + (seq++).seconds, period = half)

    private fun sub(out: String, into: String, minute: Int, half: Int? = 1) =
        SubstitutionPair(ev(EventType.SUBSTITUTION_OUT, out, minute, half), ev(EventType.SUBSTITUTION_IN, into, minute, half))

    private fun List<SubstitutionPair>.flat() = flatMap { listOf(it.out, it.into) }

    private fun check(
        events: List<MatchEvent>, s: SubstitutionPair, minute: Int, half: Int = 1,
        match: Match = finished, live: Int? = null
    ) = checkSubstitutionMove(match, callUps, events, s.out.id, s.into.id, minute, half, live)

    private fun refused(kind: SubstitutionClashKind, player: String? = null, eventId: String? = null) =
        { r: SubstitutionMoveCheck ->
            val c = (r as SubstitutionMoveCheck.Refused).clash
            assertEquals(kind, c.kind)
            player?.let { assertEquals(it, c.playerId) }
            eventId?.let { assertEquals(it, c.eventId) }
        }

    private fun clashOf(r: SubstitutionMoveCheck) = (r as SubstitutionMoveCheck.Refused).clash

    private fun moved(events: List<MatchEvent>, s: SubstitutionPair, minute: Int, half: Int = 1) =
        events.map { if (it.id == s.out.id || it.id == s.into.id) it.copy(minute = minute, period = half) else it }

    @Test
    fun developersExampleSecondSubstitutionStillAfterTheFirstIsAllowed() {
        val s1 = sub("a", "b", 10)
        val s2 = sub("b", "c", 15)
        assertEquals(SubstitutionMoveCheck.Allowed, check(listOf(s1, s2).flat(), s2, 11))
    }

    @Test
    fun aLateLoggedSubstitutionMovesBackToItsRealMinute() {
        val s = sub("a", "b", 20)
        assertEquals(SubstitutionMoveCheck.Allowed, check(listOf(s).flat(), s, 12))
    }

    @Test
    fun aSubstitutionCanShareTheMinuteThatBroughtThePlayerOn() {
        val s1 = sub("a", "b", 10)
        val s2 = sub("b", "c", 15)
        val events = listOf(s1, s2).flat()
        assertEquals(SubstitutionMoveCheck.Allowed, check(events, s2, 10))
        assertEquals(0, playerMinutes(finished, callUps, moved(events, s2, 10)).getValue("b").minutes)
    }

    @Test
    fun movesFromTheSecondHalfToTheFirst() {
        val s = sub("a", "b", 30, half = 2)
        assertEquals(SubstitutionMoveCheck.Allowed, check(listOf(s).flat(), s, 20, half = 1))
    }

    @Test
    fun incomingScorerAtTheSameMinuteIsAllowed() {
        val s = sub("a", "b", 10)
        val g = ev(EventType.GOAL, "b", 15)
        assertEquals(SubstitutionMoveCheck.Allowed, check(listOf(s).flat() + g, s, 15))
    }

    @Test
    fun outgoingScorerAtTheSameMinuteIsAllowed() {
        val s = sub("a", "b", 20)
        val g = ev(EventType.GOAL, "a", 15)
        assertEquals(SubstitutionMoveCheck.Allowed, check(listOf(s).flat() + g, s, 15))
    }

    @Test
    fun aCardOnTheBenchDoesNotBlock() {
        val s = sub("a", "b", 3)
        val yellow = ev(EventType.YELLOW_CARD, "b", 5)
        assertEquals(SubstitutionMoveCheck.Allowed, check(listOf(s).flat() + yellow, s, 12))
    }

    @Test
    fun anOldClashTheMoveDidNotCauseDoesNotBlock() {
        val g = ev(EventType.GOAL, "c", 5)
        val s = sub("a", "b", 20)
        assertEquals(SubstitutionMoveCheck.Allowed, check(listOf(g) + listOf(s).flat(), s, 12))
    }

    @Test
    fun rollingSubstitutionsMove() {
        val s1 = sub("a", "b", 10)
        val s2 = sub("b", "a", 20)
        assertEquals(SubstitutionMoveCheck.Allowed, check(listOf(s1, s2).flat(), s2, 12))
    }

    @Test
    fun developersExampleTooEarlyIsRefused() {
        val s1 = sub("a", "b", 10)
        val s2 = sub("b", "c", 15)
        val r = check(listOf(s1, s2).flat(), s2, 9)
        refused(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "b", s2.out.id)(r)
        assertEquals(9, clashOf(r).minute)
    }

    @Test
    fun theFirstMovedPastTheSecondIsRefused() {
        val s1 = sub("a", "b", 10)
        val s2 = sub("b", "c", 15)
        val r = check(listOf(s1, s2).flat(), s1, 16)
        refused(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "b", s2.out.id)(r)
        assertEquals(15, clashOf(r).minute)
    }

    @Test
    fun incomingPlayersGoalBeforeHisNewEntryIsRefused() {
        val s = sub("a", "c", 10)
        val g = ev(EventType.GOAL, "c", 12)
        val r = check(listOf(s).flat() + g, s, 14)
        refused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, "c", g.id)(r)
        assertEquals(EventType.GOAL, clashOf(r).eventType)
        assertEquals(12, clashOf(r).minute)
    }

    @Test
    fun everyPlayerEventCountsNotOnlyGoals() {
        for (type in listOf(EventType.ASSIST, EventType.OWN_GOAL, EventType.SHOT, EventType.SHOT_ON_GOAL, EventType.FOUL)) {
            val s = sub("a", "c", 10)
            val e = ev(type, "c", 12)
            val r = check(listOf(s).flat() + e, s, 14)
            refused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, "c", e.id)(r)
            assertEquals(type, clashOf(r).eventType)
        }
    }

    @Test
    fun outgoingScorerAfterHisNewExitIsRefused() {
        val s = sub("a", "b", 25)
        val g = ev(EventType.GOAL, "a", 20)
        refused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, "a", g.id)(check(listOf(s).flat() + g, s, 18))
    }

    @Test
    fun incomingPlayerSentOffBeforeHisNewEntryIsRefused() {
        val s = sub("a", "b", 35, 2)
        val r = ev(EventType.RED_CARD, "b", 40, 2)
        refused(SubstitutionClashKind.IN_PLAYER_SENT_OFF, "b", r.id)(check(listOf(s).flat() + r, s, 41, half = 2))
    }

    @Test
    fun outgoingPlayerAlreadySentOffIsRefused() {
        val s = sub("a", "b", 20)
        val red = ev(EventType.RED_CARD, "a", 25)
        refused(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "a", s.out.id)(check(listOf(s).flat() + red, s, 26))
    }

    @Test
    fun theRecordedGoalkeeperIsNotAClash() {
        val s = sub("k", "b", 25)
        val g = ev(EventType.GOAL, null, 20, opponent = true).copy(goalkeeperPlayerId = "k")
        assertEquals(SubstitutionMoveCheck.Allowed, check(listOf(s).flat() + g, s, 18))
    }

    @Test
    fun notPastTheLiveClock() {
        val s = sub("a", "b", 29)
        val events = listOf(s).flat()
        assertEquals(SubstitutionMoveCheck.Allowed, check(events, s, 30, match = firstHalfLive, live = 30))
        refused(SubstitutionClashKind.MINUTE_OUTSIDE_HALF)(check(events, s, 31, match = firstHalfLive, live = 30))
    }

    @Test
    fun onlyInsideItsHalf() {
        val s = sub("a", "b", 10)
        val events = listOf(s).flat()
        assertEquals(SubstitutionMoveCheck.Allowed, check(events, s, 27, 1))
        assertEquals(SubstitutionMoveCheck.Allowed, check(events, s, 25, 2))
        assertEquals(SubstitutionMoveCheck.Allowed, check(events, s, 52, 2))
        refused(SubstitutionClashKind.MINUTE_OUTSIDE_HALF)(check(events, s, 28, 1))
        refused(SubstitutionClashKind.MINUTE_OUTSIDE_HALF)(check(events, s, 24, 2))
        refused(SubstitutionClashKind.MINUTE_OUTSIDE_HALF)(check(events, s, 53, 2))
    }

    @Test
    fun onlyAHalfThatWasPlayed() {
        val s = sub("a", "b", 10)
        val events = listOf(s).flat()
        val onePeriod = finished.copy(halves = 1, secondHalfStartedAt = null, firstHalfEndMinute = null, fullTimeMinute = 27)
        refused(SubstitutionClashKind.HALF_NOT_PLAYED)(check(events, s, 26, 2, match = halfTime))
        refused(SubstitutionClashKind.HALF_NOT_PLAYED)(check(events, s, 5, 2, match = onePeriod))
        refused(SubstitutionClashKind.HALF_NOT_PLAYED)(check(events, s, 5, 0))
        refused(SubstitutionClashKind.HALF_NOT_PLAYED)(check(events, s, 5, 3))
    }

    @Test
    fun idsThatAreNotAPairAreRefused() {
        val s1 = sub("a", "b", 10)
        val s2 = sub("k", "c", 20)
        val o = ev(EventType.SUBSTITUTION_OUT, "a", 30)
        val i = ev(EventType.SUBSTITUTION_IN, "b", 31)
        val events = listOf(s1, s2).flat() + o + i
        fun go(outId: String, inId: String, list: List<MatchEvent> = events) =
            checkSubstitutionMove(finished, callUps, list, outId, inId, 12, 1)
        refused(SubstitutionClashKind.NOT_A_SUBSTITUTION)(go(s1.out.id, s2.into.id))
        refused(SubstitutionClashKind.NOT_A_SUBSTITUTION)(go(s1.out.id, s2.out.id))
        refused(SubstitutionClashKind.NOT_A_SUBSTITUTION)(go("nope", s1.into.id))
        refused(SubstitutionClashKind.NOT_A_SUBSTITUTION)(go(o.id, i.id))
        val opponentCopy = listOf(s1.out.copy(isOpponent = true), s1.into.copy(isOpponent = true))
        refused(SubstitutionClashKind.NOT_A_SUBSTITUTION)(go(s1.out.id, s1.into.id, opponentCopy))
    }

    @Test
    fun sameMinuteRunsInLogOrder() {
        val s1 = sub("a", "b", 10)
        val s2 = sub("b", "c", 12)
        assertEquals(SubstitutionMoveCheck.Allowed, check(listOf(s1, s2).flat(), s2, 10))

        val late2 = sub("b", "c", 12)
        val early1 = sub("a", "b", 10)
        refused(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "b")(check(listOf(late2, early1).flat(), late2, 10))
    }

    @Test
    fun halfMattersMoreThanMinute() {
        val s1 = sub("a", "b", 27, 1)
        val s2 = sub("b", "c", 30, 2)
        val events = listOf(s1, s2).flat()
        assertEquals(SubstitutionMoveCheck.Allowed, check(events, s2, 26, half = 2))
        refused(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "b")(check(events, s2, 26, half = 1))
    }

    // The unmoved substitution has no period: the fallback (createdAt against secondHalfStartedAt = 40')
    // decides which half it is in, so the verdict on moving the other one depends on it.
    @Test
    fun nullPeriodEventsFallBackToTheSecondHalfStart() {
        val s1 = sub("a", "b", 26, half = null)
        val lateS1 = SubstitutionPair(
            s1.out.copy(createdAt = t0 + 50.minutes),
            s1.into.copy(createdAt = t0 + 50.minutes + 1.seconds)
        )
        val s2 = sub("b", "c", 30, half = 2)
        val events = listOf(lateS1, s2).flat()
        // b only comes on in the second half, so he can't go off in the first.
        refused(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "b")(check(events, s2, 27, half = 1))
        assertEquals(SubstitutionMoveCheck.Allowed, check(events, s2, 27, half = 2))
    }

    @Test
    fun nullPeriodEventsLoggedBeforeTheSecondHalfStartAreInTheFirstHalf() {
        val s1 = sub("a", "b", 26, half = null) // createdAt is seconds after t0: before the second half
        val s2 = sub("b", "c", 30, half = 2)
        val events = listOf(s1, s2).flat()
        assertEquals(SubstitutionMoveCheck.Allowed, check(events, s2, 27, half = 1))
        refused(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "b")(check(events, s2, 20, half = 1))
    }

    @Test
    fun aMovedPairStillPairsWhenAnotherSubstitutionSharesTheMinute() {
        val s1 = sub("a", "b", 10)
        val s2 = sub("k", "c", 20)
        val events = listOf(s1, s2).flat()
        assertEquals(SubstitutionMoveCheck.Allowed, check(events, s2, 10))
        assertEquals(
            listOf(s1.out.id to s1.into.id, s2.out.id to s2.into.id),
            substitutionPairs(moved(events, s2, 10)).map { it.out.id to it.into.id }
        )
    }

    @Test
    fun atHalfTimeTheFirstHalfEndsAtItsStoredEnd() {
        val s = sub("a", "b", 10)
        val events = listOf(s).flat()
        assertEquals(SubstitutionMoveCheck.Allowed, check(events, s, 27, 1, match = halfTime, live = null))
        refused(SubstitutionClashKind.MINUTE_OUTSIDE_HALF)(check(events, s, 28, 1, match = halfTime, live = null))
    }

    @Test
    fun pairsByMinuteAndHalfInLogOrder() {
        // Interleaved log: only the period can pair them correctly.
        val outA = ev(EventType.SUBSTITUTION_OUT, "a", 46, 1)
        val outK = ev(EventType.SUBSTITUTION_OUT, "k", 46, 2)
        val inC = ev(EventType.SUBSTITUTION_IN, "c", 46, 2)
        val inB = ev(EventType.SUBSTITUTION_IN, "b", 46, 1)
        val pairs = substitutionPairs(listOf(outA, outK, inC, inB))
        assertEquals(listOf(outA.id to inB.id, outK.id to inC.id), pairs.map { it.out.id to it.into.id })
    }

    @Test
    fun optionsListEveryMinuteOfTheHalfWithItsVerdict() {
        val s1 = sub("a", "b", 10)
        val s2 = sub("b", "c", 15)
        val options = substitutionMoveOptions(finished, callUps, listOf(s1, s2).flat(), s2.out.id, s2.into.id, period = 1)
        assertEquals((0..27).toList(), options.map { it.first })
        options.forEach { (minute, verdict) ->
            if (minute < 10) assertTrue(verdict is SubstitutionMoveCheck.Refused, "minute $minute")
            else assertEquals(SubstitutionMoveCheck.Allowed, verdict, "minute $minute")
        }
    }
}
