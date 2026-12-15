package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.access.GameScope
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.service.ImageStorage
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.util.LogoImage
import kotlin.uuid.Uuid

// An opponent's logo works like the club's (ClubLogoUseCases): checked and resized to a 512×512 PNG,
// a new image id on every upload, the old file deleted first, and only the current one served.
// See TECHNICAL_DECISIONS.md §57.

/**
 * The opponent, if [userId] may change its logo: the same gate as editing the opponent
 * (`requireEditOpponent`, with [ageGroupId] letting that age group's coaches in, as on Edit opponent).
 */
private suspend fun loadOpponentForEdit(
    opponentRepository: OpponentRepository,
    ageGroupRepository: AgeGroupRepository,
    accessPolicy: AccessPolicy,
    transactionManager: TransactionManager,
    userId: String,
    opponentId: String,
    ageGroupId: String?
): Opponent = transactionManager.runInTransaction {
    val opponent = opponentRepository.getOpponentById(opponentId) ?: throw NotFoundException("Opponent not found")
    ageGroupId?.let { id ->
        val ageGroup = ageGroupRepository.getAgeGroupById(id) ?: throw NotFoundException("Age group not found")
        if (ageGroup.clubId != opponent.clubId) throw ForbiddenException("Age group does not belong to this club")
    }
    accessPolicy.requireEditOpponent(
        userId,
        GameScope(opponent.clubId, ageGroupId = ageGroupId),
        "Only admins, coordinators, or this age group's coaches can change an opponent's logo"
    )
    opponent
}

/**
 * Uploads or replaces an opponent's logo; returns the new `logo_url`. A bad file leaves the current
 * logo alone; if storing the new one fails, the opponent is left with no logo rather than a broken one.
 */
class UploadOpponentLogoUseCase(
    private val opponentRepository: OpponentRepository,
    private val ageGroupRepository: AgeGroupRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(userId: String, opponentId: String, ageGroupId: String?, bytes: ByteArray): String {
        val opponent = loadOpponentForEdit(opponentRepository, ageGroupRepository, accessPolicy, transactionManager, userId, opponentId, ageGroupId)
        if (!imageStorage.isAvailable) throw ValidationException("Image uploads aren't set up on this server yet")
        val png = LogoImage.toPng(bytes)

        opponent.logoUrl?.let { OpponentLogos.keyOf(opponentId, it) }?.let { imageStorage.delete(it) }

        val imageId = Uuid.random().toString()
        try {
            imageStorage.put(OpponentLogos.key(opponentId, imageId), png, "image/png")
        } catch (e: Exception) {
            transactionManager.runInTransaction { opponentRepository.updateLogoUrl(opponentId, null) }
            throw e
        }
        val url = OpponentLogos.url(opponentId, imageId)
        transactionManager.runInTransaction { opponentRepository.updateLogoUrl(opponentId, url) }
        return url
    }
}

/** Removes an opponent's logo: the file goes, and the opponent shows its initials again. */
class DeleteOpponentLogoUseCase(
    private val opponentRepository: OpponentRepository,
    private val ageGroupRepository: AgeGroupRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(userId: String, opponentId: String, ageGroupId: String?) {
        val opponent = loadOpponentForEdit(opponentRepository, ageGroupRepository, accessPolicy, transactionManager, userId, opponentId, ageGroupId)
        val logoUrl = opponent.logoUrl ?: return
        OpponentLogos.keyOf(opponentId, logoUrl)?.let { imageStorage.delete(it) }
        transactionManager.runInTransaction { opponentRepository.updateLogoUrl(opponentId, null) }
    }
}

/**
 * The logo's bytes, for anyone who can see the opponent's club (members, and players' families, who
 * see the club's matches). Only the current image id is served, so an old link stops working.
 */
class GetOpponentLogoUseCase(
    private val opponentRepository: OpponentRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(userId: String, opponentId: String, imageId: String, extension: String = ImageFormat.PNG): ByteArray {
        val opponent = transactionManager.runInTransaction {
            val opponent = opponentRepository.getOpponentById(opponentId) ?: throw NotFoundException("Logo not found")
            accessPolicy.requireViewClub(userId, opponent.clubId)
            opponent
        }
        if (opponent.logoUrl != OpponentLogos.url(opponentId, imageId, extension)) throw NotFoundException("Logo not found")
        return imageStorage.get(OpponentLogos.key(opponentId, imageId, extension)) ?: throw NotFoundException("Logo not found")
    }
}
