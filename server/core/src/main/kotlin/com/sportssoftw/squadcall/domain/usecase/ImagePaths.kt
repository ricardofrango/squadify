package com.sportssoftw.squadcall.domain.usecase

import kotlin.uuid.Uuid

/**
 * Where an uploaded image lives. Each upload gets a new image id, so the path changes with the image
 * and an app can cache it forever: `{kind}/{ownerId}/{name}/{imageId}.png` in storage, and the same
 * path under the API (`/{kind}/{ownerId}/{name}/{imageId}.png`) in the owner's URL column.
 * See TECHNICAL_DECISIONS.md §57.
 */
class ImagePaths(private val kind: String, private val name: String) {
    fun key(ownerId: String, imageId: String, extension: String = ImageFormat.PNG) = "$kind/$ownerId/$name/$imageId.$extension"
    fun url(ownerId: String, imageId: String, extension: String = ImageFormat.PNG) = "/${key(ownerId, imageId, extension)}"

    /** The storage key behind an owner's image URL (either extension), or null when it isn't one of ours. */
    fun keyOf(ownerId: String, imageUrl: String): String? {
        val prefix = "/$kind/$ownerId/$name/"
        if (!imageUrl.startsWith(prefix)) return null
        val (imageId, extension) = parseFile(imageUrl.removePrefix(prefix)) ?: return null
        return key(ownerId, imageId, extension)
    }

    companion object {
        /** Splits a route's file segment (`{imageId}.png` or `{imageId}.jpg`) into the id and extension, or null. */
        fun parseFile(file: String): Pair<String, String>? {
            val extension = file.substringAfterLast('.', missingDelimiterValue = "")
            if (!ImageFormat.isSupported(extension)) return null
            val imageId = file.removeSuffix(".$extension")
            return if (runCatching { Uuid.parse(imageId) }.isSuccess) imageId to extension else null
        }
    }
}

/** A club's logo (`clubs.logo_url`). */
val ClubLogos = ImagePaths("clubs", "logo")

/** An age group's crest, the club it plays for (`age_groups.logo_url`). */
val AgeGroupLogos = ImagePaths("age-groups", "logo")

/** An opponent's logo (`opponents.logo_url`). */
val OpponentLogos = ImagePaths("opponents", "logo")

/** A player's photo (`players.photo_url`). */
val PlayerPhotos = ImagePaths("players", "photo")

/** A user's own profile photo (`users.avatar_url`). */
val UserAvatars = ImagePaths("users", "avatar")
