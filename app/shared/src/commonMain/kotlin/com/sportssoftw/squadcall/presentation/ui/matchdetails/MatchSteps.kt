package com.sportssoftw.squadcall.presentation.ui.matchdetails

import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.presentation.ui.livematch.storedSlots

/** What the game screen shows below the header before the whistle. */
enum class PreKickoffSection {
    /** Nothing: someone who can only view, with no call-up made. */
    NONE,
    /** "No call-up yet": the call-up is still to be made, and this person can make it. */
    NO_CALL_UP_YET,
    /** "The call-up isn't ready yet": for someone who can start the game but not call players up. */
    CALL_UP_NOT_MADE,
    /** The called-up players. */
    PLAYERS,
}

/** The one main button on the game screen. */
enum class PreKickoffButton { CALL_UP, SET_TEAM, VIEW_TEAM, ENTER_LIVE_MATCH, NONE }

data class PreKickoffView(val section: PreKickoffSection, val canEditCallUp: Boolean, val button: PreKickoffButton)

/**
 * What the game screen shows for a game in [status]. [canManageCallUps] is the right to call players up,
 * [canManageLiveMatch] the right to start the game; with neither, the person can only view.
 * The call-up is only editable before kickoff; later it is just shown.
 */
fun preKickoffView(
    status: MatchStatus,
    canManageCallUps: Boolean,
    canManageLiveMatch: Boolean,
    callUpClosed: Boolean,
    teamComplete: Boolean,
): PreKickoffView {
    val players = if (callUpClosed) PreKickoffSection.PLAYERS else PreKickoffSection.NONE
    return when (status) {
        MatchStatus.SCHEDULED -> when {
            !callUpClosed -> when {
                canManageCallUps -> PreKickoffView(PreKickoffSection.NO_CALL_UP_YET, false, PreKickoffButton.CALL_UP)
                canManageLiveMatch -> PreKickoffView(PreKickoffSection.CALL_UP_NOT_MADE, false, PreKickoffButton.NONE)
                else -> PreKickoffView(PreKickoffSection.NONE, false, PreKickoffButton.NONE)
            }
            else -> PreKickoffView(
                PreKickoffSection.PLAYERS,
                canEditCallUp = canManageCallUps,
                button = when {
                    !canManageLiveMatch -> PreKickoffButton.NONE
                    teamComplete -> PreKickoffButton.VIEW_TEAM
                    else -> PreKickoffButton.SET_TEAM
                },
            )
        }
        // A live game is rarely seen here: load sends it to the live match.
        MatchStatus.LIVE, MatchStatus.HALF_TIME ->
            PreKickoffView(players, false, if (canManageLiveMatch) PreKickoffButton.ENTER_LIVE_MATCH else PreKickoffButton.NONE)
        // FINISHED is drawn by FinishedMatchBody.
        MatchStatus.CANCELLED, MatchStatus.FINISHED -> PreKickoffView(players, false, PreKickoffButton.NONE)
    }
}

/** The fewest players a call-up needs: the match's team size (how many start). */
fun MatchDetails.minimumCallUp(): Int = match.teamSize

/**
 * The call-up is closed once it has at least as many players as the game's team size.
 *
 * Saving closes the call-up for now, and a closed call-up is shown to everyone who can open the game
 * (in the clubs app, players and parents too). When parents are notified of call-ups, a draft mode is
 * needed so they aren't told about one that is still being built (spec, "Later").
 */
fun MatchDetails.callUpClosed(): Boolean = callUps.size >= minimumCallUp()

/**
 * The starting team is saved when every slot of the team size holds a called-up player.
 * Slots past the team size (left over from a game that was changed to fewer a side) don't count.
 */
fun MatchDetails.startingTeamComplete(): Boolean = storedSlots().keys.containsAll((0 until match.teamSize).toList())

fun MatchDetails.preKickoffView(): PreKickoffView =
    preKickoffView(match.status, canManageCallUps, canManageLiveMatch, callUpClosed(), startingTeamComplete())
