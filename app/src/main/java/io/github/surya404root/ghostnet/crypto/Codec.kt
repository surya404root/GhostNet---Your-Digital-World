package io.github.surya404root.ghostnet.crypto

import java.util.Base64

/** Small, dependency-free encoding helpers. */
object Codec {
    private val HEX = "0123456789abcdef".toCharArray()

    fun toHex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0F]
        }
        return String(out)
    }

    fun fromHex(s: String): ByteArray {
        require(s.length % 2 == 0) { "odd hex length" }
        return ByteArray(s.length / 2) { i ->
            val hi = Character.digit(s[i * 2], 16)
            val lo = Character.digit(s[i * 2 + 1], 16)
            require(hi >= 0 && lo >= 0) { "invalid hex" }
            ((hi shl 4) or lo).toByte()
        }
    }

    fun b64url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun fromB64url(s: String): ByteArray = Base64.getUrlDecoder().decode(s)

    /** Human-readable fingerprint: first 128 bits of the peer id in groups of four. */
    fun fingerprint(peerId: String): String = peerId.take(32).chunked(4).joinToString(" ")

    fun isPeerId(s: String): Boolean = s.length == 64 && s.all { Character.digit(it, 16) >= 0 && !it.isUpperCase() }
}
