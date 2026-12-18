package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.access.GameScope
import com.sportssoftw.squadcall.domain.access.allowed
import com.sportssoftw.squadcall.domain.access.scope
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.LinkOpponentPlayerRequest
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerDetails
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.OpponentPlayerInput
import com.sportssoftw.squadcall.model.OpponentPlayerPage
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import com.sportssoftw.squadcall.model.SearchText
import kotlin.math.abs
import kotlin.uuid.Uuid

// The opponent's scouting list (docs/superpowers/specs/2026-12-17-opponent-players-design.md). Who may do
// what: reading a player and the list needs the report's read gate (report readers: coordinators, admins
// and the age group's staff); listing a player in a game needs the report's edit gate (MANAGE_MATCH, the
// same as saving the report); editing and deleting follow the opponent's own rights.

private const val MIN_SHIRT_NUMBER = 1
private const val MAX_SHIRT_NUMBER = 99
private const val FIRST_BIRTH_YEAR = 1900
private const val NAME_MAX = 255
private const val MIN_RATING = 0.0
private const val MAX_RATING = 10.0
private const val RATING_EPSILON = 1e-9
private const val READ_MESSAGE = "Only admins, coordinators, or this age group's staff can see the opponent players"
private const val GAME_EDIT_MESSAGE = "Only admins, coordinators, or this team's coaches can change the opponent players of a match"

/**
 * Checks a player's fields and trims the text. A player needs at least one field; the shirt number is 1-99,
 * the birth year is from 1900 to [currentYear], the rating is 0 to 10 with at most one decimal place, and
 * the name is at most [NAME_MAX] characters.
 */
fun OpponentPlayerInput.checked(currentYear: Int): OpponentPlayerInput {
    shirtNumber?.let {
        if (it !in MIN_SHIRT_NUMBER..MAX_SHIRT_NUMBER) throw ValidationException("Shirt number must be between $MIN_SHIRT_NUMBER and $MAX_SHIRT_NUMBER")
    }
    birthYear?.let {
        if (it !in FIRST_BIRTH_YEAR..currentYear) throw ValidationException("Birth year must be between $FIRST_BIRTH_YEAR and $currentYear")
    }
    rating?.let {
        if (!(it >= MIN_RATING && it <= MAX_RATING)) throw ValidationException("Rating must be between 0 and 10")
        if (abs(it * 10 - Math.round(it * 10).toDouble()) > RATING_EPSILON) {
            throw ValidationException("Rating can have one decimal place")
        }
    }
    val cleanName = name.cleaned()
    if (cleanName != null && cleanName.length > NAME_MAX) throw ValidationException("Name can have at most $NAME_MAX characters")
    val cleanNotes = notes.cleaned()
    val cleanRating = rating?.let { Math.round(it * 10) / 10.0 }
    if (shirtNumber == null && cleanName == null && birthYear == null && position == null && cleanNotes == null && cleanRating == null) {
        throw ValidationException("Fill in at least one field")
    }
    return OpponentPlayerInput(shirtNumber, cleanName, birthYear, position, cleanNotes, cleanRating)
}

private fun currentYear(): Int = java.time.Year.now().value

/** The search text as the list compares it: folded like names are (`SearchText.key`), or null for none. */
private fun searchNeedle(search: String?): String? = search?.trim()?.takeIf { it.isNotEmpty() }?.let { SearchText.key(it) }

