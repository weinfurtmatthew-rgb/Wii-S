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
 * A PNG or JPEG that has more bytes after its real end marker (a JPEG's camera trailer or second picture; a newline after a PNG): whole, and Android
 * decodes it. The marker has to be a real one (the PNG's empty IEND chunk with its checksum, a JPEG's last FFD9), so a cut-off file still fails.
 */
private fun endsWholeBeforeTrailer(bytes: ByteArray, format: String): Boolean {
    val end = when (format) {
        "png" -> {
            val chunk = byteArrayOf(0, 0, 0, 0) + IEND
            var at = bytes.size - chunk.size
            while (at >= 8 && !bytes.startsWith(chunk, at)) at--
            // After a PNG's end only line ends and padding are tolerated (a text-mode copy, a stray newline); other bytes mean a broken file.
            if (at >= 8 && (at + chunk.size until bytes.size).all { bytes[it].toInt() in TRAILING_WHITESPACE }) at + chunk.size else -1
        }
        "jpeg" -> {
            var at = bytes.size - 2
            while (at >= 2 && !(bytes[at] == 0xFF.toByte() && bytes[at + 1] == 0xD9.toByte())) at--
            if (at >= 2) at + 2 else -1
        }
        else -> -1
    }
    return end in 1 until bytes.size && endsLikeWholeImage(bytes.copyOf(end), format)
}

/** True when [bytes] are a whole PNG, JPEG or WebP that Android reads a size from; a sign-in page or a cut-off download is not. */
fun looksLikeImage(bytes: ByteArray): Boolean {
    val format = sniffImage(bytes) ?: return false
    if (!endsLikeWholeImage(bytes, format) && !endsWholeBeforeTrailer(bytes, format)) return false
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
private val TRAILING_WHITESPACE = setOf(0, 9, 10, 13, 32)
private val RIFF = "RIFF".toByteArray()
private val WEBP = "WEBP".toByteArray()

private fun ByteArray.startsWith(prefix: ByteArray, at: Int = 0): Boolean {
    if (size < at + prefix.size) return false
    for (i in prefix.indices) if (this[at + i] != prefix[i]) return false
    return true
}
