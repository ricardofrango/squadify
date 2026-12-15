package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.repository.PlayerRepository
import com.sportssoftw.squadcall.domain.service.ImageStorage
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.NotFoundException
import kotlin.time.Duration


/** An opponent's current logo for a goal push (`/v1/public/opponents/{opponentId}/logo/{imageId}.png`). */
class GetPublicOpponentLogoUseCase(
    private val opponentRepository: OpponentRepository,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(opponentId: String, imageId: String, extension: String = ImageFormat.PNG): ByteArray {
        val opponent = transactionManager.runInTransaction { opponentRepository.getOpponentById(opponentId) } ?: throw NotFoundException("Logo not found")
        if (opponent.logoUrl != OpponentLogos.url(opponentId, imageId, extension)) throw NotFoundException("Logo not found")
        return imageStorage.get(OpponentLogos.key(opponentId, imageId, extension)) ?: throw NotFoundException("Logo not found")
    }
}

/**
 * An age group's current crest, our side of a match's notification in the coach app
 * (`/v1/public/age-groups/{ageGroupId}/logo/{imageId}.png`).
 */
class GetPublicAgeGroupLogoUseCase(
    private val ageGroupRepository: AgeGroupRepository,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(ageGroupId: String, imageId: String, extension: String = ImageFormat.PNG): ByteArray {
        val ageGroup = transactionManager.runInTransaction { ageGroupRepository.getAgeGroupById(ageGroupId) } ?: throw NotFoundException("Logo not found")
        if (ageGroup.logoUrl != AgeGroupLogos.url(ageGroupId, imageId, extension)) throw NotFoundException("Logo not found")
        return imageStorage.get(AgeGroupLogos.key(ageGroupId, imageId, extension)) ?: throw NotFoundException("Logo not found")
    }
}

/**
 * A scorer's current photo for a goal push (`/v1/public/players/{playerId}/photo/{imageId}.png?exp=…&sig=…`):
 * only with a valid, unexpired signature from [PublicImageLinks.playerPhoto]. A bad or old link is a 404,
 * like a missing photo, so it says nothing about whether one exists.
 */
class GetPublicPlayerPhotoUseCase(
    private val playerRepository: PlayerRepository,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage,
    private val publicImageLinks: PublicImageLinks
) {
    suspend operator fun invoke(playerId: String, imageId: String, expires: Long?, sig: String?, extension: String = ImageFormat.PNG): ByteArray {
        if (expires == null || sig == null || !publicImageLinks.isValidPhotoLink(playerId, imageId, expires, sig, extension)) throw NotFoundException("Photo not found")
        val player = transactionManager.runInTransaction { playerRepository.getPlayerById(playerId) } ?: throw NotFoundException("Photo not found")
        if (player.photoUrl != PlayerPhotos.url(playerId, imageId, extension)) throw NotFoundException("Photo not found")
        return imageStorage.get(PlayerPhotos.key(playerId, imageId, extension)) ?: throw NotFoundException("Photo not found")
    }
}
