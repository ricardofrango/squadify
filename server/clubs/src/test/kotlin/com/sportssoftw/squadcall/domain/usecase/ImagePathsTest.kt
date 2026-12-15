package com.sportssoftw.squadcall.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ImagePathsTest {
    private val id = "00000000-0000-0000-0000-000000000001"
    private val owner = "p1"

    @Test
    fun jpgKeysAndUrlsEndInJpg() {
        assertEquals("players/p1/photo/$id.jpg", PlayerPhotos.key(owner, id, "jpg"))
        assertEquals("/players/p1/photo/$id.jpg", PlayerPhotos.url(owner, id, "jpg"))
    }

    @Test
    fun pngIsTheDefault() {
        assertEquals("/players/p1/photo/$id.png", PlayerPhotos.url(owner, id))
    }

    @Test
    fun keyOfKeepsTheUrlsOwnExtension() {
        assertEquals("players/p1/photo/$id.jpg", PlayerPhotos.keyOf(owner, "/players/p1/photo/$id.jpg"))
        assertEquals("players/p1/photo/$id.png", PlayerPhotos.keyOf(owner, "/players/p1/photo/$id.png"))
    }

    @Test
    fun keyOfRefusesForeignAndTraversalUrls() {
        assertNull(PlayerPhotos.keyOf(owner, "/players/p1/photo/../../etc.jpg"))
        assertNull(PlayerPhotos.keyOf(owner, "/players/other/photo/$id.jpg"))
        assertNull(PlayerPhotos.keyOf(owner, "https://example.com/p.jpg"))
    }

    @Test
    fun parseFileAcceptsOnlyUuidsWithPngOrJpg() {
        assertEquals(id to "jpg", ImagePaths.parseFile("$id.jpg"))
        assertEquals(id to "png", ImagePaths.parseFile("$id.png"))
        assertNull(ImagePaths.parseFile("$id.gif"))
        assertNull(ImagePaths.parseFile(id))
        assertNull(ImagePaths.parseFile("not-a-uuid.jpg"))
    }
}
