package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository

/** Uploads or replaces an age group's crest, the club it plays for (the coach app); returns its path. */
class UploadAgeGroupLogoUseCase(private val ageGroupRepository: AgeGroupRepository) {
    suspend operator fun invoke(ageGroupId: String, bytes: ByteArray): String =
        ageGroupRepository.uploadAgeGroupLogo(ageGroupId, bytes)
}

/** Removes an age group's crest; it shows initials again. */
class DeleteAgeGroupLogoUseCase(private val ageGroupRepository: AgeGroupRepository) {
    suspend operator fun invoke(ageGroupId: String) = ageGroupRepository.deleteAgeGroupLogo(ageGroupId)
}
