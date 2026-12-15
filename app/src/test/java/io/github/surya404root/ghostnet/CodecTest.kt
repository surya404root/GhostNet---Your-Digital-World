package io.github.surya404root.ghostnet

import io.github.surya404root.ghostnet.crypto.Codec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecTest {
    @Test
    fun hexRoundTrip() {
        val data = byteArrayOf(0, 1, 15, 16, 127, -128, -1)
        assertEquals("00010f107f80ff", Codec.toHex(data))
        assertArrayEquals(data, Codec.fromHex("00010f107f80ff"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidHexIsRejected() {
        Codec.fromHex("zz")
    }

    @Test
    fun base64UrlRoundTrip() {
        val data = ByteArray(40) { (it * 7).toByte() }
        val text = Codec.b64url(data)
        assertFalse(text.contains('=') || text.contains('+') || text.contains('/'))
        assertArrayEquals(data, Codec.fromB64url(text))
    }

    @Test
    fun peerIdValidation() {
        assertTrue(Codec.isPeerId("a".repeat(64)))
        assertFalse(Codec.isPeerId("A".repeat(64)))
        assertFalse(Codec.isPeerId("a".repeat(63)))
        assertFalse(Codec.isPeerId("g".repeat(64)))
    }

    @Test
    fun fingerprintIsGroupedByFour() {
        assertEquals("aaaa bbbb cccc dddd eeee ffff 0000 1111", Codec.fingerprint(
            "aaaabbbbccccddddeeeeffff00001111" + "2".repeat(32)
        ))
    }
}
