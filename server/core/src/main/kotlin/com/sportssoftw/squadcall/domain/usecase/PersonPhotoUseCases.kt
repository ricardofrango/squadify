package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.access.GameScope
import com.sportssoftw.squadcall.domain.repository.PlayerRepository
import com.sportssoftw.squadcall.domain.repository.UserRepository
import com.sportssoftw.squadcall.domain.service.ImageStorage
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.util.LogoImage
import kotlin.uuid.Uuid

// Photos of people: a player's photo and a user's own profile photo. The same rules as the logos
// (ClubLogoUseCases): cut to a square PNG first (a bad file changes nothing), the old file deleted
// before the new one is stored under a new id, the URL cleared if storing fails, and only the
// current id served. See TECHNICAL_DECISIONS.md §57.

/**
 * Stores [bytes] as [ownerId]'s photo in place of [currentUrl]; [setUrl] saves the new path (or null
 * when storing failed). Returns the new path.
 */
private suspend fun replacePhoto(
    imageStorage: ImageStorage,
    paths: ImagePaths,
    ownerId: String,
    currentUrl: String?,
    bytes: ByteArray,
    setUrl: suspend (String?) -> Unit
): String {
    if (!imageStorage.isAvailable) throw ValidationException("Image uploads aren't set up on this server yet")
    val jpeg = LogoImage.toPhotoJpeg(bytes)
    currentUrl?.let { paths.keyOf(ownerId, it) }?.let { imageStorage.delete(it) }
    val imageId = Uuid.random().toString()
    try {
        imageStorage.put(paths.key(ownerId, imageId, ImageFormat.JPEG), jpeg, ImageFormat.contentType(ImageFormat.JPEG)!!)
    } catch (e: Exception) {
        setUrl(null)
        throw e
    }
    return paths.url(ownerId, imageId, ImageFormat.JPEG).also { setUrl(it) }
}

/**
 * The player, if [userId] may change their photo: the same gate as editing the player
 * (`requireEditPlayer`, with the player's own age group), like `PlayerProfile.canEdit`.
 */
private suspend fun loadPlayerForEdit(
    playerRepository: PlayerRepository,
    accessPolicy: AccessPolicy,
    transactionManager: TransactionManager,
    userId: String,
    playerId: String
): Player = transactionManager.runInTransaction {
    val player = playerRepository.getPlayerById(playerId) ?: throw NotFoundException("Player not found")
    accessPolicy.requireEditPlayer(
        userId,
        GameScope(player.clubId, ageGroupId = playerRepository.getAgeGroupIdsByPlayer(playerId).firstOrNull()),
        "Insufficient permissions to change this player's photo"
    )
    player
}

/** Uploads or replaces a player's photo; returns the new `photo_url`. */
class UploadPlayerPhotoUseCase(
    private val playerRepository: PlayerRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(userId: String, playerId: String, bytes: ByteArray): String {
        val player = loadPlayerForEdit(playerRepository, accessPolicy, transactionManager, userId, playerId)
        return replacePhoto(imageStorage, PlayerPhotos, playerId, player.photoUrl, bytes) { url ->
            transactionManager.runInTransaction { playerRepository.updatePhotoUrl(playerId, url) }
        }
    }
}

/** Removes a player's photo: the file goes, and the player shows their initials again. */
class DeletePlayerPhotoUseCase(
    private val playerRepository: PlayerRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(userId: String, playerId: String) {
        val player = loadPlayerForEdit(playerRepository, accessPolicy, transactionManager, userId, playerId)
        val photoUrl = player.photoUrl ?: return
        PlayerPhotos.keyOf(playerId, photoUrl)?.let { imageStorage.delete(it) }
        transactionManager.runInTransaction { playerRepository.updatePhotoUrl(playerId, null) }
    }
}

/**
 * The photo's bytes, for the club's members (a space's owner and staff): the same as who can open the
 * player's profile (a player is usually a minor, so not every family in the club). Only the current image id is served.
 */
class GetPlayerPhotoUseCase(
    private val playerRepository: PlayerRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(userId: String, playerId: String, imageId: String, extension: String = ImageFormat.PNG): ByteArray {
        val player = transactionManager.runInTransaction {
            val player = playerRepository.getPlayerById(playerId) ?: throw NotFoundException("Photo not found")
            accessPolicy.requireMember(userId, player.clubId)
            player
        }
        if (player.photoUrl != PlayerPhotos.url(playerId, imageId, extension)) throw NotFoundException("Photo not found")
        return imageStorage.get(PlayerPhotos.key(playerId, imageId, extension)) ?: throw NotFoundException("Photo not found")
    }
}

/** Uploads or replaces the caller's own profile photo; returns the new `avatar_url`. */
class UploadUserAvatarUseCase(
    private val userRepository: UserRepository,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(userId: String, bytes: ByteArray): String {
        val user = transactionManager.runInTransaction { userRepository.findById(userId) } ?: throw NotFoundException("User not found")
        return replacePhoto(imageStorage, UserAvatars, userId, user.avatarUrl, bytes) { url ->
            transactionManager.runInTransaction { userRepository.updateAvatarUrl(userId, url) }
        }
    }
}

/** Removes the caller's own profile photo; they show their initials again. */
class DeleteUserAvatarUseCase(
    private val userRepository: UserRepository,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(userId: String) {
        val user = transactionManager.runInTransaction { userRepository.findById(userId) } ?: throw NotFoundException("User not found")
        val avatarUrl = user.avatarUrl ?: return
        UserAvatars.keyOf(userId, avatarUrl)?.let { imageStorage.delete(it) }
        transactionManager.runInTransaction { userRepository.updateAvatarUrl(userId, null) }
    }
}

/**
 * A user's profile photo, for any signed-in user. Adults' photos, shown wherever their name is (staff,
 * members, the More panel), so not gated per club: the path holds a random id that's only handed out
 * with the user's details, and only the current id is served, so a replaced photo's link stops working.
 */
class GetUserAvatarUseCase(
    private val userRepository: UserRepository,
    private val transactionManager: TransactionManager,
    private val imageStorage: ImageStorage
) {
    suspend operator fun invoke(ownerId: String, imageId: String, extension: String = ImageFormat.PNG): ByteArray {
        val user = transactionManager.runInTransaction { userRepository.findById(ownerId) } ?: throw NotFoundException("Photo not found")
        if (user.avatarUrl != UserAvatars.url(ownerId, imageId, extension)) throw NotFoundException("Photo not found")
        return imageStorage.get(UserAvatars.key(ownerId, imageId, extension)) ?: throw NotFoundException("Photo not found")
    }
}
