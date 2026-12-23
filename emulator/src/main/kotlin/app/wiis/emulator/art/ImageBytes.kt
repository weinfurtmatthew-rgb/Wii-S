package app.wiis.emulator.art

import android.graphics.BitmapFactory

/** The picture format [bytes] start with ("png", "jpeg" or "webp"), or null when they are not one of those. Looks only at the first bytes. */
fun sniffImage(bytes: ByteArray): String? = when {
    bytes.size >= 8 && bytes.startsWith(PNG) -> "png"
    bytes.size >= 3 && bytes.startsWith(JPEG) -> "jpeg"
    bytes.size >= 12 && bytes.startsWith(RIFF) && bytes.startsWith(WEBP, at = 8) -> "webp"
    else -> null
}

/**
 * True when [bytes], already known to be of [format] (see [sniffImage]), end the way a whole file does: a PNG with its
 * IEND chunk, a JPEG with FFD9 (zero padding after it is allowed), a WebP whose RIFF size matches its length.
 */
fun endsLikeWholeImage(bytes: ByteArray, format: String): Boolean = when (format) {
    "png" -> bytes.size >= 20 && bytes.startsWith(IEND, at = bytes.size - 8)
    "jpeg" -> {
        var end = bytes.size
        while (end > 2 && bytes[end - 1] == 0.toByte()) end--
        end >= 4 && bytes[end - 2] == 0xFF.toByte() && bytes[end - 1] == 0xD9.toByte()
    }
    "webp" -> {
        val declared = (bytes[4].toLong() and 0xFF) or ((bytes[5].toLong() and 0xFF) shl 8) or
            ((bytes[6].toLong() and 0xFF) shl 16) or ((bytes[7].toLong() and 0xFF) shl 24)
        declared + 8 == bytes.size.toLong() || declared + 9 == bytes.size.toLong()
    }
    else -> false
}

/**
 * A PNG or JPEG that has more bytes after its real end (a newline, a camera's trailer, a second picture): whole, and Android
 * decodes it. The end is found by walking the file's own structure (a PNG's chunks up to IEND, a JPEG's segments and scan data up to
 * its EOI), so an IEND or FF D9 inside a thumbnail or a profile is not taken for the end, and a cut-off file still fails.
 */
private fun endsWholeBeforeTrailer(bytes: ByteArray, format: String): Boolean = when (format) {
    "png" -> pngEnd(bytes).let { end ->
        // After a PNG's end only line ends and padding are tolerated (a text-mode copy, a stray newline); other bytes mean a broken file.
        end > 0 && (end until bytes.size).all { bytes[it].toInt() in TRAILING_WHITESPACE }
    }
    "jpeg" -> jpegEnd(bytes) > 0
    else -> false
}

/** The offset just after a PNG's IEND chunk, found chunk by chunk; -1 when the file is cut before it. */
private fun pngEnd(b: ByteArray): Int {
    var pos = 8
    while (pos + 12 <= b.size) {
        val len = ((b[pos].toLong() and 0xFF) shl 24) or ((b[pos + 1].toLong() and 0xFF) shl 16) or ((b[pos + 2].toLong() and 0xFF) shl 8) or (b[pos + 3].toLong() and 0xFF)
        val next = pos + 12L + len
        if (next > b.size) return -1
        if (b.startsWith("IEND".toByteArray(), pos + 4)) return next.toInt()
        pos = next.toInt()
    }
    return -1
}

/** The offset just after a JPEG's EOI that ends its picture (segments by their lengths, then the scan data); -1 when the file is cut before it. */
private fun jpegEnd(b: ByteArray): Int {
    var pos = 2
    while (pos < b.size) {
        // Between segments libjpeg skips bytes that are not FF (padding some writers leave); a long run of them is not a JPEG.
        var skipped = 0
        while (pos < b.size && b[pos] != 0xFF.toByte()) { pos++; if (++skipped > MAX_JPEG_PADDING) return -1 }
        while (pos < b.size && b[pos] == 0xFF.toByte()) pos++
        if (pos >= b.size) return -1
        val marker = b[pos].toInt() and 0xFF
        pos++
        when {
            marker == 0xD9 -> return pos
            marker == 0xD8 -> return -1 // a second start of image: not one picture
            marker == 0x01 || marker in 0xD0..0xD7 || marker == 0 -> continue
        }
        if (pos + 2 > b.size) return -1
        val len = ((b[pos].toInt() and 0xFF) shl 8) or (b[pos + 1].toInt() and 0xFF)
        if (len < 2 || pos + len > b.size) return -1
        pos += len
        if (marker == 0xDA) {
            // Scan data: FF 00 is a stuffed FF and FF D0..D7 a restart; the next other marker ends it.
            while (true) {
                while (pos < b.size && b[pos] != 0xFF.toByte()) pos++
                if (pos + 1 >= b.size) return -1
                val m = b[pos + 1].toInt() and 0xFF
                if (m == 0 || m in 0xD0..0xD7) { pos += 2; continue }
                // A start of image inside a scan is no restart: the file is broken.
                if (m == 0xD8) return -1
                if (m == 0xFF) { pos++; continue }
                break
            }
        }
    }
    return -1
}

/** True when [bytes] are a whole PNG, JPEG or WebP that Android reads a size from; a sign-in page or a cut-off download is not. */
fun looksLikeImage(bytes: ByteArray): Boolean {
    val format = sniffImage(bytes) ?: return false
    if (!(if (format == "webp") endsLikeWholeImage(bytes, format) else endsWholeBeforeTrailer(bytes, format))) return false
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    return try {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        bounds.outWidth > 0 && bounds.outHeight > 0
    } catch (e: RuntimeException) {
        false
    }
}

private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
private val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
private val IEND = "IEND".toByteArray() + byteArrayOf(0xAE.toByte(), 0x42, 0x60, 0x82.toByte())
private const val MAX_JPEG_PADDING = 1024
private val TRAILING_WHITESPACE = setOf(0, 9, 10, 13, 32)
private val RIFF = "RIFF".toByteArray()
private val WEBP = "WEBP".toByteArray()

private fun ByteArray.startsWith(prefix: ByteArray, at: Int = 0): Boolean {
    if (size < at + prefix.size) return false
    for (i in prefix.indices) if (this[at + i] != prefix[i]) return false
    return true
}
