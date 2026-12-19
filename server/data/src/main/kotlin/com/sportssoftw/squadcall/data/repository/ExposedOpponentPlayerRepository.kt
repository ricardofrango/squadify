package com.sportssoftw.squadcall.data.repository

import com.sportssoftw.squadcall.data.database.MatchOpponentPlayers
import com.sportssoftw.squadcall.data.database.Opponents
import com.sportssoftw.squadcall.data.database.OpponentPlayers
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.exception.DatabaseException
import com.sportssoftw.squadcall.model.OpponentChoice
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.util.toUuid
import java.math.BigDecimal
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock

class ExposedOpponentPlayerRepository : OpponentPlayerRepository {

    override suspend fun getById(id: String): OpponentPlayer? =
        OpponentPlayers.selectAll().where { OpponentPlayers.id eq id.toUuid() }
            .map(::toPlayer)
            .singleOrNull()

    override suspend fun getByOpponent(opponentId: String): List<OpponentPlayer> =
        OpponentPlayers.selectAll()
            .where { OpponentPlayers.opponentId eq opponentId.toUuid() }
            .orderBy(OpponentPlayers.shirtNumber to SortOrder.ASC, OpponentPlayers.id to SortOrder.ASC)
            .map(::toPlayer)

    override suspend fun getByMatch(matchId: String): List<OpponentPlayer> =
        (MatchOpponentPlayers innerJoin OpponentPlayers).selectAll()
            .where { MatchOpponentPlayers.matchId eq matchId.toUuid() }
            .orderBy(OpponentPlayers.shirtNumber to SortOrder.ASC, OpponentPlayers.id to SortOrder.ASC)
            .map(::toPlayer)

    override suspend fun matchIdsByPlayers(playerIds: Collection<String>): Map<String, List<String>> {
        if (playerIds.isEmpty()) return emptyMap()
        return MatchOpponentPlayers.selectAll()
            .where { MatchOpponentPlayers.opponentPlayerId inList playerIds.map { it.toUuid() } }
            .groupBy(
                keySelector = { it[MatchOpponentPlayers.opponentPlayerId].toString() },
                valueTransform = { it[MatchOpponentPlayers.matchId].toString() }
            )
    }

    override suspend fun getPageForClub(
        clubId: String, opponentId: String?, position: OpponentPlayerPosition?, birthYear: Int?, ratingAbove: Int?,
        search: String?, limit: Int, offset: Int
    ): List<OpponentPlayer> =
        (OpponentPlayers innerJoin Opponents).selectAll()
            .where { clubFilter(clubId, opponentId, position, birthYear, ratingAbove, search) }
            .orderBy(OpponentPlayers.shirtNumber to SortOrder.ASC, OpponentPlayers.id to SortOrder.ASC)
            .limit(limit)
            .offset(offset.toLong())
            .map(::toPlayer)

    override suspend fun filterOptionsForClub(clubId: String): OpponentPlayerFilterOptions {
        val rows = (OpponentPlayers innerJoin Opponents).selectAll()
            .where { Opponents.clubId eq clubId.toUuid() }
            .map { it }
        val opponents = rows
            .map { OpponentChoice(it[Opponents.id].toString(), it[Opponents.name]) }
            .distinct()
            .sortedBy { it.name }
        val positions = rows.mapNotNull { it[OpponentPlayers.position] }.distinct().sortedBy { it.ordinal }
        val birthYears = rows.mapNotNull { it[OpponentPlayers.birthYear] }.distinct().sortedDescending()
        // "Rating above N" for each whole N below the highest rating in the club.
        val highest = rows.mapNotNull { it[OpponentPlayers.rating] }.maxOrNull()
        val ratingAbove = if (highest == null) emptyList() else (0..9).filter { BigDecimal.valueOf(it.toLong()) < highest }
        return OpponentPlayerFilterOptions(opponents = opponents, positions = positions, birthYears = birthYears, ratingAbove = ratingAbove)
    }

