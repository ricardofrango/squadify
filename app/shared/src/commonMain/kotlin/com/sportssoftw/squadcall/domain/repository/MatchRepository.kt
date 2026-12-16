package com.sportssoftw.squadcall.domain.repository

import com.sportssoftw.squadcall.domain.service.SocketEvent
import com.sportssoftw.squadcall.model.ClubMatchesUpdate
import com.sportssoftw.squadcall.model.CreateMatchEventRequest
import com.sportssoftw.squadcall.model.CreateMatchRequest
import com.sportssoftw.squadcall.model.LiveMatchUpdate
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchEventAdded
import com.sportssoftw.squadcall.model.MatchEventsState
import com.sportssoftw.squadcall.model.MatchReport
import com.sportssoftw.squadcall.model.MatchReportDetails
import com.sportssoftw.squadcall.model.SaveMatchReportRequest
import com.sportssoftw.squadcall.model.SaveMatchRecordRequest
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.MoveSubstitutionRequest
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.StartMatchRequest
import com.sportssoftw.squadcall.model.SetMatchLineupRequest
import com.sportssoftw.squadcall.model.MatchLineup
import com.sportssoftw.squadcall.model.UpdateMatchRequest
import com.sportssoftw.squadcall.model.MatchListStatus
import com.sportssoftw.squadcall.model.MatchesPage
import com.sportssoftw.squadcall.model.Paging
import kotlinx.coroutines.flow.Flow

interface MatchRepository {
    suspend fun createMatch(request: CreateMatchRequest): Match
    // One page of the club Matches tab's [status] list, narrowed on the server.
    suspend fun getMatchesPage(
        clubId: String,
        status: MatchListStatus,
        seasonId: String?,
        ageGroupId: String?,
        teamId: String?,
        offset: Int,
        limit: Int = Paging.PAGE_SIZE
    ): MatchesPage
    suspend fun getMatchDetails(matchId: String): MatchDetails

    /**
     * The match as the details screen shows it, kept for the game period (TECHNICAL_DECISIONS §83). Only that screen
     * reads it: the live console, the record and the report read [getMatchDetails], which is never kept.
     */
    suspend fun getMatchDetailsKept(matchId: String): MatchDetails = getMatchDetails(matchId)
    suspend fun updateMatch(matchId: String, request: UpdateMatchRequest)
    suspend fun deleteMatch(matchId: String)
    suspend fun updateMatchStatus(matchId: String, status: MatchStatus)
    suspend fun startMatch(matchId: String, request: StartMatchRequest)
    suspend fun setLineup(matchId: String, request: SetMatchLineupRequest): MatchLineup
    suspend fun pauseMatch(matchId: String)
    // Takes the game over from whoever manages it (Match.liveManagerUserId).
    suspend fun takeOverLiveMatch(matchId: String)
    suspend fun resumeMatch(matchId: String)
    suspend fun setMatchMinute(matchId: String, minute: Int)
    suspend fun manageCallUps(matchId: String, playerIds: List<String>)
    // The post-match report for a FINISHED match: text, each called-up player's stats and rating.
    suspend fun getMatchReport(matchId: String): MatchReportDetails
    suspend fun saveMatchReport(matchId: String, request: SaveMatchReportRequest): MatchReport
    // After the game: its goals and cards corrected, or a game not followed live entered.
    suspend fun saveMatchRecord(matchId: String, request: SaveMatchRecordRequest): Match

    suspend fun getMatchEvents(matchId: String): List<MatchEvent>
    suspend fun getMatchScore(matchId: String): MatchScore
    suspend fun addMatchEvent(matchId: String, request: CreateMatchEventRequest): MatchEvent
    // The same, and the match's events and score after it in the answer (`?include=state`), so they aren't read again.
    suspend fun addMatchEventWithState(matchId: String, request: CreateMatchEventRequest): MatchEventAdded
    // Deleting a goal takes its assist with it; the answer has the events and score after it.
    suspend fun deleteMatchEvent(matchId: String, eventId: String): MatchEventsState
    // Moves a substitution's minute and half (both its events); a refused move is an ApiException with its substitutionClash.
    suspend fun moveSubstitution(matchId: String, request: MoveSubstitutionRequest): MatchEventsState

    // Edits a logged goal or card in place (minute, half, who, colour); a refused edit is an ApiException with its substitutionClash.
    suspend fun editEvent(matchId: String, eventId: String, request: EditMatchEventRequest): MatchEventsState
    // Cold: opens a WebSocket to `/matches/{matchId}/live` when collected and closes it when the
    // collector cancels: [SocketEvent.Open] once it's open, then its updates; it ends (or throws) when
    // the socket drops. Reopening is ObserveLiveMatchUseCase's (keepConnected).
    fun observeLiveMatch(matchId: String): Flow<SocketEvent<LiveMatchUpdate>>
    // Cold: opens a WebSocket to `/clubs/{clubId}/matches/live` when collected and closes it when the
    // collector cancels -- mirrors observeLiveMatch but for the whole club's fixture list rather than
    // one match's own event log. See ClubDetailsViewModel for the connect-on-tab-enter/disconnect-on-
    // tab-leave lifecycle this is used with. Reopened on a drop by ObserveClubMatchesUseCase.
    fun observeClubMatches(clubId: String): Flow<SocketEvent<ClubMatchesUpdate>>
}
