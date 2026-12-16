package com.sportssoftw.squadcall.model

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * The shared rule behind editing a goal or a card in place: structural refusals, the replay that refuses
 * only the clashes the edit creates, the events after an edit (the linked assist follows), and the picker's
 * list of who can score or assist at a minute.
 */
class EventEditTest {

    private val t0 = Instant.fromEpochMilliseconds(0)

    // 25' halves; the first half ended at 27', the second starts at 25' on the clock, full time 52'.
    private val firstHalfLive = Match(
        id = "m", clubId = "c", teamId = "t", opponentId = "o", dateTime = t0,
        status = MatchStatus.LIVE, halfLengthMinutes = 25, kickoffAt = t0
    )
    private val halfTime = firstHalfLive.copy(status = MatchStatus.HALF_TIME, firstHalfEndMinute = 27)
    private val secondHalfLive = halfTime.copy(status = MatchStatus.LIVE, secondHalfStartedAt = t0 + 40.minutes)
    private val finished = secondHalfLive.copy(status = MatchStatus.FINISHED, fullTimeMinute = 52)

    private fun callUp(id: String, starting: Boolean) =
        MatchCallUp("cu-$id", "m", id, CallUpStatus.CALLED_UP, isStarting = starting)

    // a and k start; b and c are on the bench; d was never on.
    private val callUps = listOf(callUp("a", true), callUp("k", true), callUp("b", false), callUp("c", false), callUp("d", false))

    private var seq = 0

    private fun ev(
        type: EventType, player: String?, minute: Int, half: Int? = 1, opponent: Boolean = false,
        id: String = "e$seq", related: String? = null, goalkeeper: String? = null
    ) = MatchEvent(
        id, "m", type, minute, player, isOpponent = opponent, createdAt = t0 + (seq++).seconds, period = half,
        relatedEventId = related, goalkeeperPlayerId = goalkeeper
    )

    private fun goal(id: String, scorer: String?, minute: Int, half: Int = 1) = ev(EventType.GOAL, scorer, minute, half, id = id)
    private fun assist(of: String, player: String, minute: Int, half: Int = 1) =
        ev(EventType.ASSIST, player, minute, half, id = "assist-of-$of", related = of)

    // b comes on for a at 10'.
    private fun subAB() = listOf(
        ev(EventType.SUBSTITUTION_OUT, "a", 10, 1, id = "outA"),
        ev(EventType.SUBSTITUTION_IN, "b", 10, 1, id = "inB")
    )

    private fun edit(
        events: List<MatchEvent>, id: String, minute: Int, half: Int = 1, scorer: String? = null,
        assist: String? = null, keeper: String? = null, type: EventType? = null, match: Match = finished, live: Int? = null
    ) = checkEventEdit(match, callUps, events, id, EditMatchEventRequest(minute, half, scorer, assist, keeper, type), live)

    private fun clashOf(r: SubstitutionMoveCheck) = (r as SubstitutionMoveCheck.Refused).clash

    private fun assertRefused(kind: SubstitutionClashKind, r: SubstitutionMoveCheck, player: String? = null, eventId: String? = null) {
        val c = clashOf(r)
        assertEquals(kind, c.kind)
        player?.let { assertEquals(it, c.playerId) }
        eventId?.let { assertEquals(it, c.eventId) }
    }

    // ---- scorer and assist on the pitch