    override suspend fun countForClub(
        clubId: String, opponentId: String?, position: OpponentPlayerPosition?, birthYear: Int?, ratingAbove: Int?,
        search: String?
    ): Int = (OpponentPlayers innerJoin Opponents).selectAll()
        .where { clubFilter(clubId, opponentId, position, birthYear, ratingAbove, search) }
        .count()
        .toInt()

    override suspend fun create(player: OpponentPlayer, createdByUserId: String): OpponentPlayer =
        OpponentPlayers.insert {
            it[id] = player.id.toUuid()
            it[opponentId] = player.opponentId.toUuid()
            it[shirtNumber] = player.shirtNumber
            it[name] = player.name
            it[birthYear] = player.birthYear
            it[position] = player.position
            it[notes] = player.notes
            it[rating] = player.rating?.let(BigDecimal::valueOf)
            it[createdBy] = createdByUserId.toUuid()
        }.resultedValues
            ?.singleOrNull()
            ?.let(::toPlayer)
            ?: throw DatabaseException("Failed to create opponent player")

    override suspend fun update(player: OpponentPlayer): Boolean =
        OpponentPlayers.update({ OpponentPlayers.id eq player.id.toUuid() }) {
            it[shirtNumber] = player.shirtNumber
            it[name] = player.name
            it[birthYear] = player.birthYear
            it[position] = player.position
            it[notes] = player.notes
            it[rating] = player.rating?.let(BigDecimal::valueOf)
            it[updatedAt] = Clock.System.now()
        } > 0

    override suspend fun delete(id: String): Boolean =
        OpponentPlayers.deleteWhere { OpponentPlayers.id eq id.toUuid() } > 0

    // Linking the same player twice changes nothing: the check keeps the composite key from failing.
    override suspend fun link(matchId: String, playerId: String) {
        val already = MatchOpponentPlayers.selectAll().where {
            (MatchOpponentPlayers.matchId eq matchId.toUuid()) and (MatchOpponentPlayers.opponentPlayerId eq playerId.toUuid())
        }.limit(1).empty().not()
        if (already) return
        MatchOpponentPlayers.insert {
            it[MatchOpponentPlayers.matchId] = matchId.toUuid()
            it[opponentPlayerId] = playerId.toUuid()
        }
    }

    override suspend fun unlink(matchId: String, playerId: String): Boolean =
        MatchOpponentPlayers.deleteWhere {
            (MatchOpponentPlayers.matchId eq matchId.toUuid()) and (MatchOpponentPlayers.opponentPlayerId eq playerId.toUuid())
        } > 0

    private fun clubFilter(
        clubId: String, opponentId: String?, position: OpponentPlayerPosition?, birthYear: Int?, ratingAbove: Int?,
        search: String?
    ): Op<Boolean> {
        var op: Op<Boolean> = Opponents.clubId eq clubId.toUuid()
        opponentId?.let { op = op and (OpponentPlayers.opponentId eq it.toUuid()) }
        position?.let { op = op and (OpponentPlayers.position eq it) }
        birthYear?.let { op = op and (OpponentPlayers.birthYear eq it) }
        ratingAbove?.let { op = op and (OpponentPlayers.rating greater BigDecimal.valueOf(it.toLong())) }
        search?.takeIf { it.isNotEmpty() }?.let { s ->
            val byName = searchKeyOf(OpponentPlayers.name).containsSearch(s)
            val number = s.toIntOrNull()
            op = op and if (number != null) (byName or (OpponentPlayers.shirtNumber eq number)) else byName
        }
        return op
    }

    private fun toPlayer(row: ResultRow): OpponentPlayer = OpponentPlayer(
        id = row[OpponentPlayers.id].toString(),
        opponentId = row[OpponentPlayers.opponentId].toString(),
        shirtNumber = row[OpponentPlayers.shirtNumber],
        name = row[OpponentPlayers.name],
        birthYear = row[OpponentPlayers.birthYear],
        position = row[OpponentPlayers.position],
        notes = row[OpponentPlayers.notes],
        rating = row[OpponentPlayers.rating]?.toDouble()
    )
}
