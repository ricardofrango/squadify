package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.model.AgeGroupOverview

/**
 * The age group screen's parts in one read (`GET /age-groups/{id}/overview`): the details, Home's open items, the
 * season record, Full stats and, when the app has training, its plans and sessions.
 */
class GetAgeGroupOverviewUseCase(
    private val ageGroupRepository: AgeGroupRepository
) {
    suspend operator fun invoke(ageGroupId: String, withTraining: Boolean): AgeGroupOverview =
        ageGroupRepository.getAgeGroupOverview(ageGroupId, withTraining)
}
