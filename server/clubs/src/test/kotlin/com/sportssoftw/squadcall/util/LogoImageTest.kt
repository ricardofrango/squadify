package com.sportssoftw.squadcall.util

import com.sportssoftw.squadcall.exception.ValidationException
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LogoImageTest {
    private fun image(width: Int, height: Int, format: String): ByteArray {
        val type = if (format == "png") BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
        val img = BufferedImage(width, height, type)
        img.createGraphics().apply { color = Color.RED; fillRect(0, 0, width, height); dispose() }
        return ByteArrayOutputStream().use { ImageIO.write(img, format, it); it.toByteArray() }
    }

    private fun read(png: ByteArray) = ImageIO.read(ByteArrayInputStream(png))

    @Test
    fun aBigWidePhotoIsFittedInto512OnATransparentSquare() {
        val out = read(LogoImage.toPng(image(2000, 1000, "jpg")))
        assertEquals(512, out.width)
        assertEquals(512, out.height)
        // Centred: the band above the 512×256 picture stays transparent, the middle is the picture.
        assertEquals(0, out.getRGB(256, 10) ushr 24)
        assertEquals(255, out.getRGB(256, 256) ushr 24)
    }

    @Test
    fun aSmallLogoIsNotEnlarged() {
        val out = read(LogoImage.toPng(image(200, 100, "png")))
        assertEquals(200, out.width)
        assertEquals(200, out.height)
    }

    @Test
    fun onlyPngAndJpegAreAccepted() {
        assertFailsWith<ValidationException> { LogoImage.toPng(image(50, 50, "gif")) }
        assertFailsWith<ValidationException> { LogoImage.toPng("not an image".toByteArray()) }
        assertFailsWith<ValidationException> { LogoImage.toPng(ByteArray(0)) }
    }

    @Test
    fun moreThan5MbOrAHugePictureIsRefused() {
        assertFailsWith<ValidationException> { LogoImage.toPng(ByteArray(LogoImage.MAX_UPLOAD_BYTES + 1)) }
        assertFailsWith<ValidationException> { LogoImage.toPng(image(7000, 10, "png")) }
    }

    @Test
    fun aPhotoIsCutToACentredSquareThatFillsIt() {
        // Left third blue, the rest red: cutting the 1500×1000 photo to its centred 1000×1000 square
        // drops the blue edge (x < 250), so the whole square is red, with no transparent bars.
        val img = BufferedImage(1500, 1000, BufferedImage.TYPE_INT_RGB)
        img.createGraphics().apply { color = Color.RED; fillRect(0, 0, 1500, 1000); color = Color.BLUE; fillRect(0, 0, 200, 1000); dispose() }
        val jpeg = ByteArrayOutputStream().use { ImageIO.write(img, "png", it); it.toByteArray() }

        val out = read(LogoImage.toPhotoPng(jpeg))
        assertEquals(512, out.width)
        assertEquals(512, out.height)
        assertEquals(255, out.getRGB(2, 256) ushr 24)
        assertEquals(Color.RED.rgb, out.getRGB(2, 256) or (0xFF shl 24))
    }

    @Test
    fun aSmallPhotoIsNotEnlarged() {
        val out = read(LogoImage.toPhotoPng(image(300, 200, "png")))
        assertEquals(200, out.width)
        assertEquals(200, out.height)
    }

    @Test
    fun aPhotoIsStoredAsAJpegSquareOnWhite() {
        val jpeg = LogoImage.toPhotoJpeg(image(400, 300, "png"))
        assertEquals(0xFF.toByte(), jpeg[0])
        assertEquals(0xD8.toByte(), jpeg[1])
        val out = read(jpeg)
        assertEquals(300, out.width)
        assertEquals(300, out.height)
    }

    @Test
    fun aTransparentPhotoBecomesWhiteNotBlack() {
        val transparent = BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB)
        val bytes = ByteArrayOutputStream().use { ImageIO.write(transparent, "png", it); it.toByteArray() }
        val corner = read(LogoImage.toPhotoJpeg(bytes)).getRGB(2, 2) and 0xFFFFFF
        assertEquals(0xFFFFFF, corner)
    }
}
