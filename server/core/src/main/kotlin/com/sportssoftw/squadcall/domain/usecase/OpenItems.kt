package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.access.GameScope
import com.sportssoftw.squadcall.domain.access.allowed
import com.sportssoftw.squadcall.domain.access.scope
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.MatchReportRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.repository.PlayerRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.repository.TrainingRatingRepository
import com.sportssoftw.squadcall.domain.repository.TrainingSessionRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.AgeGroupHome
import com.sportssoftw.squadcall.model.AgeGroupRole
import com.sportssoftw.squadcall.model.ClubHomeAlert
import com.sportssoftw.squadcall.model.ClubHomeAlertMatch
import com.sportssoftw.squadcall.model.ClubHomeAlertType
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.isNotPlayed
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * The open-item rules shared by the club Home ("Needs you", clubs server) and the age group Home (both
 * servers), TECHNICAL_DECISIONS §92. Pure rules over the matches and age groups it's given: who may see
 * which item is decided by the caller, as the team ids each match rule applies to and the age groups the
 * ratings rule applies to, so the clubs server keeps its configurable permissions and the coach server
 * its space membership and plan.
 */
class OpenItems(
    private val matchRepository: MatchRepository,
    private val matchReportRepository: MatchReportRepository,
    private val trainingSessionRepository: TrainingSessionRepository,
    private val trainingRatingRepository: TrainingRatingRepository,
    private val playerRepository: PlayerRepository
) {
    /**
     * The match items, in this order: call-ups still unsent for the scheduled matches of the next
     * [CALL_UP_WINDOW], grouped by day; matches never started well past kickoff (result missing), oldest
     * first; finished matches whose report isn't completed, oldest first (only those with a full-time
     * minute: older ones have no stats to rate). Each rule only for the teams in its set.
     */
    suspend fun matchItems(
        matches: List<Match>,
        callUpTeamIds: Set<String>,
        resultTeamIds: Set<String>,
        reportTeamIds: Set<String>,
        teamNames: Map<String, String>,
        opponentName: (String) -> String?,
        now: Instant,
        tz: TimeZone,
        // Each team's age group, carried on every match item.
        ageGroupOfTeam: Map<String, String> = emptyMap()
    ): List<ClubHomeAlert> {
        val items = mutableListOf<ClubHomeAlert>()
        fun opponentLabel(opponentId: String) = opponentName(opponentId) ?: "—"

        if (callUpTeamIds.isNotEmpty()) {
            val cutoff = now.plus(CALL_UP_WINDOW)
            matches
                .filter {
                    it.teamId in callUpTeamIds &&
                        it.status == MatchStatus.SCHEDULED &&
                        it.dateTime >= now && it.dateTime <= cutoff &&
                        matchRepository.getCallUpsForMatch(it.id).isEmpty()
                }
                .groupBy { it.dateTime.toLocalDateTime(tz).date }
                .toSortedMap()
                .forEach { (date, dayMatches) ->
                    items += ClubHomeAlert(
                        type = ClubHomeAlertType.CALLUPS_UNSENT,
                        count = dayMatches.size,
                        date = date,
                        matches = dayMatches.sortedBy { it.dateTime }.map {
                            ClubHomeAlertMatch(it.id, teamNames[it.teamId] ?: "—", opponentLabel(it.opponentId), ageGroupOfTeam[it.teamId])
                        }
                    )
                }
        }

        if (resultTeamIds.isNotEmpty()) {
            matches
                .filter { it.teamId in resultTeamIds && it.isNotPlayed(now) }
                .sortedBy { it.dateTime }
                .forEach { match ->
                    items += ClubHomeAlert(
                        type = ClubHomeAlertType.MATCH_NOT_PLAYED,
                        count = 1,
                        ageGroupId = ageGroupOfTeam[match.teamId],
                        date = match.dateTime.toLocalDateTime(tz).date,
                        matchId = match.id,
                        teamName = teamNames[match.teamId],
                        opponentName = opponentLabel(match.opponentId)
                    )
                }
        }

        if (reportTeamIds.isNotEmpty()) {
            val finished = matches.filter {
                it.teamId in reportTeamIds && it.status == MatchStatus.FINISHED && it.fullTimeMinute != null
            }
            val completed = matchReportRepository.getCompletedMatchIds(finished.map { it.id })
            finished
                .filter { it.id !in completed }
                .sortedBy { it.dateTime }
                .forEach { match ->
                    items += ClubHomeAlert(
                        type = ClubHomeAlertType.MATCH_REPORT_PENDING,
                        count = 1,
                        ageGroupId = ageGroupOfTeam[match.teamId],
                        date = match.dateTime.toLocalDateTime(tz).date,
                        matchId = match.id,
                        teamName = teamNames[match.teamId],
                        opponentName = opponentName(match.opponentId)
                    )
                }
        }
        return items
    }

    /**
     * Training sessions that ended with players still unrated, oldest first, for [ageGroups]: one item
     * each, with how many are rated ([ClubHomeAlert.count]) out of the age group's pool ([ClubHomeAlert.total]).
     */
    suspend fun ratingItems(ageGroups: List<AgeGroup>, now: Instant, tz: TimeZone): List<ClubHomeAlert> {
        val nowLocal = now.toLocalDateTime(tz)
        val pending = ageGroups.flatMap { ag ->
            trainingSessionRepository.getByAgeGroup(ag.id)
                .map { it.session }
                .filter { it.ratingsOpen(nowLocal) }
                .map { ag to it }
        }
        if (pending.isEmpty()) return emptyList()
        val ratings = trainingRatingRepository.getForSessions(pending.map { it.second.id })
        // Only the age groups with a session waiting: no pool lookups for the others.
        val poolSizes = pending.map { it.first }.distinctBy { it.id }
            .associate { it.id to playerRepository.getPlayersByAgeGroup(it.id).size }
        return pending
            .filter { (ag, s) -> (poolSizes[ag.id] ?: 0) > (ratings[s.id]?.size ?: 0) }
            .sortedWith(compareBy({ it.second.date }, { it.second.startTime }))
            .map { (ag, s) ->
                ClubHomeAlert(
                    type = ClubHomeAlertType.TRAINING_RATINGS_PENDING,
                    count = ratings[s.id]?.size ?: 0,
                    total = poolSizes[ag.id],
                    ageGroupId = ag.id,
                    ageGroupName = ag.name,
                    date = s.date,
                    sessionId = s.id
                )
            }
    }

    companion object {
        /** How far ahead a scheduled match asks for its call-up. */
        val CALL_UP_WINDOW = 5.days
    }
}

