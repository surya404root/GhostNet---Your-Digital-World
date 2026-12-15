package io.github.surya404root.ghostnet

import io.github.surya404root.ghostnet.crypto.Codec
import io.github.surya404root.ghostnet.crypto.Hkdf
import org.junit.Assert.assertEquals
import org.junit.Test

class HkdfTest {
    /** RFC 5869, test case 1. */
    @Test
    fun matchesRfc5869Vector() {
        val ikm = ByteArray(22) { 0x0b }
        val salt = ByteArray(13) { it.toByte() }
        val info = ByteArray(10) { (0xf0 + it).toByte() }
        val okm = Hkdf.sha256(ikm, salt, info, 42)
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            Codec.toHex(okm)
        )
    }
}
