package app.wiis.emulator.art

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tester, round 2: what endsLikeWholeImage accepts and refuses. */
class WholeImageTest {
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val iend = "IEND".toByteArray() + byteArrayOf(0xAE.toByte(), 0x42, 0x60, 0x82.toByte())
    private fun pngOf(body: Int) = png + ByteArray(body) { 7 } + byteArrayOf(0, 0, 0, 0) + iend
    private fun jpeg(body: Int, pad: Int = 0) =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(body) { 1 } + byteArrayOf(0xFF.toByte(), 0xD9.toByte()) + ByteArray(pad)
    private fun webp(payload: Int, declaredDelta: Int = 0): ByteArray {
        val size = 4 + payload + declaredDelta
        return "RIFF".toByteArray() + byteArrayOf(size.toByte(), (size shr 8).toByte(), (size shr 16).toByte(), (size shr 24).toByte()) + "WEBP".toByteArray() + ByteArray(payload)
    }

    @Test fun `a PNG ends with IEND and its checksum`() {
        assertTrue(endsLikeWholeImage(pngOf(30), "png"))
        assertFalse(endsLikeWholeImage(pngOf(30).copyOf(40), "png"))
        assertFalse(endsLikeWholeImage(pngOf(30) + byteArrayOf(0), "png"))
        assertFalse(endsLikeWholeImage(png + iend.copyOf(11), "png"))
        assertFalse(endsLikeWholeImage(png, "png"))
    }

    @Test fun `a JPEG ends with FFD9, zero padding allowed`() {
        assertTrue(endsLikeWholeImage(jpeg(20), "jpeg"))
        assertTrue(endsLikeWholeImage(jpeg(20, pad = 5), "jpeg"))
        assertFalse(endsLikeWholeImage(jpeg(20).copyOf(15), "jpeg"))
        assertFalse(endsLikeWholeImage(jpeg(20) + byteArrayOf(1), "jpeg"))
        assertFalse(endsLikeWholeImage(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0), "jpeg"))
    }

    @Test fun `a WebP's RIFF size matches its length, with one pad byte allowed`() {
        assertTrue(endsLikeWholeImage(webp(40), "webp"))
        assertTrue(endsLikeWholeImage(webp(40) + byteArrayOf(0), "webp"))
        assertFalse(endsLikeWholeImage(webp(40).copyOf(30), "webp"))
        assertFalse(endsLikeWholeImage(webp(40, declaredDelta = 10), "webp"))
        assertFalse(endsLikeWholeImage(webp(40) + byteArrayOf(0, 0), "webp"))
    }

    @Test fun `an unknown format is never whole`() {
        assertFalse(endsLikeWholeImage(ByteArray(40), "gif"))
    }
}
