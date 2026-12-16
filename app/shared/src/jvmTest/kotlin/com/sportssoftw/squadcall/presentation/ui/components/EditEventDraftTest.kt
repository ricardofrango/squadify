package com.sportssoftw.squadcall.presentation.ui.components

import com.sportssoftw.squadcall.model.CallUpStatus
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.EventPlayerOption
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchCallUp
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.PlayerAvailability
import com.sportssoftw.squadcall.model.SubstitutionClash
import com.sportssoftw.squadcall.model.SubstitutionClashKind
import com.sportssoftw.squadcall.model.SubstitutionMoveCheck
import com.sportssoftw.squadcall.model.checkEventEdit
import com.sportssoftw.squadcall.model.eventPlayerOptions
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.edit_clash_assist_without_scorer
import squadcall.app.shared.generated.resources.edit_clash_comes_on
import squadcall.app.shared.generated.resources.edit_clash_did_not_play
import squadcall.app.shared.generated.resources.edit_clash_later_assist
import squadcall.app.shared.generated.resources.edit_clash_later_foul
import squadcall.app.shared.generated.resources.edit_clash_later_goal
import squadcall.app.shared.generated.resources.edit_clash_later_own_goal
import squadcall.app.shared.generated.resources.edit_clash_red_before_coming_on
import squadcall.app.shared.generated.resources.edit_clash_red_before_sub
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
import squadcall.app.shared.generated.resources.sub_clash_half_not_played
import squadcall.app.shared.generated.resources.sub_clash_in_sent_off
import squadcall.app.shared.generated.resources.sub_clash_out_not_on
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

// The pure part of the Edit goal / Edit card sheet (TECHNICAL_DECISIONS §101): which records can be edited, the
// draft and the request it makes, the summary under the title, and the words of every refusal.
class EditEventDraftTest {

    private val t0 = Instant.fromEpochMilliseconds(0)
    private fun event(id: String, type: EventType, minute: Int, player: String? = null, opponent: Boolean = false, period: Int? = 1, keeper: String? = null, at: Instant = t0) =
        MatchEvent(id, "m", type, minute, playerId = player, isOpponent = opponent, createdAt = at, period = period, goalkeeperPlayerId = keeper)

    private val names = mapOf("p1" to "Ana Costa", "p2" to "Rui Dias", "p3" to "Tiago Sousa")
    private fun nameOf(id: String) = names[id] ?: "-"

    // ---- What can be edited ----

    @Test
    fun onlyGoalsOwnGoalsAndCardsAreEditable() {
        assertEquals(EditEventKind.OUR_GOAL, editEventKind(event("e", EventType.GOAL, 5, "p1")))
        assertEquals(EditEventKind.OPPONENT_GOAL, editEventKind(event("e", EventType.GOAL, 5, opponent = true)))
        assertEquals(EditEventKind.OWN_GOAL, editEventKind(event("e", EventType.OWN_GOAL, 5, "p1")))
        assertEquals(EditEventKind.OWN_GOAL, editEventKind(event("e", EventType.OWN_GOAL, 5, opponent = true)))
        assertEquals(EditEventKind.CARD, editEventKind(event("e", EventType.YELLOW_CARD, 5, "p1")))
        assertEquals(EditEventKind.CARD, editEventKind(event("e", EventType.RED_CARD, 5, "p1")))
        listOf(EventType.SHOT, EventType.SHOT_ON_GOAL, EventType.FOUL, EventType.CORNER, EventType.ASSIST, EventType.SUBSTITUTION_IN, EventType.SUBSTITUTION_OUT).forEach {
            assertNull(editEventKind(event("e", it, 5, "p1")), it.name)
        }
    }

    @Test
    fun theHalfIsTheStoredOneElseToldFromWhenItWasLogged() {
        val match = Match("m", "c", "t", "o", dateTime = t0, status = MatchStatus.FINISHED, secondHalfStartedAt = Instant.fromEpochMilliseconds(1_000))
        assertEquals(2, eventHalf(event("e", EventType.GOAL, 5, period = 2), match, 2))
        assertEquals(1, eventHalf(event("e", EventType.GOAL, 40, period = null, at = Instant.fromEpochMilliseconds(500)), match, 2))
        assertEquals(2, eventHalf(event("e", EventType.GOAL, 5, period = null, at = Instant.fromEpochMilliseconds(2_000)), match, 2))
        // A game with one half only has the first.
        assertEquals(1, eventHalf(event("e", EventType.GOAL, 5, period = 2), match, 1))
    }

