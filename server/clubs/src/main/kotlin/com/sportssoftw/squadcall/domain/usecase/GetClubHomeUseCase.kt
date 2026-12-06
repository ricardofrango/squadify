package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.model.FORM_LENGTH
import com.sportssoftw.squadcall.model.TeamSeasonMatch
import com.sportssoftw.squadcall.model.currentSeason
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.ClubPermissionRepository
import com.sportssoftw.squadcall.domain.repository.ClubRepository
import com.sportssoftw.squadcall.domain.repository.MatchReportRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.repository.PlayerRepository
import com.sportssoftw.squadcall.domain.repository.SeasonRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.repository.TrainingPlanRepository
import com.sportssoftw.squadcall.domain.repository.TrainingRatingRepository
import com.sportssoftw.squadcall.domain.repository.TrainingSessionRepository
import com.sportssoftw.squadcall.domain.repository.UserRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.model.ClubHome
import com.sportssoftw.squadcall.model.ClubHomeAlert
import com.sportssoftw.squadcall.model.ClubHomeAlertType
import com.sportssoftw.squadcall.model.ClubHomeNextUp
import com.sportssoftw.squadcall.model.ClubRole
import com.sportssoftw.squadcall.model.ConfigurablePermission
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.AgeGroupRole
import com.sportssoftw.squadcall.model.TrainingPlanLevel
import com.sportssoftw.squadcall.model.monthStartOf
import com.sportssoftw.squadcall.model.mondayOf
import com.sportssoftw.squadcall.model.planFor
import com.sportssoftw.squadcall.model.defaultMinAgeGroupRole
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * The aggregate behind the club Home tab: stat-grid counts, one "Next up" row per team that has an
 * upcoming match, and the role-scoped "Needs you" alerts. Readable by any club member; the alert set
 * depends on the caller's roles (COORDINATOR+ -> age groups with no coach; a coach of an age group ->
 * that age group's matches inside 5 days with no call-ups, and its finished matches whose report
 * isn't completed yet; both roles -> all of them).
 */
