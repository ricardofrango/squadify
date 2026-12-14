package com.sportssoftw.squadcall.model

import kotlinx.serialization.Serializable

/**
 * Why a part of an overview isn't there: the space's plan doesn't have it ([NOT_IN_PLAN], what a 403 with the plan code
 * was), the caller may not see it ([HIDDEN], any other 403), or reading it failed ([FAILED]). A part that's missing
 * doesn't take the rest of the screen with it (TECHNICAL_DECISIONS §94).
 */
@Serializable
enum class SectionIssue { NOT_IN_PLAN, HIDDEN, FAILED }

/** One part of an overview: its [value], or the [issue] that kept it out. */
@Serializable
data class Section<T>(val value: T? = null, val issue: SectionIssue? = null)

/**
 * The age group screen in one answer (`GET /v1/age-groups/{id}/overview`): the same parts the app read with six
 * calls (details, Home's open items, season record, Full stats, training plans and sessions). [trainingPlans] and
 * [trainingSessions] are null when the app didn't ask for training (`?training=false`).
 */
@Serializable
data class AgeGroupOverview(
    val details: AgeGroupDetails,
    val home: Section<AgeGroupHome>,
    val seasonRecord: Section<AgeGroupSeasonRecord>,
    val fullStats: Section<FullStatsData>,
    val trainingPlans: Section<TrainingPlans>? = null,
    val trainingSessions: Section<TrainingSessions>? = null
)

/**
 * The team screen in one answer (`GET /v1/teams/{id}/overview`): the details, the season record and Full stats, which
 * the app read with three calls.
 */
@Serializable
data class TeamOverview(
    val details: TeamDetails,
    val seasonRecord: Section<TeamSeasonRecord>,
    val fullStats: Section<FullStatsData>
)
