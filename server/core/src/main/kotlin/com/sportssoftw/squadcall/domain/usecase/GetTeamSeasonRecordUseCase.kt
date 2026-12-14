package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.access.GameScope
import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.domain.repository.scoresOf
import com.sportssoftw.squadcall.domain.repository.MatchPlayerStatsRepository
import com.sportssoftw.squadcall.domain.repository.MatchReportRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.repository.PlayerRepository
import com.sportssoftw.squadcall.domain.repository.SeasonRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.Season
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.TeamSeasonMatch
import com.sportssoftw.squadcall.model.TeamSeasonPlayer
import com.sportssoftw.squadcall.model.TeamSeasonPlayerLine
import com.sportssoftw.squadcall.model.TeamSeasonRecord

/**
 * Team Details' season record and team leaders (design 31): the team's finished matches with their
 * final scores (newest first), plus every player's stats line in them. The W/D/L record, form and
 * leader boards are derived client-side from these rows (see SeasonStats.kt). A team belongs to one
 * season, so this is that season's record. Same read gate as Team Details.
 *
 * Ratings follow the match report's read gate (coordinators/admins and this age group's staff) and
 * are removed here for anyone else. Only ratings of a completed report count.
 */
class GetTeamSeasonRecordUseCase(
    private val teamRepository: TeamRepository,
    private val seasonRepository: SeasonRepository,
    private val matchRepository: MatchRepository,
    private val matchEventRepository: MatchEventRepository,
    private val matchPlayerStatsRepository: MatchPlayerStatsRepository,
    private val matchReportRepository: MatchReportRepository,
    private val opponentRepository: OpponentRepository,
    private val playerRepository: PlayerRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager
) {
    suspend operator fun invoke(userId: String, teamId: String): TeamSeasonRecord = transactionManager.runInTransaction {
        val team = teamRepository.getTeamById(teamId) ?: throw NotFoundException("Team not found")

        accessPolicy.requireViewGames(userId, GameScope(team.clubId, teamId = teamId))
        accessPolicy.requireStatsInPlan(team.clubId)

        val canSeeRatings = try {
            accessPolicy.requireSeeRatings(userId, GameScope(team.clubId, teamId = teamId))
            true
        } catch (e: ForbiddenException) {
            false
        }

        val season = seasonRepository.getSeasonById(team.seasonId) ?: throw NotFoundException("Season not found")
        buildTeamSeasonRecord(
            team = team,
            season = season,
            canSeeRatings = canSeeRatings,
            opponentsById = opponentRepository.getOpponentsByClub(team.clubId).associateBy { it.id },
            matchRepository = matchRepository,
            matchEventRepository = matchEventRepository,
            matchPlayerStatsRepository = matchPlayerStatsRepository,
            matchReportRepository = matchReportRepository,
            playerRepository = playerRepository
        )
    }
}

/**
 * One team's season record -- its finished matches with scores, newest first, and every called-up
 * player's line in them. Shared by Team Details (§4.6c) and Age Group Details (§4.3c). Ratings are
 * kept only when [canSeeRatings] and the match's report is completed.
 */
internal suspend fun buildTeamSeasonRecord(
    team: Team,
    season: Season,
    canSeeRatings: Boolean,
    opponentsById: Map<String, Opponent>,
    matchRepository: MatchRepository,
    matchEventRepository: MatchEventRepository,
    matchPlayerStatsRepository: MatchPlayerStatsRepository,
    matchReportRepository: MatchReportRepository,
    playerRepository: PlayerRepository
): TeamSeasonRecord {
    val finished = matchRepository.getMatchesByTeam(team.id)
        .filter { it.status == MatchStatus.FINISHED }
        .sortedByDescending { it.dateTime }
    val tallies = matchEventRepository.getTalliesByMatches(finished.map { it.id })
    val scores = matchEventRepository.scoresOf(finished.map { it.id })
    val matches = finished.map { match ->
        val score = scores.getValue(match.id)
        val tally = tallies[match.id]
        TeamSeasonMatch(
            matchId = match.id,
            dateTime = match.dateTime,
            opponentName = opponentsById[match.opponentId]?.let { it.shortName ?: it.name } ?: "—",
            matchType = match.type,
            ourScore = score.ourScore,
            opponentScore = score.opponentScore,
            cornersFor = tally?.ours?.corners ?: 0,
            cornersAgainst = tally?.theirs?.corners ?: 0,
            foulsFor = tally?.ours?.fouls ?: 0,
            foulsAgainst = tally?.theirs?.fouls ?: 0
        )
    }

    val matchIds = finished.map { it.id }
    val completedReports = if (canSeeRatings) matchReportRepository.getCompletedMatchIds(matchIds) else emptySet()
    // Only the age group's current pool: a player taken out of it (or disabled) drops out of the
    // season's leaders and squad. The team's results and goals come from the matches, so they stay,
    // and each match still lists everyone who played in it (Match Details reads its own call-ups).
    val poolIds = playerRepository.getPlayersByAgeGroup(team.ageGroupId).map { it.id }.toSet()
    val lines = matchPlayerStatsRepository.getByMatches(matchIds).filter { it.playerId in poolIds }.map { s ->
        TeamSeasonPlayerLine(
            matchId = s.matchId,
            playerId = s.playerId,
            minutesPlayed = s.minutesPlayed,
            goals = s.goals,
            assists = s.assists,
            rating = s.rating?.takeIf { s.matchId in completedReports },
            started = s.started
        )
    }
    val players = playerRepository.getPlayersData(lines.map { it.playerId }.distinct()).map { it.toSeasonPlayer() }

    return TeamSeasonRecord(
        teamId = team.id,
        seasonId = season.id,
        seasonName = season.name,
        matches = matches,
        playerLines = lines,
        players = players,
        canSeeRatings = canSeeRatings,
        teamName = team.name
    )
}

internal fun Player.toSeasonPlayer() = TeamSeasonPlayer(id, "$firstName $lastName", shirtNumber, position, photoUrl)
