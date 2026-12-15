package com.sportssoftw.squadcall.presentation.ui.components

import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.SubstitutionClash
import com.sportssoftw.squadcall.model.SubstitutionClashKind
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.sub_clash_assist
import squadcall.app.shared.generated.resources.sub_clash_event
import squadcall.app.shared.generated.resources.sub_clash_goal
import squadcall.app.shared.generated.resources.sub_clash_half_not_played
import squadcall.app.shared.generated.resources.sub_clash_in_already_on
import squadcall.app.shared.generated.resources.sub_clash_in_sent_off
import squadcall.app.shared.generated.resources.sub_clash_not_a_sub
import squadcall.app.shared.generated.resources.sub_clash_out_not_on
import squadcall.app.shared.generated.resources.sub_clash_outside_half
import kotlin.test.Test
import kotlin.test.assertEquals

// The reason a substitution move is refused: each clash the shared rule gives maps to its copy, and the
// player's name and the minute ("9'") fill it in.
class SubstitutionClashTextTest {

    private val names = mapOf("p7" to "Rui Costa")

    private fun copyOf(kind: SubstitutionClashKind, eventType: EventType? = null) =
        substitutionClashCopy(SubstitutionClash(kind, "p7", "e1", eventType, minute = 9, period = 1)) { names[it] ?: "-" }

    @Test
    fun everyKindHasItsCopy() {
        assertEquals(Res.string.sub_clash_not_a_sub, copyOf(SubstitutionClashKind.NOT_A_SUBSTITUTION).resource)
        assertEquals(Res.string.sub_clash_half_not_played, copyOf(SubstitutionClashKind.HALF_NOT_PLAYED).resource)
        assertEquals(Res.string.sub_clash_outside_half, copyOf(SubstitutionClashKind.MINUTE_OUTSIDE_HALF).resource)
        assertEquals(Res.string.sub_clash_out_not_on, copyOf(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH).resource)
        assertEquals(Res.string.sub_clash_in_already_on, copyOf(SubstitutionClashKind.IN_PLAYER_ALREADY_ON_PITCH).resource)
        assertEquals(Res.string.sub_clash_in_sent_off, copyOf(SubstitutionClashKind.IN_PLAYER_SENT_OFF).resource)
    }

    @Test
    fun aPlayersEventPicksItsCopyByType() {
        assertEquals(Res.string.sub_clash_goal, copyOf(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, EventType.GOAL).resource)
        assertEquals(Res.string.sub_clash_goal, copyOf(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, EventType.OWN_GOAL).resource)
        assertEquals(Res.string.sub_clash_assist, copyOf(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, EventType.ASSIST).resource)
        listOf(EventType.SHOT, EventType.SHOT_ON_GOAL, EventType.FOUL).forEach {
            assertEquals(Res.string.sub_clash_event, copyOf(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, it).resource)
        }
    }

    @Test
    fun theCopyNamesThePlayerAndTheMinute() {
        assertEquals(listOf("Rui Costa", "9'"), copyOf(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH).args)
        assertEquals(listOf("Rui Costa", "9'"), copyOf(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, EventType.GOAL).args)
        assertEquals(emptyList(), copyOf(SubstitutionClashKind.MINUTE_OUTSIDE_HALF).args)
    }
}
