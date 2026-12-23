package app.wiis.emulator.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ImageBytesTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun `PNG, JPEG and WebP are told by their first bytes`() {
        assertEquals("png", sniffImage(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0)))
        assertEquals("jpeg", sniffImage(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 0)))
        assertEquals("webp", sniffImage("RIFF".toByteArray() + bytes(1, 2, 3, 4) + "WEBPVP8 ".toByteArray()))
    }

    @Test fun `empty, short, HTML and a RIFF that is not WebP are not pictures`() {
        assertNull(sniffImage(ByteArray(0)))
        assertNull(sniffImage(bytes(1, 2, 3)))
        assertNull(sniffImage("<html><body>Sign in to the hotel Wi-Fi</body></html>".toByteArray()))
        assertNull(sniffImage("RIFF".toByteArray() + bytes(1, 2, 3, 4) + "WAVEfmt ".toByteArray()))
        assertNull(sniffImage(bytes(0x89, 0x50, 0x4E, 0x47)))
        assertFalse(looksLikeImage("<html></html>".toByteArray()))
    }

    @Test fun `copyCapped reads one byte past the limit and no more`() {
        val input = object : java.io.InputStream() {
            var read = 0L
            override fun read(): Int { read++; return 1 }
            override fun read(b: ByteArray, off: Int, len: Int): Int { read += len; return len }
        }
        val out = java.io.ByteArrayOutputStream()
        val failed = runCatching { copyCapped(input, out, 1000) }.exceptionOrNull()
        assertEquals(true, failed is TooBigException)
        assertEquals(1001L, input.read)
    }
}