    @Test
    fun aGoalMovedWhileItsScorerIsStillOnThePitchIsAllowed() {
        val events = subAB() + goal("g", "a", 5)
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "g", 8, scorer = "a"))
    }

    @Test
    fun aScorerWhoHasWentOffByTheNewMinuteIsRefused() {
        val events = subAB() + goal("g", "a", 5)
        assertRefused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, edit(events, "g", 12, scorer = "a"), "a", "g")
    }

    @Test
    fun aScorerWhoComesOnLaterIsRefusedAtTheMinuteBeforeAndAllowedAtTheMinuteHeComesOn() {
        val events = subAB() + goal("g", "a", 5)
        assertRefused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, edit(events, "g", 9, scorer = "b"), "b", "g")
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "g", 10, scorer = "b"))
    }

    @Test
    fun changingTheScorerToABenchPlayerWhoDidNotPlayIsRefused() {
        val events = listOf(goal("g", "a", 5))
        assertRefused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, edit(events, "g", 5, scorer = "d"), "d", "g")
    }

    @Test
    fun aGoalWithoutAScorerNeedsNobodyOnThePitch() {
        val events = listOf(goal("g", "a", 5))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "g", 40, half = 2, scorer = null))
    }

    @Test
    fun anAssistGiverNotOnThePitchAtTheNewMinuteIsRefusedAndNamesTheAssist() {
        val events = subAB() + goal("g", "k", 5) + assist("g", "a", 5)
        val result = edit(events, "g", 12, scorer = "k", assist = "a")
        assertRefused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, result, "a", "assist-of-g")
        assertEquals(EventType.ASSIST, clashOf(result).eventType)
    }

    @Test
    fun aNewAssistGiverNotOnThePitchIsRefused() {
        val events = subAB() + listOf(goal("g", "k", 12))
        val result = edit(events, "g", 12, scorer = "k", assist = "a")
        assertRefused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, result, "a")
        assertEquals(EventType.ASSIST, clashOf(result).eventType)
    }

    @Test
    fun aScorerCannotAlsoGiveTheAssist() {
        val events = listOf(goal("g", "a", 5))
        assertRefused(SubstitutionClashKind.ASSIST_IS_SCORER, edit(events, "g", 5, scorer = "a", assist = "a"), "a", "g")
    }

    @Test
    fun anAssistNeedsAScorer() {
        val events = listOf(goal("g", "a", 5))
        assertRefused(SubstitutionClashKind.ASSIST_WITHOUT_SCORER, edit(events, "g", 5, scorer = null, assist = "k"))
    }

    @Test
    fun aPlayerWhoWasNotCalledUpIsRefused() {
        val events = listOf(goal("g", "a", 5))
        assertRefused(SubstitutionClashKind.PLAYER_NOT_CALLED_UP, edit(events, "g", 5, scorer = "zed"), "zed", "g")
        assertRefused(SubstitutionClashKind.PLAYER_NOT_CALLED_UP, edit(events, "g", 5, scorer = "a", assist = "zed"), "zed", "g")
    }

    // ---- minute and half bounds

    @Test
    fun aHalfNotPlayedIsRefused() {
        val events = listOf(goal("g", "a", 5))
        assertRefused(SubstitutionClashKind.HALF_NOT_PLAYED, edit(events, "g", 30, half = 2, scorer = "a", match = firstHalfLive, live = 10))
        assertRefused(SubstitutionClashKind.HALF_NOT_PLAYED, edit(events, "g", 5, half = 3, scorer = "a"))
    }

    @Test
    fun aMinuteBeyondTheLiveClockIsRefusedButTheClockItselfIsAllowed() {
        val events = listOf(goal("g", "a", 5))
        assertRefused(SubstitutionClashKind.MINUTE_OUTSIDE_HALF, edit(events, "g", 11, scorer = "a", match = firstHalfLive, live = 10))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "g", 10, scorer = "a", match = firstHalfLive, live = 10))
    }

    @Test
    fun afterTheGameAnyMinuteInsideTheHalvesIsAllowed() {
        val events = listOf(goal("g", "a", 5))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "g", 27, half = 1, scorer = "a"))
        assertRefused(SubstitutionClashKind.MINUTE_OUTSIDE_HALF, edit(events, "g", 28, half = 1, scorer = "a"))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "g", 52, half = 2, scorer = "a"))
        assertRefused(SubstitutionClashKind.MINUTE_OUTSIDE_HALF, edit(events, "g", 53, half = 2, scorer = "a"))
    }

    // ---- cards

    @Test
    fun aYellowCardForABenchPlayerIsAllowed() {
        val events = listOf(ev(EventType.YELLOW_CARD, "a", 5, id = "y"))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "y", 6, scorer = "d"))
    }

    @Test
    fun aYellowTurnedRedIsAllowedWhenThePlayerHasNothingLater() {
        val events = listOf(ev(EventType.YELLOW_CARD, "a", 20, id = "y"), goal("g", "a", 10))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "y", 20, scorer = "a", type = EventType.RED_CARD))
    }

    @Test
    fun aYellowTurnedRedIsRefusedWhenThePlayerHasLaterEvents() {
        val shot = ev(EventType.SHOT, "a", 44, 1, id = "shot")
        val events = listOf(ev(EventType.YELLOW_CARD, "a", 20, id = "y"), shot)
        assertRefused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, edit(events, "y", 20, scorer = "a", type = EventType.RED_CARD), "a", "shot")
    }

    @Test
    fun aRedCardTurnedYellowIsAllowedEvenWithLaterEventsOfThePlayer() {
        // a was sent off at 20' and still has a goal and a shot later: already impossible. Turning the red into a
        // yellow puts a back on the pitch, so the edit is fine (and a red that stays a red is not blamed for them either).
        val events = listOf(ev(EventType.RED_CARD, "a", 20, id = "r"), goal("g", "a", 30), ev(EventType.SHOT, "a", 44, 1, id = "shot"))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "r", 20, scorer = "a", type = EventType.YELLOW_CARD))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "r", 21, scorer = "a"))
    }

    @Test
    fun aYellowTurnedRedForAStarterSubstitutedOffLaterRefusesTheSubstitution() {
        // a starts and goes off at 10'. A red at 5' would take a off first, so the later substitution can't happen.
        val events = subAB() + ev(EventType.YELLOW_CARD, "a", 5, id = "y")
        assertRefused(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, edit(events, "y", 5, scorer = "a", type = EventType.RED_CARD), "a", "outA")
        // As a yellow, or as a red after the substitution, nothing changes.
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "y", 5, scorer = "a"))
    }

    @Test
    fun aRedCardForABenchPlayerWhoComesOnLaterIsRefusedAsSentOff() {
        // b is on the bench and comes on at 10'. A yellow for b at 3' turned red would have b sent off before he comes on.
        val events = subAB() + ev(EventType.YELLOW_CARD, "b", 3, id = "y")
        assertRefused(SubstitutionClashKind.IN_PLAYER_SENT_OFF, edit(events, "y", 3, scorer = "b", type = EventType.RED_CARD), "b", "y")
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "y", 3, scorer = "b"))
    }

    @Test
    fun aRedCardForAPlayerWithALaterOwnGoalIsRefusedAsAnEventOffThePitch() {
        val own = ev(EventType.OWN_GOAL, "a", 30, 1, id = "own")
        val events = listOf(ev(EventType.YELLOW_CARD, "a", 20, id = "y"), own)
        val clash = clashOf(edit(events, "y", 20, scorer = "a", type = EventType.RED_CARD))
        assertEquals(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, clash.kind)
        assertEquals(EventType.OWN_GOAL, clash.eventType)
        assertEquals("own", clash.eventId)
    }

    @Test
    fun aRedCardMovedEarlierThanALaterGoalIsRefused() {
        val events = listOf(ev(EventType.RED_CARD, "a", 20, id = "r"), goal("g", "a", 15))
        assertRefused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, edit(events, "r", 10, scorer = "a"), "a", "g")
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "r", 15, scorer = "a"))
    }

    @Test
    fun aRedCardGivenToAnotherPlayerWithLaterEventsIsRefused() {
        val events = listOf(ev(EventType.RED_CARD, "a", 20, id = "r"), goal("g", "k", 30))
        assertRefused(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, edit(events, "r", 20, scorer = "k"), "k", "g")
    }

    @Test
    fun aCardNeedsItsPlayerExceptTheOpponents() {
        val ours = listOf(ev(EventType.YELLOW_CARD, "a", 5, id = "y"))
        assertRefused(SubstitutionClashKind.PLAYER_NOT_CALLED_UP, edit(ours, "y", 5, scorer = null))
    }

    @Test
    fun anOpponentsCardTakesNoPlayerAndNeverAffectsOurPlayers() {
        // Our a scores later; the opponent's yellow turned red, moved and given a player in the request changes nothing of ours.
        val theirs = listOf(ev(EventType.YELLOW_CARD, null, 5, id = "oy", opponent = true), goal("g", "a", 30))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(theirs, "oy", 9, type = EventType.RED_CARD))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(theirs, "oy", 9, scorer = "zed", type = EventType.RED_CARD))
        // Still a card of theirs: not a goal.
        assertRefused(SubstitutionClashKind.EVENT_NOT_EDITABLE, edit(theirs, "oy", 9, type = EventType.GOAL))
    }

    // ---- other kinds of record

    @Test
    fun anOpponentGoalTakesAGoalkeeperWhoWasCalledUp() {
        val events = listOf(ev(EventType.GOAL, null, 5, 1, opponent = true, id = "og", goalkeeper = "k"))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "og", 8, keeper = "b"))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "og", 8, keeper = null))
        assertRefused(SubstitutionClashKind.PLAYER_NOT_CALLED_UP, edit(events, "og", 8, keeper = "zed"), "zed", "og")
    }

    @Test
    fun anOpponentGoalsGoalkeeperNeedNotBeOnThePitch() {
        val events = listOf(ev(EventType.GOAL, null, 5, 1, opponent = true, id = "og", goalkeeper = "k"))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "og", 8, keeper = "d"))
    }

    @Test
    fun anOwnGoalOnlyChangesMinuteAndHalf() {
        val events = listOf(ev(EventType.OWN_GOAL, "k", 5, 1, id = "own"))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "own", 40, half = 2, scorer = "d"))
        // The player sent in the request is ignored.
        val after = eventsAfterEdit(events, "own", EditMatchEventRequest(40, 2, playerId = "d"))
        assertEquals("k", after.single().playerId)
        assertEquals(40, after.single().minute)
        assertEquals(2, after.single().period)
    }

    @Test
    fun otherRecordsAreNotEditable() {
        val events = subAB() + listOf(
            ev(EventType.SHOT, "a", 3, id = "shot"), assist("g", "k", 5), goal("g", "a", 5)
        )
        listOf("outA", "inB", "shot", "assist-of-g", "missing").forEach { id ->
            assertRefused(SubstitutionClashKind.EVENT_NOT_EDITABLE, edit(events, id, 5, scorer = "a"))
        }
    }

    @Test
    fun aGoalCannotBecomeAnOwnGoalOrACardAndACardCannotBecomeAGoal() {
        val events = listOf(goal("g", "a", 5), ev(EventType.YELLOW_CARD, "a", 6, id = "y"))
        assertRefused(SubstitutionClashKind.EVENT_NOT_EDITABLE, edit(events, "g", 5, scorer = "a", type = EventType.OWN_GOAL))
        assertRefused(SubstitutionClashKind.EVENT_NOT_EDITABLE, edit(events, "g", 5, scorer = "a", type = EventType.RED_CARD))
        assertRefused(SubstitutionClashKind.EVENT_NOT_EDITABLE, edit(events, "y", 6, scorer = "a", type = EventType.GOAL))
    }

    // ---- only new clashes are blamed

    @Test
    fun aClashThatWasAlreadyThereIsNotBlamedOnTheEdit() {
        // k scored at 5' but went off at 3': already impossible. Editing the goal's minute within the same
        // impossibility, or the card, never answers for it.
        val events = listOf(
            ev(EventType.SUBSTITUTION_OUT, "k", 3, 1, id = "outK"), ev(EventType.SUBSTITUTION_IN, "b", 3, 1, id = "inB2"),
            goal("g", "k", 5), ev(EventType.YELLOW_CARD, "a", 7, id = "y")
        )
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "g", 6, scorer = "k"))
        assertEquals(SubstitutionMoveCheck.Allowed, edit(events, "y", 8, scorer = "a"))
    }

    // ---- the events after an edit

    @Test
    fun theLinkedAssistFollowsTheGoal() {
        val events = listOf(goal("g", "a", 5), assist("g", "k", 5), goal("other", "a", 6))
        val after = eventsAfterEdit(events, "g", EditMatchEventRequest(20, 1, "a", "k"))
        val moved = after.single { it.id == "assist-of-g" }
        assertEquals(20, moved.minute)
        assertEquals(1, moved.period)
        assertEquals("k", moved.playerId)
        assertEquals(events.single { it.id == "other" }, after.single { it.id == "other" })
        assertEquals(3, after.size)
    }

    @Test
    fun anAssistIsCreatedChangedAndRemoved() {
        val bare = listOf(goal("g", "a", 5))
        val created = eventsAfterEdit(bare, "g", EditMatchEventRequest(5, 1, "a", "k"), newAssistId = "new")
        val made = created.single { it.type == EventType.ASSIST }
        assertEquals("new", made.id)
        assertEquals("g", made.relatedEventId)
        assertEquals("k", made.playerId)
        assertEquals(bare.single().createdAt, made.createdAt)

        val withAssist = listOf(goal("g", "a", 5), assist("g", "k", 5))
        val changed = eventsAfterEdit(withAssist, "g", EditMatchEventRequest(5, 1, "a", "b"))
        assertEquals("b", changed.single { it.type == EventType.ASSIST }.playerId)
        assertEquals("assist-of-g", changed.single { it.type == EventType.ASSIST }.id)

        val removed = eventsAfterEdit(withAssist, "g", EditMatchEventRequest(5, 1, "a", null))
        assertTrue(removed.none { it.type == EventType.ASSIST })
        assertEquals(1, removed.size)
    }

    @Test
    fun anOpponentGoalsGoalkeeperIsRewrittenAndNothingElse() {
        val og = ev(EventType.GOAL, null, 5, 1, opponent = true, id = "og", goalkeeper = "k")
        val after = eventsAfterEdit(listOf(og), "og", EditMatchEventRequest(9, 2, goalkeeperPlayerId = "b")).single()
        assertEquals(og.copy(minute = 9, period = 2, goalkeeperPlayerId = "b"), after)
    }

    // ---- the picker

    @Test
    fun theOptionsSayWhyEachPlayerCannotBePicked() {
        val events = subAB() + listOf(
            ev(EventType.SUBSTITUTION_OUT, "k", 20, 1, id = "outK"), ev(EventType.SUBSTITUTION_IN, "c", 20, 1, id = "inC"),
            ev(EventType.RED_CARD, "c", 24, 1, id = "redC")
        )
        fun at(minute: Int, scorer: String? = null) =
            eventPlayerOptions(finished, callUps, events, minute, 1, scorer).associateBy { it.playerId }

        at(5).let {
            assertEquals(PlayerAvailability.ON_PITCH, it.getValue("a").availability)
            assertEquals(PlayerAvailability.ON_PITCH, it.getValue("k").availability)
            assertEquals(PlayerAvailability.COMES_ON, it.getValue("b").availability)
            assertEquals(10, it.getValue("b").minute)
            assertEquals(PlayerAvailability.COMES_ON, it.getValue("c").availability)
            assertEquals(20, it.getValue("c").minute)
            assertEquals(PlayerAvailability.DID_NOT_PLAY, it.getValue("d").availability)
            assertFalse(it.getValue("b").choosable)
        }
        at(15).let {
            assertEquals(PlayerAvailability.WENT_OFF, it.getValue("a").availability)
            assertEquals(10, it.getValue("a").minute)
            assertEquals(PlayerAvailability.ON_PITCH, it.getValue("b").availability)
            assertTrue(it.getValue("b").choosable)
        }
        at(26).let {
            assertEquals(PlayerAvailability.WENT_OFF, it.getValue("k").availability)
            assertEquals(20, it.getValue("k").minute)
            assertEquals(PlayerAvailability.SENT_OFF, it.getValue("c").availability)
            assertEquals(24, it.getValue("c").minute)
        }
        at(5, scorer = "a").getValue("a").let { assertEquals(PlayerAvailability.IS_SCORER, it.availability) }
    }

    @Test
    fun theOptionsFollowTheHalfAndKeepTheCallUpOrder() {
        val events = listOf(
            ev(EventType.SUBSTITUTION_OUT, "a", 30, 2, id = "outA2"), ev(EventType.SUBSTITUTION_IN, "b", 30, 2, id = "inB2")
        )
        val secondHalf = eventPlayerOptions(finished, callUps, events, 35, 2)
        assertEquals(callUps.map { it.playerId }, secondHalf.map { it.playerId })
        assertEquals(PlayerAvailability.WENT_OFF, secondHalf.first { it.playerId == "a" }.availability)
        assertEquals(PlayerAvailability.ON_PITCH, secondHalf.first { it.playerId == "b" }.availability)
        // The same minute number in the first half: the second-half substitution hasn't happened.
        val firstHalf = eventPlayerOptions(finished, callUps, events, 26, 1)
        assertEquals(PlayerAvailability.ON_PITCH, firstHalf.first { it.playerId == "a" }.availability)
        assertEquals(PlayerAvailability.COMES_ON, firstHalf.first { it.playerId == "b" }.availability)
    }

    @Test
    fun aPlayerTheOptionsOfferIsOneTheRuleAccepts() {
        val events = subAB() + goal("g", "a", 5)
        eventPlayerOptions(finished, callUps, events, 12, 1).forEach { option ->
            val result = edit(events, "g", 12, scorer = option.playerId)
            assertEquals(option.choosable, result is SubstitutionMoveCheck.Allowed, option.playerId)
        }
    }
}