class GetClubHomeUseCase(
    private val clubRepository: ClubRepository,
    private val teamRepository: TeamRepository,
    private val playerRepository: PlayerRepository,
    private val seasonRepository: SeasonRepository,
    private val ageGroupRepository: AgeGroupRepository,
    private val matchRepository: MatchRepository,
    private val matchReportRepository: MatchReportRepository,
    private val clubPermissionRepository: ClubPermissionRepository,
    private val opponentRepository: OpponentRepository,
    private val userRepository: UserRepository,
    private val checkUserPermissionUseCase: CheckUserPermissionUseCase,
    private val transactionManager: TransactionManager,
    private val trainingPlanRepository: TrainingPlanRepository,
    private val trainingSessionRepository: TrainingSessionRepository,
    private val trainingRatingRepository: TrainingRatingRepository,
    private val matchEventRepository: MatchEventRepository
) {
    private val openItems = OpenItems(
        matchRepository, matchReportRepository, trainingSessionRepository, trainingRatingRepository, playerRepository
    )

    suspend operator fun invoke(userId: String, clubId: String): ClubHome = transactionManager.runInTransaction {
        checkUserPermissionUseCase(
            userId = userId,
            clubId = clubId,
            minClubRole = ClubRole.MEMBER,
            allowPlayerOrParentAccess = true
        )

        val club = clubRepository.getClubById(clubId) ?: throw NotFoundException("Club not found")
        val role = userRepository.getUserRoleInClub(userId, clubId) ?: ClubRole.MEMBER
        val isAdmin = userRepository.findById(userId)?.isPlatformAdmin == true

        val tz = TimeZone.currentSystemDefault()
        val now = Clock.System.now()
        val today = now.toLocalDateTime(tz).date

        // The season everything is scoped to (Season.currentSeason): the one today falls in.
        val season = seasonRepository.getSeasonsByClub(clubId).currentSeason(today)
        val weekStart = today.minus(today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
        val weekEndExclusive = weekStart.plus(7, DateTimeUnit.DAY)

        val teams = teamRepository.getTeamsByClub(clubId)
        val allMatches = matchRepository.getMatchesByClub(clubId)
        val opponentsById = opponentRepository.getOpponentsByClub(clubId).associateBy { it.id }

        val matchesThisWeek = allMatches.count {
            val d = it.dateTime.toLocalDateTime(tz).date
            d >= weekStart && d < weekEndExclusive
        }

        // ---- Next up: soonest scheduled future match per team ----
        val nextUp = teams.mapNotNull { team ->
            val next = matchRepository.getMatchesByTeam(team.id)
                .filter { it.status == MatchStatus.SCHEDULED && it.dateTime >= now }
                .minByOrNull { it.dateTime }
                ?: return@mapNotNull null
            val callUps = matchRepository.getCallUpsForMatch(next.id)
            ClubHomeNextUp(
                matchId = next.id,
                teamId = team.id,
                teamName = team.name,
                opponentName = opponentsById[next.opponentId]?.let { it.shortName ?: it.name } ?: "—",
                location = next.location,
                dateTime = next.dateTime,
                callUpsTotal = callUps.size,
                opponentLogoUrl = opponentsById[next.opponentId]?.logoUrl,
                venue = next.venue
            )
        }.sortedBy { it.dateTime }

        // ---- Last results: each team's latest finished games, for the Teams tab's squares ----
        val teamIds = teams.map { it.id }.toSet()
        val latest = allMatches
            .filter { it.teamId in teamIds && it.status == MatchStatus.FINISHED }
            .groupBy { it.teamId }
            .mapValues { (_, matches) -> matches.sortedByDescending { it.dateTime }.take(FORM_LENGTH) }
        val scores = matchEventRepository.getScoresByMatches(latest.values.flatten().map { it.id })
        val recentResults = latest.mapValues { (_, matches) ->
            matches.map { match ->
                val score = scores[match.id]
                TeamSeasonMatch(
                    matchId = match.id,
                    dateTime = match.dateTime,
                    opponentName = opponentsById[match.opponentId]?.let { it.shortName ?: it.name } ?: "—",
                    matchType = match.type,
                    ourScore = score?.ourScore ?: 0,
                    opponentScore = score?.opponentScore ?: 0
                )
            }
        }

        // ---- Needs you ----
        val ageGroups = ageGroupRepository.getAgeGroupsByClub(clubId)
            .let { all -> if (season != null) all.filter { it.seasonId == season.id } else all }
        val alerts = mutableListOf<ClubHomeAlert>()

        if (isAdmin || role.level >= ClubRole.COORDINATOR.level) {
            ageGroups.forEach { ag ->
                val hasCoach = ageGroupRepository.getAgeGroupStaff(ag.id).any { it.role == AgeGroupRole.COACH }
                if (!hasCoach) {
                    alerts += ClubHomeAlert(
                        type = ClubHomeAlertType.AGE_GROUP_NEEDS_COACH,
                        count = 1,
                        ageGroupId = ag.id,
                        ageGroupName = ag.name
                    )
                }
            }
        }

        // Who sees which alert. Admins/coordinators (and platform admins) see everything pending in
        // the club. Age-group staff see their own age groups' alerts, but only for work their role is
        // allowed to do under the club's permission settings: MANAGE_CALL_UPS for unsent call-ups,
        // MANAGE_MATCH for pending reports (both Coach by default; see ConfigurablePermission).
        val seesWholeClub = isAdmin || role.level >= ClubRole.COORDINATOR.level
        val seasonTeams = teams.filter { team -> ageGroups.any { it.id == team.ageGroupId } }
        val staffRoleByAgeGroup: Map<String, AgeGroupRole?> =
            if (seesWholeClub) emptyMap() else ageGroups.associate { it.id to ageGroupRepository.getUserRoleInAgeGroup(userId, it.id) }

        // One lookup per setting. An override row with a null role means coordinator-only.
        suspend fun minStaffRole(permission: ConfigurablePermission): AgeGroupRole? {
            val override = clubPermissionRepository.getOverride(clubId, permission)
            return if (override != null) override.minAgeGroupRole else permission.defaultMinAgeGroupRole
        }

        suspend fun alertTeamIds(permission: ConfigurablePermission): Set<String> {
            if (seesWholeClub) return seasonTeams.map { it.id }.toSet()
            val min = minStaffRole(permission) ?: return emptySet()
            return ageGroups
                .filter { ag -> staffRoleByAgeGroup[ag.id]?.let { it.level >= min.level } == true }
                .flatMap { ag -> teams.filter { it.ageGroupId == ag.id } }
                .map { it.id }
                .toSet()
        }

        // Unsent call-ups (MANAGE_CALL_UPS), missing results (MANAGE_LIVE_MATCH, Staff by default) and
        // pending reports (MANAGE_MATCH): the rules shared with the age group Home (OpenItems).
        alerts += openItems.matchItems(
            matches = allMatches,
            callUpTeamIds = alertTeamIds(ConfigurablePermission.MANAGE_CALL_UPS),
            resultTeamIds = alertTeamIds(ConfigurablePermission.MANAGE_LIVE_MATCH),
            reportTeamIds = alertTeamIds(ConfigurablePermission.MANAGE_MATCH),
            teamNames = teams.associate { it.id to it.name },
            opponentName = { id -> opponentsById[id]?.let { it.shortName ?: it.name } },
            now = now,
            tz = tz,
            ageGroupOfTeam = teams.associate { it.id to it.ageGroupId }
        )

        // Training plans missing for the period we're in (design 40g): the season from its first day, the
        // month from the 1st, the week from Monday -- for the age groups whose training this user may edit.
        if (season != null && today >= season.startDate && today <= season.endDate) {
            val planAgeGroups = if (seesWholeClub) ageGroups else {
                val min = minStaffRole(ConfigurablePermission.MANAGE_TRAINING)
                if (min == null) emptyList() else ageGroups.filter { ag -> staffRoleByAgeGroup[ag.id]?.let { it.level >= min.level } == true }
            }
            val plans = trainingPlanRepository.getByAgeGroups(planAgeGroups.map { it.id }).groupBy { it.ageGroupId }
            val periods = listOf(
                ClubHomeAlertType.SEASON_PLAN_MISSING to (TrainingPlanLevel.SEASON to season.startDate),
                ClubHomeAlertType.MONTH_PLAN_MISSING to (TrainingPlanLevel.MONTH to monthStartOf(today)),
                ClubHomeAlertType.WEEK_PLAN_MISSING to (TrainingPlanLevel.WEEK to mondayOf(today))
            )
            planAgeGroups.forEach { ag ->
                val agPlans = plans[ag.id].orEmpty()
                periods.forEach { (type, period) ->
                    val (level, start) = period
                    if (agPlans.planFor(level, start) == null) {
                        alerts += ClubHomeAlert(type = type, count = 1, ageGroupId = ag.id, ageGroupName = ag.name, date = start)
                    }
                }
            }
        }

        // Training sessions that ended with players still unrated (design 39i), oldest first. Rating is open
        // to every coach and staff member of the age group, so any staff role sees its own age groups'.
        val rateAgeGroups = if (seesWholeClub) ageGroups else ageGroups.filter { staffRoleByAgeGroup[it.id] != null }
        alerts += openItems.ratingItems(rateAgeGroups, now, tz)

        ClubHome(
            club = club,
            seasonName = season?.name,
            role = role,
            teamCount = teams.size,
            playerCount = playerRepository.countPlayersByClub(clubId).toInt(),
            coachCount = ageGroupRepository.countCoachesByClub(clubId).toInt(),
            matchesThisWeek = matchesThisWeek,
            nextUp = nextUp,
            recentResults = recentResults,
            alerts = alerts
        )
    }
}
