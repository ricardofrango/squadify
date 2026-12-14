package com.sportssoftw.squadcall.domain.repository

import com.sportssoftw.squadcall.model.CreateOpponentRequest
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.OpponentDetails
import com.sportssoftw.squadcall.model.OpponentList
import com.sportssoftw.squadcall.model.UpdateOpponentRequest

interface OpponentRepository {
    // ageGroupId: pass the age group this call is happening in (e.g. picking an opponent from the
    // create-match screen) so a coach of that specific age group -- not just a club admin/coordinator
    // -- is authorized server-side. Null for contexts with no age-group scope. A GET has no body, so
    // this travels as a query param; createOpponent's equivalent lives on CreateOpponentRequest itself.
    suspend fun getOpponents(clubId: String, ageGroupId: String? = null): List<Opponent>
    suspend fun storedOpponents(clubId: String): List<Opponent>? = null
    // The Opponents screen: the list and whether the caller can create one. With [limit], a page of it
    // from [offset], searched on the server on [query]; without, the whole list.
    suspend fun getOpponentList(clubId: String, ageGroupId: String? = null, query: String = "", offset: Int = 0, limit: Int? = null): OpponentList
    suspend fun getOpponentDetails(opponentId: String): OpponentDetails
    suspend fun createOpponent(clubId: String, request: CreateOpponentRequest): Opponent
    suspend fun updateOpponent(opponentId: String, request: UpdateOpponentRequest)
    /** Deletes the opponent for good, with every game against it. */
    suspend fun deleteOpponent(opponentId: String)
    /** Uploads [bytes] (PNG or JPEG) as the opponent's logo; returns the new logo path. */
    suspend fun uploadOpponentLogo(opponentId: String, ageGroupId: String?, bytes: ByteArray): String
    suspend fun deleteOpponentLogo(opponentId: String, ageGroupId: String?)
}