    // ---- The draft and its request ----

    @Test
    fun anOurGoalsDraftHasItsScorerAndAssistAndSendsBoth() {
        val goal = event("g", EventType.GOAL, 30, "p1", period = 2)
        val assist = event("a", EventType.ASSIST, 30, "p2", period = 2)
        val draft = editEventDraft(goal, assist, half = 2)

        assertEquals(EditEventDraft(minute = 30, period = 2, scorerId = "p1", assistId = "p2", type = EventType.GOAL), draft)
        assertEquals(EditMatchEventRequest(30, 2, playerId = "p1", assistPlayerId = "p2"), draft.toRequest(EditEventKind.OUR_GOAL))
        // Without a scorer there's no assist to send.
        assertEquals(EditMatchEventRequest(30, 2, playerId = null, assistPlayerId = null), draft.withScorer(null).toRequest(EditEventKind.OUR_GOAL))
    }

    @Test
    fun anOpponentGoalSendsOurGoalkeeperAndAnOwnGoalOnlyTheMinute() {
        val goal = editEventDraft(event("g", EventType.GOAL, 41, opponent = true, period = 2, keeper = "p3"), null, half = 2)
        assertEquals(EditMatchEventRequest(41, 2, goalkeeperPlayerId = "p3"), goal.toRequest(EditEventKind.OPPONENT_GOAL))
        assertEquals(EditMatchEventRequest(41, 2, goalkeeperPlayerId = null), goal.copy(goalkeeperId = null).toRequest(EditEventKind.OPPONENT_GOAL))

        val own = editEventDraft(event("o", EventType.OWN_GOAL, 37, "p1", period = 2), null, half = 2)
        assertEquals(EditMatchEventRequest(37, 2), own.toRequest(EditEventKind.OWN_GOAL))
    }

    @Test
    fun aCardSendsItsPlayerAndColourAnOpponentsOnlyTheColour() {
        val draft = editEventDraft(event("y", EventType.YELLOW_CARD, 20, "p2", period = 1), null, half = 1)
        assertEquals(EditMatchEventRequest(20, 1, playerId = "p2", type = EventType.YELLOW_CARD), draft.toRequest(EditEventKind.CARD))
        assertEquals(
            EditMatchEventRequest(20, 1, playerId = "p2", type = EventType.RED_CARD),
            draft.copy(type = EventType.RED_CARD).toRequest(EditEventKind.CARD)
        )
        assertEquals(EditMatchEventRequest(20, 1, playerId = null, type = EventType.YELLOW_CARD), draft.toRequest(EditEventKind.CARD, opponentCard = true))
    }

    @Test
    fun aDraftIsUnchangedUntilSomethingIsPicked() {
        val goal = event("g", EventType.GOAL, 30, "p1", period = 2)
        val initial = editEventDraft(goal, null, half = 2)
        assertEquals(initial, editEventDraft(goal, null, half = 2))
        assertEquals(false, initial == initial.copy(minute = 31))
        assertEquals(false, initial == initial.withScorer("p2"))
    }

    @Test
    fun pickingAHalfKeepsTheMinuteInsideIt() {
        val draft = EditEventDraft(minute = 40, period = 2, type = EventType.GOAL)
        assertEquals(EditEventDraft(minute = 27, period = 1, type = EventType.GOAL), draft.inHalf(1, 0..27))
        assertEquals(EditEventDraft(minute = 40, period = 2, type = EventType.GOAL), draft.inHalf(2, 25..52))
        assertEquals(25, draft.copy(minute = 3).inHalf(2, 25..52).minute)
    }

    @Test
    fun removingTheScorerRemovesTheAssistToo() {
        val draft = EditEventDraft(minute = 5, period = 1, scorerId = "p1", assistId = "p2", type = EventType.GOAL)
        assertEquals(null, draft.withScorer(null).assistId)
        assertEquals("p2", draft.withScorer("p3").assistId)
    }

