package com.sportssoftw.squadcall.domain.repository

import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.OpponentPlayerPosition

/** An opponent's scouted players (the scouting list) and which games each was seen in. */
interface OpponentPlayerRepository {
    suspend fun getById(id: String): OpponentPlayer?

    /** Every player of the opponent, by shirt number then name. */
    suspend fun getByOpponent(opponentId: String): List<OpponentPlayer>

    /** The players linked to one game. */
    suspend fun getByMatch(matchId: String): List<OpponentPlayer>

    /** For each of these players, the ids of the games they were linked to (no entry when none). */
    suspend fun matchIdsByPlayers(playerIds: Collection<String>): Map<String, List<String>>

    /**
     * One page of the club's players across all its opponents, filtered by the given fields (null means
     * no filter). [search] is already folded (`SearchText.key`) and matches the name or the shirt number.
     */
    suspend fun getPageForClub(
        clubId: String, opponentId: String?, position: OpponentPlayerPosition?, birthYear: Int?, ratingAbove: Int?,
        search: String?, limit: Int, offset: Int
    ): List<OpponentPlayer>

    /** The filter choices of the club's players: the opponents that have players, their positions and birth years. */
    suspend fun filterOptionsForClub(clubId: String): OpponentPlayerFilterOptions

    suspend fun countForClub(
        clubId: String, opponentId: String?, position: OpponentPlayerPosition?, birthYear: Int?, ratingAbove: Int?,
        search: String?
    ): Int

    suspend fun create(player: OpponentPlayer, createdByUserId: String): OpponentPlayer

    /** Sets the editable fields of [player]. Returns false when there's no such player. */
    suspend fun update(player: OpponentPlayer): Boolean

    /** Deletes the player and every game link to them. */
    suspend fun delete(id: String): Boolean

    /** Links the player to a game. Linking it again changes nothing. */
    suspend fun link(matchId: String, playerId: String)

    /** Removes the game link only; the player stays on the list. */
    suspend fun unlink(matchId: String, playerId: String): Boolean
}
