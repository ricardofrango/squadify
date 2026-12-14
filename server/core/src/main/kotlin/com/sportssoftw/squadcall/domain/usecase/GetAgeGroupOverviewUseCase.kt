package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.AgeGroupOverview

/**
 * The age group screen in one read (`GET /age-groups/{id}/overview`, TECHNICAL_DECISIONS §94): the parts the app read
 * with six calls, each through the use case behind its own route, so each keeps its own access check and plan rule. The
 * [details] come from the server's own route (the coach server adds the plan's answers to them); the rest is read here.
 *
 * A part the caller can't have doesn't fail the screen ([overviewSection]); only the [details] (read by the route,
 * before this) can refuse the whole thing.
 */
class GetAgeGroupOverviewUseCase(
    private val openItems: GetAgeGroupOpenItemsUseCase,
    private val seasonRecord: GetAgeGroupSeasonRecordUseCase,
    private val fullStats: GetFullStatsUseCase,
    private val trainingPlans: GetTrainingPlansUseCase,
    private val trainingSessions: GetTrainingSessionsUseCase
) {
    suspend operator fun invoke(userId: String, ageGroupId: String, details: AgeGroupDetails, withTraining: Boolean): AgeGroupOverview =
        AgeGroupOverview(
            details = details,
            home = overviewSection("home") { openItems(userId, ageGroupId) },
            seasonRecord = overviewSection("season record") { seasonRecord(userId, ageGroupId) },
            fullStats = overviewSection("full stats") { fullStats.ageGroup(userId, ageGroupId) },
            trainingPlans = if (withTraining) overviewSection("training plans") { trainingPlans(userId, ageGroupId) } else null,
            trainingSessions = if (withTraining) overviewSection("training sessions") { trainingSessions(userId, ageGroupId) } else null
        )
}