    @Test
    fun pickingTheAssistGiverAsScorerClearsTheAssist() {
        val draft = EditEventDraft(minute = 5, period = 1, scorerId = "p1", assistId = "p2", type = EventType.GOAL)
        val picked = draft.withScorer("p2")
        assertEquals("p2", picked.scorerId)
        assertNull(picked.assistId)
    }

    @Test
    fun aDraftSurvivesARotationAsASavedValue() {
        val draft = EditEventDraft(minute = 5, period = 2, scorerId = "p1", assistId = null, goalkeeperId = "p3", playerId = "p2", type = EventType.RED_CARD)
        val saved = with(EditEventDraftSaver) { object : androidx.compose.runtime.saveable.SaverScope { override fun canBeSaved(value: Any) = true }.save(draft) }!!
        assertEquals(draft, EditEventDraftSaver.restore(saved))
        val none = with(EditEventDraftSaver) { object : androidx.compose.runtime.saveable.SaverScope { override fun canBeSaved(value: Any) = true }.save(null) }!!
        assertNull(EditEventDraftSaver.restore(none))
    }

    // ---- The summary under the title ----

    @Test
    fun theSummaryFollowsTheDraftInTheWordsOfTheEventsRows() {
        fun summary(kind: EditEventKind, draft: EditEventDraft, opponentEvent: Boolean = false) = editSummary(kind, draft, "Fontelas", opponentEvent, { id -> names[id] })
        val goal = EditEventDraft(30, 2, scorerId = "p1", assistId = "p2", type = EventType.GOAL)

        assertEquals(EditSummary("G", EditMarkTone.GREEN, Res.string.label_event_goal_with_assist, listOf("Ana Costa", "Rui Dias")), summary(EditEventKind.OUR_GOAL, goal))
        assertEquals(EditSummary("G", EditMarkTone.GREEN, Res.string.label_event_goal, listOf("Ana Costa")), summary(EditEventKind.OUR_GOAL, goal.copy(assistId = null)))
        assertEquals(EditSummary("G", EditMarkTone.GREEN, Res.string.label_event_goal_unattributed, emptyList()), summary(EditEventKind.OUR_GOAL, goal.withScorer(null)))

        assertEquals(EditSummary("G", EditMarkTone.MUTED, Res.string.label_event_goal_goalkeeper, listOf("Fontelas", "Tiago Sousa")), summary(EditEventKind.OPPONENT_GOAL, goal.copy(goalkeeperId = "p3"), opponentEvent = true))
        assertEquals(EditSummary("G", EditMarkTone.MUTED, Res.string.label_event_goal, listOf("Fontelas")), summary(EditEventKind.OPPONENT_GOAL, goal.copy(goalkeeperId = null), opponentEvent = true))

        // Their own goal is ours (green, under their name); ours is theirs (muted, under our player's).
        assertEquals(EditSummary("OG", EditMarkTone.GREEN, Res.string.label_event_own_goal, listOf("Fontelas")), summary(EditEventKind.OWN_GOAL, goal, opponentEvent = true))
        assertEquals(EditSummary("OG", EditMarkTone.MUTED, Res.string.label_event_own_goal, listOf("Rui Dias")), summary(EditEventKind.OWN_GOAL, goal.copy(playerId = "p2")))

        val card = EditEventDraft(20, 1, playerId = "p2", type = EventType.YELLOW_CARD)
        assertEquals(EditSummary("Y", EditMarkTone.YELLOW, Res.string.label_event_yellow_card, listOf("Rui Dias")), summary(EditEventKind.CARD, card))
        // The colour picked changes the mark and the words.
        assertEquals(EditSummary("R", EditMarkTone.RED, Res.string.label_event_red_card, listOf("Rui Dias")), summary(EditEventKind.CARD, card.copy(type = EventType.RED_CARD)))
    }

    // ---- The words of a refusal ----

    private fun clash(kind: SubstitutionClashKind, player: String? = "p2", type: EventType? = null, minute: Int? = 12) = SubstitutionClash(kind, player, "e", type, minute, 1)
    private fun copy(clash: SubstitutionClash, edited: MatchEvent? = event("g", EventType.GOAL, 12, "p1"), options: List<EventPlayerOption> = emptyList()) =
        editClashCopy(clash, edited, options, ::nameOf)

