package com.sportssoftw.squadcall.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImageFormatTest {
    @Test
    fun eachExtensionHasItsContentType() {
        assertEquals("image/png", ImageFormat.contentType("png"))
        assertEquals("image/jpeg", ImageFormat.contentType("jpg"))
        assertNull(ImageFormat.contentType("gif"))
    }

    @Test
    fun aJpegContentTypeIsStoredAsJpgAndEverythingElseAsPng() {
        assertEquals("jpg", ImageFormat.extensionFor("image/jpeg"))
        assertEquals("png", ImageFormat.extensionFor("image/png"))
        assertEquals("png", ImageFormat.extensionFor("application/octet-stream"))
    }

    @Test
    fun onlyPngAndJpgAreSupported() {
        assertTrue(ImageFormat.isSupported("png"))
        assertTrue(ImageFormat.isSupported("jpg"))
        assertFalse(ImageFormat.isSupported("jpeg"))
    }
}
