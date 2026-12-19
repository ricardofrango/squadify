package com.sportssoftw.squadcall.domain.repository

import com.sportssoftw.squadcall.model.LinkOpponentPlayerRequest
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.OpponentPlayerDetails
import com.sportssoftw.squadcall.model.OpponentPlayerInput
import com.sportssoftw.squadcall.model.OpponentPlayerPage
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary

/** An opponent's scouted players (the report's "Jogadores a observar"). See the server's GameRoutes. */
interface OpponentPlayerRepository {
    /** The opponent's saved players, for the add sheet; [matchId] marks the ones already in that game. */
    suspend fun suggestions(opponentId: String, matchId: String?, query: String?): List<OpponentPlayerSummary>

    /** The choices the referenced players list's filters offer: only what the club's saved players have. */
    suspend fun filterOptions(clubId: String): OpponentPlayerFilterOptions

    /**
     * The club's saved players, a page at a time, for the Referenced players list: filtered by opponent,
     * position, birth year and a search on name or number. The server checks the caller may see ratings.
     */
    suspend fun page(
        clubId: String,
        opponentId: String?,
        position: OpponentPlayerPosition?,
        birthYear: Int?,
        ratingAbove: Int?,
        query: String?,
        offset: Int,
        limit: Int
    ): OpponentPlayerPage

    /** Links a saved player, or a new one (created under the game's opponent), to the game. */
    suspend fun linkToMatch(matchId: String, request: LinkOpponentPlayerRequest): OpponentPlayerSummary

    /** Takes the player off this game only; the player stays on the opponent's list. */
    suspend fun unlinkFromMatch(matchId: String, playerId: String)

    /** One player's details: the summary, the games it was seen in, and what the caller may do. */
    suspend fun details(playerId: String): OpponentPlayerDetails

    /** Edits the player everywhere it appears. */
    suspend fun update(playerId: String, input: OpponentPlayerInput): OpponentPlayer

    /** Deletes the player for good, from every game and the opponent's list. The server checks the delete right. */
    suspend fun delete(playerId: String)
}