    @Test
    fun theStructuralRefusalsHaveTheirOwnCopy() {
        assertEquals(Res.string.edit_clash_not_editable, copy(clash(SubstitutionClashKind.EVENT_NOT_EDITABLE)).resource)
        assertEquals(Res.string.edit_clash_scorer_is_assist, copy(clash(SubstitutionClashKind.ASSIST_IS_SCORER)).resource)
        assertEquals(Res.string.edit_clash_assist_without_scorer, copy(clash(SubstitutionClashKind.ASSIST_WITHOUT_SCORER)).resource)
        val notCalledUp = copy(clash(SubstitutionClashKind.PLAYER_NOT_CALLED_UP, "p3"))
        assertEquals(Res.string.edit_clash_not_called_up, notCalledUp.resource)
        assertEquals(listOf("Tiago Sousa"), notCalledUp.args)
        // Not a placeholder any more: a substitution's own refusals are still its own.
        assertEquals(Res.string.sub_clash_half_not_played, copy(clash(SubstitutionClashKind.HALF_NOT_PLAYED)).resource)
        assertEquals(Res.string.edit_clash_not_editable, substitutionClashCopy(clash(SubstitutionClashKind.EVENT_NOT_EDITABLE)) { "-" }.resource)
        assertEquals(Res.string.edit_clash_scorer_is_assist, substitutionClashCopy(clash(SubstitutionClashKind.ASSIST_IS_SCORER)) { "-" }.resource)
    }

    @Test
    fun aScorerOffThePitchIsToldWhenTheyComeOnWentOffWereSentOffOrDidNotPlay() {
        val refused = clash(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, "p2", EventType.GOAL, minute = 12)
        fun reason(option: EventPlayerOption?) = copy(refused, options = listOfNotNull(option))

        assertEquals(Res.string.edit_clash_comes_on to listOf("Rui Dias", "34'"), reason(EventPlayerOption("p2", PlayerAvailability.COMES_ON, 34)).let { it.resource to it.args })
        assertEquals(Res.string.edit_clash_went_off to listOf("Rui Dias", "28'"), reason(EventPlayerOption("p2", PlayerAvailability.WENT_OFF, 28)).let { it.resource to it.args })
        assertEquals(Res.string.sub_clash_in_sent_off to listOf("Rui Dias", "40'"), reason(EventPlayerOption("p2", PlayerAvailability.SENT_OFF, 40)).let { it.resource to it.args })
        assertEquals(Res.string.edit_clash_did_not_play to listOf("Rui Dias"), reason(EventPlayerOption("p2", PlayerAvailability.DID_NOT_PLAY)).let { it.resource to it.args })
        assertEquals(Res.string.edit_clash_scorer_is_assist to emptyList(), reason(EventPlayerOption("p2", PlayerAvailability.IS_SCORER)).let { it.resource to it.args })
        // Nothing known about them: "isn't on the pitch at 12'".
        assertEquals(Res.string.sub_clash_out_not_on to listOf("Rui Dias", "12'"), reason(null).let { it.resource to it.args })
        // Another player's option isn't theirs.
        assertEquals(Res.string.sub_clash_out_not_on, reason(EventPlayerOption("p1", PlayerAvailability.COMES_ON, 34)).resource)
    }

    @Test
    fun aRedCardRefusedForLaterEventsSaysWhatThePlayerDidThen() {
        val red = event("r", EventType.RED_CARD, 36, "p2")
        fun reason(type: EventType) = copy(clash(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, "p2", type, minute = 44), edited = red)

        assertEquals(Res.string.edit_clash_later_shot to listOf("Rui Dias", "44'"), reason(EventType.SHOT).let { it.resource to it.args })
        assertEquals(Res.string.edit_clash_later_shot, reason(EventType.SHOT_ON_GOAL).resource)
        assertEquals(Res.string.edit_clash_later_foul, reason(EventType.FOUL).resource)
        assertEquals(Res.string.edit_clash_later_goal, reason(EventType.GOAL).resource)
        assertEquals(Res.string.edit_clash_later_assist, reason(EventType.ASSIST).resource)
        assertEquals(Res.string.sub_clash_event, reason(EventType.CORNER).resource)
        // A yellow turned red is the same card rule.
        assertEquals(Res.string.edit_clash_later_foul, copy(clash(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, "p2", EventType.FOUL), edited = event("y", EventType.YELLOW_CARD, 20, "p2")).resource)
    }

