package io.github.surya404root.ghostnet

import io.github.surya404root.ghostnet.crypto.VaultCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.random.Random

class VaultCryptoTest {
    private val master = ByteArray(32) { it.toByte() }
    private val chunk = VaultCrypto.CHUNK

    private fun encrypt(data: ByteArray): ByteArray {
        val bo = ByteArrayOutputStream()
        VaultCrypto.encrypt(master, bo).use { it.write(data) }
        return bo.toByteArray()
    }

    private fun decrypt(bytes: ByteArray, key: ByteArray = master): ByteArray =
        VaultCrypto.decrypt(key, ByteArrayInputStream(bytes)).readBytes()

    private fun roundTrip(size: Int) {
        val data = ByteArray(size).also { Random(size).nextBytes(it) }
        assertArrayEquals("size $size", data, decrypt(encrypt(data)))
    }

    @Test
    fun roundTripsAroundChunkBoundaries() {
        for (size in listOf(0, 1, chunk - 1, chunk, chunk + 1, 3 * chunk + 17)) roundTrip(size)
    }

    @Test
    fun ciphertextDoesNotContainPlaintext() {
        val data = ByteArray(1000) { 0x41 }
        val enc = encrypt(data)
        assertFalse(String(enc, Charsets.ISO_8859_1).contains("A".repeat(32)))
    }

    @Test
    fun tamperingIsDetected() {
        val enc = encrypt(ByteArray(3 * chunk + 17) { it.toByte() })
        enc[20 + 4 + 10] = (enc[20 + 4 + 10].toInt() xor 1).toByte()
        try {
            decrypt(enc)
            fail("expected authentication failure")
        } catch (e: IOException) {
            // expected
        }
    }

    @Test
    fun truncationIsDetected() {
        val enc = encrypt(ByteArray(3 * chunk + 17) { it.toByte() })
        val cut = enc.copyOf(20 + 4 + chunk + 16)
        try {
            decrypt(cut)
            fail("expected truncation to be detected")
        } catch (e: IOException) {
            // expected
        }
    }

    @Test
    fun wrongKeyIsRejected() {
        val enc = encrypt(ByteArray(100) { 7 })
        try {
            decrypt(enc, ByteArray(32) { 9 })
            fail("expected authentication failure")
        } catch (e: IOException) {
            // expected
        }
    }

    @Test
    fun eachFileGetsItsOwnKey() {
        val data = ByteArray(64) { 3 }
        val a = encrypt(data)
        val b = encrypt(data)
        assertFalse(a.contentEquals(b))
    }
}
