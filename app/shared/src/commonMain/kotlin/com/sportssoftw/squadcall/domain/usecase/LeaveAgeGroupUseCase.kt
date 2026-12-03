package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository

/**
 * The coach app's staff member leaves one age group (TECHNICAL_DECISIONS §72), confirming with their own
 * current password; off their last age group of the space, the server takes them out of the space too.
 */
class LeaveAgeGroupUseCase(private val ageGroupRepository: AgeGroupRepository) {
    suspend operator fun invoke(ageGroupId: String, currentPassword: String) = ageGroupRepository.leaveAgeGroup(ageGroupId, currentPassword)
}
