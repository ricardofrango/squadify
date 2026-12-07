package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.model.AgeGroupHome

/** The age group Home tab's open items (`GET /age-groups/{id}/home`). */
class GetAgeGroupHomeUseCase(
    private val ageGroupRepository: AgeGroupRepository
) {
    suspend operator fun invoke(ageGroupId: String): AgeGroupHome = ageGroupRepository.getAgeGroupHome(ageGroupId)
}