/** Lists [player] in a game (a new one or an existing one of the same opponent) and returns it. Report edit gate. */
class LinkOpponentPlayerUseCase(
    private val matchRepository: MatchRepository,
    private val opponentPlayerRepository: OpponentPlayerRepository,
    private val reader: OpponentPlayerReader,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager
) {
    suspend operator fun invoke(userId: String, matchId: String, request: LinkOpponentPlayerRequest): OpponentPlayerSummary =
        transactionManager.runInTransaction {
            val match = matchRepository.getMatchById(matchId) ?: throw NotFoundException("Match not found")
            accessPolicy.requireManageMatch(userId, match.scope, GAME_EDIT_MESSAGE)
            if (match.status != MatchStatus.FINISHED) {
                throw ValidationException("Opponent players can only be listed once the match has finished")
            }

            val existingId = request.opponentPlayerId
            val newFields = request.player
            val player = when {
                existingId != null -> {
                    val existing = opponentPlayerRepository.getById(existingId)
                        ?: throw NotFoundException("Opponent player not found")
                    if (existing.opponentId != match.opponentId) {
                        throw ValidationException("This player belongs to another opponent")
                    }
                    existing
                }
                newFields != null -> {
                    val fields = newFields.checked(currentYear())
                    opponentPlayerRepository.create(
                        OpponentPlayer(
                            id = Uuid.random().toString(),
                            // The opponent comes from the game, never from the request.
                            opponentId = match.opponentId,
                            shirtNumber = fields.shirtNumber,
                            name = fields.name,
                            birthYear = fields.birthYear,
                            position = fields.position,
                            notes = fields.notes,
                            rating = fields.rating
                        ),
                        createdByUserId = userId
                    )
                }
                else -> throw ValidationException("Pick a player, or fill in a new one")
            }

            opponentPlayerRepository.link(matchId, player.id)
            reader.summaries(listOf(player)).single()
        }
}

/** Takes a player off this game's list. The player stays on the opponent's list. Report edit gate. */
class UnlinkOpponentPlayerUseCase(
    private val matchRepository: MatchRepository,
    private val opponentPlayerRepository: OpponentPlayerRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager
) {
    suspend operator fun invoke(userId: String, matchId: String, playerId: String) = transactionManager.runInTransaction {
        val match = matchRepository.getMatchById(matchId) ?: throw NotFoundException("Match not found")
        accessPolicy.requireManageMatch(userId, match.scope, GAME_EDIT_MESSAGE)
        if (!opponentPlayerRepository.unlink(matchId, playerId)) {
            throw NotFoundException("This player is not in this game's list")
        }
    }
}

/**
 * The saved players of one opponent, for the add sheet's "already saved" list. [search] matches the name or the
 * shirt number. Read by report readers: with [matchId] the match's own scope is checked, so an age group's staff
 * can use it from their game; without it, the opponent's club is.
 */
class GetOpponentPlayerSuggestionsUseCase(
    private val matchRepository: MatchRepository,
    private val opponentRepository: OpponentRepository,
    private val opponentPlayerRepository: OpponentPlayerRepository,
    private val reader: OpponentPlayerReader,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager
) {
    suspend operator fun invoke(userId: String, opponentId: String, matchId: String?, search: String?): List<OpponentPlayerSummary> =
        transactionManager.runInTransaction {
            val opponent = opponentRepository.getOpponentById(opponentId) ?: throw NotFoundException("Opponent not found")
            if (matchId != null) {
                val match = matchRepository.getMatchById(matchId)
                if (match == null || match.clubId != opponent.clubId) throw NotFoundException("Match not found")
                accessPolicy.requireSeeRatings(userId, match.scope, READ_MESSAGE)
            } else {
                accessPolicy.requireSeeRatings(userId, GameScope(opponent.clubId), READ_MESSAGE)
            }

            val needle = searchNeedle(search)
            val players = opponentPlayerRepository.getByOpponent(opponentId).filter { player ->
                needle == null ||
                    SearchText.key(player.name.orEmpty()).contains(needle) ||
                    player.shirtNumber?.toString() == needle
            }
            reader.summaries(players)
        }
}

/** The referenced players list's filter choices: only the opponents, positions and birth years its players have. */
class GetOpponentPlayerFilterOptionsUseCase(
    private val opponentPlayerRepository: OpponentPlayerRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager
) {
    suspend operator fun invoke(userId: String, clubId: String): OpponentPlayerFilterOptions = transactionManager.runInTransaction {
        accessPolicy.requireSeeRatings(userId, GameScope(clubId), READ_MESSAGE)
        opponentPlayerRepository.filterOptionsForClub(clubId)
    }
}

