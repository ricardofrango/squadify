package com.sportssoftw.squadcall.domain.usecase

/**
 * The formats an image is stored in. The extension is part of its address (`{imageId}.jpg`), so a
 * request for the wrong format is simply not found. See docs/superpowers/specs/2026-12-15-photo-jpeg-design.md.
 */
object ImageFormat {
    const val PNG = "png"
    const val JPEG = "jpg"

    /** The content type a stored file of this extension is served as, or null for an unknown extension. */
    fun contentType(extension: String): String? = when (extension) {
        PNG -> "image/png"
        JPEG -> "image/jpeg"
        else -> null
    }

    /** The extension a file of this content type is stored under; anything but JPEG is PNG. */
    fun extensionFor(contentType: String): String = if (contentType == "image/jpeg") JPEG else PNG

    fun isSupported(extension: String): Boolean = contentType(extension) != null
}