    @Test
    fun aRedCardThatTakesAPlayerOffBeforeASubstitutionOrTheirOwnGoalSaysThatRedCardIsWhy() {
        val red = event("r", EventType.RED_CARD, 5, "p1")
        val out = copy(clash(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "p1", EventType.SUBSTITUTION_OUT, minute = 10), edited = red)
        assertEquals(Res.string.edit_clash_red_before_sub to listOf("Ana Costa", "10'"), out.resource to out.args)
        val yellowToRed = copy(clash(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "p1", EventType.SUBSTITUTION_OUT, minute = 10), edited = event("y", EventType.YELLOW_CARD, 5, "p1"))
        assertEquals(Res.string.edit_clash_red_before_sub, yellowToRed.resource)
        val comesOn = copy(clash(SubstitutionClashKind.IN_PLAYER_SENT_OFF, "p3", EventType.RED_CARD, minute = 3), edited = event("r", EventType.RED_CARD, 3, "p3"))
        assertEquals(Res.string.edit_clash_red_before_coming_on to listOf("Tiago Sousa", "3'"), comesOn.resource to comesOn.args)
        val own = copy(clash(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, "p1", EventType.OWN_GOAL, minute = 30), edited = red)
        assertEquals(Res.string.edit_clash_later_own_goal to listOf("Ana Costa", "30'"), own.resource to own.args)
        // Not an edit of a card: a goal's refusals about substitutions keep their own words.
        assertEquals(Res.string.sub_clash_out_not_on, copy(clash(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "p1", minute = 10)).resource)
    }

    // ---- The shared rule and the words together ----

    @Test
    fun theRulesRefusalOfAScorerWhoComesOnLaterIsWordedFromTheSameReplay() {
        // p1 and p2 start; p3 comes on for p1 at 10'. p2 scored at 12'. A goal at 5' can't be p3's: he only comes on at 10'.
        val match = Match("m", "c", "t", "o", dateTime = t0, status = MatchStatus.FINISHED, halves = 1, halfLengthMinutes = 30, fullTimeMinute = 30)
        val callUps = listOf(
            MatchCallUp("c1", "m", "p1", CallUpStatus.CALLED_UP, isStarting = true),
            MatchCallUp("c2", "m", "p2", CallUpStatus.CALLED_UP, isStarting = true),
            MatchCallUp("c3", "m", "p3", CallUpStatus.CALLED_UP)
        )
        val goal = event("g", EventType.GOAL, 12, "p2", at = Instant.fromEpochMilliseconds(12))
        val events = listOf(
            event("so", EventType.SUBSTITUTION_OUT, 10, "p1", at = Instant.fromEpochMilliseconds(10)),
            event("si", EventType.SUBSTITUTION_IN, 10, "p3", at = Instant.fromEpochMilliseconds(10)),
            goal
        )
        val request = EditMatchEventRequest(minute = 5, period = 1, playerId = "p3")

        val refused = checkEventEdit(match, callUps, events, "g", request) as SubstitutionMoveCheck.Refused
        val words = editClashCopy(refused.clash, goal, eventPlayerOptions(match, callUps, events, 5, 1), ::nameOf)

        assertEquals(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, refused.clash.kind)
        assertEquals(Res.string.edit_clash_comes_on, words.resource)
        assertEquals(listOf("Tiago Sousa", "10'"), words.args)

        // The same goal at 15' and p3 is fine; p1, who went off at 10', is told so.
        assertEquals(SubstitutionMoveCheck.Allowed, checkEventEdit(match, callUps, events, "g", request.copy(minute = 15)))
        val off = checkEventEdit(match, callUps, events, "g", request.copy(minute = 15, playerId = "p1")) as SubstitutionMoveCheck.Refused
        val offWords = editClashCopy(off.clash, goal, eventPlayerOptions(match, callUps, events, 15, 1), ::nameOf)
        assertEquals(Res.string.edit_clash_went_off, offWords.resource)
        assertEquals(listOf("Ana Costa", "10'"), offWords.args)
    }
}