/** The Players tab: one page of the club's players across its opponents, filtered, with the total. */
class GetOpponentPlayersUseCase(
    private val opponentPlayerRepository: OpponentPlayerRepository,
    private val reader: OpponentPlayerReader,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager
) {
    suspend operator fun invoke(
        userId: String,
        clubId: String,
        opponentId: String?,
        position: OpponentPlayerPosition?,
        birthYear: Int?,
        ratingAbove: Int?,
        search: String?,
        limit: Int,
        offset: Int
    ): OpponentPlayerPage = transactionManager.runInTransaction {
        accessPolicy.requireSeeRatings(userId, GameScope(clubId), READ_MESSAGE)
        val needle = searchNeedle(search)
        val total = opponentPlayerRepository.countForClub(clubId, opponentId, position, birthYear, ratingAbove, needle)
        val players = opponentPlayerRepository.getPageForClub(clubId, opponentId, position, birthYear, ratingAbove, needle, limit, offset)
        OpponentPlayerPage(players = reader.summaries(players), total = total)
    }
}

/** One player's details: their games, and whether the caller may edit or delete them. */
class GetOpponentPlayerDetailsUseCase(
    private val opponentRepository: OpponentRepository,
    private val opponentPlayerRepository: OpponentPlayerRepository,
    private val reader: OpponentPlayerReader,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager
) {
    suspend operator fun invoke(userId: String, playerId: String): OpponentPlayerDetails = transactionManager.runInTransaction {
        val player = opponentPlayerRepository.getById(playerId) ?: throw NotFoundException("Opponent player not found")
        val opponent = opponentRepository.getOpponentById(player.opponentId) ?: throw NotFoundException("Opponent not found")
        val scope = GameScope(opponent.clubId)
        accessPolicy.requireSeeRatings(userId, scope, READ_MESSAGE)
        OpponentPlayerDetails(
            summary = reader.summaries(listOf(player)).single(),
            appearances = reader.appearances(player),
            canEdit = allowed { accessPolicy.requireEditOpponent(userId, scope) },
            canDelete = allowed { accessPolicy.requireDeleteOpponent(userId, scope) }
        )
    }
}

/** Edits a player's fields. The opponent's edit right decides. */
class UpdateOpponentPlayerUseCase(
    private val opponentRepository: OpponentRepository,
    private val opponentPlayerRepository: OpponentPlayerRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager
) {
    suspend operator fun invoke(userId: String, playerId: String, input: OpponentPlayerInput): OpponentPlayer =
        transactionManager.runInTransaction {
            val player = opponentPlayerRepository.getById(playerId) ?: throw NotFoundException("Opponent player not found")
            val opponent = opponentRepository.getOpponentById(player.opponentId) ?: throw NotFoundException("Opponent not found")
            accessPolicy.requireEditOpponent(userId, GameScope(opponent.clubId), "Only admins, coordinators, or this age group's coaches can edit opponent players")
            val fields = input.checked(currentYear())
            val updated = player.copy(
                shirtNumber = fields.shirtNumber,
                name = fields.name,
                birthYear = fields.birthYear,
                position = fields.position,
                notes = fields.notes,
                rating = fields.rating
            )
            if (!opponentPlayerRepository.update(updated)) throw NotFoundException("Opponent player not found")
            updated
        }
}

/** Deletes a player for good, and takes them off every game's list. The opponent's delete right decides. */
class DeleteOpponentPlayerUseCase(
    private val opponentRepository: OpponentRepository,
    private val opponentPlayerRepository: OpponentPlayerRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager
) {
    suspend operator fun invoke(userId: String, playerId: String) = transactionManager.runInTransaction {
        val player = opponentPlayerRepository.getById(playerId) ?: throw NotFoundException("Opponent player not found")
        val opponent = opponentRepository.getOpponentById(player.opponentId) ?: throw NotFoundException("Opponent not found")
        accessPolicy.requireDeleteOpponent(userId, GameScope(opponent.clubId), "Only admins or coordinators can delete opponent players")
        opponentPlayerRepository.delete(playerId)
    }
}
