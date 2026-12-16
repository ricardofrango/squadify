package com.sportssoftw.squadcall.model

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * The shared rule behind removing events (a substitution's two records, a goal and its assist): the
 * game is replayed without them and the removal is refused only for the clashes it creates.
 * Players: A (a) and D (k) start; B (b) and C (c) are on the bench.
 */
class SubstitutionRemovalTest {

    private val t0 = Instant.fromEpochMilliseconds(0)
    private val live = Match(
        id = "m", clubId = "c", teamId = "t", opponentId = "o", dateTime = t0,
        status = MatchStatus.LIVE, halfLengthMinutes = 25, kickoffAt = t0
    )

    private fun callUp(id: String, starting: Boolean) =
        MatchCallUp("cu-$id", "m", id, CallUpStatus.CALLED_UP, isStarting = starting)

    private val callUps = listOf(callUp("a", true), callUp("k", true), callUp("b", false), callUp("c", false))

    private var seq = 0

    private fun ev(type: EventType, player: String?, minute: Int, opponent: Boolean = false) =
        MatchEvent("e${seq}", "m", type, minute, player, isOpponent = opponent, createdAt = t0 + (seq++).seconds, period = 1)

    private fun sub(out: String, into: String, minute: Int) =
        SubstitutionPair(ev(EventType.SUBSTITUTION_OUT, out, minute), ev(EventType.SUBSTITUTION_IN, into, minute))

    private fun List<SubstitutionPair>.flat() = flatMap { listOf(it.out, it.into) }
    private fun SubstitutionPair.flat() = listOf(out, into)

    private fun ids(s: SubstitutionPair) = setOf(s.out.id, s.into.id)

    private fun remove(events: List<MatchEvent>, ids: Set<String>, liveMinute: Int? = null) =
        checkEventsRemoval(live, callUps, events, ids, liveMinute)

    private fun clashOf(r: SubstitutionMoveCheck) = (r as SubstitutionMoveCheck.Refused).clash

    // A->B 10', B->C 15', D->B 20'
    private val ab = sub("a", "b", 10)
    private val bc = sub("b", "c", 15)
    private val db = sub("k", "b", 20)
    private val chain = listOf(ab, bc, db).flat()

    @Test
    fun developersScenarioRemovingTheMiddleSubstitutionIsRefused() {
        val clash = clashOf(remove(chain, ids(bc)))
        assertEquals(SubstitutionClashKind.IN_PLAYER_ALREADY_ON_PITCH, clash.kind)
        assertEquals("b", clash.playerId)
        assertEquals(db.into.id, clash.eventId)
    }

    @Test
    fun removingTheLastSubstitutionOfTheChainIsAllowed() {
        assertEquals(SubstitutionMoveCheck.Allowed, remove(chain, ids(db)))
    }

    @Test
    fun removingTheFirstWhileTheSecondDependsOnItIsRefused() {
        val clash = clashOf(remove(listOf(ab, bc).flat(), ids(ab)))
        assertEquals(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, clash.kind)
        assertEquals("b", clash.playerId)
        assertEquals(bc.out.id, clash.eventId)
    }

    @Test
    fun removingASubstitutionWhoseIncomingPlayerLaterScoredIsRefused() {
        val s = sub("a", "b", 10)
        val goal = ev(EventType.GOAL, "b", 14)
        val clash = clashOf(remove(s.flat() + goal, ids(s)))
        assertEquals(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, clash.kind)
        assertEquals(goal.id, clash.eventId)
    }

    @Test
    fun anAssistOrShotByTheIncomingPlayerBlocksToo() {
        val s = sub("a", "b", 10)
        listOf(EventType.ASSIST, EventType.SHOT).forEach { type ->
            val e = ev(type, "b", 12)
            assertEquals(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, clashOf(remove(s.flat() + e, ids(s))).kind)
        }
    }

    @Test
    fun removingAGoalOrARedCardIsNeverRefusedByItself() {
        val goal = ev(EventType.GOAL, "a", 5)
        val red = ev(EventType.RED_CARD, "k", 8)
        val events = listOf(ab, bc).flat() + goal + red
        assertEquals(SubstitutionMoveCheck.Allowed, remove(events, setOf(goal.id)))
        assertEquals(SubstitutionMoveCheck.Allowed, remove(events, setOf(red.id)))
    }

    @Test
    fun aClashThatAlreadyExistedIsNeverBlamedOnTheRemoval() {
        // C scores at 12 without ever being on: already a clash. Removing an unrelated substitution is fine.
        val s = sub("a", "b", 10)
        val badGoal = ev(EventType.GOAL, "c", 12)
        assertEquals(SubstitutionMoveCheck.Allowed, remove(s.flat() + badGoal, ids(s)))
    }

    @Test
    fun theWholeRemovalSetIsJudgedTogether() {
        // A->B 10', B->A 20' and A scores at 25': taking out both substitutions leaves A on all game.
        val s1 = sub("a", "b", 10)
        val s2 = sub("b", "a", 20)
        val goal = ev(EventType.GOAL, "a", 25)
        val events = s1.flat() + s2.flat() + goal
        assertEquals(SubstitutionMoveCheck.Allowed, remove(events, ids(s1) + ids(s2)))
        assertTrue(remove(events, ids(s1)) is SubstitutionMoveCheck.Refused)
    }

    @Test
    fun aSubstitutionIsCheckedAsAUnitNotOneRecordAtATime() {
        // B->A 20' brings A back, and A scores at 25'. Without the pair, A stays off and the goal clashes.
        // Removing only the OUT record would wrongly leave A's goal looking fine.
        val s1 = sub("a", "b", 10)
        val s2 = sub("b", "a", 20)
        val goal = ev(EventType.GOAL, "a", 25)
        val events = s1.flat() + s2.flat() + goal
        val asPair = clashOf(remove(events, ids(s2)))
        assertEquals(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, asPair.kind)
        assertEquals(goal.id, asPair.eventId)
        assertEquals(SubstitutionMoveCheck.Allowed, remove(events, setOf(s2.out.id)))
    }

    @Test
    fun theEarliestNewClashIsReported() {
        val s1 = sub("a", "b", 10)
        val g1 = ev(EventType.GOAL, "b", 18)
        val g2 = ev(EventType.GOAL, "b", 12)
        val clash = clashOf(remove(s1.flat() + g1 + g2, ids(s1)))
        assertEquals(g2.id, clash.eventId)
    }

    @Test
    fun theLiveClockBoundsTheReplay() {
        // A substitution logged past the running clock: nothing new happens, removal is judged as usual.
        assertEquals(SubstitutionMoveCheck.Allowed, remove(chain, ids(db), liveMinute = 21))
        assertTrue(remove(chain, ids(bc), liveMinute = 21) is SubstitutionMoveCheck.Refused)
    }
}