/**
 * What [GetAgeGroupOpenItemsUseCase.items] reads about some age groups of a club: their teams (active or
 * not), the club's opponents and those teams' matches. Read once for a list of age groups (the coach
 * server's spaces), instead of again for each (TECHNICAL_DECISIONS §94).
 */
class AgeGroupGames(val teams: List<Team>, val opponents: Map<String, Opponent>, val matches: List<Match>)

/**
 * The open items of one age group (`GET /age-groups/{id}/home`, the age group Home tab), on both servers,
 * for what the caller may act on, asked of the server's [AccessPolicy]: call-ups (manage call-ups),
 * missing results (manage the live game), reports (manage the match), ratings (rate training, and the
 * plan has training). [checksCoach]: the clubs server also says when the age group has no coach, to whoever
 * manages its staff; the coach server doesn't, as a space's owner coaches every age group in it without a
 * staff row. Readable by whoever can see the age group's games.
 */
class GetAgeGroupOpenItemsUseCase(
    private val ageGroupRepository: AgeGroupRepository,
    private val teamRepository: TeamRepository,
    private val matchRepository: MatchRepository,
    private val opponentRepository: OpponentRepository,
    private val openItems: OpenItems,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager,
    private val checksCoach: Boolean,
    private val clock: Clock = Clock.System
) {
    suspend operator fun invoke(userId: String, ageGroupId: String): AgeGroupHome = transactionManager.runInTransaction {
        val ageGroup = ageGroupRepository.getAgeGroupById(ageGroupId) ?: throw NotFoundException("Age group not found")
        accessPolicy.requireViewGames(userId, GameScope(ageGroup.clubId, ageGroupId = ageGroupId))
        AgeGroupHome(items(userId, ageGroup))
    }

    /** [ageGroupIds]' teams and matches, and [clubId]'s opponents, in three queries (AgeGroupGames). */
    suspend fun games(clubId: String, ageGroupIds: Set<String>): AgeGroupGames {
        val teams = teamRepository.getTeamsByClub(clubId).filter { it.ageGroupId in ageGroupIds }
        return AgeGroupGames(
            teams = teams,
            opponents = opponentRepository.getOpponentsByClub(clubId).associateBy { it.id },
            matches = matchRepository.getMatchesByTeams(teams.map { it.id })
        )
    }

    /**
     * The items for [ageGroup], once the caller may see it; runs inside the caller's transaction. The
     * coach server's age groups list counts them per age group with this, passing the [games] it read
     * once for all of them; without, they're read for this age group.
     */
    suspend fun items(userId: String, ageGroup: AgeGroup, games: AgeGroupGames? = null): List<ClubHomeAlert> {
        val tz = TimeZone.currentSystemDefault()
        val now = clock.now()
        val scope = GameScope(ageGroup.clubId, ageGroupId = ageGroup.id)
        val read = games ?: games(ageGroup.clubId, setOf(ageGroup.id))
        val teams = read.teams.filter { it.ageGroupId == ageGroup.id }

        suspend fun teamsWhere(check: suspend AccessPolicy.(GameScope) -> Unit): Set<String> =
            teams.filter { team -> allowed { accessPolicy.check(team.scope) } }.map { it.id }.toSet()

        val items = mutableListOf<ClubHomeAlert>()
        if (checksCoach && allowed { accessPolicy.requireManageStaff(userId, scope) } &&
            ageGroupRepository.getAgeGroupStaff(ageGroup.id).none { it.role == AgeGroupRole.COACH }
        ) {
            items += ClubHomeAlert(
                type = ClubHomeAlertType.AGE_GROUP_NEEDS_COACH,
                count = 1,
                ageGroupId = ageGroup.id,
                ageGroupName = ageGroup.name
            )
        }

        if (teams.isNotEmpty()) {
            val opponents = read.opponents
            val teamIds = teams.map { it.id }.toSet()
            items += openItems.matchItems(
                matches = read.matches.filter { it.teamId in teamIds },
                callUpTeamIds = teamsWhere { requireManageCallUps(userId, it) },
                resultTeamIds = teamsWhere { requireManageLiveMatch(userId, it) },
                reportTeamIds = teamsWhere { requireManageMatch(userId, it) },
                teamNames = teams.associate { it.id to it.name },
                opponentName = { id -> opponents[id]?.let { it.shortName ?: it.name } },
                now = now,
                tz = tz,
                ageGroupOfTeam = teams.associate { it.id to it.ageGroupId }
            )
        }

        if (allowed { accessPolicy.requireTrainingInPlan(ageGroup.clubId) } &&
            allowed { accessPolicy.requireRateTraining(userId, scope) }
        ) {
            items += openItems.ratingItems(listOf(ageGroup), now, tz)
        }
        return items
    }
}
