package com.hisaabkitaab.app.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverImageCompressorTest {

    @Test
    fun `fast path picks max quality in single encode when already under target`() {
        var encodeCalls = 0
        val result = CoverImageCompressor.selectOptimalQuality(
            minQuality = 62,
            maxQuality = 84,
            softTargetBytes = 140 * 1024,
            encode = { q ->
                encodeCalls++
                ByteArray(q * 1200) // Q=84 -> 100.8 KB (<= 140 KB)
            },
            sizeOf = { it.size },
        )

        assertNotNull(result)
        assertEquals(84, result!!.quality)
        assertEquals(1, encodeCalls)
        assertTrue(result.withinSoftTarget)
        assertTrue(result.sizeBytes <= 140 * 1024)
    }

    @Test
    fun `binary search finds exact highest quality fitting under soft target`() {
        var encodeCalls = 0
        // Linear model: size = q * 2000 bytes; 140 KB = 143,360 -> max fitting q = 71 (142,000 bytes)
        val result = CoverImageCompressor.selectOptimalQuality(
            minQuality = 62,
            maxQuality = 84,
            softTargetBytes = 140 * 1024,
            encode = { q ->
                encodeCalls++
                ByteArray(q * 2000)
            },
            sizeOf = { it.size },
        )

        assertNotNull(result)
        assertEquals(71, result!!.quality)
        assertTrue(result.withinSoftTarget)
        assertTrue(result.sizeBytes <= 140 * 1024)
        // Top check + floor check + binary search over 21 values <= 7 probes total
        assertTrue("Expected fast binary search, got $encodeCalls encodes", encodeCalls <= 7)
    }

    @Test
    fun `returns min quality flagged outside soft target when image is extremely dense`() {
        var encodeCalls = 0
        val result = CoverImageCompressor.selectOptimalQuality(
            minQuality = 62,
            maxQuality = 84,
            softTargetBytes = 140 * 1024,
            encode = { q ->
                encodeCalls++
                ByteArray(150 * 1024 + q * 1000)
            },
            sizeOf = { it.size },
        )

        assertNotNull(result)
        assertEquals(62, result!!.quality)
        assertFalse(result.withinSoftTarget)
        // Only tests maxQuality and minQuality before returning
        assertEquals(2, encodeCalls)
    }

    @Test
    fun `returns null when encoder fails at max quality`() {
        val result = CoverImageCompressor.selectOptimalQuality<ByteArray>(
            minQuality = 62,
            maxQuality = 84,
            softTargetBytes = 140 * 1024,
            encode = { null },
            sizeOf = { it.size },
        )

        assertNull(result)
    }

    @Test
    fun `primary and fallback banner dimensions preserve 8 to 3 ratio`() {
        val primaryRatio = CoverImageCompressor.PRIMARY_WIDTH.toFloat() / CoverImageCompressor.PRIMARY_HEIGHT
        val fallbackRatio = CoverImageCompressor.FALLBACK_WIDTH.toFloat() / CoverImageCompressor.FALLBACK_HEIGHT

        assertEquals(8f / 3f, primaryRatio, 0.01f)
        assertEquals(8f / 3f, fallbackRatio, 0.02f)
        assertTrue(CoverImageCompressor.SOFT_TARGET_BYTES < CoverImageCompressor.HARD_MAX_BYTES)
        assertTrue(CoverImageCompressor.HARD_MAX_BYTES < 600 * 1024)
    }

    @Test
    fun `computeCropPixelBounds maps un-squished portrait photo center and edges accurately`() {
        // Portrait 1000x2000 photo in 800x300 crop box -> baseScale = 0.8 (dispW=800, dispH=1600)
        // Centered (offset = 0, 0) -> srcW=1000, srcH=375, top = (2000 - 375)/2 = 812.5 -> [0, 813, 1000, 1188]
        val center = CoverImageCompressor.computeCropPixelBounds(
            bitmapWidth = 1000,
            bitmapHeight = 2000,
            totalScale = 0.8f,
            cropWidthPx = 800f,
            cropHeightPx = 300f,
            offsetX = 0f,
            offsetY = 0f,
        )
        assertNotNull(center)
        assertEquals(0, center!![0])
        assertEquals(813, center[1])
        assertEquals(1000, center[2])
        assertEquals(1188, center[3])

        // Panned all the way down (positive offsetY = +(1600 - 300)/2 = +650) -> shows very TOP of photo (top=0)
        val topEdge = CoverImageCompressor.computeCropPixelBounds(
            bitmapWidth = 1000,
            bitmapHeight = 2000,
            totalScale = 0.8f,
            cropWidthPx = 800f,
            cropHeightPx = 300f,
            offsetX = 0f,
            offsetY = 650f,
        )
        assertNotNull(topEdge)
        assertEquals(0, topEdge!![1])
        assertEquals(375, topEdge[3])

        // Panned all the way up (negative offsetY = -650) -> shows very BOTTOM of photo (bottom=2000)
        val bottomEdge = CoverImageCompressor.computeCropPixelBounds(
            bitmapWidth = 1000,
            bitmapHeight = 2000,
            totalScale = 0.8f,
            cropWidthPx = 800f,
            cropHeightPx = 300f,
            offsetX = 0f,
            offsetY = -650f,
        )
        assertNotNull(bottomEdge)
        assertEquals(1625, bottomEdge!![1])
        assertEquals(2000, bottomEdge[3])
    }

    @Test
    fun `computeScaledDimensions preserves QR aspect ratio and caps longest edge`() {
        // Tall portrait screenshot (1080x2400) -> 432x960
        assertEquals(432 to 960, CoverImageCompressor.computeScaledDimensions(1080, 2400, 960))
        // Square high-res QR (2048x2048) -> 960x960
        assertEquals(960 to 960, CoverImageCompressor.computeScaledDimensions(2048, 2048, 960))
        // Already smaller than maxEdge (600x600) -> unchanged (never upscales)
        assertEquals(600 to 600, CoverImageCompressor.computeScaledDimensions(600, 600, 960))
        // Wide landscape image (1920x960) -> 960x480
        assertEquals(960 to 480, CoverImageCompressor.computeScaledDimensions(1920, 960, 960))
        // QR upload caps stay strictly below the 260 KB server ceiling
        assertTrue(CoverImageCompressor.QR_SOFT_TARGET_BYTES < CoverImageCompressor.QR_HARD_MAX_BYTES)
        assertTrue(CoverImageCompressor.QR_HARD_MAX_BYTES < 260 * 1024)
    }
}
